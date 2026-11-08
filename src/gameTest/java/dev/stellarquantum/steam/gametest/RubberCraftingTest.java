package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import static dev.stellarquantum.steam.gametest.SteamCraftingTest.fill;
import static dev.stellarquantum.steam.gametest.SteamCraftingTest.grid;

@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public final class RubberCraftingTest {
    @GameTest(template = "empty")
    public static void craftsTheTwoRubberControllers(GameTestHelper helper) {
        ItemStack treatedPlate = ChemicalHelper.get(TagPrefix.plate, GTMaterials.TreatedWood);
        ItemStack steelPlate = ChemicalHelper.get(TagPrefix.plate, GTMaterials.Steel);
        ItemStack steelFrame = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Steel);
        ItemStack treatedFrame = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.TreatedWood);
        ItemStack steelRotor = ChemicalHelper.get(TagPrefix.rotor, GTMaterials.Steel);
        ItemStack steelScrew = ChemicalHelper.get(TagPrefix.screw, GTMaterials.Steel);
        ItemStack ironRotor = ChemicalHelper.get(TagPrefix.rotor, GTMaterials.Iron);
        ItemStack ironScrew = ChemicalHelper.get(TagPrefix.screw, GTMaterials.Iron);
        ItemStack ironRod = ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron);
        ItemStack saw = gtItem("steel_saw");
        ItemStack hammer = gtItem("steel_hammer");
        ItemStack treaterPipe = gtItem("treated_wood_large_fluid_pipe");
        ItemStack woodPipe = gtItem("wood_large_fluid_pipe");

        var wall = grid();
        fill(wall, treatedPlate, hammer, treatedPlate, steelPlate, treatedFrame, steelPlate,
                treatedPlate, gtItem("steel_wrench"), treatedPlate);
        assertCraft(helper, wall, "crafting/reinforced_treated_wood_wall", "reinforced_treated_wood_wall");

        var bottom = grid();
        fill(bottom, treatedPlate, hammer, treatedPlate, ironRod, steelFrame, ironRod,
                treatedPlate, gtItem("steel_wrench"), treatedPlate);
        assertCraft(helper, bottom, "crafting/reinforced_treated_wood_bottom", "reinforced_treated_wood_bottom");

        var coagulation = grid();
        fill(coagulation, treatedPlate, steelRotor, treatedPlate, saw, treaterPipe, hammer,
                treatedPlate, steelScrew, treatedPlate);
        assertCraft(helper, coagulation, "crafting/coagulation_tank", "coagulation_tank");

        var septic = grid();
        fill(septic, new ItemStack(Items.BRICKS), ironRotor, new ItemStack(Items.BRICKS), saw, woodPipe, hammer,
                new ItemStack(Items.BRICKS), ironScrew, new ItemStack(Items.BRICKS));
        assertCraft(helper, septic, "crafting/septic_tank", "septic_tank");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void craftsAllFiveLatexCollectors(GameTestHelper helper) {
        String[] tiers = {"lv", "mv", "hv", "ev", "iv"};
        String[] pipes = {"bronze", "steel", "stainless_steel", "titanium", "tungsten_steel"};
        ItemStack[] glass = {
                new ItemStack(Items.GLASS), new ItemStack(Items.GLASS),
                gtItem("tempered_glass"), gtItem("tempered_glass"), gtItem("laminated_glass")
        };
        for (int index = 0; index < tiers.length; index++) {
            var grid = grid();
            ItemStack pump = gtItem(tiers[index] + "_electric_pump");
            ItemStack hull = gtItem(tiers[index] + "_machine_hull");
            ItemStack pipe = gtItem(pipes[index] + "_normal_fluid_pipe");
            fill(grid, pump, glass[index], pump, pipe, hull, pipe, pump, glass[index], pump);
            assertCraft(helper, grid, "crafting/latex_collector_" + tiers[index],
                    "latex_collector_" + tiers[index]);
        }
        helper.succeed();
    }

    private static ItemStack gtItem(String path) {
        Item item = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("gtceu", path));
        if (item == null) throw new IllegalStateException("Missing GT item gtceu:" + path);
        return new ItemStack(item);
    }

    private static void assertCraft(GameTestHelper helper, TransientCraftingContainer grid,
                                    String recipePath, String outputPath) {
        var recipe = helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid,
                helper.getLevel());
        helper.assertTrue(recipe.isPresent(), "The 3x3 grid must find " + recipePath);
        var found = recipe.orElseThrow();
        helper.assertTrue(found.getId().equals(id(recipePath)), "Unexpected recipe: " + found.getId());
        ItemStack result = found.assemble(grid, helper.getLevel().registryAccess());
        Item expected = ForgeRegistries.ITEMS.getValue(id(outputPath));
        helper.assertTrue(expected != null && result.is(expected) && result.getCount() == 1,
                "Expected exactly one " + outputPath + ", found " + result);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", path);
    }
}
