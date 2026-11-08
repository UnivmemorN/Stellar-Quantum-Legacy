package dev.stellarquantum.steam.gametest;

import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SolarCombustorMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Acceptance GameTest of the legacy-equivalent solar clear-sun predicate in a live level.
 *
 * <p>{@link SolarCombustorMachine#canSeeSunClearly(net.minecraft.world.level.Level, BlockPos)} is
 * the production predicate (deliberately not GTM 7.5.3's {@code GTUtil.canSeeSunClearly}). The
 * legacy rule is: sky visible, global rain blocks only a biome that actually has precipitation, End
 * biomes never work and it must be daytime. This test therefore edits the biome of one live
 * {@link LevelChunk} and forces real global weather, without patching GTM, mixing in JAVD or using
 * the global random source.</p>
 *
 * <p>The edited chunk is the one containing the test origin, and every probe is at its centre
 * {@code (chunkPos << 4) + 8} and at y = 300 so biome-zoom neighbours and the low roofs of older
 * tests cannot affect the result. All 4x4x4 quart holders of every section are copied before the
 * edit and restored through the native {@code fillBiomesFromNoise} resolver; day time, weather,
 * rules and the rain/thunder levels are saved and restored in a {@code finally} block.</p>
 *
 * <p>{@code Level.isDay()} reads the cached {@code skyDarken}, which is only recomputed per tick, so
 * this test calls the native {@code level.updateSkyBrightness()} after every day-time/weather
 * change and after restoration. That makes each probe valid inside one synchronous
 * {@code thenExecute} without waiting for ticks.</p>
 *
 * <p>This method changes global weather, so it owns a dedicated batch and must stay isolated from
 * every concurrent weather test.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SolarDryClimateTest {

    private static final int PROBE_Y = 300;

    @GameTest(template = "empty", batch = "thermal_solar_climate", timeoutTicks = 400)
    public static void legacyClearSunPredicateBlocksRainOnlyInPrecipitatingBiomes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        long oldDayTime = level.getDayTime();
        boolean oldRaining = level.isRaining();
        boolean oldThundering = level.isThundering();
        boolean oldDaylight = level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
        boolean oldWeather = level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE);
        float oldRainLevel = level.getRainLevel(1.0F);
        float oldThunderLevel = level.getThunderLevel(1.0F);
        ChunkPos chunkPos = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        BlockPos pos = new BlockPos(chunkPos.getMinBlockX() + 8, PROBE_Y, chunkPos.getMinBlockZ() + 8);

        helper.startSequence()
                .thenExecute(() -> {
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                    level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
                    level.setDayTime(6000L);
                    level.setWeatherParameters(240_000, 0, false, false);
                    level.setRainLevel(0.0F);
                    level.setThunderLevel(0.0F);
                    // Level.isDay() reads the cached skyDarken, which the level only recomputes
                    // per tick; every time/weather edit must refresh it before the sun probe.
                    level.updateSkyBrightness();
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    LevelChunk chunk = level.getChunk(chunkPos.x, chunkPos.z);
                    BiomeBackup backup = new BiomeBackup(chunk);
                    Holder<Biome> originalBiome = level.getBiome(pos);
                    Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
                    Holder<Biome> plains = biomes.getHolderOrThrow(Biomes.PLAINS);
                    Holder<Biome> desert = biomes.getHolderOrThrow(Biomes.DESERT);
                    Holder<Biome> end = biomes.getHolderOrThrow(Biomes.THE_END);
                    try {
                        // Clear day: both the wet and the dry biome see the sun.
                        fill(chunk, plains, level);
                        assertSun(helper, level, pos, true, "clear daytime in wet plains");
                        fill(chunk, desert, level);
                        assertSun(helper, level, pos, true, "clear daytime in dry desert");

                        // Real global rain: only the precipitating biome is blocked.
                        level.setWeatherParameters(0, 12_000, true, false);
                        level.setRainLevel(1.0F);
                        level.updateSkyBrightness();
                        helper.assertTrue(level.isRaining(),
                                "The forced global rain must be active before the rain checks");
                        fill(chunk, plains, level);
                        assertSun(helper, level, pos, false, "daytime rain in wet plains");
                        fill(chunk, desert, level);
                        assertSun(helper, level, pos, true, "daytime rain in dry desert");

                        // Night: both biomes are rejected.
                        level.setWeatherParameters(240_000, 0, false, false);
                        level.setRainLevel(0.0F);
                        level.setDayTime(18_000L);
                        level.updateSkyBrightness();
                        fill(chunk, plains, level);
                        assertSun(helper, level, pos, false, "night in wet plains");
                        fill(chunk, desert, level);
                        assertSun(helper, level, pos, false, "night in dry desert");

                        // End biome is rejected even in clear daytime.
                        level.setDayTime(6000L);
                        level.updateSkyBrightness();
                        fill(chunk, end, level);
                        assertSun(helper, level, pos, false, "clear daytime in the End");
                    } finally {
                        backup.restore(level);
                        restoreClimate(level, oldDayTime, oldRaining, oldThundering, oldDaylight, oldWeather,
                                oldRainLevel, oldThunderLevel);
                    }
                    helper.assertTrue(level.getBiome(pos).value() == originalBiome.value(),
                            "The chunk biome must be restored fully, found " + level.getBiome(pos) +
                                    " instead of " + originalBiome);
                    helper.assertTrue(level.isRaining() == oldRaining &&
                                    level.isThundering() == oldThundering,
                            "The weather flags must be restored fully");
                    helper.assertTrue(level.getDayTime() == oldDayTime,
                            "The day time must be restored fully");
                    helper.assertTrue(level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT) == oldDaylight &&
                                    level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE) == oldWeather,
                            "The time/weather game rules must be restored fully");
                })
                .thenSucceed();
    }

    private static void assertSun(GameTestHelper helper, ServerLevel level, BlockPos pos, boolean expected,
            String label) {
        boolean actual = SolarCombustorMachine.canSeeSunClearly(level, pos);
        helper.assertTrue(actual == expected,
                "canSeeSunClearly must be " + expected + " for " + label + " at " + pos + ", was " + actual);
    }

    /** Fills the whole live chunk with one biome so the centre probe can never blend a neighbour. */
    private static void fill(LevelChunk chunk, Holder<Biome> biome, ServerLevel level) {
        Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
        chunk.fillBiomesFromNoise((x, y, z, ignoredSampler) -> biome, sampler);
    }

    private static void restoreClimate(ServerLevel level, long dayTime, boolean raining, boolean thundering,
            boolean daylightCycle, boolean weatherCycle, float rainLevel, float thunderLevel) {
        level.setDayTime(dayTime);
        if (raining) {
            level.setWeatherParameters(0, 24_000, true, thundering);
        } else {
            level.setWeatherParameters(24_000, 0, false, false);
        }
        level.setRainLevel(rainLevel);
        level.setThunderLevel(thunderLevel);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(daylightCycle, level.getServer());
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(weatherCycle, level.getServer());
        // Refresh the cached skyDarken after restoration too, so no later probe sees stale light.
        level.updateSkyBrightness();
    }

    /** Full per-section 4x4x4 quart holder snapshot of one live chunk, restorable in place. */
    private static final class BiomeBackup {
        private final LevelChunk chunk;
        private final List<List<Holder<Biome>>> sections = new ArrayList<>();

        BiomeBackup(LevelChunk chunk) {
            this.chunk = chunk;
            int sectionCount = chunk.getSections().length;
            for (int section = 0; section < sectionCount; section++) {
                var biomes = chunk.getSection(section).getBiomes();
                List<Holder<Biome>> values = new ArrayList<>(64);
                for (int x = 0; x < 4; x++) {
                    for (int y = 0; y < 4; y++) {
                        for (int z = 0; z < 4; z++) {
                            values.add(biomes.get(x, y, z));
                        }
                    }
                }
                sections.add(values);
            }
        }

        void restore(ServerLevel level) {
            Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
            chunk.fillBiomesFromNoise((x, y, z, ignoredSampler) -> {
                int section = chunk.getSectionIndex(QuartPos.toBlock(y));
                int localX = Math.floorMod(x, 4);
                int localY = Math.floorMod(y, 4);
                int localZ = Math.floorMod(z, 4);
                return sections.get(section).get((localX << 4) | (localY << 2) | localZ);
            }, sampler);
        }
    }
}
