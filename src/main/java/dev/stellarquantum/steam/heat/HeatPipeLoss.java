package dev.stellarquantum.steam.heat;

/**
 * Pure arithmetic of the copper heat-pipe loss accumulator.
 *
 * <p>A route's loss is expressed in basis points: the sum of the {@code lossBasisPoints()} of
 * every visited pipe block. A route of {@code 10_000} basis points (100 %) is inert and must
 * never be used. For an actually supplied gross amount {@code g} and the carried fraction
 * {@code c} (inside {@code [0, 9_999]}) the committed values are</p>
 *
 * <pre>
 * fee   = floor((g * rate + c) / 10_000)
 * net   = g - fee
 * carry = (g * rate + c) % 10_000
 * </pre>
 *
 * <p>The quotient is decomposed as
 * {@code (g / 10_000) * rate + ((g % 10_000) * rate + c) / 10_000}, so no {@code g * rate}
 * product is ever formed. For any {@code rate} below 10_000 every intermediate stays inside a
 * {@code long}, including {@link Long#MAX_VALUE}; no {@code BigInteger} or temporary array is
 * needed.</p>
 */
public final class HeatPipeLoss {

    /** Loss scale: 10_000 basis points is 100 %. */
    public static final int BASIS_POINTS = 10_000;

    private HeatPipeLoss() {}

    /** Clamps a pipe loss into the usable range {@code [0, 9_999]} (100 % is inert). */
    public static int clampRate(int rateBasisPoints) {
        return Math.max(0, Math.min(BASIS_POINTS - 1, rateBasisPoints));
    }

    /** Clamps a carried fraction into {@code [0, 9_999]}. */
    public static int clampCarry(int carry) {
        return Math.max(0, Math.min(BASIS_POINTS - 1, carry));
    }

    /** Whether a route with this total rate can transport any heat at all. */
    public static boolean isUsableRate(int rateBasisPoints) {
        return rateBasisPoints >= 0 && rateBasisPoints < BASIS_POINTS;
    }

    /** The pipe fee charged for supplying {@code gross} HU through a route with this rate. */
    public static long feeFor(long gross, int rateBasisPoints, int carry) {
        if (gross <= 0L) return 0L;
        int rate = clampRate(rateBasisPoints);
        long remainder = (gross % BASIS_POINTS) * rate + clampCarry(carry);
        return (gross / BASIS_POINTS) * rate + remainder / BASIS_POINTS;
    }

    /** The net HU a receiver gets for supplying {@code gross} HU: {@code gross - fee}. */
    public static long netFor(long gross, int rateBasisPoints, int carry) {
        if (gross <= 0L) return 0L;
        return gross - feeFor(gross, rateBasisPoints, carry);
    }

    /** The carried fraction left after this send, inside {@code [0, 9_999]}. */
    public static int carryAfter(long gross, int rateBasisPoints, int carry) {
        if (gross <= 0L) return clampCarry(carry);
        int rate = clampRate(rateBasisPoints);
        long remainder = (gross % BASIS_POINTS) * rate + clampCarry(carry);
        return (int) (remainder % BASIS_POINTS);
    }

    /**
     * The largest gross amount inside {@code [0, maxGross]} whose net is at most
     * {@code acceptedNet}, or 0 when even one gross HU would not fit. The net is monotone in
     * the gross amount because the per-unit fee rises by at most one per unit, so a bounded
     * binary search is exact.
     */
    public static long maxGrossForNet(long maxGross, long acceptedNet, int rateBasisPoints, int carry) {
        if (maxGross <= 0L || acceptedNet <= 0L) return 0L;
        long low = 0L;
        long high = maxGross;
        while (low < high) {
            long delta = high - low;
            long middle = low + delta / 2L + delta % 2L;
            if (netFor(middle, rateBasisPoints, carry) <= acceptedNet) {
                low = middle;
            } else {
                high = middle - 1L;
            }
        }
        return low;
    }
}
