package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTMachines;
import dev.stellarquantum.steam.CoagulationTankMachine;
import dev.stellarquantum.steam.SteamRubberCasingBlocks;
import dev.stellarquantum.steam.SteamRubberMaterials;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.steam.SimpleSteamMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.PhenolicTrial;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.BooleanSupplier;

/** Paid resin coagulation, precipitate grinding and whey centrifugation supply rubber and glue. */
public final class CampaignSteam {
    private static final String CENTRIFUGE_ID = "stellar_quantum_steam:steam_centrifuge";
    private static final String STEAM_HATCH_ID = "gtceu:steam_input_hatch";
    private static final String ITEM_IN_ID = "gtceu:steam_input_bus";
    private static final String ITEM_OUT_ID = "gtceu:steam_output_bus";
    private static final String FLUID_IN_ID = "stellar_quantum_steam:steam_import_hatch";
    private static final String FLUID_OUT_ID = "stellar_quantum_steam:steam_export_hatch";
    private static final String SMELTER_ID = "gtceu:lp_steam_alloy_smelter";
    private static final String SHELL = "steam_insulation_bootstrap";
    private static final String RESIN_ID = "gtceu:sticky_resin";
    private static final String SULFUR_ID = "gtceu:sulfur_dust";
    private static final String STEAM_ID = "gtceu:steam";
    private static final String GLUE_ID = "gtceu:glue";

    // Requested x=8..20, z=8..16 zone; y=8 stays above CampaignHeat's y=2..4 processor land.
    private static final BlockPos SHELL_POS = new BlockPos(8, 8, 8);
    private static final BlockPos SMELTER_POS = new BlockPos(15, 8, 8);

    private static final BlockPos COAG = new BlockPos(16, 8, 10);
    private static final BlockPos MILL = new BlockPos(14, 8, 8);
    /** Baseline real workshop batches every campaign mode runs. */
    static final int BATCHES = 240;
    /** Additional rubber sheets consumed by the real EBF and MV workshop in phenolic mode. */
    static final int PHENOLIC_EXTRA_BATCHES = 64;
    static final int RESIN = 4;
    static final int DUST = 12;
    static final int SULFUR = 4;
    private static final int PLATES = 2;
    static final int WATER = 1000 * RESIN;
    static final int SALT = 2 * RESIN;
    private static final int GLUE = 200 * RESIN;
    private static final int GRIND_STEAM = 100 * RESIN;
    private static final int CENTRIFUGE_STEAM = RESIN * 4_800;
    private static final int INGOT_STEAM = SULFUR * 1_400;
    private static final int PLATE_STEAM = PLATES * 140;
    private static final int BATCH_STEAM = CENTRIFUGE_STEAM + GRIND_STEAM + INGOT_STEAM + PLATE_STEAM;

    private CampaignSteam() {}

    /** Real batches this launch runs: the baseline, plus the phenolic-only reserve. */
    static int batches() {
        return BATCHES + (PhenolicTrial.enabled() ? PHENOLIC_EXTRA_BATCHES : 0);
    }

    public static void append(GameTestSequence q, CampaignStock s) {
        int batches = batches();
        Rig[] rig = new Rig[1];
        execute(q, () -> rig[0] = Rig.build(s, batches));
        long[] placed = { -1 };
        q.thenWaitUntil(() -> {
            // GTM schedules structure validation in wall time even on the accelerated GameTest server.
            if (placed[0] < 0) placed[0] = System.nanoTime();
            boolean formed = rig[0].centrifuge.isFormed() && rig[0].coagulation.isFormed()
                    && rig[0].coagulation.getLength() == RESIN;
            if (!formed && System.nanoTime() - placed[0] > java.time.Duration.ofSeconds(30).toNanos())
                throw new IllegalStateException("Steam centrifuge formed=" + rig[0].centrifuge.isFormed()
                        + ", coagulation tank formed=" + rig[0].coagulation.isFormed()
                        + ", sections=" + rig[0].coagulation.getLength());
            s.h.assertTrue(formed, "Waiting for the real centrifuge and four-section coagulation tank");
        });
        for (int i = 0; i < batches; i++) appendBatch(q, s, rig);
        execute(q, () -> rig[0].finish());
    }

    private static void appendBatch(GameTestSequence q, CampaignStock s, Rig[] rig) {
        execute(q, () -> rig[0].loadPulp());
        waitFor(q, s, rig, () -> rig[0].tankOut.getFluidInTank(0).getAmount() == WATER, "paid rubber pulp");
        execute(q, () -> rig[0].loadPrecipitation());
        waitFor(q, s, rig, () -> rig[0].tankOut.getFluidInTank(0).getAmount() == WATER
                && count(rig[0].tankItemsOut, rig[0].precipitate) == RESIN, "whey and precipitate");
        execute(q, () -> rig[0].loadGrindingAndCentrifuge());
        waitFor(q, s, rig, () -> rig[0].separationReady(), "raw rubber dust, glue and salt water");
        execute(q, () -> rig[0].finishSeparation());

        execute(q, () -> rig[0].loadSmelter());
        waitFor(q, s, rig, () -> {
            rig[0].drainSmelter(rig[0].ingot);
            return rig[0].ingotsReady();
        }, "4 rubber ingots");
        execute(q, () -> rig[0].startPlates());
        waitFor(q, s, rig, () -> {
            rig[0].drainSmelter(rig[0].plate);
            return rig[0].platesReady();
        }, "2 rubber plates");
        execute(q, () -> rig[0].finishPlates());
    }

    private static void execute(GameTestSequence q, Runnable action) {
        q.thenExecute(() -> {
            try {
                action.run();
            } catch (GameTestAssertException e) {
                throw new IllegalStateException(e.getMessage(), e);
            }
        });
    }

    private static void waitFor(GameTestSequence q, CampaignStock s, Rig[] rig,
            BooleanSupplier ready, String label) {
        long[] started = { -1 };
        q.thenWaitUntil(() -> {
            boolean isReady = ready.getAsBoolean();
            if (!isReady && rig[0].centrifuge.isFormed()) {
                if (started[0] < 0) started[0] = s.h.getTick();
                if (s.h.getTick() - started[0] > 5_000) {
                    var millRecipe = rig[0].mill.getRecipeLogic().getLastRecipe();
                    throw new IllegalStateException("Steam workshop stalled waiting for " + label
                            + "; grinder recipe=" + (millRecipe == null ? "none" : millRecipe.id)
                            + ", grinder output=" + rig[0].mill.exportItems.getStackInSlot(0)
                            + ", grinder steam=" + rig[0].mill.steamTank.getFluidInTank(0)
                            + ", centrifuge outputs=" + rig[0].glue.getFluidInTank(0) + " and "
                            + rig[0].secondOutlet.getFluidInTank(0));
                }
                GameTestServerClock.allowFastCurrentTick(s.h.getLevel().getServer());
            }
            s.h.assertTrue(isReady, "Waiting for " + label);
        });
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static void loadShell(GameTestHelper h) {
        for (BlockPos pos : BlockPos.betweenClosed(SHELL_POS, SHELL_POS.offset(4, 4, 4))) {
            check(h.getBlockState(pos).isAir(), "Reserved space at " + pos + " is not empty");
        }
        var template = h.getLevel().getServer().getStructureManager().getOrCreate(
                ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, SHELL));
        var size = template.getSize();
        check(size.getX() == 5 && size.getY() == 5 && size.getZ() == 5,
                "The shipped " + SHELL + " shell must be 5x5x5, found " + size);
        BlockPos absolute = h.absolutePos(SHELL_POS);
        check(template.placeInWorld(h.getLevel(), absolute, absolute,
                new StructurePlaceSettings(), h.getLevel().random, 3),
                "Could not load the " + SHELL + " shell");
    }

    private static void placeCrafted(GameTestHelper h, CampaignStock s, BlockPos pos, String id) {
        ItemStack crafted = s.make(id, 1);
        check(crafted.getCount() == 1 && idOf(crafted.getItem()).equals(id),
                "CampaignStock.make(" + id + ", 1) returned " + crafted);
        check(crafted.getItem() instanceof BlockItem, id + " is not placeable");
        h.setBlock(pos, Blocks.AIR);
        h.setBlock(pos, ((BlockItem) crafted.getItem()).getBlock());
    }

    private static <T> T machine(GameTestHelper h, BlockPos pos, Class<T> type) {
        MetaMachine found = MetaMachine.getMachine(h.getLevel(), h.absolutePos(pos));
        check(type.isInstance(found), "Expected " + type.getSimpleName() + " at " + pos);
        return type.cast(found);
    }

    private static final class Rig {
        private final CampaignStock s;
        private final SteamParallelMultiblockMachine centrifuge;
        private final NotifiableFluidTank steam;
        private final NotifiableFluidTank centrifugeInput;
        private final NotifiableFluidTank glue;
        private final NotifiableFluidTank secondOutlet;
        private final CoagulationTankMachine coagulation;
        private final NotifiableItemStackHandler tankItems;
        private final IItemHandlerModifiable tankItemsOut;
        private final NotifiableFluidTank tankIn, tankOut;
        private final SimpleSteamMachine mill;
        private final Item precipitate = ChemicalHelper.get(TagPrefix.ingot, SteamRubberMaterials.RAW_RUBBER_PRECIPITATE).getItem();
        private final Item catalyst = ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron).getItem();
        private final SimpleSteamMachine smelter;
        private final Item dust;
        private final Item ingot;
        private final Item plate;
        private final Item mold;
        private final Item cable;
        private final String plateId;
        private final String cableId;
        private final int batches;
        private ItemStack dustStack = ItemStack.EMPTY;
        private ItemStack moldStack = ItemStack.EMPTY;
        private ItemStack ingotStack = ItemStack.EMPTY;
        private int ingotsThisBatch;
        private int platesThisBatch;
        private int plates;
        private int glueMb;
        private int steamMb;

        private Rig(CampaignStock s, SteamParallelMultiblockMachine centrifuge,
                NotifiableFluidTank steam, NotifiableFluidTank centrifugeInput, NotifiableFluidTank glue,
                NotifiableFluidTank secondOutlet, SimpleSteamMachine smelter, int batches) {
            this.s = s;
            this.centrifuge = centrifuge;
            this.steam = steam;
            this.centrifugeInput = centrifugeInput;
            this.glue = glue;
            this.secondOutlet = secondOutlet;
            this.coagulation = machine(s.h, COAG.offset(1, 1, 0), CoagulationTankMachine.class);
            this.tankIn = hatch(s.h, COAG.offset(0, 2, 0));
            this.tankOut = hatch(s.h, COAG.offset(2, 2, 0));
            this.tankItems = machine(s.h, COAG.offset(0, 1, 0), ItemBusPartMachine.class).getInventory();
            this.tankItemsOut = machine(s.h, COAG.offset(2, 1, 0), ItemBusPartMachine.class).getInventory();
            this.mill = machine(s.h, MILL, SimpleSteamMachine.class);
            this.mill.setOutputFacing(Direction.UP);
            this.smelter = smelter;
            this.batches = batches;
            this.dust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.RawRubber).getItem();
            this.ingot = ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Rubber).getItem();
            this.plate = ChemicalHelper.get(TagPrefix.plate, GTMaterials.Rubber).getItem();
            this.mold = GTItems.SHAPE_MOLD_PLATE.asStack().getItem();
            this.cable = ChemicalHelper.get(TagPrefix.cableGtSingle, GTMaterials.RedAlloy)
                    .getItem();
            this.plateId = idOf(plate);
            this.cableId = idOf(cable);
            this.moldStack = s.make(idOf(mold), 1);
            check(moldStack.is(mold), "No plate mold");
            check(s.count(cableId) == 0, "The cable proof needs an empty cable bank");
        }

        private static Rig build(CampaignStock s, int batches) {
            GameTestHelper h = s.h;
            loadShell(h);
            placeCrafted(h, s, SHELL_POS.offset(2, 0, 0), STEAM_HATCH_ID);
            placeCrafted(h, s, SHELL_POS.offset(1, 1, 0), ITEM_IN_ID);
            placeCrafted(h, s, SHELL_POS.offset(3, 1, 0), ITEM_OUT_ID);
            placeCrafted(h, s, SHELL_POS.offset(1, 0, 0), FLUID_IN_ID);
            placeCrafted(h, s, SHELL_POS.offset(3, 0, 0), FLUID_OUT_ID);
            placeCrafted(h, s, SHELL_POS.offset(0, 2, 2), FLUID_OUT_ID);
            placeCrafted(h, s, SHELL_POS.offset(2, 1, 0), CENTRIFUGE_ID);
            var centrifuge = machine(h, SHELL_POS.offset(2, 1, 0),
                    SteamParallelMultiblockMachine.class);
            check(CENTRIFUGE_ID.equals(centrifuge.getDefinition().getId().toString()),
                    "Crafted controller is not the real steam centrifuge");
            var steam = hatch(h, SHELL_POS.offset(2, 0, 0));
            var whey = hatch(h, SHELL_POS.offset(1, 0, 0));
            var glue = hatch(h, SHELL_POS.offset(3, 0, 0));
            var saltWater = hatch(h, SHELL_POS.offset(0, 2, 2));
            buildCoagulator(h, s);
            prepareGrindingDiamonds(s);
            placeCrafted(h, s, MILL, idOf(GTMachines.STEAM_MACERATOR.left().asStack().getItem()));
            check(s.count("minecraft:diamond") == 0, "The bronze grinder must spend both mined diamonds");
            check(h.getBlockState(SMELTER_POS.above()).isAir(), "The smelter vent must be open");
            placeCrafted(h, s, SMELTER_POS, SMELTER_ID);
            SimpleSteamMachine smelter = machine(h, SMELTER_POS, SimpleSteamMachine.class);
            smelter.setOutputFacing(Direction.UP);
            return new Rig(s, centrifuge, steam, whey, glue, saltWater, smelter, batches);
        }

        private static NotifiableFluidTank hatch(GameTestHelper h, BlockPos p) {
            return machine(h, p, FluidHatchPartMachine.class).tank;
        }

        private static void prepareGrindingDiamonds(CampaignStock s) {
            check(s.count("minecraft:diamond") == 0, "The vacuum chamber's diamond must already be spent");
            ItemStack ore = s.take("minecraft:diamond_ore", 2);
            ItemStack pick = s.make("minecraft:iron_pickaxe", 1);
            var h = s.h;
            for (int i = 0; i < 2; i++) {
                BlockPos cell = COAG.offset(i, 4, 0);
                check(h.getBlockState(cell).isAir() && ore.is(Items.DIAMOND_ORE), "Expected a free ore working face");
                h.setBlock(cell, ((BlockItem) ore.getItem()).getBlock());
                var state = h.getBlockState(cell);
                check(pick.isCorrectToolForDrops(state), "Iron pickaxe must harvest the diamond ore");
                var drops = Block.getDrops(state, h.getLevel(), h.absolutePos(cell), null, null, pick);
                check(drops.size() == 1 && drops.get(0).is(Items.DIAMOND) && drops.get(0).getCount() == 1,
                        "One unenchanted diamond ore must yield exactly one diamond");
                s.put(drops.get(0));
                h.setBlock(cell, Blocks.AIR);
                ore.shrink(1);
                pick.hurt(1, h.getLevel().random, null);
            }
            check(ore.isEmpty(), "The two-ore workshop allowance must be spent");
            s.put(pick);
        }

        private static void buildCoagulator(GameTestHelper h, CampaignStock s) {
            for (int z = 0; z < RESIN + 2; z++) {
                for (int x = 0; x < 3; x++) {
                    for (int y = 0; y < 3; y++) {
                        BlockPos p = COAG.offset(x, y, z);
                        check(h.getBlockState(p).isAir(), "Coagulation workspace occupied at " + p);
                        if (y == 0) h.setBlock(p, SteamRubberCasingBlocks.REINFORCED_TREATED_WOOD_BOTTOM.get());
                        else if (x != 1 || z == 0 || z == RESIN + 1)
                            h.setBlock(p, SteamRubberCasingBlocks.REINFORCED_TREATED_WOOD_WALL.get());
                    }
                }
            }
            var grid = SteamCraftingTest.grid();
            s.issueCoagulatorPlates();
            String treatedPlate = idOf(ChemicalHelper.get(TagPrefix.plate, GTMaterials.TreatedWood).getItem());
            String[] ingredients = { treatedPlate, "gtceu:steel_rotor", treatedPlate,
                    "gtceu:steel_saw", "gtceu:treated_wood_large_fluid_pipe", "gtceu:steel_hammer",
                    treatedPlate, "gtceu:steel_screw", treatedPlate };
            for (int slot = 0; slot < ingredients.length; slot++) grid.setItem(slot, s.make(ingredients[slot], 1));
            var recipe = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, h.getLevel())
                    .orElseThrow(() -> new IllegalStateException("Paid coagulation tank grid has no recipe"));
            var result = recipe.assemble(grid, h.getLevel().registryAccess());
            check(idOf(result.getItem()).equals("stellar_quantum_steam:coagulation_tank")
                    && result.getCount() == 1, "Wrong result for coagulation tank: " + result);
            recipe.getRemainingItems(grid).forEach(s::put);
            h.setBlock(COAG.offset(1, 1, 0), ((BlockItem) result.getItem()).getBlock());
            placeCrafted(h, s, COAG.offset(0, 1, 0), idOf(GTMachines.ITEM_IMPORT_BUS[GTValues.LV].asStack().getItem()));
            placeCrafted(h, s, COAG.offset(2, 1, 0), idOf(GTMachines.ITEM_EXPORT_BUS[GTValues.ULV].asStack().getItem()));
            placeCrafted(h, s, COAG.offset(0, 2, 0), idOf(GTMachines.FLUID_IMPORT_HATCH[GTValues.ULV].asStack().getItem()));
            placeCrafted(h, s, COAG.offset(2, 2, 0), idOf(GTMachines.FLUID_EXPORT_HATCH[GTValues.ULV].asStack().getItem()));
        }

        private void loadPulp() {
            check(tankIn.getFluidInTank(0).isEmpty() && tankOut.getFluidInTank(0).isEmpty(),
                    "Coagulation tank must be empty between batches");
            insert(tankItems, 0, take(RESIN_ID, RESIN));
            insert(tankItems, 1, take("gtceu:trona_dust", RESIN));
            fill(tankIn, s.takeFluid("minecraft:water", WATER));
        }

        private void loadPrecipitation() {
            check(allEmpty(tankItems) && tankIn.getFluidInTank(0).isEmpty(), "Resin, trona and water must be spent");
            fill(tankIn, drain(tankOut, SteamRubberMaterials.RUBBER_PULP.getFluid(WATER)));
            insert(tankItems, 0, take("gtceu:salt_dust", SALT));
            insert(tankItems, 1, s.make(idOf(catalyst), 1));
        }

        private void loadGrindingAndCentrifuge() {
            check(tankIn.getFluidInTank(0).isEmpty() && tankItems.getStackInSlot(0).isEmpty(),
                    "Salt and pulp must be spent");
            check(tankItems.getStackInSlot(1).is(catalyst) && tankItems.getStackInSlot(1).getCount() == 1,
                    "The same iron rod must remain in the input slot after coagulation");
            // A player can take an input back through the bus UI. Its automation capability is input-only.
            ItemStack rod = tankItems.extractItemInternal(1, 1, false);
            check(rod.is(catalyst) && allEmpty(tankItems), "Coagulation must return the iron rod");
            s.put(rod);
            ItemStack solids = tankItemsOut.extractItem(0, RESIN, false);
            check(solids.is(precipitate) && solids.getCount() == RESIN && allEmpty(tankItemsOut),
                    "Four real precipitates must leave the coagulator");
            fill(centrifugeInput, drain(tankOut, SteamRubberMaterials.RAW_RUBBER_WHEY.getFluid(WATER)));
            charge(steam, CENTRIFUGE_STEAM);
            insert(mill.importItems, 0, solids);
            charge(mill.steamTank, GRIND_STEAM);
        }

        private boolean separationReady() {
            return count(mill.exportItems, dust) == DUST && steam.getFluidInTank(0).isEmpty()
                    && glue.getFluidInTank(0).getAmount() + secondOutlet.getFluidInTank(0).getAmount() == GLUE + WATER;
        }

        private void finishSeparation() {
            check(centrifugeInput.getFluidInTank(0).isEmpty() && mill.steamTank.getFluidInTank(0).isEmpty()
                            && allEmpty(mill.importItems), "Whey, precipitate and their steam charges must be spent");
            dustStack = mill.exportItems.extractItemInternal(0, DUST, false);
            check(dustStack.is(dust) && dustStack.getCount() == DUST, "Grinding must yield twelve dust");
            boolean firstIsGlue = glue.getFluidInTank(0).isFluidEqual(GTMaterials.Glue.getFluid(1));
            s.putFluid(drain(firstIsGlue ? glue : secondOutlet, GTMaterials.Glue.getFluid(GLUE)));
            s.putFluid(drain(firstIsGlue ? secondOutlet : glue, GTMaterials.SaltWater.getFluid(WATER)));
            glueMb += GLUE;
        }

        private static FluidStack drain(NotifiableFluidTank tank, FluidStack expected) {
            var actual = tank.drain(expected, FluidAction.EXECUTE);
            check(actual.isFluidStackIdentical(expected) && tank.getFluidInTank(0).isEmpty(),
                    "Expected exact fluid output " + expected + ", got " + actual);
            return actual;
        }

        private static void fill(NotifiableFluidTank tank, FluidStack actual) {
            check(tank.fill(actual, FluidAction.EXECUTE) == actual.getAmount(), "Cannot fill " + actual);
        }

        private static void insert(IItemHandler inventory, int slot, ItemStack actual) {
            check(inventory.insertItem(slot, actual, false).isEmpty(), "Input refused " + actual);
        }

        private void loadSmelter() {
            if (!smelter.importItems.getStackInSlot(1).isEmpty()) {
                moldStack = smelter.importItems.extractItemInternal(1, 1, false);
                check(moldStack.is(mold), "Smelter slot 1 must hold the plate mold");
            }
            check(allEmpty(smelter.importItems) && smelter.steamTank.getFluidInTank(0).isEmpty(),
                    "Smelter must be empty");
            check(dustStack.getCount() == DUST, "The 12-dust batch is missing");
            ingotStack = ItemStack.EMPTY;
            ingotsThisBatch = 0;
            ItemStack sulfur = take(SULFUR_ID, SULFUR);
            charge(smelter.steamTank, INGOT_STEAM);
            check(smelter.importItems.insertItem(0, dustStack, false).isEmpty(),
                    "Smelter refused dust");
            dustStack = ItemStack.EMPTY;
            check(smelter.importItems.insertItem(1, sulfur, false).isEmpty(),
                    "Smelter refused sulfur");
        }

        private void drainSmelter(Item expected) {
            for (int slot = 0; slot < smelter.exportItems.getSlots(); slot++) {
                ItemStack stack = smelter.exportItems.extractItem(slot, 64, false);
                if (stack.isEmpty()) continue;
                check(stack.is(expected), "Unexpected smelter output " + stack);
                if (expected == ingot) {
                    if (ingotStack.isEmpty()) ingotStack = stack;
                    else ingotStack.grow(stack.getCount());
                    ingotsThisBatch += stack.getCount();
                } else {
                    platesThisBatch += stack.getCount();
                    s.put(stack);
                }
            }
        }

        private boolean ingotsReady() {
            return ingotsThisBatch == SULFUR;
        }

        private void startPlates() {
            check(smelter.steamTank.getFluidInTank(0).isEmpty()
                            && allEmpty(smelter.importItems)
                            && ingotStack.getCount() == SULFUR,
                    "The ingot batch must consume every input");
            check(moldStack.is(mold), "The plate mold is missing");
            platesThisBatch = 0;
            charge(smelter.steamTank, PLATE_STEAM);
            check(smelter.importItems.insertItem(0, ingotStack, false).isEmpty(),
                    "Smelter refused ingots");
            ingotStack = ItemStack.EMPTY;
            check(smelter.importItems.insertItem(1, moldStack, false).isEmpty(),
                    "Smelter refused mold");
            moldStack = ItemStack.EMPTY;
        }

        private boolean platesReady() {
            return platesThisBatch == PLATES;
        }

        private void finishPlates() {
            check(platesThisBatch == PLATES, "Expected " + PLATES + " plates");
            check(smelter.steamTank.getFluidInTank(0).isEmpty()
                            && smelter.importItems.getStackInSlot(0).isEmpty()
                            && smelter.importItems.getStackInSlot(1).is(mold),
                    "The plate batch must consume its ingots and keep the mold");
            plates += platesThisBatch;
        }

        private ItemStack take(String id, int amount) {
            check(s.count(id) >= amount, "Bank lacks " + amount + " x " + id);
            ItemStack stack = s.take(id, amount);
            check(stack.getCount() == amount, "Bank returned " + stack);
            return stack;
        }

        private void charge(NotifiableFluidTank tank, int amount) {
            check(s.fluidCount(STEAM_ID) >= amount, "Bank lacks " + amount + " mB steam");
            FluidStack fluid = s.takeFluid(STEAM_ID, amount);
            check(tank.fill(fluid, FluidAction.EXECUTE) == amount,
                    "Machine tank refused " + amount + " mB steam");
            steamMb += amount;
        }

        private void finish() {
            int expectedPlates = batches * PLATES;
            check(plates == expectedPlates, "Expected " + expectedPlates + " plates for " + batches
                    + " real batches, found " + plates);
            check(s.count(plateId) == plates, "The bank plate ledger must close");
            check(s.fluidCount(GLUE_ID) == glueMb, "The bank glue ledger must close");
            check(steamMb == batches * BATCH_STEAM, "The steam ledger must close: " + steamMb
                    + " mB for " + batches + " batches");
            check(s.count(plateId) >= expectedPlates - 1, "The campaign plates must be banked");
            ItemStack cableStack = s.make(cableId, 1);
            check(cableStack.is(cable), "CampaignStock.make did not return an insulated cable");
            s.put(cableStack);
            check(s.count(cableId) == 1 && s.count(plateId) == plates - 1,
                    "The cable proof must spend exactly one real rubber plate");
            check(s.count(plateId) >= expectedPlates - 1, "The campaign plates must remain");
            GTCEu.LOGGER.info("CampaignSteam made {} plates, {} mB glue and one insulated cable "
                    + "from {} real resin batches ({} baseline + {} phenolic reserve) and {} mB steam",
                    plates, glueMb, batches, BATCHES, batches - BATCHES, steamMb);
        }
    }

    private static int count(IItemHandler inventory, Item item) {
        return SteamTestRig.count(inventory, item);
    }

    private static boolean allEmpty(IItemHandler handler) {
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            if (!handler.getStackInSlot(slot).isEmpty()) return false;
        }
        return true;
    }

    private static String idOf(Item item) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        check(key != null, "Unregistered item " + item);
        return key.toString();
    }
}
