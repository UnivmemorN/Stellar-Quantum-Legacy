package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.ActionResult;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;

/**
 * A tiered latex collector. The original machine used a pseudo-multiblock recipe map whose block
 * constraint was checked against the block behind its front face. GTM 7.5.3 exposes adjacent-block
 * conditions for display, while this logic keeps the original front-opposite position strict.
 */
public final class LatexCollectorMachine extends SimpleTieredMachine {
    public static final int TANK_CAPACITY = 16_000;
    public static final String TARGET_BLOCKS = "target_blocks";

    public LatexCollectorMachine(IMachineBlockEntity holder, int tier) {
        super(holder, tier, ignored -> TANK_CAPACITY);
    }

    @Override
    protected NotifiableFluidTank createExportFluidHandler(Object... args) {
        return new NotifiableFluidTank(this, 1, TANK_CAPACITY, IO.OUT);
    }

    @Override
    protected RecipeLogic createRecipeLogic(Object... args) {
        return new LatexCollectorRecipeLogic(this);
    }

    public static final class LatexCollectorRecipeLogic extends RecipeLogic {
        public static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(
                LatexCollectorRecipeLogic.class, RecipeLogic.MANAGED_FIELD_HOLDER);

        public LatexCollectorRecipeLogic(IRecipeLogicMachine machine) {
            super(machine);
        }

        @Override
        public ManagedFieldHolder getFieldHolder() {
            return FIELDS;
        }

        @Override
        protected ActionResult checkRecipe(GTRecipe recipe) {
            if (!targetMatches(recipe)) {
                return ActionResult.fail(Component.translatable(
                        "stellar_quantum_steam.machine.latex_collector.invalid_block"), null, null);
            }
            return super.checkRecipe(recipe);
        }

        @Override
        public void handleRecipeWorking() {
            if (lastRecipe != null && !targetMatches(lastRecipe)) {
                setWaiting(Component.translatable(
                        "stellar_quantum_steam.machine.latex_collector.invalid_block"));
                return;
            }
            super.handleRecipeWorking();
        }

        private boolean targetMatches(GTRecipe recipe) {
            if (!recipe.data.contains(TARGET_BLOCKS)) return true;
            var machine = getMachine();
            if (machine.getLevel() == null) return false;
            BlockPos target = machine.getPos().relative(machine.getFrontFacing().getOpposite());
            String actual = BuiltInRegistries.BLOCK.getKey(machine.getLevel().getBlockState(target).getBlock())
                    .toString();
            for (String expected : recipe.data.getString(TARGET_BLOCKS).split(",")) {
                if (actual.equals(expected)) return true;
            }
            return false;
        }
    }
}
