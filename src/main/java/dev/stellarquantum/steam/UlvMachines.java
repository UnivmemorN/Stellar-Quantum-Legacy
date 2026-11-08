package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.machines.GTMachineUtils;
import com.gregtechceu.gtceu.utils.FormattingUtil;
import it.unimi.dsi.fastutil.ints.Int2IntFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * The nineteen ULV electric processing machines from GTSteam 1.9.
 *
 * <p>Every machine is a GTM {@link SimpleTieredMachine} at {@link GTValues#ULV} (tier 0,
 * 8 EU/t input), keeps the 1.9 tank size function and uses GTM's own recipe type and
 * {@code OC_NON_PERFECT} modifier.  That modifier already rejects recipes above the
 * machine's voltage tier, which is the ULV power bound verified by the game tests.</p>
 */
public final class UlvMachines {
    public static final List<MachineDefinition> DEFINITIONS = List.of(
            simple("electric_furnace", GTRecipeTypes.FURNACE_RECIPES, GTMachineUtils.defaultTankSizeFunction),
            simple("macerator", GTRecipeTypes.MACERATOR_RECIPES, GTMachineUtils.defaultTankSizeFunction),
            simple("alloy_smelter", GTRecipeTypes.ALLOY_SMELTER_RECIPES, GTMachineUtils.defaultTankSizeFunction),
            simple("bender", GTRecipeTypes.BENDER_RECIPES, GTMachineUtils.defaultTankSizeFunction),
            simple("brewery", GTRecipeTypes.BREWING_RECIPES, GTMachineUtils.hvCappedTankSizeFunction),
            simple("centrifuge", GTRecipeTypes.CENTRIFUGE_RECIPES, GTMachineUtils.largeTankSizeFunction),
            simple("chemical_bath", GTRecipeTypes.CHEMICAL_BATH_RECIPES, GTMachineUtils.hvCappedTankSizeFunction),
            simple("compressor", GTRecipeTypes.COMPRESSOR_RECIPES, GTMachineUtils.defaultTankSizeFunction),
            simple("cutter", GTRecipeTypes.CUTTER_RECIPES, GTMachineUtils.defaultTankSizeFunction),
            simple("extractor", GTRecipeTypes.EXTRACTOR_RECIPES, GTMachineUtils.defaultTankSizeFunction),
            simple("fermenter", GTRecipeTypes.FERMENTING_RECIPES, GTMachineUtils.hvCappedTankSizeFunction),
            simple("forge_hammer", GTRecipeTypes.FORGE_HAMMER_RECIPES, GTMachineUtils.defaultTankSizeFunction),
            simple("lathe", GTRecipeTypes.LATHE_RECIPES, GTMachineUtils.defaultTankSizeFunction),
            simple("mixer", GTRecipeTypes.MIXER_RECIPES, GTMachineUtils.hvCappedTankSizeFunction),
            simple("ore_washer", GTRecipeTypes.ORE_WASHER_RECIPES, GTMachineUtils.defaultTankSizeFunction),
            simple("packer", GTRecipeTypes.PACKER_RECIPES, GTMachineUtils.defaultTankSizeFunction),
            simple("sifter", GTRecipeTypes.SIFTER_RECIPES, GTMachineUtils.defaultTankSizeFunction),
            simple("thermal_centrifuge", GTRecipeTypes.THERMAL_CENTRIFUGE_RECIPES,
                    GTMachineUtils.defaultTankSizeFunction),
            simple("wiremill", GTRecipeTypes.WIREMILL_RECIPES, GTMachineUtils.defaultTankSizeFunction));

    private UlvMachines() {}

    public static void init() {
        // Loading this class registers the definitions during GTM's machine registry event.
    }

    static MachineDefinition simple(String name, GTRecipeType recipeType, Int2IntFunction tankSize) {
        String id = "ulv_" + name;
        return GTSteamModern.REGISTRATE
                .machine(id, holder -> new SimpleTieredMachine(holder, GTValues.ULV, tankSize))
                .tier(GTValues.ULV)
                .langValue("ULV " + FormattingUtil.toEnglishName(name))
                .editableUI(SimpleTieredMachine.EDITABLE_UI_CREATOR.apply(
                        ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, name), recipeType))
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeType(recipeType)
                .recipeModifier(GTRecipeModifiers.OC_NON_PERFECT)
                .workableTieredHullModel(GTCEu.id("block/machines/" + name))
                .tooltips(Component.translatable("stellar_quantum_steam.machine.ulv.tooltip"))
                .register();
    }
}
