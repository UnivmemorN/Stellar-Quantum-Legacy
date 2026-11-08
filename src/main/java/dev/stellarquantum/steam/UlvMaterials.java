package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.event.MaterialEvent;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The three GTSteam 1.9 fuel gases used by {@code GenerateRecipes}.
 *
 * <p>The gases are registered here (and only here) because they have no GTM counterpart.
 * Their production chains belong to the heat stage, but the fuels themselves are required
 * for the existing gas turbine entries in both the ULV and the LV fuel tables.</p>
 */
@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class UlvMaterials {
    public static Material ETHYLENE_RICH_GAS;
    public static Material METHANE_RICH_GAS;
    public static Material SYNTHESIS_GAS;

    private UlvMaterials() {}

    @SubscribeEvent
    public static void registerMaterials(MaterialEvent event) {
        ETHYLENE_RICH_GAS = new Material.Builder(id("ethylene_rich_gas"))
                .gas().color(0xA0D6B4)
                .flags(MaterialFlags.DISABLE_DECOMPOSITION)
                .components(GTMaterials.Carbon, 2, GTMaterials.Hydrogen, 4)
                .buildAndRegister();
        METHANE_RICH_GAS = new Material.Builder(id("methane_rich_gas"))
                .gas().color(0xCCCCCC)
                .flags(MaterialFlags.DISABLE_DECOMPOSITION)
                .components(GTMaterials.Carbon, 1, GTMaterials.Hydrogen, 4)
                .buildAndRegister();
        SYNTHESIS_GAS = new Material.Builder(id("synthesis_gas"))
                .gas().color(0xE0E0FF)
                .flags(MaterialFlags.DISABLE_DECOMPOSITION)
                .components(GTMaterials.CarbonMonoxide, 1, GTMaterials.Hydrogen, 2)
                .buildAndRegister();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
