package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class SteamCentrifugeRecoveryTest {
    private static final BlockPos CONTROLLER = new BlockPos(2, 2, 0);
    private static final BlockPos STEAM = new BlockPos(2, 1, 0);
    private static final BlockPos INPUT = new BlockPos(1, 1, 0);
    private static final BlockPos OUTPUT = new BlockPos(3, 1, 0);

    @GameTest(template = "steam_centrifuge", timeoutTicks = 600)
    public static void retriesAfterOnlyFluidOutputIsCleared(GameTestHelper helper) {
        var machine = (SteamParallelMultiblockMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
        var steam = hatch(helper, STEAM).tank;
        var input = hatch(helper, INPUT).tank;
        var output = hatch(helper, OUTPUT).tank;
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for formation"))
                .thenExecute(() -> {
                    int capacity = output.getTankCapacity(0);
                    helper.assertTrue(output.fillInternal(GTMaterials.Water.getFluid(capacity), FluidAction.EXECUTE) == capacity, "Fixture must fill output storage internally");
                    helper.assertTrue(output.getFluidInTank(0).isFluidStackIdentical(GTMaterials.Water.getFluid(capacity)), "Output fixture must really contain water at capacity");
                    steam.fill(GTMaterials.Steam.getFluid(378), FluidAction.EXECUTE);
                    input.fill(GTMaterials.Butane.getFluid(1600), FluidAction.EXECUTE);
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(input.getFluidInTank(0).isFluidStackIdentical(GTMaterials.Butane.getFluid(1600)), "Blocked output must preserve all butane");
                    helper.assertTrue(steam.getFluidInTank(0).isFluidStackIdentical(GTMaterials.Steam.getFluid(378)), "Blocked output must preserve steam");
                    helper.assertFalse(machine.getRecipeLogic().isWorking(), "Incompatible full output must block work");
                    int capacity = output.getTankCapacity(0);
                    helper.assertTrue(output.getFluidInTank(0).isFluidStackIdentical(GTMaterials.Water.getFluid(capacity)), "Blocked output must retain water");
                    helper.assertTrue(output.drain(Integer.MAX_VALUE, FluidAction.EXECUTE).getAmount() == capacity, "Clearing output must remove the entire blocking water");
                    helper.assertTrue(output.getFluidInTank(0).isEmpty(), "Output must now be empty");
                })
                .thenWaitUntil(() -> helper.assertTrue(output.getFluidInTank(0).isFluidStackIdentical(GTMaterials.LPG.getFluid(1480)), "Output clearing alone must wake recipe search"))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(input.getFluidInTank(0).isFluidStackIdentical(GTMaterials.Butane.getFluid(320)), "Exactly four inputs must be consumed");
                    helper.assertTrue(steam.getFluidInTank(0).isEmpty(), "Exactly 378 mB steam must be consumed");
                    helper.assertTrue(output.getFluidInTank(0).isFluidStackIdentical(GTMaterials.LPG.getFluid(1480)), "Output must not duplicate");
                }).thenSucceed();
    }

    @GameTest(template = "steam_centrifuge", timeoutTicks = 600)
    public static void startsAfterSteamArrivesWithoutReinsertingButane(GameTestHelper helper) {
        var machine = (SteamParallelMultiblockMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
        var steam = hatch(helper, STEAM).tank;
        var input = hatch(helper, INPUT).tank;
        var output = hatch(helper, OUTPUT).tank;
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for formation"))
                .thenExecute(() -> input.fill(GTMaterials.Butane.getFluid(1600), FluidAction.EXECUTE))
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(output.getFluidInTank(0).isEmpty(), "Butane cannot supply steam energy");
                    helper.assertTrue(input.getFluidInTank(0).isFluidStackIdentical(GTMaterials.Butane.getFluid(1600)), "No-steam start must preserve process fluid");
                    helper.assertTrue(steam.getFluidInTank(0).isEmpty(), "Process fluid must remain separate from steam");
                    steam.fill(GTMaterials.Steam.getFluid(378), FluidAction.EXECUTE);
                })
                .thenWaitUntil(() -> helper.assertTrue(output.getFluidInTank(0).isFluidStackIdentical(GTMaterials.LPG.getFluid(1480)), "Steam arrival alone must start recipe"))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(input.getFluidInTank(0).isFluidStackIdentical(GTMaterials.Butane.getFluid(320)), "Exactly four butane portions must be consumed");
                    helper.assertTrue(steam.getFluidInTank(0).isEmpty(), "Steam must power exactly one batch");
                    helper.assertTrue(output.getFluidInTank(0).isFluidStackIdentical(GTMaterials.LPG.getFluid(1480)), "No extra output after steam runs out");
                }).thenSucceed();
    }

    private static FluidHatchPartMachine hatch(GameTestHelper helper, BlockPos pos) {
        return (FluidHatchPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
    }
}
