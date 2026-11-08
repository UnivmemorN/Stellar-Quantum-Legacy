package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties;
import com.gregtechceu.gtceu.api.machine.steam.SimpleSteamMachine;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The two legacy GTQT 1.9 core steam vulcanizing presses used by the rubber chain.
 *
 * <p>These are GTM's own {@link SimpleSteamMachine} low and high pressure blocks, registered
 * through this mod's {@link GTSteamModern#REGISTRATE} instead of GTM's default machine
 * registrar.  That reuses GTM's steam working, venting, steam consumption and low pressure
 * double-time rules verbatim: the bronze press runs the 200 tick base recipe in 400 ticks and
 * the steel press in 200 ticks.  The pair is intentionally limited to these two pressures, no
 * electric press tiers are ported.</p>
 */
public final class VulcanizingPresses {
    public static final MachineDefinition BRONZE = press("bronze_vulcanizing_press", "Bronze Steam Vulcanizing Press",
            false);
    public static final MachineDefinition STEEL = press("steel_vulcanizing_press", "Steel Steam Vulcanizing Press",
            true);
    /** Public definition list for follow-up survival-chain game tests. */
    public static final List<MachineDefinition> DEFINITIONS = List.of(BRONZE, STEEL);

    private VulcanizingPresses() {}

    public static void init() {
        // Loading this class registers the definitions during GTM's machine registry event.
    }

    private static MachineDefinition press(String name, String langValue, boolean highPressure) {
        return GTSteamModern.REGISTRATE
                .machine(name, holder -> new SimpleSteamMachine(holder, highPressure))
                .tier(highPressure ? GTValues.LV : GTValues.ULV)
                .langValue(langValue)
                .rotationState(RotationState.ALL)
                .recipeType(VulcanizingRecipes.VULCANIZING_RECIPES)
                .recipeModifier(SimpleSteamMachine::recipeModifier)
                .modelProperty(GTMachineModelProperties.VENT_DIRECTION, RelativeDirection.BACK)
                .workableSteamHullModel(highPressure, GTCEu.id("block/machines/forming_press"))
                .tooltips(Component.translatable("stellar_quantum_steam.machine." + name + ".tooltip"))
                .register();
    }
}
