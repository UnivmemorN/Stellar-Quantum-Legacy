package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.world.level.block.Blocks;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

final class SteamHammer {
    private static final int MAX_PARALLELS = 8;

    static final MultiblockMachineDefinition DEFINITION = GTSteamModern.REGISTRATE
            .multiblock("steam_hammer", holder -> new SteamBatchMultiblockMachine(holder, MAX_PARALLELS))
            .rotationState(RotationState.ALL)
            .appearanceBlock(GTBlocks.CASING_BRONZE_BRICKS)
            .recipeType(GTRecipeTypes.FORGE_HAMMER_RECIPES)
            .recipeModifier(SteamProcessing.recipeModifier(MAX_PARALLELS), true)
            .pattern(definition -> FactoryBlockPattern.start()
                    .aisle(" XXX ", "     ", "     ", "     ", "     ", "     ", "     ")
                    .aisle("XXXXX", " XXX ", "     ", "     ", "     ", "  X  ", "     ")
                    .aisle("XXXXX", "XX XX", "X   X", "X B X", "X B X", "XXXXX", "  P  ")
                    .aisle("XXXXX", " XXX ", "     ", "     ", "     ", "  X  ", "     ")
                    .aisle(" XSX ", "     ", "     ", "     ", "     ", "     ", "     ")
                    .where('S', Predicates.controller(blocks(definition.getBlock())))
                    .where('X', blocks(GTBlocks.CASING_BRONZE_BRICKS.get())
                            .or(abilities(PartAbility.STEAM).setExactLimit(1))
                            // Steam and general ULV/LV input buses share this predicate's quota.
                            .or(abilities(PartAbility.STEAM_IMPORT_ITEMS, PartAbility.IMPORT_ITEMS)
                                    .setMinGlobalLimited(1).setMaxGlobalLimited(2))
                            .or(abilities(PartAbility.STEAM_EXPORT_ITEMS, PartAbility.EXPORT_ITEMS)
                                    .setMinGlobalLimited(1).setMaxGlobalLimited(2)))
                    .where('B', blocks(Blocks.IRON_BLOCK))
                    .where('P', blocks(GTBlocks.CASING_BRONZE_PIPE.get()))
                    .where(' ', Predicates.any())
                    .build())
            .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_bronze_plated_bricks"),
                    GTCEu.id("block/machines/forge_hammer"))
            .register();

    private SteamHammer() {}
}
