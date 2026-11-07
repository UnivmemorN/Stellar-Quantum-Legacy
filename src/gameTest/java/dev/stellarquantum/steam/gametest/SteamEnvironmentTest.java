package dev.stellarquantum.steam.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class SteamEnvironmentTest {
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
