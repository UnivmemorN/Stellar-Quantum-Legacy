package dev.stellarquantum.steam.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * The permanent bronze pressure line's real survival run in the isolated pressure profile.
 *
 * <p>One physically smelted glass tube becomes four hand-crafted cores; two 200 mB glue batches run
 * in the atmospheric chamber at 1200 working ticks each; the 20 kPa batch is proved inert at
 * atmosphere; the real ejector pumps the connected pipe/chamber below 20500 Pa; the pipe is
 * detached and the sealed chamber completes the two-tube batch at exactly 400 working ticks with
 * its pressure raised 20%. The final four tubes come from a fixture-provided LV assembler at 120
 * working ticks from exactly 100 mB glue.</p>
 */
@GameTestHolder("stellar_quantum_pressure_lab")
@PrefixGameTestTemplate(false)
public final class BronzePressureTrialGameTest {

    private BronzePressureTrialGameTest() {}

    /** Fast contract check: zero circuits/machines, canonical routes and one mined diamond. */
    @GameTest(template = "pressure_workshop", batch = "bronze_pressure_trial_contract",
            timeoutTicks = 4_000)
    public static void canonicalPressureEpochReplacesLowerTiers(GameTestHelper h) {
        PressureLabContract.assertEnabled(h);
        CampaignStock stock = new CampaignStock(h);
        stock.provisionSteamSupplies();
        PressureLabContract.assertZeroCircuitStart(stock);
        PressureLabContract.seedOneMinedDiamond(stock);
        PressureLabContract.assertRecipeEpoch(h);
        h.assertTrue(stock.count(PressureLabContract.PUMP_ID) == 0
                        && stock.count(PressureLabContract.CHAMBER_ID) == 0
                        && stock.count(PressureLabContract.PIPE_ID) == 0,
                "The contract check must not place a pressure machine");
        h.succeed();
    }

    /** The full zero-circuit run, including the real pump-down and LV comparison. */
    @GameTest(template = "pressure_workshop", batch = "bronze_pressure_trial",
            timeoutTicks = 400_000)
    public static void fromZeroCircuitsToPressureTubesAndLvComparison(GameTestHelper h) {
        PressureLabContract.assertEnabled(h);
        CampaignStock stock = new CampaignStock(h);
        stock.provisionSteamSupplies();
        PressureLabContract.assertZeroCircuitStart(stock);
        PressureLabContract.seedOneMinedDiamond(stock);
        PressureLabContract.assertRecipeEpoch(h);
        PressureLabFixture lab = new PressureLabFixture(h, stock);

        GameTestSequence q = h.startSequence();
        CampaignGlass.append(q, stock, 1);
        q.thenExecute(lab::placeMachines)
                .thenExecute(lab::craftCores)
                .thenExecute(lab::beginGlueBatch)
                .thenWaitUntil(lab::waitGlue)
                .thenExecute(lab::beginGlueBatch)
                .thenWaitUntil(lab::waitGlue)
                .thenExecute(lab::loadVacuum)
                .thenIdle(40)
                .thenExecute(lab::assertAtmosphericInert)
                .thenExecute(lab::preparePumpDown)
                .thenWaitUntil(lab::pumpDown)
                .thenExecute(lab::detachPipe)
                .thenWaitUntil(lab::waitTube)
                .thenExecute(lab::placeLvAssembler)
                .thenWaitUntil(lab::waitLv)
                .thenExecute(lab::verifyFinal)
                .thenSucceed();
    }
}
