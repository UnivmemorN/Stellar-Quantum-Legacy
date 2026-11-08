package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.CoagulationTankMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamRubberCasingBlocks;
import dev.stellarquantum.steam.SteamRubberMaterials;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CoagulationTankTest {
    private static final BlockPos CONTROLLER = new BlockPos(1, 2, 0);
    private static final BlockPos ITEM_IN = new BlockPos(0, 2, 0);
    private static final BlockPos ITEM_OUT = new BlockPos(2, 2, 0);
    private static final BlockPos FLUID_IN = new BlockPos(0, 3, 0);
    private static final BlockPos FLUID_IN_2 = new BlockPos(0, 3, 1);
    private static final BlockPos FLUID_OUT = new BlockPos(2, 3, 0);

    @GameTest(template = "coagulation_tank_l1", timeoutTicks = 800)
    public static void lengthOneUsesOriginalCatalystAndDuration(GameTestHelper helper) {
        var machine = controller(helper);
        var input = bus(helper, ITEM_IN);
        var output = bus(helper, ITEM_OUT);
        var latex = hatch(helper, FLUID_IN).tank;
        var acid = hatch(helper, FLUID_IN_2).tank;
        var logic = machine.getRecipeLogic();
        Item dust = ChemicalHelper.get(TagPrefix.dust, SteamRubberMaterials.LATEX).getItem();
        long[] start = new long[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for length-one tank"))
                .thenExecute(() -> {
                    helper.assertTrue(machine.getLength() == 1, "Expected one body section");
                    insert(helper, input, 0, ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron));
                    fill(helper, latex, SteamRubberMaterials.LATEX.getFluid(1000));
                    fill(helper, acid, GTMaterials.AceticAcid.getFluid(200));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for acetic coagulation"))
                .thenExecute(() -> {
                    assertAceticBatch(helper, logic, 1, 20);
                    helper.assertTrue(latex.getFluidInTank(0).isEmpty(), "Latex must be consumed");
                    helper.assertTrue(acid.getFluidInTank(0).getAmount() == 200,
                            "The 200 mB acid catalyst must remain");
                    helper.assertTrue(count(input.getInventory(), IronRod.ITEM) == 1,
                            "The iron rod catalyst must remain");
                    start[0] = helper.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(count(output.getInventory(), dust) == 1,
                        "Waiting for the latex dust"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 20,
                            "The catalyzed batch must take its original 20 ticks");
                    helper.assertTrue(acid.getFluidInTank(0).getAmount() == 200,
                            "Completing the recipe must not consume the acid");
                    helper.assertTrue(count(input.getInventory(), IronRod.ITEM) == 1,
                            "Completing the recipe must not consume the iron rod");
                })
                .thenSucceed();
    }

    @GameTest(template = "coagulation_tank_l8", timeoutTicks = 800)
    public static void lengthEightRunsFullAndTailBatchesWithoutMultiplyingCatalysts(GameTestHelper helper) {
        var machine = controller(helper);
        var input = bus(helper, ITEM_IN);
        var output = bus(helper, ITEM_OUT);
        var latex = hatch(helper, FLUID_IN).tank;
        var acid = hatch(helper, FLUID_IN_2).tank;
        var logic = machine.getRecipeLogic();
        Item dust = ChemicalHelper.get(TagPrefix.dust, SteamRubberMaterials.LATEX).getItem();
        long[] start = new long[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for length-eight tank"))
                .thenExecute(() -> {
                    helper.assertTrue(machine.getLength() == 8, "Expected eight body sections");
                    insert(helper, input, 0, ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron));
                    fill(helper, latex, SteamRubberMaterials.LATEX.getFluid(8000));
                    fill(helper, acid, GTMaterials.AceticAcid.getFluid(200));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the full batch"))
                .thenExecute(() -> {
                    assertAceticBatch(helper, logic, 8, 20);
                    helper.assertTrue(latex.getFluidInTank(0).isEmpty(), "Full batch must consume 8000 mB latex");
                    helper.assertTrue(acid.getFluidInTank(0).getAmount() == 200,
                            "Eight parallels must still require only 200 mB acid");
                    helper.assertTrue(count(input.getInventory(), IronRod.ITEM) == 1,
                            "Eight parallels must still require only one iron rod");
                    start[0] = helper.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(count(output.getInventory(), dust) == 8,
                        "Waiting for eight latex dust"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 20,
                            "The full batch must keep its original 20 ticks");
                    helper.assertTrue(acid.getFluidInTank(0).getAmount() == 200,
                            "The full batch must leave the acid catalyst untouched");
                    fill(helper, latex, SteamRubberMaterials.LATEX.getFluid(3000));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the three-batch tail"))
                .thenExecute(() -> {
                    assertAceticBatch(helper, logic, 3, 20);
                    start[0] = helper.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(count(output.getInventory(), dust) == 11,
                        "Waiting for the tail products"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 20,
                            "The tail batch must keep its original 20 ticks");
                    helper.assertTrue(latex.getFluidInTank(0).isEmpty(), "Tail must consume its full 3000 mB");
                    helper.assertTrue(acid.getFluidInTank(0).getAmount() == 200,
                            "The tail batch must leave the acid catalyst untouched");
                    helper.assertTrue(count(input.getInventory(), IronRod.ITEM) == 1,
                            "The tail batch must leave the iron rod catalyst untouched");
                })
                .thenSucceed();
    }

    @GameTest(template = "coagulation_tank_l8", timeoutTicks = 800)
    public static void missingAcidDoesNotStartOrConsumeFeed(GameTestHelper helper) {
        var machine = controller(helper);
        var input = bus(helper, ITEM_IN);
        var output = bus(helper, ITEM_OUT);
        var latex = hatch(helper, FLUID_IN).tank;
        var acid = hatch(helper, FLUID_IN_2).tank;
        var logic = machine.getRecipeLogic();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for length-eight tank"))
                .thenExecute(() -> {
                    insert(helper, input, 0, ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron));
                    fill(helper, latex, SteamRubberMaterials.LATEX.getFluid(8000));
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    helper.assertFalse(logic.isWorking(), "Missing acid must not start the recipe");
                    helper.assertTrue(latex.getFluidInTank(0).getAmount() == 8000,
                            "Missing acid must not consume latex");
                    helper.assertTrue(count(input.getInventory(), IronRod.ITEM) == 1,
                            "Missing acid must not consume the iron rod");
                    helper.assertTrue(output.getInventory().getStackInSlot(0).isEmpty(),
                            "Missing acid must not emit products");
                    fill(helper, acid, GTMaterials.AceticAcid.getFluid(200));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Adding acid must start the recipe"))
                .thenExecute(() -> assertAceticBatch(helper, logic, 8, 20))
                .thenSucceed();
    }

    @GameTest(template = "coagulation_tank_l1", timeoutTicks = 800)
    public static void sealedBodyAirInvalidatesTheStructure(GameTestHelper helper) {
        var machine = controller(helper);
        var wall = SteamRubberCasingBlocks.REINFORCED_TREATED_WOOD_WALL.get();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for length-one tank"))
                .thenExecute(() -> helper.setBlock(new BlockPos(1, 2, 1), wall))
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(),
                        "Filling the lower body air must invalidate the tank"))
                .thenExecute(() -> helper.setBlock(new BlockPos(1, 2, 1), Blocks.AIR))
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Restoring lower air must reform"))
                .thenExecute(() -> helper.setBlock(new BlockPos(1, 3, 1), wall))
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(),
                        "Sealing the upper body air must invalidate the tank"))
                .thenExecute(() -> helper.setBlock(new BlockPos(1, 3, 1), Blocks.AIR))
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Restoring upper air must reform"))
                .thenSucceed();
    }

    private static void assertAceticBatch(GameTestHelper helper, com.gregtechceu.gtceu.api.machine.trait.RecipeLogic logic,
                                          int parallels, int duration) {
        var recipe = logic.getLastRecipe();
        helper.assertTrue(recipe != null &&
                        recipe.id.equals(SteamRubberRecipesId.ACETIC), "Expected the acetic coagulation recipe");
        helper.assertTrue(recipe.parallels == parallels, "Expected " + parallels + " parallels");
        helper.assertTrue(logic.getDuration() == duration, "Expected " + duration + " ticks");
        helper.assertTrue(recipe.getInputEUt().getTotalEU() == 0, "The coagulation tank is a no-energy machine");
    }

    private static CoagulationTankMachine controller(GameTestHelper helper) {
        return (CoagulationTankMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(CONTROLLER));
    }

    private static ItemBusPartMachine bus(GameTestHelper helper, BlockPos pos) {
        return (ItemBusPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
    }

    private static FluidHatchPartMachine hatch(GameTestHelper helper, BlockPos pos) {
        return (FluidHatchPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
    }

    private static void insert(GameTestHelper helper, ItemBusPartMachine bus, int slot, ItemStack stack) {
        helper.assertTrue(bus.getInventory().insertItem(slot, stack, false).isEmpty(),
                "Could not insert " + stack);
    }

    private static void fill(GameTestHelper helper, com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank tank,
                             net.minecraftforge.fluids.FluidStack stack) {
        helper.assertTrue(tank.fill(stack, FluidAction.EXECUTE) == stack.getAmount(),
                "Could not fill " + stack);
    }

    private static int count(IItemHandler inventory, Item item) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    private static final class IronRod {
        private static final Item ITEM = ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron).getItem();
    }

    private static final class SteamRubberRecipesId {
        private static final net.minecraft.resources.ResourceLocation ACETIC =
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID,
                        "coagulation/rubber/latex_to_dust_acetic");
    }
}
