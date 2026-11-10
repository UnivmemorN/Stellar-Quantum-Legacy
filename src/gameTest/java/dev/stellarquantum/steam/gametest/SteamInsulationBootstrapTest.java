package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.steam.SimpleSteamMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.CoagulationTankMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.SteamMachines;
import dev.stellarquantum.steam.SteamProcessHatches;
import dev.stellarquantum.steam.SteamRubberCasingBlocks;
import dev.stellarquantum.steam.SteamRubberMaterials;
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
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraftforge.fluids.FluidStack;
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

    @GameTest(template = "steam_insulation_bootstrap", timeoutTicks = 2800)
    public static void craftsFirstInsulatedWireUsingSteam(GameTestHelper h) {
        var drums = GTMachines.BRONZE_DRUM.asStack().copyWithCount(3);
        var hulls = GTBlocks.BRONZE_HULL.asStack(3);
        var inlet = craft(h, SteamProcessHatches.IMPORT_HATCH.asStack(),
                drums.split(1), EMPTY, EMPTY, hulls.split(1));
        var outlet = craft(h, SteamProcessHatches.EXPORT_HATCH.asStack(),
                hulls.split(1), EMPTY, EMPTY, drums.split(1));
        var secondOutlet = craft(h, SteamProcessHatches.EXPORT_HATCH.asStack(),
                hulls.split(1), EMPTY, EMPTY, drums.split(1));
        h.assertTrue(drums.isEmpty() && hulls.isEmpty(), "Three process hatches must spend three drums and three hulls");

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
        resetRoom(h, "coagulation_tank_l1");
        // The ordinary ULV parts use the bare-wire ULV hull. Its LV item-bus upgrade takes a
        // casing and wrench, giving the first station two ingredient slots without an insulated wire.
        h.setBlock(new BlockPos(2, 2, 0), GTMachines.ITEM_EXPORT_BUS[GTValues.ULV].getBlock());
        h.setBlock(new BlockPos(0, 3, 0), GTMachines.FLUID_IMPORT_HATCH[GTValues.ULV].getBlock());
        h.setBlock(new BlockPos(2, 3, 0), GTMachines.FLUID_EXPORT_HATCH[GTValues.ULV].getBlock());
        h.setBlock(new BlockPos(0, 3, 1), SteamRubberCasingBlocks.REINFORCED_TREATED_WOOD_WALL.get());
        var coagulation = (CoagulationTankMachine) machine(h, new BlockPos(1, 2, 0));
        var coagulationIn = ((ItemBusPartMachine) machine(h, new BlockPos(0, 2, 0))).getInventory();
        var coagulationOut = ((ItemBusPartMachine) machine(h, new BlockPos(2, 2, 0))).getInventory();
        var liquidsIn = tank(h, new BlockPos(0, 3, 0));
        var liquidsOut = tank(h, new BlockPos(2, 3, 0));
        var precipitate = ChemicalHelper.get(TagPrefix.ingot, SteamRubberMaterials.RAW_RUBBER_PRECIPITATE).getItem();
        var powder = ChemicalHelper.get(TagPrefix.dust, GTMaterials.RawRubber).getItem();
        var ingot = ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Rubber).getItem();
        var plate = ChemicalHelper.get(TagPrefix.plate, GTMaterials.Rubber).getItem();
        var catalyst = ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron);
        ItemStack[] actualPrecipitate = new ItemStack[1];
        SimpleSteamMachine[] macerator = new SimpleSteamMachine[1];
        SimpleSteamMachine[] furnace = new SimpleSteamMachine[1];
        var secondOutputPos = new BlockPos(0, 3, 2);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(coagulation.isFormed(), "Waiting for the first-wire coagulation tank"))
                .thenExecute(() -> {
                    insert(h, coagulationIn, 0, GTItems.STICKY_RESIN.asStack(2));
                    insert(h, coagulationIn, 1, ChemicalHelper.get(TagPrefix.dust, GTMaterials.Trona, 2));
                    fill(h, liquidsIn, GTMaterials.Water.getFluid(2000));
                })
                .thenWaitUntil(() -> h.assertTrue(coagulation.getRecipeLogic().isWorking(), "Waiting for resin pulping"))
                .thenExecute(() -> assertCoagulation(h, coagulation, "sticky_resin_to_pulp", 200))
                .thenWaitUntil(() -> h.assertTrue(liquidsOut.getFluidInTank(0).getAmount() == 2000, "Waiting for two pulp batches"))
                .thenExecute(() -> {
                    h.assertTrue(liquidsIn.getFluidInTank(0).isEmpty() && coagulationIn.getStackInSlot(0).isEmpty()
                            && coagulationIn.getStackInSlot(1).isEmpty(), "Two resin, two trona and all water must be spent");
                    fill(h, liquidsIn, drain(h, liquidsOut, SteamRubberMaterials.RUBBER_PULP.getFluid(2000)));
                    insert(h, coagulationIn, 0, ChemicalHelper.get(TagPrefix.dust, GTMaterials.Salt, 4));
                    insert(h, coagulationIn, 1, catalyst.copy());
                })
                .thenWaitUntil(() -> h.assertTrue(coagulation.getRecipeLogic().isWorking(), "Waiting for whey precipitation"))
                .thenExecute(() -> assertCoagulation(h, coagulation, "pulp_to_whey", 400))
                .thenWaitUntil(() -> h.assertTrue(count(coagulationOut, precipitate) == 2, "Waiting for both precipitates"))
                .thenExecute(() -> {
                    h.assertTrue(liquidsIn.getFluidInTank(0).isEmpty() && coagulationIn.getStackInSlot(0).isEmpty()
                            && ItemStack.matches(catalyst, coagulationIn.getStackInSlot(1)),
                            "Both batches must consume all pulp and salt and retain the iron catalyst");
                    actualPrecipitate[0] = take(h, coagulationOut, precipitate, 2);
                    FluidStack whey = drain(h, liquidsOut, SteamRubberMaterials.RAW_RUBBER_WHEY.getFluid(2000));
                    resetRoom(h, "steam_insulation_bootstrap");
                    place(h, FLUID_IN, inlet);
                    place(h, FLUID_OUT, outlet);
                    place(h, secondOutputPos, secondOutlet);
                    place(h, CONTROLLER, controller);
                    h.assertTrue(h.getBlockState(ENERGY).is(GTMachines.STEAM_HATCH.getBlock())
                            && h.getBlockState(ITEMS_IN).is(GTMachines.STEAM_IMPORT_BUS.getBlock())
                            && h.getBlockState(ITEMS_OUT).is(GTMachines.STEAM_EXPORT_BUS.getBlock()),
                            "The centrifuge must use steam-age energy and item ports");
                    fill(h, tank(h, FLUID_IN), whey);
                    fill(h, tank(h, ENERGY), GTMaterials.Steam.getFluid(9600));
                })
                .thenWaitUntil(() -> h.assertTrue(centrifuge(h).isFormed() && centrifuge(h).getRecipeLogic().isWorking(),
                        "Waiting for whey separation in the crafted centrifuge"))
                .thenExecute(() -> {
                    var batch = centrifuge(h).getRecipeLogic().getLastRecipe();
                    var id = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "centrifuge/rubber/whey_centrifugation");
                    h.assertTrue(batch != null && batch.id.equals(id) && batch.parallels == 1
                                    && batch.duration == 75 && batch.getInputEUt().getTotalEU() == 32,
                            "Each 1000 mB whey batch must cost 75 ticks at 32 EU/t equivalent");
                })
                .thenWaitUntil(() -> h.assertTrue(tank(h, FLUID_OUT).getFluidInTank(0).getAmount()
                                + tank(h, secondOutputPos).getFluidInTank(0).getAmount() == 2400,
                        "Waiting for 400 mB glue and 2000 mB salt water"))
                .thenExecute(() -> {
                    h.assertTrue(tank(h, FLUID_IN).getFluidInTank(0).isEmpty() && tank(h, ENERGY).getFluidInTank(0).isEmpty(),
                            "2000 mB whey and 9600 mB steam must be spent");
                    var first = tank(h, FLUID_OUT);
                    var second = tank(h, secondOutputPos);
                    boolean glueFirst = first.getFluidInTank(0).isFluidEqual(GTMaterials.Glue.getFluid(1));
                    drain(h, glueFirst ? first : second, GTMaterials.Glue.getFluid(400));
                    drain(h, glueFirst ? second : first, GTMaterials.SaltWater.getFluid(2000));
                    h.setBlock(CONTROLLER, Blocks.AIR);
                    h.setBlock(CONTROLLER.above(), Blocks.AIR);
                    h.setBlock(CONTROLLER, GTMachines.STEAM_MACERATOR.left().getBlock());
                    macerator[0] = (SimpleSteamMachine) machine(h, CONTROLLER);
                    macerator[0].setOutputFacing(Direction.UP);
                    fill(h, macerator[0].steamTank, GTMaterials.Steam.getFluid(200));
                    insert(h, macerator[0].importItems, 0, actualPrecipitate[0]);
                })
                .thenWaitUntil(() -> h.assertTrue(macerator[0].getRecipeLogic().isWorking(), "Waiting for precipitate grinding"))
                .thenExecute(() -> {
                    var batch = macerator[0].getRecipeLogic().getLastRecipe();
                    var id = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "macerator/rubber/precipitate_maceration");
                    h.assertTrue(batch != null && id.equals(batch.id) && batch.duration == 20 && batch.getInputEUt().getTotalEU() == 5,
                            "Bronze grinding must select " + id + " (20 ticks, 5 EU/t), found " +
                                    (batch == null ? "no recipe" : batch.id));
                })
                .thenWaitUntil(() -> h.assertTrue(count(macerator[0].exportItems, powder) == 6, "Waiting for six macerated powder"))
                .thenExecute(() -> {
                    h.assertTrue(macerator[0].steamTank.getFluidInTank(0).isEmpty()
                            && macerator[0].importItems.getStackInSlot(0).isEmpty(),
                            "Grinding both precipitates must spend 200 mB process steam");
                    ItemStack actualPowder = take(h, macerator[0].exportItems, powder, 6);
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

    private static void assertCoagulation(GameTestHelper h, CoagulationTankMachine machine, String name, int duration) {
        var batch = machine.getRecipeLogic().getLastRecipe();
        var expected = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "coagulation/rubber/" + name);
        h.assertTrue(batch != null && batch.id.equals(expected) && batch.duration == duration && batch.parallels == 1,
                "Expected a one-lane " + name + " reaction lasting " + duration + " ticks");
    }

    private static SteamParallelMultiblockMachine centrifuge(GameTestHelper h) {
        return (SteamParallelMultiblockMachine) machine(h, CONTROLLER);
    }

    private static NotifiableFluidTank tank(GameTestHelper h, BlockPos pos) {
        return ((FluidHatchPartMachine) machine(h, pos)).tank;
    }

    private static void fill(GameTestHelper h, NotifiableFluidTank tank, FluidStack fluid) {
        h.assertTrue(tank.fill(fluid, FluidAction.EXECUTE) == fluid.getAmount(), "Tank refused " + fluid);
    }

    private static FluidStack drain(GameTestHelper h, NotifiableFluidTank tank, FluidStack expected) {
        FluidStack actual = tank.drain(expected, FluidAction.EXECUTE);
        h.assertTrue(actual.isFluidStackIdentical(expected) && tank.getFluidInTank(0).isEmpty(),
                "Expected exactly " + expected + ", received " + actual);
        return actual;
    }

    private static void resetRoom(GameTestHelper h, String name) {
        BlockPos origin = new BlockPos(0, 1, 0);
        for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(4, 4, 4))) {
            if (!h.getBlockState(pos).isAir()) h.setBlock(pos, Blocks.AIR);
        }
        var level = h.getLevel();
        var id = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, name);
        var layout = level.getStructureManager().getOrCreate(id);
        BlockPos start = h.absolutePos(origin);
        h.assertTrue(layout.placeInWorld(level, start, start, new StructurePlaceSettings(), level.random, 3),
                "Could not place the " + name + " fixture");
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
