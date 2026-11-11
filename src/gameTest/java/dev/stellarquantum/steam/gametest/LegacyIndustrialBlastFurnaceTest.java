package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.IndustrialPrimitiveMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Acceptance of the shipped R12 blast-furnace template after the wings moved one block forward.
 *
 * <p>The archived template keeps the old wings at raw z 3..5 (the controller is at raw 6,1,1) and
 * the old right wing, which the rebuilt right side no longer matches. This test never consults the
 * production wing strings: it removes and restores the template's own blocks and waits for the
 * machine's twenty-tick automatic wing scan to observe each change.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LegacyIndustrialBlastFurnaceTest {

    private static final String LEGACY_TEMPLATE = "legacy_industrial_primitive_blast_furnace_r12";

    /** Raw template is 13x9x7; GameTest places its y=0 layer one block above the relative origin. */
    private static final BlockPos CONTROLLER = new BlockPos(6, 2, 1);
    private static final BlockPos LEFT_PIPE = new BlockPos(3, 2, 4);
    private static final BlockPos RIGHT_PIPE = new BlockPos(9, 2, 4);

    @GameTest(template = LEGACY_TEMPLATE, timeoutTicks = 400)
    public static void keepsTheOldWingsRecognizedAcrossRemovalAndRestore(GameTestHelper helper) {
        var furnace = (IndustrialPrimitiveMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(CONTROLLER));
        helper.assertTrue(furnace != null, "Missing legacy blast-furnace controller at " + CONTROLLER);

        BlockState leftPipe = helper.getBlockState(LEFT_PIPE);
        BlockState rightPipe = helper.getBlockState(RIGHT_PIPE);
        helper.assertTrue(leftPipe.is(GTBlocks.CASING_STEEL_PIPE.get())
                        && rightPipe.is(GTBlocks.CASING_STEEL_PIPE.get()),
                "Both R12 wing pipes must sit three blocks behind the archived controller");

        helper.startSequence()
                .thenWaitUntil(() -> assertFormedWithWings(helper, furnace, 2))
                .thenExecute(() -> helper.setBlock(LEFT_PIPE, Blocks.AIR))
                .thenWaitUntil(() -> assertFormedWithWings(helper, furnace, 1))
                .thenExecute(() -> helper.setBlock(RIGHT_PIPE, Blocks.AIR))
                .thenWaitUntil(() -> assertFormedWithWings(helper, furnace, 0))
                .thenExecute(() -> helper.setBlock(RIGHT_PIPE, rightPipe))
                .thenWaitUntil(() -> assertFormedWithWings(helper, furnace, 1))
                .thenExecute(() -> helper.setBlock(LEFT_PIPE, leftPipe))
                .thenWaitUntil(() -> assertFormedWithWings(helper, furnace, 2))
                .thenSucceed();
    }

    /** The core pattern ignores the wings, so the controller must stay formed at every step. */
    private static void assertFormedWithWings(GameTestHelper helper, IndustrialPrimitiveMachine furnace,
                                              int expected) {
        helper.assertTrue(furnace.isFormed(), "The legacy blast furnace must remain formed");
        helper.assertTrue(furnace.getAuxiliaryCount() == expected,
                "Expected " + expected + " legacy wings, found " + furnace.getAuxiliaryCount());
    }
}
