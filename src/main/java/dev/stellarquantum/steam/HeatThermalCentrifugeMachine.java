package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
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
 * GTSteam 1.9 heat thermal centrifuge, the heat-driven thermal centrifuge of the ore chain.
 *
 * <p>The structure is the source 5x3x5 shell with the source rows kept verbatim and the native
 * LEFT/UP/FRONT pattern basis (no axis inversion). The first string of each aisle is the bottom
 * row and the first aisle is the back slice, exactly as in the other thermal controllers:</p>
 * <pre>
 * aisle 1 (back):  "#CCC#" / "#FFF#" / "#CCC#"
 * aisle 2:         "CCCCC" / "F###F" / "CCCCC"
 * aisle 3:         "CCCCC" / "F###F" / "CCCCC"
 * aisle 4:         "CCCCC" / "F###F" / "CCCCC"
 * aisle 5 (front): "#CSC#" / "#FFF#" / "#CCC#"
 * </pre>
 * <p>{@code C} is the steel solid casing and accepts exactly one heat input hatch plus one to two
 * item input hatches and one to two item output hatches. {@code F} is the steel firebox casing and
 * {@code #} is any block (the source interior predicate), not an air-only predicate. No energy
 * hatch and no fluid hatch is accepted: HU is the only energy input of this machine.</p>
 *
 * <p>The shipped production blueprint
 * {@code data/stellar_quantum_steam/structures/heat_thermal_centrifuge.nbt} is this rows-exact
 * structure, facing north. Its stored coordinates (origin = minimum corner, not a controller
 * offset) are:</p>
 * <ul>
 *     <li>controller {@code (2,0,0)} facing north: bottom row of the front wall;</li>
 *     <li>LV heat input hatch {@code (0,0,2)} facing west: the west casing wall, beside the
 *     side-mounted heat producer;</li>
 *     <li>item input bus {@code (1,0,0)} and item output bus {@code (3,0,0)} facing north.</li>
 * </ul>
 * <p>Every hatch is an ordinary native part. The blueprint contains no fuel and no HU fixture:
 * heat must come from a real producer and the documented preheat order is kept.</p>
 *
 * <p>{@link #PARALLEL_LIMIT} is the source 8. The electrical-to-HU converter
 * ({@link ThermalCentrifugeProcessing#recipeModifier(int)}) owns parallelism, HU/t, required
 * temperature and the temperature speed bonus; this class only pools the real input-hatch
 * containers into the bank and displays the bank and the working state. All recipe outputs,
 * including the chanced thermal-centrifuge byproduct, are preserved: voiding is refused even when
 * the GUI voiding mode is enabled.</p>
 */
@ParametersAreNonnullByDefault
public final class HeatThermalCentrifugeMachine extends WorkableMultiblockMachine implements IHeatConsumer,
        IDisplayUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatThermalCentrifugeMachine.class, WorkableMultiblockMachine.MANAGED_FIELD_HOLDER);

    /** Source {@code HeatMultiblockController} thermal centrifuge parallel limit. */
    public static final int PARALLEL_LIMIT = 8;

    @Nullable
    private HeatBank heatBank;

    public HeatThermalCentrifugeMachine(IMachineBlockEntity holder) {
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
                .aisle("#CCC#", "#FFF#", "#CCC#")
                .aisle("CCCCC", "F###F", "CCCCC")
                .aisle("CCCCC", "F###F", "CCCCC")
                .aisle("CCCCC", "F###F", "CCCCC")
                .aisle("#CSC#", "#FFF#", "#CCC#")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        // Source: itemInput(1, 2), itemOutput(1, 2) and exactly one INPUT_HEAT.
                        .or(abilities(ThermalMachines.INPUT_HEAT).setExactLimit(1))
                        .or(abilities(PartAbility.IMPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(2))
                        .or(abilities(PartAbility.EXPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(2)))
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
        // Detach the bank so a broken centrifuge can never keep feeding recipes or conditions.
        heatBank = HeatBank.empty();
    }

    /**
     * Refuses output voiding for every capability. The centrifuge preserves both its primary
     * outputs and the chanced thermal-centrifuge byproduct instead of discarding them.
     */
    @Override
    public boolean canVoidRecipeOutputs(RecipeCapability<?> capability) {
        return false;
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
                "stellar_quantum_steam.machine.heat_thermal_centrifuge.heat",
                "stellar_quantum_steam.machine.heat_thermal_centrifuge.temperature");
        IDisplayUIMachine.super.addDisplayText(textList);
    }
}
