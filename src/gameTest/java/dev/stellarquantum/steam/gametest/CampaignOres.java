package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Ore stage of the single circuit campaign: exactly one real arsenic and one real gallium dust,
 * earned from natural ore in two real LV machines, each powered directly by its own real LV steam
 * turbine. The realgar centrifuge runs GTM's native realgar decomposition; the sphalerite
 * electrolyzer runs GTM's native {@code electrolyzer/sphalerite_electrolysis} (2 dust -> 1 zinc,
 * 1 sulfur and a 7.5% gallium) until the first gallium is credited. GTM 7.5.3's
 * {@code ChanceLogic.OR} cache starts in [0, 9999] and grows by 375 for each failed batch, so one
 * sequential LV electrolyzer is guaranteed to produce the first gallium by batch 26; this stage
 * spends at most a 32-batch / 64-dust working buffer. Its six output slots guarantee the chanced
 * gallium cannot be voided. Each turbine is primed with one 640 mB native steam-turbine burn and
 * afterwards refilled only with the steam it actually consumed. Neither product is ever injected,
 * and steam comes only from the campaign ledger.
 */
public final class CampaignOres {

    private static final String REALGAR_DUST = "gtceu:realgar_dust", SPHALERITE_DUST = "gtceu:sphalerite_dust",
            ARSENIC_DUST = "gtceu:arsenic_dust", SULFUR_DUST = "gtceu:sulfur_dust",
            GALLIUM_DUST = "gtceu:gallium_dust", ZINC_DUST = "gtceu:zinc_dust", STEAM = "gtceu:steam";
    private static final String LV_CENTRIFUGE = "gtceu:lv_centrifuge", LV_ELECTROLYZER = "gtceu:lv_electrolyzer",
            LV_STEAM_TURBINE = "gtceu:lv_steam_turbine";
    private static final int REALGAR_PER_BATCH = 2, SPHALERITE_PER_BATCH = 2,
            MAX_SPHALERITE_BATCHES = 32,
            MAX_SPHALERITE_DUST = MAX_SPHALERITE_BATCHES * SPHALERITE_PER_BATCH,
            DEADLINE_TICKS = 9_000,
            STEAM_PRIME_MB = 640; // one native steam-turbine fuel batch (640 mB / 10 ticks)

    // Disjoint ore zone: x=10..23, z=40..53. Each turbine is north of its controller and faces it.
    private static final BlockPos CENTRIFUGE_POS = new BlockPos(11, 3, 42);
    private static final BlockPos CENTRIFUGE_TURBINE_POS = new BlockPos(11, 3, 43);
    private static final BlockPos ELECTROLYZER_POS = new BlockPos(20, 3, 50);
    private static final BlockPos ELECTROLYZER_TURBINE_POS = new BlockPos(20, 3, 51);
    private static final Direction ENERGY_FACE = Direction.NORTH;

    private CampaignOres() {}

    public static void append(GameTestSequence q, CampaignStock s) {
        Stage[] stage = new Stage[1];
        q.thenExecute(() -> stage[0] = Stage.build(s))
                .thenWaitUntil(() -> stage[0].pump())
                .thenExecute(() -> stage[0].verifyFinal());
    }

    private static final class Stage {

        private final CampaignStock s;
        private final GameTestHelper h;
        private final Rig centrifuge, electrolyzer;
        private final ItemStack realgar;
        private final int sphaleriteAtStart, sphaleriteBatchLimit;
        private final long stageStartGameTime;
        private int ticks, batches, zincEarned, sulfurEarned;
        private int centrifugeSteam = -1, electrolyzerSteam = -1;
        private long firstSphaleriteGameTime = Long.MIN_VALUE, galliumGameTime = Long.MIN_VALUE;
        private int galliumBatch;
        private boolean realgarLoaded, arsenicDone, galliumDone;

        private Stage(CampaignStock s, Rig centrifuge, Rig electrolyzer, ItemStack realgar) {
            this.s = s; this.h = s.h; this.centrifuge = centrifuge; this.electrolyzer = electrolyzer;
            this.realgar = realgar; this.sphaleriteAtStart = s.count(SPHALERITE_DUST);
            this.sphaleriteBatchLimit = Math.min(MAX_SPHALERITE_BATCHES,
                    Math.min(sphaleriteAtStart, MAX_SPHALERITE_DUST) / SPHALERITE_PER_BATCH);
            this.stageStartGameTime = s.h.getLevel().getGameTime();
        }
        private static Stage build(CampaignStock s) {
            GameTestHelper h = s.h;
            h.assertTrue(s.count(GALLIUM_DUST) == 0, "Gallium must be earned, not injected, found "
                    + s.count(GALLIUM_DUST));
            h.assertTrue(s.count(ARSENIC_DUST) == 0, "Arsenic must be earned, not injected, found "
                    + s.count(ARSENIC_DUST));
            h.assertTrue(s.count(SPHALERITE_DUST) >= SPHALERITE_PER_BATCH, "The bank must hold at least "
                    + SPHALERITE_PER_BATCH + " natural sphalerite dust, found "
                    + s.count(SPHALERITE_DUST));
            assertNativeSphaleriteRecipe(h);

            Rig centrifuge = rig(s, CENTRIFUGE_POS, CENTRIFUGE_TURBINE_POS, LV_CENTRIFUGE);
            Rig electrolyzer = rig(s, ELECTROLYZER_POS, ELECTROLYZER_TURBINE_POS, LV_ELECTROLYZER);
            h.assertTrue(centrifuge.machine.energyContainer.getInputVoltage() == 32
                            && electrolyzer.machine.energyContainer.getInputVoltage() == 32
                            && centrifuge.turbine.energyContainer.getOutputVoltage() == 32
                            && electrolyzer.turbine.energyContainer.getOutputVoltage() == 32,
                    "Both rigs must run at real LV 32 V");
            h.assertTrue(centrifuge.machine.exportItems.getSlots() >= 2,
                    "The LV centrifuge needs two item output slots, found "
                            + centrifuge.machine.exportItems.getSlots());
            h.assertTrue(electrolyzer.machine.exportItems.getSlots() >= 3,
                    "The LV electrolyzer needs three item output slots for zinc, sulfur and the "
                            + "chanced gallium, found " + electrolyzer.machine.exportItems.getSlots());
            return new Stage(s, centrifuge, electrolyzer, realgar(s));
        }

        /** One physical tick. Waiting is transient; permanent faults throw {@link IllegalStateException}. */
        private void pump() {
            if (galliumDone) return;
            if (++ticks > DEADLINE_TICKS) {
                throw new IllegalStateException("The ore stage exceeded " + DEADLINE_TICKS
                        + " active ticks: gameTime=" + h.getLevel().getGameTime() + ", batches="
                        + batches + "/" + sphaleriteBatchLimit + ", arsenic=" + arsenicDone
                        + ", steam=" + centrifugeSteam + "/" + electrolyzerSteam
                        + ", centrifuge=" + centrifuge.machine.getRecipeLogic().getStatus()
                        + ", electrolyzer=" + electrolyzer.machine.getRecipeLogic().getStatus());
            }
            centrifugeSteam = refill(s, centrifuge.turbine, centrifugeSteam);
            electrolyzerSteam = refill(s, electrolyzer.turbine, electrolyzerSteam);
            if (arsenicDone) pumpSphalerite();
            else pumpRealgar();
            if (!galliumDone) {
                throw new GameTestAssertException("Waiting for the realgar centrifuge's arsenic and the "
                        + "sphalerite electrolyzer's gallium; sphalerite batches=" + batches + "/"
                        + sphaleriteBatchLimit);
            }
        }

        private void pumpRealgar() {
            int arsenic = drain(s, centrifuge.machine, ARSENIC_DUST);
            if (arsenic == 0) {
                if (!realgarLoaded) {
                    require(centrifuge.machine.importItems.insertItem(0, realgar, false).isEmpty(),
                            "The LV centrifuge rejected the realgar dust");
                    realgarLoaded = true;
                }
                return;
            }
            GTRecipe applied = centrifuge.machine.getRecipeLogic().getLastRecipe();
            String path = applied == null ? "" : applied.getId().getPath();
            require(applied != null && applied.getInputEUt().getTotalEU() == 30
                    && path.contains("decomposition_centrifuging") && path.contains("realgar"),
                    "The LV centrifuge must run GTM's native realgar decomposition at 30 EU/t, last "
                            + "recipe was " + applied);
            require(arsenic == 1, "The realgar centrifuge must credit exactly one arsenic, credited " + arsenic);
            int sulfur = drain(s, centrifuge.machine, SULFUR_DUST);
            require(sulfur == 1, "The realgar batch must drain exactly one sulfur, drained " + sulfur);
            sulfurEarned += sulfur;
            arsenicDone = true;
        }

        private void pumpSphalerite() {
            int gallium = drain(s, electrolyzer.machine, GALLIUM_DUST);
            if (gallium > 0) {
                zincEarned += drain(s, electrolyzer.machine, ZINC_DUST);
                sulfurEarned += drain(s, electrolyzer.machine, SULFUR_DUST);
                require(gallium == 1, "The electrolyzer must credit exactly one gallium, credited " + gallium);
                galliumGameTime = h.getLevel().getGameTime();
                galliumBatch = batches;
                logFirstGallium();
                galliumDone = true;
                return;
            }
            // Drain the deterministic coproducts every tick so the six-slot handler never backs up.
            zincEarned += drain(s, electrolyzer.machine, ZINC_DUST);
            sulfurEarned += drain(s, electrolyzer.machine, SULFUR_DUST);
            var logic = electrolyzer.machine.getRecipeLogic();
            GTRecipe applied = logic.getLastRecipe();
            require(applied == null || "electrolyzer/sphalerite_electrolysis".equals(applied.getId().getPath()),
                    "The LV electrolyzer must run GTM's native sphalerite_electrolysis, last recipe was " + applied);
            if (logic.isWorking() || !electrolyzer.machine.importItems.getStackInSlot(0).isEmpty()) return;
            require(batches < sphaleriteBatchLimit, "All " + sphaleriteBatchLimit
                    + " sphalerite batches (" + sphaleriteBatchLimit * SPHALERITE_PER_BATCH
                    + " dust) from " + sphaleriteAtStart + " naturally banked dust were electrolyzed "
                    + "without gallium; GTM 7.5.3 ChanceLogic.OR guarantees the first gallium by "
                    + "batch 26, so refusing to inject it");
            ItemStack sphalerite = s.take(SPHALERITE_DUST, SPHALERITE_PER_BATCH);
            require(sphalerite != null && sphalerite.getCount() == SPHALERITE_PER_BATCH
                    && SPHALERITE_DUST.equals(itemId(sphalerite.getItem())),
                    "The bank must supply " + SPHALERITE_PER_BATCH + " natural sphalerite dust, found "
                            + sphalerite);
            require(electrolyzer.machine.importItems.insertItem(0, sphalerite, false).isEmpty(),
                    "The LV electrolyzer rejected the sphalerite dust");
            if (firstSphaleriteGameTime == Long.MIN_VALUE) {
                firstSphaleriteGameTime = h.getLevel().getGameTime();
            }
            batches++;
        }

        /**
         * Records the native game-tick latency of the first real gallium from the ore stage start and
         * from the first sphalerite input; the latter is retained even when it is trivially close.
         */
        private void logFirstGallium() {
            long fromStage = galliumGameTime - stageStartGameTime;
            String fromFirst = firstSphaleriteGameTime == Long.MIN_VALUE ? ""
                    : " and " + (galliumGameTime - firstSphaleriteGameTime)
                            + " game ticks from the first sphalerite input";
            GTCEu.LOGGER.info("CampaignOres delivered the first real gallium on sphalerite batch {} "
                            + "({} dust) after {} game ticks from the ore stage start{}; zinc={}, sulfur={}",
                    galliumBatch, galliumBatch * SPHALERITE_PER_BATCH, fromStage, fromFirst,
                    zincEarned, sulfurEarned);
        }

        private void verifyFinal() {
            h.assertTrue(galliumDone && arsenicDone, "The ore stage did not finish");
            h.assertTrue(batches <= sphaleriteBatchLimit, "The ore stage used " + batches
                    + " sphalerite batches, above its " + sphaleriteBatchLimit + "-batch cap");
            h.assertTrue(galliumBatch == batches && galliumBatch > 0,
                    "The first gallium must be credited on the last sphalerite batch, gallium batch="
                            + galliumBatch + ", batches=" + batches);
            h.assertTrue(s.count(ARSENIC_DUST) == 1,
                    "The bank must hold exactly one earned arsenic dust, found " + s.count(ARSENIC_DUST));
            h.assertTrue(s.count(GALLIUM_DUST) == 1, "The bank must hold exactly one earned gallium dust "
                    + "for the industry mixer, found " + s.count(GALLIUM_DUST));
            h.assertTrue(zincEarned == batches, "Each sphalerite batch must drain one zinc coproduct, found "
                    + zincEarned + " for " + batches + " batches");
            h.assertTrue(sulfurEarned == batches + 1, "The realgar batch and every sphalerite batch must "
                    + "drain one sulfur, found " + sulfurEarned + " for " + batches + " batches");
            h.assertTrue(sphaleriteAtStart - s.count(SPHALERITE_DUST) == batches * SPHALERITE_PER_BATCH,
                    "The sphalerite ledger must close: start=" + sphaleriteAtStart + ", left="
                            + s.count(SPHALERITE_DUST) + ", batches=" + batches);
            long elapsed = h.getLevel().getGameTime() - stageStartGameTime;
            GTCEu.LOGGER.info("CampaignOres banked one real arsenic and one real gallium from one realgar "
                            + "batch and {} sphalerite batches ({} dust, cap {} dust) in {} game ticks in "
                            + "real LV machines", batches, batches * SPHALERITE_PER_BATCH,
                    sphaleriteBatchLimit * SPHALERITE_PER_BATCH, elapsed);
        }
    }

    private record Rig(SimpleGeneratorMachine turbine, SimpleTieredMachine machine) {}

    private static Rig rig(CampaignStock s, BlockPos machinePos, BlockPos turbinePos, String machineId) {
        SimpleTieredMachine machine = place(s, machinePos, machineId, SimpleTieredMachine.class);
        SimpleGeneratorMachine turbine = place(s, turbinePos, LV_STEAM_TURBINE, SimpleGeneratorMachine.class);
        turbine.setFrontFacing(ENERGY_FACE);
        s.h.assertTrue(turbine.getFrontFacing() == ENERGY_FACE
                        && turbine.getPos().relative(ENERGY_FACE).equals(machine.getPos()),
                "The LV steam turbine at " + turbine.getPos() + " must sit directly on the " + ENERGY_FACE
                        + " energy face of " + machine.getPos());
        s.h.assertTrue(turbine.energyContainer.outputsEnergy(ENERGY_FACE)
                        && machine.energyContainer.inputsEnergy(ENERGY_FACE.getOpposite()),
                "The turbine and processor must exchange GTM energy directly on " + ENERGY_FACE);
        return new Rig(turbine, machine);
    }

    private static <T extends MetaMachine> T place(CampaignStock s, BlockPos pos, String id, Class<T> type) {
        s.h.assertTrue(s.h.getBlockState(pos).isAir(), "The ore stage zone must be empty at " + pos);
        ItemStack stack = s.make(id, 1);
        Block block = Block.byItem(stack.getItem());
        s.h.assertTrue(block != Blocks.AIR, "Crafted " + id + " has no placeable block form");
        s.h.setBlock(pos, block);
        MetaMachine machine = MetaMachine.getMachine(s.h.getLevel(), s.h.absolutePos(pos));
        s.h.assertTrue(type.isInstance(machine), id + " must place a " + type.getSimpleName() + ", found "
                + machine);
        return type.cast(machine);
    }

    private static void assertNativeSphaleriteRecipe(GameTestHelper h) {
        var loaded = h.getLevel().getRecipeManager()
                .byKey(GTCEu.id("electrolyzer/sphalerite_electrolysis")).orElse(null);
        h.assertTrue(loaded instanceof GTRecipe recipe && recipe.getType() == GTRecipeTypes.ELECTROLYZER_RECIPES
                        && recipe.duration == 200 && recipe.getInputEUt().getTotalEU() == 30,
                "Missing GTM's native electrolyzer/sphalerite_electrolysis recipe (200 ticks, 30 EU/t), "
                        + "found " + loaded);
    }

    /** Sources exactly one realgar batch, using banked dust or the loaded hand-mortar route. */
    private static ItemStack realgar(CampaignStock s) {
        ItemStack stack = s.count(REALGAR_DUST) >= REALGAR_PER_BATCH
                ? s.take(REALGAR_DUST, REALGAR_PER_BATCH)
                : s.make(REALGAR_DUST, REALGAR_PER_BATCH);
        s.h.assertTrue(stack != null && stack.getCount() == REALGAR_PER_BATCH
                        && REALGAR_DUST.equals(itemId(stack.getItem())),
                "The bank must supply " + REALGAR_PER_BATCH + " natural realgar dust, found " + stack);
        return stack;
    }

    private static int drain(CampaignStock s, SimpleTieredMachine machine, String id) {
        int total = 0;
        for (int slot = 0; slot < machine.exportItems.getSlots(); slot++) {
            ItemStack stack = machine.exportItems.getStackInSlot(slot);
            if (stack.isEmpty() || !id.equals(itemId(stack.getItem()))) continue;
            ItemStack extracted = machine.exportItems.extractItem(slot, stack.getCount(), false);
            if (!extracted.isEmpty()) {
                s.put(extracted);
                total += extracted.getCount();
            }
        }
        return total;
    }

    /**
     * Primes a real turbine with one native steam-turbine fuel batch, then replaces only the steam it
     * actually burned since the previous tick. The ledger is never asked for the whole 16,000 mB tank.
     */
    private static int refill(CampaignStock s, SimpleGeneratorMachine turbine, int lastLevel) {
        int capacity = turbine.importFluids.getTankCapacity(0);
        require(capacity > 0, "The real steam turbine must expose a positive tank");
        int current = turbine.importFluids.getFluidInTank(0).getAmount();
        int request = lastLevel < 0
                ? Math.min(capacity - current, STEAM_PRIME_MB)
                : Math.min(capacity - current, Math.max(0, lastLevel - current));
        if (request > 0) {
            FluidStack steam = s.takeFluid(STEAM, request);
            require(steam != null && steam.getAmount() == request
                            && turbine.importFluids.fill(steam, FluidAction.EXECUTE) == request,
                    "The real steam turbine rejected " + request + " mB of ledger steam, found "
                            + turbine.importFluids.getFluidInTank(0));
        }
        return turbine.importFluids.getFluidInTank(0).getAmount();
    }

    /** Permanently fails the stage instead of pretending the condition is a transient wait. */
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static String itemId(Item item) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        return key == null ? "" : key.toString();
    }
}
