package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.material.event.PostMaterialEvent;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SteamMaterialParts {
    private SteamMaterialParts() {}

    @SubscribeEvent
    public static void enablePumpParts(PostMaterialEvent event) {
        if (!GTMaterials.WroughtIron.hasFlag(MaterialFlags.GENERATE_ROTOR)) {
            GTMaterials.WroughtIron.addFlags(MaterialFlags.GENERATE_ROTOR);
        }
    }
}
