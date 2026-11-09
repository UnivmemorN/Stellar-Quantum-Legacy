package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.event.MaterialEvent;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags;
import com.gregtechceu.gtceu.common.data.GTMaterials;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The three materials of the GTSteam 1.9 wood chain ({@code WoodChain.java}) that GTM 7.5.3 does
 * not define.
 *
 * <p>These are the only materials built here, with the 1.9 source colors, fluid/gas states, flags
 * and components. Every other wood-chain material already exists and is reused verbatim instead of
 * being redefined: {@link GTMaterials#WoodGas}, {@link GTMaterials#WoodVinegar},
 * {@link GTMaterials#WoodTar}, {@link GTMaterials#Biomass}, {@link GTMaterials#FermentedBiomass},
 * {@link GTMaterials#AceticAcid}, {@link GTMaterials#Methanol}, {@link GTMaterials#Ethanol},
 * {@link GTMaterials#Creosote}, {@link GTMaterials#Quicklime}, {@link GTMaterials#Acetone},
 * {@link GTMaterials#Methane} and {@link GTMaterials#CarbonMonoxide}; the lime wash and asphalt
 * come from {@link CoalChemistryMaterials#CALCIMINE} and {@link CoalChemistryMaterials#ASPHALT},
 * the three rich gases from {@link CoalChemistryMaterials#METHANE_RICH_GAS},
 * {@link CoalChemistryMaterials#ETHYLENE_RICH_GAS} and
 * {@link CoalChemistryMaterials#SYNTHESIS_GAS}, and the distillery bottoms from
 * {@link SteamFermentationMaterials#STILLAGE}.</p>
 *
 * <p>{@link com.gregtechceu.gtceu.common.data.GTMaterials.DissolvedCalciumAcetate} is <em>not</em>
 * reused for {@link #CALCIUM_ACETATE_SLURRY}: that GTM material carries an extra water component
 * and is therefore not the exact 1.9 composition (C4H6O4Ca1). No semantic alias is invented.</p>
 */
@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WoodChemistryMaterials {

    /** Raw wood gas of the dry distillation step ({@code 0xDECD87}, gas). */
    public static Material RAW_WOOD_GAS;
    /** Raw wood vinegar of the dry distillation step ({@code 0xD45500}, fluid). */
    public static Material RAW_WOOD_VINEGAR;
    /** Calcium acetate slurry of the purification steps, with the exact 1.9 C4H6O4Ca1 components. */
    public static Material CALCIUM_ACETATE_SLURRY;

    private WoodChemistryMaterials() {}

    @SubscribeEvent
    public static void registerMaterials(MaterialEvent event) {
        // 1.9 SecondDegreeMaterials#RawWoodGas.
        RAW_WOOD_GAS = new Material.Builder(id("raw_wood_gas"))
                .gas().color(0xDECD87)
                .buildAndRegister();

        // 1.9 SecondDegreeMaterials#RawWoodVinegar.
        RAW_WOOD_VINEGAR = new Material.Builder(id("raw_wood_vinegar"))
                .fluid().color(0xD45500)
                .buildAndRegister();

        // 1.9 SecondDegreeMaterials#CalciumAcetateSlurry.
        CALCIUM_ACETATE_SLURRY = new Material.Builder(id("calcium_acetate_slurry"))
                .fluid().color(0xD2B48C)
                .flags(MaterialFlags.DISABLE_DECOMPOSITION)
                .components(GTMaterials.Carbon, 4, GTMaterials.Hydrogen, 6,
                        GTMaterials.Oxygen, 4, GTMaterials.Calcium, 1)
                .buildAndRegister();
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
