package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTItems;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * The post-first-MV wood-board shortcut: a real LV assembler, no MV circuit versus one manually
 * supplied MV circuit.
 *
 * <p>The negative test proves the ungated wood + glue route is really gone: the LV assembler holds
 * the exact wood dust and glue, is charged, and still cannot start. The positive test manually
 * supplies one MV-tagged circuit (allowed in a focused test; the survival campaign must earn it
 * separately) and proves the same machine consumes only the wood dust and glue, keeps the
 * non-consumed circuit and outputs exactly one board at 60 ticks / 30 EU/t.</p>
 */
@GameTestHolder("stellar_quantum_phenolic_lab")
@PrefixGameTestTemplate(false)
public final class PhenolicMvShortcutGameTest {

    private PhenolicMvShortcutGameTest() {}

    @GameTest(template = PhenolicTestRig.TEMPLATE, batch = "phenolic_mv_negative", timeoutTicks = 2_000)
    public static void theLvAssemblerWithoutTheMvTokenCannotRunTheWoodBoardShortcut(GameTestHelper h) {
        PhenolicContract.assertMaterialRegistered(h);
        PhenolicTestRig.Assembler[] assembler = new PhenolicTestRig.Assembler[1];

        h.startSequence()
                .thenExecute(() -> {
                    assembler[0] = PhenolicTestRig.Assembler.place(h, PhenolicTestRig.ASSEMBLER);
                    assembler[0].assertIdle("the MV-shortcut negative test start");
                    assembler[0].load(PhenolicContract.requiredAssembler(
                            h, PhenolicContract.BOARD_FROM_WOOD_RECIPE), false);
                    assembler[0].topUp();
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertFalse(assembler[0].logic().isActive(),
                            "A real LV assembler with wood dust and glue but no MV circuit must not " +
                                    "start the wood-board shortcut; " + assembler[0].describe());
                    h.assertTrue(assembler[0].logic().getProgress() == 0,
                            "The rejected shortcut must leave zero progress, found " +
                                    assembler[0].logic().getProgress() + "; " +
                                    assembler[0].describe());
                    h.assertTrue(assembler[0].count(GTItems.PHENOLIC_BOARD.get()) == 0,
                            "The rejected shortcut must not output a phenolic board; " +
                                    assembler[0].describe());
                    h.assertTrue(assembler[0].countIn(
                                    PhenolicContract.woodDust().getItem()) == 1,
                            "The rejected shortcut must keep its wood dust; " +
                                    assembler[0].describe());
                    h.assertTrue(assembler[0].fluidIn(PhenolicContract.glue()) == 50,
                            "The rejected shortcut must keep its 50 mB glue; " +
                                    assembler[0].describe());
                    h.assertTrue(assembler[0].euUsed() == 0L,
                            "The rejected shortcut must consume no EU, measured " +
                                    assembler[0].euUsed() + "; " + assembler[0].describe());
                    h.assertTrue(assembler[0].countIn(
                                    GTItems.ELECTRONIC_CIRCUIT_MV.get()) == 0,
                            "The negative test must not hold an MV circuit token; " +
                                    assembler[0].describe());
                })
                .thenSucceed();
    }

    @GameTest(template = PhenolicTestRig.TEMPLATE, batch = "phenolic_mv_positive", timeoutTicks = 2_000)
    public static void theLvAssemblerWithAManuallySuppliedMvTokenRunsTheWoodBoardRoute(
            GameTestHelper h) {
        PhenolicContract.assertMaterialRegistered(h);
        PhenolicTestRig.Assembler[] assembler = new PhenolicTestRig.Assembler[1];
        GTRecipe[] applied = new GTRecipe[1];

        h.startSequence()
                .thenExecute(() -> {
                    assembler[0] = PhenolicTestRig.Assembler.place(h, PhenolicTestRig.ASSEMBLER);
                    assembler[0].load(PhenolicContract.requiredAssembler(
                            h, PhenolicContract.BOARD_FROM_WOOD_RECIPE), false);
                    assembler[0].insertMvToken();
                })
                .thenWaitUntil(() -> {
                    assembler[0].topUp();
                    var last = assembler[0].logic().getLastRecipe();
                    if (last != null && last.getId().equals(PhenolicContract.BOARD_FROM_WOOD_RECIPE)) {
                        applied[0] = last;
                    }
                    h.assertTrue(assembler[0].count(GTItems.PHENOLIC_BOARD.get()) == 1,
                            "Waiting for exactly one real wood-route phenolic board; " +
                                    assembler[0].describe());
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(applied[0] != null,
                            "The real LV assembler must run assembler/phenolic/board_from_wood; " +
                                    assembler[0].describe());
                    h.assertTrue(applied[0].duration == 60 &&
                                    applied[0].getInputEUt().getTotalEU() == 30,
                            "The wood board route must run 60 ticks at 30 EU/t, applied " + applied[0]);
                    h.assertTrue(assembler[0].count(GTItems.PHENOLIC_BOARD.get()) == 1,
                            "The wood board route must output exactly one board and never duplicate " +
                                    "it; " + assembler[0].describe());
                    h.assertTrue(assembler[0].countIn(
                                    PhenolicContract.woodDust().getItem()) == 0,
                            "The wood board route must consume the wood dust; " +
                                    assembler[0].describe());
                    h.assertTrue(assembler[0].fluidIn(PhenolicContract.glue()) == 0,
                            "The wood board route must consume the 50 mB glue; " +
                                    assembler[0].describe());
                    h.assertTrue(assembler[0].countIn(
                                    GTItems.ELECTRONIC_CIRCUIT_MV.get()) == 1,
                            "The MV circuit token must be non-consumed and stay exactly one; " +
                                    assembler[0].describe());
                    assembler[0].assertEuUsed(1_800L, "the wood board route");
                })
                .thenSucceed();
    }
}
