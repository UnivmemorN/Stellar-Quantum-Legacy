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
 * GTSteam 1.9 heat coke oven, the heat-driven coke oven of the coal chain.
 *
 * <p>The structure is the source 3x3x4 shell with the source rows kept verbatim and the native
 * LEFT/UP/FRONT pattern basis (no axis inversion). The first string of each aisle is the bottom
 * row and the first aisle is the back slice, exactly as in the other thermal controllers:</p>
 * <pre>
 * aisle 1 (back):  "CCC" / "CCC" / "CCC"
 * aisle 2:         "FCF" / "FPF" / "FCF"
 * aisle 3:         "FCF" / "FPF" / "FCF"
 * aisle 4 (front): "CCC" / "CSC" / "CCC"
 * </pre>
 * <p>{@code C} is the steel solid casing and accepts exactly one heat input hatch plus one to
 * three item input/output hatches and up to three fluid output hatches. {@code F} is the steel
 * firebox casing and {@code P} is the steel pipe casing. No energy hatch and no fluid input are
 * accepted: HU is the only energy input and the fluid outputs exist only so creosote and carbon
 * dioxide can be recovered.</p>
 *
 * <p>The shipped production blueprint
 * {@code data/stellar_quantum_steam/structures/heat_coke_oven.nbt} is this rows-exact structure,
 * facing north. Its stored coordinates (origin = minimum corner, not a controller offset) are:</p>
 * <ul>
 *     <li>controller {@code (1,1,0)} facing north: middle row of the front wall;</li>
 *     <li>LV heat input hatch {@code (0,1,3)} facing west: the back-left casing wall;</li>
 *     <li>item input bus {@code (0,0,0)}, item output bus {@code (2,0,0)} and LV fluid output
 *     hatch {@code (1,0,0)}, all facing north on the bottom front row.</li>
 * </ul>
 * <p>Every hatch is an ordinary single-tank native part. The blueprint contains no fuel and no HU
 * fixture: heat must come from a real producer and the documented preheat order is kept.</p>
 *
 * <p>{@link #PARALLEL_LIMIT} is the source 4. The electrical-to-HU converter
 * ({@link CokeOvenThermalProcessing#recipeModifier(int)}) owns parallelism, HU/t, required
 * temperature and the temperature speed bonus; this class only pools the real input-hatch
 * containers into the bank and displays the bank and the working state. All recipe outputs are
 * preserved: voiding is refused even when the GUI voiding mode is enabled, so a formed oven with
 * no fluid output hatch simply refuses every fluid-producing recipe.</p>
 */
@ParametersAreNonnullByDefault
public final class HeatCokeOvenMachine extends WorkableMultiblockMachine implements IHeatConsumer,
        IDisplayUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatCokeOvenMachine.class, WorkableMultiblockMachine.MANAGED_FIELD_HOLDER);

    /** Source {@code HeatMultiblockController} coke oven parallel limit. */
    public static final int PARALLEL_LIMIT = 4;

    @Nullable
    private HeatBank heatBank;

    public HeatCokeOvenMachine(IMachineBlockEntity holder) {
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
                .aisle("CCC", "CCC", "CCC")
                .aisle("FCF", "FPF", "FCF")
                .aisle("FCF", "FPF", "FCF")
                .aisle("CCC", "CSC", "CCC")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        // Source: itemInput(1, 3), itemOutput(1, 3) and exactly one INPUT_HEAT.
                        // Fluid outputs are the necessary native adaptation: 0..3 are allowed so
                        // creosote and carbon dioxide can be recovered instead of voided.
                        .or(abilities(ThermalMachines.INPUT_HEAT).setExactLimit(1))
                        .or(abilities(PartAbility.IMPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(3))
                        .or(abilities(PartAbility.EXPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(3))
                        .or(abilities(PartAbility.EXPORT_FLUIDS).setMaxGlobalLimited(3)))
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
        // Detach the bank so a broken oven can never keep feeding recipes or conditions.
        heatBank = HeatBank.empty();
    }

    /**
     * Refuses output voiding for every capability. The oven must preserve actual item products
     * (coke, byproducts) and it must never silently void creosote or carbon dioxide; without a
     * free fluid output hatch the fluid-producing recipe is not consumed.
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
                "stellar_quantum_steam.machine.heat_coke_oven.heat",
                "stellar_quantum_steam.machine.heat_coke_oven.temperature");
        IDisplayUIMachine.super.addDisplayText(textList);
    }
}
