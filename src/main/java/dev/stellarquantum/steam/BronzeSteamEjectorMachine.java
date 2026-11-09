package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.UITemplate;
import com.gregtechceu.gtceu.api.gui.widget.TankWidget;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IUIMachine;
import com.gregtechceu.gtceu.api.machine.steam.SteamMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.client.model.machine.MachineRenderState;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.texture.ProgressTexture;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.ProgressWidget;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import org.jetbrains.annotations.Nullable;

/**
 * Bronze steam ejector: a 16000 mB steam-only vacuum pump.
 *
 * <p>Every 20 ticks it spends 160 mB of steam and removes 1000 Pa, but only while its front face
 * has no collision and no solid block; a single snow layer is consumed instead of blocking the
 * vent. The pressure port defaults to the rear and can be selected with a wrench on any other
 * side.</p>
 */
public final class BronzeSteamEjectorMachine extends SteamMachine
        implements IPressureContainer, IUIMachine {
    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            BronzeSteamEjectorMachine.class, SteamMachine.MANAGED_FIELD_HOLDER);

    public static final int STEAM_CAPACITY = 16 * FluidType.BUCKET_VOLUME;
    public static final int STEAM_PER_PULSE = 160;
    public static final double PRESSURE_DECREMENT_PA = 1_000.0D;

    /** Model property of the visible, wrench-selectable pressure port; the rear is the default. */
    public static final EnumProperty<RelativeDirection> SUCTION_SIDE =
            EnumProperty.create("suction_side", RelativeDirection.class);

    @Persisted
    @DescSynced
    private double pressurePa = IPressureContainer.EARTH_PRESSURE;

    @Persisted
    @DescSynced
    private Direction pressureFacing = Direction.NORTH;

    @Persisted
    private boolean pressureFacingInitialized;

    @Nullable
    private TickableSubscription tickSubscription;

    public BronzeSteamEjectorMachine(IMachineBlockEntity holder) {
        super(holder, false);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    @Override
    protected NotifiableFluidTank createSteamTank(Object... args) {
        return new NotifiableFluidTank(this, 1, STEAM_CAPACITY, IO.IN);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (!isRemote() && !pressureFacingInitialized) {
            pressureFacing = getFrontFacing().getOpposite();
            pressureFacingInitialized = true;
        }
        updateModelSuctionSide();
        tickSubscription = subscribeServerTick(tickSubscription, this::tick);
    }

    @Override
    public void onUnload() {
        unsubscribe(tickSubscription);
        tickSubscription = null;
        super.onUnload();
    }

    private void tick() {
        if (isRemote()) return;
        if (getOffsetTimer() % 20 == 0) {
            pumpOnce();
        }
        if (getOffsetTimer() % 20 == 0) {
            PressureExchange.equalizeAdjacent(this, this, getPressureFacing());
        }
    }

    private void pumpOnce() {
        if (pressurePa <= IPressureContainer.MIN_PRESSURE_PA) return;
        if (!canVentFront()) return;

        FluidStack request = new FluidStack(GTMaterials.Steam.getFluid(), STEAM_PER_PULSE);
        FluidStack available = steamTank.drainInternal(request.copy(), FluidAction.SIMULATE);
        if (available.getAmount() < STEAM_PER_PULSE) return;

        steamTank.drainInternal(request.copy(), FluidAction.EXECUTE);
        ventFront();

        // Source PressureContainer.changeParticles: the regular decrement must stay at or
        // above the 80% safety floor; otherwise halve, otherwise fall back to nominal.
        double next = pressurePa - PRESSURE_DECREMENT_PA;
        if (next >= IPressureContainer.MIN_SAFE_PRESSURE_PA) {
            pressurePa = next;
        } else if (pressurePa / 2.0D >= IPressureContainer.MIN_SAFE_PRESSURE_PA) {
            pressurePa = pressurePa / 2.0D;
        } else {
            pressurePa = IPressureContainer.MIN_PRESSURE_PA;
        }
        markDirty();
    }

    private boolean canVentFront() {
        Level level = getLevel();
        if (level == null) return false;
        BlockPos frontPos = getPos().relative(getFrontFacing());
        BlockState state = level.getBlockState(frontPos);
        if (state.getCollisionShape(level, frontPos).isEmpty()) return true;
        return state.getBlock() == Blocks.SNOW
                && state.getValue(SnowLayerBlock.LAYERS) == 1;
    }

    private void ventFront() {
        Level level = getLevel();
        if (level == null) return;
        Direction facing = getFrontFacing();
        BlockPos frontPos = getPos().relative(facing);
        BlockState state = level.getBlockState(frontPos);
        if (state.getBlock() == Blocks.SNOW
                && state.getValue(SnowLayerBlock.LAYERS) == 1) {
            level.destroyBlock(frontPos, false);
        }

        double x = getPos().getX() + 0.5D + facing.getStepX() * 0.6D;
        double y = getPos().getY() + 0.5D + facing.getStepY() * 0.6D;
        double z = getPos().getZ() + 0.5D + facing.getStepZ() * 0.6D;
        if (level instanceof ServerLevel serverLevel) {
            int count = 7 + level.random.nextInt(3);
            serverLevel.sendParticles(ParticleTypes.CLOUD, x, y, z, count,
                    facing.getStepX() / 2.0D, facing.getStepY() / 2.0D,
                    facing.getStepZ() / 2.0D, 0.1D);
        }
        if (ConfigHolder.INSTANCE.machines.machineSounds) {
            level.playSound(null, x, y, z, SoundEvents.LAVA_EXTINGUISH,
                    SoundSource.BLOCKS, 1.0F, 1.0F);
        }
    }

    public Direction getPressureFacing() {
        return pressureFacing;
    }

    public void setPressureFacing(Direction side) {
        if (side == getFrontFacing()) return;
        pressureFacing = side;
        pressureFacingInitialized = true;
        markDirty();
        updateModelSuctionSide();
    }

    /**
     * Mirrors {@code SimpleSteamMachine.updateModelVentDirection}: the persisted port direction is
     * translated into the model's relative {@link #SUCTION_SIDE} and written only when it differs.
     * Only the server writes render state; the client stays read-only, and placement (before a
     * render state exists) is handled by the deterministic {@link #pressureFacing} default.
     */
    public void updateModelSuctionSide() {
        if (isRemote()) return;
        MachineRenderState renderState = getRenderState();
        if (renderState == null || !renderState.hasProperty(SUCTION_SIDE)) return;
        Direction upwardsDir = getUpwardsFacing();
        // The upwards facing is already rotated when extended facing is enabled for the machine.
        if (getFrontFacing() == Direction.UP && !allowExtendedFacing()) {
            upwardsDir = upwardsDir.getOpposite();
        }
        RelativeDirection relative = RelativeDirection.findRelativeOf(
                getFrontFacing(), getPressureFacing(), upwardsDir);
        if (relative == null) return;
        if (renderState.getValue(SUCTION_SIDE) != relative) {
            setRenderState(renderState.setValue(SUCTION_SIDE, relative));
        }
    }

    @Override
    public boolean canConnectPressure(Direction side) {
        return side == getPressureFacing();
    }

    @Override
    public double getPressurePa() {
        return pressurePa;
    }

    @Override
    public void setPressurePa(double pressurePa) {
        double clamped = Math.max(IPressureContainer.MIN_SAFE_PRESSURE_PA,
                Math.min(IPressureContainer.EARTH_PRESSURE, pressurePa));
        if (Math.abs(clamped - this.pressurePa) < 1.0E-6D) return;
        this.pressurePa = clamped;
        markDirty();
    }

    @Override
    public void onRotated(Direction oldFacing, Direction newFacing) {
        super.onRotated(oldFacing, newFacing);
        if (!isRemote() && (!pressureFacingInitialized || pressureFacing == oldFacing.getOpposite()
                || pressureFacing == newFacing)) {
            pressureFacing = newFacing.getOpposite();
            pressureFacingInitialized = true;
            markDirty();
        }
        updateModelSuctionSide();
    }

    @Override
    protected InteractionResult onWrenchClick(Player player, InteractionHand hand,
            Direction side, BlockHitResult hitResult) {
        if (!player.isShiftKeyDown()) {
            if (side == getFrontFacing()) return InteractionResult.PASS;
            setPressureFacing(side);
            return InteractionResult.sidedSuccess(player.level().isClientSide);
        }
        return super.onWrenchClick(player, hand, side, hitResult);
    }

    private double getPressurePercent() {
        return PressureExchange.vacuumPercent(pressurePa);
    }

    @Override
    public ModularUI createUI(Player player) {
        return new ModularUI(176, 166, this, player)
                .background(GuiTextures.BACKGROUND_STEAM.get(false))
                .widget(new LabelWidget(5, 5, getBlockState().getBlock().getDescriptionId()))
                .widget(new ProgressWidget(this::getPressurePercent, 4, 19, 10, 54)
                        .setProgressTexture(GuiTextures.PROGRESS_BAR_BOILER_EMPTY.get(false),
                                GuiTextures.PROGRESS_BAR_BOILER_HEAT)
                        .setFillDirection(ProgressTexture.FillDirection.DOWN_TO_UP)
                        .setDynamicHoverTips(pct -> PressureExchange.pressureReading(pressurePa).getString()))
                .widget(new TankWidget(steamTank.getStorages()[0], 70, 26, 10, 54, true, true)
                        .setShowAmount(false)
                        .setFillDirection(ProgressTexture.FillDirection.DOWN_TO_UP)
                        .setBackground(GuiTextures.PROGRESS_BAR_BOILER_EMPTY.get(false)))
                .widget(new LabelWidget(4, 74,
                        () -> PressureExchange.pressureReading(pressurePa).getString()))
                .widget(new LabelWidget(70, 74,
                        () -> PressureExchange.pumpSteam(
                                steamTank.getFluidInTank(0).getAmount()).getString()))
                .widget(UITemplate.bindPlayerInventory(player.getInventory(),
                        GuiTextures.SLOT_STEAM.get(false), 7, 84, true));
    }
}
