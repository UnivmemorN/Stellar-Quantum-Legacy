package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTMachines;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.IndustrialCombustorProfile;
import dev.stellarquantum.steam.PrimitiveCombustors;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Survival-craft validation of the four sourced large combustor controllers.
 *
 * <p>The test never hard-codes the ingredient grid: it first finds the loaded recipe by its real
 * output item, then rebuilds the 3x3 grid from that recipe's own {@link ShapedRecipe} ingredients
 * (one item per slot), re-queries the live {@code RecipeManager} with that grid, and assembles the
 * real result. The 1.9 source grid is {@code PSP / AXB / PSP} with two high-pressure combustor
 * donors, the tier firebox, four cable slots and two circuit slots, so the rebuilt grid must have
 * the exact count shape {@code [1, 1, 1, 2, 4]}. A wrong donor in any slot must find no recipe.</p>
 *
 * <p>The two fluid-only combustion controllers have no audited 1.9 craft and are deliberately not
 * asserted here.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IndustrialCombustorCraftingTest {

    private static final IndustrialCombustorProfile[] SOURCED = {
            IndustrialCombustorProfile.BRONZE, IndustrialCombustorProfile.STEEL,
            IndustrialCombustorProfile.TITANIUM, IndustrialCombustorProfile.TUNGSTENSTEEL
    };

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 200)
    public static void fourSourcedLargeCombustorCraftsAssembleFromTheirLoadedOutput(GameTestHelper helper) {
        List<Item> outputs = new ArrayList<>();
        for (IndustrialCombustorProfile profile : SOURCED) {
            Item expected = IndustrialCombustorTestRig.definition(helper, profile).asStack().getItem();
            helper.assertFalse(expected == Items.AIR,
                    "The " + profile + " controller must be a real item");
            outputs.add(expected);
        }
        helper.assertTrue(outputs.stream().distinct().count() == SOURCED.length,
                "The four sourced controllers must be distinct items, found " + outputs);

        for (IndustrialCombustorProfile profile : SOURCED) {
            CraftingRecipe recipe = findLoadedRecipe(helper, profile);
            helper.assertTrue(recipe instanceof ShapedRecipe,
                    "The " + profile + " survival craft must be a 3x3 shaped recipe, found " + recipe);
            ShapedRecipe shaped = (ShapedRecipe) recipe;
            assertSourceFidelity(helper, profile, shaped);

            var grid = grid();
            fillFromRecipe(helper, profile, shaped, grid);
            var found = helper.getLevel().getRecipeManager()
                    .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
            helper.assertTrue(found.isPresent(),
                    "Rebuilding the " + profile + " grid from the loaded recipe ingredients must find the " +
                            "same real recipe; " + describeGrid(grid));
            helper.assertTrue(found.orElseThrow().getId().equals(recipe.getId()),
                    "The rebuilt " + profile + " grid must resolve to " + recipe.getId() + ", found " +
                            found.orElseThrow().getId());
            ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
            helper.assertTrue(result.is(IndustrialCombustorTestRig.definition(helper, profile)
                            .asStack().getItem()) && result.getCount() == 1,
                    "The " + profile + " craft must output exactly one controller, got " + result);

            // The whole source grid is consumed; none of the four recipes uses a tool remainder.
            var remaining = recipe.getRemainingItems(grid);
            for (int slot = 0; slot < remaining.size(); slot++) {
                helper.assertTrue(remaining.get(slot).isEmpty(),
                        "The " + profile + " source craft must consume slot " + slot + ", leftover " +
                                remaining.get(slot));
            }

            // Wrong input: replace the firebox slot (a source-required donor) with dirt.
            var wrong = grid();
            copy(grid, wrong);
            int fireboxSlot = findFireboxSlot(helper, profile, shaped);
            helper.assertTrue(fireboxSlot >= 0,
                    "The loaded " + profile + " recipe must use the profile firebox item in its grid; " +
                            describeGrid(grid));
            wrong.setItem(fireboxSlot, new ItemStack(Items.DIRT));
            var rejected = helper.getLevel().getRecipeManager()
                    .getRecipeFor(RecipeType.CRAFTING, wrong, helper.getLevel());
            helper.assertFalse(rejected.isPresent(),
                    "Replacing the real firebox with dirt must not match the " + profile +
                            " survival craft, found " + rejected.orElse(null) + "; " + describeGrid(wrong));
        }
        helper.succeed();
    }

    private static CraftingRecipe findLoadedRecipe(GameTestHelper helper, IndustrialCombustorProfile profile) {
        Item expected = IndustrialCombustorTestRig.definition(helper, profile).asStack().getItem();
        List<CraftingRecipe> matches = new ArrayList<>();
        for (CraftingRecipe recipe : helper.getLevel().getRecipeManager()
                .getAllRecipesFor(RecipeType.CRAFTING)) {
            if (recipe.getResultItem(helper.getLevel().registryAccess()).is(expected)) matches.add(recipe);
        }
        helper.assertTrue(!matches.isEmpty(),
                "No loaded crafting recipe outputs the " + profile + " controller " + expected);
        helper.assertTrue(matches.size() == 1,
                "Expected exactly the one audited 1.9 craft for " + profile + ", found " + matches.size() +
                        ": " + matches.stream().map(recipe -> recipe.getId().toString()).toList());
        CraftingRecipe recipe = matches.get(0);
        helper.assertTrue(recipe.getId().getNamespace().equals(GTSteamModern.MOD_ID) &&
                        recipe.getId().getPath().endsWith(IndustrialCombustorTestRig.registryPath(profile)),
                "The " + profile + " craft id must live in " + GTSteamModern.MOD_ID + " and identify " +
                        IndustrialCombustorTestRig.registryPath(profile) + ", found " + recipe.getId());
        return recipe;
    }

    private static void assertSourceFidelity(GameTestHelper helper, IndustrialCombustorProfile profile,
                                             ShapedRecipe shaped) {
        helper.assertTrue(shaped.getWidth() == 3 && shaped.getHeight() == 3,
                "The 1.9 " + profile + " craft must be a full 3x3 recipe, found " +
                        shaped.getWidth() + "x" + shaped.getHeight());
        var ingredients = shaped.getIngredients();
        helper.assertTrue(ingredients.size() == 9,
                "The 1.9 " + profile + " craft must fill all nine slots, found " + ingredients.size());
        List<Item> items = new ArrayList<>();
        for (Ingredient ingredient : ingredients) {
            ItemStack[] stacks = ingredient.getItems();
            helper.assertTrue(stacks.length > 0,
                    "Every " + profile + " ingredient slot must be resolvable; " + shape(ingredients));
            items.add(stacks[0].getItem());
        }
        // The 1.9 pattern PSP/AXB/PSP has exactly five distinct item kinds: 4 cables, 2 circuits,
        // the solid donor, the fluid donor and the tier firebox.
        int[] counts = new int[items.size()];
        boolean[] seen = new boolean[items.size()];
        int distinct = 0;
        for (int index = 0; index < items.size(); index++) {
            if (seen[index]) continue;
            distinct++;
            for (int other = index; other < items.size(); other++) {
                if (items.get(other) == items.get(index)) {
                    seen[other] = true;
                    counts[index]++;
                }
            }
        }
        helper.assertTrue(distinct == 5,
                "The source " + profile + " grid must have five distinct ingredient kinds (cable, " +
                        "circuit, two machine donors, firebox), found " + distinct + " in " + items);
        int[] sorted = Arrays.stream(counts).filter(count -> count > 0).sorted().toArray();
        helper.assertTrue(Arrays.equals(sorted, new int[] { 1, 1, 1, 2, 4 }),
                "The source " + profile + " grid count shape must be [1, 1, 1, 2, 4] " +
                        "(two donors + firebox once, two circuits, four cables), found " +
                        Arrays.toString(sorted) + " for " + items);

        Item solidDonor = PrimitiveCombustors.HIGH_PRESSURE_SOLID.asStack().getItem();
        Item fluidDonor = PrimitiveCombustors.HIGH_PRESSURE_FLUID.asStack().getItem();
        helper.assertTrue(items.stream().filter(item -> item == solidDonor).count() == 1,
                "The source " + profile + " craft must consume exactly one high-pressure solid " +
                        "combustor, grid " + items);
        helper.assertTrue(items.stream().filter(item -> item == fluidDonor).count() == 1,
                "The source " + profile + " craft must consume exactly one high-pressure fluid " +
                        "combustor, grid " + items);
        helper.assertTrue(items.stream().filter(item -> item == profile.firebox().asItem()).count() == 1,
                "The source " + profile + " craft must consume exactly one " + profile.firebox() +
                        " firebox, grid " + items);
        // The two circuit slots come from the tier circuit tag of the source recipe (LV..IV), so the
        // rebuilt representative items agree while the source tag itself is not guessed here.
        helper.assertTrue(items.stream().filter(item -> item == GTMachines.STEAM_SOLID_BOILER.left()
                        .asStack().getItem()).count() == 0,
                "The large-combustor craft must not silently keep the small-boiler donor, grid " + items);
    }

    private static int findFireboxSlot(GameTestHelper helper, IndustrialCombustorProfile profile,
                                       ShapedRecipe shaped) {
        var ingredients = shaped.getIngredients();
        for (int slot = 0; slot < ingredients.size(); slot++) {
            for (ItemStack stack : ingredients.get(slot).getItems()) {
                if (stack.is(profile.firebox().asItem())) return slot;
            }
        }
        return -1;
    }

    private static void fillFromRecipe(GameTestHelper helper, IndustrialCombustorProfile profile,
                                       ShapedRecipe shaped, TransientCraftingContainer grid) {
        var ingredients = shaped.getIngredients();
        for (int index = 0; index < ingredients.size(); index++) {
            ItemStack[] stacks = ingredients.get(index).getItems();
            helper.assertTrue(stacks.length > 0,
                    "The " + profile + " loaded recipe slot " + index + " must resolve to an item");
            ItemStack stack = stacks[0].copyWithCount(1);
            // ShapedRecipe stores ingredients row-major for its declared width/height.
            int row = index / shaped.getWidth();
            int column = index % shaped.getWidth();
            grid.setItem(row * 3 + column, stack);
        }
        for (int slot = 0; slot < 9; slot++) {
            helper.assertFalse(grid.getItem(slot).isEmpty(),
                    "The rebuilt " + profile + " source grid must fill slot " + slot);
            helper.assertTrue(grid.getItem(slot).getCount() == 1,
                    "The rebuilt " + profile + " source grid must put exactly one item in slot " + slot +
                            ", got " + grid.getItem(slot));
        }
    }

    private static void copy(TransientCraftingContainer from, TransientCraftingContainer to) {
        for (int slot = 0; slot < 9; slot++) to.setItem(slot, from.getItem(slot).copy());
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

    private static String describeGrid(TransientCraftingContainer grid) {
        StringBuilder builder = new StringBuilder("grid=");
        for (int slot = 0; slot < 9; slot++) {
            builder.append(slot).append(':').append(grid.getItem(slot)).append(' ');
        }
        return builder.toString();
    }

    private static String shape(List<Ingredient> ingredients) {
        StringBuilder builder = new StringBuilder("ingredients=");
        for (Ingredient ingredient : ingredients) {
            ItemStack[] stacks = ingredient.getItems();
            builder.append(Arrays.toString(Arrays.stream(stacks).map(ItemStack::toString).toArray()))
                    .append(' ');
        }
        return builder.toString();
    }
}
