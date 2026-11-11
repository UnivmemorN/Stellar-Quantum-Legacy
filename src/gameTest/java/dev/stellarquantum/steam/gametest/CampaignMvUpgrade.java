package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

/** Try the retired wood-and-glue recipe in the campaign's paid LV assembler with its first earned MV circuit. */
public final class CampaignMvUpgrade {
    private static final BlockPos ASSEMBLER = new BlockPos(56, 3, 49);
    private static final BlockPos TURBINE = new BlockPos(56, 3, 48);
    private static final long PRECHARGE_EU = 60L * 30L;

    private CampaignMvUpgrade() {}

    static void assertAssemblerStillRejectsWood(GameTestSequence sequence, CampaignStock stock) {
        Probe[] probe = new Probe[1];
        CampaignPhenolicSupport.Steps steps = new CampaignPhenolicSupport.Steps(sequence, stock.h);
        steps.exec(() -> probe[0] = new Probe(stock));
        steps.waitFor("the existing LV assembler to charge from the steam turbine", () -> probe[0].charge());
        steps.exec(() -> probe[0].insertInputs());
        sequence.thenIdle(120);
        steps.exec(() -> probe[0].finish());
    }

    private static final class Probe {
        private final CampaignStock stock;
        private final GameTestHelper h;
        private final SimpleTieredMachine assembler;
        private final SimpleGeneratorMachine turbine;
        private final int woodBefore, glueBefore, boardsBefore, steamBefore;
        private int steamDrawn, turbineLevel = -1;
        private long energyAtLoad;

        Probe(CampaignStock stock) {
            this.stock = stock;
            this.h = stock.h;
            assembler = CampaignPhenolicSupport.machine(h, ASSEMBLER, SimpleTieredMachine.class, "existing LV assembler");
            turbine = CampaignPhenolicSupport.machine(h, TURBINE, SimpleGeneratorMachine.class, "existing LV turbine");
            h.assertTrue(assembler.energyContainer.getInputVoltage() == 32 && turbine.energyContainer.getOutputVoltage() == 32,
                    "Expected the 32 V assembler and steam turbine from the campaign");
            CampaignPhenolicSupport.aim(stock, turbine, assembler, Direction.SOUTH, "LV assembler");
            for (int i = 0; i < assembler.importItems.getSlots(); i++) {
                h.assertTrue(assembler.importItems.getStackInSlot(i).isEmpty(), "Unexpected starting input in slot " + i);
            }
            h.assertTrue(assembler.getCircuitInventory().getStackInSlot(0).isEmpty(), "Expected an empty program slot");
            h.assertTrue(CampaignPhenolicSupport.fluidAmount(assembler.importFluids, CampaignPhenolicSupport.glueId()) == 0,
                    "Expected an empty glue input");
            h.assertTrue(stock.count(CampaignPhenolicSupport.mvCircuitId()) == 1, "Expected the first earned MV circuit");
            woodBefore = stock.count(CampaignPhenolicSupport.woodDustId());
            glueBefore = stock.fluidCount(CampaignPhenolicSupport.glueId());
            boardsBefore = stock.count(CampaignPhenolicSupport.phenolicBoardId());
            steamBefore = stock.fluidCount(CampaignPhenolicSupport.STEAM);
        }

        void charge() {
            steamDrawn += CampaignPhenolicSupport.refill(stock, turbine, turbineLevel);
            turbineLevel = turbine.importFluids.getFluidInTank(0).getAmount();
            if (assembler.energyContainer.getEnergyStored() < PRECHARGE_EU) {
                throw new GameTestAssertException("Waiting for " + PRECHARGE_EU + " EU from the steam turbine");
            }
        }

        void insertInputs() {
            ItemStack wood = stock.take(CampaignPhenolicSupport.woodDustId(), 1);
            ItemStack mv = stock.take(CampaignPhenolicSupport.mvCircuitId(), 1);
            FluidStack glue = stock.takeFluid(CampaignPhenolicSupport.glueId(), 50);
            h.assertTrue(wood.is(CampaignPhenolicSupport.woodDustItem()) && wood.getCount() == 1 &&
                            mv.is(CampaignPhenolicSupport.mvCircuitItem()) && mv.getCount() == 1 &&
                            glue.isFluidEqual(GTMaterials.Glue.getFluid(1)) && glue.getAmount() == 50,
                    "The campaign must supply its own first MV circuit, one wood dust and 50 mB glue");
            h.assertTrue(assembler.importItems.insertItem(0, wood, false).isEmpty() &&
                            assembler.importItems.insertItem(1, mv, false).isEmpty() &&
                            assembler.importFluids.fill(glue, FluidAction.EXECUTE) == 50, "Assembler rejected control inputs");
            energyAtLoad = assembler.energyContainer.getEnergyStored();
            assertStillIdle();
        }

        void assertStillIdle() {
            h.assertTrue(!assembler.getRecipeLogic().isWorking() && assembler.getRecipeLogic().getProgress() == 0,
                    "Wood, glue and an MV circuit must leave the LV assembler idle");
            ItemStack wood = assembler.importItems.getStackInSlot(0);
            ItemStack circuit = assembler.importItems.getStackInSlot(1);
            h.assertTrue(wood.is(CampaignPhenolicSupport.woodDustItem()) && wood.getCount() == 1 &&
                            circuit.is(CampaignPhenolicSupport.mvCircuitItem()) && circuit.getCount() == 1 &&
                            CampaignPhenolicSupport.fluidAmount(assembler.importFluids, CampaignPhenolicSupport.glueId()) == 50,
                    "One wood dust, 50 mB glue and the earned MV circuit must stay in the real inputs");
            h.assertTrue(CampaignPhenolicSupport.itemAmount(assembler, CampaignPhenolicSupport.phenolicBoardId()) == 0,
                    "The LV assembler must never output a blank phenolic board");
        }

        void finish() {
            assertStillIdle();
            h.assertTrue(CampaignPhenolicSupport.machine(h, ASSEMBLER, SimpleTieredMachine.class, "existing LV assembler") == assembler,
                    "The negative probe must reuse the same paid LV assembler");
            h.assertTrue(assembler.energyContainer.getEnergyStored() >= energyAtLoad && energyAtLoad >= PRECHARGE_EU,
                    "The powered probe must retain sufficient EU for the formerly registered batch");
            stock.put(assembler.importItems.extractItemInternal(0, 1, false));
            stock.put(assembler.importItems.extractItemInternal(1, 1, false));
            stock.putFluid(assembler.importFluids.drainInternal(GTMaterials.Glue.getFluid(50), FluidAction.EXECUTE));
            h.assertTrue(stock.count(CampaignPhenolicSupport.mvCircuitId()) == 1 &&
                            stock.count(CampaignPhenolicSupport.woodDustId()) == woodBefore &&
                            stock.fluidCount(CampaignPhenolicSupport.glueId()) == glueBefore &&
                            stock.count(CampaignPhenolicSupport.phenolicBoardId()) == boardsBefore &&
                            stock.fluidCount(CampaignPhenolicSupport.STEAM) == steamBefore - steamDrawn,
                    "The bank must recover its original MV circuit, wood and glue, with no extra board");
            GTCEu.LOGGER.info("Post-MV LV assembler stayed idle for 120 ticks with {} EU at load. " +
                    "Recovered the earned MV circuit, one wood dust and 50 mB glue, with zero boards.", energyAtLoad);
        }
    }
}
