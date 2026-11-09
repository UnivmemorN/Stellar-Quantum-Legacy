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
import com.gregtechceu.gtceu.common.data.GTMaterials;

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
 * GTSteam 1.9 heat brewing vat, the heat-driven brewery of the wood chain.
 *
 * <p>The structure is the source 5x6x5 shell with the source rows kept verbatim and the native
 * LEFT/UP/FRONT pattern basis (no axis inversion). The first string of each aisle is the bottom
 * row and the first aisle is the back slice, exactly as in the other thermal controllers:</p>
 * <pre>
 * aisle 1: "     " / "     " / " XXX " / " XXX " / " XXX " / "     "
 * aisle 2: " F F " / " XXX " / "X###X" / "X###X" / "X###X" / " XXX "
 * aisle 3: "     " / " XXX " / "X###X" / "X###X" / "X###X" / " XXX "
 * aisle 4: " F F " / " XXX " / "X###X" / "X###X" / "X###X" / " XXX "
 * aisle 5: "     " / "     " / " XXX " / " XSX " / " XXX " / "     "
 * </pre>
 * <p>{@code X} is the ULV machine casing and accepts exactly one heat input hatch plus zero to two
 * item and fluid input/output hatches of each kind (the source
 * {@code optionalItemInput(2)}/{@code optionalItemOutput(2)}/{@code optionalFluidInput(2)}/
 * {@code optionalFluidOutput(2)} limits). {@code F} is a steel frame support, {@code #} is air and
 * the outer spaces are any block. No energy hatch is accepted: HU is the only energy input of this
 * machine.</p>
 *
 * <p>The shipped production blueprint
 * {@code data/stellar_quantum_steam/structures/heat_brewing_vat.nbt} is this rows-exact
 * structure, facing north. Its stored coordinates (origin = minimum corner, not a controller
 * offset) are:</p>
 * <ul>
 *     <li>controller {@code (2,3,0)} facing north: front wall, vertical centre;</li>
 *     <li>LV heat input hatch {@code (0,3,2)} facing west: the west casing wall, beside the
 *     side-mounted heat producer;</li>
 *     <li>item input bus {@code (1,3,0)} and item output bus {@code (3,3,0)} facing north;</li>
 *     <li>LV fluid input hatch {@code (1,2,0)} and LV fluid output hatch {@code (3,2,0)} facing
 *     north.</li>
 * </ul>
 * <p>Every hatch is an ordinary single-tank native part. The blueprint contains no fuel and no HU
 * fixture: heat must come from a real producer and the documented preheat order is kept.</p>
 *
 * <p>{@link #PARALLEL_LIMIT} is the source 16. The electrical-to-HU converter
 * ({@link ThermalProcessing#recipeModifier(int)}) owns parallelism, HU/t, required temperature and
 * the temperature speed bonus; this class only pools the real input-hatch containers into the
 * bank and displays the bank and the working state. The steam machine's equal-tail-duration rule is
 * deliberately not applied: a thermal batch keeps the converter's own parallel/temperature
 * coupling.</p>
 */
@ParametersAreNonnullByDefault
public final class HeatBrewingVatMachine extends WorkableMultiblockMachine implements IHeatConsumer,
        IDisplayUIMachine {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            HeatBrewingVatMachine.class, WorkableMultiblockMachine.MANAGED_FIELD_HOLDER);

    /** Source {@code HeatMultiblockController} brewing vat parallel limit. */
    public static final int PARALLEL_LIMIT = 16;

    @Nullable
    private HeatBank heatBank;

    public HeatBrewingVatMachine(IMachineBlockEntity holder) {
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
                .aisle("     ", "     ", " XXX ", " XXX ", " XXX ", "     ")
                .aisle(" F F ", " XXX ", "X###X", "X###X", "X###X", " XXX ")
                .aisle("     ", " XXX ", "X###X", "X###X", "X###X", " XXX ")
                .aisle(" F F ", " XXX ", "X###X", "X###X", "X###X", " XXX ")
                .aisle("     ", "     ", " XXX ", " XSX ", " XXX ", "     ")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('X', blocks(GTBlocks.MACHINE_CASING_ULV.get())
                        // Source: optionalItemInput(2), optionalItemOutput(2), optionalFluidInput(2),
                        // optionalFluidOutput(2) and exactly one INPUT_HEAT.
                        .or(abilities(ThermalMachines.INPUT_HEAT).setExactLimit(1))
                        .or(abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(2))
                        .or(abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(2))
                        .or(abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(2))
                        .or(abilities(PartAbility.EXPORT_FLUIDS).setMaxGlobalLimited(2)))
                .where('F', Predicates.frames(GTMaterials.Steel))
                .where('#', Predicates.air())
                .where(' ', Predicates.any())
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
        // Detach the bank so a broken vat can never keep feeding recipes or conditions.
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
                "stellar_quantum_steam.machine.heat_brewing_vat.heat",
                "stellar_quantum_steam.machine.heat_brewing_vat.temperature");
        IDisplayUIMachine.super.addDisplayText(textList);
    }
}
