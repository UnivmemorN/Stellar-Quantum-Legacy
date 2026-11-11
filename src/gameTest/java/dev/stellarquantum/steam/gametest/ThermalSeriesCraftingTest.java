package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import dev.stellarquantum.steam.HeatSourceProfile;
import dev.stellarquantum.steam.SteamMachines;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.UlvMachines;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Real workbench-recipe validation of the thermal series.
 *
 * <p>Every one of the 36 source definitions is crafted through the live
 * {@link net.minecraft.world.item.crafting.RecipeManager} with a real 3x3
 * {@link TransientCraftingContainer}, real wrench-tag and material-form tag stacks, and the
 * matching native bronze (ordinary) or steel (dense) small boiler as donor. A dense source uses
 * the six native GTM {@code plateDense} body plates plus one {@code plateDense} copper, and the
 * obsolete double-plate grid must match no loaded recipe at all. The same is done for both
 * thermal controllers. The eighteen heat hatch tiers were the documented 1.9 gap; the
 * survival-access batch now supplies one shaped workbench recipe for every tier, so the hatch
 * checks assert the real loaded recipes through the same recipe manager instead of an absence.
 * The presence checks resolve each recipe by its actual output item, so data-driven and Java-built
 * recipes are both accepted without assuming the id prefix.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ThermalSeriesCraftingTest {

    private static final String MOD_ID = "stellar_quantum_steam";
    private static final Material[] MATERIALS = { GTMaterials.Lead, GTMaterials.Bronze, GTMaterials.Steel,
            GTMaterials.Invar, GTMaterials.Chromium, GTMaterials.Titanium };
    private static final TagKey<Item> WRENCH_TAG = TagKey.create(Registries.ITEM,
            GTCEu.id("tools/crafting_wrenches"));

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 200)
    public static void allThirtySixSourceRecipesCraftThroughTheRecipeManager(GameTestHelper helper) {
        var wrenchItems = Ingredient.of(WRENCH_TAG).getItems();
        helper.assertTrue(wrenchItems.length > 0,
                "The crafting-wrench tag must resolve to at least one real wrench item");
        ItemStack wrench = wrenchItems[0].copyWithCount(1);

        for (int tier = 1; tier <= 6; tier++) {
            Material material = MATERIALS[tier - 1];
            for (boolean dense : new boolean[] { false, true }) {
                for (HeatSourceProfile.Kind kind : new HeatSourceProfile.Kind[] {
                        HeatSourceProfile.Kind.COAL, HeatSourceProfile.Kind.LAVA,
                        HeatSourceProfile.Kind.SOLAR }) {
                    var definition = HeatSourceTestSupport.definitions(kind, dense)[tier - 1];
                    TagPrefix prefix = dense ? TagPrefix.plateDense : TagPrefix.plate;
                    ItemStack plate = tagStack(helper, prefix, material);
                    ItemStack copper = tagStack(helper, prefix, GTMaterials.Copper);
                    ItemStack donor = switch (kind) {
                        case COAL -> (dense ? GTMachines.STEAM_SOLID_BOILER.right()
                                : GTMachines.STEAM_SOLID_BOILER.left()).asStack();
                        case LAVA -> (dense ? GTMachines.STEAM_LIQUID_BOILER.right()
                                : GTMachines.STEAM_LIQUID_BOILER.left()).asStack();
                        case SOLAR -> (dense ? GTMachines.STEAM_SOLAR_BOILER.right()
                                : GTMachines.STEAM_SOLAR_BOILER.left()).asStack();
                    };
                    var grid = grid();
                    fill(grid,
                            plate.copy(), copper.copy(), plate.copy(),
                            plate.copy(), wrench.copy(), plate.copy(),
                            plate.copy(), donor.copy(), plate.copy());
                    var found = helper.getLevel().getRecipeManager()
                            .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
                    helper.assertTrue(found.isPresent(),
                            "Missing real crafting recipe for " + definition.getId());
                    var recipe = found.orElseThrow();
                    assertShapedId(helper, recipe, definition.getId().getPath());
                    ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
                    helper.assertTrue(result.is(definition.asStack().getItem()) && result.getCount() == 1,
                            "The " + definition.getId() + " recipe must output exactly one machine, got " +
                                    result);
                    // The source pattern consumes the material/boiler slots and returns the wrench
                    // as a damaged crafting remainder, exactly like the native GTM tool behavior.
                    assertSourceLeftovers(helper, recipe, grid,
                            "The " + definition.getId() + " recipe");
                    if (dense) {
                        assertObsoleteDoublePlateGridRejected(helper, grid, material,
                                definition.getId().getPath());
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 200)
    public static void fourteenNativeDensePlateBenderRecipes(GameTestHelper helper) {
        var materials = new ArrayList<>(List.of(MATERIALS));
        materials.add(GTMaterials.Copper);
        for (Material material : materials) {
            for (TagPrefix form : new TagPrefix[] { TagPrefix.ingot, TagPrefix.plate }) {
                String formName = form == TagPrefix.ingot ? "ingot" : "plate";
                ResourceLocation id = GTCEu.id("bender/bend_" + material.getName() + "_" + formName +
                        "_to_dense_plate");
                var loaded = helper.getLevel().getRecipeManager().byKey(id).orElse(null);
                helper.assertTrue(loaded instanceof GTRecipe,
                        "Missing native GTM bender recipe " + id);
                GTRecipe recipe = (GTRecipe) loaded;
                helper.assertTrue(recipe.getType() == GTRecipeTypes.BENDER_RECIPES,
                        id + " must use the bender recipe type, found " + recipe.getType());
                Item input = tagStack(helper, form, material).getItem();
                helper.assertTrue(CoalTestRig.inputItem(recipe, input) == 9,
                        id + " must consume nine " + formName + " of " + material.getName() +
                                ", found " + CoalTestRig.inputItem(recipe, input));
                Item densePlate = tagStack(helper, TagPrefix.plateDense, material).getItem();
                helper.assertTrue(CoalTestRig.outputItem(recipe, densePlate) == 1,
                        id + " must output one dense plate of " + material.getName() + ", found " +
                                CoalTestRig.outputItem(recipe, densePlate));
                assertDensePlateCircuit(helper, id, recipe);
                helper.assertTrue(recipe.getInputEUt().getTotalEU() == 96,
                        id + " must run at 96 EU/t, found " + recipe.getInputEUt().getTotalEU());
            }
        }
        helper.succeed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 200)
    public static void bothThermalControllerRecipesCraftThroughTheRecipeManager(GameTestHelper helper) {
        var casing = new ItemStack(GTBlocks.CASING_STEEL_SOLID.get());
        var firebox = new ItemStack(GTBlocks.FIREBOX_STEEL.get());
        var invarGear = tagStack(helper, TagPrefix.gear, GTMaterials.Invar);
        var furnaceController = ulvMachine("ulv_electric_furnace");

        var furnaceGrid = grid();
        fill(furnaceGrid,
                casing.copy(), invarGear.copy(), casing.copy(),
                firebox.copy(), furnaceController.copy(), firebox.copy(),
                casing.copy(), invarGear.copy(), casing.copy());
        assertController(helper, furnaceGrid, "heat_furnace", ThermalMachines.HEAT_FURNACE.asStack().getItem());

        var circuitItems = Ingredient.of(CustomTags.LV_CIRCUITS).getItems();
        helper.assertTrue(circuitItems.length > 0,
                "The LV circuit tag must resolve to at least one real circuit item");
        var alloyGrid = grid();
        fill(alloyGrid,
                casing.copy(), circuitItems[0].copyWithCount(1), casing.copy(),
                firebox.copy(), ulvMachine("ulv_alloy_smelter"), firebox.copy(),
                casing.copy(), circuitItems[0].copyWithCount(1), casing.copy());
        assertController(helper, alloyGrid, "heat_alloy_furnace",
                ThermalMachines.HEAT_ALLOY_FURNACE.asStack().getItem());

        helper.assertTrue(SteamMachines.CONTROLLERS.contains(ThermalMachines.HEAT_ALLOY_FURNACE),
                "The heat alloy furnace must be part of the shared controller list");
        helper.succeed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 200)
    public static void everyHeatHatchTierHasExactlyOneShapedWorkbenchRecipe(GameTestHelper helper) {
        assertEveryHeatPortHasOneShapedCraft(helper);
        helper.succeed();
    }

    /**
     * Shared presence contract of the eighteen heat ports. Used by the heat-source series and by
     * the primitive-combustor batch, which both used to assert the audited absence instead.
     */
    static void assertEveryHeatPortHasOneShapedCraft(GameTestHelper helper) {
        List<Item> hatchItems = heatHatchItems();
        helper.assertTrue(hatchItems.size() == 18, "Expected eighteen heat hatch plain items");
        helper.assertTrue(new java.util.HashSet<>(hatchItems).size() == 18,
                "Every heat hatch tier and direction must be a distinct item, found " + hatchItems);
        List<ResourceLocation> recipeIds = new ArrayList<>();
        for (Item hatch : hatchItems) {
            CraftingRecipe recipe = requireSingleShapedCraft(helper, hatch, hatch.toString());
            helper.assertFalse(recipeIds.contains(recipe.getId()),
                    "Two heat hatch tiers share the survival recipe id " + recipe.getId());
            recipeIds.add(recipe.getId());
        }
    }

    /**
     * Survival validation of the assembled heat chain: the lead coal source crafts through the
     * real manager, and every one of the eighteen heat hatch tiers also resolves to one real
     * shaped workbench recipe whose own grid matches again and assembles the intended hatch.
     * The former "no hatch craft" limitation no longer applies; the unrelated source/controller
     * assertions are kept.
     */
    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 200)
    public static void survivalCraftingIncludesSourcesControllersAndEveryHeatPort(GameTestHelper helper) {
        var wrenchItems = Ingredient.of(WRENCH_TAG).getItems();
        helper.assertTrue(wrenchItems.length > 0, "The wrench tag must resolve");
        var grid = grid();
        fill(grid,
                tagStack(helper, TagPrefix.plate, GTMaterials.Lead), tagStack(helper, TagPrefix.plate, GTMaterials.Copper),
                tagStack(helper, TagPrefix.plate, GTMaterials.Lead),
                tagStack(helper, TagPrefix.plate, GTMaterials.Lead), wrenchItems[0].copyWithCount(1),
                tagStack(helper, TagPrefix.plate, GTMaterials.Lead),
                tagStack(helper, TagPrefix.plate, GTMaterials.Lead),
                GTMachines.STEAM_SOLID_BOILER.left().asStack(),
                tagStack(helper, TagPrefix.plate, GTMaterials.Lead));
        var craftedSource = craft(helper, grid);
        helper.assertTrue(craftedSource.is(ThermalMachines.LEAD_COAL_COMBUSTOR.asStack().getItem()) &&
                        craftedSource.getCount() == 1,
                "Survival must really craft the lead coal source, got " + craftedSource);

        List<Item> hatchItems = heatHatchItems();
        for (Item hatch : hatchItems) {
            CraftingRecipe recipe = requireSingleShapedCraft(helper, hatch, hatch.toString());
            ItemStack crafted = craftFromLoadedGrid(helper, recipe, hatch);
            helper.assertTrue(crafted.is(hatch),
                    "The " + recipe.getId() + " grid must assemble the intended heat hatch, got " + crafted);
            helper.assertTrue(crafted.getCount() ==
                            recipe.getResultItem(helper.getLevel().registryAccess()).getCount(),
                    "The " + recipe.getId() + " craft must assemble its declared result count, got " +
                            crafted.getCount());
        }
        // The chain controller remains a real item; the heat part is now equally craftable.
        helper.assertTrue(ThermalMachines.HEAT_FURNACE.asStack().getItem() != null,
                "The heat furnace controller must be a real item");
        helper.assertTrue(hatchItems.stream().allMatch(item -> item != null),
                "Every heat hatch tier must still be a registered item definition");
        helper.succeed();
    }

    private static List<Item> heatHatchItems() {
        List<Item> hatchItems = new ArrayList<>();
        for (var definition : ThermalMachines.HEAT_INPUT_HATCH) hatchItems.add(definition.asStack().getItem());
        for (var definition : ThermalMachines.HEAT_OUTPUT_HATCH) hatchItems.add(definition.asStack().getItem());
        return hatchItems;
    }

    /** The one loaded workbench recipe that outputs this item, required to be shaped. */
    private static CraftingRecipe requireSingleShapedCraft(GameTestHelper helper, Item item, String label) {
        List<CraftingRecipe> matches = new ArrayList<>();
        for (CraftingRecipe recipe : helper.getLevel().getRecipeManager()
                .getAllRecipesFor(RecipeType.CRAFTING)) {
            if (recipe.getResultItem(helper.getLevel().registryAccess()).is(item)) matches.add(recipe);
        }
        helper.assertFalse(matches.isEmpty(), "Missing the survival workbench recipe for " + label);
        helper.assertTrue(matches.size() == 1,
                "Expected exactly one survival workbench recipe for " + label + ", found " +
                        matches.stream().map(recipe -> recipe.getId().toString()).toList());
        CraftingRecipe recipe = matches.get(0);
        helper.assertTrue(recipe instanceof ShapedRecipe,
                "The survival recipe for " + label + " must be shaped, found " +
                        recipe.getClass().getName() + " (" + recipe.getId() + ")");
        return recipe;
    }

    /**
     * Rebuilds the loaded recipe's own grid (one representative item per slot), then requires the
     * live manager to resolve that exact grid back to the same recipe and assembles the result.
     */
    private static ItemStack craftFromLoadedGrid(GameTestHelper helper, CraftingRecipe recipe, Item expected) {
        helper.assertTrue(recipe instanceof ShapedRecipe, "Only shaped recipes have a reusable grid");
        ShapedRecipe shaped = (ShapedRecipe) recipe;
        var grid = grid();
        var ingredients = shaped.getIngredients();
        for (int index = 0; index < ingredients.size(); index++) {
            ItemStack[] stacks = ingredients.get(index).getItems();
            helper.assertTrue(stacks.length > 0,
                    "The " + shaped.getId() + " recipe slot " + index + " has no matching item");
            int row = index / shaped.getWidth();
            int column = index % shaped.getWidth();
            grid.setItem(row * 3 + column, stacks[0].copyWithCount(1));
        }
        var found = helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(),
                "The rebuilt grid from " + shaped.getId() + " must match a real recipe");
        helper.assertTrue(found.orElseThrow().getId().equals(shaped.getId()),
                "The rebuilt grid must resolve to " + shaped.getId() + ", found " +
                        found.orElseThrow().getId());
        ItemStack result = shaped.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(!result.isEmpty() && result.is(expected),
                "The " + shaped.getId() + " grid must produce " + expected + ", got " + result);
        return result;
    }

    // ---------------------------------------------------------------------------------------------
    // Crafting helpers (same transient grid used by the existing crafting tests)
    // ---------------------------------------------------------------------------------------------

    private static void assertController(GameTestHelper helper, TransientCraftingContainer grid,
            String machinePath, Item expectedItem) {
        var found = helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(), "Missing real crafting recipe for " + machinePath);
        var recipe = found.orElseThrow();
        assertShapedId(helper, recipe, machinePath);
        ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(expectedItem) && result.getCount() == 1,
                "The " + machinePath + " recipe must output exactly one controller, got " + result);
        assertNoLeftovers(helper, recipe, grid, "The " + machinePath + " recipe must consume its whole grid");
    }

    private static ItemStack craft(GameTestHelper helper, TransientCraftingContainer grid) {
        var found = helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(), "The survival grid must find a real recipe");
        var recipe = found.orElseThrow();
        ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(!result.isEmpty(), "The survival craft must not be empty");
        return result;
    }

    private static void assertShapedId(GameTestHelper helper, CraftingRecipe recipe, String machinePath) {
        ResourceLocation expected = ResourceLocation.fromNamespaceAndPath(MOD_ID, "shaped/" + machinePath);
        helper.assertTrue(recipe.getId().equals(expected),
                "Expected the shaped recipe " + expected + " but found " + recipe.getId());
    }

    private static void assertNoLeftovers(GameTestHelper helper, CraftingRecipe recipe,
            TransientCraftingContainer grid, String message) {
        var remaining = recipe.getRemainingItems(grid);
        for (int slot = 0; slot < remaining.size(); slot++) {
            helper.assertTrue(remaining.get(slot).isEmpty(), message + " (slot " + slot + " -> " +
                    remaining.get(slot) + ")");
        }
    }

    /**
     * Source recipes use a real wrench in slot 4. GTM returns that tool as a damaged crafting
     * remainder; every material and donor slot must be consumed.
     */
    private static void assertSourceLeftovers(GameTestHelper helper, CraftingRecipe recipe,
            TransientCraftingContainer grid, String message) {
        var remaining = recipe.getRemainingItems(grid);
        for (int slot = 0; slot < remaining.size(); slot++) {
            ItemStack left = remaining.get(slot);
            if (slot == 4) {
                ItemStack wrenchInGrid = grid.getItem(4);
                helper.assertTrue(!left.isEmpty() && left.is(wrenchInGrid.getItem()) &&
                                left.getCount() == 1,
                        message + " must return the wrench tool in the centre slot, got " + left);
                helper.assertTrue(left.getDamageValue() == wrenchInGrid.getDamageValue() + 1,
                        message + " must return a once-damaged wrench, grid damage " +
                                wrenchInGrid.getDamageValue() + " remainder " + left.getDamageValue());
            } else {
                helper.assertTrue(left.isEmpty(), message + " must consume slot " + slot +
                        ", leftover " + left);
            }
        }
    }

    private static void assertObsoleteDoublePlateGridRejected(GameTestHelper helper,
            TransientCraftingContainer grid, Material material, String machinePath) {
        ItemStack doublePlate = tagStack(helper, TagPrefix.plateDouble, material);
        ItemStack doubleCopper = tagStack(helper, TagPrefix.plateDouble, GTMaterials.Copper);
        for (int slot : new int[] { 0, 2, 3, 5, 6, 8 }) {
            grid.setItem(slot, doublePlate.copy());
        }
        grid.setItem(1, doubleCopper.copy());
        helper.assertTrue(helper.getLevel().getRecipeManager()
                        .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel()).isEmpty(),
                "The obsolete double plate grid must not craft " + machinePath + " through any recipe");
    }

    /**
     * Dense plates are bent with circuit 9: exactly one integrated circuit whose {@code chance == 0}
     * keeps it in the bender and whose NBT configuration is 9.
     */
    private static void assertDensePlateCircuit(GameTestHelper helper, ResourceLocation id,
            GTRecipe recipe) {
        boolean found = false;
        for (Content content : recipe.getInputContents(ItemRecipeCapability.CAP)) {
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            for (ItemStack stack : ingredient.getItems()) {
                if (IntCircuitBehaviour.isIntegratedCircuit(stack) &&
                        IntCircuitBehaviour.getCircuitConfiguration(stack) == 9) {
                    helper.assertTrue(content.chance == 0,
                            id + " must keep circuit 9 unconsumed, found chance " + content.chance);
                    found = true;
                }
            }
        }
        helper.assertTrue(found, id + " must select circuit 9 as its non-consumed catalyst");
    }

    private static ItemStack tagStack(GameTestHelper helper, TagPrefix prefix, Material material) {
        TagKey<Item> tag = ChemicalHelper.getTag(prefix, material);
        if (tag != null) {
            var items = Ingredient.of(tag).getItems();
            if (items.length > 0) return items[0].copyWithCount(1);
        }
        ItemStack direct = ChemicalHelper.get(prefix, material).copyWithCount(1);
        helper.assertFalse(direct.isEmpty(), "Missing " + prefix + " item for " + material.getName());
        return direct;
    }

    private static ItemStack ulvMachine(String path) {
        return UlvMachines.DEFINITIONS.stream()
                .filter(candidate -> candidate.getId().getPath().equals(path))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing ULV machine definition: " + path))
                .asStack();
    }

    private static TransientCraftingContainer grid() {
        return new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override
            public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player player, int slot) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean stillValid(net.minecraft.world.entity.player.Player player) {
                return true;
            }
        }, 3, 3);
    }

    private static void fill(TransientCraftingContainer grid, ItemStack... ingredients) {
        for (int slot = 0; slot < ingredients.length; slot++) {
            if (ingredients[slot].isEmpty()) {
                throw new IllegalStateException("Missing test ingredient at slot " + slot);
            }
            grid.setItem(slot, ingredients[slot].copy());
        }
    }
}
