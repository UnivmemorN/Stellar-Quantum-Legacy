package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTMachines;
import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
            ItemStack bronze = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Bronze);
            ItemStack steel = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Steel);
            assertController(helper, circuit, steel, item("ulv_electric_motor"), "steam_wire_mill");
            assertController(helper, circuit, bronze, GTMachines.STEAM_COMPRESSOR.left().asStack(), "steam_compressor");
            assertController(helper, circuit, bronze, item("ulv_electric_pump"), "steam_ore_washer");
            assertController(helper, circuit, bronze, item("ulv_conveyor_module"), "steam_mixer");
            assertController(helper, circuit, bronze, item("ulv_robot_arm"), "steam_sifter");
            assertController(helper, circuit, bronze, item("ulv_electric_piston"), "steam_lathe");
            assertController(helper, circuit, steel, item("ulv_electric_piston"), "steam_bender");
            assertController(helper, circuit, bronze, GTMachines.STEAM_HAMMER.left().asStack(), "steam_hammer");
            assertController(helper, circuit, bronze, GTMachines.STEAM_EXTRACTOR.left().asStack(), "steam_extractor");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void craftsWroughtIronSmallGearForUlvPiston(GameTestHelper helper) {
        ItemStack gear = ChemicalHelper.get(TagPrefix.gearSmall, GTMaterials.WroughtIron);
        helper.assertFalse(gear.isEmpty(), "The wrought iron small gear must be registered through GTM's gearSmall prefix");
        helper.assertTrue(gear.is(gtItem("small_wrought_iron_gear").getItem()), "Unexpected small gear item " + gear);
        var grid = grid();
        // Independent placement of GTM's own small-gear pattern: rod / hammer, plate, wire cutter / rod.
        grid.setItem(1, ChemicalHelper.get(TagPrefix.rod, GTMaterials.WroughtIron));
        grid.setItem(3, gtItem("steel_hammer"));
        grid.setItem(4, ChemicalHelper.get(TagPrefix.plate, GTMaterials.WroughtIron));
        grid.setItem(5, gtItem("steel_wire_cutter"));
        grid.setItem(7, ChemicalHelper.get(TagPrefix.rod, GTMaterials.WroughtIron));
        var recipe = helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(recipe.isPresent(),
                "A wrought iron small gear must be craftable through the real recipe manager, not only registered");
        var found = recipe.orElseThrow();
        helper.assertTrue(found.getId().getNamespace().equals("gtceu"),
                "Expected GTM's own wrought iron small gear recipe, found " + found.getId());
        ItemStack result = found.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(gear.getItem()) && result.getCount() == 1,
                "Expected exactly one wrought iron small gear, found " + result);
        var remains = found.getRemainingItems(grid);
        helper.assertTrue(remains.get(3).is(grid.getItem(3).getItem())
                        && remains.get(5).is(grid.getItem(5).getItem()),
                "The small gear recipe must return both crafting tools");
        helper.assertTrue(remains.get(1).isEmpty() && remains.get(4).isEmpty() && remains.get(7).isEmpty(),
                "The small gear recipe must consume the plate and rods");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void craftsUlvPistonAndRejectsMissingGear(GameTestHelper helper) {
        var plate = ChemicalHelper.get(TagPrefix.plate, GTMaterials.WroughtIron);
        var pipe = ChemicalHelper.get(TagPrefix.pipeTinyFluid, GTMaterials.Bronze);
        var rod = ChemicalHelper.get(TagPrefix.rod, GTMaterials.WroughtIron);
        var grid = grid();
        // Independent bill of materials: PPP / CRR / CMG.
        fill(grid, plate, plate, plate, pipe, rod, rod, pipe, item("ulv_electric_motor"),
                ChemicalHelper.get(TagPrefix.gearSmall, GTMaterials.WroughtIron));
        assertCraft(helper, grid, "ulv_electric_piston", "ulv_electric_piston");
        grid.setItem(8, ItemStack.EMPTY);
        assertNotCrafted(helper, grid, "ulv_electric_piston",
                "A ULV piston must not be craftable without the wrought iron small gear");
        grid.setItem(8, ChemicalHelper.get(TagPrefix.gearSmall, GTMaterials.Steel));
        assertNotCrafted(helper, grid, "ulv_electric_piston",
                "A steel small gear cannot replace the wrought iron small gear");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void craftsUlvRobotArmAndRejectsMissingPiston(GameTestHelper helper) {
        var pipe = ChemicalHelper.get(TagPrefix.pipeTinyFluid, GTMaterials.Bronze);
        var motor = item("ulv_electric_motor");
        var rod = ChemicalHelper.get(TagPrefix.rod, GTMaterials.WroughtIron);
        var grid = grid();
        // Independent bill of materials: CCC / MRM / PXR; the vacuum tube occupies the ULV circuit slot.
        fill(grid, pipe, pipe, pipe, motor, rod, motor, item("ulv_electric_piston"),
                GTItems.VACUUM_TUBE.asStack(), rod);
        assertCraft(helper, grid, "ulv_robot_arm", "ulv_robot_arm");
        grid.setItem(6, ItemStack.EMPTY);
        assertNotCrafted(helper, grid, "ulv_robot_arm",
                "A ULV robot arm must not be craftable without the ULV piston");
        grid.setItem(6, GTItems.ELECTRIC_PISTON_LV.asStack());
        assertNotCrafted(helper, grid, "ulv_robot_arm", "An LV piston cannot replace the ULV piston");
        helper.succeed();
    }

    // Either no recipe matches, or the matched recipe must produce something other than the forbidden product.
    private static void assertNotCrafted(GameTestHelper helper, TransientCraftingContainer grid, String product,
                                         String message) {
        ItemStack output = helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel())
                .map(recipe -> recipe.assemble(grid, helper.getLevel().registryAccess()))
                .orElse(ItemStack.EMPTY);
        helper.assertFalse(output.is(item(product).getItem()), message);
    }

    @GameTest(template = "empty")
    public static void craftsUlvConveyorWithMixedWool(GameTestHelper helper) {
        var grid = grid();
        var white = new ItemStack(Items.WHITE_WOOL);
        var blue = new ItemStack(Items.BLUE_WOOL);
        var motor = item("ulv_electric_motor");
        fill(grid, white, blue, white, motor, ChemicalHelper.get(TagPrefix.pipeTinyFluid, GTMaterials.Bronze),
                motor, blue, white, blue);
        assertCraft(helper, grid, "ulv_conveyor_module", "ulv_conveyor_module");
        grid.setItem(5, GTItems.ELECTRIC_MOTOR_LV.asStack());
        assertRejected(helper, grid, "ulv_conveyor_module", "The conveyor requires two ULV motors");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void craftsPorcelainKilnsAndReturnsToolsAndBuckets(GameTestHelper helper) {
        ItemStack tile = item("galvanized_porcelain_tiles");
        ItemStack wrench = gtItem("steel_wrench");
        for (String machine : new String[]{"alloy_kiln", "brick_kiln", "primitive_furnace"}) {
            ItemStack edge = switch (machine) {
                case "alloy_kiln" -> new ItemStack(Items.LAVA_BUCKET);
                case "brick_kiln" -> ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Steel);
                default -> new ItemStack(Items.FURNACE);
            };
            var grid = grid();
            fill(grid, tile, edge, tile, edge, wrench, edge, tile, edge, tile);
            var remains = craft(helper, grid, "crafting/" + machine, machine);
            for (int slot = 0; slot < remains.size(); slot++) {
                var left = remains.get(slot);
                if (slot == 4) helper.assertTrue(left.is(wrench.getItem()), machine + " must return the wrench");
                else if (machine.equals("alloy_kiln") && slot % 2 == 1) {
                    helper.assertTrue(left.is(Items.BUCKET) && left.getCount() == 1, "Missing bucket at " + slot);
                } else helper.assertTrue(left.isEmpty(), machine + " must consume ingredient at " + slot);
            }
        }
        for (String hatch : new String[]{"primitive_import_hatch", "primitive_export_hatch"}) {
            var grid = grid(2);
            var hammer = gtItem("steel_hammer");
            boolean input = hatch.equals("primitive_import_hatch");
            fill(grid, input ? wrench : hammer, input ? hammer : wrench, new ItemStack(Items.CHEST), tile);
            var remains = craft(helper, grid, "crafting/" + hatch, hatch);
            helper.assertTrue(remains.get(0).is(grid.getItem(0).getItem()) && remains.get(1).is(grid.getItem(1).getItem())
                    && remains.get(2).isEmpty() && remains.get(3).isEmpty(), "Hatch must return both tools");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void craftsBothIndustrialFurnaceControllers(GameTestHelper helper) {
        var plate = ChemicalHelper.get(TagPrefix.plate, GTMaterials.Steel);
        var frame = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Steel);
        var circuit = GTItems.ELECTRONIC_CIRCUIT_LV.asStack();
        for (String furnace : new String[]{"coke_oven", "primitive_blast_furnace"}) {
            var grid = grid();
            var core = gtItem(furnace);
            fill(grid, plate, plate, plate, circuit, frame, circuit, core, core, core);
            assertCraft(helper, grid, "crafting/industrial_" + furnace, "industrial_" + furnace);
        }
        helper.succeed();
    }

    private static ItemStack gtItem(String gtItem) {
        return new ItemStack(ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("gtceu", gtItem)));
    }

    @GameTest(template = "empty")
    public static void craftsUlvPumpAndReturnsBothTools(GameTestHelper helper) {
        var grid = grid();
        ItemStack wool = new ItemStack(Items.WHITE_WOOL);
        ItemStack driver = new ItemStack(ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("gtceu:steel_screwdriver")));
        ItemStack wrench = new ItemStack(ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("gtceu:steel_wrench")));
        fill(grid, ChemicalHelper.get(TagPrefix.screw, GTMaterials.WroughtIron),
                ChemicalHelper.get(TagPrefix.rotor, GTMaterials.WroughtIron), wool, driver,
                ChemicalHelper.get(TagPrefix.pipeNormalFluid, GTMaterials.Copper), wrench,
                wool, item("ulv_electric_motor"), ChemicalHelper.get(TagPrefix.pipeTinyFluid, GTMaterials.Bronze));
        var remains = craft(helper, grid, "ulv_electric_pump", "ulv_electric_pump");
        for (int slot = 0; slot < 9; slot++) {
            if (slot == 3 || slot == 5) {
                ItemStack tool = remains.get(slot);
                helper.assertTrue(tool.is(grid.getItem(slot).getItem()) && tool.getCount() == 1,
                        "Pump must return its crafting tool in slot " + slot);
            } else {
                helper.assertTrue(remains.get(slot).isEmpty(), "Pump must consume component in slot " + slot);
            }
        }
        grid.setItem(7, GTItems.ELECTRIC_MOTOR_LV.asStack());
        assertRejected(helper, grid, "ulv_electric_pump", "A pump needs the ULV motor");
        helper.succeed();
    }

    private static void assertController(GameTestHelper helper, ItemStack circuit, ItemStack frame, ItemStack center,
                                         String path) {
        assertCraft(helper, controllerGrid(circuit, frame, center), "crafting/" + path, path);
    }

    @GameTest(template = "empty")
    public static void rejectsWrongControllerTier(GameTestHelper helper) {
        var grid = controllerGrid(GTItems.VACUUM_TUBE.asStack());
        grid.setItem(4, GTItems.ELECTRIC_MOTOR_LV.asStack());
        assertRejected(helper, grid, CONTROLLER_RECIPE, "An LV motor cannot replace the ULV motor");
        grid = controllerGrid(GTItems.ELECTRONIC_CIRCUIT_LV.asStack());
        assertRejected(helper, grid, CONTROLLER_RECIPE, "LV circuits cannot replace ULV circuits");
        // The lathe controller needs bronze frames and the bender controller needs steel frames;
        // both take the ULV electric piston in the centre slot.
        ItemStack bronze = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Bronze);
        ItemStack steel = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Steel);
        ItemStack piston = item("ulv_electric_piston");
        ItemStack tube = GTItems.VACUUM_TUBE.asStack();
        assertRejected(helper, controllerGrid(tube, steel, piston), "crafting/steam_lathe",
                "Steel frames cannot replace the bronze frames of the lathe controller");
        assertRejected(helper, controllerGrid(tube, bronze, piston), "crafting/steam_bender",
                "Bronze frames cannot replace the steel frames of the bender controller");
        assertRejected(helper, controllerGrid(tube, bronze, GTItems.ELECTRIC_PISTON_LV.asStack()),
                "crafting/steam_lathe", "An LV piston cannot replace the ULV piston of the lathe controller");
        assertRejected(helper, controllerGrid(tube, steel, GTItems.ELECTRIC_PISTON_LV.asStack()),
                "crafting/steam_bender", "An LV piston cannot replace the ULV piston of the bender controller");
        helper.succeed();
    }

    private static TransientCraftingContainer controllerGrid(ItemStack circuit) {
        return controllerGrid(circuit, ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Bronze), item("ulv_electric_motor"));
    }

    private static TransientCraftingContainer controllerGrid(ItemStack circuit, ItemStack frame, ItemStack center) {
        var grid = grid();
        // Independent bill of materials: CGC / FMF / CGC.
        ItemStack casing = GTBlocks.CASING_BRONZE_BRICKS.asStack();
        fill(grid, casing, circuit, casing, frame, center, frame, casing, circuit, casing);
        return grid;
    }

    private static void assertCraft(GameTestHelper helper, TransientCraftingContainer grid, String recipePath,
                                    String outputPath) {
        helper.assertTrue(craft(helper, grid, recipePath, outputPath).stream().allMatch(ItemStack::isEmpty),
                "These ingredients must not return tools or containers");
    }

    private static NonNullList<ItemStack> craft(GameTestHelper helper, TransientCraftingContainer grid,
                                                String recipePath, String outputPath) {
        var recipe = helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(recipe.isPresent(), "The 3x3 grid must find " + recipePath + " through normal crafting lookup");
        var found = recipe.orElseThrow();
        helper.assertTrue(found.getId().equals(id(recipePath)), "Unexpected recipe: " + found.getId());
        ItemStack result = found.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(item(outputPath).getItem()) && result.getCount() == 1,
                "Expected exactly one " + outputPath + ", found " + result);
        assertInputsIntact(helper, grid);
        return found.getRemainingItems(grid);
    }

    private static void assertRejected(GameTestHelper helper, TransientCraftingContainer grid, String path,
                                       String message) {
        var recipe = helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertFalse(recipe.filter(value -> value.getId().equals(id(path))).isPresent(), message);
        assertInputsIntact(helper, grid);
    }

    private static void assertInputsIntact(GameTestHelper helper, TransientCraftingContainer grid) {
        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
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
        return grid(3);
    }

    private static TransientCraftingContainer grid(int width) {
        return new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override
            public ItemStack quickMoveStack(Player player, int slot) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean stillValid(Player player) {
                return true;
            }
        }, width, width);
    }
}
