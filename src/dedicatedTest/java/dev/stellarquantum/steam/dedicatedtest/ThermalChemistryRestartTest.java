package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.HeatChemicalReactorMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.PrimitiveCombustorMachine;
import dev.stellarquantum.steam.PrimitiveCombustorProfile;
import dev.stellarquantum.steam.SteamRubberMaterials;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.TemperatureCondition;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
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
 * Real two-JVM restart acceptance of the native HU chemistry chain.
 *
 * <p>The first JVM builds the production high pressure solid combustor, feeds it real coal and
 * lets it preheat itself through the real burn law to its 873 K ceiling with no consumer attached.
 * A {@code COAL_BURN_TIME} worth of solid fuel is 600 burn ticks at the profile's runtime
 * multiplier, so the preheat and the 360-tick native HU batch both fit in the first burns.</p>
 *
 * <p>Only after that preheat is the real heat chemical reactor (the shipped production blueprint)
 * installed on top: the blueprint's LV input hatch is replaced by a fresh MV hatch which can accept
 * the 873 K source, its ordinary item/fluid buses are loaded with the manager's real acid-route
 * recipe (sticky resin 3, salt 2, water 1000, non-consumed acetic acid 2002) and the structure is
 * formed. The batch is halted around 20 working ticks by a normal {@code server.halt(false)}.</p>
 *
 * <p>The second JVM compares the persisted block entity NBT, every heat/fluid/material figure,
 * the recipe fingerprint and the producer burn state before the first machine tick, then allows
 * only the native asynchronous multiblock rescan and finishes the same batch once. The HU ledger
 * is independent: the nominal generation comes from the burn snapshot and the documented
 * generation factor, the demand from the accepted modified recipe, and capacity-discarded HU is
 * accounted for instead of pretending every generated HU was stored.</p>
 */
@Mod.EventBusSubscriber(modid = "stellar_quantum_steam")
public final class ThermalChemistryRestartTest {
    private static final String MOD_ID = "stellar_quantum_steam";
    private static final String SCENARIO = System.getProperty("sq.test.scenario", "");
    private static final boolean SAVE = SCENARIO.equals("thermal-chemistry-restart-save");
    private static final boolean RESUME = SCENARIO.equals("thermal-chemistry-restart-resume");

    private static final BlockPos PRODUCER_ORIGIN = new BlockPos(0, 100, 0);
    private static final int REACTOR_LIFT = 4;
    private static final int MAX_TICKS = 4000;
    private static final int HOLD_TICKS = 40;
    /** Halts the resumed batch well inside the 360-tick recipe. */
    private static final int MAX_SAVE_PROGRESS = 20;
    /** Bounded native asynchronous multiblock rescan after a process restart. */
    private static final int MAX_RESUME_STARTUP_TICKS = 160;
    private static final int COAL_COUNT = 2;
    /** Vanilla coal burn time, used only to derive the expected burn duration from the profile. */
    private static final int COAL_BURN_TIME = 1600;

    private static final Properties BEFORE = new Properties();
    private static final StringBuilder LOG = new StringBuilder();

    private static final Map<String, BlockPos> RECORDED = new LinkedHashMap<>();

    /**
     * Persisted NBT keys compared across the two JVMs. They are the heat stores, the producer
     * burn/throttle state and the recipe logic progress; the values are read from the real block
     * entity tag, never reformulated by the test.
     */
    private static final String[] NBT_KEYS = {
            "heatStored", "temperature", "burnProgress", "burnDuration", "throttle", "workingEnabled",
            "burning", "currentHeatPerTick", "excessFuel", "excessProjectedHeat", "progress", "duration",
            "isWorkingEnabled", "parallels"
    };

    private static boolean initialized, coalFed, burnSeen, reactorPlaced, inputsLoaded, started, saved,
            completed, finished;
    private static int ticks, stable, saveTarget, ignitions;
    private static BlockPos producerControllerPos, outputHatchPos, fuelBusPos;
    private static BlockPos reactorControllerPos, inputHatchPos, itemInputPos, itemOutputPos;
    private static List<BlockPos> fluidInputPositions = List.of();
    private static List<BlockPos> fluidOutputPositions = List.of();
    private static String nativeId;

    // Accepted work-start record. It is the only recipe identity used after completion.
    private static String acceptedRecipe, acceptedOrigin, acceptedFingerprint, acceptedCondition;
    private static int acceptedParallels, acceptedDuration, acceptedStartProgress;
    private static long acceptedHuInitial, acceptedHuPerTick;

    // Independent HU / burn ledger.
    private static boolean ledgerActive, previousFormed, previousBurning, previousLogicWorking;
    /**
     * {@link HeatChemicalReactorMachine#isRecipeLogicAvailable()} at the previous observation.
     *
     * <p>The native multiblock formation transition can report the recipe logic available while
     * the logic has not been ticked even once yet, so exactly one bounded unchanged-progress
     * startup tick is allowed when either the current or the previous observation was
     * unavailable. This is the same narrow guard as {@code HeatRestartProcessingTest}; it never
     * relaxes a normal processing tick.</p>
     */
    private static boolean previousRecipeAvailable;
    private static int previousProgress, previousDuration, previousBurnProgress, previousBurnDuration,
            previousFuelCount, resumeStartupTicks, currentBurnNominal;
    private static long previousGameTime, previousProducerHeat, previousProducerTemperature, previousConsumerHeat,
            previousConsumerTemperature, previousWhey, previousPrecipitate, previousOutputItems;
    private static long ledgerNominal, ledgerAccepted, ledgerConsumed, ledgerTicks, workTicks, ledgerExactTicks,
            ledgerBoundedTicks;
    private static boolean resumeAdvanceSeen;

    private static final PrimitiveCombustorProfile PROFILE = PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID;

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (finished || !(SAVE || RESUME)) return;
        MinecraftServer server = event.getServer();
        try {
            if (server == null) return;
            require(server.isDedicatedServer(), "Thermal chemistry restart requires a dedicated server");
            ServerLevel level = server.overworld();
            if (SAVE) {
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
        timeout("while running the native HU batch");
        if (!initialized) {
            level.setChunkForced(0, 0, true);
            level.getChunk(0, 0);
            placeFixture(level);
            initialized = true;
            return;
        }
        PrimitiveCombustorMachine producer = producer(level);
        if (producer == null) return;
        if (!producer.isFormed()) return;

        if (!coalFed) {
            ItemBusPartMachine bus = fuelBus(level);
            ItemStack remainder = bus.getInventory().insertItemInternal(0, new ItemStack(Items.COAL, COAL_COUNT), false);
            require(remainder.isEmpty(), "Could not insert exactly " + COAL_COUNT + " real coal, remainder " + remainder);
            coalFed = true;
            LOG.append("Inserted ").append(COAL_COUNT).append(" real coal; waiting for the natural ignition\n");
            return;
        }

        if (!burnSeen) {
            if (!producer.isBurning()) return;
            observeFirstBurn(producer);
            return;
        }

        observe(level, producer);

        if (!reactorPlaced) {
            // Isolated preheat: no consumer hatch exists until the producer is really at 873 K
            // with a full store.
            if (producer.isBurning()
                    && producer.getTemperature() >= PROFILE.maxTemperature()
                    && producer.getHeatStored() == producer.getHeatBank().getHeatCapacity()) {
                installReactor(server, level);
                reactorPlaced = true;
                LOG.append("Producer preheated to ").append(producer.getTemperature()).append(" K with ")
                        .append(producer.getHeatStored()).append('/')
                        .append(producer.getHeatBank().getHeatCapacity())
                        .append(" HU, consumer input installed and reactor formed\n");
            }
            return;
        }

        HeatChemicalReactorMachine reactor = reactor(level);
        if (reactor == null || !reactor.isFormed()) return;

        if (!inputsLoaded) {
            loadInputs(level);
            inputsLoaded = true;
            LOG.append("Loaded the manager's acid-route inputs into the real item/fluid buses\n");
            return;
        }

        RecipeLogic logic = reactor.getRecipeLogic();
        if (!started && logic.isWorking() && logic.getLastRecipe() != null) {
            verifyWorkingRecipes(level, logic);
            started = true;
            saveTarget = saveTarget(logic.getDuration());
            LOG.append("Batch working: ").append(snapshot(level, producer, reactor)).append('\n');
        }
        if (started && !saved) {
            int progress = logic.getProgress();
            int duration = logic.getDuration();
            if (logic.isWorking() && progress >= saveTarget && progress < duration) {
                captureSave(level, producer, reactor, logic);
                saved = true;
                complete(server, true, "Normal halt while the same native HU recipe was WORKING at "
                        + progress + "/" + duration + "; launcher must verify the saved world and the second JVM");
            }
        }
    }

    private static void placeFixture(ServerLevel level) {
        var producer = ThermalChemistryRig.placeProducer(level, PRODUCER_ORIGIN);
        producerControllerPos = producer.controller();
        outputHatchPos = producer.outputHatch().getPos();
        fuelBusPos = producer.fuelBus().getPos();
        HeatContainer heat = producer.outputHatch().getHeatContainer();
        require(heat.getHeatStored() == 0L && heat.getTemperature() == PrimitiveCombustorMachine.ROOM_TEMPERATURE,
                "Fresh producer output hatch must start at 0 HU / 293 K: " + heat);
        require(heat.getMaxTemperature() == PROFILE.maxTemperature(),
                "MV output hatch must accept the profile maximum " + PROFILE.maxTemperature()
                        + " K, found " + heat.getMaxTemperature() + " K");
        require(heat.getHeatCapacity() > 0L, "Producer output hatch has no heat capacity");

        GTRecipe nativeRecipe = findAcidRoute(level);
        require(nativeRecipe != null, "The manager's acid-route native HU recipe is missing");
        nativeId = nativeRecipe.id.toString();
        LOG.append("Manager acid route: id=").append(nativeId)
                .append(" duration=").append(nativeRecipe.duration)
                .append(" huPerTick=").append(heat(nativeRecipe.getTickInputContents(HeatRecipeCapability.CAP)))
                .append(" temperature=").append(declaredTemperature(nativeRecipe)).append("K\n");
        LOG.append("Placed high pressure solid combustor controller=").append(producerControllerPos)
                .append(" outputHatch=").append(outputHatchPos)
                .append(" fuelBus=").append(fuelBusPos)
                .append(" outputCapacity=").append(heat.getHeatCapacity())
                .append("HU maxTemp=").append(heat.getMaxTemperature()).append("K\n");
    }

    /**
     * Asserts the documented ignition law on the first observed burning tick. The burn starts at
     * progress 1 and produces nothing on the ignition tick itself, so exactly
     * {@code progress - 1} generation ticks have happened at this observation.
     */
    private static void observeFirstBurn(PrimitiveCombustorMachine producer) {
        int progress = producer.getBurnProgress();
        int duration = producer.getBurnDuration();
        require(progress >= 1, "Burning producer reports progress " + progress);
        long expectedDuration = (long) (COAL_BURN_TIME / 8) * PROFILE.runtimeMultiplier();
        require(duration == expectedDuration || (duration > 0 && burnSeen),
                "First burn duration " + duration + " is not the profile's " + expectedDuration
                        + " ticks for one real coal");
        currentBurnNominal = producer.getCurrentHeatPerTick();
        require(currentBurnNominal > 0, "Burning producer reports no nominal HU/t");
        long generated = (long) Math.max(progress - 1, 0) * currentBurnNominal;
        long expectedHeat = Math.min(generated, producer.getHeatBank().getHeatCapacity());
        int expectedTemperature = Math.min(PrimitiveCombustorMachine.ROOM_TEMPERATURE
                + warmStep() * Math.max(progress - 1, 0), PROFILE.maxTemperature());
        require(producer.getHeatStored() == expectedHeat,
                "After the ignition tick the producer must hold exactly (progress-1)*HU with no free "
                        + "ignition generation, expected " + expectedHeat + " HU but found "
                        + producer.getHeatStored() + " HU (progress=" + progress + ", nominal="
                        + currentBurnNominal + ")");
        require(producer.getTemperature() == expectedTemperature,
                "After the ignition tick the producer temperature must be " + expectedTemperature
                        + " K, found " + producer.getTemperature() + " K (progress=" + progress + ")");
        require(progress > 1 || (producer.getHeatStored() == 0L
                        && producer.getTemperature() == PrimitiveCombustorMachine.ROOM_TEMPERATURE),
                "The ignition observation must be 0 HU / 293 K when no generation tick has passed: "
                        + snapshotProducer(producer));
        burnSeen = true;
        ignitions = 1;
        startLedger(producer);
        LOG.append("Observed natural ignition: progress=").append(progress).append('/').append(duration)
                .append(" duration=").append(duration).append(" nominal=").append(currentBurnNominal)
                .append("HU/t heat=").append(producer.getHeatStored()).append("HU temperature=")
                .append(producer.getTemperature()).append("K; ledger baseline recorded\n");
    }

    private static void startLedger(PrimitiveCombustorMachine producer) {
        HeatContainer heat = outputHatch(producer).getHeatContainer();
        previousProducerHeat = heat.getHeatStored();
        previousProducerTemperature = heat.getTemperature();
        previousConsumerHeat = 0L;
        previousConsumerTemperature = PrimitiveCombustorMachine.ROOM_TEMPERATURE;
        previousGameTime = producer.getLevel().getGameTime();
        previousProgress = 0;
        previousDuration = 0;
        previousBurning = true;
        previousFormed = true;
        previousLogicWorking = false;
        previousBurnProgress = producer.getBurnProgress();
        previousBurnDuration = producer.getBurnDuration();
        previousFuelCount = ThermalChemistryRig.countAllItems(fuelBus((ServerLevel) producer.getLevel()));
        previousWhey = 0L;
        previousPrecipitate = 0L;
        previousOutputItems = 0L;
        ledgerActive = true;
        LOG.append("Heat ledger baseline: producer=").append(previousProducerHeat).append("HU/")
                .append(previousProducerTemperature).append("K gameTime=").append(previousGameTime)
                .append(" burnProgress=").append(previousBurnProgress).append(" fuelStack=")
                .append(previousFuelCount).append('\n');
    }

    private static void installReactor(MinecraftServer server, ServerLevel level) {
        BlockPos reactorOrigin = PRODUCER_ORIGIN.offset(0, REACTOR_LIFT, 0);
        var reactor = ThermalChemistryRig.placeReactor(level, reactorOrigin);
        reactorControllerPos = reactor.controller();
        inputHatchPos = reactor.heatInput().getPos();
        itemInputPos = reactor.itemInput().getPos();
        itemOutputPos = reactor.itemOutput().getPos();
        fluidInputPositions = reactor.fluidInputs().stream().map(hatch -> hatch.getPos()).toList();
        fluidOutputPositions = reactor.fluidOutputs().stream().map(hatch -> hatch.getPos()).toList();
        require(fluidInputPositions.size() >= 2,
                "The reactor needs at least two single-tank fluid input hatches, found "
                        + fluidInputPositions.size());
        require(outputHatchPos.above().equals(inputHatchPos),
                "Fresh MV input hatch must sit directly above the producer output hatch: output="
                        + outputHatchPos + " input=" + inputHatchPos);
        LOG.append("Installed reactor controller=").append(reactorControllerPos)
                .append(" MV heatInput=").append(inputHatchPos)
                .append(" itemIn=").append(itemInputPos).append(" itemOut=").append(itemOutputPos)
                .append(" fluidIn=").append(fluidInputPositions)
                .append(" fluidOut=").append(fluidOutputPositions).append('\n');
    }

    private static void loadInputs(ServerLevel level) {
        ItemBusPartMachine itemInput = itemInput(level);
        List<FluidHatchPartMachine> fluidInputs = fluidInputs(level);
        require(fluidInputs.size() >= 2,
                "At least two single-tank fluid input hatches are required, found " + fluidInputs.size());
        require(itemInput.getInventory().insertItemInternal(0, GTItems.STICKY_RESIN.asStack(3), false).isEmpty(),
                "Item input bus did not accept the sticky resin");
        boolean saltInserted = false;
        for (int slot = 1; slot < itemInput.getInventory().getSlots() && !saltInserted; slot++) {
            if (itemInput.getInventory().insertItemInternal(slot,
                    com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(
                            com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust, GTMaterials.Salt, 2), false).isEmpty()) {
                saltInserted = true;
            }
        }
        require(saltInserted, "Item input bus did not accept the salt in any free slot; "
                + ThermalChemistryRig.inventory(itemInput));
        require(fluidInputs.get(0).tank.fill(GTMaterials.Water.getFluid(1000), FluidAction.EXECUTE) == 1000,
                "First fluid input hatch did not accept 1000 mB water: "
                        + ThermalChemistryRig.fluids(fluidInputs));
        require(fluidInputs.get(1).tank.fill(GTMaterials.AceticAcid.getFluid(2002), FluidAction.EXECUTE) == 2002,
                "Second fluid input hatch did not accept the 2002 mB non-consumed acetic acid: "
                        + ThermalChemistryRig.fluids(fluidInputs));
        require(ThermalChemistryRig.countAllItems(itemInput) == 5,
                "Item input bus must hold exactly 3 sticky resin + 2 salt: " + ThermalChemistryRig.inventory(itemInput));
        require(inputFluidAmount(level, GTMaterials.Water.getFluid(1000)) == 1000
                        && inputFluidAmount(level, GTMaterials.AceticAcid.getFluid(2002)) == 2002,
                "Fluid input hatches must hold 1000 mB water + 2002 mB acetic acid across the real tanks: "
                        + ThermalChemistryRig.fluids(fluidInputs));
    }

    // ------------------------------------------------------------------ independent ledger

    /**
     * Verifies one world tick of the real producer -> MV hatch -> reactor chain.
     *
     * <p>The oracle is independent of the observed deltas:</p>
     * <ul>
     *     <li>a generation tick is exactly a tick whose pre-tick burn progress was active; the
     *     nominal HU is the burn snapshot times the documented integer temperature factor;</li>
     *     <li>the recipe demand is the accepted modified recipe's 30 HU/t on every tick the
     *     recipe logic really advanced or completed one tick;</li>
     *     <li>the combined producer+consumer store change must equal accepted generation minus
     *     demand. When the producer store had room for the whole nominal amount this is an exact
     *     equality; when it was full the accepted amount is only bounded and the overflow is
     *     recorded instead of pretending it was stored.</li>
     * </ul>
     */
    private static void observe(ServerLevel level, PrimitiveCombustorMachine producer) {
        require(ledgerActive, "Heat ledger was observed before its baseline was recorded");
        HeatContainer producerHeat = outputHatch(producer).getHeatContainer();
        HeatHatchMachine input = inputHatch(level);
        HeatContainer consumerHeat = input == null ? null : input.getHeatContainer();
        HeatChemicalReactorMachine reactor = reactor(level);
        RecipeLogic logic = reactor == null ? null : reactor.getRecipeLogic();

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
        // Consumer/material probes only exist once the reactor fixture is really installed or
        // restored. The isolated preheat is producer-only, so the heat/temperature/fuel ledger
        // below still runs strictly on every tick; after installation reactorInstalled() demands
        // every recorded position, so a missing one is never silently treated as an empty store.
        long whey = 0L;
        long precipitate = 0L;
        long outputItems = 0L;
        if (reactorInstalled()) {
            ItemBusPartMachine outputBus = itemOutput(level);
            whey = outputFluidAmount(level, SteamRubberMaterials.RAW_RUBBER_WHEY.getFluid(1000));
            precipitate = ThermalChemistryRig.countItems(outputBus, precipitate(2));
            outputItems = ThermalChemistryRig.countAllItems(outputBus);
        }

        require(gameTime == previousGameTime + 1L,
                "The heat ledger lost a world epoch: gameTime " + previousGameTime + " -> " + gameTime);
        require(fuelCount <= previousFuelCount,
                "Producer fuel stack grew without an external insert: " + previousFuelCount + " -> " + fuelCount);

        boolean completedNow = whey > previousWhey || precipitate > previousPrecipitate;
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
            int factor = Math.max((int) (previousProducerTemperature / PROFILE.maxTemperature()), 1);
            nominal = (long) currentBurnNominal * factor;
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
                            + ", demand=" + demand + "): " + snapshot(level, producer, reactor));
            require(accepted <= nominal,
                    "The ledger implies " + accepted + " HU accepted in one tick, above the nominal "
                            + nominal + ": " + snapshot(level, producer, reactor));
            if (exact) {
                require(accepted == nominal,
                        "Producer had room for the full nominal generation, so accepted must be " + nominal
                                + " HU but the combined stores changed by " + delta + " and demand was "
                                + demand + ": " + snapshot(level, producer, reactor));
                ledgerExactTicks++;
            } else {
                ledgerBoundedTicks++;
            }
            ledgerAccepted += accepted;
            ledgerNominal += nominal;
        } else {
            if (settled) {
                require(delta == -demand,
                        "No burning tick must change the combined stores only by the real recipe demand "
                                + -demand + ", but they changed by " + delta
                                + ": " + snapshot(level, producer, reactor));
            }
        }

        if (reactor != null && working) {
            require(consumerTemperature >= 673,
                    "Reactor bank temperature dropped below the declared 673 K while WORKING: "
                            + consumerTemperature + "K; " + snapshot(level, producer, reactor));
        }

        if (settled && (SAVE || resumeAdvanceSeen)) {
            assertBurnTemperatureLaw(level, producer, burning, burnProgress, burnDuration);
        }

        if (burning && previousBurnProgress == 0 && previousBurnDuration == 0 && burnProgress == 1) {
            ignitions++;
            currentBurnNominal = producer.getCurrentHeatPerTick();
            require(currentBurnNominal > 0, "Refuelled producer reports no nominal HU/t");
        }

        if (working) {
            if (progress == previousProgress + 1 || startedNow || completedNow) {
                if (RESUME && !resumeAdvanceSeen && (advanced || completedNow)) {
                    LOG.append("Native controller scan resumed processing after ").append(resumeStartupTicks)
                            .append(" startup ticks; exact HU ledger retained\n");
                }
                resumeAdvanceSeen = true;
            } else if (progress == previousProgress && duration == previousDuration) {
                boolean available = reactor != null && reactor.isRecipeLogicAvailable();
                boolean resumeStartup = RESUME && previousLogicWorking && !resumeAdvanceSeen
                        && resumeStartupTicks < MAX_RESUME_STARTUP_TICKS
                        && (!available || !previousRecipeAvailable);
                require(resumeStartup,
                        "The working recipe moved from progress " + previousProgress + " to " + progress
                                + " instead of exactly one tick per world epoch (duration=" + duration
                                + ", available=" + available
                                + ", previousAvailable=" + previousRecipeAvailable
                                + "): " + snapshot(level, producer, reactor));
                resumeStartupTicks++;
            }
            if (!completedNow) {
                require(duration == acceptedDuration,
                        "The locked recipe duration changed from " + acceptedDuration + " to " + duration
                                + ": " + snapshot(level, producer, reactor));
            }
        } else if (previousLogicWorking && !completedNow) {
            throw new AssertionError("The batch left WORKING without producing its output: progress="
                    + progress + "/" + duration + "; " + snapshot(level, producer, reactor));
        }

        if (whey != previousWhey || precipitate != previousPrecipitate) {
            require(completedNow, "The output changed without a completing working tick: "
                    + snapshot(level, producer, reactor));
        } else {
            require(outputItems == previousOutputItems,
                    "The output changed without a completing working tick: "
                            + snapshot(level, producer, reactor));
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
        previousRecipeAvailable = reactor != null && reactor.isRecipeLogicAvailable();
        previousBurnProgress = burnProgress;
        previousBurnDuration = burnDuration;
        previousFuelCount = fuelCount;
        previousWhey = whey;
        previousPrecipitate = precipitate;
        previousOutputItems = outputItems;
    }

    /** Source warm-up/cool law, asserted independently on every settled tick. */
    private static void assertBurnTemperatureLaw(ServerLevel level, PrimitiveCombustorMachine producer,
                                                 boolean burning, int burnProgress, int burnDuration) {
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
                        + burnProgress + '/' + burnDuration + "; " + snapshot(level, producer, reactor(level)));
    }

    private static int warmStep() {
        return PROFILE.highPressure() ? 2 : 1;
    }

    private static void captureSave(ServerLevel level, PrimitiveCombustorMachine producer,
                                    HeatChemicalReactorMachine reactor, RecipeLogic logic) {
        int progress = logic.getProgress();
        int duration = logic.getDuration();
        HeatContainer producerHeat = outputHatch(producer).getHeatContainer();
        HeatContainer consumerHeat = inputHatch(level).getHeatContainer();
        require(progress > 0 && progress < duration,
                "The halt must be inside the slow native HU recipe, found " + progress + "/" + duration);
        require(ThermalChemistryRig.countAllItems(itemInput(level)) == 0,
                "The batch inputs must be consumed at work start, found " + ThermalChemistryRig.inventory(itemInput(level)));
        require(ThermalChemistryRig.countAllItems(itemOutput(level)) == 0,
                "No product may exist while the batch is still working: " + ThermalChemistryRig.inventory(itemOutput(level)));
        require(inputFluidAmount(level, GTMaterials.AceticAcid.getFluid(2002)) == 2002,
                "The 2002 mB non-consumed acetic acid catalyst must be untouched: " + inputFluids(level));
        require(outputFluidTotal(level) == 0,
                "No fluid product may exist while the batch is still working: " + outputFluids(level));
        String currentFingerprint = fingerprint(logic.getLastRecipe());
        require(currentFingerprint.equals(acceptedFingerprint),
                "The working recipe changed from the accepted work-start record: " + currentFingerprint);

        BEFORE.clear();
        BEFORE.setProperty("gameTime", Long.toString(level.getGameTime()));
        BEFORE.setProperty("native", nativeId);
        BEFORE.setProperty("saveTarget", Integer.toString(saveTarget));
        BEFORE.setProperty("ticks", Integer.toString(ticks));
        BEFORE.setProperty("ignitions", Integer.toString(ignitions));

        BEFORE.setProperty("producerController", ThermalChemistryRig.encode(producerControllerPos));
        BEFORE.setProperty("outputHatch", ThermalChemistryRig.encode(outputHatchPos));
        BEFORE.setProperty("fuelBus", ThermalChemistryRig.encode(fuelBusPos));
        BEFORE.setProperty("reactorController", ThermalChemistryRig.encode(reactorControllerPos));
        BEFORE.setProperty("inputHatch", ThermalChemistryRig.encode(inputHatchPos));
        BEFORE.setProperty("itemInput", ThermalChemistryRig.encode(itemInputPos));
        BEFORE.setProperty("itemOutput", ThermalChemistryRig.encode(itemOutputPos));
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
        BEFORE.setProperty("reactorHeat", Long.toString(reactor.getHeatStored()));
        BEFORE.setProperty("reactorTemp", Integer.toString(reactor.getTemperature()));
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

        BEFORE.setProperty("itemInputCount", Integer.toString(ThermalChemistryRig.countAllItems(itemInput(level))));
        BEFORE.setProperty("itemOutputCount", Integer.toString(ThermalChemistryRig.countAllItems(itemOutput(level))));
        BEFORE.setProperty("fluidInputAmount", Integer.toString(inputFluidTotal(level)));
        BEFORE.setProperty("fluidOutputAmount", Integer.toString(outputFluidTotal(level)));
        BEFORE.setProperty("acidCount", Integer.toString(inputFluidAmount(level,
                GTMaterials.AceticAcid.getFluid(2002))));
        BEFORE.setProperty("waterCount", Integer.toString(inputFluidAmount(level,
                GTMaterials.Water.getFluid(1000))));
        BEFORE.setProperty("wheyCount", Integer.toString(outputFluidAmount(level,
                SteamRubberMaterials.RAW_RUBBER_WHEY.getFluid(1000))));
        BEFORE.setProperty("precipitateCount", Long.toString(previousPrecipitate));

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
            BEFORE.store(writer, "Native HU chemistry dedicated restart measured pre-state");
            Files.writeString(statePath(), writer.toString(), StandardCharsets.UTF_8);
        } catch (Exception failure) {
            throw new IllegalStateException("Could not write the native HU restart state", failure);
        }
        LOG.append("Saved state: gameTime=").append(level.getGameTime())
                .append(" progress=").append(progress).append('/').append(duration)
                .append(" ").append(snapshot(level, producer, reactor))
                .append(" fuelStack=").append(ThermalChemistryRig.countAllItems(fuelBus(level)))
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
        RECORDED.put("reactorController", reactorControllerPos);
        RECORDED.put("inputHatch", inputHatchPos);
        RECORDED.put("itemInput", itemInputPos);
        RECORDED.put("itemOutput", itemOutputPos);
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
        nativeId = property("native");
        saveTarget = integer("saveTarget");
        ticks = integer("ticks");
        ignitions = integer("ignitions");

        producerControllerPos = decode("producerController");
        outputHatchPos = decode("outputHatch");
        fuelBusPos = decode("fuelBus");
        reactorControllerPos = decode("reactorController");
        inputHatchPos = decode("inputHatch");
        itemInputPos = decode("itemInput");
        itemOutputPos = decode("itemOutput");
        int fluidInputCount = integer("fluidInputCount");
        int fluidOutputCount = integer("fluidOutputCount");
        if (fluidInputCount < 2) {
            throw new AssertionError("Saved native HU state has " + fluidInputCount
                    + " fluid input hatches; at least two single-tank inputs are required");
        }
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
        RECORDED.put("reactorController", reactorControllerPos);
        RECORDED.put("inputHatch", inputHatchPos);
        RECORDED.put("itemInput", itemInputPos);
        RECORDED.put("itemOutput", itemOutputPos);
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
        HeatChemicalReactorMachine reactor = reactor(level);
        require(reactor != null, "Heat chemical reactor was not restored before the first machine tick");
        RecipeLogic logic = reactor.getRecipeLogic();

        require(level.getGameTime() == longProperty("gameTime"),
                "World gameTime changed across save/load: " + level.getGameTime() + " != "
                        + BEFORE.getProperty("gameTime"));

        // Compare the real persisted block entity state before any machine tick can burn or
        // produce. Full tags are recorded for diagnosis; the compared values are the persisted
        // heat/burn/progress keys themselves.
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
                "Producer fuel carry changed across save/load: " + producer.getExcessFuel());
        require(producer.getExcessProjectedHeat() == integer("excessProjectedHeat"),
                "Producer projected-heat carry changed across save/load: " + producer.getExcessProjectedHeat());
        require(ThermalChemistryRig.countAllItems(fuelBus(level)) == integer("fuelCount"),
                "Producer fuel stack changed across save/load: " + ThermalChemistryRig.inventory(fuelBus(level)));

        HeatContainer outputHeat = outputHatch(producer).getHeatContainer();
        HeatContainer inputHeat = inputHatch(level).getHeatContainer();
        require(outputHeat.getHeatStored() == longProperty("producerHeat"),
                "Output hatch HU changed across save/load: " + outputHeat.getHeatStored());
        require(outputHeat.getTemperature() == integer("producerTemp"),
                "Output hatch temperature changed across save/load: " + outputHeat.getTemperature());
        require(outputHeat.getHeatCapacity() == longProperty("producerCapacity"),
                "Output hatch capacity changed across save/load");
        require(outputHeat.getMaxTemperature() == integer("producerMaxTemp"),
                "Output hatch maximum temperature changed across save/load");
        require(inputHeat.getHeatStored() == longProperty("consumerHeat"),
                "Reactor input hatch HU changed across save/load: " + inputHeat.getHeatStored());
        require(inputHeat.getTemperature() == integer("consumerTemp"),
                "Reactor input hatch temperature changed across save/load: " + inputHeat.getTemperature());
        require(inputHeat.getHeatCapacity() == longProperty("consumerCapacity"),
                "Reactor input hatch capacity changed across save/load");

        require(logic.isWorking(), "Saved WORKING status was not restored, status=" + logic.getStatus());
        require(logic.getProgress() == integer("progress"),
                "Saved progress was not restored: " + logic.getProgress() + " != " + BEFORE.getProperty("progress"));
        require(logic.getDuration() == integer("duration"),
                "Saved duration was not restored: " + logic.getDuration() + " != " + BEFORE.getProperty("duration"));
        require(logic.getLastRecipe() != null, "Modified recipe was not restored");
        String restoredFingerprint = fingerprint(logic.getLastRecipe());
        require(restoredFingerprint.equals(property("fingerprint")),
                "Restored recipe/parallel/duration/HU/condition changed across save/load: "
                        + restoredFingerprint + " != " + BEFORE.getProperty("fingerprint"));
        require(restoredFingerprint.equals(acceptedFingerprint),
                "Restored recipe does not match the accepted work-start fingerprint");
        require(logic.getLastOriginRecipe() != null
                        && logic.getLastOriginRecipe().id.toString().equals(acceptedOrigin),
                "Origin recipe changed across save/load");
        require(temperatureConditions(logic.getLastRecipe()).equals(acceptedCondition),
                "Temperature condition changed across save/load: "
                        + temperatureConditions(logic.getLastRecipe()));
        require(acceptedDuration == logic.getDuration(),
                "Restored duration " + logic.getDuration() + " differs from the accepted " + acceptedDuration);
        require(acceptedStartProgress == 0,
                "The accepted work-start record must describe a fresh recipe start");
        require(acceptedHuPerTick == heat(logic.getLastRecipe().getTickInputContents(HeatRecipeCapability.CAP)),
                "Restored per-tick HU demand differs from the accepted work-start record");
        require(acceptedHuInitial == heat(logic.getLastRecipe().getInputContents(HeatRecipeCapability.CAP)),
                "Restored initial HU demand differs from the accepted work-start record");

        // The recipe manager must still hold the untouched native recipe, not a test substitute.
        assertNativeManagerRecipe(level, ResourceLocation.parse(acceptedOrigin));

        require(ThermalChemistryRig.countAllItems(itemInput(level)) == integer("itemInputCount"),
                "Item input bus changed across save/load: " + ThermalChemistryRig.inventory(itemInput(level)));
        require(ThermalChemistryRig.countAllItems(itemOutput(level)) == integer("itemOutputCount"),
                "Item output bus changed across save/load: " + ThermalChemistryRig.inventory(itemOutput(level)));
        require(inputFluidTotal(level) == integer("fluidInputAmount"),
                "Fluid input hatches changed across save/load: " + inputFluids(level));
        require(outputFluidTotal(level) == integer("fluidOutputAmount"),
                "Fluid output hatches changed across save/load: " + outputFluids(level));
        require(inputFluidAmount(level, GTMaterials.AceticAcid.getFluid(2002)) == 2002,
                "The 2002 mB non-consumed acetic acid catalyst changed across save/load: "
                        + inputFluids(level));
        require(inputFluidAmount(level, GTMaterials.Water.getFluid(1000)) == 0,
                "The 1000 mB water input must have been consumed before the save: " + inputFluids(level));

        // Continue the independent ledger from the restored containers. The producer block
        // entity keeps its persisted burn snapshot across the process restart.
        previousProducerHeat = outputHeat.getHeatStored();
        previousProducerTemperature = outputHeat.getTemperature();
        previousConsumerHeat = inputHeat.getHeatStored();
        previousConsumerTemperature = inputHeat.getTemperature();
        previousGameTime = level.getGameTime();
        previousProgress = logic.getProgress();
        previousDuration = logic.getDuration();
        previousLogicWorking = logic.isWorking();
        previousRecipeAvailable = reactor.isRecipeLogicAvailable();
        previousBurning = producer.isBurning();
        previousFormed = producer.isFormed();
        previousBurnProgress = producer.getBurnProgress();
        previousBurnDuration = producer.getBurnDuration();
        previousFuelCount = ThermalChemistryRig.countAllItems(fuelBus(level));
        previousWhey = outputFluidAmount(level, SteamRubberMaterials.RAW_RUBBER_WHEY.getFluid(1000));
        previousPrecipitate = ThermalChemistryRig.countItems(itemOutput(level), precipitate(2));
        currentBurnNominal = producer.isBurning() ? producer.getCurrentHeatPerTick() : 0;
        ledgerActive = true;
        resumeAdvanceSeen = false;
        resumeStartupTicks = 0;

        initialized = true;
        LOG.append("Restored before the first machine tick: gameTime=").append(level.getGameTime())
                .append(" progress=").append(logic.getProgress()).append('/').append(logic.getDuration())
                .append(" producer=").append(outputHeat.getHeatStored()).append("HU/")
                .append(outputHeat.getTemperature()).append("K fuelStack=")
                .append(previousFuelCount)
                .append(" burn=").append(producer.getBurnProgress()).append('/')
                .append(producer.getBurnDuration())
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
        timeout("while finishing the resumed native HU batch");
        PrimitiveCombustorMachine producer = producer(level);
        require(producer != null, "Restored producer disappeared during the resumed batch");
        HeatChemicalReactorMachine reactor = reactor(level);
        require(reactor != null, "Restored reactor disappeared during the resumed batch");
        observe(level, producer);

        if (!completed) {
            long whey = outputFluidAmount(level, SteamRubberMaterials.RAW_RUBBER_WHEY.getFluid(1000));
            long precipitate = ThermalChemistryRig.countItems(itemOutput(level), precipitate(2));
            if (whey == 0 && precipitate == 0) {
                if (!reactor.isFormed()) {
                    if (++resumeStartupTicks > MAX_RESUME_STARTUP_TICKS) {
                        throw new AssertionError("Reactor structure was not restored within "
                                + MAX_RESUME_STARTUP_TICKS + " ticks: " + snapshot(level, producer, reactor));
                    }
                }
                return;
            }
            RecipeLogic logic = reactor.getRecipeLogic();
            require(whey == 1000, "Resumed batch produced the wrong whey amount: " + whey + " mB");
            require(precipitate == 2, "Resumed batch produced the wrong precipitate amount: " + precipitate);
            require(ThermalChemistryRig.countAllItems(itemOutput(level)) == 2,
                    "Output bus must hold exactly the two precipitate ingots: "
                            + ThermalChemistryRig.inventory(itemOutput(level)));
            require(ThermalChemistryRig.countAllItems(itemInput(level)) == 0,
                    "Input must be consumed exactly once: " + ThermalChemistryRig.inventory(itemInput(level)));
            require(inputFluidAmount(level, GTMaterials.AceticAcid.getFluid(2002)) == 2002,
                    "The 2002 mB acetic acid catalyst must be unchanged after completion: " + inputFluids(level));
            require(inputFluidAmount(level, GTMaterials.Water.getFluid(1000)) == 0,
                    "Water input must be consumed exactly once: " + inputFluids(level));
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
            require(ignitions == COAL_COUNT,
                    "The producer ignited " + ignitions + " fuels, but only " + COAL_COUNT
                            + " real coal were ever supplied; the source must not reset/reconsume fuel");
            completed = true;
            stable = 0;
            LOG.append("Resumed batch completed after ").append(workTicks).append(" total working ticks; ")
                    .append("whey=").append(whey).append("mB precipitate=").append(precipitate)
                    .append(" acid=").append(inputFluidAmount(level, GTMaterials.AceticAcid.getFluid(2002)))
                    .append("mB workTicks=").append(workTicks)
                    .append(" consumedHU=").append(ledgerConsumed)
                    .append(" nominalHU=").append(ledgerNominal)
                    .append(" acceptedHU=").append(ledgerAccepted)
                    .append(" discardedHU=").append(ledgerNominal - ledgerAccepted)
                    .append(" ignitions=").append(ignitions)
                    .append(" fuelStack=").append(ThermalChemistryRig.countAllItems(fuelBus(level)))
                    .append(" ").append(snapshot(level, producer, reactor)).append('\n');
            return;
        }

        require(ThermalChemistryRig.countItems(itemOutput(level), precipitate(2)) == 2
                        && ThermalChemistryRig.countAllItems(itemOutput(level)) == 2,
                "Output changed during the hold: " + ThermalChemistryRig.inventory(itemOutput(level)));
        require(outputFluidAmount(level, SteamRubberMaterials.RAW_RUBBER_WHEY.getFluid(1000)) == 1000,
                "Whey output changed during the hold: " + outputFluids(level));
        require(inputFluidAmount(level, GTMaterials.AceticAcid.getFluid(2002)) == 2002,
                "Catalyst changed during the hold: " + inputFluids(level));
        if (++stable >= HOLD_TICKS) {
            complete(server, true, "Completed the same native HU recipe once and held exactly 1000 mB whey + "
                    + "2 precipitate for " + HOLD_TICKS + " ticks with a stable 2002 mB catalyst and no "
                    + "duplicate product: " + snapshot(level, producer, reactor));
        }
    }

    // ------------------------------------------------------------------ recipe inspection

    private static GTRecipe findAcidRoute(ServerLevel level) {
        List<GTRecipe> matches = new ArrayList<>();
        for (Recipe<?> raw : level.getRecipeManager().getRecipes()) {
            if (!(raw instanceof GTRecipe recipe)) continue;
            if (recipe.duration != 400) continue;
            if (heat(recipe.getTickInputContents(HeatRecipeCapability.CAP)) != 30L) continue;
            if (declaredTemperature(recipe) != 673) continue;
            if (recipe.getInputEUt().getTotalEU() != 0L) continue;
            if (!fluidOutput(recipe, SteamRubberMaterials.RAW_RUBBER_WHEY.getFluid(1000))) continue;
            if (itemAmount(recipe.getOutputContents(ItemRecipeCapability.CAP), precipitate(2).getItem()) != 2) continue;
            if (!fluidInput(recipe, GTMaterials.Water.getFluid(1000))) continue;
            if (itemAmount(recipe.getInputContents(ItemRecipeCapability.CAP), GTItems.STICKY_RESIN.asStack(1).getItem()) != 3) continue;
            matches.add(recipe);
        }
        require(matches.size() == 1,
                "The recipe manager must hold exactly one acid-route native HU recipe "
                        + "(400 ticks, 30 HU/t, 673 K, sticky resin 3 + salt 2 + water 1000 -> whey 1000 "
                        + "+ precipitate 2), found " + matches.size());
        return matches.get(0);
    }

    private static void verifyWorkingRecipes(ServerLevel level, RecipeLogic logic) {
        GTRecipe modified = logic.getLastRecipe();
        GTRecipe origin = logic.getLastOriginRecipe();
        require(modified != null, "Working recipe logic has no modified recipe");
        require(origin != null, "Working recipe logic has no origin recipe");
        require(acceptedFingerprint != null,
                "The accepted work-start record was not observed before the batch started working");
        require(origin.id.toString().equals(nativeId),
                "The reactor did not run the manager's acid-route recipe: " + origin.id + " != " + nativeId);

        // The manager still holds the untouched native entry; the copy-on-write modifier only
        // changed the recipe instance the logic runs.
        GTRecipe managerRecipe = assertNativeManagerRecipe(level, origin.id);
        require(managerRecipe.duration == 400,
                "Native recipe duration changed in the manager: " + managerRecipe.duration);
        require(heat(managerRecipe.getTickInputContents(HeatRecipeCapability.CAP)) == 30L,
                "Native recipe HU/t changed in the manager");
        require(declaredTemperature(managerRecipe) == 673,
                "Native recipe temperature changed in the manager");

        require(modified.id.equals(origin.id), "Modified recipe id changed: " + modified.id);
        require(modified.getInputEUt().getTotalEU() == 0L,
                "Native HU recipe must consume no EU, found " + modified.getInputEUt().getTotalEU());
        require(modified.parallels == HeatChemicalReactorMachine.PARALLEL_LIMIT,
                "Modified recipe parallel count " + modified.parallels + " is not the reactor's "
                        + HeatChemicalReactorMachine.PARALLEL_LIMIT);
        require(modified.duration == 360,
                "At 873 K the 400-tick acid route must accelerate to 360 ticks, found " + modified.duration);
        long tickHeat = heat(modified.getTickInputContents(HeatRecipeCapability.CAP));
        long initialHeat = heat(modified.getInputContents(HeatRecipeCapability.CAP));
        require(tickHeat == 30L,
                "The acid route must declare 30 HU/t (the 573 K routes declare 14, the old placeholder 7), "
                        + "found " + tickHeat);
        require(initialHeat == 0L, "The native HU recipe must not consume an initial HU batch, found "
                + initialHeat);
        require(acceptedHuPerTick == tickHeat && acceptedHuInitial == initialHeat,
                "Recorded work-start HU differs from the accepted recipe");
        require(acceptedParallels == modified.parallels && acceptedDuration == modified.duration,
                "Work-start record does not describe the recipe that is actually working");
        require(acceptedFingerprint.equals(fingerprint(modified)),
                "The working recipe changed from the accepted work-start record");
        require(declaredTemperature(modified) == 673,
                "Modified recipe temperature condition changed: " + temperatureConditions(modified));
        require(itemAmount(modified.getInputContents(ItemRecipeCapability.CAP),
                        GTItems.STICKY_RESIN.asStack(1).getItem()) == 3,
                "Modified recipe sticky resin input is not 3: "
                        + itemSignature(modified.getInputContents(ItemRecipeCapability.CAP)));
        require(itemAmount(modified.getInputContents(ItemRecipeCapability.CAP),
                        com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(
                                com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust, GTMaterials.Salt, 1).getItem()) == 2,
                "Modified recipe salt input is not 2: "
                        + itemSignature(modified.getInputContents(ItemRecipeCapability.CAP)));
        require(fluidAmountInput(modified, GTMaterials.Water.getFluid(1000)) == 1000,
                "Modified recipe water input is not 1000 mB");
        require(fluidAmountInput(modified, GTMaterials.AceticAcid.getFluid(2002)) == 2002,
                "Modified recipe must retain the 2002 mB non-consumed acetic acid");
        require(fluidAmountOutput(modified, SteamRubberMaterials.RAW_RUBBER_WHEY.getFluid(1000)) == 1000,
                "Modified recipe whey output is not 1000 mB");
        require(itemAmount(modified.getOutputContents(ItemRecipeCapability.CAP),
                        precipitate(1).getItem()) == 2,
                "Modified recipe precipitate output is not 2");
        LOG.append("Accepted work start: recipe=").append(acceptedRecipe)
                .append(" origin=").append(acceptedOrigin)
                .append(" parallels=").append(modified.parallels)
                .append(" duration=").append(modified.duration)
                .append(" huInitial=").append(initialHeat)
                .append(" huPerTick=").append(tickHeat)
                .append(" temperatureCondition=").append(temperatureConditions(modified))
                .append(" fingerprint=").append(acceptedFingerprint).append('\n');
    }

    private static GTRecipe assertNativeManagerRecipe(ServerLevel level, ResourceLocation id) {
        Recipe<?> raw = level.getRecipeManager().byKey(id).orElse(null);
        require(raw != null, "The native recipe " + id + " is missing from the recipe manager");
        require(raw instanceof GTRecipe, "The recipe manager stores " + id + " as "
                + raw.getClass().getName() + " instead of a GTRecipe");
        GTRecipe recipe = (GTRecipe) raw;
        require(recipe.duration == 400, "Native acid-route duration changed: " + recipe.duration);
        require(heat(recipe.getTickInputContents(HeatRecipeCapability.CAP)) == 30L,
                "Native acid-route HU/t changed: "
                        + heat(recipe.getTickInputContents(HeatRecipeCapability.CAP)));
        require(declaredTemperature(recipe) == 673, "Native acid-route temperature changed");
        require(recipe.getInputEUt().getTotalEU() == 0L, "Native acid-route must not declare EU");
        return recipe;
    }

    private static void recordAcceptedRecipe(RecipeLogic logic) {
        GTRecipe recipe = logic.getLastRecipe();
        GTRecipe origin = logic.getLastOriginRecipe();
        require(recipe != null, "Working recipe logic has no modified recipe at work start");
        require(origin != null, "Working recipe logic has no origin recipe at work start");
        require(origin.id.toString().equals(nativeId),
                "Work started with an unexpected native recipe: " + origin.id + " != " + nativeId);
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
        require(acceptedHuPerTick > 0 || acceptedHuInitial > 0, "The accepted recipe declares no HU demand");
        require(acceptedStartProgress == 0, "A freshly accepted recipe must start at progress 0");
    }

    private static long heat(List<Content> contents) {
        long total = 0L;
        for (Content content : contents) {
            Long amount = HeatRecipeCapability.CAP.of(content.content);
            if (amount != null) total += amount;
        }
        return total;
    }

    private static int declaredTemperature(GTRecipe recipe) {
        int required = -1;
        for (RecipeCondition<?> condition : recipe.conditions) {
            if (condition instanceof TemperatureCondition temperature) {
                required = Math.max(required, temperature.getMinKelvin());
            }
        }
        return required;
    }

    private static String temperatureConditions(GTRecipe recipe) {
        List<String> parts = new ArrayList<>();
        for (RecipeCondition<?> condition : recipe.conditions) {
            if (condition instanceof TemperatureCondition temperature) {
                parts.add(condition.getClass().getSimpleName() + ":" + condition.serialize());
            }
        }
        Collections.sort(parts);
        return parts.isEmpty() ? "none" : String.join(";", parts);
    }

    private static int itemAmount(List<Content> contents, Item item) {
        int total = 0;
        for (Content content : contents) {
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.content);
            for (ItemStack stack : ingredient.getItems()) {
                if (stack.is(item)) {
                    total += ingredient instanceof SizedIngredient sized ? sized.getAmount() : stack.getCount();
                    break;
                }
            }
        }
        return total;
    }

    private static int fluidAmountInput(GTRecipe recipe, FluidStack wanted) {
        return fluidAmount(recipe.getInputContents(FluidRecipeCapability.CAP), wanted);
    }

    private static int fluidAmountOutput(GTRecipe recipe, FluidStack wanted) {
        return fluidAmount(recipe.getOutputContents(FluidRecipeCapability.CAP), wanted);
    }

    private static int fluidAmount(List<Content> contents, FluidStack wanted) {
        int amount = 0;
        for (Content content : contents) {
            var ingredient = FluidRecipeCapability.CAP.of(content.content);
            for (FluidStack stack : ingredient.getStacks()) {
                if (stack.isFluidStackIdentical(wanted)) amount += stack.getAmount();
            }
        }
        return amount;
    }

    private static boolean fluidInput(GTRecipe recipe, FluidStack wanted) {
        return fluidAmountInput(recipe, wanted) > 0;
    }

    private static boolean fluidOutput(GTRecipe recipe, FluidStack wanted) {
        return fluidAmountOutput(recipe, wanted) > 0;
    }

    private static String itemSignature(List<Content> contents) {
        List<String> parts = new ArrayList<>();
        for (Content content : contents) {
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.content);
            ItemStack[] stacks = ingredient.getItems();
            if (stacks.length == 0) {
                parts.add("empty");
                continue;
            }
            int amount = ingredient instanceof SizedIngredient sized ? sized.getAmount() : stacks[0].getCount();
            parts.add(amount + "x" + stacks[0].getItem());
        }
        Collections.sort(parts);
        return String.join(",", parts);
    }

    private static String fluidSignature(List<Content> contents) {
        List<String> parts = new ArrayList<>();
        for (Content content : contents) {
            var ingredient = FluidRecipeCapability.CAP.of(content.content);
            for (FluidStack stack : ingredient.getStacks()) {
                parts.add(stack.getAmount() + "x"
                        + net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(stack.getFluid()));
            }
        }
        Collections.sort(parts);
        return String.join(",", parts);
    }

    private static String fingerprint(GTRecipe recipe) {
        if (recipe == null) return "none";
        return recipe.id
                + "|p=" + recipe.parallels
                + "|d=" + recipe.duration
                + "|hi=" + heat(recipe.getInputContents(HeatRecipeCapability.CAP))
                + "|ht=" + heat(recipe.getTickInputContents(HeatRecipeCapability.CAP))
                + "|eu=" + recipe.getInputEUt().getTotalEU()
                + "|in=" + itemSignature(recipe.getInputContents(ItemRecipeCapability.CAP))
                + "|out=" + itemSignature(recipe.getOutputContents(ItemRecipeCapability.CAP))
                + "|fin=" + fluidSignature(recipe.getInputContents(FluidRecipeCapability.CAP))
                + "|fout=" + fluidSignature(recipe.getOutputContents(FluidRecipeCapability.CAP))
                + "|cond=" + temperatureConditions(recipe);
    }

    // ------------------------------------------------------------------ fixture access

    /**
     * Whether the consumer side is really installed (save JVM) or restored (resume JVM).
     *
     * <p>Before installation the reactor positions do not exist and only the producer may be
     * probed. Once the reactor controller position is recorded, every consumer/material position
     * is mandatory: a partial fixture fails here instead of being silently reported as empty, and
     * no assertion is weakened after installation.</p>
     */
    private static boolean reactorInstalled() {
        if (reactorControllerPos == null) return false;
        require(inputHatchPos != null && itemInputPos != null && itemOutputPos != null,
                "Installed reactor is missing its recorded item/heat input positions");
        require(!fluidInputPositions.isEmpty() && !fluidOutputPositions.isEmpty(),
                "Installed reactor is missing its recorded fluid hatch positions");
        return true;
    }

    private static PrimitiveCombustorMachine producer(ServerLevel level) {
        if (producerControllerPos == null) return null;
        MetaMachine machine = MetaMachine.getMachine(level, producerControllerPos);
        return machine instanceof PrimitiveCombustorMachine combustor ? combustor : null;
    }

    private static HeatChemicalReactorMachine reactor(ServerLevel level) {
        if (reactorControllerPos == null) return null;
        MetaMachine machine = MetaMachine.getMachine(level, reactorControllerPos);
        return machine instanceof HeatChemicalReactorMachine chemical ? chemical : null;
    }

    private static HeatHatchMachine outputHatch(ServerLevel level) {
        return ThermalChemistryRig.machine(level, outputHatchPos, HeatHatchMachine.class);
    }

    private static HeatHatchMachine outputHatch(PrimitiveCombustorMachine producer) {
        return outputHatch((ServerLevel) producer.getLevel());
    }

    private static HeatHatchMachine inputHatch(ServerLevel level) {
        if (inputHatchPos == null) return null;
        MetaMachine machine = MetaMachine.getMachine(level, inputHatchPos);
        return machine instanceof HeatHatchMachine hatch && !hatch.isExport ? hatch : null;
    }

    private static ItemBusPartMachine fuelBus(ServerLevel level) {
        return ThermalChemistryRig.machine(level, fuelBusPos, ItemBusPartMachine.class);
    }

    private static ItemBusPartMachine itemInput(ServerLevel level) {
        return ThermalChemistryRig.machine(level, itemInputPos, ItemBusPartMachine.class);
    }

    private static ItemBusPartMachine itemOutput(ServerLevel level) {
        return ThermalChemistryRig.machine(level, itemOutputPos, ItemBusPartMachine.class);
    }

    private static List<FluidHatchPartMachine> fluidInputs(ServerLevel level) {
        List<FluidHatchPartMachine> hatches = new ArrayList<>();
        for (BlockPos pos : fluidInputPositions) {
            if (level.getBlockEntity(pos) == null) continue;
            MetaMachine machine = MetaMachine.getMachine(level, pos);
            if (machine instanceof FluidHatchPartMachine hatch && hatch.tank.getHandlerIO().support(
                    com.gregtechceu.gtceu.api.capability.recipe.IO.IN)) {
                hatches.add(hatch);
            }
        }
        return hatches;
    }

    private static List<FluidHatchPartMachine> fluidOutputs(ServerLevel level) {
        List<FluidHatchPartMachine> hatches = new ArrayList<>();
        for (BlockPos pos : fluidOutputPositions) {
            if (level.getBlockEntity(pos) == null) continue;
            MetaMachine machine = MetaMachine.getMachine(level, pos);
            if (machine instanceof FluidHatchPartMachine hatch && hatch.tank.getHandlerIO().support(
                    com.gregtechceu.gtceu.api.capability.recipe.IO.OUT)) {
                hatches.add(hatch);
            }
        }
        return hatches;
    }

    private static int inputFluidTotal(ServerLevel level) {
        return ThermalChemistryRig.totalFluid(fluidInputs(level));
    }

    private static int outputFluidTotal(ServerLevel level) {
        return ThermalChemistryRig.totalFluid(fluidOutputs(level));
    }

    private static int inputFluidAmount(ServerLevel level, FluidStack wanted) {
        return ThermalChemistryRig.fluidAmount(fluidInputs(level), wanted);
    }

    private static int outputFluidAmount(ServerLevel level, FluidStack wanted) {
        return ThermalChemistryRig.fluidAmount(fluidOutputs(level), wanted);
    }

    private static String inputFluids(ServerLevel level) {
        return ThermalChemistryRig.fluids(fluidInputs(level));
    }

    private static String outputFluids(ServerLevel level) {
        return ThermalChemistryRig.fluids(fluidOutputs(level));
    }

    private static ItemStack precipitate(int count) {
        return com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(
                com.gregtechceu.gtceu.api.data.tag.TagPrefix.ingot,
                SteamRubberMaterials.RAW_RUBBER_PRECIPITATE, count);
    }

    private static String snapshot(ServerLevel level, PrimitiveCombustorMachine producer,
                                   HeatChemicalReactorMachine reactor) {
        try {
            HeatContainer producerHeat = outputHatch(producer).getHeatContainer();
            HeatHatchMachine input = inputHatch(level);
            String consumer = input == null ? "consumer=absent"
                    : "consumer=" + input.getHeatContainer().getHeatStored() + "HU/"
                    + input.getHeatContainer().getTemperature() + "K";
            RecipeLogic logic = reactor == null ? null : reactor.getRecipeLogic();
            // Before installation only the producer exists; probing the reactor positions would
            // replace the real failure snapshot with "snapshot failed".
            String materials = reactorControllerPos == null
                    ? " itemIn=absent itemOut=absent fluidIn=absent fluidOut=absent"
                    : " itemIn=" + ThermalChemistryRig.inventory(itemInput(level))
                    + " itemOut=" + ThermalChemistryRig.inventory(itemOutput(level))
                    + " fluidIn=" + inputFluids(level)
                    + " fluidOut=" + outputFluids(level);
            return "progress=" + (logic == null ? "-" : logic.getProgress() + "/" + logic.getDuration())
                    + " status=" + (logic == null ? "-" : logic.getStatus())
                    + " formed=" + (reactor != null && reactor.isFormed())
                    + " producer=" + producerHeat.getHeatStored() + "/" + producerHeat.getHeatCapacity()
                    + "HU " + producerHeat.getTemperature() + "K"
                    + " burn=" + producer.getBurnProgress() + "/" + producer.getBurnDuration()
                    + " burning=" + producer.isBurning() + " " + consumer
                    + " fuelStack=" + ThermalChemistryRig.countAllItems(fuelBus(level))
                    + materials
                    + " failures=" + (logic == null ? "-" : logic.getFailureReasons());
        } catch (Throwable failure) {
            return "snapshot failed: " + failure;
        }
    }

    private static String snapshotProducer(PrimitiveCombustorMachine producer) {
        return "progress=" + producer.getBurnProgress() + '/' + producer.getBurnDuration()
                + " burning=" + producer.isBurning()
                + " heat=" + producer.getHeatStored() + '/' + producer.getHeatBank().getHeatCapacity()
                + " temperature=" + producer.getTemperature() + "K";
    }

    // ------------------------------------------------------------------ state, positions, completion

    private static int saveTarget(int duration) {
        if (duration <= 1) {
            throw new AssertionError("Native recipe duration " + duration + " is too short to halt between two JVMs");
        }
        int target = Math.min(MAX_SAVE_PROGRESS, Math.max(1, duration / 2));
        return Math.min(target, duration - 1);
    }

    private static void timeout(String phase) {
        if (++ticks > MAX_TICKS) {
            throw new AssertionError("Timed out after " + ticks + " ticks " + phase);
        }
    }

    private static Path statePath() {
        return Path.of(System.getProperty("sq.test.state")).toAbsolutePath();
    }

    private static void loadState() {
        try {
            BEFORE.load(new StringReader(Files.readString(statePath(), StandardCharsets.UTF_8)));
        } catch (Exception failure) {
            throw new IllegalStateException("Could not read the native HU restart state", failure);
        }
        for (String key : BEFORE.stringPropertyNames()) {
            if (key.startsWith("nbtfull.")) {
                LOG.append("recorded ").append(key).append(" length=")
                        .append(BEFORE.getProperty(key).length()).append('\n');
            }
        }
    }

    private static String property(String key) {
        String value = BEFORE.getProperty(key);
        require(value != null && !value.isBlank(), "Saved native HU state is missing '" + key + "'");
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
        require(parts.length == 3, "Malformed saved position '" + key + "': " + property(key));
        return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    /** Full stack trace so a future FAIL names the exact assertion/fixture callsite. */
    private static String stackTrace(Throwable failure) {
        StringWriter writer = new StringWriter();
        failure.printStackTrace(new PrintWriter(writer));
        return writer.toString();
    }

    private static void complete(MinecraftServer server, boolean pass, String message) {
        if (finished) return;
        finished = true;
        LOG.append(message).append('\n').append(pass ? "PASS\n" : "FAIL\n");
        try {
            Files.writeString(Path.of(System.getProperty("sq.test.result")), LOG, StandardCharsets.UTF_8);
        } catch (Exception failure) {
            throw new RuntimeException("Could not write the native HU restart result", failure);
        } finally {
            if (server != null) server.halt(false);
        }
    }
}
