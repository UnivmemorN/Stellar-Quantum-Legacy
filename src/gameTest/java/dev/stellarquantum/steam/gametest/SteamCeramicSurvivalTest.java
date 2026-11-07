package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.item.tool.GTToolType;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.steam.SimpleSteamMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterialItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.mojang.authlib.GameProfile;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamCeramics;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.SteamMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamCeramicSurvivalTest {
    @GameTest(template = "steam_mixer", timeoutTicks = 1000)
    public static void craftsPlacesAndRecoversGalvanizedPorcelainFromMixerOutput(GameTestHelper helper) {
        for (var path : List.of("mixer/bone_ceramic_clay", "alloy_smelter/burned_ceramic_tiles",
                "alloy_smelter/galvanized_ceramic_tile")) {
            var id = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
            var recipe = helper.getLevel().getRecipeManager().byKey(id).orElse(null);
            helper.assertTrue(recipe instanceof GTRecipe gt && gt.duration == 100 && gt.getInputEUt().getTotalEU() == 8,
                    id + " must have a base duration of 100 ticks at 8 EU/t");
        }
        var line = new CeramicLine(helper);
        var mixer = line.craftAndPlaceController();
        helper.startSequence()
                .thenWaitUntil(mixer::awaitFormation)
                .thenExecute(() -> {
                    mixer.fillSteam();
                    mixer.load(10, 10, 5);
                })
                .thenWaitUntil(() -> helper.assertTrue(mixer.productCount() == 25, "Waiting for 25 mixed dust"))
                .thenExecute(() -> {
                    var powder = mixer.output.extractItem(0, 25, false);
                    helper.assertTrue(powder.getCount() == 25 && mixer.productCount() == 0, "Must take actual mixer output");
                    line.startFiring(line.moldTiles(powder));
                })
                .thenWaitUntil(() -> line.awaitOutputs(SteamCeramics.BURNED_CERAMIC_TILES.get()))
                .thenExecute(line::startGalvanizing)
                .thenWaitUntil(() -> line.awaitOutputs(SteamCeramics.GALVANIZED_CERAMIC_TILE.get()))
                .thenExecute(line::craftPlaceAndMine)
                .thenSucceed();
    }

    private static final class CeramicLine {
        private final GameTestHelper helper;
        private final FakePlayer player;
        private final CraftingMenu table;
        private final List<SimpleSteamMachine> smelters = new ArrayList<>();

        CeramicLine(GameTestHelper helper) {
            this.helper = helper;
            player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "CeramicTester"));
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            var workbench = new BlockPos(2, 4, 2);
            helper.setBlock(workbench, Blocks.CRAFTING_TABLE);
            var absolute = helper.absolutePos(workbench);
            player.setPos(absolute.getX() + 1.5, absolute.getY(), absolute.getZ() + 0.5);
            table = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), absolute));
        }

        private SteamMixerTest.Mixer craftAndPlaceController() {
            var pipe = ChemicalHelper.get(TagPrefix.pipeTinyFluid, GTMaterials.Bronze);
            var wool = new ItemStack(Items.WHITE_WOOL);
            var motors = SteamItems.ULV_ELECTRIC_MOTOR.asStack(2);
            fillGrid(wool.copy(), wool.copy(), wool.copy(), motors.split(1), pipe, motors.split(1), wool.copy(), wool.copy(), wool);
            var conveyor = takeResult(SteamItems.ULV_CONVEYOR_MODULE.get(), 1);
            var casing = GTBlocks.CASING_BRONZE_BRICKS.asStack();
            var frame = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Bronze);
            var circuit = GTItems.VACUUM_TUBE.asStack();
            fillGrid(casing.copy(), circuit.copy(), casing.copy(), frame.copy(), conveyor, frame, casing.copy(), circuit, casing);
            var controller = takeResult(SteamMachines.STEAM_MIXER.asStack().getItem(), 1);

            // Keep the structure blocks, replace the blueprint controller with the crafted one by hand.
            var relative = new BlockPos(2, 2, 0);
            var target = helper.absolutePos(relative);
            var front = MetaMachine.getMachine(helper.getLevel(), target).getFrontFacing();
            helper.setBlock(relative, Blocks.AIR);
            player.setPos(Vec3.atBottomCenterOf(target.relative(front, 3)));
            player.setYRot(front.getOpposite().toYRot());
            placeAbove(target.below(), controller);
            helper.assertTrue(controller.isEmpty() && helper.getLevel().getBlockState(target).is(SteamMachines.STEAM_MIXER.getBlock()),
                    "Survival placement must install the mixer crafted with the ULV conveyor");
            return new SteamMixerTest.Mixer(helper);
        }

        private void fillGrid(ItemStack... stacks) {
            for (int index = 0; index < stacks.length; index++) table.getSlot(index + 1).set(stacks[index]);
        }

        private void placeAbove(BlockPos support, ItemStack stack) {
            player.setShiftKeyDown(true);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            var hit = new BlockHitResult(Vec3.atCenterOf(support).add(0, 0.5, 0), Direction.UP, support, false);
            var action = player.gameMode.useItemOn(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND, hit);
            helper.assertTrue(action.consumesAction(), "Survival placement failed on " + support);
        }

        private ItemStack moldTiles(ItemStack powder) {
            table.getSlot(5).set(GTItems.WOODEN_FORM_BRICK.asStack());
            ItemStack raw = ItemStack.EMPTY;
            for (int craft = 0; craft < 3; craft++) {
                for (int slot = 1; slot <= 9; slot++) {
                    if (slot != 5) table.getSlot(slot).set(powder.split(1));
                }
                var tiles = takeResult(SteamCeramics.UNBURNED_CERAMIC_TILES.get(), 3);
                if (raw.isEmpty()) raw = tiles;
                else raw.grow(tiles.getCount());
                helper.assertTrue(table.getSlot(5).getItem().is(GTItems.WOODEN_FORM_BRICK.get()) &&
                        table.getSlot(5).getItem().getCount() == 1, "Crafting must return the reusable wooden form");
                for (int slot = 1; slot <= 9; slot++) {
                    if (slot != 5) helper.assertTrue(!table.getSlot(slot).hasItem(), "Expected the powder to be consumed");
                }
            }
            table.getSlot(5).remove(1);
            helper.assertTrue(raw.getCount() == 9 && powder.getCount() == 1, "Three crafts must consume 24 mixed dust");
            return raw;
        }

        private ItemStack takeResult(Item item, int count) {
            var slot = table.getSlot(table.getResultSlotIndex());
            var preview = slot.getItem();
            helper.assertTrue(preview.is(item) && preview.getCount() == count,
                    "Expected " + count + " " + item + " in crafting result, found " + preview);
            return slot.safeTake(count, count, player);
        }

        private void startFiring(ItemStack raw) {
            // Use eight bronze steam alloy smelters with clear vents to keep this server test short.
            for (int x = 0; x <= 4; x += 2) {
                for (int z = 0; z <= 4; z += 2) {
                    if (x == 2 && z == 2) continue;
                    var pos = new BlockPos(x, 4, z);
                    helper.setBlock(pos, GTMachines.STEAM_ALLOY_SMELTER.left().getBlock());
                    var furnace = (SimpleSteamMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
                    helper.assertTrue(!furnace.isHighPressure() &&
                                    furnace.steamTank.fill(GTMaterials.Steam.getFluid(16000), FluidAction.EXECUTE) >= 6400,
                            "Expected a fueled bronze steam alloy smelter");
                    loadFurnace(furnace, raw.split(1), ChemicalHelper.get(TagPrefix.dustTiny, GTMaterials.QuartzSand));
                    smelters.add(furnace);
                }
            }
            helper.assertTrue(raw.getCount() == 1 && smelters.size() == 8, "Eight of nine raw tiles should be in smelters");
        }

        private void loadFurnace(SimpleSteamMachine furnace, ItemStack tile, ItemStack dust) {
            helper.assertTrue(furnace.importItems.insertItem(0, tile, false).isEmpty() &&
                    furnace.importItems.insertItem(1, dust, false).isEmpty(), "Smelter rejected tile or treatment dust");
        }

        private void awaitOutputs(Item expected) {
            for (var furnace : smelters) {
                var out = furnace.exportItems.getStackInSlot(0);
                helper.assertTrue(out.is(expected) && out.getCount() == 1, "Waiting for alloy smelter output " + expected);
                helper.assertTrue(furnace.importItems.getStackInSlot(0).isEmpty() &&
                        furnace.importItems.getStackInSlot(1).isEmpty(), "Treatment must consume both ingredients");
            }
        }

        private void startGalvanizing() {
            for (var furnace : smelters) {
                var fired = furnace.exportItems.extractItem(0, 1, false);
                loadFurnace(furnace, fired, ChemicalHelper.get(TagPrefix.dustTiny, GTMaterials.Zinc));
            }
        }

        private void craftPlaceAndMine() {
            ItemStack plated = smelters.get(0).exportItems.extractItem(0, 1, false);
            for (int i = 1; i < smelters.size(); i++) plated.grow(smelters.get(i).exportItems.extractItem(0, 1, false).getCount());
            var bricks = finishBricks(plated, GTBlocks.CASING_PRIMITIVE_BRICKS.asStack(), 4);
            var cokeBricks = finishBricks(plated, GTBlocks.CASING_COKE_BRICKS.asStack(), 1);
            helper.assertTrue(plated.isEmpty(), "Both finishing recipes must consume all eight galvanized tiles");
            bricks.grow(cokeBricks.getCount());

            var bench = helper.absolutePos(new BlockPos(2, 4, 2));
            var target = bench.above();
            player.setPos(Vec3.atBottomCenterOf(bench.offset(1, 1, 0)));
            placeAbove(bench, bricks);
            helper.assertTrue(bricks.getCount() == 4 &&
                    helper.getLevel().getBlockState(target).is(SteamCeramics.GALVANIZED_PORCELAIN_TILES.get()),
                    "Survival placement must consume one of the five crafted porcelain blocks");
            player.setItemInHand(InteractionHand.MAIN_HAND, GTMaterialItems.TOOL_ITEMS.get(GTMaterials.Iron, GTToolType.WRENCH).get().get());
            helper.assertTrue(player.gameMode.destroyBlock(target) && helper.getLevel().isEmptyBlock(target),
                    "The placed porcelain block must be harvestable");
            var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(target).inflate(0.5));
            helper.assertTrue(drops.size() == 1 && drops.get(0).getItem().is(bricks.getItem()) &&
                    drops.get(0).getItem().getCount() == 1, "Breaking the block must recover exactly one porcelain block");
        }

        private ItemStack finishBricks(ItemStack plated, ItemStack core, int count) {
            for (int slot = 1; slot <= 9; slot++) {
                if (slot == 5) table.getSlot(slot).set(core);
                else if (slot % 2 == 0) table.getSlot(slot).set(plated.split(1));
                else table.getSlot(slot).set(ChemicalHelper.get(TagPrefix.screw, GTMaterials.Iron));
            }
            var bricks = takeResult(SteamCeramics.GALVANIZED_PORCELAIN_TILES.asItem(), count);
            for (int slot = 1; slot <= 9; slot++)
                helper.assertTrue(!table.getSlot(slot).hasItem(), "Completing the bricks must consume every ingredient");
            return bricks;
        }
    }
}
