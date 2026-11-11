package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.client.renderer.machine.impl.BoilerMultiPartRender;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Objects;

/**
 * Registration of the four GTSteam 1.9 primitive combustors.
 *
 * <p>Registry ids equal the source machine ids:</p>
 * <ul>
 *     <li>{@code low_pressure_solid_combustor}</li>
 *     <li>{@code low_pressure_fluid_combustor}</li>
 *     <li>{@code high_pressure_solid_combustor}</li>
 *     <li>{@code high_pressure_fluid_combustor}</li>
 * </ul>
 *
 * <p>All four are custom controllers ({@link PrimitiveCombustorMachine}) because the source
 * does not run a recipe map: fuel is taken from native item/fluid maps by hand. The
 * {@code DUMMY_RECIPES} recipe type only satisfies the multiblock builder; no recipe logic is
 * created. Both fluid builds additionally advertise the native gas turbine map and the addon
 * 1.9 semi-fluid map for EMI, matching the source
 * {@code PrimitiveCombustorRecipeLogic.getJEIRecipeMapCategoryOverrides()}, while the solid
 * builds only keep the dummy type. {@link #CONTROLLERS} is the list the steam machine tab and
 * the creative tab consume.</p>
 */
public final class PrimitiveCombustors {

    public static final MultiblockMachineDefinition LOW_PRESSURE_SOLID =
            build(PrimitiveCombustorProfile.LOW_PRESSURE_SOLID);
    public static final MultiblockMachineDefinition LOW_PRESSURE_FLUID =
            build(PrimitiveCombustorProfile.LOW_PRESSURE_FLUID);
    public static final MultiblockMachineDefinition HIGH_PRESSURE_SOLID =
            build(PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID);
    public static final MultiblockMachineDefinition HIGH_PRESSURE_FLUID =
            build(PrimitiveCombustorProfile.HIGH_PRESSURE_FLUID);

    /** The four combustor definitions, in source order. */
    public static final List<MultiblockMachineDefinition> CONTROLLERS = List.of(
            LOW_PRESSURE_SOLID, LOW_PRESSURE_FLUID, HIGH_PRESSURE_SOLID, HIGH_PRESSURE_FLUID);

    private PrimitiveCombustors() {}

    private static MultiblockMachineDefinition build(PrimitiveCombustorProfile profile) {
        boolean highPressure = profile.highPressure();
        String id = (highPressure ? "high" : "low") + "_pressure_"
                + (profile.fluidFuel() ? "fluid" : "solid") + "_combustor";

        var tank = PrimitiveCombustorBlocks.tankFor(profile);
        var firebox = PrimitiveCombustorBlocks.fireboxFor(profile);

        ResourceLocation casingTexture = (highPressure ? PartCasing.THERMAL : PartCasing.STEAM).texture();
        ResourceLocation fireboxOverlay = GTCEu.id(highPressure
                ? "block/multiblock/generator/large_steel_boiler"
                : "block/multiblock/generator/large_bronze_boiler");

        var builder = GTSteamModern.REGISTRATE
                .multiblock(id, holder -> new PrimitiveCombustorMachine(holder, profile))
                .rotationState(RotationState.NON_Y_AXIS)
                .allowExtendedFacing(false)
                .appearanceBlock(tank)
                .recipeTypes(recipeTypes(profile))
                .pattern(definition -> PrimitiveCombustorMachine.pattern(definition, profile))
                .tooltips(Component.translatable("stellar_quantum_steam.machine.primitive_combustor.stats",
                        profile.heatPerTick(), profile.maxTemperature(), profile.runtimeMultiplier()))
                .tooltips(Component.translatable(profile.fluidFuel()
                        ? "stellar_quantum_steam.machine.primitive_combustor.fuel.fluid"
                        : "stellar_quantum_steam.machine.primitive_combustor.fuel.solid"))
                .tooltips(Component.translatable(
                        "stellar_quantum_steam.machine.primitive_combustor.throttle_hint"))
                .tooltips(Component.translatable(
                        "stellar_quantum_steam.machine.primitive_combustor.preheat_hint"))
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .workableCasingModel(casingTexture, fireboxOverlay);
        builder.partAppearance((controller, part, side) ->
                (part.self().getPos().getY() < controller.self().getPos().getY() ? firebox : tank)
                        .getDefaultState());
        // Both burn states use the same model as the surrounding static firebox blocks.
        builder.model(Objects.requireNonNull(builder.model()).andThen(model -> model.addDynamicRenderer(
                () -> new BoilerMultiPartRender(firebox.getDefaultState(), firebox.getDefaultState(),
                        tank.getDefaultState()))));
        return builder.register();
    }

    /** Registered types exposed to EMI; the stable dummy type always stays first. */
    private static GTRecipeType[] recipeTypes(PrimitiveCombustorProfile profile) {
        // The 1.9 source getJEIRecipeMapCategoryOverrides() lists both the gas turbine and the
        // semi-fluid generator fuel maps; only the two fluid controllers read them. The solid
        // builds must not claim a fluid fuel category.
        return profile.fluidFuel()
                ? new GTRecipeType[] { GTRecipeTypes.DUMMY_RECIPES,
                        GTRecipeTypes.GAS_TURBINE_FUELS,
                        IndustrialCombustorFuels.SEMI_FLUID_FUELS }
                : new GTRecipeType[] { GTRecipeTypes.DUMMY_RECIPES };
    }

    public static void init() {
        // Loading this class registers the definitions during GTM's machine registry event.
    }
}
