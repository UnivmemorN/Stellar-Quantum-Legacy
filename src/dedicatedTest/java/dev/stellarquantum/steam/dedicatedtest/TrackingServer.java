package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.PrimitiveCombustorMachine;
import dev.stellarquantum.steam.SteamMachines;
import dev.stellarquantum.steam.SteamRubberMaterials;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.TemperatureCondition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    // Real high pressure solid combustor tracks in the same chunk and is frozen by unforming it
    // before the client compares, so the pre/post observations are exact.
    private static PrimitiveCombustorMachine producer;
    private static BlockPos producerController;
    private static BlockPos producerOutput;
    private static BlockPos producerFuelBus;
    private static BlockPos producerUnformBlock;
    private static boolean producerFed;
    private static boolean producerFrozen;
    private static boolean producerMutated;
    private static int freezeTicks;
    private static Map<String, String> initialProducerSnapshot = Map.of();
    private static String nativeRecipeId;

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
            PressureTracking.place(level, controller);
            ElectricHeaterTracking.place(level, controller);
            HeatDiagnosticsFixture.place(level, controller);
            phase = Phase.WAIT_FOR_FORMATION;
        }
        if (phase == Phase.WAIT_FOR_PLAYER || phase == Phase.WAIT_FOR_INITIAL_OBSERVATION) {
            HeatDiagnosticsFixture.tick(level, controller);
        }
        var machine = (SteamParallelMultiblockMachine) MetaMachine.getMachine(level, controller);
        if (phase == Phase.WAIT_FOR_FORMATION && machine.isFormed()) {
            if (!PressureTracking.serverReady(level, controller)) return;
            if (!ElectricHeaterTracking.matches(level, controller, false)) return;
            if (!server.getPlayerList().getPlayers().isEmpty()) {
                throw new AssertionError("Player joined before formation");
            }
            if (!producerFed) {
                producer = requireProducer(level);
                if (!producer.isFormed()) {
                    return;
                }
                ItemStack remainder = ThermalChemistryRig.machine(level, producerFuelBus,
                        com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine.class)
                        .getInventory().insertItemInternal(0, new ItemStack(Items.COAL, 3), false);
                if (!remainder.isEmpty()) {
                    throw new AssertionError("Producer item bus did not accept real coal, remainder " + remainder);
                }
                producerFed = true;
                TrackingProtocol.log("ASSERT producer formed in the tracked chunk; inserted 3 real coal controller="
                        + producerController);
                return;
            }
            if (!producerFrozen) {
                producer = requireProducer(level);
                if (!producer.isBurning() || producer.getBurnProgress() < 20) {
                    return;
                }
                if (producer.getTemperature() <= PrimitiveCombustorMachine.ROOM_TEMPERATURE) {
                    throw new AssertionError("Producer is burning but its real temperature readout is not above "
                            + "room temperature: " + describeProducer(producer));
                }
                // Freeze exactly: an unformed controller neither burns, cools nor refreshes its
                // synced mirror, so the client can compare persistent values without a race.
                level.setBlockAndUpdate(producerUnformBlock, Blocks.AIR.defaultBlockState());
                producerFrozen = true;
                freezeTicks = 0;
                TrackingProtocol.log("ASSERT producer naturally burning then froze by removing roof casing="
                        + producerUnformBlock + " burnProgress=" + producer.getBurnProgress()
                        + " temperature=" + producer.getTemperature() + "K heat="
                        + producer.getHeatStored());
                return;
            }
            if (producer.isFormed()) {
                if (++freezeTicks > 60) {
                    throw new AssertionError("Producer did not unform after removing " + producerUnformBlock);
                }
                return;
            }
            initialProducerSnapshot = producerSnapshot(level);
            nativeRecipeId = findNativeRecipeId(level);
            TrackingProtocol.writeProperties("producer-initial", initialProducerSnapshot);
            TrackingProtocol.write("native-recipe-id", nativeRecipeId);
            // Verify every new coal/wood/evaporation-lava native HU recipe against the exact raw
            // source declaration and publish canonical fingerprints for the network-synced
            // client copy.
            TrackingProtocol.writeProperties("coal-recipes", verifyCoalChainRecipes(level));
            TrackingProtocol.writeProperties("wood-recipes", verifyWoodChainRecipes(level));
            TrackingProtocol.writeProperties("evaporation-lava-recipes",
                    verifyEvaporationLavaRecipes(level));
            TrackingProtocol.writeProperties("electronic-recipes",
                    verifyElectronicRecipes(level));
            // The survival-access workbench recipes are read from this server's effective crafting
            // manager, not from the JSON files. Item G's two suppressed dust recycling ids must be
            // absent here; the client independently repeats both checks on its synced manager.
            TrackingProtocol.writeProperties("survival-recipes",
                    SurvivalRecipeSync.observe(server.overworld().getRecipeManager(),
                            server.registryAccess()));
            // The circuit replacement and the bronze pressure line are installed permanently in
            // the product, so both JVMs verify them in every tracking launch without any product
            // property. The retired switches must stay unset.
            CircuitReplacementTracking.requireLocalMode("server");
            Map<String, String> circuitRecipes = CircuitReplacementTracking.observe(level, "server");
            TrackingProtocol.writeProperties("circuit-recipes", circuitRecipes);
            PressureTrialTracking.requireLocalMode("server");
            Map<String, String> pressureRecipes = PressureTrialTracking.observe(level, "server");
            TrackingProtocol.writeProperties("pressure-recipes", pressureRecipes);
            // The optional phenolic trial is the only product switch a tracking launch can carry.
            // Its server publishes the baseline/per-trial recipe parameters and the removal state
            // of the stock wood+glue route; the unflagged client must observe the same manager.
            boolean phenolicTrial = PhenolicTrialTracking.expected();
            PhenolicTrialTracking.requireLocalMode(phenolicTrial, "server");
            Map<String, String> phenolicRecipes =
                    PhenolicTrialTracking.observe(level, phenolicTrial, "server");
            TrackingProtocol.writeProperties("phenolic-recipes", phenolicRecipes);
            TrackingProtocol.writeProperties("steam-exhaust",
                    ElectronicRecipeSync.steamExhaustObservation());
            TrackingProtocol.log("ASSERT circuit recipe manager mode="
                    + circuitRecipes.get("mode") + " entries=" + circuitRecipes.size()
                    + " hatchLv=" + circuitRecipes.get("heat-input.lv")
                    + " hatchMv=" + circuitRecipes.get("heat-input.mv"));
            TrackingProtocol.log("ASSERT pressure recipe manager mode="
                    + pressureRecipes.get("mode") + " entries=" + pressureRecipes.size()
                    + " handTube=" + pressureRecipes.get("hand-tube")
                    + " removedHeatTubes=" + pressureRecipes.get("removed.heatTubes")
                    + " craftingPages=" + pressureRecipes.get("count.crafting")
                    + " machinePages=" + pressureRecipes.get("count.machinePages")
                    + " lvRecipes=" + pressureRecipes.get("count.recipes")
                    + " filtered=" + pressureRecipes.get("count.removed"));
            TrackingProtocol.log("ASSERT phenolic recipe manager mode="
                    + phenolicRecipes.get("mode") + " entries=" + phenolicRecipes.size()
                    + " optional=" + phenolicRecipes.get("count.optional")
                    + " contract=" + phenolicRecipes.get("count.contract")
                    + " removed=" + phenolicRecipes.get("count.removed")
                    + " stockWoodGlue=" + phenolicRecipes.get("stock."
                    + PhenolicTrialTracking.STOCK_WOOD_GLUE));
            TrackingProtocol.log("ASSERT producer frozen unformed=true throttle="
                    + initialProducerSnapshot.get("throttle") + " burnProgress="
                    + initialProducerSnapshot.get("burnProgress") + " temperature="
                    + initialProducerSnapshot.get("temperature") + "K heat="
                    + initialProducerSnapshot.get("heatStored") + " capacity="
                    + initialProducerSnapshot.get("heatCapacity")
                    + "; native HU recipe=" + nativeRecipeId
                    + "; coal-chain native HU recipes=" + CoalRecipeSync.SPECS.size()
                    + "; wood-chain native HU recipes=" + WoodRecipeSync.SPECS.size()
                    + "; evaporation/lava native HU recipes="
                    + EvaporationLavaRecipeSync.specs().size()
                    + "; electronic native HU recipes="
                    + ElectronicRecipeSync.specs().size()
                    + " (" + ElectronicRecipeSync.processorCount()
                    + " heat_electronic_processor + " + ElectronicRecipeSync.CHEMICAL_COUNT
                    + " heat_chemical, filtered pressure fallbacks="
                    + ElectronicRecipeSync.removedCount() + ")"
                    + "; survival crafting targets=" + SurvivalRecipeSync.EXPECTED_PATHS.size()
                    + " (18 heat ports + 8 controls/items + 4 large combustors + 2 steam hatches + 9 electric heaters); "
                    + "G dust recycling absent; forward latex extractor control present"
                    + "; STEAM_EXHAUST gas 353 K registered");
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
                    mutateProducer(level);
                    ElectricHeaterTracking.disconnect(level, controller);
                    HeatDiagnosticsFixture.change(level, controller);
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
                    if (!TrackingProtocol.has("client-circuit-recipes")
                            || !TrackingProtocol.has("client-pressure-recipes")
                            || !TrackingProtocol.has("client-phenolic-recipes")) {
                        return;
                    }
                    Map<String, String> clientRecipes =
                            TrackingProtocol.readProperties("client-circuit-recipes");
                    CircuitReplacementTracking.requireMatches(
                            TrackingProtocol.readProperties("circuit-recipes"), clientRecipes);
                    Map<String, String> clientPressure =
                            TrackingProtocol.readProperties("client-pressure-recipes");
                    PressureTrialTracking.requireMatches(
                            TrackingProtocol.readProperties("pressure-recipes"), clientPressure);
                    Map<String, String> clientPhenolic =
                            TrackingProtocol.readProperties("client-phenolic-recipes");
                    PhenolicTrialTracking.requireMatches(
                            TrackingProtocol.readProperties("phenolic-recipes"), clientPhenolic);
                    TrackingProtocol.log("ASSERT connected client circuit recipe manager matches "
                            + "the server evidence map (" + clientRecipes.size() + " entries)");
                    TrackingProtocol.log("ASSERT connected client pressure recipe manager matches "
                            + "the server evidence map (" + clientPressure.size() + " entries, mode="
                            + clientPressure.get("mode") + ")");
                    TrackingProtocol.log("ASSERT connected client phenolic recipe manager matches "
                            + "the server evidence map (" + clientPhenolic.size() + " entries, mode="
                            + clientPhenolic.get("mode") + ", optional="
                            + clientPhenolic.get("count.optional") + ", stockWoodGlue="
                            + clientPhenolic.get("stock." + PhenolicTrialTracking.STOCK_WOOD_GLUE)
                            + ")");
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
        placeProducer(level);
        TrackingProtocol.write("position", controller.getX() + "," + controller.getY() + "," + controller.getZ());
    }

    /**
     * Places the real high pressure solid combustor in the tracked chunk and gives it real fuel.
     * It is frozen by unforming before the client compares, matching the "server can pause/unform
     * before compare" rule; no production value is ever written by the test.
     */
    private static void placeProducer(Level level) throws Exception {
        BlockPos origin = TrackingProtocol.producerOrigin(controller);
        var placed = ThermalChemistryRig.placeProducer((net.minecraft.server.level.ServerLevel) level, origin);
        producerController = placed.controller();
        producerOutput = placed.outputHatch().getPos();
        producerFuelBus = placed.fuelBus().getPos();
        producerUnformBlock = TrackingProtocol.producerUnformBlock(controller);
        if (!new ChunkPos(producerController).equals(new ChunkPos(controller))
                || !new ChunkPos(producerOutput).equals(new ChunkPos(controller))) {
            throw new AssertionError("Producer must share the tracked chunk: controller=" + controller
                    + " producer=" + producerController);
        }
        if (!level.getBlockState(producerUnformBlock).is(
                dev.stellarquantum.steam.PrimitiveCombustorBlocks.HIGH_PRESSURE_TANK.get())) {
            throw new AssertionError("Producer unform block must be a roof casing: " + producerUnformBlock
                    + " state=" + level.getBlockState(producerUnformBlock));
        }
        TrackingProtocol.log("ASSERT placed real high pressure solid combustor in tracked chunk="
                + new ChunkPos(producerController) + " controller=" + producerController
                + " outputHatch=" + producerOutput + " fuelBus=" + producerFuelBus
                + " outputCapacity=" + placed.outputHatch().getHeatContainer().getHeatCapacity()
                + "HU outputMaxTemp=" + placed.outputHatch().getHeatContainer().getMaxTemperature() + "K");
    }

    private static PrimitiveCombustorMachine requireProducer(Level level) {
        MetaMachine machine = MetaMachine.getMachine(level, producerController);
        if (!(machine instanceof PrimitiveCombustorMachine combustor)) {
            throw new AssertionError("Expected the high pressure solid combustor at " + producerController
                    + " but found " + machine);
        }
        return combustor;
    }

    /** Explicit pre/post snapshot; the producer is already unformed, so these values are frozen. */
    private static Map<String, String> producerSnapshot(Level level) {
        PrimitiveCombustorMachine machine = requireProducer(level);
        CompoundTag tag = ThermalChemistryRig.nbtTag((net.minecraft.server.level.ServerLevel) level, producerController);
        long temperature = requireMirror(tag, "syncedTemperature");
        long heat = requireMirror(tag, "syncedHeatStored");
        long capacity = requireMirror(tag, "syncedHeatCapacity");
        Map<String, String> values = new LinkedHashMap<>();
        values.put("formed", Boolean.toString(machine.isFormed()));
        values.put("throttle", Integer.toString(machine.getThrottle()));
        values.put("workingEnabled", Boolean.toString(machine.isWorkingEnabled()));
        values.put("burnProgress", Integer.toString(machine.getBurnProgress()));
        values.put("burnDuration", Integer.toString(machine.getBurnDuration()));
        values.put("burning", Boolean.toString(machine.isBurning()));
        values.put("temperature", Long.toString(temperature));
        values.put("heatStored", Long.toString(heat));
        values.put("heatCapacity", Long.toString(capacity));
        values.put("excessFuel", Integer.toString(machine.getExcessFuel()));
        values.put("excessProjectedHeat", Integer.toString(machine.getExcessProjectedHeat()));
        values.put("currentHeatPerTick", Integer.toString(machine.getCurrentHeatPerTick()));
        if (machine.isFormed()) {
            throw new AssertionError("Producer must be unformed before the frozen snapshot: "
                    + describeProducer(machine));
        }
        if (temperature <= PrimitiveCombustorMachine.ROOM_TEMPERATURE || heat <= 0L) {
            throw new AssertionError("Frozen producer readouts are not real heat: " + describeProducer(machine)
                    + " mirrorTemperature=" + temperature + " mirrorHeat=" + heat);
        }
        return values;
    }

    private static long requireMirror(CompoundTag tag, String key) {
        Long value = ThermalChemistryRig.findLong(tag, key);
        if (value == null) {
            throw new AssertionError("PrimitiveCombustorMachine must persist its DescSynced heat mirror '"
                    + key + "' so a real tracking client can read heat/temperature; tag=" + tag);
        }
        return value;
    }

    /**
     * Mutates the untracked source: the throttle change must apply to the next burn and must not
     * reset the already burning fuel, so burn progress/duration/temperature stay frozen exactly.
     */
    private static void mutateProducer(Level level) throws Exception {
        PrimitiveCombustorMachine machine = requireProducer(level);
        if (producerMutated) {
            throw new AssertionError("Producer was mutated twice");
        }
        machine.setThrottle(40);
        Map<String, String> changed = producerSnapshot(level);
        for (String key : new String[]{"formed", "workingEnabled", "burnProgress", "burnDuration", "burning",
                "temperature", "heatStored", "heatCapacity", "excessFuel", "excessProjectedHeat"}) {
            if (!changed.get(key).equals(initialProducerSnapshot.get(key))) {
                throw new AssertionError("Frozen producer state '" + key + "' changed while untracked: "
                        + initialProducerSnapshot.get(key) + " -> " + changed.get(key));
            }
        }
        if (changed.get("throttle").equals(initialProducerSnapshot.get("throttle"))) {
            throw new AssertionError("Producer throttle did not change while untracked");
        }
        TrackingProtocol.writeProperties("producer-changed", changed);
        producerMutated = true;
        TrackingProtocol.log("ASSERT mutated untracked producer throttle "
                + initialProducerSnapshot.get("throttle") + " -> " + changed.get("throttle")
                + " with frozen burn progress " + changed.get("burnProgress")
                + " temperature=" + changed.get("temperature") + "K heat="
                + changed.get("heatStored") + "HU epoch=" + level.getGameTime());
    }

    private static String describeProducer(PrimitiveCombustorMachine machine) {
        HeatContainer heat = machine.getHeatBank().getContainers().isEmpty()
                ? null : machine.getHeatBank().getContainers().get(0);
        return "formed=" + machine.isFormed() + " throttle=" + machine.getThrottle()
                + " workingEnabled=" + machine.isWorkingEnabled()
                + " burn=" + machine.getBurnProgress() + "/" + machine.getBurnDuration()
                + " burning=" + machine.isBurning()
                + " temperature=" + machine.getTemperature() + "K"
                + " heat=" + machine.getHeatStored() + "/" + machine.getHeatCapacity()
                + " firstBank=" + (heat == null ? "none" : heat.toString());
    }

    /** Finds the real manager acid-route native HU recipe; its id is handed to the client. */
    private static String findNativeRecipeId(Level level) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            throw new AssertionError("Native recipe inspection requires a server level");
        }
        List<GTRecipe> matches = new ArrayList<>();
        for (Recipe<?> raw : serverLevel.getRecipeManager().getRecipes()) {
            if (!(raw instanceof GTRecipe recipe)) continue;
            if (recipe.duration != 400) continue;
            if (heatOf(recipe) != 30L) continue;
            if (temperatureOf(recipe) != 673) continue;
            if (recipe.getInputEUt().getTotalEU() != 0L) continue;
            if (!fluidOutput(recipe, SteamRubberMaterials.RAW_RUBBER_WHEY.getFluid(1000))) continue;
            matches.add(recipe);
        }
        if (matches.size() != 1) {
            throw new AssertionError("The recipe manager must hold exactly one acid-route native HU recipe "
                    + "(400 ticks, 30 HU/t, 673 K, whey 1000), found " + matches.size());
        }
        return matches.get(0).id.toString();
    }

    /**
     * Verifies the twelve new coal-chain native HU recipes against the exact source declaration and
     * returns canonical server-side fingerprints keyed by recipe path. The client compares its
     * network-synced copies against these fingerprints.
     */
    private static Map<String, String> verifyCoalChainRecipes(Level level) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            throw new AssertionError("Coal-chain recipe inspection requires a server level");
        }
        Map<String, GTRecipe> recipes = new LinkedHashMap<>();
        for (Recipe<?> raw : serverLevel.getRecipeManager().getRecipes()) {
            if (raw instanceof GTRecipe recipe) recipes.put(recipe.id.toString(), recipe);
        }
        Map<String, String> fingerprints = new LinkedHashMap<>();
        for (CoalRecipeSync.Spec spec : CoalRecipeSync.SPECS) {
            GTRecipe recipe = recipes.get(CoalRecipeSync.id(spec).toString());
            if (recipe == null) {
                throw new AssertionError("The recipe manager is missing coal-chain recipe "
                        + CoalRecipeSync.id(spec));
            }
            CoalRecipeSync.requireMatches(recipe, spec, "server");
            fingerprints.put("recipe." + spec.path(), CoalRecipeSync.fingerprint(recipe));
        }
        return fingerprints;
    }

    /**
     * Verifies the ten new wood-chain native HU recipes against the exact source declaration and
     * returns canonical server-side fingerprints keyed by recipe path. The client compares its
     * network-synced copies against these fingerprints.
     */
    private static Map<String, String> verifyWoodChainRecipes(Level level) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            throw new AssertionError("Wood-chain recipe inspection requires a server level");
        }
        Map<String, GTRecipe> recipes = new LinkedHashMap<>();
        for (Recipe<?> raw : serverLevel.getRecipeManager().getRecipes()) {
            if (raw instanceof GTRecipe recipe) recipes.put(recipe.id.toString(), recipe);
        }
        Map<String, String> fingerprints = new LinkedHashMap<>();
        for (WoodRecipeSync.Spec spec : WoodRecipeSync.SPECS) {
            GTRecipe recipe = recipes.get(WoodRecipeSync.id(spec).toString());
            if (recipe == null) {
                throw new AssertionError("The recipe manager is missing wood-chain recipe "
                        + WoodRecipeSync.id(spec));
            }
            WoodRecipeSync.requireMatches(recipe, spec, "server");
            fingerprints.put("recipe." + spec.path(), WoodRecipeSync.fingerprint(recipe));
        }
        return fingerprints;
    }

    /**
     * Verifies the four new evaporation/lava native HU recipes against the exact raw manager
     * declaration and returns canonical server-side fingerprints keyed by recipe path. The client
     * compares its network-synced copies against these fingerprints. The four salt chance contents
     * are kept separate, and no converted runtime parallel or HU value is expected.
     */
    private static Map<String, String> verifyEvaporationLavaRecipes(Level level) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            throw new AssertionError("Evaporation/lava recipe inspection requires a server level");
        }
        Map<String, GTRecipe> recipes = new LinkedHashMap<>();
        for (Recipe<?> raw : serverLevel.getRecipeManager().getRecipes()) {
            if (raw instanceof GTRecipe recipe) recipes.put(recipe.id.toString(), recipe);
        }
        Map<String, String> fingerprints = new LinkedHashMap<>();
        for (EvaporationLavaRecipeSync.Spec spec : EvaporationLavaRecipeSync.specs()) {
            GTRecipe recipe = recipes.get(EvaporationLavaRecipeSync.id(spec).toString());
            if (recipe == null) {
                throw new AssertionError("The recipe manager is missing evaporation/lava recipe "
                        + EvaporationLavaRecipeSync.id(spec));
            }
            EvaporationLavaRecipeSync.requireMatches(recipe, spec, "server");
            fingerprints.put("recipe." + spec.path(), EvaporationLavaRecipeSync.fingerprint(recipe));
        }
        return fingerprints;
    }

    /**
     * Verifies the nine new electronic-chain native HU recipes (eight heat_electronic_processor and
     * one heat_chemical board recipe) against the exact raw manager declaration and returns
     * canonical server-side fingerprints keyed by recipe path. The client compares its
     * network-synced copies against these fingerprints and against the same independent fixture.
     * The processor map must hold exactly its eight recipes; no world machine is added or driven.
     */
    private static Map<String, String> verifyElectronicRecipes(Level level) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            throw new AssertionError("Electronic recipe inspection requires a server level");
        }
        ElectronicRecipeSync.requireExpectedFixtureCount();
        ElectronicRecipeSync.requirePressureRemovalVisible(serverLevel.getRecipeManager(),
                "server");
        Map<String, GTRecipe> recipes = new LinkedHashMap<>();
        int processorRecipes = 0;
        for (Recipe<?> raw : serverLevel.getRecipeManager().getRecipes()) {
            if (raw instanceof GTRecipe recipe) {
                recipes.put(recipe.id.toString(), recipe);
                if (ElectronicRecipeSync.isProcessor(recipe)) processorRecipes++;
            }
        }
        if (processorRecipes != ElectronicRecipeSync.processorCount()) {
            throw new AssertionError("The recipe manager must hold exactly "
                    + ElectronicRecipeSync.processorCount()
                    + " heat_electronic_processor recipes, found " + processorRecipes);
        }
        Map<String, String> fingerprints = new LinkedHashMap<>();
        for (ElectronicRecipeSync.Spec spec : ElectronicRecipeSync.specs()) {
            GTRecipe recipe = recipes.get(ElectronicRecipeSync.id(spec).toString());
            if (recipe == null) {
                throw new AssertionError("The recipe manager is missing electronic recipe "
                        + ElectronicRecipeSync.id(spec));
            }
            ElectronicRecipeSync.requireMatches(recipe, spec, "server");
            fingerprints.put("recipe." + spec.path(), ElectronicRecipeSync.fingerprint(recipe));
        }
        if (fingerprints.size() != ElectronicRecipeSync.expectedCount()) {
            throw new AssertionError("The electronic server observation must publish exactly "
                    + ElectronicRecipeSync.expectedCount() + " fingerprints, found "
                    + fingerprints.size());
        }
        return fingerprints;
    }

    private static long heatOf(GTRecipe recipe) {
        long total = 0L;
        for (var content : recipe.getTickInputContents(HeatRecipeCapability.CAP)) {
            Long amount = HeatRecipeCapability.CAP.of(content.content);
            if (amount != null) total += amount;
        }
        return total;
    }

    private static int temperatureOf(GTRecipe recipe) {
        int required = -1;
        for (RecipeCondition<?> condition : recipe.conditions) {
            if (condition instanceof TemperatureCondition temperature) {
                required = Math.max(required, temperature.getMinKelvin());
            }
        }
        return required;
    }

    private static boolean fluidOutput(GTRecipe recipe, net.minecraftforge.fluids.FluidStack wanted) {
        for (var content : recipe.getOutputContents(FluidRecipeCapability.CAP)) {
            var ingredient = FluidRecipeCapability.CAP.of(content.content);
            for (var stack : ingredient.getStacks()) {
                if (stack.isFluidStackIdentical(wanted)) return true;
            }
        }
        return false;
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
