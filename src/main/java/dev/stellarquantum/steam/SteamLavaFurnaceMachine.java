package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.common.data.GTBlocks;

import javax.annotation.ParametersAreNonnullByDefault;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

/**
 * GTSteam 1.9 steam lava furnace, the necessary steam donor that was never ported.
 *
 * <p>The 3x3x3 geometry is the source one, rows bottom-to-top and back-to-front:</p>
 * <pre>
 * aisle 1: XXX / CCC / CCC
 * aisle 2: XCX / C#C / CCC
 * aisle 3: XXX / CSC / CCC
 * </pre>
 * <p>{@code X} is the bronze firebox and accepts the single steam hatch, {@code C} is the bronze
 * plated brick casing, {@code S} is the controller in the middle of the front wall and {@code #}
 * is any block. The casing accepts one to two steam item inputs, one to two steam item outputs
 * (the source layout kept both) and, as the necessary adapter, one to two fluid output hatches:
 * the 1.9 declarative structure omitted the fluid output even though every lava recipe produces
 * 1000 mB lava. No item output or fluid input recipe exists.</p>
 *
 * <p>The machine runs the separate electrical {@link EvaporationLavaRecipes#STEAM_LAVA_RECIPES}
 * map with the shared {@link SteamProcessing#recipeModifier(int)} policy and a real parallel limit
 * of one. In 1.9 the steam controller never set a parallel limit, so it inherited the
 * {@code AbstractRecipeLogic} default of one. The source recipes carried a forced 1 EU/t and were
 * 1000/1200 ticks; the shared modifier turns them into 2 EU/t and 1500/1800 ticks, i.e. 4 mB
 * steam per tick. No HU content and no temperature condition is ever written to these recipes.</p>
 *
 * <p>The shipped {@code structures/steam_lava_furnace.nbt} is this rows-exact north-facing
 * structure: controller {@code (1,1,0)}, steam hatch {@code (0,0,0)}, steel item input
 * {@code (0,1,0)} and item output {@code (2,1,0)} and the fluid output hatch {@code (2,1,2)}
 * facing south.</p>
 */
@ParametersAreNonnullByDefault
public final class SteamLavaFurnaceMachine extends SteamBatchMultiblockMachine {

    /** 1.9 steam controller inherited AbstractRecipeLogic's default parallel count of one. */
    public static final int PARALLEL_LIMIT = 1;

    public SteamLavaFurnaceMachine(IMachineBlockEntity holder) {
        super(holder, PARALLEL_LIMIT);
    }

    static BlockPattern pattern(MultiblockMachineDefinition definition) {
        // Source rows verbatim: the first string of each aisle is the bottom row and the first
        // aisle is the back slice, exactly as in MetaTileEntitySteamLavaFurnace.
        return FactoryBlockPattern.start()
                .aisle("XXX", "CCC", "CCC")
                .aisle("XCX", "C#C", "CCC")
                .aisle("XXX", "CSC", "CCC")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('C', blocks(GTBlocks.CASING_BRONZE_BRICKS.get())
                        // Steam and general ULV/LV input buses share this predicate's quota.
                        .or(abilities(PartAbility.STEAM_IMPORT_ITEMS, PartAbility.IMPORT_ITEMS)
                                .setMinGlobalLimited(1).setMaxGlobalLimited(2, 1))
                        .or(abilities(PartAbility.STEAM_EXPORT_ITEMS, PartAbility.EXPORT_ITEMS)
                                .setMinGlobalLimited(1).setMaxGlobalLimited(2, 1))
                        // Necessary adapter for the source omission: every recipe produces lava.
                        .or(abilities(PartAbility.EXPORT_FLUIDS).setMinGlobalLimited(1)
                                .setMaxGlobalLimited(2, 1)))
                .where('X', blocks(GTBlocks.FIREBOX_BRONZE.get())
                        .or(abilities(PartAbility.STEAM).setExactLimit(1)))
                .where('#', Predicates.any())
                .build();
    }

    /**
     * Refuses output voiding for every capability: a full or missing fluid output hatch must hold
     * the batch instead of discarding the produced lava.
     */
    @Override
    public boolean canVoidRecipeOutputs(RecipeCapability<?> capability) {
        return false;
    }
}
