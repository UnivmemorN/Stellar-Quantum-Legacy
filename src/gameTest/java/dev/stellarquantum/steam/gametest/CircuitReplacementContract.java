package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamItems;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;

import java.util.Arrays;
import java.util.List;

/**
 * Runtime recipe contract of the default and trial circuit epochs: the trial replaces exactly the
 * eleven workbench and two red-alloy assembler routes, adds the two component assembler recipes and
 * the five ordinary bootstrap crafts, while the hand/plain tubes and adjacent routes stay loaded.
 */
final class CircuitReplacementContract {

    private static final String PROPERTY = "stellar_quantum_steam.circuitReplacement";

    private static final List<ResourceLocation> REPLACED_WORKBENCH = ids("gtceu",
            "shaped/coated_board", "shapeless/coated_board_1x", "shaped/basic_circuit_board",
            "shaped/electronic_circuit_lv", "shaped/electronic_circuit_mv", "shaped/resistor_wire",
            "shaped/resistor_wire_fine", "shaped/resistor_wire_charcoal", "shaped/resistor_wire_fine_charcoal",
            "shaped/resistor_wire_carbon", "shaped/resistor_wire_fine_carbon");
    private static final List<ResourceLocation> REPLACED_ASSEMBLERS = ids("gtceu",
            "assembler/vacuum_tube_red_alloy", "assembler/vacuum_tube_red_alloy_annealed");
    private static final List<ResourceLocation> COMPONENTS = ids(GTSteamModern.MOD_ID,
            "assembler/vacuum_tube_components_copper", "assembler/vacuum_tube_components_annealed_copper");
    private static final List<ResourceLocation> ADJACENT_ASSEMBLERS = ids("gtceu",
            "assembler/basic_circuit_board", "assembler/phenolic_board", "assembler/resistor_coal",
            "assembler/resistor_charcoal", "assembler/resistor_carbon", "assembler/resistor_coal_annealed",
            "assembler/resistor_charcoal_annealed", "assembler/resistor_carbon_annealed");
    private static final List<ResourceLocation> ADJACENT_CIRCUIT_ASSEMBLERS = ids("gtceu",
            "circuit_assembler/electronic_circuit_lv", "circuit_assembler/electronic_circuit_mv");
    private static final List<ResourceLocation> SEALED_BOARDS = ids(GTSteamModern.MOD_ID,
            "shaped/coated_board_from_sealed_wood", "shapeless/coated_board_from_sealed_wood_single");
    private static final List<ResourceLocation> BOOTSTRAP = ids(GTSteamModern.MOD_ID,
            "shaped/trial_ulv_item_import_bus", "shaped/trial_ulv_item_export_bus",
            "shaped/trial_ulv_fluid_import_hatch", "shaped/trial_ulv_fluid_export_hatch",
            "shaped/trial_lv_item_import_bus");

    private CircuitReplacementContract() {}
    static void assertDefault(GameTestHelper helper) {
        assertMode(helper, false);
        REPLACED_WORKBENCH.forEach(id -> assertCrafting(helper, id));
        REPLACED_ASSEMBLERS.forEach(id -> assertGt(helper, id, GTRecipeTypes.ASSEMBLER_RECIPES));
        COMPONENTS.forEach(id -> assertAbsent(helper, id));
        BOOTSTRAP.forEach(id -> assertAbsent(helper, id));
        assertPreserved(helper);
        assertNativeRedAlloy(helper);
        CircuitTrialHatchAccessTest.assertHatches(helper, false);
    }

    static void assertTrial(GameTestHelper helper) {
        assertMode(helper, true);
        REPLACED_WORKBENCH.forEach(id -> assertAbsent(helper, id));
        REPLACED_ASSEMBLERS.forEach(id -> assertAbsent(helper, id));
        assertComponents(helper);
        BOOTSTRAP.forEach(id -> assertCrafting(helper, id));
        assertPreserved(helper);
        CircuitTrialHatchAccessTest.assertHatches(helper, true);
    }
    private static void assertMode(GameTestHelper helper, boolean trial) {
        boolean actual = Boolean.getBoolean(PROPERTY);
        helper.assertTrue(actual == trial, "The " + (trial ? "trial" : "default")
                + " run must set " + PROPERTY + "=" + trial + ", found " + actual);
    }
    private static void assertCrafting(GameTestHelper helper, ResourceLocation id) {
        Recipe<?> found = loaded(helper, id);
        helper.assertTrue(found != null && found.getType() == RecipeType.CRAFTING, "Missing workbench recipe " + id);
    }
    private static void assertGt(GameTestHelper helper, ResourceLocation id, GTRecipeType type) {
        Recipe<?> found = loaded(helper, id);
        helper.assertTrue(found instanceof GTRecipe gt && gt.getType() == type,
                "Missing " + type.registryName + " recipe " + id);
    }
    private static void assertAbsent(GameTestHelper helper, ResourceLocation id) {
        helper.assertTrue(loaded(helper, id) == null, "Unexpected loaded recipe " + id);
    }

    /** Both grades: 200 t at 30 EU/t for a glass tube, two steel bolts, two wires and 144 mB red alloy. */
    private static void assertComponents(GameTestHelper helper) {
        assertComponent(helper, "vacuum_tube_components_copper", GTMaterials.Copper, 2);
        assertComponent(helper, "vacuum_tube_components_annealed_copper", GTMaterials.AnnealedCopper, 4);
    }
    private static void assertComponent(GameTestHelper helper, String path, Material wire, int outputCount) {
        ResourceLocation id = mod("assembler/" + path);
        GTRecipe recipe = requiredGt(helper, id, GTRecipeTypes.ASSEMBLER_RECIPES);
        helper.assertTrue(recipe.duration == 200 && recipe.getInputEUt().getTotalEU() == 30,
                id + " must run 200 ticks at 30 EU/t");
        helper.assertTrue(recipe.getInputContents(ItemRecipeCapability.CAP).size() == 3
                        && recipe.getInputContents(FluidRecipeCapability.CAP).size() == 1,
                id + " must declare exactly three item and one fluid input");
        boolean inputs = CoalTestRig.inputItem(recipe, GTItems.GLASS_TUBE.get()) == 1
                && CoalTestRig.inputItem(recipe, ChemicalHelper.get(TagPrefix.bolt, GTMaterials.Steel).getItem()) == 2
                && CoalTestRig.inputItem(recipe, ChemicalHelper.get(TagPrefix.wireGtSingle, wire).getItem()) == 2;
        helper.assertTrue(inputs, id + " must consume one glass tube, two steel bolts and two "
                + wire.getResourceLocation().getPath() + " wires");
        helper.assertTrue(CoalTestRig.inputFluid(recipe, CoalTestRig.fluid(GTMaterials.RedAlloy)) == 144,
                id + " must consume 144 mB red alloy");
        helper.assertTrue(CoalTestRig.outputItem(recipe, SteamItems.VACUUM_TUBE_COMPONENTS.get()) == outputCount,
                id + " must produce " + outputCount + " vacuum tube components");
    }

    private static void assertPreserved(GameTestHelper helper) {
        ADJACENT_ASSEMBLERS.forEach(id -> assertGt(helper, id, GTRecipeTypes.ASSEMBLER_RECIPES));
        ADJACENT_CIRCUIT_ASSEMBLERS.forEach(id -> assertGt(helper, id, GTRecipeTypes.CIRCUIT_ASSEMBLER_RECIPES));
        SEALED_BOARDS.forEach(id -> assertCrafting(helper, id));
        Recipe<?> hand = loaded(helper, gtceu("shaped/vacuum_tube"));
        helper.assertTrue(hand != null, "Missing hand vacuum tube recipe");
        ItemStack handResult = hand.getResultItem(helper.getLevel().registryAccess());
        helper.assertTrue(hand instanceof ShapedRecipe && handResult.is(GTItems.VACUUM_TUBE.get())
                        && handResult.getCount() == 1,
                "The hand vacuum tube route must stay shaped and produce one native tube");
        assertPlainTube(helper);
    }

    private static void assertNativeRedAlloy(GameTestHelper helper) {
        assertNativeTube(helper, "vacuum_tube_red_alloy", GTMaterials.Copper, 3);
        assertNativeTube(helper, "vacuum_tube_red_alloy_annealed", GTMaterials.AnnealedCopper, 4);
    }

    /**
     * Native red-alloy assembler routes: 40 t at 7 EU/t for one glass tube, one steel bolt, two
     * wires and 18 mB red alloy, producing 3 or 4 native tubes. The source uses one bolt; only the
     * addon component recipes use two.
     */
    private static void assertNativeTube(GameTestHelper helper, String path, Material wire,
                                         int outputCount) {
        ResourceLocation id = gtceu("assembler/" + path);
        GTRecipe recipe = requiredGt(helper, id, GTRecipeTypes.ASSEMBLER_RECIPES);
        helper.assertTrue(recipe.duration == 40 && recipe.getInputEUt().getTotalEU() == 7,
                id + " must run 40 ticks at 7 EU/t, found " + recipe.duration + " at "
                        + recipe.getInputEUt().getTotalEU());
        helper.assertTrue(recipe.getInputContents(ItemRecipeCapability.CAP).size() == 3,
                id + " must declare exactly three item inputs");
        helper.assertTrue(CoalTestRig.inputItem(recipe, GTItems.GLASS_TUBE.get()) == 1
                        && CoalTestRig.inputItem(recipe,
                        ChemicalHelper.get(TagPrefix.bolt, GTMaterials.Steel).getItem()) == 1
                        && CoalTestRig.inputItem(recipe,
                        ChemicalHelper.get(TagPrefix.wireGtSingle, wire).getItem()) == 2,
                id + " must consume one glass tube, one steel bolt and two "
                        + wire.getResourceLocation().getPath() + " wires");
        helper.assertTrue(recipe.getInputContents(FluidRecipeCapability.CAP).size() == 1
                        && CoalTestRig.inputFluid(recipe,
                        CoalTestRig.fluid(GTMaterials.RedAlloy)) == 18,
                id + " must consume exactly 18 mB red alloy");
        helper.assertTrue(recipe.getOutputContents(ItemRecipeCapability.CAP).size() == 1
                        && CoalTestRig.outputItem(recipe, GTItems.VACUUM_TUBE.get()) == outputCount,
                id + " must produce " + outputCount + " native vacuum tubes");
    }

    /**
     * Plain assembler route: 120 t at 7 EU/t for one glass tube, one bolt and two copper wires, plus
     * the source's fourth, not-consumed circuit-1 input. GTM 7.5.3 {@code CircuitRecipes} declares
     * that catalyst as {@code circuitMeta(1)}, so the route has four item inputs, not three.
     */
    private static void assertPlainTube(GameTestHelper helper) {
        ResourceLocation id = gtceu("assembler/vacuum_tube_plain");
        GTRecipe recipe = requiredGt(helper, id, GTRecipeTypes.ASSEMBLER_RECIPES);
        helper.assertTrue(recipe.duration == 120 && recipe.getInputEUt().getTotalEU() == 7,
                id + " must run 120 ticks at 7 EU/t, found " + recipe.duration + " at "
                        + recipe.getInputEUt().getTotalEU());
        List<Content> itemInputs = recipe.getInputContents(ItemRecipeCapability.CAP);
        helper.assertTrue(itemInputs.size() == 4,
                id + " must declare four item inputs: three consumed ingredients and one"
                        + " not-consumed circuit-1 catalyst, found " + itemInputs);
        helper.assertTrue(CoalTestRig.inputItem(recipe, GTItems.GLASS_TUBE.get()) == 1
                        && CoalTestRig.inputItem(recipe,
                        ChemicalHelper.get(TagPrefix.bolt, GTMaterials.Steel).getItem()) == 1
                        && CoalTestRig.inputItem(recipe,
                        ChemicalHelper.get(TagPrefix.wireGtSingle, GTMaterials.Copper).getItem())
                        == 2,
                id + " must consume one glass tube, one steel bolt and two copper wires");
        assertPlainCircuit(helper, id, itemInputs.get(3));
        helper.assertTrue(recipe.getInputContents(FluidRecipeCapability.CAP).isEmpty(),
                id + " must not consume red alloy");
        helper.assertTrue(recipe.getOutputContents(ItemRecipeCapability.CAP).size() == 1
                        && CoalTestRig.outputItem(recipe, GTItems.VACUUM_TUBE.get()) == 2,
                id + " must produce two native vacuum tubes");
    }

    /**
     * The fourth plain-tube input is a catalyst: {@code chance == 0} keeps it unconsumed, it holds
     * exactly one integrated circuit, and its circuit configuration is 1. The NBT-exact circuit
     * ingredient cannot match configuration 2 or any other configuration.
     */
    private static void assertPlainCircuit(GameTestHelper helper, ResourceLocation id, Content fourth) {
        Ingredient ingredient = ItemRecipeCapability.CAP.of(fourth.content);
        ItemStack[] stacks = ingredient.getItems();
        helper.assertTrue(fourth.chance == 0,
                id + " fourth item input must be not-consumed, found chance " + fourth.chance);
        helper.assertTrue(stacks.length == 1 && stacks[0].getCount() == 1
                        && IntCircuitBehaviour.isIntegratedCircuit(stacks[0]),
                id + " fourth item input must be exactly one integrated circuit, found "
                        + Arrays.toString(stacks));
        helper.assertTrue(IntCircuitBehaviour.getCircuitConfiguration(stacks[0]) == 1,
                id + " fourth item input must select circuit 1, found "
                        + IntCircuitBehaviour.getCircuitConfiguration(stacks[0]));
        helper.assertFalse(ingredient.test(IntCircuitBehaviour.stack(2)),
                id + " must not accept circuit 2 or any other configuration");
    }
    private static GTRecipe requiredGt(GameTestHelper helper, ResourceLocation id, GTRecipeType type) {
        Recipe<?> found = loaded(helper, id);
        helper.assertTrue(found instanceof GTRecipe gt && gt.getType() == type,
                "Expected " + id + " on " + type.registryName + ", found " + found);
        return (GTRecipe) found;
    }
    private static Recipe<?> loaded(GameTestHelper helper, ResourceLocation id) {
        return helper.getLevel().getRecipeManager().byKey(id).orElse(null);
    }

    private static List<ResourceLocation> ids(String namespace, String... paths) {
        return Arrays.stream(paths).map(path -> ResourceLocation.fromNamespaceAndPath(namespace, path)).toList();
    }
    private static ResourceLocation gtceu(String path) {
        return ResourceLocation.fromNamespaceAndPath("gtceu", path);
    }

    private static ResourceLocation mod(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
