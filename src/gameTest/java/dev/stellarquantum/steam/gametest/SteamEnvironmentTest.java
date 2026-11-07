package dev.stellarquantum.steam.gametest;

import dev.stellarquantum.steam.SteamMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class SteamEnvironmentTest {
    @GameTest(template = "empty")
    public static void showsEachControllerDescriptionOnce(GameTestHelper helper) {
        for (var machine : List.of(SteamMachines.STEAM_CENTRIFUGE, SteamMachines.STEAM_WIRE_MILL,
                SteamMachines.STEAM_COMPRESSOR, SteamMachines.STEAM_ORE_WASHER)) {
            String key = "stellar_quantum_steam.machine." + machine.getId().getPath() + ".tooltip";
            String description = Component.translatable(key).getString();
            helper.assertFalse(description.equals(key), "Missing translation " + key);
            for (var flag : new TooltipFlag[]{TooltipFlag.NORMAL, TooltipFlag.ADVANCED}) {
                long count = machine.asStack().getTooltipLines(null, flag).stream()
                        .map(Component::getString)
                        .filter(description::equals)
                        .count();
                helper.assertTrue(count == 1, "Expected one " + machine.getId() + " description with " + flag + ", found " + count);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void dropsEachControllerOnce(GameTestHelper helper) {
        var position = new BlockPos(0, 1, 0);
        var level = helper.getLevel();
        var tool = new ItemStack(Items.IRON_PICKAXE);
        for (var controller : List.of(SteamMachines.STEAM_CENTRIFUGE, SteamMachines.STEAM_WIRE_MILL,
                SteamMachines.STEAM_COMPRESSOR, SteamMachines.STEAM_ORE_WASHER)) {
            helper.setBlock(position, controller.getBlock());
            var absolute = helper.absolutePos(position);
            var drops = Block.getDrops(level.getBlockState(absolute), level, absolute,
                    level.getBlockEntity(absolute), null, tool);
            helper.assertTrue(drops.size() == 1 && drops.get(0).is(controller.asStack().getItem())
                    && drops.get(0).getCount() == 1, controller.getId() + " must drop one controller");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void loadsGregTech(GameTestHelper helper) {
        ModList mods = ModList.get();
        helper.assertTrue(mods.isLoaded("stellar_quantum_steam"), "GTSteam Modern is missing");
        String version = mods.getModContainerById("gtceu").orElseThrow()
                .getModInfo().getVersion().toString();
        helper.assertTrue("7.5.3".equals(version), "Expected GTM 7.5.3, found " + version);

        ResourceLocation casingId = ResourceLocation.fromNamespaceAndPath("gtceu", "bronze_pipe_casing");
        helper.assertTrue(ForgeRegistries.BLOCKS.containsKey(casingId), "Missing " + casingId);
        Block casing = ForgeRegistries.BLOCKS.getValue(casingId);
        BlockPos position = new BlockPos(0, 1, 0);
        helper.setBlock(position, casing);
        helper.assertBlockPresent(casing, position);
        helper.succeed();
    }
}
