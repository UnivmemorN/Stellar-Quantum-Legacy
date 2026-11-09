package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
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
import com.gregtechceu.gtceu.common.data.GTMaterials;

import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.IHeatConsumer;

import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

import javax.annotation.ParametersAreNonnullByDefault;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.frameGt;
import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.FRONT;
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.RIGHT;
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.UP;

/**
 * GTSteam 1.9 heat electronic processor: the native-HU circuit and vacuum tube machine.
 *
 * <p>The structure is the source 6x3x3 shell with the source rows kept verbatim, the first string
 * of each aisle as the bottom row and the first aisle as the back slice (the same rows-exact
 * orientation as the other thermal controllers):</p>
 * <pre>
 * aisle 1 (back)  : FFFGGG / CCCCCC / CCCCCC
 * aisle 2 (middle): FCF### / CPPPPC / CCCCCC
 * aisle 3 (front) : FFFGGG / CSCCCC / CCCCCC
 * </pre>
 * <p>{@code C} is the steel solid casing and accepts one to three item input buses, one to three
 * item output buses and exactly one heat input hatch. No fluid or energy hatch is accepted: HU is
 * the only energy input and the eight source recipes have no fluid content. {@code F} is the steel
 * firebox, {@code G} is the steel frame, {@code P} is the steel pipe casing and {@code #} is any
 * block (the source {@code any()} predicate, including air). The pattern's item-input predicate
 * previews two buses: the LV/MV circuit recipes have five distinct ingredients, so one four-slot LV
 * bus cannot hold a default EMI shape and the preview (and the blueprint) uses two LV input buses.
 * The 1..3 acceptable range is unchanged; the preview count is only the preferred shape.</p>
 *
 * <p>The shipped production blueprint
 * {@code data/stellar_quantum_steam/structures/heat_electronic_processor.nbt} is this rows-exact
 * structure, facing north. Its stored coordinates are:</p>
 * <ul>
 *     <li>controller {@code (1,1,0)} facing north: middle row of the front wall;</li>
 *     <li>LV heat input hatch {@code (0,1,1)} facing west: left casing of the middle slice;</li>
 *     <li>two LV item input buses {@code (0,1,0)} and {@code (3,1,0)} facing north on the front
 *     wall, plus LV item output bus {@code (2,1,0)} facing north on the front wall.</li>
 * </ul>
 * <p>Two input buses are required for the five-ingredient LV/MV circuit recipes (two LV buses give
 * eight item slots); the second bus sits on a plain {@code C} casing cell of the source pattern, so
 * neither the structure nor the pattern limits change. The blueprint contains no fuel and no HU
 * fixture: heat must come from a real producer and the documented preheat order is kept.</p>
 *
 * <p>{@link #PARALLEL_LIMIT} is one, matching the source {@code HeatMultiblockController} default
 * parallel count (the source processor never calls {@code setParallelLimit}). The native HU
 * modifier ({@link NativeHeatProcessing#recipeModifier(int)}) owns HU/t, required temperature and
 * the temperature speed bonus; this class only pools the input heat hatch containers and displays
 * the bank.</p>
 */
@ParametersAreNonnullByDefault
public final class HeatElectronicProcessorMachine extends WorkableMultiblockMachine implements IHeatConsumer,
        IDisplayUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatElectronicProcessorMachine.class, WorkableMultiblockMachine.MANAGED_FIELD_HOLDER);

    /** Source {@code HeatMultiblockController} default: one batch at a time. */
    public static final int PARALLEL_LIMIT = 1;

    @Nullable
    private HeatBank heatBank;

    public HeatElectronicProcessorMachine(IMachineBlockEntity holder) {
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
        // Source rows verbatim, with the source 1.9 RIGHT character direction: the char axis runs
        // east-to-west in the native default LEFT basis, so using RIGHT keeps the source columns at
        // their physical x and the documented blueprint coordinates (controller (1,1,0), two item
        // inputs (0,1,0)/(3,1,0), item output (2,1,0), heat (0,1,1)) exact. The aisle direction is
        // FRONT, so the first aisle is the back slice and the last aisle is the controller/front
        // slice.
        return FactoryBlockPattern.start(RIGHT, UP, FRONT)
                .aisle("FFFGGG", "CCCCCC", "CCCCCC")
                .aisle("FCF###", "CPPPPC", "CCCCCC")
                .aisle("FFFGGG", "CSCCCC", "CCCCCC")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        // One to three item inputs/outputs and exactly one heat input. No fluid
                        // and no energy hatch: the eight source recipes are item-only and HU is
                        // the only energy input.
                        .or(abilities(ThermalMachines.INPUT_HEAT).setExactLimit(1))
                        // Preview two input buses so default EMI/blueprint shapes can hold the
                        // five distinct ingredients of the LV/MV circuit recipes; the 1..3
                        // acceptable range is unchanged.
                        .or(abilities(PartAbility.IMPORT_ITEMS).setMinGlobalLimited(1)
                                .setMaxGlobalLimited(3).setPreviewCount(2))
                        .or(abilities(PartAbility.EXPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(3)))
                .where('F', blocks(GTBlocks.FIREBOX_STEEL.get()))
                // The source frame is MetaBlocks.FRAMES.get(Materials.Steel): the modern material
                // frame block generated by TagPrefix.frameGt.
                .where('G', blocks(ChemicalHelper.getBlock(frameGt, GTMaterials.Steel)))
                .where('P', blocks(GTBlocks.CASING_STEEL_PIPE.get()))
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
        // Detach the bank so a broken processor can never keep feeding recipes or conditions.
        heatBank = HeatBank.empty();
    }

    /**
     * Refuses output voiding for every capability. The eight native recipes produce items, and a
     * full or missing output bus must hold the batch instead of silently discarding the circuit or
     * vacuum tube. This matches the heat lava furnace policy.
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
                "stellar_quantum_steam.machine.heat_electronic_processor.heat",
                "stellar_quantum_steam.machine.heat_electronic_processor.temperature");
        IDisplayUIMachine.super.addDisplayText(textList);
    }
}
