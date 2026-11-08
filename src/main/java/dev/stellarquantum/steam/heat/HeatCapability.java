package dev.stellarquantum.steam.heat;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;

import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;

import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Forge capability bridge for the addon's heat API.
 *
 * <p>The mod entrypoint must wire both methods:</p>
 * <ul>
 *   <li>{@link #registerCapabilities(RegisterCapabilitiesEvent)} on the mod event bus (Forge's
 *       {@code RegisterCapabilitiesEvent}).</li>
 *   <li>{@link #attachCapabilities(AttachCapabilitiesEvent)} on the Forge event bus.</li>
 * </ul>
 *
 * <p>GTM's {@code MetaMachineBlockEntity} is never replaced or patched. Instead an
 * {@link ICapabilityProvider} is attached to the block entity. The provider resolves
 * {@code getMetaMachine()} lazily on every query, because capability attachment can happen
 * before the machine is fully initialized. Only machines implementing {@link IHeatHost}
 * actually expose {@code HEAT}; every other block entity returns an empty optional.</p>
 *
 * <p>Each side gets its own {@link SideView}, so input / output face rules are enforced by the
 * capability view rather than by callers. The provider registers an invalidation listener with
 * Forge so its {@link LazyOptional}s become empty on chunk unload / block removal, and the view
 * additionally re-validates the machine on every call so a raw node reference retained by a
 * third-party cable cannot mutate an unloaded machine.</p>
 */
public final class HeatCapability {

    public static final String MOD_ID = "stellar_quantum_steam";

    /** Documented namespace id for the heat capability; Forge keys the token by interface. */
    public static final ResourceLocation HEAT_ID = ResourceLocation.fromNamespaceAndPath(MOD_ID, "heat");

    /** Attachment key (separate from the capability token, also namespaced). */
    public static final ResourceLocation HEAT_ATTACHMENT_ID = ResourceLocation.fromNamespaceAndPath(MOD_ID,
            "heat_node");

    /** The Forge capability token (Forge 1.20 has no {@code Capability.create}). */
    public static final Capability<IHeatNode> HEAT = CapabilityManager.get(new CapabilityToken<IHeatNode>() {});

    private HeatCapability() {}

    /** Creates the generic capability token; call on the Forge mod event bus. */
    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        if (event == null) return;
        event.register(IHeatNode.class);
    }

    /** Attaches the lazy host bridge to GTM machine block entities; call on the Forge event bus. */
    public static void attachCapabilities(AttachCapabilitiesEvent<BlockEntity> event) {
        if (event == null || !(event.getObject() instanceof IMachineBlockEntity holder)) return;
        MetaMachine machine = holder.getMetaMachine();
        if (machine != null && !(machine instanceof IHeatHost)) {
            // The machine is already constructed and is not a heat host: nothing to expose.
            return;
        }
        HeatProvider provider = new HeatProvider(holder);
        event.addCapability(HEAT_ATTACHMENT_ID, provider);
        // Forge 1.20 signature takes only the invalidation callback.
        event.addListener(provider::invalidate);
    }

    /** Convenience lookup used by {@link HeatTransfer}; never loads a chunk by itself. */
    public static LazyOptional<IHeatNode> getHeatNode(@Nullable BlockEntity blockEntity,
                                                      @Nullable Direction side) {
        return blockEntity == null ? LazyOptional.empty() : blockEntity.getCapability(HEAT, side);
    }

    private static final class HeatProvider implements ICapabilityProvider {

        private final IMachineBlockEntity holder;
        private final Map<Direction, LazyOptional<IHeatNode>> sidedViews = new EnumMap<>(Direction.class);
        private LazyOptional<IHeatNode> unsidedView;
        private boolean invalidated;

        private HeatProvider(IMachineBlockEntity holder) {
            this.holder = holder;
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction side) {
            if (capability != HEAT || invalidated) return LazyOptional.empty();
            IHeatHost host = resolveHost();
            if (host == null) return LazyOptional.empty();
            return viewFor(host, side).cast();
        }

        private IHeatHost resolveHost() {
            if (holder.self().isRemoved()) return null;
            MetaMachine machine = holder.getMetaMachine();
            if (!(machine instanceof IHeatHost host)) return null;
            if (machine.isInValid()) return null;
            Level level = machine.getLevel();
            if (level == null || !level.isLoaded(machine.getPos())) return null;
            return host;
        }

        private LazyOptional<IHeatNode> viewFor(IHeatHost host, @Nullable Direction side) {
            if (side == null) {
                if (unsidedView == null) {
                    unsidedView = LazyOptional.of(() -> new SideView(this, host, null));
                }
                return unsidedView;
            }
            LazyOptional<IHeatNode> view = sidedViews.get(side);
            if (view == null) {
                view = LazyOptional.of(() -> new SideView(this, host, side));
                sidedViews.put(side, view);
            }
            return view;
        }

        private void invalidate() {
            if (invalidated) return;
            invalidated = true;
            if (unsidedView != null) {
                unsidedView.invalidate();
                unsidedView = null;
            }
            for (LazyOptional<IHeatNode> view : sidedViews.values()) {
                view.invalidate();
            }
            sidedViews.clear();
        }
    }

    /**
     * Side-bound view. Every method re-validates the owning machine; a retained reference after
     * unload / removal therefore reads inert values and rejects all mutations.
     */
    private static final class SideView implements IHeatNode {

        private final HeatProvider provider;
        private final IHeatHost host;
        private final Direction side;

        private SideView(HeatProvider provider, IHeatHost host, @Nullable Direction side) {
            this.provider = provider;
            this.host = host;
            this.side = side;
        }

        private HeatContainer container() {
            if (provider.invalidated) return null;
            BlockEntity blockEntity = provider.holder.self();
            if (blockEntity.isRemoved()) return null;
            MetaMachine machine = provider.holder.getMetaMachine();
            if (machine == null || machine != host) return null;
            if (machine.isInValid()) return null;
            Level level = machine.getLevel();
            if (level == null || !level.isLoaded(machine.getPos())) return null;
            HeatContainer container = host.getHeatContainer();
            return container != null && container.getHeatCapacity() >= 0L ? container : null;
        }

        @Override
        public long getHeatStored() {
            HeatContainer container = container();
            return container == null ? 0L : container.getHeatStored();
        }

        @Override
        public long getHeatCapacity() {
            HeatContainer container = container();
            return container == null ? 0L : container.getHeatCapacity();
        }

        @Override
        public int getTemperature() {
            HeatContainer container = container();
            return container == null ? HeatMath.ROOM_TEMPERATURE : container.getTemperature();
        }

        @Override
        public int getMaxTemperature() {
            HeatContainer container = container();
            return container == null ? HeatMath.ROOM_TEMPERATURE : container.getMaxTemperature();
        }

        @Override
        public long getMaxInputHeatFlow() {
            HeatContainer container = container();
            return container == null || !host.canInputHeat(side) ? 0L : container.getMaxInputHeatFlow();
        }

        @Override
        public long getMaxOutputHeatFlow() {
            HeatContainer container = container();
            return container == null || !host.canOutputHeat(side) ? 0L : container.getMaxOutputHeatFlow();
        }

        @Override
        public long receiveHeat(long amount, int sourceTemperature, boolean simulate) {
            HeatContainer container = container();
            if (container == null || !host.canInputHeat(side)) return 0L;
            return container.receiveHeat(amount, sourceTemperature, simulate);
        }

        @Override
        public long extractHeat(long amount, boolean simulate) {
            HeatContainer container = container();
            if (container == null || !host.canOutputHeat(side)) return 0L;
            return container.extractHeat(amount, simulate);
        }
    }
}
