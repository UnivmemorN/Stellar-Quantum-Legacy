package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockDisplayText;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.IHeatConsumer;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.annotation.ParametersAreNonnullByDefault;
import java.util.ArrayList;
import java.util.List;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

/**
 * GTSteam 1.9 heat furnace, the first heat-driven multiblock of the thermal chain.
 *
 * <p>The 3x3x3 shell is the source one: a steel firebox floor, steel solid casing walls with a
 * steel firebox ring, one heat input hatch, one to three ordinary item input buses and one to
 * three item output buses in the casing. The controller stands in the middle of the front wall.
 * The source orientation is preserved: firebox at the bottom, the open "#C#" rows at the top.</p>
 *
 * <p>The LV heat input hatch is placed in the bottom centre casing of the middle slice. The lead
 * coal combustor belongs one block directly below that hatch, i.e. immediately under the
 * structure base, so its UP-only heat output feeds the hatch. The shipped
 * {@code structures/heat_furnace.nbt} includes that real combustor below the housing.</p>
 *
 * <p>Recipes are GTM furnace recipes. Temperature, heat conversion and overclocking are owned by
 * {@link ThermalProcessing#recipeModifier(int)}; this class only aggregates the input hatch
 * containers into the controller bank and shows stored HU, temperature and progress.</p>
 */
@ParametersAreNonnullByDefault
public final class HeatFurnaceMachine extends WorkableMultiblockMachine implements IHeatConsumer, IDisplayUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatFurnaceMachine.class, WorkableMultiblockMachine.MANAGED_FIELD_HOLDER);

    /** Nominal parallel limit handed to the shared thermal conversion policy. */
    public static final int PARALLEL_LIMIT = 16;

    @Nullable
    private HeatBank heatBank;

    public HeatFurnaceMachine(IMachineBlockEntity holder) {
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
        // Source orientation is preserved verbatim: the first string of each aisle is the bottom
        // row, the first aisle is the back slice and the last aisle is the controller/front slice.
        // The steel firebox therefore forms the floor, the casing layer carries the controller on
        // the front wall, and the top "#C#" rows leave the roof open except for its centre spine.
        // The LV heat input hatch sits in the bottom centre casing of the middle slice, with the
        // coal source one block directly below the structure base (outside the 3x3x3 footprint).
        // Use modern GTM's native LEFT/UP/FRONT basis for the physical controller front.
        // Keep the source rows in their original bottom-to-top order.
        return FactoryBlockPattern.start()
                .aisle("FFF", "CCC", "#C#")
                .aisle("FCF", "C#C", "#C#")
                .aisle("FFF", "CSC", "#C#")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get())
                        // Exactly one heat input hatch; the heat ability is declared on every
                        // hatch tier definition with the modern PartAbility builder API.
                        .or(abilities(ThermalMachines.INPUT_HEAT).setExactLimit(1))
                        .or(abilities(PartAbility.IMPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(3))
                        .or(abilities(PartAbility.EXPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(3)))
                .where('F', blocks(GTBlocks.FIREBOX_STEEL.get()))
                .where('#', Predicates.any())
                .build();
    }

    @Override
    public void onStructureFormed() {
        super.onStructureFormed();
        heatBank = collectHeatBank(this);
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        // Detach the bank so a broken furnace can never keep feeding recipes or conditions.
        heatBank = HeatBank.empty();
    }

    //////////////////////////////////////
    // ***** Shared heat multiblock helpers ******//
    //////////////////////////////////////

    /**
     * Pools the containers of every input heat hatch attached to {@code controller}. All heat
     * multiblock controllers aggregate the same way, so the heat alloy furnace reuses this
     * instead of duplicating the part walk.
     */
    static HeatBank collectHeatBank(MultiblockControllerMachine controller) {
        List<HeatContainer> containers = new ArrayList<>();
        for (IMultiPart part : controller.getParts()) {
            if (part instanceof HeatHatchMachine hatch && !hatch.isExport) {
                containers.add(hatch.getHeatContainer());
            }
        }
        return new HeatBank(containers);
    }

    /**
     * Maximum temperature of the attached input hatches, i.e. the real bank maximum the legacy
     * source displays. An empty (unformed) bank falls back to the legacy LV value so the display
     * never reports 0 K.
     */
    static int bankMaximumTemperature(HeatBank bank) {
        int max = -1;
        for (HeatContainer container : bank.getContainers()) {
            max = Math.max(max, container.getMaxTemperature());
        }
        return max >= 0 ? max : HeatHatchMachine.MAX_TEMPERATURE;
    }

    /**
     * Adds the two shared heat readout lines with the controller-specific translation keys. The
     * temperature maximum is the actual bank maximum, not the LV constant: an MV+ input hatch
     * must display its real 873 K+ ceiling.
     */
    static void addHeatBankDisplayText(List<Component> textList, HeatBank bank,
                                       String heatKey, String temperatureKey) {
        textList.add(Component.translatable(heatKey, bank.getHeatStored(), bank.getHeatCapacity()));
        textList.add(Component.translatable(temperatureKey, bank.getTemperature(), bankMaximumTemperature(bank)));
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
        addHeatBankDisplayText(textList, getHeatBank(),
                "stellar_quantum_steam.machine.heat_furnace.heat",
                "stellar_quantum_steam.machine.heat_furnace.temperature");
        IDisplayUIMachine.super.addDisplayText(textList);
    }
}
