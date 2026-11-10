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

final class SteamOreWasher {
    private static final int MAX_PARALLELS = 8;

    static final MultiblockMachineDefinition DEFINITION = GTSteamModern.REGISTRATE
            .multiblock("steam_ore_washer", holder -> new SteamBatchMultiblockMachine(holder, MAX_PARALLELS))
            .rotationState(RotationState.ALL)
            .appearanceBlock(GTBlocks.CASING_BRONZE_BRICKS)
            .recipeType(GTRecipeTypes.ORE_WASHER_RECIPES)
            .recipeModifier(SteamProcessing.recipeModifier(MAX_PARALLELS), true)
            .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("    TTTTT", "    MGGGM", "    MGGGM", "     MMM ", "         ", "         ")
                    .aisle("MMM TFFFT", "MMM GLLLG", "MMM G   G", "    M   M", "         ", "         ")
                    .aisle("MMM TFFFT", "MPM GLPLG", "MPM G P G", " P  M P M", " P    P  ", " PPPPPP  ")
                    .aisle("MMM TFFFT", "MSM GLLLG", "MMM G   G", "    M   M", "         ", "         ")
                    .aisle("    TTTTT", "    MGGGM", "    MGGGM", "     MMM ", "         ", "         ")
                    .where('S', Predicates.controller(blocks(definition.getBlock())))
                    .where('M', blocks(GTBlocks.CASING_BRONZE_BRICKS.get())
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
                    .where('F', blocks(GTBlocks.CASING_BRONZE_GEARBOX.get()))
                    .where('P', blocks(GTBlocks.CASING_BRONZE_PIPE.get()))
                    .where('T', blocks(GTBlocks.FIREBOX_BRONZE.get()))
                    .where('G', blocks(Blocks.GLASS))
                    // The original water element accepts empty basins and water blocks.
                    .where('L', blocks(Blocks.WATER).or(Predicates.air()))
                    .where(' ', Predicates.any())
                    .build())
            .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_bronze_plated_bricks"),
                    GTCEu.id("block/machines/ore_washer"))
            .register();

    private SteamOreWasher() {}
}
