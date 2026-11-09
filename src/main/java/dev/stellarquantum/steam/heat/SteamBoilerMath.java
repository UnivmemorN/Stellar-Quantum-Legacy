package dev.stellarquantum.steam.heat;

/**
 * Dependency-free pure math for the GTSteam 1.9 heat steam boiler.
 *
 * <p>This class deliberately contains <strong>no</strong> GT, Forge or Minecraft types and no
 * resource transaction. It is the single source of truth for the source formulas that the
 * {@code HeatSteamBoilerMachine} runtime calls, and it can be compiled and checked offline with
 * plain {@code javac}.</p>
 *
 * <p>The source boiler starts with an <em>internal</em> temperature of {@code 0} K, not {@code 293}
 * K. The internal temperature only rises when the heat hatches are hotter than it; warming itself
 * costs no HU. HU is only spent when steam is actually generated (see
 * {@link #heatRatio(int)}). This class does not invent a warming cost and does not implement the
 * source full/dry explosion side effect; the runtime controller owns that native action.</p>
 *
 * <p>Generated steam and the water accounting use {@code long} intermediates and are then bounded
 * to non-negative {@code int} values, so an extreme temperature can never overflow a negative
 * amount.</p>
 */
public final class SteamBoilerMath {

    /** Steam produced by one unit of boiler water: 1 mB water per 160 mB steam. */
    public static final int STEAM_PER_WATER = 160;
    /** Temperature at which the source boiler starts making steam. */
    public static final int BOILING_POINT = 373;
    /** Below this temperature the source splits part of the steam into steam exhaust. */
    public static final int STEAM_EXHAUST_POINT = 573;
    /** At and above this internal temperature the source heat ratio is exactly 1. */
    public static final int MIN_HEAT_RATIO_TEMPERATURE = 973;
    /** Source internal temperature right after forming the boiler, in kelvin. */
    public static final int INITIAL_INTERNAL_TEMPERATURE = 0;
    /** Source latched recipe cycle length in ticks. */
    public static final int CYCLE_TICKS = 100;
    /** Source throttle minimum, in percent. */
    public static final int MIN_THROTTLE = 20;
    /** Source throttle maximum, in percent. */
    public static final int MAX_THROTTLE = 100;

    private SteamBoilerMath() {}

    /**
     * Source {@code steamPerTick()}: {@code 600 * (volume / 27)^0.65 * (1 + (temp - 373) * 0.0015)}.
     *
     * @param interiorVolume interior block count, normally 1..2197
     * @param sourceKelvin   heat hatch (source) temperature in kelvin
     * @return steam mB/t, zero below {@link #BOILING_POINT} or for an empty interior
     */
    public static int steamPerTick(int interiorVolume, int sourceKelvin) {
        if (interiorVolume <= 0 || sourceKelvin < BOILING_POINT) return 0;
        double steam = 600.0 * Math.pow(interiorVolume / 27.0, 0.65) *
                (1.0 + (sourceKelvin - BOILING_POINT) * 0.0015);
        long rounded = Math.round(steam);
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, rounded));
    }

    /**
     * Source warming increment:
     * {@code max(1, 1 + ((source - internal) >> 7) - (volume >> 6))}.
     *
     * <p>The source uses an arithmetic right shift, so a colder source simply reduces the increment
     * and the lower bound of one keeps the boiler warming towards the source.</p>
     */
    public static int heatIncrement(int internalK, int sourceK, int interiorVolume) {
        int volume = Math.max(0, interiorVolume);
        long delta = (long) sourceK - internalK;
        long increment = 1L + (delta >> 7) - (volume >> 6);
        return (int) Math.max(1L, Math.min(Integer.MAX_VALUE, increment));
    }

    /** Source idle cooling: {@code (int) sqrt(interiorVolume)}. */
    public static int heatReduction(int interiorVolume) {
        int volume = Math.max(0, interiorVolume);
        return (int) Math.sqrt(volume);
    }

    /**
     * Source HU-per-steam ratio: {@code 1} at and above {@link #MIN_HEAT_RATIO_TEMPERATURE},
     * otherwise {@code 4 - 3 * ((internal - 373) / 600)}.
     *
     * <p>The result is a multiplier; HU spent is {@code generatedSteam * ratio}. Below boiling the
     * source formula yields a ratio above four, but no steam is generated there, so no HU is spent.
     */
    public static double heatRatio(int internalK) {
        if (internalK >= MIN_HEAT_RATIO_TEMPERATURE) return 1.0;
        return 4.0 - 3.0 * ((internalK - (double) BOILING_POINT) / 600.0);
    }

    /**
     * Exact integer numerator of {@link #heatRatio(int)} over the denominator {@code 200}.
     *
     * <p>{@code 4 - 3 * (internal - 373) / 600} in units of {@code 1/200 HU} is
     * {@code 1173 - internal}; at and above {@link #MIN_HEAT_RATIO_TEMPERATURE} the ratio is
     * exactly one, i.e. numerator {@code 200}. For the runtime generation range
     * {@code internal > 373} this is always in {@code 200..799}.</p>
     *
     * <p>Below boiling the source formula still yields a larger numerator; no steam is generated
     * there, so the runtime never spends it. The extreme negative input is clamped to
     * {@link Integer#MAX_VALUE} so this helper cannot overflow an {@code int}.</p>
     */
    public static int heatRatioNumerator(int internalK) {
        if (internalK >= MIN_HEAT_RATIO_TEMPERATURE) return 200;
        long numerator = 1173L - internalK;
        return (int) Math.min(Integer.MAX_VALUE, numerator);
    }

    /**
     * Plans the exact HU debit for one boiler generation tick, including the fractional carry.
     *
     * <p>The source heat ratio is rational: {@code numerator / 200} HU per generated steam mB.
     * A double multiplication would round a fractional cost away or charge a whole extra HU when
     * the bank only has part of it. This planner keeps the prepaid fraction in
     * {@code heatCredit} (units of {@code 1/200 HU}, valid {@code 0..199}) and charges only the
     * largest integer HU amount the shared bank really holds:</p>
     * <pre>
     * availableUnits = min(bankStored * 200 + heatCredit, theoreticalSteam * numerator + heatCredit)
     * actualSteam    = min(theoreticalSteam, availableUnits / numerator)
     * chargeHU       = max(0, ceil((actualSteam * numerator - heatCredit) / 200))
     * newCredit      = heatCredit + chargeHU * 200 - actualSteam * numerator
     * </pre>
     *
     * <p>When no whole steam mB is affordable, nothing is charged and the bank and credit are
     * returned unchanged. Under-heat therefore spends only the true budget of the actual integer
     * steam and keeps the unused HU. The multiplication bound is at most
     * {@code Integer.MAX_VALUE * 2147484821}, which fits in a {@code long}, and the stored HU is
     * first capped to the amount the theoretical output can consume, so no step overflows.</p>
     *
     * @param theoreticalSteam heat-afforded theoretical steam before the bank budget is applied
     * @param internalK        boiler internal temperature in kelvin
     * @param bankStored       exact shared heat bank HU
     * @param heatCredit       prepaid fractional HU in {@code 1/200} units, normally {@code 0..199}
     * @return actual integer steam, HU to drain and the new fractional credit
     */
    public static HeatUse planHeat(int theoreticalSteam, int internalK, long bankStored,
                                   int heatCredit) {
        int theoretical = Math.max(0, theoreticalSteam);
        int credit = (int) Math.max(0L, Math.min(199L, heatCredit));
        if (theoretical == 0) return new HeatUse(0, 0L, credit);

        long numerator = internalK >= MIN_HEAT_RATIO_TEMPERATURE ? 200L :
                1173L - (long) internalK;
        // empirical runtime range is 200..799; below-boiling values are larger but still fit.
        long needUnits = (long) theoretical * numerator;
        long unitCap = needUnits + credit;
        // The stored HU only has to cover the theoretical output; cap before multiplying.
        long maxStoredNeeded = unitCap / 200L + 1L;
        long stored = Math.max(0L, Math.min(bankStored, maxStoredNeeded));
        long availableUnits = Math.min(stored * 200L + credit, unitCap);
        int actualSteam = (int) Math.min((long) theoretical, availableUnits / numerator);
        if (actualSteam <= 0) return new HeatUse(0, 0L, credit);

        long requiredUnits = (long) actualSteam * numerator;
        long deficit = requiredUnits - credit;
        long chargeHU = deficit <= 0L ? 0L : (deficit + 199L) / 200L;
        long newCredit = credit + chargeHU * 200L - requiredUnits;
        return new HeatUse(actualSteam, chargeHU, (int) newCredit);
    }

    /**
     * Source steam/exhaust split of one generated batch.
     *
     * <p>Below {@link #STEAM_EXHAUST_POINT} the exhaust share is
     * {@code generated * (573 - internal) / 200}; the rest is ordinary steam. Multiplication uses a
     * {@code long} intermediate and the result is clamped to {@code [0, generated]} so the two
     * outputs always add up to the generated amount.</p>
     */
    public static SteamSplit splitSteam(int generatedSteam, int internalK) {
        int generated = Math.max(0, generatedSteam);
        long exhaust = 0L;
        if (internalK < STEAM_EXHAUST_POINT) {
            exhaust = (long) generated * (STEAM_EXHAUST_POINT - (long) internalK) /
                    (STEAM_EXHAUST_POINT - BOILING_POINT);
        }
        exhaust = Math.max(0L, Math.min(generated, exhaust));
        int exhaustSteam = (int) exhaust;
        return new SteamSplit(generated - exhaustSteam, exhaustSteam);
    }

    /**
     * Source water accounting, expressed as a pure plan instead of a tank transaction.
     *
     * <p>The returned plan is exactly the source algorithm:</p>
     * <pre>
     * amount = (generated + 160) / 160;
     * credit += amount * 160 - generated;
     * amount -= credit / 160;
     * credit %= 160;
     * </pre>
     *
     * <p>For a valid carry of {@code 0..159} this is algebraically
     * {@code needed = max(0, ceil((generated - carry) / 160))} and
     * {@code newCredit = carry + needed * 160 - generated}. The caller owns the actual water
     * drain/credit persistence; this helper never touches NBT and does not reproduce the source
     * {@code * 1000} persistence quirk.</p>
     *
     * @param generated    steam mB generated this tick
     * @param excessWater  water carry in steam units, normally 0..159
     * @return water amount to drain and the new carry
     */
    public static WaterUse planWater(int generated, int excessWater) {
        int steam = Math.max(0, generated);
        long amount = (steam + (long) STEAM_PER_WATER) / STEAM_PER_WATER;
        long credit = excessWater + amount * STEAM_PER_WATER - steam;
        amount -= credit / STEAM_PER_WATER;
        credit %= STEAM_PER_WATER;
        if (amount < 0L) amount = 0L;
        if (credit < 0L) credit = Math.floorMod(credit, (long) STEAM_PER_WATER);
        return new WaterUse((int) amount, (int) credit);
    }

    /** The two fluid outputs of one generation tick. */
    public record SteamSplit(int steam, int exhaust) {}

    /** Water to drain and the carry to keep, in steam units. */
    public record WaterUse(int amount, int newExcess) {}

    /**
     * Exact HU plan for one generation tick.
     *
     * @param steam     actual integer steam to generate
     * @param heatCharge HU to drain from the shared bank ({@code 0} when no steam is affordable)
     * @param heatCredit new prepaid fractional HU in {@code 1/200} units, {@code 0..199}
     */
    public record HeatUse(int steam, long heatCharge, int heatCredit) {}
}
