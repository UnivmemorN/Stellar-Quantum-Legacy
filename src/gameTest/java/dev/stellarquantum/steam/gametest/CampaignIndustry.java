package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.PhenolicTrial;
import dev.stellarquantum.steam.SteamBasicMaterials;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

/** Runs the ULV steam-powered extractor and bath to produce the campaign's sealed wood. */
final class CampaignIndustry {

    private static final String STEAM_ID = "gtceu:steam";

    // ULV rig: one shared ULV turbine and its two direct neighbours.
    private static final BlockPos ULV_TURBINE = new BlockPos(52, 3, 46);
    private static final BlockPos ULV_EXTRACTOR = new BlockPos(52, 3, 45);
    private static final BlockPos ULV_BATH = new BlockPos(52, 3, 47);

    private static final String ULV_TURBINE_ID = "stellar_quantum_steam:ulv_steam_turbine";
    private static final String ULV_EXTRACTOR_ID = "stellar_quantum_steam:ulv_extractor";
    private static final String ULV_BATH_ID = "stellar_quantum_steam:ulv_chemical_bath";

    private static final int ULV_EU = 8;

    // Each heat-processed board needs one sealed wood plate. The legacy campaign spends exactly 48
    // plates on the 48 LV circuit boards. The phenolic trial adds one exact bath batch (16 plates)
    // so its industrial substrate can be coated from genuinely earned sealed wood, without
    // preseeding a finished coated board.
    private static final int LEGACY_SEALED_WOOD_PLATES = 48;
    private static final int PHENOLIC_SEALED_WOOD_PLATES = 64;
    private static final int WOOD_PLATES_PER_BATCH = 16;
    private static final int OIL_PER_PLATE = 120;
    private static final int OIL_PER_SEED = 10;
    private static final int SEEDS_PER_CHARGE = 32;

    /** The sealed-wood target of this run: the whole leg keeps 48, only the phenolic trial grows. */
    private static int sealedWoodPlates() {
        return PhenolicTrial.enabled() ? PHENOLIC_SEALED_WOOD_PLATES : LEGACY_SEALED_WOOD_PLATES;
    }

    /** Wheat-seed charges needed for that target's seed oil (32 seeds extract 320 mB). */
    private static int seedCharges(int plates) {
        return plates * OIL_PER_PLATE / (OIL_PER_SEED * SEEDS_PER_CHARGE);
    }


    private CampaignIndustry() {}

    /** Extracts seed oil and consumes it in the ULV chemical bath. */
    static void appendSealedWood(GameTestSequence q, CampaignStock s) {
        int plates = sealedWoodPlates();
        int charges = seedCharges(plates);
        WoodStage[] stage = new WoodStage[1];
        q.thenExecute(() -> stage[0] = WoodStage.build(s, plates));
        for (int charge = 0; charge < charges; charge++) {
            final int index = charge;
            q.thenWaitUntil(() -> {
                stage[0].tick();
                stage[0].assertOil(index);
            });
            q.thenExecute(() -> stage[0].drainOilAndLoadNext());
        }
        q.thenExecute(() -> stage[0].startSealing());
        for (int batch = 1; batch < plates / WOOD_PLATES_PER_BATCH; batch++) {
            final int sealed = batch * WOOD_PLATES_PER_BATCH;
            q.thenWaitUntil(() -> {
                stage[0].tick();
                stage[0].assertSealedWood(sealed);
            });
            q.thenExecute(() -> stage[0].loadNextPlates());
        }
        q.thenWaitUntil(() -> {
            stage[0].tick();
            stage[0].assertSealedWood(plates);
        });
        q.thenExecute(() -> stage[0].finish());
        if (PhenolicTrial.enabled()) {
            q.thenExecute(() -> stage[0].earnExtraCoatedBoard());
        }
    }

    static void appendMvComponents(GameTestSequence q, CampaignStock s) {
        CampaignMvParts.append(q, s);
    }

    private static final class WoodStage {

        private final CampaignStock s;
        private final SimpleGeneratorMachine turbine;
        private final SimpleTieredMachine extractor;
        private final SimpleTieredMachine bath;
        private final String seedId;
        private final String seedOilId;
        private final String woodPlateId;
        private final String sealedWoodId;
        private final int seedOilBaseline;
        private final int seedBaseline;
        private final int sealedWoodTarget;
        private final int seedCharges;

        private int charge;
        private int platesLoaded;
        private boolean sealing;
        private boolean done;

        private WoodStage(CampaignStock s, SimpleGeneratorMachine turbine,
                SimpleTieredMachine extractor, SimpleTieredMachine bath, String seedId,
                String seedOilId, String woodPlateId, String sealedWoodId, int seedOilBaseline,
                int seedBaseline, int sealedWoodTarget) {
            this.s = s;
            this.turbine = turbine;
            this.extractor = extractor;
            this.bath = bath;
            this.seedId = seedId;
            this.seedOilId = seedOilId;
            this.woodPlateId = woodPlateId;
            this.sealedWoodId = sealedWoodId;
            this.seedOilBaseline = seedOilBaseline;
            this.seedBaseline = seedBaseline;
            this.sealedWoodTarget = sealedWoodTarget;
            this.seedCharges = seedCharges(sealedWoodTarget);
        }

        private static WoodStage build(CampaignStock s, int sealedWoodTarget) {
            String seedOilId = fluidId(GTMaterials.SeedOil.getFluid(1).getFluid());
            String sealedWoodId = itemId(
                    ChemicalHelper.get(TagPrefix.plate, SteamBasicMaterials.SEALED_WOOD));
            String woodPlateId = itemId(ChemicalHelper.get(TagPrefix.plate, GTMaterials.Wood));
            String seedId = itemId(new ItemStack(Items.WHEAT_SEEDS));

            s.h.assertTrue(s.count(sealedWoodId) == 0,
                    "The ULV sealed-wood stage must start with zero sealed wood plates, found "
                            + s.count(sealedWoodId));

            SimpleGeneratorMachine turbine = placeGenerator(s, ULV_TURBINE, ULV_TURBINE_ID);
            SimpleTieredMachine extractor = placeProcessor(s, ULV_EXTRACTOR, ULV_EXTRACTOR_ID);
            SimpleTieredMachine bath = placeProcessor(s, ULV_BATH, ULV_BATH_ID);

            WoodStage stage = new WoodStage(s, turbine, extractor, bath, seedId, seedOilId,
                    woodPlateId, sealedWoodId, s.fluidCount(seedOilId), s.count(seedId),
                    sealedWoodTarget);
            aim(s, turbine, extractor, Direction.NORTH, "ULV", ULV_EU);
            stage.loadSeeds();
            return stage;
        }

        private boolean observedOil;
        private boolean observedBath;

        private void tick() {
            var oil = extractor.getRecipeLogic().getLastRecipe();
            var processing = bath.getRecipeLogic().getLastRecipe();
            observedOil |= oil != null && oil.id.getPath().equals("extractor/seed_oil_from_wheat_seeds");
            observedBath |= processing != null && processing.id.getPath().endsWith("sealed_wood_plate");
            if (done) return;
            // The extractor and bath are already placed single blocks, so while either real recipe
            // is working there is no asynchronous multiblock formation to starve: this GameTestServer
            // tick may skip the test-only wall pause. The clock keeps the ordinary profile at the
            // production 20 TPS interval and only the isolated lab launches take the request.
            if (extractor.getRecipeLogic().isWorking() || bath.getRecipeLogic().isWorking()) {
                GameTestServerClock.allowFastCurrentTick(s.h.getLevel().getServer());
            }
            refill(s, turbine);
            if (sealing) fillBathOil();
        }

        private void loadSeeds() {
            s.h.assertTrue(charge < seedCharges,
                    "The sealed-wood stage cannot load more than " + seedCharges
                            + " seed charges, already loaded " + charge);
            ItemStack seeds = s.take(seedId, SEEDS_PER_CHARGE);
            s.h.assertTrue(seeds != null && seeds.getCount() == SEEDS_PER_CHARGE
                            && seeds.is(Items.WHEAT_SEEDS),
                    "The bank must supply " + SEEDS_PER_CHARGE + " real wheat seeds, found "
                            + seeds);
            s.h.assertTrue(extractor.importItems.getStackInSlot(0).isEmpty(),
                    "The ULV extractor must be empty before seed charge " + (charge + 1)
                            + ", found " + extractor.importItems.getStackInSlot(0));
            s.h.assertTrue(extractor.importItems.insertItem(0, seeds, false).isEmpty(),
                    "The ULV extractor rejected " + SEEDS_PER_CHARGE + " wheat seeds");
            charge++;
        }

        private void assertOil(int index) {
            int target = (index + 1) * SEEDS_PER_CHARGE * OIL_PER_SEED;
            int banked = s.fluidCount(seedOilId) - seedOilBaseline;
            int held = banked + fluidAmount(extractor.exportFluids, seedOilId);
            s.h.assertTrue(held >= target,
                    "Waiting for " + target + " mB of real seed oil from wheat seeds, found "
                            + held + " (bank " + banked + " + extractor "
                            + fluidAmount(extractor.exportFluids, seedOilId) + ")");
        }

        private void drainOilAndLoadNext() {
            FluidStack oil = extractor.exportFluids.drain(
                    extractor.exportFluids.getFluidInTank(0).copy(), FluidAction.EXECUTE);
            if (!oil.isEmpty()) s.putFluid(oil);
            int target = charge * SEEDS_PER_CHARGE * OIL_PER_SEED;
            s.h.assertTrue(s.fluidCount(seedOilId) - seedOilBaseline == target,
                    "The extracted seed oil must be banked exactly, expected " + target
                            + " mB, found " + (s.fluidCount(seedOilId) - seedOilBaseline));
            if (charge < seedCharges) loadSeeds();
        }

        private void startSealing() {
            aim(s, turbine, bath, Direction.SOUTH, "ULV", ULV_EU);
            sealing = true;
            loadPlates();
            fillBathOil();
        }

        /** Loads the next batch of wood plates into the real bath input slot. */
        private void loadPlates() {
            int amount = Math.min(WOOD_PLATES_PER_BATCH, sealedWoodTarget - platesLoaded);
            if (amount <= 0) return;
            ItemStack plates = obtain(s, woodPlateId, amount);
            s.h.assertTrue(plates.getCount() == amount,
                    "The bank must provide " + amount + " wood plates for sealing, found "
                            + plates);
            s.h.assertTrue(bath.importItems.getStackInSlot(0).isEmpty(),
                    "The ULV chemical bath input must be empty before sealing, found "
                            + bath.importItems.getStackInSlot(0));
            s.h.assertTrue(bath.importItems.insertItem(0, plates, false).isEmpty(),
                    "The ULV chemical bath rejected the wood plates");
            platesLoaded += amount;
        }

        private void loadNextPlates() {
            if (platesLoaded >= sealedWoodTarget) return;
            loadPlates();
            fillBathOil();
        }

        /**
         * Tops the real bath tank up from the bank up to its actual capacity. If that capacity is
         * below the whole seed-oil requirement of the current target, the oil is fed gradually as
         * the bath consumes it.
         */
        private void fillBathOil() {
            int capacity = 0;
            for (int tank = 0; tank < bath.importFluids.getTanks(); tank++) {
                capacity += bath.importFluids.getTankCapacity(tank);
            }
            int space = capacity - fluidAmount(bath.importFluids, seedOilId);
            space = Math.min(space, s.fluidCount(seedOilId));
            if (space <= 0) return;
            int accepted = bath.importFluids.fill(GTMaterials.SeedOil.getFluid(space),
                    FluidAction.SIMULATE);
            if (accepted <= 0) return;
            FluidStack oil = s.takeFluid(seedOilId, accepted);
            s.h.assertTrue(oil != null && oil.getAmount() == accepted,
                    "The bank returned " + oil + " for " + accepted + " mB of seed oil");
            s.h.assertTrue(bath.importFluids.fill(oil, FluidAction.EXECUTE) == accepted,
                    "The ULV chemical bath rejected " + accepted + " mB of seed oil");
        }

        private void assertSealedWood(int target) {
            int made = count(bath, sealedWoodId);
            s.h.assertTrue(made >= target,
                    "Waiting for " + target + " real sealed wood plates, found " + made);
        }

        private void finish() {
            collect(s, bath, sealedWoodId, sealedWoodTarget);
            s.h.assertTrue(observedOil && observedBath, "The extractor and chemical bath must run the expected recipes");
            s.h.assertTrue(s.count(sealedWoodId) == sealedWoodTarget,
                    "The bank must hold exactly " + sealedWoodTarget
                            + " sealed wood plates, found " + s.count(sealedWoodId));
            s.h.assertTrue(bath.importItems.getStackInSlot(0).isEmpty(),
                    "Every wood plate must be sealed, found "
                            + bath.importItems.getStackInSlot(0));
            s.h.assertTrue(fluidAmount(bath.importFluids, seedOilId) == 0,
                    "Every drop of seed oil must be consumed by the bath, found "
                            + fluidAmount(bath.importFluids, seedOilId));
            s.h.assertTrue(fluidAmount(extractor.exportFluids, seedOilId) == 0,
                    "The extractor must be drained, found "
                            + fluidAmount(extractor.exportFluids, seedOilId));
            s.h.assertTrue(s.fluidCount(seedOilId) == seedOilBaseline,
                    "The seed-oil ledger must close, start " + seedOilBaseline + " end "
                            + s.fluidCount(seedOilId));
            s.h.assertTrue(seedBaseline - s.count(seedId) == seedCharges * SEEDS_PER_CHARGE,
                    "The seed ledger must close, used "
                            + (seedBaseline - s.count(seedId)) + " of "
                            + (seedCharges * SEEDS_PER_CHARGE) + " wheat seeds");
            done = true;
            GTCEu.LOGGER.info("CampaignIndustry sealed {} wood plates with {} mB of real seed oil",
                    sealedWoodTarget, sealedWoodTarget * OIL_PER_PLATE);
        }

        /**
         * Phenolic mode physically earns one coating beyond the 48 early-LV boards: the industrial
         * substrate of the phenolic chain needs a real coated board. The loaded sealed-wood shaped
         * recipe is the only board route left (GTM's native coated-board craft is removed), so this
         * proves the extra bath batch becomes a real board; any spare boards stay in the finite bank.
         */
        private void earnExtraCoatedBoard() {
            Item coatedBoard = GTItems.COATED_BOARD.get();
            String coatedBoardId = itemId(coatedBoard);
            int platesBefore = s.count(sealedWoodId);
            s.h.assertTrue(s.count(coatedBoardId) == 0,
                    "The phenolic coating step needs an empty coated-board ledger, found "
                            + s.count(coatedBoardId));
            ItemStack board = s.make(coatedBoardId, 1);
            s.h.assertTrue(board.getCount() == 1 && board.is(coatedBoard),
                    "The phenolic substrate must be physically coated from sealed wood, got "
                            + board);
            s.put(board);
            int platesSpent = platesBefore - s.count(sealedWoodId);
            s.h.assertTrue(platesSpent > 0 && platesSpent <= platesBefore,
                    "The phenolic coating step must spend earned sealed wood, " + platesBefore
                            + " -> " + s.count(sealedWoodId));
            s.h.assertTrue(s.count(coatedBoardId) >= 1,
                    "The bank must hold the earned coated board, found "
                            + s.count(coatedBoardId));
            GTCEu.LOGGER.info("CampaignIndustry earned {} coated board(s) from {} sealed wood "
                            + "plate(s) for the phenolic industrial substrate; {} sealed wood "
                            + "plate(s) remain banked", s.count(coatedBoardId), platesSpent,
                    s.count(sealedWoodId));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Physical generator and material transfer helpers
    // ---------------------------------------------------------------------------------------------

    private static SimpleGeneratorMachine placeGenerator(CampaignStock s, BlockPos pos,
            String id) {
        ItemStack crafted = craft(s, id, 1);
        place(s, pos, crafted, id);
        MetaMachine machine = MetaMachine.getMachine(s.h.getLevel(), s.h.absolutePos(pos));
        s.h.assertTrue(machine instanceof SimpleGeneratorMachine,
                id + " must place a simple generator, found " + machine);
        return (SimpleGeneratorMachine) machine;
    }

    private static SimpleTieredMachine placeProcessor(CampaignStock s, BlockPos pos, String id) {
        ItemStack crafted = craft(s, id, 1);
        place(s, pos, crafted, id);
        MetaMachine machine = MetaMachine.getMachine(s.h.getLevel(), s.h.absolutePos(pos));
        s.h.assertTrue(machine instanceof SimpleTieredMachine,
                id + " must place a single-block processor, found " + machine);
        return (SimpleTieredMachine) machine;
    }

    private static void place(CampaignStock s, BlockPos pos, ItemStack crafted, String id) {
        s.h.assertTrue(s.h.getBlockState(pos).isAir(),
                "The industry rig needs empty space at " + pos + ", found "
                        + s.h.getBlockState(pos));
        Block block = Block.byItem(crafted.getItem());
        s.h.assertTrue(block != Blocks.AIR, "Crafted " + id + " has no placeable block form");
        s.h.setBlock(pos, block);
    }

    private static ItemStack craft(CampaignStock s, String id, int count) {
        ItemStack crafted = s.make(id, count);
        s.h.assertTrue(crafted != null && !crafted.isEmpty() && crafted.getCount() == count,
                "CampaignStock.make(" + id + ", " + count + ") returned " + crafted);
        return crafted;
    }

    /**
     * Points the turbine's rotor at the machine it must power and proves the real EU exchange.
     * A single-block generator only emits from its front face, so the rotor must touch the machine.
     */
    private static void aim(CampaignStock s, SimpleGeneratorMachine turbine,
            SimpleTieredMachine machine, Direction facing, String tier, int eu) {
        turbine.setFrontFacing(facing);
        s.h.assertTrue(turbine.getFrontFacing() == facing,
                "The " + tier + " steam turbine must face " + facing + ", found "
                        + turbine.getFrontFacing());
        s.h.assertTrue(turbine.getPos().relative(facing).equals(machine.getPos()),
                "The " + tier + " steam turbine rotor at " + turbine.getPos()
                        + " must touch " + machine.getPos() + " on its " + facing + " side");
        s.h.assertTrue(turbine.energyContainer.getOutputVoltage() == eu
                        && machine.energyContainer.getInputVoltage() == eu,
                "The " + tier + " rig must run at " + eu + " V, turbine "
                        + turbine.energyContainer.getOutputVoltage() + " V, machine "
                        + machine.energyContainer.getInputVoltage() + " V");
        s.h.assertTrue(turbine.energyContainer.outputsEnergy(facing)
                        && machine.energyContainer.inputsEnergy(facing.getOpposite()),
                "The " + tier + " steam turbine must emit EU into " + machine.getPos()
                        + " on " + facing);
    }

    /** Fills the real tank with exactly the steam it can accept, withdrawn from the bank. */
    private static void refill(CampaignStock s, SimpleGeneratorMachine turbine) {
        int space = turbine.importFluids.getTankCapacity(0)
                - turbine.importFluids.getFluidInTank(0).getAmount();
        if (space <= 0) return;
        int accepted = turbine.importFluids.fill(GTMaterials.Steam.getFluid(space),
                FluidAction.SIMULATE);
        if (accepted <= 0) return;
        FluidStack steam = s.takeFluid(STEAM_ID, accepted);
        s.h.assertTrue(steam != null && steam.getAmount() == accepted
                        && steam.isFluidEqual(GTMaterials.Steam.getFluid(1)),
                "The bank returned " + steam + " for " + accepted + " mB of steam");
        s.h.assertTrue(turbine.importFluids.fill(steam, FluidAction.EXECUTE) == accepted,
                "The real turbine rejected " + accepted + " mB of steam");
    }

    private static ItemStack obtain(CampaignStock s, String id, int count) {
        if (s.count(id) >= count) {
            ItemStack taken = s.take(id, count);
            s.h.assertTrue(taken != null && taken.getCount() == count,
                    "The bank returned " + taken + " for " + count + " x " + id);
            return taken;
        }
        return craft(s, id, count);
    }

    private static int count(SimpleTieredMachine machine, String id) {
        int total = 0;
        for (int slot = 0; slot < machine.exportItems.getSlots(); slot++) {
            ItemStack stack = machine.exportItems.getStackInSlot(slot);
            if (!stack.isEmpty() && id.equals(itemId(stack.getItem()))) total += stack.getCount();
        }
        return total;
    }

    private static void collect(CampaignStock s, SimpleTieredMachine machine, String id,
            int expected) {
        int total = 0;
        for (int slot = 0; slot < machine.exportItems.getSlots(); slot++) {
            ItemStack stack = machine.exportItems.getStackInSlot(slot);
            if (stack.isEmpty() || !id.equals(itemId(stack.getItem()))) continue;
            ItemStack extracted = machine.exportItems.extractItem(slot, stack.getCount(), false);
            if (!extracted.isEmpty()) {
                total += extracted.getCount();
                s.put(extracted);
            }
        }
        s.h.assertTrue(total == expected,
                "Expected " + expected + " x " + id + " from the real machine, drained " + total);
    }

    private static int fluidAmount(NotifiableFluidTank tank, String id) {
        int total = 0;
        for (int i = 0; i < tank.getTanks(); i++) {
            FluidStack stack = tank.getFluidInTank(i);
            if (!stack.isEmpty() && id.equals(fluidId(stack.getFluid()))) {
                total += stack.getAmount();
            }
        }
        return total;
    }

    private static String itemId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            throw new IllegalStateException("Empty item has no id");
        }
        return itemId(stack.getItem());
    }

    private static String itemId(Item item) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        if (key == null) throw new IllegalStateException("Unregistered item " + item);
        return key.toString();
    }

    private static String fluidId(Fluid fluid) {
        ResourceLocation key = ForgeRegistries.FLUIDS.getKey(fluid);
        if (key == null) throw new IllegalStateException("Unregistered fluid " + fluid);
        return key.toString();
    }
}
