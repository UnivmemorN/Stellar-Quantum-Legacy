package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.config.ConfigHolder;

import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.HeatSteamBoilerMachine;
import dev.stellarquantum.steam.gametest.HeatSteamBoilerTestRig.BoilerRig;
import dev.stellarquantum.steam.heat.DelayedExplosionWarning;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static dev.stellarquantum.steam.gametest.HeatSteamBoilerTestRig.DEFAULT_CONTROLLER;
import static dev.stellarquantum.steam.gametest.HeatSteamBoilerTestRig.DEFAULT_OUTPUT_EAST;

/**
 * Identity-level acceptance of the 1.9 {@code MultiblockControllerBase.explodeMultiblock} dry
 * failure of the heat steam boiler.
 *
 * <p>The 1.9 source copied every registered part out of the controller, removed it from the
 * multiblock, and called {@code doExplosion} on the part and then on the controller. Each block
 * entity therefore owned its own 40 game-tick countdown. This fixture proves that observable law
 * against the real production path (a real formed boiler, a real one-mB startup, a real generation
 * tick that demands process water with empty input hatches) rather than against a helper:</p>
 *
 * <ul>
 *     <li><b>terrain on</b>: every registered target is warned; every still-living original block
 *     produces its own explosion at its own center. A target that an earlier blast already removed
 *     must not be forced to explode again, so the assertions are deliberately conditional on the
 *     target still being alive at its own expiry.</li>
 *     <li><b>controller removed before expiry</b>: the controller's own countdown ends with it,
 *     but the parts that are still in the world finish their independent countdowns. Replacing one
 *     warned part with a different block must not let the old part identity explode the
 *     replacement, and the removed controller's old countdown must not explode its old position.</li>
 * </ul>
 *
 * <p>The blast strength is kept intentionally small and controlled: a low internal temperature just
 * above boiling ({@value #LOW_INTERNAL_TEMPERATURE} K) over a very hot UV heat hatch
 * ({@code (UV tier + 1) * 200 + 273} K) still creates a real process-water demand but yields the
 * source strength {@code internal / bank * 8}, not the 8 of the 873 K fixture. The terrain-on batch
 * keeps terrain destruction enabled; it is never replaced by the terrain-off setting.</p>
 *
 * <p>Global side effects (the explosion listener and
 * {@link ConfigHolder.MachineConfigs#doesExplosionDamagesTerrain}) are isolated per batch:
 * {@code @BeforeBatch} installs them and {@code @AfterBatch} releases them even when a test fails,
 * so a failure can never leak a listener or the wrong terrain setting into another batch.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeatBoilerExplosionIdentityTest {

    /** First internal temperature that really generates steam and therefore demands water. */
    private static final int LOW_INTERNAL_TEMPERATURE = 374;
    /** Default 3x3x3 blueprint: four registered parts (heat, water and two fluid outputs). */
    private static final int REGISTERED_PARTS = 4;
    /** One controller plus every registered part. */
    private static final int WARNED_TARGETS = 1 + REGISTERED_PARTS;
    /** Blast centers are block centers; distinct targets are at least one block apart. */
    private static final double BLAST_MATCH_RADIUS = 0.75D;

    private static final String TERRAIN_ON_BATCH = "heat_boiler_explosion_identity_terrain_on";
    private static final String CONTROLLER_REMOVED_BATCH =
            "heat_boiler_explosion_identity_controller_removed";

    private static boolean terrainOnOriginal = true;
    private static TestExplosionProbe terrainOnProbe;

    private static boolean controllerRemovedOriginal = true;
    private static TestExplosionProbe controllerRemovedProbe;

    private HeatBoilerExplosionIdentityTest() {}

    // ---------------------------------------------------------------------------------------------
    // Batch-scoped global settings and listener
    // ---------------------------------------------------------------------------------------------

    @BeforeBatch(batch = TERRAIN_ON_BATCH)
    public static void installTerrainOnBatch(ServerLevel level) {
        terrainOnOriginal = ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain;
        ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain = true;
        terrainOnProbe = new TestExplosionProbe(level);
        terrainOnProbe.install();
    }

    @AfterBatch(batch = TERRAIN_ON_BATCH)
    public static void releaseTerrainOnBatch(ServerLevel level) {
        if (terrainOnProbe != null) {
            terrainOnProbe.uninstall();
            terrainOnProbe = null;
        }
        ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain = terrainOnOriginal;
    }

    @BeforeBatch(batch = CONTROLLER_REMOVED_BATCH)
    public static void installControllerRemovedBatch(ServerLevel level) {
        controllerRemovedOriginal = ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain;
        ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain = false;
        controllerRemovedProbe = new TestExplosionProbe(level);
        controllerRemovedProbe.install();
    }

    @AfterBatch(batch = CONTROLLER_REMOVED_BATCH)
    public static void releaseControllerRemovedBatch(ServerLevel level) {
        if (controllerRemovedProbe != null) {
            controllerRemovedProbe.uninstall();
            controllerRemovedProbe = null;
        }
        ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain = controllerRemovedOriginal;
    }

    // ---------------------------------------------------------------------------------------------
    // 1. Terrain on: every target warned, every still-living target blows at its own center
    // ---------------------------------------------------------------------------------------------

    /**
     * Real terrain-on dry failure with the smallest controllable source strength. The one-mB
     * startup is really drained first, then the first working tick really demands process water
     * while every input hatch is empty. All five registered targets (controller plus four parts)
     * are warned. At expiry every target still alive fires its own center; a target already removed
     * by an earlier blast is accepted as gone and is never required to explode a second time.
     */
    @GameTest(template = CoalTestRig.WORKSHOP, batch = TERRAIN_ON_BATCH, timeoutTicks = 600)
    public static void terrainOnWarnsEveryTargetAndOnlyLivingTargetsProduceTheirOwnBlast(
            GameTestHelper helper) {
        BlockPos origin = new BlockPos(12, 3, 12);
        BoilerRig rig = HeatSteamBoilerTestRig.placeDefault(helper, origin, GTValues.UV);
        TestExplosionProbe probe = terrainOnProbe;
        helper.assertTrue(probe != null,
                "The terrain-on batch must install the explosion probe before the test");
        helper.assertTrue(ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain,
                "The terrain-on identity batch must really run with terrain destruction enabled");

        int bankTemperature = HeatHatchMachine.maxTemperatureForTier(GTValues.UV);
        float expectedStrength = (LOW_INTERNAL_TEMPERATURE / (float) bankTemperature) * 8.0F;

        List<MetaMachine> targets = new ArrayList<>();
        List<BlockPos> targetPositions = new ArrayList<>();
        long[] warningStart = { -1L };
        long[] expiry = { -1L };

        GameTestSequence sequence = helper.startSequence();
        sequence.thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                "Waiting for the terrain-on boiler identity fixture; " + rig.describe()));
        sequence.thenExecute(() -> {
            helper.assertTrue(bankTemperature > 373,
                    "The UV heat hatch must be hotter than boiling, found " + bankTemperature +
                            " K");
            // A real one-mB startup leaves the boiler dry but starts the paid 100-tick cycle.
            // The bank is hot but empty, so the started cycle waits at progress 1 without
            // warming or advancing; the next step supplies the real HU budget and the low
            // internal temperature that creates the process-water demand.
            rig.fillWater(1);
            rig.fixtureHeat(0L, bankTemperature);
        });
        sequence.thenWaitUntil(() -> helper.assertTrue(rig.machine().getStartedCycles() == 1,
                "Waiting for the one-mB startup that leaves the boiler dry; " + rig.describe()));
        sequence.thenExecute(() -> {
            HeatSteamBoilerMachine machine = rig.machine();
            helper.assertTrue(machine.getProgressTime() == 1 && machine.getWaterCredit() == 0 &&
                            machine.getRatedSteam() > 0 &&
                            machine.getTotalStartupWater() == 1L &&
                            machine.getTotalProcessWater() == 0L,
                    "The dry fixture must have really started the paid cycle (progress 1, zero " +
                            "water credit, a positive latched rate, one real startup mB and no " +
                            "process water), found progress " + machine.getProgressTime() +
                            " credit " + machine.getWaterCredit() + " rated " +
                            machine.getRatedSteam() + " startup " +
                            machine.getTotalStartupWater() + " process " +
                            machine.getTotalProcessWater() + "; " + rig.describe());
            helper.assertTrue(rig.waterAmount() == 0,
                    "The one startup mB must leave the boiler with no process water, found " +
                            rig.waterAmount() + " mB; " + rig.describe());
            // Low internal temperature over a very hot bank: a real generation tick will demand
            // water, but the source strength stays small instead of the 873 K fixture's 8.
            rig.setInternalTemperature(LOW_INTERNAL_TEMPERATURE);
            rig.fixtureHeat(4096L, bankTemperature);
            helper.assertTrue(machine.getHeatStored() == 4096L &&
                            machine.getTemperature() == bankTemperature,
                    "The dry fixture must hold the real 4096 HU bank at " + bankTemperature +
                            " K, found " + machine.getHeatStored() + " HU / " +
                            machine.getTemperature() + " K; " + rig.describe());

            targets.clear();
            targetPositions.clear();
            // Source order: the controller copy plus every part registered at warning time.
            targets.add(machine);
            targetPositions.add(machine.getPos().immutable());
            for (IMultiPart part : machine.getParts()) {
                MetaMachine partMachine = part.self();
                helper.assertTrue(partMachine != null,
                        "Every registered boiler part must have a real machine; " + rig.describe());
                targets.add(partMachine);
                targetPositions.add(partMachine.getPos().immutable());
            }
            helper.assertTrue(targetPositions.size() == WARNED_TARGETS,
                    "The default blueprint must register the controller plus " + REGISTERED_PARTS +
                            " parts as warned targets, found " + targetPositions.size() + "; " +
                            rig.describe());
        });
        sequence.thenWaitUntil(() -> helper.assertTrue(rig.machine().isDryWarningActive(),
                "Waiting for the real empty-input process-water tick to warn the controller; " +
                        rig.describe()));
        sequence.thenExecute(() -> {
            HeatSteamBoilerMachine machine = rig.machine();
            warningStart[0] = machine.getDryWarningStartedGameTime();
            expiry[0] = warningStart[0] + DelayedExplosionWarning.WARNING_TICKS;
            helper.assertTrue(warningStart[0] > 0L,
                    "The dry warning must record its start game time; " + rig.describe());
            helper.assertTrue(Math.abs(machine.getDryWarningPower() - expectedStrength) <= 1.0E-3F,
                    "The low internal / high bank fixture must keep the small source strength " +
                            expectedStrength + " (" + LOW_INTERNAL_TEMPERATURE + " K / " +
                            bankTemperature + " K * 8), found " + machine.getDryWarningPower() +
                            "; " + rig.describe());
            helper.assertTrue(machine.getActivePartDryWarnings() == REGISTERED_PARTS,
                    "Every one of the " + REGISTERED_PARTS + " registered parts must get its own " +
                            "warning, found " + machine.getActivePartDryWarnings() + " active; " +
                            rig.describe());
            for (int index = 1; index < targets.size(); index++) {
                MetaMachine partMachine = targets.get(index);
                int remaining = machine.getPartDryWarningTicksRemaining(partMachine);
                helper.assertTrue(remaining >= 39 && remaining <= 40,
                        "Each part warning must start at 40 game ticks (39 if the audit observes " +
                                "one tick late), found " + remaining + " for " +
                                targetPositions.get(index) + "; " + rig.describe());
                helper.assertTrue(MetaMachine.getMachine(helper.getLevel(),
                                targetPositions.get(index)) == partMachine,
                        "The warned part must still exist at " + targetPositions.get(index) +
                                "; " + rig.describe());
            }
            helper.assertTrue(MetaMachine.getMachine(helper.getLevel(),
                            targetPositions.get(0)) == machine,
                    "The warned controller must still exist at " + targetPositions.get(0) +
                            "; " + rig.describe());
            helper.assertTrue(probe.total() == 0,
                    "No target may explode when the warning starts; " + probe.summary());
        });
        sequence.thenWaitUntil(() -> helper.assertTrue(
                helper.getLevel().getGameTime() >= warningStart[0] + 39L,
                "Waiting for the 39th game tick of the terrain-on identity warning; gameTime=" +
                        helper.getLevel().getGameTime() + " " + probe.summary()));
        sequence.thenExecute(() -> {
            helper.assertTrue(probe.total() == 0,
                    "No target may explode before the 40th game tick; " + probe.summary());
            for (int index = 0; index < targets.size(); index++) {
                helper.assertTrue(MetaMachine.getMachine(helper.getLevel(),
                                targetPositions.get(index)) == targets.get(index),
                        "Every warned target must still be alive at t+39 at " +
                                targetPositions.get(index) + "; " + probe.summary());
            }
        });
        // Wait until the whole expiry tick is over: the GameTest sequence may look before or
        // after the block-entity ticks that explode/cancel the targets, and only a settled tick
        // shows which still-living target really produced its own center. The recorded event
        // times below still prove every blast happened at exactly t+40.
        sequence.thenWaitUntil(() -> helper.assertTrue(
                helper.getLevel().getGameTime() >= expiry[0] + 5L,
                "Waiting for the settled 40th game tick of the terrain-on identity warning; " +
                        "gameTime=" + helper.getLevel().getGameTime() + " " + probe.summary()));
        sequence.thenExecute(() -> {
            int total = probe.total();
            helper.assertTrue(total >= 1 && total <= targets.size(),
                    "The terrain-on group must produce at least one and at most one blast per " +
                            "warned target, found " + total + "; " + probe.summary());

            Set<BlockPos> explodedTargets = new HashSet<>();
            for (TestExplosionProbe.Blast blast : probe.blasts()) {
                int matches = countTargetMatches(blast.center(), targetPositions);
                helper.assertTrue(matches == 1,
                        "Every recorded blast must belong to exactly one warned original target, " +
                                "found " + matches + " for " + blast.center() + "; " +
                                probe.summary());
                BlockPos target = matchingTarget(blast.center(), targetPositions);
                helper.assertTrue(explodedTargets.add(target),
                        "A warned target must never be force-exploded twice, duplicated " + target +
                                "; " + probe.summary());
                helper.assertTrue(blast.gameTime() - warningStart[0] ==
                                DelayedExplosionWarning.WARNING_TICKS,
                        "Every real target blast must happen exactly 40 game ticks after the " +
                                "warning start " + warningStart[0] + "; " + probe.summary());
                if (blast.hasStrength()) {
                    helper.assertTrue(Math.abs(blast.strength() - expectedStrength) <= 1.0E-3F,
                            "Every real target blast must keep the small source strength " +
                                    expectedStrength + ", found " + blast.strength() + "; " +
                                    probe.summary());
                }
            }

            for (int index = 0; index < targets.size(); index++) {
                BlockPos position = targetPositions.get(index);
                int ownBlasts = probe.countNear(position, BLAST_MATCH_RADIUS);
                helper.assertTrue(ownBlasts <= 1,
                        "At most one blast may be centered on a warned target at " + position +
                                ", found " + ownBlasts + "; " + probe.summary());
                // The production warning removes the block at its own warning time. A target
                // already removed by an earlier blast is also gone, but it must not have been
                // forced to explode again: the conditional below never requires a blast there.
                helper.assertTrue(helper.getLevel().getBlockState(position).isAir(),
                        "Every warned target must leave the world, either through its own blast or " +
                                "through an earlier blast that already removed it; target " +
                                position + " still exists; " + probe.summary());
                helper.assertTrue(MetaMachine.getMachine(helper.getLevel(), position) == null,
                        "Every warned target machine must be gone at " + position + "; " +
                                probe.summary());
                if (ownBlasts == 1) {
                    helper.assertTrue(explodedTargets.contains(position),
                            "The blast centered on " + position + " must be recorded as that " +
                                    "target's own blast; " + probe.summary());
                }
            }
        });
        sequence.thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // 2. Controller removed before expiry, one warned part replaced: the parts still finish
    // ---------------------------------------------------------------------------------------------

    /**
     * The 1.9 parts were warned individually, so removing the controller during the countdown must
     * not cancel them. This case removes the controller and replaces one already-warned part with
     * a different block before t+39. With terrain damage disabled (so the first part blast cannot
     * destroy the other parts and the replacement block) the three remaining original parts must
     * each explode at t+40; neither the removed controller position nor the replacement position
     * may receive an explosion from the old target identities.
     */
    @GameTest(template = CoalTestRig.WORKSHOP, batch = CONTROLLER_REMOVED_BATCH,
            timeoutTicks = 600)
    public static void removedControllerAndReplacedPartKeepTheOtherPartCountdowns(
            GameTestHelper helper) {
        BlockPos origin = new BlockPos(12, 3, 12);
        BoilerRig rig = HeatSteamBoilerTestRig.placeDefault(helper, origin, GTValues.UV);
        TestExplosionProbe probe = controllerRemovedProbe;
        helper.assertTrue(probe != null,
                "The controller-removed batch must install the explosion probe before the test");
        helper.assertFalse(ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain,
                "This deterministic countdown case runs with terrain damage disabled so all " +
                        "remaining original parts can finish their own countdown");

        int bankTemperature = HeatHatchMachine.maxTemperatureForTier(GTValues.UV);
        float expectedStrength = (LOW_INTERNAL_TEMPERATURE / (float) bankTemperature) * 8.0F;
        BlockPos controllerRelative = origin.offset(DEFAULT_CONTROLLER);
        BlockPos replacedRelative = origin.offset(DEFAULT_OUTPUT_EAST);

        List<MetaMachine> remainingPartMachines = new ArrayList<>();
        List<BlockPos> remainingPartPositions = new ArrayList<>();
        BlockPos[] controllerPosition = { null };
        BlockPos[] replacedPosition = { null };
        long[] warningStart = { -1L };
        long[] expiry = { -1L };

        GameTestSequence sequence = helper.startSequence();
        sequence.thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                "Waiting for the controller-removed boiler identity fixture; " + rig.describe()));
        sequence.thenExecute(() -> {
            controllerPosition[0] = helper.absolutePos(controllerRelative).immutable();
            replacedPosition[0] = helper.absolutePos(replacedRelative).immutable();
            // Real one-mB startup with a hot but empty bank: the cycle waits at progress 1 until
            // the next step supplies the real budget. Then the first working tick really demands
            // process water from the empty input hatches.
            rig.fillWater(1);
            rig.fixtureHeat(0L, bankTemperature);
        });
        sequence.thenWaitUntil(() -> helper.assertTrue(rig.machine().getStartedCycles() == 1,
                "Waiting for the one-mB startup that leaves the boiler dry; " + rig.describe()));
        sequence.thenExecute(() -> {
            HeatSteamBoilerMachine machine = rig.machine();
            helper.assertTrue(machine.getProgressTime() == 1 && machine.getWaterCredit() == 0 &&
                            machine.getRatedSteam() > 0 &&
                            machine.getTotalStartupWater() == 1L &&
                            machine.getTotalProcessWater() == 0L,
                    "The controller-removed fixture must really start the paid cycle; " +
                            rig.describe());
            helper.assertTrue(rig.waterAmount() == 0,
                    "The one startup mB must leave the boiler with no process water, found " +
                            rig.waterAmount() + " mB; " + rig.describe());
            rig.setInternalTemperature(LOW_INTERNAL_TEMPERATURE);
            rig.fixtureHeat(4096L, bankTemperature);

            remainingPartMachines.clear();
            remainingPartPositions.clear();
            int registeredParts = 0;
            for (IMultiPart part : machine.getParts()) {
                MetaMachine partMachine = part.self();
                helper.assertTrue(partMachine != null,
                        "Every registered boiler part must have a real machine; " + rig.describe());
                registeredParts++;
                BlockPos partPosition = partMachine.getPos().immutable();
                if (!partPosition.equals(replacedPosition[0])) {
                    remainingPartMachines.add(partMachine);
                    remainingPartPositions.add(partPosition);
                }
            }
            helper.assertTrue(registeredParts == REGISTERED_PARTS,
                    "The default blueprint must register " + REGISTERED_PARTS + " parts, found " +
                            registeredParts + "; " + rig.describe());
            helper.assertTrue(remainingPartPositions.size() == REGISTERED_PARTS - 1,
                    "Exactly one warned part will be replaced, leaving " +
                            (REGISTERED_PARTS - 1) + " original parts, found " +
                            remainingPartPositions.size() + "; " + rig.describe());
        });
        sequence.thenWaitUntil(() -> helper.assertTrue(rig.machine().isDryWarningActive(),
                "Waiting for the real empty-input process-water tick to warn every target; " +
                        rig.describe()));
        sequence.thenExecute(() -> {
            HeatSteamBoilerMachine machine = rig.machine();
            warningStart[0] = machine.getDryWarningStartedGameTime();
            expiry[0] = warningStart[0] + DelayedExplosionWarning.WARNING_TICKS;
            helper.assertTrue(warningStart[0] > 0L,
                    "The dry warning must record its start game time; " + rig.describe());
            helper.assertTrue(helper.getLevel().getGameTime() < warningStart[0] + 39L,
                    "The controller must be removed well before t+39, at gameTime " +
                            helper.getLevel().getGameTime() + " for warning start " +
                            warningStart[0]);
            helper.assertTrue(machine.getActivePartDryWarnings() == REGISTERED_PARTS,
                    "All " + REGISTERED_PARTS + " parts must have their own warning before the " +
                            "controller is removed, found " +
                            machine.getActivePartDryWarnings() + " active; " + rig.describe());
            for (int index = 0; index < remainingPartMachines.size(); index++) {
                int remaining = machine.getPartDryWarningTicksRemaining(
                        remainingPartMachines.get(index));
                helper.assertTrue(remaining >= 39 && remaining <= 40,
                        "Each surviving part must start with its own 40-tick countdown, found " +
                                remaining + " for " + remainingPartPositions.get(index) + "; " +
                                rig.describe());
            }
            helper.assertTrue(probe.total() == 0,
                    "No target may explode when the warning starts; " + probe.summary());

            // Remove the controller while every countdown is independent, then replace one of the
            // already-warned part blocks with a different block. The old part identity must stay
            // dead; the remaining parts must keep their own subscriptions.
            helper.setBlock(controllerRelative, Blocks.AIR);
            helper.setBlock(replacedRelative, Blocks.DIRT);
            helper.assertTrue(helper.getBlockState(controllerRelative).isAir(),
                    "The controller must really be removed at " + controllerRelative);
            helper.assertTrue(helper.getBlockState(replacedRelative).is(Blocks.DIRT),
                    "The warned output part must really be replaced by a different block at " +
                            replacedRelative);
            helper.assertTrue(MetaMachine.getMachine(helper.getLevel(), controllerPosition[0]) ==
                            null,
                    "The removed controller machine must be gone at " + controllerPosition[0]);
            helper.assertTrue(MetaMachine.getMachine(helper.getLevel(), replacedPosition[0]) == null,
                    "The replaced part machine must be gone at " + replacedPosition[0]);
        });
        sequence.thenWaitUntil(() -> helper.assertTrue(
                helper.getLevel().getGameTime() >= warningStart[0] + 20L,
                "Waiting for the mid-countdown check after the controller removal; gameTime=" +
                        helper.getLevel().getGameTime() + " " + probe.summary()));
        sequence.thenExecute(() -> {
            helper.assertTrue(probe.total() == 0,
                    "No surviving part may explode before its own 40th tick, even though the " +
                            "controller is gone; " + probe.summary());
            for (int index = 0; index < remainingPartMachines.size(); index++) {
                helper.assertTrue(MetaMachine.getMachine(helper.getLevel(),
                                remainingPartPositions.get(index)) ==
                                remainingPartMachines.get(index),
                        "The surviving warned part at " + remainingPartPositions.get(index) +
                                " must still be in the world after its controller was removed; " +
                                probe.summary());
            }
            helper.assertTrue(probe.countNear(controllerPosition[0], BLAST_MATCH_RADIUS) == 0,
                    "The removed controller must not explode from an old target; " +
                            probe.summary());
            helper.assertTrue(probe.countNear(replacedPosition[0], BLAST_MATCH_RADIUS) == 0,
                    "The replacement block must not explode from the old part target; " +
                            probe.summary());
        });
        // Wait until the whole expiry tick is over, so any wrongly resurrected old warning would
        // also have been recorded before the exact count is asserted.
        sequence.thenWaitUntil(() -> helper.assertTrue(
                helper.getLevel().getGameTime() >= expiry[0] + 5L,
                "Waiting for the settled 40th game tick after the controller removal; gameTime=" +
                        helper.getLevel().getGameTime() + " " + probe.summary()));
        sequence.thenExecute(() -> {
            helper.assertTrue(probe.total() == REGISTERED_PARTS - 1,
                    "The " + (REGISTERED_PARTS - 1) + " original parts that are still in the " +
                            "world must each explode at their own t+40, found " + probe.total() +
                            " blast(s); " + probe.summary());
            helper.assertTrue(probe.distinctCenters(BLAST_MATCH_RADIUS) == REGISTERED_PARTS - 1,
                    "Every surviving part blast must have its own distinct center; " +
                            probe.summary());
            for (TestExplosionProbe.Blast blast : probe.blasts()) {
                helper.assertTrue(blast.gameTime() - warningStart[0] ==
                                DelayedExplosionWarning.WARNING_TICKS,
                        "Every surviving part blast must happen exactly 40 game ticks after the " +
                                "warning start " + warningStart[0] + "; " + probe.summary());
                if (blast.hasStrength()) {
                    helper.assertTrue(Math.abs(blast.strength() - expectedStrength) <= 1.0E-3F,
                            "Every surviving part blast must keep the small source strength " +
                                    expectedStrength + ", found " + blast.strength() + "; " +
                                    probe.summary());
                }
            }
            for (int index = 0; index < remainingPartMachines.size(); index++) {
                BlockPos position = remainingPartPositions.get(index);
                helper.assertTrue(probe.countNear(position, BLAST_MATCH_RADIUS) == 1,
                        "Exactly one blast must be centered on the surviving original part at " +
                                position + "; " + probe.summary());
                helper.assertTrue(helper.getLevel().getBlockState(position).isAir(),
                        "The surviving original part block must be removed by its own blast at " +
                                position);
                helper.assertTrue(MetaMachine.getMachine(helper.getLevel(), position) == null,
                        "The surviving original part machine must be gone at " + position);
            }
            helper.assertTrue(probe.countNear(controllerPosition[0], BLAST_MATCH_RADIUS) == 0,
                    "The removed controller position must not receive a blast from its old " +
                            "countdown; " + probe.summary());
            helper.assertTrue(helper.getLevel().getBlockState(controllerPosition[0]).isAir(),
                    "The removed controller position must stay empty; " + probe.summary());
            helper.assertTrue(probe.countNear(replacedPosition[0], BLAST_MATCH_RADIUS) == 0,
                    "The replaced part position must not receive a blast from the old part " +
                            "identity; " + probe.summary());
            helper.assertTrue(helper.getLevel().getBlockState(replacedPosition[0]).is(Blocks.DIRT),
                    "The different replacement block must survive the old part countdown at " +
                            replacedPosition[0] + "; " + probe.summary());
        });
        sequence.thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------------

    private static int countTargetMatches(Vec3 center, List<BlockPos> positions) {
        int matches = 0;
        for (BlockPos position : positions) {
            if (center.distanceToSqr(Vec3.atCenterOf(position)) <=
                    BLAST_MATCH_RADIUS * BLAST_MATCH_RADIUS) {
                matches++;
            }
        }
        return matches;
    }

    private static BlockPos matchingTarget(Vec3 center, List<BlockPos> positions) {
        for (BlockPos position : positions) {
            if (center.distanceToSqr(Vec3.atCenterOf(position)) <=
                    BLAST_MATCH_RADIUS * BLAST_MATCH_RADIUS) {
                return position;
            }
        }
        return BlockPos.ZERO;
    }
}
