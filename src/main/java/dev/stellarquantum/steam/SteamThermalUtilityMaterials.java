package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.event.MaterialEvent;
import com.gregtechceu.gtceu.api.fluids.FluidBuilder;
import com.gregtechceu.gtceu.common.data.GTMaterials;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Materials of the final thermal utility batch.
 *
 * <p>{@link #STEAM_EXHAUST} is the GTSteam 1.9 {@code FirstDegreeMaterials.SteamExhaust}: a gas at
 * 353 K with a custom still texture, color {@code 0xC4C4C4} and the components {@code H2O}. It is
 * registered through the normal material event, exactly like the other addon material classes, so
 * no material registry is touched before GTM opens it. No crafting recipe, fuel entry or other
 * material flag is added.</p>
 */
@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SteamThermalUtilityMaterials {

    /** Steam exhaust gas of the 1.9 thermal utilities ({@code stellar_quantum_steam:steam_exhaust}). */
    public static Material STEAM_EXHAUST;

    private SteamThermalUtilityMaterials() {}

    @SubscribeEvent
    public static void registerMaterials(MaterialEvent event) {
        // 1.9 FirstDegreeMaterials#SteamExhaust, with no additional flags.
        STEAM_EXHAUST = new Material.Builder(id("steam_exhaust"))
                .gas(new FluidBuilder()
                        .block()
                        .temperature(353)
                        .customStill())
                .color(0xC4C4C4)
                .components(GTMaterials.Hydrogen, 2, GTMaterials.Oxygen, 1)
                .buildAndRegister();
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
