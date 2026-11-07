package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.cover.CoverDefinition;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.client.renderer.cover.IOCoverRenderer;
import com.gregtechceu.gtceu.common.cover.ConveyorCover;
import net.minecraft.resources.ResourceLocation;

final class SteamConveyor {
    static final int ITEMS_PER_SECOND = 8;
    static final CoverDefinition DEFINITION = new CoverDefinition(
            ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "conveyor.ulv"),
            (definition, holder, side) -> new ConveyorCover(definition, holder, side, GTValues.ULV, ITEMS_PER_SECOND),
            () -> () -> new IOCoverRenderer(GTCEu.id("block/cover/conveyor"), null,
                    GTCEu.id("block/cover/conveyor_emissive"), GTCEu.id("block/cover/conveyor_inverted_emissive")));

    private SteamConveyor() {}

    static void register() {
        GTRegistries.COVERS.register(DEFINITION.getId(), DEFINITION);
    }
}
