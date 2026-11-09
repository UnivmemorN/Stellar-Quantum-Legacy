package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import dev.stellarquantum.steam.SteamSolarBoilerMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Acceptance of the fbf2938 save migration of the solar steam boiler.
 *
 * <p>The previous modern-mod version (fbf2938) persisted {@code progress} (the already-paid working
 * tick of the current cycle) and {@code waterCarry} as a 0..159 <strong>debt</strong> (steam
 * generated but not paid for yet);
 * it had no {@code ratedSteam}, {@code waterCredit}, {@code steamVented} or
 * {@code lastTickVentedSteam}. The qualified state must read such a save without refunding or
 * double-charging it, store its own plain 0..159 credit in a new {@code waterCredit} field and
 * still expose it through {@link SteamSolarBoilerMachine#getWaterCarry()}.</p>
 *
 * <p>The fixture is the real block-entity save: a real formed 5x5 controller is saved with full
 * metadata, the machine-persisted compound is located inside that real tag and only its persisted
 * values are rewritten to the old shape. No live machine field is injected. The fixture is loaded
 * paused, gets clear daylight and water, and is resumed; the first real 2 mB working tick must
 * then settle the old 159 mB debt and the 2 new mB with exactly two whole process-water units
 * (159 = 2 * 160 - 161), never another startup unit. A new-format save taken at that instant is
 * reloaded before its next working tick and must not migrate or charge again.</p>
 *
 * <p>Each weather-sensitive test owns a batch: vanilla runs all tests of a batch concurrently in
 * one level, so a forced global weather window may never be shared.</p>
 */
@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class SolarBoilerMigrationTest {
    private static final String TEMPLATE = "utility_void_17";
    private static final Direction FRONT = Direction.NORTH;
    private static final BlockPos INPUT_HATCH = new BlockPos(9, 1, 1);
    private static final int WATER_FIXTURE = 4000;
    /** A 5x5 solar field: (5-2)*(5-2)*10 = 90 mB/t at full throttle. */
    private static final int FIELD_RATE = 90;
    /** Old paid working tick, 1..100; the legacy save must keep it exactly. */
    private static final int LEGACY_PROGRESS = 40;
    /** Heat whose working tick makes 90 * 320 / 10000 = 2 mB of steam (up to 48 idle ticks). */
    private static final int LEGACY_HEAT = 320;
    /** Old {@code waterCarry} debt: 159 mB generated without any process water. */
    private static final int LEGACY_DEBT = 159;
    private static final long LEGACY_PRODUCED = 159L;
    /** The one startup mB of the already started cycle, the only old water ledger entry. */
    private static final long LEGACY_WATER = 1L;
    private static final int LEGACY_CYCLES = 1;

    @GameTest(template = TEMPLATE, batch = "solar_boiler_migration", timeoutTicks = 900)
    public static void convertsTheLegacyWaterCarryDebtAndSavesTheNewCredit(GameTestHelper helper) {
        ClimateTestRig.Snapshot[] climate = new ClimateTestRig.Snapshot[1];
        CompoundTag[] legacyTag = new CompoundTag[1];
        CompoundTag[] newTag = new CompoundTag[1];
        int[] newProgress = new int[1];

        helper.startSequence()
                .thenExecute(() -> climate[0] = ClimateTestRig.forceNoonAndClear(helper))
                .thenExecute(() -> UtilityTestRig.buildSolar(helper, FRONT, 5, 5, true))
                .thenIdle(2)
                .thenExecute(() -> {
                    // The real machine must be able to pay its startup mB before its persisted
                    // compound is saved and rewritten.
                    FluidHatchPartMachine input = UtilityTestRig.fluidHatch(helper, INPUT_HATCH);
                    helper.assertTrue(input.tank.fillInternal(
                                    new FluidStack(Fluids.WATER, WATER_FIXTURE), FluidAction.EXECUTE) == WATER_FIXTURE,
                            "The input hatch must accept the real fixture water");
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the 5x5 solar boiler"))
                .thenWaitUntil(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.checkPatternWithLock() && machine.getProgress() > 0,
                            "Waiting for the real machine to persist a paid cycle, progress " +
                                    machine.getProgress() + " pattern " + machine.checkPatternWithLock());
                })
                .thenExecute(() -> {
                    // Real GTM full save. Only the persisted machine compound is rewritten to the
                    // fbf2938 values; the live machine is never touched for the fixture.
                    CompoundTag full = saveFull(helper);
                    CompoundTag machineTag = machineCompound(helper, full);
                    helper.assertTrue(machineTag.contains("progress", Tag.TAG_INT) &&
                                    machineTag.contains("ratedSteam", Tag.TAG_INT) &&
                                    machineTag.contains("waterCredit", Tag.TAG_INT),
                            "The real save must keep progress/ratedSteam/waterCredit in one " +
                                    "machine compound before it is rewritten: " + full);
                    legacyTag[0] = toLegacySave(helper, machineTag, full);
                })
                .thenExecute(() -> reloadFromFullNbt(helper, legacyTag[0]))
                .thenWaitUntil(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    // isFormed() is persisted, so this also waits for the legacy migration and the
                    // native async part reattach to expose the restored paid cycle.
                    helper.assertTrue(machine.isFormed() &&
                                    machine.getProgress() == LEGACY_PROGRESS &&
                                    machine.getRatedSteam() == FIELD_RATE,
                            "Waiting for the legacy paid cycle / 90 mB/t reattach, formed " +
                                    machine.isFormed() + " progress " + machine.getProgress() +
                                    " rated " + machine.getRatedSteam());
                })
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.checkPatternWithLock(),
                            "The legacy save must keep the real 5x5 pattern");
                    helper.assertTrue(machine.getLength() == 5 && machine.getWidth() == 5,
                            "The legacy save must restore the 5x5 extent, found " +
                                    machine.getLength() + "x" + machine.getWidth());
                    helper.assertTrue(machine.getProgress() == LEGACY_PROGRESS,
                            "The legacy paid cycle must survive the load, progress " +
                                    LEGACY_PROGRESS + " -> " + machine.getProgress());
                    helper.assertTrue(machine.getRatedSteam() == FIELD_RATE,
                            "The legacy cycle must restore its 90 mB/t lock at full throttle, found " +
                                    machine.getRatedSteam() + " mB/t at throttle " + machine.getThrottle());
                    helper.assertTrue(machine.getThrottle() == SteamSolarBoilerMachine.MAX_THROTTLE,
                            "The legacy save must keep the full throttle, found " +
                                    machine.getThrottle());
                    helper.assertFalse(machine.isWorkingEnabled(),
                            "The legacy save must load in its paused state");
                    helper.assertTrue(machine.getCyclesStarted() == LEGACY_CYCLES,
                            "The legacy save must keep its one started cycle, found " +
                                    machine.getCyclesStarted());
                    helper.assertTrue(machine.getSteamProduced() == LEGACY_PRODUCED,
                            "The legacy save must keep its 159 mB of already generated steam, found " +
                                    machine.getSteamProduced());
                    helper.assertTrue(machine.getWaterConsumed() == LEGACY_WATER,
                            "The legacy save must keep its single startup mB, found " +
                                    machine.getWaterConsumed());
                })
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().isDay() && !helper.getLevel().isRaining(),
                            "The resume window must be clear daylight");
                    FluidHatchPartMachine input = UtilityTestRig.fluidHatch(helper, INPUT_HATCH);
                    helper.assertTrue(input.tank.fillInternal(
                                    new FluidStack(Fluids.WATER, WATER_FIXTURE), FluidAction.EXECUTE) == WATER_FIXTURE,
                            "The input hatch must accept " + WATER_FIXTURE + " mB of water");
                    UtilityTestRig.solar(helper).setWorkingEnabled(true);
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).getLastTickSteam() == 2,
                        "Waiting for the first 2 mB working tick of the migrated cycle, last " +
                                UtilityTestRig.solar(helper).getLastTickSteam() + " mB"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getLastTickSteam() == 2,
                            "The migrated 90 mB/t cycle at this heat must make 2 mB, found " +
                                    machine.getLastTickSteam());
                    helper.assertTrue(machine.getSteamProduced() == LEGACY_PRODUCED + 2,
                            "The migrated ledger must continue to 159 + 2 = 161 mB, found " +
                                    machine.getSteamProduced());
                    helper.assertTrue(machine.getWaterConsumed() == LEGACY_WATER + 2,
                            "The legacy 159 mB debt plus the 2 new mB must settle as exactly two " +
                                    "whole process-water units, consumed " + machine.getWaterConsumed() +
                                    " mB (expected 1 startup + 2 process)");
                    helper.assertTrue(machine.getCyclesStarted() == LEGACY_CYCLES,
                            "The migrated cycle must not be restarted or re-charge a startup mB, " +
                                    "cycles " + machine.getCyclesStarted());
                    helper.assertTrue(machine.getWaterCarry() == 159,
                            "The new credit must be 2 * 160 - 161 = 159, found " +
                                    machine.getWaterCarry());
                    helper.assertTrue(machine.getRatedSteam() == FIELD_RATE,
                            "The migrated cycle must keep its 90 mB/t lock, found " +
                                    machine.getRatedSteam());

                    newProgress[0] = machine.getProgress();
                    newTag[0] = saveFull(helper);
                    CompoundTag machineTag = machineCompound(helper, newTag[0]);
                    // The new save stores the credit in its own waterCredit field.
                    helper.assertTrue(machineTag.getInt("waterCredit") == machine.getWaterCarry(),
                            "The new save must store the new credit in waterCredit, stored " +
                                    machineTag.getInt("waterCredit") + " live " +
                                    machine.getWaterCarry() + ": " + machineTag);
                    helper.assertTrue(machineTag.getInt("progress") == newProgress[0],
                            "The new save must store the paid cycle progress " + newProgress[0] +
                                    ", found " + machineTag.getInt("progress"));
                    helper.assertTrue(machineTag.getInt("ratedSteam") == FIELD_RATE,
                            "The new save must store the latched " + FIELD_RATE + " mB/t, found " +
                                    machineTag.getInt("ratedSteam"));
                    helper.assertTrue(machineTag.getLong("steamProduced") == 161L,
                            "The new save must store the 161 mB total, found " +
                                    machineTag.getLong("steamProduced"));
                    helper.assertTrue(machineTag.getLong("waterConsumed") == 3L,
                            "The new save must store the 3 mB water total, found " +
                                    machineTag.getLong("waterConsumed"));
                    helper.assertTrue(machineTag.getInt("cyclesStarted") == LEGACY_CYCLES,
                            "The new save must store the unchanged one started cycle, found " +
                                    machineTag.getInt("cyclesStarted"));
                })
                .thenExecute(() -> {
                    // Re-save/reload before the next working tick: the new tag must restore the
                    // exact cumulative state and credit synchronously.
                    SteamSolarBoilerMachine restored = reloadFromFullNbt(helper, newTag[0]);
                    helper.assertTrue(restored.getSteamProduced() == 161,
                            "The new save must restore the 161 mB total before any tick, found " +
                                    restored.getSteamProduced());
                    helper.assertTrue(restored.getWaterConsumed() == 3,
                            "The new save must restore the 3 mB water total before any tick, found " +
                                    restored.getWaterConsumed());
                    helper.assertTrue(restored.getCyclesStarted() == LEGACY_CYCLES,
                            "The new save must restore the one started cycle before any tick, found " +
                                    restored.getCyclesStarted());
                    helper.assertTrue(restored.getWaterCarry() == 159,
                            "The new save must restore the 159 credit before any tick, found " +
                                    restored.getWaterCarry());
                    helper.assertTrue(restored.getProgress() == newProgress[0],
                            "The new save must restore progress " + newProgress[0] + " before any " +
                                    "tick, found " + restored.getProgress());
                    helper.assertTrue(restored.getRatedSteam() == FIELD_RATE,
                            "The new save must restore the 90 mB/t lock before any tick, found " +
                                    restored.getRatedSteam());
                })
                .thenWaitUntil(() -> helper.assertTrue(UtilityTestRig.solar(helper).isFormed(),
                        "Waiting for the new-format save boiler to reform"))
                .thenWaitUntil(() -> helper.assertTrue(
                        UtilityTestRig.solar(helper).getSteamProduced() == 163L,
                        "Waiting for the next 2 mB working tick after the new reload, total " +
                                UtilityTestRig.solar(helper).getSteamProduced() + " mB"))
                .thenExecute(() -> {
                    SteamSolarBoilerMachine machine = UtilityTestRig.solar(helper);
                    helper.assertTrue(machine.getSteamProduced() == 163,
                            "The reloaded new save must add exactly 2 mB to 161, found " +
                                    machine.getSteamProduced());
                    helper.assertTrue(machine.getWaterConsumed() == 3,
                            "The next 2 mB must be covered by the restored 159 credit, so no water " +
                                    "may be drained again, found " + machine.getWaterConsumed());
                    helper.assertTrue(machine.getCyclesStarted() == LEGACY_CYCLES,
                            "Reloading the new save must not re-migrate or restart a cycle, cycles " +
                                    machine.getCyclesStarted());
                    helper.assertTrue(machine.getWaterCarry() == 157,
                            "The restored credit must pay for the next 2 mB (159 - 2 = 157), found " +
                                    machine.getWaterCarry());
                    helper.assertTrue(machine.getLastTickSteam() == 2,
                            "The next working tick must still make 2 mB, found " +
                                    machine.getLastTickSteam());
                })
                .thenExecute(() -> ClimateTestRig.restore(helper, climate[0]))
                .thenSucceed();
    }

    /** Releases the forced batch weather even when the test fails before its success-tail restore. */
    @AfterBatch(batch = "solar_boiler_migration")
    public static void releaseMigrationClimate(ServerLevel level) {
        ClimateTestRig.restorePending(level);
    }

    // ------------------------------------------------------------------ fixture helpers

    /** Rewrites the real machine compound to the fbf2938 save shape, in place. */
    private static CompoundTag toLegacySave(GameTestHelper helper, CompoundTag machine,
                                            CompoundTag full) {
        // The previous modern-mod version (fbf2938) persisted the same "progress" key:
        // progress = already-paid working tick, waterCarry = generated-but-unpaid debt, no
        // ratedSteam/waterCredit/steamVented/lastTickVentedSteam. No key is renamed here.
        machine.putInt("progress", LEGACY_PROGRESS);
        machine.putInt("waterCarry", LEGACY_DEBT);
        machine.remove("waterCredit");
        machine.remove("ratedSteam");
        machine.remove("steamVented");
        machine.remove("lastTickVentedSteam");
        machine.putInt("heat", LEGACY_HEAT);
        machine.putInt("throttle", SteamSolarBoilerMachine.MAX_THROTTLE);
        machine.putBoolean("workingEnabled", false);
        machine.putLong("steamProduced", LEGACY_PRODUCED);
        machine.putLong("waterConsumed", LEGACY_WATER);
        machine.putInt("cyclesStarted", LEGACY_CYCLES);
        machine.putInt("lastTickSteam", 0);
        helper.assertTrue(!machine.contains("ratedSteam") && !machine.contains("waterCredit") &&
                        machine.contains("progress", Tag.TAG_INT) &&
                        machine.contains("waterCarry", Tag.TAG_INT),
                "The legacy fixture must contain only the old keys: " + machine);
        return full;
    }

    private static CompoundTag saveFull(GameTestHelper helper) {
        BlockEntity entity = helper.getLevel().getBlockEntity(
                helper.absolutePos(UtilityTestRig.base()));
        helper.assertTrue(entity != null,
                "The solar boiler controller block entity must exist before saving its NBT");
        return entity.saveWithFullMetadata();
    }

    /** Locates the compound that directly holds the machine's persisted fields. */
    private static CompoundTag machineCompound(GameTestHelper helper, CompoundTag tag) {
        CompoundTag found = findCompound(tag, "waterCredit");
        helper.assertTrue(found != null,
                "The real block-entity save must hold its persisted waterCredit field in one " +
                        "machine compound: " + tag);
        return found;
    }

    private static CompoundTag findCompound(Tag tag, String key) {
        if (tag instanceof CompoundTag compound) {
            if (compound.contains(key, Tag.TAG_INT)) return compound;
            for (String child : compound.getAllKeys()) {
                CompoundTag found = findCompound(compound.get(child), key);
                if (found != null) return found;
            }
        } else if (tag instanceof ListTag list) {
            for (Tag child : list) {
                CompoundTag found = findCompound(child, key);
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * Full-NBT save/load round trip at the same block position, exactly like the dedicated thermal
     * restart rig: the saved tag is the whole {@code saveWithFullMetadata()} shape, so it is
     * restored through the matching plain {@code BlockEntity#load(CompoundTag)} path before the
     * fresh controller is re-armed with {@code onLoad()}.
     */
    private static SteamSolarBoilerMachine reloadFromFullNbt(GameTestHelper helper,
                                                             CompoundTag tag) {
        var level = helper.getLevel();
        BlockPos absolute = helper.absolutePos(UtilityTestRig.base());
        BlockState state = level.getBlockState(absolute);
        CompoundTag copy = tag.copy();
        level.removeBlock(absolute, false);
        level.setBlockAndUpdate(absolute, state);
        BlockEntity blockEntity = level.getBlockEntity(absolute);
        helper.assertTrue(blockEntity != null,
                "The reloaded solar boiler controller block entity must exist at " + absolute);
        blockEntity.load(copy);
        SteamSolarBoilerMachine machine = (SteamSolarBoilerMachine) MetaMachine.getMachine(
                level, absolute);
        helper.assertTrue(machine != null,
                "The reloaded solar boiler controller must exist at " + absolute);
        machine.onLoad();
        return machine;
    }
}
