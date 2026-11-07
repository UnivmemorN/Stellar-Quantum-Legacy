package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IInteractedMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import com.gregtechceu.gtceu.api.machine.trait.FluidTankProxyTrait;
import com.gregtechceu.gtceu.api.machine.trait.ItemHandlerProxyTrait;
import com.gregtechceu.gtceu.common.machine.multiblock.primitive.PrimitiveWorkableMachine;
import com.gregtechceu.gtceu.utils.GTTransferUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.fluids.FluidUtil;

import static com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties.IS_FORMED;

public final class PrimitiveHatches {
    public static final MachineDefinition IMPORT_HATCH = register("primitive_import_hatch", IO.IN);
    public static final MachineDefinition EXPORT_HATCH = register("primitive_export_hatch", IO.OUT);

    private PrimitiveHatches() {}

    static void init() {}

    private static MachineDefinition register(String name, IO direction) {
        return GTSteamModern.REGISTRATE.machine(name, holder -> new Hatch(holder, direction))
                .rotationState(RotationState.ALL)
                .modelProperty(IS_FORMED, false)
                .simpleModel(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "block/primitive_hatch"))
                .register();
    }

    static final class Hatch extends MultiblockPartMachine implements IInteractedMachine {
        private final IO direction;
        private final ItemHandlerProxyTrait items;
        private final FluidTankProxyTrait fluids;
        private TickableSubscription transfer;

        Hatch(IMachineBlockEntity holder, IO direction) {
            super(holder);
            this.direction = direction;
            items = new ItemHandlerProxyTrait(this, direction);
            fluids = new FluidTankProxyTrait(this, direction);
        }

        @Override
        public void addedToController(IMultiController controller) {
            super.addedToController(controller);
            if (controller instanceof PrimitiveWorkableMachine machine) {
                items.setProxy(direction == IO.IN ? machine.importItems : machine.exportItems);
                fluids.setProxy(direction == IO.IN ? machine.importFluids : machine.exportFluids);
                if (transfer == null) transfer = subscribeServerTick(this::transfer);
            }
        }

        @Override
        public void removedFromController(IMultiController controller) {
            super.removedFromController(controller);
            disconnect();
        }

        @Override
        public void onUnload() {
            super.onUnload();
            disconnect();
        }

        private void disconnect() {
            items.setProxy(null);
            fluids.setProxy(null);
            if (transfer != null) {
                transfer.unsubscribe();
                transfer = null;
            }
        }

        private void transfer() {
            if (getOffsetTimer() % 5 != 0) return;
            var front = getFrontFacing();
            if (direction == IO.IN) {
                GTTransferUtils.getAdjacentItemHandler(getLevel(), getPos(), front).ifPresent(source ->
                        GTTransferUtils.transferItemsFiltered(source, items, getItemCapFilter(front, IO.IN)));
                if (fluids.getTanks() > 0) {
                    GTTransferUtils.getAdjacentFluidHandler(getLevel(), getPos(), front).ifPresent(source ->
                            GTTransferUtils.transferFluidsFiltered(source, fluids, getFluidCapFilter(front, IO.IN)));
                }
            } else {
                items.exportToNearby(front);
            }
        }

        @Override
        public InteractionResult onUse(BlockState state, Level level, BlockPos pos, Player player,
                                       InteractionHand hand, BlockHitResult hit) {
            if (!player.isShiftKeyDown() && fluids.getTanks() > 0 &&
                    FluidUtil.getFluidHandler(player.getItemInHand(hand)).isPresent() &&
                    (level.isClientSide || FluidUtil.interactWithFluidHandler(player, hand, fluids))) {
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            return InteractionResult.PASS;
        }

        @Override
        public boolean canShared() {
            return false;
        }

        @Override
        public boolean replacePartModelWhenFormed() {
            return false;
        }

        @Override
        public boolean shouldOpenUI(Player player, InteractionHand hand, BlockHitResult hit) {
            return false;
        }
    }
}
