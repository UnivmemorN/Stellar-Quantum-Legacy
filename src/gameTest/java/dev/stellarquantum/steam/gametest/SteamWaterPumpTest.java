package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.SteamHatchPartMachine;
import dev.stellarquantum.steam.SteamWaterPumpMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * The 1.9 pump consumes one mB of steam for every mB of water it actually delivers and never
 * consumes steam while its export hatch is full.
 */
@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class SteamWaterPumpTest {
    private static final BlockPos CONTROLLER = new BlockPos(2, 4, 1);
    private static final BlockPos STEAM = new BlockPos(1, 4, 3);
    private static final BlockPos OUTPUT = new BlockPos(3, 4, 3);
    private static final int STEAM_FIXTURE = 16000;

    @GameTest(template = "steam_water_pump", timeoutTicks = 500)
    public static void convertsSteamToWaterOneToOneAndStopsWhenFull(GameTestHelper helper) {
        SteamWaterPumpMachine machine = UtilityTestRig.pump(helper);
        SteamHatchPartMachine steam = UtilityTestRig.steamHatch(helper, STEAM);
        FluidHatchPartMachine water = UtilityTestRig.fluidHatch(helper, OUTPUT);
        int[] firstProduction = new int[1];
        int[] steamAfterFirst = new int[1];

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                        "Waiting for the steam water pump"))
                .thenExecute(() -> {
                    helper.assertTrue(steam.tank.fillInternal(
                                    new FluidStack(GTMaterials.Steam.getFluid(), STEAM_FIXTURE),
                                    FluidAction.EXECUTE) == STEAM_FIXTURE,
                            "The steam hatch must accept the fixture");
                    helper.assertTrue(machine.getHatchModifier() == 2,
                            "An 8000 mB export hatch must use the x2 factor, found " +
                                    machine.getHatchModifier());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        water.tank.getFluidInTank(0).getAmount() > 0,
                        "Waiting for the first pump update"))
                .thenExecute(() -> {
                    helper.assertTrue(machine.getBiomeModifier() == 1000,
                            "The plains test biome must use the 1.9 1000 mB factor, found " +
                                    machine.getBiomeModifier());
                    firstProduction[0] = machine.getLastProduction();
                    steamAfterFirst[0] = steam.tank.getFluidInTank(0).getAmount();
                    int expected = machine.fluidProduction();
                    helper.assertTrue(firstProduction[0] == Math.min(expected, 8000),
                            "The first update must produce " + Math.min(expected, 8000) +
                                    " mB, found " + firstProduction[0]);
                    helper.assertTrue(water.tank.getFluidInTank(0).getAmount() == firstProduction[0],
                            "The output hatch must hold exactly the first production");
                    helper.assertTrue(steamAfterFirst[0] == STEAM_FIXTURE - firstProduction[0],
                            "The pump must consume exactly as much steam as water produced, steam left " +
                                    steamAfterFirst[0]);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(water.tank.getFluidInTank(0).getAmount() ==
                                    water.tank.getTankCapacity(0),
                            "The output hatch must stay full");
                    helper.assertTrue(steam.tank.getFluidInTank(0).getAmount() == steamAfterFirst[0],
                            "A full output hatch must not consume steam, steam left " +
                                    steam.tank.getFluidInTank(0).getAmount());
                })
                .thenExecute(() -> {
                    FluidStack drained = water.tank.drainInternal(
                            new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 4000),
                            FluidAction.EXECUTE);
                    helper.assertTrue(drained.getAmount() == 4000,
                            "The test must be able to drain 4000 mB of water");
                    firstProduction[0] = steam.tank.getFluidInTank(0).getAmount();
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        water.tank.getFluidInTank(0).getAmount() > 4000,
                        "Waiting for the pump to refill the drained water"))
                .thenExecute(() -> {
                    int waterGained = water.tank.getFluidInTank(0).getAmount() - 4000;
                    int steamLost = firstProduction[0] - steam.tank.getFluidInTank(0).getAmount();
                    helper.assertTrue(waterGained > 0 && waterGained == steamLost,
                            "Refilling must consume exactly the delivered water: " +
                                    waterGained + " water for " + steamLost + " steam");
                })
                .thenSucceed();
    }
}
