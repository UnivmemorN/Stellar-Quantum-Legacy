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
 * GTSteam 1.9 heat fermenter, the heat-driven fermenting machine of the wood chain.
 *
 * <p>The structure is the source 5x4x5 shell with the source rows kept verbatim and the native
 * LEFT/UP/FRONT pattern basis (no axis inversion). The first string of each aisle is the bottom
 * row and the first aisle is the back slice, exactly as in the other thermal controllers:</p>
 * <pre>
 * aisle 1: "CCCCC" / "CFFFC" / "CFFFC" / "CCCCC"
 * aisle 2: "CCCCC" / "F###F" / "F###F" / "CCCCC"
 * aisle 3: "CCCCC" / "F###F" / "F###F" / "CCCCC"
 * aisle 4: "CCCCC" / "F###F" / "F###F" / "CCCCC"
 * aisle 5: "CCSCC" / "CFFFC" / "CFFFC" / "CCCCC"
 * </pre>
 * <p>{@code C} is the steel solid casing and accepts exactly one heat input hatch plus one to three
 * item and fluid input/output hatches of each kind. {@code F} is the steel firebox casing and
 * {@code #} is any block (the source interior predicate), not an air-only predicate. The source
 * unused {@code P} pipe symbol is omitted without changing the layout. No energy hatch is
 * accepted: HU is the only energy input of this machine.</p>
 *
 * <p>The shipped production blueprint
 * {@code data/stellar_quantum_steam/structures/heat_fermenter.nbt} is this rows-exact structure,
 * facing north. Its stored coordinates (origin = minimum corner, not a controller offset) are:</p>
 * <ul>
 *     <li>controller {@code (2,0,0)} facing north: bottom row of the front wall;</li>
 *     <li>LV heat input hatch {@code (0,0,2)} facing west: the west casing wall, beside the
 *     side-mounted heat producer;</li>
 *     <li>item input bus {@code (0,0,0)} and item output bus {@code (4,0,0)} facing north;</li>
 *     <li>LV fluid input hatch {@code (1,0,0)} and LV fluid output hatch {@code (3,0,0)} facing
 *     north.</li>
 * </ul>
 * <p>Every hatch is an ordinary single-tank native part. The blueprint contains no fuel and no HU
 * fixture: heat must come from a real producer and the documented preheat order is kept.</p>
 *
 * <p>{@link #PARALLEL_LIMIT} is the source 16. The electrical-to-HU converter
 * ({@link ThermalProcessing#recipeModifier(int)}) owns parallelism, HU/t, required temperature and
 * the temperature speed bonus; this class only pools the real input-hatch containers into the
 * bank and displays the bank and the working state. The steam machine's equal-tail-duration rule is
 * deliberately not applied.</p>
 */
@ParametersAreNonnullByDefault
public final class HeatFermenterMachine extends WorkableMultiblockMachine implements IHeatConsumer,
        IDisplayUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatFermenterMachine.class, WorkableMultiblockMachine.MANAGED_FIELD_HOLDER);

    /** Source {@code HeatMultiblockController} fermenter parallel limit. */
    public static final int PARALLEL_LIMIT = 16;

    @Nullable
    private HeatBank heatBank;

    public HeatFermenterMachine(IMachineBlockEntity holder) {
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
        // is the back slice and the last aisle is the controller/front slice.
        return FactoryBlockPattern.start()
                .aisle("CCCCC", "CFFFC", "CFFFC", "CCCCC")
                .aisle("CCCCC", "F###F", "F###F", "CCCCC")
                .aisle("CCCCC", "F###F", "F###F", "CCCCC")
                .aisle("CCCCC", "F###F", "F###F", "CCCCC")
                .aisle("CCSCC", "CFFFC", "CFFFC", "CCCCC")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        // Source: itemInput(1, 3), itemOutput(1, 3), fluidInput(1, 3),
                        // fluidOutput(1, 3) and exactly one INPUT_HEAT.
                        .or(abilities(ThermalMachines.INPUT_HEAT).setExactLimit(1))
                        .or(abilities(PartAbility.IMPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(3))
                        .or(abilities(PartAbility.EXPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(3))
                        .or(abilities(PartAbility.IMPORT_FLUIDS).setMinGlobalLimited(1).setMaxGlobalLimited(3))
                        .or(abilities(PartAbility.EXPORT_FLUIDS).setMinGlobalLimited(1).setMaxGlobalLimited(3)))
                .where('F', blocks(GTBlocks.FIREBOX_STEEL.get()))
                // The source interior predicate is ANY, not AIR.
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
        // Detach the bank so a broken fermenter can never keep feeding recipes or conditions.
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
                "stellar_quantum_steam.machine.heat_fermenter.heat",
                "stellar_quantum_steam.machine.heat_fermenter.temperature");
        IDisplayUIMachine.super.addDisplayText(textList);
    }
}
