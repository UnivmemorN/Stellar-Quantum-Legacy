package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import dev.stellarquantum.steam.EvaporationBlocks;
import dev.stellarquantum.steam.EvaporationLavaRecipes;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.SteamMachines;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Exact laws of the three new recipe maps: the native-HU evaporation pond and heat lava furnace
 * maps (HU/t and declared temperature, never EU) and the electrical steam lava donor map.
 *
 * <p>The four native laws are read from the real recipe manager, not rebuilt in the test: the pond
 * entry consumes 2000 mB salt water for four identical 50% / tier-boost 500 salt entries in one
 * 200 t, 30 HU/t, 573 K batch; the three lava entries consume exactly one item for 1000 mB lava at
 * 10 HU/t and 473 K in 1000/1200/1200 ticks. The steam lava map keeps EU 1 and the source
 * durations before the steam machine's own SteamProcessing conversion.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EvaporationLavaRecipeTest {

    private EvaporationLavaRecipeTest() {}

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theEvaporationPondLawIsExact(GameTestHelper helper) {
        GTRecipe recipe = EvaporationLavaTestRig.recipe(helper, "heat_evaporation/salt_water_to_salt");
        EvaporationLavaTestRig.assertLaw(helper, recipe, recipe.getId().toString(), 200, 30L, 573);

        helper.assertTrue(CoalTestRig.inputFluid(recipe, EvaporationLavaTestRig.SALT_WATER) == 2000,
                "salt_water_to_salt must consume 2000 mB salt water, found " +
                        CoalTestRig.inputFluid(recipe, EvaporationLavaTestRig.SALT_WATER));
        helper.assertTrue(recipe.getOutputContents(ItemRecipeCapability.CAP).size() == 4,
                "salt_water_to_salt must keep four separate salt chance entries, found " +
                        recipe.getOutputContents(ItemRecipeCapability.CAP).size());
        List<com.gregtechceu.gtceu.api.recipe.content.Content> salt =
                EvaporationLavaTestRig.contents(recipe, EvaporationLavaTestRig.SALT);
        helper.assertTrue(salt.size() == 4,
                "All four output entries must be salt dust, found " + salt.size());
        for (var content : salt) {
            helper.assertTrue(content.chance == 5000 && content.maxChance == 10000 &&
                            content.tierChanceBoost == 500,
                    "Each salt entry must stay 5000/10000 with tier boost 500, found " +
                            EvaporationLavaTestRig.describe(content));
            helper.assertTrue(ItemRecipeCapability.CAP.of(content.content).getItems()[0].getCount() == 1,
                    "Each salt entry must be one salt dust");
        }
        helper.assertTrue(recipe.getOutputContents(com.gregtechceu.gtceu.api.capability.recipe
                        .FluidRecipeCapability.CAP).isEmpty(),
                "salt_water_to_salt must not output a fluid");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theThreeHeatLavaLawsAreExact(GameTestHelper helper) {
        Item stoneDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Stone).getItem();

        GTRecipe dust = EvaporationLavaTestRig.recipe(helper, "heat_lava_furnace/stone_dust_to_lava");
        EvaporationLavaTestRig.assertLaw(helper, dust, "stellar_quantum_steam:heat_lava_furnace/stone_dust_to_lava",
                1000, 10L, 473);
        assertOneItemToLava(helper, dust, stoneDust, "stone_dust_to_lava");

        GTRecipe cobble = EvaporationLavaTestRig.recipe(helper, "heat_lava_furnace/cobblestone_to_lava");
        EvaporationLavaTestRig.assertLaw(helper, cobble,
                "stellar_quantum_steam:heat_lava_furnace/cobblestone_to_lava", 1200, 10L, 473);
        assertOneItemToLava(helper, cobble, Items.COBBLESTONE, "cobblestone_to_lava");

        GTRecipe stone = EvaporationLavaTestRig.recipe(helper, "heat_lava_furnace/stone_to_lava");
        EvaporationLavaTestRig.assertLaw(helper, stone,
                "stellar_quantum_steam:heat_lava_furnace/stone_to_lava", 1200, 10L, 473);
        assertOneItemToLava(helper, stone, Items.STONE, "stone_to_lava");
        helper.succeed();
    }

    private static void assertOneItemToLava(GameTestHelper helper, GTRecipe recipe, Item input,
                                            String label) {
        helper.assertTrue(CoalTestRig.inputItem(recipe, input) == 1,
                label + " must consume exactly one " + input);
        helper.assertTrue(recipe.getInputContents(ItemRecipeCapability.CAP).size() == 1 &&
                        recipe.getInputContents(com.gregtechceu.gtceu.api.capability.recipe
                                .FluidRecipeCapability.CAP).isEmpty(),
                label + " must have exactly one item input and no fluid input");
        helper.assertTrue(CoalTestRig.outputFluid(recipe, EvaporationLavaTestRig.LAVA) == 1000,
                label + " must output exactly 1000 mB lava");
        helper.assertTrue(recipe.getOutputContents(ItemRecipeCapability.CAP).isEmpty(),
                label + " must not output an item");
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theSteamLavaDonorMapKeepsTheThreeElectricalRecipes(GameTestHelper helper) {
        List<GTRecipe> recipes = EvaporationLavaTestRig.recipesOf(helper,
                EvaporationLavaRecipes.STEAM_LAVA_RECIPES);
        helper.assertTrue(recipes.size() == 3,
                "The steam lava donor map must expose exactly three recipes, found " + recipes.size());
        assertSteamRaw(helper, recipes, Items.COBBLESTONE, 1200);
        assertSteamRaw(helper, recipes, Items.STONE, 1200);
        assertSteamRaw(helper, recipes,
                ChemicalHelper.get(TagPrefix.dust, GTMaterials.Stone).getItem(), 1000);
        helper.succeed();
    }

    private static void assertSteamRaw(GameTestHelper helper, List<GTRecipe> recipes, Item input,
                                       int duration) {
        GTRecipe found = null;
        for (GTRecipe recipe : recipes) {
            if (CoalTestRig.inputItem(recipe, input) == 1) found = recipe;
        }
        helper.assertTrue(found != null, "The steam lava donor map must contain the " + input + " recipe");
        helper.assertTrue(found.duration == duration,
                input + " steam donor recipe must keep " + duration + " ticks, found " + found.duration);
        helper.assertTrue(found.getInputEUt().getTotalEU() == 1L,
                input + " steam donor recipe must declare exactly EU 1, found " +
                        found.getInputEUt().getTotalEU());
        helper.assertTrue(CoalTestRig.heatInputOf(found) == 0L,
                input + " steam donor recipe must declare no HU/t");
        helper.assertTrue(CoalTestRig.temperatureCondition(found) == null,
                input + " steam donor recipe must declare no temperature condition");
        helper.assertTrue(CoalTestRig.outputFluid(found, EvaporationLavaTestRig.LAVA) == 1000,
                input + " steam donor recipe must output 1000 mB lava");
        helper.assertTrue(found.getInputContents(com.gregtechceu.gtceu.api.capability.recipe
                        .FluidRecipeCapability.CAP).isEmpty(),
                input + " steam donor recipe must not consume a fluid input");
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theSaltChanceEntriesAreManagerImmutable(GameTestHelper helper) {
        GTRecipe first = EvaporationLavaTestRig.recipe(helper, "heat_evaporation/salt_water_to_salt");
        GTRecipe second = EvaporationLavaTestRig.recipe(helper, "heat_evaporation/salt_water_to_salt");
        helper.assertTrue(first == second,
                "The recipe manager must hand out one immutable salt-water recipe instance");
        for (var content : EvaporationLavaTestRig.contents(first, EvaporationLavaTestRig.SALT)) {
            helper.assertTrue(content.chance == 5000 && content.maxChance == 10000 &&
                            content.tierChanceBoost == 500,
                    "Reading the law must never mutate a manager entry, found " +
                            EvaporationLavaTestRig.describe(content));
        }
        helper.assertTrue(first.getOutputContents(ItemRecipeCapability.CAP).size() == 4,
                "No consumer may collapse the four identical entries");
        // A separate manager lookup by type repeats the same immutable contents.
        var typed = EvaporationLavaTestRig.recipesOf(helper, EvaporationLavaRecipes.HEAT_EVAPORATION_RECIPES);
        helper.assertTrue(typed.size() == 1, "The evaporation map must hold exactly one law, found " + typed);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void survivalCraftsAllThreeControllersAndUsesTheCraftedSteamDonor(GameTestHelper helper) {
        var lvCircuits = Ingredient.of(CustomTags.LV_CIRCUITS).getItems();
        helper.assertTrue(lvCircuits.length > 0, "The LV circuit tag must resolve");
        ItemStack circuit = lvCircuits[0].copyWithCount(1);
        helper.assertFalse(circuit.isEmpty(), "The LV circuit stack must not be empty");

        ItemStack bronzeBricks = new ItemStack(GTBlocks.CASING_BRONZE_BRICKS.get());
        ItemStack piston = SteamItems.ULV_ELECTRIC_PISTON.asStack();
        ItemStack motor = SteamItems.ULV_ELECTRIC_MOTOR.asStack();
        ItemStack steamFurnace = GTMachines.STEAM_FURNACE.right().asStack();

        // GPG / CFC / GPG: four ULV pistons, two ULV motors, two bronze brick casings and the
        // native GT steel steam furnace as the controller donor.
        ItemStack craftedSteamDonor = assertSurvivalControllerCraft(helper, "steam_lava_furnace",
                SteamMachines.STEAM_LAVA_FURNACE.asStack(),
                piston, motor, piston,
                bronzeBricks, steamFurnace, bronzeBricks,
                piston, motor, piston);

        ItemStack steelCasing = new ItemStack(GTBlocks.CASING_STEEL_SOLID.get());
        ItemStack copperSpring = ChemicalHelper.get(TagPrefix.spring, GTMaterials.Copper);

        // CGC / FMF / CGC: the heat lava furnace must use the item stack the real recipe manager
        // just produced as its centre donor, not a freshly constructed one.
        ItemStack craftedHeatLava = assertSurvivalControllerCraft(helper, "heat_lava_furnace",
                ThermalMachines.HEAT_LAVA_FURNACE.asStack(),
                steelCasing, circuit, steelCasing,
                copperSpring, craftedSteamDonor, copperSpring,
                steelCasing, circuit, steelCasing);

        ItemStack steelFrame = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Steel);
        ItemStack quadCopperWire = ChemicalHelper.get(TagPrefix.wireGtQuadruple, GTMaterials.Copper);

        // CGC / FMF / CGC: four steel casings, two LV circuits, two steel frames and one
        // quadruple copper wire as the pond donor.
        assertSurvivalControllerCraft(helper, "heat_evaporation_pond",
                ThermalMachines.HEAT_EVAPORATION_POND.asStack(),
                steelCasing, circuit, steelCasing,
                steelFrame, quadCopperWire, steelFrame,
                steelCasing, circuit, steelCasing);

        helper.assertTrue(craftedSteamDonor.is(SteamMachines.STEAM_LAVA_FURNACE.asStack().getItem()),
                "The steam lava craft must output the steam lava furnace donor, got " + craftedSteamDonor);
        helper.assertTrue(craftedHeatLava.is(ThermalMachines.HEAT_LAVA_FURNACE.asStack().getItem()),
                "The heat lava craft must output the heat lava furnace, got " + craftedHeatLava);
        helper.succeed();
    }

    private static ItemStack assertSurvivalControllerCraft(GameTestHelper helper, String path,
                                                            ItemStack expected, ItemStack... ingredients) {
        var grid = SteamCraftingTest.grid();
        SteamCraftingTest.fill(grid, ingredients);
        var found = helper.getLevel().getRecipeManager().getRecipeFor(
                RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(), "Missing real survival craft for " + path);
        var recipe = found.orElseThrow();
        ResourceLocation expectedId = ResourceLocation.fromNamespaceAndPath(
                dev.stellarquantum.steam.GTSteamModern.MOD_ID, "shaped/" + path);
        helper.assertTrue(expectedId.equals(recipe.getId()),
                "Expected the shaped recipe " + expectedId + " for " + path + ", found " + recipe.getId());
        ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(expected.getItem()) && result.getCount() == 1,
                "The survival craft of " + path + " must output exactly one " + expected.getItem() +
                        ", got " + result);
        var remaining = recipe.getRemainingItems(grid);
        for (int slot = 0; slot < remaining.size(); slot++) {
            helper.assertTrue(remaining.get(slot).isEmpty(),
                    "The " + path + " survival craft must consume slot " + slot + ", leftover " +
                            remaining.get(slot));
        }
        return result;
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void dirtBedCraftAndMixerLawKeepExactInputs(GameTestHelper helper) {
        ItemStack stoneDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Stone);
        ItemStack siliconDioxide = ChemicalHelper.get(TagPrefix.dust, GTMaterials.SiliconDioxide);
        ItemStack bed = EvaporationBlocks.DIRT_EVAPORATION_BED.asStack();
        helper.assertFalse(stoneDust.isEmpty() || siliconDioxide.isEmpty() || bed.isEmpty(),
                "The evaporation bed ingredients and output must be registered");

        // " S " / "IDI" / " S ": stone dust above and below, silicon dioxide on the sides.
        var grid = SteamCraftingTest.grid();
        grid.setItem(1, stoneDust.copy());
        grid.setItem(3, siliconDioxide.copy());
        grid.setItem(4, new ItemStack(Items.DIRT));
        grid.setItem(5, siliconDioxide.copy());
        grid.setItem(7, stoneDust.copy());
        var found = helper.getLevel().getRecipeManager().getRecipeFor(
                RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(), "Missing the shaped evaporation bed craft");
        var shaped = found.orElseThrow();
        ResourceLocation expectedId = ResourceLocation.fromNamespaceAndPath(
                dev.stellarquantum.steam.GTSteamModern.MOD_ID, "shaped/evaporation_bed_dirt");
        helper.assertTrue(expectedId.equals(shaped.getId()),
                "Expected the shaped evaporation bed recipe, found " + shaped.getId());
        ItemStack crafted = shaped.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(crafted.is(bed.getItem()) && crafted.getCount() == 1,
                "The dirt bed craft must output exactly one evaporation bed, got " + crafted);
        var remaining = shaped.getRemainingItems(grid);
        for (int slot = 0; slot < remaining.size(); slot++) {
            helper.assertTrue(remaining.get(slot).isEmpty(),
                    "The dirt bed craft must consume slot " + slot + ", leftover " + remaining.get(slot));
        }

        // Read the real loaded mixer law, never a builder mirror. The three consumed ingredients
        // are one dirt, two stone dust and two silicon dioxide dust; circuit 5 is a catalyst.
        GTRecipe mixer = CoalTestRig.recipe(helper, "mixer/evaporation_bed_dirt_mixer");
        helper.assertTrue(mixer.getType() == GTRecipeTypes.MIXER_RECIPES,
                "mixer/evaporation_bed_dirt_mixer must be a mixer recipe, found " + mixer.getType());
        helper.assertTrue(mixer.duration == 200 && mixer.getInputEUt().getTotalEU() == 7,
                "mixer/evaporation_bed_dirt_mixer must take 200 ticks at 7 EU/t, found " +
                        mixer.duration + " ticks / " + mixer.getInputEUt().getTotalEU() + " EU/t");
        helper.assertTrue(CoalTestRig.inputItem(mixer, Items.DIRT) == 1,
                "mixer/evaporation_bed_dirt_mixer must consume exactly one dirt");
        helper.assertTrue(CoalTestRig.inputItem(mixer, stoneDust.getItem()) == 2,
                "mixer/evaporation_bed_dirt_mixer must consume exactly two stone dust, found " +
                        CoalTestRig.inputItem(mixer, stoneDust.getItem()));
        helper.assertTrue(CoalTestRig.inputItem(mixer, siliconDioxide.getItem()) == 2,
                "mixer/evaporation_bed_dirt_mixer must consume exactly two silicon dioxide dust, found " +
                        CoalTestRig.inputItem(mixer, siliconDioxide.getItem()));
        helper.assertTrue(mixer.getInputContents(ItemRecipeCapability.CAP).size() == 4,
                "mixer/evaporation_bed_dirt_mixer must declare exactly four item inputs, found " +
                        mixer.getInputContents(ItemRecipeCapability.CAP).size());
        helper.assertTrue(CoalTestRig.outputItem(mixer, bed.getItem()) == 1,
                "mixer/evaporation_bed_dirt_mixer must output exactly one evaporation bed, found " +
                        CoalTestRig.outputItem(mixer, bed.getItem()));
        helper.assertTrue(mixer.getOutputContents(ItemRecipeCapability.CAP).size() == 1,
                "mixer/evaporation_bed_dirt_mixer must declare exactly one item output, found " +
                        mixer.getOutputContents(ItemRecipeCapability.CAP).size());
        helper.assertTrue(mixer.getInputContents(FluidRecipeCapability.CAP).isEmpty() &&
                        mixer.getOutputContents(FluidRecipeCapability.CAP).isEmpty(),
                "mixer/evaporation_bed_dirt_mixer must use no fluid input or output");

        int catalysts = 0;
        for (Content content : mixer.getInputContents(ItemRecipeCapability.CAP)) {
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.content);
            ItemStack[] items = ingredient.getItems();
            if (items.length == 1 && IntCircuitBehaviour.isIntegratedCircuit(items[0])) {
                helper.assertTrue(IntCircuitBehaviour.getCircuitConfiguration(items[0]) == 5,
                        "The mixer catalyst must stay circuit 5, found " +
                                IntCircuitBehaviour.getCircuitConfiguration(items[0]));
                helper.assertTrue(content.chance == 0,
                        "The circuit 5 catalyst must stay non-consumed, found chance " + content.chance);
                catalysts++;
            }
        }
        helper.assertTrue(catalysts == 1,
                "mixer/evaporation_bed_dirt_mixer must declare exactly one circuit-5 catalyst, found " +
                        catalysts);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void newControllerTooltipsDoNotDuplicateDescriptions(GameTestHelper helper) {
        String startupKey = "stellar_quantum_steam.machine.heat.startup_hint";
        String startup = Component.translatable(startupKey).getString();
        helper.assertFalse(startup.equals(startupKey), "Missing translation " + startupKey);

        var heatControllers = List.of(
                ThermalMachines.HEAT_LAVA_FURNACE,
                ThermalMachines.HEAT_EVAPORATION_POND);
        var controllers = List.of(
                ThermalMachines.HEAT_LAVA_FURNACE,
                ThermalMachines.HEAT_EVAPORATION_POND,
                SteamMachines.STEAM_LAVA_FURNACE);
        for (var definition : controllers) {
            String path = definition.getId().getPath();
            String key = "stellar_quantum_steam.machine." + path + ".tooltip";
            String description = Component.translatable(key).getString();
            helper.assertFalse(description.equals(key), "Missing translation " + key);
            for (TooltipFlag flag : new TooltipFlag[] { TooltipFlag.NORMAL, TooltipFlag.ADVANCED }) {
                var lines = definition.asStack().getTooltipLines(null, flag).stream()
                        .map(Component::getString).toList();
                long descriptions = lines.stream().filter(description::equals).count();
                helper.assertTrue(descriptions == 1L,
                        "Expected exactly one " + path + " description with " + flag + ", found " +
                                descriptions);
                // Both heat controllers inherit the shared preheat hint; the electrical steam lava
                // controller has no such expectation.
                if (heatControllers.contains(definition)) {
                    long hints = lines.stream().filter(startup::equals).count();
                    helper.assertTrue(hints == 1L,
                            "Expected exactly one shared startup hint on " + path + " with " + flag +
                                    ", found " + hints);
                }
            }
        }
        helper.succeed();
    }
}
