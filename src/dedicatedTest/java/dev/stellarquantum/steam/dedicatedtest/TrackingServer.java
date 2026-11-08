package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.SteamMachines;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "stellar_quantum_steam")
public final class TrackingServer {
    private enum Phase {
        PLACE_STRUCTURE, WAIT_FOR_FORMATION, WAIT_FOR_PLAYER, WAIT_FOR_INITIAL_OBSERVATION,
        WAIT_FOR_CHUNK_UNLOAD, WAIT_FOR_INVALIDATION, WAIT_BEFORE_RETURN,
        WAIT_FOR_CLIENT_RESULT, WAIT_FOR_CLIENT_ACKNOWLEDGEMENT, FINISHED
    }

    private static Phase phase = Phase.PLACE_STRUCTURE;
    private static final long STARTED_AT = System.nanoTime();

    /** Quiescent fixture required before the remote client first observes the chunk. */
    private static final long INITIAL_INPUT_HU = 1234L;
    private static final int INITIAL_INPUT_TEMPERATURE = 456;
    private static final long INITIAL_OUTPUT_HU = 345L;
    private static final int INITIAL_OUTPUT_TEMPERATURE = 600;
    /** Changed fixture applied while the player and client chunk are away. */
    private static final long CHANGED_INPUT_HU = 1000L;
    private static final int CHANGED_INPUT_TEMPERATURE = 500;
    private static final long CHANGED_OUTPUT_HU = 512L;
    private static final int CHANGED_OUTPUT_TEMPERATURE = 610;
    private static final long HATCH_CAPACITY = 2048L;
    private static final int HATCH_MAX_TEMPERATURE = 673;

    private static BlockPos controller;
    private static BlockPos gearbox;
    private static BlockPos inputHatch;
    private static BlockPos outputHatch;
    private static int returnDelayTicks;
    private static java.util.UUID testPlayerId;
    private static boolean targetUnwatched;
    private static boolean targetRewatched;

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (!TrackingProtocol.enabled("server") || event.phase != TickEvent.Phase.END
                || phase == Phase.FINISHED) {
            return;
        }
        MinecraftServer server = event.getServer();
        try {
            if (TrackingProtocol.has("client-fail")) {
                throw new AssertionError(TrackingProtocol.read("client-fail"));
            }
            if (System.nanoTime() - STARTED_AT > 600_000_000_000L) {
                throw new AssertionError("Server timeout in " + phase);
            }
            advance(server);
        } catch (Throwable failure) {
            phase = Phase.FINISHED;
            TrackingProtocol.reportFailure("server", failure);
            server.halt(false);
        }
    }

    private static void advance(MinecraftServer server) throws Exception {
        var level = server.overworld();
        if (phase == Phase.PLACE_STRUCTURE) {
            placeStructure(server);
            phase = Phase.WAIT_FOR_FORMATION;
        }
        var machine = (SteamParallelMultiblockMachine) MetaMachine.getMachine(level, controller);
        if (phase == Phase.WAIT_FOR_FORMATION && machine.isFormed()) {
            if (!server.getPlayerList().getPlayers().isEmpty()) {
                throw new AssertionError("Player joined before formation");
            }
            TrackingProtocol.log("ASSERT dedicated=true; formed=true before player joins controller=" + controller);
            TrackingProtocol.write("server-ready", "ready");
            phase = Phase.WAIT_FOR_PLAYER;
        }
        // Completion acknowledgements remain valid after the remote client disconnects.
        if (phase == Phase.WAIT_FOR_CLIENT_ACKNOWLEDGEMENT) {
            if (TrackingProtocol.has("client-ack")) {
                TrackingProtocol.log("PASS");
                phase = Phase.FINISHED;
                server.halt(false);
            }
            return;
        }
        if (server.getPlayerList().getPlayers().isEmpty()) {
            return;
        }
        if (server.getPlayerList().getPlayers().size() != 1) {
            throw new AssertionError("Expected one test player");
        }
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        if (!player.getGameProfile().getName().equals("SQDedicatedTest")) {
            throw new AssertionError("Unexpected player: " + player.getGameProfile().getName());
        }
        switch (phase) {
            case WAIT_FOR_PLAYER -> {
                testPlayerId = player.getUUID();
                player.setGameMode(GameType.SPECTATOR);
                teleportHome(server, player);
                phase = Phase.WAIT_FOR_INITIAL_OBSERVATION;
            }
            case WAIT_FOR_INITIAL_OBSERVATION -> {
                if (TrackingProtocol.has("client-initial")) {
                    phase = Phase.WAIT_FOR_CHUNK_UNLOAD;
                    targetUnwatched = false;
                    player.teleportTo(level, 4096.5, 110, 4096.5, 0, 0);
                    TrackingProtocol.write("server-away", "teleported beyond tracking distance");
                }
            }
            case WAIT_FOR_CHUNK_UNLOAD -> {
                if (TrackingProtocol.has("client-unloaded") && targetUnwatched) {
                    if (player.distanceToSqr(controller.getX(), controller.getY(), controller.getZ()) < 1_000_000) {
                        throw new AssertionError("Player did not remain away");
                    }
                    level.setBlockAndUpdate(gearbox, Blocks.AIR.defaultBlockState());
                    TrackingProtocol.log("ASSERT client acknowledged chunk unload; removed gearbox=" + gearbox);
                    phase = Phase.WAIT_FOR_INVALIDATION;
                }
            }
            case WAIT_FOR_INVALIDATION -> {
                if (!machine.isFormed()) {
                    TrackingProtocol.log("ASSERT server formed=false while player away");
                    mutateHeatHatches(level, player);
                    TrackingProtocol.write("server-broken", "invalid");
                    returnDelayTicks = 0;
                    phase = Phase.WAIT_BEFORE_RETURN;
                }
            }
            case WAIT_BEFORE_RETURN -> {
                if (++returnDelayTicks >= 20) {
                    phase = Phase.WAIT_FOR_CLIENT_RESULT;
                    targetRewatched = false;
                    teleportHome(server, player);
                    TrackingProtocol.write("server-return", "returned");
                    phase = Phase.WAIT_FOR_CLIENT_RESULT;
                }
            }
            case WAIT_FOR_CLIENT_RESULT -> {
                if (TrackingProtocol.has("client-pass") && targetRewatched) {
                    TrackingProtocol.write("server-pass", "PASS");
                    phase = Phase.WAIT_FOR_CLIENT_ACKNOWLEDGEMENT;
                }
            }
            default -> { }
        }
    }

    @SubscribeEvent
    public static void onTargetUnwatch(ChunkWatchEvent.UnWatch event) {
        if (phase == Phase.WAIT_FOR_CHUNK_UNLOAD && matchesTarget(event)) {
            targetUnwatched = true;
            recordWatchEvent("UnWatch", event);
        }
    }

    @SubscribeEvent
    public static void onTargetWatch(ChunkWatchEvent.Watch event) {
        if (phase == Phase.WAIT_FOR_CLIENT_RESULT && matchesTarget(event)) {
            targetRewatched = true;
            recordWatchEvent("Watch", event);
        }
    }

    private static boolean matchesTarget(ChunkWatchEvent event) {
        return TrackingProtocol.enabled("server")
                && controller != null
                && event.getPlayer().getUUID().equals(testPlayerId)
                && event.getPlayer().getGameProfile().getName().equals("SQDedicatedTest")
                && event.getLevel() == event.getPlayer().server.overworld()
                && event.getPos().equals(new ChunkPos(controller));
    }

    private static void recordWatchEvent(String action, ChunkWatchEvent event) {
        try {
            TrackingProtocol.log("ASSERT target " + action + " player=" + event.getPlayer().getUUID()
                    + " chunk=" + event.getPos() + " phase=" + phase);
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException("Could not record target " + action, failure);
        }
    }

    private static void placeStructure(MinecraftServer server) throws Exception {
        if (!server.isDedicatedServer()) {
            throw new AssertionError("Dedicated server required");
        }
        var level = server.overworld();
        BlockPos origin = new BlockPos(0, 100, 0);
        level.setChunkForced(0, 0, true);
        var template = server.getStructureManager().get(
                ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", "steam_centrifuge")).orElseThrow();
        if (!template.placeInWorld(level, origin, origin, new StructurePlaceSettings(), level.random, 3)) {
            throw new AssertionError("Template placement failed");
        }
        for (BlockPos position : BlockPos.betweenClosed(origin, origin.offset(5, 6, 5))) {
            if (level.getBlockState(position).is(SteamMachines.STEAM_CENTRIFUGE.getBlock())) {
                controller = position.immutable();
            }
            if (level.getBlockState(position).is(GTBlocks.CASING_BRONZE_GEARBOX.get())) {
                gearbox = position.immutable();
            }
        }
        if (controller == null || gearbox == null) {
            throw new AssertionError("Template missing controller or gearbox");
        }
        placeHeatHatches(level);
        TrackingProtocol.write("position", controller.getX() + "," + controller.getY() + "," + controller.getZ());
    }

    /**
     * Places two standalone LV heat hatches in the controller's chunk, twelve blocks above the
     * controller (well above the 5x5x5 centrifuge fixture). The output hatch faces north into a
     * cleared air block, so it has no heat neighbour and cannot transfer its quiescent HU
     * anywhere. The input hatch has no source. Both fixtures therefore stay exactly at the
     * asserted HU / temperature.
     */
    private static void placeHeatHatches(Level level) throws Exception {
        inputHatch = TrackingProtocol.heatInputPosition(controller);
        outputHatch = TrackingProtocol.heatOutputPosition(controller);
        if (!new ChunkPos(inputHatch).equals(new ChunkPos(controller))
                || !new ChunkPos(outputHatch).equals(new ChunkPos(controller))) {
            throw new AssertionError("Heat hatches must share the target chunk: controller=" + controller
                    + " input=" + inputHatch + " output=" + outputHatch);
        }
        if (isAdjacent(inputHatch, outputHatch)) {
            throw new AssertionError("Heat hatches must not be adjacent: input=" + inputHatch
                    + " output=" + outputHatch);
        }
        placeHatch(level, inputHatch, ThermalMachines.LV_HEAT_INPUT_HATCH.getBlock(), Direction.NORTH);
        placeHatch(level, outputHatch, ThermalMachines.LV_HEAT_OUTPUT_HATCH.getBlock(), Direction.NORTH);
        HeatHatchMachine input = requireHatch(level, inputHatch, false);
        HeatHatchMachine output = requireHatch(level, outputHatch, true);
        // The output hatch only pushes through its front face. Clear that face and prove it is
        // empty so no heat container can ever receive the quiescent fixture HU.
        BlockPos outputFront = outputHatch.relative(output.getFrontFacing());
        level.setBlockAndUpdate(outputFront, Blocks.AIR.defaultBlockState());
        if (!level.isEmptyBlock(outputFront)) {
            throw new AssertionError("Output heat hatch front is not empty: hatch=" + outputHatch
                    + " front=" + output.getFrontFacing() + " block=" + level.getBlockState(outputFront));
        }
        setExactHeat(level, input, INITIAL_INPUT_HU, INITIAL_INPUT_TEMPERATURE);
        setExactHeat(level, output, INITIAL_OUTPUT_HU, INITIAL_OUTPUT_TEMPERATURE);
        TrackingProtocol.log("ASSERT placed standalone heat hatches in target chunk=" + new ChunkPos(controller)
                + " input=" + inputHatch + " " + describe(input) + " output=" + outputHatch + " "
                + describe(output) + " outputFront=" + output.getFrontFacing() + " empty=true"
                + " nonAdjacent=true aboveStructure=true epoch=" + level.getGameTime());
    }

    private static boolean isAdjacent(BlockPos first, BlockPos second) {
        for (Direction direction : Direction.values()) {
            if (first.relative(direction).equals(second)) {
                return true;
            }
        }
        return false;
    }

    private static void placeHatch(Level level, BlockPos position, Block block, Direction facing) {
        BlockState state = block.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) {
            state = state.setValue(BlockStateProperties.FACING, facing);
        } else if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        }
        level.setBlockAndUpdate(position, state);
    }

    private static HeatHatchMachine requireHatch(Level level, BlockPos position, boolean export) {
        MetaMachine machine = MetaMachine.getMachine(level, position);
        if (!(machine instanceof HeatHatchMachine hatch)) {
            throw new AssertionError("Expected " + (export ? "output" : "input") + " heat hatch at " + position
                    + " but materialized machine=" + (machine == null ? "null" : machine.getClass().getName())
                    + " block=" + level.getBlockState(position));
        }
        if (hatch.isExport != export) {
            throw new AssertionError("Heat hatch at " + position + " expectedExport=" + export
                    + " actualExport=" + hatch.isExport);
        }
        return hatch;
    }

    private static void setExactHeat(Level level, HeatHatchMachine hatch, long hu, int temperature) {
        HeatContainer container = hatch.getHeatContainer();
        container.changeHeat(hu - container.getHeatStored());
        container.setTemperature(temperature);
        if (container.getHeatStored() != hu || container.getTemperature() != temperature) {
            throw new AssertionError("Could not set fixture heat: hatch=" + hatch.getPos() + " " + describe(hatch)
                    + " expected=" + hu + "HU/" + temperature + "K epoch=" + level.getGameTime());
        }
        if (container.getHeatCapacity() != HATCH_CAPACITY
                || container.getMaxTemperature() != HATCH_MAX_TEMPERATURE) {
            throw new AssertionError("Heat hatch ratings mismatch: hatch=" + hatch.getPos() + " " + describe(hatch)
                    + " expected capacity=" + HATCH_CAPACITY + " maxTemperature=" + HATCH_MAX_TEMPERATURE
                    + " epoch=" + level.getGameTime());
        }
    }

    /**
     * Applies the changed fixture while the player is teleported away and the client has already
     * acknowledged an actual chunk unload. Nothing is synced by the test itself; the normal chunk
     * watch / block entity sync path must deliver these values when the player returns.
     */
    private static void mutateHeatHatches(Level level, ServerPlayer player) throws Exception {
        double distanceSqr = player.distanceToSqr(controller.getX(), controller.getY(), controller.getZ());
        if (distanceSqr < 1_000_000) {
            throw new AssertionError("Player was not away while mutating heat hatches: distanceSqr=" + distanceSqr);
        }
        HeatHatchMachine input = requireHatch(level, inputHatch, false);
        HeatHatchMachine output = requireHatch(level, outputHatch, true);
        setExactHeat(level, input, CHANGED_INPUT_HU, CHANGED_INPUT_TEMPERATURE);
        setExactHeat(level, output, CHANGED_OUTPUT_HU, CHANGED_OUTPUT_TEMPERATURE);
        TrackingProtocol.log("ASSERT mutated untracked heat hatches playerDistanceSqr=" + distanceSqr
                + " input=" + inputHatch + " " + describe(input) + " output=" + outputHatch + " "
                + describe(output) + " epoch=" + level.getGameTime());
    }

    private static String describe(HeatHatchMachine hatch) {
        HeatContainer container = hatch.getHeatContainer();
        return "machine=" + hatch.getClass().getName() + " isExport=" + hatch.isExport
                + " stored=" + container.getHeatStored() + "HU temperature=" + container.getTemperature()
                + "K capacity=" + container.getHeatCapacity() + " maxTemperature="
                + container.getMaxTemperature();
    }

    private static void teleportHome(MinecraftServer server, ServerPlayer player) {
        player.teleportTo(server.overworld(), controller.getX() + 0.5, controller.getY() - 1.12,
                controller.getZ() - 2.5, 0, 0);
    }
}
