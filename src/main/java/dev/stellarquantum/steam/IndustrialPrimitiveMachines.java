package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;

import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.BACK;
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.RIGHT;
import static com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.UP;

final class IndustrialPrimitiveMachines {
    static final MultiblockMachineDefinition COKE_OVEN = register("industrial_coke_oven", "coke_oven",
            GTRecipeTypes.COKE_OVEN_RECIPES, IndustrialPrimitiveMachines::cokeOven);
    static final MultiblockMachineDefinition BLAST_FURNACE = register("industrial_primitive_blast_furnace",
            "primitive_blast_furnace", GTRecipeTypes.PRIMITIVE_BLAST_FURNACE_RECIPES,
            IndustrialPrimitiveMachines::blastFurnace);

    private IndustrialPrimitiveMachines() {}

    private static MultiblockMachineDefinition register(String name, String texture, GTRecipeType recipes,
            Function<MultiblockMachineDefinition, BlockPattern> pattern) {
        var builder = GTSteamModern.REGISTRATE.multiblock(name, IndustrialPrimitiveMachine::new)
                .rotationState(RotationState.ALL)
                .appearanceBlock(SteamCeramics.GALVANIZED_PORCELAIN_TILES)
                .recipeType(recipes)
                .recipeModifier((machine, recipe) -> ((IndustrialPrimitiveMachine) machine).temperatureModifier(), true)
                .pattern(pattern)
                .workableCasingModel(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID,
                        "block/galvanized_porcelain_tiles"), GTCEu.id("block/multiblock/" + texture));
        if (recipes == GTRecipeTypes.PRIMITIVE_BLAST_FURNACE_RECIPES) {
            builder.shapeInfos(IndustrialPrimitiveMachines::blastFurnacePreviews);
            builder.tooltips(
                    Component.translatable("stellar_quantum_steam.machine.industrial_primitive_blast_furnace.heating"),
                    Component.translatable("stellar_quantum_steam.machine.industrial_primitive_blast_furnace.limit"),
                    Component.translatable("stellar_quantum_steam.machine.industrial_primitive_blast_furnace.cooling"),
                    Component.translatable("stellar_quantum_steam.machine.industrial_primitive_blast_furnace.speed"),
                    Component.translatable("stellar_quantum_steam.machine.industrial_primitive_blast_furnace.example"));
        }
        return builder.register();
    }

    private static TraceabilityPredicate itemBuses(TraceabilityPredicate casings) {
        return casings.or(abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(4, 1))
                .or(abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(4, 1));
    }

    private static BlockPattern cokeOven(MultiblockMachineDefinition definition) {
        return FactoryBlockPattern.start(RIGHT, UP, BACK)
                .aisle("XXXXX", "#XSX#", "#XXX#", "#####", "#####", "#####")
                .aisle("XXXXX", "#XPX#", "#XXX#", "#####", "#####", "#####")
                .aisle("XXXXX", "FXPXF", "FXXXF", "FFFFF", "#####", "#####")
                .aisle("BXXXB", "X#P#X", "X###X", "FXXXF", "##X##", "##X##")
                .aisleRepeatable(1, 8, "BXXXB", "X#P#X", "X###X", "FX&XF", "#X#X#", "#X#X#")
                .aisle("BXXXB", "X#P#X", "X###X", "FXXXF", "##X##", "##X##")
                .aisle("XXXXX", "FXXXF", "FXXXF", "FFFFF", "#####", "#####")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('X', itemBuses(blocks(SteamCeramics.GALVANIZED_PORCELAIN_TILES.get()))
                        .or(abilities(PartAbility.EXPORT_FLUIDS).setMaxGlobalLimited(4, 1)))
                .where('F', Predicates.frames(GTMaterials.Steel))
                .where('P', blocks(GTBlocks.CASING_STEEL_PIPE.get()))
                .where('B', blocks(GTBlocks.FIREBOX_STEEL.get()))
                .where('&', Predicates.air().or(blocks(Blocks.SNOW, Blocks.SNOW_BLOCK)))
                .where('#', Predicates.any())
                .build();
    }

    private static BlockPattern blastFurnace(MultiblockMachineDefinition definition) {
        return FactoryBlockPattern.start(RIGHT, UP, BACK)
                .aisle(" DDD ", "     ", "     ", "     ", "     ", "     ", "     ", "     ", "     ")
                .aisle("CDDDC", "CDSDC", "CDDDC", " DDD ", "     ", "     ", "     ", "     ", "     ")
                .aisle("DDDDD", "D###D", "D###D", "D###D", " DDD ", "  D  ", "  D  ", "  D  ", "  D  ")
                .aisle("DDDDD", "D#&#D", "D###D", "D###D", "D###D", " D#D ", " D#D ", " D#D ", " D#D ")
                .aisle("DDDDD", "D###D", "D###D", "D###D", " DDD ", "  D  ", "  D  ", "  D  ", "  D  ")
                .aisle("CDDDC", "CDDDC", "CDDDC", " DDD ", "     ", "     ", "     ", "     ", "     ")
                .aisle(" DDD ", "     ", "     ", "     ", "     ", "     ", "     ", "     ", "     ")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('D', itemBuses(blocks(SteamCeramics.GALVANIZED_PORCELAIN_TILES.get())
                        .setMinGlobalLimited(79).setPreviewCount(84)))
                .where('C', Predicates.frames(GTMaterials.Steel))
                .where('&', Predicates.air().or(blocks(Blocks.SNOW, Blocks.SNOW_BLOCK)))
                .where('#', Predicates.air())
                .where(' ', Predicates.any())
                .build();
    }

    private static List<MultiblockShapeInfo> blastFurnacePreviews(MultiblockMachineDefinition definition) {
        var core = definition.getPatternFactory().get().getPreview(new int[]{1, 1, 1, 1, 1, 1, 1});
        return List.of(
                new MultiblockShapeInfo(core),
                blastFurnacePreview(core, true, false),
                blastFurnacePreview(core, false, true),
                blastFurnacePreview(core, true, true));
    }

    private static MultiblockShapeInfo blastFurnacePreview(BlockInfo[][][] core, boolean left, boolean right) {
        int wingWidth = 4;
        int coreOffset = left ? wingWidth : 0;
        int width = coreOffset + core.length + (right ? wingWidth : 0);
        var expanded = new BlockInfo[width][core[0].length][core[0][0].length];
        for (var plane : expanded) {
            for (var row : plane) Arrays.fill(row, BlockInfo.EMPTY);
        }
        System.arraycopy(core, 0, expanded, coreOffset, core.length);
        if (left) addWingToPreview(expanded, 0, true);
        if (right) addWingToPreview(expanded, coreOffset + core.length, false);
        return new MultiblockShapeInfo(expanded);
    }

    private static void addWingToPreview(BlockInfo[][][] preview, int offset, boolean left) {
        for (int depth = 1; depth <= 3; depth++) {
            int z = depth + 1; // The controller sits on the second aisle of the core.
            for (int y = 0; y < 6; y++) {
                for (int x = 0; x < 4; x++) {
                    var block = IndustrialPrimitiveMachine.wingBlock(left, x, y, depth);
                    if (block != null) {
                        preview[offset + x][y][z] = BlockInfo.fromBlockState(block.defaultBlockState());
                    }
                }
            }
        }
    }
}
