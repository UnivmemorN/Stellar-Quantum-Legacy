package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.PrimitiveCombustorMachine;
import dev.stellarquantum.steam.PrimitiveCombustorProfile;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.TemperatureCondition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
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
 * Real two-JVM restart acceptance of the two wood-chain thermal bioprocessing consumers.
 *
 * <p>The suite is parameterized over the two production consumers instead of copying the older
 * 1400-line chemistry probe twice:</p>
 * <ul>
 *     <li>{@code heat-brewing-vat-restart}: the shipped {@code heat_brewing_vat.nbt}, the native
 *     GTM brewing recipe {@code biomass_from_sapling} at one parallel (the bounded anchor that
 *     never needs the producer's 873 K ceiling after a refuel cool tick), i.e. raw 800 ticks /
 *     3 EU/t converted to 324 ticks / 7 HU/t with a 473 K requirement. The independent
 *     {@code ThermalOverclock} arithmetic is: one positive overclock (legacy EU reset to 1 -> 4),
 *     then the 0.9^2 temperature bonus, then the 7 HU/t floor;</li>
 *     <li>{@code heat-fermenter-restart}: the shipped {@code heat_fermenter.nbt}, the native GTM
 *     fermenting recipe {@code fermented_biomass} at its 16-parallel batch, i.e. raw 150 ticks /
 *     2 EU/t converted to 60 ticks / 7 HU/t at 873 K (one positive overclock, the documented
 *     legacy EU reset to 1 -> 4 and the 7 HU/t floor, then the 0.9^2 temperature bonus).</li>
 * </ul>
 *
 * <p>Each pair is two real JVMs on one isolated world, and neither pair shares a world or state
 * file with the other. The first JVM builds the real high pressure solid producer <em>beside</em>
 * the consumer (brewing producer origin = consumer origin + (-3,2,1), fermenter + (-3,-1,1)),
 * burns real coal and preheats it to its 873 K ceiling with no consumer attached. Only then is the
 * production consumer template installed, its shipped LV heat hatch is replaced by a fresh MV
 * hatch, its real item/fluid ports are loaded at exactly 16 parallels, and the batch is halted
 * around twenty working ticks by a normal {@code server.halt(false)}. The second JVM compares the
 * persisted block entity NBT, every heat/fuel/fluid/material figure and the recipe fingerprint
 * before its first machine tick, allows only the bounded native asynchronous multiblock rescan,
 * and then finishes exactly one batch and holds it for forty ticks.</p>
 *
 * <p>The heat oracle is the same independent one as the strong coal-chain restart acceptance:</p>
 * <ul>
 *     <li>a generation tick is exactly a tick whose <em>pre-tick</em> burn progress was active;
 *     the nominal HU is the ignition burn snapshot times the source integer temperature
 *     factor;</li>
 *     <li>the recipe demand is the accepted modified recipe's HU/t on every tick the recipe logic
 *     really advanced or completed one tick, including the completing transition tick whose
 *     progress GTM resets after producing the output;</li>
 *     <li>the combined producer+consumer store change must equal accepted generation minus
 *     demand. When the producer store had room for the whole nominal amount this is an exact
 *     equality; when it was full the accepted amount is only bounded and the overflow is
 *     recorded instead of pretending it was stored.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = "stellar_quantum_steam")
public final class BioprocessingRestartTest {

    private static final String SCENARIO = System.getProperty("sq.test.scenario", "");

    private enum Kind {
        // This test class is loaded before GTM's material event because it registers a Forge
        // event subscriber, so an enum constant must never read GTMaterials/Items at class load.
        // Only plain values live here; every material/fluid/ItemStack is created lazily below,
        // once the server is actually running.
        BREWING("heat-brewing-vat-restart", "heat_brewing_vat", 5, 6, 5,
                new BlockPos(5, 5, 5), -3, 2, 1,
                new BlockPos(2, 3, 0), new BlockPos(0, 3, 2),
                800, 3L, 1, 324, 7L, 473, true),
        FERMENTER("heat-fermenter-restart", "heat_fermenter", 5, 4, 5,
                new BlockPos(5, 5, 5), -3, -1, 1,
                new BlockPos(2, 0, 0), new BlockPos(0, 0, 2),
                150, 2L, 16, 60, 7L, 473, false);

        final String prefix;
        final String structure;
        final int sizeX, sizeY, sizeZ;
        final BlockPos consumerOrigin;
        final BlockPos producerOrigin;
        /** Controller / heat hatch local template coordinate inside the origin-minimum blueprint. */
        final BlockPos controllerLocal;
        final BlockPos heatLocal;
        final int nativeDuration;
        final long nativeEUPerTick;
        final int expectedParallels;
        final int expectedDuration;
        final long expectedHeatPerTick;
        final int expectedTemperature;
        /** True when the native recipe consumes one sapling per parallel (brewing). */
        final boolean itemInput;

        Kind(String prefix, String structure, int sizeX, int sizeY, int sizeZ, BlockPos consumerOrigin,
             int producerDX, int producerDY, int producerDZ, BlockPos controllerLocal, BlockPos heatLocal,
             int nativeDuration, long nativeEUPerTick, int expectedParallels, int expectedDuration,
             long expectedHeatPerTick, int expectedTemperature, boolean itemInput) {
            this.prefix = prefix;
            this.structure = structure;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
            this.consumerOrigin = consumerOrigin;
            this.producerOrigin = consumerOrigin.offset(producerDX, producerDY, producerDZ);
            this.controllerLocal = controllerLocal;
            this.heatLocal = heatLocal;
            this.nativeDuration = nativeDuration;
            this.nativeEUPerTick = nativeEUPerTick;
            this.expectedParallels = expectedParallels;
            this.expectedDuration = expectedDuration;
            this.expectedHeatPerTick = expectedHeatPerTick;
            this.expectedTemperature = expectedTemperature;
            this.itemInput = itemInput;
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

        Item itemInputPerParallel() {
            return itemInput ? Items.OAK_SAPLING : null;
        }

        int itemInputCountPerParallel() {
            return itemInput ? 1 : 0;
        }

        FluidStack fluidInputPerParallel() {
            return this == BREWING
                    ? GTMaterials.Water.getFluid(100)
                    : GTMaterials.Biomass.getFluid(100);
        }

        FluidStack fluidOutputPerParallel() {
            return this == BREWING
                    ? GTMaterials.Biomass.getFluid(100)
                    : GTMaterials.FermentedBiomass.getFluid(100);
        }

        int itemInputTotal() {
            return itemInputCountPerParallel() * expectedParallels;
        }

        FluidStack fluidInputTotal() {
            FluidStack perParallel = fluidInputPerParallel();
            return new FluidStack(perParallel.getFluid(), perParallel.getAmount() * expectedParallels);
        }

        FluidStack fluidOutputTotal() {
            FluidStack perParallel = fluidOutputPerParallel();
            return new FluidStack(perParallel.getFluid(), perParallel.getAmount() * expectedParallels);
        }

        /** Complete expected fluid output list (exactly one fraction for both suite cases). */
        List<FluidStack> fluidOutputs() {
            return List.of(fluidOutputTotal());
        }

        /** Complete expected fluid input list (exactly one consumed input for both suite cases). */
        List<FluidStack> fluidInputs() {
            return List.of(fluidInputTotal());
        }

        int itemOutputCount() {
            return 0;
        }
    }

    private static final Kind CASE = Kind.fromScenario(SCENARIO);
    private static final boolean ENABLED = CASE != null;

    private static final int MAX_TICKS = 4000;
    private static final int HOLD_TICKS = 40;
    /** Halts the resumed batch well inside the shortest native recipe (60 ticks). */
    private static final int MAX_SAVE_PROGRESS = 20;
    private static final int MAX_RESUME_STARTUP_TICKS = 160;
    /** Vanilla coal burn time, only used to derive the expected burn duration from the profile. */
    private static final int COAL_BURN_TIME = 1600;
    /** Plenty of real coal for the preheat plus the whole accelerated batch (one coal = 600 ticks). */
    private static final int COAL_COUNT = 16;
    private static final PrimitiveCombustorProfile PROFILE = PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID;

    private static final Properties BEFORE = new Properties();
    private static final StringBuilder LOG = new StringBuilder();
    private static final Map<String, BlockPos> RECORDED = new LinkedHashMap<>();

    /** Persisted keys compared across the two JVMs, read from the real block entity tag. */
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

    /** The real manager recipe resolved by its declared fields, never by a guessed type path. */
    private static String nativeRecipeId;
    private static String acceptedRecipe, acceptedOrigin, acceptedFingerprint, acceptedCondition;
    private static int acceptedParallels, acceptedDuration, acceptedStartProgress;
    private static long acceptedHuInitial, acceptedHuPerTick;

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
            require(server.isDedicatedServer(), "Wood bioprocess restart requires a dedicated server");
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
            // Isolated preheat: the consumer does not exist until the producer is really at 873 K
            // with a full store. Before that, the consumer positions must hold no machine at all.
            if (producer.isBurning()
                    && producer.getTemperature() >= PROFILE.maxTemperature()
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
            saveTarget = saveTarget(logic.getDuration());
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
        require(CASE.consumerOrigin.getX() >= 5 && CASE.consumerOrigin.getY() >= 5,
                "The documented workshop consumer origin must be at x>=5,y>=5: " + CASE.consumerOrigin);
        require((CASE.consumerOrigin.getX() >> 4) == 0 && (CASE.consumerOrigin.getZ() >> 4) == 0,
                "The whole fixture must stay inside the forced chunk 0,0: " + CASE.consumerOrigin);
        var producer = ThermalChemistryRig.placeSideProducer(level, CASE.producerOrigin);
        producerControllerPos = producer.controller();
        outputHatchPos = producer.outputHatch().getPos();
        fuelBusPos = producer.fuelBus().getPos();
        require(producerControllerPos.equals(CASE.producerOrigin.offset(1, 1, 2)),
                "Side producer controller position changed: " + producerControllerPos);
        require(outputHatchPos.equals(CASE.producerOrigin.offset(2, 1, 1)),
                "Side producer output hatch must be the east wall middle at origin+(2,1,1), found "
                        + outputHatchPos);
        require(producer.outputHatch().getFrontFacing() == Direction.EAST,
                "Side producer output hatch must face east, found "
                        + producer.outputHatch().getFrontFacing());
        HeatContainer heat = producer.outputHatch().getHeatContainer();
        require(heat.getHeatStored() == 0L && heat.getTemperature() == PrimitiveCombustorMachine.ROOM_TEMPERATURE,
                "Fresh producer output hatch must start at 0 HU / 293 K: " + heat);
        require(heat.getMaxTemperature() == PROFILE.maxTemperature(),
                "MV output hatch must accept " + PROFILE.maxTemperature() + " K, found "
                        + heat.getMaxTemperature() + " K");
        require(heat.getHeatCapacity() > 0L, "Producer output hatch has no heat capacity");
        LOG.append("Placed high pressure solid combustor controller=").append(producerControllerPos)
                .append(" sideOutputHatch=").append(outputHatchPos)
                .append(" fuelBus=").append(fuelBusPos)
                .append(" outputCapacity=").append(heat.getHeatCapacity())
                .append("HU maxTemp=").append(heat.getMaxTemperature()).append("K\n");
        GTRecipe nativeRecipe = nativeRecipe(level);
        FluidStack expectedOutput = CASE.fluidOutputPerParallel();
        require(nativeRecipe != null, "The manager's native recipe (" + CASE.nativeDuration + " ticks, "
                + CASE.nativeEUPerTick + " EU/t, " + expectedOutput.getAmount() + " mB "
                + expectedOutput.getFluid() + ") is missing");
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
        long expectedDuration = (long) (COAL_BURN_TIME / 8) * PROFILE.runtimeMultiplier();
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

    /**
     * Records the independent heat/fuel/output baseline at the real ignition. The producer is
     * preheated with no consumer attached, so the consumer store starts empty and every later
     * transfer is accounted by the combined delta.
     */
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
        require(com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level, controller) == null,
                "Consumer controller position " + controller + " is occupied before the consumer is installed");
        require(com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level, heat) == null,
                "Consumer heat hatch position " + heat + " is occupied before the consumer is installed");
    }

    private static void installConsumer(ServerLevel level) {
        var consumer = ThermalChemistryRig.placeWoodConsumer(level, CASE.structure, CASE.consumerOrigin,
                CASE.sizeX, CASE.sizeY, CASE.sizeZ);
        consumerControllerPos = consumer.machine().getPos();
        inputHatchPos = consumer.heatInput().getPos();
        require(consumerControllerPos.equals(CASE.consumerOrigin.offset(CASE.controllerLocal)),
                CASE.structure + " controller must be at origin" + CASE.controllerLocal + ", found "
                        + consumerControllerPos);
        require(inputHatchPos.equals(CASE.consumerOrigin.offset(CASE.heatLocal)),
                CASE.structure + " heat hatch must be at origin" + CASE.heatLocal + ", found " + inputHatchPos);
        require(consumer.heatInput().getFrontFacing() == Direction.WEST,
                CASE.structure + " heat hatch must face west, found "
                        + consumer.heatInput().getFrontFacing());
        require(level.getBlockState(inputHatchPos).hasProperty(BlockStateProperties.FACING)
                        && level.getBlockState(inputHatchPos).getValue(BlockStateProperties.FACING)
                        == Direction.WEST,
                CASE.structure + " authored heat hatch facing was not preserved");
        itemInputPos = consumer.itemInput() == null ? null : consumer.itemInput().getPos();
        itemOutputPos = consumer.itemOutput() == null ? null : consumer.itemOutput().getPos();
        List<BlockPos> fluidInputs = new ArrayList<>();
        for (FluidHatchPartMachine hatch : consumer.fluidInputs()) fluidInputs.add(hatch.getPos());
        List<BlockPos> fluidOutputs = new ArrayList<>();
        for (FluidHatchPartMachine hatch : consumer.fluidOutputs()) fluidOutputs.add(hatch.getPos());
        fluidInputPositions = List.copyOf(fluidInputs);
        fluidOutputPositions = List.copyOf(fluidOutputs);
        require(!fluidInputPositions.isEmpty(), CASE.structure + " has no single-tank fluid input hatch");
        require(!fluidOutputPositions.isEmpty(), CASE.structure + " has no single-tank fluid output hatch");
        require(itemInputPos != null || CASE.itemInputPerParallel() == null,
                CASE.structure + " must expose the item input bus of its recipe");
        require(itemOutputPos != null, CASE.structure + " must expose its item output bus");

        int inputCapacity = hatchCapacity(consumer.fluidInputs());
        int outputCapacity = hatchCapacity(consumer.fluidOutputs());
        require(inputCapacity >= CASE.fluidInputTotal().getAmount(),
                CASE.structure + " fluid inputs hold " + inputCapacity + " mB, but the "
                        + CASE.expectedParallels + "-parallel batch needs "
                        + CASE.fluidInputTotal().getAmount() + " mB");
        require(outputCapacity >= CASE.fluidOutputTotal().getAmount(),
                CASE.structure + " fluid outputs hold " + outputCapacity + " mB, but the "
                        + CASE.expectedParallels + "-parallel batch produces "
                        + CASE.fluidOutputTotal().getAmount() + " mB");
        LOG.append("Consumer template ").append(CASE.structure).append(" at ").append(CASE.consumerOrigin)
                .append(" controller=").append(consumerControllerPos)
                .append(" heatHatch=").append(inputHatchPos)
                .append(" itemInput=").append(itemInputPos)
                .append(" itemOutput=").append(itemOutputPos)
                .append(" fluidInputs=").append(fluidInputPositions.size())
                .append(" fluidInputCapacity=").append(inputCapacity)
                .append(" fluidOutputs=").append(fluidOutputPositions.size())
                .append(" fluidOutputCapacity=").append(outputCapacity).append('\n');
    }

    private static void loadInputs(ThermalChemistryRig.WoodConsumer consumer) {
        Item item = CASE.itemInputPerParallel();
        if (item != null) {
            ItemBusPartMachine bus = consumer.itemInput();
            require(bus != null, CASE.structure + " has no item input bus for " + item);
            ItemStack wanted = new ItemStack(item, CASE.itemInputTotal());
            ItemStack remainder = bus.getInventory().insertItemInternal(0, wanted, false);
            require(remainder.isEmpty(), "Could not insert exactly " + CASE.itemInputTotal() + " "
                    + item + ", remainder " + remainder);
            require(ThermalChemistryRig.countItems(bus, wanted) == CASE.itemInputTotal(),
                    "Item input must hold exactly " + CASE.itemInputTotal() + " " + item + ": "
                            + ThermalChemistryRig.inventory(bus));
        }
        FluidStack input = CASE.fluidInputPerParallel();
        int totalInput = CASE.fluidInputTotal().getAmount();
        int remaining = totalInput;
        for (FluidHatchPartMachine hatch : consumer.fluidInputs()) {
            if (remaining <= 0) break;
            int capacity = hatch.tank.getTankCapacity(0);
            int amount = Math.min(remaining, capacity);
            if (amount <= 0) continue;
            int filled = hatch.tank.fill(new FluidStack(input.getFluid(), amount), FluidAction.EXECUTE);
            require(filled == amount, "Fluid input fill failed for " + input.getFluid() + " at "
                    + hatch.getPos() + ": " + filled + " != " + amount);
            remaining -= filled;
        }
        require(remaining == 0, "Could not load the " + totalInput + " mB of " + input.getFluid()
                + " into the real fluid inputs; " + remaining + " mB are missing");
        require(hatchFluidAmount(consumer.fluidInputs(), CASE.fluidInputTotal()) == totalInput,
                "Fluid input hatches do not hold the loaded batch: " + fluids(consumer.fluidInputs()));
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

    /**
     * Verifies one world tick of the real side producer -> east MV wall hatch -> consumer chain.
     * This is the same independent oracle as the native HU coal-chain restart, adapted to the
     * parameterized wood-chain consumer; the accepted modified recipe must also match the
     * manually derived ThermalOverclock anchors of this exact batch before the halt.
     */
    private static void observe(ServerLevel level, PrimitiveCombustorMachine producer) {
        require(ledgerActive, "Heat ledger was observed before its baseline was recorded");
        ThermalChemistryRig.WoodConsumer consumer = consumer(level);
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
        long producedFluids = 0L;
        long producedItems = 0L;
        if (consumer != null) {
            for (FluidStack output : CASE.fluidOutputs()) {
                producedFluids += hatchFluidAmount(consumer.fluidOutputs(), output);
            }
            producedItems = itemCount(consumer.itemOutput());
        }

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

        // The producer generated on ticks whose pre-tick burn progress was active. Its burn
        // snapshot was fixed at ignition; the factor is the source integer temperature factor.
        boolean generation = previousFormed && previousBurning && previousBurnProgress > 0;
        long nominal = 0L;
        if (generation) {
            long factor = Math.max(previousProducerTemperature / PROFILE.maxTemperature(), 1L);
            nominal = currentNominal * factor;
        }

        long delta = (producerNow - previousProducerHeat) + (consumerNow - previousConsumerHeat);
        long producerSpace = producerHeat.getHeatCapacity() - previousProducerHeat;
        boolean exact = generation && producerSpace >= nominal;
        // A bounded native multiblock rescan after a restart must not mask a real overflow, but
        // it also must not count the rescan tick as a processing tick.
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
            // A fresh fuel ignition starts at progress 1 and consumes exactly one real fuel item;
            // the source must not reset or reconsume fuel.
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

    /** Records the only recipe identity used after completion. */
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
                        + "ThermalOverclock anchor for this batch is " + CASE.expectedDuration);
        require(acceptedHuInitial == 0L,
                "The electrical-to-HU converter must not add an initial HU demand, found "
                        + acceptedHuInitial);
        require(acceptedHuPerTick == CASE.expectedHeatPerTick,
                "The accepted recipe demands " + acceptedHuPerTick + " HU/t, but the independent "
                        + "ThermalOverclock anchor is " + CASE.expectedHeatPerTick);
        require(declaredTemperature(recipe) == CASE.expectedTemperature,
                "The accepted recipe requires " + declaredTemperature(recipe) + " K, but the "
                        + "independent ThermalOverclock anchor is " + CASE.expectedTemperature);
        require(recipeFluidAmount(recipe.getOutputContents(FluidRecipeCapability.CAP),
                        CASE.fluidOutputTotal()) == CASE.fluidOutputTotal().getAmount(),
                "The accepted parallel-scaled recipe does not output "
                        + CASE.fluidOutputTotal().getAmount() + " mB "
                        + CASE.fluidOutputPerParallel().getFluid() + ": "
                        + fluidsOf(recipe.getOutputContents(FluidRecipeCapability.CAP)));
        require(recipe.getOutputContents(ItemRecipeCapability.CAP).isEmpty(),
                "The accepted recipe must have no item outputs: "
                        + itemsOf(recipe.getOutputContents(ItemRecipeCapability.CAP)));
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

    /** Source warm-up/cool law, asserted independently on every settled tick. */
    private static void assertBurnTemperatureLaw(ServerLevel level, PrimitiveCombustorMachine producer,
                                                 ThermalChemistryRig.WoodConsumer consumer, boolean burning,
                                                 int burnProgress, int burnDuration) {
        long temperatureNow = outputHatch(producer).getHeatContainer().getTemperature();
        boolean generation = previousBurnProgress > 0;
        boolean ignition = !previousBurning && burning && burnProgress == 1 && previousBurnProgress == 0;
        long expected;
        if (generation) {
            expected = Math.min(previousProducerTemperature + warmStep(), PROFILE.maxTemperature());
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
        return PROFILE.highPressure() ? 2 : 1;
    }

    // ------------------------------------------------------------------ save capture

    private static void captureSave(ServerLevel level, PrimitiveCombustorMachine producer,
                                    ThermalChemistryRig.WoodConsumer consumer, RecipeLogic logic) {
        int progress = logic.getProgress();
        int duration = logic.getDuration();
        require(progress > 0 && progress < duration,
                "The halt must be inside the native HU recipe, found " + progress + "/" + duration);
        require(itemCount(consumer.itemInput()) == 0,
                "The batch inputs must be consumed at work start: " + inventory(consumer.itemInput()));
        require(itemCount(consumer.itemOutput()) == 0,
                "No product may exist while the batch is still working: " + inventory(consumer.itemOutput()));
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
        for (int i = 0; i < CASE.fluidOutputs().size(); i++) {
            FluidStack output = CASE.fluidOutputs().get(i);
            BEFORE.setProperty("output." + i, Integer.toString(hatchFluidAmount(consumer.fluidOutputs(), output)));
        }
        beforeInputs(consumer);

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
            BEFORE.store(writer, "Wood bioprocess dedicated restart measured pre-state");
            Files.writeString(statePath(), writer.toString(), StandardCharsets.UTF_8);
        } catch (Exception failure) {
            throw new IllegalStateException("Could not write the wood bioprocess restart state", failure);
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

    /** Persists the consumed inputs and the untouched (empty) outputs of the saved state. */
    private static void beforeInputs(ThermalChemistryRig.WoodConsumer consumer) {
        for (int i = 0; i < CASE.fluidInputs().size(); i++) {
            FluidStack input = CASE.fluidInputs().get(i);
            int remaining = hatchFluidAmount(consumer.fluidInputs(), input);
            BEFORE.setProperty("input." + i, Integer.toString(remaining));
        }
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
        var consumer = ThermalChemistryRig.machine(level, consumerControllerPos,
                WorkableMultiblockMachine.class);
        require(consumer != null, "Consumer multiblock was not restored before the first machine tick");
        require(level.getGameTime() == longProperty("gameTime"),
                "World gameTime changed across save/load: " + level.getGameTime() + " != "
                        + BEFORE.getProperty("gameTime"));

        compareNbt(level);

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

        RecipeLogic logic = consumer.getRecipeLogic();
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
        assertNativeManagerRecipe(level);
        require(nativeRecipeId.equals(nativeRecipe(level).id.toString()),
                "The resolved manager recipe changed across save/load");

        require(itemCount(itemInput(level)) == integer("itemInputCount"),
                "Item input bus changed across save/load: " + inventory(itemInput(level)));
        require(itemCount(itemOutput(level)) == integer("itemOutputCount"),
                "Item output bus changed across save/load: " + inventory(itemOutput(level)));
        require(fluidTotal(fluidInputs(level)) == integer("fluidInputAmount"),
                "Fluid input hatches changed across save/load: " + fluids(fluidInputs(level)));
        require(fluidTotal(fluidOutputs(level)) == integer("fluidOutputAmount"),
                "Fluid output hatches changed across save/load: " + fluids(fluidOutputs(level)));
        for (int i = 0; i < CASE.fluidInputs().size(); i++) {
            require(hatchFluidAmount(fluidInputs(level), CASE.fluidInputs().get(i)) == integer("input." + i),
                    "Saved consumed input " + CASE.fluidInputs().get(i).getFluid()
                            + " changed across save/load");
        }

        previousProducerHeat = outputHeat.getHeatStored();
        previousProducerTemperature = outputHeat.getTemperature();
        previousConsumerHeat = inputHeat.getHeatStored();
        previousConsumerTemperature = inputHeat.getTemperature();
        previousGameTime = level.getGameTime();
        previousProgress = logic.getProgress();
        previousDuration = logic.getDuration();
        previousLogicWorking = logic.isWorking();
        previousRecipeAvailable = consumer.isRecipeLogicAvailable();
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
        var consumer = consumer(level);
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

        // Stable hold: exactly one batch must exist, and no duplicate output may appear.
        for (FluidStack output : CASE.fluidOutputs()) {
            require(hatchFluidAmount(consumer.fluidOutputs(), output) == output.getAmount(),
                    "Output " + output.getFluid() + " changed during the hold: "
                            + fluids(consumer.fluidOutputs()));
        }
        require(itemCount(consumer.itemOutput()) == CASE.itemOutputCount(),
                "Item output changed during the hold: " + inventory(consumer.itemOutput()));
        if (++stable >= HOLD_TICKS) {
            complete(server, true, "Completed exactly one " + CASE.structure + " batch at 873 K, held "
                    + HOLD_TICKS + " ticks without duplication and with a stable fuel ledger: "
                    + snapshot(level, producer, consumer));
        }
    }

    private static void verifyCompletedBatch(ServerLevel level, PrimitiveCombustorMachine producer,
                                             ThermalChemistryRig.WoodConsumer consumer) {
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
        require(ignitions <= COAL_COUNT,
                "The producer ignited " + ignitions + " fuels, but only " + COAL_COUNT
                        + " real coal were ever supplied; the source must not reset/reconsume fuel");
        // Exact material ledger: every supplied coal is either still in the fuel bus or was the
        // fuel of exactly one observed ignition; no coal may silently disappear or be recreated.
        require(ignitions + itemCount(fuelBus(level)) == COAL_COUNT,
                "Fuel ledger mismatch: " + COAL_COUNT + " supplied coal, " + ignitions
                        + " observed ignitions and " + itemCount(fuelBus(level))
                        + " coal left in the bus; the totals must be equal");
        require(itemCount(itemInput(level)) == 0,
                "Input must be consumed exactly once: " + inventory(itemInput(level)));
        for (FluidStack input : CASE.fluidInputs()) {
            require(hatchFluidAmount(fluidInputs(level), input) == 0,
                    "Input " + input.getFluid() + " must be consumed exactly once: "
                            + fluids(fluidInputs(level)));
        }
        for (FluidStack output : CASE.fluidOutputs()) {
            require(hatchFluidAmount(consumer.fluidOutputs(), output) == output.getAmount(),
                    "Resumed batch produced the wrong " + output.getFluid() + " amount: "
                            + hatchFluidAmount(consumer.fluidOutputs(), output) + " != " + output.getAmount()
                            + " (" + fluids(consumer.fluidOutputs()) + ")");
        }
        require(itemCount(consumer.itemOutput()) == CASE.itemOutputCount(),
                "Resumed batch produced the wrong item output: " + inventory(consumer.itemOutput()));
        require(fluidTotal(consumer.fluidInputs()) == 0,
                "Fluid inputs must be consumed exactly once: " + fluids(consumer.fluidInputs()));
        LOG.append("Batch outputs verified: ").append(fluids(consumer.fluidOutputs()))
                .append(" items=").append(inventory(consumer.itemOutput())).append('\n');
    }

    // ------------------------------------------------------------------ recipe inspection

    /**
     * Resolves the one real manager recipe the suite is allowed to run, by its declared fields
     * instead of a guessed type path. The root tooling verified that GTM 7.5.3 ships exactly one
     * brewing recipe with 800 ticks / 3 EU/t / water 100 -> biomass 100 (the sapling recipe) and
     * exactly one fermenting recipe with 150 ticks / 2 EU/t / biomass 100 -> fermented biomass 100.
     */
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
        if (recipe.getInputEUt().getTotalEU() != CASE.nativeEUPerTick) return false;
        if (heat(recipe.getTickInputContents(HeatRecipeCapability.CAP)) != 0L) return false;
        if (declaredTemperature(recipe) != -1) return false;
        FluidStack output = CASE.fluidOutputPerParallel();
        FluidStack input = CASE.fluidInputPerParallel();
        if (recipeFluidAmount(recipe.getOutputContents(FluidRecipeCapability.CAP), output)
                != output.getAmount()) return false;
        if (recipeFluidAmount(recipe.getInputContents(FluidRecipeCapability.CAP), input)
                != input.getAmount()) return false;
        if (CASE.itemInputPerParallel() != null
                && recipe.getInputContents(ItemRecipeCapability.CAP).isEmpty()) return false;
        return true;
    }

    private static void assertNativeManagerRecipe(ServerLevel level) {
        GTRecipe recipe = nativeRecipe(level);
        require(recipe != null, "The recipe manager no longer holds the " + CASE.structure
                + " native recipe (" + CASE.nativeDuration + " ticks, " + CASE.nativeEUPerTick + " EU/t)");
        require(nativeRecipeId == null || recipe.id.toString().equals(nativeRecipeId),
                "The resolved recipe changed: " + recipe.id + " != " + nativeRecipeId);
        nativeRecipeId = recipe.id.toString();
        assertContents(recipe);
    }

    /** The manager recipe still describes the source inputs and every source fraction. */
    private static void assertContents(GTRecipe recipe) {
        require(recipe != null, "The native manager recipe is missing");
        require(recipe.duration == CASE.nativeDuration,
                "Manager recipe duration changed: " + recipe.duration + " != " + CASE.nativeDuration);
        require(recipe.getInputEUt().getTotalEU() == CASE.nativeEUPerTick,
                "Manager recipe EU/t changed: " + recipe.getInputEUt().getTotalEU());
        require(heat(recipe.getTickInputContents(HeatRecipeCapability.CAP)) == 0L,
                "Manager recipe must not declare HU before the converter runs");
        require(declaredTemperature(recipe) == -1,
                "Manager recipe must not declare a heat temperature condition");
        FluidStack input = CASE.fluidInputPerParallel();
        FluidStack output = CASE.fluidOutputPerParallel();
        require(recipeFluidAmount(recipe.getInputContents(FluidRecipeCapability.CAP), input)
                        == input.getAmount(),
                "Manager recipe lost the " + input.getAmount() + " mB " + input.getFluid() + " input");
        require(recipeFluidAmount(recipe.getOutputContents(FluidRecipeCapability.CAP), output)
                        == output.getAmount(),
                "Manager recipe lost the " + output.getAmount() + " mB " + output.getFluid() + " output");
        Item itemInput = CASE.itemInputPerParallel();
        if (itemInput != null) {
            require(itemContentAmount(recipe.getInputContents(ItemRecipeCapability.CAP))
                            == CASE.itemInputCountPerParallel(),
                    "Manager recipe must consume exactly " + CASE.itemInputCountPerParallel()
                            + " item(s) per parallel");
        }
        require(recipe.getOutputContents(ItemRecipeCapability.CAP).isEmpty(),
                "Manager recipe must not have item outputs: "
                        + itemsOf(recipe.getOutputContents(ItemRecipeCapability.CAP)));
    }

    /**
     * Confirms that the recipe the logic is running is the one the independent observer already
     * accepted at work start, and that the accepted fingerprint equals the manually derived
     * {@code ThermalOverclock} anchors of this exact batch.
     */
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
                "The " + CASE.nativeDuration + "-tick, " + CASE.nativeEUPerTick + " EU/t recipe converted to "
                        + modified.duration + " ticks, but the independent ThermalOverclock anchor is "
                        + CASE.expectedDuration);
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
                "Applied temperature " + declaredTemperature(modified) + " != independent anchor "
                        + CASE.expectedTemperature);
        require(modified.getInputContents(EURecipeCapability.CAP).isEmpty()
                        && modified.getTickInputContents(EURecipeCapability.CAP).isEmpty(),
                "Applied native recipe must declare no EU content at all");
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

    private static int itemContentAmount(List<Content> contents) {
        int total = 0;
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            total += ingredient instanceof SizedIngredient sized ? sized.getAmount() : 1;
        }
        return total;
    }

    private static int itemAmount(List<Content> contents, Item item) {
        int total = 0;
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            for (ItemStack stack : ingredient.getItems()) {
                if (stack.is(item)) {
                    total += ingredient instanceof SizedIngredient sized ? sized.getAmount() : stack.getCount();
                    break;
                }
            }
        }
        return total;
    }

    private static int recipeFluidAmount(List<Content> contents, FluidStack wanted) {
        int total = 0;
        if (contents == null) return 0;
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            var ingredient = FluidRecipeCapability.CAP.of(content.getContent());
            for (FluidStack stack : ingredient.getStacks()) {
                if (stack.isFluidStackIdentical(wanted)) total += stack.getAmount();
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

    private static String fingerprint(GTRecipe recipe) {
        if (recipe == null) return "null";
        return recipe.id + "|duration=" + recipe.duration
                + "|heat=" + heat(recipe.getTickInputContents(HeatRecipeCapability.CAP))
                + "|initial=" + heat(recipe.getInputContents(HeatRecipeCapability.CAP))
                + "|temperature=" + temperatureConditions(recipe)
                + "|parallels=" + recipe.parallels;
    }

    // ------------------------------------------------------------------ world probes

    /** The installed consumer, or null while the save process has not installed it yet. */
    private static ThermalChemistryRig.WoodConsumer consumer(ServerLevel level) {
        if (consumerControllerPos == null) return null;
        try {
            WorkableMultiblockMachine machine = ThermalChemistryRig.machine(level, consumerControllerPos,
                    WorkableMultiblockMachine.class);
            return new ThermalChemistryRig.WoodConsumer(CASE.consumerOrigin, machine, inputHatch(level),
                    itemInput(level), itemOutput(level), fluidInputs(level), fluidOutputs(level));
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
        return itemInputPos == null ? null : ThermalChemistryRig.machine(level, itemInputPos, ItemBusPartMachine.class);
    }

    static ItemBusPartMachine itemOutput(ServerLevel level) {
        return itemOutputPos == null ? null : ThermalChemistryRig.machine(level, itemOutputPos,
                ItemBusPartMachine.class);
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
        int total = 0;
        for (FluidHatchPartMachine hatch : hatches) {
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                total += hatch.tank.getFluidInTank(tank).getAmount();
            }
        }
        return total;
    }

    static int hatchFluidAmount(List<FluidHatchPartMachine> hatches, FluidStack wanted) {
        int total = 0;
        for (FluidHatchPartMachine hatch : hatches) {
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                FluidStack stack = hatch.tank.getFluidInTank(tank);
                if (stack.isFluidStackIdentical(wanted)) total += stack.getAmount();
            }
        }
        return total;
    }

    static String fluids(List<FluidHatchPartMachine> hatches) {
        List<String> parts = new ArrayList<>();
        for (FluidHatchPartMachine hatch : hatches) {
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                FluidStack stack = hatch.tank.getFluidInTank(tank);
                if (!stack.isEmpty()) {
                    parts.add(ThermalChemistryRig.encode(hatch.getPos()) + "#" + tank + "="
                            + stack.getAmount() + "x" + stack.getFluid());
                }
            }
        }
        return parts.isEmpty() ? "empty" : String.join(",", parts);
    }

    static String inventory(ItemBusPartMachine bus) {
        return bus == null ? "none" : ThermalChemistryRig.inventory(bus);
    }

    private static String snapshot(ServerLevel level, PrimitiveCombustorMachine producer,
                                   ThermalChemistryRig.WoodConsumer consumer) {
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

    // ------------------------------------------------------------------ state and completion

    private static int saveTarget(int duration) {
        if (duration <= 1) {
            throw new AssertionError("Native recipe duration " + duration + " is too short to halt between two JVMs");
        }
        int target = Math.min(MAX_SAVE_PROGRESS, Math.max(1, duration / 2));
        target = Math.min(target, duration - 1);
        require(target > 0 && target < duration,
                "The mid-process halt target " + target + " must be inside the " + duration
                        + "-tick batch");
        return target;
    }

    private static void timeout(String phase) {
        if (ticks++ > MAX_TICKS) {
            throw new AssertionError("Wood bioprocess restart timed out after " + MAX_TICKS + " ticks " + phase);
        }
    }

    private static void loadState() {
        try {
            BEFORE.load(new StringReader(Files.readString(statePath(), StandardCharsets.UTF_8)));
        } catch (Exception failure) {
            throw new IllegalStateException("Could not read the wood bioprocess restart state "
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

    private BioprocessingRestartTest() {}
}
