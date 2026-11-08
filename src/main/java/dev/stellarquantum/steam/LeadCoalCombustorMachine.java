package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

import javax.annotation.ParametersAreNonnullByDefault;

/**
 * The original GTSteam 1.9 lead coal combustor, now the tier-1 ordinary coal variant of the
 * generic {@link CoalCombustorMachine}.
 *
 * <p>The machine id ({@code coal_combustor_lead}), the class name, every previous public static
 * constant and every previous public getter are kept for save and API compatibility. The
 * persisted field names live in {@link HeatSourceMachine} unchanged, so old worlds keep their
 * fuel, cooling and burning state.</p>
 *
 * <p>Source parameters (all preserved): 2048 HU at up to 673 K, 640 HU/t output limit, 96 HU and
 * 5 K per heating step, 80 base heat output, 373 K minimum output temperature, 293 K ambient
 * temperature, cool-down interval 45 and rate 5 K. Heat is pushed only upwards.</p>
 */
@ParametersAreNonnullByDefault
public final class LeadCoalCombustorMachine extends CoalCombustorMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            LeadCoalCombustorMachine.class, CoalCombustorMachine.MANAGED_FIELD_HOLDER);

    /** Fixed source profile of this variant: ordinary coal at tier 1 (LV). */
    public static final HeatSourceProfile PROFILE = new HeatSourceProfile(HeatSourceProfile.Kind.COAL, 1, false);

    public static final long HEAT_CAPACITY = 2048L;
    public static final int MAX_TEMPERATURE = 673;
    public static final long HEAT_OUTPUT_LIMIT = 640L;
    /** Heat added by one 12-tick fuel step (V[ULV] * 12 in the source). */
    public static final int HEAT_PER_FUEL_STEP = 96;
    public static final int TEMPERATURE_PER_FUEL_STEP = 5;
    public static final int BASE_HEAT_OUTPUT = 80;
    public static final int COOLDOWN_INTERVAL = 45;
    public static final int COOLDOWN_RATE = 5;

    public LeadCoalCombustorMachine(IMachineBlockEntity holder) {
        super(holder, PROFILE);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }
}
