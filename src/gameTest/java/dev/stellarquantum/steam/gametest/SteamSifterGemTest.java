package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.chance.logic.ChanceLogic;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import com.gregtechceu.gtceu.config.ConfigHolder;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamSifterGemTest {
    private static final String TEMPLATE = "steam_sifter";
    private static final ResourceLocation RUBY_GEMS = ResourceLocation.fromNamespaceAndPath("gtceu",
            "sifter/sift_ruby_purified_ore_to_gems");
    // GameTest positions are the shipped blueprint shifted one block up from the structure block.
    private static final BlockPos CONTROLLER = new BlockPos(2, 2, 0);
    private static final BlockPos STEAM = new BlockPos(2, 1, 0);
    private static final BlockPos INPUT = new BlockPos(1, 1, 0);
    private static final BlockPos OUTPUT = new BlockPos(3, 1, 0);
    private static final BlockPos SECOND_OUTPUT = new BlockPos(4, 1, 0);
    private static final int STEAM_FIXTURE = 16000;

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void keepsNativeChancedGemOutputs(GameTestHelper helper) {
        ItemStack ruby = ChemicalHelper.get(TagPrefix.crushedPurified, GTMaterials.Ruby);
        helper.assertFalse(ruby.isEmpty(), "GTM must provide purified ruby ore");
        var recipe = helper.getLevel().getRecipeManager().byKey(RUBY_GEMS).orElse(null);
        helper.assertTrue(recipe instanceof GTRecipe nativeRecipe && nativeRecipe.getType() == GTRecipeTypes.SIFTER_RECIPES,
                "GTM must load " + RUBY_GEMS + " as a sifter recipe, found " + recipe);
        GTRecipe nativeRecipe = (GTRecipe) recipe;
        List<Content> nativeInputs = nativeRecipe.getInputContents(ItemRecipeCapability.CAP);
        helper.assertTrue(nativeInputs.size() == 1 && ItemStack.matches(stackOf(nativeInputs.get(0)), ruby),
                "The native recipe must take one purified ruby, found " + nativeInputs);
        helper.assertTrue(nativeRecipe.getChanceLogicForCapability(ItemRecipeCapability.CAP, IO.OUT, false) ==
                ChanceLogic.OR, "The native gem outputs must use independent OR rolls");
        List<Content> nativeOutputs = nativeRecipe.getOutputContents(ItemRecipeCapability.CAP);
        // GTM 7.5.3 adds flawed and chipped ruby rolls only when generateLowQualityGems registers those items.
        int kinds = ConfigHolder.INSTANCE.recipes.generateLowQualityGems ? 6 : 4;
        helper.assertTrue(nativeOutputs.size() == kinds, "GTM must yield " + kinds + " distinct ruby rolls" +
                (kinds == 6 ? " with generateLowQualityGems on" : " with generateLowQualityGems off") +
                ", found " + nativeOutputs.size());
        for (Content output : nativeOutputs) {
            helper.assertTrue(output.isChanced() && output.tierChanceBoost == 0,
                    "Every native ruby output must be a plain chance roll, found " + stackOf(output) + " at " +
                            output.chance + "/" + output.maxChance);
        }

        SteamParallelMultiblockMachine controller = (SteamParallelMultiblockMachine) machine(helper, CONTROLLER);
        NotifiableFluidTank steam = ((FluidHatchPartMachine) machine(helper, STEAM)).tank;
        IItemHandler input = ((ItemBusPartMachine) machine(helper, INPUT)).getInventory();
        IItemHandler[] outputs = {
                ((ItemBusPartMachine) machine(helper, OUTPUT)).getInventory(),
                ((ItemBusPartMachine) machine(helper, SECOND_OUTPUT)).getInventory() };
        int slots = 0;
        for (IItemHandler bus : outputs) {
            helper.assertTrue(bus.getSlots() == 4, "Each blueprint output bus must have four slots");
            for (int slot = 0; slot < bus.getSlots(); slot++) {
                helper.assertTrue(bus.getStackInSlot(slot).isEmpty(), "The blueprint output buses must start empty");
            }
            slots += bus.getSlots();
        }
        helper.assertTrue(slots >= kinds, "The output buses must reserve " + kinds + " slots for the native rolls");
        GTRecipe[] batch = new GTRecipe[1];

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(controller.isFormed(), "Waiting for the steam sifter to form"))
                .thenExecute(() -> {
                    helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(STEAM_FIXTURE), FluidAction.EXECUTE) ==
                            STEAM_FIXTURE, "The steam hatch must accept " + STEAM_FIXTURE + " mB");
                    helper.assertTrue(input.insertItem(0, ruby.copy(), false).isEmpty(),
                            "The steam input bus must accept one purified ruby");
                })
                .thenWaitUntil(() -> helper.assertTrue(controller.getRecipeLogic().isWorking(),
                        "Waiting for the native ruby sifting recipe to start"))
                .thenExecute(() -> {
                    batch[0] = controller.getRecipeLogic().getLastRecipe();
                    helper.assertTrue(batch[0] != null && batch[0].id.equals(nativeRecipe.id),
                            "The sifter must select GTM's native " + nativeRecipe.id + ", observed " +
                                    (batch[0] == null ? "no recipe" : batch[0].id));
                    helper.assertTrue(batch[0].parallels == 1, "One purified ruby must run exactly one parallel");
                    helper.assertTrue(input.getStackInSlot(0).isEmpty(), "The started batch must consume its ruby input");
                    List<Content> working = batch[0].getOutputContents(ItemRecipeCapability.CAP);
                    helper.assertTrue(working.size() == nativeOutputs.size() &&
                                    batch[0].getChanceLogicForCapability(ItemRecipeCapability.CAP, IO.OUT, false) ==
                                            ChanceLogic.OR,
                            "The working batch must keep all " + nativeOutputs.size() + " native OR rolls, found " +
                                    working.size());
                    for (int index = 0; index < nativeOutputs.size(); index++) {
                        Content want = nativeOutputs.get(index);
                        Content got = working.get(index);
                        helper.assertTrue(ItemStack.matches(stackOf(want), stackOf(got)) && want.chance == got.chance &&
                                        want.maxChance == got.maxChance && want.tierChanceBoost == got.tierChanceBoost,
                                "Working ruby roll #" + index + " changed: native " + stackOf(want) + " at " +
                                        want.chance + "/" + want.maxChance + ", working " + stackOf(got) + " at " +
                                        got.chance + "/" + got.maxChance);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(!controller.getRecipeLogic().isWorking(),
                        "Waiting for the ruby sifting batch to finish"))
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(controller.getRecipeLogic().getProgress() == 0,
                            "The native batch must finish without stalling");
                    helper.assertTrue(input.getStackInSlot(0).isEmpty(), "The batch must leave no purified ruby");
                    long expectedSteam = batch[0].getInputEUt().getTotalEU() * 2L * batch[0].duration;
                    long usedSteam = STEAM_FIXTURE - steam.getFluidInTank(0).getAmount();
                    helper.assertTrue(usedSteam == expectedSteam,
                            "Expected " + expectedSteam + " mB of steam for " + batch[0].duration + " ticks at " +
                                    batch[0].getInputEUt().getTotalEU() + " EU/t, used " + usedSteam);
                    Map<Item, Integer> allowed = new HashMap<>();
                    for (Content content : nativeOutputs) {
                        allowed.merge(stackOf(content).getItem(), stackOf(content).getCount(), Integer::sum);
                    }
                    Map<Item, Integer> landed = new HashMap<>();
                    for (IItemHandler bus : outputs) {
                        for (int slot = 0; slot < bus.getSlots(); slot++) {
                            ItemStack stack = bus.getStackInSlot(slot);
                            helper.assertTrue(stack.isEmpty() || allowed.containsKey(stack.getItem()),
                                    "The native ruby recipe cannot roll " + stack);
                            if (!stack.isEmpty()) landed.merge(stack.getItem(), stack.getCount(), Integer::sum);
                        }
                    }
                    for (var entry : allowed.entrySet()) {
                        int count = landed.getOrDefault(entry.getKey(), 0);
                        helper.assertTrue(count == 0 || count == entry.getValue(),
                                "One parallel may roll 0 or " + entry.getValue() + " of " + entry.getKey() +
                                        ", found " + count);
                    }
                })
                .thenSucceed();
    }

    private static MetaMachine machine(GameTestHelper helper, BlockPos pos) {
        return MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
    }

    private static ItemStack stackOf(Content content) {
        ItemStack[] items = ItemRecipeCapability.CAP.of(content.content).getItems();
        return items.length == 0 ? ItemStack.EMPTY : items[0];
    }
}
