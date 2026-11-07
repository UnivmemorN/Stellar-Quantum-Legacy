package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.function.Function;

public final class PrimitiveKilns {
    public static final MultiblockMachineDefinition ALLOY_KILN = register("alloy_kiln", AlloyKilnMachine::new,
            KilnRecipes.ALLOY_KILN, RecipeModifier.NO_MODIFIER, "multiblock/primitive_blast_furnace",
            "#X#", "#X#");
    public static final MultiblockMachineDefinition BRICK_KILN = register("brick_kiln", PorcelainKilnMachine::new,
            KilnRecipes.BRICK_KILN, RecipeModifier.NO_MODIFIER, "multiblock/primitive_blast_furnace",
            "#X#", "X X");
    public static final MultiblockMachineDefinition PRIMITIVE_FURNACE = register("primitive_furnace",
            FuelledPrimitiveFurnace::new, GTRecipeTypes.FURNACE_RECIPES, (machine, recipe) -> original -> {
                var batch = original.copy();
                batch.tickInputs.remove(EURecipeCapability.CAP);
                // GTSteam's fallback for vanilla smelting always ran for 128 ticks.
                if (machine.getLevel().getRecipeManager().byKey(original.id)
                        .filter(source -> source.getType() == RecipeType.SMELTING).isPresent()) {
                    batch.duration = 128;
                }
                batch.duration = Math.max(1, (int) Math.round(batch.duration * 0.5));
                return batch;
            }, "machines/electric_furnace", "XXX", "XXX");

    private PrimitiveKilns() {}

    private static MultiblockMachineDefinition register(String name,
            Function<IMachineBlockEntity, PorcelainKilnMachine> factory, GTRecipeType type,
            RecipeModifier modifier, String overlay, String roofEnds, String roofMiddle) {
        return GTSteamModern.REGISTRATE.multiblock(name, factory)
                .rotationState(RotationState.ALL)
                .appearanceBlock(SteamCeramics.GALVANIZED_PORCELAIN_TILES)
                .recipeType(type)
                .recipeModifier(modifier, true)
                .pattern(definition -> FactoryBlockPattern.start()
                        .aisle("XXX", "XXX", roofEnds)
                        .aisle("XXX", "X X", roofMiddle)
                        .aisle("XXX", "XSX", roofEnds)
                        .where('S', Predicates.controller(Predicates.blocks(definition.getBlock())))
                        .where('X', Predicates.blocks(SteamCeramics.GALVANIZED_PORCELAIN_TILES.get())
                                .or(Predicates.blocks(PrimitiveHatches.IMPORT_HATCH.getBlock()).setMaxGlobalLimited(2))
                                .or(Predicates.blocks(PrimitiveHatches.EXPORT_HATCH.getBlock()).setMaxGlobalLimited(2)))
                        .where(' ', Predicates.air())
                        .where('#', Predicates.any())
                        .build())
                .workableCasingModel(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID,
                                "block/galvanized_porcelain_tiles"), GTCEu.id("block/" + overlay))
                .register();
    }
}
