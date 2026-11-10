package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

/**
 * GTSteam 1.9 steam alloy furnace, rated for eight parallel batches.
 * <p>
 * The firebox ring doubles as the combustion chamber that accepts the single steam hatch; item
 * buses are only valid on the bronze plated brick casing.
 */
final class SteamAlloyFurnace {
    static final int MAX_PARALLELS = 8;

    static final MultiblockMachineDefinition DEFINITION = GTSteamModern.REGISTRATE
            .multiblock("steam_alloy_furnace", holder -> new SteamBatchMultiblockMachine(holder, MAX_PARALLELS))
            .rotationState(RotationState.ALL)
            .appearanceBlock(GTBlocks.CASING_BRONZE_BRICKS)
            .recipeType(GTRecipeTypes.ALLOY_SMELTER_RECIPES)
            .recipeModifier(SteamProcessing.recipeModifier(MAX_PARALLELS), true)
            .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("CCC", "XXX", "XXX", "CCC")
                    .aisle("CCC", "X#X", "X#X", "CCC")
                    .aisle("CSC", "XXX", "XXX", "CCC")
                    .where('S', Predicates.controller(blocks(definition.getBlock())))
                    .where('C', blocks(GTBlocks.CASING_BRONZE_BRICKS.get())
                            // Steam and general ULV/LV input buses share this predicate's quota.
                            .or(abilities(PartAbility.STEAM_IMPORT_ITEMS, PartAbility.IMPORT_ITEMS)
                                    .setMinGlobalLimited(1).setMaxGlobalLimited(2, 1))
                            .or(abilities(PartAbility.STEAM_EXPORT_ITEMS, PartAbility.EXPORT_ITEMS)
                                    .setMinGlobalLimited(1).setMaxGlobalLimited(2, 1)))
                    .where('X', blocks(GTBlocks.FIREBOX_BRONZE.get())
                            .or(abilities(PartAbility.STEAM).setExactLimit(1)))
                    .where('#', Predicates.any())
                    .build())
            .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_bronze_plated_bricks"),
                    GTCEu.id("block/machines/alloy_smelter"))
            .register();

    private SteamAlloyFurnace() {}
}
