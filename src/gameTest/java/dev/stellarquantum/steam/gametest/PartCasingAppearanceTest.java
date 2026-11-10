package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class PartCasingAppearanceTest {

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 400)
    public static void steamBoilerPartCasingAppearance(GameTestHelper helper) {
        var rig = HeatSteamBoilerTestRig.placeDefault(helper, new BlockPos(2, 2, 2));
        verifyPartCasingAppearance(helper, rig.machine(), rig.origin().offset(HeatSteamBoilerTestRig.DEFAULT_EDGE),
                GTBlocks.CASING_STEEL_SOLID.get(), 3);
    }

    @GameTest(template = "steam_brewing", timeoutTicks = 400)
    public static void brewerPartCasingAppearance(GameTestHelper helper) {
        var machine = SteamMultiblockRig.brewing(helper).machine;
        verifyPartCasingAppearance(helper, machine, new BlockPos(2, 3, 0), GTBlocks.CASING_BRONZE_BRICKS.get(), 4);
    }

    private static void verifyPartCasingAppearance(GameTestHelper helper, IMultiController controller,
                                                   BlockPos shell, Block expectedCasing, int minParts) {
        var snapshot = new ArrayList<IMultiPart>();
        BlockPos wall = helper.absolutePos(shell);
        BlockState savedState = helper.getLevel().getBlockState(wall);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(controller.isFormed(), "Controller did not form"))
                .thenExecute(() -> {
                    snapshot.addAll(controller.getParts());
                    helper.assertTrue(snapshot.size() >= minParts, "Insufficient parts: " + snapshot.size());
                    for (IMultiPart part : snapshot) {
                        BlockState appearance = part.getFormedAppearance(
                                part.self().getBlockState(), part.self().getPos(), Direction.NORTH);
                        helper.assertTrue(appearance != null, "Null appearance for part");
                        helper.assertTrue(appearance.getBlock() == expectedCasing,
                                "Expected casing " + expectedCasing + " but got " + appearance.getBlock());
                    }
                })
                .thenExecute(() -> helper.getLevel().setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState()))
                .thenWaitUntil(() -> {
                    for (IMultiPart part : snapshot) {
                        helper.assertTrue(!part.isFormed(), "Part still formed after shell removal");
                        helper.assertTrue(part.getFormedAppearance(
                                part.self().getBlockState(), part.self().getPos(), Direction.NORTH) == null,
                                "Appearance still present after shell removal");
                    }
                })
                .thenExecute(() -> helper.getLevel().setBlockAndUpdate(wall, savedState))
                .thenWaitUntil(() -> {
                    for (IMultiPart part : snapshot) {
                        helper.assertTrue(part.isFormed(), "Part not reformed after shell restore");
                        BlockState appearance = part.getFormedAppearance(
                                part.self().getBlockState(), part.self().getPos(), Direction.NORTH);
                        helper.assertTrue(appearance != null, "Null appearance after restore");
                        helper.assertTrue(appearance.getBlock() == expectedCasing,
                                "Restored casing mismatch: " + appearance.getBlock());
                    }
                })
                .thenSucceed();
    }
}
