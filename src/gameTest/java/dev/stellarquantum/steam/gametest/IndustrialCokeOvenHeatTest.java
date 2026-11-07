package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.IndustrialPrimitiveMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IndustrialCokeOvenHeatTest {
    @GameTest(template = "industrial_coke_oven_eight_sections", timeoutTicks = 1000)
    public static void eightSectionsHeatTheFourthCalciteChargeTo160Ticks(GameTestHelper helper) {
        var oven = (IndustrialPrimitiveMachine) machineAt(helper, 2, 2, 0);
        var input = ((ItemBusPartMachine) machineAt(helper, 1, 2, 0)).getInventory();
        var output = ((ItemBusPartMachine) machineAt(helper, 3, 2, 0)).getInventory();
        var gas = ((FluidHatchPartMachine) machineAt(helper, 2, 1, 0)).tank;
        var logic = oven.getRecipeLogic();
        var quicklime = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Quicklime);
        long[] hotStart = new long[1];
        int[] endTemperature = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(oven.isFormed(), "Waiting for maximum-length coke oven"))
                .thenExecute(() -> {
                    helper.assertTrue(oven.getAuxiliaryCount() == 8 && oven.getTemperature() == 300,
                            "Cold oven must recognize all eight sections");
                    var charge = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Calcite, 20);
                    helper.assertTrue(input.insertItem(0, charge, false).isEmpty(), "Could not load calcite");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for first calcite charge"))
                .thenExecute(() -> helper.assertTrue(logic.getDuration() == 200, "Cold charge must take 200 ticks"))
                .thenWaitUntil(() -> helper.assertTrue(output.getStackInSlot(0).getCount() == 6 &&
                        logic.isWorking() && logic.getProgress() == 0, "Waiting for the fourth charge to start"))
                .thenExecute(() -> {
                    helper.assertTrue(oven.getTemperature() >= 500 && oven.getTemperature() < 700 &&
                            logic.getDuration() == 160, "A single 200 K step must shorten the next charge to 160 ticks");
                    hotStart[0] = helper.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(output.getStackInSlot(0).getCount() == 8, "Waiting for hot output"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - hotStart[0] == 160,
                            "Hot charge must actually deliver its products after 160 server ticks");
                    helper.assertTrue(output.getStackInSlot(0).is(quicklime.getItem()) && input.getStackInSlot(0).isEmpty()
                            && gas.getFluidInTank(0).isFluidEqual(GTMaterials.CarbonDioxide.getFluid(1))
                            && gas.getFluidInTank(0).getAmount() == 4000, "Expected eight quicklime and 4000 mB CO2");
                    endTemperature[0] = oven.getTemperature();
                })
                .thenIdle(20)
                .thenExecute(() -> helper.assertTrue(oven.getTemperature() < endTemperature[0] &&
                        !logic.isWorking(), "The empty coke oven must cool after finishing"))
                .thenSucceed();
    }

    private static MetaMachine machineAt(GameTestHelper helper, int x, int y, int z) {
        return MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(new BlockPos(x, y, z)));
    }
}
