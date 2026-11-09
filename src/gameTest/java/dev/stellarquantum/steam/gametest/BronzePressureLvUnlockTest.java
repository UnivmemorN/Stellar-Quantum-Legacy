package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;

/** Proves every live workbench recipe for the actual LV assembler needs two LV circuit slots, so
 * the batch fixture can supply that previously unlocked machine without bypassing the gate. */
@GameTestHolder("stellar_quantum_pressure_lab")
@PrefixGameTestTemplate(false)
public final class BronzePressureLvUnlockTest {
    private BronzePressureLvUnlockTest() {}
    @GameTest(template = "pressure_workshop")
    public static void lvAssemblerRequiresTwoLvCircuits(GameTestHelper h) {
        var target = GTMachines.ASSEMBLER[GTValues.LV].asStack().getItem();
        boolean found = false;
        for (var recipe : h.getLevel().getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            if (recipe.getResultItem(h.getLevel().registryAccess()).getItem() != target) continue;
            found = true; int circuits = 0;
            for (var slot : recipe.getIngredients()) {
                var items = slot.getItems();
                if (items.length > 0 && Arrays.stream(items).allMatch(item -> item.is(CustomTags.LV_CIRCUITS))) {
                    circuits++;
                    h.assertFalse(slot.test(GTItems.VACUUM_TUBE.asStack()),
                            "LV circuit slot must reject a bare vacuum tube");
                }
            }
            h.assertTrue(circuits >= 2, "LV assembler recipe " + recipe.getId()
                    + " must require at least two LV circuit slots, found " + circuits);
        }
        h.assertTrue(found, "No workbench recipe produces the actual LV assembler");
        h.succeed();
    }
}
