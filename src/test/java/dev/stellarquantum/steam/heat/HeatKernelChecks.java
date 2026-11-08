package dev.stellarquantum.steam.heat;

import java.math.BigInteger;
import java.util.Random;

/**
 * Standalone numerical checks for {@link HeatMath}.
 *
 * <p>This is a plain {@code main} harness, deliberately free of JUnit, Minecraft, Forge and
 * LDLib, so it can run on any JVM through a Gradle {@code JavaExec} task. Every check calls the
 * production helpers directly; the expected values come from independent {@link BigInteger}
 * oracles or from explicit legacy expectations, never from a second copy of the code under
 * test. Any mismatch throws {@link AssertionError} naming the failing inputs. A successful run
 * prints one PASS line containing the assertion count and the deterministic random group count.</p>
 */
public final class HeatKernelChecks {

    /** Fixed seed so any failing random case is reproducible. */
    private static final long RANDOM_SEED = 20250917L;

    /** Deterministic property groups exercised by the fuzz section. */
    private static final int RANDOM_GROUPS = 10_000;

    private static int checks;
    private static int randomGroups;

    private HeatKernelChecks() {}

    public static void main(String[] args) {
        checkClampFamily();
        checkSaturatedAddBoundaries();
        checkBoundedNewValueBoundaries();
        checkTemperatureMixing();
        checkLongMaxCombinations();
        runDeterministicRandomProperties();

        System.out.println("HeatKernelChecks PASS: " + checks + " assertions, "
                + randomGroups + " deterministic random groups, seed=" + RANDOM_SEED);
    }

    // ------------------------------------------------------------------
    // Deterministic boundary checks
    // ------------------------------------------------------------------

    private static void checkClampFamily() {
        assertEqualsLong("clamp inside range", 5L, HeatMath.clamp(5L, -3L, 10L));
        assertEqualsLong("clamp below range", -3L, HeatMath.clamp(-5L, -3L, 10L));
        assertEqualsLong("clamp above range", 10L, HeatMath.clamp(15L, -3L, 10L));
        assertEqualsLong("clamp reversed range keeps value", 5L, HeatMath.clamp(5L, 10L, -3L));
        assertEqualsLong("clamp reversed range clamps low", -3L, HeatMath.clamp(-5L, 10L, -3L));
        assertEqualsLong("clamp reversed range clamps high", 10L, HeatMath.clamp(15L, 10L, -3L));
        assertEqualsLong("clamp Long.MIN up to range", 0L, HeatMath.clamp(Long.MIN_VALUE, 0L, 100L));
        assertEqualsLong("clamp Long.MAX down to range", 100L, HeatMath.clamp(Long.MAX_VALUE, 0L, 100L));

        assertEqualsLong("clampHeat in range", 50L, HeatMath.clampHeat(50L, 100L));
        assertEqualsLong("clampHeat negative request", 0L, HeatMath.clampHeat(-1L, 100L));
        assertEqualsLong("clampHeat above capacity", 100L, HeatMath.clampHeat(101L, 100L));
        assertEqualsLong("clampHeat zero capacity", 0L, HeatMath.clampHeat(5L, 0L));
        assertEqualsLong("clampHeat negative capacity", 0L, HeatMath.clampHeat(5L, -7L));
        assertEqualsLong("clampHeat negative values", 0L, HeatMath.clampHeat(Long.MIN_VALUE, Long.MIN_VALUE));
        assertEqualsLong("clampHeat unbounded top", Long.MAX_VALUE, HeatMath.clampHeat(Long.MAX_VALUE, Long.MAX_VALUE));

        assertEqualsLong("minNonNegative requested wins", 10L, HeatMath.minNonNegative(10L, 20L, 30L));
        assertEqualsLong("minNonNegative space wins", 20L, HeatMath.minNonNegative(50L, 20L, 30L));
        assertEqualsLong("minNonNegative quota wins", 30L, HeatMath.minNonNegative(50L, 40L, 30L));
        assertEqualsLong("minNonNegative zero request", 0L, HeatMath.minNonNegative(0L, 20L, 30L));
        assertEqualsLong("minNonNegative negative request", 0L, HeatMath.minNonNegative(-5L, 20L, 30L));
        assertEqualsLong("minNonNegative negative space", 0L, HeatMath.minNonNegative(10L, -5L, 30L));
        assertEqualsLong("minNonNegative negative quota", 0L, HeatMath.minNonNegative(10L, 20L, -5L));
        assertEqualsLong("minNonNegative Long.MAX", Long.MAX_VALUE, HeatMath.minNonNegative(Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE));
    }

    private static void checkSaturatedAddBoundaries() {
        assertEqualsLong("saturatedAdd small positive", 3L, HeatMath.saturatedAdd(1L, 2L));
        assertEqualsLong("saturatedAdd small negative", -3L, HeatMath.saturatedAdd(-1L, -2L));
        assertEqualsLong("saturatedAdd cancels", 0L, HeatMath.saturatedAdd(-1L, 1L));
        assertEqualsLong("saturatedAdd Long.MAX + 1", Long.MAX_VALUE, HeatMath.saturatedAdd(Long.MAX_VALUE, 1L));
        assertEqualsLong("saturatedAdd Long.MAX + Long.MAX", Long.MAX_VALUE, HeatMath.saturatedAdd(Long.MAX_VALUE, Long.MAX_VALUE));
        assertEqualsLong("saturatedAdd Long.MIN - 1", Long.MIN_VALUE, HeatMath.saturatedAdd(Long.MIN_VALUE, -1L));
        assertEqualsLong("saturatedAdd Long.MIN + Long.MIN", Long.MIN_VALUE, HeatMath.saturatedAdd(Long.MIN_VALUE, Long.MIN_VALUE));
        assertEqualsLong("saturatedAdd Long.MAX + Long.MIN", -1L, HeatMath.saturatedAdd(Long.MAX_VALUE, Long.MIN_VALUE));
        assertEqualsLong("saturatedAdd zero + Long.MIN", Long.MIN_VALUE, HeatMath.saturatedAdd(0L, Long.MIN_VALUE));
        assertEqualsLong("saturatedAdd Long.MAX + zero", Long.MAX_VALUE, HeatMath.saturatedAdd(Long.MAX_VALUE, 0L));
    }

    private static void checkBoundedNewValueBoundaries() {
        checkBounded("boundedNewValue no change", 0L, 0L, 100L, 0L);
        checkBounded("boundedNewValue add", 50L, 10L, 100L, 60L);
        checkBounded("boundedNewValue add to ceiling", 95L, 10L, 100L, 100L);
        checkBounded("boundedNewValue subtract", 50L, -10L, 100L, 40L);
        checkBounded("boundedNewValue subtract to floor", 5L, -10L, 100L, 0L);
        checkBounded("boundedNewValue subtract Long.MIN", 50L, Long.MIN_VALUE, 100L, 0L);
        checkBounded("boundedNewValue add Long.MAX", 0L, Long.MAX_VALUE, 100L, 100L);
        checkBounded("boundedNewValue clamped current above ceiling", 500L, -5L, 100L, 95L);
        checkBounded("boundedNewValue clamped current below floor", -10L, 5L, 100L, 5L);
        checkBounded("boundedNewValue negative capacity", 50L, 5L, -20L, 0L);
        checkBounded("boundedNewValue zero capacity", 50L, 5L, 0L, 0L);
        checkBounded("boundedNewValue full Long.MIN store", Long.MIN_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE);
        checkBounded("boundedNewValue full Long.MAX store drained", Long.MAX_VALUE, Long.MIN_VALUE, Long.MAX_VALUE, 0L);
        checkBounded("boundedNewValue empty store drained", 0L, Long.MIN_VALUE, Long.MAX_VALUE, 0L);
        checkBounded("boundedNewValue at ceiling add", Long.MAX_VALUE, 1L, Long.MAX_VALUE, Long.MAX_VALUE);
        checkBounded("boundedNewValue above-capacity current at ceiling", 50L, 20L, 30L, 30L);
    }

    private static void checkTemperatureMixing() {
        // Preserved legacy example: 100 HU at 600 K accepting 100 HU at 500 K.
        // heatAfterReceive = 200, so (200*600 + 100*500) / (200 + 100) = 566 K.
        assertEqualsInt("legacy mix 100HU@600 + 100HU@500", 566, HeatMath.mixTemperature(200L, 600, 100L, 500));

        // A hotter source simply adopts its own temperature.
        assertEqualsInt("hotter source adopts temperature", 600, HeatMath.mixTemperature(200L, 500, 100L, 600));

        // A zero or negative accepted amount must not touch the temperature.
        assertEqualsInt("zero accepted keeps temperature", 400, HeatMath.mixTemperature(500L, 400, 0L, 900));
        assertEqualsInt("negative accepted keeps temperature", 400, HeatMath.mixTemperature(500L, 400, -10L, 900));

        // Equal temperatures mix to themselves.
        assertEqualsInt("equal temperatures", 500, HeatMath.mixTemperature(200L, 500, 100L, 500));

        // Legacy divides only when heatStored > 0; an empty store adopts the source heat.
        assertEqualsInt("empty store adopts source temperature", 500, HeatMath.mixTemperature(0L, 600, 100L, 500));

        // Negative temperature arguments are clamped to absolute zero.
        assertEqualsInt("negative temperatures clamp to zero", 0, HeatMath.mixTemperature(200L, -100, 50L, -100));

        // Integer division truncates rather than rounds.
        assertEqualsInt("mixture truncates", 699, HeatMath.mixTemperature(100L, 700, 1L, 600));
    }

    private static void checkLongMaxCombinations() {
        // Both the stored amount and the accepted amount are Long.MAX_VALUE; the BigIntegers
        // in the implementation must keep both weights exact: MAX*1100 / (2*MAX) == 550.
        assertEqualsInt("Long.MAX inventory + Long.MAX accepted",
                550, HeatMath.mixTemperature(Long.MAX_VALUE, 600, Long.MAX_VALUE, 500));

        // Numerator overflows long but the quotient is small and exact.
        assertEqualsInt("Long.MAX inventory + 1 accepted",
                599, HeatMath.mixTemperature(Long.MAX_VALUE, 600, 1L, 500));

        // Equal temperatures remain equal, even when both numerator and denominator overflow.
        assertEqualsInt("Long.MAX inventory + Long.MAX accepted at int limit",
                Integer.MAX_VALUE,
                HeatMath.mixTemperature(Long.MAX_VALUE, Integer.MAX_VALUE, Long.MAX_VALUE, Integer.MAX_VALUE));

        // No accepted heat: the stored temperature survives untouched.
        assertEqualsInt("Long.MAX inventory with no accepted heat",
                293, HeatMath.mixTemperature(Long.MAX_VALUE, 293, 0L, 900));
    }

    // ------------------------------------------------------------------
    // Deterministic randomized property checks
    // ------------------------------------------------------------------

    private static void runDeterministicRandomProperties() {
        Random random = new Random(RANDOM_SEED);
        for (int i = 0; i < RANDOM_GROUPS; i++) {
            randomGroups++;

            // boundedNewValue against the BigInteger clamp oracle.
            long current = random.nextLong();
            long delta = random.nextLong();
            long capacity = random.nextLong();
            String boundedLabel = "random boundedNewValue(" + current + ", " + delta + ", " + capacity + ")";
            long bounded = HeatMath.boundedNewValue(current, delta, capacity);
            assertEqualsLong(boundedLabel, boundedNewValueOracle(current, delta, capacity), bounded);

            long capacityCeiling = Math.max(0L, capacity);
            assertTrue(boundedLabel + " stays non-negative", bounded >= 0L);
            assertTrue(boundedLabel + " stays within capacity", bounded <= capacityCeiling);

            // Conservation: the stored value may only change by the amount that was offered,
            // and never in the opposite direction.
            long storedStart = clampOracle(current, 0L, capacityCeiling);
            long change = bounded - storedStart;
            if (delta >= 0L) {
                assertTrue(boundedLabel + " never loses heat on a positive delta", change >= 0L);
                assertTrue(boundedLabel + " never gains more than the delta", change <= delta);
            } else {
                assertTrue(boundedLabel + " never gains heat on a negative delta", change <= 0L);
                assertTrue(boundedLabel + " never drains more than the delta", change >= delta);
            }

            // saturatedAdd against the BigInteger saturation oracle.
            long left = random.nextLong();
            long right = random.nextLong();
            assertEqualsLong("random saturatedAdd(" + left + ", " + right + ")",
                    saturatedAddOracle(left, right), HeatMath.saturatedAdd(left, right));

            // clamp against the normalized-range oracle.
            long value = random.nextLong();
            long min = random.nextLong();
            long max = random.nextLong();
            assertEqualsLong("random clamp(" + value + ", " + min + ", " + max + ")",
                    clampOracle(value, min, max), HeatMath.clamp(value, min, max));

            // minNonNegative against the BigInteger minimum oracle.
            long requested = random.nextLong();
            long space = random.nextLong();
            long quota = random.nextLong();
            assertEqualsLong("random minNonNegative(" + requested + ", " + space + ", " + quota + ")",
                    minNonNegativeOracle(requested, space, quota),
                    HeatMath.minNonNegative(requested, space, quota));

            // mixTemperature against the exact BigInteger legacy oracle.
            long heatAfterReceive = random.nextLong();
            int currentTemperature = random.nextInt();
            long accepted = random.nextLong();
            int sourceTemperature = random.nextInt();
            String mixLabel = "random mixTemperature(" + heatAfterReceive + ", " + currentTemperature
                    + ", " + accepted + ", " + sourceTemperature + ")";
            assertEqualsInt(mixLabel,
                    mixTemperatureOracle(heatAfterReceive, currentTemperature, accepted, sourceTemperature),
                    HeatMath.mixTemperature(heatAfterReceive, currentTemperature, accepted, sourceTemperature));
        }
    }

    // ------------------------------------------------------------------
    // Independent reference oracles
    // ------------------------------------------------------------------

    /** {@code clamp(current + delta, 0, max(0, capacity))} computed without long overflow. */
    private static long boundedNewValueOracle(long current, long delta, long capacity) {
        BigInteger high = BigInteger.valueOf(Math.max(0L, capacity));
        BigInteger stored = BigInteger.valueOf(current);
        if (stored.signum() < 0) stored = BigInteger.ZERO;
        if (stored.compareTo(high) > 0) stored = high;
        BigInteger next = stored.add(BigInteger.valueOf(delta));
        if (next.signum() < 0) next = BigInteger.ZERO;
        if (next.compareTo(high) > 0) next = high;
        return next.longValue();
    }

    /** Exact sum saturated into the long range. */
    private static long saturatedAddOracle(long left, long right) {
        BigInteger sum = BigInteger.valueOf(left).add(BigInteger.valueOf(right));
        if (sum.compareTo(BigInteger.valueOf(Long.MAX_VALUE)) > 0) return Long.MAX_VALUE;
        if (sum.compareTo(BigInteger.valueOf(Long.MIN_VALUE)) < 0) return Long.MIN_VALUE;
        return sum.longValue();
    }

    /** Clamp with a normalized range, exact for the full long domain. */
    private static long clampOracle(long value, long min, long max) {
        BigInteger low = BigInteger.valueOf(Math.min(min, max));
        BigInteger high = BigInteger.valueOf(Math.max(min, max));
        BigInteger actual = BigInteger.valueOf(value);
        if (actual.compareTo(low) < 0) return low.longValue();
        if (actual.compareTo(high) > 0) return high.longValue();
        return value;
    }

    /** Zero when any operand is non-positive, otherwise the smallest operand. */
    private static long minNonNegativeOracle(long requested, long space, long quota) {
        BigInteger a = BigInteger.valueOf(requested);
        BigInteger b = BigInteger.valueOf(space);
        BigInteger c = BigInteger.valueOf(quota);
        if (a.signum() <= 0 || b.signum() <= 0 || c.signum() <= 0) return 0L;
        return a.min(b).min(c).longValue();
    }

    /**
     * Exact {@link HeatMath#mixTemperature} reference, using BigInteger throughout and keeping
     * the legacy double-counted {@code accepted} weighting plus the hotter-source rule.
     */
    private static int mixTemperatureOracle(long heatAfterReceive, int currentTemperature,
                                            long accepted, int sourceTemperature) {
        int current = Math.max(0, currentTemperature);
        int source = Math.max(0, sourceTemperature);
        if (accepted <= 0L) return current;
        if (source > current) return source;
        BigInteger stored = BigInteger.valueOf(Math.max(0L, heatAfterReceive));
        if (stored.signum() == 0) return source;
        BigInteger acceptedValue = BigInteger.valueOf(accepted);
        BigInteger denominator = stored.add(acceptedValue);
        BigInteger numerator = stored.multiply(BigInteger.valueOf(current))
                .add(acceptedValue.multiply(BigInteger.valueOf(source)));
        BigInteger mixed = numerator.divide(denominator);
        if (mixed.signum() < 0) return 0;
        if (mixed.compareTo(BigInteger.valueOf(Integer.MAX_VALUE)) > 0) return Integer.MAX_VALUE;
        return mixed.intValue();
    }

    // ------------------------------------------------------------------
    // Assertion plumbing
    // ------------------------------------------------------------------

    private static void checkBounded(String label, long current, long delta, long capacity, long expected) {
        assertEqualsLong(label, expected, HeatMath.boundedNewValue(current, delta, capacity));
        assertEqualsLong(label + " [oracle agreement]", expected,
                boundedNewValueOracle(current, delta, capacity));
    }

    private static void assertEqualsLong(String label, long expected, long actual) {
        checks++;
        if (expected != actual) {
            throw new AssertionError(label + ": expected " + expected + " but was " + actual);
        }
    }

    private static void assertEqualsInt(String label, int expected, int actual) {
        checks++;
        if (expected != actual) {
            throw new AssertionError(label + ": expected " + expected + " but was " + actual);
        }
    }

    private static void assertTrue(String label, boolean condition) {
        checks++;
        if (!condition) {
            throw new AssertionError(label);
        }
    }
}
