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
 * GTSteam 1.9 heat cracking unit, the native-HU cracking machine of the coal chain.
 *
 * <p>The structure is the source 5x3x3 shell with the source rows kept verbatim and the native
 * LEFT/UP/FRONT pattern basis (first string of each aisle is the bottom row, first aisle is the
 * back slice, last aisle is the controller/front slice):</p>
 * <pre>
 * back  : CFCFC / CFCFC / CFCFC
 * middle: CCCCC / IPPPO / CCICC
 * front : CFCFC / CFSFC / CFCFC
 * </pre>
 * <p>{@code C} is steel solid casing and carries exactly one heat input hatch; {@code I} is steel
 * solid casing or a fluid input hatch and the whole pattern must hold exactly two of them (the two
 * fluid inputs of every cracking recipe); {@code O} is steel solid casing or exactly one fluid
 * output hatch; {@code F} is the steel firebox and {@code P} the steel pipe casing. The source
 * structure has no item ports, and the two coal-chain cracking recipes use no items, so none are
 * declared here even though the map keeps one nominal item input slot.</p>
 *
 * <p>The shipped production blueprint
 * {@code data/stellar_quantum_steam/structures/heat_cracking_unit.nbt} is this rows-exact
 * structure, facing north. Its stored coordinates are:</p>
 * <ul>
 *     <li>controller {@code (2,1,0)} facing north: centre of the front wall;</li>
 *     <li>LV heat input hatch {@code (2,0,1)} facing up: bottom-centre casing of the middle
 *     slice, so a heat producer directly below the unit preheats it through the base before any
 *     full consumer is connected without overlapping the firebox/pipe shell;</li>
 *     <li>two LV fluid input hatches {@code (4,1,1)} facing east and {@code (2,2,1)} facing up:
 *     the two single-tank ports the tar-plus-steam / tar-plus-hydrogen recipes need;</li>
 *     <li>LV fluid output hatch {@code (0,1,1)} facing west: the single cracked-gas output. The
 *     native LEFT axis runs east to west across a stored row, so the source {@code "IPPPO"} row
 *     stores its input at {@code x=4} and its output at {@code x=0};</li>
 *     <li>steel firebox columns at {@code x=1,3} of the back and front slices and the steel pipe
 *     casing row {@code (1..3,1,1)} in the middle slice.</li>
 * </ul>
 * <p>The blueprint contains no fuel and no HU fixture: heat must come from a real producer and the
 * documented preheat order is kept. Processing is governed by the native HU map through
 * {@link NativeHeatProcessing#recipeModifier(int)}, so the declared HU/t and temperature are used
 * verbatim and no EU conversion or overclock path applies.</p>
 */
@ParametersAreNonnullByDefault
public final class HeatCrackingUnitMachine extends WorkableMultiblockMachine implements IHeatConsumer,
        IDisplayUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatCrackingUnitMachine.class, WorkableMultiblockMachine.MANAGED_FIELD_HOLDER);

    /** Source {@code HeatMultiblockController} default: one batch at a time. */
    public static final int PARALLEL_LIMIT = 1;

    @Nullable
    private HeatBank heatBank;

    public HeatCrackingUnitMachine(IMachineBlockEntity holder) {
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
        // Source rows verbatim: bottom-to-top strings inside each aisle, back-to-front aisles,
        // with the controller in the middle of the front slice. Do not invert or reorder them.
        return FactoryBlockPattern.start()
                .aisle("CFCFC", "CFCFC", "CFCFC")
                .aisle("CCCCC", "IPPPO", "CCICC")
                .aisle("CFCFC", "CFSFC", "CFCFC")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        // Source: exactly one heat input hatch among the C casing blocks.
                        .or(abilities(ThermalMachines.INPUT_HEAT).setExactLimit(1)))
                // Source: the two I cells are casing or fluid input hatches and the structure must
                // contain exactly two fluid input hatches, one per single-tank port.
                .where('I', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        .or(abilities(PartAbility.IMPORT_FLUIDS).setExactLimit(2)))
                // Source: exactly one fluid output hatch among the O casing blocks.
                .where('O', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        .or(abilities(PartAbility.EXPORT_FLUIDS).setExactLimit(1)))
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
        // Detach the bank so a broken unit can never keep feeding recipes or conditions.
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
                "stellar_quantum_steam.machine.heat_cracking_unit.heat",
                "stellar_quantum_steam.machine.heat_cracking_unit.temperature");
        IDisplayUIMachine.super.addDisplayText(textList);
    }
}
