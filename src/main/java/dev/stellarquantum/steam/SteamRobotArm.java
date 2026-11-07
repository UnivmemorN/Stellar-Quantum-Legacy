package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.cover.CoverDefinition;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.client.renderer.cover.IOCoverRenderer;
import com.gregtechceu.gtceu.common.cover.RobotArmCover;
import net.minecraft.resources.ResourceLocation;

final class SteamRobotArm {
    /**
     * GTSteam 1.9 robot arm rate: 8 items per full 20-tick window, refilled every second.
     */
    static final int ITEMS_PER_SECOND = 8;
    static final CoverDefinition DEFINITION = new CoverDefinition(
            ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "robot_arm.ulv"),
            (definition, holder, side) -> new RobotArmCover(definition, holder, side, GTValues.ULV, ITEMS_PER_SECOND),
            () -> () -> new IOCoverRenderer(GTCEu.id("block/cover/arm"), null,
                    GTCEu.id("block/cover/arm_emissive"), GTCEu.id("block/cover/arm_inverted_emissive")));

    private SteamRobotArm() {}

    static void register() {
        GTRegistries.COVERS.register(DEFINITION.getId(), DEFINITION);
    }
}
