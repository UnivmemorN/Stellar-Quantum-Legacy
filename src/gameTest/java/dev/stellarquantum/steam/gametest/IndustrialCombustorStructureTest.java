package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import dev.stellarquantum.steam.IndustrialCombustorMachine;
import dev.stellarquantum.steam.IndustrialCombustorProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Real production-structure and source-constant validation of the six industrial heat sources.
 *
 * <p>Every machine is placed in the existing blank {@code coal_workshop_33} space and built from
 * the audited 1.9 pattern with the profile's own casing/firebox/pipe/intake blocks. Nothing here
 * writes HU or temperature: the assertions are structure identity, profile constants and the
 * fresh controller state.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IndustrialCombustorStructureTest {

    private static final IndustrialCombustorProfile[] LARGE = {
            IndustrialCombustorProfile.BRONZE, IndustrialCombustorProfile.STEEL,
            IndustrialCombustorProfile.TITANIUM, IndustrialCombustorProfile.TUNGSTENSTEEL
    };
    private static final IndustrialCombustorProfile[] COMBUSTION = {
            IndustrialCombustorProfile.COMBUSTION, IndustrialCombustorProfile.EXTREME_COMBUSTION
    };
    /** Controller positions for the four 5x6x3 large shells, spaced along +X. */
    private static final BlockPos[] LARGE_CONTROLLERS = {
            new BlockPos(2, 3, 3), new BlockPos(8, 3, 3),
            new BlockPos(14, 3, 3), new BlockPos(20, 3, 3)
    };
    /** Controller positions for the two 9x3x3 combustion shells. */
    private static final BlockPos[] COMBUSTION_CONTROLLERS = {
            new BlockPos(10, 3, 10), new BlockPos(24, 3, 10)
    };
    /** Casing-only wall cells broken and repaired on every shell. */
    private static final BlockPos LARGE_BREAK = new BlockPos(3, 0, 2);
    private static final BlockPos COMBUSTION_BREAK = new BlockPos(1, 0, 2);

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 400)
    public static void allSixRealStructuresFormWithTheirProfileBlocks(GameTestHelper helper) {
        var rigs = new IndustrialCombustorTestRig.Rig[6];
        for (int index = 0; index < LARGE.length; index++) {
            rigs[index] = IndustrialCombustorTestRig.buildLarge(helper, LARGE[index],
                    LARGE_CONTROLLERS[index]);
        }
        for (int index = 0; index < COMBUSTION.length; index++) {
            rigs[4 + index] = IndustrialCombustorTestRig.buildCombustion(helper, COMBUSTION[index],
                    COMBUSTION_CONTROLLERS[index]);
        }

        List<List<IMultiPart>> attached = new ArrayList<>();
        BlockState[] shells = new BlockState[rigs.length];

        helper.startSequence().thenWaitUntil(() -> {
            for (var rig : rigs) {
                helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the real " + rig.profile() + " structure; " + rig.describe());
                helper.assertTrue(rig.machine().checkPatternWithLock(),
                        "The formed " + rig.profile() + " controller must keep a valid pattern; " +
                                rig.describe());
            }
        }).thenIdle(1).thenExecute(() -> {
            for (int index = 0; index < LARGE.length; index++) {
                assertLarge(helper, rigs[index], LARGE[index], LARGE_CONTROLLERS[index]);
            }
            for (int index = 0; index < COMBUSTION.length; index++) {
                assertCombustion(helper, rigs[4 + index], COMBUSTION[index],
                        COMBUSTION_CONTROLLERS[index]);
            }
        }).thenExecute(() -> {
            for (int index = 0; index < rigs.length; index++) {
                var rig = rigs[index];
                BlockPos wall = rig.controller().offset(breakOffset(rig.profile()));
                BlockState shell = helper.getBlockState(wall);
                helper.assertTrue(shell.is(literalCasing(rig.profile())),
                        "The " + rig.profile() + " wall cell must use its literal casing; " +
                                rig.describe());
                shells[index] = shell;
                attached.add(List.copyOf(rig.machine().getParts()));
                helper.assertTrue(!attached.get(index).isEmpty(),
                        "A formed " + rig.profile() + " controller must have attached parts; " +
                                rig.describe());
                assertAppearance(helper, attached.get(index), shells[index].getBlock(), true);
            }
        }).thenExecute(() -> {
            for (int index = 0; index < rigs.length; index++) {
                helper.setBlock(rigs[index].controller().offset(breakOffset(rigs[index].profile())),
                        Blocks.AIR.defaultBlockState());
            }
        }).thenWaitUntil(() -> {
            for (var rig : rigs) {
                helper.assertFalse(rig.machine().isFormed(),
                        "Breaking a real wall cell must invalidate " + rig.profile() + "; " +
                                rig.describe());
            }
            for (int index = 0; index < rigs.length; index++) {
                assertAppearance(helper, attached.get(index), shells[index].getBlock(), false);
            }
        }).thenExecute(() -> {
            for (int index = 0; index < rigs.length; index++) {
                helper.setBlock(rigs[index].controller().offset(breakOffset(rigs[index].profile())),
                        shells[index]);
            }
        }).thenWaitUntil(() -> {
            for (var rig : rigs) {
                helper.assertTrue(rig.machine().isFormed(),
                        "Restoring the wall cell must reform " + rig.profile() + "; " +
                                rig.describe());
            }
            for (int index = 0; index < rigs.length; index++) {
                assertAppearance(helper, attached.get(index), shells[index].getBlock(), true);
            }
        }).thenExecute(() -> {
            for (var rig : rigs) {
                helper.assertTrue(rig.machine().checkPatternWithLock(),
                        "The repaired " + rig.profile() + " shell must keep a valid pattern; " +
                                rig.describe());
            }
        }).thenSucceed();
    }

    private static BlockPos breakOffset(IndustrialCombustorProfile profile) {
        return profile.fuelEngine() ? COMBUSTION_BREAK : LARGE_BREAK;
    }

    private static Block literalCasing(IndustrialCombustorProfile profile) {
        return switch (profile) {
            case BRONZE -> GTBlocks.CASING_BRONZE_BRICKS.get();
            case STEEL -> GTBlocks.CASING_STEEL_SOLID.get();
            case TITANIUM, COMBUSTION -> GTBlocks.CASING_TITANIUM_STABLE.get();
            case TUNGSTENSTEEL, EXTREME_COMBUSTION -> GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get();
        };
    }

    private static void assertAppearance(GameTestHelper helper, List<IMultiPart> parts,
                                         Block casing, boolean formed) {
        for (IMultiPart part : parts) {
            for (Direction side : Direction.values()) {
                BlockState appearance = part.getFormedAppearance(
                        part.self().getBlockState(), part.self().getPos(), side);
                if (formed) {
                    helper.assertTrue(part.isFormed(),
                            "Every attached part must be formed; " + part.self().getPos());
                    helper.assertTrue(appearance != null && appearance.getBlock() == casing,
                            "A formed part must show " + casing + " toward " + side + ", found " +
                                    (appearance == null ? "null" : appearance.getBlock()) + "; " +
                                    part.self().getPos());
                } else {
                    helper.assertTrue(!part.isFormed(),
                            "A part must be invalid when every controller is broken; " +
                                    part.self().getPos());
                    helper.assertTrue(appearance == null,
                            "An invalid part must have no appearance toward " + side + "; " +
                                    part.self().getPos());
                }
            }
        }
    }

    private static void assertLarge(GameTestHelper helper, IndustrialCombustorTestRig.Rig rig,
                                    IndustrialCombustorProfile profile, BlockPos controller) {
        var machine = rig.machine();
        var expectedId = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                dev.stellarquantum.steam.GTSteamModern.MOD_ID,
                IndustrialCombustorTestRig.registryPath(profile));
        helper.assertTrue(machine.getDefinition() != null && machine.getDefinition().getId().equals(expectedId),
                "The " + profile + " controller must keep the production id " + expectedId + ", found " +
                        (machine.getDefinition() == null ? "null" : machine.getDefinition().getId()) +
                        "; " + rig.describe());
        helper.assertTrue(machine.getDefinition().getBlock() ==
                        helper.getBlockState(controller).getBlock(),
                "The controller block must be the registered multiblock block; " + rig.describe());
        // Pinned 1.9 block material samples: bottom row firebox, middle row pipe, back wall casing.
        helper.assertTrue(helper.getBlockState(controller.offset(0, -1, 0)).is(profile.firebox()),
                "The large-combustor floor must use the profile firebox; " + rig.describe());
        helper.assertTrue(helper.getBlockState(controller.offset(2, 0, 1)).is(profile.pipe()),
                "The large-combustor middle pipe row must use the profile pipe; " + rig.describe());
        helper.assertTrue(helper.getBlockState(controller.offset(3, 0, 2)).is(profile.casing()),
                "The large-combustor back casing must use the profile casing; " + rig.describe());
        assertAttached(helper, rig, machine);
        helper.assertTrue(machine.currentTemperature() == IndustrialCombustorTestRig.ROOM_TEMPERATURE,
                "A fresh " + profile + " controller must read room temperature; " + rig.describe());
        helper.assertTrue(machine.lastTickHeat() == 0 && machine.remainingFuelTicks() == 0,
                "A fresh " + profile + " controller must not report heat or fuel; " + rig.describe());
        helper.assertTrue(machine.throttle() == 100,
                "The source default throttle is 100%; " + rig.describe());
    }

    private static void assertCombustion(GameTestHelper helper, IndustrialCombustorTestRig.Rig rig,
                                         IndustrialCombustorProfile profile, BlockPos controller) {
        var machine = rig.machine();
        helper.assertTrue(helper.getBlockState(controller.offset(-2, 1, 0)).is(profile.intake()),
                "The combustion shell firebox wall must use the profile engine intake; " + rig.describe());
        helper.assertTrue(helper.getBlockState(controller.offset(-4, -1, 2)).is(profile.firebox()),
                "The combustion shell must use the profile firebox; " + rig.describe());
        helper.assertTrue(helper.getBlockState(controller.offset(0, 0, 1)).is(profile.pipe()),
                "The combustion shell middle row must use the profile pipe; " + rig.describe());
        helper.assertTrue(helper.getBlockState(controller.offset(1, -1, 1)).is(profile.casing()),
                "The combustion shell frame must use the profile casing; " + rig.describe());
        assertAttached(helper, rig, machine);
        helper.assertTrue(machine.currentTemperature() == IndustrialCombustorTestRig.ROOM_TEMPERATURE,
                "A fresh " + profile + " controller must read room temperature; " + rig.describe());
        helper.assertTrue(machine.lastTickHeat() == 0 && machine.remainingFuelTicks() == 0,
                "A fresh " + profile + " controller must not report heat or fuel; " + rig.describe());
    }

    private static void assertAttached(GameTestHelper helper, IndustrialCombustorTestRig.Rig rig,
                                       IndustrialCombustorMachine machine) {
        var controller = (com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController) machine;
        for (int index = 0; index < rig.heatPorts().size(); index++) {
            helper.assertTrue(controller.getParts().contains(rig.heatHatch(index)),
                    "The real output heat hatch " + index + " must be attached to the controller; " +
                            rig.describe());
        }
        for (int index = 0; index < rig.fluidPorts().size(); index++) {
            helper.assertTrue(controller.getParts().contains(rig.fluidHatch(index)),
                    "The real fluid input hatch " + index + " must be attached to the controller; " +
                            rig.describe());
        }
        for (int index = 0; index < rig.itemPorts().size(); index++) {
            helper.assertTrue(controller.getParts().contains(rig.itemHatch(index)),
                    "The real item input bus " + index + " must be attached to the controller; " +
                            rig.describe());
        }
    }

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 200)
    public static void profileConstantsMatchThePinnedOnePointNineSource(GameTestHelper helper) {
        IndustrialCombustorProfile[] order = IndustrialCombustorProfile.values();
        helper.assertTrue(order.length == 6, "Exactly six industrial combustor profiles are expected, found " +
                order.length);
        IndustrialCombustorProfile[] expectedOrder = {
                IndustrialCombustorProfile.BRONZE, IndustrialCombustorProfile.STEEL,
                IndustrialCombustorProfile.TITANIUM, IndustrialCombustorProfile.TUNGSTENSTEEL,
                IndustrialCombustorProfile.COMBUSTION, IndustrialCombustorProfile.EXTREME_COMBUSTION
        };
        for (int index = 0; index < expectedOrder.length; index++) {
            helper.assertTrue(order[index] == expectedOrder[index],
                    "Profile order must be " + expectedOrder[index] + " at " + index + ", found " + order[index]);
        }

        check(helper, IndustrialCombustorProfile.BRONZE, 1200, 1073, false, false,
                GTBlocks.CASING_BRONZE_BRICKS.get(), GTBlocks.FIREBOX_BRONZE.get(),
                GTBlocks.CASING_BRONZE_PIPE.get());
        check(helper, IndustrialCombustorProfile.STEEL, 1800, 1273, false, false,
                GTBlocks.CASING_STEEL_SOLID.get(), GTBlocks.FIREBOX_STEEL.get(),
                GTBlocks.CASING_STEEL_PIPE.get());
        check(helper, IndustrialCombustorProfile.TITANIUM, 3600, 1473, false, false,
                GTBlocks.CASING_TITANIUM_STABLE.get(), GTBlocks.FIREBOX_TITANIUM.get(),
                GTBlocks.CASING_TITANIUM_PIPE.get());
        check(helper, IndustrialCombustorProfile.TUNGSTENSTEEL, 7200, 1673, false, false,
                GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get(), GTBlocks.FIREBOX_TUNGSTENSTEEL.get(),
                GTBlocks.CASING_TUNGSTENSTEEL_PIPE.get());
        check(helper, IndustrialCombustorProfile.COMBUSTION, 3600, 1473, true, false,
                GTBlocks.CASING_TITANIUM_STABLE.get(), GTBlocks.FIREBOX_TITANIUM.get(),
                GTBlocks.CASING_TITANIUM_PIPE.get());
        check(helper, IndustrialCombustorProfile.EXTREME_COMBUSTION, 7200, 1673, true, true,
                GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get(), GTBlocks.FIREBOX_TUNGSTENSTEEL.get(),
                GTBlocks.CASING_TUNGSTENSTEEL_PIPE.get());

        helper.assertTrue(IndustrialCombustorProfile.BRONZE.intake() != null &&
                        IndustrialCombustorProfile.EXTREME_COMBUSTION.intake() != null,
                "Every profile must expose a real intake block");
        helper.assertTrue(IndustrialCombustorProfile.COMBUSTION.intake() ==
                        GTBlocks.CASING_ENGINE_INTAKE.get(),
                "The normal combustion shell must use the normal engine intake, found " +
                        IndustrialCombustorProfile.COMBUSTION.intake());
        helper.assertTrue(IndustrialCombustorProfile.EXTREME_COMBUSTION.intake() ==
                        GTBlocks.CASING_EXTREME_ENGINE_INTAKE.get(),
                "The extreme combustion shell must use the extreme engine intake, found " +
                        IndustrialCombustorProfile.EXTREME_COMBUSTION.intake());

        // Every powered profile definition must resolve and expose the four sourcing crafts only
        // on the large family (the two combustion controllers are unsourced in 1.9).
        for (IndustrialCombustorProfile profile : expectedOrder) {
            IndustrialCombustorTestRig.definition(helper, profile);
        }
        helper.succeed();
    }

    private static void check(GameTestHelper helper, IndustrialCombustorProfile profile,
                              int heatPerTick, int maxTemperature, boolean fuelEngine, boolean extreme,
                              net.minecraft.world.level.block.Block casing,
                              net.minecraft.world.level.block.Block firebox,
                              net.minecraft.world.level.block.Block pipe) {
        helper.assertTrue(profile.heatPerTick() == heatPerTick,
                profile + " heatPerTick must be " + heatPerTick + ", found " + profile.heatPerTick());
        helper.assertTrue(profile.maxTemperature() == maxTemperature,
                profile + " maxTemperature must be " + maxTemperature + ", found " +
                        profile.maxTemperature());
        helper.assertTrue(profile.fuelEngine() == fuelEngine,
                profile + " fuelEngine must be " + fuelEngine);
        helper.assertTrue(profile.extreme() == extreme,
                profile + " extreme must be " + extreme);
        helper.assertTrue(profile.casing() == casing,
                profile + " casing must be " + casing + ", found " + profile.casing());
        helper.assertTrue(profile.firebox() == firebox,
                profile + " firebox must be " + firebox + ", found " + profile.firebox());
        helper.assertTrue(profile.pipe() == pipe,
                profile + " pipe must be " + pipe + ", found " + profile.pipe());
        // Source integer formulas, not rounded percentages.
        for (int ticks : new int[] { 0, 1, 7, 20, 200, 1000 }) {
            int expected = switch (profile) {
                case BRONZE -> ticks * 2;
                case STEEL -> ticks * 150 / 100;
                case TITANIUM, COMBUSTION -> ticks * 120 / 100;
                case TUNGSTENSTEEL, EXTREME_COMBUSTION -> ticks;
            };
            helper.assertTrue(profile.runtimeBoost(ticks) == expected,
                    profile + ".runtimeBoost(" + ticks + ") must be " + expected + ", found " +
                            profile.runtimeBoost(ticks));
        }
    }

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 400)
    public static void wrongFireboxNeverFormsAndABrokenShellInvalidates(GameTestHelper helper) {
        // Wrong-firebox variant: a huge block of casing where the 1.9 pattern requires firebox.
        BlockPos brokenLarge = new BlockPos(2, 3, 8);
        var broken = IndustrialCombustorTestRig.buildLarge(helper, IndustrialCombustorProfile.BRONZE,
                brokenLarge, List.of(IndustrialCombustorTestRig.LARGE_HEAT),
                List.of(IndustrialCombustorTestRig.LARGE_FLUID_A),
                List.of(IndustrialCombustorTestRig.LARGE_ITEM_A),
                GTBlocks.CASING_BRONZE_BRICKS.get());
        // Correct shell that will have one casing removed and restored.
        BlockPos correctLarge = new BlockPos(10, 3, 8);
        var correct = IndustrialCombustorTestRig.buildLarge(helper, IndustrialCombustorProfile.STEEL,
                correctLarge);
        // Wrong-casing combustion variant: titanium casing replaced by bronze bricks.
        BlockPos brokenCombustion = new BlockPos(28, 3, 8);
        var brokenEngine = IndustrialCombustorTestRig.buildCombustion(helper,
                IndustrialCombustorProfile.COMBUSTION, brokenCombustion,
                List.of(IndustrialCombustorTestRig.COMBUSTION_HEAT),
                List.of(IndustrialCombustorTestRig.COMBUSTION_FLUID_A),
                IndustrialCombustorTestRig.COMBUSTION_MUFFLERS,
                GTBlocks.CASING_BRONZE_BRICKS.get());

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(correct.machine().isFormed(),
                        "Waiting for the correct steel shell before probing the broken variants; " +
                                correct.describe()))
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertFalse(broken.machine().checkPatternWithLock(),
                            "A large combustor with casing where the firebox belongs must not form; " +
                                    broken.describe());
                    helper.assertFalse(brokenEngine.machine().checkPatternWithLock(),
                            "A combustion shell with the wrong casing must not form; " +
                                    brokenEngine.describe());
                    helper.assertTrue(correct.machine().isFormed(),
                            "The correct steel shell must form; " + correct.describe());
                })
                .thenExecute(() -> {
                    // Real shell break: one deterministic casing cell of the formed shell.
                    helper.setBlock(correctLarge.offset(3, 0, 2),
                            net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                })
                .thenWaitUntil(() -> helper.assertTrue(!correct.machine().isFormed(),
                        "Breaking a real casing cell must invalidate the controller; " + correct.describe()))
                .thenExecute(() -> {
                    var machine = correct.machine();
                    long heatBefore = correct.totalHeatStored();
                    helper.assertTrue(!machine.checkPatternWithLock(),
                            "The broken controller must report an invalid pattern; " + correct.describe());
                    helper.assertTrue(heatBefore == 0,
                            "An invalid controller must not create heat; " + correct.describe());
                })
                .thenExecute(() -> helper.setBlock(correctLarge.offset(3, 0, 2),
                        IndustrialCombustorProfile.STEEL.casing().defaultBlockState()))
                .thenWaitUntil(() -> helper.assertTrue(correct.machine().isFormed(),
                        "Restoring the casing must reform the shell; " + correct.describe()))
                .thenExecute(() -> helper.assertTrue(correct.machine().checkPatternWithLock(),
                        "The restored shell must keep a valid pattern; " + correct.describe()))
                .thenSucceed();
    }
}
