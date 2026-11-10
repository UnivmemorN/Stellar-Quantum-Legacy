package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

final class SteamBender {
    private static final int MAX_PARALLELS = 4;

    static final MultiblockMachineDefinition DEFINITION = GTSteamModern.REGISTRATE
            .multiblock("steam_bender", holder -> new SteamBatchMultiblockMachine(holder, MAX_PARALLELS))
            .rotationState(RotationState.ALL)
            .appearanceBlock(GTBlocks.CASING_BRONZE_BRICKS)
            .recipeType(GTRecipeTypes.BENDER_RECIPES)
            .recipeModifier(SteamProcessing.recipeModifier(MAX_PARALLELS), true)
            // GTSteam 1.9 layout: seven blocks wide, three deep and three tall.
            .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("TTTFFFF", "XXXXXXX", "XXXXXXX")
                    .aisle("TXT    ", "XPPPPPX", "XXXXXXX")
                    .aisle("TTTFFFF", "XSXXXXX", "XXXXXXX")
                    .where('S', Predicates.controller(blocks(definition.getBlock())))
                    .where('X', blocks(GTBlocks.CASING_BRONZE_BRICKS.get())
                            .or(abilities(PartAbility.STEAM).setExactLimit(1))
                            // The original allowed one to four item buses on each side; steam and
                            // general ULV/LV buses share the same predicate quota here.
                            .or(abilities(PartAbility.STEAM_IMPORT_ITEMS, PartAbility.IMPORT_ITEMS)
                                    .setMinGlobalLimited(1).setMaxGlobalLimited(4))
                            .or(abilities(PartAbility.STEAM_EXPORT_ITEMS, PartAbility.EXPORT_ITEMS)
                                    .setMinGlobalLimited(1).setMaxGlobalLimited(4)))
                    .where('T', blocks(GTBlocks.FIREBOX_BRONZE.get()))
                    .where('P', blocks(GTBlocks.CASING_BRONZE_PIPE.get()))
                    .where('F', Predicates.frames(GTMaterials.Bronze))
                    .where(' ', Predicates.any())
                    .build())
            .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_bronze_plated_bricks"),
                    GTCEu.id("block/machines/bender"))
            .register();

    private SteamBender() {}
}
