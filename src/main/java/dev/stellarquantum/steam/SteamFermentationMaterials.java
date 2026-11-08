package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.event.MaterialEvent;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Materials that only the fermentation side of the non-thermal port needs.
 *
 * <p>GTM 7.5.3 has no {@code stillage} material, so the port keeps upstream's SecondDegreeMaterials
 * definition here instead of borrowing an unrelated GTM fluid. The material is registered into the
 * registry created by {@link SteamCeramics#createMaterialRegistry()}.
 */
@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SteamFermentationMaterials {
    public static Material STILLAGE;

    private SteamFermentationMaterials() {}

    @SubscribeEvent
    public static void registerMaterials(MaterialEvent event) {
        // Upstream SecondDegreeMaterials: fluid, 0xB89B7A, DISABLE_DECOMPOSITION,
        // Water + C2H4O2 (residual water phase left after distilling ethanol out of fermented biomass).
        STILLAGE = new Material.Builder(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "stillage"))
                .fluid()
                .color(0xB89B7A)
                .flags(MaterialFlags.DISABLE_DECOMPOSITION)
                .components(GTMaterials.Water, 1, GTMaterials.Carbon, 2, GTMaterials.Hydrogen, 4,
                        GTMaterials.Oxygen, 2)
                .buildAndRegister();
    }
}
