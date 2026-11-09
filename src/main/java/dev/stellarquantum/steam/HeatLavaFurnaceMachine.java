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
 * GTSteam 1.9 heat lava furnace: the heat-driven stone/lava machine.
 *
 * <p>The structure is the source 3x3x3 shell, with the source rows kept in their original
 * bottom-to-top order and the native LEFT/UP/FRONT pattern basis (no axis inversion):</p>
 * <pre>
 * aisle 1: XXX / CCC / CCC
 * aisle 2: XCX / C#C / CCC
 * aisle 3: XXX / CSC / CCC
 * </pre>
 * <p>{@code X} is the steel firebox, {@code C} is steel solid casing, {@code S} is the controller
 * in the middle of the front wall and {@code #} is any block. The casing accepts one to two item
 * input buses, one to two fluid output hatches and exactly one heat input hatch. There is no item
 * output ability and no energy hatch: the only energy input is HU and the only product is lava.
 * A missing fluid output therefore blocks the recipe instead of voiding it.</p>
 *
 * <p>All three entries of {@link EvaporationLavaRecipes#HEAT_LAVA_RECIPES} are native HU recipes
 * (10 HU/t at 473 K). {@link NativeHeatProcessing#recipeModifier(int)} owns the declared HU,
 * temperature, parallelism and temperature acceleration; this controller only pools the input
 * heat hatch containers and displays the bank.</p>
 *
 * <p>The shipped {@code structures/heat_lava_furnace.nbt} is this rows-exact north-facing
 * structure: controller {@code (1,1,0)}, LV heat input hatch {@code (0,1,1)} facing west, LV item
 * input bus {@code (0,1,0)} facing north and LV fluid output hatch {@code (2,1,0)} facing north.
 * The documented preheat order is kept: warm the source before connecting the input hatch.</p>
 */
@ParametersAreNonnullByDefault
public final class HeatLavaFurnaceMachine extends WorkableMultiblockMachine implements IHeatConsumer,
        IDisplayUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatLavaFurnaceMachine.class, WorkableMultiblockMachine.MANAGED_FIELD_HOLDER);

    /** Source {@code MetaTileEntityHeatLavaFurnace.PARALLEL_LIMIT}: four batches. */
    public static final int PARALLEL_LIMIT = 4;

    @Nullable
    private HeatBank heatBank;

    public HeatLavaFurnaceMachine(IMachineBlockEntity holder) {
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
        // Source rows verbatim: the first string of each aisle is the bottom row and the first
        // aisle is the back slice, exactly as in MetaTileEntityHeatLavaFurnace.
        return FactoryBlockPattern.start()
                .aisle("XXX", "CCC", "CCC")
                .aisle("XCX", "C#C", "CCC")
                .aisle("XXX", "CSC", "CCC")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        // Exactly one heat input hatch, one to two item inputs and one to two
                        // fluid outputs. No item output and no energy hatch: lava is the only
                        // product and HU is the only energy input.
                        .or(abilities(ThermalMachines.INPUT_HEAT).setExactLimit(1))
                        .or(abilities(PartAbility.IMPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(2))
                        .or(abilities(PartAbility.EXPORT_FLUIDS).setMinGlobalLimited(1).setMaxGlobalLimited(2)))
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
        // Detach the bank so a broken furnace can never keep feeding recipes or conditions.
        heatBank = HeatBank.empty();
    }

    /**
     * Refuses output voiding for every capability. A full or missing fluid output hatch must hold
     * the batch instead of silently discarding the produced lava.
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
        HeatBank bank = getHeatBank();
        textList.add(Component.translatable("stellar_quantum_steam.machine.heat_lava_furnace.heat",
                bank.getHeatStored(), bank.getHeatCapacity()));
        textList.add(Component.translatable("stellar_quantum_steam.machine.heat_lava_furnace.temperature",
                bank.getTemperature()));
        IDisplayUIMachine.super.addDisplayText(textList);
    }
}
