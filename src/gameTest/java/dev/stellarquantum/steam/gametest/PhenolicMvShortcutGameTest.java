package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.common.data.GTItems;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * The former post-first-MV wood-board shortcut is gone. A real LV assembler loaded with exactly
 * one wood dust and 50 mB glue must never start the deleted wood-board recipe, whether or not an
 * MV circuit tag member happens to be present as a stray item. Both tests load the same visible
 * input set through {@link PhenolicTestRig.Assembler#loadWoodAndGlue()}, supply real EU above the
 * 1&nbsp;800&nbsp;EU the old route required, wait well past the old 60-tick runtime, and then
 * observe a fully idle real machine that consumed zero EU.
 */
@GameTestHolder("stellar_quantum_phenolic_lab")
@PrefixGameTestTemplate(false)
public final class PhenolicMvShortcutGameTest {

    /** Comfortably above the 1&nbsp;800 EU the deleted 60&nbsp;t / 30&nbsp;EU/t route would need. */
    private static final long CHARGED_EU = 1_800L;
    /** Comfortably past the deleted route's 60 tick duration. */
    private static final int OBSERVE_TICKS = 120;

    private PhenolicMvShortcutGameTest() {}

    @GameTest(template = PhenolicTestRig.TEMPLATE, batch = "phenolic_mv_negative", timeoutTicks = 2_000)
    public static void theLvAssemblerWithoutTheMvTokenCannotRunTheWoodBoardShortcut(GameTestHelper h) {
        runShortcutIsGone(h, false);
    }

    @GameTest(template = PhenolicTestRig.TEMPLATE, batch = "phenolic_mv_positive", timeoutTicks = 2_000)
    public static void theLvAssemblerWithAStrayMvTokenStillCannotRunTheWoodBoardShortcut(
            GameTestHelper h) {
        runShortcutIsGone(h, true);
    }

    /**
     * Shared body of both tests. The only difference is whether an MV circuit tag member is also
     * present in the input bus; the deleted recipe must be unreachable in either case.
     */
    private static void runShortcutIsGone(GameTestHelper h, boolean withStrayMvToken) {
        PhenolicContract.assertMaterialRegistered(h);
        PhenolicTestRig.Assembler[] assembler = new PhenolicTestRig.Assembler[1];

        h.startSequence()
                .thenExecute(() -> {
                    assembler[0] = PhenolicTestRig.Assembler.place(h, PhenolicTestRig.ASSEMBLER);
                    assembler[0].assertIdle("the shortcut-removal test start");
                    assembler[0].loadWoodAndGlue();
                    if (withStrayMvToken) {
                        assembler[0].insertMvToken();
                    }
                    assembler[0].topUp();
                    long stored = assembler[0].machine().energyContainer.getEnergyStored();
                    h.assertTrue(stored >= CHARGED_EU,
                            "The real assembler must be charged at least " + CHARGED_EU +
                                    " EU before observation, found " + stored + " EU; " +
                                    assembler[0].describe());
                })
                .thenIdle(OBSERVE_TICKS)
                .thenExecute(() -> {
                    h.assertFalse(assembler[0].logic().isActive(),
                            "The deleted wood-board shortcut must never start in a real LV " +
                                    "assembler (stray MV token=" + withStrayMvToken + "); " +
                                    assembler[0].describe());
                    h.assertTrue(assembler[0].logic().getProgress() == 0,
                            "The deleted shortcut must leave zero progress, found " +
                                    assembler[0].logic().getProgress() + "; " +
                                    assembler[0].describe());
                    h.assertTrue(assembler[0].count(GTItems.PHENOLIC_BOARD.get()) == 0,
                            "The deleted shortcut must not output a phenolic board; " +
                                    assembler[0].describe());
                    h.assertTrue(assembler[0].countIn(
                                    PhenolicContract.woodDust().getItem()) == 1,
                            "The deleted shortcut must leave the single wood dust untouched; " +
                                    assembler[0].describe());
                    h.assertTrue(assembler[0].fluidIn(PhenolicContract.glue()) == 50,
                            "The deleted shortcut must leave the 50 mB glue untouched; " +
                                    assembler[0].describe());
                    h.assertTrue(assembler[0].countIn(GTItems.ELECTRONIC_CIRCUIT_MV.get()) == (withStrayMvToken ? 1 : 0),
                            "The physical MV circuit must stay in its input slot; " + assembler[0].describe());
                    h.assertTrue(assembler[0].euUsed() == 0L,
                            "The deleted shortcut must consume zero EU, measured " +
                                    assembler[0].euUsed() + "; " + assembler[0].describe());
                })
                .thenSucceed();
    }
}
