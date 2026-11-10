package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.CoalCombustorMachine;
import dev.stellarquantum.steam.HeatFurnaceMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.HeatSourceMachine;
import dev.stellarquantum.steam.HeatSourceProfile;
import dev.stellarquantum.steam.LavaCombustorMachine;
import dev.stellarquantum.steam.SolarCombustorMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatCapability;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.TemperatureCondition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;

/**
 * Source-side GameTests of the six ordinary and six dense GTSteam 1.9 combustor families.
 *
 * <p>The parameter table is checked against {@link HeatSourceTestSupport}'s literal expectation
 * table, never against the production getters. Warm-up, dense fuel consumption, generation rate,
 * lava fuel filtering and the real container loop are measured from actual ticks. The ordinary
 * methods never touch global weather or time; only the two solar methods run in the dedicated
 * {@code thermal_solar_weather} batch and save/restore every global they change.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeatSourceSeriesTest {

    private static final HeatSourceProfile.Kind[] KINDS = {
            HeatSourceProfile.Kind.COAL, HeatSourceProfile.Kind.LAVA, HeatSourceProfile.Kind.SOLAR
    };
    private static final boolean[] DENSITY = { false, true };

    // ---------------------------------------------------------------------------------------------
    // Parameter table
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 200)
    public static void allThirtySixSourceDefinitionsExposeTheirLiteralProfile(GameTestHelper helper) {
        helper.assertTrue(ThermalMachines.COAL_COMBUSTOR.length == 6 &&
                        ThermalMachines.DENSE_COAL_COMBUSTOR.length == 6 &&
                        ThermalMachines.LAVA_COMBUSTOR.length == 6 &&
                        ThermalMachines.DENSE_LAVA_COMBUSTOR.length == 6 &&
                        ThermalMachines.SOLAR_COMBUSTOR.length == 6 &&
                        ThermalMachines.DENSE_SOLAR_COMBUSTOR.length == 6,
                "Every source family must register exactly the six source materials");
        helper.assertTrue(ThermalMachines.LEAD_COAL_COMBUSTOR == ThermalMachines.COAL_COMBUSTOR[0],
                "LEAD_COAL_COMBUSTOR must stay the tier-1 ordinary coal alias");
        helper.assertTrue(ThermalMachines.HEAT_INPUT_HATCH.length == 9 &&
                        ThermalMachines.HEAT_OUTPUT_HATCH.length == 9,
                "The heat hatch arrays must have ULV..UV (9) tiers");
        helper.assertTrue(ThermalMachines.LV_HEAT_INPUT_HATCH == ThermalMachines.HEAT_INPUT_HATCH[1],
                "LV_HEAT_INPUT_HATCH must stay the expanded alias");
        helper.assertTrue(ThermalMachines.LV_HEAT_OUTPUT_HATCH == ThermalMachines.HEAT_OUTPUT_HATCH[1],
                "LV_HEAT_OUTPUT_HATCH must stay the expanded alias");
        helper.assertTrue(ThermalMachines.SINGLE_MACHINES.size() == 36 + 18 + 9,
                "The single-machine list must contain 36 fuel/solar sources, 18 hatches and 9 electric heaters, found " +
                        ThermalMachines.SINGLE_MACHINES.size());

        for (HeatSourceProfile.Kind kind : KINDS) {
            for (boolean dense : DENSITY) {
                var definitions = HeatSourceTestSupport.definitions(kind, dense);
                for (int tier = 1; tier <= 6; tier++) {
                    var expected = HeatSourceTestSupport.expected(kind, tier, dense);
                    var definition = definitions[tier - 1];
                    helper.assertTrue(definition != null, "Missing " + expected.id() + " definition");
                    helper.assertTrue(definition.getId().getPath().equals(expected.id()),
                            "Expected machine id " + expected.id() + " but found " +
                                    definition.getId().getPath());
                    var placed = HeatSourceTestSupport.placeSource(helper, HeatTestRig.STANDALONE_C,
                            definition, Direction.NORTH);
                    HeatSourceTestSupport.assertProfile(helper, placed, expected);
                    HeatSourceTestSupport.resetHeat(placed);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 200)
    public static void everyFaceExposesHeatButOnlyTheSourceFaceExports(GameTestHelper helper) {
        record Case(HeatSourceProfile.Kind kind, int tier, boolean dense, Direction facing) {}
        var cases = new Case[] {
                new Case(HeatSourceProfile.Kind.COAL, 1, false, Direction.NORTH),
                new Case(HeatSourceProfile.Kind.LAVA, 4, true, Direction.NORTH),
                new Case(HeatSourceProfile.Kind.SOLAR, 6, true, Direction.NORTH)
        };
        for (Case testCase : cases) {
            var machine = HeatSourceTestSupport.placeSource(helper, HeatTestRig.STANDALONE_C,
                    testCase.kind(), testCase.tier(), testCase.dense(), testCase.facing());
            var expected = HeatSourceTestSupport.expected(testCase.kind(), testCase.tier(), testCase.dense());
            HeatSourceTestSupport.assertProfile(helper, machine, expected);
            // A fresh source stores no HU, so seed the fixture with a real store before the
            // direction probes (1000 HU, bounded by the source capacity). The extractor oracle
            // stays exact; only the fixture energy changes.
            machine.getHeatContainer().changeHeat(1000L);
            HeatSourceTestSupport.assertDirections(helper, HeatTestRig.STANDALONE_C, machine);
            HeatSourceTestSupport.resetHeat(machine);
        }
        helper.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // Warm-up law
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 300)
    public static void ordinaryCoalWarmsInFiveKelvinStepsAndConsumesOneBurnTickPerTwelve(GameTestHelper helper) {
        assertWarmUp(helper, HeatSourceProfile.Kind.COAL, 1, false, 5, 1, 96);
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 300)
    public static void denseCoalWarmsInTenKelvinStepsAndConsumesTwoBurnTicksPerTwelve(GameTestHelper helper) {
        assertWarmUp(helper, HeatSourceProfile.Kind.COAL, 1, true, 10, 2, 192);
    }

    private static void assertWarmUp(GameTestHelper helper, HeatSourceProfile.Kind kind, int tier, boolean dense,
            int expectedTemperatureStep, int expectedBurnConsumption, int expectedHeatStep) {
        var machine = HeatSourceTestSupport.placeSource(helper, HeatTestRig.STANDALONE_C, kind, tier, dense,
                Direction.NORTH);
        var coal = (CoalCombustorMachine) machine;
        var heat = coal.getHeatContainer();
        int[] lastTemperature = { heat.getTemperature() };
        int[] lastFuel = { -1 };
        long[] lastChangeOffset = { -1L };
        long[] lastFuelOffset = { -1L };
        int[] temperatureSteps = { 0 };
        int[] fuelEvents = { 0 };
        long[] heatFromSteps = { 0L };
        var sequence = helper.startSequence()
                .thenExecute(() -> helper.assertTrue(
                        coal.importItems.insertItem(0, new ItemStack(Items.COAL), false).isEmpty(),
                        "The source must accept one coal: " + HeatTestRig.describe(machine)))
                .thenWaitUntil(() -> helper.assertTrue(coal.isBurning() && coal.getFuelMaxBurnTime() > 0,
                        "Waiting for the real coal to ignite: " + HeatTestRig.describe(machine)));
        // 30 observations are enough for three dense / two ordinary heating steps.
        for (int tick = 0; tick < 54; tick++) {
            sequence.thenIdle(1).thenExecute(() -> {
                long offset = machine.getOffsetTimer();
                int temperature = heat.getTemperature();
                int fuel = coal.getFuelBurnTimeLeft();
                if (lastFuel[0] >= 0 && fuel < lastFuel[0]) {
                    int delta = lastFuel[0] - fuel;
                    helper.assertTrue(delta == expectedBurnConsumption,
                            "A " + (dense ? "dense" : "ordinary") + " source must consume " +
                                    expectedBurnConsumption + " burn ticks per 12-tick step, saw " + delta +
                                    "; " + HeatTestRig.describe(machine));
                    if (lastFuelOffset[0] >= 0) {
                        helper.assertTrue(offset - lastFuelOffset[0] == 12,
                                "Burn ticks must be consumed every 12 offset ticks, spacing was " +
                                        (offset - lastFuelOffset[0]) + "; " + HeatTestRig.describe(machine));
                    }
                    lastFuelOffset[0] = offset;
                    fuelEvents[0]++;
                }
                if (temperature != lastTemperature[0]) {
                    helper.assertTrue(temperature - lastTemperature[0] == expectedTemperatureStep,
                            "Temperature must step by " + expectedTemperatureStep + " K, saw " +
                                    (temperature - lastTemperature[0]) + "; " + HeatTestRig.describe(machine));
                    if (lastChangeOffset[0] >= 0) {
                        long spacing = offset - lastChangeOffset[0];
                        helper.assertTrue(Math.floorMod(spacing, dense ? 12 : 24) == 0,
                                "Heating steps must keep the source cadence (dense 12, ordinary 24), spacing " +
                                        spacing + "; " + HeatTestRig.describe(machine));
                    }
                    lastChangeOffset[0] = offset;
                    temperatureSteps[0]++;
                    if (offset % 10 != 0) {
                        // No generation event on this tick, so the HU jump is exactly the fuel step.
                        helper.assertTrue(heat.getHeatStored() >= heatFromSteps[0] + expectedHeatStep,
                                "A heating step must add the literal " + expectedHeatStep + " HU; " +
                                        HeatTestRig.describe(machine));
                    }
                    heatFromSteps[0] += expectedHeatStep;
                }
                lastTemperature[0] = temperature;
                lastFuel[0] = fuel;
            });
        }
        sequence.thenExecute(() -> {
            helper.assertTrue(temperatureSteps[0] >= 2,
                    "The source must perform at least two literal heating steps; " +
                            HeatTestRig.describe(machine));
            helper.assertTrue(fuelEvents[0] >= 2,
                    "The source must consume burn time at least twice; " + HeatTestRig.describe(machine));
            helper.assertTrue(coal.isBurning(), "The source must still be burning; " +
                    HeatTestRig.describe(machine));
            helper.assertTrue(heat.getTemperature() < 373,
                    "This short warm-up must stay below the 373 K generation threshold; " +
                            HeatTestRig.describe(machine));
            helper.assertTrue(heat.getHeatStored() == heatFromSteps[0],
                    "Below 373 K the stored HU must be exactly the sum of the literal fuel steps (" +
                            heatFromSteps[0] + " HU), found " + heat.getHeatStored() + " HU; " +
                            HeatTestRig.describe(machine));
        }).thenSucceed();
    }

    /**
     * The source container rejects a heating step that would overshoot its material maximum, so
     * the last below-maximum value is preserved instead of a fixed clamp. These three literal
     * values are the 1.9 warm-up quirk.
     */
    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 2600)
    public static void ordinaryChromeWarmUpPlateausAt1468Kelvin(GameTestHelper helper) {
        assertOvershoot(helper, HeatSourceProfile.Kind.COAL, 5, false, 1468);
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 1200)
    public static void denseInvarWarmUpPlateausAt1253Kelvin(GameTestHelper helper) {
        assertOvershoot(helper, HeatSourceProfile.Kind.COAL, 4, true, 1253);
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 1200)
    public static void denseChromeWarmUpPlateausAt1443Kelvin(GameTestHelper helper) {
        assertOvershoot(helper, HeatSourceProfile.Kind.COAL, 5, true, 1443);
    }

    private static void assertOvershoot(GameTestHelper helper, HeatSourceProfile.Kind kind, int tier, boolean dense,
            int literaPlateau) {
        var machine = HeatSourceTestSupport.placeSource(helper, HeatTestRig.STANDALONE_C, kind, tier, dense,
                Direction.NORTH);
        var coal = (CoalCombustorMachine) machine;
        var heat = coal.getHeatContainer();
        var expected = HeatSourceTestSupport.expected(kind, tier, dense);
        helper.assertTrue(
                coal.importItems.insertItem(0, new ItemStack(Items.COAL, 4), false).isEmpty(),
                "The source must accept the warm-up coal: " + HeatTestRig.describe(machine));
        // The real burn reaches the plateau (ordinary Chrome needs ~47 steps of 24 ticks).
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(heat.getTemperature() == literaPlateau,
                        "Waiting for the literal " + literaPlateau + " K plateau of " + expected.id() + "; " +
                                HeatTestRig.describe(machine)))
                .thenExecute(() -> helper.assertTrue(coal.isBurning(),
                        "The plateau must be reached with a real burn still active; " +
                                HeatTestRig.describe(machine)))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(heat.getTemperature() == literaPlateau,
                            "The rejected overshoot must keep the last below-maximum value " + literaPlateau +
                                    " K, found " + heat.getTemperature() + " K; " +
                                    HeatTestRig.describe(machine));
                    helper.assertTrue(heat.getTemperature() < expected.maxTemperature(),
                            "The plateau must stay strictly below the " + expected.maxTemperature() +
                                    " K maximum instead of being clamped; " + HeatTestRig.describe(machine));
                    helper.assertTrue(heat.getHeatStored() <= expected.capacity(),
                            "The source must never store beyond its " + expected.capacity() + " HU; " +
                                    HeatTestRig.describe(machine));
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // Generation law and lava fuel handling
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 500)
    public static void generationUsesTheTenTickTemperatureRatioNotTheTooltipAverage(GameTestHelper helper) {
        var machine = HeatSourceTestSupport.placeSource(helper, HeatTestRig.STANDALONE_C,
                HeatSourceProfile.Kind.COAL, 4, true, Direction.NORTH);
        var coal = (CoalCombustorMachine) machine;
        var heat = coal.getHeatContainer();
        int baseOutput = 160;
        int maxTemperature = 1273;
        // Unit fixture: a real dense Invar source held at 600 K with no fuel. Cooling only changes
        // the temperature, so every positive HU delta is one isolated ten-tick generation step.
        // The real fuel-driven continuous chains are covered by the dedicated continuous tests.
        heat.changeHeat(-heat.getHeatStored());
        heat.setTemperature(600);
        long[] lastHeat = { heat.getHeatStored() };
        long[] lastGenerationOffset = { -1L };
        int[] generationEvents = { 0 };
        long[] generatedTotal = { 0L };
        var sequence = helper.startSequence()
                .thenExecute(() -> helper.assertFalse(coal.isBurning(),
                        "The unit generation fixture must stay unfuelled: " + HeatTestRig.describe(machine)));
        for (int tick = 0; tick < 80; tick++) {
            sequence.thenIdle(1).thenExecute(() -> {
                long offset = machine.getOffsetTimer();
                int temperature = heat.getTemperature();
                long hu = heat.getHeatStored();
                long delta = hu - lastHeat[0];
                lastHeat[0] = hu;
                if (delta <= 0) return;
                int expected = (int) (baseOutput * (temperature / (maxTemperature * 1.0)) / 2);
                helper.assertTrue(temperature >= 373,
                        "Generation must only happen at or above 373 K; " +
                                HeatTestRig.describe(machine));
                helper.assertTrue(delta == expected,
                        "Each generation tick must add floor(" + baseOutput + " * T / " + maxTemperature +
                                " / 2) = " + expected + " HU at " + temperature + " K, got " + delta +
                                "; offset=" + offset + "; " + HeatTestRig.describe(machine));
                helper.assertTrue(delta < baseOutput,
                        "The ten-tick generation must not add the whole " + baseOutput +
                                " base output as a per-tick average, got " + delta + " HU; " +
                                HeatTestRig.describe(machine));
                if (lastGenerationOffset[0] >= 0) {
                    helper.assertTrue(offset - lastGenerationOffset[0] == 10,
                            "Generation events must be exactly 10 ticks apart, spacing " +
                                    (offset - lastGenerationOffset[0]) + "; " +
                                    HeatTestRig.describe(machine));
                }
                lastGenerationOffset[0] = offset;
                generationEvents[0]++;
                generatedTotal[0] += delta;
            });
        }
        sequence.thenExecute(() -> {
            helper.assertTrue(generationEvents[0] >= 4,
                    "The hot dense source must generate at least four times; " +
                            HeatTestRig.describe(machine));
            helper.assertTrue(heat.getHeatStored() == generatedTotal[0],
                    "The unfuelled store must be exactly the sum of the independent generation " +
                            "steps (" + generatedTotal[0] + " HU), found " + heat.getHeatStored() +
                            " HU; " + HeatTestRig.describe(machine));
            helper.assertFalse(coal.isBurning(),
                    "The unit generation fixture must never ignite; " + HeatTestRig.describe(machine));
        }).thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 500)
    public static void lavaTankAcceptsOnlyExactTaglessLavaBiomassAndCreosote(GameTestHelper helper) {
        helper.assertTrue(LavaCombustorMachine.FUEL_TANK_CAPACITY == 16000,
                "The source lava tank must be 16000 mB");
        var table = LavaCombustorMachine.getFuelToConsumption();
        helper.assertTrue(table.getInt(GTMaterials.Lava.getFluid()) == 100,
                "Lava consumption must be 100 mB");
        helper.assertTrue(table.getInt(GTMaterials.Biomass.getFluid()) == 200,
                "Biomass consumption must be 200 mB");
        helper.assertTrue(table.getInt(GTMaterials.Creosote.getFluid()) == 250,
                "Creosote consumption must be 250 mB");

        var machine = HeatSourceTestSupport.placeSource(helper, HeatTestRig.STANDALONE_C,
                HeatSourceProfile.Kind.LAVA, 1, false, Direction.NORTH);
        var lava = (LavaCombustorMachine) machine;
        var tank = lava.fuelTank;
        helper.assertTrue(tank.getTankCapacity(0) == 16000, "The real fuel tank must hold 16000 mB");

        // Water is filtered out at the tank itself.
        helper.assertTrue(tank.fillInternal(new FluidStack(Fluids.WATER, 1000), FluidAction.SIMULATE) == 0,
                "The lava tank must reject water in simulation");
        helper.assertTrue(tank.fillInternal(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE) == 0,
                "The lava tank must reject water");
        helper.assertTrue(tank.getFluidInTank(0).isEmpty(), "A rejected water stack must not enter the tank");

        // Any NBT tag, including an empty compound tag, is refused.
        var tagged = new FluidStack(GTMaterials.Lava.getFluid(), 100);
        tagged.setTag(new CompoundTag());
        helper.assertTrue(tank.fillInternal(tagged, FluidAction.EXECUTE) == 0,
                "Lava with an empty compound tag must be rejected");
        helper.assertTrue(tank.getFluidInTank(0).isEmpty(), "Tagged lava must not enter the tank");

        // 99 mB is accepted as fluid but must not ignite anything.
        helper.assertTrue(tank.fillInternal(new FluidStack(GTMaterials.Lava.getFluid(), 99), FluidAction.EXECUTE) == 99,
                "The tank may store a partial lava amount");
        helper.startSequence().thenIdle(20).thenExecute(() -> {
            helper.assertFalse(lava.isBurning(), "99 mB of lava must not ignite the source; " +
                    HeatTestRig.describe(machine));
            helper.assertTrue(lava.getFuelMaxBurnTime() == 0,
                    "99 mB of lava must not start a burn; " + HeatTestRig.describe(machine));
        }).thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 400)
    public static void exactLavaBiomassAndCreosoteAmountsEachIgniteAFreshSource(GameTestHelper helper) {
        record Fuel(String label, net.minecraftforge.fluids.FluidStack stack) {}
        var fuels = new Fuel[] {
                new Fuel("lava", new FluidStack(GTMaterials.Lava.getFluid(), 100)),
                new Fuel("biomass", new FluidStack(GTMaterials.Biomass.getFluid(), 200)),
                new Fuel("creosote", new FluidStack(GTMaterials.Creosote.getFluid(), 250))
        };
        var sequence = helper.startSequence();
        for (int index = 0; index < fuels.length; index++) {
            int cycle = index;
            sequence.thenExecute(() -> {
                var machine = HeatSourceTestSupport.placeSource(helper, HeatTestRig.STANDALONE_C,
                        HeatSourceProfile.Kind.LAVA, 1, false, Direction.NORTH);
                var lava = (LavaCombustorMachine) machine;
                var fuel = fuels[cycle];
                int accepted = lava.fuelTank.fillInternal(fuel.stack().copy(), FluidAction.EXECUTE);
                helper.assertTrue(accepted == fuel.stack().getAmount(),
                        "The " + fuel.label() + " tank fill must accept the exact amount " +
                                fuel.stack().getAmount() + ", accepted " + accepted);
                int expectedConsumption = lava.getFuelToConsumption().getInt(fuel.stack().getFluid());
                helper.assertTrue(expectedConsumption == fuel.stack().getAmount(),
                        "The " + fuel.label() + " consumption must equal the exact ignition amount");
            });
            sequence.thenWaitUntil(() -> {
                var lava = (LavaCombustorMachine) MetaMachine.getMachine(helper.getLevel(),
                        helper.absolutePos(HeatTestRig.STANDALONE_C));
                helper.assertTrue(lava.isBurning() && lava.getFuelMaxBurnTime() == 100,
                        "Waiting for " + fuels[cycle].label() + " to ignite with the fixed 100 burn ticks; " +
                                HeatTestRig.describe(lava));
            });
            sequence.thenIdle(15).thenExecute(() -> {
                var lava = (LavaCombustorMachine) MetaMachine.getMachine(helper.getLevel(),
                        helper.absolutePos(HeatTestRig.STANDALONE_C));
                helper.assertTrue(lava.fuelTank.getFluidInTank(0).isEmpty(),
                        "The exact " + fuels[cycle].label() + " amount must be drained on ignition; " +
                                HeatTestRig.describe(lava));
                helper.assertTrue(lava.getHeatContainer().getTemperature() > HeatTestRig.ROOM_TEMPERATURE,
                        "The real " + fuels[cycle].label() + " burn must warm the source; " +
                                HeatTestRig.describe(lava));
            });
        }
        sequence.thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 400)
    public static void realLavaBucketFillsTheTankAndReturnsAnEmptyBucketWithoutVoiding(GameTestHelper helper) {
        var machine = HeatSourceTestSupport.placeSource(helper, HeatTestRig.STANDALONE_C,
                HeatSourceProfile.Kind.LAVA, 1, false, Direction.NORTH);
        var lava = (LavaCombustorMachine) machine;
        var tank = lava.fuelTank;
        helper.startSequence()
                .thenExecute(() -> helper.assertTrue(
                        lava.importItems.insertItem(0, new ItemStack(Items.LAVA_BUCKET), false).isEmpty(),
                        "The lava source must accept a real lava bucket container; " +
                                HeatTestRig.describe(machine)))
                .thenIdle(3)
                .thenExecute(() -> {
                    // Auto-ignition already drained its 100 mB charge: the ledger is 900 mB left in
                    // the tank plus the fixed 100-tick lava burn it started.
                    helper.assertTrue(tank.getFluidInTank(0).getFluid() == GTMaterials.Lava.getFluid() &&
                                    tank.getFluidInTank(0).getAmount() == 900,
                            "A real lava bucket must add 1000 mB and auto-ignite 100 mB, leaving 900 mB; " +
                                    "tank has " + tank.getFluidInTank(0).getAmount() + " mB; " +
                                    HeatTestRig.describe(machine));
                    helper.assertTrue(lava.getFuelMaxBurnTime() == 100,
                            "The consumed 100 mB must be the fixed 100-tick lava burn; " +
                                    HeatTestRig.describe(machine));
                    helper.assertTrue(lava.importItems.getStackInSlot(0).isEmpty(),
                            "The consumed bucket must leave the input slot; " + HeatTestRig.describe(machine));
                    var returned = lava.exportItems.getStackInSlot(0);
                    helper.assertTrue(returned.is(Items.BUCKET) && returned.getCount() == 1,
                            "The real bucket must return exactly one empty bucket, got " + returned + "; " +
                                    HeatTestRig.describe(machine));
                    helper.assertFalse(returned.is(Items.LAVA_BUCKET),
                            "A returned container must never be the filled lava bucket; " +
                                    HeatTestRig.describe(machine));
                })
                // A blocked empty-container return must leave both the tank and the container untouched.
                .thenExecute(() -> {
                    lava.exportItems.setStackInSlot(0, new ItemStack(Items.DIRT, 64));
                    helper.assertTrue(
                            lava.importItems.insertItem(0, new ItemStack(Items.LAVA_BUCKET), false).isEmpty(),
                            "The blocked case must still accept the container into the input slot; " +
                                    HeatTestRig.describe(machine));
                })
                .thenIdle(4)
                .thenExecute(() -> {
                    helper.assertTrue(tank.getFluidInTank(0).getAmount() == 900,
                            "A blocked empty-container return must not add lava, the ledger stays at " +
                                    "900 mB stored, tank has " + tank.getFluidInTank(0).getAmount() +
                                    " mB; " + HeatTestRig.describe(machine));
                    helper.assertTrue(lava.importItems.getStackInSlot(0).is(Items.LAVA_BUCKET) &&
                                    lava.importItems.getStackInSlot(0).getCount() == 1,
                            "A blocked return must keep the original lava bucket, got " +
                                    lava.importItems.getStackInSlot(0) + "; " + HeatTestRig.describe(machine));
                    helper.assertTrue(lava.exportItems.getStackInSlot(0).is(Items.DIRT) &&
                                    lava.exportItems.getStackInSlot(0).getCount() == 64,
                            "A blocked return must preserve the blocking output stack; " +
                                    HeatTestRig.describe(machine));
                })
                .thenExecute(() -> lava.exportItems.setStackInSlot(0, ItemStack.EMPTY))
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(tank.getFluidInTank(0).getAmount() == 1900,
                            "Unblocking the output must drain exactly one more 1000 mB bucket onto the " +
                                    "900 mB ledger, so 1900 mB remains stored and 100 mB is burned " +
                                    "(2000 mB filled in total); tank has " +
                                    tank.getFluidInTank(0).getAmount() + " mB; " +
                                    HeatTestRig.describe(machine));
                    helper.assertTrue(lava.exportItems.getStackInSlot(0).is(Items.BUCKET),
                            "The unblocked bucket must return one empty bucket; " +
                                    HeatTestRig.describe(machine));
                })
                .thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 300)
    public static void denseCoalRejectsFluidContainersAndKeepsBurningWithFullAsh(GameTestHelper helper) {
        var machine = HeatSourceTestSupport.placeSource(helper, HeatTestRig.STANDALONE_C,
                HeatSourceProfile.Kind.COAL, 1, true, Direction.NORTH);
        var coal = (CoalCombustorMachine) machine;
        var heat = coal.getHeatContainer();
        helper.startSequence().thenIdle(1).thenExecute(() -> {
            for (var container : new ItemStack[] { new ItemStack(Items.LAVA_BUCKET),
                    new ItemStack(Items.WATER_BUCKET) }) {
                var remainder = coal.importItems.insertItem(0, container.copy(), false);
                helper.assertTrue(remainder.is(container.getItem()) && remainder.getCount() == 1,
                        "A fluid container must be rejected unchanged, got " + remainder + "; " +
                                HeatTestRig.describe(machine));
                helper.assertTrue(coal.importItems.getStackInSlot(0).isEmpty(),
                        "A rejected fluid container must leave the fuel slot empty; " +
                                HeatTestRig.describe(machine));
            }
            coal.exportItems.setStackInSlot(0, new ItemStack(Items.IRON_NUGGET, 64));
            helper.assertTrue(coal.importItems.insertItem(0, new ItemStack(Items.COAL), false).isEmpty(),
                    "The dense coal source must accept a real coal; " + HeatTestRig.describe(machine));
        }).thenWaitUntil(() -> helper.assertTrue(coal.isBurning(),
                "Waiting for the dense coal burn with a full ash slot; " + HeatTestRig.describe(machine)))
                .thenIdle(25).thenExecute(() -> {
                    helper.assertTrue(coal.isBurning(),
                            "A full ash slot must not stop combustion; " + HeatTestRig.describe(machine));
                    helper.assertTrue(heat.getTemperature() > HeatTestRig.ROOM_TEMPERATURE,
                            "A full ash slot must not stop warming; " + HeatTestRig.describe(machine));
                    var ash = coal.exportItems.getStackInSlot(0);
                    helper.assertTrue(ash.is(Items.IRON_NUGGET) && ash.getCount() == 64,
                            "A failed ash insertion must preserve the full slot, got " + ash + "; " +
                                    HeatTestRig.describe(machine));
                }).thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // Higher heat hatch tiers
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 400)
    public static void everyHeatHatchTierUsesTheLiteralCapacityFlowAndSideRules(GameTestHelper helper) {
        for (int tier = 0; tier < 9; tier++) {
            int hatchTier = tier;
            var expectedCapacity = HeatSourceTestSupport.SOURCE_CAPACITY[tier];
            var expectedFlow = HeatSourceTestSupport.SOURCE_FLOW[tier];
            int expectedMaxTemperature = HeatSourceTestSupport.SOURCE_MAX_TEMPERATURE[tier];
            var input = placeHatch(helper, HeatTestRig.STANDALONE_A, tier, false);
            helper.assertTrue(input.tier == hatchTier, "Input hatch tier must be " + tier);
            helper.assertFalse(input.isExport, "An input hatch must not be marked export");
            var inputHeat = input.getHeatContainer();
            helper.assertTrue(inputHeat.getHeatCapacity() == expectedCapacity,
                    "Tier " + tier + " input capacity must be " + expectedCapacity + " HU, was " +
                            inputHeat.getHeatCapacity());
            helper.assertTrue(inputHeat.getMaxTemperature() == expectedMaxTemperature,
                    "Tier " + tier + " input max temperature must be " + expectedMaxTemperature + " K, was " +
                            inputHeat.getMaxTemperature());
            helper.assertTrue(inputHeat.getMaxInputHeatFlow() == expectedFlow,
                    "Tier " + tier + " input flow must be " + expectedFlow + " HU/t, was " +
                            inputHeat.getMaxInputHeatFlow());
            helper.assertTrue(inputHeat.getMaxOutputHeatFlow() == 0L,
                    "Tier " + tier + " input hatch must not export heat");
            var be = helper.getLevel().getBlockEntity(helper.absolutePos(HeatTestRig.STANDALONE_A));
            helper.assertTrue(be != null, "Missing input hatch block entity at tier " + tier);
            for (Direction side : Direction.values()) {
                var view = be.getCapability(HeatCapability.HEAT, side).orElse(null);
                helper.assertTrue(view != null, "Tier " + tier + " input hatch must expose " + side);
                helper.assertTrue(view.getMaxInputHeatFlow() == expectedFlow,
                        "Tier " + tier + " input hatch must accept up to " + expectedFlow + " HU/t on " + side);
                helper.assertTrue(view.getMaxOutputHeatFlow() == 0L,
                        "Tier " + tier + " input hatch must not export on " + side);
            }
            // A full input hatch rejects more HU and changes neither HU nor temperature.
            inputHeat.changeHeat(expectedCapacity - inputHeat.getHeatStored());
            inputHeat.setTemperature(expectedMaxTemperature);
            long stored = inputHeat.getHeatStored();
            int temperature = inputHeat.getTemperature();
            helper.assertTrue(inputHeat.receiveHeat(100, expectedMaxTemperature + 100, false) == 0L,
                    "A full tier " + tier + " input hatch must reject more heat");
            helper.assertTrue(inputHeat.getHeatStored() == stored,
                    "A full tier " + tier + " input hatch must not change stored HU");
            helper.assertTrue(inputHeat.getTemperature() == temperature,
                    "A full tier " + tier + " input hatch must not change temperature");

            var output = placeHatch(helper, HeatTestRig.STANDALONE_B, tier, true);
            helper.assertTrue(output.tier == hatchTier, "Output hatch tier must be " + tier);
            helper.assertTrue(output.isExport, "An output hatch must be marked export");
            var outputHeat = output.getHeatContainer();
            helper.assertTrue(outputHeat.getHeatCapacity() == expectedCapacity,
                    "Tier " + tier + " output capacity must be " + expectedCapacity + " HU");
            helper.assertTrue(outputHeat.getMaxTemperature() == expectedMaxTemperature,
                    "Tier " + tier + " output max temperature must be " + expectedMaxTemperature + " K");
            helper.assertTrue(outputHeat.getMaxOutputHeatFlow() == expectedFlow,
                    "Tier " + tier + " output flow must be " + expectedFlow + " HU/t");
            outputHeat.changeHeat(expectedCapacity / 2 - outputHeat.getHeatStored());
            outputHeat.setTemperature(400);
            Direction front = output.getFrontFacing();
            var outputBe = helper.getLevel().getBlockEntity(helper.absolutePos(HeatTestRig.STANDALONE_B));
            helper.assertTrue(outputBe != null, "Missing output hatch block entity at tier " + tier);
            for (Direction side : Direction.values()) {
                var view = outputBe.getCapability(HeatCapability.HEAT, side).orElse(null);
                helper.assertTrue(view != null, "Tier " + tier + " output hatch must expose " + side);
                if (side == front) {
                    helper.assertTrue(view.getMaxOutputHeatFlow() == expectedFlow,
                            "Tier " + tier + " output hatch must export " + expectedFlow + " HU/t on its front");
                } else {
                    helper.assertTrue(view.getMaxOutputHeatFlow() == 0L,
                            "Tier " + tier + " output hatch must not export on " + side);
                }
                helper.assertTrue(view.receiveHeat(10, 400, false) == 0L,
                        "Tier " + tier + " output hatch must never receive heat on " + side);
            }
        }
        helper.succeed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 200)
    public static void matchingTierOutputHatchTransfersItsWholeStoreIntoTheInputHatch(GameTestHelper helper) {
        // The output hatch is placed, then re-faced toward the input hatch before its final reference is resolved.
        // The re-faced block is a new block entity, so bind the reference once (effectively final) and never
        // reassign it: it is captured by the ticking lambdas below.
        placeHatch(helper, new BlockPos(6, 2, 4), 1, true);
        var input = placeHatch(helper, new BlockPos(7, 2, 4), 1, false);
        // The output hatch only pushes through its front, so face it at the input hatch.
        helper.setBlock(new BlockPos(6, 2, 4), HeatSourceTestSupport.facingState(
                ThermalMachines.HEAT_OUTPUT_HATCH[1].getBlock(), Direction.EAST));
        var output = (HeatHatchMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(new BlockPos(6, 2, 4)));
        var outputHeat = output.getHeatContainer();
        var inputHeat = input.getHeatContainer();
        outputHeat.changeHeat(1000 - outputHeat.getHeatStored());
        outputHeat.setTemperature(400);
        long[] inputBefore = { inputHeat.getHeatStored() };
        helper.startSequence()
                .thenExecute(() -> helper.assertTrue(output.getFrontFacing() == Direction.EAST,
                        "The output hatch must face the input hatch, front is " + output.getFrontFacing()))
                .thenIdle(4)
                .thenExecute(() -> {
                    long received = inputHeat.getHeatStored() - inputBefore[0];
                    helper.assertTrue(received == 1000,
                            "The matching-tier output must transfer its whole 1000 HU store, received " +
                                    received + "; output has " + outputHeat.getHeatStored() + " HU");
                    helper.assertTrue(outputHeat.getHeatStored() == 0,
                            "The output hatch must be emptied, still has " + outputHeat.getHeatStored() + " HU");
                    helper.assertTrue(inputHeat.getHeatStored() <= inputHeat.getHeatCapacity(),
                            "The input hatch must not exceed its capacity");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // Continuous source -> hatch -> furnace chains (no fixture HU/T anywhere)
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 2500)
    public static void denseCoalRealBurnPreheatsThenSustainsThreeFurnaceCycles(GameTestHelper helper) {
        var sequence = helper.startSequence()
                .thenExecute(() -> {
                    helper.setBlock(HeatTestRig.HEAT_INPUT, Blocks.AIR);
                    var source = HeatSourceTestSupport.placeSource(helper, HeatTestRig.COMBUSTOR,
                            ThermalMachines.DENSE_COAL_COMBUSTOR[0], Direction.NORTH);
                    var coal = (CoalCombustorMachine) source;
                    helper.assertTrue(coal.importItems.insertItem(0, new ItemStack(Items.COAL, 2), false).isEmpty(),
                            "The dense coal source must accept real coal; " + HeatTestRig.describe(source));
                })
                .thenWaitUntil(() -> {
                    var source = sourceAt(helper);
                    helper.assertTrue(source.getHeatContainer().getTemperature() >= 473,
                            "Waiting for the isolated dense coal preheat to reach 473 K; " +
                                    HeatTestRig.describe(source));
                    helper.assertTrue(source.getHeatContainer().getHeatStored() > 0,
                            "The preheat must store real heat; " + HeatTestRig.describe(source));
                    helper.assertFalse(source.getHeatContainer().getTemperature() < 373,
                            "The preheating source must already generate heat; " + HeatTestRig.describe(source));
                })
                .thenExecute(() -> {
                    var source = sourceAt(helper);
                    helper.assertFalse(furnaceFormed(helper),
                            "The furnace must not form without its heat input hatch; " +
                                    HeatTestRig.describe(source));
                    helper.assertTrue(source.isBurning(),
                            "The preheat must come from a real burn; " + HeatTestRig.describe(source));
                    helper.setBlock(HeatTestRig.HEAT_INPUT, HeatSourceTestSupport.facingState(
                            ThermalMachines.LV_HEAT_INPUT_HATCH.getBlock(), Direction.UP));
                });
        var rig = new Rig[1];
        sequence.thenWaitUntil(() -> {
            if (rig[0] == null) rig[0] = resolve(helper);
            helper.assertTrue(rig[0].machine().isFormed(),
                    "Waiting for the furnace to form with the fresh hatch; " + rig[0].describe(helper));
        });
        for (int cycle = 0; cycle < 3; cycle++) {
            thenFurnaceCycle(sequence, helper, rig, cycle);
        }
        sequence.thenExecute(() -> {
            var source = rig[0].source();
            helper.assertTrue(source instanceof CoalCombustorMachine,
                    "The furnace must be fed by the dense coal source; " + rig[0].describe(helper));
            var coal = (CoalCombustorMachine) source;
            helper.assertTrue(coal.isBurning() && coal.getFuelMaxBurnTime() > 0,
                    "The dense coal source must still be burning after three cycles; " +
                            HeatTestRig.describe(source));
            helper.assertTrue(HeatTestRig.count(rig[0].input(), Items.COBBLESTONE) == 0,
                    "All three cobblestone must be consumed; " + rig[0].describe(helper));
            helper.assertTrue(HeatTestRig.count(rig[0].output(), Items.STONE) == 3,
                    "Exactly three stone must be produced; " + rig[0].describe(helper));
        }).thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE, timeoutTicks = 2500)
    public static void denseLavaRealBurnPreheatsRefillsAndSustainsThreeFurnaceCycles(GameTestHelper helper) {
        var sequence = helper.startSequence()
                .thenExecute(() -> {
                    helper.setBlock(HeatTestRig.HEAT_INPUT, Blocks.AIR);
                    var source = HeatSourceTestSupport.placeSource(helper, HeatTestRig.COMBUSTOR,
                            ThermalMachines.DENSE_LAVA_COMBUSTOR[0], Direction.NORTH);
                    var lava = (LavaCombustorMachine) source;
                    int accepted = lava.fuelTank.fillInternal(
                            new FluidStack(GTMaterials.Lava.getFluid(), 3000), FluidAction.EXECUTE);
                    helper.assertTrue(accepted == 3000,
                            "The real dense lava tank must accept 3000 mB of lava, accepted " + accepted);
                })
                .thenWaitUntil(() -> {
                    var source = sourceAt(helper);
                    helper.assertTrue(source.getHeatContainer().getTemperature() >= 473,
                            "Waiting for the isolated dense lava preheat to reach 473 K; " +
                                    HeatTestRig.describe(source));
                    helper.assertTrue(source.getHeatContainer().getHeatStored() > 0,
                            "The lava preheat must store real heat; " + HeatTestRig.describe(source));
                })
                .thenExecute(() -> {
                    helper.assertFalse(furnaceFormed(helper),
                            "The furnace must stay unformed during the isolated lava preheat");
                    helper.setBlock(HeatTestRig.HEAT_INPUT, HeatSourceTestSupport.facingState(
                            ThermalMachines.LV_HEAT_INPUT_HATCH.getBlock(), Direction.UP));
                });
        var rig = new Rig[1];
        sequence.thenWaitUntil(() -> {
            if (rig[0] == null) rig[0] = resolve(helper);
            helper.assertTrue(rig[0].machine().isFormed(),
                    "Waiting for the furnace to form with the fresh hatch; " + rig[0].describe(helper));
        });
        for (int cycle = 0; cycle < 3; cycle++) {
            thenFurnaceCycle(sequence, helper, rig, cycle);
            if (cycle == 0) {
                // Refuel the burning source while the chain works; the tank must never lose HU/heat.
                sequence.thenExecute(() -> {
                    var lava = (LavaCombustorMachine) rig[0].source();
                    int amount = lava.fuelTank.getFluidInTank(0).getAmount();
                    lava.fuelTank.drainInternal(Math.max(0, amount - 50), FluidAction.EXECUTE);
                    int refilled = lava.fuelTank.fillInternal(
                            new FluidStack(GTMaterials.Lava.getFluid(), 500), FluidAction.EXECUTE);
                    helper.assertTrue(refilled == 500,
                            "The burning source must accept a real mid-process refill, accepted " + refilled);
                });
                sequence.thenIdle(5).thenExecute(() -> {
                    var lava = (LavaCombustorMachine) rig[0].source();
                    helper.assertTrue(lava.isBurning(),
                            "The refilled lava source must still be burning; " + HeatTestRig.describe(lava));
                    helper.assertTrue(lava.fuelTank.getFluidInTank(0).getAmount() > 0,
                            "The refilled lava tank must still hold fuel; " + HeatTestRig.describe(lava));
                });
            }
        }
        sequence.thenExecute(() -> {
            helper.assertTrue(rig[0].source() instanceof LavaCombustorMachine,
                    "The furnace must be fed by the dense lava source; " + rig[0].describe(helper));
            helper.assertTrue(HeatTestRig.count(rig[0].input(), Items.COBBLESTONE) == 0,
                    "All three cobblestone must be consumed; " + rig[0].describe(helper));
            helper.assertTrue(HeatTestRig.count(rig[0].output(), Items.STONE) == 3,
                    "Exactly three stone must be produced; " + rig[0].describe(helper));
        }).thenSucceed();
    }

    /**
     * Solar source outside the casing with its rear face pointing at a fresh side heat hatch; clear
     * day sky. Global weather/time are saved and restored in the dedicated weather batch.
     */
    @GameTest(template = HeatTestRig.TEMPLATE, batch = "thermal_solar_continuous", timeoutTicks = 2500)
    public static void denseSolarRearRearFeedsTheFurnaceContinuously(GameTestHelper helper) {
        var level = helper.getLevel();
        long oldDayTime = level.getDayTime();
        boolean oldRaining = level.isRaining();
        boolean oldThundering = level.isThundering();
        boolean oldDaylight = level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
        boolean oldWeather = level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE);
        var rig = new Rig[1];
        var sequence = helper.startSequence()
                .thenExecute(() -> {
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                    level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
                    level.setDayTime(6000L);
                    level.setWeatherParameters(240_000, 0, false, false);
                    // Replace the bottom heat hatch with a casing and clear the old source below.
                    helper.setBlock(HeatTestRig.HEAT_INPUT,
                            com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STEEL_SOLID.get());
                    helper.setBlock(HeatTestRig.COMBUSTOR, Blocks.AIR);
                    // The solar source sits outside the back casing, its rear (north) points at the
                    // casing position where the fresh hatch will be installed after the preheat.
                    HeatSourceTestSupport.placeSource(helper, SOLAR_POS,
                            ThermalMachines.DENSE_SOLAR_COMBUSTOR[0], Direction.SOUTH);
                })
                .thenWaitUntil(() -> {
                    var source = sourceAt(helper, SOLAR_POS);
                    helper.assertTrue(source.getHeatContainer().getTemperature() >= 473,
                            "Waiting for the isolated rear-facing dense solar preheat; " +
                                    HeatTestRig.describe(source));
                    helper.assertTrue(source.isBurning(),
                            "The clear-day solar source must burn; " + HeatTestRig.describe(source));
                })
                .thenExecute(() -> {
                    var source = sourceAt(helper, SOLAR_POS);
                    helper.assertTrue(source instanceof SolarCombustorMachine,
                            "The furnace must be fed by the dense solar source; " +
                                    HeatTestRig.describe(source));
                    var solar = (SolarCombustorMachine) source;
                    helper.assertTrue(solar.canSeeSun(), "Clear day sky must be visible to the solar source");
                    helper.assertTrue(solar.canOutputHeat(Direction.NORTH),
                            "The solar rear must be the export face (front SOUTH), front is " +
                                    solar.getFrontFacing());
                    helper.assertFalse(furnaceFormed(helper),
                            "The furnace must not form while only the bottom casing is installed");
                    helper.setBlock(SOLAR_HATCH, HeatSourceTestSupport.facingState(
                            ThermalMachines.LV_HEAT_INPUT_HATCH.getBlock(), Direction.UP));
                });
        sequence.thenWaitUntil(() -> {
            if (rig[0] == null) rig[0] = resolve(helper, SOLAR_POS, SOLAR_HATCH);
            helper.assertTrue(rig[0].machine().isFormed(),
                    "Waiting for the rear-fed solar furnace to form; " + rig[0].describe(helper));
        });
        for (int cycle = 0; cycle < 3; cycle++) {
            thenFurnaceCycle(sequence, helper, rig, cycle);
        }
        sequence.thenExecute(() -> {
            helper.assertTrue(HeatTestRig.count(rig[0].output(), Items.STONE) == 3,
                    "The rear-fed solar chain must produce three stone; " + rig[0].describe(helper));
            helper.assertTrue(HeatTestRig.count(rig[0].input(), Items.COBBLESTONE) == 0,
                    "The rear-fed solar chain must consume all three cobblestone; " +
                            rig[0].describe(helper));
            restoreWeather(level, oldDayTime, oldRaining, oldThundering, oldDaylight, oldWeather);
        }).thenSucceed();
    }

    /** Day / rain / roof / night re-arm and residual-burn mapping of the solar source. */
    @GameTest(template = HeatTestRig.TEMPLATE, batch = "thermal_solar_weather", timeoutTicks = 1200)
    public static void solarSkyMappingRearmsAndResidualBurnSurvivesTheDark(GameTestHelper helper) {
        var level = helper.getLevel();
        long oldDayTime = level.getDayTime();
        boolean oldRaining = level.isRaining();
        boolean oldThundering = level.isThundering();
        boolean oldDaylight = level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
        boolean oldWeather = level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE);
        BlockPos pos = HeatTestRig.STANDALONE_C;
        helper.startSequence()
                .thenExecute(() -> {
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                    level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
                    level.setDayTime(6000L);
                    level.setWeatherParameters(240_000, 0, false, false);
                    HeatSourceTestSupport.placeSource(helper, pos,
                            ThermalMachines.DENSE_SOLAR_COMBUSTOR[0], Direction.SOUTH);
                })
                .thenWaitUntil(() -> helper.assertTrue(solarAt(helper, pos).isBurning() &&
                                solarAt(helper, pos).canSeeSun(),
                        "Waiting for clear-day solar ignition; " + HeatTestRig.describe(solarAt(helper, pos))))
                // Night: residual burn continues until it is consumed, then no re-arm.
                .thenWaitUntil(() -> helper.assertTrue(solarAt(helper, pos).getFuelBurnTimeLeft() >= 10,
                        "Waiting for a full solar residual burn before night; " +
                                HeatTestRig.describe(solarAt(helper, pos))))
                .thenExecute(() -> level.setDayTime(18000L))
                .thenWaitUntil(() -> helper.assertFalse(solarAt(helper, pos).canSeeSun(),
                        "Night must hide the sun; " + HeatTestRig.describe(solarAt(helper, pos))))
                .thenExecute(() -> helper.assertTrue(solarAt(helper, pos).isBurning() ||
                                solarAt(helper, pos).getFuelMaxBurnTime() > 0,
                        "Night must not erase the residual burn time"))
                .thenWaitUntil(() -> helper.assertFalse(solarAt(helper, pos).isBurning(),
                        "The residual night burn must exhaust; " + HeatTestRig.describe(solarAt(helper, pos))))
                .thenIdle(40)
                .thenExecute(() -> helper.assertFalse(solarAt(helper, pos).isBurning(),
                        "Night must not re-arm the solar source; " + HeatTestRig.describe(solarAt(helper, pos))))
                // Day again: re-arm.
                .thenExecute(() -> level.setDayTime(6000L))
                .thenWaitUntil(() -> helper.assertTrue(solarAt(helper, pos).isBurning() &&
                                solarAt(helper, pos).canSeeSun(),
                        "Day must re-arm the solar source; " + HeatTestRig.describe(solarAt(helper, pos))))
                // Roof blocks the sky.
                .thenWaitUntil(() -> helper.assertTrue(solarAt(helper, pos).getFuelBurnTimeLeft() >= 10,
                        "Waiting for residual burn before roof test; " +
                                HeatTestRig.describe(solarAt(helper, pos))))
                .thenExecute(() -> helper.setBlock(pos.above(),
                        com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STEEL_SOLID.get()))
                .thenWaitUntil(() -> helper.assertFalse(solarAt(helper, pos).canSeeSun(),
                        "A roof must block the sun; " + HeatTestRig.describe(solarAt(helper, pos))))
                .thenWaitUntil(() -> helper.assertFalse(solarAt(helper, pos).isBurning(),
                        "The roofed source must exhaust its residual burn; " +
                                HeatTestRig.describe(solarAt(helper, pos))))
                // Remove roof: re-arm.
                .thenExecute(() -> helper.setBlock(pos.above(), Blocks.AIR))
                .thenWaitUntil(() -> helper.assertTrue(solarAt(helper, pos).isBurning(),
                        "Removing the roof must re-arm the solar source; " +
                                HeatTestRig.describe(solarAt(helper, pos))))
                // Rain in the default (precipitating) test biome blocks the sun.
                .thenWaitUntil(() -> helper.assertTrue(solarAt(helper, pos).getFuelBurnTimeLeft() >= 10,
                        "Waiting for residual burn before rain test; " +
                                HeatTestRig.describe(solarAt(helper, pos))))
                .thenExecute(() -> level.setWeatherParameters(0, 6000, true, false))
                .thenWaitUntil(() -> helper.assertFalse(solarAt(helper, pos).canSeeSun(),
                        "Rain must block the sun in a precipitating biome; " +
                                HeatTestRig.describe(solarAt(helper, pos))))
                .thenWaitUntil(() -> helper.assertFalse(solarAt(helper, pos).isBurning(),
                        "The rain-blocked source must exhaust its residual burn; " +
                                HeatTestRig.describe(solarAt(helper, pos))))
                // Clear again: re-arm.
                .thenExecute(() -> level.setWeatherParameters(24_000, 0, false, false))
                .thenWaitUntil(() -> helper.assertTrue(solarAt(helper, pos).isBurning(),
                        "Clear weather must re-arm the solar source; " +
                                HeatTestRig.describe(solarAt(helper, pos))))
                .thenExecute(() -> restoreWeather(level, oldDayTime, oldRaining, oldThundering,
                        oldDaylight, oldWeather))
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // Continuous-chain helpers
    // ---------------------------------------------------------------------------------------------

    private static final BlockPos SOLAR_POS = new BlockPos(2, 3, 5);
    private static final BlockPos SOLAR_HATCH = new BlockPos(2, 3, 4);

    private record Rig(HeatFurnaceMachine machine, HeatHatchMachine hatch, ItemBusPartMachine inputBus,
            ItemBusPartMachine outputBus, HeatSourceMachine source) {

        HeatBank bank() {
            return machine.getHeatBank();
        }

        IItemHandlerModifiable input() {
            return inputBus.getInventory();
        }

        IItemHandlerModifiable output() {
            return outputBus.getInventory();
        }

        RecipeLogic logic() {
            return machine.getRecipeLogic();
        }

        String describe(GameTestHelper helper) {
            var last = logic().getLastRecipe();
            var origin = logic().getLastOriginRecipe();
            return "formed=" + machine.isFormed() + " bankHU=" + bank().getHeatStored() + "/" +
                    bank().getHeatCapacity() + " bankT=" + bank().getTemperature() + "K" +
                    " hatchHU=" + hatch.getHeatContainer().getHeatStored() +
                    " hatchT=" + hatch.getHeatContainer().getTemperature() + "K" +
                    " logic=" + logic().getStatus() + " progress=" + logic().getProgress() + "/" +
                    logic().getDuration() + " recipe=" + (last == null ? "none" : last.id) +
                    " origin=" + (origin == null ? "none" : origin.id) +
                    " input=" + HeatTestRig.summary(input()) + " output=" + HeatTestRig.summary(output()) +
                    " " + HeatTestRig.describe(source) + " gameTime=" + helper.getLevel().getGameTime();
        }
    }

    private static Rig resolve(GameTestHelper helper) {
        return resolve(helper, HeatTestRig.COMBUSTOR, HeatTestRig.HEAT_INPUT);
    }

    private static Rig resolve(GameTestHelper helper, BlockPos sourcePos) {
        return resolve(helper, sourcePos, HeatTestRig.HEAT_INPUT);
    }

    private static Rig resolve(GameTestHelper helper, BlockPos sourcePos, BlockPos hatchPos) {
        var controller = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(HeatTestRig.CONTROLLER));
        helper.assertTrue(controller instanceof HeatFurnaceMachine,
                "Expected the heat furnace controller at " + HeatTestRig.CONTROLLER + " but found " + controller);
        var hatch = (HeatHatchMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(hatchPos));
        helper.assertTrue(hatch != null && !hatch.isExport,
                "Expected the fresh input heat hatch at " + hatchPos);
        var input = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(HeatTestRig.ITEM_INPUT));
        var output = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(HeatTestRig.ITEM_OUTPUT));
        helper.assertTrue(input instanceof ItemBusPartMachine,
                "Expected the item input bus at " + HeatTestRig.ITEM_INPUT + " but found " + input);
        helper.assertTrue(output instanceof ItemBusPartMachine,
                "Expected the item output bus at " + HeatTestRig.ITEM_OUTPUT + " but found " + output);
        HeatSourceMachine source = sourceAt(helper, sourcePos);
        return new Rig((HeatFurnaceMachine) controller, hatch, (ItemBusPartMachine) input,
                (ItemBusPartMachine) output, source);
    }

    private static HeatSourceMachine sourceAt(GameTestHelper helper) {
        return sourceAt(helper, HeatTestRig.COMBUSTOR);
    }

    private static HeatSourceMachine sourceAt(GameTestHelper helper, BlockPos pos) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof HeatSourceMachine,
                "Expected a heat source at " + pos + " but found " + machine);
        return (HeatSourceMachine) machine;
    }

    private static boolean furnaceFormed(GameTestHelper helper) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(HeatTestRig.CONTROLLER));
        return machine instanceof HeatFurnaceMachine furnace && furnace.isFormed();
    }

    private static HeatHatchMachine placeHatch(GameTestHelper helper, BlockPos pos, int tier, boolean export) {
        var definition = export ? ThermalMachines.HEAT_OUTPUT_HATCH[tier]
                : ThermalMachines.HEAT_INPUT_HATCH[tier];
        helper.setBlock(pos, HeatSourceTestSupport.facingState(definition.getBlock(), Direction.UP));
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof HeatHatchMachine,
                "Expected a heat hatch at " + pos + " but found " + machine);
        var hatch = (HeatHatchMachine) machine;
        helper.assertTrue(hatch.isExport == export,
                "Heat hatch at " + pos + " export flag must be " + export);
        return hatch;
    }

    private static void thenFurnaceCycle(GameTestSequence sequence, GameTestHelper helper, Rig[] rig, int done) {
        int[] appliedDuration = { -1 };
        long[] startEpoch = { -1L };
        sequence
                .thenExecute(() -> {
                    var remainder = rig[0].input().insertItem(0, new ItemStack(Items.COBBLESTONE), false);
                    helper.assertTrue(remainder.isEmpty(),
                            "The furnace input bus must accept one cobblestone; " + rig[0].describe(helper));
                })
                .thenWaitUntil(() -> helper.assertTrue(rig[0].logic().isWorking(),
                        "Waiting for continuous cycle " + (done + 1) + "; " + rig[0].describe(helper)))
                .thenExecute(() -> {
                    var recipe = rig[0].logic().getLastRecipe();
                    var origin = rig[0].logic().getLastOriginRecipe();
                    helper.assertTrue(recipe != null, "Cycle " + (done + 1) + " must expose an applied recipe");
                    helper.assertTrue(origin != null, "Cycle " + (done + 1) + " must expose the native origin");
                    helper.assertTrue(origin.duration == 200,
                            "The native furnace recipe must stay 200 ticks, got " + origin.duration);
                    helper.assertTrue(origin.getInputEUt().getTotalEU() == 4L,
                            "The native furnace recipe must stay 4 EU/t, got " +
                                    origin.getInputEUt().getTotalEU());
                    helper.assertTrue(recipe.parallels == 1,
                            "One fed cobblestone must run one parallel, got " + recipe.parallels);
                    long heat = heatInput(recipe);
                    helper.assertTrue(heat == 7L,
                            "One furnace parallel must cost the literal 7 HU/t floor, got " + heat);
                    var condition = temperatureCondition(recipe);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 473,
                            "One furnace parallel must require the literal 473 K, condition " + condition);
                    appliedDuration[0] = rig[0].logic().getDuration();
                    helper.assertTrue(recipe.duration == appliedDuration[0],
                            "Cycle " + (done + 1) + " applied recipe duration must match the logic");
                    helper.assertTrue(HeatTestRig.count(rig[0].output(), Items.STONE) == done,
                            "Cycle " + (done + 1) + " must not produce before it ends; " +
                                    rig[0].describe(helper));
                    startEpoch[0] = helper.getLevel().getGameTime() - rig[0].logic().getProgress();
                })
                .thenWaitUntil(() -> helper.assertTrue(HeatTestRig.count(rig[0].output(), Items.STONE) == done + 1,
                        "Waiting for stone " + (done + 1) + "; " + rig[0].describe(helper)))
                .thenExecute(() -> {
                    long elapsed = helper.getLevel().getGameTime() - startEpoch[0];
                    helper.assertTrue(elapsed == appliedDuration[0],
                            "Cycle " + (done + 1) + " must finish in its applied " + appliedDuration[0] +
                                    " ticks, took " + elapsed + "; " + rig[0].describe(helper));
                    helper.assertTrue(HeatTestRig.count(rig[0].input(), Items.COBBLESTONE) == 0,
                            "Cycle " + (done + 1) + " must consume its cobblestone; " + rig[0].describe(helper));
                    helper.assertTrue(rig[0].source().isBurning(),
                            "The real source must keep burning during continuous processing; " +
                                    rig[0].describe(helper));
                    helper.assertTrue(rig[0].bank().getHeatStored() > 0,
                            "The bank must never be emptied by a continuous cycle; " +
                                    rig[0].describe(helper));
                });
    }

    private static long heatInput(GTRecipe recipe) {
        long total = 0L;
        for (Content content : recipe.getTickInputContents(
                dev.stellarquantum.steam.heat.HeatRecipeCapability.CAP)) {
            total += dev.stellarquantum.steam.heat.HeatRecipeCapability.CAP.of(content.content);
        }
        return total;
    }

    private static TemperatureCondition temperatureCondition(GTRecipe recipe) {
        for (var condition : recipe.conditions) {
            if (condition instanceof TemperatureCondition heat) return heat;
        }
        return null;
    }

    private static SolarCombustorMachine solarAt(GameTestHelper helper, BlockPos pos) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof SolarCombustorMachine,
                "Expected a solar source at " + pos + " but found " + machine);
        return (SolarCombustorMachine) machine;
    }

    private static void restoreWeather(ServerLevel level, long dayTime, boolean raining, boolean thundering,
            boolean daylightCycle, boolean weatherCycle) {
        level.setDayTime(dayTime);
        if (raining) {
            level.setWeatherParameters(0, 24_000, true, thundering);
        } else {
            level.setWeatherParameters(24_000, 0, false, false);
        }
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(daylightCycle, level.getServer());
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(weatherCycle, level.getServer());
    }

    // Unused imports guard: PartAbility / EURecipeCapability keep the thermal assertion helpers close
    // to the furnace test conventions even when the local class needs no direct constant.
    static {
        assert PartAbility.IMPORT_ITEMS != null && EURecipeCapability.CAP != null;
    }
}
