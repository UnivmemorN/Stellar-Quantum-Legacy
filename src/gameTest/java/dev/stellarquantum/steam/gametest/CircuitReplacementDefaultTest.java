package dev.stellarquantum.steam.gametest;

import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * The permanent circuit replacement epoch in the ordinary default namespace. There is no longer a
 * separate "vanilla" recipe set: the replacement, its bootstrap crafts and the bronze pressure line
 * are active on every server.
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CircuitReplacementDefaultTest {

    @GameTest(template = "empty")
    public static void permanentEpochReplacesHistoricalCircuitRoutes(GameTestHelper helper) {
        CircuitReplacementContract.assertPermanent(helper);
        helper.succeed();
    }
}
