package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

/**
 * GTSteam 1.9 steam brewing vat, rated for four parallel batches.
 * <p>
 * Wooden vat walls carry the steam hatch and the item/fluid inputs; the central drain of the vat
 * floor is the only position that accepts a process fluid output, keeping steam and process fluid
 * handling physically separated.
 */
final class SteamBrewing {
    static final int MAX_PARALLELS = 4;

    static final MultiblockMachineDefinition DEFINITION = PartCasing.STEAM.register(GTSteamModern.REGISTRATE
            .multiblock("steam_brewing", holder -> new SteamBatchMultiblockMachine(holder, MAX_PARALLELS))
            .rotationState(RotationState.ALL)
            .appearanceBlock(SteamWoodBlocks.SEALED_WOOD_WALL)
            .recipeType(GTRecipeTypes.BREWING_RECIPES)
            .recipeModifier(SteamProcessing.recipeModifier(MAX_PARALLELS), true)
            .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("F#F", "BBB", "CCC", "CCC", "CCC")
                    .aisle("###", "BOB", "G#G", "G#G", "CCC")
                    .aisle("F#F", "BBB", "CSC", "CCC", "CCC")
                    .where('S', Predicates.controller(blocks(definition.getBlock())))
                    .where('C', blocks(SteamWoodBlocks.SEALED_WOOD_WALL.get())
                            .or(abilities(PartAbility.STEAM).setExactLimit(1))
                            // Steam and general ULV/LV input buses share this predicate's quota.
                            .or(abilities(PartAbility.STEAM_IMPORT_ITEMS, PartAbility.IMPORT_ITEMS)
                                    .setMinGlobalLimited(1).setMaxGlobalLimited(4, 1))
                            .or(abilities(PartAbility.STEAM_EXPORT_ITEMS, PartAbility.EXPORT_ITEMS)
                                    .setMinGlobalLimited(1).setMaxGlobalLimited(4, 1))
                            .or(abilities(PartAbility.IMPORT_FLUIDS, SteamProcessHatches.IMPORT_FLUIDS)
                                    .setMinGlobalLimited(1).setMaxGlobalLimited(4, 1)))
                    .where('O', blocks(SteamWoodBlocks.SEALED_WOOD_WALL.get())
                            .or(abilities(PartAbility.EXPORT_FLUIDS, SteamProcessHatches.EXPORT_FLUIDS)
                                    .setMaxGlobalLimited(1)))
                    .where('G', blocks(Blocks.GLASS))
                    .where('B', blocks(SteamWoodBlocks.SEALED_WOOD_BOTTOM.get()))
                    .where('F', Predicates.frames(GTMaterials.Steel))
                    .where('#', Predicates.air())
                    .build())
            .workableCasingModel(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID,
                            "block/sealed_wood_wall"),
                    ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "block/machines/large_brewery")));

    private SteamBrewing() {}
}
