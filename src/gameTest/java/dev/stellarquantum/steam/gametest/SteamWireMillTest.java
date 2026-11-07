package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterialBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamWireMillTest {
    @GameTest(template = "steam_wire_mill", rotationSteps = 1)
    public static void rotatedWireMillRequiresBronzeFrames(GameTestHelper helper) {
        var mill = (SteamParallelMultiblockMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(new BlockPos(6, 2, 0)));
        var frame = new BlockPos(4, 2, 0);
        helper.assertTrue(mill.checkPatternWithLock(), "Rotated wire mill blueprint must match");
        // Steel frames make the controller; the assembled machine has bronze frames.
        helper.setBlock(frame, GTMaterialBlocks.MATERIAL_BLOCKS.get(TagPrefix.frameGt, GTMaterials.Steel).get());
        helper.assertFalse(mill.checkPatternWithLock(), "A steel frame cannot replace a bronze structure frame");
        helper.succeed();
    }

    @GameTest(template = "steam_wire_mill", timeoutTicks = 600)
    public static void millsFiveLeadIngotsInTwoEqualDurationBatches(GameTestHelper helper) {
        var level = helper.getLevel();
        var mill = (SteamParallelMultiblockMachine) MetaMachine.getMachine(level,
                helper.absolutePos(new BlockPos(6, 2, 0)));
        var input = ((ItemBusPartMachine) MetaMachine.getMachine(level,
                helper.absolutePos(new BlockPos(5, 2, 0)))).getInventory();
        var output = ((ItemBusPartMachine) MetaMachine.getMachine(level,
                helper.absolutePos(new BlockPos(7, 2, 0)))).getInventory();
        var steam = ((FluidHatchPartMachine) MetaMachine.getMachine(level,
                helper.absolutePos(new BlockPos(2, 2, 0)))).tank;
        var logic = mill.getRecipeLogic();
        ItemStack circuit = IntCircuitBehaviour.stack(1);
        ItemStack wire = ChemicalHelper.get(TagPrefix.wireGtSingle, GTMaterials.Lead);
        long[] batchStart = new long[2];
        // GTM's lead wire recipe is 207 ticks at 7 EU/t. Both sized batches take 76 ticks.
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(mill.isFormed(), "Waiting for wire mill to form"))
                .thenExecute(() -> {
                    helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(16000), FluidAction.EXECUTE) == 16000,
                            "Steam hatch must accept 16000 mB");
                    helper.assertTrue(input.insertItem(0, ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Lead, 5),
                            false).isEmpty(), "Input bus must accept five lead ingots");
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(input.getStackInSlot(0).getCount() == 5 && output.getStackInSlot(0).isEmpty()
                            && steam.getFluidInTank(0).getAmount() == 16000, "Missing circuit must block lead milling");
                    helper.assertTrue(input.insertItem(1, circuit.copy(), false).isEmpty(),
                            "A physical circuit in the steam bus must be accepted");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the first batch"))
                .thenExecute(() -> {
                    helper.assertTrue(logic.getLastRecipe().id.equals(GTCEu.id("wiremill/mill_lead_wire")),
                            "Expected the stock GTM lead wire recipe");
                    helper.assertTrue(logic.getProgress() == 0 && logic.getDuration() == 76
                            && logic.getLastRecipe().parallels == 4, "First batch must start at four parallels");
                    helper.assertTrue(input.getStackInSlot(0).getCount() == 1, "First batch must leave one lead ingot");
                    batchStart[0] = level.getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(output.getStackInSlot(0).getCount() == 8,
                        "Waiting for eight wires from four ingots"))
                .thenExecute(() -> helper.assertTrue(level.getGameTime() - batchStart[0] == 76,
                        "Full batch must deliver its eight wires after 76 actual work ticks"))
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking() && logic.getLastRecipe().parallels == 1,
                        "Waiting for the one-ingot tail batch"))
                .thenExecute(() -> {
                    helper.assertTrue(logic.getProgress() == 0 && logic.getDuration() == 76,
                            "Spare parallel capacity must not accelerate the tail batch");
                    batchStart[1] = level.getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(output.getStackInSlot(0).getCount() == 10,
                        "Waiting for ten wires in total"))
                .thenExecute(() -> helper.assertTrue(level.getGameTime() - batchStart[1] == 76,
                        "Tail batch must deliver its two wires after 76 actual work ticks"))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(input.getStackInSlot(0).isEmpty()
                            && ItemStack.matches(input.getStackInSlot(1), circuit),
                            "All lead must be consumed exactly once and circuit 1 retained");
                    helper.assertTrue(output.getStackInSlot(0).is(wire.getItem()) && output.getStackInSlot(0).getCount() == 10,
                            "The two batches must give exactly ten single lead wires");
                    helper.assertTrue(steam.getFluidInTank(0).getAmount() == 16000 - 4864 - 1520,
                            "The batches must only consume the steam for their actual parallel counts");
                }).thenSucceed();
    }
}
