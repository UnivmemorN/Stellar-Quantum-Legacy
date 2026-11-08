package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import dev.stellarquantum.steam.SteamUtilities;
import dev.stellarquantum.steam.StorageUpgrades;
import dev.stellarquantum.steam.UtilityBlocks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Arrays;
import java.util.List;

/**
 * Recipe-level checks: the four upgrades keep the 1.9 assembler inputs, soldering amounts,
 * durations and EU/t; the solar boiler workbench recipe really uses the steel single cable item;
 * and both 1.9 casings keep their original <code>PhP/QFQ/PwP</code> workbench layout and parts.
 */
@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class UtilityRecipeTest {
    private static final ResourceLocation STEEL_CABLE =
            ResourceLocation.fromNamespaceAndPath("gtceu", "steel_single_cable");

    @GameTest(template = "empty")
    public static void assemblerUpgradesKeepSourceInputsAndPower(GameTestHelper helper) {
        checkAssembler(helper, "storage_upgrade_tier_1", StorageUpgrades.STORAGE_UPGRADE_TIER_1.get(),
                200, 30, new Item[]{
                        input(TagPrefix.plate, GTMaterials.Steel),
                        input(TagPrefix.wireFine, GTMaterials.RedAlloy),
                        input(TagPrefix.gear, GTMaterials.WroughtIron)},
                new int[]{4, 16, 2}, 144);
        checkAssembler(helper, "storage_upgrade_tier_2", StorageUpgrades.STORAGE_UPGRADE_TIER_2.get(),
                400, 120, new Item[]{
                        input(TagPrefix.plate, GTMaterials.Aluminium),
                        input(TagPrefix.wireFine, GTMaterials.Aluminium),
                        input(TagPrefix.plate, GTMaterials.RoseGold),
                        input(TagPrefix.gear, GTMaterials.Steel)},
                new int[]{4, 16, 4, 2}, 288);
        checkAssembler(helper, "storage_upgrade_tier_3", StorageUpgrades.STORAGE_UPGRADE_TIER_3.get(),
                600, 480, new Item[]{
                        input(TagPrefix.plate, GTMaterials.StainlessSteel),
                        input(TagPrefix.wireFine, GTMaterials.Electrum),
                        input(TagPrefix.gear, GTMaterials.StainlessSteel)},
                new int[]{4, 8, 2}, 576);
        checkAssembler(helper, "void_upgrade", StorageUpgrades.VOID_UPGRADE.get(),
                300, 120, new Item[]{
                        input(TagPrefix.plate, GTMaterials.Iron),
                        input(TagPrefix.wireFine, GTMaterials.Copper),
                        Items.GLASS_BOTTLE,
                        input(TagPrefix.gear, GTMaterials.Bronze)},
                new int[]{4, 8, 1, 1}, 144);
        // The upgrades are assembler-only in 1.9; none of them may reappear as a workbench recipe.
        for (String name : List.of("storage_upgrade_tier_1", "storage_upgrade_tier_2",
                "storage_upgrade_tier_3", "void_upgrade")) {
            helper.assertTrue(helper.getLevel().getRecipeManager().byKey(id("crafting/" + name)).isEmpty(),
                    name + " must stay an assembler recipe, not a workbench recipe");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void solarBoilerRecipeUsesSteelSingleCable(GameTestHelper helper) {
        Item cable = ForgeRegistries.ITEMS.getValue(STEEL_CABLE);
        helper.assertTrue(cable != null, "The modern steel single cable item must be registered");
        var recipe = helper.getLevel().getRecipeManager()
                .byKey(id("crafting/steam_solar_boiler")).orElse(null);
        helper.assertTrue(recipe instanceof ShapedRecipe, "Missing the solar boiler workbench recipe");
        ShapedRecipe shaped = (ShapedRecipe) recipe;
        long cableSlots = shaped.getIngredients().stream()
                .filter(ingredient -> ingredient.test(new ItemStack(cable)))
                .count();
        helper.assertTrue(cableSlots == 4,
                "The solar boiler recipe must use four steel single cables, found " + cableSlots);
        helper.assertTrue(shaped.getResultItem(helper.getLevel().registryAccess()).is(
                        SteamUtilities.STEAM_SOLAR_BOILER.getBlock().asItem()),
                "The solar boiler recipe must output the controller");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void casingRecipesLoadWithToolKeys(GameTestHelper helper) {
        for (String path : List.of("crafting/solar_collector", "crafting/tank_wall")) {
            var recipe = helper.getLevel().getRecipeManager().byKey(id(path)).orElse(null);
            helper.assertTrue(recipe instanceof ShapedRecipe, "Missing casing recipe " + path);
            helper.assertTrue(((ShapedRecipe) recipe).getIngredients().size() == 9,
                    "Casing recipe " + path + " must keep the nine-slot 1.9 pattern");
        }
        helper.succeed();
    }

    /**
     * Drives the two casing recipes through the real crafting recipe manager (ingredient matching,
     * {@code matches} and {@code assemble}) with the 1.9 <code>PhP/QFQ/PwP</code> layout, and proves
     * that the F slot cannot be satisfied by a neighbouring material form.
     */
    @GameTest(template = "empty")
    public static void casingRecipesKeepSourcePartsAndRejectSubstitutes(GameTestHelper helper) {
        Item hammer = gtItem(helper, "steel_hammer");
        Item wrench = gtItem(helper, "steel_wrench");
        Item tinRoundItem = gtItem(helper, "tin_round");
        Item ironFrameItem = gtItem(helper, "iron_frame");
        ItemStack ironScrew = ChemicalHelper.get(TagPrefix.screw, GTMaterials.Iron);
        ItemStack tinRound = ChemicalHelper.get(TagPrefix.round, GTMaterials.Tin);
        ItemStack copperPipe = ChemicalHelper.get(TagPrefix.pipeNormalFluid, GTMaterials.Copper);
        ItemStack rubberPlate = ChemicalHelper.get(TagPrefix.plate, GTMaterials.Rubber);
        ItemStack ironFrame = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Iron);

        helper.assertTrue(!tinRound.isEmpty() && tinRound.is(tinRoundItem),
                "GENERATE_ROUND must expose the tin round used by the 1.9 casing, found " + tinRound);
        helper.assertTrue(!ironFrame.isEmpty() && ironFrame.is(ironFrameItem),
                "GENERATE_FRAME must expose the iron frame used by the 1.9 casing, found " + ironFrame);

        // Source solar collector: P=iron screw, Q=round tin, F=normal copper fluid pipe.
        assertCasing(helper, "crafting/solar_collector", UtilityBlocks.SOLAR_COLLECTOR.asItem(),
                ironScrew, tinRound, copperPipe, new ItemStack(hammer), new ItemStack(wrench));
        // Source tank wall: P=rubber plate, Q=iron screw, F=iron frame.
        assertCasing(helper, "crafting/tank_wall", UtilityBlocks.TANK_WALL.asItem(),
                rubberPlate, ironScrew, ironFrame, new ItemStack(hammer), new ItemStack(wrench));

        // This round's regression: both casings had been rewritten with a nearby material form.
        assertCasingRejects(helper, "crafting/solar_collector", UtilityBlocks.SOLAR_COLLECTOR.asItem(),
                ironScrew, tinRound, ChemicalHelper.get(TagPrefix.plate, GTMaterials.Copper),
                new ItemStack(hammer), new ItemStack(wrench),
                "A copper plate must not replace the source normal copper fluid pipe");
        assertCasingRejects(helper, "crafting/tank_wall", UtilityBlocks.TANK_WALL.asItem(),
                rubberPlate, ironScrew, ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Steel),
                new ItemStack(hammer), new ItemStack(wrench),
                "A steel frame must not replace the source iron frame");
        helper.succeed();
    }

    private static void assertCasing(GameTestHelper helper, String recipePath, Item expected,
                                     ItemStack corner, ItemStack side, ItemStack center,
                                     ItemStack hammer, ItemStack wrench) {
        TransientCraftingContainer grid = casingGrid(corner, side, center, hammer, wrench);
        var recipe = helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(recipe.isPresent(), "No workbench recipe matches " + recipePath);
        CraftingRecipe found = recipe.orElseThrow();
        helper.assertTrue(found.getId().equals(id(recipePath)),
                "Unexpected workbench recipe " + found.getId() + " for " + recipePath);
        helper.assertTrue(found.matches(grid, helper.getLevel()),
                recipePath + " must accept the 1.9 PhP/QFQ/PwP layout");
        ItemStack result = found.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(expected) && result.getCount() == 1,
                recipePath + " must output exactly one " + expected + ", found " + result);
        var remains = found.getRemainingItems(grid);
        helper.assertTrue(remains.get(1).is(hammer.getItem()) && remains.get(1).getCount() == 1,
                recipePath + " must return the hammer in the top row");
        helper.assertTrue(remains.get(7).is(wrench.getItem()) && remains.get(7).getCount() == 1,
                recipePath + " must return the wrench in the bottom row");
        for (int slot : new int[]{0, 2, 3, 4, 5, 6, 8}) {
            helper.assertTrue(remains.get(slot).isEmpty(),
                    recipePath + " must consume the source ingredient in slot " + slot);
        }
    }

    private static void assertCasingRejects(GameTestHelper helper, String recipePath, Item expected,
                                            ItemStack corner, ItemStack side, ItemStack center,
                                            ItemStack hammer, ItemStack wrench, String message) {
        TransientCraftingContainer grid = casingGrid(corner, side, center, hammer, wrench);
        var recipe = helper.getLevel().getRecipeManager().byKey(id(recipePath)).orElse(null);
        helper.assertTrue(recipe instanceof CraftingRecipe, "Missing casing recipe " + recipePath);
        helper.assertFalse(((CraftingRecipe) recipe).matches(grid, helper.getLevel()),
                message + " (" + recipePath + " still matched)");
        helper.assertFalse(helper.getLevel().getRecipeManager()
                        .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel())
                        .map(found -> found.assemble(grid, helper.getLevel().registryAccess()))
                        .filter(output -> output.is(expected))
                        .isPresent(),
                message + " (crafting lookup still produced " + expected + ")");
    }

    private static TransientCraftingContainer casingGrid(ItemStack corner, ItemStack side, ItemStack center,
                                                         ItemStack hammer, ItemStack wrench) {
        // The 1.9 casing layout is PhP / QFQ / PwP: P in the four corners, Q left and right of F.
        TransientCraftingContainer grid = SteamCraftingTest.grid();
        SteamCraftingTest.fill(grid, corner, hammer, corner, side, center, side, corner, wrench, corner);
        return grid;
    }

    private static Item gtItem(GameTestHelper helper, String path) {
        Item item = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("gtceu", path));
        helper.assertTrue(item != null, "gtceu:" + path + " must be registered");
        return item;
    }

    private static Item input(TagPrefix prefix, Material material) {
        return ChemicalHelper.get(prefix, material).getItem();
    }

    private static void checkAssembler(GameTestHelper helper, String path, Item result, int duration,
                                       long eut, Item[] expectedItems, int[] expectedItemAmounts,
                                       int solderingAlloy) {
        var recipe = helper.getLevel().getRecipeManager().byKey(id("assembler/" + path)).orElse(null);
        helper.assertTrue(recipe instanceof GTRecipe, "Missing GT assembler recipe " + path);
        GTRecipe gt = (GTRecipe) recipe;
        helper.assertTrue(gt.getType() == GTRecipeTypes.ASSEMBLER_RECIPES,
                path + " must use the assembler, found " + gt.getType());
        helper.assertTrue(gt.duration == duration,
                path + " must run " + duration + " ticks, found " + gt.duration);
        helper.assertTrue(gt.getInputEUt().getTotalEU() == eut,
                path + " must use " + eut + " EU/t, found " + gt.getInputEUt().getTotalEU());

        boolean[] matched = new boolean[expectedItems.length];
        for (Content content : gt.getInputContents(ItemRecipeCapability.CAP)) {
            Object value = content.getContent();
            helper.assertTrue(value instanceof SizedIngredient,
                    path + " contains an unexpected item ingredient " + value);
            SizedIngredient ingredient = (SizedIngredient) value;
            int index = -1;
            for (int i = 0; i < expectedItems.length; i++) {
                if (matched[i]) continue;
                for (ItemStack candidate : ingredient.getItems()) {
                    if (candidate.is(expectedItems[i])) {
                        index = i;
                        break;
                    }
                }
                if (index >= 0) break;
            }
            helper.assertTrue(index >= 0,
                    path + " has an unexpected input " + Arrays.toString(ingredient.getItems()));
            matched[index] = true;
            helper.assertTrue(ingredient.getAmount() == expectedItemAmounts[index],
                    path + " must use " + expectedItemAmounts[index] + " of " +
                            expectedItems[index] + ", found " + ingredient.getAmount());
        }
        for (int i = 0; i < matched.length; i++) {
            helper.assertTrue(matched[i], path + " is missing input " + expectedItems[i]);
        }

        List<Content> fluids = gt.getInputContents(FluidRecipeCapability.CAP);
        helper.assertTrue(fluids.size() == 1, path + " must have one fluid input");
        Object fluidValue = fluids.get(0).getContent();
        helper.assertTrue(fluidValue instanceof FluidIngredient,
                path + " contains an unexpected fluid ingredient " + fluidValue);
        FluidIngredient fluid = (FluidIngredient) fluidValue;
        helper.assertTrue(fluid.getAmount() == solderingAlloy,
                path + " must use " + solderingAlloy + " mB of solder, found " + fluid.getAmount());
        helper.assertTrue(fluid.getStacks().length > 0 &&
                        fluid.getStacks()[0].getFluid() == GTMaterials.SolderingAlloy.getFluid(),
                path + " must use soldering alloy");

        List<Content> outputs = gt.getOutputContents(ItemRecipeCapability.CAP);
        helper.assertTrue(outputs.size() == 1, path + " must have one item output");
        ItemStack[] outputItems = ItemRecipeCapability.CAP.of(outputs.get(0).getContent()).getItems();
        helper.assertTrue(outputItems.length == 1, path + " must have one concrete item output");
        ItemStack output = outputItems[0];
        helper.assertTrue(output.is(result) && output.getCount() == 1,
                path + " must output one " + result + ", found " + output);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", path);
    }
}
