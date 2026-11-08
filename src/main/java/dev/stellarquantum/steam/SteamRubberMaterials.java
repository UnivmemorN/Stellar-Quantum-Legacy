package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.event.MaterialEvent;
import com.gregtechceu.gtceu.api.fluids.FluidBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Materials used by the steam-era rubber chain. The material registry itself is created by
 * {@link SteamCeramics}; this class only adds the rubber-specific entries to it.
 */
@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SteamRubberMaterials {
    public static Material RUBBER_PULP;
    public static Material RAW_RUBBER_WHEY;
    public static Material RAW_RUBBER_PRECIPITATE;
    public static Material LATEX;
    public static Material RESIN;

    private SteamRubberMaterials() {}

    @SubscribeEvent
    public static void registerMaterials(MaterialEvent event) {
        RUBBER_PULP = new Material.Builder(id("rubber_pulp"))
                .fluid().color(0xF5F5DC)
                .buildAndRegister();
        RAW_RUBBER_WHEY = new Material.Builder(id("raw_rubber_whey"))
                .fluid().color(0xF0E68C)
                .buildAndRegister();
        RAW_RUBBER_PRECIPITATE = new Material.Builder(id("raw_rubber_precipitate"))
                .ingot().color(0xD2B48C)
                .buildAndRegister();
        LATEX = new Material.Builder(id("latex"))
                .dust().polymer().liquid(new FluidBuilder().temperature(373)).color(0xFFFADA)
                .buildAndRegister();
        RESIN = new Material.Builder(id("resin"))
                .dust().polymer().liquid(new FluidBuilder().temperature(373)).color(0xB5803A)
                .buildAndRegister();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
