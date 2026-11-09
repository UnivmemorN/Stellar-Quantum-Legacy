package dev.stellarquantum.steam;

/**
 * Immutable working parameters of the four GTSteam 1.9 primitive combustors.
 *
 * <p>The 1.9 source carries these values in {@code PrimitiveCombustorType}: two pressures
 * (900 HU/t at 473 K, 1200 HU/t at 873 K), a runtime multiplier of 4 for the low pressure
 * builds and 3 for the high pressure ones, and the fuel family (solid furnace fuel or the
 * native gas turbine map plus the addon 1.9 semi-fluid map). The enum deliberately contains
 * only numbers: block selection lives in {@link PrimitiveCombustorBlocks}, so the profile can
 * be read by recipes and tests without touching the block registry.</p>
 */
public enum PrimitiveCombustorProfile {

    // Source: low pressure solid fuel (900 HU/t, maximum 473 K, burn time x4).
    LOW_PRESSURE_SOLID(900, 473, false, false, 4),
    // Source: low pressure liquid fuel (900 HU/t, maximum 473 K, burn time x4).
    LOW_PRESSURE_FLUID(900, 473, false, true, 4),
    // Source: high pressure solid fuel (1200 HU/t, maximum 873 K, burn time x3).
    HIGH_PRESSURE_SOLID(1200, 873, true, false, 3),
    // Source: high pressure liquid fuel (1200 HU/t, maximum 873 K, burn time x3).
    HIGH_PRESSURE_FLUID(1200, 873, true, true, 3);

    private final int heatPerTick;
    private final int maxTemperature;
    private final boolean highPressure;
    private final boolean fluidFuel;
    private final int runtimeMultiplier;

    PrimitiveCombustorProfile(int heatPerTick, int maxTemperature, boolean highPressure,
                              boolean fluidFuel, int runtimeMultiplier) {
        this.heatPerTick = heatPerTick;
        this.maxTemperature = maxTemperature;
        this.highPressure = highPressure;
        this.fluidFuel = fluidFuel;
        this.runtimeMultiplier = runtimeMultiplier;
    }

    /** Nominal heat produced per burning tick, before the throttle multiplier. */
    public int heatPerTick() {
        return heatPerTick;
    }

    /** Theoretical temperature ceiling of this pressure grade (473 K / 873 K). */
    public int maxTemperature() {
        return maxTemperature;
    }

    /** True for the high pressure grade (873 K, +2 K warm-up per tick). */
    public boolean highPressure() {
        return highPressure;
    }

    /** True when this combinor burns liquids, false when it burns furnace fuels. */
    public boolean fluidFuel() {
        return fluidFuel;
    }

    /** Source {@code runtimeBoost}: 4 for low pressure, 3 for high pressure. */
    public int runtimeMultiplier() {
        return runtimeMultiplier;
    }
}
