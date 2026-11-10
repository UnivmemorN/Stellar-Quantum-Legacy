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
import dev.stellarquantum.steam.BronzePressureRecipes;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.PhenolicTrial;
import dev.stellarquantum.steam.SteamItems;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;

import java.util.Arrays;
import java.util.List;

/**
 * Runtime recipe contract of the permanent circuit replacement and bronze pressure epoch.
 *
 * <p>The replacement is active on every server: exactly the eleven workbench and two red-alloy
 * assembler routes are absent, the two component assembler recipes and the five ordinary bootstrap
 * crafts are present, and the bronze pressure line replaces the native hand vacuum tube. The only
 * mode split left is the phenolic production line: when its replacement route is installed the
 * native {@code gtceu:assembler/phenolic_board} is absent; otherwise the native route stays
 * present.</p>
 */
final class CircuitReplacementContract {

    private static final List<ResourceLocation> REPLACED_WORKBENCH = ids("gtceu",
            "shaped/coated_board", "shapeless/coated_board_1x", "shaped/basic_circuit_board",
            "shaped/electronic_circuit_lv", "shaped/electronic_circuit_mv", "shaped/resistor_wire",
            "shaped/resistor_wire_fine", "shaped/resistor_wire_charcoal", "shaped/resistor_wire_fine_charcoal",
            "shaped/resistor_wire_carbon", "shaped/resistor_wire_fine_carbon");
    private static final List<ResourceLocation> REPLACED_ASSEMBLERS = ids("gtceu",
            "assembler/vacuum_tube_red_alloy", "assembler/vacuum_tube_red_alloy_annealed");
    private static final List<ResourceLocation> COMPONENTS = ids(GTSteamModern.MOD_ID,
            "assembler/vacuum_tube_components_copper", "assembler/vacuum_tube_components_annealed_copper");
    /**
     * The adjacent assembler routes that stay loaded. The phenolic board route is deliberately not
     * in this list: it is owned by whoever installs the phenolic production epoch and is asserted
     * separately by {@link #assertPhenolicRoute}.
     */
    private static final List<ResourceLocation> ADJACENT_ASSEMBLERS = ids("gtceu",
            "assembler/basic_circuit_board", "assembler/resistor_coal",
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
    private static final List<ResourceLocation> PRESSURE_ASSEMBLERS = ids(GTSteamModern.MOD_ID,
            "assembler/vacuum_tube_batch_copper", "assembler/vacuum_tube_batch_annealed_copper",
            "assembler/vacuum_tube_core_lead");
    private static final List<ResourceLocation> PRESSURE_CRAFTS = ids(GTSteamModern.MOD_ID,
            "shaped/vacuum_tube_core", "shaped/bronze_steam_ejector", "shaped/bronze_vacuum_chamber",
            "shaped/bronze_pressure_pipe");
    private static final List<ResourceLocation> ABSENT_HEAT_TUBES = ids(GTSteamModern.MOD_ID,
            "heat_electronic_processor/vacuum_tube_copper",
            "heat_electronic_processor/vacuum_tube_annealed_copper");
    private static final ResourceLocation PHENOLIC_ASSEMBLER = gtceu("assembler/phenolic_board");

    private CircuitReplacementContract() {}

    /** The permanent default epoch, loaded on every server and in every legacy test namespace. */
    static void assertPermanent(GameTestHelper helper) {
        REPLACED_WORKBENCH.forEach(id -> assertAbsent(helper, id));
        REPLACED_ASSEMBLERS.forEach(id -> assertAbsent(helper, id));
        assertComponents(helper);
        BOOTSTRAP.forEach(id -> assertCrafting(helper, id));
        assertPreserved(helper);
        assertPressureLine(helper);
        assertPhenolicRoute(helper);
        CircuitTrialHatchAccessTest.assertHatches(helper);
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

    /** Both grades: 200 t at 30 EU/t for a glass tube, two bolts, wires and 144 mB red alloy. */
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
        helper.assertTrue(loaded(helper, gtceu("shaped/vacuum_tube")) == null,
                "The permanent pressure line must remove the native hand vacuum tube route");
        assertPlainTube(helper);
    }

    /**
     * The pressure receipts that prove the line is actually active on this server: both chamber
     * entries, the assembler batch/core routes, the machine workbench crafts and the absence of the
     * two discontinued heat finished-tube conversions.
     */
    private static void assertPressureLine(GameTestHelper helper) {
        requiredGt(helper, mod("vacuum_chamber/glue"), BronzePressureRecipes.VACUUM_CHAMBER_RECIPES);
        GTRecipe tube = requiredGt(helper, mod("vacuum_chamber/vacuum_tube"),
                BronzePressureRecipes.VACUUM_CHAMBER_RECIPES);
        helper.assertTrue(CoalTestRig.outputItem(tube, GTItems.VACUUM_TUBE.get()) == 2,
                "vacuum_chamber/vacuum_tube must produce two vacuum tubes");
        helper.assertTrue(tube.data.contains(BronzePressureRecipes.PRESSURE_DATA_KEY)
                        && tube.data.getDouble(BronzePressureRecipes.PRESSURE_DATA_KEY)
                        == BronzePressureRecipes.VACUUM_TUBE_PRESSURE,
                "vacuum_chamber/vacuum_tube must carry its 20000 Pa pressure receipt");
        PRESSURE_ASSEMBLERS.forEach(id -> assertGt(helper, id, GTRecipeTypes.ASSEMBLER_RECIPES));
        PRESSURE_CRAFTS.forEach(id -> assertCrafting(helper, id));
        ABSENT_HEAT_TUBES.forEach(id -> assertAbsent(helper, id));
    }

    /**
     * The phenolic mode is the one remaining gated product feature. When it is off, GTM's native
     * assembler must stay present; when {@code stellar_quantum_steam.phenolicTrial} is on, that
     * native route must be gone and the mod-owned phenolic production route must be loaded instead.
     * This catches both a half-installed phenolic mode and an accidental removal of the only board
     * route.
     */
    private static void assertPhenolicRoute(GameTestHelper helper) {
        boolean phenolic = PhenolicTrial.enabled();
        boolean nativeRoute = loaded(helper, PHENOLIC_ASSEMBLER) != null;
        helper.assertTrue(nativeRoute != phenolic,
                "The native " + PHENOLIC_ASSEMBLER + " must be present exactly when phenolic mode is"
                        + " off, found present=" + nativeRoute + " with phenolic=" + phenolic);
        if (!phenolic) return;
        boolean modRoute = false;
        for (Recipe<?> recipe : helper.getLevel().getRecipeManager().getRecipes()) {
            if (!recipe.getId().getNamespace().equals(GTSteamModern.MOD_ID)) continue;
            if (isPhenolicRoute(helper, recipe)) {
                modRoute = true;
                break;
            }
        }
        helper.assertTrue(modRoute,
                "Phenolic mode removed the native " + PHENOLIC_ASSEMBLER
                        + " but installed no mod-owned phenolic board production route");
    }

    private static boolean isPhenolicRoute(GameTestHelper helper, Recipe<?> recipe) {
        if (recipe.getId().getPath().contains("phenolic")) return true;
        if (recipe instanceof CraftingRecipe crafting) {
            return crafting.getResultItem(helper.getLevel().registryAccess())
                    .is(GTItems.PHENOLIC_BOARD.get());
        }
        return recipe instanceof GTRecipe gt && outputs(gt, GTItems.PHENOLIC_BOARD.get());
    }

    private static boolean outputs(GTRecipe recipe, Item item) {
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            for (ItemStack stack : ItemRecipeCapability.CAP.of(content.getContent()).getItems()) {
                if (stack.is(item)) return true;
            }
        }
        return false;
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
