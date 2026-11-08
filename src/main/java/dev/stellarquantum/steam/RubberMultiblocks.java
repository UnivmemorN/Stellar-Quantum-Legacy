package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;

/**
 * The rubber-chain multiblocks. Both keep the GTSteam 1.9 no-energy behaviour; only the
 * coagulation tank scales its parallel count with the repeatable body length.
 */
public final class RubberMultiblocks {
    public static final MultiblockMachineDefinition COAGULATION_TANK = GTSteamModern.REGISTRATE
            .multiblock("coagulation_tank", CoagulationTankMachine::new)
            .rotationState(RotationState.ALL)
            .appearanceBlock(() -> SteamRubberCasingBlocks.REINFORCED_TREATED_WOOD_WALL.get())
            .recipeType(SteamRubberRecipes.COAGULATION_RECIPES)
            .recipeModifier(CoagulationTankMachine::parallelModifier, true)
            .pattern(CoagulationTankMachine::pattern)
            .workableCasingModel(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID,
                            "block/casings/reinforced_treated_wood_wall"),
                    GTCEu.id("block/multiblock/multiblock_workable"))
            .register();

    public static final MultiblockMachineDefinition SEPTIC_TANK = GTSteamModern.REGISTRATE
            .multiblock("septic_tank", SepticTankMachine::new)
            .rotationState(RotationState.ALL)
            .appearanceBlock(() -> Blocks.BRICKS)
            .recipeType(GTRecipeTypes.FERMENTING_RECIPES)
            .recipeModifier(SepticTankMachine::noEnergyModifier, true)
            .pattern(SepticTankMachine::pattern)
            .workableCasingModel(ResourceLocation.fromNamespaceAndPath("minecraft", "block/bricks"),
                    GTCEu.id("block/multiblock/multiblock_workable"))
            .register();

    private RubberMultiblocks() {}
}
