package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import dev.stellarquantum.steam.SteamSolarBoilerMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameRules;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * One weather-changing test in its own batch: it saves and restores the server day time, weather
 * and weather/daylight gamerules. It checks the real water-to-steam ratio and that a full output
 * hatch does not consume water.
 */
@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class SolarBoilerTest {
    private static final BlockPos INPUT_HATCH = new BlockPos(9, 1, 1);
    private static final BlockPos OUTPUT_HATCH = new BlockPos(7, 1, 1);
    private static final int WATER_FIXTURE = 8000;

    @GameTest(template = "utility_void_17", batch = "solar_boiler_weather", timeoutTicks = 900)
    public static void boilsWaterAtSourceRateAndHoldsWhenOutputIsFull(GameTestHelper helper) {
        var level = helper.getLevel();
        long oldDayTime = level.getDayTime();
        boolean oldRaining = level.isRaining();
        boolean oldThundering = level.isThundering();
        boolean oldDaylightCycle = level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
        boolean oldWeatherCycle = level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE);
        long[] blockedWater = new long[1];
        long[] blockedSteam = new long[1];

        helper.startSequence()
                .thenExecute(() -> {
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                    level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
                    level.setDayTime(6000L);
                    level.setWeatherParameters(240_000, 0, false, false);
                    UtilityTestRig.buildSolar(helper, Direction.NORTH, 5, 5, true);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.checkPatternWithLock(), "The test solar platform must match");
                    FluidHatchPartMachine input = UtilityTestRig.fluidHatch(helper, INPUT_HATCH);
                    helper.assertTrue(input.tank.fillInternal(new FluidStack(
                                    net.minecraft.world.level.material.Fluids.WATER, WATER_FIXTURE),
                            FluidAction.EXECUTE) == WATER_FIXTURE,
                            "The input hatch must accept the water fixture");
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the 5x5 solar boiler"))
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).getHeat() > 2000,
                        "Waiting for the solar boiler to reach a representative heat"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    int heat = machine.getHeat();
                    int last = machine.getLastTickSteam();
                    // Source: nine inner collectors in a 5x5 shell, each rated at 10 mB/t.
                    int expected = 90 * Math.max(0, heat - SteamSolarBoilerMachine.HEAT_INCREMENT) /
                            SteamSolarBoilerMachine.HEAT_MAXIMUM;
                    helper.assertTrue(last == expected,
                            "Steam output must scale with heat: expected " + expected +
                                    " mB/t at heat " + heat + ", found " + last);
                    helper.assertTrue(machine.getSteamProduced() > 0,
                            "The boiler must have produced steam");
                    helper.assertTrue(machine.getWaterConsumed() == machine.getCyclesStarted() +
                                    machine.getSteamProduced() / SteamSolarBoilerMachine.STEAM_PER_WATER,
                            "Water use must be one per cycle plus 1 mB per 160 mB of steam, found " +
                                    machine.getWaterConsumed() + " water for " +
                                    machine.getSteamProduced() + " steam and " +
                                    machine.getCyclesStarted() + " cycles");
                    FluidHatchPartMachine output = UtilityTestRig.fluidHatch(helper, OUTPUT_HATCH);
                    helper.assertTrue(output.tank.getFluidInTank(0).getAmount() ==
                                    machine.getSteamProduced(),
                            "The output hatch must hold exactly the steam that was produced");
                })
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    FluidHatchPartMachine output = UtilityTestRig.fluidHatch(helper, OUTPUT_HATCH);
                    int missing = output.tank.getTankCapacity(0) - output.tank.getFluidInTank(0).getAmount();
                    helper.assertTrue(output.tank.fillInternal(new FluidStack(GTMaterials.Steam.getFluid(), missing),
                            FluidAction.EXECUTE) == missing, "The output hatch must be filled to capacity");
                    blockedWater[0] = machine.getWaterConsumed();
                    blockedSteam[0] = machine.getSteamProduced();
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getWaterConsumed() == blockedWater[0],
                            "A full output hatch must not consume water");
                    helper.assertTrue(machine.getSteamProduced() == blockedSteam[0],
                            "A full output hatch must not create steam");
                    FluidHatchPartMachine output = UtilityTestRig.fluidHatch(helper, OUTPUT_HATCH);
                    output.tank.drainInternal(new FluidStack(GTMaterials.Steam.getFluid(), 1000),
                            FluidAction.EXECUTE);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        UtilityTestRig.solar(helper).getSteamProduced() > blockedSteam[0],
                        "Production must resume after the output is drained"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getWaterConsumed() == machine.getCyclesStarted() +
                                    machine.getSteamProduced() / SteamSolarBoilerMachine.STEAM_PER_WATER,
                            "Water-to-steam conservation must still hold after draining the output");
                })
                .thenExecute(() -> restore(level, oldDayTime, oldRaining, oldThundering,
                        oldDaylightCycle, oldWeatherCycle))
                .thenSucceed();
    }

    private static void restore(net.minecraft.server.level.ServerLevel level, long dayTime,
                                boolean raining, boolean thundering, boolean daylightCycle,
                                boolean weatherCycle) {
        level.setDayTime(dayTime);
        if (raining) {
            level.setWeatherParameters(0, 24_000, true, thundering);
        } else {
            level.setWeatherParameters(24_000, 0, false, false);
        }
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(daylightCycle, level.getServer());
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(weatherCycle, level.getServer());
    }
}
