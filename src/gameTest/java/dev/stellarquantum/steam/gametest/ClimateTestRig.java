package dev.stellarquantum.steam.gametest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ServerLevelData;

/**
 * Saves, forces and restores the level-global daylight and weather state that the solar boiler
 * cycle gate and the steam water pump weather rating read.
 *
 * <p>Vanilla {@code GameTestBatchRunner} runs one batch at a time and runs every test of that batch
 * concurrently in the same level. A test that forces global weather therefore must own a batch by
 * itself, which is how the existing weather-sensitive GameTests are written. Each user of this rig
 * passes its own {@code batch}, calls {@link #forceNoonAndClear(GameTestHelper)} and registers an
 * {@code @AfterBatch} that calls {@link #restorePending(ServerLevel)}: the vanilla batch runner
 * executes the after-batch function for a failed batch too, so a broken assertion cannot leak the
 * forced sky into the next batch. The explicit success-tail {@link #restore(GameTestHelper,
 * Snapshot)} stays as the normal path.</p>
 *
 * <p>The snapshot is the exact previous state: day time, rain/thunder flags, the interpolated
 * rain/thunder levels and the raw remaining clear/rain/thunder countdowns read from
 * {@link ServerLevelData}. The restore therefore never invents a fixed 24000-tick weather window;
 * it puts the saved countdown back unchanged.</p>
 */
final class ClimateTestRig {

    private ClimateTestRig() {}

    /** Exact previous level-global daylight/weather state, including the remaining timers. */
    record Snapshot(long dayTime, boolean raining, boolean thundering, float rainLevel,
                    float thunderLevel, int clearWeatherTime, int rainTime, int thunderTime) {}

    /**
     * Snapshot owned by the current single-test batch. Vanilla runs one batch at a time, so one
     * pending snapshot is enough; the batch's {@code @AfterBatch} releases it on failure.
     */
    private static Snapshot pending;

    /**
     * Forces noon and clear weather, then refreshes the cached sky brightness so {@code isDay()}
     * is already correct in the same tick. The returned snapshot is also kept as the batch pending
     * state for the failure-safe {@code @AfterBatch} release.
     */
    static Snapshot forceNoonAndClear(GameTestHelper helper) {
        Snapshot snapshot = capture(helper.getLevel());
        pending = snapshot;
        noonAndClear(helper);
        return snapshot;
    }

    /** Forces noon and clear weather again without replacing the original batch snapshot. */
    static void noonAndClear(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        level.setDayTime(6000L);
        level.setWeatherParameters(240_000, 0, false, false);
        level.setRainLevel(0.0F);
        level.setThunderLevel(0.0F);
        // isDay() reads the cached skyDarken, which the level only recomputes per tick.
        level.updateSkyBrightness();
    }

    /**
     * Forces real global rain. At noon a full rain level still leaves {@code isDay()} true, so this
     * closes only the rain gate of the solar start condition and the wet weather factor of the
     * pump.
     */
    static void forceRain(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        level.setWeatherParameters(0, 6_000, true, false);
        level.setRainLevel(1.0F);
        level.updateSkyBrightness();
    }

    /** Forces clear weather again, keeping the day time untouched. */
    static void clear(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        level.setWeatherParameters(240_000, 0, false, false);
        level.setRainLevel(0.0F);
        level.setThunderLevel(0.0F);
        level.updateSkyBrightness();
    }

    /** Restores the exact snapshot taken by {@link #forceNoonAndClear(GameTestHelper)}. */
    static void restore(GameTestHelper helper, Snapshot snapshot) {
        pending = null;
        restore(helper.getLevel(), snapshot);
    }

    /**
     * Restores the snapshot of the current batch, if the batch forced any climate state. Called
     * from {@code @AfterBatch}, which also runs after a failed test; a successful test already
     * cleared the pending snapshot through {@link #restore(GameTestHelper, Snapshot)}.
     */
    static void restorePending(ServerLevel level) {
        Snapshot snapshot = pending;
        pending = null;
        if (snapshot != null) restore(level, snapshot);
    }

    private static Snapshot capture(ServerLevel level) {
        ServerLevelData data = (ServerLevelData) level.getLevelData();
        return new Snapshot(level.getDayTime(), level.isRaining(), level.isThundering(),
                level.getRainLevel(1.0F), level.getThunderLevel(1.0F),
                data.getClearWeatherTime(), data.getRainTime(), data.getThunderTime());
    }

    /**
     * Restores the saved state timer by timer instead of going through
     * {@code setWeatherParameters(int, int, boolean, boolean)}, which would collapse the separate
     * rain and thunder countdowns into one and invent a new clear-weather length.
     */
    private static void restore(ServerLevel level, Snapshot snapshot) {
        ServerLevelData data = (ServerLevelData) level.getLevelData();
        level.setDayTime(snapshot.dayTime());
        data.setClearWeatherTime(snapshot.clearWeatherTime());
        data.setRainTime(snapshot.rainTime());
        data.setThunderTime(snapshot.thunderTime());
        data.setRaining(snapshot.raining());
        data.setThundering(snapshot.thundering());
        level.setRainLevel(snapshot.rainLevel());
        level.setThunderLevel(snapshot.thunderLevel());
        level.updateSkyBrightness();
    }
}
