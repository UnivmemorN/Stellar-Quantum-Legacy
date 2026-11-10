package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.HeatFurnaceMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.LeadCoalCombustorMachine;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;

/**
 * Real two-JVM restart probe for the thermal chain: Lead coal combustor below the LV heat input
 * hatch feeding a HeatFurnaceMachine running the stock {@code FURNACE_RECIPES} cobblestone -> stone
 * batch. The first JVM halts while the modified recipe is WORKING; the second verifies the persisted
 * heat, temperature, fuel, recipe/parallel/duration/HU/temperature condition, progress and item
 * inventories before the first machine tick, then lets the batch finish naturally and holds the
 * exact output for 40 ticks. No production code or GameTest is touched here.
 *
 * <p><b>Deterministic fixture (intentionally not production wiring).</b> Natural warm-up is
 * covered by GameTest; this probe isolates the cross-process persistence of the whole chain. It
 * inserts one real coal, waits until the combustor is really burning, then writes 673 K and a full
 * HU store into both the combustor and the LV heat input hatch exactly once. From then on the probe
 * never writes heat again; it only observes. A single coal cannot expire during this short
 * one-item job, and at the material maximum the twelve-offset-tick fuel step can add neither 96 HU
 * nor 5 K, so the only internal addition left is the ten-offset-tick generation.</p>
 *
 * <p><b>Independent heat ledger.</b> The ledger is not self-derived. Its oracle is the documented
 * combustor law: at the end of a world tick the observed world timer says whether the ten-offset
 * generation fires, and the pre-tick source inventory says how much of the 40 HU fits under the
 * 2048 HU capacity. The recipe's real demand is read from the accepted modified recipe (initial and
 * tick HU contents) and is only charged when the recipe logic actually started a recipe or advanced
 * its progress by one tick. Combined source+hatch inventory must therefore change by exactly
 * {@code expectedGeneration - realTickDemand} on every world tick, with the implied transfer inside
 * [0, 640] and the source held at 673 K.</p>
 *
 * <p><b>Stock recipe representation.</b> The stock electric furnace type proxies the vanilla
 * {@link RecipeType#SMELTING} registry, so the recipe manager stores the plain vanilla
 * {@link SmeltingRecipe} for cobblestone -> stone and GTM only adapts it to a {@link GTRecipe} when
 * it looks the recipe up. This probe therefore reads the raw vanilla entry and reproduces that
 * public adaptation, instead of expecting a GT recipe in the manager, injecting a replacement or
 * touching the manager at all.</p>
 *
 * <p><b>Policy independence.</b> The thermal conversion/parallel/temperature policy is read from
 * the recipe the furnace actually accepted (identity, parallels, duration, initial and per-tick HU,
 * full condition fingerprint). Only the stock recipe's own native figures (4 EU/t, no HU, the
 * 200-tick vanilla cooking time) are fixed here, because they belong to GTM/vanilla and not to this
 * mod's policy; the applied HU/tick, duration and kelvin figures stay measured values, so a policy
 * change only changes the measurements, never the assertions.</p>
 *
 * <p><b>Deliberate non-assertion.</b> After the batch finishes, native {@link RecipeLogic} may clear
 * {@code lastRecipe}, {@code duration} and {@code lastOriginRecipe} while searching for the next
 * recipe, so completion is validated against the work-start record and the real final material
 * counts instead of a cached recipe object. The saved/restored recipe fingerprint is still checked
 * exactly once before the first resumed machine tick.</p>
 */
@Mod.EventBusSubscriber(modid = "stellar_quantum_steam")
public final class HeatRestartProcessingTest {
    private static final String MOD_ID = "stellar_quantum_steam";
    private static final BlockPos ORIGIN = new BlockPos(0, 100, 0);
    private static final String SCENARIO = System.getProperty("sq.test.scenario", "");
    private static final boolean SAVE = SCENARIO.equals("thermal-restart-save");
    private static final boolean RESUME = SCENARIO.equals("thermal-restart-resume");
    private static final int MAX_TICKS = 2400;
    private static final int HOLD_TICKS = 40;
    /** Halting this early guarantees the process stays inside the recipe for both JVMs. */
    private static final int MAX_SAVE_PROGRESS = 20;
    /**
     * The restored recipe logic is re-subscribed while the chunk loads, so at most a couple of world
     * ticks can pass before its first tick in the resumed JVM. These ticks are still fully covered by
     * the conservation ledger; only the "progress advances by exactly one" rule tolerates them.
     */
    // GTM rebuilds multiblocks asynchronously, with a per-second scan gate. Waiting for that
    // native lifecycle is distinct from losing processing ticks after the machine is available.
    private static final int MAX_RESUME_STARTUP_TICKS = 120;
    /**
     * Native constants of the stock cobblestone -> stone recipe, not thermal policy: GTM registers
     * the electric furnace type against {@code RecipeType.SMELTING} with
     * {@code prepareBuilder(b -> b.EUt(4))}, and vanilla smelts cobblestone in 200 ticks. The GT
     * adaptation only copies them; the thermal policy's parallel/duration/HU figures stay measured
     * values.
     */
    private static final long NATIVE_EU = 4L;
    private static final int NATIVE_COOKING_TIME = 200;

    private static final Properties BEFORE = new Properties();
    private static final StringBuilder LOG = new StringBuilder();

    private static boolean initialized, coalFed, seeded, started, saved, completed, bankChecked, finished;
    private static int ticks, stable, saveTarget;
    private static long nativeEu;
    private static ResourceLocation nativeId;
    private static BlockPos controllerPos, hatchPos, sourcePos;
    private static List<BlockPos> inputBuses = List.of();
    private static List<BlockPos> outputBuses = List.of();

    // Accepted recipe at work start. This is the only identity used after the batch finishes,
    // because the native recipe logic may drop its cached recipe while searching.
    private static String acceptedRecipe, acceptedOrigin, acceptedFingerprint, acceptedCondition;
    private static int acceptedParallels, acceptedDuration, acceptedStartProgress;
    private static long acceptedHuInitial, acceptedHuPerTick;

    // Independent heat ledger. `previous*` is always the end-of-tick observation of the previous
    // world tick, so a pre-tick quantity for this tick is always available. The only exception is
    // the resumed baseline: it is read at START, where the server tick counter may already have
    // advanced for the current tick, so the first resumed observation tolerates either phase.
    private static boolean ledgerActive, resumeAdvanceSeen, offsetBaselinePending;
    private static boolean previousRecipeAvailable;
    private static int resumeStartupTicks;
    private static long previousHatchHeat, previousSourceHeat, previousOffset, previousGameTime;
    private static int previousProgress, previousDuration, previousOutput;
    private static boolean previousWorking;
    private static long ledgerGeneration, ledgerTransfer, ledgerConsumption, ledgerStartGameTime;
    private static int ledgerTicks, workTicks;

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (finished || !(SAVE || RESUME)) return;
        MinecraftServer server = event.getServer();
        try {
            if (server == null) return;
            require(server.isDedicatedServer(), "Heat restart regression requires a dedicated server");
            ServerLevel level = server.overworld();
            if (SAVE) {
                // END observes fully ticked machines; the world is saved by server.halt(false).
                if (event.phase != TickEvent.Phase.END) return;
                saveTick(server, level);
            } else {
                // START inspects restoration before the first machine tick of the resumed process.
                if (event.phase == TickEvent.Phase.START) resumeStart(level);
                else resumeEnd(server, level);
            }
        } catch (Throwable failure) {
            complete(server, false, failure + "\n" + stackTrace(failure));
        }
    }

    // ------------------------------------------------------------------ first JVM (save)

    private static void saveTick(MinecraftServer server, ServerLevel level) {
        timeout("while running the first thermal batch");
        if (!initialized) {
            // The isolated conductor companion advances first; the original heat-furnace fixture
            // is only placed once the companion has completed its 125-send half. This keeps the
            // saved world deterministic without changing any existing machine expectation.
            if (!HeatConductorRestartHarness.readyForSave()) {
                HeatConductorRestartHarness.saveTick(level);
                return;
            }
            level.setChunkForced(0, 0, true);
            level.getChunk(0, 0);
            placeFixture(server, level);
            initialized = true;
            return;
        }
        HeatFurnaceMachine furnace = furnace(level);
        if (furnace == null) {
            require(!seeded, "The heat furnace disappeared during the observed heat ledger");
            return;
        }
        if (!seeded) {
            if (!furnace.isFormed()) return;
            LeadCoalCombustorMachine source = source(level);
            if (!coalFed) {
                require(source.importItems.insertItemInternal(0, new ItemStack(Items.COAL), false).isEmpty(),
                        "Could not insert the single real coal into the lead coal combustor");
                coalFed = true;
                LOG.append("Inserted one real coal into the lead coal combustor; waiting for real burning\n");
                return;
            }
            // Restart fixture: wait for a real burning source before seeding, then write the fixed
            // temperature/HU fixture exactly once and never touch heat again.
            if (!source.isBurning() || source.getFuelMaxBurnTime() <= 0) return;
            seedBatch(level, furnace, source);
            return;
        }

        require(furnace.isFormed(),
                "The heat furnace lost its structure during the observed heat ledger: "
                        + snapshot(level, furnace));
        observe(level, furnace);

        RecipeLogic logic = furnace.getRecipeLogic();
        if (!started && logic.isWorking() && logic.getLastRecipe() != null) {
            verifyWorkingRecipes(level, furnace, logic);
            started = true;
            saveTarget = saveTarget(logic.getDuration());
            LOG.append("Batch working with the real chain: ").append(snapshot(level, furnace)).append('\n');
        }
        if (started && !saved) {
            int progress = logic.getProgress();
            int duration = logic.getDuration();
            if (logic.isWorking() && progress >= saveTarget && progress < duration) {
                ElectricHeaterRestartTest.seedBeforeSave(level);
                captureSave(level, furnace, logic);
                saved = true;
                complete(server, true, "Normal halt while WORKING at " + progress + "/" + duration
                        + "; launcher must verify the saved world and the second JVM");
            }
        }
    }

    private static void placeFixture(MinecraftServer server, ServerLevel level) {
        var template = server.getStructureManager().getOrCreate(
                ResourceLocation.fromNamespaceAndPath(MOD_ID, "heat_furnace"));
        var size = template.getSize();
        require(size.getX() > 0 && size.getY() > 0 && size.getZ() > 0,
                "Real heat_furnace structure template is missing from the mod resources");
        require(template.placeInWorld(level, ORIGIN, ORIGIN, new StructurePlaceSettings(), level.random, 3),
                "Could not place the real heat_furnace template");

        List<BlockPos> inputs = new ArrayList<>();
        List<BlockPos> outputs = new ArrayList<>();
        for (BlockPos position : BlockPos.betweenClosed(ORIGIN,
                ORIGIN.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
            BlockPos pos = position.immutable();
            MetaMachine machine = MetaMachine.getMachine(level, pos);
            if (machine instanceof HeatFurnaceMachine) {
                controllerPos = pos;
            } else if (machine instanceof HeatHatchMachine hatch) {
                if (hatch.getHeatContainer().getMaxInputHeatFlow() > 0) {
                    hatchPos = pos;
                }
            } else if (machine instanceof ItemBusPartMachine bus) {
                IO io = bus.getInventory().getHandlerIO();
                if (io.support(IO.IN)) inputs.add(pos);
                if (io.support(IO.OUT)) outputs.add(pos);
            }
        }
        require(controllerPos != null, "Template is missing the heat furnace controller");
        require(hatchPos != null, "Template is missing the LV heat input hatch");
        require(!inputs.isEmpty(), "Template is missing an item input bus");
        require(!outputs.isEmpty(), "Template is missing an item output bus");

        // The shipped template is 3x4x3: the real combustor is the bottom layer (outside the 3x3x3
        // furnace housing above it) and the LV heat input hatch sits directly on top of it. The
        // template must ship that first real chain instead of a hidden placeholder.
        sourcePos = hatchPos.below();
        require(sourcePos.getY() == ORIGIN.getY(),
                "The structure template must keep the coal combustor on its bottom layer, one block "
                        + "below the heat input hatch, found source=" + sourcePos + " hatch=" + hatchPos);
        require(MetaMachine.getMachine(level, sourcePos) instanceof LeadCoalCombustorMachine,
                "The shipped heat_furnace structure must contain the real lead coal combustor directly "
                        + "below the heat input hatch at " + sourcePos);
        inputBuses = List.copyOf(inputs);
        outputBuses = List.copyOf(outputs);
        LOG.append("Placed real heat_furnace template controller=").append(controllerPos)
                .append(" heatHatch=").append(hatchPos)
                .append(" inputBuses=").append(encode(inputBuses))
                .append(" outputBuses=").append(encode(outputBuses))
                .append(" prebuiltCombustor=").append(sourcePos).append('\n');
    }

    private static void seedBatch(ServerLevel level, HeatFurnaceMachine furnace,
                                  LeadCoalCombustorMachine source) {
        nativeId = findNativeRecipe(level).id;
        nativeEu = assertNativeFurnaceRecipe(level, nativeId).getInputEUt().getTotalEU();

        HeatContainer heat = hatch(level).getHeatContainer();
        HeatContainer sourceHeat = source.getHeatContainer();
        // Non-production fixed fixture: both stores are brought to the LV maximum temperature and
        // filled once. Natural warm-up remains a GameTest concern; this probe isolates persistence
        // and cross-process transfer.
        sourceHeat.setTemperature(sourceHeat.getMaxTemperature());
        sourceHeat.changeHeat(sourceHeat.getHeatCapacity());
        heat.setTemperature(heat.getMaxTemperature());
        heat.changeHeat(heat.getHeatCapacity());
        require(sourceHeat.getHeatStored() == sourceHeat.getHeatCapacity()
                        && sourceHeat.getTemperature() == sourceHeat.getMaxTemperature(),
                "Combustor fixture was not filled to 2048 HU at 673 K: " + sourceHeat);
        require(heat.getHeatStored() == heat.getHeatCapacity()
                        && heat.getTemperature() == heat.getMaxTemperature(),
                "Heat input hatch fixture was not filled to 2048 HU at 673 K: " + heat);
        require(!furnace.getRecipeLogic().isWorking(),
                "The furnace must not already run a recipe while the fixture is seeded: "
                        + snapshot(level, furnace));

        ItemBusPartMachine input = inputBus(level, 0);
        require(input.getInventory().insertItemInternal(0, new ItemStack(Items.COBBLESTONE), false).isEmpty(),
                "Could not insert exactly one cobblestone into the input bus");
        require(countAllItems(level, inputBuses) == 1, "Input bus must start with exactly one item");
        require(countAllItems(level, outputBuses) == 0, "Output bus must start empty");

        seeded = true;
        startLedger(level, furnace, source, heat, sourceHeat);
        LOG.append("Seeded one-shot fixture source=").append(sourceHeat.getHeatStored()).append("HU/")
                .append(sourceHeat.getTemperature()).append("K hatch=").append(heat.getHeatStored())
                .append("HU/").append(heat.getTemperature()).append("K, one real coal, one cobblestone; "
                        + "native recipe=").append(nativeId).append(" EU=").append(nativeEu)
                .append(" sourceOffset=").append(source.getOffsetTimer())
                .append(" gameTime=").append(level.getGameTime()).append('\n');
    }

    /**
     * Records the ledger baseline after the fixed fixture is in place and before the recipe can
     * start (the cobblestone is inserted after all machine ticks of this world tick, so the recipe
     * cannot have consumed anything yet).
     */
    private static void startLedger(ServerLevel level, HeatFurnaceMachine furnace,
                                    LeadCoalCombustorMachine source, HeatContainer heat,
                                    HeatContainer sourceHeat) {
        RecipeLogic logic = furnace.getRecipeLogic();
        require(!logic.isWorking(), "The ledger baseline must be recorded before the recipe starts");
        previousHatchHeat = heat.getHeatStored();
        previousSourceHeat = sourceHeat.getHeatStored();
        previousOffset = source.getOffsetTimer();
        previousGameTime = level.getGameTime();
        previousProgress = logic.getProgress();
        previousDuration = logic.getDuration();
        previousWorking = logic.isWorking();
        previousOutput = countAllItems(level, outputBuses);
        ledgerStartGameTime = level.getGameTime();
        ledgerActive = true;
        offsetBaselinePending = false;
        LOG.append("Heat ledger baseline: hatch=").append(previousHatchHeat)
                .append(" source=").append(previousSourceHeat)
                .append(" offset=").append(previousOffset)
                .append(" gameTime=").append(previousGameTime).append('\n');
    }

    private static void verifyWorkingRecipes(ServerLevel level, HeatFurnaceMachine furnace,
                                             RecipeLogic logic) {
        GTRecipe modified = logic.getLastRecipe();
        GTRecipe origin = logic.getLastOriginRecipe();
        require(modified != null, "Working recipe logic has no modified recipe");
        require(origin != null, "Working recipe logic has no origin recipe");
        require(origin.id.equals(nativeId),
                "Furnace did not run the stock recipe found in the recipe manager: " + origin.id
                        + " != " + nativeId);

        // The manager still holds the untouched vanilla smelting entry; its GT adaptation is what the
        // furnace really ran, so both representations are re-verified after the modifier ran.
        GTRecipe nativeRecipe = assertNativeFurnaceRecipe(level, nativeId);

        require(modified.id.equals(nativeId), "Modified recipe id changed: " + modified.id);
        require(modified.getInputEUt().getTotalEU() == 0,
                "Modified recipe must consume HU instead of EU, found " + modified.getInputEUt().getTotalEU());
        require(isExactlyOne(modified.getInputContents(ItemRecipeCapability.CAP), Items.COBBLESTONE),
                "Modified recipe input is not exactly one cobblestone: "
                        + itemSignature(modified.getInputContents(ItemRecipeCapability.CAP)));
        long tickHeat = heat(modified.getTickInputContents(HeatRecipeCapability.CAP));
        long initialHeat = heat(modified.getInputContents(HeatRecipeCapability.CAP));
        require(tickHeat + initialHeat > 0, "Modified recipe does not consume any HU");
        require(modified.parallels >= 1, "Modified recipe has an invalid parallel count " + modified.parallels);
        require(isExactlyOne(modified.getOutputContents(ItemRecipeCapability.CAP), Items.STONE),
                "Modified recipe output is not exactly one stone: "
                        + itemSignature(modified.getOutputContents(ItemRecipeCapability.CAP)));
        require(tickHeat == acceptedHuPerTick && initialHeat == acceptedHuInitial,
                "Recorded work-start HU (" + acceptedHuInitial + " initial + " + acceptedHuPerTick
                        + "/tick) differs from the accepted recipe (" + initialHeat + " + " + tickHeat + "/tick)");
        require(acceptedRecipe != null && acceptedRecipe.equals(modified.id.toString())
                        && acceptedDuration == modified.duration && acceptedStartProgress == 0,
                "Work-start record does not describe the recipe that is actually working");
        require(fingerprint(modified).equals(acceptedFingerprint),
                "The working recipe changed from the accepted work-start record: " + fingerprint(modified)
                        + " != " + acceptedFingerprint);

        LOG.append("Native/modified verified: nativeEU=").append(nativeRecipe.getInputEUt().getTotalEU())
                .append(" modifiedEU=").append(modified.getInputEUt().getTotalEU())
                .append(" huInitial=").append(initialHeat).append(" huPerTick=").append(tickHeat)
                .append(" parallels=").append(modified.parallels)
                .append(" duration=").append(modified.duration)
                .append(" temperatureCondition=").append(temperatureConditions(modified)).append('\n');
    }

    private static void captureSave(ServerLevel level, HeatFurnaceMachine furnace, RecipeLogic logic) {
        HeatContainer heat = hatch(level).getHeatContainer();
        LeadCoalCombustorMachine source = source(level);
        HeatContainer sourceHeat = source.getHeatContainer();
        GTRecipe recipe = logic.getLastRecipe();
        require(recipe != null, "The working recipe disappeared before the state was captured");
        require(ledgerActive && ledgerTicks > 0, "The heat ledger was not running at save time");
        require(countAllItems(level, inputBuses) == 0,
                "The one cobblestone must have been consumed at work start, found "
                        + inventory(level, inputBuses));
        require(countAllItems(level, outputBuses) == 0,
                "No output may exist while the batch is still working, found "
                        + inventory(level, outputBuses));
        String currentFingerprint = fingerprint(recipe);
        require(currentFingerprint.equals(acceptedFingerprint),
                "The working recipe no longer matches the accepted work-start record: " + currentFingerprint
                        + " != " + acceptedFingerprint);

        BEFORE.clear();
        BEFORE.setProperty("gameTime", Long.toString(level.getGameTime()));
        BEFORE.setProperty("controller", encode(controllerPos));
        BEFORE.setProperty("hatch", encode(hatchPos));
        BEFORE.setProperty("source", encode(sourcePos));
        BEFORE.setProperty("inputBuses", encode(inputBuses));
        BEFORE.setProperty("outputBuses", encode(outputBuses));

        BEFORE.setProperty("hatchHeat", Long.toString(heat.getHeatStored()));
        BEFORE.setProperty("hatchTemp", Integer.toString(heat.getTemperature()));
        BEFORE.setProperty("hatchMaxTemp", Integer.toString(heat.getMaxTemperature()));
        BEFORE.setProperty("hatchCapacity", Long.toString(heat.getHeatCapacity()));
        BEFORE.setProperty("bankHeat", Long.toString(furnace.getHeatBank().getHeatStored()));
        BEFORE.setProperty("bankTemp", Integer.toString(furnace.getHeatBank().getTemperature()));
        BEFORE.setProperty("sourceHeat", Long.toString(sourceHeat.getHeatStored()));
        BEFORE.setProperty("sourceTemp", Integer.toString(sourceHeat.getTemperature()));
        BEFORE.setProperty("fuelLeft", Integer.toString(source.getFuelBurnTimeLeft()));
        BEFORE.setProperty("fuelMax", Integer.toString(source.getFuelMaxBurnTime()));
        BEFORE.setProperty("cooldown", Integer.toString(source.getCooldownTicks()));
        BEFORE.setProperty("burning", Boolean.toString(source.isBurning()));

        // Durable work-start record: the post-completion checks must not depend on the native
        // recipe logic still caching this recipe.
        BEFORE.setProperty("acceptedRecipe", acceptedRecipe);
        BEFORE.setProperty("acceptedOrigin", acceptedOrigin);
        BEFORE.setProperty("acceptedParallels", Integer.toString(acceptedParallels));
        BEFORE.setProperty("acceptedDuration", Integer.toString(acceptedDuration));
        BEFORE.setProperty("acceptedHuInitial", Long.toString(acceptedHuInitial));
        BEFORE.setProperty("acceptedHuPerTick", Long.toString(acceptedHuPerTick));
        BEFORE.setProperty("acceptedFingerprint", acceptedFingerprint);
        BEFORE.setProperty("acceptedCondition", acceptedCondition);
        BEFORE.setProperty("acceptedStartProgress", Integer.toString(acceptedStartProgress));

        // Halt-tick diagnostics; the accepted record above is authoritative.
        require(logic.getLastOriginRecipe() != null
                        && logic.getLastOriginRecipe().id.toString().equals(acceptedOrigin),
                "The working origin recipe changed from the accepted work-start record: "
                        + (logic.getLastOriginRecipe() == null ? "none" : logic.getLastOriginRecipe().id)
                        + " != " + acceptedOrigin);
        BEFORE.setProperty("recipe", recipe.id.toString());
        BEFORE.setProperty("origin", acceptedOrigin);
        BEFORE.setProperty("native", nativeId.toString());
        BEFORE.setProperty("parallels", Integer.toString(recipe.parallels));
        BEFORE.setProperty("duration", Integer.toString(logic.getDuration()));
        BEFORE.setProperty("progress", Integer.toString(logic.getProgress()));
        BEFORE.setProperty("huPerTick", Long.toString(acceptedHuPerTick));
        BEFORE.setProperty("huInitial", Long.toString(acceptedHuInitial));
        BEFORE.setProperty("nativeEu", Long.toString(nativeEu));
        BEFORE.setProperty("modifiedEu", Long.toString(recipe.getInputEUt().getTotalEU()));
        BEFORE.setProperty("fingerprint", currentFingerprint);
        BEFORE.setProperty("temperatureCondition", temperatureConditions(recipe));
        BEFORE.setProperty("saveTarget", Integer.toString(saveTarget));

        BEFORE.setProperty("inputCount", Integer.toString(countAllItems(level, inputBuses)));
        BEFORE.setProperty("outputCount", Integer.toString(countAllItems(level, outputBuses)));
        BEFORE.setProperty("seedHeat", Long.toString(previousHatchHeat));

        BEFORE.setProperty("ledgerStartGameTime", Long.toString(ledgerStartGameTime));
        BEFORE.setProperty("ledgerGeneration", Long.toString(ledgerGeneration));
        BEFORE.setProperty("ledgerTransfer", Long.toString(ledgerTransfer));
        BEFORE.setProperty("ledgerConsumption", Long.toString(ledgerConsumption));
        BEFORE.setProperty("ledgerTicks", Integer.toString(ledgerTicks));
        BEFORE.setProperty("workTicks", Integer.toString(workTicks));

        try {
            StringWriter writer = new StringWriter();
            BEFORE.store(writer, "Thermal dedicated restart measured pre-state");
            Files.writeString(statePath(), writer.toString(), StandardCharsets.UTF_8);
        } catch (Exception failure) {
            throw new IllegalStateException("Could not write the thermal restart state", failure);
        }
        LOG.append("Saved state: gameTime=").append(level.getGameTime())
                .append(" ").append(snapshot(level, furnace))
                .append(" source(fuelLeft=").append(source.getFuelBurnTimeLeft())
                .append(" fuelMax=").append(source.getFuelMaxBurnTime())
                .append(" cooldown=").append(source.getCooldownTicks()).append(')')
                .append(" fingerprint=").append(currentFingerprint)
                .append(" ledger(ticks=").append(ledgerTicks)
                .append(" generation=").append(ledgerGeneration)
                .append(" transfer=").append(ledgerTransfer)
                .append(" consumption=").append(ledgerConsumption)
                .append(" workTicks=").append(workTicks).append(')').append('\n');
    }

    // ------------------------------------------------------------------ second JVM (resume)

    private static void resumeStart(ServerLevel level) {
        if (initialized) return;
        try {
            BEFORE.load(new StringReader(Files.readString(statePath(), StandardCharsets.UTF_8)));
        } catch (Exception failure) {
            throw new IllegalStateException("Could not read the thermal restart state", failure);
        }
        controllerPos = decodeOne(BEFORE.getProperty("controller"));
        hatchPos = decodeOne(BEFORE.getProperty("hatch"));
        sourcePos = decodeOne(BEFORE.getProperty("source"));
        inputBuses = decodeList(BEFORE.getProperty("inputBuses"));
        outputBuses = decodeList(BEFORE.getProperty("outputBuses"));

        acceptedRecipe = property("acceptedRecipe");
        acceptedOrigin = property("acceptedOrigin");
        acceptedParallels = integer("acceptedParallels");
        acceptedDuration = integer("acceptedDuration");
        acceptedHuInitial = longProperty("acceptedHuInitial");
        acceptedHuPerTick = longProperty("acceptedHuPerTick");
        acceptedFingerprint = property("acceptedFingerprint");
        acceptedCondition = property("acceptedCondition");
        acceptedStartProgress = integer("acceptedStartProgress");
        ledgerGeneration = longProperty("ledgerGeneration");
        ledgerTransfer = longProperty("ledgerTransfer");
        ledgerConsumption = longProperty("ledgerConsumption");
        ledgerTicks = integer("ledgerTicks");
        workTicks = integer("workTicks");
        ledgerStartGameTime = longProperty("ledgerStartGameTime");

        level.setChunkForced(0, 0, true);
        level.getChunk(0, 0);
        HeatConductorRestartHarness.resumeStart(level);
        ElectricHeaterRestartTest.verifyLoaded(level);

        HeatFurnaceMachine furnace = furnace(level);
        require(furnace != null, "Heat furnace multiblock was not restored before the first machine tick");
        HeatHatchMachine hatch = hatch(level);
        HeatContainer heat = hatch.getHeatContainer();
        LeadCoalCombustorMachine source = source(level);
        HeatContainer sourceHeat = source.getHeatContainer();
        RecipeLogic logic = furnace.getRecipeLogic();

        require(level.getGameTime() == longProperty("gameTime"),
                "World gameTime changed across save/load: " + level.getGameTime() + " != "
                        + BEFORE.getProperty("gameTime"));
        require(heat.getHeatStored() == longProperty("hatchHeat"),
                "Heat input hatch HU changed across save/load: " + heat.getHeatStored());
        require(heat.getTemperature() == integer("hatchTemp"),
                "Heat input hatch temperature changed across save/load: " + heat.getTemperature());
        require(heat.getMaxTemperature() == integer("hatchMaxTemp"),
                "Heat input hatch maximum temperature changed across save/load");
        require(heat.getHeatCapacity() == longProperty("hatchCapacity"),
                "Heat input hatch capacity changed across save/load");
        require(sourceHeat.getHeatStored() == longProperty("sourceHeat"),
                "Combustor HU changed across save/load: " + sourceHeat.getHeatStored());
        require(sourceHeat.getTemperature() == integer("sourceTemp"),
                "Combustor temperature changed across save/load: " + sourceHeat.getTemperature());
        require(source.getFuelBurnTimeLeft() == integer("fuelLeft"),
                "Combustor fuel left changed across save/load: " + source.getFuelBurnTimeLeft());
        require(source.getFuelMaxBurnTime() == integer("fuelMax"),
                "Combustor fuel maximum changed across save/load: " + source.getFuelMaxBurnTime());
        require(source.getCooldownTicks() == integer("cooldown"),
                "Combustor cooldown changed across save/load: " + source.getCooldownTicks());
        require(source.isBurning() == Boolean.parseBoolean(BEFORE.getProperty("burning")),
                "Combustor burning state changed across save/load");

        require(logic.isWorking(), "Saved WORKING status was not restored, status=" + logic.getStatus());
        require(logic.getProgress() == integer("progress"),
                "Saved progress was not restored: " + logic.getProgress() + " != " + BEFORE.getProperty("progress"));
        require(logic.getDuration() == integer("duration"),
                "Saved duration was not restored: " + logic.getDuration() + " != " + BEFORE.getProperty("duration"));
        require(logic.getLastRecipe() != null, "Modified recipe was not restored");
        String restoredFingerprint = fingerprint(logic.getLastRecipe());
        require(restoredFingerprint.equals(BEFORE.getProperty("fingerprint")),
                "Modified recipe/parallel/duration/HU/temperature condition changed across save/load: "
                        + restoredFingerprint + " != " + BEFORE.getProperty("fingerprint"));
        require(restoredFingerprint.equals(acceptedFingerprint),
                "Restored recipe does not match the accepted work-start fingerprint: " + restoredFingerprint
                        + " != " + acceptedFingerprint);
        require(logic.getLastOriginRecipe() != null
                        && logic.getLastOriginRecipe().id.toString().equals(BEFORE.getProperty("origin")),
                "Origin recipe changed across save/load");
        require(logic.getLastRecipe().id.toString().equals(BEFORE.getProperty("recipe")),
                "Modified recipe id changed across save/load");
        require(temperatureConditions(logic.getLastRecipe()).equals(BEFORE.getProperty("temperatureCondition")),
                "Temperature condition changed across save/load: "
                        + temperatureConditions(logic.getLastRecipe()));
        require(temperatureConditions(logic.getLastRecipe()).equals(acceptedCondition),
                "Temperature condition changed from the accepted work-start record: "
                        + temperatureConditions(logic.getLastRecipe()) + " != " + acceptedCondition);

        // The accepted work-start record must still describe the restored recipe; it is the only
        // source of the post-completion duration/HU/material expectations.
        require(logic.getDuration() == acceptedDuration,
                "Restored duration " + logic.getDuration() + " differs from the accepted work-start duration "
                        + acceptedDuration);
        require(acceptedStartProgress == 0,
                "The accepted work-start record must describe a fresh recipe start, found progress "
                        + acceptedStartProgress);
        require(acceptedRecipe.equals(logic.getLastRecipe().id.toString()),
                "Restored recipe id differs from the accepted work-start recipe");
        require(acceptedParallels == logic.getLastRecipe().parallels,
                "Restored parallels " + logic.getLastRecipe().parallels
                        + " differ from the accepted work-start parallels " + acceptedParallels);
        require(heat(logic.getLastRecipe().getInputContents(HeatRecipeCapability.CAP)) == acceptedHuInitial,
                "Restored initial HU demand differs from the accepted work-start record");
        require(heat(logic.getLastRecipe().getTickInputContents(HeatRecipeCapability.CAP)) == acceptedHuPerTick,
                "Restored per-tick HU demand differs from the accepted work-start record");
        require(acceptedHuPerTick > 0 || acceptedHuInitial > 0,
                "The accepted work-start recipe does not consume any HU");

        // The stock FURNACE_RECIPES entry must still be the untouched vanilla smelting recipe in the
        // fresh JVM, and its GT adaptation must still be the same native EU recipe the batch ran.
        ResourceLocation savedNative = ResourceLocation.parse(BEFORE.getProperty("native"));
        GTRecipe nativeRecipe = assertNativeFurnaceRecipe(level, savedNative);
        require(nativeRecipe.id.equals(savedNative),
                "The stock furnace recipe adapted under a different id in the resumed JVM: "
                        + nativeRecipe.id + " != " + savedNative);
        require(nativeRecipe.getInputEUt().getTotalEU() == longProperty("nativeEu"),
                "The stock furnace recipe's native EU input changed across save/load: "
                        + nativeRecipe.getInputEUt().getTotalEU() + " != " + BEFORE.getProperty("nativeEu"));
        LOG.append("Stock native recipe re-read in the resumed JVM: id=").append(savedNative)
                .append(" eu=").append(nativeRecipe.getInputEUt().getTotalEU())
                .append(" duration=").append(nativeRecipe.duration)
                .append(" conditions=").append(conditionSignature(nativeRecipe)).append('\n');

        require(countAllItems(level, inputBuses) == integer("inputCount"),
                "Input bus inventory changed across save/load: " + countAllItems(level, inputBuses));
        require(countAllItems(level, outputBuses) == integer("outputCount"),
                "Output bus inventory changed across save/load: " + countAllItems(level, outputBuses));

        // Continue the independent conservation ledger exactly from the restored containers. The
        // combustor block entity gets a fresh per-instance world-timer offset after a reload, so the
        // ten-tick generation phase is re-read from the observed timer instead of the saved one.
        previousHatchHeat = heat.getHeatStored();
        previousSourceHeat = sourceHeat.getHeatStored();
        previousOffset = source.getOffsetTimer();
        previousGameTime = level.getGameTime();
        previousProgress = logic.getProgress();
        previousDuration = logic.getDuration();
        previousWorking = logic.isWorking();
        previousOutput = countAllItems(level, outputBuses);
        ledgerActive = true;
        resumeAdvanceSeen = false;
        resumeStartupTicks = 0;
        previousRecipeAvailable = furnace.isRecipeLogicAvailable();
        offsetBaselinePending = true;

        initialized = true;
        LOG.append("Restored before the first machine tick: gameTime=").append(level.getGameTime())
                .append(" ").append(snapshot(level, furnace))
                .append(" fuelLeft=").append(source.getFuelBurnTimeLeft())
                .append(" fuelMax=").append(source.getFuelMaxBurnTime())
                .append(" cooldown=").append(source.getCooldownTicks())
                .append(" fingerprint=").append(restoredFingerprint)
                .append(" accepted(recipe=").append(acceptedRecipe)
                .append(" duration=").append(acceptedDuration)
                .append(" huInitial=").append(acceptedHuInitial)
                .append(" huPerTick=").append(acceptedHuPerTick)
                .append(" ledgerTicks=").append(ledgerTicks)
                .append(" workTicks=").append(workTicks)
                .append(" generation=").append(ledgerGeneration)
                .append(" consumption=").append(ledgerConsumption).append(")\n");
    }

    private static void resumeEnd(MinecraftServer server, ServerLevel level) {
        timeout("while finishing the resumed thermal batch");
        // The independent conductor companion advances on the same world ticks; it is unrelated
        // to the furnace ledger and must finish before the single PASS marker is written.
        HeatConductorRestartHarness.resumeEnd(level);
        HeatFurnaceMachine furnace = furnace(level);
        require(furnace != null, "The restored heat furnace disappeared during the resumed job");
        // The conservation ledger runs on every world tick, including the ticks where the restored
        // recipe logic has not been re-subscribed yet.
        observe(level, furnace);

        if (!bankChecked && furnace.isFormed()) {
            var bank = furnace.getHeatBank();
            if (bank.getHeatCapacity() > 0) {
                HeatContainer heat = hatch(level).getHeatContainer();
                require(bank.getHeatStored() == heat.getHeatStored(),
                        "Furnace heat bank did not restore the hatch HU: " + bank.getHeatStored()
                                + " != " + heat.getHeatStored());
                require(bank.getTemperature() == heat.getTemperature(),
                        "Furnace heat bank did not restore the hatch temperature: " + bank.getTemperature()
                                + " != " + heat.getTemperature());
                bankChecked = true;
                LOG.append("Heat bank reattached after load: ").append(bank.getHeatStored())
                        .append("HU/").append(bank.getTemperature()).append("K\n");
            }
        }
        if (!furnace.isFormed()) return;

        if (!completed) {
            int outputs = countAllItems(level, outputBuses);
            if (outputs == 0) return;
            RecipeLogic logic = furnace.getRecipeLogic();
            require(outputs == 1, "Resumed batch produced an unexpected item count: " + outputs);
            require(countItems(level, outputBuses, Items.STONE) == 1
                            && countAllItems(level, outputBuses) == 1,
                    "Output bus must hold exactly one real stone: " + inventory(level, outputBuses));
            require(countAllItems(level, inputBuses) == 0,
                    "Input must be consumed exactly once, found " + inventory(level, inputBuses));
            require(!logic.isWorking(), "Recipe still reports WORKING after output appeared");
            // After completion the native RecipeLogic may clear lastRecipe/duration/lastOriginRecipe
            // while searching, so the accepted work-start record is validated instead.
            require(workTicks == acceptedDuration,
                    "The observed batch advanced " + workTicks + " working ticks, but the accepted recipe "
                            + acceptedRecipe + " lasts " + acceptedDuration + " ticks");
            long expectedConsumption = acceptedHuInitial + acceptedHuPerTick * (long) acceptedDuration;
            require(ledgerConsumption == expectedConsumption,
                    "The batch consumed " + ledgerConsumption + " HU in total, but the accepted recipe demands "
                            + expectedConsumption + " HU (" + acceptedHuInitial + " initial + "
                            + acceptedHuPerTick + "/tick for " + acceptedDuration + " ticks)");
            completed = true;
            stable = 0;
            LOG.append("Resumed batch completed after ").append(workTicks)
                    .append(" total working ticks; input=").append(countAllItems(level, inputBuses))
                    .append(" output=").append(inventory(level, outputBuses))
                    .append(" acceptedRecipe=").append(acceptedRecipe)
                    .append(" acceptedDuration=").append(acceptedDuration)
                    .append(" acceptedHuPerTick=").append(acceptedHuPerTick)
                    .append(" ledgerConsumption=").append(ledgerConsumption)
                    .append(" ledgerGeneration=").append(ledgerGeneration)
                    .append(" ").append(snapshot(level, furnace)).append('\n');
            return;
        }

        require(countAllItems(level, outputBuses) == 1
                        && countItems(level, outputBuses, Items.STONE) == 1,
                "Output changed during the hold: " + inventory(level, outputBuses));
        require(countAllItems(level, inputBuses) == 0,
                "Input reappeared during the hold: " + inventory(level, inputBuses));
        if (++stable >= HOLD_TICKS) {
            // One result marker for both independent fixtures: the original thermal batch and the
            // low-rate conductor companion must both be successful before PASS is written.
            if (!HeatConductorRestartHarness.isResolved()) return;
            ElectricHeaterRestartTest.verifyResumed(level);
            LOG.append("HV heater restored 585 EU, 333 HU and 503 K before the first machine tick, then converted exactly 512 EU after restart.\n");
            complete(server, true, "Completed and held exactly one real stone for " + HOLD_TICKS
                    + " ticks with no repeat consumption or duplicated product: " + snapshot(level, furnace));
        }
    }

    // ------------------------------------------------------------------ independent HU ledger

    /**
     * Verifies one world tick of the real source -> hatch -> furnace chain.
     *
     * <p>Every observation is the end-of-tick state. The previous observation is therefore the
     * pre-tick state of this world tick, which is exactly what the independent oracle needs:</p>
     * <ul>
     *     <li>{@code expectedGeneration} follows from the documented combustor law and the observed
     *     world timer, never from the observed source delta;</li>
     *     <li>{@code demand} is the accepted modified recipe's initial HU when the recipe just
     *     started, its per-tick HU when progress really advanced (or the batch finished), and zero
     *     otherwise;</li>
     *     <li>combined source+hatch inventory must change by exactly
     *     {@code expectedGeneration - demand}, i.e. no HU is manufactured and none is lost.</li>
     * </ul>
     */
    private static void observe(ServerLevel level, HeatFurnaceMachine furnace) {
        require(ledgerActive, "The heat ledger was observed before its baseline was recorded");
        HeatHatchMachine hatchMachine = hatch(level);
        LeadCoalCombustorMachine source = source(level);
        HeatContainer heat = hatchMachine.getHeatContainer();
        HeatContainer sourceHeat = source.getHeatContainer();
        RecipeLogic logic = furnace.getRecipeLogic();

        long hatchNow = heat.getHeatStored();
        long sourceNow = sourceHeat.getHeatStored();
        long offset = source.getOffsetTimer();
        long gameTime = level.getGameTime();
        int progress = logic.getProgress();
        int duration = logic.getDuration();
        boolean working = logic.isWorking();
        boolean waiting = logic.isWaiting();
        int output = countAllItems(level, outputBuses);

        require(gameTime == previousGameTime + 1L,
                "The heat ledger lost a world epoch: gameTime " + previousGameTime + " -> " + gameTime
                        + "; every world epoch must advance by exactly one tick");
        require(offset == previousOffset + 1L
                        || (offsetBaselinePending && offset >= previousOffset && offset <= previousOffset + 1L),
                "The combustor world timer did not advance by exactly one per world epoch: "
                        + previousOffset + " -> " + offset + " (ledger tick " + ledgerTicks + ")");
        offsetBaselinePending = false;
        require(!waiting,
                "The maximally fed furnace went WAITING instead of processing: " + logic.getFailureReasons()
                        + " (" + snapshot(level, furnace) + ")");

        int sourceTemperature = sourceHeat.getTemperature();
        require(sourceTemperature == LeadCoalCombustorMachine.MAX_TEMPERATURE,
                "Combustor temperature must stay at " + LeadCoalCombustorMachine.MAX_TEMPERATURE
                        + " K during the one-coal job, found " + sourceTemperature + "K");
        require(heat.getTemperature() == HeatHatchMachine.MAX_TEMPERATURE,
                "Heat input hatch temperature must stay at " + HeatHatchMachine.MAX_TEMPERATURE
                        + " K during the job, found " + heat.getTemperature() + "K");
        require(source.getFuelMaxBurnTime() > 0 && source.getFuelBurnTimeLeft() > 0,
                "The single coal must not expire during this short job: fuelLeft="
                        + source.getFuelBurnTimeLeft() + "/" + source.getFuelMaxBurnTime());

        boolean completedNow = output > previousOutput;
        boolean startedNow = !previousWorking && working && progress == 0 && previousDuration == 0
                && duration > 0;
        boolean advanced = working && progress == previousProgress + 1;
        require(!completedNow || previousWorking,
                "The output bus gained " + (output - previousOutput) + " item(s) without a working recipe "
                        + "tick: " + snapshot(level, furnace));

        if (startedNow) {
            GTRecipe accepted = logic.getLastRecipe();
            require(accepted != null,
                    "The recipe logic reports WORKING but exposes no modified recipe at work start: "
                            + snapshot(level, furnace));
            recordAcceptedRecipe(accepted, logic);
        }

        long demand;
        if (startedNow) {
            demand = acceptedHuInitial;
        } else if (advanced || completedNow) {
            demand = acceptedHuPerTick;
        } else {
            demand = 0L;
        }

        long expectedGeneration = expectedSourceGeneration(offset, previousSourceHeat, sourceTemperature);
        long hatchDelta = hatchNow - previousHatchHeat;
        long sourceDelta = sourceNow - previousSourceHeat;
        long expectedNet = expectedGeneration - demand;
        require(hatchDelta + sourceDelta == expectedNet,
                "Combined combustor+hatch HU changed by " + (hatchDelta + sourceDelta)
                        + " but the independent source law predicts " + expectedGeneration
                        + " HU generation minus " + demand + " HU real recipe demand = " + expectedNet
                        + " (hatchDelta=" + hatchDelta + ", sourceDelta=" + sourceDelta
                        + ", offset=" + offset + " mod10=" + Math.floorMod(offset, 10L)
                        + ", sourceT=" + sourceTemperature + "K, progress=" + progress + "/" + duration
                        + ", working=" + working + ", completedNow=" + completedNow + "): "
                        + snapshot(level, furnace));

        long transfer = hatchDelta + demand;
        require(transfer >= 0L, "The heat ledger implies a negative hatch transfer " + transfer
                + " (hatchDelta=" + hatchDelta + ", demand=" + demand + "): " + snapshot(level, furnace));
        require(transfer <= LeadCoalCombustorMachine.HEAT_OUTPUT_LIMIT,
                "The hatch received " + transfer + " HU in one tick, above the "
                        + LeadCoalCombustorMachine.HEAT_OUTPUT_LIMIT + " HU/t source output limit: "
                        + snapshot(level, furnace));

        if (completedNow) {
            require(previousDuration == acceptedDuration,
                    "The completed batch had duration " + previousDuration + " instead of the accepted "
                            + acceptedDuration);
        } else if (startedNow) {
            require(duration == acceptedDuration && progress == 0,
                    "The freshly accepted recipe must start at progress 0 with the accepted duration");
        } else if (working) {
            if (progress != previousProgress + 1) {
                boolean resumeStartup = RESUME && previousWorking && !resumeAdvanceSeen
                        && progress == previousProgress && duration == previousDuration
                        && resumeStartupTicks < MAX_RESUME_STARTUP_TICKS
                        && (!furnace.isRecipeLogicAvailable() || !previousRecipeAvailable);
                require(resumeStartup,
                        "The working recipe moved from progress " + previousProgress + " to " + progress
                                + " instead of exactly one tick per world epoch (duration " + duration
                                + ", accepted duration " + acceptedDuration + ", status " + logic.getStatus()
                                + ", available=" + furnace.isRecipeLogicAvailable()
                                + ", previousAvailable=" + previousRecipeAvailable
                                + ", patternError=" + furnace.getMultiblockState().error
                                + "): " + snapshot(level, furnace));
                resumeStartupTicks++;
            } else {
                if (RESUME && !resumeAdvanceSeen) {
                    LOG.append("Native controller scan resumed processing after ")
                            .append(resumeStartupTicks).append(" startup ticks; exact HU ledger retained\n");
                }
                resumeAdvanceSeen = true;
            }
            require(duration == acceptedDuration && previousDuration == acceptedDuration,
                    "The working recipe duration changed from the accepted " + acceptedDuration
                            + " to " + duration + ": " + snapshot(level, furnace));
        } else if (previousWorking) {
            throw new AssertionError("The recipe logic left WORKING without producing its output and without "
                    + "going WAITING: progress=" + progress + "/" + duration + ", status=" + logic.getStatus()
                    + ", output=" + inventory(level, outputBuses) + "; " + snapshot(level, furnace));
        }

        require(completedNow ? output == previousOutput + 1 : output == previousOutput,
                "The output bus changed while the recipe was not completing: previous=" + previousOutput
                        + " now=" + output + "; " + snapshot(level, furnace));

        ledgerGeneration += expectedGeneration;
        ledgerTransfer += transfer;
        ledgerConsumption += demand;
        ledgerTicks++;
        if (advanced || completedNow) workTicks++;

        previousHatchHeat = hatchNow;
        previousSourceHeat = sourceNow;
        previousOffset = offset;
        previousGameTime = gameTime;
        previousProgress = progress;
        previousDuration = duration;
        previousWorking = working;
        previousRecipeAvailable = furnace.isRecipeLogicAvailable();
        previousOutput = output;
    }

    /**
     * Independent expectation of the combustor's internal generation for one world tick.
     *
     * <p>This is the documented native law, not a rearrangement of observed inventory changes. The
     * 96 HU / 5 K fuel step only fires on every twelfth offset tick while the store is below its
     * material maximum, so a source held at 673 K can only add the ten-offset-tick
     * {@code floor(80 * T / 673 / 2)} amount, further clamped by the remaining capacity. No other
     * internal change exists while fuel is left, and the source accepts no external input.</p>
     */
    private static long expectedSourceGeneration(long offset, long previousSourceHeat, int sourceTemperature) {
        if (Math.floorMod(offset, 10L) != 0L) return 0L;
        if (sourceTemperature < LeadCoalCombustorMachine.MIN_OUTPUT_TEMPERATURE) return 0L;
        long amount = (long) (int) (LeadCoalCombustorMachine.BASE_HEAT_OUTPUT
                * (sourceTemperature / (LeadCoalCombustorMachine.MAX_TEMPERATURE * 1.0D)) / 2.0D);
        if (amount <= 0L) return 0L;
        long headroom = Math.max(0L, LeadCoalCombustorMachine.HEAT_CAPACITY - previousSourceHeat);
        return Math.min(amount, headroom);
    }

    private static void recordAcceptedRecipe(GTRecipe recipe, RecipeLogic logic) {
        GTRecipe origin = logic.getLastOriginRecipe();
        require(origin != null,
                "The furnace did not expose the loaded origin recipe at work start: "
                        + snapshotRecipe(recipe));
        acceptedRecipe = recipe.id.toString();
        acceptedOrigin = origin.id.toString();
        acceptedParallels = recipe.parallels;
        acceptedDuration = recipe.duration;
        acceptedHuInitial = heat(recipe.getInputContents(HeatRecipeCapability.CAP));
        acceptedHuPerTick = heat(recipe.getTickInputContents(HeatRecipeCapability.CAP));
        acceptedFingerprint = fingerprint(recipe);
        acceptedCondition = temperatureConditions(recipe);
        acceptedStartProgress = logic.getProgress();
        require(acceptedDuration > 0, "The accepted recipe has no positive duration: " + snapshotRecipe(recipe));
        require(logic.getDuration() == acceptedDuration,
                "The recipe logic duration " + logic.getDuration() + " differs from the accepted recipe "
                        + acceptedDuration);
        require(acceptedStartProgress == 0,
                "A freshly accepted recipe must start at progress 0, found " + acceptedStartProgress);
        require(acceptedHuPerTick > 0 || acceptedHuInitial > 0,
                "The accepted recipe declares no HU demand at all: " + snapshotRecipe(recipe));
        LOG.append("Accepted work start: recipe=").append(acceptedRecipe)
                .append(" origin=").append(acceptedOrigin)
                .append(" parallels=").append(acceptedParallels)
                .append(" duration=").append(acceptedDuration)
                .append(" huInitial=").append(acceptedHuInitial)
                .append(" huPerTick=").append(acceptedHuPerTick)
                .append(" temperatureCondition=").append(acceptedCondition)
                .append(" fingerprint=").append(acceptedFingerprint).append('\n');
    }

    // ------------------------------------------------------------------ recipe inspection

    /**
     * Finds the stock cobblestone -> stone furnace recipe the real chain runs.
     *
     * <p>The stock electric furnace type proxies the vanilla {@link RecipeType#SMELTING} registry, so
     * the raw entries of that registry are plain vanilla {@link SmeltingRecipe} objects and GTM only
     * adapts them to a GT recipe when it looks one up. Every raw entry that could be the cobblestone
     * batch is therefore adapted exactly like the lookup does (the public
     * {@code GTRecipeTypes.FURNACE_RECIPES.toGTrecipe(id, recipe)}), and only a raw entry whose GT
     * form really is the cobblestone -> stone batch is accepted. A registry that really stores a GT
     * recipe is accepted as-is. The manager is only read: adapting builds a fresh recipe, so no
     * replacement is injected into it and the vanilla entry is never mutated.</p>
     */
    private static GTRecipe findNativeRecipe(ServerLevel level) {
        List<GTRecipe> candidates = new ArrayList<>();
        // The typed result is copied into a Recipe<?> collection before iterating: a proxy smelting
        // registry may hold both vanilla smelting recipes and real GT recipes, and the generic
        // signature of getAllRecipesFor would otherwise insert a SmeltingRecipe cast.
        Collection<Recipe<?>> rawRecipes = new ArrayList<>(
                level.getRecipeManager().getAllRecipesFor(RecipeType.SMELTING));
        for (Recipe<?> raw : rawRecipes) {
            if (raw instanceof GTRecipe gtRecipe) {
                if (isNativeCobblestoneToStone(gtRecipe)) candidates.add(gtRecipe);
                continue;
            }
            if (!(raw instanceof SmeltingRecipe smelting)) continue;
            if (!isCobblestoneToStoneSmelting(smelting, level.registryAccess())) continue;
            GTRecipe adapted = adaptNativeFurnaceRecipe(raw.getId(), smelting);
            if (isNativeCobblestoneToStone(adapted)) candidates.add(adapted);
        }
        require(!candidates.isEmpty(),
                "The smelting registry has no stock cobblestone -> stone recipe that the electric furnace "
                        + "type adapts to its native " + NATIVE_EU + " EU/t recipe; the native EU recipe "
                        + "required by this test is missing");
        candidates.sort(Comparator.comparing(candidate -> candidate.id.toString()));
        return candidates.get(0);
    }

    /**
     * Asserts that the stock recipe is intact in both of its representations and returns the GT form.
     *
     * <p>The manager's raw entry must still be the vanilla smelting recipe with its cobblestone
     * input, stone output and stock cooking time, and a registry that really stores a GT recipe must
     * still hold the cobblestone -> stone batch: nothing may have been swapped in or edited. The GT
     * form GTM really runs must then be the native {@value #NATIVE_EU} EU/t, HU-free,
     * {@value #NATIVE_COOKING_TIME}-tick cobblestone -> stone recipe. The adaptation builds a fresh
     * recipe, so this simultaneously proves the copy-on-write thermal modifier left the manager alone.</p>
     */
    private static GTRecipe assertNativeFurnaceRecipe(ServerLevel level, ResourceLocation id) {
        Recipe<?> raw = level.getRecipeManager().byKey(id).orElse(null);
        require(raw != null, "The stock furnace recipe " + id + " is missing from the recipe manager");
        GTRecipe nativeRecipe;
        if (raw instanceof SmeltingRecipe smelting) {
            require(isCobblestoneToStoneSmelting(smelting, level.registryAccess()),
                    "The recipe manager's vanilla smelting entry " + id
                            + " is no longer exactly one cobblestone -> one stone: "
                            + smelting.getIngredients() + " -> "
                            + smelting.getResultItem(level.registryAccess()));
            require(smelting.getCookingTime() == NATIVE_COOKING_TIME,
                    "The recipe manager's vanilla smelting entry " + id + " lost its stock "
                            + NATIVE_COOKING_TIME + "-tick cooking time, found "
                            + smelting.getCookingTime() + " ticks");
            nativeRecipe = adaptNativeFurnaceRecipe(id, smelting);
        } else if (raw instanceof GTRecipe gtRecipe) {
            nativeRecipe = gtRecipe;
        } else {
            throw new AssertionError("The recipe manager stores " + id + " as " + raw.getClass().getName()
                    + " instead of the vanilla smelting recipe the stock furnace type proxies, so the "
                    + "native furnace recipe cannot be inspected");
        }
        require(nativeRecipe.inputs.size() == 1 && nativeRecipe.inputs.containsKey(ItemRecipeCapability.CAP)
                        && isExactlyOne(nativeRecipe.getInputContents(ItemRecipeCapability.CAP), Items.COBBLESTONE),
                "The GT form of the stock furnace recipe must be exactly one cobblestone input, found "
                        + itemSignature(nativeRecipe.getInputContents(ItemRecipeCapability.CAP)));
        require(nativeRecipe.outputs.size() == 1 && nativeRecipe.outputs.containsKey(ItemRecipeCapability.CAP)
                        && isExactlyOne(nativeRecipe.getOutputContents(ItemRecipeCapability.CAP), Items.STONE),
                "The GT form of the stock furnace recipe must be exactly one stone output, found "
                        + itemSignature(nativeRecipe.getOutputContents(ItemRecipeCapability.CAP)));
        require(nativeRecipe.getInputEUt().getTotalEU() == NATIVE_EU,
                "The GT form of the stock furnace recipe must keep its native " + NATIVE_EU
                        + " EU/t input, found " + nativeRecipe.getInputEUt().getTotalEU() + " EU/t");
        require(nativeRecipe.duration == NATIVE_COOKING_TIME,
                "The GT form of the stock furnace recipe must keep its native " + NATIVE_COOKING_TIME
                        + "-tick duration, found " + nativeRecipe.duration + " ticks");
        require(nativeRecipe.getInputContents(HeatRecipeCapability.CAP).isEmpty()
                        && nativeRecipe.getTickInputContents(HeatRecipeCapability.CAP).isEmpty(),
                "The stock furnace recipe must stay HU-free before the thermal modifier runs");
        return nativeRecipe;
    }

    /** Reproduces GTM's public lookup adaptation of a vanilla smelting recipe into a GT recipe. */
    private static GTRecipe adaptNativeFurnaceRecipe(ResourceLocation id, SmeltingRecipe raw) {
        GTRecipe adapted = GTRecipeTypes.FURNACE_RECIPES.toGTrecipe(id, raw);
        require(adapted != null,
                "The stock furnace type did not adapt the vanilla smelting recipe " + id + " to its GT form");
        return adapted;
    }

    private static boolean isCobblestoneToStoneSmelting(SmeltingRecipe recipe, RegistryAccess registries) {
        return recipe.getIngredients().size() == 1
                && isExactlyOne(recipe.getIngredients().get(0), Items.COBBLESTONE)
                && isExactlyOne(recipe.getResultItem(registries), Items.STONE);
    }

    private static boolean isNativeCobblestoneToStone(GTRecipe recipe) {
        return recipe.inputs.size() == 1 && recipe.inputs.containsKey(ItemRecipeCapability.CAP)
                && recipe.outputs.size() == 1 && recipe.outputs.containsKey(ItemRecipeCapability.CAP)
                && isExactlyOne(recipe.getInputContents(ItemRecipeCapability.CAP), Items.COBBLESTONE)
                && isExactlyOne(recipe.getOutputContents(ItemRecipeCapability.CAP), Items.STONE)
                && recipe.getInputEUt().getTotalEU() > 0
                && recipe.getTickInputContents(HeatRecipeCapability.CAP).isEmpty();
    }

    private static boolean isExactlyOne(List<Content> contents, Item item) {
        return contents.size() == 1
                && isExactlyOne(ItemRecipeCapability.CAP.of(contents.get(0).content), item);
    }

    private static boolean isExactlyOne(Ingredient ingredient, Item item) {
        ItemStack[] stacks = ingredient.getItems();
        if (stacks.length != 1) return false;
        int amount = ingredient instanceof SizedIngredient sized ? sized.getAmount() : stacks[0].getCount();
        return amount == 1 && stacks[0].is(item);
    }

    private static boolean isExactlyOne(ItemStack stack, Item item) {
        return stack.getCount() == 1 && stack.is(item);
    }

    private static long heat(List<Content> contents) {
        long total = 0;
        for (Content content : contents) {
            total += HeatRecipeCapability.CAP.of(content.content);
        }
        return total;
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

    private static String conditionSignature(GTRecipe recipe) {
        List<String> parts = new ArrayList<>();
        for (RecipeCondition<?> condition : recipe.conditions) {
            parts.add(condition.getClass().getName() + "=" + condition.serialize());
        }
        Collections.sort(parts);
        return String.join(";", parts);
    }

    private static String temperatureConditions(GTRecipe recipe) {
        List<String> parts = new ArrayList<>();
        for (RecipeCondition<?> condition : recipe.conditions) {
            if (condition.getClass().getSimpleName().contains("Temperature")) {
                parts.add(condition.getClass().getSimpleName() + ":" + condition.serialize());
            }
        }
        Collections.sort(parts);
        return parts.isEmpty() ? "none" : String.join(";", parts);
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
                + "|cond=" + conditionSignature(recipe);
    }

    private static String snapshotRecipe(GTRecipe recipe) {
        return recipe == null ? "recipe=none" : "recipe=" + fingerprint(recipe);
    }

    // ------------------------------------------------------------------ inventories and snapshot

    private static int countAllItems(ServerLevel level, List<BlockPos> buses) {
        return countItems(level, buses, null);
    }

    private static int countItems(ServerLevel level, List<BlockPos> buses, Item item) {
        int total = 0;
        for (BlockPos pos : buses) {
            ItemBusPartMachine bus = machine(level, pos, ItemBusPartMachine.class);
            for (int slot = 0; slot < bus.getInventory().getSlots(); slot++) {
                ItemStack stack = bus.getInventory().getStackInSlot(slot);
                if (stack.isEmpty()) continue;
                if (item == null || stack.is(item)) total += stack.getCount();
            }
        }
        return total;
    }

    private static String inventory(ServerLevel level, List<BlockPos> buses) {
        List<String> parts = new ArrayList<>();
        for (BlockPos pos : buses) {
            ItemBusPartMachine bus = machine(level, pos, ItemBusPartMachine.class);
            for (int slot = 0; slot < bus.getInventory().getSlots(); slot++) {
                ItemStack stack = bus.getInventory().getStackInSlot(slot);
                if (!stack.isEmpty()) parts.add(pos.toShortString() + "#" + slot + "="
                        + stack.getCount() + "x" + stack.getItem());
            }
        }
        Collections.sort(parts);
        return parts.isEmpty() ? "empty" : String.join(",", parts);
    }

    private static String snapshot(ServerLevel level, HeatFurnaceMachine furnace) {
        try {
            HeatContainer heat = hatch(level).getHeatContainer();
            LeadCoalCombustorMachine source = source(level);
            HeatContainer sourceHeat = source.getHeatContainer();
            RecipeLogic logic = furnace.getRecipeLogic();
            return "progress=" + logic.getProgress() + "/" + logic.getDuration()
                    + " status=" + logic.getStatus()
                    + " offset=" + source.getOffsetTimer()
                    + " gameTime=" + level.getGameTime()
                    + " hatch=" + heat.getHeatStored() + "HU/" + heat.getTemperature() + "K"
                    + " source=" + sourceHeat.getHeatStored() + "HU/" + sourceHeat.getTemperature() + "K"
                    + " fuel=" + source.getFuelBurnTimeLeft() + "/" + source.getFuelMaxBurnTime()
                    + " cooldown=" + source.getCooldownTicks()
                    + " failures=" + logic.getFailureReasons()
                    + " input=" + countAllItems(level, inputBuses)
                    + " output=" + countAllItems(level, outputBuses);
        } catch (Throwable failure) {
            return "snapshot failed: " + failure;
        }
    }

    // ------------------------------------------------------------------ fixtures

    private static HeatFurnaceMachine furnace(ServerLevel level) {
        if (controllerPos == null) return null;
        MetaMachine machine = MetaMachine.getMachine(level, controllerPos);
        return machine instanceof HeatFurnaceMachine furnace ? furnace : null;
    }

    private static HeatHatchMachine hatch(ServerLevel level) {
        return machine(level, hatchPos, HeatHatchMachine.class);
    }

    private static LeadCoalCombustorMachine source(ServerLevel level) {
        return machine(level, sourcePos, LeadCoalCombustorMachine.class);
    }

    private static ItemBusPartMachine inputBus(ServerLevel level, int index) {
        require(!inputBuses.isEmpty(), "No item input bus recorded");
        return machine(level, inputBuses.get(index), ItemBusPartMachine.class);
    }

    private static <T> T machine(ServerLevel level, BlockPos pos, Class<T> type) {
        MetaMachine machine = MetaMachine.getMachine(level, pos);
        require(machine != null, "No machine at " + pos);
        require(type.isInstance(machine), "Expected " + type.getSimpleName() + " at " + pos
                + ", found " + machine.getClass().getSimpleName());
        return type.cast(machine);
    }

    private static int saveTarget(int duration) {
        if (duration <= 1) {
            throw new AssertionError("Furnace recipe duration " + duration
                    + " is too short to halt between two JVMs");
        }
        int target = Math.min(MAX_SAVE_PROGRESS, Math.max(1, duration / 2));
        return Math.min(target, duration - 1);
    }

    // ------------------------------------------------------------------ state, positions, completion

    private static void timeout(String phase) {
        if (++ticks > MAX_TICKS) {
            throw new AssertionError("Timed out after " + ticks + " ticks " + phase);
        }
    }

    private static Path statePath() {
        return Path.of(System.getProperty("sq.test.state")).toAbsolutePath();
    }

    private static String property(String key) {
        String value = BEFORE.getProperty(key);
        require(value != null && !value.isBlank(), "Saved thermal state is missing '" + key + "'");
        return value;
    }

    private static int integer(String key) {
        return Integer.parseInt(property(key));
    }

    private static long longProperty(String key) {
        return Long.parseLong(property(key));
    }

    private static String encode(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    private static String encode(List<BlockPos> positions) {
        List<String> parts = new ArrayList<>();
        for (BlockPos pos : positions) parts.add(encode(pos));
        return String.join(";", parts);
    }

    private static BlockPos decodeOne(String value) {
        require(value != null && !value.isBlank(), "Missing machine position in the saved thermal state");
        String[] parts = value.split(",");
        require(parts.length == 3, "Malformed machine position: " + value);
        return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
    }

    private static List<BlockPos> decodeList(String value) {
        List<BlockPos> positions = new ArrayList<>();
        if (value == null || value.isBlank()) return positions;
        for (String part : value.split(";")) positions.add(decodeOne(part));
        return positions;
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
        LOG.append(message).append('\n')
                .append(HeatConductorRestartHarness.describe()).append('\n')
                .append(pass ? "PASS\n" : "FAIL\n");
        try {
            Files.writeString(Path.of(System.getProperty("sq.test.result")), LOG, StandardCharsets.UTF_8);
        } catch (Exception failure) {
            throw new RuntimeException("Could not write the thermal restart test result", failure);
        } finally {
            if (server != null) server.halt(false);
        }
    }
}
