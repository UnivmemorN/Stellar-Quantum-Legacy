package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;

import net.minecraft.network.chat.Component;

/**
 * The two LV steam process fluid hatches of the 1.9 steam multiblocks: one native LV fluid tank of
 * 16000 mB per hatch, registered under addon-scoped process-fluid abilities instead of the general
 * GTM fluid abilities. The legacy 1.9 source declares its own {@code getAbility}, while inherited
 * {@code getAbilities} may also expose ordinary abilities, so the old runtime is not asserted here.
 *
 * <p>Appearance: the GTSW reference places these parts with the ordinary {@code FLUID_IMPORT_HATCH}
 * and {@code FLUID_EXPORT_HATCH} of tier LV, so the model is the native GTM
 * {@code GTMachineUtils.registerFluidHatches} output at tier LV (LV voltage hull plus the fluid
 * hatch intake/discharge face). Only the machine id is addon-scoped; the checked-in model JSON is
 * that native generator output with the id replaced.</p>
 */
public final class SteamProcessHatches {

    /** Addon-scoped process-fluid input ability for {@link #IMPORT_HATCH}. */
    public static final PartAbility IMPORT_FLUIDS = new PartAbility("stellar_quantum_steam_import_fluids");
    /** Addon-scoped process-fluid output ability for {@link #EXPORT_HATCH}. */
    public static final PartAbility EXPORT_FLUIDS = new PartAbility("stellar_quantum_steam_export_fluids");

    public static final MachineDefinition IMPORT_HATCH = register("steam_import_hatch", IO.IN);
    public static final MachineDefinition EXPORT_HATCH = register("steam_export_hatch", IO.OUT);

    private SteamProcessHatches() {}

    static void init() {}

    private static MachineDefinition register(String id, IO io) {
        boolean isExport = io == IO.OUT;
        String hatchOverlay = isExport ? "overlay_fluid_hatch_output" : "overlay_fluid_hatch_input";
        String emissiveOverlay = isExport ? "overlay_pipe_out_emissive" : "overlay_pipe_in_emissive";
        return GTSteamModern.REGISTRATE
                .machine(id, holder -> new ProcessHatch(holder, io))
                .tier(GTValues.LV)
                .rotationState(RotationState.ALL)
                .abilities(isExport ? EXPORT_FLUIDS : IMPORT_FLUIDS)
                // Native fluid-hatch properties: the formed overlay layer and the paintable hull.
                .modelProperty(GTMachineModelProperties.IS_FORMED, false)
                // GTMachineUtils.registerFluidHatches calls colorOverlayTieredHullModel with a null
                // pipe overlay for the one-slot hatch; keep those exact builder arguments so the
                // LV tiered hull and the intake/discharge face match the native generated model.
                .colorOverlayTieredHullModel(
                        GTCEu.id("block/overlay/machine/" + hatchOverlay),
                        null,
                        GTCEu.id("block/overlay/machine/" + emissiveOverlay))
                .tooltips(Component.translatable("gtceu.universal.tooltip.fluid_storage_capacity",
                                FluidHatchPartMachine.getTankCapacity(
                                        FluidHatchPartMachine.INITIAL_TANK_CAPACITY_1X, GTValues.LV)))
                .allowCoverOnFront(true)
                .register();
    }

    /**
     * Keeps the 1.9 directional hatch: the native {@code swapIO()} would turn this into the general
     * GTM LV fluid hatch of the opposite direction and drop the addon-scoped process-fluid ability.
     */
    static final class ProcessHatch extends FluidHatchPartMachine {

        ProcessHatch(IMachineBlockEntity holder, IO io) {
            super(holder, GTValues.LV, io, INITIAL_TANK_CAPACITY_1X, 1);
        }

        @Override
        public boolean swapIO() {
            return false;
        }
    }
}
