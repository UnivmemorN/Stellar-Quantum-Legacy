package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.item.tool.GTToolItem;
import com.mojang.authlib.GameProfile;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.HeatHatchMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeatConductorWireCutterTest {
    private static final int K = 673;
    private static final BlockPos SOURCE = new BlockPos(0, 2, 2), NORMAL = new BlockPos(1, 2, 2),
            INSULATED = new BlockPos(2, 2, 2), SINK = new BlockPos(3, 2, 2);

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 120)
    public static void middleCutSurvivesWrongToolAndNeighbourUpdateUntilReconnect(GameTestHelper h) {
        Rig rig = rig(h);
        h.startSequence().thenIdle(2).thenExecute(() -> assertArms(h, true, true, true, true))
                .thenExecute(() -> {
                    toggle(h, rig, NORMAL, Direction.EAST, false);
                    HeatConductorTestRig.setStored(h, rig.source(), 4, K);
                })
                .thenExecute(() -> {
                    GTToolItem tool = (GTToolItem) rig.cutter().getItem();
                    h.assertTrue(tool.getMaxDamage(rig.cutter()) > 0 && tool.getDamage(rig.cutter()) == 1,
                            "one cut must damage the steel wire cutter exactly once");
                })
                .thenIdle(4)
                .thenExecute(() -> {
                    h.assertFalse(click(h, rig, new ItemStack(Items.STICK), NORMAL, Direction.EAST)
                            .consumesAction(), "a stick must not toggle a heat pipe");
                    assertArm(h, NORMAL, Direction.EAST, false);
                    assertArm(h, INSULATED, Direction.WEST, false);
                    h.setBlock(NORMAL.above(), Blocks.STONE);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    assertArm(h, NORMAL, Direction.EAST, false);
                    assertArm(h, INSULATED, Direction.WEST, false);
                    assertQueued(h, rig, 0);
                })
                .thenExecute(() -> {
                    toggle(h, rig, INSULATED, Direction.WEST, true);
                    assertArm(h, NORMAL, Direction.EAST, true);
                })
                .thenWaitUntil(() -> h.assertTrue(rig.sink().getHeatContainer().getHeatStored() == 4
                        && rig.source().getHeatContainer().getHeatStored() == 0, "queued 4 HU did not arrive intact"))
                .thenSucceed();
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 200)
    public static void sourceAndSinkFacingEdgesBlockAndReleaseQueuedHeat(GameTestHelper h) {
        Rig rig = rig(h);
        GameTestSequence q = h.startSequence().thenIdle(2)
                .thenExecute(() -> assertArms(h, true, true, true, true));
        pulse(q, h, rig, NORMAL, Direction.WEST, 0, 4);
        pulse(q, h, rig, INSULATED, Direction.EAST, 4, 8);
        q.thenSucceed();
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 120)
    public static void eastEdgeOfUpperFaceSelectsEastArm(GameTestHelper h) {
        Rig rig = rig(h);
        h.startSequence().thenIdle(2).thenExecute(() -> {
            assertArm(h, NORMAL, Direction.EAST, true);
            h.assertTrue(clickAt(h, rig, NORMAL, Direction.UP, new Vec3(0.9, 1.0, 0.5), rig.cutter())
                    .consumesAction(), "edge click must consume the click");
            assertArm(h, NORMAL, Direction.EAST, false);
            assertArm(h, NORMAL, Direction.UP, false);
        }).thenSucceed();
    }

    private static void pulse(GameTestSequence q, GameTestHelper h, Rig rig, BlockPos pos,
            Direction face, long sinkBefore, long sinkAfter) {
        q.thenExecute(() -> {
            toggle(h, rig, pos, face, false);
            HeatConductorTestRig.setStored(h, rig.source(), 4, K);
        }).thenIdle(4).thenExecute(() -> assertQueued(h, rig, sinkBefore))
                .thenExecute(() -> toggle(h, rig, pos, face, true))
                .thenWaitUntil(() -> h.assertTrue(rig.sink().getHeatContainer().getHeatStored() == sinkAfter
                        && rig.source().getHeatContainer().getHeatStored() == 0, "queued 4 HU did not arrive intact"));
    }
    private static void toggle(GameTestHelper h, Rig rig, BlockPos pos, Direction face, boolean connected) {
        h.assertTrue(click(h, rig, rig.cutter(), pos, face).consumesAction(),
                (connected ? "reconnect" : "cut") + " must consume the click");
        assertArm(h, pos, face, connected);
    }
    private static Rig rig(GameTestHelper h) {
        HeatHatchMachine source = HeatConductorTestRig.placeHatch(h, SOURCE, GTValues.LV, true, Direction.EAST);
        HeatConductorTestRig.placePath(h, List.of(NORMAL, INSULATED),
                List.of(HeatConductorTestRig.Pipe.NORMAL, HeatConductorTestRig.Pipe.INSULATED));
        HeatHatchMachine sink = HeatConductorTestRig.placeHatch(h, SINK, GTValues.LV, false, Direction.WEST);
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "HeatPipeCutter"));
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(h.absolutePos(NORMAL)));
        var item = BuiltInRegistries.ITEM
                .getOptional(ResourceLocation.fromNamespaceAndPath("gtceu", "steel_wire_cutter")).orElse(null);
        h.assertTrue(item instanceof GTToolItem, "gtceu:steel_wire_cutter must be a registered GTToolItem");
        return new Rig(source, sink, player, item.getDefaultInstance());
    }
    private static void assertQueued(GameTestHelper h, Rig rig, long sinkBefore) {
        h.assertTrue(rig.source().getHeatContainer().getHeatStored() == 4L, "cut source must retain 4 HU");
        h.assertTrue(rig.sink().getHeatContainer().getHeatStored() == sinkBefore, "cut sink changed");
    }
    private static InteractionResult click(GameTestHelper h, Rig rig, ItemStack stack, BlockPos pos, Direction face) {
        return clickAt(h, rig, pos, face, new Vec3(0.5 + face.getStepX() * 0.5,
                0.5 + face.getStepY() * 0.5, 0.5 + face.getStepZ() * 0.5), stack);
    }
    private static InteractionResult clickAt(GameTestHelper h, Rig rig, BlockPos pos, Direction face,
            Vec3 relative, ItemStack stack) {
        BlockPos absolute = h.absolutePos(pos);
        Vec3 hit = Vec3.atLowerCornerOf(absolute).add(relative);
        rig.player().setItemInHand(InteractionHand.MAIN_HAND, stack);
        rig.player().setPos(hit);
        return rig.player().gameMode.useItemOn(rig.player(), h.getLevel(), stack,
                InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, absolute, false));
    }
    private static void assertArms(GameTestHelper h, boolean nw, boolean ne, boolean iw, boolean ie) {
        assertArm(h, NORMAL, Direction.WEST, nw);
        assertArm(h, NORMAL, Direction.EAST, ne);
        assertArm(h, INSULATED, Direction.WEST, iw);
        assertArm(h, INSULATED, Direction.EAST, ie);
    }
    private static void assertArm(GameTestHelper h, BlockPos pos, Direction face, boolean connected) {
        BlockState state = h.getBlockState(pos);
        BooleanProperty arm = PipeBlock.PROPERTY_BY_DIRECTION.get(face);
        h.assertTrue(state.hasProperty(arm) && state.getValue(arm) == connected,
                "visible " + face + " arm at " + pos + " must be " + connected + ": " + state);
    }
    private record Rig(HeatHatchMachine source, HeatHatchMachine sink, FakePlayer player, ItemStack cutter) {}
}
