package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.data.recipe.CustomTags;
import dev.stellarquantum.steam.HeatUtilityBlocks;
import dev.stellarquantum.steam.SteamUtilities;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Survival-access validation of the twenty-six workbench recipes approved for the heat chain.
 *
 * <p>The twenty-six registered targets are:</p>
 * <ul>
 *     <li>eighteen heat ports: ULV, LV, MV, HV, EV, IV, LuV, ZPM and UV, each with an input and
 *     an output hatch ({@code <tier>_heat_input_hatch} / {@code <tier>_heat_output_hatch});</li>
 *     <li>{@code heat_steam_boiler}, {@code heat_radiator}, {@code heat_fluid_drill},
 *     {@code basic_serpentine}, {@code steam_water_pump}, {@code scalable_storage};</li>
 *     <li>{@code combustion_combustor} and {@code extreme_combustion_combustor}, resolved through
 *     the item registry because their controller registration belongs to a different worker.</li>
 * </ul>
 *
 * <p>Every assertion is derived from the live server {@link net.minecraft.world.item.crafting.RecipeManager}
 * and the registered item, never from a recipe JSON file. Each target must have exactly one
 * workbench recipe; a grid built from that recipe's own ingredients must match through
 * {@link CraftingRecipe#matches} and {@link net.minecraft.world.item.crafting.RecipeManager#getRecipeFor},
 * must match no second recipe, and must assemble exactly the intended item. Removing any required
 * ingredient must make the intended item unobtainable. The four large combustors registered by the
 * separate four-recipe work are only used as real upstream inputs here, never re-tested as our
 * own targets.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SurvivalAccessRecipesTest {

    private static final String MOD_ID = "stellar_quantum_steam";

    /** GTValues.VN lower-cased; index 0 is ULV and index 8 is UV. */
    private static final String[] PORT_TIERS = { "ulv", "lv", "mv", "hv", "ev", "iv", "luv", "zpm", "uv" };

    private static final String[] CONTROLLER_PATHS = {
            "heat_steam_boiler", "heat_radiator", "heat_fluid_drill", "basic_serpentine",
            "steam_water_pump", "scalable_storage", "combustion_combustor",
            "extreme_combustion_combustor"
    };

    /** The four large combustors are registered with their recipes by the separate work. */
    private static final String[] LARGE_COMBUSTOR_PATHS = {
            "large_bronze_combustor", "large_steel_combustor",
            "large_titanium_combustor", "large_tungstensteel_combustor"
    };

    // ---------------------------------------------------------------------------------------------
    // Registry identity: the twenty-six targets are exactly the registered items we expect.
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void allTwentySixTargetsAreTheExpectedRegisteredItems(GameTestHelper helper) {
        for (int tier = 0; tier < PORT_TIERS.length; tier++) {
            var input = ThermalMachines.HEAT_INPUT_HATCH[tier];
            var output = ThermalMachines.HEAT_OUTPUT_HATCH[tier];
            helper.assertTrue(input != null && output != null,
                    "Heat port definition for tier " + tier + " must be registered");
            helper.assertTrue(input.getTier() == tier && output.getTier() == tier,
                    "Heat port definitions must keep tier " + tier);
            assertRegisteredId(helper, input.asStack().getItem(), PORT_TIERS[tier] + "_heat_input_hatch");
            assertRegisteredId(helper, output.asStack().getItem(), PORT_TIERS[tier] + "_heat_output_hatch");
        }
        assertRegisteredId(helper, ThermalMachines.HEAT_STEAM_BOILER.asStack().getItem(), "heat_steam_boiler");
        assertRegisteredId(helper, ThermalMachines.HEAT_RADIATOR.asStack().getItem(), "heat_radiator");
        assertRegisteredId(helper, ThermalMachines.HEAT_FLUID_DRILL.asStack().getItem(), "heat_fluid_drill");
        helper.assertTrue(HeatUtilityBlocks.BASIC_SERPENTINE.get().asItem() ==
                        registeredItem(helper, "basic_serpentine"),
                "basic_serpentine must be the registered serpentine block item");
        assertRegisteredId(helper, SteamUtilities.STEAM_WATER_PUMP.asStack().getItem(), "steam_water_pump");
        assertRegisteredId(helper, SteamUtilities.SCALABLE_STORAGE.asStack().getItem(), "scalable_storage");
        // The two fuel engines are owned by the combustor registration; resolve them by id.
        registeredItem(helper, "combustion_combustor");
        registeredItem(helper, "extreme_combustion_combustor");

        Map<String, Item> targets = targetItems(helper);
        helper.assertTrue(targets.size() == 26, "Expected exactly 26 survival recipe targets, found " + targets.size());
        helper.assertTrue(new HashSet<>(targets.values()).size() == 26,
                "The 26 survival targets must be 26 distinct registered items");
        helper.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // The core invariant: one recipe per target, a real valid grid, exactly the intended result.
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void allTwentySixRecipesMatchCraftAndRejectMissingIngredients(GameTestHelper helper) {
        Map<String, Item> targets = targetItems(helper);
        for (Map.Entry<String, Item> entry : targets.entrySet()) {
            String path = entry.getKey();
            Item expected = entry.getValue();

            CraftingRecipe recipe = singleRecipeFor(helper, expected, path);
            TransientCraftingContainer grid = buildGrid(helper, recipe,
                    (ingredient, context) -> representative(helper, ingredient, context), path);
            assertCraft(helper, grid, recipe, expected, path);

            // The crafting preview must not have consumed or changed the ingredients.
            for (int slot = 0; slot < grid.getContainerSize(); slot++) {
                ItemStack stack = grid.getItem(slot);
                helper.assertTrue(stack.isEmpty() || stack.getCount() == 1,
                        path + " preview must leave ingredient " + slot + " at count 1, found " + stack);
            }

            // Missing ingredient: the intended item must become unobtainable.
            String removed = removeOneRequiredIngredient(helper, grid);
            helper.assertFalse(recipe.matches(grid, helper.getLevel()),
                    path + " must not match after removing " + removed + " from its own valid grid");
            for (CraftingRecipe candidate : craftingRecipes(helper)) {
                if (!candidate.matches(grid, helper.getLevel())) continue;
                ItemStack output = candidate.getResultItem(helper.getLevel().registryAccess());
                helper.assertFalse(output.is(expected),
                        "Removing " + removed + " still let " + candidate.getId() + " craft " + path);
            }
        }
        helper.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // Warehouse reproduction: the upstream ChC / CHC / CwC layout with six ULV casings.
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void warehouseRecipeUsesSixUlvCasingsChestAndReusableTools(GameTestHelper helper) {
        Item storage = registeredItem(helper, "scalable_storage");
        Item casing = itemById(helper, "gtceu:ulv_machine_casing");
        Item hammer = firstTool(helper, CustomTags.CRAFTING_HAMMERS, "crafting hammer");
        Item wrench = firstTool(helper, CustomTags.CRAFTING_WRENCHES, "crafting wrench");
        helper.assertFalse(hammer == wrench, "The hammer and wrench must be two distinct tool items");

        // Literal upstream bill of materials: C h C / C H C / C w C with C = ULV machine casing,
        // H = vanilla chest, h = crafting hammer and w = crafting wrench.
        TransientCraftingContainer grid = warehouseGrid(casing, hammer, wrench);
        CraftingRecipe recipe = singleRecipeFor(helper, storage, "scalable_storage");
        helper.assertTrue(recipe.matches(grid, helper.getLevel()),
                "The literal six-casing warehouse grid must match the scalable storage recipe");
        assertCraft(helper, grid, recipe, storage, "scalable_storage");

        long casingSlots = recipe.getIngredients().stream()
                .filter(ingredient -> ingredient.test(new ItemStack(casing)))
                .count();
        helper.assertTrue(casingSlots == 6,
                "The warehouse recipe must use exactly six ULV machine casings, found " + casingSlots);
        helper.assertTrue(recipe.getIngredients().stream()
                        .filter(ingredient -> ingredient.test(new ItemStack(Items.CHEST)))
                        .count() == 1,
                "The warehouse recipe must use exactly one vanilla chest");

        // Hammer and wrench are reusable: they come back, the six casings and chest are consumed.
        var remaining = recipe.getRemainingItems(grid);
        helper.assertTrue(remaining.size() == 9, "The warehouse recipe must return nine remainder slots");
        helper.assertTrue(remaining.get(1).is(hammer) && remaining.get(1).getCount() == 1,
                "The warehouse recipe must return the hammer in slot 1, found " + remaining.get(1));
        helper.assertTrue(remaining.get(7).is(wrench) && remaining.get(7).getCount() == 1,
                "The warehouse recipe must return the wrench in slot 7, found " + remaining.get(7));
        for (int slot : new int[] { 0, 2, 3, 4, 5, 6, 8 }) {
            helper.assertTrue(remaining.get(slot).isEmpty(),
                    "The warehouse recipe must consume slot " + slot + ", leftover " + remaining.get(slot));
        }

        // Negative 1: a barrel cannot replace the chest.
        TransientCraftingContainer barrel = warehouseGrid(casing, hammer, wrench);
        barrel.setItem(4, new ItemStack(Items.BARREL));
        assertDoesNotCraft(helper, barrel, storage, "A barrel cannot replace the warehouse chest");

        // Negative 2: five casings are not enough.
        TransientCraftingContainer fiveCasings = warehouseGrid(casing, hammer, wrench);
        fiveCasings.setItem(8, ItemStack.EMPTY);
        assertDoesNotCraft(helper, fiveCasings, storage, "Five ULV casings cannot craft the warehouse");

        // Negative 3: a plain stick cannot replace the hammer.
        TransientCraftingContainer stickHammer = warehouseGrid(casing, hammer, wrench);
        stickHammer.setItem(1, new ItemStack(Items.STICK));
        assertDoesNotCraft(helper, stickHammer, storage, "A stick cannot replace the crafting hammer");

        // Negative 4: a plain stick cannot replace the wrench.
        TransientCraftingContainer stickWrench = warehouseGrid(casing, hammer, wrench);
        stickWrench.setItem(7, new ItemStack(Items.STICK));
        assertDoesNotCraft(helper, stickWrench, storage, "A stick cannot replace the crafting wrench");

        // Negative 5: the upstream casing is the ULV casing, not a neighbouring tier casing.
        TransientCraftingContainer lvCasing = warehouseGrid(casing, hammer, wrench);
        lvCasing.setItem(0, new ItemStack(itemById(helper, "gtceu:lv_machine_casing")));
        assertDoesNotCraft(helper, lvCasing, storage, "An LV casing cannot replace a ULV casing");

        helper.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // Direction and tier: all eighteen ports are distinct and their recipes stay separated.
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void heatPortRecipesDistinguishDirectionAndTier(GameTestHelper helper) {
        Set<Item> seen = new HashSet<>();
        for (int tier = 0; tier < PORT_TIERS.length; tier++) {
            Item input = ThermalMachines.HEAT_INPUT_HATCH[tier].asStack().getItem();
            Item output = ThermalMachines.HEAT_OUTPUT_HATCH[tier].asStack().getItem();
            helper.assertFalse(input == output,
                    PORT_TIERS[tier] + " input and output hatches must be different items");
            helper.assertTrue(seen.add(input) && seen.add(output),
                    "Every heat port item must be unique, duplicate at " + PORT_TIERS[tier]);
            assertPortDirection(helper, tier, false, input, output);
            assertPortDirection(helper, tier, true, output, input);

            // The two directions of one tier share the tier plate material but differ in the
            // direction-specific parts (circuit versus cable, wrench versus hammer).
            CraftingRecipe inputRecipe = singleRecipeFor(helper, input,
                    PORT_TIERS[tier] + "_heat_input_hatch");
            CraftingRecipe outputRecipe = singleRecipeFor(helper, output,
                    PORT_TIERS[tier] + "_heat_output_hatch");
            Set<String> inputPlates = platePaths(inputRecipe);
            helper.assertTrue(inputPlates.size() == 1,
                    PORT_TIERS[tier] + " input port must use exactly one plate material, found " + inputPlates);
            helper.assertTrue(inputPlates.equals(platePaths(outputRecipe)),
                    PORT_TIERS[tier] + " input and output ports must use the same tier plate, found " +
                            inputPlates + " versus " + platePaths(outputRecipe));
        }
        helper.assertTrue(seen.size() == 18, "Expected eighteen distinct heat port items, found " + seen.size());
        helper.succeed();
    }

    private static void assertPortDirection(GameTestHelper helper, int tier, boolean output,
                                            Item expected, Item opposite) {
        String tierName = PORT_TIERS[tier];
        String path = tierName + (output ? "_heat_output_hatch" : "_heat_input_hatch");
        CraftingRecipe recipe = singleRecipeFor(helper, expected, path);
        TransientCraftingContainer grid = buildGrid(helper, recipe,
                (ingredient, context) -> representative(helper, ingredient, context), path);
        assertCraft(helper, grid, recipe, expected, path);

        String oppositePath = tierName + (output ? "_heat_input_hatch" : "_heat_output_hatch");
        CraftingRecipe oppositeRecipe = singleRecipeFor(helper, opposite, oppositePath);
        helper.assertFalse(oppositeRecipe.matches(grid, helper.getLevel()),
                path + " grid must not satisfy the opposite-direction recipe " + oppositePath);
        helper.assertFalse(oppositeRecipe.assemble(grid, helper.getLevel().registryAccess()).is(expected),
                path + " must never assemble the opposite-direction item");

        // Tier progression without a circular dependency: each tier asks for its own GTM casing.
        Item ownCasing = itemById(helper, "gtceu:" + tierName + "_machine_casing");
        long ownCasingSlots = recipe.getIngredients().stream()
                .filter(ingredient -> ingredient.test(new ItemStack(ownCasing)))
                .count();
        helper.assertTrue(ownCasingSlots > 0,
                path + " must use the tier-matched GTM casing " + ForgeRegistries.ITEMS.getKey(ownCasing));
        if (tier + 1 < PORT_TIERS.length) {
            Item nextCasing = itemById(helper, "gtceu:" + PORT_TIERS[tier + 1] + "_machine_casing");
            long nextCasingSlots = recipe.getIngredients().stream()
                    .filter(ingredient -> ingredient.test(new ItemStack(nextCasing)))
                    .count();
            helper.assertTrue(nextCasingSlots == 0,
                    path + " must not use the " + PORT_TIERS[tier + 1] + " casing of the next tier");
        }

        // Direction-specific conventional parts taken from the landed matrix: the input hatch is
        // the circuit/wrench side, the output hatch is the cable/hammer side.
        if (output) {
            helper.assertFalse(acceptsWholeTag(helper, recipe, CustomTags.CIRCUITS_ARRAY[tier]),
                    path + " must not consume a circuit; the circuit belongs to the input port");
            helper.assertTrue(hasSingleCable(recipe), path + " must use one tier single cable");
            helper.assertTrue(acceptsWholeTag(helper, recipe, CustomTags.CRAFTING_HAMMERS),
                    path + " must use the crafting hammer tag");
            helper.assertFalse(acceptsWholeTag(helper, recipe, CustomTags.CRAFTING_WRENCHES),
                    path + " must not use the crafting wrench tag of the input port");
        } else {
            var circuitTag = inputCircuitTag(tier);
            helper.assertTrue(acceptsWholeTag(helper, recipe, circuitTag),
                    path + " must consume the permanent input circuit tag " + circuitTag.location());
            helper.assertFalse(hasSingleCable(recipe),
                    path + " must not use a single cable; the cable belongs to the output port");
            helper.assertTrue(acceptsWholeTag(helper, recipe, CustomTags.CRAFTING_WRENCHES),
                    path + " must use the crafting wrench tag");
            helper.assertFalse(acceptsWholeTag(helper, recipe, CustomTags.CRAFTING_HAMMERS),
                    path + " must not use the crafting hammer tag of the output port");
        }
    }

    /**
     * The permanent replacement moves the LV input hatch to ULV circuits and the MV input hatch to
     * LV circuits; ULV and HV+ keep their own tier tag.
     */
    private static net.minecraft.tags.TagKey<Item> inputCircuitTag(int tier) {
        int circuitTier = (tier == 1 || tier == 2) ? tier - 1 : tier;
        return CustomTags.CIRCUITS_ARRAY[circuitTier];
    }

    private static boolean acceptsWholeTag(GameTestHelper helper, CraftingRecipe recipe,
                                           net.minecraft.tags.TagKey<Item> tag) {
        ItemStack[] tagItems = Ingredient.of(tag).getItems();
        if (tagItems.length == 0) return false;
        for (Ingredient ingredient : recipe.getIngredients()) {
            boolean all = true;
            for (ItemStack tagItem : tagItems) {
                if (!ingredient.test(tagItem)) {
                    all = false;
                    break;
                }
            }
            if (all) return true;
        }
        return false;
    }

    private static boolean hasSingleCable(CraftingRecipe recipe) {
        for (Ingredient ingredient : recipe.getIngredients()) {
            ItemStack[] items = ingredient.getItems();
            if (items.length == 0) continue;
            boolean allCables = true;
            for (ItemStack item : items) {
                ResourceLocation key = ForgeRegistries.ITEMS.getKey(item.getItem());
                if (key == null || !key.getPath().endsWith("_single_cable")) {
                    allCables = false;
                    break;
                }
            }
            if (allCables) return true;
        }
        return false;
    }

    private static Set<String> platePaths(CraftingRecipe recipe) {
        Set<String> paths = new HashSet<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
            for (ItemStack item : ingredient.getItems()) {
                ResourceLocation key = ForgeRegistries.ITEMS.getKey(item.getItem());
                if (key != null && key.getPath().endsWith("_plate")) paths.add(key.getPath());
            }
        }
        return paths;
    }

    // ---------------------------------------------------------------------------------------------
    // Bootstrap: ULV and LV ports are craftable and no port depends on another heat port.
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void ulvAndLvPortsBootstrapFromEarlyMaterialsWithoutHeatMachines(GameTestHelper helper) {
        Map<String, Item> targets = targetItems(helper);
        Set<Item> heatItems = new HashSet<>(targets.values());

        for (int tier = 0; tier <= 1; tier++) {
            for (boolean output : new boolean[] { false, true }) {
                String path = PORT_TIERS[tier] + (output ? "_heat_output_hatch" : "_heat_input_hatch");
                Item expected = (output ? ThermalMachines.HEAT_OUTPUT_HATCH : ThermalMachines.HEAT_INPUT_HATCH)[tier]
                        .asStack().getItem();
                CraftingRecipe recipe = singleRecipeFor(helper, expected, path);
                TransientCraftingContainer grid = buildGrid(helper, recipe,
                        (ingredient, context) -> representative(helper, ingredient, context), path);
                assertCraft(helper, grid, recipe, expected, path);

                for (int slot = 0; slot < grid.getContainerSize(); slot++) {
                    ItemStack ingredient = grid.getItem(slot);
                    if (ingredient.isEmpty()) continue;
                    helper.assertFalse(heatItems.contains(ingredient.getItem()),
                            path + " must not depend on the heat-chain item " + ingredient);
                    ResourceLocation key = ForgeRegistries.ITEMS.getKey(ingredient.getItem());
                    helper.assertTrue(key != null, path + " has an unregistered ingredient " + ingredient);
                    helper.assertFalse(key.getPath().contains("heat") || key.getPath().contains("combustor"),
                            path + " must not depend on heat machinery " + key);
                    helper.assertTrue(key.getNamespace().equals("minecraft")
                                    || key.getNamespace().equals("gtceu")
                                    || key.getNamespace().equals(MOD_ID),
                            path + " uses an unexpected ingredient " + key);
                }

                ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
                helper.assertTrue(result.is(expected) && result.getCount() == 1,
                        path + " must craft exactly one port through the first-tier recipe, found " + result);
            }
        }

        // Tier progression: no port recipe anywhere consumes another heat port, so ULV and LV
        // can be built before any heat machine exists.
        for (int tier = 0; tier < PORT_TIERS.length; tier++) {
            for (boolean output : new boolean[] { false, true }) {
                String path = PORT_TIERS[tier] + (output ? "_heat_output_hatch" : "_heat_input_hatch");
                Item expected = (output ? ThermalMachines.HEAT_OUTPUT_HATCH : ThermalMachines.HEAT_INPUT_HATCH)[tier]
                        .asStack().getItem();
                CraftingRecipe recipe = singleRecipeFor(helper, expected, path);
                for (Ingredient ingredient : recipe.getIngredients()) {
                    for (int otherTier = 0; otherTier < PORT_TIERS.length; otherTier++) {
                        for (boolean otherOutput : new boolean[] { false, true }) {
                            Item other = (otherOutput ? ThermalMachines.HEAT_OUTPUT_HATCH
                                    : ThermalMachines.HEAT_INPUT_HATCH)[otherTier].asStack().getItem();
                            helper.assertFalse(ingredient.test(new ItemStack(other)),
                                    path + " must not require heat port " + PORT_TIERS[otherTier] +
                                            (otherOutput ? "_heat_output_hatch" : "_heat_input_hatch"));
                        }
                    }
                }
            }
        }
        helper.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // Downstream composition: craft real upstream outputs and feed them into the next controller.
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void downstreamControllersConsumeActualCraftedStageOutputs(GameTestHelper helper) {
        Map<String, Item> craftable = new LinkedHashMap<>(targetItems(helper));
        for (String path : LARGE_COMBUSTOR_PATHS) craftable.put(path, registeredItem(helper, path));

        // Serpentine element is a real stage output of the radiator recipe.
        StageCraft serpentine = craftStage(helper, "basic_serpentine", 0, craftable);
        helper.assertTrue(serpentine.stack().is(craftable.get("basic_serpentine")) &&
                        serpentine.stack().getCount() > 0,
                "basic_serpentine must be crafted from its own workbench recipe, found " + serpentine.stack());
        StageCraft radiator = craftStage(helper, "heat_radiator", 1, craftable);
        helper.assertTrue(radiator.stack().is(craftable.get("heat_radiator")),
                "heat_radiator must be crafted after the serpentine stage, found " + radiator.stack());
        helper.assertTrue(radiator.used().contains("basic_serpentine"),
                "The heat radiator recipe must consume the serpentine element crafted from its own " +
                        "recipe, not a raw registry stack");

        // The two large sources feed the two fuel engines, using their actual crafted outputs.
        StageCraft largeTitanium = craftStage(helper, "large_titanium_combustor", 0, craftable);
        helper.assertTrue(largeTitanium.stack().is(craftable.get("large_titanium_combustor")),
                "large_titanium_combustor must be crafted before the combustion combustor");
        StageCraft combustion = craftStage(helper, "combustion_combustor", 1, craftable);
        helper.assertTrue(combustion.stack().is(craftable.get("combustion_combustor")),
                "combustion_combustor must be crafted from the actual large titanium stage");
        helper.assertTrue(combustion.used().contains("large_titanium_combustor"),
                "The combustion combustor recipe must consume a crafted large titanium combustor, " +
                        "not a copied source stack");

        StageCraft largeTungstensteel = craftStage(helper, "large_tungstensteel_combustor", 0, craftable);
        helper.assertTrue(largeTungstensteel.stack().is(craftable.get("large_tungstensteel_combustor")),
                "large_tungstensteel_combustor must be crafted before the extreme combustion combustor");
        StageCraft extreme = craftStage(helper, "extreme_combustion_combustor", 1, craftable);
        helper.assertTrue(extreme.stack().is(craftable.get("extreme_combustion_combustor")),
                "extreme_combustion_combustor must be crafted from the actual large tungstensteel stage");
        helper.assertTrue(extreme.used().contains("large_tungstensteel_combustor"),
                "The extreme combustion recipe must consume a crafted large tungstensteel combustor, " +
                        "not a copied source stack");

        helper.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // Crafting helpers, all backed by the live recipe manager.
    // ---------------------------------------------------------------------------------------------

    @FunctionalInterface
    private interface IngredientChooser {
        ItemStack choose(Ingredient ingredient, String context);
    }

    private record StageCraft(ItemStack stack, Set<String> used) {}

    private static TransientCraftingContainer buildGrid(GameTestHelper helper, CraftingRecipe recipe,
                                                        IngredientChooser chooser, String context) {
        List<Ingredient> ingredients = recipe.getIngredients();
        List<ItemStack> chosen = new ArrayList<>(ingredients.size());
        for (Ingredient ingredient : ingredients) {
            chosen.add(ingredient.isEmpty() ? ItemStack.EMPTY : chooser.choose(ingredient, context));
        }

        if (recipe instanceof ShapelessRecipe) {
            TransientCraftingContainer grid = grid();
            int slot = 0;
            for (ItemStack stack : chosen) {
                if (stack.isEmpty()) continue;
                helper.assertTrue(slot < 9, context + " shapeless recipe has more than nine ingredients");
                grid.setItem(slot++, stack.copy());
            }
            helper.assertTrue(recipe.matches(grid, helper.getLevel()),
                    context + " must match its own shapeless ingredient grid");
            return grid;
        }

        helper.assertTrue(recipe instanceof ShapedRecipe,
                context + " must be a shaped or shapeless crafting recipe, found " + recipe.getClass().getName());
        // The recipe's own width is not needed: try the three legal widths and keep the placement
        // that this exact recipe accepts. That exercises the real matching engine and stays correct
        // for one-, two- and three-wide patterns.
        for (int width = 1; width <= 3; width++) {
            if (ingredients.size() % width != 0) continue;
            int height = ingredients.size() / width;
            if (height < 1 || height > 3) continue;
            TransientCraftingContainer grid = grid();
            for (int index = 0; index < chosen.size(); index++) {
                if (chosen.get(index).isEmpty()) continue;
                int slot = (index / width) * 3 + index % width;
                grid.setItem(slot, chosen.get(index).copy());
            }
            if (recipe.matches(grid, helper.getLevel())) return grid;
        }
        helper.fail(context + " could not be placed into a valid 3x3 workbench grid");
        return null;
    }

    private static StageCraft craftStage(GameTestHelper helper, String path, int depth,
                                         Map<String, Item> craftable) {
        Item target = craftable.get(path);
        helper.assertTrue(target != null, "Unknown downstream stage " + path);
        CraftingRecipe recipe = singleRecipeFor(helper, target, path);
        Set<String> used = new LinkedHashSet<>();
        IngredientChooser chooser = (ingredient, context) -> {
            if (depth > 0) {
                for (Map.Entry<String, Item> candidate : craftable.entrySet()) {
                    if (candidate.getKey().equals(path)) continue;
                    if (!ingredient.test(new ItemStack(candidate.getValue()))) continue;
                    StageCraft dependency = craftStage(helper, candidate.getKey(), depth - 1, craftable);
                    used.add(candidate.getKey());
                    // Put exactly one crafted unit in the workbench slot, like a real player would.
                    ItemStack crafted = dependency.stack().copy();
                    crafted.setCount(1);
                    return crafted;
                }
            }
            return representative(helper, ingredient, context);
        };
        TransientCraftingContainer grid = buildGrid(helper, recipe, chooser, path);
        var found = helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent() && found.get().getId().equals(recipe.getId()),
                path + " must be resolved by the live recipe manager, found " +
                        found.map(value -> value.getId().toString()).orElse("<none>"));
        ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(target), path + " must assemble its registered item, found " + result);
        return new StageCraft(result, used);
    }

    private static ItemStack representative(GameTestHelper helper, Ingredient ingredient, String context) {
        ItemStack[] items = ingredient.getItems();
        helper.assertTrue(items.length > 0, context + " has an ingredient that resolves to no item");
        ItemStack stack = items[0].copy();
        stack.setCount(1);
        return stack;
    }

    private static void assertCraft(GameTestHelper helper, TransientCraftingContainer grid,
                                    CraftingRecipe recipe, Item expected, String path) {
        helper.assertTrue(recipe.matches(grid, helper.getLevel()), path + " must match its own valid grid");
        helper.assertTrue(recipe.getType() == RecipeType.CRAFTING, path + " must be a crafting recipe");

        long matching = 0;
        for (CraftingRecipe candidate : craftingRecipes(helper)) {
            if (candidate.matches(grid, helper.getLevel())) matching++;
        }
        helper.assertTrue(matching == 1,
                path + " valid grid must match exactly one crafting recipe, found " + matching);

        var found = helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(), path + " must be findable through the real recipe manager");
        helper.assertTrue(found.orElseThrow().getId().equals(recipe.getId()),
                path + " must resolve to its own recipe " + recipe.getId() + " but resolved to " +
                        found.orElseThrow().getId());

        ItemStack declared = recipe.getResultItem(helper.getLevel().registryAccess());
        ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(expected), path + " must craft " + expected + ", found " + result);
        helper.assertTrue(result.getCount() == declared.getCount() && result.getCount() > 0,
                path + " must craft its declared count " + declared.getCount() + ", found " + result);
        if (!path.equals("basic_serpentine")) {
            helper.assertTrue(result.getCount() == 1,
                    "Every heat machine and heat port recipe must output exactly one item, found " + result);
        }
        helper.assertTrue(recipe.getRemainingItems(grid).size() == grid.getContainerSize(),
                path + " must expose exactly one crafting remainder per slot");
    }

    private static CraftingRecipe singleRecipeFor(GameTestHelper helper, Item expected, String path) {
        List<CraftingRecipe> matches = new ArrayList<>();
        for (CraftingRecipe recipe : craftingRecipes(helper)) {
            if (recipe.getResultItem(helper.getLevel().registryAccess()).is(expected)) matches.add(recipe);
        }
        helper.assertTrue(matches.size() == 1,
                path + " must have exactly one workbench recipe, found " + recipeIds(matches));
        CraftingRecipe recipe = matches.get(0);
        helper.assertTrue(recipe.getId().getNamespace().equals(MOD_ID) &&
                        recipe.getId().getPath().endsWith(path),
                path + " recipe id must live in " + MOD_ID + " and identify " + path +
                        ", found " + recipe.getId());
        return recipe;
    }

    private static List<CraftingRecipe> craftingRecipes(GameTestHelper helper) {
        return helper.getLevel().getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING);
    }

    private static String recipeIds(List<CraftingRecipe> recipes) {
        List<String> ids = new ArrayList<>();
        for (CraftingRecipe recipe : recipes) ids.add(recipe.getId().toString());
        return ids.toString();
    }

    private static String removeOneRequiredIngredient(GameTestHelper helper, TransientCraftingContainer grid) {
        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
            ItemStack stack = grid.getItem(slot);
            if (stack.isEmpty()) continue;
            grid.setItem(slot, ItemStack.EMPTY);
            return slot + " (" + stack + ")";
        }
        helper.fail("The valid grid has no required ingredient to remove");
        return "none";
    }

    private static void assertDoesNotCraft(GameTestHelper helper, TransientCraftingContainer grid,
                                           Item forbidden, String message) {
        var found = helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertFalse(found.map(recipe -> recipe.assemble(grid, helper.getLevel().registryAccess()))
                        .filter(output -> output.is(forbidden)).isPresent(),
                message + " (the recipe manager still produced " + forbidden + ")");
        for (CraftingRecipe candidate : craftingRecipes(helper)) {
            if (!candidate.matches(grid, helper.getLevel())) continue;
            helper.assertFalse(candidate.getResultItem(helper.getLevel().registryAccess()).is(forbidden),
                    message + " (" + candidate.getId() + " still matches and outputs " + forbidden + ")");
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Registry helpers.
    // ---------------------------------------------------------------------------------------------

    private static Map<String, Item> targetItems(GameTestHelper helper) {
        Map<String, Item> items = new LinkedHashMap<>();
        for (String tier : PORT_TIERS) {
            items.put(tier + "_heat_input_hatch", registeredItem(helper, tier + "_heat_input_hatch"));
            items.put(tier + "_heat_output_hatch", registeredItem(helper, tier + "_heat_output_hatch"));
        }
        for (String path : CONTROLLER_PATHS) items.put(path, registeredItem(helper, path));
        return items;
    }

    private static Item registeredItem(GameTestHelper helper, String path) {
        ResourceLocation id = id(path);
        Item item = ForgeRegistries.ITEMS.getValue(id);
        helper.assertTrue(item != null,
                "Missing registered item " + id + ", which one of the 26 survival recipes must target");
        return item;
    }

    private static Item itemById(GameTestHelper helper, String namespacedPath) {
        ResourceLocation id = ResourceLocation.parse(namespacedPath);
        Item item = ForgeRegistries.ITEMS.getValue(id);
        helper.assertTrue(item != null, "Missing registered item " + id + " used by the survival recipe grid");
        return item;
    }

    private static Item firstTool(GameTestHelper helper, net.minecraft.tags.TagKey<Item> tag, String label) {
        ItemStack[] items = Ingredient.of(tag).getItems();
        helper.assertTrue(items.length > 0, "The " + label + " tag " + tag.location() + " must resolve");
        // Prefer a real GTM tool: the upstream implicit h/w symbols expand to these tags, and GTM
        // tools are the items that have a reusable damaged crafting remainder.
        for (ItemStack stack : items) {
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (key != null && key.getNamespace().equals("gtceu")) return stack.getItem();
        }
        return items[0].getItem();
    }

    private static void assertRegisteredId(GameTestHelper helper, Item item, String path) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        helper.assertTrue(id(path).equals(key),
                "Expected " + id(path) + " to be registered, found " + key);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    // ---------------------------------------------------------------------------------------------
    // Grid helpers.
    // ---------------------------------------------------------------------------------------------

    private static TransientCraftingContainer warehouseGrid(Item casing, Item hammer, Item wrench) {
        TransientCraftingContainer grid = grid();
        fill(grid,
                new ItemStack(casing), new ItemStack(hammer), new ItemStack(casing),
                new ItemStack(casing), new ItemStack(Items.CHEST), new ItemStack(casing),
                new ItemStack(casing), new ItemStack(wrench), new ItemStack(casing));
        return grid;
    }

    private static TransientCraftingContainer grid() {
        return new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override
            public ItemStack quickMoveStack(Player player, int slot) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean stillValid(Player player) {
                return true;
            }
        }, 3, 3);
    }

    private static void fill(TransientCraftingContainer grid, ItemStack... ingredients) {
        for (int slot = 0; slot < ingredients.length; slot++) {
            if (ingredients[slot].isEmpty()) {
                throw new IllegalStateException("Missing test ingredient at slot " + slot);
            }
            grid.setItem(slot, ingredients[slot].copyWithCount(1));
        }
    }
}
