package dev.stellarquantum.steam.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class GameTestWorldTest {
    @GameTest(template = "empty")
    public static void usesTheFixedFlatTestWorld(GameTestHelper helper) {
        var level = helper.getLevel();
        var generator = level.getChunkSource().getGenerator();
        helper.assertTrue(generator instanceof FlatLevelSource,
                "GameTest world must use FlatLevelSource, found " + generator.getClass().getName());
        helper.assertTrue(level.getSeed() == 187L, "GameTest world seed must be 187, found " + level.getSeed());
        helper.assertTrue(!level.getServer().getWorldData().worldGenOptions().generateStructures(),
                "GameTest world must have structure generation disabled");
        helper.succeed();
    }
}
