package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.event.MaterialEvent;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags;
import com.gregtechceu.gtceu.common.data.GTMaterials;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Materials of the GTSteam 1.9 coal chain ({@code CoalChain.java}).
 *
 * <p>Only the five materials that GTSteam 1.9 defined itself and that no other addon class owns are
 * created here, with the source colors, fluid/gas states, flags and components. The other coal-chain
 * materials already exist and are reused verbatim instead of being redefined:</p>
 * <ul>
 *     <li>{@link #COAL_TAR} is {@link GTMaterials#CoalTar} and {@link #COAL_GAS} is
 *     {@link GTMaterials#CoalGas}, exactly the materials the 1.9 sources imported from GTCEu's
 *     {@code Materials};</li>
 *     <li>{@link #ETHYLENE_RICH_GAS}, {@link #METHANE_RICH_GAS} and {@link #SYNTHESIS_GAS} are the
 *     already registered {@link UlvMaterials} instances used by the ULV fuel tables. This handler
 *     therefore runs at {@link EventPriority#LOW}, after the normal-priority
 *     {@link UlvMaterials#registerMaterials(MaterialEvent)} handler, and only aliases those fields
 *     instead of building a second material with the same registry id.</li>
 * </ul>
 * <p>No semantic alias (such as reusing some other GTM gas for raw coal gas) is invented: every
 * missing material gets its own entry in this addon's material namespace.</p>
 */
@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CoalChemistryMaterials {

    /** Reused native GTM material ({@code gtceu:coal_tar}). */
    public static Material COAL_TAR;
    /** Reused native GTM material ({@code gtceu:coal_gas}). */
    public static Material COAL_GAS;

    /** Raw coal gas of the dry distillation step; not present in GTM 7.5.3. */
    public static Material RAW_COAL_GAS;
    /** Raw coal tar of the dry distillation step; not present in GTM 7.5.3. */
    public static Material RAW_COAL_TAR;
    /** Slaked-lime wash used to desulfurize raw coal gas and raw coal tar. */
    public static Material CALCIMINE;
    /** Sulfur-bearing waste liquid produced by both purification steps. */
    public static Material SULFURIC_WASTE_FLUID;
    /** Dewatered coal tar residue; dust and fluid, like the 1.9 source. */
    public static Material ASPHALT;
    /** Reused ULV fuel gas from {@link UlvMaterials} ({@code stellar_quantum_steam:ethylene_rich_gas}). */
    public static Material ETHYLENE_RICH_GAS;
    /** Reused ULV fuel gas from {@link UlvMaterials} ({@code stellar_quantum_steam:methane_rich_gas}). */
    public static Material METHANE_RICH_GAS;
    /** Reused ULV fuel gas from {@link UlvMaterials} ({@code stellar_quantum_steam:synthesis_gas}). */
    public static Material SYNTHESIS_GAS;

    private CoalChemistryMaterials() {}

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void registerMaterials(MaterialEvent event) {
        // Exact native equivalents: reused, never duplicated.
        COAL_TAR = GTMaterials.CoalTar;
        COAL_GAS = GTMaterials.CoalGas;
        // Same instance the ULV fuel tables already use; this handler runs after UlvMaterials, so
        // no second material with the same registry id is ever built.
        ETHYLENE_RICH_GAS = UlvMaterials.ETHYLENE_RICH_GAS;
        METHANE_RICH_GAS = UlvMaterials.METHANE_RICH_GAS;
        SYNTHESIS_GAS = UlvMaterials.SYNTHESIS_GAS;

        // 1.9 SecondDegreeMaterials#RawCoalGas.
        RAW_COAL_GAS = new Material.Builder(id("raw_coal_gas"))
                .gas().color(0x333333)
                .buildAndRegister();

        // 1.9 SecondDegreeMaterials#RawCoalTar.
        RAW_COAL_TAR = new Material.Builder(id("raw_coal_tar"))
                .fluid().color(0x1A1A1A)
                .flags(MaterialFlags.STICKY, MaterialFlags.FLAMMABLE)
                .buildAndRegister();

        // 1.9 FirstDegreeMaterials#Calcimine.
        CALCIMINE = new Material.Builder(id("calcimine"))
                .fluid().color(0xE5E5E5)
                .flags(MaterialFlags.DISABLE_DECOMPOSITION)
                .buildAndRegister();

        // 1.9 SecondDegreeMaterials#SulfuricWasteFluid.
        SULFURIC_WASTE_FLUID = new Material.Builder(id("sulfuric_waste_fluid"))
                .fluid().color(0x8B4513)
                .flags(MaterialFlags.DISABLE_DECOMPOSITION)
                .components(GTMaterials.Sulfur, 1, GTMaterials.SodiumHydroxide, 1)
                .buildAndRegister();

        // 1.9 SecondDegreeMaterials#Asphalt.
        ASPHALT = new Material.Builder(id("asphalt"))
                .fluid().dust().color(0x2F4F4F)
                .flags(MaterialFlags.DISABLE_DECOMPOSITION)
                .components(GTMaterials.Carbon, 15, GTMaterials.Hydrogen, 1)
                .buildAndRegister();

        // 1.9 SecondDegreeMaterials#EthyleneRichGas, #MethaneRichGas and #SynthesisGas are already
        // registered by UlvMaterials; aliasing them above is the whole reuse contract.
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
