package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.IEnvironmentalHazardEmitter;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import net.minecraft.world.level.block.Blocks;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.BACK;
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.RIGHT;
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.UP;

/**
 * The GTSteam 1.9 septic tank: a no-energy fermenter with real input/output hatches. GTM's
 * fermenting recipes carry a small EU cost, so the modifier strips only that cost and leaves the
 * original duration and products alone.
 */
public final class SepticTankMachine extends NoEnergyMultiblockMachine implements IEnvironmentalHazardEmitter {
    public SepticTankMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    static ModifierFunction noEnergyModifier(MetaMachine machine, GTRecipe recipe) {
        if (recipe.outputs.containsKey(EURecipeCapability.CAP) ||
                recipe.tickOutputs.containsKey(EURecipeCapability.CAP)) {
            return ModifierFunction.NULL;
        }
        return original -> {
            GTRecipe copy = original.copy();
            copy.inputs.remove(EURecipeCapability.CAP);
            copy.tickInputs.remove(EURecipeCapability.CAP);
            copy.inputChanceLogics.remove(EURecipeCapability.CAP);
            copy.tickInputChanceLogics.remove(EURecipeCapability.CAP);
            return copy;
        };
    }

    static BlockPattern pattern(MultiblockMachineDefinition definition) {
        return FactoryBlockPattern.start(RIGHT, UP, BACK)
                .aisle("CCSCC", "CFFFC", "CFFFC", "CCCCC")
                .aisle("CCCCC", "F###F", "F###F", "CCCCC")
                .aisle("CCCCC", "F###F", "F###F", "CCCCC")
                .aisle("CCCCC", "F###F", "F###F", "CCCCC")
                .aisle("CCCCC", "CFFFC", "CFFFC", "CCCCC")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('C', blocks(Blocks.BRICKS)
                        .or(abilities(PartAbility.IMPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(3))
                        .or(abilities(PartAbility.EXPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(3))
                        .or(abilities(PartAbility.IMPORT_FLUIDS).setMinGlobalLimited(1).setMaxGlobalLimited(3))
                        .or(abilities(PartAbility.EXPORT_FLUIDS).setMinGlobalLimited(1).setMaxGlobalLimited(3)))
                .where('F', blocks(GTBlocks.COIL_CUPRONICKEL.get()))
                .where('#', Predicates.any())
                .build();
    }

    @Override
    public float getHazardStrengthPerOperation() {
        return 0.0025f;
    }

    @Override
    public void afterWorking() {
        super.afterWorking();
        spreadEnvironmentalHazard();
    }
}
