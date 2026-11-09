package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags;
import com.gregtechceu.gtceu.api.data.chemical.material.registry.MaterialRegistry;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistry;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.CoalHeatRecipes;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.NativeHeatRecipes;
import dev.stellarquantum.steam.SteamFermentationMaterials;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.WoodChemistryMaterials;
import dev.stellarquantum.steam.WoodHeatRecipes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The wood chain's material, native-recipe and controller-craft laws through the loaded
 * registries.
 *
 * <p>Every one of the ten new heat recipes is checked with its exact 1.9 raw HU/t, required
 * temperature, duration and complete item/fluid ledger, plus a JSON and network round trip. The
 * entries extend the three coal-chain maps; the coal laws select their own ids, so this test only
 * asserts the wood entries' own membership. The three genuinely new materials, the reused
 * material instances and the single stillage recycling recipe are checked as well.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WoodHeatRecipeTest {

    @GameTest(template = CoalTestRig.EMPTY)
    public static void theTenWoodNativeRecipesCarryTheirExactRawHuKelvinAndDurationData(
            GameTestHelper helper) {
        List<CoalTestRig.RecipeLaw> laws = WoodTestRig.woodLaws();
        helper.assertTrue(laws.size() == 10,
                "The wood chain must declare exactly ten native HU recipes, found " + laws.size());
        Set<String> ids = new HashSet<>();
        int distillation = 0;
        int cracking = 0;
        int chemical = 0;
        for (CoalTestRig.RecipeLaw law : laws) {
            GTRecipe recipe = CoalTestRig.recipe(helper, law.id());
            helper.assertTrue(ids.add(recipe.getId().toString()),
                    "The wood native recipe ids must be unique, duplicated " + recipe.getId());
            CoalTestRig.assertLaw(helper, law, recipe);
            CoalTestRig.assertRoundTrip(helper, recipe);
            if (law.id().startsWith("heat_distillation/")) {
                distillation++;
                helper.assertTrue(recipe.getType() == CoalHeatRecipes.HEAT_DISTILLATION_RECIPES,
                        law.id() + " must live in the shared heat_distillation map, found " +
                                recipe.getType());
            } else if (law.id().startsWith("heat_cracking/")) {
                cracking++;
                helper.assertTrue(recipe.getType() == CoalHeatRecipes.HEAT_CRACKING_RECIPES,
                        law.id() + " must live in the shared heat_cracking map, found " +
                                recipe.getType());
            } else {
                chemical++;
                helper.assertTrue(recipe.getType() == NativeHeatRecipes.HEAT_CHEMICAL_RECIPES,
                        law.id() + " must live in the shared heat_chemical map, found " +
                                recipe.getType());
            }
        }
        helper.assertTrue(distillation == 6 && cracking == 2 && chemical == 2,
                "The wood chain must add six distillation, two cracking and two chemical entries, " +
                        "found " + distillation + "/" + cracking + "/" + chemical);

        // The shared maps must keep the wood ids in their own type and never lose a wood entry.
        helper.assertTrue(select(helper, CoalHeatRecipes.HEAT_DISTILLATION_RECIPES,
                        "heat_distillation/").size() == 6,
                "heat_distillation must hold the six wood entries, found " +
                        select(helper, CoalHeatRecipes.HEAT_DISTILLATION_RECIPES,
                                "heat_distillation/").size());
        helper.assertTrue(select(helper, CoalHeatRecipes.HEAT_CRACKING_RECIPES,
                        "heat_cracking/").size() == 2,
                "heat_cracking must hold the two wood entries, found " +
                        select(helper, CoalHeatRecipes.HEAT_CRACKING_RECIPES, "heat_cracking/").size());
        helper.succeed();
    }

    private static List<GTRecipe> select(GameTestHelper helper, GTRecipeType type, String prefix) {
        List<GTRecipe> selected = new ArrayList<>();
        for (GTRecipe recipe : CoalTestRig.recipesOf(helper, type)) {
            if (recipe.getId().getPath().startsWith(prefix) &&
                    WoodTestRig.allOwnIds().contains(recipe.getId().getPath())) {
                selected.add(recipe);
            }
        }
        return selected;
    }

    @GameTest(template = CoalTestRig.EMPTY)
    public static void theDryDistillationYieldsEightCharcoalAndNeverCoal(GameTestHelper helper) {
        GTRecipe recipe = CoalTestRig.recipe(helper,
                "heat_distillation/biomass_dry_distillation");
        helper.assertTrue(CoalTestRig.outputItem(recipe,
                        net.minecraft.world.item.Items.CHARCOAL) == 8,
                "Biomass dry distillation must output eight charcoal, found " +
                        CoalTestRig.outputItem(recipe, net.minecraft.world.item.Items.CHARCOAL));
        helper.assertTrue(CoalTestRig.outputItem(recipe,
                        net.minecraft.world.item.Items.COAL) == 0,
                "Biomass dry distillation must not output coal, found " +
                        CoalTestRig.outputItem(recipe, net.minecraft.world.item.Items.COAL));
        helper.assertTrue(CoalTestRig.inputItem(recipe,
                        net.minecraft.world.item.Items.COAL) == 0,
                "Biomass dry distillation must not consume coal");
        helper.succeed();
    }

    @GameTest(template = CoalTestRig.EMPTY)
    public static void theThreeNewMaterialsAreExactAndEveryOtherMaterialIsReused(
            GameTestHelper helper) {
        // The three genuinely new materials: addon namespace, source ids, fluid-capable.
        Map<Material, String> newMaterials = Map.of(
                WoodChemistryMaterials.RAW_WOOD_GAS, "raw_wood_gas",
                WoodChemistryMaterials.RAW_WOOD_VINEGAR, "raw_wood_vinegar",
                WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY, "calcium_acetate_slurry");
        Set<ResourceLocation> ids = new HashSet<>();
        for (var entry : newMaterials.entrySet()) {
            Material material = entry.getKey();
            helper.assertTrue(material != null, "Missing wood chemistry material " + entry.getValue());
            ResourceLocation id = material.getResourceLocation();
            helper.assertTrue(GTSteamModern.MOD_ID.equals(id.getNamespace()),
                    entry.getValue() + " must live in the addon namespace, found " + id);
            helper.assertTrue(entry.getValue().equals(id.getPath()),
                    entry.getValue() + " must keep its source id path, found " + id);
            helper.assertTrue(ids.add(id), "Duplicate wood chemistry material id " + id);
            helper.assertTrue(!material.getFluid(1).isEmpty(),
                    entry.getValue() + " must expose a fluid form");
        }
        helper.assertTrue(WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY
                        .hasFlag(MaterialFlags.DISABLE_DECOMPOSITION),
                "Calcium acetate slurry must keep the source DISABLE_DECOMPOSITION flag");
        helper.assertTrue(WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY !=
                        GTMaterials.DissolvedCalciumAcetate,
                "Calcium acetate slurry must not alias GTM DissolvedCalciumAcetate (extra water)");
        helper.assertTrue(WoodChemistryMaterials.RAW_WOOD_GAS != GTMaterials.WoodGas &&
                        WoodChemistryMaterials.RAW_WOOD_VINEGAR != GTMaterials.WoodVinegar,
                "The raw wood products must not alias the purified GTM materials");

        // Exact reused instances; never a duplicate material with the same id.
        helper.assertTrue(CoalChemistryMaterials.CALCIMINE != null &&
                        CoalChemistryMaterials.ASPHALT != null,
                "The lime wash and asphalt of the coal chain must be reused");
        helper.assertTrue(SteamFermentationMaterials.STILLAGE != null,
                "The stillage material must be reused");
        MaterialRegistry addon = materialRegistry(helper, GTSteamModern.MOD_ID);
        Map<ResourceLocation, Integer> counts = new java.util.HashMap<>();
        for (Material material : addon.getAllMaterials()) {
            counts.merge(material.getResourceLocation(), 1, Integer::sum);
        }
        for (var entry : counts.entrySet()) {
            helper.assertTrue(entry.getValue() == 1,
                    "Duplicate material id " + entry.getKey() + " registered " +
                            entry.getValue() + " times");
        }
        // The three new ids are ours alone; GTM must not already own them.
        MaterialRegistry gtceu = materialRegistry(helper, "gtceu");
        for (String path : newMaterials.values()) {
            helper.assertTrue(gtceu.get(path) == null,
                    "The native GTM registry must not own " + path);
        }
        // The reused wood materials are the native instances.
        helper.assertTrue(GTMaterials.WoodGas != null && GTMaterials.WoodVinegar != null &&
                        GTMaterials.WoodTar != null && GTMaterials.Biomass != null &&
                        GTMaterials.FermentedBiomass != null,
                "The purified wood materials must be the native GTM instances");
        helper.succeed();
    }

    private static MaterialRegistry materialRegistry(GameTestHelper helper, String namespace) {
        var registry = GTRegistry.REGISTERED.get(
                ResourceLocation.fromNamespaceAndPath(namespace, "material"));
        helper.assertTrue(registry instanceof MaterialRegistry,
                "Expected the " + namespace + " material registry, found " + registry);
        return (MaterialRegistry) registry;
    }

    @GameTest(template = CoalTestRig.EMPTY)
    public static void theStillageRecyclingRecipeIsRegisteredExactlyOnceAndUnchanged(
            GameTestHelper helper) {
        // WoodChainRecipes registers the source 100 -> 100, 40 ticks at 2 EU/t entry; the wood
        // heat batch must reuse it, never duplicate or remove it.
        GTRecipe stillage = CoalTestRig.recipe(helper,
                "fermenter/stillage_to_fermented_biomass");
        helper.assertTrue(stillage.getType() == GTRecipeTypes.FERMENTING_RECIPES,
                "The stillage loop must stay in GTM's fermenting map, found " + stillage.getType());
        helper.assertTrue(stillage.duration == 40 && stillage.getInputEUt().getTotalEU() == 2,
                "The stillage loop must keep 40 ticks at 2 EU/t, found " + stillage.duration +
                        "t / " + stillage.getInputEUt().getTotalEU() + " EU/t");
        helper.assertTrue(CoalTestRig.inputFluid(stillage,
                        SteamFermentationMaterials.STILLAGE.getFluid(1).getFluid()) == 100,
                "The stillage loop must consume 100 mB stillage");
        helper.assertTrue(CoalTestRig.outputFluid(stillage,
                        GTMaterials.FermentedBiomass.getFluid(1).getFluid()) == 100,
                "The stillage loop must return 100 mB fermented biomass");
        int matching = 0;
        for (GTRecipe recipe : CoalTestRig.recipesOf(helper, GTRecipeTypes.FERMENTING_RECIPES)) {
            if (recipe.getId().getPath().endsWith("stillage_to_fermented_biomass")) matching++;
        }
        helper.assertTrue(matching == 1,
                "The stillage recycling recipe must be registered exactly once, found " + matching);
        helper.succeed();
    }

    @GameTest(template = CoalTestRig.EMPTY)
    public static void theTwoNewControllersHaveTheirShapedCraftsAndTheirProductionBlueprints(
            GameTestHelper helper) {
        var brewer = ThermalMachines.HEAT_BREWING_VAT;
        var fermenter = ThermalMachines.HEAT_FERMENTER;
        for (var definition : List.of(brewer, fermenter)) {
            String path = definition.getId().getPath();
            helper.assertTrue("stellar_quantum_steam".equals(definition.getId().getNamespace()),
                    path + " must keep its addon id");
            helper.assertTrue(definition.asStack().getItem() != net.minecraft.world.item.Items.AIR,
                    path + " must have a real item form");
        }

        var lvCircuits = Ingredient.of(CustomTags.LV_CIRCUITS).getItems();
        helper.assertTrue(lvCircuits.length > 0, "The LV circuit tag must resolve");
        var circuit = lvCircuits[0].copyWithCount(1);
        var steelSolid = new ItemStack(GTBlocks.CASING_STEEL_SOLID.get());
        var tinRotor = ChemicalHelper.get(TagPrefix.rotor, GTMaterials.Tin);
        var tinScrew = ChemicalHelper.get(TagPrefix.screw, GTMaterials.Tin);
        helper.assertFalse(tinRotor.isEmpty(), "Tin rotor must resolve");
        helper.assertFalse(tinScrew.isEmpty(), "Tin screw must resolve");

        // Source CGC / FMF / CGC: steel solid corners, two LV circuits, two tin rotors or screws
        // and our own ULV brewery/fermenter controller.
        assertCraftMatches(helper, grid(
                        steelSolid, circuit, steelSolid,
                        tinRotor, WoodTestRig.ulvMachine("ulv_brewery"), tinRotor,
                        steelSolid, circuit, steelSolid),
                "heat_brewing_vat", brewer.asStack());
        assertCraftMatches(helper, grid(
                        steelSolid, circuit, steelSolid,
                        tinScrew, WoodTestRig.ulvMachine("ulv_fermenter"), tinScrew,
                        steelSolid, circuit, steelSolid),
                "heat_fermenter", fermenter.asStack());

        // The shipped production structures are the exact source sizes.
        helper.assertTrue(CoalTestRig.templateSize(helper, WoodTestRig.BREWING)
                        .equals(new net.minecraft.core.BlockPos(5, 6, 5)),
                "heat_brewing_vat.nbt must be 5x6x5, found " +
                        CoalTestRig.templateSize(helper, WoodTestRig.BREWING));
        helper.assertTrue(CoalTestRig.templateSize(helper, WoodTestRig.FERMENTER)
                        .equals(new net.minecraft.core.BlockPos(5, 4, 5)),
                "heat_fermenter.nbt must be 5x4x5, found " +
                        CoalTestRig.templateSize(helper, WoodTestRig.FERMENTER));
        helper.succeed();
    }

    private static TransientCraftingContainer grid(ItemStack... ingredients) {
        var grid = SteamCraftingTest.grid();
        SteamCraftingTest.fill(grid, ingredients);
        return grid;
    }

    private static void assertCraftMatches(GameTestHelper helper, TransientCraftingContainer grid,
                                           String path, ItemStack expected) {
        var found = helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(), path + " must match its real 3x3 shaped recipe");
        var recipe = found.orElseThrow();
        helper.assertTrue(recipe.getId().equals(CoalTestRig.id("shaped/" + path)),
                path + " must be crafted by shaped/" + path + ", found " + recipe.getId());
        ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(expected.getItem()) && result.getCount() == expected.getCount(),
                path + " must assemble its own controller item, got " + result);
        var remaining = recipe.getRemainingItems(grid);
        for (int slot = 0; slot < remaining.size(); slot++) {
            helper.assertTrue(remaining.get(slot).isEmpty(),
                    path + " must consume ingredient " + slot + ", leftover " + remaining.get(slot));
        }
    }
}
