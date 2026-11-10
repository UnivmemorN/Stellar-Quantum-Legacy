package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Registration of the six GTSteam 1.9 industrial combustors (source ids 304-309).
 *
 * <ul>
 *     <li>{@code large_bronze_combustor}, {@code large_steel_combustor},
 *     {@code large_titanium_combustor}, {@code large_tungstensteel_combustor}: the four
 *     solid/fluid large combustors;</li>
 *     <li>{@code combustion_combustor}, {@code extreme_combustion_combustor}: the two
 *     fluid-only combustion combustors.</li>
 * </ul>
 *
 * <p>Both families are source custom-tick controllers, not recipe-map machines, so the
 * {@code DUMMY_RECIPES} type only satisfies the multiblock builder. The four large combustors also
 * advertise the addon {@link IndustrialCombustorFuels#SEMI_FLUID_FUELS} map for EMI, while the two
 * fuel engines stay on the dummy type because they burn the native combustion generator map.
 * Working values, structure geometry and the controller tick are owned by
 * {@link IndustrialCombustorMachine}; this class only supplies the six definitions, the source
 * block palette and the creative-tab list.</p>
 *
 * <p>Source ids use dots ({@code large_combustor.bronze}); the modern port uses the audited flat
 * ids above, which are also the production blueprint names.</p>
 */
public final class IndustrialCombustors {

    public static final MultiblockMachineDefinition LARGE_BRONZE_COMBUSTOR =
            build(IndustrialCombustorProfile.BRONZE);
    public static final MultiblockMachineDefinition LARGE_STEEL_COMBUSTOR =
            build(IndustrialCombustorProfile.STEEL);
    public static final MultiblockMachineDefinition LARGE_TITANIUM_COMBUSTOR =
            build(IndustrialCombustorProfile.TITANIUM);
    public static final MultiblockMachineDefinition LARGE_TUNGSTENSTEEL_COMBUSTOR =
            build(IndustrialCombustorProfile.TUNGSTENSTEEL);
    public static final MultiblockMachineDefinition COMBUSTION_COMBUSTOR =
            build(IndustrialCombustorProfile.COMBUSTION);
    public static final MultiblockMachineDefinition EXTREME_COMBUSTION_COMBUSTOR =
            build(IndustrialCombustorProfile.EXTREME_COMBUSTION);

    /** The six controllers in source registration order (ids 304-309). */
    public static final List<MultiblockMachineDefinition> CONTROLLERS = List.of(
            LARGE_BRONZE_COMBUSTOR, LARGE_STEEL_COMBUSTOR, LARGE_TITANIUM_COMBUSTOR,
            LARGE_TUNGSTENSTEEL_COMBUSTOR, COMBUSTION_COMBUSTOR, EXTREME_COMBUSTION_COMBUSTOR);

    private IndustrialCombustors() {}

    private static MultiblockMachineDefinition build(IndustrialCombustorProfile profile) {
        List<Component> tooltips = new ArrayList<>();
        tooltips.add(Component.translatable(
                "stellar_quantum_steam.machine.industrial_combustor.stats",
                profile.heatPerTick(), profile.maxTemperature(), profile.runtimeBoost(100)));
        tooltips.add(Component.translatable(profile.fuelEngine()
                ? "stellar_quantum_steam.machine.industrial_combustor.fuel.fluid"
                : "stellar_quantum_steam.machine.industrial_combustor.fuel.solid"));
        tooltips.add(Component.translatable(
                "stellar_quantum_steam.machine.industrial_combustor.throttle_hint"));
        tooltips.add(Component.translatable(
                "stellar_quantum_steam.machine.industrial_combustor.preheat_hint"));
        tooltips.add(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"));

        return PartCasing.THERMAL.register(GTSteamModern.REGISTRATE
                .multiblock(profile.id(), holder -> new IndustrialCombustorMachine(holder, profile))
                .rotationState(RotationState.NON_Y_AXIS)
                .allowExtendedFacing(false)
                // The fuel engines expose their intake casing as the controller appearance,
                // exactly like MetaTileEntityCombustionCombustor.getCasingBlock(). MachineBuilder
                // only accepts a Supplier, so the block lookup stays deferred past registration.
                .appearanceBlock(profile.fuelEngine() ? profile::intake : profile::casing)
                .recipeTypes(recipeTypes(profile))
                .pattern(definition -> IndustrialCombustorMachine.pattern(definition, profile))
                .tooltips(tooltips)
                .workableCasingModel(casingTexture(profile), frontOverlay(profile)));
    }

    /** Registered types exposed to EMI; the stable dummy type always stays first. */
    private static GTRecipeType[] recipeTypes(IndustrialCombustorProfile profile) {
        // The stable dummy type stays first; EMI may additionally list the addon semi-fluid rows
        // for the four large combustors only.
        return profile.fuelEngine()
                ? new GTRecipeType[] { GTRecipeTypes.DUMMY_RECIPES }
                : new GTRecipeType[] { GTRecipeTypes.DUMMY_RECIPES,
                        IndustrialCombustorFuels.SEMI_FLUID_FUELS };
    }

    /** The source casing texture rendered by the controller after forming. */
    private static ResourceLocation casingTexture(IndustrialCombustorProfile profile) {
        return switch (profile) {
            case BRONZE -> GTCEu.id("block/casings/solid/machine_casing_bronze_plated_bricks");
            case STEEL -> GTCEu.id("block/casings/solid/machine_casing_solid_steel");
            case TITANIUM -> GTCEu.id("block/casings/solid/machine_casing_stable_titanium");
            case TUNGSTENSTEEL -> GTCEu.id("block/casings/solid/machine_casing_robust_tungstensteel");
            // The fuel engines expose the intake casing as their controller appearance.
            case COMBUSTION -> GTCEu.id("block/casings/pipe/machine_casing_engine_intake");
            case EXTREME_COMBUSTION ->
                    GTCEu.id("block/casings/pipe/machine_casing_extreme_engine_intake");
        };
    }

    /**
     * The front overlay. The four large combustors read as the matching large boiler; the fuel
     * engines read as the matching combustion engine.
     */
    private static ResourceLocation frontOverlay(IndustrialCombustorProfile profile) {
        return switch (profile) {
            case BRONZE -> GTCEu.id("block/multiblock/generator/large_bronze_boiler");
            case STEEL -> GTCEu.id("block/multiblock/generator/large_steel_boiler");
            case TITANIUM -> GTCEu.id("block/multiblock/generator/large_titanium_boiler");
            case TUNGSTENSTEEL -> GTCEu.id("block/multiblock/generator/large_tungstensteel_boiler");
            case COMBUSTION -> GTCEu.id("block/multiblock/generator/large_combustion_engine");
            case EXTREME_COMBUSTION ->
                    GTCEu.id("block/multiblock/generator/extreme_combustion_engine");
        };
    }

    public static void init() {
        // Loading this class registers the definitions during GTM's machine registry event.
    }
}
