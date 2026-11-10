package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.steam.SimpleSteamMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.BooleanSupplier;

/**
 * One centrifuge shell and one bronze LP alloy smelter turn banked resin, sulfur and steam into
 * real plates, using the recipes verified by {@link SteamInsulationBootstrapTest}. The baseline
 * campaign runs {@link #BATCHES} real batches; the phenolic epoch runs the same real workshop for
 * {@link #PHENOLIC_EXTRA_BATCHES} extra batches because its machines and insulated cables spend more
 * rubber plates. The workshop banks the glue and proves one plate by making an insulated cable.
 */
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

    // Four single-lane resin recipes fit within the steam hatch's 64,000 mB capacity.
    /** Baseline real workshop batches every campaign mode runs. */
    static final int BATCHES = 240;
    /**
     * Phenolic-only extra real workshop batches, run through this same original workshop. The
     * phenolic machines and their insulated cables spend more rubber plates than the baseline's
     * 480, so this fixed reserve is the paid route back to a real plate balance instead of
     * pre-seeding any plate, cable or circuit. Each extra batch is exactly one baseline batch:
     * 4 sticky resin + 4 sulfur + 44,280 mB steam -> 2 real plates + 400 mB glue. One constant
     * controls the whole reserve; adjust it when the exact remaining bill is known (initial
     * reserve: 64 batches = 128 real plates for the EBF, ore rig and first MV).
     */
    static final int PHENOLIC_EXTRA_BATCHES = 64;
    static final int RESIN = 4;
    static final int DUST = 12;
    static final int SULFUR = 4;
    private static final int PLATES = 2;
    private static final int GLUE = 400;
    private static final int CENTRIFUGE_STEAM = RESIN * 9_600;
    private static final int INGOT_STEAM = SULFUR * 1_400;
    private static final int PLATE_STEAM = PLATES * 140;
    private static final int BATCH_STEAM = CENTRIFUGE_STEAM + INGOT_STEAM + PLATE_STEAM;

    private CampaignSteam() {}

    /** Real batches this launch runs: the baseline, plus the phenolic-only reserve. */
    static int batches() {
        return BATCHES + (PhenolicTrial.enabled() ? PHENOLIC_EXTRA_BATCHES : 0);
    }

    public static void append(GameTestSequence q, CampaignStock s) {
        int batches = batches();
        Rig[] rig = new Rig[1];
        execute(q, () -> rig[0] = Rig.build(s, batches));
        q.thenWaitUntil(() -> s.h.assertTrue(rig[0].centrifuge.isFormed(),
                "Waiting for the steam centrifuge"));
        for (int i = 0; i < batches; i++) appendBatch(q, s, rig);
        execute(q, () -> rig[0].finish());
    }

    private static void appendBatch(GameTestSequence q, CampaignStock s, Rig[] rig) {
        execute(q, () -> rig[0].loadCentrifuge());
        waitFor(q, s, rig, () -> {
            rig[0].drainCentrifuge();
            return rig[0].centrifugeReady();
        }, "12 raw rubber dust and 400 mB glue");
        execute(q, () -> rig[0].finishCentrifuge());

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
        q.thenWaitUntil(() -> {
            boolean isReady = ready.getAsBoolean();
            if (!isReady && rig[0].centrifuge.isFormed()) {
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
        private final NotifiableFluidTank glue;
        private final IItemHandlerModifiable in;
        private final IItemHandlerModifiable out;
        private final SimpleSteamMachine smelter;
        private final Item dust;
        private final Item ball;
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
        private int glueThisBatch;
        private int ingotsThisBatch;
        private int platesThisBatch;
        private int plates;
        private int glueMb;
        private int steamMb;

        private Rig(CampaignStock s, SteamParallelMultiblockMachine centrifuge,
                NotifiableFluidTank steam, NotifiableFluidTank glue,
                IItemHandlerModifiable in, IItemHandlerModifiable out,
                SimpleSteamMachine smelter, int batches) {
            this.s = s;
            this.centrifuge = centrifuge;
            this.steam = steam;
            this.glue = glue;
            this.in = in;
            this.out = out;
            this.smelter = smelter;
            this.batches = batches;
            this.dust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.RawRubber).getItem();
            this.ball = GTItems.PLANT_BALL.asStack().getItem();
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
            placeCrafted(h, s, SHELL_POS.offset(2, 1, 0), CENTRIFUGE_ID);
            var centrifuge = machine(h, SHELL_POS.offset(2, 1, 0),
                    SteamParallelMultiblockMachine.class);
            check(CENTRIFUGE_ID.equals(centrifuge.getDefinition().getId().toString()),
                    "Crafted controller is not the real steam centrifuge");
            var steam = ((FluidHatchPartMachine) machine(h, SHELL_POS.offset(2, 0, 0),
                    FluidHatchPartMachine.class)).tank;
            var glue = ((FluidHatchPartMachine) machine(h, SHELL_POS.offset(3, 0, 0),
                    FluidHatchPartMachine.class)).tank;
            var input = ((ItemBusPartMachine) machine(h, SHELL_POS.offset(1, 1, 0),
                    ItemBusPartMachine.class)).getInventory();
            var output = ((ItemBusPartMachine) machine(h, SHELL_POS.offset(3, 1, 0),
                    ItemBusPartMachine.class)).getInventory();
            check(h.getBlockState(SMELTER_POS.above()).isAir(), "The smelter vent must be open");
            placeCrafted(h, s, SMELTER_POS, SMELTER_ID);
            SimpleSteamMachine smelter = machine(h, SMELTER_POS, SimpleSteamMachine.class);
            smelter.setOutputFacing(Direction.UP);
            return new Rig(s, centrifuge, steam, glue, input, output, smelter, batches);
        }

        private void loadCentrifuge() {
            check(allEmpty(in) && steam.getFluidInTank(0).isEmpty(), "Centrifuge must be empty");
            dustStack = ItemStack.EMPTY;
            glueThisBatch = 0;
            ItemStack resin = take(RESIN_ID, RESIN);
            charge(steam, CENTRIFUGE_STEAM);
            check(in.insertItem(0, resin, false).isEmpty(), "Centrifuge refused resin");
        }

        private void drainCentrifuge() {
            for (int slot = 0; slot < out.getSlots(); slot++) {
                ItemStack stack = out.extractItem(slot, 64, false);
                if (stack.isEmpty()) continue;
                if (stack.is(dust)) {
                    if (dustStack.isEmpty()) dustStack = stack;
                    else dustStack.grow(stack.getCount());
                } else if (stack.is(ball)) {
                    s.put(stack);
                } else {
                    throw new IllegalStateException("Unexpected centrifuge output " + stack);
                }
            }
            int glue = this.glue.getFluidInTank(0).getAmount();
            if (glue > 0) {
                FluidStack drained = this.glue.drain(glue, FluidAction.EXECUTE);
                s.putFluid(drained);
                glueMb += drained.getAmount();
                glueThisBatch += drained.getAmount();
            }
        }

        private boolean centrifugeReady() {
            return dustStack.getCount() == DUST && glueThisBatch == GLUE;
        }

        private void finishCentrifuge() {
            check(allEmpty(in) && allEmpty(out), "Centrifuge must consume all resin and drain");
            check(dustStack.getCount() == DUST && glueThisBatch == GLUE,
                    "The centrifuge batch must yield 12 dust and 400 mB glue");
            check(steam.getFluidInTank(0).isEmpty() && glue.getFluidInTank(0).isEmpty(),
                    "The centrifuge tanks must end empty");
        }

        private void loadSmelter() {
            if (!smelter.importItems.getStackInSlot(1).isEmpty()) {
                moldStack = smelter.importItems.extractItemInternal(1, 1, false);
                check(moldStack.is(mold), "Smelter slot 1 must hold the plate mold");
            }
            check(allEmpty(smelter.importItems) && smelter.steamTank.getFluidInTank(0).isEmpty(),
                    "Smelter must be empty");
            check(dustStack.getCount() == DUST, "The 30 dust batch is missing");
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
