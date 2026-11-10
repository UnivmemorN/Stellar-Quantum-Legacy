package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.feature.IVoidable.VoidingMode;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import dev.stellarquantum.steam.ElectronicHeatRecipes;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.NativeHeatRecipes;
import dev.stellarquantum.steam.SteamBasicMaterials;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.bolt;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.cableGtSingle;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.foil;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ring;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.wireFine;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.wireGtSingle;

/**
 * Gameplay-level tests of the heat electronic processor and the LV circuit chain it closes.
 *
 * <p>Every positive structure is the shipped production blueprint placed through the real
 * structure manager. The six electronic recipe laws and the seventh basic-circuit-board recipe are
 * read back from the loaded recipe manager; the actual runs drive the real recipe logic with real
 * item buses, real heat hatches and (where applicable) a real high pressure solid combustor. The
 * two finished-tube conversions are permanently absent because the bronze pressure line owns the
 * finished tube; the component entry and the LV/MV circuit entries stay. The natural-source case
 * never writes HU/temperature: it preheats a real {@code HIGH_PRESSURE_SOLID} source to 873 K with
 * its MV side output before the fresh consumer is installed.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ElectronicHeatGameTests {

    private static final ResourceLocation PROCESSOR_ID =
            ElectronicHeatTestRig.id("heat_electronic_processor");
    private static final String STARTUP_KEY = "stellar_quantum_steam.machine.heat.startup_hint";
    /** Free one-block slot in the empty workshop template, west of the two processor rigs. */
    private static final BlockPos ASSEMBLER_POS = new BlockPos(7, 2, 2);
    private static final int ASSEMBLER_EU_BANK = 20_000;
    private static final int COMPONENTS_PER_THERMAL_BATCH = 4;
    private static final String ASSEMBLER_TUBE_RECIPE = "assembler/vacuum_tube_batch_copper";

    private ElectronicHeatGameTests() {}

    // ---------------------------------------------------------------------------------------------
    // 1. Manager laws
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.EMPTY)
    public static void permanentElectronicLawsAreExactAndCarryNoEu(GameTestHelper helper) {
        for (CoalTestRig.RecipeLaw law : laws()) {
            GTRecipe recipe = CoalTestRig.recipe(helper, law.id());
            var expectedType = law.id().startsWith("heat_chemical/")
                    ? NativeHeatRecipes.HEAT_CHEMICAL_RECIPES
                    : ElectronicHeatRecipes.ELECTRONIC_PROCESSOR_RECIPES;
            helper.assertTrue(recipe.getType() == expectedType,
                    law.id() + " must live in the " + (expectedType == NativeHeatRecipes.HEAT_CHEMICAL_RECIPES
                            ? "heat_chemical" : "heat_electronic_processor") + " map, found " +
                            recipe.getId());
            CoalTestRig.assertLaw(helper, law, recipe);
        }
        GTRecipe board = CoalTestRig.recipe(helper, "heat_chemical/circuit/basic_circuit_board");
        helper.assertTrue(board.getType() == NativeHeatRecipes.HEAT_CHEMICAL_RECIPES,
                "The ninth board recipe must stay on the heat chemical map");
        helper.assertTrue(HeatTestRig.heatInputOf(board) == 20L && board.duration == 200 &&
                        HeatTestRig.temperatureCondition(board) != null &&
                        HeatTestRig.temperatureCondition(board).getMinKelvin() == 498,
                "The board recipe must stay 200t / 20 HU/t / 498 K");
        helper.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // 2. Structure
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 400)
    public static void shippedBlueprintFormsAndWrongFireboxFramePipeAreRejectedThenRestored(
            GameTestHelper helper) {
        var rig = ElectronicHeatTestRig.place(helper, new BlockPos(4, 3, 4), GTValues.LV, false);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the shipped electronic processor blueprint; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(PROCESSOR_ID.equals(rig.machine().getDefinition().getId()),
                            "The structure must expose the registered heat_electronic_processor, found " +
                                    rig.machine().getDefinition().getId());
                    helper.assertTrue(rig.heat().getHeatCapacity() ==
                                    HeatHatchMachine.capacityForTier(GTValues.LV),
                            "The pure blueprint must keep the shipped LV heat hatch, found capacity " +
                                    rig.heat().getHeatCapacity());
                    helper.assertTrue(rig.bank().getContainers().size() == 1 &&
                                    rig.bank().getContainers().contains(rig.heat()),
                            "The formed controller must pool exactly its real heat hatch");
                    helper.assertTrue(rig.itemIns().size() == 2 && rig.itemOuts().size() == 1,
                            "The shipped blueprint must expose two input buses and one output bus inside " +
                                    "its exact 6x3x3 bounds, found " + rig.itemIns().size() + "/" +
                                    rig.itemOuts().size());
                    helper.assertTrue(rig.inputSlots() >= 5,
                            "The two pure LV input buses must hold the five LV/MV circuit ingredients, " +
                                    "found " + rig.inputSlots() + " slots; " + rig.describe());

                    BlockPos firebox = rig.findBlock(ElectronicHeatTestRig.firebox());
                    BlockPos frame = rig.findBlock(ElectronicHeatTestRig.steelFrameBlock());
                    BlockPos pipe = rig.findBlock(ElectronicHeatTestRig.pipe());
                    BlockPos casing = rig.findBlock(ElectronicHeatTestRig.casing());
                    helper.assertTrue(firebox != null && frame != null && pipe != null && casing != null,
                            "The blueprint must contain its steel firebox, steel frames, steel pipe and " +
                                    "steel solid casing cells");

                    // A wrong firebox cell must break the pattern.
                    helper.setBlock(firebox, ElectronicHeatTestRig.casing().defaultBlockState());
                    helper.assertFalse(rig.machine().checkPatternWithLock(),
                            "Steel solid casing in the firebox cells must be rejected");
                    helper.setBlock(firebox, ElectronicHeatTestRig.firebox().defaultBlockState());

                    // A wrong frame cell must break the pattern.
                    helper.setBlock(frame, ElectronicHeatTestRig.casing().defaultBlockState());
                    helper.assertFalse(rig.machine().checkPatternWithLock(),
                            "Casing in the steel frame cells must be rejected");
                    helper.setBlock(frame, ElectronicHeatTestRig.steelFrameBlock().defaultBlockState());

                    // A wrong pipe cell must break the pattern.
                    helper.setBlock(pipe, ElectronicHeatTestRig.firebox().defaultBlockState());
                    helper.assertFalse(rig.machine().checkPatternWithLock(),
                            "A firebox in the steel pipe cells must be rejected");
                    helper.setBlock(pipe, ElectronicHeatTestRig.pipe().defaultBlockState());
                    helper.assertTrue(rig.machine().checkPatternWithLock(),
                            "Restoring the production firebox/frame/pipe must make the pattern valid");

                    // The '#' ANY cells accept both air (as shipped) and an arbitrary solid.
                    BlockPos any = rig.findAir();
                    helper.assertTrue(any != null, "The blueprint must keep at least one ANY cell as air");
                    helper.setBlock(any, ElectronicHeatTestRig.casing().defaultBlockState());
                    helper.assertTrue(rig.machine().checkPatternWithLock(),
                            "An ANY cell must accept a solid block");
                    helper.setBlock(any, Blocks.AIR.defaultBlockState());
                    helper.assertTrue(rig.machine().checkPatternWithLock(),
                            "An ANY cell must accept air again");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 3. All eight electronic recipes actually run at their declared temperatures
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1000)
    public static void allEightElectronicRecipesCompleteWithExactItemsHeatAndDuration(GameTestHelper helper) {
        BlockPos[] origins = {
                new BlockPos(2, 3, 2), new BlockPos(10, 3, 2),
                new BlockPos(18, 3, 2), new BlockPos(26, 3, 2),
                new BlockPos(2, 3, 10), new BlockPos(10, 3, 10),
                new BlockPos(18, 3, 10), new BlockPos(26, 3, 10)
        };
        List<ElectronicCase> cases = cases();
        List<ElectronicHeatTestRig.ElectronicsRig> rigs = new ArrayList<>();
        for (BlockPos origin : origins) rigs.add(ElectronicHeatTestRig.placeFixture(helper, origin));
        Map<Integer, GTRecipe> applied = new HashMap<>();

        helper.startSequence()
                .thenWaitUntil(() -> {
                    for (var rig : rigs) {
                        helper.assertTrue(rig.machine().isFormed(),
                                "Waiting for all eight electronic processor fixtures; " + rig.describe());
                    }
                })
                .thenExecute(() -> {
                    for (int i = 0; i < cases.size(); i++) {
                        var rig = rigs.get(i);
                        var testCase = cases.get(i);
                        helper.assertTrue(rig.inputSlots() >= testCase.inputs().size(),
                                "The actual input bus must hold the " + testCase.inputs().size() +
                                        " distinct ingredients of " + testCase.path() + ", found " +
                                        rig.inputSlots() + " slots; " + rig.describe());
                        rig.fixtureHeat(ElectronicHeatTestRig.FIXTURE_CAPACITY, testCase.kelvin());
                        rig.loadAll(testCase.inputs());
                    }
                })
                .thenWaitUntil(() -> {
                    // GTM clears lastRecipe at idle, so snapshot every applied recipe here while
                    // still working and only then assert the completed outputs.
                    for (int i = 0; i < cases.size(); i++) {
                        var last = rigs.get(i).logic().getLastRecipe();
                        if (last != null) applied.put(i, last);
                    }
                    for (int i = 0; i < cases.size(); i++) {
                        var rig = rigs.get(i);
                        var testCase = cases.get(i);
                        helper.assertTrue(
                                rig.outputCount(testCase.output()) == testCase.outputCount() &&
                                        !rig.logic().isWorking(),
                                "Waiting for " + testCase.path() + " to finish with exactly " +
                                        testCase.outputCount() + "x " + testCase.output() + "; " +
                                        rig.describe());
                    }
                })
                .thenExecute(() -> {
                    for (int i = 0; i < cases.size(); i++) {
                        var rig = rigs.get(i);
                        var testCase = cases.get(i);
                        GTRecipe recipe = applied.get(i);
                        helper.assertTrue(recipe != null,
                                "The applied recipe must be captured while the processor works; " +
                                        rig.describe());
                        assertApplied(helper, recipe, testCase.path(), testCase.duration(),
                                testCase.heat(), testCase.kelvin());
                        helper.assertTrue(rig.outputTotalCount() == testCase.outputCount(),
                                testCase.path() + " must leave exactly " + testCase.outputCount() +
                                        " items in the real output bus, found " + rig.outputTotalCount() +
                                        "; " + rig.describe());
                        for (ItemStack input : testCase.inputs()) {
                            helper.assertTrue(rig.inputCount(input.getItem()) == 0,
                                    testCase.path() + " must consume all " + input + "; " + rig.describe());
                        }
                        long consumed = testCase.duration() * testCase.heat();
                        helper.assertTrue(rig.bank().getHeatStored() ==
                                        ElectronicHeatTestRig.FIXTURE_CAPACITY - consumed,
                                testCase.path() + " must consume exactly " + consumed + " HU at the " +
                                        "declared temperature, stored " + rig.bank().getHeatStored() +
                                        "; " + rig.describe());
                    }
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    for (int i = 0; i < cases.size(); i++) {
                        var rig = rigs.get(i);
                        var testCase = cases.get(i);
                        helper.assertTrue(rig.outputTotalCount() == testCase.outputCount(),
                                testCase.path() + " must not produce extra output after idling; " +
                                        rig.describe());
                        for (ItemStack input : testCase.inputs()) {
                            helper.assertTrue(rig.inputCount(input.getItem()) == 0,
                                    testCase.path() + " must not regain inputs after idling; " +
                                            rig.describe());
                        }
                        helper.assertTrue(rig.bank().getHeatStored() ==
                                        ElectronicHeatTestRig.FIXTURE_CAPACITY -
                                                testCase.duration() * testCase.heat(),
                                testCase.path() + " must not consume extra HU after finishing; " +
                                        rig.describe());
                    }
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 4. Guard rails
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 600)
    public static void shortagesLowTemperatureNoHeatAndFullOutputConsumeNothingAndRecover(
            GameTestHelper helper) {
        var shortage = ElectronicHeatTestRig.placeFixture(helper, new BlockPos(2, 3, 2));
        var lowTemperature = ElectronicHeatTestRig.placeFixture(helper, new BlockPos(10, 3, 2));
        var noHeat = ElectronicHeatTestRig.placeFixture(helper, new BlockPos(18, 3, 2));
        var fullOutput = ElectronicHeatTestRig.placeFixture(helper, new BlockPos(26, 3, 2));
        List<ItemStack> inputs = componentInputs();
        Item component = SteamItems.VACUUM_TUBE_COMPONENTS.asStack().getItem();
        long fullHeat = ElectronicHeatTestRig.FIXTURE_CAPACITY;
        long oneBatchHeat = 100L * 15L;

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        shortage.machine().isFormed() && lowTemperature.machine().isFormed() &&
                                noHeat.machine().isFormed() && fullOutput.machine().isFormed(),
                        "All four electronic guard fixtures must form; " + shortage.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(shortage.inputSlots() >= inputs.size(),
                            "The actual input bus capacity must cover the component recipe, found " +
                                    shortage.inputSlots() + " slots");
                    // Shortage: every ingredient except the copper wire.
                    shortage.fixtureHeat(fullHeat, 473);
                    for (int i = 0; i < inputs.size() - 1; i++) shortage.load(inputs.get(i));

                    lowTemperature.fixtureHeat(fullHeat, 472);
                    lowTemperature.loadAll(copy(inputs));

                    noHeat.fixtureHeat(0L, 473);
                    noHeat.loadAll(copy(inputs));

                    fullOutput.fixtureHeat(fullHeat, 473);
                    helper.assertTrue(fullOutput.fillOutputsToCapacity(Items.STONE) > 0,
                            "The full-output fixture must saturate the actual output slots");
                    fullOutput.machine().setVoidingMode(VoidingMode.VOID_ITEMS);
                    helper.assertFalse(fullOutput.machine().canVoidRecipeOutputs(
                                    ItemRecipeCapability.CAP),
                            "The processor must never void its item outputs through VOID_ITEMS");
                    fullOutput.loadAll(copy(inputs));
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    for (int i = 0; i < inputs.size() - 1; i++) {
                        helper.assertTrue(shortage.inputCount(inputs.get(i).getItem()) ==
                                        inputs.get(i).getCount(),
                                "A missing copper wire must not consume ingredient " + i + "; " +
                                        shortage.describe());
                    }
                    helper.assertTrue(shortage.outputTotalCount() == 0 &&
                                    shortage.bank().getHeatStored() == fullHeat,
                            "A shortage must consume no output or heat; " + shortage.describe());

                    for (ItemStack input : inputs) {
                        helper.assertTrue(lowTemperature.inputCount(input.getItem()) == input.getCount(),
                                "472 K must not consume " + input + "; " + lowTemperature.describe());
                    }
                    helper.assertTrue(lowTemperature.outputTotalCount() == 0 &&
                                    lowTemperature.bank().getHeatStored() == fullHeat,
                            "A sub-floor temperature must consume nothing; " +
                                    lowTemperature.describe());

                    for (ItemStack input : inputs) {
                        helper.assertTrue(noHeat.inputCount(input.getItem()) == input.getCount(),
                                "Zero HU must not consume " + input + "; " + noHeat.describe());
                    }
                    helper.assertTrue(noHeat.outputTotalCount() == 0 &&
                                    noHeat.bank().getHeatStored() == 0L,
                            "A zero-HU bank must consume nothing; " + noHeat.describe());

                    for (ItemStack input : inputs) {
                        helper.assertTrue(fullOutput.inputCount(input.getItem()) == input.getCount(),
                                "A full output under VOID_ITEMS must not consume " + input + "; " +
                                        fullOutput.describe());
                    }
                    helper.assertTrue(fullOutput.outputCount(component) == 0 &&
                                    fullOutput.bank().getHeatStored() == fullHeat,
                            "A full output under VOID_ITEMS must not run the recipe; " +
                                    fullOutput.describe());
                })
                .thenExecute(() -> {
                    // Recover every guard: add the missing wire, raise the temperature, add HU,
                    // and free the output while returning to the normal no-void mode.
                    shortage.load(inputs.get(inputs.size() - 1));
                    lowTemperature.fixtureHeat(fullHeat, 473);
                    noHeat.fixtureHeat(fullHeat, 473);
                    fullOutput.clearOutputs();
                    fullOutput.machine().setVoidingMode(VoidingMode.VOID_NONE);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        shortage.outputCount(component) == COMPONENTS_PER_THERMAL_BATCH &&
                                lowTemperature.outputCount(component) == COMPONENTS_PER_THERMAL_BATCH &&
                                noHeat.outputCount(component) == COMPONENTS_PER_THERMAL_BATCH &&
                                fullOutput.outputCount(component) == COMPONENTS_PER_THERMAL_BATCH &&
                                !shortage.logic().isWorking() && !lowTemperature.logic().isWorking() &&
                                !noHeat.logic().isWorking() && !fullOutput.logic().isWorking(),
                        "All four guards must recover after the heat/output space is restored; " +
                                fullOutput.describe()))
                .thenExecute(() -> {
                    for (var rig : List.of(shortage, lowTemperature, noHeat, fullOutput)) {
                        for (ItemStack input : componentInputs()) {
                            helper.assertTrue(rig.inputCount(input.getItem()) == 0,
                                    "The recovered batch must consume " + input + "; " + rig.describe());
                        }
                        helper.assertTrue(rig.outputTotalCount() == COMPONENTS_PER_THERMAL_BATCH,
                                "The recovered batch must leave exactly four components; " +
                                        rig.describe());
                        helper.assertTrue(rig.bank().getHeatStored() == fullHeat - oneBatchHeat,
                                "The recovered batch must consume exactly " + oneBatchHeat +
                                        " HU, stored " + rig.bank().getHeatStored() + "; " +
                                        rig.describe());
                    }
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 5. Natural high pressure source chain
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1200)
    public static void realHighPressureSolidSourcePreheats873BeforeFreshMvConsumerAndRunsThreeBatches(
            GameTestHelper helper) {
        BlockPos sourceOrigin = new BlockPos(3, 2, 6);
        BlockPos consumerOrigin = new BlockPos(6, 2, 6);
        var producer = WoodTestRig.buildSideProducer(helper, sourceOrigin);
        producer.loadCoal(8);
        ElectronicHeatTestRig.ElectronicsRig[] consumer = new ElectronicHeatTestRig.ElectronicsRig[1];
        GTRecipe[] applied = new GTRecipe[1];
        Item component = SteamItems.VACUUM_TUBE_COMPONENTS.asStack().getItem();
        List<ItemStack> threeBatches = new ArrayList<>();
        for (ItemStack input : componentInputs()) threeBatches.add(input.copyWithCount(input.getCount() * 3));

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().isFormed(),
                        "Waiting for the real high pressure solid source; " + producer.describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        producer.heatHatchMachine().getHeatContainer().getTemperature() >= 873,
                        "Waiting for the side source to preheat to 873 K before the consumer exists; " +
                                producer.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(producer.machine().getTemperature() == 873 &&
                                    producer.heatHatchMachine().getHeatContainer().getTemperature() == 873,
                            "The high pressure source must be exactly 873 K before the fresh consumer; " +
                                    producer.describe());
                    // Only now install the consumer; the recipe never gets a fixture write.
                    consumer[0] = ElectronicHeatTestRig.place(helper, consumerOrigin, GTValues.MV, true);
                })
                .thenWaitUntil(() -> helper.assertTrue(consumer[0].machine().isFormed(),
                        "Waiting for the fresh MV electronic processor; " + consumer[0].describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        consumer[0].bank().getTemperature() >= 800 &&
                                consumer[0].bank().getHeatStored() > 0,
                        "The fresh consumer must collect the natural 873 K side supply; " +
                                consumer[0].describe()))
                .thenExecute(() -> consumer[0].loadAll(threeBatches))
                .thenWaitUntil(() -> {
                    var last = consumer[0].logic().getLastRecipe();
                    if (last != null) applied[0] = last;
                    helper.assertTrue(consumer[0].outputCount(component) == 3 * COMPONENTS_PER_THERMAL_BATCH &&
                                    !consumer[0].logic().isWorking(),
                            "Three natural component batches must produce exactly twelve components; " +
                                    consumer[0].describe());
                })
                .thenExecute(() -> {
                    var recipe = applied[0];
                    helper.assertTrue(recipe != null,
                            "The natural component recipe must be captured while working; " +
                                    consumer[0].describe());
                    helper.assertTrue(recipe.parallels == 1 && recipe.duration == 81,
                            "The natural 873 K component batch must be P1/81t, got " +
                                    recipe.parallels + "/" + recipe.duration);
                    helper.assertTrue(HeatTestRig.heatInputOf(recipe) == 15L &&
                                    HeatTestRig.temperatureCondition(recipe) != null &&
                                    HeatTestRig.temperatureCondition(recipe).getMinKelvin() == 473,
                            "The natural batch must keep 15 HU/t at 473 K");
                    for (ItemStack input : componentInputs()) {
                        helper.assertTrue(consumer[0].inputCount(input.getItem()) == 0,
                                "The three natural batches must consume " + input + "; " +
                                        consumer[0].describe());
                    }
                    helper.assertTrue(consumer[0].outputTotalCount() == 3 * COMPONENTS_PER_THERMAL_BATCH,
                            "The three natural batches must leave exactly twelve components; " +
                                    consumer[0].describe());
                    helper.assertTrue(consumer[0].bank().getHeatStored() > 0 &&
                                    consumer[0].bank().getHeatStored() <= consumer[0].bank().getHeatCapacity(),
                            "The consumer bank must stay inside its real hatch capacity; " +
                                    consumer[0].describe());
                    helper.assertTrue(HeatTestRig.count(producer.itemInput().getInventory(), Items.COAL) < 8,
                            "The real source must actually consume coal during the natural batches; " +
                                    producer.describe());
                    helper.assertTrue(producer.machine().getTemperature() >= 800 &&
                                    consumer[0].machine().getTemperature() >= 800,
                            "The real chain must stay hot without any HU/temperature injection; " +
                                    producer.describe() + "; " + consumer[0].describe());
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 6. Survival craft and tooltips
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.EMPTY)
    public static void survivalCraftAndTooltipsMatchTheRealController(GameTestHelper helper) {
        var definition = ThermalMachines.HEAT_ELECTRONIC_PROCESSOR;
        String path = definition.getId().getPath();
        String descriptionKey = "stellar_quantum_steam.machine." + path + ".tooltip";
        String description = net.minecraft.network.chat.Component.translatable(descriptionKey).getString();
        String startup = net.minecraft.network.chat.Component.translatable(STARTUP_KEY).getString();
        helper.assertFalse(description.equals(descriptionKey), "Missing translation " + descriptionKey);
        helper.assertFalse(startup.equals(STARTUP_KEY), "Missing translation " + STARTUP_KEY);
        for (var flag : new net.minecraft.world.item.TooltipFlag[] {
                net.minecraft.world.item.TooltipFlag.NORMAL,
                net.minecraft.world.item.TooltipFlag.ADVANCED }) {
            var lines = definition.asStack().getTooltipLines(null, flag).stream()
                    .map(net.minecraft.network.chat.Component::getString).toList();
            helper.assertTrue(lines.stream().filter(description::equals).count() == 1,
                    "Expected one electronic processor description with " + flag + ", found " +
                            lines.stream().filter(description::equals).count());
            helper.assertTrue(lines.stream().filter(startup::equals).count() == 1,
                    "Expected one shared startup hint with " + flag + ", found " +
                            lines.stream().filter(startup::equals).count());
        }

        ItemStack arm = SteamItems.ULV_ROBOT_ARM.asStack();
        ItemStack conveyor = SteamItems.ULV_CONVEYOR_MODULE.asStack();
        var ulvCircuits = net.minecraft.world.item.crafting.Ingredient.of(
                CustomTags.ULV_CIRCUITS).getItems();
        helper.assertTrue(ulvCircuits.length > 0, "The ULV circuit tag must resolve");
        ItemStack circuit = ulvCircuits[0].copy();
        ItemStack casing = new ItemStack(GTBlocks.CASING_STEEL_SOLID.get());
        var grid = SteamCraftingTest.grid();
        SteamCraftingTest.fill(grid,
                arm, conveyor, arm,
                circuit, casing, circuit,
                arm, conveyor, arm);
        var found = helper.getLevel().getRecipeManager().getRecipeFor(
                RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(), "Missing the real survival craft for heat_electronic_processor");
        var recipe = found.orElseThrow();
        helper.assertTrue(recipe.getId().equals(
                        ResourceLocation.fromNamespaceAndPath(dev.stellarquantum.steam.GTSteamModern.MOD_ID,
                                "shaped/heat_electronic_processor")),
                "Expected shaped/heat_electronic_processor, found " + recipe.getId());
        ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(definition.asStack().getItem()) && result.getCount() == 1,
                "The survival craft must output one heat electronic processor, found " + result);
        var remaining = recipe.getRemainingItems(grid);
        for (int slot = 0; slot < remaining.size(); slot++) {
            helper.assertTrue(remaining.get(slot).isEmpty(),
                    "The survival craft must consume slot " + slot + ", leftover " + remaining.get(slot));
        }
        helper.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // 7. Closed LV circuit chain
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1800)
    public static void realLvCircuitChainRunsEveryStepAndAccountsForEveryOutput(GameTestHelper helper) {
        var chem = PrimitiveThermalRig.buildChem(helper, new BlockPos(7, 2, 6), true);
        var rigA = ElectronicHeatTestRig.placeFixture(helper, new BlockPos(12, 3, 2));
        var rigB = ElectronicHeatTestRig.placeFixture(helper, new BlockPos(20, 3, 2));
        long chemInitial = 20000L;
        long heatInitial = ElectronicHeatTestRig.FIXTURE_CAPACITY;
        int componentsProduced = 2 * COMPONENTS_PER_THERMAL_BATCH;
        Map<String, GTRecipe> applied = new HashMap<>();
        ItemStack[] coated = new ItemStack[1];
        ItemStack[] board = new ItemStack[1];
        ItemStack[] components = new ItemStack[1];
        ItemStack[] tubes = new ItemStack[1];
        ItemStack[] spareTubes = new ItemStack[1];
        ItemStack[] resistors = new ItemStack[1];
        ItemStack[] circuit = new ItemStack[1];
        long[] assemblerEu = new long[1];

        // The finished tube now comes from a real LV assembler batch, not a heat conversion.
        helper.assertTrue(helper.getBlockState(ASSEMBLER_POS).isAir(),
                "The LV assembler slot must be empty in the workshop template");
        helper.setBlock(ASSEMBLER_POS, GTMachines.ASSEMBLER[GTValues.LV].getBlock());
        MetaMachine placedAssembler = MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(ASSEMBLER_POS));
        helper.assertTrue(placedAssembler instanceof SimpleTieredMachine,
                "Expected a real LV assembler, found " + placedAssembler);
        var assembler = (SimpleTieredMachine) placedAssembler;
        long assemblerInitial = Math.min(ASSEMBLER_EU_BANK,
                assembler.energyContainer.getEnergyCapacity());
        assemblerEu[0] = assembler.energyContainer.addEnergy(assemblerInitial);
        helper.assertTrue(assemblerEu[0] == assemblerInitial,
                "The LV assembler must accept the finite EU charge " + assemblerInitial);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        chem.machine().isFormed() && rigA.machine().isFormed() && rigB.machine().isFormed(),
                        "Waiting for the chemical reactor and two electronic processor rigs; " +
                                chem.describe() + "; " + rigA.describe()))
                .thenExecute(() -> {
                    chem.fixtureHeat(chemInitial, ElectronicHeatTestRig.CHAIN_TEMPERATURE);
                    rigA.fixtureHeat(heatInitial, ElectronicHeatTestRig.CHAIN_TEMPERATURE);
                    rigB.fixtureHeat(heatInitial, ElectronicHeatTestRig.CHAIN_TEMPERATURE);
                    coated[0] = craftCoatedBoard(helper);
                    chem.loadItem(material(foil, GTMaterials.Copper, 4));
                    chem.loadItem(coated[0].copy());
                    helper.assertTrue(chem.fillFluid(new FluidStack(
                                    GTMaterials.Glue.getFluid(1).getFluid(), 100)) == 100,
                            "The chemical reactor must take the 100 mB glue charge; " + chem.describe());
                })
                .thenWaitUntil(() -> {
                    var last = chem.logic().getLastRecipe();
                    if (last != null) applied.put("board", last);
                    helper.assertTrue(chem.itemCount(GTItems.BASIC_CIRCUIT_BOARD.get()) == 1 &&
                                    !chem.logic().isWorking(),
                            "Waiting for the coated board to become one basic circuit board; " +
                                    chem.describe());
                })
                .thenExecute(() -> {
                    assertApplied(helper, applied.get("board"), "basic_circuit_board", 180, 20L, 498);
                    helper.assertTrue(chem.machine().getHeatStored() == chemInitial - 3600L,
                            "The board step must consume exactly 3600 HU, stored " +
                                    chem.machine().getHeatStored() + "; " + chem.describe());
                    helper.assertTrue(chem.inputItemCount(GTItems.COATED_BOARD.get()) == 0 &&
                                    chem.inputItemCount(material(foil, GTMaterials.Copper, 1).getItem()) == 0,
                            "The board step must consume the coated board and all four copper foil; " +
                                    chem.describe());
                    helper.assertTrue(chem.fluidAmount(new FluidStack(
                                    GTMaterials.Glue.getFluid(1).getFluid(), 1)) == 0,
                            "The board step must consume the 100 mB glue; " + chem.describe());
                    board[0] = HeatTestRig.takeOutput(chem.itemOut().getInventory(),
                            GTItems.BASIC_CIRCUIT_BOARD.get(), 1);
                    helper.assertTrue(board[0].getCount() == 1 &&
                                    HeatTestRig.totalCount(chem.itemOut().getInventory()) == 0,
                            "Exactly one basic circuit board must be transferred out; " + chem.describe());
                })
                .thenExecute(() -> {
                    rigA.load(material(wireGtSingle, GTMaterials.Copper, 4));
                    rigA.load(material(bolt, GTMaterials.Steel, 4));
                    rigA.load(material(foil, GTMaterials.RedAlloy, 2));
                    rigA.load(new ItemStack(GTItems.GLASS_TUBE.get(), 2));
                })
                .thenWaitUntil(() -> {
                    var last = rigA.logic().getLastRecipe();
                    if (last != null) applied.put("components", last);
                    helper.assertTrue(rigA.outputCount(
                                    SteamItems.VACUUM_TUBE_COMPONENTS.asStack().getItem()) == componentsProduced &&
                                    !rigA.logic().isWorking(),
                            "Waiting for both batches of four vacuum tube components; " + rigA.describe());
                })
                .thenExecute(() -> {
                    assertApplied(helper, applied.get("components"),
                            "vacuum_tube_components", 81, 15L, 473);
                    helper.assertTrue(rigA.bank().getHeatStored() == heatInitial - 2430L,
                            "Two component batches must consume exactly 2430 HU, stored " +
                                    rigA.bank().getHeatStored() + "; " + rigA.describe());
                    components[0] = rigA.extractOutput(
                            SteamItems.VACUUM_TUBE_COMPONENTS.asStack().getItem(), componentsProduced);
                    helper.assertTrue(components[0].getCount() == componentsProduced && rigA.outputTotalCount() == 0,
                            "All eight components must be transferred out; " + rigA.describe());
                })
                .thenExecute(() -> {
                    helper.assertTrue(assembler.importItems.insertItem(0,
                                    components[0].copyWithCount(1), false).isEmpty(),
                            "The LV assembler must take one vacuum tube component");
                    helper.assertTrue(assembler.importItems.insertItem(1,
                                    material(ring, GTMaterials.Steel, 2), false).isEmpty(),
                            "The LV assembler must take two steel rings");
                    helper.assertTrue(assembler.importItems.insertItem(2,
                                    material(wireFine, GTMaterials.Copper, 4), false).isEmpty(),
                            "The LV assembler must take four copper fine wires");
                    helper.assertTrue(assembler.importFluids.fill(
                                    GTMaterials.Glue.getFluid(100), FluidAction.EXECUTE) == 100,
                            "The LV assembler must take the 100 mB glue charge");
                })
                .thenWaitUntil(() -> {
                    long room = assembler.energyContainer.getEnergyCapacity()
                            - assembler.energyContainer.getEnergyStored();
                    if (room > 0) {
                        long supply = Math.min(room, ASSEMBLER_EU_BANK - assemblerEu[0]);
                        helper.assertTrue(supply > 0, "The finite LV EU bank is exhausted");
                        assemblerEu[0] += assembler.energyContainer.addEnergy(supply);
                    }
                    var last = assembler.getRecipeLogic().getLastRecipe();
                    if (last != null) applied.put("tubes", last);
                    helper.assertTrue(itemCount(assembler.exportItems,
                                    GTItems.VACUUM_TUBE.get()) == 4
                                    && !assembler.getRecipeLogic().isWorking(),
                            "Waiting for four LV-batch vacuum tubes; energy="
                                    + assembler.energyContainer.getEnergyStored());
                })
                .thenExecute(() -> {
                    GTRecipe recipe = applied.get("tubes");
                    helper.assertTrue(recipe != null
                                    && ElectronicHeatTestRig.id(ASSEMBLER_TUBE_RECIPE).equals(recipe.id),
                            "The tube batch must run " + ASSEMBLER_TUBE_RECIPE);
                    helper.assertTrue(recipe.parallels == 1 && recipe.duration == 120
                                    && recipe.getInputEUt().getTotalEU() == 30,
                            "The LV tube batch must be P1/120t at 30 EU/t, got "
                                    + recipe.parallels + "/" + recipe.duration + " at "
                                    + recipe.getInputEUt().getTotalEU());
                    tubes[0] = takeItems(assembler.exportItems,
                            GTItems.VACUUM_TUBE.get(), 4);
                    helper.assertTrue(tubes[0].getCount() == 4
                                    && itemCount(assembler.exportItems,
                                    GTItems.VACUUM_TUBE.get()) == 0,
                            "Exactly four vacuum tubes must be transferred out");
                    long used = assemblerEu[0] - assembler.energyContainer.getEnergyStored();
                    helper.assertTrue(used == 3600L,
                            "The LV tube batch must consume exactly 3600 EU, found " + used);
                    spareTubes[0] = tubes[0].copyWithCount(2);
                    components[0].shrink(1);
                    helper.assertTrue(components[0].getCount() == componentsProduced - 1,
                            "The LV tube batch must leave seven spare vacuum tube components");
                })
                .thenExecute(() -> {
                    rigB.load(new ItemStack(Items.PAPER, 2));
                    rigB.load(GTItems.STICKY_RESIN.asStack(2));
                    rigB.load(material(dust, GTMaterials.Coal, 1));
                    rigB.load(material(wireFine, GTMaterials.Copper, 2));
                })
                .thenWaitUntil(() -> {
                    var last = rigB.logic().getLastRecipe();
                    if (last != null) applied.put("resistor", last);
                    helper.assertTrue(rigB.outputCount(GTItems.RESISTOR.get()) == 2 &&
                                    !rigB.logic().isWorking(),
                            "Waiting for two coal resistors; " + rigB.describe());
                })
                .thenExecute(() -> {
                    assertApplied(helper, applied.get("resistor"), "resistor_coal", 194, 15L, 473);
                    helper.assertTrue(rigB.bank().getHeatStored() == heatInitial - 2910L,
                            "The coal resistor batch must consume exactly 2910 HU, stored " +
                                    rigB.bank().getHeatStored() + "; " + rigB.describe());
                    resistors[0] = rigB.extractOutput(GTItems.RESISTOR.get(), 2);
                    helper.assertTrue(resistors[0].getCount() == 2 && rigB.outputTotalCount() == 0,
                            "Exactly two resistors must be transferred out; " + rigB.describe());
                })
                .thenExecute(() -> {
                    rigB.load(board[0].copy());
                    rigB.load(material(plate, GTMaterials.Steel, 1));
                    rigB.load(tubes[0].copyWithCount(2));
                    rigB.load(resistors[0].copy());
                    rigB.load(material(cableGtSingle, GTMaterials.RedAlloy, 3));
                })
                .thenWaitUntil(() -> {
                    var last = rigB.logic().getLastRecipe();
                    if (last != null) applied.put("lv", last);
                    helper.assertTrue(rigB.outputCount(GTItems.ELECTRONIC_CIRCUIT_LV.get()) == 1 &&
                                    !rigB.logic().isWorking(),
                            "Waiting for the real LV circuit; " + rigB.describe());
                })
                .thenExecute(() -> {
                    assertApplied(helper, applied.get("lv"), "electronic_circuit_lv", 180, 30L, 573);
                    helper.assertTrue(rigB.bank().getHeatStored() == heatInitial - 2910L - 5400L,
                            "The LV circuit step must consume exactly 5400 HU, stored " +
                                    rigB.bank().getHeatStored() + "; " + rigB.describe());
                    circuit[0] = rigB.extractOutput(GTItems.ELECTRONIC_CIRCUIT_LV.get(), 1);
                    helper.assertTrue(circuit[0].getCount() == 1 && rigB.outputTotalCount() == 0,
                            "Exactly one LV circuit must be transferred out; " + rigB.describe());
                })
                .thenExecute(() -> {
                    long consumedChem = chemInitial - chem.machine().getHeatStored();
                    long consumedA = heatInitial - rigA.bank().getHeatStored();
                    long consumedB = heatInitial - rigB.bank().getHeatStored();
                    helper.assertTrue(consumedChem == 3600L && consumedA == 2430L &&
                                    consumedB == 8310L,
                            "The chain stages must consume 3600/2430/8310 HU, found " +
                                    consumedChem + "/" + consumedA + "/" + consumedB);
                    helper.assertTrue(consumedChem + consumedA + consumedB == 14340L,
                            "The closed heat chain must consume exactly 14340 HU, found " +
                                    (consumedChem + consumedA + consumedB));
                    long assemblerUsed = assemblerEu[0]
                            - assembler.energyContainer.getEnergyStored();
                    helper.assertTrue(assemblerUsed == 3600L,
                            "The LV assembler must consume exactly 3600 EU, found " + assemblerUsed);
                    helper.assertTrue(board[0].getCount() == 1 && tubes[0].getCount() == 4 &&
                                    resistors[0].getCount() == 2 && circuit[0].getCount() == 1,
                            "The freshly constructed outputs must be transferred exactly once");
                    helper.assertTrue(components[0].getCount() == componentsProduced - 1
                                    && spareTubes[0].getCount() == 2,
                            "The chain must bank seven spare components and two spare tubes, found "
                                    + components[0].getCount() + " components and "
                                    + spareTubes[0].getCount() + " tubes");
                    helper.assertTrue(totalCount(assembler.importItems) == 0
                                    && assembler.importFluids.getFluidInTank(0).isEmpty()
                                    && itemCount(assembler.exportItems,
                                    GTItems.VACUUM_TUBE.get()) == 0,
                            "The LV assembler must consume its inputs and emit exactly one batch");
                    for (ItemStack input : componentInputs()) {
                        helper.assertTrue(rigA.inputCount(input.getItem()) == 0,
                                "The processor A inputs must be fully consumed; " + rigA.describe());
                    }
                    for (ItemStack input : List.of(board[0], tubes[0], resistors[0],
                            material(plate, GTMaterials.Steel, 1),
                            material(cableGtSingle, GTMaterials.RedAlloy, 3))) {
                        helper.assertTrue(rigB.inputCount(input.getItem()) == 0,
                                "The LV circuit inputs must be fully consumed; " + rigB.describe());
                    }
                    helper.assertTrue(rigA.inputTotalCount() == 0 && rigB.inputTotalCount() == 0,
                            "No chain ingredient may be left in a processor input bus; " +
                                    rigA.describe() + "; " + rigB.describe());
                    helper.assertTrue(rigA.outputTotalCount() == 0 && rigB.outputTotalCount() == 0 &&
                                    HeatTestRig.totalCount(chem.itemOut().getInventory()) == 0,
                            "No transferred output may remain duplicated in a machine inventory");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 8. Additive registrations
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.EMPTY)
    public static void permanentCircuitRoutesReplaceNativeTubesAndThermalElectronicsStayAdditive(
            GameTestHelper helper) {
        var electronics = CoalTestRig.recipesOf(helper,
                ElectronicHeatRecipes.ELECTRONIC_PROCESSOR_RECIPES);
        helper.assertTrue(electronics.size() == 6,
                "The electronic processor map must hold exactly the six permanent source recipes, found " +
                        electronics.size() + ": " +
                        electronics.stream().map(recipe -> recipe.getId().toString()).toList());
        for (ElectronicCase testCase : cases()) {
            var loaded = helper.getLevel().getRecipeManager().byKey(
                    ElectronicHeatTestRig.id(testCase.path())).orElse(null);
            helper.assertTrue(loaded instanceof GTRecipe recipe &&
                            recipe.getType() == ElectronicHeatRecipes.ELECTRONIC_PROCESSOR_RECIPES,
                    "Missing additive electronic recipe " +
                            ElectronicHeatTestRig.id(testCase.path()));
        }
        GTRecipe board = CoalTestRig.recipe(helper, "heat_chemical/circuit/basic_circuit_board");
        helper.assertTrue(board.getType() == NativeHeatRecipes.HEAT_CHEMICAL_RECIPES,
                "The board recipe must be an additive heat_chemical entry");

        for (String oldId : List.of(
                "heat_chemical/sticky_resin_to_pulp",
                "heat_chemical/pulp_to_whey",
                "heat_chemical/sticky_resin_acid_to_whey",
                "heat_chemical/latex_to_dust_sulfuric",
                "heat_chemical/latex_to_dust_acetic",
                "heat_chemical/resin_to_dust_sulfuric",
                "heat_chemical/resin_to_dust_acetic")) {
            helper.assertTrue(helper.getLevel().getRecipeManager().byKey(
                            ElectronicHeatTestRig.id(oldId)).isPresent(),
                    "The additive board recipe must not remove " + oldId);
        }

        // The unchanged non-thermal baseline (NonthermalChainRecipesTest) stays present.
        for (String baseline : List.of(
                "pyrolyse_oven/lignite_to_coke_creosote",
                "pyrolyse_oven/lignite_to_coal_gas",
                "fermenter/stillage_to_fermented_biomass")) {
            helper.assertTrue(helper.getLevel().getRecipeManager().byKey(
                            ElectronicHeatTestRig.id(baseline)).isPresent(),
                    "The additive electronics must not remove the non-thermal baseline " + baseline);
        }
        helper.assertTrue(helper.getLevel().getRecipeManager().byKey(
                        ResourceLocation.fromNamespaceAndPath("gtceu",
                                "pyrolyse_oven/coal_to_coke_creosote")).isPresent(),
                "The additive electronics must not remove GTM's stock coal pyrolyse recipe");

        // The permanent replacement removes the two native red-alloy tube finals and the two heat
        // finished-tube conversions, while the addon component routes take their place.
        for (String path : List.of("vacuum_tube_red_alloy", "vacuum_tube_red_alloy_annealed")) {
            helper.assertTrue(helper.getLevel().getRecipeManager().byKey(
                            ResourceLocation.fromNamespaceAndPath("gtceu", "assembler/" + path)).isEmpty(),
                    "The permanent replacement must remove the native red-alloy route " + path);
        }
        for (String path : List.of("heat_electronic_processor/vacuum_tube_copper",
                "heat_electronic_processor/vacuum_tube_annealed_copper")) {
            helper.assertTrue(helper.getLevel().getRecipeManager().byKey(
                            ElectronicHeatTestRig.id(path)).isEmpty(),
                    "The pressure epoch must leave the heat finished-tube route absent: " + path);
        }
        assertComponentRoute(helper, "vacuum_tube_components_copper", 2);
        assertComponentRoute(helper, "vacuum_tube_components_annealed_copper", 4);
        helper.succeed();
    }

    private static void assertComponentRoute(GameTestHelper helper, String path, int outputCount) {
        var id = ElectronicHeatTestRig.id("assembler/" + path);
        var loaded = helper.getLevel().getRecipeManager().byKey(id).orElse(null);
        helper.assertTrue(loaded instanceof GTRecipe recipe &&
                        recipe.getType() == GTRecipeTypes.ASSEMBLER_RECIPES,
                "Missing permanent component route " + id);
        helper.assertTrue(CoalTestRig.outputItem((GTRecipe) loaded,
                        SteamItems.VACUUM_TUBE_COMPONENTS.get()) == outputCount,
                id + " must output " + outputCount + " vacuum tube components");
    }

    // ---------------------------------------------------------------------------------------------
    // Cases and helpers
    // ---------------------------------------------------------------------------------------------

    private record ElectronicCase(String path, int kelvin, int duration, long heat,
                                  List<ItemStack> inputs, Item output, int outputCount) {}

    private static List<ElectronicCase> cases() {
        List<ElectronicCase> cases = new ArrayList<>();
        cases.add(new ElectronicCase("heat_electronic_processor/vacuum_tube_components", 473, 100, 15L,
                List.of(new ItemStack(GTItems.GLASS_TUBE.get(), 1),
                        material(bolt, GTMaterials.Steel, 2),
                        material(foil, GTMaterials.RedAlloy, 1),
                        material(wireGtSingle, GTMaterials.Copper, 2)),
                SteamItems.VACUUM_TUBE_COMPONENTS.asStack().getItem(), 4));
        cases.add(new ElectronicCase("heat_electronic_processor/electronic_circuit_lv", 573, 200, 30L,
                List.of(new ItemStack(GTItems.BASIC_CIRCUIT_BOARD.get(), 1),
                        material(plate, GTMaterials.Steel, 1),
                        new ItemStack(GTItems.VACUUM_TUBE.get(), 2),
                        new ItemStack(GTItems.RESISTOR.get(), 2),
                        material(cableGtSingle, GTMaterials.RedAlloy, 3)),
                GTItems.ELECTRONIC_CIRCUIT_LV.get(), 1));
        cases.add(new ElectronicCase("heat_electronic_processor/electronic_circuit_mv", 773, 300, 120L,
                List.of(new ItemStack(GTItems.GOOD_CIRCUIT_BOARD.get(), 1),
                        material(plate, GTMaterials.Steel, 1),
                        new ItemStack(GTItems.ELECTRONIC_CIRCUIT_LV.get(), 3),
                        new ItemStack(GTItems.DIODE.get(), 2),
                        material(wireGtSingle, GTMaterials.Copper, 2)),
                GTItems.ELECTRONIC_CIRCUIT_MV.get(), 1));
        cases.add(resistorCase("resistor_coal", GTMaterials.Coal));
        cases.add(resistorCase("resistor_charcoal", GTMaterials.Charcoal));
        cases.add(resistorCase("resistor_carbon", GTMaterials.Carbon));
        return List.copyOf(cases);
    }

    private static ElectronicCase resistorCase(String path, Material dustMaterial) {
        return new ElectronicCase("heat_electronic_processor/" + path, 473, 240, 15L,
                List.of(new ItemStack(Items.PAPER, 2),
                        GTItems.STICKY_RESIN.asStack(2),
                        material(dust, dustMaterial, 1),
                        material(wireFine, GTMaterials.Copper, 2)),
                GTItems.RESISTOR.get(), 2);
    }

    private static List<CoalTestRig.RecipeLaw> laws() {
        return List.of(
                new CoalTestRig.RecipeLaw("heat_electronic_processor/vacuum_tube_components", 100, 15L, 473,
                        List.of(spec(GTItems.GLASS_TUBE.asStack(), 1),
                                spec(material(bolt, GTMaterials.Steel, 2), 2),
                                spec(material(foil, GTMaterials.RedAlloy, 1), 1),
                                spec(material(wireGtSingle, GTMaterials.Copper, 2), 2)),
                        List.of(spec(SteamItems.VACUUM_TUBE_COMPONENTS.asStack(), 4)),
                        List.of(), List.of()),
                new CoalTestRig.RecipeLaw("heat_electronic_processor/electronic_circuit_lv", 200, 30L, 573,
                        List.of(spec(new ItemStack(GTItems.BASIC_CIRCUIT_BOARD.get()), 1),
                                spec(material(plate, GTMaterials.Steel, 1), 1),
                                spec(new ItemStack(GTItems.VACUUM_TUBE.get(), 2), 2),
                                spec(new ItemStack(GTItems.RESISTOR.get(), 2), 2),
                                spec(material(cableGtSingle, GTMaterials.RedAlloy, 3), 3)),
                        List.of(spec(GTItems.ELECTRONIC_CIRCUIT_LV.asStack(), 1)),
                        List.of(), List.of()),
                new CoalTestRig.RecipeLaw("heat_electronic_processor/electronic_circuit_mv", 300, 120L, 773,
                        List.of(spec(new ItemStack(GTItems.GOOD_CIRCUIT_BOARD.get()), 1),
                                spec(material(plate, GTMaterials.Steel, 1), 1),
                                spec(new ItemStack(GTItems.ELECTRONIC_CIRCUIT_LV.get(), 3), 3),
                                spec(new ItemStack(GTItems.DIODE.get(), 2), 2),
                                spec(material(wireGtSingle, GTMaterials.Copper, 2), 2)),
                        List.of(spec(GTItems.ELECTRONIC_CIRCUIT_MV.asStack(), 1)),
                        List.of(), List.of()),
                resistorLaw("resistor_coal", GTMaterials.Coal),
                resistorLaw("resistor_charcoal", GTMaterials.Charcoal),
                resistorLaw("resistor_carbon", GTMaterials.Carbon),
                new CoalTestRig.RecipeLaw("heat_chemical/circuit/basic_circuit_board", 200, 20L, 498,
                        List.of(spec(material(foil, GTMaterials.Copper, 4), 4),
                                spec(GTItems.COATED_BOARD.asStack(), 1)),
                        List.of(spec(GTItems.BASIC_CIRCUIT_BOARD.asStack(), 1)),
                        List.of(new CoalTestRig.FluidSpec(GTMaterials.Glue.getFluid(1).getFluid(), 100)),
                        List.of()));
    }

    private static CoalTestRig.RecipeLaw resistorLaw(String path, Material dustMaterial) {
        return new CoalTestRig.RecipeLaw("heat_electronic_processor/" + path, 240, 15L, 473,
                List.of(spec(new ItemStack(Items.PAPER, 2), 2),
                        spec(GTItems.STICKY_RESIN.asStack(2), 2),
                        spec(material(dust, dustMaterial, 1), 1),
                        spec(material(wireFine, GTMaterials.Copper, 2), 2)),
                List.of(spec(GTItems.RESISTOR.asStack(2), 2)),
                List.of(), List.of());
    }

    private static CoalTestRig.ItemSpec spec(ItemStack stack, int amount) {
        return new CoalTestRig.ItemSpec(stack.getItem(), amount);
    }

    private static ItemStack material(TagPrefix prefix, Material material, int count) {
        return ChemicalHelper.get(prefix, material, count);
    }

    private static int itemCount(NotifiableItemStackHandler handler, Item item) {
        int total = 0;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    private static int totalCount(NotifiableItemStackHandler handler) {
        int total = 0;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            total += handler.getStackInSlot(slot).getCount();
        }
        return total;
    }

    private static ItemStack takeItems(NotifiableItemStackHandler handler, Item item, int amount) {
        ItemStack result = ItemStack.EMPTY;
        int taken = 0;
        for (int slot = 0; slot < handler.getSlots() && taken < amount; slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (!stack.is(item)) continue;
            int take = Math.min(amount - taken, stack.getCount());
            ItemStack extracted = handler.extractItem(slot, take, false);
            if (extracted.isEmpty()) continue;
            taken += extracted.getCount();
            result = result.isEmpty() ? extracted.copy()
                    : result.copyWithCount(result.getCount() + extracted.getCount());
        }
        return result;
    }

    private static List<ItemStack> componentInputs() {
        return List.of(new ItemStack(GTItems.GLASS_TUBE.get(), 1),
                material(bolt, GTMaterials.Steel, 2),
                material(foil, GTMaterials.RedAlloy, 1),
                material(wireGtSingle, GTMaterials.Copper, 2));
    }

    private static List<ItemStack> copy(List<ItemStack> stacks) {
        List<ItemStack> copy = new ArrayList<>(stacks.size());
        for (ItemStack stack : stacks) copy.add(stack.copy());
        return copy;
    }

    private static void assertApplied(GameTestHelper helper, GTRecipe recipe, String label,
                                      int duration, long heat, int kelvin) {
        helper.assertTrue(recipe != null,
                "The applied " + label + " recipe must be captured while the machine works");
        helper.assertTrue(recipe.parallels == 1,
                "The " + label + " batch must run exactly one parallel, got " + recipe.parallels);
        helper.assertTrue(recipe.duration == duration,
                "The " + label + " batch must run " + duration + " ticks, got " + recipe.duration);
        helper.assertTrue(HeatTestRig.heatInputOf(recipe) == heat,
                "The " + label + " batch must consume " + heat + " HU/t, got " +
                        HeatTestRig.heatInputOf(recipe));
        var condition = HeatTestRig.temperatureCondition(recipe);
        helper.assertTrue(condition != null && condition.getMinKelvin() == kelvin,
                "The " + label + " batch must require " + kelvin + " K, condition " + condition);
        helper.assertTrue(recipe.getInputEUt().isEmpty() && recipe.getOutputEUt().isEmpty(),
                "The " + label + " batch must carry no EU");
    }

    private static ItemStack craftCoatedBoard(GameTestHelper helper) {
        var grid = SteamCraftingTest.grid();
        ItemStack sealedWood = ChemicalHelper.get(TagPrefix.plate, SteamBasicMaterials.SEALED_WOOD);
        SteamCraftingTest.fill(grid, sealedWood, GTItems.STICKY_RESIN.asStack(),
                GTItems.STICKY_RESIN.asStack());
        var found = helper.getLevel().getRecipeManager().getRecipeFor(
                RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(), "Missing the real sealed-wood coated board craft");
        var recipe = found.orElseThrow();
        helper.assertTrue(recipe.getId().getNamespace().equals(
                        dev.stellarquantum.steam.GTSteamModern.MOD_ID) &&
                        recipe.getId().getPath().endsWith("coated_board_from_sealed_wood_single"),
                "Expected the single-output coated board recipe, found " + recipe.getId());
        ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(GTItems.COATED_BOARD.get()) && result.getCount() == 1,
                "The single coated board craft must output exactly one coated board, found " + result);
        var remaining = recipe.getRemainingItems(grid);
        for (int slot = 0; slot < remaining.size(); slot++) {
            helper.assertTrue(remaining.get(slot).isEmpty(),
                    "The coated board craft must consume slot " + slot + ", leftover " +
                            remaining.get(slot));
        }
        return result;
    }
}
