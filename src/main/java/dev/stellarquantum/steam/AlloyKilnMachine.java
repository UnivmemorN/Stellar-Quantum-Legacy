package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;

final class AlloyKilnMachine extends PorcelainKilnMachine {
    AlloyKilnMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    protected RecipeLogic createRecipeLogic(Object... args) {
        return new RecipeLogic(this) {
            private ResourceLocation sourceId;
            private Recipe<?> source;

            @Override
            public void setupRecipe(GTRecipe recipe) {
                sourceId = KilnRecipes.sourceId(recipe);
                source = getRecipeManager().byKey(sourceId).orElse(null);
                super.setupRecipe(recipe);
            }

            @Override
            public void findAndHandleRecipe() {
                invalidateAfterReload();
                super.findAndHandleRecipe();
            }

            @Override
            public void onRecipeFinish() {
                invalidateAfterReload();
                super.onRecipeFinish();
            }

            private void invalidateAfterReload() {
                // An in-flight batch owns its inputs. Only the next batch must resolve the reloaded source.
                if (lastRecipe != null && (source == null || source != getRecipeManager().byKey(sourceId).orElse(null))) {
                    markLastRecipeDirty();
                }
            }
        };
    }
}
