// MIT License
// Author iristhepianist
// https://github.com/iristhepianist/ScalableStorageCEu/
package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.tterrag.registrate.util.entry.ItemEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * The three portable storage tiers and the voiding upgrade from GTSteam 1.9.
 *
 * <p>Tier one lasts 10000 damage points and tier two 100000; both lose one point every 200 ticks
 * while installed. Tier three is unbreakable. The item identities, not NBT, are the upgrade
 * types, so a depleted tier keeps its identity but can no longer power the storage.</p>
 */
public final class StorageUpgrades {
    public static final int DAMAGE_INTERVAL = 200;
    public static final int TIER_1_MAX_DAMAGE = 10_000;
    public static final int TIER_2_MAX_DAMAGE = 100_000;

    public static final ItemEntry<StorageUpgradeItem> STORAGE_UPGRADE_TIER_1 = GTSteamModern.REGISTRATE
            .item("storage_upgrade_tier_1", properties -> new StorageUpgradeItem(properties, 1))
            .properties(properties -> properties.stacksTo(1).durability(TIER_1_MAX_DAMAGE))
            .lang("Basic Storage Upgrade")
            .register();
    public static final ItemEntry<StorageUpgradeItem> STORAGE_UPGRADE_TIER_2 = GTSteamModern.REGISTRATE
            .item("storage_upgrade_tier_2", properties -> new StorageUpgradeItem(properties, 2))
            .properties(properties -> properties.stacksTo(1).durability(TIER_2_MAX_DAMAGE))
            .lang("Advanced Storage Upgrade")
            .register();
    public static final ItemEntry<StorageUpgradeItem> STORAGE_UPGRADE_TIER_3 = GTSteamModern.REGISTRATE
            .item("storage_upgrade_tier_3", properties -> new StorageUpgradeItem(properties, 3))
            .properties(properties -> properties.stacksTo(1))
            .lang("Elite Storage Upgrade")
            .register();
    public static final ItemEntry<VoidUpgradeItem> VOID_UPGRADE = GTSteamModern.REGISTRATE
            .item("void_upgrade", VoidUpgradeItem::new)
            .properties(properties -> properties.stacksTo(1))
            .lang("Void Upgrade")
            .register();

    private StorageUpgrades() {}

    public static void init() {
        // Load the item definitions before Forge fires the item registry event.
    }

    /**
     * The 1.9 assembler recipes for the four upgrades, with the source item counts, soldering
     * alloy amounts, durations and EU/t ratings.
     */
    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("storage_upgrade_tier_1"))
                .inputItems(TagPrefix.plate, GTMaterials.Steel, 4)
                .inputItems(TagPrefix.wireFine, GTMaterials.RedAlloy, 16)
                .inputItems(TagPrefix.gear, GTMaterials.WroughtIron, 2)
                .inputFluids(GTMaterials.SolderingAlloy, 144)
                .outputItems(STORAGE_UPGRADE_TIER_1)
                .duration(200).EUt(30)
                .save(provider);
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("storage_upgrade_tier_2"))
                .inputItems(TagPrefix.plate, GTMaterials.Aluminium, 4)
                .inputItems(TagPrefix.wireFine, GTMaterials.Aluminium, 16)
                .inputItems(TagPrefix.plate, GTMaterials.RoseGold, 4)
                .inputItems(TagPrefix.gear, GTMaterials.Steel, 2)
                .inputFluids(GTMaterials.SolderingAlloy, 288)
                .outputItems(STORAGE_UPGRADE_TIER_2)
                .duration(400).EUt(120)
                .save(provider);
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("storage_upgrade_tier_3"))
                .inputItems(TagPrefix.plate, GTMaterials.StainlessSteel, 4)
                .inputItems(TagPrefix.wireFine, GTMaterials.Electrum, 8)
                .inputItems(TagPrefix.gear, GTMaterials.StainlessSteel, 2)
                .inputFluids(GTMaterials.SolderingAlloy, 576)
                .outputItems(STORAGE_UPGRADE_TIER_3)
                .duration(600).EUt(480)
                .save(provider);
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("void_upgrade"))
                .inputItems(TagPrefix.plate, GTMaterials.Iron, 4)
                .inputItems(TagPrefix.wireFine, GTMaterials.Copper, 8)
                .inputItems(Items.GLASS_BOTTLE)
                .inputItems(TagPrefix.gear, GTMaterials.Bronze)
                .inputFluids(GTMaterials.SolderingAlloy, 144)
                .outputItems(VOID_UPGRADE)
                .duration(300).EUt(120)
                .save(provider);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }

    public static boolean isUpgrade(ItemStack stack) {
        return stack.is(STORAGE_UPGRADE_TIER_1.get()) || stack.is(STORAGE_UPGRADE_TIER_2.get()) ||
                stack.is(STORAGE_UPGRADE_TIER_3.get()) || stack.is(VOID_UPGRADE.get());
    }

    public static boolean isVoid(ItemStack stack) {
        return stack.is(VOID_UPGRADE.get());
    }

    /**
     * @return the storage tier carried by the stack, or zero when it is not a storage upgrade.
     */
    public static int tier(ItemStack stack) {
        if (stack.is(STORAGE_UPGRADE_TIER_3.get())) return 3;
        if (stack.is(STORAGE_UPGRADE_TIER_2.get())) return 2;
        if (stack.is(STORAGE_UPGRADE_TIER_1.get())) return 1;
        return 0;
    }

    public static boolean isDepleted(ItemStack stack) {
        int tier = tier(stack);
        if (tier == 0 || tier == 3) return false;
        return stack.getDamageValue() >= stack.getMaxDamage();
    }

    public static boolean isUsable(ItemStack stack) {
        int tier = tier(stack);
        if (tier == 0) return false;
        return tier == 3 || stack.getDamageValue() < stack.getMaxDamage();
    }

    public static final class StorageUpgradeItem extends Item {
        private final int tier;

        StorageUpgradeItem(Item.Properties properties, int tier) {
            super(properties);
            this.tier = tier;
        }

        public int tier() {
            return tier;
        }

        @Override
        public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                    TooltipFlag flag) {
            tooltip.add(Component.translatable("stellar_quantum_steam.storage_upgrade.tooltip." + tier)
                    .withStyle(ChatFormatting.GRAY));
            if (tier != 3 && stack.getMaxDamage() > 0) {
                int remaining = stack.getMaxDamage() - stack.getDamageValue();
                tooltip.add(Component.translatable("stellar_quantum_steam.storage_upgrade.durability",
                        String.format("%.1f", remaining * 100.0F / stack.getMaxDamage()))
                        .withStyle(ChatFormatting.GREEN));
            } else {
                tooltip.add(Component.translatable("stellar_quantum_steam.storage_upgrade.permanent")
                        .withStyle(ChatFormatting.AQUA));
            }
        }
    }

    public static final class VoidUpgradeItem extends Item {
        VoidUpgradeItem(Item.Properties properties) {
            super(properties);
        }

        @Override
        public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                    TooltipFlag flag) {
            tooltip.add(Component.translatable("stellar_quantum_steam.void_upgrade.tooltip")
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}
