package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTValues;

/**
 * Pure arithmetic of the 1.9 heat-multiblock overclock law, kept separate from
 * {@link ThermalProcessing} so the numbers can be checked without a game.
 *
 * <p>The legacy chain is reproduced exactly, including its unintuitive parts:</p>
 * <ol>
 *     <li>the virtual voltage tier is derived from temperature: below 473 K it is ULV,
 *     otherwise {@code (T - 273) / 200 - 1};</li>
 *     <li>the number of overclocks is {@code maximumTier - recipeTier}, minus one for a ULV
 *     recipe (no ULV overclocking); a machine whose maximum tier is LV or lower never
 *     overclocks;</li>
 *     <li>only when that count is positive does the legacy logic reset the working EU/t to
 *     {@code 1} and run the stock loop (duration x0.5, EU/t x4, stopping before a step that
 *     would exceed the budget or drop below one tick). If that loop stops immediately the
 *     recipe keeps EU/t {@code 1} instead of the parallel-batch EU/t;</li>
 *     <li>the stock loop truncates its accumulated duration to an integer <em>before</em> the
 *     temperature speed bonus is applied, so the two roundings must not be merged;</li>
 *     <li>required temperature and HU/t are derived from the post-overclock EU/t.</li>
 * </ol>
 *
 * <p>No method mutates its arguments and no method touches Minecraft, Forge or LDLib; only the
 * voltage table from GTM is read.</p>
 */
final class ThermalOverclock {

    /** At or above this temperature the virtual tier is no longer ULV. */
    static final int ULV_THRESHOLD_TEMPERATURE = 473;
    /** Kelvin per virtual voltage tier in the source {@code calculateBousCount()}. */
    static final int TEMPERATURE_PER_TIER = 200;
    /** Required temperature of a ULV (8 EU/t) recipe. */
    static final int BASE_REQUIRED_TEMPERATURE = 473;
    /** Absolute floor of the derived required temperature. */
    static final int MINIMUM_REQUIRED_TEMPERATURE = 373;
    /** The legacy overclock loop: duration / 2 and EU/t x4 per step. */
    static final double OVERCLOCK_DURATION_FACTOR = 0.5D;
    static final long OVERCLOCK_VOLTAGE_FACTOR = 4L;
    /** Every 200 K above the required temperature shortens the duration by another 10%. */
    static final double TEMPERATURE_DURATION_FACTOR = 0.9D;
    /** HU/t floor of a heat recipe, exactly as the source {@code Math.max(recipeEUt, 7)}. */
    static final long MINIMUM_HEAT_PER_TICK = 7L;
    static final int MINIMUM_DURATION = 1;

    private ThermalOverclock() {}

    /** Whole-tick overclock result: working EU/t and the truncated stock-loop duration. */
    record Result(long eu, int duration) {}

    /**
     * Legacy {@code calculateBousCount()}: the virtual voltage tier supplied by the current
     * temperature. Values below 473 K are clamped to ULV and values above the voltage table are
     * clamped to its last (MAX) tier.
     */
    static int virtualTier(int temperature) {
        if (temperature < ULV_THRESHOLD_TEMPERATURE) return GTValues.ULV;
        int tier = (temperature - 273) / TEMPERATURE_PER_TIER - 1;
        return Math.max(GTValues.ULV, Math.min(tier, GTValues.V.length - 1));
    }

    /**
     * Legacy {@code GTUtility.getTierByVoltage()}: the lowest tier whose voltage is at least the
     * given value. {@code 64 EU/t} therefore maps to MV (not LV), which is what keeps a 16x
     * parallel batch of 4 EU/t recipes from overclocking at 873 K.
     */
    static int tierByVoltage(long voltage) {
        if (voltage <= GTValues.V[GTValues.ULV]) return GTValues.ULV;
        // 62 - numberOfLeadingZeros(voltage - 1), halved: exactly GTUtility.getOCTierByVoltage.
        int tier = (62 - Long.numberOfLeadingZeros(voltage - 1L)) >> 1;
        return Math.min(tier, GTValues.V.length - 1);
    }

    /**
     * Legacy {@code getNumberOfOCs()}: number of stock overclocks the virtual tier allows for a
     * recipe whose parallel-scaled EU/t is {@code batchEU}. Zero when the maximum tier is LV or
     * lower, and one fewer for a ULV recipe.
     */
    static int overclockCount(int maximumTier, long batchEU) {
        if (maximumTier <= GTValues.LV) return 0;
        int recipeTier = tierByVoltage(batchEU);
        int numberOfOCs = maximumTier - recipeTier;
        if (recipeTier == GTValues.ULV) numberOfOCs--;
        return Math.max(0, numberOfOCs);
    }

    /**
     * Legacy {@code standardOC()} after {@code ocParams.setEut(1L)}.
     *
     * <p>When {@code overclockCount} is positive every overclock starts from EU/t 1 regardless of
     * the parallel batch, so a stopped loop leaves EU/t 1 (not the batch EU/t). The loop checks
     * both the voltage budget and the one-tick floor <em>before</em> applying a step, which is
     * why the duration is accumulated as a double and truncated only at the end. With a count of
     * zero the untouched batch EU/t and duration are returned.</p>
     */
    static Result standardOverclock(int overclockCount, long maxVoltage, long batchEU, int batchDuration) {
        if (overclockCount <= 0) return new Result(batchEU, batchDuration);

        double eut = 1.0D;
        double duration = batchDuration;
        int remaining = overclockCount;
        while (remaining-- > 0) {
            double potentialEU = eut * OVERCLOCK_VOLTAGE_FACTOR;
            if (potentialEU > maxVoltage) break;
            double potentialDuration = duration * OVERCLOCK_DURATION_FACTOR;
            if (potentialDuration < MINIMUM_DURATION) break;
            eut = potentialEU;
            duration = potentialDuration;
        }
        // The source casts to int here, before the temperature bonus is applied.
        return new Result((long) eut, (int) duration);
    }

    /** Legacy {@code recipeTemperature = max(473 + 200 * tier(EU/t), 373)}. */
    static int requiredTemperature(long postOverclockEU) {
        return Math.max(BASE_REQUIRED_TEMPERATURE + TEMPERATURE_PER_TIER * tierByVoltage(postOverclockEU),
                MINIMUM_REQUIRED_TEMPERATURE);
    }

    /** Legacy {@code bonusCount = (T - requiredT) / 200} (temperature is already sufficient). */
    static int temperatureBonus(int temperature, int requiredTemperature) {
        if (temperature <= requiredTemperature) return 0;
        return (temperature - requiredTemperature) / TEMPERATURE_PER_TIER;
    }

    /**
     * Legacy {@code newDuration = (int) (ocResult.duration() * 0.9^bonus)}. The input duration is
     * already the truncated overclock duration, and the result is clamped to one tick.
     */
    static int acceleratedDuration(int overclockDuration, int bonus) {
        if (overclockDuration <= 0) return MINIMUM_DURATION;
        if (bonus <= 0) return overclockDuration;
        double accelerated = overclockDuration * Math.pow(TEMPERATURE_DURATION_FACTOR, bonus);
        return Math.max(MINIMUM_DURATION, (int) accelerated);
    }

    /** Legacy {@code recipeHeat = max(recipeEUt, 7)}. */
    static long heatPerTick(long postOverclockEU) {
        return Math.max(MINIMUM_HEAT_PER_TICK, postOverclockEU);
    }

    /** Voltage budget of a virtual tier; always a valid index of the GTM voltage table. */
    static long budget(int virtualTier) {
        int tier = Math.max(GTValues.ULV, Math.min(virtualTier, GTValues.V.length - 1));
        return GTValues.V[tier];
    }
}
