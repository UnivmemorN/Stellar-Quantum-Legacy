package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockDisplayText;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.IHeatConsumer;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.annotation.ParametersAreNonnullByDefault;
import java.util.List;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

/**
 * GTSteam 1.9 heat alloy furnace: the heat-driven alloy smelter of the thermal chain.
 *
 * <p>The structure is the source 3x4x3 shell, with the source rows kept in their original
 * bottom-to-top order and the native LEFT/UP/FRONT pattern basis (no axis inversion):</p>
 * <pre>
 * aisle 1: CCC / XXX / XXX / CCC
 * aisle 2: CCC / X#X / X#X / CCC
 * aisle 3: CSC / XXX / XXX / CCC
 * </pre>
 *
 * <p>{@code C} is steel solid casing and carries the controller, exactly one heat input hatch and
 * one to three item input/output buses; {@code X} is the steel firebox; {@code #} is any block.
 * The source offers no fluid hatches, so this controller accepts/allows none. Recipes are the
 * native GTM alloy smelter recipes with a nominal parallel limit of 8; temperature, HU and
 * overclocking are owned by {@link ThermalProcessing#recipeModifier(int)}.</p>
 *
 * <p>The production {@code structures/heat_alloy_furnace.nbt} places the LV heat input hatch in
 * the bottom centre casing of the middle slice with a real dense lead lava combustor directly
 * below it. That source is outside the 3x4x3 pattern and is only the demonstrated heat supply, not
 * an extra casing layer: a dense lead lava source sustains about 16 HU/t for common 16 EU/t alloy
 * smelter recipes, while the ordinary lead coal/solar source stays near 4 HU/t and cannot carry
 * them continuously. The documented preheat order is kept: warm the source before installing the
 * input hatch, because a full hatch stops accepting HU and no longer updates its temperature.</p>
 */
@ParametersAreNonnullByDefault
public final class HeatAlloyFurnaceMachine extends WorkableMultiblockMachine implements IHeatConsumer,
        IDisplayUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatAlloyFurnaceMachine.class, WorkableMultiblockMachine.MANAGED_FIELD_HOLDER);

    /** Source {@code PARALLEL_LIMIT}: the heat alloy furnace runs at most eight batches. */
    public static final int PARALLEL_LIMIT = 8;

    @Nullable
    private HeatBank heatBank;

    public HeatAlloyFurnaceMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    //////////////////////////////////////
    // ***** Structure ******//
    //////////////////////////////////////

    static BlockPattern pattern(com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition definition) {
        // Source rows verbatim: the first string of each aisle is the bottom row and the first
        // aisle is the back slice, exactly as in MetaTileEntityHeatAlloyFurnace. Do not invert or
        // reorder the rows; the controller sits in the bottom centre of the front slice.
        return FactoryBlockPattern.start()
                .aisle("CCC", "XXX", "XXX", "CCC")
                .aisle("CCC", "X#X", "X#X", "CCC")
                .aisle("CSC", "XXX", "XXX", "CCC")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        // Exactly one heat input hatch; the ability is declared on every hatch
                        // tier definition with the modern PartAbility builder API.
                        .or(abilities(ThermalMachines.INPUT_HEAT).setExactLimit(1))
                        .or(abilities(PartAbility.IMPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(3))
                        .or(abilities(PartAbility.EXPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(3)))
                .where('X', blocks(GTBlocks.FIREBOX_STEEL.get()))
                .where('#', Predicates.any())
                .build();
    }

    @Override
    public void onStructureFormed() {
        super.onStructureFormed();
        heatBank = HeatFurnaceMachine.collectHeatBank(this);
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        // Detach the bank so a broken machine can never keep feeding recipes or conditions.
        heatBank = HeatBank.empty();
    }

    //////////////////////////////////////
    // ***** Heat consumer ******//
    //////////////////////////////////////

    @Override
    public @NotNull HeatBank getHeatBank() {
        if (heatBank == null) {
            heatBank = HeatBank.empty();
        }
        return heatBank;
    }

    /** Controller temperature as seen by the bank (293 K when nothing is attached). */
    public int getTemperature() {
        return getHeatBank().getTemperature();
    }

    public long getHeatStored() {
        return getHeatBank().getHeatStored();
    }

    public long getHeatCapacity() {
        return getHeatBank().getHeatCapacity();
    }

    //////////////////////////////////////
    // ***** Display ******//
    //////////////////////////////////////

    @Override
    public void addDisplayText(List<Component> textList) {
        MultiblockDisplayText.builder(textList, isFormed())
                .setWorkingStatus(recipeLogic.isWorkingEnabled(), recipeLogic.isActive())
                .addWorkingStatusLine()
                .addProgressLine(recipeLogic);
        HeatFurnaceMachine.addHeatBankDisplayText(textList, getHeatBank(),
                "stellar_quantum_steam.machine.heat_alloy_furnace.heat",
                "stellar_quantum_steam.machine.heat_alloy_furnace.temperature");
        IDisplayUIMachine.super.addDisplayText(textList);
    }
}
