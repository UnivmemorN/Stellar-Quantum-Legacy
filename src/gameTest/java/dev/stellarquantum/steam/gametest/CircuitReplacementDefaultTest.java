package dev.stellarquantum.steam.gametest;

import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** The default circuit epoch: GTM's historical circuit routes stay untouched. */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CircuitReplacementDefaultTest {

    @GameTest(template = "empty")
    public static void defaultEpochKeepsHistoricalCircuitRoutes(GameTestHelper helper) {
        CircuitReplacementContract.assertDefault(helper);
        helper.succeed();
    }
}
