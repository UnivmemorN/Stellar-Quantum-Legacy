package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTValues;

/**
 * Immutable parameter set of one GTSteam 1.9 combustor variant.
 *
 * <p>The source registered six families of six materials each. The material index is the voltage
 * tier used by the source constructor ({@code i + 1}, so Lead is LV/tier 1), and the dense
 * ("high pressure") flag doubles the fuel heat step, the temperature step and the base output and
 * shortens the cooldown interval. Every formula below is taken verbatim from the 1.9
 * {@code Combustor} hierarchy:</p>
 * <ul>
 *     <li>{@code capacity = V[tier] * 64}</li>
 *     <li>{@code maxTemperature = (tier + 1) * 200 + 273}</li>
 *     <li>{@code outputLimit = V[tier] * 20}</li>
 *     <li>{@code heatPerFuelStep = V[tier - 1] * (dense ? 2 : 1) * 12}</li>
 *     <li>{@code temperaturePerFuelStep = tier * (dense ? 10 : 5)}</li>
 * </ul>
 *
 * <p>The profile is constructor-owned configuration, not persisted state: it is fully derived
 * from the material tier and the dense flag encoded in the machine definition.</p>
 *
 * @param kind  fuel family (coal, lava or solar)
 * @param tier  voltage tier of the source material, 1 (Lead) through 6 (Titanium)
 * @param dense {@code true} for the dense / double-plate high-pressure variant
 */
public record HeatSourceProfile(Kind kind, int tier, boolean dense) {

    /** Fuel family of a heat source. */
    public enum Kind {
        COAL,
        LAVA,
        SOLAR
    }

    public HeatSourceProfile {
        if (kind == null) throw new IllegalArgumentException("kind must not be null");
        if (tier < 1 || tier > 6) {
            // The source catalogue is Lead, Bronze, Steel, Invar, Chrome, Titanium (tiers 1..6).
            // Keeping the bound here also keeps every formula in int range.
            throw new IllegalArgumentException("tier out of range: " + tier);
        }
    }

    /** Heat storage capacity in HU. */
    public long capacity() {
        return GTValues.V[tier] * 64L;
    }

    /** Maximum temperature in K. */
    public int maxTemperature() {
        return (tier + 1) * 200 + 273;
    }

    /** Maximum external heat output in HU per tick. */
    public long outputLimit() {
        return GTValues.V[tier] * 20L;
    }

    /** Heat added by one 12-tick fuel step. */
    public int heatPerFuelStep() {
        return (int) (GTValues.V[tier - 1] * (dense ? 2L : 1L) * 12L);
    }

    /** Temperature added by one heating fuel step in K. */
    public int temperaturePerFuelStep() {
        return tier * (dense ? 10 : 5);
    }

    /** Base heat produced every ten ticks while hot enough, before the temperature ratio. */
    public int baseHeatOutput() {
        return switch (kind) {
            case COAL -> dense ? 160 : 80;
            case LAVA -> dense ? 320 : 160;
            case SOLAR -> dense ? 160 : 80;
        };
    }

    /** Ticks between two cooldown temperature drops. */
    public int cooldownInterval() {
        return switch (kind) {
            case COAL -> dense ? 40 : 45;
            case LAVA -> dense ? 40 : 45;
            case SOLAR -> dense ? 50 : 45;
        };
    }

    /** Temperature drop per cooldown step in K. */
    public int cooldownRate() {
        return switch (kind) {
            case COAL -> 5;
            case LAVA -> 1;
            case SOLAR -> 3;
        };
    }

    /** Coal and lava sources output upwards; solar sources output through their rear face. */
    public boolean outputsUpwards() {
        return kind != Kind.SOLAR;
    }
}
