package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.utils.FormattingUtil;
import it.unimi.dsi.fastutil.ints.Int2IntFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * The four ULV generator single blocks from GTSteam 1.9.
 *
 * <p>The machines reuse GTM's {@link SimpleGeneratorMachine}; the fuel values are the 1.9
 * primitive fuel recipes registered by {@link UlvRecipeTypes}.  Tank sizes keep the 1.9
 * functions ({@code 2000} mB for the steam turbine, {@code 1000} mB for the others).</p>
 */
public final class UlvGenerators {
    public static final List<MachineDefinition> DEFINITIONS = List.of(
            generator("steam_turbine", "steam_turbine", UlvRecipeTypes.STEAM_TURBINE_FUELS,
                    tier -> 2000, 0.0f),
            generator("gas_turbine", "gas_turbine", UlvRecipeTypes.GAS_TURBINE_FUELS,
                    tier -> 1000, 0.1f),
            generator("combustion_generator", "combustion", UlvRecipeTypes.COMBUSTION_GENERATOR_FUELS,
                    tier -> 1000, 0.1f),
            generator("semi_fluid_generator", "combustion", UlvRecipeTypes.SEMI_FLUID_GENERATOR_FUELS,
                    tier -> 1000, 0.1f));

    private UlvGenerators() {}

    public static void init() {
        // Loading this class registers the definitions during GTM's machine registry event.
    }

    private static MachineDefinition generator(String name, String texture, GTRecipeType recipeType,
                                               Int2IntFunction tankSize, float hazard) {
        String id = "ulv_" + name;
        return GTSteamModern.REGISTRATE
                .machine(id, holder -> new SimpleGeneratorMachine(holder, GTValues.ULV, hazard * GTValues.ULV,
                        tankSize))
                .tier(GTValues.ULV)
                .langValue("ULV " + FormattingUtil.toEnglishName(name))
                .editableUI(SimpleGeneratorMachine.EDITABLE_UI_CREATOR.apply(
                        ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, name), recipeType))
                .rotationState(RotationState.ALL)
                .recipeType(recipeType)
                .recipeModifier(SimpleGeneratorMachine::recipeModifier, true)
                .addOutputLimit(ItemRecipeCapability.CAP, 0)
                .addOutputLimit(FluidRecipeCapability.CAP, 0)
                .simpleGeneratorModel(GTCEu.id("block/generators/" + texture))
                .tooltips(Component.translatable("stellar_quantum_steam.machine.ulv_generator.tooltip"))
                .register();
    }
}
