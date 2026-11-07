package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.event.MaterialEvent;
import com.gregtechceu.gtceu.api.data.chemical.material.event.MaterialRegistryEvent;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.tterrag.registrate.util.entry.BlockEntry;
import com.tterrag.registrate.util.entry.ItemEntry;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.function.Consumer;

@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SteamCeramics {
    public static Material BONE_CERAMIC_CLAY;

    public static final ItemEntry<Item> UNBURNED_CERAMIC_TILES = GTSteamModern.REGISTRATE
            .item("unburned_ceramic_tiles", Item::new).register();
    public static final ItemEntry<Item> BURNED_CERAMIC_TILES = GTSteamModern.REGISTRATE
            .item("burned_ceramic_tiles", Item::new).register();
    public static final ItemEntry<Item> GALVANIZED_CERAMIC_TILE = GTSteamModern.REGISTRATE
            .item("galvanized_ceramic_tile", Item::new).register();
    public static final BlockEntry<Block> GALVANIZED_PORCELAIN_TILES = GTSteamModern.REGISTRATE
            .block("galvanized_porcelain_tiles", Block::new)
            .initialProperties(() -> Blocks.IRON_BLOCK)
            .properties(properties -> properties.strength(5.0F, 10.0F)
                    .isValidSpawn((state, level, pos, entityType) -> false))
            .item(BlockItem::new).build()
            .register();

    private SteamCeramics() {}

    public static void init() {
        // Load the item and block definitions before Forge fires their registry events.
    }

    @SubscribeEvent
    public static void createMaterialRegistry(MaterialRegistryEvent event) {
        GTCEuAPI.materialManager.createRegistry(GTSteamModern.MOD_ID);
    }

    @SubscribeEvent
    public static void registerMaterials(MaterialEvent event) {
        BONE_CERAMIC_CLAY = new Material.Builder(id("bone_ceramic_clay"))
                .dust().color(0xC4C4C4).flags(MaterialFlags.DISABLE_DECOMPOSITION)
                .buildAndRegister();
    }

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        GTRecipeTypes.MIXER_RECIPES.recipeBuilder(id("bone_ceramic_clay"))
                .inputItems(TagPrefix.dust, GTMaterials.Stone, 2)
                .inputItems(TagPrefix.dust, GTMaterials.Clay, 2)
                .inputItems(TagPrefix.dust, GTMaterials.Bone)
                .outputItems(TagPrefix.dust, BONE_CERAMIC_CLAY, 5)
                .duration(100).EUt(8).save(provider);
        GTRecipeTypes.ALLOY_SMELTER_RECIPES.recipeBuilder(id("burned_ceramic_tiles"))
                .inputItems(UNBURNED_CERAMIC_TILES.get())
                .inputItems(TagPrefix.dustTiny, GTMaterials.QuartzSand)
                .outputItems(BURNED_CERAMIC_TILES.get())
                .duration(100).EUt(8).save(provider);
        GTRecipeTypes.ALLOY_SMELTER_RECIPES.recipeBuilder(id("galvanized_ceramic_tile"))
                .inputItems(BURNED_CERAMIC_TILES.get())
                .inputItems(TagPrefix.dustTiny, GTMaterials.Zinc)
                .outputItems(GALVANIZED_CERAMIC_TILE.get())
                .duration(100).EUt(8).save(provider);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
