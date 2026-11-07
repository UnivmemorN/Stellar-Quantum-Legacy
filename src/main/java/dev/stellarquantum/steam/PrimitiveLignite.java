package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.event.MaterialEvent;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialIconSet;
import com.gregtechceu.gtceu.api.data.worldgen.WorldGenLayers;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTOres;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Set;

@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class PrimitiveLignite {
    public static Material LIGNITE;

    private PrimitiveLignite() {}

    @SubscribeEvent
    public static void registerMaterial(MaterialEvent event) {
        LIGNITE = new Material.Builder(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "lignite"))
                .gem(1, 1200).ore(2, 1)
                .color(0x8B5A00).iconSet(MaterialIconSet.LIGNITE)
                .flags(MaterialFlags.FLAMMABLE, MaterialFlags.NO_SMELTING, MaterialFlags.NO_SMASHING,
                        MaterialFlags.MORTAR_GRINDABLE, MaterialFlags.EXCLUDE_BLOCK_CRAFTING_BY_HAND_RECIPES,
                        MaterialFlags.DISABLE_DECOMPOSITION)
                .components(GTMaterials.Carbon, 1)
                .buildAndRegister();
    }

    public static void registerOreVeins() {
        GTOres.create(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "lignite_vein"), vein -> vein
                // GTM's classic generator interprets cluster size as diameter.
                .clusterSize(UniformInt.of(40, 64)).density(0.5f).weight(80)
                .layer(WorldGenLayers.STONE).dimensions(Set.of(Level.OVERWORLD))
                .heightRangeUniform(0, 60)
                .classicVeinGenerator(generator -> generator.yRadius(3)
                        .primary(layer -> layer.mat(LIGNITE).size(4))
                        .secondary(layer -> layer.mat(LIGNITE).size(3))
                        .between(layer -> layer.mat(LIGNITE).size(3))
                        .sporadic(layer -> layer.mat(GTMaterials.Coal)))
                .surfaceIndicatorGenerator(indicator -> indicator.surfaceRock(LIGNITE)));
    }
}
