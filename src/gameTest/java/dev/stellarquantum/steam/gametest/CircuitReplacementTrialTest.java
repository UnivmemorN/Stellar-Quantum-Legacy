package dev.stellarquantum.steam.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * The legacy isolated circuit-lab namespace selected by {@code -PcircuitTrial=true}. The selector
 * only changes the run directory, world, namespace and pacing: the loaded recipe epoch is the same
 * permanent one as the default namespace.
 */
@GameTestHolder("stellar_quantum_circuit_lab")
@PrefixGameTestTemplate(false)
public final class CircuitReplacementTrialTest {

    @GameTest(template = "empty")
    public static void trialNamespaceSeesThePermanentEpoch(GameTestHelper helper) {
        CircuitReplacementContract.assertPermanent(helper);
        helper.succeed();
    }
}
