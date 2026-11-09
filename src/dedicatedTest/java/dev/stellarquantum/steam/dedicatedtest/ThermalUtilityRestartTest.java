package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockfluid.BedrockFluidVeinSavedData;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockfluid.FluidVeinWorldEntry;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBedrockFluids;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.CoalCombustorMachine;
import dev.stellarquantum.steam.HeatFluidDrillMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.HeatSteamBoilerMachine;
import dev.stellarquantum.steam.PrimitiveCombustorMachine;
import dev.stellarquantum.steam.PrimitiveCombustorProfile;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.SteamBoilerMath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.fml.common.Mod;

import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Real two-JVM restart acceptance of the two final utility controllers: the heat steam boiler and
 * the giant heat fluid drill.
 *
 * <p>Neither controller is a GTM {@code RecipeLogic} machine, so neither can lean on the
 * Workable-based restart suites. The boiler is a custom 100-tick cycle controller and the drill is
 * a custom 20-tick bedrock-fluid controller. Both pairs follow the proven
 * {@link EvaporationLavaRestartTest} lifecycle: four real JVMs on two isolated worlds, the first
 * JVM preheats a <strong>real</strong> source with real coal before the consumer exists, forms the
 * shipped production blueprint, runs the controller and halts at a mid-cycle working tick; the
 * second JVM verifies the persisted block-entity NBT, the shared heat containers and the
 * per-controller counters before its first machine tick, allows only the bounded asynchronous
 * multiblock reformation, then continues the exact saved cycle and holds it for forty ticks.</p>
 *
 * <p><strong>Boiler pair.</strong> A real high pressure solid combustor (origin {@code (2,5,5)})
 * burns 16 real coal and is preheated to its 873 K ceiling through its MV east output hatch before
 * the shipped {@code heat_steam_boiler.nbt} is placed at {@code (5,5,5)}; the source east face
 * touches the consumer west face and the boiler heat input hatch is the production
 * {@code (0,1,1)} west cell, upgraded to MV. The boiler gets 5,000 mB real water and both output
 * hatches are deliberately filled to capacity, so every generated mB is really vented. The internal
 * temperature warms naturally {@code 0 -> 873 K}; the save is taken inside a cycle at progress
 * {@code 20..40} once the internal temperature is 873 K and both the water and the fractional-HU
 * credits are non-zero. The heat credit is an arbitrary {@code 1..199} carry, not a fixed 100:
 * full 873 K working steps alternate source offset residues and the cycle cooling moves that
 * offset, so an exact 200 HU boundary is neither guaranteed nor required. The second JVM
 * finishes exactly the saved cycle, then disables the boiler immediately and holds it forty ticks.
 * The startup mB is never counted in the 160:1 water ledger and is never redrained by a reload; the
 * fractional credits persist unscaled; and the generated/stored/vented, water and 1/200 HU ledgers
 * are all exact. Real source generation is checked from the combined source+boiler heat stores,
 * with the full-store saturation explicitly bounded.</p>
 *
 * <p><strong>Drill pair.</strong> One real lead coal combustor (origin {@code (7,1,6)} relative to
 * the drill) burns a single real coal and is preheated to 673 K / 2,048 HU <em>before</em> the giant
 * {@code heat_fluid_drill.nbt} is placed at {@code (0,5,0)}. Ordinary coal sources export upwards,
 * so the shipped west-facing heat port {@code (5,7,8)} is restored to steel casing and the fresh LV
 * heat input hatch sits at {@code (7,2,6)} facing down, directly above the source in a source
 * {@code any()} cell that the blueprint never writes. The native {@code BedrockFluidVeinSavedData}
 * OIL entry (yield 200, 100,000 operations) is installed at the real controller chunk before the
 * controller can acquire it. The save is taken at progress {@code 7..10}; the second JVM compares
 * the source, the drill, the shared bank and the actual saved-data vein before its first machine
 * tick, completes the operation (20 total working ticks, 640 HU, 200 mB oil, 99,999 operations),
 * disables the drill immediately and holds it forty ticks. The source generation oracle comes from
 * the real combustor tick law and the observed offset timer, never from a guessed constant; the
 * positive accepted generation is required over the completed operation because the first eight
 * working ticks can legitimately precede the next tenth offset tick.</p>
 */
@Mod.EventBusSubscriber(modid = "stellar_quantum_steam")
public final class ThermalUtilityRestartTest {

    private static final String SCENARIO = System.getProperty("sq.test.scenario", "");

    private enum Kind {
        BOILER("heat-steam-boiler-restart"),
        DRILL("heat-fluid-drill-restart");

        final String prefix;

        Kind(String prefix) {
            this.prefix = prefix;
        }

        static Kind fromScenario(String scenario) {
            for (Kind kind : values()) {
                if (scenario.equals(kind.prefix + "-save") || scenario.equals(kind.prefix + "-resume")) {
                    return kind;
                }
            }
            return null;
        }

        boolean save() {
            return SCENARIO.equals(prefix + "-save");
        }
    }

    private static final Kind CASE = Kind.fromScenario(SCENARIO);
    private static final boolean ENABLED = CASE != null;

    private static final int MAX_TICKS = 8000;
    private static final int HOLD_TICKS = 40;
    private static final int MAX_RESUME_STARTUP_TICKS = 200;

    // Boiler contract.
    private static final BlockPos BOILER_ORIGIN = new BlockPos(5, 5, 5);
    private static final BlockPos BOILER_SOURCE_ORIGIN = new BlockPos(2, 5, 5);
    private static final BlockPos BOILER_CONTROLLER_LOCAL = new BlockPos(1, 0, 0);
    private static final BlockPos BOILER_HEAT_LOCAL = new BlockPos(0, 1, 1);
    private static final BlockPos BOILER_WATER_LOCAL = new BlockPos(1, 1, 0);
    private static final BlockPos BOILER_OUTPUT_EAST_LOCAL = new BlockPos(2, 1, 1);
    private static final BlockPos BOILER_OUTPUT_SOUTH_LOCAL = new BlockPos(1, 1, 2);
    private static final int BOILER_SIZE = 3;
    private static final int BOILER_WATER = 5000;
    private static final int BOILER_COAL = 16;
    private static final int BOILER_SAVE_MIN_PROGRESS = 20;
    private static final int BOILER_SAVE_MAX_PROGRESS = 40;

    // Drill contract.
    private static final BlockPos DRILL_ORIGIN = new BlockPos(0, 5, 0);
    private static final int DRILL_SIZE_X = 15;
    private static final int DRILL_SIZE_Y = 16;
    private static final int DRILL_SIZE_Z = 15;
    private static final BlockPos DRILL_CONTROLLER_LOCAL = new BlockPos(7, 7, 0);
    private static final BlockPos DRILL_SHIPPED_HEAT_LOCAL = new BlockPos(5, 7, 8);
    private static final BlockPos DRILL_NATURAL_HEAT_LOCAL = new BlockPos(7, 2, 6);
    private static final BlockPos DRILL_OUTPUT_LOCAL = new BlockPos(9, 7, 8);
    private static final BlockPos DRILL_SOURCE_LOCAL = new BlockPos(7, 1, 6);
    private static final int DRILL_SAVE_PROGRESS = 8;
    private static final int DRILL_COAL = 1;
    private static final int DRILL_OPERATION_TICKS = HeatFluidDrillMachine.MAX_PROGRESS;
    private static final int DRILL_HEAT_PER_TICK = HeatFluidDrillMachine.HEAT_PER_TICK;
    private static final int DRILL_YIELD = 200;
    private static final int DRILL_OPERATIONS = 100_000;

    private static final Properties BEFORE = new Properties();
    private static final StringBuilder LOG = new StringBuilder();
    private static final Map<String, BlockPos> RECORDED = new LinkedHashMap<>();

    private static final String[] NBT_KEYS = {
            "heatStored", "temperature", "burnProgress", "burnDuration", "burning", "fuelBurnTimeLeft",
            "fuelMaxBurnTime", "cooldownTicks", "cycleProgress", "ratedSteam", "throttle", "waterCredit",
            "heatCredit", "boilerTemperature", "workingEnabled", "progressTime", "inventoryFull",
            "length", "width", "height", "startedCycles", "totalStartupWater", "totalSteamGenerated",
            "totalSteamStored", "totalSteamVented", "totalProcessWater", "totalHeatConsumed"
    };

    private static boolean initialized, finished;
    private static int ticks, stable;
    private static String phase = "startup";

    // Positions shared by save and resume.
    private static BlockPos sourceControllerPos, sourceHatchPos, sourceFuelPos;
    private static BlockPos consumerControllerPos, consumerHeatPos;
    private static List<BlockPos> fluidInputPositions = List.of();
    private static List<BlockPos> fluidOutputPositions = List.of();
    private static int drillChunkX, drillChunkZ;

    // ---------------------------------------------------------------- boiler state
    private static boolean boilerCoalFed, boilerInstalled, boilerFilled, boilerCycleStarted, saved;
    private static int boilerSaveProgress;
    private static long previousGameTime, previousSourceHeat, previousConsumerHeat, previousWater;
    private static int previousSourceTemp, previousConsumerTemp, previousInternal, previousProgress,
            previousRatedSteam, previousFuelCount, previousWaterCredit, previousHeatCredit,
            previousSourceBurnProgress, previousSourceBurnDuration, resumeStartupTicks, savedProgress,
            resumeAdvanceTicks;
    private static boolean previousSourceFormed, previousSourceBurning, resumeAdvanceSeen,
            boilerCycleCompletedThisTick, completed, ledgerActive;
    private static long previousStartedCycles, previousStartupWater, previousTotalGenerated,
            previousTotalStored, previousTotalVented, previousTotalProcessWater, previousTotalHeat,
            currentSourceNominal, ledgerHeatUnits, ledgerNominal, ledgerAccepted, ledgerConsumed,
            ledgerTicks, stableStartedCycles, stableStartupWater, stableTotalGenerated,
            stableTotalStored, stableTotalVented, stableTotalProcessWater, stableTotalHeat;
    private static int stableWater, stableOutputTotal, stableWaterCredit, stableHeatCredit,
            stableBoilerInternal;
    private static int boilerOutputCapacity;

    // ---------------------------------------------------------------- drill state
    private static boolean drillCoalFed, drillPreheated, drillInstalled, drillLedgerActive,
            drillCompleted, drillSaved;
    private static int drillOutputCapacity, drillStable;
    private static long drillPreviousGameTime, drillPreviousSourceHeat, drillPreviousDrillHeat,
            drillPreviousOffset, drillLedgerGeneration, drillLedgerNominal, drillLedgerConsumed,
            drillGenerationAtWorkStart = -1L;
    private static int drillPreviousProgress, drillPreviousFuelLeft, drillPreviousFuelMax,
            drillPreviousSourceTemp, drillPreviousOutput, drillPreviousOperations,
            drillSavedProgress, drillArmedProgress, drillResumedWorkTicks, drillResumeStartupTicks;
    private static boolean drillPreviousBurning, drillResumeAdvanceSeen,
            drillOffsetBaselinePending;
    private static long drillStableOutput;
    private static int drillStableOperations, drillStableProgress;

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (finished || !ENABLED) return;
        MinecraftServer server = event.getServer();
        try {
            if (server == null) return;
            require(server.isDedicatedServer(), "Thermal utility restart requires a dedicated server");
            ServerLevel level = server.overworld();
            if (CASE == Kind.BOILER) {
                if (CASE.save()) {
                    if (event.phase != TickEvent.Phase.END) return;
                    boilerSaveTick(server, level);
                } else if (event.phase == TickEvent.Phase.START) {
                    if (!initialized) boilerResumeStart(level);
                } else {
                    boilerResumeEnd(server, level);
                }
            } else {
                if (CASE.save()) {
                    if (event.phase != TickEvent.Phase.END) return;
                    drillSaveTick(server, level);
                } else if (event.phase == TickEvent.Phase.START) {
                    if (!initialized) drillResumeStart(level);
                } else {
                    drillResumeEnd(server, level);
                }
            }
        } catch (Throwable failure) {
            complete(server, false, "scenario=" + SCENARIO + " phase=" + phase + " ticks=" + ticks + ": "
                    + failure + "\n" + stackTrace(failure));
        }
    }

    // ================================================================ BOILER: first JVM

    private static void boilerSaveTick(MinecraftServer server, ServerLevel level) {
        timeout("while preheating the real boiler source and running the saved cycle");
        if (!initialized) {
            phase = "place boiler source";
            level.setChunkForced(0, 0, true);
            level.getChunk(0, 0);
            clearArea(level, BOILER_SOURCE_ORIGIN, BOILER_SOURCE_ORIGIN.offset(2, 3, 2));
            clearArea(level, BOILER_ORIGIN, BOILER_ORIGIN.offset(BOILER_SIZE - 1, BOILER_SIZE - 1,
                    BOILER_SIZE - 1));
            requireWholeBounds(level, "boiler", BOILER_SOURCE_ORIGIN,
                    BOILER_ORIGIN.offset(BOILER_SIZE - 1, 3, BOILER_SIZE - 1));
            require(!boxesOverlap(BOILER_SOURCE_ORIGIN, BOILER_SOURCE_ORIGIN.offset(2, 3, 2),
                            BOILER_ORIGIN, BOILER_ORIGIN.offset(BOILER_SIZE - 1, BOILER_SIZE - 1,
                                    BOILER_SIZE - 1)),
                    "The boiler source and consumer must only touch; their boxes must not overlap");

            ThermalChemistryRig.Producer producer =
                    ThermalChemistryRig.placeSideProducer(level, BOILER_SOURCE_ORIGIN);
            sourceControllerPos = producer.controller();
            sourceHatchPos = producer.outputHatch().getPos();
            sourceFuelPos = producer.fuelBus().getPos();
            require(sourceHatchPos.equals(BOILER_SOURCE_ORIGIN.offset(2, 1, 1)),
                    "Boiler source east output hatch must be at origin(2,1,1), found " + sourceHatchPos);
            require(producer.outputHatch().getFrontFacing() == Direction.EAST,
                    "Boiler source output hatch must face east, found "
                            + producer.outputHatch().getFrontFacing());
            require(producer.machine().getProfile() == PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID,
                    "Boiler source profile changed: " + producer.machine().getProfile());
            LOG.append("Placed real high pressure solid source controller=").append(sourceControllerPos)
                    .append(" outputHatch=").append(sourceHatchPos)
                    .append(" fuelBus=").append(sourceFuelPos).append('\n');
            initialized = true;
            return;
        }

        PrimitiveCombustorMachine source = boilerSource(level);
        if (source == null || !source.isFormed()) return;

        if (!boilerCoalFed) {
            phase = "feed boiler source coal";
            ItemStack remainder = boilerFuelBus(level).getInventory().insertItemInternal(0,
                    new ItemStack(Items.COAL, BOILER_COAL), false);
            require(remainder.isEmpty(), "Could not insert exactly " + BOILER_COAL + " real coal, remainder "
                    + remainder);
            require(ThermalChemistryRig.countAllItems(boilerFuelBus(level)) == BOILER_COAL,
                    "Boiler source fuel bus must hold exactly " + BOILER_COAL + " coal: "
                            + ThermalChemistryRig.inventory(boilerFuelBus(level)));
            boilerCoalFed = true;
            LOG.append("Inserted ").append(BOILER_COAL)
                    .append(" real coal; waiting for the natural 873 K preheat\n");
            return;
        }

        if (!boilerInstalled) {
            phase = "preheat boiler source";
            if (source.isBurning()
                    && source.getTemperature() == PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID.maxTemperature()
                    && source.getTemperature() >= 873
                    && source.getHeatStored() == source.getHeatCapacity()) {
                installBoiler(level);
                boilerInstalled = true;
                LOG.append("Source preheated to ").append(source.getTemperature()).append(" K with ")
                        .append(source.getHeatStored()).append('/')
                        .append(source.getHeatCapacity()).append(" HU; boiler installed\n");
            }
            return;
        }

        HeatSteamBoilerMachine boiler = boilerMachine(level);
        if (boiler == null || !boiler.isFormed()) return;

        if (!boilerFilled) {
            phase = "load boiler water and fill outputs";
            fillBoilerInputs(level);
            fillBoilerOutputs(level);
            startBoilerLedger(level, source, boiler);
            boilerFilled = true;
            LOG.append("Loaded ").append(BOILER_WATER)
                    .append(" mB real water and filled both real output hatches to capacity\n");
            return;
        }

        phase = "run boiler cycle";
        observeBoilerTick(level, source, boiler, false);
        if (!boilerCycleStarted && boiler.getProgressTime() > 0) boilerCycleStarted = true;

        if (boilerCycleStarted && !saved) {
            int progress = boiler.getProgressTime();
            int heatCredit = boiler.getHeatCredit();
            int waterCredit = boiler.getWaterCredit();
            if (boiler.getBoilerTemperature() == 873
                    && progress >= BOILER_SAVE_MIN_PROGRESS && progress <= BOILER_SAVE_MAX_PROGRESS
                    && waterCredit > 0 && waterCredit < SteamBoilerMath.STEAM_PER_WATER
                    && heatCredit > 0 && heatCredit < 200) {
                captureBoilerSave(level, source, boiler);
                saved = true;
                complete(server, true, "Normal halt of the real heat steam boiler cycle at progress "
                        + progress + '/' + SteamBoilerMath.CYCLE_TICKS + " with internal 873 K and "
                        + "fractional credits water=" + boiler.getWaterCredit() + " heat="
                        + boiler.getHeatCredit() + "; launcher must verify the saved world and the "
                        + "second JVM");
            }
        }
    }

    private static void installBoiler(ServerLevel level) {
        clearArea(level, BOILER_ORIGIN, BOILER_ORIGIN.offset(BOILER_SIZE - 1, BOILER_SIZE - 1,
                BOILER_SIZE - 1));
        var template = level.getServer().getStructureManager().getOrCreate(
                ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", "heat_steam_boiler"));
        var size = template.getSize();
        require(size.getX() == BOILER_SIZE && size.getY() == BOILER_SIZE && size.getZ() == BOILER_SIZE,
                "Real heat_steam_boiler template is missing or not 3x3x3: " + size);
        require(template.placeInWorld(level, BOILER_ORIGIN, BOILER_ORIGIN,
                        new StructurePlaceSettings(), level.random, 3),
                "Could not place the real heat_steam_boiler template at " + BOILER_ORIGIN);

        BlockPos controller = null;
        BlockPos heat = null;
        List<BlockPos> inputs = new ArrayList<>();
        List<BlockPos> outputs = new ArrayList<>();
        for (BlockPos position : BlockPos.betweenClosed(BOILER_ORIGIN, BOILER_ORIGIN.offset(
                BOILER_SIZE - 1, BOILER_SIZE - 1, BOILER_SIZE - 1))) {
            BlockPos pos = position.immutable();
            MetaMachine meta = MetaMachine.getMachine(level, pos);
            if (meta instanceof HeatSteamBoilerMachine) {
                controller = pos;
            } else if (meta instanceof HeatHatchMachine hatch && !hatch.isExport) {
                heat = pos;
            } else if (meta instanceof FluidHatchPartMachine hatch) {
                if (hatch.tank.getHandlerIO().support(com.gregtechceu.gtceu.api.capability.recipe.IO.IN)) {
                    inputs.add(pos);
                }
                if (hatch.tank.getHandlerIO().support(com.gregtechceu.gtceu.api.capability.recipe.IO.OUT)) {
                    outputs.add(pos);
                }
            }
        }
        require(controller != null, "heat_steam_boiler blueprint is missing its controller");
        require(heat != null, "heat_steam_boiler blueprint is missing its heat input hatch");
        require(controller.equals(BOILER_ORIGIN.offset(BOILER_CONTROLLER_LOCAL)),
                "Boiler controller must be at origin" + BOILER_CONTROLLER_LOCAL + ", found " + controller);
        require(heat.equals(BOILER_ORIGIN.offset(BOILER_HEAT_LOCAL)),
                "Boiler heat input must be at origin" + BOILER_HEAT_LOCAL + ", found " + heat);
        require(inputs.size() == 1, "Boiler must expose exactly one fluid input hatch, found " + inputs);
        require(outputs.size() == 2, "Boiler must expose exactly two fluid output hatches, found " + outputs);
        require(inputs.get(0).equals(BOILER_ORIGIN.offset(BOILER_WATER_LOCAL)),
                "Boiler water input must be at origin" + BOILER_WATER_LOCAL + ", found " + inputs);
        List<BlockPos> expectedOutputs = List.of(BOILER_ORIGIN.offset(BOILER_OUTPUT_EAST_LOCAL),
                BOILER_ORIGIN.offset(BOILER_OUTPUT_SOUTH_LOCAL));
        require(outputs.containsAll(expectedOutputs) && expectedOutputs.containsAll(outputs),
                "Boiler outputs must be the shipped east/south hatches, found " + outputs);

        Direction authored = facingOf(level, heat);
        require(authored == Direction.WEST,
                "Boiler authored heat input facing must stay west, found " + authored);
        level.setBlockAndUpdate(heat, ThermalChemistryRig.facing(
                ThermalMachines.HEAT_INPUT_HATCH[GTValues.MV].getBlock(), authored));
        HeatHatchMachine heatInput = ThermalChemistryRig.machine(level, heat, HeatHatchMachine.class);
        require(!heatInput.isExport, "Boiler heat port must be an input hatch");
        require(heatInput.getHeatContainer().getMaxTemperature() == 873,
                "Boiler MV heat input must accept 873 K, found "
                        + heatInput.getHeatContainer().getMaxTemperature() + " K");

        consumerControllerPos = controller;
        consumerHeatPos = heat;
        fluidInputPositions = List.copyOf(inputs);
        fluidOutputPositions = List.copyOf(outputs);
        LOG.append("Boiler template at ").append(BOILER_ORIGIN)
                .append(" controller=").append(controller)
                .append(" heat=").append(heat).append(" facing=").append(authored)
                .append(" inputs=").append(inputs).append(" outputs=").append(outputs).append('\n');
    }

    private static void fillBoilerInputs(ServerLevel level) {
        FluidStack wanted = new FluidStack(Fluids.WATER, BOILER_WATER);
        int filled = 0;
        for (BlockPos pos : fluidInputPositions) {
            FluidHatchPartMachine hatch = ThermalChemistryRig.machine(level, pos,
                    FluidHatchPartMachine.class);
            if (filled >= wanted.getAmount()) break;
            FluidStack request = wanted.copy();
            request.setAmount(wanted.getAmount() - filled);
            filled += hatch.tank.fillInternal(request, FluidAction.EXECUTE);
        }
        require(filled == BOILER_WATER, "Boiler water input must accept exactly " + BOILER_WATER
                + " mB, accepted " + filled);
        require(waterTotal(level) == BOILER_WATER, "Boiler water input must hold exactly "
                + BOILER_WATER + " mB, found " + waterTotal(level));
    }

    private static void fillBoilerOutputs(ServerLevel level) {
        boilerOutputCapacity = 0;
        int sum = 0;
        for (BlockPos pos : fluidOutputPositions) {
            FluidHatchPartMachine hatch = ThermalChemistryRig.machine(level, pos,
                    FluidHatchPartMachine.class);
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                int capacity = hatch.tank.getTankCapacity(tank);
                int accepted = hatch.tank.fillInternal(
                        new FluidStack(GTMaterials.Steam.getFluid(), capacity), FluidAction.EXECUTE);
                require(accepted == capacity, "Boiler output hatch at " + pos + " must accept its full "
                        + capacity + " mB charge, accepted " + accepted);
                boilerOutputCapacity += capacity;
                sum += capacity;
            }
        }
        require(sum > 0, "Boiler output capacity must be positive");
        require(outputTotal(level) == boilerOutputCapacity,
                "Boiler output hatches must be deliberately full: " + outputTotal(level) + '/'
                        + boilerOutputCapacity);
    }

    private static void startBoilerLedger(ServerLevel level, PrimitiveCombustorMachine source,
                                          HeatSteamBoilerMachine boiler) {
        require(boiler.isFormed(), "The boiler must be formed before its ledger starts");
        require(boiler.getProgressTime() == 0, "The boiler must not have started a cycle before water: "
                + boiler.getProgressTime());
        require(boiler.getTotalSteamGenerated() == 0L && boiler.getTotalSteamVented() == 0L
                        && boiler.getTotalProcessWater() == 0L && boiler.getTotalHeatConsumed() == 0L
                        && boiler.getStartedCycles() == 0L,
                "The fresh boiler must start with empty totals");
        previousGameTime = level.getGameTime();
        previousSourceHeat = sourceHatch(level).getHeatContainer().getHeatStored();
        previousConsumerHeat = heatHatch(level, consumerHeatPos).getHeatContainer().getHeatStored();
        previousSourceTemp = sourceHatch(level).getHeatContainer().getTemperature();
        previousConsumerTemp = heatHatch(level, consumerHeatPos).getHeatContainer().getTemperature();
        previousInternal = boiler.getBoilerTemperature();
        previousProgress = 0;
        previousRatedSteam = boiler.getRatedSteam();
        previousSourceFormed = source.isFormed();
        previousSourceBurning = source.isBurning();
        previousSourceBurnProgress = source.getBurnProgress();
        previousSourceBurnDuration = source.getBurnDuration();
        previousFuelCount = ThermalChemistryRig.countAllItems(boilerFuelBus(level));
        previousWater = waterTotal(level);
        previousWaterCredit = boiler.getWaterCredit();
        previousHeatCredit = boiler.getHeatCredit();
        previousStartedCycles = 0L;
        previousStartupWater = 0L;
        previousTotalGenerated = 0L;
        previousTotalStored = 0L;
        previousTotalVented = 0L;
        previousTotalProcessWater = 0L;
        previousTotalHeat = 0L;
        currentSourceNominal = source.getCurrentHeatPerTick();
        ledgerHeatUnits = 0L;
        ledgerNominal = 0L;
        ledgerAccepted = 0L;
        ledgerConsumed = 0L;
        ledgerTicks = 0L;
        ledgerActive = true;
        LOG.append("Boiler heat ledger baseline: source=").append(previousSourceHeat).append("HU/")
                .append(previousSourceTemp).append("K hatch=").append(previousConsumerHeat).append("HU/")
                .append(previousConsumerTemp).append("K gameTime=").append(previousGameTime)
                .append(" water=").append(previousWater).append('\n');
    }

    private static void observeBoilerTick(ServerLevel level, PrimitiveCombustorMachine source,
                                          HeatSteamBoilerMachine boiler, boolean resume) {
        require(ledgerActive, "Boiler ledger observed before its baseline");
        HeatContainer sourceHeat = sourceHatch(level).getHeatContainer();
        HeatContainer boilerHeat = heatHatch(level, consumerHeatPos).getHeatContainer();

        long sourceNow = sourceHeat.getHeatStored();
        long boilerNow = boilerHeat.getHeatStored();
        long gameTime = level.getGameTime();
        int sourceTemp = sourceHeat.getTemperature();
        boolean sourceFormed = source.isFormed();
        boolean sourceBurning = source.isBurning();
        int sourceBurnProgress = source.getBurnProgress();
        int sourceBurnDuration = source.getBurnDuration();
        int fuelCount = ThermalChemistryRig.countAllItems(boilerFuelBus(level));
        int internal = boiler.getBoilerTemperature();
        int progress = boiler.getProgressTime();
        int waterCredit = boiler.getWaterCredit();
        int heatCredit = boiler.getHeatCredit();
        int water = waterTotal(level);
        long startedCycles = boiler.getStartedCycles();
        long startupWater = boiler.getTotalStartupWater();
        long totalGenerated = boiler.getTotalSteamGenerated();
        long totalStored = boiler.getTotalSteamStored();
        long totalVented = boiler.getTotalSteamVented();
        long totalProcessWater = boiler.getTotalProcessWater();
        long totalHeat = boiler.getTotalHeatConsumed();
        currentSourceNominal = source.getCurrentHeatPerTick();

        require(gameTime == previousGameTime + 1L,
                "The boiler ledger lost a world epoch: gameTime " + previousGameTime + " -> " + gameTime);
        require(fuelCount <= previousFuelCount,
                "Boiler source fuel stack grew without an external insert: " + previousFuelCount
                        + " -> " + fuelCount);

        long generatedDelta = totalGenerated - previousTotalGenerated;
        long storedDelta = totalStored - previousTotalStored;
        long ventedDelta = totalVented - previousTotalVented;
        long processDelta = totalProcessWater - previousTotalProcessWater;
        long heatDelta = totalHeat - previousTotalHeat;
        long startupDelta = startupWater - previousStartupWater;
        require(generatedDelta >= 0L && storedDelta >= 0L && ventedDelta >= 0L
                        && processDelta >= 0L && heatDelta >= 0L && startupDelta >= 0L,
                "Boiler counters went backwards: generated=" + generatedDelta + " stored=" + storedDelta
                        + " vented=" + ventedDelta + " process=" + processDelta + " heat=" + heatDelta
                        + " startup=" + startupDelta);
        require(startupWater == startedCycles,
                "The startup water must be exactly one mB per started cycle: startup=" + startupWater
                        + " cycles=" + startedCycles);
        require(water == previousWater - startupDelta - processDelta,
                "Boiler water balance broken: previous=" + previousWater + " now=" + water
                        + " startupDelta=" + startupDelta + " processDelta=" + processDelta);
        require(waterCredit == Math.floorMod(waterCredit, SteamBoilerMath.STEAM_PER_WATER)
                        && heatCredit >= 0 && heatCredit < 200,
                "Boiler credits must persist unscaled: water=" + waterCredit + " heat=" + heatCredit);

        if (generatedDelta > 0L) {
            require(previousConsumerTemp > 0,
                    "The boiler heat hatch temperature must be positive while generating");
            require(previousRatedSteam > 0,
                    "The boiler must have latched a positive rated steam before a generating tick: "
                            + previousRatedSteam + ": " + describeBoiler(level, source, boiler));
            // The runtime latches ratedSteam at cycle start and clears it after the last work tick,
            // so the pre-tick value is the only correct rate for this tick's prediction.
            long theoretical = Math.max(0L, Math.min(Integer.MAX_VALUE,
                    (long) previousRatedSteam * previousInternal / previousConsumerTemp));
            require(generatedDelta <= theoretical,
                    "The boiler generated " + generatedDelta + " steam, above the independent "
                            + "theoretical " + theoretical + " from rated " + previousRatedSteam
                            + " at internal " + previousInternal + '/' + previousConsumerTemp);
            require(generatedDelta == storedDelta + ventedDelta,
                    "Boiler generated " + generatedDelta + " mB but stored+vented="
                            + (storedDelta + ventedDelta));
            require(processDelta * SteamBoilerMath.STEAM_PER_WATER
                            == generatedDelta + waterCredit - previousWaterCredit,
                    "Boiler 160:1 water ledger broken: process=" + processDelta + " generated="
                            + generatedDelta + " waterCredit " + previousWaterCredit + " -> " + waterCredit);
            int numerator = SteamBoilerMath.heatRatioNumerator(previousInternal);
            require(heatDelta * 200L == (long) generatedDelta * numerator
                            + heatCredit - previousHeatCredit,
                    "Boiler 1/200 HU ledger broken: heat=" + heatDelta + " generated=" + generatedDelta
                            + " numerator=" + numerator + " heatCredit " + previousHeatCredit + " -> "
                            + heatCredit);
            long expectedCharge = Math.max(0L,
                    ((long) generatedDelta * numerator - previousHeatCredit + 199L) / 200L);
            require(heatDelta == expectedCharge,
                    "The boiler HU debit " + heatDelta + " is not the independent 1/200 plan of "
                            + generatedDelta + " steam at numerator " + numerator + " with credit "
                            + previousHeatCredit + ": expected " + expectedCharge);
            int expectedWater = SteamBoilerMath.planWater(Math.toIntExact(generatedDelta),
                    previousWaterCredit).amount();
            require(processDelta == expectedWater,
                    "The boiler water debit " + processDelta + " is not the independent 160:1 plan of "
                            + generatedDelta + " steam with credit " + previousWaterCredit
                            + ": expected " + expectedWater);
            ledgerHeatUnits += (long) generatedDelta * numerator;
        } else {
            require(storedDelta == 0L && ventedDelta == 0L && processDelta == 0L && heatDelta == 0L
                            && waterCredit == previousWaterCredit && heatCredit == previousHeatCredit,
                    "Boiler counters changed on a non-generating tick: stored=" + storedDelta
                            + " vented=" + ventedDelta + " process=" + processDelta + " heat=" + heatDelta);
        }

        long nominal = 0L;
        if (previousSourceFormed && previousSourceBurning && previousSourceBurnProgress > 0
                && previousSourceBurnDuration > 0) {
            long factor = Math.max((long) previousSourceTemp
                    / source.getProfile().maxTemperature(), 1L);
            nominal = currentSourceNominal * factor;
        }
        long delta = (sourceNow - previousSourceHeat) + (boilerNow - previousConsumerHeat);
        // A GTM asynchronous re-check can invalidate either multiblock for a tick. Only a source
        // that is formed both before and after the tick has a deterministic tick law; a transition
        // tick is not used to weaken the natural-source or persisted-credit ledgers.
        if (previousSourceFormed && sourceFormed) {
            if (nominal > 0L) {
                long accepted = delta + heatDelta;
                require(accepted >= 0L && accepted <= nominal,
                        "The boiler source ledger implies " + accepted + " HU accepted in one tick, "
                                + "outside 0.." + nominal + " (delta=" + delta + " demand=" + heatDelta
                                + "): " + describeBoiler(level, source, boiler));
                long room = sourceHeat.getHeatCapacity() - previousSourceHeat;
                if (room >= nominal) {
                    require(accepted == nominal,
                            "The boiler source had room for its full " + nominal
                                    + " HU nominal generation, but accepted " + accepted
                                    + " (delta=" + delta + " demand=" + heatDelta + "): "
                                    + describeBoiler(level, source, boiler));
                }
                ledgerAccepted += accepted;
                ledgerNominal += nominal;
            } else {
                require(delta == -heatDelta,
                        "A non-generating boiler source tick must change the combined heat stores only "
                                + "by the real " + (-heatDelta) + " HU demand, but changed " + delta);
            }
        }
        ledgerConsumed += heatDelta;

        boolean advanced = progress == previousProgress + 1;
        boolean completedNow = previousProgress == SteamBoilerMath.CYCLE_TICKS && progress == 0;
        boolean startedNow = previousProgress == 0 && progress == 1;
        boolean startupStall = progress == previousProgress && resume && !resumeAdvanceSeen
                && resumeStartupTicks < MAX_RESUME_STARTUP_TICKS;
        boolean unformedStall = progress == previousProgress && !boiler.isFormed();
        require(advanced || completedNow || startedNow || startupStall || unformedStall,
                "Boiler progress moved from " + previousProgress + " to " + progress
                        + " instead of one tick per world epoch: " + describeBoiler(level, source, boiler));
        if (startedNow) {
            require(!resume, "The boiler started a brand-new cycle after the restart instead of resuming "
                    + "the saved cycle: " + describeBoiler(level, source, boiler));
            // The new cycle must latch its rate from the source formula at the pre-tick bank
            // temperature, independent of the just-cleared previous cycle.
            int expectedRated = (int) (SteamBoilerMath.steamPerTick(boiler.getInteriorVolume(),
                    previousConsumerTemp) * (double) boiler.getThrottle() / 100.0);
            require(boiler.getRatedSteam() == expectedRated,
                    "A new boiler cycle latched rated " + boiler.getRatedSteam()
                            + " instead of the source formula " + expectedRated + " at bank "
                            + previousConsumerTemp + " K volume " + boiler.getInteriorVolume()
                            + " throttle " + boiler.getThrottle() + ": "
                            + describeBoiler(level, source, boiler));
            require(startedCycles == previousStartedCycles + 1L && startupDelta == 1L,
                    "A new boiler cycle must drain exactly one startup mB: cycles "
                            + previousStartedCycles + " -> " + startedCycles + " startupDelta="
                            + startupDelta);
        } else if (advanced || completedNow) {
            require(startedCycles == previousStartedCycles && startupDelta == 0L,
                    "Only a new cycle may change the startup ledger: cycles " + previousStartedCycles
                            + " -> " + startedCycles + " startupDelta=" + startupDelta);
            if (resume) {
                resumeAdvanceSeen = true;
                resumeAdvanceTicks++;
            }
        } else {
            require(startedCycles == previousStartedCycles && startupDelta == 0L,
                    "A stalled boiler tick must not change the startup ledger");
            if (startupStall) resumeStartupTicks++;
        }
        boilerCycleCompletedThisTick = completedNow;

        previousGameTime = gameTime;
        previousSourceHeat = sourceNow;
        previousConsumerHeat = boilerNow;
        previousSourceTemp = sourceTemp;
        previousConsumerTemp = boilerHeat.getTemperature();
        previousInternal = internal;
        previousProgress = progress;
        previousRatedSteam = boiler.getRatedSteam();
        previousSourceFormed = sourceFormed;
        previousSourceBurning = sourceBurning;
        previousSourceBurnProgress = sourceBurnProgress;
        previousSourceBurnDuration = sourceBurnDuration;
        previousFuelCount = fuelCount;
        previousWater = water;
        previousWaterCredit = waterCredit;
        previousHeatCredit = heatCredit;
        previousStartedCycles = startedCycles;
        previousStartupWater = startupWater;
        previousTotalGenerated = totalGenerated;
        previousTotalStored = totalStored;
        previousTotalVented = totalVented;
        previousTotalProcessWater = totalProcessWater;
        previousTotalHeat = totalHeat;
        ledgerTicks++;
    }

    private static void captureBoilerSave(ServerLevel level, PrimitiveCombustorMachine source,
                                          HeatSteamBoilerMachine boiler) {
        phase = "capture boiler save";
        require(boiler.getBoilerTemperature() == 873,
                "The boiler save requires internal 873 K, found " + boiler.getBoilerTemperature());
        require(boiler.getProgressTime() >= BOILER_SAVE_MIN_PROGRESS
                        && boiler.getProgressTime() <= BOILER_SAVE_MAX_PROGRESS,
                "The boiler save requires progress " + BOILER_SAVE_MIN_PROGRESS + ".."
                        + BOILER_SAVE_MAX_PROGRESS + ", found " + boiler.getProgressTime());
        require(boiler.getHeatCredit() > 0 && boiler.getHeatCredit() < 200,
                "The 873 K working tick must carry a non-zero unscaled 1..199 HU credit, found "
                        + boiler.getHeatCredit());
        require(boiler.getWaterCredit() > 0 && boiler.getWaterCredit() < SteamBoilerMath.STEAM_PER_WATER,
                "The water credit must be a non-zero unscaled 0..159 carry, found "
                        + boiler.getWaterCredit());
        require(boiler.getTotalSteamVented() > 0L && boiler.getTotalSteamStored() == 0L,
                "The deliberately full outputs must vent all generated steam: stored="
                        + boiler.getTotalSteamStored() + " vented=" + boiler.getTotalSteamVented());
        require(boiler.getTotalSteamGenerated() == boiler.getTotalSteamVented(),
                "generated must equal stored+vented with full outputs");
        require(boiler.getTotalProcessWater() * SteamBoilerMath.STEAM_PER_WATER
                        == boiler.getTotalSteamGenerated() + boiler.getWaterCredit(),
                "Cumulative 160:1 water ledger is not exact: process="
                        + boiler.getTotalProcessWater() + " generated="
                        + boiler.getTotalSteamGenerated() + " credit=" + boiler.getWaterCredit());
        require(boiler.getTotalHeatConsumed() * 200L == ledgerHeatUnits + boiler.getHeatCredit(),
                "Cumulative 1/200 HU ledger is not exact: consumed="
                        + boiler.getTotalHeatConsumed() + " units=" + ledgerHeatUnits + " credit="
                        + boiler.getHeatCredit());
        require(boiler.getTotalStartupWater() == boiler.getStartedCycles(),
                "startup water must equal started cycles");
        require(waterTotal(level) + boiler.getTotalStartupWater() + boiler.getTotalProcessWater()
                        == BOILER_WATER,
                "Input water balance broken: water=" + waterTotal(level) + " startup="
                        + boiler.getTotalStartupWater() + " process=" + boiler.getTotalProcessWater());
        require(ledgerAccepted > 0L && ledgerNominal > 0L,
                "The independent source ledger observed no real boiler generation");

        savedProgress = boiler.getProgressTime();
        boilerSaveProgress = savedProgress;
        BEFORE.clear();
        BEFORE.setProperty("case", "BOILER");
        BEFORE.setProperty("gameTime", Long.toString(level.getGameTime()));
        BEFORE.setProperty("ticks", Integer.toString(ticks));
        BEFORE.setProperty("saveProgress", Integer.toString(savedProgress));
        BEFORE.setProperty("producerController", ThermalChemistryRig.encode(sourceControllerPos));
        BEFORE.setProperty("producerHatch", ThermalChemistryRig.encode(sourceHatchPos));
        BEFORE.setProperty("producerFuel", ThermalChemistryRig.encode(sourceFuelPos));
        BEFORE.setProperty("boilerController", ThermalChemistryRig.encode(consumerControllerPos));
        BEFORE.setProperty("boilerHeatPos", ThermalChemistryRig.encode(consumerHeatPos));
        BEFORE.setProperty("fluidInputCount", Integer.toString(fluidInputPositions.size()));
        BEFORE.setProperty("fluidOutputCount", Integer.toString(fluidOutputPositions.size()));
        for (int i = 0; i < fluidInputPositions.size(); i++) {
            BEFORE.setProperty("fluidInput." + i, ThermalChemistryRig.encode(fluidInputPositions.get(i)));
        }
        for (int i = 0; i < fluidOutputPositions.size(); i++) {
            BEFORE.setProperty("fluidOutput." + i, ThermalChemistryRig.encode(fluidOutputPositions.get(i)));
        }

        HeatContainer sourceHeat = sourceHatch(level).getHeatContainer();
        HeatContainer boilerHeat = heatHatch(level, consumerHeatPos).getHeatContainer();
        BEFORE.setProperty("sourceHeat", Long.toString(sourceHeat.getHeatStored()));
        BEFORE.setProperty("sourceTemp", Integer.toString(sourceHeat.getTemperature()));
        BEFORE.setProperty("sourceCapacity", Long.toString(sourceHeat.getHeatCapacity()));
        BEFORE.setProperty("sourceMaxTemp", Integer.toString(sourceHeat.getMaxTemperature()));
        BEFORE.setProperty("sourceBurning", Boolean.toString(source.isBurning()));
        BEFORE.setProperty("sourceBurnProgress", Integer.toString(source.getBurnProgress()));
        BEFORE.setProperty("sourceBurnDuration", Integer.toString(source.getBurnDuration()));
        BEFORE.setProperty("sourceFuelMax", Integer.toString(source.getBurnDuration()));
        BEFORE.setProperty("sourceFormed", Boolean.toString(source.isFormed()));
        BEFORE.setProperty("currentHeatPerTick", Integer.toString(source.getCurrentHeatPerTick()));
        BEFORE.setProperty("sourceExcessFuel", Integer.toString(source.getExcessFuel()));
        BEFORE.setProperty("sourceExcessProjectedHeat", Integer.toString(source.getExcessProjectedHeat()));
        BEFORE.setProperty("sourceThrottle", Integer.toString(source.getThrottle()));
        BEFORE.setProperty("fuelCount", Integer.toString(
                ThermalChemistryRig.countAllItems(boilerFuelBus(level))));

        BEFORE.setProperty("boilerHeat", Long.toString(boilerHeat.getHeatStored()));
        BEFORE.setProperty("boilerHeatTemp", Integer.toString(boilerHeat.getTemperature()));
        BEFORE.setProperty("boilerHeatCapacity", Long.toString(boilerHeat.getHeatCapacity()));
        BEFORE.setProperty("boilerHeatMaxTemp", Integer.toString(boilerHeat.getMaxTemperature()));
        BEFORE.setProperty("boilerInternal", Integer.toString(boiler.getBoilerTemperature()));
        BEFORE.setProperty("boilerProgress", Integer.toString(boiler.getProgressTime()));
        BEFORE.setProperty("boilerRated", Integer.toString(boiler.getRatedSteam()));
        BEFORE.setProperty("boilerThrottle", Integer.toString(boiler.getThrottle()));
        BEFORE.setProperty("boilerWorkingEnabled", Boolean.toString(boiler.isWorkingEnabled()));
        BEFORE.setProperty("boilerActive", Boolean.toString(boiler.isActive()));
        BEFORE.setProperty("waterCredit", Integer.toString(boiler.getWaterCredit()));
        BEFORE.setProperty("heatCredit", Integer.toString(boiler.getHeatCredit()));
        BEFORE.setProperty("startedCycles", Long.toString(boiler.getStartedCycles()));
        BEFORE.setProperty("totalStartupWater", Long.toString(boiler.getTotalStartupWater()));
        BEFORE.setProperty("totalSteamGenerated", Long.toString(boiler.getTotalSteamGenerated()));
        BEFORE.setProperty("totalSteamStored", Long.toString(boiler.getTotalSteamStored()));
        BEFORE.setProperty("totalSteamVented", Long.toString(boiler.getTotalSteamVented()));
        BEFORE.setProperty("totalProcessWater", Long.toString(boiler.getTotalProcessWater()));
        BEFORE.setProperty("totalHeatConsumed", Long.toString(boiler.getTotalHeatConsumed()));
        BEFORE.setProperty("lastTickSteamOutput", Integer.toString(boiler.getLastTickSteamOutput()));
        BEFORE.setProperty("lastTickVentedSteam", Integer.toString(boiler.getLastTickVentedSteam()));
        BEFORE.setProperty("waterAmount", Integer.toString(waterTotal(level)));
        BEFORE.setProperty("outputTotal", Integer.toString(outputTotal(level)));
        BEFORE.setProperty("outputCapacity", Integer.toString(boilerOutputCapacity));
        BEFORE.setProperty("ledgerHeatUnits", Long.toString(ledgerHeatUnits));
        BEFORE.setProperty("ledgerNominal", Long.toString(ledgerNominal));
        BEFORE.setProperty("ledgerAccepted", Long.toString(ledgerAccepted));
        BEFORE.setProperty("ledgerConsumed", Long.toString(ledgerConsumed));
        BEFORE.setProperty("ledgerTicks", Long.toString(ledgerTicks));

        RECORDED.clear();
        RECORDED.put("sourceController", sourceControllerPos);
        RECORDED.put("sourceHatch", sourceHatchPos);
        RECORDED.put("sourceFuel", sourceFuelPos);
        RECORDED.put("boilerController", consumerControllerPos);
        RECORDED.put("boilerHeat", consumerHeatPos);
        for (int i = 0; i < fluidInputPositions.size(); i++) {
            RECORDED.put("boilerInput" + i, fluidInputPositions.get(i));
        }
        for (int i = 0; i < fluidOutputPositions.size(); i++) {
            RECORDED.put("boilerOutput" + i, fluidOutputPositions.get(i));
        }
        recordNbt(level);
        storeState("Thermal utility dedicated restart measured pre-state (" + SCENARIO + ")");
        LOG.append("Saved boiler state: progress=").append(savedProgress).append('/')
                .append(SteamBoilerMath.CYCLE_TICKS).append(" internal=")
                .append(boiler.getBoilerTemperature()).append("K rated=").append(boiler.getRatedSteam())
                .append(" waterCredit=").append(boiler.getWaterCredit()).append(" heatCredit=")
                .append(boiler.getHeatCredit()).append(" generated=")
                .append(boiler.getTotalSteamGenerated()).append(" vented=")
                .append(boiler.getTotalSteamVented()).append(" processWater=")
                .append(boiler.getTotalProcessWater()).append(" heat=")
                .append(boiler.getTotalHeatConsumed()).append(" ledgers(units=")
                .append(ledgerHeatUnits).append(" nominal=").append(ledgerNominal).append(" accepted=")
                .append(ledgerAccepted).append(" consumed=").append(ledgerConsumed).append(")\n");
    }

    // ================================================================ BOILER: second JVM

    private static void boilerResumeStart(ServerLevel level) {
        phase = "verify boiler restored state";
        loadState();
        require("BOILER".equals(property("case")), "Saved state belongs to " + property("case"));
        sourceControllerPos = decode("producerController");
        sourceHatchPos = decode("producerHatch");
        sourceFuelPos = decode("producerFuel");
        consumerControllerPos = decode("boilerController");
        consumerHeatPos = decode("boilerHeatPos");
        int fluidInputCount = integer("fluidInputCount");
        int fluidOutputCount = integer("fluidOutputCount");
        List<BlockPos> inputs = new ArrayList<>();
        for (int i = 0; i < fluidInputCount; i++) inputs.add(decode("fluidInput." + i));
        List<BlockPos> outputs = new ArrayList<>();
        for (int i = 0; i < fluidOutputCount; i++) outputs.add(decode("fluidOutput." + i));
        fluidInputPositions = List.copyOf(inputs);
        fluidOutputPositions = List.copyOf(outputs);
        RECORDED.clear();
        RECORDED.put("sourceController", sourceControllerPos);
        RECORDED.put("sourceHatch", sourceHatchPos);
        RECORDED.put("sourceFuel", sourceFuelPos);
        RECORDED.put("boilerController", consumerControllerPos);
        RECORDED.put("boilerHeat", consumerHeatPos);
        for (int i = 0; i < fluidInputPositions.size(); i++) {
            RECORDED.put("boilerInput" + i, fluidInputPositions.get(i));
        }
        for (int i = 0; i < fluidOutputPositions.size(); i++) {
            RECORDED.put("boilerOutput" + i, fluidOutputPositions.get(i));
        }

        level.setChunkForced(0, 0, true);
        level.getChunk(0, 0);
        PrimitiveCombustorMachine source = boilerSource(level);
        HeatSteamBoilerMachine boiler = boilerMachine(level);
        require(source != null, "Boiler source was not restored before the first machine tick");
        require(boiler != null, "Boiler controller was not restored before the first machine tick");
        require(level.getGameTime() == longProperty("gameTime"),
                "World gameTime changed across save/load: " + level.getGameTime() + " != "
                        + property("gameTime"));
        compareNbt(level);

        HeatContainer sourceHeat = sourceHatch(level).getHeatContainer();
        HeatContainer boilerHeat = heatHatch(level, consumerHeatPos).getHeatContainer();
        require(sourceHeat.getHeatStored() == longProperty("sourceHeat"),
                "Boiler source hatch HU changed across save/load: " + sourceHeat.getHeatStored());
        require(sourceHeat.getTemperature() == integer("sourceTemp"),
                "Boiler source hatch temperature changed across save/load");
        require(sourceHeat.getHeatCapacity() == longProperty("sourceCapacity"),
                "Boiler source hatch capacity changed across save/load");
        require(sourceHeat.getMaxTemperature() == integer("sourceMaxTemp"),
                "Boiler source hatch maximum temperature changed across save/load");
        require(boilerHeat.getHeatStored() == longProperty("boilerHeat"),
                "Boiler heat hatch HU changed across save/load: " + boilerHeat.getHeatStored());
        require(boilerHeat.getTemperature() == integer("boilerHeatTemp"),
                "Boiler heat hatch temperature changed across save/load");
        require(boilerHeat.getHeatCapacity() == longProperty("boilerHeatCapacity"),
                "Boiler heat hatch capacity changed across save/load");
        require(boilerHeat.getMaxTemperature() == integer("boilerHeatMaxTemp"),
                "Boiler heat hatch maximum temperature changed across save/load");

        require(source.isBurning() == Boolean.parseBoolean(property("sourceBurning")),
                "Boiler source burning state changed across save/load");
        require(source.getBurnProgress() == integer("sourceBurnProgress"),
                "Boiler source burn progress changed across save/load");
        require(source.getBurnDuration() == integer("sourceBurnDuration"),
                "Boiler source burn duration changed across save/load");
        require(source.getCurrentHeatPerTick() == integer("currentHeatPerTick"),
                "Boiler source nominal HU/t changed across save/load");
        require(source.getExcessFuel() == integer("sourceExcessFuel"),
                "Boiler source fuel carry changed across save/load");
        require(source.getExcessProjectedHeat() == integer("sourceExcessProjectedHeat"),
                "Boiler source projected heat carry changed across save/load");
        require(source.getThrottle() == integer("sourceThrottle"),
                "Boiler source throttle changed across save/load");
        require(ThermalChemistryRig.countAllItems(boilerFuelBus(level)) == integer("fuelCount"),
                "Boiler source fuel stack changed across save/load: "
                        + ThermalChemistryRig.inventory(boilerFuelBus(level)));

        require(boiler.getBoilerTemperature() == integer("boilerInternal"),
                "Internal boiler temperature changed across save/load: "
                        + boiler.getBoilerTemperature());
        require(boiler.getProgressTime() == integer("boilerProgress"),
                "Boiler cycle progress changed across save/load: " + boiler.getProgressTime());
        require(boiler.getRatedSteam() == integer("boilerRated"),
                "Boiler rated steam changed across save/load: " + boiler.getRatedSteam());
        require(boiler.getThrottle() == integer("boilerThrottle"),
                "Boiler throttle changed across save/load: " + boiler.getThrottle());
        require(boiler.isWorkingEnabled() == Boolean.parseBoolean(property("boilerWorkingEnabled")),
                "Boiler working-enabled changed across save/load");
        require(boiler.getWaterCredit() == integer("waterCredit"),
                "Boiler water credit changed across save/load: " + boiler.getWaterCredit());
        require(boiler.getHeatCredit() == integer("heatCredit"),
                "Boiler heat credit changed across save/load: " + boiler.getHeatCredit());
        require(boiler.getWaterCredit() >= 0
                        && boiler.getWaterCredit() < SteamBoilerMath.STEAM_PER_WATER,
                "Boiler water credit must stay unscaled 0..159, found " + boiler.getWaterCredit());
        require(boiler.getHeatCredit() > 0 && boiler.getHeatCredit() < 200,
                "Boiler heat credit must stay a non-zero unscaled 1..199 carry, found "
                        + boiler.getHeatCredit());
        require(boiler.getStartedCycles() == longProperty("startedCycles"),
                "Boiler started-cycle count changed across save/load");
        require(boiler.getTotalStartupWater() == longProperty("totalStartupWater"),
                "Boiler startup water changed across save/load (startup must not be redrawn): "
                        + boiler.getTotalStartupWater());
        require(boiler.getTotalSteamGenerated() == longProperty("totalSteamGenerated"),
                "Boiler generated total changed across save/load");
        require(boiler.getTotalSteamStored() == longProperty("totalSteamStored"),
                "Boiler stored total changed across save/load");
        require(boiler.getTotalSteamVented() == longProperty("totalSteamVented"),
                "Boiler vented total changed across save/load");
        require(boiler.getTotalProcessWater() == longProperty("totalProcessWater"),
                "Boiler process water changed across save/load");
        require(boiler.getTotalHeatConsumed() == longProperty("totalHeatConsumed"),
                "Boiler consumed HU changed across save/load");
        require(waterTotal(level) == integer("waterAmount"),
                "Boiler input water changed across save/load: " + waterTotal(level));
        require(outputTotal(level) == integer("outputTotal"),
                "Boiler output contents changed across save/load: " + outputTotal(level));

        savedProgress = integer("saveProgress");
        require(boiler.getProgressTime() == savedProgress,
                "Restored boiler progress " + boiler.getProgressTime() + " != saved " + savedProgress);
        previousGameTime = level.getGameTime();
        previousSourceHeat = sourceHeat.getHeatStored();
        previousConsumerHeat = boilerHeat.getHeatStored();
        previousSourceTemp = sourceHeat.getTemperature();
        previousConsumerTemp = boilerHeat.getTemperature();
        previousInternal = boiler.getBoilerTemperature();
        previousProgress = boiler.getProgressTime();
        previousRatedSteam = boiler.getRatedSteam();
        previousSourceFormed = source.isFormed();
        previousSourceBurning = source.isBurning();
        previousSourceBurnProgress = source.getBurnProgress();
        previousSourceBurnDuration = source.getBurnDuration();
        previousFuelCount = ThermalChemistryRig.countAllItems(boilerFuelBus(level));
        previousWater = waterTotal(level);
        previousWaterCredit = boiler.getWaterCredit();
        previousHeatCredit = boiler.getHeatCredit();
        previousStartedCycles = boiler.getStartedCycles();
        previousStartupWater = boiler.getTotalStartupWater();
        previousTotalGenerated = boiler.getTotalSteamGenerated();
        previousTotalStored = boiler.getTotalSteamStored();
        previousTotalVented = boiler.getTotalSteamVented();
        previousTotalProcessWater = boiler.getTotalProcessWater();
        previousTotalHeat = boiler.getTotalHeatConsumed();
        currentSourceNominal = source.getCurrentHeatPerTick();
        ledgerHeatUnits = longProperty("ledgerHeatUnits");
        ledgerNominal = longProperty("ledgerNominal");
        ledgerAccepted = longProperty("ledgerAccepted");
        ledgerConsumed = longProperty("ledgerConsumed");
        ledgerTicks = longProperty("ledgerTicks");
        resumeStartupTicks = 0;
        resumeAdvanceTicks = 0;
        resumeAdvanceSeen = false;
        boilerCycleCompletedThisTick = false;
        ledgerActive = true;
        initialized = true;
        LOG.append("Restored boiler before the first machine tick: progress=")
                .append(previousProgress).append('/').append(SteamBoilerMath.CYCLE_TICKS)
                .append(" internal=").append(previousInternal).append("K rated=")
                .append(boiler.getRatedSteam()).append(" waterCredit=").append(previousWaterCredit)
                .append(" heatCredit=").append(previousHeatCredit).append(" source=")
                .append(previousSourceHeat).append("HU hatch=").append(previousConsumerHeat)
                .append("HU water=").append(previousWater).append('\n');
    }

    private static void boilerResumeEnd(MinecraftServer server, ServerLevel level) {
        timeout("while finishing the saved boiler cycle");
        PrimitiveCombustorMachine source = boilerSource(level);
        HeatSteamBoilerMachine boiler = boilerMachine(level);
        require(source != null, "Restored boiler source disappeared");
        require(boiler != null, "Restored boiler controller disappeared");

        if (!completed) {
            phase = "resume boiler cycle";
            observeBoilerTick(level, source, boiler, true);
            if (boilerCycleCompletedThisTick) {
                verifyBoilerResumeCompletion(level, source, boiler);
                boiler.setWorkingEnabled(false);
                completed = true;
                stable = 0;
                stableStartedCycles = boiler.getStartedCycles();
                stableStartupWater = boiler.getTotalStartupWater();
                stableTotalGenerated = boiler.getTotalSteamGenerated();
                stableTotalStored = boiler.getTotalSteamStored();
                stableTotalVented = boiler.getTotalSteamVented();
                stableTotalProcessWater = boiler.getTotalProcessWater();
                stableTotalHeat = boiler.getTotalHeatConsumed();
                stableWater = waterTotal(level);
                stableOutputTotal = outputTotal(level);
                stableWaterCredit = boiler.getWaterCredit();
                stableHeatCredit = boiler.getHeatCredit();
                stableBoilerInternal = boiler.getBoilerTemperature();
                LOG.append("Saved boiler cycle completed after ").append(resumeAdvanceTicks)
                        .append(" resumed working ticks; disabled immediately: ")
                        .append(describeBoiler(level, source, boiler)).append('\n');
            }
            return;
        }

        phase = "boiler forty-tick stability";
        require(!boiler.isWorkingEnabled(), "Boiler must remain disabled during the stability hold");
        require(boiler.getProgressTime() == 0, "Disabled boiler started a cycle: "
                + boiler.getProgressTime());
        require(!boiler.isActive(), "Disabled boiler must not report active");
        require(boiler.getStartedCycles() == stableStartedCycles && boiler.getTotalStartupWater()
                        == stableStartupWater,
                "Boiler startup ledger changed during the stability hold: cycles="
                        + boiler.getStartedCycles() + " startup=" + boiler.getTotalStartupWater());
        require(boiler.getTotalSteamGenerated() == stableTotalGenerated
                        && boiler.getTotalSteamStored() == stableTotalStored
                        && boiler.getTotalSteamVented() == stableTotalVented
                        && boiler.getTotalProcessWater() == stableTotalProcessWater
                        && boiler.getTotalHeatConsumed() == stableTotalHeat,
                "Boiler production totals changed during the stability hold");
        require(boiler.getWaterCredit() == stableWaterCredit
                        && boiler.getHeatCredit() == stableHeatCredit,
                "Boiler credits changed during the stability hold");
        require(waterTotal(level) == stableWater, "Boiler water changed during the stability hold");
        require(outputTotal(level) == stableOutputTotal,
                "Boiler outputs changed during the stability hold");
        int expectedInternal = stableBoilerInternal > 0
                ? stableBoilerInternal - SteamBoilerMath.heatReduction(boiler.getInteriorVolume())
                : stableBoilerInternal;
        require(boiler.getBoilerTemperature() == expectedInternal,
                "Disabled boiler cooling law broken: expected " + expectedInternal + " K, found "
                        + boiler.getBoilerTemperature() + " K");
        stableBoilerInternal = expectedInternal;

        if (++stable >= HOLD_TICKS) {
            complete(server, true, "Resumed exactly the saved boiler cycle, disabled immediately and "
                    + "held " + HOLD_TICKS + " stable ticks with generated=stored+vented, exact water "
                    + "and 1/200 HU ledgers, unscaled credits and no redrawn startup water: "
                    + describeBoiler(level, source, boiler));
        }
    }

    private static void verifyBoilerResumeCompletion(ServerLevel level, PrimitiveCombustorMachine source,
                                                     HeatSteamBoilerMachine boiler) {
        phase = "verify boiler resumed cycle";
        require(boiler.getProgressTime() == 0, "The saved boiler cycle did not end at progress 0");
        require(savedProgress + resumeAdvanceTicks == SteamBoilerMath.CYCLE_TICKS + 1,
                "The resumed boiler advanced " + resumeAdvanceTicks + " ticks from " + savedProgress
                        + ", but the saved cycle needs " + (SteamBoilerMath.CYCLE_TICKS + 1 - savedProgress));
        require(boiler.getStartedCycles() == longProperty("startedCycles"),
                "The reload started a new boiler cycle instead of finishing the saved one: cycles "
                        + boiler.getStartedCycles() + " != " + property("startedCycles"));
        require(boiler.getTotalStartupWater() == longProperty("totalStartupWater"),
                "The reload redrained startup water: " + boiler.getTotalStartupWater() + " != "
                        + property("totalStartupWater"));
        require(boiler.getTotalSteamGenerated() == boiler.getTotalSteamStored()
                        + boiler.getTotalSteamVented(),
                "generated must equal stored+vented after the resumed cycle: generated="
                        + boiler.getTotalSteamGenerated() + " stored=" + boiler.getTotalSteamStored()
                        + " vented=" + boiler.getTotalSteamVented());
        require(boiler.getTotalProcessWater() * SteamBoilerMath.STEAM_PER_WATER
                        == boiler.getTotalSteamGenerated() + boiler.getWaterCredit(),
                "Cumulative 160:1 water ledger is not exact after the resumed cycle");
        require(boiler.getTotalHeatConsumed() * 200L == ledgerHeatUnits + boiler.getHeatCredit(),
                "Cumulative 1/200 HU ledger is not exact after the resumed cycle: consumed="
                        + boiler.getTotalHeatConsumed() + " units=" + ledgerHeatUnits + " credit="
                        + boiler.getHeatCredit());
        require(boiler.getTotalStartupWater() == boiler.getStartedCycles(),
                "startup water must equal started cycles");
        require(waterTotal(level) + boiler.getTotalStartupWater() + boiler.getTotalProcessWater()
                        == BOILER_WATER,
                "Input water balance broke after the resumed cycle: water=" + waterTotal(level)
                        + " startup=" + boiler.getTotalStartupWater() + " process="
                        + boiler.getTotalProcessWater());
        require(boiler.getTotalSteamStored() == 0L,
                "The deliberately full boiler outputs must not have stored steam");
        require(boiler.getTotalSteamVented() > 0L,
                "The boiler must really vent its full-output generation");
        require(ledgerAccepted > 0L && ledgerNominal > 0L,
                "The independent source ledger observed no real boiler generation across the restart");
        LOG.append("Boiler cumulative ledgers: generated=").append(boiler.getTotalSteamGenerated())
                .append(" stored=").append(boiler.getTotalSteamStored()).append(" vented=")
                .append(boiler.getTotalSteamVented()).append(" processWater=")
                .append(boiler.getTotalProcessWater()).append(" heat=")
                .append(boiler.getTotalHeatConsumed()).append(" ledgerUnits=")
                .append(ledgerHeatUnits).append(" ledgerNominal=").append(ledgerNominal)
                .append(" ledgerAccepted=").append(ledgerAccepted).append('\n');
    }

    // ================================================================ DRILL: first JVM

    private static void drillSaveTick(MinecraftServer server, ServerLevel level) {
        timeout("while preheating the real drill source and starting the saved operation");
        if (!initialized) {
            phase = "place drill source";
            level.setChunkForced(0, 0, true);
            level.getChunk(0, 0);
            clearArea(level, DRILL_ORIGIN, DRILL_ORIGIN.offset(DRILL_SIZE_X - 1, DRILL_SIZE_Y - 1,
                    DRILL_SIZE_Z - 1));
            requireWholeBounds(level, "drill", DRILL_ORIGIN,
                    DRILL_ORIGIN.offset(DRILL_SIZE_X - 1, DRILL_SIZE_Y - 1, DRILL_SIZE_Z - 1));
            BlockPos sourcePos = DRILL_ORIGIN.offset(DRILL_SOURCE_LOCAL);
            sourceControllerPos = sourcePos;
            level.setBlockAndUpdate(sourcePos, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(sourcePos, ThermalChemistryRig.facing(
                    ThermalMachines.LEAD_COAL_COMBUSTOR.getBlock(), Direction.WEST));
            CoalCombustorMachine source = ThermalChemistryRig.machine(level, sourcePos,
                    CoalCombustorMachine.class);
            var profile = source.getProfile();
            require(profile.kind() == dev.stellarquantum.steam.HeatSourceProfile.Kind.COAL
                            && profile.tier() == 1 && !profile.dense(),
                    "The drill source is not the tier-1 ordinary lead coal source: " + profile);
            require(level.getBlockState(sourcePos).is(ThermalMachines.LEAD_COAL_COMBUSTOR.getBlock()),
                    "The drill source block is not the registered lead coal combustor: "
                            + level.getBlockState(sourcePos));
            HeatContainer sourceHeat = source.getHeatContainer();
            require(sourceHeat.getMaxTemperature() == profile.maxTemperature()
                            && sourceHeat.getHeatCapacity() == profile.capacity(),
                    "The lead coal source store does not match its profile: max="
                            + sourceHeat.getMaxTemperature() + '/' + profile.maxTemperature()
                            + " capacity=" + sourceHeat.getHeatCapacity() + '/'
                            + profile.capacity());
            require(sourceHeat.getMaxTemperature() == 673 && sourceHeat.getHeatCapacity() == 2048,
                    "The lead coal source must be the 673 K / 2048 HU tier-1 definition, found "
                            + sourceHeat.getMaxTemperature() + " K / "
                            + sourceHeat.getHeatCapacity() + " HU");
            ItemStack remainder = source.importItems.insertItem(0,
                    new ItemStack(Items.COAL, DRILL_COAL), false);
            require(remainder.isEmpty(), "Could not insert exactly " + DRILL_COAL
                    + " real coal into the drill source, remainder " + remainder);
            require(source.importItems.getStackInSlot(0).getCount() == DRILL_COAL,
                    "The drill source must hold exactly " + DRILL_COAL + " real coal");
            drillChunkX = Math.floorDiv(DRILL_ORIGIN.getX() + DRILL_CONTROLLER_LOCAL.getX(), 16);
            drillChunkZ = Math.floorDiv(DRILL_ORIGIN.getZ() + DRILL_CONTROLLER_LOCAL.getZ(), 16);
            require(drillChunkX == 0 && drillChunkZ == 0,
                    "The drill controller must be in chunk 0,0, found " + drillChunkX + ','
                            + drillChunkZ);
            LOG.append("Placed real lead coal source at ").append(sourcePos)
                    .append(" with one real coal; waiting for the natural 673 K preheat\n");
            initialized = true;
            return;
        }

        CoalCombustorMachine source = drillSource(level);
        if (source == null) return;

        if (!drillPreheated) {
            phase = "preheat drill source";
            HeatContainer sourceHeat = source.getHeatContainer();
            if (source.isBurning()
                    && sourceHeat.getTemperature() == 673
                    && sourceHeat.getHeatStored() == sourceHeat.getHeatCapacity()) {
                installDrill(level);
                drillPreheated = true;
                LOG.append("Drill source preheated to ").append(sourceHeat.getTemperature())
                        .append(" K / ").append(sourceHeat.getHeatStored())
                        .append(" HU; installing the giant blueprint\n");
            }
            return;
        }

        HeatFluidDrillMachine drill = drillMachine(level);
        if (drill == null) return;

        phase = "run saved drill operation";
        observeDrillTick(level, source, drill, false);
        if (!drill.isFormed()) return;
        if (!drillSaved && drill.getProgressTime() == DRILL_SAVE_PROGRESS) {
            captureDrillSave(level, source, drill);
            drillSaved = true;
            complete(server, true, "Normal halt of the real heat fluid drill at progress "
                    + drill.getProgressTime() + '/' + DRILL_OPERATION_TICKS
                    + "; launcher must verify the saved world and the second JVM");
        }
    }

    private static void installDrill(ServerLevel level) {
        phase = "install drill blueprint";
        installDrillVein(level);
        var template = level.getServer().getStructureManager().getOrCreate(
                ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", "heat_fluid_drill"));
        var size = template.getSize();
        require(size.getX() == DRILL_SIZE_X && size.getY() == DRILL_SIZE_Y
                        && size.getZ() == DRILL_SIZE_Z,
                "Real heat_fluid_drill template is missing or not 15x16x15: " + size);
        require(template.placeInWorld(level, DRILL_ORIGIN, DRILL_ORIGIN,
                        new StructurePlaceSettings(), level.random, 3),
                "Could not place the real heat_fluid_drill template at " + DRILL_ORIGIN);

        BlockPos sourcePos = DRILL_ORIGIN.offset(DRILL_SOURCE_LOCAL);
        require(MetaMachine.getMachine(level, sourcePos) instanceof CoalCombustorMachine,
                "The giant drill placement must not erase the preheated source in the any() cell "
                        + sourcePos);
        BlockPos shippedHeat = DRILL_ORIGIN.offset(DRILL_SHIPPED_HEAT_LOCAL);
        BlockPos naturalHeat = DRILL_ORIGIN.offset(DRILL_NATURAL_HEAT_LOCAL);
        // The shipped west port cell is a casing cell; restore it to the real steel solid casing.
        level.setBlockAndUpdate(shippedHeat,
                com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState());
        level.setBlockAndUpdate(naturalHeat, ThermalChemistryRig.facing(
                ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock(), Direction.DOWN));

        require(level.getBlockState(shippedHeat).is(
                        com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STEEL_SOLID.get()),
                "The shipped west heat port cell must be restored to steel solid casing");
        require(level.getBlockState(naturalHeat).is(
                        ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock()),
                "The natural adapter must install the LV heat input hatch");
        require(level.getBlockState(naturalHeat).getValue(BlockStateProperties.FACING)
                        == Direction.DOWN,
                "The natural adapter hatch must face down onto the upward source");
        require(naturalHeat.equals(sourcePos.above()),
                "The natural heat hatch must sit directly above the preheated source");

        BlockPos controller = DRILL_ORIGIN.offset(DRILL_CONTROLLER_LOCAL);
        require(MetaMachine.getMachine(level, controller) instanceof HeatFluidDrillMachine,
                "The giant drill controller is missing at " + controller);
        BlockPos output = DRILL_ORIGIN.offset(DRILL_OUTPUT_LOCAL);
        FluidHatchPartMachine outputHatch = ThermalChemistryRig.machine(level, output,
                FluidHatchPartMachine.class);
        require(outputHatch.tank.getHandlerIO().support(
                        com.gregtechceu.gtceu.api.capability.recipe.IO.OUT),
                "The drill fluid output hatch must be an export hatch");
        consumerControllerPos = controller;
        consumerHeatPos = naturalHeat;
        fluidOutputPositions = List.of(output);
        drillOutputCapacity = outputHatch.tank.getTankCapacity(0);
        require(drillOutputCapacity >= DRILL_YIELD,
                "The drill output must hold the " + DRILL_YIELD + " mB operation yield, capacity "
                        + drillOutputCapacity);
        startDrillLedger(level, drillSource(level), drillMachine(level), outputHatch);
        LOG.append("Giant drill at ").append(DRILL_ORIGIN).append(" controller=").append(controller)
                .append(" naturalHeat=").append(naturalHeat).append(" shippedHeat=").append(shippedHeat)
                .append(" output=").append(output).append(" capacity=").append(drillOutputCapacity)
                .append('\n');
    }

    private static void installDrillVein(ServerLevel level) {
        BedrockFluidVeinSavedData data = BedrockFluidVeinSavedData.getOrCreate(level);
        ChunkPos chunk = new ChunkPos(drillChunkX, drillChunkZ);
        data.veinFluids.put(chunk, new FluidVeinWorldEntry(GTBedrockFluids.OIL, DRILL_YIELD,
                DRILL_OPERATIONS));
        data.setDirty();
        require(data.getFluidInChunk(drillChunkX, drillChunkZ) != null,
                "The OIL saved-data fixture must be installed before the drill controller exists");
        require(data.getFluidYield(drillChunkX, drillChunkZ) == DRILL_YIELD,
                "The OIL saved-data fixture yield must be " + DRILL_YIELD);
        require(data.getOperationsRemaining(drillChunkX, drillChunkZ) == DRILL_OPERATIONS,
                "The OIL saved-data fixture must start with " + DRILL_OPERATIONS + " operations");
    }

    private static void startDrillLedger(ServerLevel level, CoalCombustorMachine source,
                                         HeatFluidDrillMachine drill, FluidHatchPartMachine outputHatch) {
        require(source != null && drill != null, "The drill ledger requires both machines");
        drillPreviousGameTime = level.getGameTime();
        drillPreviousSourceHeat = source.getHeatContainer().getHeatStored();
        drillPreviousDrillHeat = heatHatch(level, consumerHeatPos).getHeatContainer().getHeatStored();
        drillPreviousOffset = source.getOffsetTimer();
        drillPreviousProgress = drill.getProgressTime();
        drillPreviousOutput = drillOutputAmount(level);
        drillPreviousOperations = drillOperations(level);
        drillPreviousSourceTemp = source.getHeatContainer().getTemperature();
        drillPreviousFuelLeft = source.getFuelBurnTimeLeft();
        drillPreviousFuelMax = source.getFuelMaxBurnTime();
        drillPreviousBurning = source.isBurning();
        drillLedgerGeneration = 0L;
        drillLedgerNominal = 0L;
        drillLedgerConsumed = 0L;
        drillGenerationAtWorkStart = -1L;
        drillLedgerActive = true;
        drillOffsetBaselinePending = false;
        LOG.append("Drill heat ledger baseline: source=").append(drillPreviousSourceHeat).append("HU/")
                .append(drillPreviousSourceTemp).append("K drill=").append(drillPreviousDrillHeat)
                .append("HU offset=").append(drillPreviousOffset).append(" progress=")
                .append(drillPreviousProgress).append(" output=").append(drillPreviousOutput)
                .append(" operations=").append(drillPreviousOperations).append('\n');
    }

    private static void observeDrillTick(ServerLevel level, CoalCombustorMachine source,
                                         HeatFluidDrillMachine drill, boolean resume) {
        require(drillLedgerActive, "The drill ledger observed before its baseline");
        HeatContainer sourceHeat = source.getHeatContainer();
        HeatContainer drillHeat = heatHatch(level, consumerHeatPos).getHeatContainer();

        long sourceNow = sourceHeat.getHeatStored();
        long drillNow = drillHeat.getHeatStored();
        long offset = source.getOffsetTimer();
        int sourceTemp = sourceHeat.getTemperature();
        int fuelLeft = source.getFuelBurnTimeLeft();
        int fuelMax = source.getFuelMaxBurnTime();
        boolean burning = source.isBurning();
        int progress = drill.getProgressTime();
        int output = drillOutputAmount(level);
        int operations = drillOperations(level);
        long gameTime = level.getGameTime();

        require(gameTime == drillPreviousGameTime + 1L,
                "The drill ledger lost a world epoch: gameTime " + drillPreviousGameTime + " -> "
                        + gameTime);
        if (drillOffsetBaselinePending) {
            // The combustor block entity gets a fresh per-instance offset after a reload, so the
            // ten-tick generation phase is re-read from the observed timer instead of the saved one.
            require(offset >= 0L, "Negative combustor offset after reload: " + offset);
            drillOffsetBaselinePending = false;
        } else {
            require(offset == drillPreviousOffset + 1L,
                    "The drill source world timer did not advance by exactly one: "
                            + drillPreviousOffset + " -> " + offset);
        }
        require(sourceTemp == 673,
                "The preheated lead source must stay at 673 K during the operation, found "
                        + sourceTemp + " K");
        require(fuelMax > 0 && fuelLeft > 0,
                "The single real coal must not expire during the short drill operation: fuel="
                        + fuelLeft + '/' + fuelMax);
        require(heatHatch(level, consumerHeatPos).getHeatContainer().getTemperature() <= 673,
                "The drill heat hatch cannot exceed the natural 673 K source temperature, found "
                        + drillHeat.getTemperature() + " K");

        boolean advanced = progress == drillPreviousProgress + 1;
        boolean completedNow = drillPreviousProgress == DRILL_OPERATION_TICKS - 1 && progress == 0;
        boolean startedNow = drillPreviousProgress == 0 && advanced;
        // GTM 7.5.3 persists isFormed but rebuilds the multiblock parts asynchronously after a
        // reload, so the drill can be formed with no attached heat container, or briefly
        // unformed. Only that not-ready state may hold progress, and only within the existing
        // bounded rescan window. Once a real heat container is attached (even at 0 HU) the
        // normal advance/low-heat regression law must apply and a stall fails the oracle.
        boolean ready = drill.isFormed() && !drill.getHeatBank().isEmpty();
        boolean startupStall = progress == drillPreviousProgress && !ready
                && !drillResumeAdvanceSeen && drillResumeStartupTicks < MAX_RESUME_STARTUP_TICKS;
        require(advanced || completedNow || startupStall,
                "Drill progress moved from " + drillPreviousProgress + " to " + progress
                        + " instead of one working tick per world epoch: " + describeDrill(level, source, drill));
        long demand = (advanced || completedNow) ? DRILL_HEAT_PER_TICK : 0L;
        if (startupStall) {
            require(progress == drillArmedProgress,
                    "Async drill readiness must preserve armed/saved progress " + drillArmedProgress
                            + ", found " + progress + ": " + describeDrill(level, source, drill));
            require(output == drillPreviousOutput && operations == drillPreviousOperations,
                    "A drill readiness stall must not produce output or deplete the vein: output "
                            + drillPreviousOutput + " -> " + output + " operations "
                            + drillPreviousOperations + " -> " + operations);
            require(drillLedgerConsumed == (long) progress * DRILL_HEAT_PER_TICK,
                    "A drill readiness stall must not demand HU: consumed " + drillLedgerConsumed
                            + " for progress " + progress + '/' + DRILL_OPERATION_TICKS);
        }

        long expectedGeneration = expectedDrillSourceGeneration(source,
                drillPreviousSourceHeat, drillPreviousSourceTemp, drillPreviousFuelLeft,
                drillPreviousFuelMax, offset, sourceTemp);
        long delta = (sourceNow - drillPreviousSourceHeat) + (drillNow - drillPreviousDrillHeat);
        require(delta == expectedGeneration - demand,
                "The combined drill source+bank HU changed by " + delta
                        + " but the independent source tick law predicts " + expectedGeneration
                        + " HU generation minus " + demand + " HU drill demand = "
                        + (expectedGeneration - demand) + " (offset=" + offset + " mod10="
                        + Math.floorMod(offset, 10L) + " sourceT=" + sourceTemp
                        + " previousSource=" + drillPreviousSourceHeat + "): "
                        + describeDrill(level, source, drill));

        if (completedNow) {
            require(output == DRILL_YIELD,
                    "The completed drill operation must yield exactly " + DRILL_YIELD
                            + " mB OIL, found " + output);
            require(operations == DRILL_OPERATIONS - 1,
                    "The completed operation must leave " + (DRILL_OPERATIONS - 1)
                            + " operations, found " + operations);
        } else {
            require(output == drillPreviousOutput && operations == drillPreviousOperations,
                    "The drill output/vein changed without a completing operation: output "
                            + drillPreviousOutput + " -> " + output + " operations "
                            + drillPreviousOperations + " -> " + operations);
        }
        if (startedNow && drillGenerationAtWorkStart < 0L) {
            // Accepted generation before the first working tick (the source is preheated while the
            // drill is still forming) must not satisfy the completed-operation generation check.
            drillGenerationAtWorkStart = drillLedgerGeneration;
        }
        if (advanced || completedNow) {
            drillResumeAdvanceSeen = true;
            if (resume) {
                drillResumedWorkTicks++;
            }
        } else if (startupStall) {
            drillResumeStartupTicks++;
        }

        drillLedgerGeneration += expectedGeneration;
        drillLedgerNominal += expectedGeneration;
        drillLedgerConsumed += demand;
        drillPreviousGameTime = gameTime;
        drillPreviousSourceHeat = sourceNow;
        drillPreviousDrillHeat = drillNow;
        drillPreviousOffset = offset;
        drillPreviousProgress = progress;
        drillPreviousOutput = output;
        drillPreviousOperations = operations;
        drillPreviousSourceTemp = sourceTemp;
        drillPreviousFuelLeft = fuelLeft;
        drillPreviousFuelMax = fuelMax;
        drillPreviousBurning = burning;
    }

    /**
     * Independent expectation of the lead combustor generation for one world tick. This mirrors
     * {@code HeatSourceMachine.tick}: the 12-offset-tick fuel step while below the material maximum
     * plus the 10-offset-tick {@code floor(base * T / maxT / 2)} generation, clamped by the store's
     * own headroom before the same tick's external transfer. Nothing here is read back from the
     * observed source delta.
     */
    private static long expectedDrillSourceGeneration(CoalCombustorMachine source,
                                                      long previousHeat, int previousTemp,
                                                      int previousFuelLeft, int previousFuelMax,
                                                      long offset, int currentTemp) {
        long amount = 0L;
        if (Math.floorMod(offset, 12L) == 0L && previousFuelMax > 0 && previousFuelLeft % 2 == 0
                && previousTemp < source.getHeatContainer().getMaxTemperature()) {
            amount += source.getProfile().heatPerFuelStep();
        }
        if (Math.floorMod(offset, 10L) == 0L
                && currentTemp >= dev.stellarquantum.steam.HeatSourceMachine.MIN_OUTPUT_TEMPERATURE) {
            amount += (long) (int) (source.getProfile().baseHeatOutput()
                    * (currentTemp / (source.getProfile().maxTemperature() * 1.0D)) / 2.0D);
        }
        long headroom = Math.max(0L, source.getHeatContainer().getHeatCapacity() - previousHeat);
        return Math.min(amount, headroom);
    }

    private static void captureDrillSave(ServerLevel level, CoalCombustorMachine source,
                                         HeatFluidDrillMachine drill) {
        phase = "capture drill save";
        require(drill.getProgressTime() >= 7 && drill.getProgressTime() <= 10,
                "The drill save must be at progress 7..10, found " + drill.getProgressTime());
        require(drillOutputAmount(level) == 0, "No drill output may exist mid-operation: "
                + drillOutputAmount(level));
        require(drillOperations(level) == DRILL_OPERATIONS,
                "The drill vein must still have " + DRILL_OPERATIONS + " operations before completion");
        require(drillLedgerConsumed == (long) drill.getProgressTime() * DRILL_HEAT_PER_TICK,
                "The observed drill work " + drillLedgerConsumed + " HU is not "
                        + drill.getProgressTime() + " x " + DRILL_HEAT_PER_TICK + " HU");
        // The ordinary source generates only every tenth offset tick, so the first eight working
        // ticks can legitimately contain no accepted generation. The completed operation is where
        // the positive-generation requirement belongs; this mid-save state stays an observed
        // value only.

        drillSavedProgress = drill.getProgressTime();
        BEFORE.clear();
        BEFORE.setProperty("case", "DRILL");
        BEFORE.setProperty("gameTime", Long.toString(level.getGameTime()));
        BEFORE.setProperty("ticks", Integer.toString(ticks));
        BEFORE.setProperty("saveProgress", Integer.toString(drillSavedProgress));
        BEFORE.setProperty("source", ThermalChemistryRig.encode(sourceControllerPos));
        BEFORE.setProperty("drillController", ThermalChemistryRig.encode(consumerControllerPos));
        BEFORE.setProperty("drillHeatPos", ThermalChemistryRig.encode(consumerHeatPos));
        BEFORE.setProperty("drillOutput", ThermalChemistryRig.encode(fluidOutputPositions.get(0)));
        BEFORE.setProperty("drillChunkX", Integer.toString(drillChunkX));
        BEFORE.setProperty("drillChunkZ", Integer.toString(drillChunkZ));

        HeatContainer sourceHeat = source.getHeatContainer();
        BEFORE.setProperty("sourceHeat", Long.toString(sourceHeat.getHeatStored()));
        BEFORE.setProperty("sourceTemp", Integer.toString(sourceHeat.getTemperature()));
        BEFORE.setProperty("sourceCapacity", Long.toString(sourceHeat.getHeatCapacity()));
        BEFORE.setProperty("sourceMaxTemp", Integer.toString(sourceHeat.getMaxTemperature()));
        BEFORE.setProperty("sourceBurning", Boolean.toString(source.isBurning()));
        BEFORE.setProperty("sourceFuelLeft", Integer.toString(source.getFuelBurnTimeLeft()));
        BEFORE.setProperty("sourceFuelMax", Integer.toString(source.getFuelMaxBurnTime()));
        BEFORE.setProperty("sourceCooldown", Integer.toString(source.getCooldownTicks()));
        BEFORE.setProperty("sourceOffset", Long.toString(source.getOffsetTimer()));
        BEFORE.setProperty("sourceTotalOutput", Integer.toString(source.getTotalHeatOutput()));
        HeatContainer drillHeat = heatHatch(level, consumerHeatPos).getHeatContainer();
        BEFORE.setProperty("drillHeat", Long.toString(drillHeat.getHeatStored()));
        BEFORE.setProperty("drillHeatTemp", Integer.toString(drillHeat.getTemperature()));
        BEFORE.setProperty("drillHeatCapacity", Long.toString(drillHeat.getHeatCapacity()));
        BEFORE.setProperty("drillProgress", Integer.toString(drill.getProgressTime()));
        BEFORE.setProperty("drillWorkingEnabled", Boolean.toString(drill.isWorkingEnabled()));
        BEFORE.setProperty("drillActive", Boolean.toString(drill.isActive()));
        BEFORE.setProperty("drillInventoryFull", Boolean.toString(drill.isInventoryFull()));
        BEFORE.setProperty("drillOutputAmount", Integer.toString(drillOutputAmount(level)));
        BEFORE.setProperty("drillOutputCapacity", Integer.toString(drillOutputCapacity));
        BEFORE.setProperty("drillOperations", Integer.toString(drillOperations(level)));
        BEFORE.setProperty("drillOperationsRemaining", Integer.toString(drillOperations(level)));
        BEFORE.setProperty("drillYield", Integer.toString(drill.getFluidToProduce()));
        BEFORE.setProperty("veinYield", Integer.toString(veinData(level).getFluidYield(drillChunkX, drillChunkZ)));
        BEFORE.setProperty("veinDepletedYield", Integer.toString(
                veinData(level).getDepletedFluidYield(drillChunkX, drillChunkZ)));
        BEFORE.setProperty("veinOperations", Integer.toString(
                veinData(level).getOperationsRemaining(drillChunkX, drillChunkZ)));
        Fluid vein = veinData(level).getFluidInChunk(drillChunkX, drillChunkZ);
        BEFORE.setProperty("veinFluid", vein == null ? "-" : BuiltInRegistries.FLUID.getKey(vein).toString());
        BEFORE.setProperty("ledgerGeneration", Long.toString(drillLedgerGeneration));
        BEFORE.setProperty("ledgerNominal", Long.toString(drillLedgerNominal));
        BEFORE.setProperty("ledgerConsumed", Long.toString(drillLedgerConsumed));
        BEFORE.setProperty("ledgerWorkStartGeneration", Long.toString(drillGenerationAtWorkStart));
        BEFORE.setProperty("ledgerOffset", Long.toString(drillPreviousOffset));

        RECORDED.clear();
        RECORDED.put("source", sourceControllerPos);
        RECORDED.put("drillController", consumerControllerPos);
        RECORDED.put("drillHeat", consumerHeatPos);
        RECORDED.put("drillOutput", fluidOutputPositions.get(0));
        recordNbt(level);
        storeState("Thermal utility dedicated restart measured pre-state (" + SCENARIO + ")");
        LOG.append("Saved drill state: progress=").append(drillSavedProgress).append('/')
                .append(DRILL_OPERATION_TICKS).append(" source=").append(sourceHeat.getHeatStored())
                .append("HU drillHeat=").append(drillHeat.getHeatStored()).append("HU output=")
                .append(drillOutputAmount(level)).append(" operations=").append(drillOperations(level))
                .append(" consumed=").append(drillLedgerConsumed).append("HU generation=")
                .append(drillLedgerGeneration).append("HU\n");
    }

    // ================================================================ DRILL: second JVM

    private static void drillResumeStart(ServerLevel level) {
        phase = "verify drill restored state";
        loadState();
        require("DRILL".equals(property("case")), "Saved state belongs to " + property("case"));
        sourceControllerPos = decode("source");
        consumerControllerPos = decode("drillController");
        consumerHeatPos = decode("drillHeatPos");
        fluidOutputPositions = List.of(decode("drillOutput"));
        drillChunkX = integer("drillChunkX");
        drillChunkZ = integer("drillChunkZ");
        RECORDED.clear();
        RECORDED.put("source", sourceControllerPos);
        RECORDED.put("drillController", consumerControllerPos);
        RECORDED.put("drillHeat", consumerHeatPos);
        RECORDED.put("drillOutput", fluidOutputPositions.get(0));

        level.setChunkForced(0, 0, true);
        level.getChunk(0, 0);
        CoalCombustorMachine source = drillSource(level);
        HeatFluidDrillMachine drill = drillMachine(level);
        require(source != null, "Drill source was not restored before the first machine tick");
        require(drill != null, "Drill controller was not restored before the first machine tick");
        require(level.getGameTime() == longProperty("gameTime"),
                "World gameTime changed across save/load: " + level.getGameTime() + " != "
                        + property("gameTime"));
        compareNbt(level);

        HeatContainer sourceHeat = source.getHeatContainer();
        HeatContainer drillHeat = heatHatch(level, consumerHeatPos).getHeatContainer();
        require(sourceHeat.getHeatStored() == longProperty("sourceHeat"),
                "Drill source HU changed across save/load: " + sourceHeat.getHeatStored());
        require(sourceHeat.getTemperature() == integer("sourceTemp"),
                "Drill source temperature changed across save/load");
        require(sourceHeat.getHeatCapacity() == longProperty("sourceCapacity"),
                "Drill source capacity changed across save/load");
        require(sourceHeat.getMaxTemperature() == integer("sourceMaxTemp"),
                "Drill source maximum temperature changed across save/load");
        require(source.isBurning() == Boolean.parseBoolean(property("sourceBurning")),
                "Drill source burning state changed across save/load");
        require(source.getFuelBurnTimeLeft() == integer("sourceFuelLeft"),
                "Drill source fuel left changed across save/load");
        require(source.getFuelMaxBurnTime() == integer("sourceFuelMax"),
                "Drill source fuel max changed across save/load");
        require(source.getCooldownTicks() == integer("sourceCooldown"),
                "Drill source cooldown changed across save/load");
        require(source.getTotalHeatOutput() == integer("sourceTotalOutput"),
                "Drill source heat output law changed across save/load");
        require(drillHeat.getHeatStored() == longProperty("drillHeat"),
                "Drill heat hatch HU changed across save/load: " + drillHeat.getHeatStored());
        require(drillHeat.getTemperature() == integer("drillHeatTemp"),
                "Drill heat hatch temperature changed across save/load");
        require(drillHeat.getHeatCapacity() == longProperty("drillHeatCapacity"),
                "Drill heat hatch capacity changed across save/load");
        require(drill.getProgressTime() == integer("drillProgress"),
                "Drill progress changed across save/load: " + drill.getProgressTime());
        require(drill.isWorkingEnabled() == Boolean.parseBoolean(property("drillWorkingEnabled")),
                "Drill working-enabled changed across save/load");
        require(drill.isInventoryFull() == Boolean.parseBoolean(property("drillInventoryFull")),
                "Drill inventory-full state changed across save/load");
        require(drillOutputAmount(level) == integer("drillOutputAmount"),
                "Drill output changed across save/load: " + drillOutputAmount(level));
        require(drillOperations(level) == integer("drillOperations"),
                "Drill operations changed across save/load: " + drillOperations(level));
        require(drill.getFluidToProduce() == integer("drillYield"),
                "Drill yield changed across save/load: " + drill.getFluidToProduce());

        BedrockFluidVeinSavedData data = veinData(level);
        Fluid vein = data.getFluidInChunk(drillChunkX, drillChunkZ);
        require(vein != null && BuiltInRegistries.FLUID.getKey(vein).toString()
                        .equals(property("veinFluid")),
                "The saved-data vein fluid changed across save/load: " + vein);
        require(data.getFluidYield(drillChunkX, drillChunkZ) == integer("veinYield"),
                "The saved-data vein yield changed across save/load");
        require(data.getDepletedFluidYield(drillChunkX, drillChunkZ)
                        == integer("veinDepletedYield"),
                "The saved-data depleted yield changed across save/load");
        require(data.getOperationsRemaining(drillChunkX, drillChunkZ) == integer("veinOperations"),
                "The saved-data vein operations changed across save/load");

        drillSavedProgress = integer("saveProgress");
        drillPreviousGameTime = level.getGameTime();
        drillPreviousSourceHeat = sourceHeat.getHeatStored();
        drillPreviousDrillHeat = drillHeat.getHeatStored();
        drillPreviousOffset = source.getOffsetTimer();
        drillPreviousProgress = drill.getProgressTime();
        drillPreviousOutput = drillOutputAmount(level);
        drillPreviousOperations = drillOperations(level);
        drillPreviousSourceTemp = sourceHeat.getTemperature();
        drillPreviousFuelLeft = source.getFuelBurnTimeLeft();
        drillPreviousFuelMax = source.getFuelMaxBurnTime();
        drillPreviousBurning = source.isBurning();
        drillOffsetBaselinePending = true;
        drillLedgerGeneration = longProperty("ledgerGeneration");
        drillLedgerNominal = longProperty("ledgerNominal");
        drillLedgerConsumed = longProperty("ledgerConsumed");
        drillGenerationAtWorkStart = longProperty("ledgerWorkStartGeneration");
        drillResumeStartupTicks = 0;
        drillResumedWorkTicks = 0;
        drillResumeAdvanceSeen = false;
        drillArmedProgress = drillPreviousProgress;
        drillLedgerActive = true;
        initialized = true;
        LOG.append("Restored drill before the first machine tick: progress=").append(drillPreviousProgress)
                .append('/').append(DRILL_OPERATION_TICKS).append(" source=")
                .append(drillPreviousSourceHeat).append("HU drillHeat=").append(drillPreviousDrillHeat)
                .append("HU output=").append(drillPreviousOutput).append(" operations=")
                .append(drillPreviousOperations).append(" vein=")
                .append(property("veinFluid")).append(" consumed=").append(drillLedgerConsumed)
                .append("HU\n");
    }

    private static void drillResumeEnd(MinecraftServer server, ServerLevel level) {
        timeout("while finishing the saved drill operation");
        CoalCombustorMachine source = drillSource(level);
        HeatFluidDrillMachine drill = drillMachine(level);
        require(source != null, "Restored drill source disappeared");
        require(drill != null, "Restored drill controller disappeared");

        if (!drillCompleted) {
            phase = "resume drill operation";
            observeDrillTick(level, source, drill, true);
            if (drill.getProgressTime() == 0 && drillPreviousOperations == DRILL_OPERATIONS - 1) {
                verifyDrillResumeCompletion(level, source, drill);
                drill.setWorkingEnabled(false);
                drillCompleted = true;
                drillStable = 0;
                drillStableOutput = drillOutputAmount(level);
                drillStableOperations = drillOperations(level);
                drillStableProgress = drill.getProgressTime();
                LOG.append("Saved drill operation completed after ").append(drillResumedWorkTicks)
                        .append(" resumed working ticks; disabled immediately: ")
                        .append(describeDrill(level, source, drill)).append('\n');
            }
            return;
        }

        phase = "drill forty-tick stability";
        require(!drill.isWorkingEnabled(), "Drill must remain disabled during the stability hold");
        require(drill.getProgressTime() == 0, "Disabled drill advanced progress: "
                + drill.getProgressTime());
        require(!drill.isWorking(), "Disabled drill must not report working");
        require(drillOutputAmount(level) == drillStableOutput,
                "Drill output changed during the stability hold");
        require(drillOperations(level) == drillStableOperations,
                "Drill vein operations changed during the stability hold");
        require(drillStableProgress == 0, "The drill stability baseline must be progress 0");

        if (++drillStable >= HOLD_TICKS) {
            complete(server, true, "Resumed exactly the saved drill operation, completed 20 working "
                    + "ticks / 640 HU / exactly 200 mB OIL / 99,999 operations, disabled immediately "
                    + "and held " + HOLD_TICKS + " stable ticks: " + describeDrill(level, source, drill));
        }
    }

    private static void verifyDrillResumeCompletion(ServerLevel level, CoalCombustorMachine source,
                                                    HeatFluidDrillMachine drill) {
        phase = "verify drill resumed operation";
        require(drill.getProgressTime() == 0, "The saved drill operation did not complete at progress 0");
        require(drillOutputAmount(level) == DRILL_YIELD,
                "The resumed operation must yield exactly " + DRILL_YIELD + " mB OIL, found "
                        + drillOutputAmount(level));
        require(drillOperations(level) == DRILL_OPERATIONS - 1,
                "The resumed operation must leave exactly " + (DRILL_OPERATIONS - 1)
                        + " operations, found " + drillOperations(level));
        require(drillSavedProgress + drillResumedWorkTicks == DRILL_OPERATION_TICKS,
                "The operation must take " + DRILL_OPERATION_TICKS + " total working ticks, found "
                        + drillSavedProgress + " saved + " + drillResumedWorkTicks + " resumed");
        require(drillLedgerConsumed == (long) DRILL_OPERATION_TICKS * DRILL_HEAT_PER_TICK,
                "The operation must consume " + (DRILL_OPERATION_TICKS * DRILL_HEAT_PER_TICK)
                        + " HU, observed " + drillLedgerConsumed);
        require(drillGenerationAtWorkStart >= 0L,
                "The operation started without a recorded generation baseline");
        require(drillLedgerGeneration > drillGenerationAtWorkStart,
                "The completed 20-tick operation must have accepted independent source generation, "
                        + "but the per-tick oracle observed none after the work-start baseline "
                        + drillGenerationAtWorkStart + " HU (cumulative "
                        + drillLedgerGeneration + " HU)");
        require(veinData(level).getFluidYield(drillChunkX, drillChunkZ) == DRILL_YIELD,
                "The installed OIL vein must keep its 200 mB regular yield after the operation");
        require(drill.getFluidToProduce() == DRILL_YIELD
                        * (DRILL_OPERATIONS - 1) / BedrockFluidVeinSavedData.MAXIMUM_VEIN_OPERATIONS,
                "The post-operation yield must follow the saved-data remaining-operation law: "
                        + drill.getFluidToProduce());
        LOG.append("Drill cumulative ledger: generation=").append(drillLedgerGeneration)
                .append("HU consumed=").append(drillLedgerConsumed).append("HU output=")
                .append(drillOutputAmount(level)).append("mB operations=")
                .append(drillOperations(level)).append('\n');
    }

    // ================================================================ probes

    private static BedrockFluidVeinSavedData veinData(ServerLevel level) {
        return BedrockFluidVeinSavedData.getOrCreate(level);
    }

    private static PrimitiveCombustorMachine boilerSource(ServerLevel level) {
        if (sourceControllerPos == null) return null;
        MetaMachine machine = MetaMachine.getMachine(level, sourceControllerPos);
        return machine instanceof PrimitiveCombustorMachine source ? source : null;
    }

    private static ItemBusPartMachine boilerFuelBus(ServerLevel level) {
        MetaMachine machine = MetaMachine.getMachine(level, sourceFuelPos);
        return machine instanceof ItemBusPartMachine bus ? bus : null;
    }

    private static HeatSteamBoilerMachine boilerMachine(ServerLevel level) {
        if (consumerControllerPos == null) return null;
        MetaMachine machine = MetaMachine.getMachine(level, consumerControllerPos);
        return machine instanceof HeatSteamBoilerMachine boiler ? boiler : null;
    }

    private static CoalCombustorMachine drillSource(ServerLevel level) {
        if (sourceControllerPos == null) return null;
        MetaMachine machine = MetaMachine.getMachine(level, sourceControllerPos);
        return machine instanceof CoalCombustorMachine source ? source : null;
    }

    private static HeatFluidDrillMachine drillMachine(ServerLevel level) {
        if (consumerControllerPos == null) return null;
        MetaMachine machine = MetaMachine.getMachine(level, consumerControllerPos);
        return machine instanceof HeatFluidDrillMachine drill ? drill : null;
    }

    private static HeatHatchMachine sourceHatch(ServerLevel level) {
        return ThermalChemistryRig.machine(level, sourceHatchPos, HeatHatchMachine.class);
    }

    private static HeatHatchMachine heatHatch(ServerLevel level, BlockPos pos) {
        return ThermalChemistryRig.machine(level, pos, HeatHatchMachine.class);
    }

    private static int waterTotal(ServerLevel level) {
        int total = 0;
        for (BlockPos pos : fluidInputPositions) {
            FluidHatchPartMachine hatch = ThermalChemistryRig.machine(level, pos,
                    FluidHatchPartMachine.class);
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                FluidStack stack = hatch.tank.getFluidInTank(tank);
                if (!stack.isEmpty() && (stack.getFluid() == Fluids.WATER
                        || stack.getFluid() == GTMaterials.DistilledWater.getFluid())) {
                    total += stack.getAmount();
                }
            }
        }
        return total;
    }

    private static int outputTotal(ServerLevel level) {
        int total = 0;
        for (BlockPos pos : fluidOutputPositions) {
            FluidHatchPartMachine hatch = ThermalChemistryRig.machine(level, pos,
                    FluidHatchPartMachine.class);
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                total += hatch.tank.getFluidInTank(tank).getAmount();
            }
        }
        return total;
    }

    /**
     * Reads the physical output capacity of the real output hatches right now, instead of the
     * {@link #boilerOutputCapacity} static field, which only exists in the JVM that filled them and
     * therefore reports 0 in the resume JVM even though the restored hatches do have capacity.
     */
    private static int physicalBoilerOutputCapacity(ServerLevel level) {
        int capacity = 0;
        for (BlockPos pos : fluidOutputPositions) {
            FluidHatchPartMachine hatch = ThermalChemistryRig.machine(level, pos,
                    FluidHatchPartMachine.class);
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                capacity += hatch.tank.getTankCapacity(tank);
            }
        }
        return capacity;
    }

    /**
     * Reads the physical output capacity of the real drill output hatches right now, instead of the
     * {@link #drillOutputCapacity} static field, which only exists in the JVM that filled it and
     * therefore reports 0 in the resume JVM even though the restored hatch does have capacity.
     */
    private static int physicalDrillOutputCapacity(ServerLevel level) {
        int capacity = 0;
        for (BlockPos pos : fluidOutputPositions) {
            FluidHatchPartMachine hatch = ThermalChemistryRig.machine(level, pos,
                    FluidHatchPartMachine.class);
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                capacity += hatch.tank.getTankCapacity(tank);
            }
        }
        return capacity;
    }

    private static int drillOutputAmount(ServerLevel level) {
        if (fluidOutputPositions.isEmpty()) return 0;
        FluidHatchPartMachine hatch = ThermalChemistryRig.machine(level, fluidOutputPositions.get(0),
                FluidHatchPartMachine.class);
        Fluid oil = GTMaterials.Oil.getFluid();
        int total = 0;
        for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
            FluidStack stack = hatch.tank.getFluidInTank(tank);
            if (!stack.isEmpty() && stack.getFluid() == oil) total += stack.getAmount();
        }
        return total;
    }

    private static int drillOperations(ServerLevel level) {
        return veinData(level).getOperationsRemaining(drillChunkX, drillChunkZ);
    }

    private static String describeBoiler(ServerLevel level, PrimitiveCombustorMachine source,
                                         HeatSteamBoilerMachine boiler) {
        // The primitive combustor owns its heat only through its real output hatches; there is no
        // controller-level heat container. Read the actual output port, exactly like the rest of
        // this acceptance.
        HeatContainer sourceHeat = sourceHatch(level).getHeatContainer();
        HeatContainer boilerHeat = heatHatch(level, consumerHeatPos).getHeatContainer();
        return "source=" + sourceHeat.getHeatStored() + "HU/" + sourceHeat.getTemperature()
                + "K burn=" + source.getBurnProgress() + '/' + source.getBurnDuration()
                + " burning=" + source.isBurning() + " formed=" + source.isFormed()
                + " boiler=" + boilerHeat.getHeatStored() + "HU/" + boilerHeat.getTemperature()
                + "K internal=" + boiler.getBoilerTemperature() + "K progress="
                + boiler.getProgressTime() + '/' + SteamBoilerMath.CYCLE_TICKS + " rated="
                + boiler.getRatedSteam() + " credits=" + boiler.getWaterCredit() + '/'
                + boiler.getHeatCredit() + " water=" + waterTotal(level) + " output="
                + outputTotal(level) + '/' + physicalBoilerOutputCapacity(level) + " formed="
                + boiler.isFormed();
    }

    private static String describeDrill(ServerLevel level, CoalCombustorMachine source,
                                        HeatFluidDrillMachine drill) {
        HeatContainer sourceHeat = source.getHeatContainer();
        HeatContainer drillHeat = heatHatch(level, consumerHeatPos).getHeatContainer();
        return "source=" + sourceHeat.getHeatStored() + "HU/" + sourceHeat.getTemperature()
                + "K burn=" + source.getFuelBurnTimeLeft() + '/' + source.getFuelMaxBurnTime()
                + " burning=" + source.isBurning() + " drill=" + drillHeat.getHeatStored() + "HU/"
                + drillHeat.getTemperature() + "K progress=" + drill.getProgressTime() + '/'
                + DRILL_OPERATION_TICKS + " output=" + drillOutputAmount(level) + '/'
                + physicalDrillOutputCapacity(level) + " operations=" + drillOperations(level) + " formed="
                + drill.isFormed() + " enabled=" + drill.isWorkingEnabled();
    }

    // ================================================================ world helpers

    private static void clearArea(ServerLevel level, BlockPos from, BlockPos to) {
        for (BlockPos position : BlockPos.betweenClosed(from, to)) {
            level.setBlockAndUpdate(position.immutable(), Blocks.AIR.defaultBlockState());
        }
    }

    private static void requireWholeBounds(ServerLevel level, String label, BlockPos min, BlockPos max) {
        require(min.getX() >= 0 && max.getX() <= 15 && min.getZ() >= 0 && max.getZ() <= 15,
                "The whole " + label + " bounding box " + min + ".." + max
                        + " must stay inside the forced chunk 0,0 (x/z 0..15)");
        require(min.getY() >= level.getMinBuildHeight() && max.getY() <= level.getMaxBuildHeight() - 1,
                "The whole " + label + " bounding box " + min + ".." + max
                        + " must stay inside the world build bounds");
    }

    private static boolean boxesOverlap(BlockPos aMin, BlockPos aMax, BlockPos bMin, BlockPos bMax) {
        return aMin.getX() <= bMax.getX() && bMin.getX() <= aMax.getX()
                && aMin.getY() <= bMax.getY() && bMin.getY() <= aMax.getY()
                && aMin.getZ() <= bMax.getZ() && bMin.getZ() <= aMax.getZ();
    }

    private static Direction facingOf(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.hasProperty(BlockStateProperties.FACING)
                ? state.getValue(BlockStateProperties.FACING) : Direction.UP;
    }

    private static void recordNbt(ServerLevel level) {
        for (Map.Entry<String, BlockPos> entry : RECORDED.entrySet()) {
            BlockPos pos = entry.getValue();
            CompoundTag tag = ThermalChemistryRig.nbtTag(level, pos);
            BEFORE.setProperty("nbtfull." + entry.getKey(), tag.toString());
            for (String key : NBT_KEYS) {
                List<String> values = ThermalChemistryRig.values(tag, key);
                BEFORE.setProperty("nbt." + entry.getKey() + "." + key, String.join("\u0001", values));
            }
        }
    }

    private static void compareNbt(ServerLevel level) {
        for (Map.Entry<String, BlockPos> entry : RECORDED.entrySet()) {
            CompoundTag tag;
            try {
                tag = ThermalChemistryRig.nbtTag(level, entry.getValue());
            } catch (Throwable failure) {
                throw new AssertionError("Block entity " + entry.getKey() + " at " + entry.getValue()
                        + " was not restored: " + failure);
            }
            for (String key : NBT_KEYS) {
                String expected = BEFORE.getProperty("nbt." + entry.getKey() + "." + key);
                if (expected == null) continue;
                String actual = String.join("\u0001", ThermalChemistryRig.values(tag, key));
                require(actual.equals(expected),
                        "Persisted NBT '" + key + "' of " + entry.getKey() + " at "
                                + entry.getValue() + " changed across save/load: '" + actual
                                + "' != '" + expected + "'");
            }
            LOG.append("NBT ").append(entry.getKey()).append(" restored at ").append(entry.getValue())
                    .append(" size=").append(tag.size()).append('\n');
        }
    }

    // ================================================================ state and completion

    private static void timeout(String where) {
        if (++ticks > MAX_TICKS) {
            throw new AssertionError("scenario=" + SCENARIO + " timed out after " + MAX_TICKS
                    + " ticks " + where);
        }
    }

    private static void storeState(String comment) {
        try {
            StringWriter writer = new StringWriter();
            BEFORE.store(writer, comment);
            Files.writeString(statePath(), writer.toString(), StandardCharsets.UTF_8);
        } catch (Exception failure) {
            throw new IllegalStateException("Could not write the thermal utility restart state", failure);
        }
    }

    private static void loadState() {
        try {
            BEFORE.load(new StringReader(Files.readString(statePath(), StandardCharsets.UTF_8)));
        } catch (Exception failure) {
            throw new IllegalStateException("Could not read the thermal utility restart state "
                    + statePath(), failure);
        }
    }

    private static String property(String key) {
        String value = BEFORE.getProperty(key);
        if (value == null) throw new AssertionError("Missing saved state key " + key);
        return value;
    }

    private static int integer(String key) {
        return Integer.parseInt(property(key));
    }

    private static long longProperty(String key) {
        return Long.parseLong(property(key));
    }

    private static BlockPos decode(String key) {
        String[] parts = property(key).split(",");
        if (parts.length != 3) throw new AssertionError("Malformed saved position " + key);
        return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                Integer.parseInt(parts[2]));
    }

    private static Path statePath() {
        return Path.of(System.getProperty("sq.test.state")).toAbsolutePath();
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static String stackTrace(Throwable failure) {
        StringWriter writer = new StringWriter();
        failure.printStackTrace(new PrintWriter(writer));
        return writer.toString();
    }

    private static void complete(MinecraftServer server, boolean pass, String message) {
        if (finished) return;
        finished = true;
        try {
            Path result = Path.of(System.getProperty("sq.test.result")).toAbsolutePath();
            Files.createDirectories(result.getParent());
            StringBuilder text = new StringBuilder();
            if (LOG.length() > 0) text.append(LOG).append('\n');
            text.append(pass ? "PASS " : "FAIL ").append(message).append('\n');
            if (pass) text.append("PASS\n");
            Files.writeString(result, text.toString(), StandardCharsets.UTF_8);
        } catch (Exception failure) {
            failure.printStackTrace();
            finished = false;
            return;
        }
        if (server != null) server.halt(false);
    }

    private ThermalUtilityRestartTest() {}
}
