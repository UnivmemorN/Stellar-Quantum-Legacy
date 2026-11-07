package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.cover.CoverDefinition;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.client.renderer.cover.IOCoverRenderer;
import com.gregtechceu.gtceu.common.cover.PumpCover;
import net.minecraft.resources.ResourceLocation;

final class SteamPump {
    /**
     * Average stable throughput: 32 mB/t, i.e. the GTM pump cover budget of 640 mB per full 20-tick window.
     */
    static final int TRANSFER_RATE = 32;
    static final CoverDefinition DEFINITION = new CoverDefinition(
            ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "pump.ulv"),
            (definition, holder, side) -> new PumpCover(definition, holder, side, GTValues.ULV, TRANSFER_RATE),
            () -> () -> IOCoverRenderer.PUMP_LIKE_COVER_RENDERER);

    private SteamPump() {}

    static void register() {
        GTRegistries.COVERS.register(DEFINITION.getId(), DEFINITION);
    }
}
