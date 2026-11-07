package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.UITemplate;
import com.gregtechceu.gtceu.api.gui.widget.SlotWidget;
import com.gregtechceu.gtceu.api.gui.widget.TankWidget;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.IUIMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.primitive.PrimitiveWorkableMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.ProgressWidget;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.fluids.FluidUtil;

public class PorcelainKilnMachine extends PrimitiveWorkableMachine implements IUIMachine {
    public PorcelainKilnMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public InteractionResult onUse(BlockState state, Level level, BlockPos pos, Player player,
                                   InteractionHand hand, BlockHitResult hit) {
        if (importFluids.getTanks() > 0 && !player.isShiftKeyDown() &&
                FluidUtil.getFluidHandler(player.getItemInHand(hand)).isPresent() &&
                (level.isClientSide || FluidUtil.interactWithFluidHandler(player, hand, importFluids))) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return super.onUse(state, level, pos, player, hand, hit);
    }

    @Override
    public ModularUI createUI(Player player) {
        var ui = new ModularUI(176, 166, this, player).background(GuiTextures.PRIMITIVE_BACKGROUND)
                .widget(new LabelWidget(5, 5, getBlockState().getBlock().getDescriptionId()))
                .widget(new ProgressWidget(recipeLogic::getProgressPercent, 76, 38, 20, 15,
                        GuiTextures.PRIMITIVE_BLAST_FURNACE_PROGRESS_BAR))
                .widget(UITemplate.bindPlayerInventory(player.getInventory(), GuiTextures.PRIMITIVE_SLOT, 7, 84, true));
        for (int slot = 0; slot < importItems.getSlots(); slot++) {
            ui.widget(new SlotWidget(importItems.storage, slot, 52, 27 + 18 * slot, true, true)
                    .setBackgroundTexture(GuiTextures.PRIMITIVE_SLOT));
        }
        for (int slot = 0; slot < exportItems.getSlots(); slot++) {
            ui.widget(new SlotWidget(exportItems.storage, slot, 104, 27 + 18 * slot, true, false)
                    .setBackgroundTexture(GuiTextures.PRIMITIVE_SLOT));
        }
        if (importFluids.getTanks() > 0) {
            ui.widget(new TankWidget(importFluids.getStorages()[0], 12, 17, 20, 58, true, true)
                    .setBackground(GuiTextures.PRIMITIVE_LARGE_FLUID_TANK)
                    .setOverlay(GuiTextures.PRIMITIVE_LARGE_FLUID_TANK_OVERLAY));
        }
        return ui;
    }
}
