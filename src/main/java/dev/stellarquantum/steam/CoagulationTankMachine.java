package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.ParallelLogic;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.BACK;
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.RIGHT;
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.UP;

/**
 * The GTSteam 1.9 coagulation tank: no energy, no internal storage, one parallel per repeatable
 * body section, and no overclocking.
 */
public final class CoagulationTankMachine extends NoEnergyMultiblockMachine {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(
            CoagulationTankMachine.class, NoEnergyMultiblockMachine.MANAGED_FIELD_HOLDER);
    public static final int MAX_LENGTH = 8;

    @Persisted @DescSynced
    private int length = 1;

    public CoagulationTankMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return FIELDS;
    }

    @Override
    public void onStructureFormed() {
        super.onStructureFormed();
        var repetitions = getPattern().getFormedRepetitionCount();
        length = repetitions.length > 1 ? Math.max(1, Math.min(MAX_LENGTH, repetitions[1])) : 1;
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        length = 1;
    }

    public int getLength() {
        return length;
    }

    static ModifierFunction parallelModifier(MetaMachine machine, GTRecipe recipe) {
        if (!(machine instanceof CoagulationTankMachine tank)) return ModifierFunction.NULL;
        int parallel = tank.length <= 1 ? 1 : ParallelLogic.getParallelAmount(machine, recipe, tank.length);
        if (parallel == 0) return ModifierFunction.NULL;
        if (parallel == 1) return ModifierFunction.IDENTITY;
        return original -> {
            GTRecipe batch = original.copy(ContentModifier.multiplier(parallel), false);
            batch.parallels = parallel;
            return batch;
        };
    }

    static BlockPattern pattern(MultiblockMachineDefinition definition) {
        return FactoryBlockPattern.start(RIGHT, UP, BACK)
                .aisle("BBB", "XSX", "XXX")
                .aisleRepeatable(1, MAX_LENGTH, "BBB", "X&X", "X#X")
                .aisle("BBB", "XXX", "XXX")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('B', blocks(SteamRubberCasingBlocks.REINFORCED_TREATED_WOOD_BOTTOM.get()))
                .where('X', blocks(SteamRubberCasingBlocks.REINFORCED_TREATED_WOOD_WALL.get())
                        .or(abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(4))
                        .or(abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(4))
                        .or(abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(4))
                        .or(abilities(PartAbility.EXPORT_FLUIDS).setMaxGlobalLimited(4)))
                .where('&', Predicates.air().or(blocks(net.minecraft.world.level.block.Blocks.SNOW,
                        net.minecraft.world.level.block.Blocks.SNOW_BLOCK)))
                .where('#', Predicates.air())
                .build();
    }
}
