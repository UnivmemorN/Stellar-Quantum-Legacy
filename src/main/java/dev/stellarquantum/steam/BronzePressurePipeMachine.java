package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.UITemplate;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IUIMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.texture.ProgressTexture;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.ProgressWidget;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jetbrains.annotations.Nullable;

/**
 * A small bronze pressure pipe.
 *
 * <p>No pipe network object is cached. Every 20 ticks loaded neighbours on the six physical sides
 * are equalized pairwise by volume, so forks, detach and chunk reload are safe and the scan is
 * strictly bounded to six block positions. The six link properties drive the connected-arm model
 * and are updated only when a physical couple actually changes; losing one real couple applies one
 * legacy 1000 Pa atmospheric leak to that side.</p>
 */
public final class BronzePressurePipeMachine extends MetaMachine implements IPressureContainer, IUIMachine {
    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            BronzePressurePipeMachine.class, MetaMachine.MANAGED_FIELD_HOLDER);

    public static final BooleanProperty LINK_DOWN = BooleanProperty.create("link_down");
    public static final BooleanProperty LINK_UP = BooleanProperty.create("link_up");
    public static final BooleanProperty LINK_NORTH = BooleanProperty.create("link_north");
    public static final BooleanProperty LINK_SOUTH = BooleanProperty.create("link_south");
    public static final BooleanProperty LINK_WEST = BooleanProperty.create("link_west");
    public static final BooleanProperty LINK_EAST = BooleanProperty.create("link_east");
    private static final BooleanProperty[] LINK_PROPERTIES = {
            LINK_DOWN, LINK_UP, LINK_NORTH, LINK_SOUTH, LINK_WEST, LINK_EAST
    };

    @Persisted
    @DescSynced
    private double pressurePa = IPressureContainer.EARTH_PRESSURE;

    @Persisted
    @DescSynced
    private int connectionMask;

    /** Ephemeral: suppresses leaks for the first poll after placement or chunk reload. */
    private boolean connectionsPrimed;

    @Nullable
    private TickableSubscription tickSubscription;

    public BronzePressurePipeMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        connectionsPrimed = false;
        tickSubscription = subscribeServerTick(tickSubscription, this::tick);
    }

    @Override
    public void onUnload() {
        unsubscribe(tickSubscription);
        tickSubscription = null;
        connectionsPrimed = false;
        super.onUnload();
    }

    private void tick() {
        if (isRemote()) return;
        if (getOffsetTimer() % 20 == 0) {
            updateConnections();
            PressureExchange.equalizeAdjacent(this, this, null);
        }
    }

    private void updateConnections() {
        Level level = getLevel();
        if (level == null) return;

        int newMask = connectionMask;
        for (Direction side : Direction.values()) {
            BlockPos neighborPos = getPos().relative(side);
            if (!level.isLoaded(neighborPos)) continue;
            MetaMachine neighbor = MetaMachine.getMachine(level, neighborPos);
            boolean connected = neighbor instanceof IPressureContainer other
                    && other.canConnectPressure(side.getOpposite());
            int bit = 1 << side.ordinal();
            if (connected) {
                newMask |= bit;
            } else {
                newMask &= ~bit;
            }
        }

        if (!connectionsPrimed) {
            // Placement or reload: establish the current links without a false leak.
            connectionsPrimed = true;
            if (newMask != connectionMask) {
                connectionMask = newMask;
                markDirty();
            }
            updateRenderState(newMask);
            return;
        }

        int changed = connectionMask ^ newMask;
        if (changed == 0) return;

        for (Direction side : Direction.values()) {
            int bit = 1 << side.ordinal();
            boolean lost = (changed & bit) != 0
                    && (connectionMask & bit) != 0
                    && (newMask & bit) == 0;
            if (lost) {
                PressureExchange.leak(this);
            }
        }

        connectionMask = newMask;
        markDirty();
        updateRenderState(newMask);
    }

    private void updateRenderState(int mask) {
        var state = getRenderState();
        for (Direction side : Direction.values()) {
            state = state.setValue(LINK_PROPERTIES[side.ordinal()],
                    (mask & (1 << side.ordinal())) != 0);
        }
        setRenderState(state);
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

    private double getPressurePercent() {
        return PressureExchange.vacuumPercent(pressurePa);
    }

    @Override
    public ModularUI createUI(Player player) {
        return new ModularUI(176, 166, this, player)
                .background(GuiTextures.BACKGROUND_STEAM.get(false))
                .widget(new LabelWidget(5, 5, getBlockState().getBlock().getDescriptionId()))
                .widget(new LabelWidget(8, 28, () -> PressureExchange.pressureReading(pressurePa).getString()))
                .widget(new ProgressWidget(this::getPressurePercent, 70, 26, 10, 54)
                        .setProgressTexture(GuiTextures.PROGRESS_BAR_BOILER_EMPTY.get(false),
                                GuiTextures.PROGRESS_BAR_BOILER_HEAT)
                        .setFillDirection(ProgressTexture.FillDirection.DOWN_TO_UP)
                        .setDynamicHoverTips(pct -> PressureExchange.pressureReading(pressurePa).getString()))
                .widget(UITemplate.bindPlayerInventory(player.getInventory(),
                        GuiTextures.SLOT_STEAM.get(false), 7, 84, true));
    }
}
