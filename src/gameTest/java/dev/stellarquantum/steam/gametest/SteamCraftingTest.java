package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class SteamCraftingTest {
    // GTM publishes the multiblock preview under the controller's item ID in EMI.
    private static final String CONTROLLER_RECIPE = "crafting/steam_centrifuge";

    @GameTest(template = "empty")
    public static void craftsUlvMotor(GameTestHelper helper) {
        var grid = grid();
        // Independent bill of materials: CWR / WMW / RWC.
        ItemStack pipe = ChemicalHelper.get(TagPrefix.pipeTinyFluid, GTMaterials.Bronze);
        ItemStack wire = ChemicalHelper.get(TagPrefix.wireGtSingle, GTMaterials.Lead);
        ItemStack rod = ChemicalHelper.get(TagPrefix.rod, GTMaterials.WroughtIron);
        ItemStack magnet = ChemicalHelper.get(TagPrefix.rod, GTMaterials.IronMagnetic);
        fill(grid, pipe, wire, rod, wire, magnet, wire, rod, wire, pipe);
        assertCraft(helper, grid, "ulv_electric_motor", "ulv_electric_motor");
        grid.setItem(4, rod.copy());
        assertRejected(helper, grid, "ulv_electric_motor", "An ordinary wrought iron rod cannot replace the magnet");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void craftsControllerWithEitherUlvCircuit(GameTestHelper helper) {
        for (ItemStack circuit : new ItemStack[]{GTItems.VACUUM_TUBE.asStack(), GTItems.NAND_CHIP_ULV.asStack()}) {
            assertCraft(helper, controllerGrid(circuit), CONTROLLER_RECIPE, "steam_centrifuge");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void rejectsWrongControllerTier(GameTestHelper helper) {
        var grid = controllerGrid(GTItems.VACUUM_TUBE.asStack());
        grid.setItem(4, GTItems.ELECTRIC_MOTOR_LV.asStack());
        assertRejected(helper, grid, CONTROLLER_RECIPE, "An LV motor cannot replace the ULV motor");
        grid = controllerGrid(GTItems.ELECTRONIC_CIRCUIT_LV.asStack());
        assertRejected(helper, grid, CONTROLLER_RECIPE, "LV circuits cannot replace ULV circuits");
        helper.succeed();
    }

    private static TransientCraftingContainer controllerGrid(ItemStack circuit) {
        var grid = grid();
        // Independent bill of materials: CGC / FMF / CGC.
        ItemStack casing = GTBlocks.CASING_BRONZE_BRICKS.asStack();
        ItemStack frame = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Bronze);
        fill(grid, casing, circuit, casing, frame, item("ulv_electric_motor"), frame, casing, circuit, casing);
        return grid;
    }

    private static void assertCraft(GameTestHelper helper, TransientCraftingContainer grid, String recipePath,
                                    String outputPath) {
        var recipe = helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(recipe.isPresent(), "The 3x3 grid must find " + recipePath + " through normal crafting lookup");
        var found = recipe.orElseThrow();
        helper.assertTrue(found.getId().equals(id(recipePath)), "Unexpected recipe: " + found.getId());
        ItemStack result = found.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(item(outputPath).getItem()) && result.getCount() == 1,
                "Expected exactly one " + outputPath + ", found " + result);
        helper.assertTrue(found.getRemainingItems(grid).stream().allMatch(ItemStack::isEmpty),
                "These ingredients must not return tools or containers");
        assertInputsIntact(helper, grid);
    }

    private static void assertRejected(GameTestHelper helper, TransientCraftingContainer grid, String path,
                                       String message) {
        var recipe = helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertFalse(recipe.filter(value -> value.getId().equals(id(path))).isPresent(), message);
        assertInputsIntact(helper, grid);
    }

    private static void assertInputsIntact(GameTestHelper helper, TransientCraftingContainer grid) {
        for (int slot = 0; slot < 9; slot++) {
            helper.assertTrue(!grid.getItem(slot).isEmpty() && grid.getItem(slot).getCount() == 1,
                    "Crafting lookup/preview must leave ingredient " + slot + " intact");
        }
    }

    private static void fill(TransientCraftingContainer grid, ItemStack... ingredients) {
        for (int slot = 0; slot < ingredients.length; slot++) {
            if (ingredients[slot].isEmpty()) {
                throw new IllegalStateException("Missing test ingredient at slot " + slot);
            }
            grid.setItem(slot, ingredients[slot].copy());
        }
    }

    private static ItemStack item(String path) {
        var key = id(path);
        if (!ForgeRegistries.ITEMS.containsKey(key)) {
            throw new IllegalStateException("Missing test ingredient " + key);
        }
        return new ItemStack(ForgeRegistries.ITEMS.getValue(key));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", path);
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
}
