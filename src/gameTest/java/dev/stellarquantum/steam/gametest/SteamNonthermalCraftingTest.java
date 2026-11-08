package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamBasicMaterials;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.SteamWoodBlocks;
import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamNonthermalCraftingTest {
    @GameTest(template = "empty")
    public static void craftsBothNonthermalControllers(GameTestHelper helper) {
        var casing = GTBlocks.CASING_BRONZE_BRICKS.asStack();
        var firebox = GTBlocks.FIREBOX_BRONZE.asStack();
        var circuit = GTItems.VACUUM_TUBE.asStack();
        var smelter = GTMachines.STEAM_ALLOY_SMELTER.left().asStack();
        var grid = SteamCraftingTest.grid();
        SteamCraftingTest.fill(grid, casing, circuit, casing, firebox, smelter, firebox, casing, circuit, casing);
        SteamCraftingTest.assertCraft(helper, grid, "crafting/steam_alloy_furnace", "steam_alloy_furnace");

        var wall = SteamWoodBlocks.SEALED_WOOD_WALL.asStack();
        var frame = ChemicalHelper.get(TagPrefix.frameGt, SteamBasicMaterials.SEALED_WOOD);
        helper.assertFalse(frame.isEmpty(), "The sealed wood frame must exist for the brewing controller recipe");
        var pump = SteamItems.ULV_ELECTRIC_PUMP.asStack();
        grid = SteamCraftingTest.grid();
        SteamCraftingTest.fill(grid, wall, circuit, wall, frame, pump, frame, wall, circuit, wall);
        SteamCraftingTest.assertCraft(helper, grid, "crafting/steam_brewing", "steam_brewing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void craftsBothSealedWoodCasings(GameTestHelper helper) {
        var plate = ChemicalHelper.get(TagPrefix.plate, SteamBasicMaterials.SEALED_WOOD);
        var treatedFrame = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.TreatedWood);
        var ironFrame = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Iron);
        var screw = ChemicalHelper.get(TagPrefix.screw, GTMaterials.Iron);
        helper.assertFalse(plate.isEmpty() || treatedFrame.isEmpty() || ironFrame.isEmpty() || screw.isEmpty(),
                "All sealed wood casing ingredients must exist");
        var hammer = gtItem("steel_hammer");
        var wrench = gtItem("steel_wrench");

        var wallGrid = SteamCraftingTest.grid();
        SteamCraftingTest.fill(wallGrid, plate, hammer, plate, plate, treatedFrame, plate, plate, wrench, plate);
        var wallRemains = craft(helper, wallGrid, "crafting/sealed_wood_wall", "sealed_wood_wall");
        helper.assertTrue(wallRemains.get(1).is(hammer.getItem()) && wallRemains.get(7).is(wrench.getItem()),
                "The sealed wood wall recipe must return the hammer and wrench");
        helper.assertTrue(wallRemains.get(0).isEmpty() && wallRemains.get(3).isEmpty() &&
                        wallRemains.get(5).isEmpty() && wallRemains.get(8).isEmpty(),
                "The sealed wood wall recipe must consume its plates");

        var bottomGrid = SteamCraftingTest.grid();
        SteamCraftingTest.fill(bottomGrid, plate, screw, plate, hammer, ironFrame, wrench, plate, screw, plate);
        var bottomRemains = craft(helper, bottomGrid, "crafting/sealed_wood_bottom", "sealed_wood_bottom");
        helper.assertTrue(bottomRemains.get(3).is(hammer.getItem()) && bottomRemains.get(5).is(wrench.getItem()),
                "The sealed wood bottom recipe must return the hammer and wrench");
        helper.assertTrue(bottomRemains.get(0).isEmpty() && bottomRemains.get(2).isEmpty() &&
                        bottomRemains.get(4).isEmpty() && bottomRemains.get(6).isEmpty() &&
                        bottomRemains.get(8).isEmpty(), "The sealed wood bottom recipe must consume its components");
        helper.succeed();
    }

    private static NonNullList<ItemStack> craft(GameTestHelper helper, TransientCraftingContainer grid,
                                                String recipePath, String itemPath) {
        var found = helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(), "The grid must find " + recipePath + " through normal crafting lookup");
        var recipe = found.orElseThrow();
        helper.assertTrue(recipe.getId().equals(id(recipePath)), "Unexpected recipe " + recipe.getId());
        var result = recipe.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(ForgeRegistries.ITEMS.getValue(id(itemPath))) && result.getCount() == 1,
                "Expected exactly one " + itemPath + ", found " + result);
        return recipe.getRemainingItems(grid);
    }

    private static ItemStack gtItem(String path) {
        var item = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("gtceu", path));
        if (item == null) throw new IllegalStateException("Missing test tool gtceu:" + path);
        return new ItemStack(item);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
