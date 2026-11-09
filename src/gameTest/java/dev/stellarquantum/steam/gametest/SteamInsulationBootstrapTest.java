package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.steam.SimpleSteamMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.SteamMachines;
import dev.stellarquantum.steam.SteamProcessHatches;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

import static dev.stellarquantum.steam.gametest.SteamTestRig.count;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SteamInsulationBootstrapTest {
    private static final BlockPos CONTROLLER = new BlockPos(2, 2, 0);
    private static final BlockPos ENERGY = new BlockPos(2, 1, 0);
    private static final BlockPos FLUID_IN = new BlockPos(1, 1, 0);
    private static final BlockPos FLUID_OUT = new BlockPos(3, 1, 0);
    private static final BlockPos ITEMS_IN = new BlockPos(1, 2, 0);
    private static final BlockPos ITEMS_OUT = new BlockPos(3, 2, 0);
    private static final ItemStack EMPTY = ItemStack.EMPTY;

    @GameTest(template = "steam_insulation_bootstrap", timeoutTicks = 1600)
    public static void craftsFirstInsulatedWireUsingSteam(GameTestHelper h) {
        var drums = GTMachines.BRONZE_DRUM.asStack().copyWithCount(2);
        var hulls = GTBlocks.BRONZE_HULL.asStack(2);
        var inlet = craft(h, SteamProcessHatches.IMPORT_HATCH.asStack(),
                drums.split(1), EMPTY, EMPTY, hulls.split(1));
        var outlet = craft(h, SteamProcessHatches.EXPORT_HATCH.asStack(),
                hulls.split(1), EMPTY, EMPTY, drums.split(1));
        h.assertTrue(drums.isEmpty() && hulls.isEmpty(), "Both hatches must use precisely two drums and two hulls");

        var pipes = ChemicalHelper.get(TagPrefix.pipeTinyFluid, GTMaterials.Bronze, 2);
        var wire = ChemicalHelper.get(TagPrefix.wireGtSingle, GTMaterials.Lead, 4);
        var rods = ChemicalHelper.get(TagPrefix.rod, GTMaterials.WroughtIron, 2);
        var magnet = ChemicalHelper.get(TagPrefix.rod, GTMaterials.IronMagnetic);
        var motor = craft(h, SteamItems.ULV_ELECTRIC_MOTOR.asStack(),
                pipes.split(1), wire.split(1), rods.split(1),
                wire.split(1), magnet, wire.split(1),
                rods.split(1), wire.split(1), pipes.split(1));
        var casings = GTBlocks.CASING_BRONZE_BRICKS.asStack(4);
        var tubes = GTItems.VACUUM_TUBE.asStack(2);
        var frames = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Bronze, 2);
        var controller = craft(h, SteamMachines.STEAM_CENTRIFUGE.asStack(),
                casings.split(1), tubes.split(1), casings.split(1),
                frames.split(1), motor, frames.split(1),
                casings.split(1), tubes.split(1), casings.split(1));

        h.assertTrue(h.getBlockState(CONTROLLER).isAir() && h.getBlockState(FLUID_OUT).isAir() &&
                        h.getBlockState(FLUID_IN).is(GTBlocks.CASING_BRONZE_BRICKS.get()),
                "The fixture must start with no controller or process hatches");
        place(h, FLUID_IN, inlet);
        place(h, FLUID_OUT, outlet);
        place(h, CONTROLLER, controller);
        h.assertTrue(h.getBlockState(ENERGY).is(GTMachines.STEAM_HATCH.getBlock()) &&
                        h.getBlockState(ITEMS_IN).is(GTMachines.STEAM_IMPORT_BUS.getBlock()) &&
                        h.getBlockState(ITEMS_OUT).is(GTMachines.STEAM_EXPORT_BUS.getBlock()),
                "The centrifuge must use steam-age energy and item ports");
        var centrifuge = (SteamParallelMultiblockMachine) machine(h, CONTROLLER);
        var energy = ((FluidHatchPartMachine) machine(h, ENERGY)).tank;
        var glue = ((FluidHatchPartMachine) machine(h, FLUID_OUT)).tank;
        var feed = ((ItemBusPartMachine) machine(h, ITEMS_IN)).getInventory();
        var products = ((ItemBusPartMachine) machine(h, ITEMS_OUT)).getInventory();
        var powder = ChemicalHelper.get(TagPrefix.dust, GTMaterials.RawRubber).getItem();
        var ingot = ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Rubber).getItem();
        var plate = ChemicalHelper.get(TagPrefix.plate, GTMaterials.Rubber).getItem();
        SimpleSteamMachine[] furnace = new SimpleSteamMachine[1];

        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(centrifuge.isFormed(), "Waiting for the crafted centrifuge"))
                .thenExecute(() -> {
                    // Two one-lane 150-tick batches draw 32 EU/t equivalent at 2 mB/EU.
                    h.assertTrue(energy.fill(GTMaterials.Steam.getFluid(19200), FluidAction.EXECUTE) == 19200,
                            "Steam energy hatch rejected the two-batch allowance");
                    insert(h, feed, 0, GTItems.STICKY_RESIN.asStack(2));
                })
                .thenWaitUntil(() -> h.assertTrue(centrifuge.getRecipeLogic().isWorking(), "Waiting for tree resin separation"))
                .thenExecute(() -> {
                    var batch = centrifuge.getRecipeLogic().getLastRecipe();
                    var id = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "centrifuge/rubber/sticky_resin_centrifugation");
                    h.assertTrue(batch != null && batch.id.equals(id) && batch.parallels == 1 &&
                                    batch.duration == 150 && batch.getInputEUt().getTotalEU() == 32,
                            "Expected the 150-tick, one-lane steam resin recipe at 32 EU/t equivalent");
                })
                .thenWaitUntil(() -> h.assertTrue(count(products, powder) == 6, "Waiting for six raw rubber dust"))
                .thenExecute(() -> {
                    h.assertTrue(count(feed, GTItems.STICKY_RESIN.get()) == 0 && energy.getFluidInTank(0).isEmpty(),
                            "Two resin and 19200 mB steam must be spent");
                    h.assertTrue(glue.drain(GTMaterials.Glue.getFluid(200), FluidAction.EXECUTE)
                                    .isFluidStackIdentical(GTMaterials.Glue.getFluid(200)) &&
                                    glue.getFluidInTank(0).isEmpty(),
                            "The crafted outlet must return exactly 200 mB of glue");
                    h.assertTrue(count(products, GTItems.PLANT_BALL.get()) <= 2, "At most two optional plant balls");
                    ItemStack actualPowder = take(h, products, powder, 6);
                    h.setBlock(CONTROLLER, Blocks.AIR);
                    h.setBlock(CONTROLLER.above(), Blocks.AIR);
                    h.setBlock(CONTROLLER, GTMachines.STEAM_ALLOY_SMELTER.left().getBlock());
                    furnace[0] = (SimpleSteamMachine) machine(h, CONTROLLER);
                    furnace[0].setOutputFacing(Direction.UP);
                    // Bronze doubles duration: (2 * 200 + 20) ticks * 7 mB/t.
                    h.assertTrue(furnace[0].steamTank.fill(GTMaterials.Steam.getFluid(2940), FluidAction.EXECUTE) == 2940,
                            "Bronze steam alloy smelter rejected process steam");
                    insert(h, furnace[0].importItems, 0, actualPowder);
                    insert(h, furnace[0].importItems, 1, ChemicalHelper.get(TagPrefix.dust, GTMaterials.Sulfur, 2));
                })
                .thenWaitUntil(() -> h.assertTrue(count(furnace[0].exportItems, ingot) == 2, "Waiting for two rubber ingots"))
                .thenExecute(() -> {
                    var smelter = furnace[0];
                    h.assertTrue(smelter.steamTank.getFluidInTank(0).getAmount() == 140 &&
                                    smelter.importItems.getStackInSlot(0).isEmpty() && smelter.importItems.getStackInSlot(1).isEmpty(),
                            "Two rubber bars must consume all six dust, two sulfur and 2800 mB steam");
                    insert(h, smelter.importItems, 0, take(h, smelter.exportItems, ingot, 2));
                    insert(h, smelter.importItems, 1, GTItems.SHAPE_MOLD_PLATE.asStack());
                })
                .thenWaitUntil(() -> h.assertTrue(count(furnace[0].exportItems, plate) == 1, "Waiting for the rubber plate"))
                .thenExecute(() -> {
                    var smelter = furnace[0];
                    h.assertTrue(smelter.steamTank.getFluidInTank(0).isEmpty() && smelter.importItems.getStackInSlot(0).isEmpty() &&
                                    count(smelter.importItems, GTItems.SHAPE_MOLD_PLATE.get()) == 1,
                            "Sheet molding must spend both ingots and 140 mB steam, retaining the mold");
                    craft(h, ChemicalHelper.get(TagPrefix.cableGtSingle, GTMaterials.RedAlloy),
                            take(h, smelter.exportItems, plate, 1), ChemicalHelper.get(TagPrefix.wireGtSingle, GTMaterials.RedAlloy));
                })
                .thenSucceed();
    }

    private static ItemStack craft(GameTestHelper h, ItemStack expected, ItemStack... slots) {
        var grid = SteamCraftingTest.grid();
        for (int slot = 0; slot < slots.length; slot++) {
            grid.setItem(slot, slots[slot]);
        }
        var recipe = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, h.getLevel()).orElseThrow();
        var result = recipe.assemble(grid, h.getLevel().registryAccess());
        h.assertTrue(result.getCount() == 1 && ItemStack.isSameItemSameTags(result, expected), "Unexpected workbench result " + result);
        h.assertTrue(recipe.getRemainingItems(grid).stream().allMatch(ItemStack::isEmpty), "Unexpected crafting remainder");
        for (ItemStack stack : slots) {
            if (!stack.isEmpty()) stack.shrink(1);
        }
        return result;
    }

    private static void place(GameTestHelper h, BlockPos pos, ItemStack stack) {
        h.setBlock(pos, ((BlockItem) stack.getItem()).getBlock());
        stack.shrink(1);
        h.assertTrue(stack.isEmpty(), "Expected to consume one crafted machine for placement");
    }

    private static MetaMachine machine(GameTestHelper h, BlockPos pos) {
        return MetaMachine.getMachine(h.getLevel(), h.absolutePos(pos));
    }

    private static void insert(GameTestHelper h, IItemHandler handler, int slot, ItemStack stack) {
        h.assertTrue(handler.insertItem(slot, stack, false).isEmpty(), "Input rejected " + stack);
    }

    private static ItemStack take(GameTestHelper h, IItemHandler handler, Item item, int amount) {
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            if (!handler.getStackInSlot(slot).is(item)) continue;
            var taken = handler.extractItem(slot, amount, false);
            h.assertTrue(taken.getCount() == amount, "Unexpected output count " + taken);
            return taken;
        }
        throw new AssertionError("No machine output for " + item);
    }
}
