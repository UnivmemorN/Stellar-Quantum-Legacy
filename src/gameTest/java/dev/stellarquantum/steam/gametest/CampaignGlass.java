package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.steam.SimpleSteamMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Supplies the campaign's glass tubes by running the live low-pressure steam alloy smelter.
 * Each dust is withdrawn from the steam-stage bank and each tube is transferred from the machine's
 * output. Steam is metered using the machine's applied recipe, with no unused final charge.
 */
public final class CampaignGlass {

    /** GTCEu's bronze (low pressure) single-block steam alloy smelter. */
    private static final String SMELTER_ID = "gtceu:lp_steam_alloy_smelter";
    private static final String STEAM_ID = "gtceu:steam";
    private static final String GLASS_TUBE_ID = "gtceu:glass_tube";
    /** GTM prefixes a recipe path with its recipe-type path. */
    private static final String GLASS_TUBE_RECIPE_PATH = "alloy_smelter/alloy_smelt_glass_tube";

    private static final BlockPos SMELTER_POS = new BlockPos(2, 3, 25);
    private static final int TUBE_TARGET = 128;
    private static final int DUST_PER_CHARGE = 64;
    private static final int DEADLINE_TICKS = 120_000;

    private CampaignGlass() {}

    static void append(GameTestSequence q, CampaignStock stock) {
        append(q, stock, TUBE_TARGET);
    }

    /**
     * Runs the real LP steam alloy smelter for exactly {@code tubeTarget} glass tubes. A small
     * target keeps the pressure-lab fixture from spending the circuit campaign's full 128-tube
     * batch when one physical tube is enough.
     */
    static void append(GameTestSequence q, CampaignStock stock, int tubeTarget) {
        int perCharge = Math.min(DUST_PER_CHARGE, tubeTarget);
        stock.h.assertTrue(tubeTarget > 0 && tubeTarget % perCharge == 0,
                "The glass stage needs a positive target divisible by at most " + DUST_PER_CHARGE
                        + " dust per charge, got " + tubeTarget);
        Stage[] stage = new Stage[1];
        q.thenExecute(() -> stage[0] = build(stock, tubeTarget, perCharge))
                .thenWaitUntil(() -> {
                    stage[0].tick();
                    stock.h.assertTrue(stage[0].done, "Waiting for the glass tubes");
                })
                .thenExecute(() -> stage[0].verifyFinal());
    }
    private static Stage build(CampaignStock stock, int tubeTarget, int perCharge) {
        GameTestHelper h = stock.h;
        // Tick zero: the ore-stage bank has glass dust ingredients and tools, never a finished tube.
        int preloaded = stock.count(GLASS_TUBE_ID);
        h.assertTrue(preloaded == 0,
                "The ore-stage bank must not initialise glass tubes, found " + preloaded);
        h.assertTrue(h.getBlockState(SMELTER_POS).isAir() && h.getBlockState(SMELTER_POS.above()).isAir(),
                "The glass stage needs empty space at " + SMELTER_POS + " and above it, found "
                        + h.getBlockState(SMELTER_POS) + " / " + h.getBlockState(SMELTER_POS.above()));

        nativeGlassTubeRecipe(h);

        // Craft and place the real bronze LP steam alloy smelter through the bank, not a copy.
        ItemStack machineStack = stock.make(SMELTER_ID, 1);
        h.assertTrue(machineStack != null && !machineStack.isEmpty() && machineStack.getCount() == 1,
                "CampaignStock.make(" + SMELTER_ID + ", 1) returned " + machineStack);
        ResourceLocation craftedId = ForgeRegistries.ITEMS.getKey(machineStack.getItem());
        h.assertTrue(craftedId != null && SMELTER_ID.equals(craftedId.toString()),
                "CampaignStock.make(" + SMELTER_ID + ", 1) returned the wrong item " + craftedId);
        h.assertTrue(machineStack.getItem() instanceof BlockItem,
                "The crafted LP steam alloy smelter must be a placeable block item");
        h.setBlock(SMELTER_POS, ((BlockItem) machineStack.getItem()).getBlock());
        machineStack.shrink(1);
        h.assertTrue(machineStack.isEmpty(), "Placing the real smelter must spend the crafted item");

        MetaMachine found = MetaMachine.getMachine(h.getLevel(), h.absolutePos(SMELTER_POS));
        h.assertTrue(found instanceof SimpleSteamMachine,
                "Expected the real LP steam alloy smelter at " + SMELTER_POS + ", found " + found);
        SimpleSteamMachine smelter = (SimpleSteamMachine) found;
        // The verified bootstrap fixture uses an upward vented/output face with air above it.
        smelter.setOutputFacing(Direction.UP);

        // A real, reusable ball casting mold. The prompt's SHAPE_MOLD_BALL is registered as
        // gtceu:ball_casting_mold; resolving the id from the live item avoids guessing the name.
        ItemStack mold = stock.make(itemId(h, GTItems.SHAPE_MOLD_BALL.asStack()), 1);
        h.assertTrue(mold != null && mold.getCount() == 1 && mold.is(GTItems.SHAPE_MOLD_BALL.get()),
                "CampaignStock.make must craft one reusable SHAPE_MOLD_BALL, found " + mold);
        h.assertTrue(smelter.importItems.insertItem(1, mold, false).isEmpty(),
                "The real smelter must accept the ball casting mold in its non-consumable input slot");

        // Real glass dust, made from glass, for the stock alloy_smelt_glass_tube recipe.
        ItemStack glassDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Glass);
        h.assertFalse(glassDust.isEmpty(),
                "GTM must register glass dust for its alloy_smelt_glass_tube recipe");
        String glassDustId = itemId(h, glassDust);
        ItemStack firstCharge = stock.make(glassDustId, perCharge);
        h.assertTrue(firstCharge != null && firstCharge.getCount() == perCharge &&
                        firstCharge.is(glassDust.getItem()),
                "CampaignStock.make must craft " + perCharge + " glass dust, found " + firstCharge);
        h.assertTrue(smelter.importItems.insertItem(0, firstCharge, false).isEmpty(),
                "The real smelter must accept the first " + perCharge + " glass dust");

        Stage stage = new Stage(h, stock, smelter, glassDust, glassDustId,
                smelter.steamTank.getTankCapacity(0), tubeTarget, perCharge);
        stage.drawSteam(stage.capacity);
        return stage;
    }

    private static GTRecipe nativeGlassTubeRecipe(GameTestHelper h) {
        var loaded = h.getLevel().getRecipeManager()
                .byKey(GTCEu.id(GLASS_TUBE_RECIPE_PATH)).orElse(null);
        h.assertTrue(loaded instanceof GTRecipe recipe &&
                        recipe.getType() == GTRecipeTypes.ALLOY_SMELTER_RECIPES &&
                        GLASS_TUBE_RECIPE_PATH.equals(recipe.getId().getPath()),
                "Missing GTM's native " + GLASS_TUBE_RECIPE_PATH + " alloy-smelter recipe, found " + loaded);
        return (GTRecipe) loaded;
    }

    private static String itemId(GameTestHelper h, ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        h.assertTrue(id != null, "Campaign glass stage received an unregistered item " + stack);
        return id.toString();
    }

    private static final class Stage {

        private final GameTestHelper h;
        private final CampaignStock stock;
        private final SimpleSteamMachine smelter;
        private final ItemStack glassDust;
        private final String glassDustId;
        private final int capacity;
        private final int tubeTarget;
        private final int perCharge;
        private final int dustChargesTarget;

        private int made;
        /** The first charge is already in the machine when the stage is built. */
        private int dustCharges = 1;
        private int perTubeSteam;
        private int withdrawnSteam;
        private int returnedSteam;
        private int ticks;
        private boolean done;

        private Stage(GameTestHelper h, CampaignStock stock, SimpleSteamMachine smelter,
                ItemStack glassDust, String glassDustId, int capacity, int tubeTarget, int perCharge) {
            this.h = h;
            this.stock = stock;
            this.smelter = smelter;
            this.glassDust = glassDust;
            this.glassDustId = glassDustId;
            this.capacity = capacity;
            this.tubeTarget = tubeTarget;
            this.perCharge = perCharge;
            this.dustChargesTarget = tubeTarget / perCharge;
            h.assertTrue(capacity > 0, "The real LP smelter must expose a positive steam tank, found " + capacity);
        }

        private void tick() {
            if (done) return;
            // The smelter is an already placed single block, so once its real recipe logic is
            // working there is no asynchronous multiblock formation to starve: this GameTestServer
            // tick may skip the test-only wall pause. The clock keeps the ordinary profile at the
            // production 20 TPS interval and only the isolated lab launches take the request.
            if (smelter.getRecipeLogic().isWorking()) {
                GameTestServerClock.allowFastCurrentTick(h.getLevel().getServer());
            }
            h.assertTrue(++ticks <= DEADLINE_TICKS,
                    "The glass stage exceeded " + DEADLINE_TICKS + " ticks: tubes=" + made
                            + ", steam=" + smelter.steamTank.getFluidInTank(0)
                            + ", status=" + smelter.getRecipeLogic().getStatus());

            // Drain every real output into the shared bank immediately, so the one-slot export
            // handler can never block the next recipe and no tube can be voided.
            ItemStack produced = smelter.exportItems.extractItem(0, 64, false);
            if (!produced.isEmpty()) {
                h.assertTrue(produced.is(GTItems.GLASS_TUBE.get()),
                        "The glass stage produced something other than a real glass tube: " + produced);
                int drained = produced.getCount();
                stock.put(produced);
                made += drained;
            }

            // Learn the exact cost of one tube before a completed single-tube stage can finish.
            // The machine has already run the real recipe, so the actual paid steam minus the
            // remaining tank is the measured cost. For the old 128-tube path this is the same
            // figure the recipe formula produced and the refill accounting below is unchanged.
            if (perTubeSteam == 0) {
                if (made == 0) return; // the first tube is paid for by the full initial tank charge
                GTRecipe applied = smelter.getRecipeLogic().getLastRecipe();
                h.assertTrue(applied != null &&
                                GLASS_TUBE_RECIPE_PATH.equals(applied.getId().getPath()),
                        "The smelter must run GTM's native " + GLASS_TUBE_RECIPE_PATH + " recipe, last was "
                                + applied);
                int remaining = smelter.steamTank.getFluidInTank(0).getAmount();
                perTubeSteam = withdrawnSteam - remaining;
                h.assertTrue(perTubeSteam > 0 && perTubeSteam <= capacity,
                        "One glass tube measured " + perTubeSteam + " mB, which cannot fit the real "
                                + capacity + " mB tank");
            }

            if (made >= tubeTarget) {
                finish();
                return;
            }

            // Top the consumable slot back up to one charge once the previous charge has been
            // eaten. The last charge is never topped up: its final recipe starts while the slot
            // is already empty and finishes the stage.
            if (dustCharges < dustChargesTarget && smelter.importItems.getStackInSlot(0).isEmpty()) {
                ItemStack charge = stock.make(glassDustId, perCharge);
                h.assertTrue(charge != null && charge.getCount() == perCharge &&
                                charge.is(glassDust.getItem()),
                        "CampaignStock.make must craft " + perCharge + " glass dust, found " + charge);
                h.assertTrue(smelter.importItems.insertItem(0, charge, false).isEmpty(),
                        "The real smelter must accept glass dust charge " + (dustCharges + 1));
                dustCharges++;
            }

            // Refill when the tank can no longer start another recipe. The draw is capped by the
            // real tank space and by what the remaining tubes still need, so accounting stays exact.
            int current = smelter.steamTank.getFluidInTank(0).getAmount();
            if (current < perTubeSteam) {
                long needed = (long) tubeTarget * perTubeSteam;
                int take = (int) Math.min((long) capacity - current,
                        needed - (withdrawnSteam - returnedSteam));
                if (take > 0) drawSteam(take);
            }
        }

        private void drawSteam(int amount) {
            h.assertTrue(amount > 0 && amount <= capacity,
                    "Refusing an impossible " + amount + " mB top-up for the real " + capacity + " mB tank");
            FluidStack steam = stock.takeFluid(STEAM_ID, amount);
            h.assertTrue(steam != null && !steam.isEmpty() && steam.getAmount() == amount,
                    "The shared bank returned " + steam + " for " + amount + " mB of steam");
            h.assertTrue(steam.isFluidEqual(GTMaterials.Steam.getFluid(1)),
                    "The shared bank returned a fluid that is not steam: " + steam);
            h.assertTrue(smelter.steamTank.fill(steam, FluidAction.EXECUTE) == amount,
                    "The real LP smelter tank rejected " + amount + " mB, found "
                            + smelter.steamTank.getFluidInTank(0));
            withdrawnSteam += amount;
        }

        private void finish() {
            done = true;
            h.assertTrue(made == tubeTarget,
                    "Expected " + tubeTarget + " real glass tubes, drained " + made);
            h.assertTrue(smelter.importItems.getStackInSlot(0).isEmpty(),
                    "All " + tubeTarget + " real glass dust must be consumed, found "
                            + smelter.importItems.getStackInSlot(0));
            ItemStack mold = smelter.importItems.extractItemInternal(1, 1, false);
            h.assertTrue(mold.getCount() == 1 && mold.is(GTItems.SHAPE_MOLD_BALL.get()),
                    "The reusable SHAPE_MOLD_BALL must survive all " + tubeTarget + " recipes, found " + mold);
            stock.put(mold);
            // A small target can be paid for by the initial tank charge and leave real steam
            // behind. The steam tank is an external IO.IN handler, so retrieve the surplus through
            // its internal drain path and return exactly that unused steam to the finite bank.
            FluidStack leftover = smelter.steamTank.drainInternal(Integer.MAX_VALUE,
                    FluidAction.EXECUTE);
            if (!leftover.isEmpty()) {
                returnedSteam = leftover.getAmount();
                stock.putFluid(leftover);
            }
            h.assertTrue(smelter.steamTank.getFluidInTank(0).isEmpty(),
                    "The metered steam must be spent or returned exactly, found "
                            + smelter.steamTank.getFluidInTank(0));
            int netSteam = withdrawnSteam - returnedSteam;
            h.assertTrue(netSteam == perTubeSteam * tubeTarget,
                    "Expected " + (perTubeSteam * tubeTarget) + " mB of real steam net, measured "
                            + netSteam + " (withdrawn " + withdrawnSteam + ", returned "
                            + returnedSteam + ")");
            h.assertTrue(h.getBlockState(SMELTER_POS).is(GTMachines.STEAM_ALLOY_SMELTER.left().getBlock()),
                    "The spent LP steam alloy smelter must remain the real machine in the world");
        }

        private void verifyFinal() {
            h.assertTrue(done && made == tubeTarget,
                    "The glass stage must have produced exactly " + tubeTarget + " tubes, got " + made);
            int stored = stock.count(GLASS_TUBE_ID);
            h.assertTrue(stored == tubeTarget,
                    "The shared bank must hold the " + tubeTarget + " physically produced glass tubes, found "
                            + stored);
            int netSteam = withdrawnSteam - returnedSteam;
            h.assertTrue(netSteam == perTubeSteam * tubeTarget,
                    "The glass bank must have paid exactly " + (perTubeSteam * tubeTarget)
                            + " mB of steam, measured " + netSteam + " (withdrawn "
                            + withdrawnSteam + ", returned " + returnedSteam + ")");
            int molds = stock.count(itemId(h, GTItems.SHAPE_MOLD_BALL.asStack()));
            h.assertTrue(molds >= 1,
                    "The reusable SHAPE_MOLD_BALL must be back in the shared bank, found " + molds);
            GTCEu.LOGGER.info("CampaignGlass produced {} real glass tubes at {} mB steam each "
                            + "({} mB net, {} mB withdrawn, {} mB returned) on the LP steam alloy "
                            + "smelter at {}, leaving it in the world",
                    made, perTubeSteam, netSteam, withdrawnSteam, returnedSteam, SMELTER_POS);
        }
    }
}
