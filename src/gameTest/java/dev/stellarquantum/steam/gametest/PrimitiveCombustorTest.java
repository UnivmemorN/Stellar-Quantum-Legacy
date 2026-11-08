package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import dev.stellarquantum.steam.PrimitiveCombustorMachine;
import dev.stellarquantum.steam.PrimitiveCombustorProfile;
import dev.stellarquantum.steam.PrimitiveCombustors;
import dev.stellarquantum.steam.SteamMachines;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Collection;
import java.util.List;

/**
 * Behavioural validation of the four primitive multiblock combustors against the audited 1.9
 * source. The tests use the real structures built programmatically in {@code utility_void_17} and
 * the real loaded fuel recipes; they never write source HU or temperature by hand.
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PrimitiveCombustorTest {

    @GameTest(template = PrimitiveThermalRig.TEMPLATE)
    public static void profilesExposeTheAuditedLegacyConstants(GameTestHelper helper) {
        helper.assertTrue(PrimitiveCombustorProfile.values().length == 4,
                "Exactly four primitive combustor profiles are audited");
        checkProfile(helper, PrimitiveCombustorProfile.LOW_PRESSURE_SOLID, 900, 473, false, false, 4,
                PrimitiveCombustors.LOW_PRESSURE_SOLID, "low_pressure_solid_combustor");
        checkProfile(helper, PrimitiveCombustorProfile.LOW_PRESSURE_FLUID, 900, 473, false, true, 4,
                PrimitiveCombustors.LOW_PRESSURE_FLUID, "low_pressure_fluid_combustor");
        checkProfile(helper, PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID, 1200, 873, true, false, 3,
                PrimitiveCombustors.HIGH_PRESSURE_SOLID, "high_pressure_solid_combustor");
        checkProfile(helper, PrimitiveCombustorProfile.HIGH_PRESSURE_FLUID, 1200, 873, true, true, 3,
                PrimitiveCombustors.HIGH_PRESSURE_FLUID, "high_pressure_fluid_combustor");

        helper.assertTrue(PrimitiveCombustors.CONTROLLERS.size() == 4,
                "The primitives list must hold exactly four controllers, found " +
                        PrimitiveCombustors.CONTROLLERS.size());
        for (PrimitiveCombustorProfile profile : PrimitiveCombustorProfile.values()) {
            helper.assertTrue(PrimitiveCombustors.CONTROLLERS.contains(PrimitiveThermalRig.definition(profile)),
                    "The primitive controllers list is missing " + profile);
            helper.assertTrue(SteamMachines.CONTROLLERS.contains(PrimitiveThermalRig.definition(profile)),
                    "SteamMachines.CONTROLLERS is missing the " + profile + " controller");
        }
        helper.assertTrue(SteamMachines.CONTROLLERS.contains(ThermalMachines.HEAT_CHEMICAL_REACTOR),
                "SteamMachines.CONTROLLERS is missing the heat chemical reactor");
        for (var casing : List.of(dev.stellarquantum.steam.PrimitiveCombustorBlocks.LOW_PRESSURE_TANK,
                dev.stellarquantum.steam.PrimitiveCombustorBlocks.HIGH_PRESSURE_TANK,
                dev.stellarquantum.steam.PrimitiveCombustorBlocks.ITEM_FIREBOX,
                dev.stellarquantum.steam.PrimitiveCombustorBlocks.FLUID_FIREBOX)) {
            helper.assertFalse(casing.asStack().isEmpty(),
                    "Every primitive casing or firebox must be a registered item, missing " + casing);
        }
        helper.succeed();
    }

    private static void checkProfile(GameTestHelper helper, PrimitiveCombustorProfile profile,
                                     int heatPerTick, int maxTemperature, boolean highPressure,
                                     boolean fluidFuel, int runtimeMultiplier,
                                     com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition definition,
                                     String registryPath) {
        helper.assertTrue(profile.heatPerTick() == heatPerTick,
                profile + " heatPerTick must be " + heatPerTick + ", found " + profile.heatPerTick());
        helper.assertTrue(profile.maxTemperature() == maxTemperature,
                profile + " maxTemperature must be " + maxTemperature + ", found " +
                        profile.maxTemperature());
        helper.assertTrue(profile.highPressure() == highPressure,
                profile + " highPressure must be " + highPressure);
        helper.assertTrue(profile.fluidFuel() == fluidFuel,
                profile + " fluidFuel must be " + fluidFuel);
        helper.assertTrue(profile.runtimeMultiplier() == runtimeMultiplier,
                profile + " runtimeMultiplier must be " + runtimeMultiplier + ", found " +
                        profile.runtimeMultiplier());
        helper.assertTrue(definition.getId().getPath().equals(registryPath),
                profile + " registry id must be " + registryPath + ", found " + definition.getId());
        helper.assertTrue(PrimitiveThermalRig.definition(profile) == definition,
                "The profile-to-definition mapping must be stable");
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 200)
    public static void allFourStructuresFormAndRejectWrongFireboxCasingOrFuelPart(GameTestHelper helper) {
        BlockPos[] correct = { new BlockPos(2, 2, 2), new BlockPos(5, 2, 2),
                new BlockPos(8, 2, 2), new BlockPos(11, 2, 2) };
        PrimitiveCombustorProfile[] profiles = PrimitiveCombustorProfile.values();
        for (int index = 0; index < 4; index++) {
            PrimitiveThermalRig.buildProducer(helper, profiles[index], correct[index], 1);
        }
        // One deliberately broken variant each: wrong firebox, wrong low casing, wrong high casing
        // and a fuel part of the wrong fuel type.
        BlockPos[] wrong = { new BlockPos(2, 2, 7), new BlockPos(5, 2, 7),
                new BlockPos(8, 2, 7), new BlockPos(11, 2, 7) };
        PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_SOLID, wrong[0],
                PrimitiveThermalRig.producerHeatCells(wrong[0]).subList(0, 1),
                null, dev.stellarquantum.steam.PrimitiveCombustorBlocks.FLUID_FIREBOX.get());
        PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_SOLID, wrong[1],
                PrimitiveThermalRig.producerHeatCells(wrong[1]).subList(0, 1),
                dev.stellarquantum.steam.PrimitiveCombustorBlocks.HIGH_PRESSURE_TANK.get(), null);
        PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID, wrong[2],
                PrimitiveThermalRig.producerHeatCells(wrong[2]).subList(0, 1),
                dev.stellarquantum.steam.PrimitiveCombustorBlocks.LOW_PRESSURE_TANK.get(), null);
        PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_FLUID, wrong[3],
                PrimitiveThermalRig.producerHeatCells(wrong[3]).subList(0, 1),
                null, dev.stellarquantum.steam.PrimitiveCombustorBlocks.ITEM_FIREBOX.get());

        helper.startSequence()
                .thenWaitUntil(() -> {
                    for (BlockPos pos : correct) {
                        helper.assertTrue(machine(helper, pos).isFormed(),
                                "Waiting for every correct controller to finish the asynchronous " +
                                        "structure scan at " + pos + "; " +
                                        PrimitiveThermalRig.describe(machine(helper, pos)));
                    }
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    for (int index = 0; index < 4; index++) {
                        var machine = machine(helper, correct[index]);
                        helper.assertTrue(machine.isFormed() && machine.checkPatternWithLock(),
                                "The " + profiles[index] + " structure must form; " +
                                        PrimitiveThermalRig.describe(machine));
                        helper.assertTrue(machine.getProfile() == profiles[index],
                                "The formed controller must report its own profile");
                    }
                    for (int index = 0; index < 4; index++) {
                        var machine = machine(helper, wrong[index]);
                        helper.assertFalse(machine.isFormed() && machine.checkPatternWithLock(),
                                "Broken variant " + index + " must not form; " +
                                        PrimitiveThermalRig.describe(machine));
                    }
                }).thenSucceed();
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 200)
    public static void producerHeatHatchesAreLimitedToOneThroughSix(GameTestHelper helper) {
        BlockPos none = new BlockPos(1, 2, 2);
        BlockPos one = new BlockPos(4, 2, 2);
        BlockPos six = new BlockPos(7, 2, 2);
        BlockPos seven = new BlockPos(10, 2, 2);
        PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_SOLID, none, 0);
        PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_SOLID, one, 1);
        PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_SOLID, six, 6);
        PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_SOLID, seven, 7);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine(helper, one).isFormed() &&
                                machine(helper, six).isFormed(),
                        "Waiting for the valid one- and six-hatch producers to form"))
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertFalse(machine(helper, none).checkPatternWithLock(),
                            "A producer without a heat output hatch must not form");
                    helper.assertTrue(machine(helper, one).checkPatternWithLock(),
                            "A producer with one heat output hatch must form");
                    helper.assertTrue(machine(helper, six).checkPatternWithLock(),
                            "A producer with six heat output hatches must form");
                    helper.assertFalse(machine(helper, seven).checkPatternWithLock(),
                            "A producer with seven heat output hatches must exceed the source limit of six");
                }).thenSucceed();
    }

    private static PrimitiveCombustorMachine machine(GameTestHelper helper, BlockPos pos) {
        return UtilityTestRig.machine(helper, pos, PrimitiveCombustorMachine.class, "primitive combustor");
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 200)
    public static void producerBankPoolsTheActualOutputHatchContainers(GameTestHelper helper) {
        BlockPos controller = new BlockPos(3, 2, 2);
        var rig = PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_SOLID,
                controller, 2);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the real producer formation before probing the bank"))
                .thenIdle(1)
                .thenExecute(() -> {
            var bank = rig.bank();
            helper.assertTrue(bank.getContainers().size() == 2,
                    "The producer bank must pool both heat hatches, found " + bank.getContainers().size());
            helper.assertTrue(bank.getHeatCapacity() == 2L * PrimitiveThermalRig.TANK_CAPACITY_LOW,
                    "The bank capacity must be the sum of the real hatches, found " +
                            bank.getHeatCapacity());
            for (var hatch : rig.outputHatches()) {
                helper.assertTrue(bank.getContainers().contains(hatch.getHeatContainer()),
                        "The bank must expose the actual hatch container, not a private copy");
            }
            var first = rig.outputHeat(0);
            var second = rig.outputHeat(1);
            first.changeHeat(100);
            first.setTemperature(350);
            second.changeHeat(50);
            second.setTemperature(400);
            helper.assertTrue(bank.getHeatStored() == 150 && bank.getTemperature() == 400,
                    "Bank reads must follow the real hatch containers, got " + bank);
            helper.assertTrue(rig.machine().getTemperature() == 400,
                    "The controller temperature readout must follow the real bank, found " +
                            rig.machine().getTemperature() + "K");
        }).thenSucceed();
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 200)
    public static void anUnfuelledProducerNeverCreatesHeatOrProgress(GameTestHelper helper) {
        BlockPos controller = new BlockPos(3, 2, 2);
        var rig = PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_SOLID,
                controller, 1);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                "Waiting for the producer")).thenIdle(40).thenExecute(() -> {
                    var machine = rig.machine();
                    helper.assertFalse(machine.isBurning(),
                            "No fuel must mean no burn; " + rig.describe());
                    helper.assertTrue(machine.getBurnProgress() == 0 && machine.getBurnDuration() == 0,
                            "An unfuelled producer must not report a burn; " + rig.describe());
                    helper.assertTrue(rig.bank().getHeatStored() == 0 && rig.bank().getTemperature() == 293,
                            "No fuel must generate no HU and keep 293 K; " + rig.describe());
                }).thenSucceed();
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 3500)
    public static void lowPressureCoalRunsEightHundredWorkingTicksAndHalfThrottleOnlyMovesTheNextFuel(
            GameTestHelper helper) {
        BlockPos controller = new BlockPos(3, 2, 2);
        var rig = PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_SOLID,
                controller, 1);
        final long[] secondBurnStart = new long[1];
        var sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(), "Waiting for the producer"))
                .thenExecute(() -> rig.load(new ItemStack(Items.COAL, 2)))
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isBurning(),
                        "Waiting for the first coal to ignite; " + rig.describe()))
                .thenExecute(() -> {
                    var machine = rig.machine();
                    // The legacy logic only sets progress=1 and the heat rate on ignition; the first
                    // HU and the first +1 K are produced on the following working tick.
                    helper.assertTrue(machine.getBurnProgress() == 1,
                            "Ignition must expose progress 1, found " + machine.getBurnProgress() +
                                    "; " + rig.describe());
                    helper.assertTrue(machine.getBurnDuration() == 800,
                            "Coal is 1600 burn ticks -> 200 raw, LOW x4 = 800; " + rig.describe());
                    helper.assertTrue(machine.getCurrentHeatPerTick() == 900,
                            "LOW nominal heat is 900 HU/t, not the tooltip 80; " + rig.describe());
                    helper.assertTrue(rig.bank().getHeatStored() == 0 && rig.bank().getTemperature() == 293,
                            "Ignition itself must not generate HU or warm; " + rig.describe());
                });
        for (int tick = 1; tick <= 24; tick++) {
            final int working = tick;
            sequence.thenIdle(1).thenExecute(() -> {
                var machine = rig.machine();
                helper.assertTrue(machine.isBurning(),
                        "The first coal must keep burning during the early HU ledger; " + rig.describe());
                long expected = Math.min((long) working * 900L, PrimitiveThermalRig.TANK_CAPACITY_LOW);
                helper.assertTrue(rig.bank().getHeatStored() == expected,
                        "Working tick " + working + " must add exactly 900 HU up to LV capacity " +
                                PrimitiveThermalRig.TANK_CAPACITY_LOW + ", expected " + expected +
                                " found " + rig.bank().getHeatStored() + "; " + rig.describe());
                helper.assertTrue(rig.bank().getTemperature() == 293 + working,
                        "LOW must warm +1 K per working tick (293 + " + working + "); " + rig.describe());
            });
        }
        sequence
                .thenExecute(() -> {
                    var machine = rig.machine();
                    int throttleBefore = machine.getThrottle();
                    helper.assertTrue(throttleBefore == 100, "The source starts at 100% throttle");
                    machine.setThrottle(50);
                    helper.assertTrue(machine.getThrottle() == 50, "setThrottle(50) must stick");
                    helper.assertTrue(machine.getBurnDuration() == 800 &&
                                    machine.getCurrentHeatPerTick() == 900,
                            "A mid-burn throttle change must not rewrite the current fuel duration or " +
                                    "heat rate; " + rig.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getBurnDuration() == 1600,
                        "The next coal must use the 50% throttle duration 1600; " + rig.describe()))
                .thenExecute(() -> {
                    var machine = rig.machine();
                    helper.assertTrue(machine.getCurrentHeatPerTick() == 450,
                            "50% of 900 HU/t is 450; " + rig.describe());
                    helper.assertTrue(machine.getBurnProgress() >= 1 && machine.getBurnProgress() < 1600,
                            "The next fuel must start at progress 1, not 1800; " + rig.describe());
                    helper.assertTrue(HeatTestRig.count(rig.itemInput().getInventory(), Items.COAL) == 0,
                            "Both coals must be consumed after the second ignition; " + rig.describe());
                    secondBurnStart[0] = helper.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(!rig.machine().isBurning(),
                        "The second coal must finish; " + rig.describe()))
                .thenExecute(() -> {
                    long elapsed = helper.getLevel().getGameTime() - secondBurnStart[0];
                    helper.assertTrue(elapsed >= 1599 && elapsed <= 1602,
                            "The 50% coal must burn for 1600 working ticks, observed " + elapsed +
                                    "; " + rig.describe());
                    helper.assertTrue(HeatTestRig.count(rig.itemInput().getInventory(), Items.COAL) == 0,
                            "The source must not create fuel; " + rig.describe());
                    helper.assertTrue(rig.bank().getHeatStored() == PrimitiveThermalRig.TANK_CAPACITY_LOW,
                            "The LV hatch must be saturated and surplus HU discarded; " + rig.describe());
                    helper.assertTrue(rig.bank().getTemperature() == 473,
                            "LOW temperature must cap at 473 K; " + rig.describe());
                    var be = helper.getLevel().getBlockEntity(helper.absolutePos(controller));
                    helper.assertTrue(be != null, "Missing producer block entity");
                    for (var side : net.minecraft.core.Direction.values()) {
                        helper.assertFalse(be.getCapability(ForgeCapabilities.ENERGY, side).isPresent(),
                                "A heat source must never expose an electric trait on " + side);
                    }
                    helper.assertFalse(be.getCapability(ForgeCapabilities.ENERGY, null).isPresent(),
                            "A heat source must never expose a directionless electric trait");
                })
                .thenSucceed();
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 300)
    public static void highPressureCoalUsesSixHundredTicksOneThousandTwoHundredHeatAndPlusTwoKelvin(
            GameTestHelper helper) {
        BlockPos controller = new BlockPos(3, 2, 2);
        var rig = PrimitiveThermalRig.buildProducer(helper,
                PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID, controller, 1);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(), "Waiting for the producer"))
                .thenExecute(() -> rig.load(new ItemStack(Items.COAL)))
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isBurning(),
                        "Waiting for the high pressure coal; " + rig.describe()))
                .thenExecute(() -> {
                    var machine = rig.machine();
                    helper.assertTrue(machine.getBurnDuration() == 600,
                            "Coal 200 raw ticks x3 = 600 at 100% throttle; " + rig.describe());
                    helper.assertTrue(machine.getBurnDuration() != 1800,
                            "The HIGH duration is 600, never 1800; " + rig.describe());
                    helper.assertTrue(machine.getCurrentHeatPerTick() == 1200,
                            "HIGH nominal heat is 1200 HU/t; " + rig.describe());
                    helper.assertTrue(rig.bank().getHeatStored() == 0 && rig.bank().getTemperature() == 293,
                            "Ignition must not generate before the first working tick; " + rig.describe());
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    var machine = rig.machine();
                    helper.assertTrue(rig.bank().getHeatStored() == 5L * 1200L,
                            "Five working ticks must add 6000 HU; " + rig.describe());
                    helper.assertTrue(rig.bank().getTemperature() == 293 + 5 * 2,
                            "HIGH must warm +2 K per working tick; " + rig.describe());
                    helper.assertTrue(machine.getBurnProgress() < 600,
                            "Cold start progress must stay below the 600-tick duration; " + rig.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 300)
    public static void aFullProducerBankKeepsBurningAndWarmingAndDiscardsOnlySurplusHeat(
            GameTestHelper helper) {
        BlockPos controller = new BlockPos(3, 2, 2);
        var rig = PrimitiveThermalRig.buildProducer(helper,
                PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID, controller, 1);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(), "Waiting for the producer"))
                .thenExecute(() -> {
                    // A full output hatch at a low temperature is the legacy isolated preheat trap.
                    var hatch = rig.outputHeat(0);
                    hatch.changeHeat(hatch.getHeatCapacity() - hatch.getHeatStored());
                    hatch.setTemperature(300);
                    rig.load(new ItemStack(Items.COAL));
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isBurning(),
                        "A full bank must not stop ignition; " + rig.describe()))
                .thenIdle(20)
                .thenExecute(() -> {
                    var machine = rig.machine();
                    helper.assertTrue(machine.isBurning() && machine.getBurnProgress() > 1,
                            "A full bank must not pause burn progress; " + rig.describe());
                    helper.assertTrue(rig.bank().getHeatStored() == rig.bank().getHeatCapacity(),
                            "A full bank must stay full and discard surplus HU; " + rig.describe());
                    helper.assertTrue(machine.getTemperature() > 300 && machine.getTemperature() <= 873,
                            "A full bank must still warm the output hatches, found " +
                                    machine.getTemperature() + "K; " + rig.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 900)
    public static void oddBurnTimeRemaindersCarryBetweenFuelsWithFixedLiterals(GameTestHelper helper) {
        BlockPos controller = new BlockPos(3, 2, 2);
        var rig = PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_SOLID,
                controller, 1);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(), "Waiting for the producer"))
                .thenExecute(() -> rig.load(new ItemStack(Items.OAK_PLANKS, 3)))
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isBurning(),
                        "Waiting for the first plank; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().getBurnDuration() == 148,
                            "One 300-tick plank is 37 raw fuel ticks x4 = 148; " + rig.describe());
                    helper.assertTrue(rig.machine().getExcessFuel() == 4,
                            "300 % 8 = 4 stored source remainder; " + rig.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getBurnDuration() == 149,
                        "The carried 4 remainder ticks + 4 = one extra raw tick; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().getExcessFuel() == 0,
                            "The carry must reset to zero after the extra tick; " + rig.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().getBurnDuration() == 148,
                        "The third plank must wrap back to 148; " + rig.describe()))
                .thenSucceed();
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 500)
    public static void fluidCombustorConsumesExactlyTheLoadedFuelsHundredfoldAmount(GameTestHelper helper) {
        BlockPos gasController = new BlockPos(3, 2, 2);
        BlockPos semiController = new BlockPos(9, 2, 2);
        BlockPos blockedController = new BlockPos(13, 2, 2);
        var gas = PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_FLUID,
                gasController, 1);
        var semi = PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_FLUID,
                semiController, 1);
        var blocked = PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_FLUID,
                blockedController, 1);
        Fuel gasFuel = findFuel(helper, GTRecipeTypes.GAS_TURBINE_FUELS, GTMaterials.Methane.getFluid(1).getFluid());
        helper.assertTrue(gasFuel != null, "The loaded gas turbine fuel map must contain methane");
        Fuel semiFuel = findFuel(helper, GTRecipeTypes.COMBUSTION_GENERATOR_FUELS, null);
        helper.assertTrue(semiFuel != null, "The loaded combustion generator map must contain a liquid fuel");
        int gasAmount = gasFuel.input().getAmount();
        int semiAmount = semiFuel.input().getAmount();

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(gas.machine().isFormed() && semi.machine().isFormed() &&
                        blocked.machine().isFormed(), "Waiting for the three fluid producers"))
                .thenExecute(() -> {
                    // Break the third structure first: a truly invalid structure must never ignite.
                    PrimitiveThermalRig.air(helper, PrimitiveThermalRig.producerCell(blockedController, 2, 3, 0));
                    gas.fillFuel(new FluidStack(Fluids.WATER, 1000));
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(!gas.machine().isBurning(),
                            "Water must never ignite a fluid producer; " + gas.describe());
                    helper.assertTrue(gas.fuelAmount() == 1000,
                            "Water must stay untouched, found " + gas.fuelAmount() + " mB");
                    gas.fluidInput().tank.drainInternal(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
                    // One mB short of the exact amount*100 the source requires.
                    int shortFill = gasAmount * 100 - 1;
                    helper.assertTrue(gas.fillFuel(withAmount(gasFuel.input(), shortFill)) == shortFill,
                            "The gas hatch must take the short fixture");
                    helper.assertTrue(!blocked.machine().isFormed(),
                            "The broken producer must be invalid; " + blocked.describe());
                    helper.assertTrue(blocked.fillFuel(withAmount(gasFuel.input(), gasAmount * 100)) ==
                                    gasAmount * 100,
                            "The invalid producer must still take its fixture fuel");
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(!blocked.machine().isBurning() && blocked.fuelAmount() == gasAmount * 100,
                            "An invalid structure must not consume fuel; " + blocked.describe());
                    helper.assertTrue(!gas.machine().isBurning() &&
                                    gas.fuelAmount() == gasAmount * 100 - 1,
                            "A one-mB-short fuel must stay untouched; " + gas.describe());
                    helper.assertTrue(gas.fillFuel(withAmount(gasFuel.input(), 1)) == 1,
                            "The final missing mB must be accepted");
                })
                .thenWaitUntil(() -> helper.assertTrue(gas.machine().isBurning(),
                        "Waiting for the exact loaded gas fuel; " + gas.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(gas.fuelAmount() == 0,
                            "Exactly amount*100 mB must be consumed, found " + gas.fuelAmount() +
                                    " left; " + gas.describe());
                    helper.assertTrue(gasFuel.recipe().getOutputEUt().getTotalEU() > 0,
                            "A native turbine fuel must expose a non-zero EU output");
                    helper.assertTrue(gas.machine().getBurnDuration() == expectedFluidDuration(gasFuel, 4, false),
                            "Gas duration must follow (EU*duration)/8/2 x4; " + gas.describe() +
                                    " expected " + expectedFluidDuration(gasFuel, 4, false));
                    helper.assertTrue(gas.machine().getCurrentHeatPerTick() == 900,
                            "The LOW fluid producer always emits 900 HU/t nominal; " + gas.describe());
                    int fill = semiAmount * 100;
                    helper.assertTrue(semi.fillFuel(withAmount(semiFuel.input(), fill)) == fill,
                            "The semi-fluid hatch must take the fixture");
                })
                .thenWaitUntil(() -> helper.assertTrue(semi.machine().isBurning(),
                        "Waiting for the combustion generator fuel; " + semi.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(semi.fuelAmount() == 0,
                            "Exactly amount*100 mB must be consumed, found " + semi.fuelAmount() + " left");
                    helper.assertTrue(semi.machine().getBurnDuration() == expectedFluidDuration(semiFuel, 4, true),
                            "Combustion fuel duration must follow (EU*duration)/8*2 x4, expected " +
                                    expectedFluidDuration(semiFuel, 4, true) + "; " + semi.describe());
                })
                .thenSucceed();
    }

    private record Fuel(GTRecipe recipe, FluidStack input) {}

    private static Fuel findFuel(GameTestHelper helper, GTRecipeType type, Fluid preferred) {
        Collection<GTRecipe> recipes = helper.getLevel().getRecipeManager().getAllRecipesFor(type);
        Fuel fallback = null;
        for (GTRecipe recipe : recipes) {
            for (FluidIngredient ingredient : RecipeHelper.getInputContents(recipe, FluidRecipeCapability.CAP)) {
                for (FluidStack stack : ingredient.getStacks()) {
                    if (stack.isEmpty()) continue;
                    if (preferred == null || stack.getFluid() == preferred) return new Fuel(recipe, stack);
                    if (fallback == null) fallback = new Fuel(recipe, stack);
                }
            }
        }
        // An explicit preferred fuel must really exist in the loaded map; never silently substitute.
        return preferred == null ? fallback : null;
    }

    private static FluidStack withAmount(FluidStack stack, int amount) {
        FluidStack copy = stack.copy();
        copy.setAmount(amount);
        return copy;
    }

    private static int expectedFluidDuration(Fuel fuel, int runtimeMultiplier, boolean combustion) {
        long eu = Math.abs(fuel.recipe().getOutputEUt().getTotalEU());
        long burned = combustion
                ? eu * fuel.recipe().duration / 8L * 2L
                : eu * fuel.recipe().duration / 8L / 2L;
        return Math.max(1, (int) Math.min(Integer.MAX_VALUE, burned * runtimeMultiplier));
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 400)
    public static void theNewSolidCombustorNeverProducesAshWhileTheLegacyCoalSourceKeepsItsAshSlot(
            GameTestHelper helper) {
        BlockPos controller = new BlockPos(3, 2, 2);
        var rig = PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.LOW_PRESSURE_SOLID,
                controller, 1);
        var legacy = HeatTestRig.placeCombustor(helper, new BlockPos(12, 2, 12));
        var legacyAsh = new ItemStack(Items.IRON_NUGGET, 64);
        legacy.exportItems.setStackInSlot(0, legacyAsh.copy());
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(), "Waiting for the producer"))
                .thenExecute(() -> rig.load(new ItemStack(Items.COAL, 2)))
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isBurning(),
                        "Waiting for the new solid source; " + rig.describe()))
                .thenIdle(30)
                .thenExecute(() -> {
                    var input = rig.itemInput().getInventory();
                    helper.assertTrue(HeatTestRig.count(input, Items.COAL) == 1,
                            "The new source must only take its fuel; " + rig.describe());
                    for (int slot = 0; slot < input.getSlots(); slot++) {
                        var stack = input.getStackInSlot(slot);
                        helper.assertFalse(stack.is(net.minecraft.world.item.Items.GUNPOWDER) ||
                                        stack.is(net.minecraft.world.item.Items.BONE_MEAL) ||
                                        stack.is(Items.IRON_NUGGET),
                                "The new solid combustor must not generate ash or byproducts, slot " +
                                        slot + " holds " + stack);
                    }
                })
                .thenExecute(() -> {
                    helper.assertTrue(legacy.importItems.insertItem(0, new ItemStack(Items.COAL), false).isEmpty(),
                            "The legacy single-block source must accept coal");
                })
                .thenWaitUntil(() -> helper.assertTrue(legacy.isBurning(),
                        "Waiting for the legacy coal source"))
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(legacy.isBurning(), "The legacy source must keep burning");
                    var stored = legacy.exportItems.getStackInSlot(0);
                    helper.assertTrue(stored.is(Items.IRON_NUGGET) && stored.getCount() == 64,
                            "The legacy coal source must keep its ash slot contents when ash cannot fit, got " +
                                    stored);
                })
                .thenSucceed();
    }
}
