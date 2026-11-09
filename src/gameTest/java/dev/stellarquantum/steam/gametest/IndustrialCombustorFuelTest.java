package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import dev.stellarquantum.steam.IndustrialCombustorProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Fuel-side acceptance of the six industrial combustors, driven by the real loaded fuel maps.
 *
 * <p>No test writes HU or temperature. Expected burn durations are computed from the live fuel
 * source: the vanilla furnace burn time for solids, and the real generator recipe's
 * {@code EU * duration} for fluids, then the profile's source {@code runtimeBoost}. The expected
 * HU/t is the source {@code max(25, nominal * throttle / 100)} law. Empty and non-fuel tanks are
 * exercised as real hatch contents, and lubricant/oxygen are treated as auxiliary upstream
 * fluids that must never become the paid fuel.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IndustrialCombustorFuelTest {

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 400)
    public static void solidCoalLedgerUsesTheRealBurnTimeAndRuntimeBoost(GameTestHelper helper) {
        BlockPos controller = new BlockPos(4, 3, 4);
        var rig = IndustrialCombustorTestRig.buildLarge(helper, IndustrialCombustorProfile.BRONZE,
                controller, List.of(IndustrialCombustorTestRig.LARGE_HEAT),
                List.of(IndustrialCombustorTestRig.LARGE_FLUID_A),
                List.of(IndustrialCombustorTestRig.LARGE_ITEM_A, IndustrialCombustorTestRig.LARGE_ITEM_B));
        int expectedDuration = IndustrialCombustorTestRig.expectedSolidDuration(
                IndustrialCombustorProfile.BRONZE, new ItemStack(Items.COAL));
        int expectedHeat = IndustrialCombustorTestRig.expectedHeatPerTick(
                IndustrialCombustorProfile.BRONZE, 100);
        helper.assertTrue(expectedDuration > 0, "Coal must have a real positive source burn duration");
        int[] remaining = { -1 };
        int[] temperature = { -1 };
        long[] stored = { -1L };

        var sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the real bronze large combustor; " + rig.describe()))
                .thenExecute(() -> {
                    rig.loadItem(1, new ItemStack(Items.DIRT));
                    rig.loadItem(0, new ItemStack(Items.COAL));
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().remainingFuelTicks() > 0,
                        "Waiting for the real coal ignition; " + rig.describe()))
                .thenExecute(() -> {
                    var machine = rig.machine();
                    remaining[0] = machine.remainingFuelTicks();
                    temperature[0] = machine.currentTemperature();
                    stored[0] = rig.totalHeatStored();
                    helper.assertTrue(remaining[0] == expectedDuration ||
                                    remaining[0] == expectedDuration - 1,
                            "Coal is 1600 furnace ticks / 8 = 200 raw, BRONZE x2 = " + expectedDuration +
                                    "; the real ignition must expose that duration, found " + remaining[0] +
                                    "; " + rig.describe());
                });
        for (int tick = 0; tick < 10; tick++) {
            sequence.thenIdle(1).thenExecute(() -> {
                var machine = rig.machine();
                helper.assertTrue(machine.remainingFuelTicks() == remaining[0] - 1,
                        "Every working tick must consume exactly one remaining fuel tick, expected " +
                                (remaining[0] - 1) + " found " + machine.remainingFuelTicks() + "; " +
                                rig.describe());
                helper.assertTrue(machine.lastTickHeat() == expectedHeat,
                        "The real coal burn must report " + expectedHeat + " HU/t, found " +
                                machine.lastTickHeat() + "; " + rig.describe());
                long now = rig.totalHeatStored();
                helper.assertTrue(now - stored[0] == expectedHeat,
                        "Every working tick must add exactly " + expectedHeat + " HU, found " +
                                (now - stored[0]) + "; " + rig.describe());
                helper.assertTrue(machine.currentTemperature() - temperature[0] == 4,
                        "A large combustor must warm exactly 4 K per working tick, found " +
                                (machine.currentTemperature() - temperature[0]) + "; " + rig.describe());
                remaining[0] = machine.remainingFuelTicks();
                stored[0] = now;
                temperature[0] = machine.currentTemperature();
            });
        }
        sequence.thenExecute(() -> {
            helper.assertTrue(rig.itemCount(Items.COAL) == 0,
                    "Only the real coal may be consumed; " + rig.describe());
            helper.assertTrue(rig.itemCount(Items.DIRT) == 1,
                    "A non-fuel item must be skipped and left untouched; " + rig.describe());
            helper.assertTrue(rig.machine().remainingFuelTicks() > 0,
                    "The 400-tick coal must still be burning after ten working ticks; " + rig.describe());
            helper.assertTrue(rig.machine().lastTickHeat() > 0,
                    "A burning combustor must keep producing heat; " + rig.describe());
        }).thenSucceed();
    }

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 400)
    public static void largeProfilesUseNominalHeatFourKelvinWarmingAndTheirOwnCeiling(GameTestHelper helper) {
        IndustrialCombustorProfile[] profiles = {
                IndustrialCombustorProfile.BRONZE, IndustrialCombustorProfile.STEEL,
                IndustrialCombustorProfile.TITANIUM, IndustrialCombustorProfile.TUNGSTENSTEEL
        };
        BlockPos[] controllers = {
                new BlockPos(4, 3, 4), new BlockPos(12, 3, 4),
                new BlockPos(20, 3, 4), new BlockPos(28, 3, 4)
        };
        var rigs = new IndustrialCombustorTestRig.Rig[profiles.length];
        for (int index = 0; index < profiles.length; index++) {
            rigs[index] = IndustrialCombustorTestRig.buildLarge(helper, profiles[index],
                    controllers[index], List.of(IndustrialCombustorTestRig.LARGE_HEAT),
                    List.of(IndustrialCombustorTestRig.LARGE_FLUID_A),
                    List.of(IndustrialCombustorTestRig.LARGE_ITEM_A));
        }
        int[] baseline = new int[profiles.length];
        helper.startSequence()
                .thenWaitUntil(() -> {
                    for (int index = 0; index < profiles.length; index++) {
                        helper.assertTrue(rigs[index].machine().isFormed(),
                                "Waiting for the " + profiles[index] + " shell; " +
                                        rigs[index].describe());
                    }
                })
                .thenExecute(() -> {
                    for (int index = 0; index < profiles.length; index++) {
                        // Explicit, labelled fixture: a warm-but-not-ceiling start lets the test
                        // measure the exact source warming step without waiting hundreds of ticks.
                        rigs[index].fixtureTemperature(400);
                        rigs[index].loadItem(0, new ItemStack(Items.COAL, 2));
                    }
                })
                .thenWaitUntil(() -> {
                    for (int index = 0; index < profiles.length; index++) {
                        helper.assertTrue(rigs[index].machine().remainingFuelTicks() > 0,
                                "Waiting for the " + profiles[index] + " coal ignition; " +
                                        rigs[index].describe());
                    }
                })
                .thenExecute(() -> {
                    for (int index = 0; index < profiles.length; index++) {
                        baseline[index] = rigs[index].machine().currentTemperature();
                    }
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    for (int index = 0; index < profiles.length; index++) {
                        var machine = rigs[index].machine();
                        helper.assertTrue(machine.currentTemperature() - baseline[index] == 4,
                                profiles[index] + " must warm exactly 4 K per working tick, found " +
                                        (machine.currentTemperature() - baseline[index]) + " K; " +
                                        rigs[index].describe());
                        helper.assertTrue(machine.lastTickHeat() ==
                                        IndustrialCombustorTestRig.expectedHeatPerTick(profiles[index], 100),
                                profiles[index] + " must report its nominal " +
                                        profiles[index].heatPerTick() + " HU/t, found " +
                                        machine.lastTickHeat() + "; " + rigs[index].describe());
                        // Now hold the fixture one kelvin below the pinned material ceiling.
                        rigs[index].fixtureTemperature(profiles[index].maxTemperature() - 1);
                    }
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    for (int index = 0; index < profiles.length; index++) {
                        var machine = rigs[index].machine();
                        // Source warm-up stops once the pre-tick temperature is at the theoretical
                        // ceiling; the last step is clipped only by the hatch maximum, so the
                        // observed temperature may sit up to one step above the profile ceiling.
                        int target = Math.min(profiles[index].maxTemperature() - 1 +
                                IndustrialCombustorTestRig.warmingStep(profiles[index]), 1673);
                        helper.assertTrue(machine.currentTemperature() == target,
                                profiles[index] + " must stop warming at " + target + " K (profile " +
                                        profiles[index].maxTemperature() + " K clipped by the real hatch), found " +
                                        machine.currentTemperature() + " K; " + rigs[index].describe());
                    }
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    for (int index = 0; index < profiles.length; index++) {
                        int target = Math.min(profiles[index].maxTemperature() - 1 +
                                IndustrialCombustorTestRig.warmingStep(profiles[index]), 1673);
                        helper.assertTrue(rigs[index].machine().currentTemperature() == target,
                                profiles[index] + " must never warm past its real ceiling " + target + " K; " +
                                        rigs[index].describe());
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 400)
    public static void combustionProfilesUseNominalHeatAndFourOrSixKelvinWarming(GameTestHelper helper) {
        IndustrialCombustorProfile[] profiles = {
                IndustrialCombustorProfile.COMBUSTION, IndustrialCombustorProfile.EXTREME_COMBUSTION
        };
        BlockPos[] controllers = { new BlockPos(10, 3, 10), new BlockPos(24, 3, 10) };
        var rigs = new IndustrialCombustorTestRig.Rig[profiles.length];
        for (int index = 0; index < profiles.length; index++) {
            rigs[index] = IndustrialCombustorTestRig.buildCombustion(helper, profiles[index],
                    controllers[index], List.of(IndustrialCombustorTestRig.COMBUSTION_HEAT),
                    List.of(IndustrialCombustorTestRig.COMBUSTION_FLUID_A),
                    IndustrialCombustorTestRig.COMBUSTION_MUFFLERS, null);
        }
        var fuel = IndustrialCombustorTestRig.findFuel(helper, GTRecipeTypes.COMBUSTION_GENERATOR_FUELS);
        helper.assertTrue(fuel != null, "The loaded combustion-generator fuel map must contain a fuel");
        int required = fuel.input().getAmount() * 100;
        int[] baseline = new int[profiles.length];
        helper.startSequence()
                .thenWaitUntil(() -> {
                    for (int index = 0; index < profiles.length; index++) {
                        helper.assertTrue(rigs[index].machine().isFormed(),
                                "Waiting for the " + profiles[index] + " combustion shell; " +
                                        rigs[index].describe());
                    }
                })
                .thenIdle(45)
                .thenExecute(() -> {
                    for (int index = 0; index < profiles.length; index++) {
                        rigs[index].fixtureTemperature(400);
                        // Three source burns of real fuel keep the short fluid burn alive through
                        // the warming and ceiling probes.
                        helper.assertTrue(rigs[index].fillFluid(0, IndustrialCombustorTestRig.withAmount(
                                        fuel.input(), required * 3)) == required * 3,
                                "The " + profiles[index] + " fluid input must take three source burns; " +
                                        rigs[index].describe());
                    }
                })
                .thenWaitUntil(() -> {
                    for (int index = 0; index < profiles.length; index++) {
                        helper.assertTrue(rigs[index].machine().remainingFuelTicks() > 0,
                                "Waiting for the " + profiles[index] + " fluid ignition; " +
                                        rigs[index].describe());
                    }
                })
                .thenExecute(() -> {
                    for (int index = 0; index < profiles.length; index++) {
                        baseline[index] = rigs[index].machine().currentTemperature();
                    }
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    for (int index = 0; index < profiles.length; index++) {
                        var machine = rigs[index].machine();
                        int expectedStep = profiles[index].extreme() ? 6 : 4;
                        helper.assertTrue(machine.currentTemperature() - baseline[index] == expectedStep,
                                profiles[index] + " must warm exactly " + expectedStep +
                                        " K per working tick, found " +
                                        (machine.currentTemperature() - baseline[index]) + " K; " +
                                        rigs[index].describe());
                        helper.assertTrue(machine.lastTickHeat() ==
                                        IndustrialCombustorTestRig.expectedHeatPerTick(profiles[index], 100),
                                profiles[index] + " must report its nominal " +
                                        profiles[index].heatPerTick() + " HU/t, found " +
                                        machine.lastTickHeat() + "; " + rigs[index].describe());
                        rigs[index].fixtureTemperature(profiles[index].maxTemperature() - 1);
                    }
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    for (int index = 0; index < profiles.length; index++) {
                        int target = Math.min(profiles[index].maxTemperature() - 1 +
                                IndustrialCombustorTestRig.warmingStep(profiles[index]), 1673);
                        helper.assertTrue(rigs[index].machine().currentTemperature() == target,
                                profiles[index] + " must stop warming at " + target + " K (profile " +
                                        profiles[index].maxTemperature() + " K clipped by the real hatch), found " +
                                        rigs[index].machine().currentTemperature() + " K; " +
                                        rigs[index].describe());
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 400)
    public static void fluidFuelLedgerUsesTheUpstreamGeneratorRecipe(GameTestHelper helper) {
        BlockPos gasController = new BlockPos(3, 3, 4);
        var gasRig = IndustrialCombustorTestRig.buildLarge(helper, IndustrialCombustorProfile.BRONZE,
                gasController, List.of(IndustrialCombustorTestRig.LARGE_HEAT),
                List.of(IndustrialCombustorTestRig.LARGE_FLUID_A,
                        IndustrialCombustorTestRig.LARGE_FLUID_B),
                List.of(IndustrialCombustorTestRig.LARGE_ITEM_A));
        BlockPos denseController = new BlockPos(15, 3, 4);
        var denseRig = IndustrialCombustorTestRig.buildLarge(helper, IndustrialCombustorProfile.STEEL,
                denseController, List.of(IndustrialCombustorTestRig.LARGE_HEAT),
                List.of(IndustrialCombustorTestRig.LARGE_FLUID_A,
                        IndustrialCombustorTestRig.LARGE_FLUID_B),
                List.of(IndustrialCombustorTestRig.LARGE_ITEM_A));

        var gasFuel = IndustrialCombustorTestRig.findFuel(helper, GTRecipeTypes.GAS_TURBINE_FUELS);
        helper.assertTrue(gasFuel != null, "The loaded gas-turbine fuel map must contain a real fluid fuel");
        var denseFuel = IndustrialCombustorTestRig.findFuel(helper,
                dev.stellarquantum.steam.IndustrialCombustorFuels.SEMI_FLUID_FUELS);
        helper.assertTrue(denseFuel != null,
                "The addon-owned 1.9 semi-fluid map must contain a real large-combustor fuel");
        int gasRequired = gasFuel.input().getAmount() * 100;
        int denseRequired = denseFuel.input().getAmount() * 100;
        int gasDuration = IndustrialCombustorTestRig.expectedGasFuelDuration(
                IndustrialCombustorProfile.BRONZE, gasFuel);
        int denseDuration = IndustrialCombustorTestRig.expectedDenseFuelDuration(
                IndustrialCombustorProfile.STEEL, denseFuel);
        helper.assertTrue(gasDuration > 0 && denseDuration > 0,
                "Both real fluid fuels must derive a positive burn duration");

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(gasRig.machine().isFormed() &&
                                denseRig.machine().isFormed(),
                        "Waiting for both real large combustors; gas=" + gasRig.describe() +
                                " dense=" + denseRig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(gasRig.fillFluid(0, new FluidStack(Fluids.WATER, 1000)) == 1000,
                            "The first gas input hatch must take the water contestant");
                    helper.assertTrue(gasRig.fillFluid(1, IndustrialCombustorTestRig.withAmount(
                                    gasFuel.input(), gasRequired)) == gasRequired,
                            "The second gas input hatch must take exactly amount*100 of the real gas fuel");
                    helper.assertTrue(denseRig.fillFluid(0, new FluidStack(Fluids.WATER, 1000)) == 1000,
                            "The first semi-fluid input hatch must take the water contestant");
                    helper.assertTrue(denseRig.fillFluid(1, IndustrialCombustorTestRig.withAmount(
                                    denseFuel.input(), denseRequired)) == denseRequired,
                            "The second semi-fluid input hatch must take exactly amount*100 of the real fuel");
                })
                .thenWaitUntil(() -> helper.assertTrue(gasRig.machine().remainingFuelTicks() > 0 &&
                                denseRig.machine().remainingFuelTicks() > 0,
                        "Waiting for both real fluid ignitions; gas=" + gasRig.describe() +
                                " dense=" + denseRig.describe()))
                .thenExecute(() -> {
                    assertFluidBurn(helper, gasRig, gasFuel, gasRequired, gasDuration,
                            IndustrialCombustorProfile.BRONZE, "gas-turbine");
                    assertFluidBurn(helper, denseRig, denseFuel, denseRequired, denseDuration,
                            IndustrialCombustorProfile.STEEL, "addon semi-fluid");
                    helper.assertTrue(gasRig.fluidAmount(0, Fluids.WATER) == 1000,
                            "Water must never be burned as gas-turbine fuel; " + gasRig.describe());
                    helper.assertTrue(denseRig.fluidAmount(0, Fluids.WATER) == 1000,
                            "Water must never be burned as addon semi-fluid fuel; " + denseRig.describe());
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    helper.assertTrue(gasRig.machine().lastTickHeat() ==
                                    IndustrialCombustorTestRig.expectedHeatPerTick(
                                            IndustrialCombustorProfile.BRONZE, 100),
                            "The gas burn must keep the real nominal HU/t on its first working tick; " +
                                    gasRig.describe());
                    helper.assertTrue(denseRig.machine().lastTickHeat() ==
                                    IndustrialCombustorTestRig.expectedHeatPerTick(
                                            IndustrialCombustorProfile.STEEL, 100),
                            "The semi-fluid burn must keep the real nominal HU/t on its first working tick; " +
                                    denseRig.describe());
                })
                .thenSucceed();
    }

    /**
     * The 1.9 large-combustor semi-fluid map has no GTM 7.5.3 equivalent, so it is addon-owned.
     * This pins all eight source rows by real loaded recipe values and verifies the source path can
     * find every one; the vanilla-lava row is then burned in a real bronze shell.
     */
    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 400)
    public static void semiFluidMapKeepsTheEightSourceRowsAndTheLavaLedger(GameTestHelper helper) {
        var map = dev.stellarquantum.steam.IndustrialCombustorFuels.SEMI_FLUID_FUELS;
        var recipes = helper.getLevel().getRecipeManager().getAllRecipesFor(map);
        helper.assertTrue(recipes.size() == 8,
                "The addon semi-fluid map must keep exactly the eight 1.9 rows, found " + recipes.size());
        record Row(net.minecraft.world.level.material.Fluid fluid, int amount, int duration) {}
        var rows = List.of(
                new Row(GTMaterials.Creosote.getFluid(1).getFluid(), 16, 1),
                new Row(GTMaterials.Biomass.getFluid(1).getFluid(), 4, 1),
                new Row(GTMaterials.Oil.getFluid(1).getFluid(), 2, 1),
                new Row(GTMaterials.OilHeavy.getFluid(1).getFluid(), 16, 5),
                new Row(GTMaterials.SulfuricHeavyFuel.getFluid(1).getFluid(), 16, 5),
                new Row(GTMaterials.HeavyFuel.getFluid(1).getFluid(), 8, 15),
                new Row(GTMaterials.FishOil.getFluid(1).getFluid(), 16, 1),
                new Row(Fluids.LAVA, 5, 1));
        for (Row row : rows) {
            var fuel = fuelFor(helper, map, row.fluid());
            helper.assertTrue(fuel != null,
                    "The 1.9 semi-fluid map is missing " + row.fluid() + " (" + row.amount() +
                            " mB / " + row.duration() + " ticks)");
            helper.assertTrue(fuel.input().getAmount() == row.amount(),
                    row.fluid() + " must keep the source amount " + row.amount() + " mB, found " +
                            fuel.input().getAmount());
            helper.assertTrue(fuel.recipe().duration == row.duration(),
                    row.fluid() + " must keep the source duration " + row.duration() + " ticks, found " +
                            fuel.recipe().duration);
            helper.assertTrue(Math.abs(fuel.recipe().getOutputEUt().getTotalEU()) == 32,
                    row.fluid() + " must keep the source 32 EU/t, found " +
                            fuel.recipe().getOutputEUt().getTotalEU());
            helper.assertTrue(dev.stellarquantum.steam.IndustrialCombustorMachine.findFuelRecipe(
                            map, IndustrialCombustorTestRig.withAmount(fuel.input(), row.amount())) != null,
                    "The source-path lookup must find the " + row.fluid() + " semi-fluid row");
        }

        BlockPos controller = new BlockPos(4, 3, 4);
        var rig = IndustrialCombustorTestRig.buildLarge(helper, IndustrialCombustorProfile.BRONZE,
                controller, List.of(IndustrialCombustorTestRig.LARGE_HEAT),
                List.of(IndustrialCombustorTestRig.LARGE_FLUID_A),
                List.of(IndustrialCombustorTestRig.LARGE_ITEM_A));
        // Source lava row: 5 mB * 100 paid = 500 mB; raw 32 * 1 / 8 * 2 = 8 ticks, bronze x2 = 16.
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the bronze semi-fluid shell; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.fillFluid(0, new FluidStack(Fluids.LAVA, 500)) == 500,
                            "The lava tank must take the exact 500 mB paid batch");
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().remainingFuelTicks() > 0,
                        "Waiting for the real lava semi-fluid ignition; " + rig.describe()))
                .thenExecute(() -> {
                    var machine = rig.machine();
                    helper.assertTrue(machine.getBurnDuration() == 16,
                            "500 mB vanilla lava is 8 raw ticks x BRONZE x2 = exactly 16 paid ticks, found " +
                                    machine.getBurnDuration() + "; " + rig.describe());
                    helper.assertTrue(machine.remainingFuelTicks() == 15 ||
                                    machine.remainingFuelTicks() == 16,
                            "500 mB vanilla lava is 8 raw ticks x BRONZE x2 = 16 paid ticks, found " +
                                    machine.remainingFuelTicks() + "; " + rig.describe());
                    helper.assertTrue(rig.fluidAmount(0, Fluids.LAVA) == 0,
                            "The 500 mB lava batch must be drained exactly; " + rig.describe());
                })
                .thenIdle(1)
                .thenExecute(() -> helper.assertTrue(rig.machine().lastTickHeat() ==
                                IndustrialCombustorTestRig.expectedHeatPerTick(
                                        IndustrialCombustorProfile.BRONZE, 100),
                        "The lava burn must produce the bronze nominal HU/t; " + rig.describe()))
                .thenSucceed();
    }

    /**
     * Diesel is a genuine native combustion-generator fuel, but the four large 1.9 combustors never
     * read that map (gas turbine + the addon semi-fluid map only). The two real fuel engines do read
     * it and must follow the native {@code /8/2} conversion.
     */
    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 500)
    public static void largeRejectsNativeDieselAndGenuineEnginesUseTheDieselLedger(GameTestHelper helper) {
        var dieselFluid = GTMaterials.Diesel.getFluid(1).getFluid();
        var diesel = fuelFor(helper, GTRecipeTypes.COMBUSTION_GENERATOR_FUELS, dieselFluid);
        helper.assertTrue(diesel != null,
                "The native combustion-generator map must contain the real diesel fuel");
        helper.assertTrue(diesel.input().getAmount() == 1,
                "The pinned native diesel recipe is 1 mB per paid unit, found " +
                        diesel.input().getAmount());
        int required = diesel.input().getAmount() * 100;

        BlockPos largeController = new BlockPos(4, 3, 4);
        var large = IndustrialCombustorTestRig.buildLarge(helper, IndustrialCombustorProfile.BRONZE,
                largeController, List.of(IndustrialCombustorTestRig.LARGE_HEAT),
                List.of(IndustrialCombustorTestRig.LARGE_FLUID_A),
                List.of(IndustrialCombustorTestRig.LARGE_ITEM_A));
        BlockPos combustionController = new BlockPos(10, 3, 10);
        var combustionRig = IndustrialCombustorTestRig.buildCombustion(helper,
                IndustrialCombustorProfile.COMBUSTION, combustionController,
                List.of(IndustrialCombustorTestRig.COMBUSTION_HEAT),
                List.of(IndustrialCombustorTestRig.COMBUSTION_FLUID_A),
                IndustrialCombustorTestRig.COMBUSTION_MUFFLERS, null);
        BlockPos extremeController = new BlockPos(24, 3, 10);
        var extremeRig = IndustrialCombustorTestRig.buildCombustion(helper,
                IndustrialCombustorProfile.EXTREME_COMBUSTION, extremeController,
                List.of(IndustrialCombustorTestRig.COMBUSTION_HEAT),
                List.of(IndustrialCombustorTestRig.COMBUSTION_FLUID_A),
                IndustrialCombustorTestRig.COMBUSTION_MUFFLERS, null);
        int combustionDuration = IndustrialCombustorTestRig.expectedCombustionFuelDuration(
                IndustrialCombustorProfile.COMBUSTION, diesel);
        int extremeDuration = IndustrialCombustorTestRig.expectedCombustionFuelDuration(
                IndustrialCombustorProfile.EXTREME_COMBUSTION, diesel);
        helper.assertTrue(combustionDuration == 36,
                "The pinned 100 mB diesel must be 36 working ticks for the titanium engine, found " +
                        combustionDuration);
        helper.assertTrue(extremeDuration == 30,
                "The pinned 100 mB diesel must be 30 working ticks for the extreme engine, found " +
                        extremeDuration);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(large.machine().isFormed() &&
                                combustionRig.machine().isFormed() && extremeRig.machine().isFormed(),
                        "Waiting for the large and engine shells; large=" + large.describe() +
                                " engine=" + combustionRig.describe() + " extreme=" + extremeRig.describe()))
                // The real muffler front and the controller sample on separate 20-tick clocks:
                // let the initially-empty muffler clock observe the open face before loading diesel.
                .thenIdle(45)
                .thenExecute(() -> {
                    helper.assertTrue(large.fillFluid(0, IndustrialCombustorTestRig.withAmount(
                                    diesel.input(), required)) == required,
                            "The large shell must take the native diesel fixture");
                    helper.assertTrue(combustionRig.fillFluid(0, IndustrialCombustorTestRig.withAmount(
                                    diesel.input(), required)) == required,
                            "The titanium engine must take the native diesel batch");
                    helper.assertTrue(extremeRig.fillFluid(0, IndustrialCombustorTestRig.withAmount(
                                    diesel.input(), required)) == required,
                            "The extreme engine must take the native diesel batch");
                })
                .thenWaitUntil(() -> helper.assertTrue(combustionRig.machine().remainingFuelTicks() > 0 &&
                                extremeRig.machine().remainingFuelTicks() > 0,
                        "Waiting for the genuine diesel engine ignitions; engine=" +
                                combustionRig.describe() + " extreme=" + extremeRig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(combustionRig.machine().remainingFuelTicks() ==
                                    combustionDuration - 1 ||
                                    combustionRig.machine().remainingFuelTicks() == combustionDuration,
                            "The titanium engine must use the 36-tick diesel ledger, found " +
                                    combustionRig.machine().remainingFuelTicks() + "; " +
                                    combustionRig.describe());
                    helper.assertTrue(extremeRig.machine().remainingFuelTicks() ==
                                    extremeDuration - 1 ||
                                    extremeRig.machine().remainingFuelTicks() == extremeDuration,
                            "The extreme engine must use the 30-tick diesel ledger, found " +
                                    extremeRig.machine().remainingFuelTicks() + "; " +
                                    extremeRig.describe());
                    helper.assertTrue(combustionRig.machine().getBurnDuration() == combustionDuration,
                            "The titanium engine must expose the exact 36-tick diesel burn, found " +
                                    combustionRig.machine().getBurnDuration() + "; " +
                                    combustionRig.describe());
                    helper.assertTrue(extremeRig.machine().getBurnDuration() == extremeDuration,
                            "The extreme engine must expose the exact 30-tick diesel burn, found " +
                                    extremeRig.machine().getBurnDuration() + "; " +
                                    extremeRig.describe());
                    helper.assertTrue(combustionRig.fluidAmount(0, dieselFluid) == 0,
                            "The titanium engine must drain exactly amount*100 diesel; " +
                                    combustionRig.describe());
                    helper.assertTrue(extremeRig.fluidAmount(0, dieselFluid) == 0,
                            "The extreme engine must drain exactly amount*100 diesel; " +
                                    extremeRig.describe());
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    helper.assertTrue(combustionRig.machine().lastTickHeat() ==
                                    IndustrialCombustorTestRig.expectedHeatPerTick(
                                            IndustrialCombustorProfile.COMBUSTION, 100),
                            "The titanium engine must produce 3600 HU/t from diesel; " +
                                    combustionRig.describe());
                    helper.assertTrue(extremeRig.machine().lastTickHeat() ==
                                    IndustrialCombustorTestRig.expectedHeatPerTick(
                                            IndustrialCombustorProfile.EXTREME_COMBUSTION, 100),
                            "The extreme engine must produce 7200 HU/t from diesel; " +
                                    extremeRig.describe());
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(large.machine().remainingFuelTicks() == 0 &&
                                    large.machine().lastTickHeat() == 0,
                            "The four large combustors must reject native diesel entirely; " +
                                    large.describe());
                    helper.assertTrue(large.fluidAmount(0, dieselFluid) == required,
                            "Rejected native diesel must stay untouched in the large shell; " +
                                    large.describe());
                })
                .thenSucceed();
    }

    private static IndustrialCombustorTestRig.Fuel fuelFor(GameTestHelper helper,
            com.gregtechceu.gtceu.api.recipe.GTRecipeType type,
            net.minecraft.world.level.material.Fluid fluid) {
        for (GTRecipe recipe : helper.getLevel().getRecipeManager().getAllRecipesFor(type)) {
            if (recipe.getOutputEUt().getTotalEU() <= 0L) continue;
            for (FluidIngredient ingredient : RecipeHelper.getInputContents(recipe,
                    FluidRecipeCapability.CAP)) {
                for (FluidStack stack : ingredient.getStacks()) {
                    if (!stack.isEmpty() && stack.getFluid() == fluid) {
                        return new IndustrialCombustorTestRig.Fuel(recipe, stack.copy());
                    }
                }
            }
        }
        return null;
    }

    private static void assertFluidBurn(GameTestHelper helper, IndustrialCombustorTestRig.Rig rig,
                                        IndustrialCombustorTestRig.Fuel fuel, int required,
                                        int expectedDuration, IndustrialCombustorProfile profile,
                                        String kind) {
        var machine = rig.machine();
        int observed = machine.remainingFuelTicks();
        helper.assertTrue(observed == expectedDuration || observed == expectedDuration - 1,
                "The " + kind + " burn duration must come from the real recipe EU*duration and the " +
                        profile + " runtimeBoost; expected " + expectedDuration + ", found " + observed +
                        "; " + rig.describe());
        helper.assertTrue(rig.fluidAmount(1, fuel.input().getFluid()) == 0,
                "The real " + kind + " fuel must be drained exactly amount*100 = " + required +
                        " mB, found " + rig.fluidAmount(1, fuel.input().getFluid()) + " left; " +
                        rig.describe());
        helper.assertTrue(required > 0, "The real " + kind + " fuel requirement must be positive");
    }

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 300)
    public static void emptyAndNonFuelTanksNeverIgniteAndTheRealTankWins(GameTestHelper helper) {
        BlockPos controller = new BlockPos(4, 3, 4);
        var rig = IndustrialCombustorTestRig.buildLarge(helper, IndustrialCombustorProfile.BRONZE,
                controller, List.of(IndustrialCombustorTestRig.LARGE_HEAT),
                List.of(IndustrialCombustorTestRig.LARGE_FLUID_A,
                        IndustrialCombustorTestRig.LARGE_FLUID_B),
                List.of(IndustrialCombustorTestRig.LARGE_ITEM_A, IndustrialCombustorTestRig.LARGE_ITEM_B));
        var fuel = IndustrialCombustorTestRig.findFuel(helper, GTRecipeTypes.GAS_TURBINE_FUELS);
        helper.assertTrue(fuel != null, "The loaded gas-turbine fuel map must contain a real fluid fuel");
        int required = fuel.input().getAmount() * 100;

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the bronze combustor; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.fillFluid(0, new FluidStack(Fluids.WATER, 1000)) == 1000,
                            "The water tank must take its contestant");
                    rig.loadItem(0, new ItemStack(Items.DIRT));
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    var machine = rig.machine();
                    helper.assertTrue(machine.remainingFuelTicks() == 0 && machine.lastTickHeat() == 0,
                            "Water, an empty tank and dirt must never ignite the combustor; " +
                                    rig.describe());
                    helper.assertTrue(rig.fluidAmount(0, Fluids.WATER) == 1000,
                            "Water must stay untouched without a real fuel; " + rig.describe());
                    helper.assertTrue(rig.totalHeatStored() == 0 &&
                                    machine.currentTemperature() == IndustrialCombustorTestRig.ROOM_TEMPERATURE,
                            "No fuel must create no HU and keep room temperature; " + rig.describe());
                    helper.assertTrue(rig.itemCount(Items.DIRT) == 1,
                            "Dirt must stay untouched without a real fuel; " + rig.describe());
                    helper.assertTrue(rig.fillFluid(1, IndustrialCombustorTestRig.withAmount(
                                    fuel.input(), required)) == required,
                            "The second real tank must take the real fuel");
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().remainingFuelTicks() > 0,
                        "Waiting for the real fuel in the second tank; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.fluidAmount(1, fuel.input().getFluid()) == 0,
                            "The real fuel tank must drain exactly " + required + " mB; " + rig.describe());
                    helper.assertTrue(rig.fluidAmount(0, Fluids.WATER) == 1000,
                            "The contested water tank must stay untouched after the real ignition; " +
                                    rig.describe());
                    helper.assertTrue(rig.itemCount(Items.DIRT) == 1,
                            "The contested dirt item must stay untouched after the real ignition; " +
                                    rig.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 400)
    public static void auxiliaryUpstreamLubricantAndOxygenAreNeverThePaidFuel(GameTestHelper helper) {
        BlockPos lubricantController = new BlockPos(3, 3, 4);
        var lubricantRig = IndustrialCombustorTestRig.buildLarge(helper,
                IndustrialCombustorProfile.BRONZE, lubricantController,
                List.of(IndustrialCombustorTestRig.LARGE_HEAT),
                List.of(IndustrialCombustorTestRig.LARGE_FLUID_A,
                        IndustrialCombustorTestRig.LARGE_FLUID_B),
                List.of(IndustrialCombustorTestRig.LARGE_ITEM_A));
        BlockPos oxygenController = new BlockPos(15, 3, 4);
        var oxygenRig = IndustrialCombustorTestRig.buildLarge(helper,
                IndustrialCombustorProfile.STEEL, oxygenController,
                List.of(IndustrialCombustorTestRig.LARGE_HEAT),
                List.of(IndustrialCombustorTestRig.LARGE_FLUID_A,
                        IndustrialCombustorTestRig.LARGE_FLUID_B),
                List.of(IndustrialCombustorTestRig.LARGE_ITEM_A));

        var fuel = IndustrialCombustorTestRig.findFuel(helper, GTRecipeTypes.GAS_TURBINE_FUELS);
        helper.assertTrue(fuel != null, "The loaded gas-turbine fuel map must contain a real fluid fuel");
        int required = fuel.input().getAmount() * 100;
        int bronzeDuration = IndustrialCombustorTestRig.expectedGasFuelDuration(
                IndustrialCombustorProfile.BRONZE, fuel);
        int steelDuration = IndustrialCombustorTestRig.expectedGasFuelDuration(
                IndustrialCombustorProfile.STEEL, fuel);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(lubricantRig.machine().isFormed() &&
                                oxygenRig.machine().isFormed(),
                        "Waiting for both auxiliary-fluid combustors; lubricant=" +
                                lubricantRig.describe() + " oxygen=" + oxygenRig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(lubricantRig.fillFluid(0,
                            GTMaterials.Lubricant.getFluid(1000)) == 1000,
                            "The lubricant upstream tank must take 1000 mB");
                    helper.assertTrue(lubricantRig.fillFluid(1, IndustrialCombustorTestRig.withAmount(
                                    fuel.input(), required)) == required,
                            "The real fuel tank must take exactly amount*100 of the real fuel");
                    helper.assertTrue(oxygenRig.fillFluid(0,
                            GTMaterials.Oxygen.getFluid(1000)) == 1000,
                            "The oxygen upstream tank must take 1000 mB");
                    helper.assertTrue(oxygenRig.fillFluid(1, IndustrialCombustorTestRig.withAmount(
                                    fuel.input(), required)) == required,
                            "The real fuel tank must take exactly amount*100 of the real fuel");
                })
                .thenWaitUntil(() -> helper.assertTrue(lubricantRig.machine().remainingFuelTicks() > 0 &&
                                oxygenRig.machine().remainingFuelTicks() > 0,
                        "Waiting for the real fuel ignition beside lubricant/oxygen; lubricant=" +
                                lubricantRig.describe() + " oxygen=" + oxygenRig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(lubricantRig.machine().remainingFuelTicks() == bronzeDuration ||
                                    lubricantRig.machine().remainingFuelTicks() == bronzeDuration - 1,
                            "The lubricant-adjacent burn must still use the real gas-fuel duration " +
                                    bronzeDuration + "; " + lubricantRig.describe());
                    helper.assertTrue(oxygenRig.machine().remainingFuelTicks() == steelDuration ||
                                    oxygenRig.machine().remainingFuelTicks() == steelDuration - 1,
                            "The oxygen-adjacent burn must still use the real gas-fuel duration " +
                                    steelDuration + "; " + oxygenRig.describe());
                    helper.assertTrue(lubricantRig.fluidAmount(1, fuel.input().getFluid()) == 0,
                            "The paid fuel beside lubricant must drain exactly " + required + " mB; " +
                                    lubricantRig.describe());
                    helper.assertTrue(oxygenRig.fluidAmount(1, fuel.input().getFluid()) == 0,
                            "The paid fuel beside oxygen must drain exactly " + required + " mB; " +
                                    oxygenRig.describe());
                    int lubricantLoss = 1000 - lubricantRig.fluidAmount(0,
                            GTMaterials.Lubricant.getFluid(1).getFluid());
                    int oxygenLoss = 1000 - oxygenRig.fluidAmount(0,
                            GTMaterials.Oxygen.getFluid(1).getFluid());
                    helper.assertTrue(lubricantLoss < required,
                            "Lubricant must not be consumed as the paid fuel (required " + required +
                                    " mB, lost " + lubricantLoss + "); " + lubricantRig.describe());
                    helper.assertTrue(oxygenLoss < required,
                            "Oxygen must not be consumed as the paid fuel (required " + required +
                                    " mB, lost " + oxygenLoss + "); " + oxygenRig.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 400)
    public static void halfThrottleHalvesHeatAndDoublesTheNextBurnDuration(GameTestHelper helper) {
        BlockPos controller = new BlockPos(4, 3, 4);
        var rig = IndustrialCombustorTestRig.buildLarge(helper, IndustrialCombustorProfile.BRONZE,
                controller, List.of(IndustrialCombustorTestRig.LARGE_HEAT),
                List.of(IndustrialCombustorTestRig.LARGE_FLUID_A),
                List.of(IndustrialCombustorTestRig.LARGE_ITEM_A));
        int fullDuration = IndustrialCombustorTestRig.expectedSolidDuration(
                IndustrialCombustorProfile.BRONZE, new ItemStack(Items.COAL));
        int expectedDuration = fullDuration * 2;
        int expectedHeat = IndustrialCombustorTestRig.expectedHeatPerTick(
                IndustrialCombustorProfile.BRONZE, 50);
        int[] remaining = { -1 };

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the bronze combustor; " + rig.describe()))
                .thenExecute(() -> {
                    rig.machine().setThrottle(50);
                    helper.assertTrue(rig.machine().throttle() == 50,
                            "setThrottle(50) must stick; " + rig.describe());
                    rig.loadItem(0, new ItemStack(Items.COAL));
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().remainingFuelTicks() > 0,
                        "Waiting for the half-throttle coal; " + rig.describe()))
                .thenExecute(() -> {
                    var machine = rig.machine();
                    remaining[0] = machine.remainingFuelTicks();
                    helper.assertTrue(remaining[0] == expectedDuration ||
                                    remaining[0] == expectedDuration - 1,
                            "50% of the 400-tick coal burn must last " + expectedDuration +
                                    " ticks, found " + remaining[0] + "; " + rig.describe());
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    var machine = rig.machine();
                    helper.assertTrue(machine.lastTickHeat() == expectedHeat,
                            "At 50% throttle the bronze nominal 1200 HU/t must become " + expectedHeat +
                                    ", found " + machine.lastTickHeat() + "; " + rig.describe());
                    helper.assertTrue(machine.remainingFuelTicks() == remaining[0] - 1,
                            "The half-throttle burn must still consume one fuel tick per working tick; " +
                                    rig.describe());
                })
                .thenExecute(() -> {
                    int beforeRemaining = rig.machine().remainingFuelTicks();
                    int beforeHeat = rig.machine().lastTickHeat();
                    helper.assertTrue(beforeHeat == expectedHeat,
                            "The paid half-throttle snapshot must be " + expectedHeat + ", found " +
                                    beforeHeat + "; " + rig.describe());
                    rig.machine().setThrottle(100);
                    helper.assertTrue(rig.machine().throttle() == 100,
                            "setThrottle(100) must stick; " + rig.describe());
                    helper.assertTrue(rig.machine().lastTickHeat() == beforeHeat &&
                                    rig.machine().remainingFuelTicks() == beforeRemaining,
                            "A mid-burn throttle change must not rewrite the paid burn or its HU/t; " +
                                    rig.describe());
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().lastTickHeat() == expectedHeat,
                            "The current burn must keep its ignition-time HU/t after a throttle change; " +
                                    rig.describe());
                    rig.machine().setThrottle(150);
                    helper.assertTrue(rig.machine().throttle() == 100,
                            "setThrottle above 100 must clamp to 100, found " + rig.machine().throttle());
                    rig.machine().setThrottle(-10);
                    helper.assertTrue(rig.machine().throttle() == IndustrialCombustorTestRig.MIN_THROTTLE,
                            "A below-range throttle must clamp to the source minimum " +
                                    IndustrialCombustorTestRig.MIN_THROTTLE + ", found " +
                                    rig.machine().throttle());
                })
                .thenSucceed();
    }
}
