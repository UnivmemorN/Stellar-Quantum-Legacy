package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.ICoverable;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.item.tool.GTToolType;
import com.gregtechceu.gtceu.api.item.tool.IToolGridHighlight;
import com.gregtechceu.gtceu.api.item.tool.ToolHelper;
import com.lowdragmc.lowdraglib.gui.texture.ResourceTexture;

import dev.stellarquantum.steam.heat.HeatCapability;
import dev.stellarquantum.steam.heat.HeatPipeConnections;
import dev.stellarquantum.steam.heat.IHeatNode;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A player-placeable copper heat conductor.
 *
 * <p>The block deliberately owns no {@link BlockEntity}: it only transports heat through the
 * independent routing implementation. Its six connection properties are the vanilla
 * {@link PipeBlock} properties, so the vanilla pipe shape machinery supplies a correct centre
 * cube plus arms for exactly the connected sides. Arms are recomputed on placement, on every
 * neighbour change, and once on the following server tick, respecting the player's wire-cutter edits. The deferred tick matters for a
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
public class CopperHeatPipeBlock extends PipeBlock implements IToolGridHighlight {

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
        return level instanceof ServerLevel server ? connectedState(state, server, context.getClickedPos()) : state;
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState,
                        boolean isMoving) {
        super.onPlace(state, level, pos, oldState, isMoving);
        if (!(level instanceof ServerLevel server)) return;
        updateConnections(server, pos, state);
        // A heat capability may be attached after its block state. Re-evaluate once on the next
        // tick so a freshly placed conductor still shows that connection immediately.
        level.scheduleTick(pos, this, 1);
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                BlockPos neighborPos, boolean isMoving) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, isMoving);
        if (!(level instanceof ServerLevel server)) return;
        updateConnections(server, pos, state);
        level.scheduleTick(pos, this, 1);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        updateConnections(level, pos, state);
    }

    private static void updateConnections(ServerLevel level, BlockPos pos, BlockState state) {
        BlockState connected = connectedState(state, level, pos);
        if (connected != state) {
            level.setBlock(pos, connected, Block.UPDATE_CLIENTS | Block.UPDATE_NEIGHBORS);
        }
    }

    private static BlockState connectedState(BlockState state, ServerLevel level, BlockPos pos) {
        HeatPipeConnections edits = HeatPipeConnections.get(level);
        BlockState result = state;
        for (Direction direction : Direction.values()) {
            BooleanProperty property = PROPERTY_BY_DIRECTION.get(direction);
            boolean connected = !edits.isClosed(pos, direction)
                    && !edits.isClosed(pos.relative(direction), direction.getOpposite())
                    && (edits.isForcedOpen(pos, direction) || canConnect(level, pos, direction));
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

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (level instanceof ServerLevel server && !state.is(replacement.getBlock())) {
            HeatPipeConnections.get(server).remove(pos);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (!ToolHelper.getToolTypes(held).contains(GTToolType.WIRE_CUTTER) || !ToolHelper.canUse(held)) {
            return InteractionResult.PASS;
        }
        Direction side = ICoverable.determineGridSideHit(hit);
        if (side == null) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) {
            toggleFace(server, pos, state, side);
            if (player instanceof ServerPlayer serverPlayer) {
                ToolHelper.playToolSound(GTToolType.WIRE_CUTTER, serverPlayer);
                if (!player.isCreative()) ToolHelper.damageItem(held, serverPlayer, 1);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static void toggleFace(ServerLevel level, BlockPos pos, BlockState state, Direction side) {
        boolean closing = state.getValue(PROPERTY_BY_DIRECTION.get(side));
        BlockPos other = pos.relative(side);
        boolean otherPipe = level.hasChunkAt(other) &&
                level.getBlockState(other).getBlock() instanceof CopperHeatPipeBlock;
        HeatPipeConnections edits = HeatPipeConnections.get(level);
        // Opening an attached face returns it to automatic mode. An open end in air is a visible stub.
        edits.setFace(pos, side, closing, !closing && !canConnect(level, pos, side));
        if (otherPipe) edits.setFace(other, side.getOpposite(), closing, false);
        // Publish only after both face edits have been recorded, since neighbour callbacks run immediately.
        updateConnections(level, pos, state);
        if (otherPipe) updateConnections(level, other, level.getBlockState(other));
    }

    @Override
    public boolean shouldRenderGrid(Player player, BlockPos pos, BlockState state, ItemStack held,
                                    Set<GTToolType> toolTypes) {
        return toolTypes.contains(GTToolType.WIRE_CUTTER);
    }

    @Override
    public @Nullable ResourceTexture sideTips(Player player, BlockPos pos, BlockState state,
                                               Set<GTToolType> toolTypes, Direction side) {
        if (!toolTypes.contains(GTToolType.WIRE_CUTTER)) return null;
        return state.getValue(PROPERTY_BY_DIRECTION.get(side)) ?
                GuiTextures.TOOL_PIPE_CONNECT : GuiTextures.TOOL_PIPE_BLOCK;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext entity && entity.getEntity() instanceof Player player &&
                (ToolHelper.getToolTypes(player.getMainHandItem()).contains(GTToolType.WIRE_CUTTER) ||
                        ToolHelper.getToolTypes(player.getOffhandItem()).contains(GTToolType.WIRE_CUTTER))) {
            return Shapes.block();
        }
        return super.getShape(state, level, pos, context);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return super.getShape(state, level, pos, context);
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
            tooltip.add(Component.translatable("stellar_quantum_steam.heat_pipe.wire_cutter").withStyle(ChatFormatting.GRAY));
        }
    }
}
