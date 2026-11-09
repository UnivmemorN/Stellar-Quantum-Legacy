package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties;
import com.gregtechceu.gtceu.api.machine.steam.SimpleSteamMachine;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.List;

/**
 * The first bronze pressure block batch: steam ejector, vacuum chamber and pressure pipe.
 *
 * <p>{@link #init()} deliberately only loads this class; the definitions register in the class
 * initializer during GTM's machine registration listener, exactly like the other block sets in
 * this addon. The addon entry point must call it from that listener.</p>
 */
public final class BronzePressureMachines {
    public static final double EARTH_PRESSURE = IPressureContainer.EARTH_PRESSURE;
    public static final double NOMINAL_VACUUM_PRESSURE = IPressureContainer.NOMINAL_VACUUM_PA;

    public static final MachineDefinition BRONZE_STEAM_EJECTOR = GTSteamModern.REGISTRATE
            .machine("bronze_steam_ejector", BronzeSteamEjectorMachine::new)
            .tier(GTValues.ULV)
            .langValue("Bronze Steam Ejector")
            .tooltips(Component.translatable("stellar_quantum_steam.machine.bronze_steam_ejector.tooltip"))
            .rotationState(RotationState.ALL)
            .modelProperty(GTMachineModelProperties.VENT_DIRECTION, RelativeDirection.FRONT)
            .modelProperty(BronzeSteamEjectorMachine.SUCTION_SIDE, RelativeDirection.BACK)
            .workableSteamHullModel(false, GTCEu.id("block/machines/compressor"))
            .register();

    public static final MachineDefinition BRONZE_VACUUM_CHAMBER = GTSteamModern.REGISTRATE
            .machine("bronze_vacuum_chamber", BronzeVacuumChamberMachine::new)
            .tier(GTValues.ULV)
            .langValue("Bronze Vacuum Chamber")
            .tooltips(Component.translatable("stellar_quantum_steam.machine.bronze_vacuum_chamber.tooltip"))
            .rotationState(RotationState.ALL)
            .recipeType(BronzePressureRecipes.VACUUM_CHAMBER_RECIPES)
            .recipeModifier(SimpleSteamMachine::recipeModifier)
            .modelProperty(GTMachineModelProperties.VENT_DIRECTION, RelativeDirection.BACK)
            .workableSteamHullModel(false, GTCEu.id("block/machines/forming_press"))
            .register();

    public static final MachineDefinition BRONZE_PRESSURE_PIPE = GTSteamModern.REGISTRATE
            .machine("bronze_pressure_pipe", BronzePressurePipeMachine::new)
            .tier(GTValues.ULV)
            .langValue("Bronze Pressure Pipe")
            .tooltips(Component.translatable("stellar_quantum_steam.machine.bronze_pressure_pipe.tooltip"))
            .rotationState(RotationState.NONE)
            .shape(Shapes.box(5.0D / 16.0D, 5.0D / 16.0D, 5.0D / 16.0D,
                    11.0D / 16.0D, 11.0D / 16.0D, 11.0D / 16.0D))
            .modelProperty(BronzePressurePipeMachine.LINK_DOWN, false)
            .modelProperty(BronzePressurePipeMachine.LINK_UP, false)
            .modelProperty(BronzePressurePipeMachine.LINK_NORTH, false)
            .modelProperty(BronzePressurePipeMachine.LINK_SOUTH, false)
            .modelProperty(BronzePressurePipeMachine.LINK_WEST, false)
            .modelProperty(BronzePressurePipeMachine.LINK_EAST, false)
            // The pipe's multipart machine model is handwritten; reference it as-is so datagen emits
            // only the blockstate instead of a model that would become its own parent.
            .blockModel((ctx, prov) -> prov.simpleBlock(ctx.get(),
                    prov.models().getExistingFile(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID,
                            "block/machine/bronze_pressure_pipe"))))
            .hasBER(false)
            .register();

    public static final List<MachineDefinition> DEFINITIONS =
            List.of(BRONZE_STEAM_EJECTOR, BRONZE_VACUUM_CHAMBER, BRONZE_PRESSURE_PIPE);

    private BronzePressureMachines() {}

    public static void init() {
        // Loading this class registers the three definitions.
    }
}
