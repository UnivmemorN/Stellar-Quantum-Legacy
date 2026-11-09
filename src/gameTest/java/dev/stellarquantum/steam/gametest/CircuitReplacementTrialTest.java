package dev.stellarquantum.steam.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** The isolated opt-in circuit replacement trial loaded under its own namespace. */
@GameTestHolder("stellar_quantum_circuit_lab")
@PrefixGameTestTemplate(false)
public final class CircuitReplacementTrialTest {

    @GameTest(template = "empty")
    public static void trialEpochReplacesHistoricalCircuitRoutes(GameTestHelper helper) {
        CircuitReplacementContract.assertTrial(helper);
        helper.succeed();
    }
}
