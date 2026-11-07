package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import dev.stellarquantum.steam.SteamMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraft.world.level.block.Blocks;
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
    private static BlockPos controller;
    private static BlockPos gearbox;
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
        TrackingProtocol.write("position", controller.getX() + "," + controller.getY() + "," + controller.getZ());
    }

    private static void teleportHome(MinecraftServer server, ServerPlayer player) {
        player.teleportTo(server.overworld(), controller.getX() + 0.5, controller.getY() - 1.12,
                controller.getZ() - 2.5, 0, 0);
    }
}
