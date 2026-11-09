package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.registry.MaterialRegistry;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.registry.GTRegistry;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.CoalHeatRecipes;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.NativeHeatRecipes;
import dev.stellarquantum.steam.PrimitiveLignite;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.UlvMaterials;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The coal chain's material and native-recipe laws through the loaded registries.
 *
 * <p>Every one of the twelve new heat recipes is checked with its exact 1.9 raw HU/t, required
 * temperature, duration and complete item/fluid ledger, plus a JSON and network round trip. The
 * chemical entries extend the existing seven-entry HEAT_CHEMICAL map without touching those
 * entries. The lime wash and calcite source are checked in their real recipe maps, and the reused
 * GTM/ULV materials are checked by identity so no duplicate material id can be registered.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CoalHeatRecipeTest {

    private static final List<String> OLD_CHEMICAL_IDS = List.of(
            "heat_chemical/sticky_resin_to_pulp",
            "heat_chemical/pulp_to_whey",
            "heat_chemical/sticky_resin_acid_to_whey",
            "heat_chemical/latex_to_dust_sulfuric",
            "heat_chemical/latex_to_dust_acetic",
            "heat_chemical/resin_to_dust_sulfuric",
            "heat_chemical/resin_to_dust_acetic");

    @GameTest(template = CoalTestRig.EMPTY)
    public static void theTwelveCoalNativeRecipesCarryTheirExactRawHuKelvinAndDurationData(
            GameTestHelper helper) {
        List<CoalTestRig.RecipeLaw> laws = CoalTestRig.allNativeLaws();
        helper.assertTrue(laws.size() == 12,
                "The coal chain must declare exactly twelve new native HU recipes, found " + laws.size());
        Set<String> ids = new HashSet<>();
        for (CoalTestRig.RecipeLaw law : laws) {
            GTRecipe recipe = CoalTestRig.recipe(helper, law.id());
            helper.assertTrue(ids.add(recipe.getId().toString()),
                    "The coal native recipe ids must be unique, duplicated " + recipe.getId());
            CoalTestRig.assertLaw(helper, law, recipe);
            CoalTestRig.assertRoundTrip(helper, recipe);
        }

        // The coal chain must keep its own entries in the three shared maps: 8 distillation, 2
        // cracking and the 2 chemical adapters on top of the untouched old seven. Select the coal
        // ids explicitly instead of assuming a map total: the wood chain extends the same three
        // maps with ten native entries and must not make these coal laws depend on its sizes.
        var distillationIds = CoalTestRig.DISTILLATION_LAWS.stream()
                .map(CoalTestRig.RecipeLaw::id).toList();
        var crackingIds = CoalTestRig.CRACKING_LAWS.stream()
                .map(CoalTestRig.RecipeLaw::id).toList();
        var chemicalIds = CoalTestRig.CHEMICAL_LAWS.stream()
                .map(CoalTestRig.RecipeLaw::id).toList();
        helper.assertTrue(select(helper, CoalHeatRecipes.HEAT_DISTILLATION_RECIPES,
                        distillationIds).size() == 8,
                "heat_distillation must still hold the eight coal recipes, found " +
                        select(helper, CoalHeatRecipes.HEAT_DISTILLATION_RECIPES, distillationIds).size());
        helper.assertTrue(select(helper, CoalHeatRecipes.HEAT_CRACKING_RECIPES,
                        crackingIds).size() == 2,
                "heat_cracking must still hold the two coal recipes, found " +
                        select(helper, CoalHeatRecipes.HEAT_CRACKING_RECIPES, crackingIds).size());
        helper.assertTrue(select(helper, NativeHeatRecipes.HEAT_CHEMICAL_RECIPES,
                        chemicalIds).size() == 2,
                "heat_chemical must still hold the two coal adapters, found " +
                        select(helper, NativeHeatRecipes.HEAT_CHEMICAL_RECIPES, chemicalIds).size());
        helper.succeed();
    }

    /** The loaded recipes of {@code type} whose id is one of the given own <em>paths</em>. */
    private static List<GTRecipe> select(GameTestHelper helper,
                                         com.gregtechceu.gtceu.api.recipe.GTRecipeType type,
                                         List<String> paths) {
        List<GTRecipe> selected = new ArrayList<>();
        for (GTRecipe recipe : CoalTestRig.recipesOf(helper, type)) {
            if (paths.contains(recipe.getId().getPath())) selected.add(recipe);
        }
        return selected;
    }

    @GameTest(template = CoalTestRig.EMPTY)
    public static void theOldSevenChemicalEntriesKeepTheirExactLaws(GameTestHelper helper) {
        var recipes = CoalTestRig.recipesOf(helper, NativeHeatRecipes.HEAT_CHEMICAL_RECIPES);
        Map<String, GTRecipe> byPath = new HashMap<>();
        for (GTRecipe recipe : recipes) byPath.put(recipe.getId().getPath(), recipe);
        for (String id : OLD_CHEMICAL_IDS) {
            helper.assertTrue(byPath.containsKey(id), "The old heat_chemical entry " + id + " must stay registered");
        }
        // The seven audited laws are unchanged: durations 100/200/400 once and 20/5 twice, HU 14 or
        // 30 per tick, 573 or 673 K, and no EU anywhere.
        Map<Integer, Integer> durations = new HashMap<>();
        for (String id : OLD_CHEMICAL_IDS) {
            GTRecipe recipe = byPath.get(id);
            durations.merge(recipe.duration, 1, Integer::sum);
            long heat = CoalTestRig.heatInputOf(recipe);
            helper.assertTrue(heat == 14 || heat == 30,
                    id + " must keep its 14 or 30 HU/t, found " + heat);
            var condition = CoalTestRig.temperatureCondition(recipe);
            helper.assertTrue(condition != null &&
                            (condition.getMinKelvin() == 573 || condition.getMinKelvin() == 673),
                    id + " must keep its 573 or 673 K condition, found " + condition);
            helper.assertTrue(recipe.getInputEUt().isEmpty() && recipe.getOutputEUt().isEmpty(),
                    id + " must stay a zero-EU native recipe");
        }
        helper.assertTrue(durations.getOrDefault(100, 0) == 1 && durations.getOrDefault(200, 0) == 1 &&
                        durations.getOrDefault(400, 0) == 1 && durations.getOrDefault(20, 0) == 2 &&
                        durations.getOrDefault(5, 0) == 2,
                "The old seven durations must stay 100/200/400 once and 20/5 twice, found " + durations);
        helper.succeed();
    }

    @GameTest(template = CoalTestRig.EMPTY)
    public static void theCalcimineMixerAndStoneCalciteSmeltingAreTheRealLoadedRecipes(GameTestHelper helper) {
        // 2 quicklime + 1000 water -> 1000 calcimine, 100 ticks at 7 EU/t.
        GTRecipe mixer = CoalTestRig.recipe(helper, "mixer/calcimine");
        helper.assertTrue(mixer.getType() == GTRecipeTypes.MIXER_RECIPES,
                "mixer/calcimine must be a mixer recipe, found " + mixer.getType());
        helper.assertTrue(mixer.duration == 100 && mixer.getInputEUt().getTotalEU() == 7,
                "mixer/calcimine must take 100 ticks at 7 EU/t, found " + mixer.duration +
                        " ticks / " + mixer.getInputEUt().getTotalEU() + " EU/t");
        helper.assertTrue(CoalTestRig.inputItem(mixer,
                        ChemicalHelper.get(TagPrefix.dust, GTMaterials.Quicklime).getItem()) == 2,
                "mixer/calcimine needs two quicklime dust");
        helper.assertTrue(CoalTestRig.inputFluid(mixer, CoalTestRig.fluid(GTMaterials.Water)) == 1000,
                "mixer/calcimine needs 1000 mB water");
        helper.assertTrue(CoalTestRig.outputFluid(mixer,
                        CoalTestRig.fluid(CoalChemistryMaterials.CALCIMINE)) == 1000,
                "mixer/calcimine must output 1000 mB calcimine");

        // Stone dust -> calcite dust, 0.15 xp, 200 ticks, in the vanilla smelting map.
        var smelting = helper.getLevel().getRecipeManager().byKey(
                CoalTestRig.id("smelting/stone_dust_to_calcite")).orElse(null);
        helper.assertTrue(smelting instanceof SmeltingRecipe,
                "Missing the vanilla smelting/stone_dust_to_calcite recipe, found " + smelting);
        var recipe = (SmeltingRecipe) smelting;
        ItemStack stoneDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Stone);
        ItemStack calciteDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Calcite);
        helper.assertTrue(recipe.getCookingTime() == 200,
                "stone dust smelting must keep the source 200 ticks, found " + recipe.getCookingTime());
        helper.assertTrue(Math.abs(recipe.getExperience() - 0.15F) < 1.0E-6F,
                "stone dust smelting must keep the source 0.15 xp, found " + recipe.getExperience());
        helper.assertTrue(recipe.getIngredients().size() == 1 &&
                        recipe.getIngredients().get(0).test(stoneDust),
                "stone dust smelting must consume exactly one stone dust");
        helper.assertTrue(recipe.getResultItem(helper.getLevel().registryAccess()).is(calciteDust.getItem()),
                "stone dust smelting must output calcite dust");

        // The source quicklime route is reused verbatim and never duplicated: exactly one loaded
        // coke-oven recipe has 5 calcite dust -> 2 quicklime dust + 1000 mB CO2 in 200 ticks. The
        // native chemical-reactor quicklime routes are legitimate different-machine recipes.
        List<GTRecipe> quicklimeRoutes = new ArrayList<>();
        for (GTRecipe candidate : CoalTestRig.recipesOf(helper, GTRecipeTypes.COKE_OVEN_RECIPES)) {
            if (CoalTestRig.inputItem(candidate,
                    ChemicalHelper.get(TagPrefix.dust, GTMaterials.Calcite).getItem()) == 5 &&
                    CoalTestRig.outputItem(candidate,
                            ChemicalHelper.get(TagPrefix.dust, GTMaterials.Quicklime).getItem()) == 2 &&
                    CoalTestRig.outputFluid(candidate, CoalTestRig.fluid(GTMaterials.CarbonDioxide)) == 1000 &&
                    candidate.duration == 200) {
                quicklimeRoutes.add(candidate);
            }
        }
        helper.assertTrue(quicklimeRoutes.size() == 1,
                "The source 5 calcite -> 2 quicklime + 1000 CO2 route must exist exactly once, found " +
                        quicklimeRoutes.size() + ": " + quicklimeRoutes);
        helper.assertTrue(CoalTestRig.id("coke_oven/calcite_to_quicklime")
                        .equals(quicklimeRoutes.get(0).getId()),
                "The reused quicklime route must keep its audited id, found " +
                        quicklimeRoutes.get(0).getId());

        // The chemical quicklime+water route already exists in GTM; the coal chain must not remove
        // or duplicate it. Only the calcimine mixer entry is new.
        boolean quicklimeChemicalRoute = false;
        for (GTRecipe candidate : CoalTestRig.recipesOf(helper, GTRecipeTypes.CHEMICAL_RECIPES)) {
            if (CoalTestRig.inputItem(candidate,
                            ChemicalHelper.get(TagPrefix.dust, GTMaterials.Quicklime).getItem()) > 0 &&
                    CoalTestRig.inputFluid(candidate, CoalTestRig.fluid(GTMaterials.Water)) > 0) {
                quicklimeChemicalRoute = true;
                break;
            }
        }
        helper.assertTrue(quicklimeChemicalRoute,
                "GTM's native quicklime+water chemical route must stay registered untouched");
        helper.succeed();
    }

    @GameTest(template = CoalTestRig.EMPTY)
    public static void theCoalMaterialsReuseExactNativeAndUlvInstancesWithoutDuplicateIds(
            GameTestHelper helper) {
        // Exact native GTM equivalents, by identity.
        helper.assertTrue(CoalChemistryMaterials.COAL_TAR == GTMaterials.CoalTar,
                "coal tar must reuse GTMaterials.CoalTar, found " + CoalChemistryMaterials.COAL_TAR);
        helper.assertTrue(CoalChemistryMaterials.COAL_GAS == GTMaterials.CoalGas,
                "coal gas must reuse GTMaterials.CoalGas, found " + CoalChemistryMaterials.COAL_GAS);

        // The three gas mixtures already exist in the ULV fuel batch: reuse those instances, never
        // register a second material with the same addon id (that would be a fatal duplicate).
        helper.assertTrue(CoalChemistryMaterials.METHANE_RICH_GAS == UlvMaterials.METHANE_RICH_GAS,
                "methane rich gas must reuse UlvMaterials.METHANE_RICH_GAS");
        helper.assertTrue(CoalChemistryMaterials.ETHYLENE_RICH_GAS == UlvMaterials.ETHYLENE_RICH_GAS,
                "ethylene rich gas must reuse UlvMaterials.ETHYLENE_RICH_GAS");
        helper.assertTrue(CoalChemistryMaterials.SYNTHESIS_GAS == UlvMaterials.SYNTHESIS_GAS,
                "synthesis gas must reuse UlvMaterials.SYNTHESIS_GAS");

        // The five genuinely new materials are addon-owned, distinct and fluid-capable.
        Map<Material, String> newMaterials = Map.of(
                CoalChemistryMaterials.RAW_COAL_GAS, "raw_coal_gas",
                CoalChemistryMaterials.RAW_COAL_TAR, "raw_coal_tar",
                CoalChemistryMaterials.CALCIMINE, "calcimine",
                CoalChemistryMaterials.SULFURIC_WASTE_FLUID, "sulfuric_waste_fluid",
                CoalChemistryMaterials.ASPHALT, "asphalt");
        Set<ResourceLocation> ids = new HashSet<>();
        for (var entry : newMaterials.entrySet()) {
            Material material = entry.getKey();
            helper.assertTrue(material != null, "Missing coal chemistry material " + entry.getValue());
            ResourceLocation id = material.getResourceLocation();
            helper.assertTrue(GTSteamModern.MOD_ID.equals(id.getNamespace()),
                    entry.getValue() + " must live in the addon namespace, found " + id);
            helper.assertTrue(entry.getValue().equals(id.getPath()),
                    entry.getValue() + " must keep its source id path, found " + id);
            helper.assertTrue(ids.add(id), "Duplicate coal chemistry material id " + id);
            helper.assertTrue(material.getFluid(1) != null && !material.getFluid(1).isEmpty(),
                    entry.getValue() + " must expose a fluid form");
            helper.assertFalse(CoalChemistryMaterials.COAL_TAR == material ||
                            CoalChemistryMaterials.COAL_GAS == material ||
                            UlvMaterials.METHANE_RICH_GAS == material ||
                            UlvMaterials.ETHYLENE_RICH_GAS == material ||
                            UlvMaterials.SYNTHESIS_GAS == material,
                    entry.getValue() + " must be a genuinely new material, not an alias");
        }
        helper.assertTrue(!ChemicalHelper.get(TagPrefix.dust, CoalChemistryMaterials.ASPHALT).isEmpty(),
                "Asphalt must keep its source dust form");

        // No duplicate ids anywhere: each addon material id resolves to exactly one instance, and
        // none of the five new ids shadows a GTM material.
        MaterialRegistry addon = materialRegistry(helper, GTSteamModern.MOD_ID);
        Map<ResourceLocation, Integer> counts = new HashMap<>();
        for (Material material : addon.getAllMaterials()) {
            counts.merge(material.getResourceLocation(), 1, Integer::sum);
        }
        for (var entry : counts.entrySet()) {
            helper.assertTrue(entry.getValue() == 1,
                    "Duplicate material id " + entry.getKey() + " registered " + entry.getValue() + " times");
        }
        MaterialRegistry gtceu = materialRegistry(helper, "gtceu");
        for (var entry : newMaterials.entrySet()) {
            helper.assertTrue(gtceu.get(entry.getValue()) == null,
                    "The native GTM registry must not already own " + entry.getValue());
        }
        helper.succeed();
    }

    @GameTest(template = CoalTestRig.EMPTY)
    public static void theTwoNewControllersHaveTheirShapedCraftsAndRealItemForms(GameTestHelper helper) {
        var tower = ThermalMachines.HEAT_DISTILLATION_TOWER;
        var cracker = ThermalMachines.HEAT_CRACKING_UNIT;
        for (var definition : List.of(tower, cracker)) {
            String path = definition.getId().getPath();
            helper.assertTrue(definition.asStack().getItem() != net.minecraft.world.item.Items.AIR,
                    path + " must have a real item form");
            helper.assertTrue("stellar_quantum_steam".equals(definition.getId().getNamespace()),
                    path + " must keep its addon id");
        }

        // Real 1.9 source ingredients as representative stacks of the live tags and items.
        var lvCircuits = Ingredient.of(CustomTags.LV_CIRCUITS).getItems();
        helper.assertTrue(lvCircuits.length > 0, "The LV circuit tag must resolve");
        var circuit = lvCircuits[0].copyWithCount(1);
        var largeSteelPipe = ChemicalHelper.get(TagPrefix.pipeLargeFluid, GTMaterials.Steel);
        var pump = SteamItems.ULV_ELECTRIC_PUMP.asStack();
        var steelSolid = new ItemStack(GTBlocks.CASING_STEEL_SOLID.get());
        var copperSpring = ChemicalHelper.get(TagPrefix.spring, GTMaterials.Copper);

        // Source tower: CBC / FMF / CBC = four LV circuits, two large steel fluid pipes, the ULV
        // electric pump and steel solid casing.
        assertCraftMatches(helper, grid(
                        circuit, largeSteelPipe, circuit,
                        pump, steelSolid, pump,
                        circuit, largeSteelPipe, circuit),
                "heat_distillation_tower", tower.asStack());

        // Source cracker: CEC / PHP / CEC = four copper springs, two LV circuits, the ULV electric
        // pump and steel solid casing.
        assertCraftMatches(helper, grid(
                        copperSpring, pump, copperSpring,
                        circuit, steelSolid, circuit,
                        copperSpring, pump, copperSpring),
                "heat_cracking_unit", cracker.asStack());

        // The source uses a spring, not a coil: a coil corner grid must not craft the unit.
        var coil = new ItemStack(GTBlocks.COIL_CUPRONICKEL.get());
        var coilGrid = grid(
                coil, pump, coil,
                circuit, steelSolid, circuit,
                coil, pump, coil);
        var coilRecipe = helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, coilGrid, helper.getLevel());
        helper.assertTrue(coilRecipe.isEmpty() || !coilRecipe.get().getId()
                        .equals(CoalTestRig.id("shaped/heat_cracking_unit")),
                "A coil must never replace the copper spring of the heat cracking unit craft");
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

    private static MaterialRegistry materialRegistry(GameTestHelper helper, String namespace) {
        var registry = GTRegistry.REGISTERED.get(
                ResourceLocation.fromNamespaceAndPath(namespace, "material"));
        helper.assertTrue(registry instanceof MaterialRegistry,
                "Expected the " + namespace + " material registry, found " + registry);
        return (MaterialRegistry) registry;
    }

    @GameTest(template = CoalTestRig.EMPTY)
    public static void ligniteAndCoalInputsUseTheRealRegisteredItems(GameTestHelper helper) {
        helper.assertFalse(ChemicalHelper.get(TagPrefix.gem, GTMaterials.Coal).isEmpty(),
                "The coal gem item must resolve");
        helper.assertFalse(ChemicalHelper.get(TagPrefix.gem, PrimitiveLignite.LIGNITE).isEmpty(),
                "The lignite gem item must resolve");
        GTRecipe coal = CoalTestRig.recipe(helper, "heat_distillation/coal_dry_distillation");
        GTRecipe lignite = CoalTestRig.recipe(helper, "heat_distillation/lignite_dry_distillation");
        helper.assertTrue(CoalTestRig.inputItem(coal,
                        ChemicalHelper.get(TagPrefix.gem, GTMaterials.Coal).getItem()) == 8,
                "Coal dry distillation must consume eight coal");
        helper.assertTrue(CoalTestRig.inputItem(lignite,
                        ChemicalHelper.get(TagPrefix.gem, PrimitiveLignite.LIGNITE).getItem()) == 8,
                "Lignite dry distillation must consume eight lignite");
        helper.succeed();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
