package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Registration root of the first thermal batch: the lead coal combustor, the LV heat hatches and
 * the heat furnace.
 *
 * <p>{@link #INPUT_HEAT} and {@link #OUTPUT_HEAT} are new addon-scoped part abilities. The IDs are
 * prefixed so they can never collide with a future native GTM heat ability. Registration happens
 * during GTM's machine registry event; {@link #init()} only forces class loading from the shared
 * entrypoint.</p>
 */
public final class ThermalMachines {

    /** Addon-scoped heat input ability for {@link HeatHatchMachine}. */
    public static final PartAbility INPUT_HEAT = new PartAbility("stellar_quantum_steam_input_heat");
    /** Addon-scoped heat output ability for {@link HeatHatchMachine}. */
    public static final PartAbility OUTPUT_HEAT = new PartAbility("stellar_quantum_steam_output_heat");

    public static final MachineDefinition LEAD_COAL_COMBUSTOR = GTSteamModern.REGISTRATE
            .machine("coal_combustor_lead", LeadCoalCombustorMachine::new)
            .tier(GTValues.LV)
            .rotationState(RotationState.NON_Y_AXIS)
            .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
            .modelProperty(GTMachineModelProperties.IS_FORMED, false)
            .simpleModel(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "block/coal_combustor_lead"))
            .register();

    public static final MachineDefinition LV_HEAT_INPUT_HATCH = GTSteamModern.REGISTRATE
            .machine("lv_heat_input_hatch", holder -> new HeatHatchMachine(holder, false))
            .tier(GTValues.LV)
            .rotationState(RotationState.ALL)
            .abilities(INPUT_HEAT)
            .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
            .modelProperty(GTMachineModelProperties.IS_FORMED, false)
            .simpleModel(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "block/heat_hatch"))
            .register();

    public static final MachineDefinition LV_HEAT_OUTPUT_HATCH = GTSteamModern.REGISTRATE
            .machine("lv_heat_output_hatch", holder -> new HeatHatchMachine(holder, true))
            .tier(GTValues.LV)
            .rotationState(RotationState.ALL)
            .abilities(OUTPUT_HEAT)
            .modelProperty(GTMachineModelProperties.IS_FORMED, false)
            .simpleModel(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "block/heat_hatch"))
            .register();

    public static final MultiblockMachineDefinition HEAT_FURNACE = GTSteamModern.REGISTRATE
            .multiblock("heat_furnace", HeatFurnaceMachine::new)
            .rotationState(RotationState.ALL)
            .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
            .recipeType(GTRecipeTypes.FURNACE_RECIPES)
            .tooltips(Component.translatable("stellar_quantum_steam.machine.heat_furnace.heating_hint"))
            .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
            // Temperature, heat conversion and parallel policy are owned by the shared
            // ThermalProcessing implementation; never choose a formula here.
            .recipeModifier(ThermalProcessing.recipeModifier(HeatFurnaceMachine.PARALLEL_LIMIT), true)
            .pattern(HeatFurnaceMachine::pattern)
            .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                    GTCEu.id("block/machines/electric_furnace"))
            .register();

    /** Single-block machines of the batch, in creative-tab order. */
    public static final List<MachineDefinition> SINGLE_MACHINES =
            List.of(LEAD_COAL_COMBUSTOR, LV_HEAT_INPUT_HATCH, LV_HEAT_OUTPUT_HATCH);
    /** Controller machines of the batch. */
    public static final List<MultiblockMachineDefinition> CONTROLLERS = List.of(HEAT_FURNACE);

    private ThermalMachines() {}

    public static void init() {
        // Loading this class registers the definitions during GTM's machine registry event.
    }
}
