package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.item.tool.GTToolType;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.steam.SimpleSteamMachine;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterialItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.mojang.authlib.GameProfile;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.PrimitiveLignite;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.BulkSectionAccess;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Set;
import java.util.UUID;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class LigniteVeinTest {
    @GameTest(template = "lignite_stone_sample", timeoutTicks = 250)
    public static void minesWorldgenLigniteAndHammersItIntoFuel(GameTestHelper helper) {
        var level = helper.getLevel();
        var vein = GTRegistries.ORE_VEINS.get(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "lignite_vein"));
        helper.assertTrue(vein != null && vein.dimensionFilter().equals(Set.of(Level.OVERWORLD)) &&
                        vein.weight() == 80 && vein.density() == 0.5f, "Missing GTSteam overworld lignite vein");
        helper.assertTrue(vein.veinGenerator().getAllMaterials().contains(GTMaterials.Coal),
                "The lignite seam should include sporadic coal");
        var ore = ChemicalHelper.getBlock(TagPrefix.ore, PrimitiveLignite.LIGNITE);
        var placements = vein.veinGenerator().generate(level, RandomSource.create(187), vein,
                helper.absolutePos(new BlockPos(4, 1, 4)));
        // Exercise the real vein placement callbacks only inside this test's 8 × 8 stone bed.
        BlockPos sample = null;
        try (var access = new BulkSectionAccess(level)) {
            for (int x = 0; x < 8; x++) {
                for (int z = 0; z < 8; z++) {
                    var pos = helper.absolutePos(new BlockPos(x, 1, z));
                    placements.get(pos).placeBlock(access, access.getSection(pos));
                    if (level.getBlockState(pos).is(ore)) sample = pos;
                }
            }
        }
        helper.assertTrue(sample != null, "Vein failed to place lignite ore in stone");
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "LigniteMiner"));
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.setPos(sample.getCenter().add(0, 1, 0));
        player.setItemInHand(InteractionHand.MAIN_HAND,
                GTMaterialItems.TOOL_ITEMS.get(GTMaterials.Iron, GTToolType.PICKAXE).asStack());
        helper.assertTrue(player.gameMode.destroyBlock(sample), "Failed to mine generated ore in survival");
        var raw = ChemicalHelper.get(TagPrefix.rawOre, PrimitiveLignite.LIGNITE);
        var drop = level.getEntitiesOfClass(ItemEntity.class, new AABB(sample).inflate(0.5)).stream()
                .filter(entity -> entity.getItem().is(raw.getItem())).findFirst();
        helper.assertTrue(drop.isPresent(), "Harvest must yield raw lignite");

        var hammerPos = new BlockPos(4, 2, 4);
        helper.setBlock(hammerPos, GTMachines.STEAM_HAMMER.left().getBlock());
        var hammer = (SimpleSteamMachine) MetaMachine.getMachine(level, helper.absolutePos(hammerPos));
        var input = drop.orElseThrow().getItem().split(1);
        helper.assertTrue(hammer.importItems.insertItem(0, input, false).isEmpty(), "Hammer must accept the mined ore");
        helper.assertTrue(hammer.steamTank.fill(GTMaterials.Steam.getFluid(2000), FluidAction.EXECUTE) == 2000,
                "Steam hammer must accept its working steam");
        helper.succeedWhen(() -> {
            ItemStack result = hammer.exportItems.getStackInSlot(0);
            helper.assertTrue(result.is(ChemicalHelper.get(TagPrefix.gem, PrimitiveLignite.LIGNITE).getItem()) &&
                            result.getCount() == 2 && hammer.importItems.getStackInSlot(0).isEmpty(),
                    "One raw lignite must hammer into two fuel gems");
            helper.assertTrue(ForgeHooks.getBurnTime(result, RecipeType.SMELTING) == 1200,
                    "Lignite must have its GTSteam 1.9 fuel value of 1200 ticks");
        });
    }
}
