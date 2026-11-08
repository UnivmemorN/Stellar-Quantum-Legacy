package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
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

import java.util.List;

import javax.annotation.ParametersAreNonnullByDefault;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

/**
 * GTSteam 1.9 heat chemical reactor, the heat-driven machine of the rubber/resin thermal recipes.
 *
 * <p>The structure is the source 3x3x3 shell with the source rows kept in their original
 * bottom-to-top order and the native LEFT/UP/FRONT pattern basis (no axis inversion):</p>
 * <pre>
 * aisle 1: CCC / CFC / CCC
 * aisle 2: CCC / CPC / CCC
 * aisle 3: CCC / CSC / CCC
 * </pre>
 * <p>{@code C} is steel solid casing, {@code F} is the steel firebox, {@code P} is the steel pipe
 * casing and {@code S} is the controller in the middle of the front wall. Exactly one heat input
 * hatch, one to three item input/output buses and one to three fluid input/output hatches may
 * replace a casing block. No energy hatch is accepted: HU is the only energy input of this
 * machine. The source 1.9 structure and its declarative builder omitted fluid hatches; the fluid
 * abilities are the necessary adapter for the seven fluid-bearing recipes and do not change the
 * block layout.</p>
 *
 * <p>The shipped blueprint uses three <em>ordinary LV</em> fluid input hatches, not a multi-tank
 * hatch: a native LV fluid input hatch ({@code GTMachines.FLUID_IMPORT_HATCH[LV]}) is always a
 * single-tank part. Five of the seven native recipes need two distinct fluids at once (water plus
 * the non-consumed acetic acid, or latex/resin plus the non-consumed sulfuric/acetic acid); the
 * two rubber-pulp recipes need only one. Three independent single-tank hatches therefore cover
 * every recipe at plain LV requirements, without a very-high-tier multi-tank hatch.</p>
 *
 * <p>{@link #PARALLEL_LIMIT} is one, matching the source {@code HeatMultiblockController} default
 * parallel count. The native HU modifier ({@link NativeHeatProcessing#recipeModifier(int)}) owns
 * the HU/t and temperature behaviour; this class only pools the real input-hatch containers into
 * the bank and displays the bank and the working state.</p>
 *
 * <p>The shipped production blueprint
 * {@code data/stellar_quantum_steam/structures/heat_chemical_reactor.nbt} is this rows-exact
 * structure, facing north (the source orientation, no 90-degree axis swap). Its stored
 * coordinates are:</p>
 * <ul>
 *     <li>controller {@code (1,1,0)} facing north: middle row of the front slice;</li>
 *     <li>steel firebox {@code (1,1,2)}: middle row centre of the back slice;</li>
 *     <li>steel pipe casing {@code (1,1,1)}: middle row centre of the middle slice;</li>
 *     <li>LV heat input hatch {@code (1,0,1)} facing up: bottom row centre of the middle slice,
 *     i.e. the bottom-centre casing where a heat source directly below the structure base can
 *     preheat it before any consumer is connected;</li>
 *     <li>item input bus {@code (0,1,0)} and item output bus {@code (2,1,0)} on the front wall;</li>
 *     <li>three ordinary LV fluid input hatches {@code (0,0,1)}, {@code (0,1,1)} and
 *     {@code (2,0,1)} facing north, each with its own single tank;</li>
 *     <li>fluid output hatch {@code (2,1,1)} facing north on the right side wall.</li>
 * </ul>
 * <p>The blueprint contains no fuel and no HU fixture: heat must come from a real producer, and
 * the documented preheat order is kept (preheat before connecting a full consumer).</p>
 */
@ParametersAreNonnullByDefault
public final class HeatChemicalReactorMachine extends WorkableMultiblockMachine implements IHeatConsumer,
        IDisplayUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatChemicalReactorMachine.class, WorkableMultiblockMachine.MANAGED_FIELD_HOLDER);

    /** Source {@code HeatMultiblockController} default: one batch at a time. */
    public static final int PARALLEL_LIMIT = 1;

    @Nullable
    private HeatBank heatBank;

    public HeatChemicalReactorMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    //////////////////////////////////////
    // ***** Structure ******//
    //////////////////////////////////////

    static BlockPattern pattern(MultiblockMachineDefinition definition) {
        // Source rows verbatim: the first string of each aisle is the bottom row, the first aisle
        // is the back slice and the last aisle is the controller/front slice. Keep the rows in
        // their original bottom-to-top order; the controller sits in the middle of the front wall.
        return FactoryBlockPattern.start()
                .aisle("CCC", "CFC", "CCC")
                .aisle("CCC", "CPC", "CCC")
                .aisle("CCC", "CSC", "CCC")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        // Exactly one heat input hatch, plus the item and fluid hatches the
                        // seven native recipes need. The old declarative structure omitted the
                        // fluid abilities; this is the adapter, not a block-layout change. The
                        // production blueprint fills the 1..3 fluid inputs with three ordinary
                        // single-tank LV hatches (a native input hatch never has more tanks).
                        .or(abilities(ThermalMachines.INPUT_HEAT).setExactLimit(1))
                        .or(abilities(PartAbility.IMPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(3))
                        .or(abilities(PartAbility.EXPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(3))
                        .or(abilities(PartAbility.IMPORT_FLUIDS).setMinGlobalLimited(1).setMaxGlobalLimited(3))
                        .or(abilities(PartAbility.EXPORT_FLUIDS).setMinGlobalLimited(1).setMaxGlobalLimited(3)))
                .where('F', blocks(GTBlocks.FIREBOX_STEEL.get()))
                .where('P', blocks(GTBlocks.CASING_STEEL_PIPE.get()))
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
        // Detach the bank so a broken reactor can never keep feeding recipes or conditions.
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
                "stellar_quantum_steam.machine.heat_chemical_reactor.heat",
                "stellar_quantum_steam.machine.heat_chemical_reactor.temperature");
        IDisplayUIMachine.super.addDisplayText(textList);
    }
}
