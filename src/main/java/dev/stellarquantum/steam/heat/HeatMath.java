package dev.stellarquantum.steam.heat;

import java.math.BigInteger;

/**
 * Pure Java heat arithmetic used by {@link HeatContainer} and {@link HeatBank}.
 *
 * <p>This class deliberately imports nothing from Minecraft, Forge or LDLib so the numerical
 * behaviour is testable without a game. All methods accept and return plain primitive values
 * and never mutate their arguments.</p>
 *
 * <p><b>Legacy compatibility choice.</b> The old 1.12 heat handler mixed temperatures like
 * this:</p>
 *
 * <pre>
 * setHeatStored(heatStored + accepted);
 * if (sourceTemperature &gt; getTemperature()) {
 *     setTemperature(sourceTemperature);
 * } else if (heatStored &gt; 0) {
 *     long total = getHeatStored() * getTemperature() + accepted * sourceTemperature;
 *     setTemperature((int) (total / (getHeatStored() + accepted)));
 * }
 * </pre>
 *
 * <p>Note that {@code getHeatStored()} was read <em>after</em> the receive, so {@code accepted}
 * appears on both sides of the weighted average (it is counted twice). That is a bug in the
 * original implementation, but it is user-visible behaviour of existing heat setups, so
 * {@link #mixTemperature(long, int, long, int)} preserves it instead of redesigning the
 * physics. The hotter-source rule is preserved as well, and this class only differs from the
 * legacy code by clamping the arithmetic safely instead of overflowing an {@code int}.</p>
 */
public final class HeatMath {

    /** Default room temperature in kelvin. */
    public static final int ROOM_TEMPERATURE = 293;

    private HeatMath() {}

    /** Clamps {@code value} into {@code [min, max]}; a reversed range is normalized. */
    public static long clamp(long value, long min, long max) {
        long low = Math.min(min, max);
        long high = Math.max(min, max);
        if (value < low) return low;
        if (value > high) return high;
        return value;
    }

    /** Clamps an HU amount into {@code [0, capacity]}. A negative capacity becomes 0. */
    public static long clampHeat(long value, long capacity) {
        return clamp(value, 0L, Math.max(0L, capacity));
    }

    /** Overflow-safe saturating addition. */
    public static long saturatedAdd(long left, long right) {
        long result = left + right;
        // Overflow iff both operands have the same sign and the result has the other sign.
        if (((left ^ result) & (right ^ result)) < 0L) {
            return left < 0L ? Long.MIN_VALUE : Long.MAX_VALUE;
        }
        return result;
    }

    /**
     * Returns the smallest non-negative operand, or 0 if any operand is non-positive.
     * Used for "accept at most this much" decisions.
     */
    public static long minNonNegative(long requested, long space, long quota) {
        if (requested <= 0L || space <= 0L || quota <= 0L) return 0L;
        return Math.min(requested, Math.min(space, quota));
    }

    /**
     * Applies an unconstrained internal HU change to a bounded store.
     *
     * @param current  current amount (may be out of range and is clamped first)
     * @param delta    signed HU change; any {@code long}, including {@link Long#MIN_VALUE}
     * @param capacity hard upper bound; negative capacities become 0
     * @return the new stored value inside {@code [0, capacity]}
     */
    public static long boundedNewValue(long current, long delta, long capacity) {
        long high = Math.max(0L, capacity);
        long stored = clamp(current, 0L, high);
        if (delta == 0L || high == 0L) return stored;
        if (delta > 0L) {
            long headroom = high - stored;
            if (headroom <= 0L) return stored;
            return stored + Math.min(delta, headroom);
        }
        long requested = delta == Long.MIN_VALUE ? Long.MAX_VALUE : -delta;
        return stored - Math.min(requested, stored);
    }

    /**
     * Preserves the legacy temperature mixing rule.
     *
     * @param heatAfterReceive   stored HU <em>after</em> the accepted amount was added
     * @param currentTemperature temperature before the receive, kelvin
     * @param accepted           HU actually accepted, must be positive for mixing
     * @param sourceTemperature  sender temperature, kelvin
     * @return the mixed temperature; may exceed the node maximum, the caller decides whether
     *         that is an overheat, and is always non-negative
     */
    public static int mixTemperature(long heatAfterReceive, int currentTemperature, long accepted,
                                     int sourceTemperature) {
        int current = Math.max(0, currentTemperature);
        int source = Math.max(0, sourceTemperature);
        if (accepted <= 0L) return current;
        if (source > current) {
            // Legacy: a hotter source simply adopts its own temperature.
            return source;
        }
        long stored = Math.max(0L, heatAfterReceive);
        if (stored <= 0L) return source;
        // accepted is intentionally present in both the weight and the denominator.
        try {
            long divisor = Math.addExact(stored, accepted);
            long first = Math.multiplyExact(stored, current);
            long second = Math.multiplyExact(accepted, source);
            return (int) (Math.addExact(first, second) / divisor);
        } catch (ArithmeticException overflow) {
            // Keep both numerator and denominator exact: saturating the denominator can
            // manufacture a temperature above either source at very large HU quantities.
            BigInteger stock = BigInteger.valueOf(stored);
            BigInteger incoming = BigInteger.valueOf(accepted);
            return stock.multiply(BigInteger.valueOf(current))
                    .add(incoming.multiply(BigInteger.valueOf(source)))
                    .divide(stock.add(incoming))
                    .intValueExact();
        }
    }
}
