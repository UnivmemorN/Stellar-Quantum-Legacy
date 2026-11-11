package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.common.data.GTBlocks;
import net.minecraft.world.level.block.Block;

import java.util.function.Supplier;

/**
 * Immutable parameter set of the six GTSteam 1.9 industrial combustors.
 *
 * <p>The source registers four solid/fluid {@code MetaTileEntityLargeCombustor} variants through
 * {@code CombustorType} (Bronze, Steel, Titanium, Tungstensteel) and two fluid-only
 * {@code MetaTileEntityCombustionCombustor} variants. The fuel engines reuse the Titanium and
 * Tungstensteel working values but take the engine intake casing; the extreme one is the
 * Tungstensteel engine. Every number and block below is the source value:</p>
 * <ul>
 *     <li>{@code heatPerTick}: 1200 / 1800 / 3600 / 7200 HU/t;</li>
 *     <li>{@code maxTemperature}: 1073 / 1273 / 1473 / 1673 K (theoretical preheat ceiling);</li>
 *     <li>{@code runtimeBoost}: x2 / x1.5 / x1.2 / x1.0 burn duration (the fuel engines reuse
 *     the matching Titanium / Tungstensteel multiplier);</li>
 *     <li>{@code extreme}: true only for the extreme fuel engine, which is the source
 *     {@code combustorType == TUNGSTENSTEEL} engine and uses the +6 K warm-up step;</li>
 *     <li>casing, firebox and pipe: the source {@code CombustorType} block states;</li>
 *     <li>intake: the regular or extreme engine intake casing for the two fuel engines.</li>
 * </ul>
 *
 * <p>The enum is constructor-owned configuration, not persisted state. It deliberately carries
 * no structure geometry: {@link IndustrialCombustorMachine} builds the pattern and
 * {@link IndustrialCombustors} builds the definitions.</p>
 *
 * <p>The block references are stored as lazy {@link Supplier}s because the enum class initializes
 * while GTM registers its machines, before Forge's block registry event. Calling
 * {@code BlockEntry#get()} in the constructor would therefore resolve a block that is not
 * registered yet; each block getter dereferences on demand instead.</p>
 */
public enum IndustrialCombustorProfile {

    BRONZE("large_bronze_combustor", 1200, 1073, 200, false, false,
            PartCasing.STEAM, GTBlocks.FIREBOX_BRONZE,
            GTBlocks.CASING_BRONZE_PIPE, null),
    STEEL("large_steel_combustor", 1800, 1273, 150, false, false,
            PartCasing.THERMAL, GTBlocks.FIREBOX_STEEL,
            GTBlocks.CASING_STEEL_PIPE, null),
    TITANIUM("large_titanium_combustor", 3600, 1473, 120, false, false,
            PartCasing.TITANIUM, GTBlocks.FIREBOX_TITANIUM,
            GTBlocks.CASING_TITANIUM_PIPE, null),
    TUNGSTENSTEEL("large_tungstensteel_combustor", 7200, 1673, 100, false, false,
            PartCasing.TUNGSTENSTEEL, GTBlocks.FIREBOX_TUNGSTENSTEEL,
            GTBlocks.CASING_TUNGSTENSTEEL_PIPE, null),
    // Source CombustionCombustor uses CombustorType.TITANIUM and the regular engine intake.
    COMBUSTION("combustion_combustor", 3600, 1473, 120, true, false,
            PartCasing.TITANIUM, GTBlocks.FIREBOX_TITANIUM,
            GTBlocks.CASING_TITANIUM_PIPE, GTBlocks.CASING_ENGINE_INTAKE),
    // Source ExtremeCombustionCombustor uses CombustorType.TUNGSTENSTEEL and the extreme intake.
    EXTREME_COMBUSTION("extreme_combustion_combustor", 7200, 1673, 100, true, true,
            PartCasing.TUNGSTENSTEEL, GTBlocks.FIREBOX_TUNGSTENSTEEL,
            GTBlocks.CASING_TUNGSTENSTEEL_PIPE, GTBlocks.CASING_EXTREME_ENGINE_INTAKE);

    private final String id;
    private final int heatPerTick;
    private final int maxTemperature;
    private final int runtimeBoostPercent;
    private final boolean fuelEngine;
    private final boolean extreme;
    private final PartCasing partCasing;
    private final Supplier<? extends Block> firebox;
    private final Supplier<? extends Block> pipe;
    /** {@code null} for the four large combustors, which have no intake casing. */
    private final Supplier<? extends Block> intake;

    IndustrialCombustorProfile(String id, int heatPerTick, int maxTemperature,
                               int runtimeBoostPercent, boolean fuelEngine, boolean extreme,
                               PartCasing partCasing, Supplier<? extends Block> firebox,
                               Supplier<? extends Block> pipe, Supplier<? extends Block> intake) {
        this.id = id;
        this.heatPerTick = heatPerTick;
        this.maxTemperature = maxTemperature;
        this.runtimeBoostPercent = runtimeBoostPercent;
        this.fuelEngine = fuelEngine;
        this.extreme = extreme;
        this.partCasing = partCasing;
        this.firebox = firebox;
        this.pipe = pipe;
        this.intake = intake;
    }

    /** Modern registry id, equal to the production blueprint name. */
    public String id() {
        return id;
    }

    /** Nominal heat produced per burning tick, before the throttle multiplier. */
    public int heatPerTick() {
        return heatPerTick;
    }

    /** Theoretical preheat ceiling in K; the attached heat hatch may clip it lower. */
    public int maxTemperature() {
        return maxTemperature;
    }

    /**
     * Source {@code runtimeBoost}, kept as the exact source expressions: {@code ticks * 2},
     * {@code ticks * 150 / 100}, {@code ticks * 120 / 100} and the identity for the
     * Tungstensteel grade. The two fuel engines follow their Titanium/Tungstensteel grade.
     *
     * <p>The multiplication is widened to {@code long} so a burn duration above 21,474,836 ticks
     * cannot overflow even at x1 and about 1,073,741,823 ticks at x2; the result saturates at
     * {@link Integer#MAX_VALUE}. Integer truncation before the saturation still matches the
     * source.</p>
     */
    public int runtimeBoost(int ticks) {
        long boosted = switch (this) {
            case BRONZE -> (long) ticks * 2L;
            case STEEL, TITANIUM, COMBUSTION -> (long) ticks * runtimeBoostPercent / 100L;
            case TUNGSTENSTEEL, EXTREME_COMBUSTION -> ticks;
        };
        return boosted > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) boosted;
    }

    /** True for the two fluid-only combustion combustors, false for the four large ones. */
    public boolean fuelEngine() {
        return fuelEngine;
    }

    /** True only for the extreme fuel engine, which uses the +6 K warm-up step. */
    public boolean extreme() {
        return extreme;
    }

    /** Main structural casing, resolved from the lazy registry reference. */
    public Block casing() {
        return partCasing.block();
    }

    /** Wall material shared by the pattern and the formed parts. */
    PartCasing partCasing() {
        return partCasing;
    }

    /** Structural firebox casing, resolved from the lazy registry reference. */
    public Block firebox() {
        return firebox.get();
    }

    /** Structural pipe casing, resolved from the lazy registry reference. */
    public Block pipe() {
        return pipe.get();
    }

    /**
     * Engine intake casing of the two fluid-only combustors, resolved from the lazy registry
     * reference. The four large combustors have no intake casing in the source structure, so they
     * report their main casing here; callers must branch on {@link #fuelEngine()} before using it
     * as an actual intake.
     */
    public Block intake() {
        return intake != null ? intake.get() : casing();
    }
}
