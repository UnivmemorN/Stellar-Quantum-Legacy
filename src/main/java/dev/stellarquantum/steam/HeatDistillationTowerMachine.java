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
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.BACK;
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.RIGHT;
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.UP;

/**
 * GTSteam 1.9 heat distillation tower, the native-HU fractionation machine of the coal chain.
 *
 * <p>The source structure is a vertical 3x3 tower: a steel firebox floor, a steel-solid controller
 * layer, a repeatable tank-wall body (one to eight layers) and a closed tank-wall roof. The
 * controller layer also carries the only heat input hatch(es), the item ports and the single fluid
 * input hatch; every tank-wall layer may hold at most one fluid output hatch, so the shipped
 * production blueprint exposes one output per layer (three body layers plus the roof).</p>
 *
 * <p>Axis basis: the 1.9 source declares its stacked pattern with {@code start(RIGHT, FRONT, UP)}
 * and compensates with {@code getFrontFacingForStructure()} returning the opposite front, i.e. the
 * source's pattern "front" string is physically the back of the machine. The native equivalent is
 * therefore {@code FactoryBlockPattern.start(RIGHT, BACK, UP)}, which is exactly the basis native
 * GTM uses for its own {@code DistillationTowerMachine}: the first string of each aisle is the
 * row in front of the controller, the first aisle is the bottom layer and aisles stack upwards.
 * No facing override and no custom DSL translation is used.</p>
 *
 * <pre>
 * bottom   : FFF / FCF / FFF
 * control  : CSC / C#C / CCC
 * body 1..8: XXX / X#X / XXX
 * roof     : XXX / XXX / XXX
 * </pre>
 * <p>{@code C} is steel solid casing and accepts the controller, zero or one item export bus, zero
 * or one item import bus, one to three heat input hatches and exactly one fluid input hatch.
 * The source casing chain did not declare an item import ability even though every dry-distillation
 * recipe consumes eight coal; that ability is the necessary adapter and does not change the block
 * layout. {@code X} is the addon tank wall and accepts at most one fluid export hatch per vertical
 * layer. {@code F} is the steel firebox.</p>
 *
 * <p>The shipped production blueprint
 * {@code data/stellar_quantum_steam/structures/heat_distillation_tower.nbt} is a 3x6x3 tower with
 * a three-layer body (the documented default; the pattern still accepts one to eight). Its stored
 * coordinates are:</p>
 * <ul>
 *     <li>controller {@code (1,1,0)} facing north: middle of the front wall of the controller
 *     layer;</li>
 *     <li>steel firebox floor at {@code y=0}; the bottom-centre casing is the LV heat input hatch
 *     {@code (1,0,1)} facing up, so a heat source directly below the base can preheat the bank
 *     before any consumer is connected;</li>
 *     <li>item input bus {@code (0,1,0)} and item output bus {@code (2,1,0)} on the front wall;</li>
 *     <li>LV fluid input hatch {@code (0,1,1)} facing west, the single fluid input of the map;</li>
 *     <li>four LV fluid output hatches {@code (0,2,1)}, {@code (0,3,1)}, {@code (0,4,1)} and
 *     {@code (0,5,1)} facing west: one per body layer and one in the roof, each its own single
 *     tank, so every fluid fraction of a recipe has a real destination;</li>
 *     <li>tank wall on every other body and roof position.</li>
 * </ul>
 * <p>The blueprint contains no fuel and no HU fixture: heat must come from a real producer and
 * the documented preheat order is kept. The generic workable recipe logic pools all fluid outputs
 * across the four hatches and requires a simulated destination for every output, so no source
 * fraction is trimmed and a full tower refuses the batch instead of voiding it.</p>
 */
@ParametersAreNonnullByDefault
public final class HeatDistillationTowerMachine extends WorkableMultiblockMachine implements IHeatConsumer,
        IDisplayUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatDistillationTowerMachine.class, WorkableMultiblockMachine.MANAGED_FIELD_HOLDER);

    /** Source {@code HeatMultiblockController} default: one batch at a time. */
    public static final int PARALLEL_LIMIT = 1;

    /** Source body range: at least one and at most eight repeatable tank-wall layers. */
    public static final int MIN_BODY_LAYERS = 1;
    /** Source body range: at least one and at most eight repeatable tank-wall layers. */
    public static final int MAX_BODY_LAYERS = 8;

    @Nullable
    private HeatBank heatBank;

    public HeatDistillationTowerMachine(IMachineBlockEntity holder) {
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
        // Native equivalent of the source (RIGHT, FRONT, UP) DSL basis with its opposed structure
        // front, and the same basis native GTM uses for its own distillation tower. The bottom
        // layer is first, the controller layer second, the tank-wall body repeats upward and the
        // closed roof comes last; the air centre of the controller and body layers is explicit.
        return FactoryBlockPattern.start(RIGHT, BACK, UP)
                .aisle("FFF", "FCF", "FFF")
                .aisle("CSC", "C#C", "CCC")
                .aisle("XXX", "X#X", "XXX").setRepeatable(MIN_BODY_LAYERS, MAX_BODY_LAYERS)
                .aisle("XXX", "XXX", "XXX")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        // Source chain: EXPORT_ITEMS 0..1, INPUT_HEAT 1..3, IMPORT_FLUIDS exactly 1.
                        // The item import ability is the necessary adapter for the eight-coal
                        // dry-distillation recipes; the block layout is unchanged.
                        .or(abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(1))
                        .or(abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(1))
                        .or(abilities(ThermalMachines.INPUT_HEAT).setMinGlobalLimited(1).setMaxGlobalLimited(3))
                        .or(abilities(PartAbility.IMPORT_FLUIDS).setExactLimit(1)))
                .where('X', blocks(UtilityBlocks.TANK_WALL.get())
                        // Source: EXPORT_FLUIDS 0..1 per layer. Every vertical layer is one aisle,
                        // so the native per-layer limit is exactly the source limit.
                        .or(abilities(PartAbility.EXPORT_FLUIDS).setMaxLayerLimited(1)))
                .where('F', blocks(GTBlocks.FIREBOX_STEEL.get()))
                .where('#', Predicates.air())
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
        // Detach the bank so a broken tower can never keep feeding recipes or conditions.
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
                "stellar_quantum_steam.machine.heat_distillation_tower.heat",
                "stellar_quantum_steam.machine.heat_distillation_tower.temperature");
        IDisplayUIMachine.super.addDisplayText(textList);
    }
}
