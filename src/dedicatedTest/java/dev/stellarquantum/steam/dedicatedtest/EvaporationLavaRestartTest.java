package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.PrimitiveCombustorBlocks;
import dev.stellarquantum.steam.PrimitiveCombustorMachine;
import dev.stellarquantum.steam.PrimitiveCombustorProfile;
import dev.stellarquantum.steam.PrimitiveCombustors;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.TemperatureCondition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Real two-JVM restart acceptance of the evaporation pond and the lava furnace.
 *
 * <p>Two isolated worlds, four real JVMs:</p>
 * <ul>
 *     <li>{@code heat-evaporation-pond-restart}: the shipped {@code heat_evaporation_pond.nbt}
 *     (13x2x13) fed by a real high pressure solid combustor placed <em>below</em> the pond. The
 *     combustor's LV output hatch clips the high pressure grade's 873 K warm-up at 673 K, so the
 *     source naturally holds exactly the pond's shipped LV heat input ceiling with no fixture
 *     HU/t injection, while still generating its 1,200 HU/t nominal (the integer temperature
 *     factor stays 1 below 873 K) and offering the LV 640 HU/t flow the 480 HU/t batch needs. The
 *     pond keeps its shipped LV heat input hatch (673 K) and its LV item output bus, and its LV
 *     fluid input hatch is replaced by a fresh HV hatch so the audited 16-parallel batch of
 *     32,000 mB salt water fits. The native pond recipe is the manager's 200-tick / 30 HU/t /
 *     573 K recipe consuming 2,000 mB salt water and carrying four independent 1-salt
 *     5,000/10,000 (+500 tier) chance entries. At the 673 K source the 200 K speed bonus is zero,
 *     so 16 parallels scale to 480 HU/t for exactly 200 ticks (96,000 HU). The GTM OR chance law
 *     is deterministic here: 16 runs x 5,000 / 10,000 = 8 guaranteed salt per entry for four
 *     entries = exactly 32 salt, independent of the random cache.</li>
 *     <li>{@code heat-lava-furnace-restart}: the shipped {@code heat_lava_furnace.nbt} (3x3x3)
 *     fed by a real high pressure solid combustor standing west of it. The shipped LV heat hatch
 *     is replaced by a fresh MV hatch (873 K) only after the source preheat. Its LV item input bus
 *     receives four real stone dust and its LV fluid output hatch must receive exactly 4,000 mB
 *     lava. The native recipe is the manager's 1,000-tick / 10 HU/t / 473 K recipe, i.e. four
 *     parallels at 873 K become 810 ticks / 40 HU/t (32,400 HU) after two 200 K speed bonuses.</li>
 * </ul>
 *
 * <p>Each pair is one isolated world and two sequential JVMs. The first burns real coal and
 * preheats the source to its profile ceiling as clipped by its output hatch tier with no consumer
 * attached, then installs the
 * production template, loads the audited inputs and halts around twenty working ticks. The second
 * compares the persisted block-entity NBT (including the GTM chance cache), the heat/fuel/fluid/
 * item figures and the recipe fingerprint before its first machine tick, allows only the bounded
 * asynchronous multiblock rescan, then finishes exactly one batch and holds it for forty ticks.</p>
 *
 * <p>The heat oracle is the same independent one as the coal-chain and ore/coke restart
 * acceptances: generation is a tick whose pre-tick burn progress was active, nominal HU is the
 * ignition snapshot times the source integer temperature factor, demand is the accepted recipe's
 * HU/t on every advanced/completing tick, and the combined source+consumer store change must equal
 * accepted generation minus demand. Full stores bound accepted generation and the overflow is
 * recorded, never pretended to be stored. The source's expected ceiling is the typed profile's own
 * {@code maxTemperature()} clipped by its output hatch tier, the same minimum {@code warm()} uses,
 * so this suite never hardcodes a temperature the production configuration does not reach.</p>
 */
@Mod.EventBusSubscriber(modid = "stellar_quantum_steam")
public final class EvaporationLavaRestartTest {

    private static final String SCENARIO = System.getProperty("sq.test.scenario", "");

    private enum Kind {
        // No GTM material/item is touched at class load: this subscriber loads before GTM's
        // material event. Every ItemStack/FluidStack is created by a method called at runtime.
        POND("heat-evaporation-pond-restart", "heat_evaporation_pond_tier_5", 13, 2, 13,
                new BlockPos(1, 8, 1),
                new BlockPos(6, 1, 1), new BlockPos(1, 0, 1), null, new BlockPos(1, 1, 1),
                new BlockPos(11, 1, 1), null,
                0, -4, 0, false, new BlockPos(1, 3, 1), 673,
                200, 30L, 16, 200, 480L, 573, 2000, 0, 4, 32, 0, 1),
        LAVA("heat-lava-furnace-restart", "heat_lava_furnace", 3, 3, 3,
                new BlockPos(5, 5, 5),
                new BlockPos(1, 1, 0), new BlockPos(0, 1, 1), new BlockPos(0, 1, 0), null,
                null, new BlockPos(2, 1, 0),
                -3, 0, 0, true, new BlockPos(2, 1, 1), 873,
                1000, 10L, 4, 810, 40L, 473, 0, 1, 0, 0, 4000, 2);

        final String prefix;
        final String structure;
        final int sizeX, sizeY, sizeZ;
        final BlockPos consumerOrigin;
        /** Controller / heat hatch / optional item and fluid ports inside the template. */
        final BlockPos controllerLocal;
        final BlockPos heatLocal;
        final BlockPos itemInputLocal;
        final BlockPos itemOutputLocal;
        final BlockPos fluidInputLocal;
        final BlockPos fluidOutputLocal;
        /** Producer is either below the pond or west of the lava furnace. */
        final int producerDX, producerDY, producerDZ;
        final boolean producerSide;
        final BlockPos producerOutputLocal;
        final int expectedProducerTemperature;
        final int nativeDuration;
        final long nativeHeatPerTick;
        final int expectedParallels;
        final int expectedDuration;
        final long expectedHeatPerTick;
        final int expectedTemperature;
        final int nativeFluidInputAmount;
        final int nativeItemInputCount;
        final int nativeItemOutputEntries;
        final int expectedItemOutputTotal;
        final int expectedFluidOutputTotal;
        final int expectedMinimumIgnitions;

        Kind(String prefix, String structure, int sizeX, int sizeY, int sizeZ, BlockPos consumerOrigin,
             BlockPos controllerLocal, BlockPos heatLocal, BlockPos itemInputLocal, BlockPos itemOutputLocal,
             BlockPos fluidInputLocal, BlockPos fluidOutputLocal,
             int producerDX, int producerDY, int producerDZ, boolean producerSide,
             BlockPos producerOutputLocal, int expectedProducerTemperature,
             int nativeDuration, long nativeHeatPerTick, int expectedParallels, int expectedDuration,
             long expectedHeatPerTick, int expectedTemperature, int nativeFluidInputAmount,
             int nativeItemInputCount, int nativeItemOutputEntries, int expectedItemOutputTotal,
             int expectedFluidOutputTotal, int expectedMinimumIgnitions) {
            this.prefix = prefix;
            this.structure = structure;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
            this.consumerOrigin = consumerOrigin;
            this.controllerLocal = controllerLocal;
            this.heatLocal = heatLocal;
            this.itemInputLocal = itemInputLocal;
            this.itemOutputLocal = itemOutputLocal;
            this.fluidInputLocal = fluidInputLocal;
            this.fluidOutputLocal = fluidOutputLocal;
            this.producerDX = producerDX;
            this.producerDY = producerDY;
            this.producerDZ = producerDZ;
            this.producerSide = producerSide;
            this.producerOutputLocal = producerOutputLocal;
            this.expectedProducerTemperature = expectedProducerTemperature;
            this.nativeDuration = nativeDuration;
            this.nativeHeatPerTick = nativeHeatPerTick;
            this.expectedParallels = expectedParallels;
            this.expectedDuration = expectedDuration;
            this.expectedHeatPerTick = expectedHeatPerTick;
            this.expectedTemperature = expectedTemperature;
            this.nativeFluidInputAmount = nativeFluidInputAmount;
            this.nativeItemInputCount = nativeItemInputCount;
            this.nativeItemOutputEntries = nativeItemOutputEntries;
            this.expectedItemOutputTotal = expectedItemOutputTotal;
            this.expectedFluidOutputTotal = expectedFluidOutputTotal;
            this.expectedMinimumIgnitions = expectedMinimumIgnitions;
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

        boolean resume() {
            return SCENARIO.equals(prefix + "-resume");
        }

        boolean pond() {
            return this == POND;
        }

        PrimitiveCombustorProfile profile() {
            return PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID;
        }

        int heatHatchTier() {
            // The pond must stay on its shipped LV (673 K) input; the lava furnace is upgraded.
            return pond() ? GTValues.LV : GTValues.MV;
        }

        int producerHatchTier() {
            return pond() ? GTValues.LV : GTValues.MV;
        }

        /**
         * Effective source ceiling: the high pressure grade's theoretical 873 K clipped by the
         * attached output hatch tier, exactly the minimum {@code PrimitiveCombustorMachine.warm()}
         * applies. The pond's LV hatch therefore holds the source at 673 K while the lava furnace's
         * MV hatch reaches the full 873 K.
         */
        int producerCeiling() {
            return Math.min(profile().maxTemperature(),
                    HeatHatchMachine.maxTemperatureForTier(producerHatchTier()));
        }

        int consumerHeatMaxTemperature() {
            return pond() ? 673 : 873;
        }

        boolean hasItemInput() {
            return itemInputLocal != null;
        }

        boolean hasItemOutput() {
            return itemOutputLocal != null;
        }

        boolean hasFluidInput() {
            return fluidInputLocal != null;
        }

        boolean hasFluidOutput() {
            return fluidOutputLocal != null;
        }

        BlockPos producerOrigin() {
            return consumerOrigin.offset(producerDX, producerDY, producerDZ);
        }

        int itemInputTotal() {
            return nativeItemInputCount * expectedParallels;
        }

        int fluidInputTotal() {
            return nativeFluidInputAmount * expectedParallels;
        }

        Item itemInput() {
            return ChemicalHelper.get(TagPrefix.dust, GTMaterials.Stone).getItem();
        }

        FluidStack nativeFluidInput() {
            return pond() ? GTMaterials.SaltWater.getFluid(nativeFluidInputAmount) : FluidStack.EMPTY;
        }

        FluidStack fluidInputTotalStack() {
            return GTMaterials.SaltWater.getFluid(fluidInputTotal());
        }

        Item outputItem() {
            return ChemicalHelper.get(TagPrefix.dust, GTMaterials.Salt).getItem();
        }

        /** Raw native output per recipe before the parallel multiplier (1,000 mB for lava). */
        FluidStack nativeFluidOutput() {
            return lava() ? GTMaterials.Lava.getFluid(1000) : FluidStack.EMPTY;
        }

        FluidStack fluidOutputTotal() {
            return lava() ? GTMaterials.Lava.getFluid(expectedFluidOutputTotal) : FluidStack.EMPTY;
        }

        boolean lava() {
            return this == LAVA;
        }

        int expectedTotalHeat() {
            return (int) (expectedHeatPerTick * expectedDuration);
        }

        int saveTarget() {
            int target = Math.min(MAX_SAVE_PROGRESS, Math.max(1, expectedDuration / 2));
            target = Math.min(target, expectedDuration - 1);
            require(target > 0 && target < expectedDuration,
                    "The mid-process halt target " + target + " must be inside the " + expectedDuration
                            + "-tick batch");
            return target;
        }
    }

    private static final Kind CASE = Kind.fromScenario(SCENARIO);
    private static final boolean ENABLED = CASE != null;

    private static final int MAX_TICKS = 4000;
    private static final int HOLD_TICKS = 40;
    private static final int MAX_SAVE_PROGRESS = 20;
    private static final int MAX_RESUME_STARTUP_TICKS = 160;
    /** Vanilla coal burn time; only used to derive the expected burn duration. */
    private static final int COAL_BURN_TIME = 1600;
    private static final int COAL_COUNT = 16;

    private static final Properties BEFORE = new Properties();
    private static final StringBuilder LOG = new StringBuilder();
    private static final Map<String, BlockPos> RECORDED = new LinkedHashMap<>();

    private static final String[] NBT_KEYS = {
            "heatStored", "temperature", "burnProgress", "burnDuration", "throttle", "workingEnabled",
            "burning", "currentHeatPerTick", "excessFuel", "excessProjectedHeat", "progress", "duration",
            "isWorkingEnabled", "parallels"
    };

    private static boolean initialized, coalFed, burnSeen, consumerPlaced, inputsLoaded, started, saved,
            completed, finished;
    private static int ticks, stable, saveTarget, ignitions;
    private static BlockPos producerControllerPos, outputHatchPos, fuelBusPos;
    private static BlockPos consumerControllerPos, inputHatchPos, itemInputPos, itemOutputPos;
    private static List<BlockPos> fluidInputPositions = List.of();
    private static List<BlockPos> fluidOutputPositions = List.of();

    private static String nativeRecipeId;
    private static String acceptedRecipe, acceptedOrigin, acceptedFingerprint, acceptedCondition;
    private static int acceptedParallels, acceptedDuration, acceptedStartProgress;
    private static long acceptedHuInitial, acceptedHuPerTick;

    private static List<Content> nativeItemOutputs = List.of();
    private static List<Content> nativeFluidOutputs = List.of();

    private static boolean ledgerActive, previousFormed, previousBurning, previousLogicWorking,
            previousRecipeAvailable;
    private static int previousProgress, previousDuration, previousBurnProgress, previousBurnDuration,
            previousFuelCount, resumeStartupTicks;
    private static long previousGameTime, previousProducerHeat, previousProducerTemperature, previousConsumerHeat,
            previousConsumerTemperature, previousProducedFluids, previousProducedItems, ledgerNominal,
            ledgerAccepted, ledgerConsumed, ledgerTicks, workTicks, ledgerExactTicks, ledgerBoundedTicks;
    private static boolean resumeAdvanceSeen;
    private static long currentNominal;

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (finished || !ENABLED) return;
        MinecraftServer server = event.getServer();
        try {
            if (server == null) return;
            require(server.isDedicatedServer(), "Evaporation/lava thermal restart requires a dedicated server");
            ServerLevel level = server.overworld();
            if (CASE.save()) {
                if (event.phase != TickEvent.Phase.END) return;
                saveTick(server, level);
            } else {
                if (event.phase == TickEvent.Phase.START) resumeStart(level);
                else resumeEnd(server, level);
            }
        } catch (Throwable failure) {
            complete(server, false, failure + "\n" + stackTrace(failure));
        }
    }

    // ------------------------------------------------------------------ first JVM (save)

    private static void saveTick(MinecraftServer server, ServerLevel level) throws Exception {
        timeout("while running the " + CASE.structure + " batch");
        if (!initialized) {
            level.setChunkForced(0, 0, true);
            level.getChunk(0, 0);
            clearArea(level, CASE.producerOrigin(), CASE.producerOrigin().offset(2, 3, 2));
            placeProducerFixture(level);
            initialized = true;
            return;
        }
        PrimitiveCombustorMachine producer = producer(level);
        if (producer == null) return;
        if (!producer.isFormed()) return;

        if (!coalFed) {
            ItemBusPartMachine bus = fuelBus(level);
            ItemStack remainder = bus.getInventory().insertItemInternal(0,
                    new ItemStack(Items.COAL, COAL_COUNT), false);
            require(remainder.isEmpty(), "Could not insert exactly " + COAL_COUNT + " real coal, remainder "
                    + remainder);
            require(ThermalChemistryRig.countAllItems(bus) == COAL_COUNT,
                    "Producer fuel bus must hold exactly " + COAL_COUNT + " coal: "
                            + ThermalChemistryRig.inventory(bus));
            coalFed = true;
            LOG.append("Inserted ").append(COAL_COUNT).append(" real coal; waiting for the natural preheat\n");
            return;
        }

        if (!burnSeen) {
            if (!producer.isBurning()) return;
            observeFirstBurn(producer);
            return;
        }

        observe(level, producer);

        if (!consumerPlaced) {
            if (producer.isBurning()
                    && producer.getTemperature() >= CASE.expectedProducerTemperature
                    && producer.getTemperature() >= CASE.producerCeiling()
                    && producer.getHeatStored() == producer.getHeatBank().getHeatCapacity()) {
                guardConsumerAbsent(level);
                installConsumer(level);
                consumerPlaced = true;
                LOG.append("Producer preheated to ").append(producer.getTemperature()).append(" K with ")
                        .append(producer.getHeatStored()).append('/')
                        .append(producer.getHeatBank().getHeatCapacity())
                        .append(" HU; consumer installed and formed\n");
            }
            return;
        }

        var consumer = consumer(level);
        if (consumer == null || !consumer.machine().isFormed()) return;

        if (!inputsLoaded) {
            loadInputs(consumer);
            inputsLoaded = true;
            LOG.append("Loaded the source inputs into the real production ports\n");
            return;
        }

        RecipeLogic logic = consumer.machine().getRecipeLogic();
        if (!started && logic.isWorking() && logic.getLastRecipe() != null) {
            verifyWorkingRecipe(level, logic);
            started = true;
            saveTarget = CASE.saveTarget();
            LOG.append("Batch working: ").append(snapshot(level, producer, consumer)).append('\n');
        }
        if (started && !saved) {
            int progress = logic.getProgress();
            int duration = logic.getDuration();
            if (logic.isWorking() && progress >= saveTarget && progress < duration) {
                captureSave(level, producer, consumer, logic);
                saved = true;
                complete(server, true, "Normal halt while the same " + CASE.structure + " native HU recipe "
                        + "was WORKING at " + progress + "/" + duration
                        + "; launcher must verify the saved world and the second JVM");
            }
        }
    }

    private static void placeProducerFixture(ServerLevel level) {
        BlockPos origin = CASE.producerOrigin();
        BlockPos producerMax = origin.offset(2, 3, 2);
        BlockPos consumerMin = CASE.consumerOrigin;
        BlockPos consumerMax = consumerMin.offset(CASE.sizeX - 1, CASE.sizeY - 1, CASE.sizeZ - 1);
        requireWholeBounds(level, "producer", origin, producerMax);
        requireWholeBounds(level, "consumer", consumerMin, consumerMax);
        require(!boxesOverlap(origin, producerMax, consumerMin, consumerMax),
                "The whole producer bounding box " + origin + ".." + producerMax + " and the whole consumer "
                        + "bounding box " + consumerMin + ".." + consumerMax + " must not overlap; only their "
                        + "adjacent heat faces may touch");

        Producer producer = placeProducer(level, origin, CASE.profile(), CASE.producerHatchTier(),
                CASE.producerSide);
        producerControllerPos = producer.controller();
        outputHatchPos = producer.outputHatch().getPos();
        fuelBusPos = producer.fuelBus().getPos();
        require(producerControllerPos.equals(origin.offset(1, 1, 2)),
                "Producer controller position changed: " + producerControllerPos);
        require(outputHatchPos.equals(origin.offset(CASE.producerOutputLocal)),
                "Producer output hatch must be at origin" + CASE.producerOutputLocal + ", found "
                        + outputHatchPos);
        require(producer.outputHatch().getFrontFacing()
                        == (CASE.producerSide ? Direction.EAST : Direction.UP),
                "Producer output hatch facing changed: " + producer.outputHatch().getFrontFacing());
        require(producer.machine().getProfile() == CASE.profile(),
                "Producer profile is " + producer.machine().getProfile() + ", expected " + CASE.profile());
        int typedCeiling = producer.machine().getProfile().maxTemperature();
        require(typedCeiling == PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID.maxTemperature(),
                "The typed " + CASE.profile() + " profile ceiling is " + typedCeiling
                        + " K, but this suite requires the high pressure grade's "
                        + PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID.maxTemperature() + " K for "
                        + CASE.structure);
        int effectiveCeiling = Math.min(typedCeiling,
                HeatHatchMachine.maxTemperatureForTier(CASE.producerHatchTier()));
        require(effectiveCeiling == CASE.expectedProducerTemperature,
                "The effective tier-" + CASE.producerHatchTier() + " output hatch ceiling for the "
                        + CASE.profile() + " source is " + effectiveCeiling + " K, but this suite requires "
                        + CASE.expectedProducerTemperature + " K for " + CASE.structure);
        HeatContainer heat = producer.outputHatch().getHeatContainer();
        require(heat.getHeatStored() == 0L && heat.getTemperature() == PrimitiveCombustorMachine.ROOM_TEMPERATURE,
                "Fresh producer output hatch must start at 0 HU / 293 K: " + heat);
        require(heat.getMaxTemperature() == CASE.consumerHeatMaxTemperature(),
                "Producer output hatch must accept " + CASE.consumerHeatMaxTemperature() + " K, found "
                        + heat.getMaxTemperature() + " K");
        require(heat.getHeatCapacity() > 0L, "Producer output hatch has no heat capacity");
        LOG.append("Placed ").append(CASE.profile()).append(" combustor controller=").append(producerControllerPos)
                .append(" outputHatch=").append(outputHatchPos)
                .append(" fuelBus=").append(fuelBusPos)
                .append(" outputCapacity=").append(heat.getHeatCapacity())
                .append("HU maxTemp=").append(heat.getMaxTemperature()).append("K\n");

        GTRecipe nativeRecipe = nativeRecipe(level);
        require(nativeRecipe != null, "The manager's native " + CASE.structure + " recipe ("
                + CASE.nativeDuration + " ticks, " + CASE.nativeHeatPerTick + " HU/t) is missing");
        nativeRecipeId = nativeRecipe.id.toString();
        LOG.append("Manager recipe: id=").append(nativeRecipeId)
                .append(" duration=").append(nativeRecipe.duration)
                .append(" euPerTick=").append(nativeRecipe.getInputEUt().getTotalEU())
                .append(" heatPerTick=").append(heat(nativeRecipe.getTickInputContents(HeatRecipeCapability.CAP)))
                .append(" temperature=").append(declaredTemperature(nativeRecipe)).append("K\n");
        assertContents(nativeRecipe);
    }

    private static void observeFirstBurn(PrimitiveCombustorMachine producer) {
        int progress = producer.getBurnProgress();
        require(progress >= 1, "Burning producer reports progress " + progress);
        long expectedDuration = (long) (COAL_BURN_TIME / 8) * CASE.profile().runtimeMultiplier();
        require(producer.getBurnDuration() == expectedDuration,
                "First burn duration " + producer.getBurnDuration() + " is not the profile's "
                        + expectedDuration + " ticks for one real coal");
        currentNominal = producer.getCurrentHeatPerTick();
        require(currentNominal > 0, "Burning producer reports no nominal HU/t");
        long generated = (long) Math.max(progress - 1, 0) * currentNominal;
        long expectedHeat = Math.min(generated, producer.getHeatBank().getHeatCapacity());
        require(producer.getHeatStored() == expectedHeat,
                "After the ignition tick the producer must hold exactly (progress-1)*HU, expected "
                        + expectedHeat + " HU but found " + producer.getHeatStored() + " HU");
        burnSeen = true;
        ignitions = 1;
        startLedger(producer);
    }

    private static void startLedger(PrimitiveCombustorMachine producer) {
        HeatContainer heat = outputHatch(producer).getHeatContainer();
        ServerLevel producerLevel = (ServerLevel) producer.getLevel();
        previousProducerHeat = heat.getHeatStored();
        previousProducerTemperature = heat.getTemperature();
        previousConsumerHeat = 0L;
        previousConsumerTemperature = PrimitiveCombustorMachine.ROOM_TEMPERATURE;
        previousGameTime = producerLevel.getGameTime();
        previousProgress = 0;
        previousDuration = 0;
        previousBurning = true;
        previousFormed = true;
        previousLogicWorking = false;
        previousBurnProgress = producer.getBurnProgress();
        previousBurnDuration = producer.getBurnDuration();
        previousFuelCount = ThermalChemistryRig.countAllItems(fuelBus(producerLevel));
        previousProducedFluids = 0L;
        previousProducedItems = 0L;
        ledgerActive = true;
        LOG.append("Heat ledger baseline: producer=").append(previousProducerHeat).append("HU/")
                .append(previousProducerTemperature).append("K gameTime=").append(previousGameTime)
                .append(" burnProgress=").append(previousBurnProgress).append(" fuelStack=")
                .append(previousFuelCount).append('\n');
    }

    private static void guardConsumerAbsent(ServerLevel level) {
        BlockPos controller = CASE.consumerOrigin.offset(CASE.controllerLocal);
        BlockPos heat = CASE.consumerOrigin.offset(CASE.heatLocal);
        require(MetaMachine.getMachine(level, controller) == null,
                "Consumer controller position " + controller + " is occupied before the consumer is installed");
        require(MetaMachine.getMachine(level, heat) == null,
                "Consumer heat hatch position " + heat + " is occupied before the consumer is installed");
    }

    // ------------------------------------------------------------------ production template

    /**
     * Places the shipped template and replaces only the ports this suite must change: the heat
     * input hatch is rebuilt at the same position/facing with the audited tier (LV stays LV for the
     * pond because 673 K is enough for 573 K, MV for the 873 K lava furnace), and the pond's LV
     * fluid input is rebuilt as HV so 32,000 mB fits. Item/fluid outputs are the shipped parts.
     */
    private static void installConsumer(ServerLevel level) {
        clearArea(level, CASE.consumerOrigin, CASE.consumerOrigin.offset(
                CASE.sizeX - 1, CASE.sizeY - 1, CASE.sizeZ - 1));
        var template = level.getServer().getStructureManager().getOrCreate(
                ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", CASE.structure));
        var size = template.getSize();
        if (size.getX() != CASE.sizeX || size.getY() != CASE.sizeY || size.getZ() != CASE.sizeZ) {
            throw new AssertionError("Real " + CASE.structure + " template is missing or not " + CASE.sizeX + "x"
                    + CASE.sizeY + "x" + CASE.sizeZ + ": " + size);
        }
        if (!template.placeInWorld(level, CASE.consumerOrigin, CASE.consumerOrigin,
                new StructurePlaceSettings(), level.random, 3)) {
            throw new AssertionError("Could not place the real " + CASE.structure + " template at "
                    + CASE.consumerOrigin);
        }

        BlockPos controller = null;
        BlockPos heatPosition = null;
        BlockPos itemInput = null;
        BlockPos itemOutput = null;
        List<BlockPos> fluidInputs = new ArrayList<>();
        List<BlockPos> fluidOutputs = new ArrayList<>();
        for (BlockPos position : BlockPos.betweenClosed(CASE.consumerOrigin,
                CASE.consumerOrigin.offset(CASE.sizeX - 1, CASE.sizeY - 1, CASE.sizeZ - 1))) {
            BlockPos pos = position.immutable();
            MetaMachine meta = MetaMachine.getMachine(level, pos);
            if (meta instanceof WorkableMultiblockMachine) {
                controller = pos;
            } else if (meta instanceof HeatHatchMachine hatch && !hatch.isExport) {
                heatPosition = pos;
            } else if (meta instanceof ItemBusPartMachine bus) {
                IO io = bus.getInventory().getHandlerIO();
                if (io.support(IO.IN)) itemInput = pos;
                if (io.support(IO.OUT)) itemOutput = pos;
            } else if (meta instanceof FluidHatchPartMachine hatch) {
                IO io = hatch.tank.getHandlerIO();
                if (io.support(IO.IN)) fluidInputs.add(pos);
                if (io.support(IO.OUT)) fluidOutputs.add(pos);
            }
        }
        require(controller != null, CASE.structure + " blueprint is missing its controller");
        require(heatPosition != null, CASE.structure + " blueprint is missing its heat input hatch");
        consumerControllerPos = controller;
        inputHatchPos = heatPosition;
        require(controller.equals(CASE.consumerOrigin.offset(CASE.controllerLocal)),
                CASE.structure + " controller must be at origin" + CASE.controllerLocal + ", found " + controller);
        require(heatPosition.equals(CASE.consumerOrigin.offset(CASE.heatLocal)),
                CASE.structure + " heat hatch must be at origin" + CASE.heatLocal + ", found " + heatPosition);
        Direction authoredFacing = facingOf(level, heatPosition);
        require(authoredFacing == (CASE.pond() ? Direction.DOWN : Direction.WEST),
                CASE.structure + " authored heat hatch facing was not preserved: " + authoredFacing);

        level.setBlockAndUpdate(heatPosition, ThermalChemistryRig.facing(
                ThermalMachines.HEAT_INPUT_HATCH[CASE.heatHatchTier()].getBlock(), authoredFacing));
        HeatHatchMachine heatInput = ThermalChemistryRig.machine(level, heatPosition, HeatHatchMachine.class);
        require(!heatInput.isExport, CASE.structure + " heat hatch must be an input hatch");
        require(heatInput.getHeatContainer().getMaxTemperature() == CASE.consumerHeatMaxTemperature(),
                CASE.structure + " heat hatch must accept " + CASE.consumerHeatMaxTemperature() + " K, found "
                        + heatInput.getHeatContainer().getMaxTemperature() + " K");

        itemInputPos = itemInput;
        itemOutputPos = itemOutput;
        require((itemInputPos == null) == (CASE.itemInputLocal == null),
                CASE.structure + " item input presence differs from the contract: " + itemInputPos);
        if (itemInputPos != null) {
            require(itemInputPos.equals(CASE.consumerOrigin.offset(CASE.itemInputLocal)),
                    CASE.structure + " item input bus must be at origin" + CASE.itemInputLocal + ", found "
                            + itemInputPos);
        }
        require((itemOutputPos == null) == (CASE.itemOutputLocal == null),
                CASE.structure + " item output presence differs from the contract: " + itemOutputPos);
        if (itemOutputPos != null) {
            require(itemOutputPos.equals(CASE.consumerOrigin.offset(CASE.itemOutputLocal)),
                    CASE.structure + " item output bus must be at origin" + CASE.itemOutputLocal + ", found "
                            + itemOutputPos);
        }

        require(fluidInputs.size() == (CASE.fluidInputLocal == null ? 0 : 1),
                CASE.structure + " must expose exactly " + (CASE.fluidInputLocal == null ? 0 : 1)
                        + " fluid input hatch, found " + fluidInputs);
        if (!fluidInputs.isEmpty()) {
            require(fluidInputs.get(0).equals(CASE.consumerOrigin.offset(CASE.fluidInputLocal)),
                    CASE.structure + " fluid input hatch must be at origin" + CASE.fluidInputLocal + ", found "
                            + fluidInputs);
            BlockPos pos = fluidInputs.get(0);
            Direction facing = facingOf(level, pos);
            require(facing == Direction.NORTH, CASE.structure + " fluid input must face north, found " + facing);
            level.setBlockAndUpdate(pos, ThermalChemistryRig.facing(
                    GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].getBlock(), facing));
            FluidHatchPartMachine hatch = ThermalChemistryRig.machine(level, pos, FluidHatchPartMachine.class);
            int capacity = hatchCapacity(List.of(hatch));
            require(capacity >= CASE.fluidInputTotal(),
                    CASE.structure + " fresh HV fluid input holds " + capacity + " mB, but the "
                            + CASE.expectedParallels + "-parallel batch needs " + CASE.fluidInputTotal() + " mB");
        }
        require(fluidOutputs.size() == (CASE.fluidOutputLocal == null ? 0 : 1),
                CASE.structure + " must expose exactly " + (CASE.fluidOutputLocal == null ? 0 : 1)
                        + " fluid output hatch, found " + fluidOutputs);
        if (!fluidOutputs.isEmpty()) {
            require(fluidOutputs.get(0).equals(CASE.consumerOrigin.offset(CASE.fluidOutputLocal)),
                    CASE.structure + " fluid output hatch must be at origin" + CASE.fluidOutputLocal
                            + ", found " + fluidOutputs);
            List<FluidHatchPartMachine> outputHatches = new ArrayList<>();
            for (BlockPos pos : fluidOutputs) {
                outputHatches.add(ThermalChemistryRig.machine(level, pos, FluidHatchPartMachine.class));
            }
            require(hatchCapacity(outputHatches) >= CASE.expectedFluidOutputTotal,
                    CASE.structure + " fluid output holds " + hatchCapacity(outputHatches) + " mB, but the batch "
                            + "produces " + CASE.expectedFluidOutputTotal + " mB");
        }
        fluidInputPositions = List.copyOf(fluidInputs);
        fluidOutputPositions = List.copyOf(fluidOutputs);

        LOG.append("Consumer template ").append(CASE.structure).append(" at ").append(CASE.consumerOrigin)
                .append(" controller=").append(consumerControllerPos)
                .append(" heatHatch=").append(inputHatchPos).append(" tier=").append(CASE.heatHatchTier())
                .append(" facing=").append(authoredFacing)
                .append(" itemInput=").append(itemInputPos)
                .append(" itemOutput=").append(itemOutputPos)
                .append(" fluidInputs=").append(fluidInputPositions.size())
                .append(" fluidOutputs=").append(fluidOutputPositions.size()).append('\n');
    }

    private static Direction facingOf(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).hasProperty(BlockStateProperties.FACING)
                ? level.getBlockState(pos).getValue(BlockStateProperties.FACING)
                : Direction.UP;
    }

    /** Clears only the footprint this suite owns before placing its own fixture. */
    private static void clearArea(ServerLevel level, BlockPos from, BlockPos to) {
        for (BlockPos position : BlockPos.betweenClosed(from, to)) {
            level.setBlockAndUpdate(position.immutable(),
                    net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
    }

    /**
     * Guards the complete inclusive fixture box, not just its minimum corner: every column must stay
     * inside the forced chunk (x/z 0..15) and every layer inside the level's valid build height.
     */
    private static void requireWholeBounds(ServerLevel level, String label, BlockPos min, BlockPos max) {
        require(min.getX() >= 0 && max.getX() <= 15 && min.getZ() >= 0 && max.getZ() <= 15,
                "The whole " + label + " bounding box " + min + ".." + max
                        + " must stay inside the forced chunk 0,0 (x/z 0..15)");
        require(min.getY() >= level.getMinBuildHeight() && max.getY() <= level.getMaxBuildHeight() - 1,
                "The whole " + label + " bounding box " + min + ".." + max
                        + " must stay inside the world build bounds "
                        + level.getMinBuildHeight() + ".." + (level.getMaxBuildHeight() - 1));
    }

    /** Inclusive box overlap; touching faces (a gap of zero on exactly one axis) are allowed. */
    private static boolean boxesOverlap(BlockPos aMin, BlockPos aMax, BlockPos bMin, BlockPos bMax) {
        return aMin.getX() <= bMax.getX() && bMin.getX() <= aMax.getX()
                && aMin.getY() <= bMax.getY() && bMin.getY() <= aMax.getY()
                && aMin.getZ() <= bMax.getZ() && bMin.getZ() <= aMax.getZ();
    }

    private static void loadInputs(Consumer consumer) {
        if (CASE.hasItemInput()) {
            Item item = CASE.itemInput();
            ItemBusPartMachine bus = consumer.itemInput();
            require(bus != null, CASE.structure + " has no item input bus for " + item);
            ItemStack wanted = new ItemStack(item, CASE.itemInputTotal());
            ItemStack remainder = bus.getInventory().insertItemInternal(0, wanted, false);
            require(remainder.isEmpty(), "Could not insert exactly " + CASE.itemInputTotal() + " " + item
                    + ", remainder " + remainder);
            require(ThermalChemistryRig.countItems(bus, wanted) == CASE.itemInputTotal(),
                    "Item input must hold exactly " + CASE.itemInputTotal() + " " + item + ": "
                            + ThermalChemistryRig.inventory(bus));
        }
        if (CASE.hasFluidInput()) {
            FluidStack wanted = CASE.fluidInputTotalStack();
            int filled = 0;
            for (FluidHatchPartMachine hatch : consumer.fluidInputs()) {
                if (filled >= wanted.getAmount()) break;
                FluidStack request = wanted.copy();
                request.setAmount(wanted.getAmount() - filled);
                filled += hatch.tank.fill(request, FluidAction.EXECUTE);
            }
            require(filled == wanted.getAmount(), "Could not insert exactly " + wanted.getAmount() + " mB "
                    + wanted.getFluid() + ", inserted " + filled + ": " + fluids(consumer.fluidInputs()));
            require(fluidTotal(consumer.fluidInputs()) == wanted.getAmount(),
                    "Fluid input must hold exactly " + wanted.getAmount() + " mB: "
                            + fluids(consumer.fluidInputs()));
        }
    }

    private static int hatchCapacity(List<FluidHatchPartMachine> hatches) {
        int total = 0;
        for (FluidHatchPartMachine hatch : hatches) {
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                total += hatch.tank.getTankCapacity(tank);
            }
        }
        return total;
    }

    // ------------------------------------------------------------------ shared observation

    private static void observe(ServerLevel level, PrimitiveCombustorMachine producer) {
        require(ledgerActive, "Heat ledger was observed before its baseline was recorded");
        Consumer consumer = consumer(level);
        HeatContainer producerHeat = outputHatch(producer).getHeatContainer();
        HeatContainer consumerHeat = consumer == null ? null : consumer.heatInput().getHeatContainer();
        RecipeLogic logic = consumer == null ? null : consumer.machine().getRecipeLogic();

        long producerNow = producerHeat.getHeatStored();
        long producerTemperature = producerHeat.getTemperature();
        long consumerNow = consumerHeat == null ? 0L : consumerHeat.getHeatStored();
        long consumerTemperature = consumerHeat == null
                ? PrimitiveCombustorMachine.ROOM_TEMPERATURE : consumerHeat.getTemperature();
        long gameTime = level.getGameTime();
        boolean formed = producer.isFormed();
        boolean burning = producer.isBurning();
        int burnProgress = producer.getBurnProgress();
        int burnDuration = producer.getBurnDuration();
        int fuelCount = ThermalChemistryRig.countAllItems(fuelBus(level));
        int progress = logic == null ? 0 : logic.getProgress();
        int duration = logic == null ? 0 : logic.getDuration();
        boolean working = logic != null && logic.isWorking();
        long producedFluids = consumer == null ? 0L : fluidTotal(consumer.fluidOutputs());
        long producedItems = consumer == null ? 0L : itemCount(consumer.itemOutput());

        require(gameTime == previousGameTime + 1L,
                "The heat ledger lost a world epoch: gameTime " + previousGameTime + " -> " + gameTime);
        require(fuelCount <= previousFuelCount,
                "Producer fuel stack grew without an external insert: " + previousFuelCount + " -> " + fuelCount);

        boolean completedNow = producedFluids > previousProducedFluids
                || producedItems > previousProducedItems;
        boolean startedNow = logic != null && !previousLogicWorking && working;
        boolean advanced = working && progress == previousProgress + 1;

        if (startedNow && acceptedFingerprint == null) {
            recordAcceptedRecipe(logic);
        }

        long demand;
        if (startedNow) {
            demand = progress > 0 ? acceptedHuPerTick : acceptedHuInitial;
        } else if (advanced || completedNow) {
            demand = acceptedHuPerTick;
        } else {
            demand = 0L;
        }

        boolean generation = previousFormed && previousBurning && previousBurnProgress > 0;
        long nominal = 0L;
        if (generation) {
            long factor = Math.max(previousProducerTemperature / CASE.profile().maxTemperature(), 1L);
            nominal = currentNominal * factor;
        }

        long delta = (producerNow - previousProducerHeat) + (consumerNow - previousConsumerHeat);
        long producerSpace = producerHeat.getHeatCapacity() - previousProducerHeat;
        boolean exact = generation && producerSpace >= nominal;
        boolean settled = previousFormed && formed;

        if (generation) {
            long accepted = delta + demand;
            require(accepted >= 0L,
                    "The ledger implies a negative accepted generation " + accepted + " (delta=" + delta
                            + ", demand=" + demand + "): " + snapshot(level, producer, consumer));
            require(accepted <= nominal,
                    "The ledger implies " + accepted + " HU accepted in one tick, above the nominal "
                            + nominal + ": " + snapshot(level, producer, consumer));
            if (exact) {
                require(accepted == nominal,
                        "Producer had room for the full nominal generation, so accepted must be " + nominal
                                + " HU but the combined stores changed by " + delta + " and demand was "
                                + demand + ": " + snapshot(level, producer, consumer));
                ledgerExactTicks++;
            } else {
                ledgerBoundedTicks++;
            }
            ledgerAccepted += accepted;
            ledgerNominal += nominal;
        } else if (settled) {
            require(delta == -demand,
                    "No burning tick must change the combined stores only by the real recipe demand "
                            + -demand + ", but they changed by " + delta
                            + ": " + snapshot(level, producer, consumer));
        }

        if (consumer != null && working) {
            require(consumerTemperature >= CASE.expectedTemperature,
                    "Consumer bank temperature dropped below the declared " + CASE.expectedTemperature
                            + " K while WORKING: " + consumerTemperature + "K; "
                            + snapshot(level, producer, consumer));
        }

        if (settled && (CASE.save() || resumeAdvanceSeen)) {
            assertBurnTemperatureLaw(level, producer, consumer, burning, burnProgress, burnDuration);
        }

        if (burning && burnProgress == 1 && previousBurnProgress != 1) {
            ignitions++;
            require(fuelCount == previousFuelCount - 1L,
                    "Ignition must consume exactly one real fuel item: fuel stack "
                            + previousFuelCount + " -> " + fuelCount
                            + ": " + snapshot(level, producer, consumer));
            currentNominal = producer.getCurrentHeatPerTick();
            require(currentNominal > 0, "Refuelled producer reports no nominal HU/t");
        }

        if (working) {
            if (progress == previousProgress + 1 || startedNow || completedNow) {
                if (CASE.resume() && !resumeAdvanceSeen && (advanced || completedNow)) {
                    LOG.append("Native controller scan resumed processing after ").append(resumeStartupTicks)
                            .append(" startup ticks; exact HU ledger retained\n");
                }
                resumeAdvanceSeen = true;
            } else if (progress == previousProgress && duration == previousDuration) {
                boolean available = consumer != null && consumer.machine().isRecipeLogicAvailable();
                boolean resumeStartup = CASE.resume() && previousLogicWorking && !resumeAdvanceSeen
                        && resumeStartupTicks < MAX_RESUME_STARTUP_TICKS
                        && (!available || !previousRecipeAvailable);
                require(resumeStartup,
                        "The working recipe moved from progress " + previousProgress + " to " + progress
                                + " instead of exactly one tick per world epoch (duration=" + duration
                                + ", available=" + available
                                + ", previousAvailable=" + previousRecipeAvailable
                                + "): " + snapshot(level, producer, consumer));
                resumeStartupTicks++;
            }
            if (!completedNow) {
                require(duration == acceptedDuration,
                        "The locked recipe duration changed from " + acceptedDuration + " to " + duration
                                + ": " + snapshot(level, producer, consumer));
            }
        } else if (previousLogicWorking && !completedNow) {
            throw new AssertionError("The batch left WORKING without producing its output: progress="
                    + progress + "/" + duration + "; " + snapshot(level, producer, consumer));
        }

        if (producedFluids != previousProducedFluids || producedItems != previousProducedItems) {
            require(completedNow, "The output changed without a completing working tick: "
                    + snapshot(level, producer, consumer));
        }

        if (advanced || completedNow) workTicks++;
        ledgerConsumed += demand;
        ledgerTicks++;
        previousLogicWorking = working;
        previousProducerHeat = producerNow;
        previousProducerTemperature = producerTemperature;
        previousConsumerHeat = consumerNow;
        previousConsumerTemperature = consumerTemperature;
        previousGameTime = gameTime;
        previousProgress = progress;
        previousDuration = duration;
        previousBurning = burning;
        previousFormed = formed;
        previousRecipeAvailable = consumer != null && consumer.machine().isRecipeLogicAvailable();
        previousBurnProgress = burnProgress;
        previousBurnDuration = burnDuration;
        previousFuelCount = fuelCount;
        previousProducedFluids = producedFluids;
        previousProducedItems = producedItems;
    }

    private static void recordAcceptedRecipe(RecipeLogic logic) {
        GTRecipe recipe = logic.getLastRecipe();
        GTRecipe origin = logic.getLastOriginRecipe();
        require(recipe != null, "Work started without a modified recipe");
        require(origin != null, "Work started without an origin recipe");
        require(nativeRecipeId != null, "The real manager recipe was not resolved before work started");
        require(origin.id.toString().equals(nativeRecipeId),
                "Work started with an unexpected native recipe: " + origin.id + " != " + nativeRecipeId);
        require(recipe.id.toString().equals(nativeRecipeId),
                "The applied recipe lost its native id: " + recipe.id);
        acceptedRecipe = recipe.id.toString();
        acceptedOrigin = origin.id.toString();
        acceptedParallels = recipe.parallels;
        acceptedDuration = recipe.duration;
        acceptedHuInitial = heat(recipe.getInputContents(HeatRecipeCapability.CAP));
        acceptedHuPerTick = heat(recipe.getTickInputContents(HeatRecipeCapability.CAP));
        acceptedFingerprint = fingerprint(recipe);
        acceptedCondition = temperatureConditions(recipe);
        acceptedStartProgress = logic.getProgress();
        require(acceptedDuration > 0, "The accepted recipe has no positive duration");
        require(acceptedParallels == CASE.expectedParallels,
                "The accepted recipe runs " + acceptedParallels + " parallels, expected exactly "
                        + CASE.expectedParallels + " for the loaded batch");
        require(acceptedDuration == CASE.expectedDuration,
                "The accepted recipe lasts " + acceptedDuration + " ticks, but the independent "
                        + "anchor for this batch is " + CASE.expectedDuration);
        require(acceptedHuInitial == 0L,
                "The native HU converter must not add an initial HU demand, found " + acceptedHuInitial);
        require(acceptedHuPerTick == CASE.expectedHeatPerTick,
                "The accepted recipe demands " + acceptedHuPerTick + " HU/t, but the independent anchor is "
                        + CASE.expectedHeatPerTick);
        require(declaredTemperature(recipe) == CASE.expectedTemperature,
                "The accepted recipe requires " + declaredTemperature(recipe) + " K, but the independent "
                        + "anchor is " + CASE.expectedTemperature + " K");
        assertAcceptedInputs(recipe);
        assertAcceptedOutputs(recipe);
        require(acceptedDuration > 0 && acceptedDuration < MAX_TICKS,
                "Accepted duration " + acceptedDuration + " cannot finish inside MAX_TICKS");
        LOG.append("Recorded accepted work start: recipe=").append(acceptedRecipe)
                .append(" origin=").append(acceptedOrigin)
                .append(" parallels=").append(acceptedParallels)
                .append(" duration=").append(acceptedDuration)
                .append(" startProgress=").append(acceptedStartProgress)
                .append(" huInitial=").append(acceptedHuInitial)
                .append(" huPerTick=").append(acceptedHuPerTick)
                .append(" fingerprint=").append(acceptedFingerprint).append('\n');
    }

    private static void assertBurnTemperatureLaw(ServerLevel level, PrimitiveCombustorMachine producer,
                                                 Consumer consumer, boolean burning,
                                                 int burnProgress, int burnDuration) {
        long temperatureNow = outputHatch(producer).getHeatContainer().getTemperature();
        boolean generation = previousBurnProgress > 0;
        boolean ignition = !previousBurning && burning && burnProgress == 1 && previousBurnProgress == 0;
        long expected;
        if (generation) {
            expected = Math.min(previousProducerTemperature + warmStep(), CASE.producerCeiling());
        } else if (ignition) {
            expected = Math.max(PrimitiveCombustorMachine.ROOM_TEMPERATURE, previousProducerTemperature - 1);
        } else if (!burning) {
            expected = Math.max(PrimitiveCombustorMachine.ROOM_TEMPERATURE, previousProducerTemperature - 1);
        } else {
            expected = previousProducerTemperature;
        }
        require(temperatureNow == expected,
                "Producer temperature law broken: previous=" + previousProducerTemperature + "K expected="
                        + expected + "K found=" + temperatureNow + "K burning=" + burning + " progress="
                        + burnProgress + '/' + burnDuration + "; " + snapshot(level, producer, consumer));
    }

    private static int warmStep() {
        return CASE.profile().highPressure() ? 2 : 1;
    }

    // ------------------------------------------------------------------ save capture

    private static void captureSave(ServerLevel level, PrimitiveCombustorMachine producer,
                                    Consumer consumer, RecipeLogic logic) {
        int progress = logic.getProgress();
        int duration = logic.getDuration();
        require(progress > 0 && progress < duration,
                "The halt must be inside the native HU recipe, found " + progress + "/" + duration);
        require(itemCount(consumer.itemInput()) == 0,
                "The batch item inputs must be consumed at work start: " + inventory(consumer.itemInput()));
        require(itemCount(consumer.itemOutput()) == 0,
                "No item product may exist while the batch is still working: " + inventory(consumer.itemOutput()));
        require(fluidTotal(consumer.fluidOutputs()) == 0,
                "No fluid product may exist while the batch is still working: " + fluids(consumer.fluidOutputs()));
        String currentFingerprint = fingerprint(logic.getLastRecipe());
        require(currentFingerprint.equals(acceptedFingerprint),
                "The working recipe changed from the accepted work-start record: " + currentFingerprint);

        HeatContainer producerHeat = outputHatch(producer).getHeatContainer();
        HeatContainer consumerHeat = consumer.heatInput().getHeatContainer();

        BEFORE.clear();
        BEFORE.setProperty("case", CASE.name());
        BEFORE.setProperty("nativeRecipeId", nativeRecipeId);
        BEFORE.setProperty("gameTime", Long.toString(level.getGameTime()));
        BEFORE.setProperty("saveTarget", Integer.toString(saveTarget));
        BEFORE.setProperty("ticks", Integer.toString(ticks));
        BEFORE.setProperty("ignitions", Integer.toString(ignitions));

        BEFORE.setProperty("producerController", ThermalChemistryRig.encode(producerControllerPos));
        BEFORE.setProperty("outputHatch", ThermalChemistryRig.encode(outputHatchPos));
        BEFORE.setProperty("fuelBus", ThermalChemistryRig.encode(fuelBusPos));
        BEFORE.setProperty("consumerController", ThermalChemistryRig.encode(consumerControllerPos));
        BEFORE.setProperty("inputHatch", ThermalChemistryRig.encode(inputHatchPos));
        BEFORE.setProperty("itemInput", itemInputPos == null ? "-" : ThermalChemistryRig.encode(itemInputPos));
        BEFORE.setProperty("itemOutput", itemOutputPos == null ? "-" : ThermalChemistryRig.encode(itemOutputPos));
        BEFORE.setProperty("fluidInputCount", Integer.toString(fluidInputPositions.size()));
        BEFORE.setProperty("fluidOutputCount", Integer.toString(fluidOutputPositions.size()));
        for (int i = 0; i < fluidInputPositions.size(); i++) {
            BEFORE.setProperty("fluidInput." + i, ThermalChemistryRig.encode(fluidInputPositions.get(i)));
        }
        for (int i = 0; i < fluidOutputPositions.size(); i++) {
            BEFORE.setProperty("fluidOutput." + i, ThermalChemistryRig.encode(fluidOutputPositions.get(i)));
        }

        BEFORE.setProperty("producerHeat", Long.toString(producerHeat.getHeatStored()));
        BEFORE.setProperty("producerTemp", Integer.toString(producerHeat.getTemperature()));
        BEFORE.setProperty("producerCapacity", Long.toString(producerHeat.getHeatCapacity()));
        BEFORE.setProperty("producerMaxTemp", Integer.toString(producerHeat.getMaxTemperature()));
        BEFORE.setProperty("consumerHeat", Long.toString(consumerHeat.getHeatStored()));
        BEFORE.setProperty("consumerTemp", Integer.toString(consumerHeat.getTemperature()));
        BEFORE.setProperty("consumerCapacity", Long.toString(consumerHeat.getHeatCapacity()));
        BEFORE.setProperty("consumerMaxTemp", Integer.toString(consumerHeat.getMaxTemperature()));
        BEFORE.setProperty("burnProgress", Integer.toString(producer.getBurnProgress()));
        BEFORE.setProperty("burnDuration", Integer.toString(producer.getBurnDuration()));
        BEFORE.setProperty("burning", Boolean.toString(producer.isBurning()));
        BEFORE.setProperty("throttle", Integer.toString(producer.getThrottle()));
        BEFORE.setProperty("workingEnabled", Boolean.toString(producer.isWorkingEnabled()));
        BEFORE.setProperty("currentHeatPerTick", Integer.toString(producer.getCurrentHeatPerTick()));
        BEFORE.setProperty("excessFuel", Integer.toString(producer.getExcessFuel()));
        BEFORE.setProperty("excessProjectedHeat", Integer.toString(producer.getExcessProjectedHeat()));
        BEFORE.setProperty("fuelCount", Integer.toString(ThermalChemistryRig.countAllItems(fuelBus(level))));

        BEFORE.setProperty("acceptedRecipe", acceptedRecipe);
        BEFORE.setProperty("acceptedOrigin", acceptedOrigin);
        BEFORE.setProperty("acceptedParallels", Integer.toString(acceptedParallels));
        BEFORE.setProperty("acceptedDuration", Integer.toString(acceptedDuration));
        BEFORE.setProperty("acceptedHuInitial", Long.toString(acceptedHuInitial));
        BEFORE.setProperty("acceptedHuPerTick", Long.toString(acceptedHuPerTick));
        BEFORE.setProperty("acceptedFingerprint", acceptedFingerprint);
        BEFORE.setProperty("acceptedCondition", acceptedCondition);
        BEFORE.setProperty("acceptedStartProgress", Integer.toString(acceptedStartProgress));
        BEFORE.setProperty("progress", Integer.toString(progress));
        BEFORE.setProperty("duration", Integer.toString(duration));
        BEFORE.setProperty("fingerprint", currentFingerprint);

        BEFORE.setProperty("itemInputCount", Integer.toString(itemCount(consumer.itemInput())));
        BEFORE.setProperty("itemOutputCount", Integer.toString(itemCount(consumer.itemOutput())));
        BEFORE.setProperty("fluidInputAmount", Integer.toString(fluidTotal(consumer.fluidInputs())));
        BEFORE.setProperty("fluidOutputAmount", Integer.toString(fluidTotal(consumer.fluidOutputs())));
        BEFORE.setProperty("chanceCache", chanceCacheTag(level));
        BEFORE.setProperty("ledgerNominal", Long.toString(ledgerNominal));
        BEFORE.setProperty("ledgerAccepted", Long.toString(ledgerAccepted));
        BEFORE.setProperty("ledgerConsumed", Long.toString(ledgerConsumed));
        BEFORE.setProperty("ledgerTicks", Long.toString(ledgerTicks));
        BEFORE.setProperty("ledgerExactTicks", Long.toString(ledgerExactTicks));
        BEFORE.setProperty("ledgerBoundedTicks", Long.toString(ledgerBoundedTicks));
        BEFORE.setProperty("workTicks", Long.toString(workTicks));

        recordNbt(level);
        try {
            StringWriter writer = new StringWriter();
            BEFORE.store(writer, "Evaporation/lava thermal dedicated restart measured pre-state");
            Files.writeString(statePath(), writer.toString(), StandardCharsets.UTF_8);
        } catch (Exception failure) {
            throw new IllegalStateException("Could not write the evaporation/lava restart state", failure);
        }
        LOG.append("Saved state: case=").append(CASE.name())
                .append(" gameTime=").append(level.getGameTime())
                .append(" progress=").append(progress).append('/').append(duration)
                .append(" ").append(snapshot(level, producer, consumer))
                .append(" burn=").append(producer.getBurnProgress()).append('/')
                .append(producer.getBurnDuration())
                .append(" fingerprint=").append(currentFingerprint)
                .append(" ledger(ticks=").append(ledgerTicks)
                .append(" nominal=").append(ledgerNominal)
                .append(" accepted=").append(ledgerAccepted)
                .append(" consumed=").append(ledgerConsumed)
                .append(" exact=").append(ledgerExactTicks)
                .append(" bounded=").append(ledgerBoundedTicks)
                .append(" workTicks=").append(workTicks).append(')').append('\n');
    }

    private static void recordNbt(ServerLevel level) {
        RECORDED.clear();
        RECORDED.put("producerController", producerControllerPos);
        RECORDED.put("outputHatch", outputHatchPos);
        RECORDED.put("fuelBus", fuelBusPos);
        RECORDED.put("consumerController", consumerControllerPos);
        RECORDED.put("inputHatch", inputHatchPos);
        if (itemInputPos != null) RECORDED.put("itemInput", itemInputPos);
        if (itemOutputPos != null) RECORDED.put("itemOutput", itemOutputPos);
        for (int i = 0; i < fluidInputPositions.size(); i++) {
            RECORDED.put("fluidInput" + i, fluidInputPositions.get(i));
        }
        for (int i = 0; i < fluidOutputPositions.size(); i++) {
            RECORDED.put("fluidOutput" + i, fluidOutputPositions.get(i));
        }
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

    // ------------------------------------------------------------------ second JVM (resume)

    private static void resumeStart(ServerLevel level) {
        if (initialized) return;
        loadState();
        require(CASE.name().equals(property("case")), "Saved state belongs to " + property("case")
                + ", but this process runs " + CASE.name());
        nativeRecipeId = property("nativeRecipeId");
        saveTarget = integer("saveTarget");
        ticks = integer("ticks");
        ignitions = integer("ignitions");

        producerControllerPos = decode("producerController");
        outputHatchPos = decode("outputHatch");
        fuelBusPos = decode("fuelBus");
        consumerControllerPos = decode("consumerController");
        inputHatchPos = decode("inputHatch");
        itemInputPos = "-".equals(property("itemInput")) ? null : decode("itemInput");
        itemOutputPos = "-".equals(property("itemOutput")) ? null : decode("itemOutput");
        int fluidInputCount = integer("fluidInputCount");
        int fluidOutputCount = integer("fluidOutputCount");
        List<BlockPos> inputFluids = new ArrayList<>();
        for (int i = 0; i < fluidInputCount; i++) inputFluids.add(decode("fluidInput." + i));
        List<BlockPos> outputFluids = new ArrayList<>();
        for (int i = 0; i < fluidOutputCount; i++) outputFluids.add(decode("fluidOutput." + i));
        fluidInputPositions = List.copyOf(inputFluids);
        fluidOutputPositions = List.copyOf(outputFluids);
        RECORDED.clear();
        RECORDED.put("producerController", producerControllerPos);
        RECORDED.put("outputHatch", outputHatchPos);
        RECORDED.put("fuelBus", fuelBusPos);
        RECORDED.put("consumerController", consumerControllerPos);
        RECORDED.put("inputHatch", inputHatchPos);
        if (itemInputPos != null) RECORDED.put("itemInput", itemInputPos);
        if (itemOutputPos != null) RECORDED.put("itemOutput", itemOutputPos);
        for (int i = 0; i < fluidInputPositions.size(); i++) {
            RECORDED.put("fluidInput" + i, fluidInputPositions.get(i));
        }
        for (int i = 0; i < fluidOutputPositions.size(); i++) {
            RECORDED.put("fluidOutput" + i, fluidOutputPositions.get(i));
        }

        acceptedRecipe = property("acceptedRecipe");
        acceptedOrigin = property("acceptedOrigin");
        acceptedParallels = integer("acceptedParallels");
        acceptedDuration = integer("acceptedDuration");
        acceptedHuInitial = longProperty("acceptedHuInitial");
        acceptedHuPerTick = longProperty("acceptedHuPerTick");
        acceptedFingerprint = property("acceptedFingerprint");
        acceptedCondition = property("acceptedCondition");
        acceptedStartProgress = integer("acceptedStartProgress");
        ledgerNominal = longProperty("ledgerNominal");
        ledgerAccepted = longProperty("ledgerAccepted");
        ledgerConsumed = longProperty("ledgerConsumed");
        ledgerTicks = longProperty("ledgerTicks");
        ledgerExactTicks = longProperty("ledgerExactTicks");
        ledgerBoundedTicks = longProperty("ledgerBoundedTicks");
        workTicks = longProperty("workTicks");

        level.setChunkForced(0, 0, true);
        level.getChunk(0, 0);

        PrimitiveCombustorMachine producer = producer(level);
        require(producer != null, "Producer multiblock was not restored before the first machine tick");
        Consumer consumer = consumer(level);
        require(consumer != null, "Consumer multiblock was not restored before the first machine tick");
        require(level.getGameTime() == longProperty("gameTime"),
                "World gameTime changed across save/load: " + level.getGameTime() + " != "
                        + BEFORE.getProperty("gameTime"));

        compareNbt(level);
        require(chanceCacheTag(level).equals(property("chanceCache")),
                "The persisted GTM chance cache changed across save/load: " + chanceCacheTag(level)
                        + " != " + property("chanceCache"));

        require(producer.getBurnProgress() == integer("burnProgress"),
                "Producer burn progress changed across save/load: " + producer.getBurnProgress());
        require(producer.getBurnDuration() == integer("burnDuration"),
                "Producer burn duration changed across save/load: " + producer.getBurnDuration());
        require(producer.isBurning() == Boolean.parseBoolean(property("burning")),
                "Producer burning state changed across save/load");
        require(producer.getThrottle() == integer("throttle"),
                "Producer throttle changed across save/load: " + producer.getThrottle());
        require(producer.isWorkingEnabled() == Boolean.parseBoolean(property("workingEnabled")),
                "Producer working-enabled state changed across save/load");
        require(producer.getCurrentHeatPerTick() == integer("currentHeatPerTick"),
                "Producer nominal HU/t changed across save/load: " + producer.getCurrentHeatPerTick());
        require(producer.getExcessFuel() == integer("excessFuel"),
                "Producer fuel carry changed across save/load");
        require(producer.getExcessProjectedHeat() == integer("excessProjectedHeat"),
                "Producer projected-heat carry changed across save/load");
        require(ThermalChemistryRig.countAllItems(fuelBus(level)) == integer("fuelCount"),
                "Producer fuel stack changed across save/load: " + inventory(fuelBus(level)));

        HeatContainer outputHeat = outputHatch(producer).getHeatContainer();
        HeatContainer inputHeat = inputHatch(level).getHeatContainer();
        require(outputHeat.getHeatStored() == longProperty("producerHeat"),
                "Output hatch HU changed across save/load: " + outputHeat.getHeatStored());
        require(outputHeat.getTemperature() == integer("producerTemp"),
                "Output hatch temperature changed across save/load");
        require(outputHeat.getHeatCapacity() == longProperty("producerCapacity"),
                "Output hatch capacity changed across save/load");
        require(outputHeat.getMaxTemperature() == integer("producerMaxTemp"),
                "Output hatch maximum temperature changed across save/load");
        require(inputHeat.getHeatStored() == longProperty("consumerHeat"),
                "Consumer input hatch HU changed across save/load: " + inputHeat.getHeatStored());
        require(inputHeat.getTemperature() == integer("consumerTemp"),
                "Consumer input hatch temperature changed across save/load");
        require(inputHeat.getHeatCapacity() == longProperty("consumerCapacity"),
                "Consumer input hatch capacity changed across save/load");
        require(inputHeat.getMaxTemperature() == integer("consumerMaxTemp"),
                "Consumer input hatch maximum temperature changed across save/load");
        require(producer.getProfile() == CASE.profile(),
                "Restored producer profile is " + producer.getProfile() + ", expected " + CASE.profile());
        int restoredTypedCeiling = producer.getProfile().maxTemperature();
        require(restoredTypedCeiling == PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID.maxTemperature(),
                "Restored producer profile ceiling " + restoredTypedCeiling + " K is not the high pressure "
                        + "grade's " + PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID.maxTemperature() + " K");
        int restoredEffectiveCeiling = Math.min(restoredTypedCeiling,
                HeatHatchMachine.maxTemperatureForTier(CASE.producerHatchTier()));
        require(restoredEffectiveCeiling == CASE.expectedProducerTemperature,
                "Restored effective producer ceiling " + restoredEffectiveCeiling + " K is not "
                        + CASE.expectedProducerTemperature + " K");

        RecipeLogic logic = consumer.machine().getRecipeLogic();
        require(logic.isWorking(), "Saved WORKING status was not restored, status=" + logic.getStatus());
        require(logic.getProgress() == integer("progress"),
                "Saved progress was not restored: " + logic.getProgress());
        require(logic.getDuration() == integer("duration"),
                "Saved duration was not restored: " + logic.getDuration());
        require(logic.getLastRecipe() != null, "Modified recipe was not restored");
        String restoredFingerprint = fingerprint(logic.getLastRecipe());
        require(restoredFingerprint.equals(property("fingerprint")),
                "Restored recipe/parallel/duration/HU/condition changed across save/load: "
                        + restoredFingerprint);
        require(restoredFingerprint.equals(acceptedFingerprint),
                "Restored recipe does not match the accepted work-start fingerprint");
        require(logic.getLastOriginRecipe() != null
                        && logic.getLastOriginRecipe().id.toString().equals(acceptedOrigin),
                "Origin recipe changed across save/load");
        require(nativeRecipeId.equals(acceptedOrigin),
                "Restored origin is not the resolved manager recipe");
        require(temperatureConditions(logic.getLastRecipe()).equals(acceptedCondition),
                "Temperature condition changed across save/load: "
                        + temperatureConditions(logic.getLastRecipe()));
        require(acceptedDuration == logic.getDuration(),
                "Restored duration differs from the accepted " + acceptedDuration);
        require(acceptedHuPerTick == heat(logic.getLastRecipe().getTickInputContents(HeatRecipeCapability.CAP)),
                "Restored per-tick HU demand differs from the accepted work-start record");
        require(acceptedHuInitial == heat(logic.getLastRecipe().getInputContents(HeatRecipeCapability.CAP)),
                "Restored initial HU demand differs from the accepted work-start record");
        assertAcceptedInputs(logic.getLastRecipe());
        assertAcceptedOutputs(logic.getLastRecipe());
        assertNativeManagerRecipe(level);

        require(itemCount(itemInput(level)) == integer("itemInputCount"),
                "Item input bus changed across save/load: " + inventory(itemInput(level)));
        require(itemCount(itemOutput(level)) == integer("itemOutputCount"),
                "Item output bus changed across save/load: " + inventory(itemOutput(level)));
        require(fluidTotal(fluidInputs(level)) == integer("fluidInputAmount"),
                "Fluid input hatches changed across save/load: " + fluids(fluidInputs(level)));
        require(fluidTotal(fluidOutputs(level)) == integer("fluidOutputAmount"),
                "Fluid output hatches changed across save/load: " + fluids(fluidOutputs(level)));

        previousProducerHeat = outputHeat.getHeatStored();
        previousProducerTemperature = outputHeat.getTemperature();
        previousConsumerHeat = inputHeat.getHeatStored();
        previousConsumerTemperature = inputHeat.getTemperature();
        previousGameTime = level.getGameTime();
        previousProgress = logic.getProgress();
        previousDuration = logic.getDuration();
        previousLogicWorking = logic.isWorking();
        previousRecipeAvailable = consumer.machine().isRecipeLogicAvailable();
        previousBurning = producer.isBurning();
        previousFormed = producer.isFormed();
        previousBurnProgress = producer.getBurnProgress();
        previousBurnDuration = producer.getBurnDuration();
        previousFuelCount = ThermalChemistryRig.countAllItems(fuelBus(level));
        previousProducedFluids = 0L;
        previousProducedItems = itemCount(itemOutput(level));
        currentNominal = producer.isBurning() ? producer.getCurrentHeatPerTick() : 0;
        ledgerActive = true;
        resumeAdvanceSeen = false;
        resumeStartupTicks = 0;

        initialized = true;
        LOG.append("Restored before the first machine tick: case=").append(CASE.name())
                .append(" gameTime=").append(level.getGameTime())
                .append(" progress=").append(logic.getProgress()).append('/').append(logic.getDuration())
                .append(" producer=").append(outputHeat.getHeatStored()).append("HU/")
                .append(outputHeat.getTemperature()).append("K")
                .append(" fingerprint=").append(restoredFingerprint)
                .append(" chanceCache=").append(chanceCacheTag(level))
                .append(" ledger(ticks=").append(ledgerTicks)
                .append(" nominal=").append(ledgerNominal)
                .append(" accepted=").append(ledgerAccepted)
                .append(" consumed=").append(ledgerConsumed)
                .append(" workTicks=").append(workTicks).append(")\n");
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
                        "Persisted NBT '" + key + "' of " + entry.getKey() + " at " + entry.getValue()
                                + " changed across save/load: '" + actual + "' != '" + expected + "'");
            }
            LOG.append("NBT ").append(entry.getKey()).append(" restored at ").append(entry.getValue())
                    .append(" size=").append(tag.size()).append('\n');
        }
    }

    private static void resumeEnd(MinecraftServer server, ServerLevel level) {
        timeout("while finishing the resumed " + CASE.structure + " batch");
        PrimitiveCombustorMachine producer = producer(level);
        require(producer != null, "Restored producer disappeared during the resumed batch");
        Consumer consumer = consumer(level);
        require(consumer != null, "Restored consumer disappeared during the resumed batch");
        observe(level, producer);

        if (!completed) {
            long producedFluids = fluidTotal(consumer.fluidOutputs());
            int producedItems = itemCount(consumer.itemOutput());
            if (producedFluids == 0 && producedItems == 0) {
                if (!consumer.machine().isFormed()) {
                    if (++resumeStartupTicks > MAX_RESUME_STARTUP_TICKS) {
                        throw new AssertionError("Consumer structure was not restored within "
                                + MAX_RESUME_STARTUP_TICKS + " ticks: " + snapshot(level, producer, consumer));
                    }
                }
                return;
            }
            verifyCompletedBatch(level, producer, consumer);
            completed = true;
            stable = 0;
            LOG.append("Resumed batch completed after ").append(workTicks).append(" total working ticks; ")
                    .append(snapshot(level, producer, consumer))
                    .append(" consumedHU=").append(ledgerConsumed)
                    .append(" nominalHU=").append(ledgerNominal)
                    .append(" acceptedHU=").append(ledgerAccepted)
                    .append(" discardedHU=").append(ledgerNominal - ledgerAccepted)
                    .append(" exactTicks=").append(ledgerExactTicks)
                    .append(" boundedTicks=").append(ledgerBoundedTicks)
                    .append(" ignitions=").append(ignitions).append('\n');
            return;
        }

        assertCompletionOutputs(level, consumer);
        if (++stable >= HOLD_TICKS) {
            complete(server, true, "Completed exactly one " + CASE.structure + " batch at "
                    + CASE.expectedTemperature + " K, held " + HOLD_TICKS
                    + " ticks without duplication and with a stable fuel ledger: "
                    + snapshot(level, producer, consumer));
        }
    }

    private static void verifyCompletedBatch(ServerLevel level, PrimitiveCombustorMachine producer,
                                             Consumer consumer) {
        RecipeLogic logic = consumer.machine().getRecipeLogic();
        require(!logic.isWorking(), "Recipe still reports WORKING after its product appeared");
        require(workTicks == acceptedDuration,
                "The observed batch advanced " + workTicks + " working ticks, but the accepted recipe "
                        + acceptedRecipe + " lasts " + acceptedDuration + " ticks");
        long expectedConsumption = acceptedHuInitial + acceptedHuPerTick * (long) acceptedDuration;
        require(ledgerConsumed == expectedConsumption,
                "The batch consumed " + ledgerConsumed + " HU in total, but the accepted recipe demands "
                        + expectedConsumption + " HU (" + acceptedHuInitial + " initial + "
                        + acceptedHuPerTick + "/tick for " + acceptedDuration + " ticks)");
        require(expectedConsumption == CASE.expectedTotalHeat(),
                "The audit anchor total " + CASE.expectedTotalHeat() + " HU differs from the accepted recipe "
                        + expectedConsumption + " HU");
        require(ledgerNominal >= ledgerAccepted,
                "The independent ledger records " + ledgerNominal + " HU generated and "
                        + ledgerAccepted + " HU accepted; accepted cannot exceed generated");
        require(ledgerNominal > ledgerAccepted,
                "A producer held at its full store must discard some of the nominal generation, but the "
                        + "ledger accepted all " + ledgerNominal + " HU; the capacity clamp is not being "
                        + "accounted");
        require(ledgerAccepted > 0L,
                "The independent ledger accepted no heat from the real burning producer");
        require(ledgerExactTicks + ledgerBoundedTicks > 0L,
                "The independent ledger observed no generating tick while the producer burned real coal");
        require(ledgerTicks > 0L, "The independent ledger recorded no observed world tick");
        require(ignitions >= CASE.expectedMinimumIgnitions,
                "The producer ignited only " + ignitions + " fuels, but the " + CASE.expectedDuration
                        + "-tick batch cannot be sustained by fewer than " + CASE.expectedMinimumIgnitions);
        require(ignitions <= COAL_COUNT,
                "The producer ignited " + ignitions + " fuels, but only " + COAL_COUNT
                        + " real coal were ever supplied; the source must not reset/reconsume fuel");
        require(ignitions + itemCount(fuelBus(level)) == COAL_COUNT,
                "Fuel ledger mismatch: " + COAL_COUNT + " supplied coal, " + ignitions
                        + " observed ignitions and " + itemCount(fuelBus(level))
                        + " coal left in the bus; the totals must be equal");
        require(itemCount(itemInput(level)) == 0,
                "Input must be consumed exactly once: " + inventory(itemInput(level)));
        require(fluidTotal(fluidInputs(level)) == 0,
                "Fluid input must be consumed exactly once: " + fluids(fluidInputs(level)));
        assertCompletionOutputs(level, consumer);
        LOG.append("Batch outputs verified: ").append(inventory(consumer.itemOutput()))
                .append(" fluids=").append(fluids(consumer.fluidOutputs())).append('\n');
    }

    /** Exact outputs of one completed batch, never a range. */
    private static void assertCompletionOutputs(ServerLevel level, Consumer consumer) {
        if (CASE.pond()) {
            ItemBusPartMachine bus = itemOutput(level);
            require(bus != null, "Pond item output bus disappeared");
            ItemStack salt = new ItemStack(CASE.outputItem(), 1);
            int actual = ThermalChemistryRig.countItems(bus, salt);
            require(actual == CASE.expectedItemOutputTotal,
                    "The pond produced " + actual + " " + CASE.outputItem() + ", but the deterministic OR "
                            + "chance law over " + CASE.expectedParallels + " runs and "
                            + CASE.nativeItemOutputEntries + " entries requires exactly "
                            + CASE.expectedItemOutputTotal + ": " + inventory(bus));
            require(itemCount(bus) == CASE.expectedItemOutputTotal,
                    "The pond produced items outside the four native salt chance entries: " + inventory(bus));
            require(fluidTotal(fluidOutputs(level)) == 0,
                    "The pond must not produce a fluid: " + fluids(fluidOutputs(level)));
        } else {
            require(itemCount(itemOutput(level)) == 0,
                    "The lava furnace must not produce an item: " + inventory(itemOutput(level)));
            FluidStack lava = CASE.fluidOutputTotal();
            int actual = hatchFluidAmount(fluidOutputs(level), lava);
            require(actual == lava.getAmount(),
                    "The lava furnace produced " + actual + " mB lava, expected exactly " + lava.getAmount()
                            + ": " + fluids(fluidOutputs(level)));
            require(fluidTotal(fluidOutputs(level)) == lava.getAmount(),
                    "The lava furnace produced unexpected fluid outputs: " + fluids(fluidOutputs(level)));
        }
    }

    // ------------------------------------------------------------------ recipe inspection

    private static GTRecipe nativeRecipe(ServerLevel level) {
        GTRecipe match = null;
        for (Recipe<?> raw : level.getRecipeManager().getRecipes()) {
            if (raw instanceof GTRecipe recipe && matchesNative(recipe)) {
                if (match != null) {
                    throw new AssertionError("More than one manager recipe matches the " + CASE.structure
                            + " batch: " + match.id + " and " + recipe.id);
                }
                match = recipe;
            }
        }
        return match;
    }

    private static boolean matchesNative(GTRecipe recipe) {
        if (recipe.duration != CASE.nativeDuration) return false;
        if (heat(recipe.getTickInputContents(HeatRecipeCapability.CAP)) != CASE.nativeHeatPerTick) return false;
        if (declaredTemperature(recipe) != CASE.expectedTemperature) return false;
        if (recipe.getInputEUt().getTotalEU() != 0L) return false;
        if (CASE.pond()) {
            if (!recipe.getInputContents(ItemRecipeCapability.CAP).isEmpty()) return false;
            if (recipeFluidAmount(recipe.getInputContents(FluidRecipeCapability.CAP),
                    CASE.nativeFluidInput()) != CASE.nativeFluidInputAmount) return false;
            if (!recipe.getOutputContents(FluidRecipeCapability.CAP).isEmpty()) return false;
            List<Content> outputs = recipe.getOutputContents(ItemRecipeCapability.CAP);
            if (outputs.size() != CASE.nativeItemOutputEntries) return false;
            for (Content content : outputs) {
                if (!firstItem(content).is(CASE.outputItem())) return false;
                if (itemContentAmount(content) != 1) return false;
                if (content.chance != 5000 || content.maxChance != 10000) return false;
            }
            return true;
        }
        if (itemContentAmount(recipe.getInputContents(ItemRecipeCapability.CAP), CASE.itemInput())
                != CASE.nativeItemInputCount) return false;
        if (!recipe.getInputContents(FluidRecipeCapability.CAP).isEmpty()) return false;
        if (!recipe.getOutputContents(ItemRecipeCapability.CAP).isEmpty()) return false;
        return recipeFluidAmount(recipe.getOutputContents(FluidRecipeCapability.CAP),
                CASE.nativeFluidOutput()) == 1000;
    }

    private static void assertNativeManagerRecipe(ServerLevel level) {
        GTRecipe recipe = nativeRecipe(level);
        require(recipe != null, "The recipe manager no longer holds the " + CASE.structure
                + " native recipe (" + CASE.nativeDuration + " ticks, " + CASE.nativeHeatPerTick + " HU/t)");
        require(nativeRecipeId == null || recipe.id.toString().equals(nativeRecipeId),
                "The resolved recipe changed: " + recipe.id + " != " + nativeRecipeId);
        nativeRecipeId = recipe.id.toString();
        assertContents(recipe);
    }

    private static void assertContents(GTRecipe recipe) {
        require(recipe != null, "The native manager recipe is missing");
        require(recipe.duration == CASE.nativeDuration,
                "Manager recipe duration changed: " + recipe.duration + " != " + CASE.nativeDuration);
        require(recipe.getInputEUt().getTotalEU() == 0L,
                "Manager recipe must not declare EU: " + recipe.getInputEUt().getTotalEU());
        require(heat(recipe.getTickInputContents(HeatRecipeCapability.CAP)) == CASE.nativeHeatPerTick,
                "Manager recipe HU/t changed: "
                        + heat(recipe.getTickInputContents(HeatRecipeCapability.CAP)));
        require(declaredTemperature(recipe) == CASE.expectedTemperature,
                "Manager recipe must declare " + CASE.expectedTemperature + " K: "
                        + declaredTemperature(recipe));

        nativeItemOutputs = List.copyOf(recipe.getOutputContents(ItemRecipeCapability.CAP));
        nativeFluidOutputs = List.copyOf(recipe.getOutputContents(FluidRecipeCapability.CAP));
        if (CASE.pond()) {
            require(recipe.getInputContents(ItemRecipeCapability.CAP).isEmpty(),
                    "Pond recipe must not consume an item: "
                            + itemsOf(recipe.getInputContents(ItemRecipeCapability.CAP)));
            require(recipeFluidAmount(recipe.getInputContents(FluidRecipeCapability.CAP),
                    CASE.nativeFluidInput()) == CASE.nativeFluidInputAmount,
                    "Pond recipe must consume exactly " + CASE.nativeFluidInputAmount + " mB salt water: "
                            + fluidsOf(recipe.getInputContents(FluidRecipeCapability.CAP)));
            require(nativeFluidOutputs.isEmpty(),
                    "Pond recipe must not output a fluid: " + fluidsOf(nativeFluidOutputs));
            require(nativeItemOutputs.size() == CASE.nativeItemOutputEntries,
                    "Pond recipe must keep four independent salt chance entries: "
                            + itemsOf(nativeItemOutputs));
            for (Content content : nativeItemOutputs) {
                ItemStack stack = firstItem(content);
                require(stack.is(CASE.outputItem()) && stack.getCount() == 1,
                        "Unexpected pond item output: " + stack);
                require(!isGuaranteed(content), "Pond salt output must stay chanced: " + content.chance);
                require(content.chance == 5000 && content.maxChance == 10000,
                        "Pond salt chance must stay 5000/10000, found " + content.chance + "/"
                                + content.maxChance);
                require(content.tierChanceBoost == 500,
                        "Pond raw salt tier chance boost must stay 500, found " + content.tierChanceBoost);
            }
        } else {
            require(recipe.getInputContents(FluidRecipeCapability.CAP).isEmpty(),
                    "Lava furnace recipe must not consume a fluid: "
                            + fluidsOf(recipe.getInputContents(FluidRecipeCapability.CAP)));
            require(itemContentAmount(recipe.getInputContents(ItemRecipeCapability.CAP),
                    CASE.itemInput()) == CASE.nativeItemInputCount,
                    "Lava furnace recipe must consume exactly " + CASE.nativeItemInputCount + " "
                            + CASE.itemInput() + ": "
                            + itemsOf(recipe.getInputContents(ItemRecipeCapability.CAP)));
            require(nativeItemOutputs.isEmpty(),
                    "Lava furnace recipe must not output an item: " + itemsOf(nativeItemOutputs));
            require(nativeFluidOutputs.size() == 1
                            && recipeFluidAmount(nativeFluidOutputs, CASE.nativeFluidOutput()) == 1000,
                    "Lava furnace recipe must output exactly 1000 mB lava per recipe: "
                            + fluidsOf(nativeFluidOutputs));
            require(isGuaranteed(nativeFluidOutputs.get(0)),
                    "The lava output must be guaranteed: " + nativeFluidOutputs.get(0).chance);
        }
    }

    /** The accepted (parallel-scaled) recipe still matches every audited input/output figure. */
    private static void assertAcceptedInputs(GTRecipe recipe) {
        if (CASE.pond()) {
            require(recipe.getInputContents(ItemRecipeCapability.CAP).isEmpty(),
                    "Accepted pond recipe must not declare an item input");
            require(recipeFluidAmount(recipe.getInputContents(FluidRecipeCapability.CAP),
                    CASE.nativeFluidInput()) == CASE.fluidInputTotal(),
                    "Accepted pond recipe consumes "
                            + fluidsOf(recipe.getInputContents(FluidRecipeCapability.CAP))
                            + ", expected exactly " + CASE.fluidInputTotal() + " mB salt water");
        } else {
            require(recipe.getInputContents(FluidRecipeCapability.CAP).isEmpty(),
                    "Accepted lava recipe must not declare a fluid input");
            require(itemContentAmount(recipe.getInputContents(ItemRecipeCapability.CAP),
                    CASE.itemInput()) == CASE.itemInputTotal(),
                    "Accepted lava recipe consumes "
                            + itemsOf(recipe.getInputContents(ItemRecipeCapability.CAP))
                            + ", expected exactly " + CASE.itemInputTotal() + " stone dust");
        }
    }

    private static void assertAcceptedOutputs(GTRecipe recipe) {
        List<Content> acceptedItems = recipe.getOutputContents(ItemRecipeCapability.CAP);
        List<Content> acceptedFluids = recipe.getOutputContents(FluidRecipeCapability.CAP);
        if (CASE.pond()) {
            require(acceptedItems.size() == CASE.nativeItemOutputEntries,
                    "Accepted pond recipe must keep the four native salt chance entries: "
                            + itemsOf(acceptedItems));
            require(acceptedFluids.isEmpty(), "Accepted pond recipe must not add a fluid output");
            for (Content content : acceptedItems) {
                ItemStack stack = firstItem(content);
                require(stack.is(CASE.outputItem()) && stack.getCount() == 1,
                        "Accepted pond output changed: " + stack);
                require(content.chance == 5000 && content.maxChance == 10000,
                        "Accepted pond output changed the 5000/10000 chance: " + content.chance + "/"
                                + content.maxChance);
                require(content.tierChanceBoost == 0,
                        "The pond processing copy must zero the tier chance boost, found "
                                + content.tierChanceBoost);
            }
        } else {
            require(acceptedItems.isEmpty(), "Accepted lava recipe must not add an item output");
            require(acceptedFluids.size() == 1
                            && recipeFluidAmount(acceptedFluids, CASE.fluidOutputTotal())
                            == CASE.expectedFluidOutputTotal,
                    "Accepted lava recipe must output exactly " + CASE.expectedFluidOutputTotal
                            + " mB lava: " + fluidsOf(acceptedFluids));
            Content content = acceptedFluids.get(0);
            require(isGuaranteed(content), "Accepted lava output must stay guaranteed");
        }
    }

    private static void verifyWorkingRecipe(ServerLevel level, RecipeLogic logic) {
        GTRecipe modified = logic.getLastRecipe();
        GTRecipe origin = logic.getLastOriginRecipe();
        require(modified != null, "Working recipe is null");
        require(origin != null, "Working recipe has no origin recipe");
        require(acceptedFingerprint != null,
                "The accepted work-start record was not observed before the batch started working");
        require(nativeRecipeId.equals(origin.id.toString()),
                "Applied origin recipe " + origin.id + " is not the resolved native recipe " + nativeRecipeId);
        require(nativeRecipeId.equals(modified.id.toString()),
                "Applied recipe id " + modified.id + " is not the native " + nativeRecipeId);
        require(modified.parallels == CASE.expectedParallels,
                "Applied recipe parallels " + modified.parallels + " != " + CASE.expectedParallels);
        require(modified.duration == CASE.expectedDuration,
                "The " + CASE.nativeDuration + "-tick native recipe converted to " + modified.duration
                        + " ticks, but the independent anchor is " + CASE.expectedDuration);
        long huInitial = heat(modified.getInputContents(HeatRecipeCapability.CAP));
        long huPerTick = heat(modified.getTickInputContents(HeatRecipeCapability.CAP));
        require(huInitial == 0L, "Applied recipe must not declare an initial HU demand: " + huInitial);
        require(huPerTick == CASE.expectedHeatPerTick,
                "Applied per-tick HU " + huPerTick + " != independent anchor " + CASE.expectedHeatPerTick);
        require(acceptedHuInitial == huInitial && acceptedHuPerTick == huPerTick,
                "The recorded work-start HU differs from the recipe that is actually working: "
                        + acceptedHuInitial + "+" + acceptedHuPerTick + "/t vs " + huInitial + "+"
                        + huPerTick + "/t");
        require(declaredTemperature(modified) == CASE.expectedTemperature,
                "Applied temperature " + declaredTemperature(modified) + " != anchor "
                        + CASE.expectedTemperature);
        require(modified.getInputContents(EURecipeCapability.CAP).isEmpty()
                        && modified.getTickInputContents(EURecipeCapability.CAP).isEmpty(),
                "Applied native recipe must declare no EU content at all");
        assertAcceptedInputs(modified);
        assertAcceptedOutputs(modified);
        require(acceptedRecipe.equals(modified.id.toString())
                        && acceptedOrigin.equals(origin.id.toString())
                        && acceptedParallels == modified.parallels
                        && acceptedDuration == modified.duration,
                "The recorded work-start record does not describe the recipe that is actually working");
        require(acceptedFingerprint.equals(fingerprint(modified)),
                "The working recipe changed from the accepted work-start record: "
                        + fingerprint(modified));
        require(acceptedCondition.equals(temperatureConditions(modified)),
                "The working recipe temperature condition changed from the accepted "
                        + acceptedCondition + " to " + temperatureConditions(modified));
        assertContents(nativeRecipe(level));
        LOG.append("Accepted applied recipe: ").append(acceptedFingerprint)
                .append(" origin=").append(acceptedOrigin)
                .append(" startProgress=").append(acceptedStartProgress).append('\n');
    }

    // ------------------------------------------------------------------ content helpers

    private static long heat(List<Content> contents) {
        if (contents == null || contents.isEmpty()) return 0L;
        long total = 0L;
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            Long amount = HeatRecipeCapability.CAP.of(content.getContent());
            if (amount != null) total += amount;
        }
        return total;
    }

    private static int declaredTemperature(GTRecipe recipe) {
        int required = -1;
        for (RecipeCondition<?> condition : recipe.conditions) {
            if (condition instanceof TemperatureCondition temperatureCondition) {
                required = Math.max(required, temperatureCondition.getMinKelvin());
            }
        }
        return required;
    }

    private static String temperatureConditions(GTRecipe recipe) {
        List<String> values = new ArrayList<>();
        for (RecipeCondition<?> condition : recipe.conditions) {
            if (condition instanceof TemperatureCondition temperatureCondition) {
                values.add(Integer.toString(temperatureCondition.getMinKelvin()));
            }
        }
        return String.join(",", values);
    }

    private static int itemContentAmount(List<Content> contents, Item item) {
        int total = 0;
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            if (firstItem(content).is(item)) total += itemContentAmount(content);
        }
        return total;
    }

    /**
     * Sums the amounts of all ingredient stacks matching {@code wanted} by fluid identity and NBT,
     * deliberately ignoring amount (Forge's {@code isFluidEqual}). Callers that need an exact
     * quantity assertion must check the summed total outside this helper.
     */
    private static int recipeFluidAmount(List<Content> contents, FluidStack wanted) {
        int total = 0;
        if (contents == null) return 0;
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            var ingredient = FluidRecipeCapability.CAP.of(content.getContent());
            for (FluidStack stack : ingredient.getStacks()) {
                if (stack.isFluidEqual(wanted)) total += stack.getAmount();
            }
        }
        return total;
    }

    private static String fluidsOf(List<Content> contents) {
        List<String> parts = new ArrayList<>();
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            var ingredient = FluidRecipeCapability.CAP.of(content.getContent());
            for (FluidStack stack : ingredient.getStacks()) {
                parts.add(stack.getAmount() + "x" + stack.getFluid());
            }
        }
        return parts.isEmpty() ? "none" : String.join(",", parts);
    }

    private static String itemsOf(List<Content> contents) {
        List<String> parts = new ArrayList<>();
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            for (ItemStack stack : ingredient.getItems()) {
                parts.add(stack.getCount() + "x" + stack.getItem());
            }
        }
        return parts.isEmpty() ? "none" : String.join(",", parts);
    }

    private static boolean isGuaranteed(Content content) {
        return content.chance <= 0 || content.chance >= content.maxChance;
    }

    private static ItemStack firstItem(Content content) {
        Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
        ItemStack[] stacks = ingredient.getItems();
        require(stacks.length > 0, "Native item content has no stack");
        return stacks[0];
    }

    private static FluidStack firstFluid(Content content) {
        var ingredient = FluidRecipeCapability.CAP.of(content.getContent());
        FluidStack[] stacks = ingredient.getStacks();
        require(stacks.length > 0, "Native fluid content has no stack");
        return stacks[0];
    }

    private static int itemContentAmount(Content content) {
        Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
        return ingredient instanceof SizedIngredient sized ? sized.getAmount() : 1;
    }

    private static int fluidContentAmount(Content content) {
        var ingredient = FluidRecipeCapability.CAP.of(content.getContent());
        int total = 0;
        for (FluidStack stack : ingredient.getStacks()) total += stack.getAmount();
        return total;
    }

    private static String fingerprint(GTRecipe recipe) {
        if (recipe == null) return "null";
        return recipe.id + "|duration=" + recipe.duration
                + "|heat=" + heat(recipe.getTickInputContents(HeatRecipeCapability.CAP))
                + "|initial=" + heat(recipe.getInputContents(HeatRecipeCapability.CAP))
                + "|temperature=" + temperatureConditions(recipe)
                + "|parallels=" + recipe.parallels
                + "|items=" + itemOutputsFingerprint(recipe)
                + "|fluids=" + fluidOutputsFingerprint(recipe);
    }

    private static String itemOutputsFingerprint(GTRecipe recipe) {
        List<String> parts = new ArrayList<>();
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            ItemStack stack = firstItem(content);
            parts.add(BuiltInRegistries.ITEM.getKey(stack.getItem()) + "x" + itemContentAmount(content)
                    + "@" + content.chance + "/" + content.maxChance + "+" + content.tierChanceBoost);
        }
        Collections.sort(parts);
        return parts.isEmpty() ? "none" : String.join(",", parts);
    }

    private static String fluidOutputsFingerprint(GTRecipe recipe) {
        List<String> parts = new ArrayList<>();
        for (Content content : recipe.getOutputContents(FluidRecipeCapability.CAP)) {
            parts.add(BuiltInRegistries.FLUID.getKey(firstFluid(content).getFluid()) + "x"
                    + fluidContentAmount(content)
                    + "@" + content.chance + "/" + content.maxChance + "+" + content.tierChanceBoost);
        }
        Collections.sort(parts);
        return parts.isEmpty() ? "none" : String.join(",", parts);
    }

    // ------------------------------------------------------------------ world probes

    private record Consumer(BlockPos origin, WorkableMultiblockMachine machine, HeatHatchMachine heatInput,
                            ItemBusPartMachine itemInput, ItemBusPartMachine itemOutput,
                            List<FluidHatchPartMachine> fluidInputs,
                            List<FluidHatchPartMachine> fluidOutputs) {}

    private static Consumer consumer(ServerLevel level) {
        if (consumerControllerPos == null) return null;
        try {
            WorkableMultiblockMachine machine = ThermalChemistryRig.machine(level, consumerControllerPos,
                    WorkableMultiblockMachine.class);
            return new Consumer(CASE.consumerOrigin, machine, inputHatch(level), itemInput(level),
                    itemOutput(level), fluidInputs(level), fluidOutputs(level));
        } catch (AssertionError missing) {
            return null;
        }
    }

    static int itemCount(ItemBusPartMachine bus) {
        return bus == null ? 0 : ThermalChemistryRig.countAllItems(bus);
    }

    static PrimitiveCombustorMachine producer(ServerLevel level) {
        return ThermalChemistryRig.machine(level, producerControllerPos, PrimitiveCombustorMachine.class);
    }

    static HeatHatchMachine outputHatch(PrimitiveCombustorMachine producer) {
        return ThermalChemistryRig.machine((ServerLevel) producer.getLevel(), outputHatchPos, HeatHatchMachine.class);
    }

    static HeatHatchMachine inputHatch(ServerLevel level) {
        return ThermalChemistryRig.machine(level, inputHatchPos, HeatHatchMachine.class);
    }

    static ItemBusPartMachine fuelBus(ServerLevel level) {
        return ThermalChemistryRig.machine(level, fuelBusPos, ItemBusPartMachine.class);
    }

    static ItemBusPartMachine itemInput(ServerLevel level) {
        return itemInputPos == null ? null
                : ThermalChemistryRig.machine(level, itemInputPos, ItemBusPartMachine.class);
    }

    static ItemBusPartMachine itemOutput(ServerLevel level) {
        return itemOutputPos == null ? null
                : ThermalChemistryRig.machine(level, itemOutputPos, ItemBusPartMachine.class);
    }

    static List<FluidHatchPartMachine> fluidInputs(ServerLevel level) {
        List<FluidHatchPartMachine> hatches = new ArrayList<>();
        for (BlockPos pos : fluidInputPositions) {
            hatches.add(ThermalChemistryRig.machine(level, pos, FluidHatchPartMachine.class));
        }
        return hatches;
    }

    static List<FluidHatchPartMachine> fluidOutputs(ServerLevel level) {
        List<FluidHatchPartMachine> hatches = new ArrayList<>();
        for (BlockPos pos : fluidOutputPositions) {
            hatches.add(ThermalChemistryRig.machine(level, pos, FluidHatchPartMachine.class));
        }
        return hatches;
    }

    static int fluidTotal(List<FluidHatchPartMachine> hatches) {
        return ThermalChemistryRig.totalFluid(hatches);
    }

    static int hatchFluidAmount(List<FluidHatchPartMachine> hatches, FluidStack wanted) {
        return ThermalChemistryRig.fluidAmount(hatches, wanted);
    }

    static String fluids(List<FluidHatchPartMachine> hatches) {
        return ThermalChemistryRig.fluids(hatches);
    }

    static String inventory(ItemBusPartMachine bus) {
        return bus == null ? "none" : ThermalChemistryRig.inventory(bus);
    }

    private static String chanceCacheTag(ServerLevel level) {
        return ThermalChemistryRig.nbtTag(level, consumerControllerPos).getCompound("chance_cache").toString();
    }

    private static String snapshot(ServerLevel level, PrimitiveCombustorMachine producer, Consumer consumer) {
        if (consumer == null) {
            return "producer=" + producer.getHeatStored() + "HU/" + producer.getTemperature() + "K burn="
                    + producer.getBurnProgress() + "/" + producer.getBurnDuration()
                    + " burning=" + producer.isBurning() + " formed=" + producer.isFormed()
                    + " consumer=absent";
        }
        RecipeLogic logic = consumer.machine().getRecipeLogic();
        return "producer=" + producer.getHeatStored() + "HU/" + producer.getTemperature() + "K burn="
                + producer.getBurnProgress() + "/" + producer.getBurnDuration()
                + " burning=" + producer.isBurning()
                + " consumer=" + consumer.heatInput().getHeatContainer().getHeatStored() + "HU/"
                + consumer.heatInput().getHeatContainer().getTemperature() + "K"
                + " logic=" + logic.getProgress() + "/" + logic.getDuration()
                + " formed=" + consumer.machine().isFormed()
                + " fluids(" + fluids(consumer.fluidOutputs()) + ")"
                + " items=" + inventory(consumer.itemOutput());
    }

    // ------------------------------------------------------------------ production fixture

    private record Producer(BlockPos origin, BlockPos controller, PrimitiveCombustorMachine machine,
                            HeatHatchMachine outputHatch, ItemBusPartMachine fuelBus) {}

    /**
     * Local clone of the documented 3x4x3 primitive solid combustor, parameterized by profile and
     * output hatch tier. It intentionally does not alter the shared
     * {@link ThermalChemistryRig#placeProducer} helper, which is pinned to the high pressure / MV
     * build used by the coal-chain suites.
     */
    private static Producer placeProducer(ServerLevel level, BlockPos origin, PrimitiveCombustorProfile profile,
                                          int outputHatchTier, boolean sideOutput) {
        String[][] aisles = {
                { "XXX", "CCC", "CCC", "CCC" },
                { "XXX", "C C", "C C", "CCC" },
                { "XXX", "CSC", "CCC", "CCC" }
        };
        Block tank = PrimitiveCombustorBlocks.tankFor(profile).get();
        Block firebox = PrimitiveCombustorBlocks.fireboxFor(profile).get();
        for (int z = 0; z < aisles.length; z++) {
            for (int y = 0; y < 4; y++) {
                String row = aisles[z][y];
                for (int x = 0; x < 3; x++) {
                    BlockPos pos = origin.offset(x, y, z);
                    switch (row.charAt(x)) {
                        case 'X' -> level.setBlockAndUpdate(pos, firebox.defaultBlockState());
                        case 'C' -> level.setBlockAndUpdate(pos, tank.defaultBlockState());
                        case 'S' -> level.setBlockAndUpdate(pos, ThermalChemistryRig.facing(
                                profile.highPressure()
                                        ? PrimitiveCombustors.HIGH_PRESSURE_SOLID.getBlock()
                                        : PrimitiveCombustors.LOW_PRESSURE_SOLID.getBlock(),
                                Direction.SOUTH));
                        default -> level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.AIR
                                .defaultBlockState());
                    }
                }
            }
        }
        BlockPos fuelBus = origin.offset(0, 0, 0);
        level.setBlockAndUpdate(fuelBus,
                ThermalChemistryRig.facing(GTMachines.ITEM_IMPORT_BUS[GTValues.MV].getBlock(), Direction.NORTH));
        BlockPos output = origin.offset(sideOutput ? 2 : 1, sideOutput ? 1 : 3, 1);
        level.setBlockAndUpdate(output, ThermalChemistryRig.facing(
                ThermalMachines.HEAT_OUTPUT_HATCH[outputHatchTier].getBlock(),
                sideOutput ? Direction.EAST : Direction.UP));

        BlockPos controller = origin.offset(1, 1, 2);
        PrimitiveCombustorMachine machine = ThermalChemistryRig.machine(level, controller,
                PrimitiveCombustorMachine.class);
        HeatHatchMachine hatch = ThermalChemistryRig.machine(level, output, HeatHatchMachine.class);
        ItemBusPartMachine bus = ThermalChemistryRig.machine(level, fuelBus, ItemBusPartMachine.class);
        if (!hatch.isExport) throw new AssertionError("Producer heat hatch must be an export hatch");
        return new Producer(origin, controller, machine, hatch, bus);
    }

    // ------------------------------------------------------------------ state and completion

    private static void timeout(String phase) {
        if (ticks++ > MAX_TICKS) {
            throw new AssertionError("Evaporation/lava thermal restart timed out after " + MAX_TICKS
                    + " ticks " + phase);
        }
    }

    private static void loadState() {
        try {
            BEFORE.load(new StringReader(Files.readString(statePath(), StandardCharsets.UTF_8)));
        } catch (Exception failure) {
            throw new IllegalStateException("Could not read the evaporation/lava restart state "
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
        return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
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

    private EvaporationLavaRestartTest() {}
}
