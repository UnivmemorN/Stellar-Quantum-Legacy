package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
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
 *
 * <p>The macerator is the only machine with a trimmed item output list. GTSteam 1.9
 * registered it as {@code SimpleMachineMetaTileEntityResizable(..., -1, 1, ...)}: its
 * one-output limit trims each recipe to the first deterministic output entry, falling back
 * to the first chanced entries only when no deterministic entry exists. The 1.9 machine is
 * reproduced with GTM's own output-limit trim (the same mechanism GTM uses for the LV/MV
 * macerators), applied as a logical recipe trim rather than by shrinking the four-slot
 * handler. Old saved holders therefore keep every output slot and all of its contents
 * retrievable.</p>
 */
public final class UlvMachines {
    public static final List<MachineDefinition> DEFINITIONS = List.of(
            simple("electric_furnace", GTRecipeTypes.FURNACE_RECIPES, GTMachineUtils.defaultTankSizeFunction),
            simple("macerator", GTRecipeTypes.MACERATOR_RECIPES, GTMachineUtils.defaultTankSizeFunction, 1),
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
        return simple(name, recipeType, tankSize, -1);
    }

    /**
     * @param itemOutputLimit the recipe item-output trim limit, or {@code -1} to keep GTM's
     *                        untrimmed default. This never changes the physical output handler.
     */
    static MachineDefinition simple(String name, GTRecipeType recipeType, Int2IntFunction tankSize,
                                    int itemOutputLimit) {
        String id = "ulv_" + name;
        var builder = GTSteamModern.REGISTRATE
                .machine(id, holder -> new SimpleTieredMachine(holder, GTValues.ULV, tankSize))
                .tier(GTValues.ULV)
                .langValue("ULV " + FormattingUtil.toEnglishName(name))
                .editableUI(SimpleTieredMachine.EDITABLE_UI_CREATOR.apply(
                        ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, name), recipeType))
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeType(recipeType)
                .recipeModifier(GTRecipeModifiers.OC_NON_PERFECT)
                .workableTieredHullModel(GTCEu.id("block/machines/" + name))
                .tooltips(Component.translatable("stellar_quantum_steam.machine.ulv.tooltip"));
        if (itemOutputLimit != -1) {
            builder.addOutputLimit(ItemRecipeCapability.CAP, itemOutputLimit);
        }
        return builder.register();
    }
}
