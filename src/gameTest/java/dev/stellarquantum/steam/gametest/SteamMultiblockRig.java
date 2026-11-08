package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;

/**
 * Positions and accessors for the two non-thermal steam multiblock blueprints. The blueprint
 * positions are the stored structure coordinates shifted one block up, exactly like the other
 * GameTest templates.
 */
final class SteamMultiblockRig {
    static final int STEAM_SUPPLY = 16000;

    final SteamParallelMultiblockMachine machine;
    final NotifiableFluidTank steam;
    final IItemHandlerModifiable input;
    final IItemHandlerModifiable output;
    final NotifiableFluidTank fluidInput;
    final NotifiableFluidTank fluidOutput;

    private SteamMultiblockRig(SteamParallelMultiblockMachine machine, NotifiableFluidTank steam,
            IItemHandlerModifiable input, IItemHandlerModifiable output,
            NotifiableFluidTank fluidInput, NotifiableFluidTank fluidOutput) {
        this.machine = machine;
        this.steam = steam;
        this.input = input;
        this.output = output;
        this.fluidInput = fluidInput;
        this.fluidOutput = fluidOutput;
    }

    static SteamMultiblockRig alloyFurnace(GameTestHelper helper) {
        return fromBlueprint(helper, "steam_alloy_furnace", new BlockPos(1, 1, 0), new BlockPos(0, 2, 0),
                new BlockPos(2, 1, 0), new BlockPos(0, 1, 0), null, null);
    }

    static SteamMultiblockRig brewing(GameTestHelper helper) {
        return fromBlueprint(helper, "steam_brewing", new BlockPos(1, 3, 0), new BlockPos(0, 3, 0),
                new BlockPos(2, 5, 0), new BlockPos(2, 4, 0), new BlockPos(0, 5, 0), new BlockPos(1, 2, 1));
    }

    private static SteamMultiblockRig fromBlueprint(GameTestHelper helper, String name, BlockPos controller,
            BlockPos steam, BlockPos input, BlockPos output, BlockPos fluidInput, BlockPos fluidOutput) {
        helper.assertTrue(helper.getBlockState(steam).is(GTMachines.STEAM_HATCH.getBlock()),
                "Missing steam hatch in " + name + " blueprint");
        helper.assertTrue(helper.getBlockState(input).is(GTMachines.STEAM_IMPORT_BUS.getBlock()),
                "Missing steam input bus in " + name + " blueprint");
        helper.assertTrue(helper.getBlockState(output).is(GTMachines.STEAM_EXPORT_BUS.getBlock()),
                "Missing steam output bus in " + name + " blueprint");
        var id = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, name);
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(controller));
        helper.assertTrue(machine instanceof SteamParallelMultiblockMachine &&
                        machine.getDefinition().getId().equals(id),
                "Expected " + id + " controller at " + controller);
        var steamHatch = (FluidHatchPartMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(steam));
        var inputBus = (ItemBusPartMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(input));
        var outputBus = (ItemBusPartMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(output));
        var fluidInputHatch = fluidInput == null ? null :
                (FluidHatchPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(fluidInput));
        var fluidOutputHatch = fluidOutput == null ? null :
                (FluidHatchPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(fluidOutput));
        return new SteamMultiblockRig((SteamParallelMultiblockMachine) machine, steamHatch.tank,
                inputBus.getInventory(), outputBus.getInventory(),
                fluidInputHatch == null ? null : fluidInputHatch.tank,
                fluidOutputHatch == null ? null : fluidOutputHatch.tank);
    }

    GameTestSequence start(GameTestHelper helper) {
        return helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for structure formation"))
                .thenExecute(() -> helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(STEAM_SUPPLY),
                        FluidAction.EXECUTE) == STEAM_SUPPLY, "The steam hatch must accept the test supply"));
    }

    void load(GameTestHelper helper, int slot, ItemStack stack) {
        helper.assertTrue(input.insertItem(slot, stack, false).isEmpty(), "Input bus did not accept " + stack);
    }

    void fillFluidInput(GameTestHelper helper, net.minecraftforge.fluids.FluidStack fluid) {
        helper.assertTrue(fluidInput.fill(fluid, FluidAction.EXECUTE) == fluid.getAmount(),
                "Fluid input hatch did not accept " + fluid);
    }

    static int count(IItemHandler inventory, Item item) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            var stack = inventory.getStackInSlot(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    void blockFluidOutput(net.minecraftforge.fluids.FluidStack fluid) {
        var full = fluid.copy();
        full.setAmount(fluidOutput.getTankCapacity(0));
        fluidOutput.setFluidInTank(0, full);
    }

    void drainOutputFluid() {
        fluidOutput.drainInternal(fluidOutput.getTankCapacity(0), FluidAction.EXECUTE);
    }

    static void fillOutputSlot(IItemHandlerModifiable inventory, int slot, ItemStack stack) {
        inventory.setStackInSlot(slot, stack);
    }

    static void clearOutput(IItemHandlerModifiable inventory) {
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            inventory.setStackInSlot(slot, ItemStack.EMPTY);
        }
    }

    /** Reads the bus like a player would and removes the taken stacks through the same slot accessor. */
    static ItemStack takeFromOutput(IItemHandlerModifiable inventory, Item item, int count) {
        var result = ItemStack.EMPTY;
        for (int slot = 0; slot < inventory.getSlots() && result.getCount() < count; slot++) {
            var stack = inventory.getStackInSlot(slot).copy();
            if (!stack.is(item)) continue;
            int take = Math.min(count - result.getCount(), stack.getCount());
            if (result.isEmpty()) result = stack.copyWithCount(take);
            else result.grow(take);
            inventory.setStackInSlot(slot, stack.copyWithCount(stack.getCount() - take));
        }
        return result;
    }

    long batchStarted(GameTestHelper helper, ResourceLocation id, int parallels) {
        var logic = machine.getRecipeLogic();
        var recipe = logic.getLastRecipe();
        helper.assertTrue(logic.isWorking() && recipe != null && id.equals(recipe.id) &&
                        recipe.parallels == parallels && recipe.ocLevel == 0 && logic.getProgress() == 0,
                "Expected start of " + id + " at " + parallels + " parallels and zero overclocks, found " +
                        (recipe == null ? "no recipe" : recipe.id + " x" + recipe.parallels +
                                " oc" + recipe.ocLevel + " progress " + logic.getProgress()));
        return helper.getLevel().getGameTime();
    }
}
