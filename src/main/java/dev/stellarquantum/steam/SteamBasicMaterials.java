package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.event.MaterialEvent;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialIconSet;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Materials owned by the non-thermal GTSteam production chain.
 * <p>
 * Both materials hang off the {@code stellar_quantum_steam} material registry created by
 * {@link SteamCeramics}, so every generated part shares the addon namespace.
 */
@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SteamBasicMaterials {
    /** GTSteam 1.9 galvanized steel: steel with a thin zinc coating. */
    public static Material GALVANIZED_STEEL;
    /** GTSteam 1.9 waxed wood: wooden plates and frames sealed with seed oil. */
    public static Material SEALED_WOOD;

    private SteamBasicMaterials() {}

    @SubscribeEvent
    public static void registerMaterials(MaterialEvent event) {
        GALVANIZED_STEEL = new Material.Builder(id("galvanized_steel"))
                .dust()
                .ingot()
                .color(0xB5B5B5)
                .iconSet(MaterialIconSet.SHINY)
                .components(GTMaterials.Iron, 9, GTMaterials.Zinc, 1)
                .arcSmeltInto(GTMaterials.Steel)
                .flags(MaterialFlags.DISABLE_DECOMPOSITION,
                        MaterialFlags.NO_WORKING, MaterialFlags.NO_SMASHING, MaterialFlags.NO_SMELTING,
                        MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROD, MaterialFlags.GENERATE_LONG_ROD,
                        MaterialFlags.GENERATE_BOLT_SCREW, MaterialFlags.GENERATE_RING, MaterialFlags.GENERATE_GEAR,
                        MaterialFlags.GENERATE_SMALL_GEAR, MaterialFlags.GENERATE_ROTOR, MaterialFlags.GENERATE_ROUND,
                        MaterialFlags.GENERATE_FRAME, MaterialFlags.GENERATE_SPRING,
                        MaterialFlags.GENERATE_SPRING_SMALL)
                .buildAndRegister();

        SEALED_WOOD = new Material.Builder(id("sealed_wood"))
                .wood()
                .color(0x452300)
                .iconSet(MaterialIconSet.WOOD)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROD, MaterialFlags.GENERATE_FRAME)
                .fluidPipeProperties(480, 20, false)
                .buildAndRegister();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
