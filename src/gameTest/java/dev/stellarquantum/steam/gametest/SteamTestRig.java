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

record SteamTestRig(SteamParallelMultiblockMachine machine, NotifiableFluidTank steam,
                    IItemHandlerModifiable input, IItemHandlerModifiable output) {
    static final int SUPPLY = 16000;

    static SteamTestRig hammer(GameTestHelper helper) {
        return fromBlueprint(helper, "steam_hammer", new BlockPos(2, 1, 0), new BlockPos(2, 2, 1),
                new BlockPos(1, 1, 0), new BlockPos(3, 1, 0));
    }

    static SteamTestRig extractor(GameTestHelper helper) {
        return fromBlueprint(helper, "steam_extractor", new BlockPos(1, 2, 0), new BlockPos(1, 3, 0),
                new BlockPos(0, 2, 0), new BlockPos(2, 2, 0));
    }

    private static SteamTestRig fromBlueprint(GameTestHelper h, String name, BlockPos controller,
                                              BlockPos steam, BlockPos input, BlockPos output) {
        h.assertTrue(h.getBlockState(steam).is(GTMachines.STEAM_HATCH.getBlock()) &&
                        h.getBlockState(input).is(GTMachines.STEAM_IMPORT_BUS.getBlock()) &&
                        h.getBlockState(output).is(GTMachines.STEAM_EXPORT_BUS.getBlock()),
                "Incorrect steam or item ports in " + name + " blueprint");
        var machine = MetaMachine.getMachine(h.getLevel(), h.absolutePos(controller));
        var id = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, name);
        h.assertTrue(machine instanceof SteamParallelMultiblockMachine && machine.getDefinition().getId().equals(id),
                "Expected " + id + " controller at " + controller);
        var hatch = (FluidHatchPartMachine) MetaMachine.getMachine(h.getLevel(), h.absolutePos(steam));
        var inputBus = (ItemBusPartMachine) MetaMachine.getMachine(h.getLevel(), h.absolutePos(input));
        var outputBus = (ItemBusPartMachine) MetaMachine.getMachine(h.getLevel(), h.absolutePos(output));
        return new SteamTestRig((SteamParallelMultiblockMachine) machine, hatch.tank,
                inputBus.getInventory(), outputBus.getInventory());
    }

    GameTestSequence start(GameTestHelper h) {
        return h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(machine.isFormed(), "Waiting for structure formation"))
                .thenExecute(() -> h.assertTrue(steam.fill(GTMaterials.Steam.getFluid(SUPPLY),
                        FluidAction.EXECUTE) == SUPPLY, "The steam hatch must accept the test supply"));
    }

    void load(GameTestHelper h, int slot, ItemStack stack) {
        h.assertTrue(input.insertItem(slot, stack, false).isEmpty(), "Input bus did not accept " + stack);
    }

    static int count(IItemHandler inventory, Item item) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            var stack = inventory.getStackInSlot(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    long batchStarted(GameTestHelper h, ResourceLocation id, int parallels) {
        var logic = machine.getRecipeLogic();
        var recipe = logic.getLastRecipe();
        h.assertTrue(logic.isWorking() && recipe != null && id.equals(recipe.id) && recipe.parallels == parallels &&
                        recipe.ocLevel == 0 && logic.getProgress() == 0,
                "Expected start of " + id + " at " + parallels + " parallels and zero overclocks");
        return h.getLevel().getGameTime();
    }

    record Portion(ResourceLocation recipe, Item input, Item output, int outputCount) {}

    void checkMixedInputs(GameTestHelper h, Portion a, Portion b) {
        var logic = machine.getRecipeLogic();
        var first = new Portion[1];
        var second = new Portion[1];
        start(h)
                .thenExecute(() -> {
                    load(h, 0, new ItemStack(a.input()));
                    load(h, 1, new ItemStack(b.input()));
                })
                .thenWaitUntil(() -> h.assertTrue(logic.isWorking(), "Waiting for mixed inputs to start"))
                .thenExecute(() -> {
                    boolean startsWithA = a.recipe().equals(logic.getLastRecipe().id);
                    first[0] = startsWithA ? a : b;
                    second[0] = startsWithA ? b : a;
                    batchStarted(h, first[0].recipe(), 1);
                    h.assertTrue(count(input, first[0].input()) == 0 && count(input, second[0].input()) == 1,
                            "Starting one recipe must leave the unrelated ingredient in the same bus");
                })
                .thenWaitUntil(() -> h.assertTrue(logic.isWorking() &&
                        second[0].recipe().equals(logic.getLastRecipe().id), "Waiting for the other recipe"))
                .thenExecute(() -> {
                    batchStarted(h, second[0].recipe(), 1);
                    h.assertTrue(count(output, first[0].output()) == first[0].outputCount() &&
                                    count(output, second[0].output()) == 0,
                            "Only the first recipe may have emitted its products");
                    h.assertTrue(count(input, second[0].input()) == 0, "The second recipe must consume its feed");
                })
                .thenWaitUntil(() -> h.assertTrue(count(output, a.output()) == a.outputCount() &&
                                count(output, b.output()) == b.outputCount(), "Both recipes must yield their full output"))
                .thenSucceed();
    }

    // Measure from the server tick that debits the bus to the tick that deposits the products.
    GameTestSequence runFullThenTail(GameTestHelper h, ResourceLocation id, Item feed, Item product,
                                     int full, int yieldPerItem, int workTicks) {
        var logic = machine.getRecipeLogic();
        var start = new long[1];
        var fullOutput = full * yieldPerItem;
        return start(h)
                .thenExecute(() -> load(h, 0, new ItemStack(feed, full + 1)))
                .thenWaitUntil(() -> h.assertTrue(logic.isWorking(), "Waiting for full batch " + id))
                .thenExecute(() -> {
                    start[0] = batchStarted(h, id, full);
                    h.assertTrue(count(input, feed) == 1 && count(output, product) == 0,
                            "The full batch must leave exactly one input and no products at start");
                })
                .thenWaitUntil(() -> h.assertTrue(count(output, product) >= fullOutput, "Waiting for full output"))
                .thenExecute(() -> {
                    h.assertTrue(h.getLevel().getGameTime() - start[0] == workTicks,
                            id + " full batch must take " + workTicks + " server ticks");
                    h.assertTrue(count(output, product) == fullOutput, "Incorrect full-batch output for " + id);
                })
                .thenWaitUntil(() -> h.assertTrue(logic.isWorking(), "Waiting for tail batch " + id))
                .thenExecute(() -> {
                    start[0] = batchStarted(h, id, 1);
                    h.assertTrue(count(input, feed) == 0, "The tail must consume the remaining input");
                })
                .thenWaitUntil(() -> h.assertTrue(count(output, product) >= fullOutput + yieldPerItem,
                        "Waiting for tail products"))
                .thenExecute(() -> {
                    h.assertTrue(h.getLevel().getGameTime() - start[0] == workTicks,
                            id + " tail must take the same " + workTicks + " server ticks");
                    h.assertTrue(count(output, product) == fullOutput + yieldPerItem,
                            "Incorrect total output for " + id);
                    for (int slot = 0; slot < output.getSlots(); slot++) {
                        var stack = output.getStackInSlot(slot);
                        h.assertTrue(stack.isEmpty() || stack.is(product), "Unexpected output " + stack);
                    }
                });
    }
}
