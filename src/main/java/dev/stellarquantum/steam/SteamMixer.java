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

final class SteamMixer {
    private static final int MAX_PARALLELS = 4;
    static final MultiblockMachineDefinition DEFINITION = GTSteamModern.REGISTRATE
            .multiblock("steam_mixer", holder ->
                    new SteamBatchMultiblockMachine(holder, MAX_PARALLELS))
            .rotationState(RotationState.ALL)
            .appearanceBlock(GTBlocks.CASING_BRONZE_BRICKS)
            .recipeType(GTRecipeTypes.MIXER_RECIPES)
            .recipeModifier(SteamProcessing.recipeModifier(MAX_PARALLELS), true)
            .pattern(definition -> FactoryBlockPattern.start()
                    .aisle(" XXX ", " XXX ", " XXX ")
                    .aisle("XXXXX", "XTGTX", "XXXXX")
                    .aisle("XXXXX", "XGFGX", "XXXXX")
                    .aisle("XXXXX", "XTGTX", "XXXXX")
                    .aisle(" XXX ", " XSX ", " XXX ")
                    .where('S', Predicates.controller(blocks(definition.getBlock())))
                    .where('X', blocks(GTBlocks.CASING_BRONZE_BRICKS.get())
                            .or(abilities(PartAbility.STEAM).setExactLimit(1))
                            // Steam and general ULV/LV input buses share this predicate's quota.
                            .or(abilities(PartAbility.STEAM_IMPORT_ITEMS, PartAbility.IMPORT_ITEMS)
                                    .setMaxGlobalLimited(4, 1))
                            .or(abilities(PartAbility.STEAM_EXPORT_ITEMS, PartAbility.EXPORT_ITEMS)
                                    .setMaxGlobalLimited(4, 1))
                            .or(abilities(PartAbility.IMPORT_FLUIDS, SteamProcessHatches.IMPORT_FLUIDS)
                                    .setMaxGlobalLimited(4, 1))
                            .or(abilities(PartAbility.EXPORT_FLUIDS, SteamProcessHatches.EXPORT_FLUIDS)
                                    .setMaxGlobalLimited(4, 1)))
                    .where('T', blocks(GTBlocks.CASING_BRONZE_PIPE.get()))
                    .where('F', Predicates.frames(GTMaterials.Bronze))
                    .where('G', blocks(GTBlocks.CASING_BRONZE_GEARBOX.get()))
                    .where(' ', Predicates.any())
                    .build())
            .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_bronze_plated_bricks"),
                    GTCEu.id("block/machines/mixer"))
            .register();

    private SteamMixer() {}
}
