package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Locale;

/** The five real LV-to-IV latex collectors. */
public final class LatexCollectorMachines {
    public static final List<MachineDefinition> ALL = List.of(
            register(GTValues.LV), register(GTValues.MV), register(GTValues.HV),
            register(GTValues.EV), register(GTValues.IV));

    private LatexCollectorMachines() {}

    public static void init() {
        // Loading this class registers all five definitions during GTM's machine registry event.
    }

    private static MachineDefinition register(int tier) {
        String name = "latex_collector_" + GTValues.VN[tier].toLowerCase(Locale.ROOT);
        return GTSteamModern.REGISTRATE
                .machine(name, holder -> new LatexCollectorMachine(holder, tier))
                .tier(tier)
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeType(SteamRubberRecipes.SAP_COLLECTOR_RECIPES)
                .editableUI(SimpleTieredMachine.EDITABLE_UI_CREATOR.apply(GTCEu.id("sap_collector"),
                        SteamRubberRecipes.SAP_COLLECTOR_RECIPES))
                .workableTieredHullModel(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID,
                        "block/machines/sap_collector"))
                .tooltips(Component.translatable("stellar_quantum_steam.machine.latex_collector.tooltip"))
                .register();
    }
}
