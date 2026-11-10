package dev.stellarquantum.steam;

import dev.stellarquantum.steam.heat.HeatCapability;
import dev.stellarquantum.steam.heat.IHeatNode;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * A player-placeable copper heat conductor.
 *
 * <p>The block deliberately owns no {@link BlockEntity}: it only transports heat through the
 * independent routing implementation. Its six connection properties are the vanilla
 * {@link PipeBlock} properties, so the vanilla pipe shape machinery supplies a correct centre
 * cube plus arms for exactly the connected sides. Arms are recomputed on placement, on every
 * neighbour change, and once on the following server tick. The deferred tick matters for a
 * machine whose block state is placed before its heat capability becomes available.</p>
 *
 * <p>Connections are server-authoritative. A neighbour is a valid peer when it is one of the ten
 * {@link CopperHeatPipes} blocks, or when its direction-bound {@code HEAT} capability node facing
 * this conductor allows a positive maximum input <em>or</em> output flow. A side whose capability
 * reports zero in both directions is isolated and stays unconnected, while an input-only host
 * stays visible even when its container is full because the advertised flow limit is independent
 * of the current fill. Unloaded neighbours and missing capabilities are simply not connected, and
 * the lookup never asks the level to load a chunk.</p>
 */
public class CopperHeatPipeBlock extends PipeBlock {

    /** Highest temperature this conductor is advertised and intended for, in kelvin. */
    public static final int MAX_TEMPERATURE_K = 1000;

    /** Half thickness in blocks for size multipliers 1, 2, 4, 8 and 16 (2, 3, 4, 5 and 6 px). */
    private static final float[] APOTHEM_BY_SIZE = {0.125F, 0.1875F, 0.25F, 0.3125F, 0.375F};

    private final boolean insulated;
    private final int sizeMultiplier;

    public CopperHeatPipeBlock(Properties properties, boolean insulated, int sizeMultiplier) {
        super(apothemFor(sizeMultiplier), properties);
        this.insulated = insulated;
        this.sizeMultiplier = sizeMultiplier;
        registerDefaultState(stateDefinition.any()
                .setValue(NORTH, false)
                .setValue(EAST, false)
                .setValue(SOUTH, false)
                .setValue(WEST, false)
                .setValue(UP, false)
                .setValue(DOWN, false));
    }

    private static float apothemFor(int sizeMultiplier) {
        return switch (sizeMultiplier) {
            case 1 -> APOTHEM_BY_SIZE[0];
            case 2 -> APOTHEM_BY_SIZE[1];
            case 4 -> APOTHEM_BY_SIZE[2];
            case 8 -> APOTHEM_BY_SIZE[3];
            case 16 -> APOTHEM_BY_SIZE[4];
            default -> throw new IllegalArgumentException("Unsupported copper heat conductor size: "
                    + sizeMultiplier);
        };
    }

    /** Heat lost over one block, in basis points (1/100 of one percent). */
    public int lossBasisPoints() {
        return insulated ? 5 : (sizeMultiplier <= 2 ? 10 : 15);
    }

    /** Nominal heat flow in HU per tick. */
    public int nominalFlow() {
        return 100 * sizeMultiplier;
    }

    public boolean insulated() {
        return insulated;
    }

    public int sizeMultiplier() {
        return sizeMultiplier;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST, UP, DOWN);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockState state = defaultBlockState();
        // The client receives the authoritative state from the server; evaluating capabilities
        // there would only introduce a second, potentially divergent view.
        return level.isClientSide ? state : connectedState(state, level, context.getClickedPos());
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState,
                        boolean isMoving) {
        super.onPlace(state, level, pos, oldState, isMoving);
        if (level.isClientSide) return;
        updateConnections(level, pos, state);
        // A heat capability may be attached after its block state. Re-evaluate once on the next
        // tick so a freshly placed conductor still shows that connection immediately.
        level.scheduleTick(pos, this, 1);
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                BlockPos neighborPos, boolean isMoving) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, isMoving);
        if (level.isClientSide) return;
        updateConnections(level, pos, state);
        level.scheduleTick(pos, this, 1);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        updateConnections(level, pos, state);
    }

    private void updateConnections(Level level, BlockPos pos, BlockState state) {
        BlockState connected = connectedState(state, level, pos);
        if (connected != state) {
            level.setBlock(pos, connected, Block.UPDATE_CLIENTS | Block.UPDATE_NEIGHBORS);
        }
    }

    private static BlockState connectedState(BlockState state, Level level, BlockPos pos) {
        BlockState result = state;
        for (Direction direction : Direction.values()) {
            BooleanProperty property = PROPERTY_BY_DIRECTION.get(direction);
            boolean connected = canConnect(level, pos, direction);
            if (result.getValue(property) != connected) {
                result = result.setValue(property, connected);
            }
        }
        return result;
    }

    private static boolean canConnect(Level level, BlockPos pos, Direction direction) {
        BlockPos neighborPos = pos.relative(direction);
        // hasChunkAt is a non-loading query; an unloaded neighbour can never be a valid peer.
        if (!level.hasChunkAt(neighborPos)) return false;
        BlockState neighborState = level.getBlockState(neighborPos);
        if (neighborState.getBlock() instanceof CopperHeatPipeBlock) return true;
        BlockEntity blockEntity = level.getBlockEntity(neighborPos);
        // Capability queries are side-bound: the neighbour's face toward this conductor decides
        // whether the arm exists, so isolated outputs and input-only hosts are oriented correctly.
        return blockEntity != null && isHeatPeer(blockEntity, direction.getOpposite());
    }

    private static boolean isHeatPeer(BlockEntity blockEntity, Direction faceTowardPipe) {
        IHeatNode node = HeatCapability.getHeatNode(blockEntity, faceTowardPipe).orElse(null);
        // Flow limits describe the face's role, not its current headroom, so a full input host
        // still advertises a positive maximum input flow and remains visibly connected.
        return node != null && (node.getMaxInputHeatFlow() > 0L || node.getMaxOutputHeatFlow() > 0L);
    }

    /** Block item that adds the conductor's heat, loss and temperature summary to the tooltip. */
    public static final class PipeBlockItem extends BlockItem {

        private final CopperHeatPipeBlock pipe;

        public PipeBlockItem(CopperHeatPipeBlock block, Item.Properties properties) {
            super(block, properties);
            this.pipe = block;
        }

        @Override
        public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                    TooltipFlag flag) {
            super.appendHoverText(stack, level, tooltip, flag);
            String lossPercent = String.format(Locale.ROOT, "%.2f", pipe.lossBasisPoints() / 100.0F);
            tooltip.add(Component.translatable("stellar_quantum_steam.heat_pipe.tooltip",
                    pipe.nominalFlow(), lossPercent, MAX_TEMPERATURE_K).withStyle(ChatFormatting.GRAY));
        }
    }
}
