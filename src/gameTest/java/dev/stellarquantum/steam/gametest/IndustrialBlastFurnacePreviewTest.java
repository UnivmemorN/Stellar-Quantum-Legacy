package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.IndustrialPrimitiveMachine;
import dev.stellarquantum.steam.SteamCeramics;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.Map;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class IndustrialBlastFurnacePreviewTest {
    private static final BlockPos ANCHOR = new BlockPos(8, 3, 8);

    @GameTest(template = "utility_void_17", timeoutTicks = 400)
    public static void previewPagesAndAuxiliaryCount(GameTestHelper helper) {
        var definition = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(
                ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "industrial_primitive_blast_furnace"));
        var pages = definition.getMatchingShapes();
        helper.assertTrue(pages.size() == 4, "Expected bare, left, right and double EMI previews, found " + pages.size());

        Block controller = definition.getBlock();
        var base = extract(helper, pages.get(0), controller);
        var left = extract(helper, pages.get(1), controller);
        var right = extract(helper, pages.get(2), controller);
        var both = extract(helper, pages.get(3), controller);
        var leftWing = difference(helper, left, base);
        var rightWing = difference(helper, right, base);
        assertSide(helper, leftWing, -3);
        assertSide(helper, rightWing, 3);
        leftWing.forEach((pos, state) -> {
            BlockPos mirrored = new BlockPos(-pos.getX(), pos.getY(), pos.getZ());
            helper.assertTrue(state.equals(rightWing.get(mirrored)), "Wing materials must mirror at " + mirrored);
        });
        Map<BlockPos, BlockState> union = new HashMap<>(base);
        union.putAll(leftWing);
        union.putAll(rightWing);
        helper.assertTrue(union.equals(both), "The double-wing EMI page must combine both complete single wings");

        BlockPos pipe = new BlockPos(-3, 0, 2);
        // Walk the four actual EMI configurations at one controller without forcing a rescan.
        place(helper, base, Rotation.NONE);
        helper.startSequence()
                .thenWaitUntil(() -> assertCount(helper, 0))
                .thenExecute(() -> place(helper, leftWing, Rotation.NONE))
                .thenWaitUntil(() -> assertCount(helper, 1))
                .thenExecute(() -> leftWing.keySet().forEach(pos -> helper.setBlock(ANCHOR.offset(pos), Blocks.AIR)))
                .thenWaitUntil(() -> assertCount(helper, 0))
                .thenExecute(() -> place(helper, rightWing, Rotation.NONE))
                .thenWaitUntil(() -> assertCount(helper, 1))
                .thenExecute(() -> place(helper, leftWing, Rotation.NONE))
                .thenWaitUntil(() -> assertCount(helper, 2))
                .thenExecute(() -> helper.setBlock(ANCHOR.offset(pipe), Blocks.AIR))
                .thenWaitUntil(() -> assertCount(helper, 1))
                .thenExecute(() -> helper.setBlock(ANCHOR.offset(pipe), leftWing.get(pipe)))
                .thenWaitUntil(() -> assertCount(helper, 2))
                .thenSucceed();
    }

    @GameTest(template = "utility_void_17", timeoutTicks = 300)
    public static void dualWingPreviewFormsFacingEast(GameTestHelper helper) {
        var definition = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(
                ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "industrial_primitive_blast_furnace"));
        var pages = definition.getMatchingShapes();
        var both = extract(helper, pages.get(pages.size() - 1), definition.getBlock());
        place(helper, both, Rotation.CLOCKWISE_90);
        helper.startSequence().thenWaitUntil(() -> assertCount(helper, 2)).thenSucceed();
    }

    // GTM's PatternPreviewWidget places each block at (x, y, z). Normalize by the actual
    // controller position since adding a west wing shifts its array index by four.
    private static Map<BlockPos, BlockState> extract(GameTestHelper helper, MultiblockShapeInfo page, Block controller) {
        var blocks = page.getBlocks();
        Map<BlockPos, BlockState> absolute = new HashMap<>();
        BlockPos core = null;
        for (int x = 0; x < blocks.length; x++) {
            for (int y = 0; y < blocks[x].length; y++) {
                for (int z = 0; z < blocks[x][y].length; z++) {
                    BlockState state = blocks[x][y][z].getBlockState();
                    if (state != null && !state.isAir()) {
                        BlockPos pos = new BlockPos(x, y, z);
                        absolute.put(pos, state);
                        if (state.is(controller)) {
                            core = pos;
                        }
                    }
                }
            }
        }
        helper.assertTrue(core != null, "Controller missing from EMI preview");
        BlockPos origin = core;
        Map<BlockPos, BlockState> keyed = new HashMap<>();
        absolute.forEach((pos, state) -> keyed.put(pos.subtract(origin), state));
        return keyed;
    }

    private static Map<BlockPos, BlockState> difference(GameTestHelper helper, Map<BlockPos, BlockState> full,
                                                       Map<BlockPos, BlockState> base) {
        Map<BlockPos, BlockState> result = new HashMap<>(full);
        base.forEach((pos, state) -> helper.assertTrue(result.remove(pos, state),
                "Single-wing page changed the furnace body at " + pos));
        return result;
    }

    private static void assertSide(GameTestHelper helper, Map<BlockPos, BlockState> side, int pipeX) {
        helper.assertTrue(side.size() == 37 && countBlock(side, SteamCeramics.GALVANIZED_PORCELAIN_TILES.get()) == 27
                        && countBlock(side, GTBlocks.FIREBOX_STEEL.get()) == 9
                        && countBlock(side, GTBlocks.CASING_STEEL_PIPE.get()) == 1,
                "Expected 27 porcelain, nine steel fireboxes and one pipe casing on each side");
        BlockPos pipe = new BlockPos(pipeX, 0, 2);
        helper.assertTrue(side.containsKey(pipe) && side.get(pipe).is(GTBlocks.CASING_STEEL_PIPE.get()),
                "Expected the only connecting pipe two blocks behind the controller at " + pipe);
    }

    private static long countBlock(Map<BlockPos, BlockState> blocks, Block block) {
        return blocks.values().stream().filter(state -> state.is(block)).count();
    }

    private static void assertCount(GameTestHelper helper, int expected) {
        var furnace = (IndustrialPrimitiveMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(ANCHOR));
        helper.assertTrue(furnace != null && furnace.isFormed(), "Waiting for the real preview controller to form");
        helper.assertTrue(furnace.getAuxiliaryCount() == expected,
                "Expected " + expected + " auxiliaries, found " + furnace.getAuxiliaryCount());
    }

    private static void place(GameTestHelper helper, Map<BlockPos, BlockState> blueprint, Rotation rotation) {
        blueprint.forEach((offset, state) -> {
            if (!offset.equals(BlockPos.ZERO)) {
                helper.setBlock(ANCHOR.offset(offset.rotate(rotation)), state.rotate(rotation));
            }
        });
        if (blueprint.containsKey(BlockPos.ZERO)) {
            helper.setBlock(ANCHOR, blueprint.get(BlockPos.ZERO).rotate(rotation));
        }
    }
}
