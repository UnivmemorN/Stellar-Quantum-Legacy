package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.event.PostMaterialEvent;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SteamMaterialParts {
    private SteamMaterialParts() {}

    @SubscribeEvent
    public static void enableWroughtIronParts(PostMaterialEvent event) {
        if (!GTMaterials.WroughtIron.hasFlag(MaterialFlags.GENERATE_ROTOR)) {
            GTMaterials.WroughtIron.addFlags(MaterialFlags.GENERATE_ROTOR);
        }
        if (!GTMaterials.WroughtIron.hasFlag(MaterialFlags.GENERATE_SMALL_GEAR)) {
            GTMaterials.WroughtIron.addFlags(MaterialFlags.GENERATE_SMALL_GEAR);
        }
        // GTSteam 1.9 sealed wood bottoms are framed with iron; GTM 7.5.3 ships no iron frames.
        // The 1.9 solar collector casing is four round tin; modern GTM still knows the round form.
        if (!GTMaterials.Tin.hasFlag(MaterialFlags.GENERATE_ROUND)) {
            GTMaterials.Tin.addFlags(MaterialFlags.GENERATE_ROUND);
        }
        // The 1.9 tank wall casing is an iron frame; modern GTM still knows the frame form.
        if (!GTMaterials.Iron.hasFlag(MaterialFlags.GENERATE_FRAME)) {
            GTMaterials.Iron.addFlags(MaterialFlags.GENERATE_FRAME);
        }
    }

    // GTM generates the canonical dense plates and their bender recipes from this flag.
    @SubscribeEvent
    public static void enableDenseHeatSourcePlates(PostMaterialEvent event) {
        Material[] materials = {
                GTMaterials.Lead, GTMaterials.Bronze, GTMaterials.Steel, GTMaterials.Invar,
                GTMaterials.Chromium, GTMaterials.Titanium, GTMaterials.Copper
        };
        for (Material material : materials) {
            if (!material.hasFlag(MaterialFlags.GENERATE_DENSE)) {
                material.addFlags(MaterialFlags.GENERATE_DENSE);
            }
        }
    }
}
