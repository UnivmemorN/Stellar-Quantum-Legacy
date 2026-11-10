package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.machines.GTMultiMachines;
import dev.stellarquantum.steam.BronzePressureMachines;
import dev.stellarquantum.steam.BronzePressureRecipes;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.PhenolicTrial;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

@GameTestHolder("stellar_quantum_circuit_lab")
@PrefixGameTestTemplate(false)
public final class CircuitCampaignGameTest {
    // The circuit replacement and the bronze pressure line are permanent product features; the
    // phenolic line is the one remaining opt-in switch (PhenolicTrial.PROPERTY).

    /** Registered ids of pressure, dry-distillation and MV electric goods no earlier stage may seed. */
    private static final List<String> ABSENT_STAGE_ITEM_IDS = List.of(
            "minecraft:diamond",
            "gtceu:silver_dust",
            "gtceu:mv_machine_hull", "gtceu:mv_electric_motor", "gtceu:mv_electric_pump",
            "gtceu:mv_electric_piston", "gtceu:mv_conveyor_module", "gtceu:mv_robot_arm",
            "gtceu:mv_emitter", "gtceu:mv_sensor");

    /**
     * Production-contract fluids the campaign must earn. They are resolved by registry id so the
     * optional phenolic chain participates only when its materials are actually registered, and the
     * bank is never seeded with them.
     */
    private static final List<String> ABSENT_STAGE_FLUID_IDS = List.of(
            "gtceu:methanol", "gtceu:formaldehyde",
            "stellar_quantum_steam:raw_coal_tar", "stellar_quantum_steam:phenolic_resin");

    /**
     * The original 800,000-tick budget already covers 240 of the old 1,230-tick resin batches.
     * Each replacement batch now coagulates for 200 + 400 ticks and centrifuges four whey
     * inputs at 75 ticks each in place of its old 150-tick resin centrifugation. The grinder
     * runs beside the whey centrifuge, and the ingot and plate smelting steps are unchanged.
     */
    private static final int OLD_BATCH_TICKS = 1_230;
    private static final int EXTRA_COAGULATION_TICKS = 200 + 400 + 4 * 75 - 150;
    private static final int TIMEOUT_TICKS = 800_000
            + CampaignSteam.PHENOLIC_EXTRA_BATCHES * OLD_BATCH_TICKS
            + (CampaignSteam.BATCHES + CampaignSteam.PHENOLIC_EXTRA_BATCHES) * EXTRA_COAGULATION_TICKS;

    private CircuitCampaignGameTest() {}

    @GameTest(template = "circuit_workshop", timeoutTicks = TIMEOUT_TICKS)
    public static void theCampaignProducesExactlyOneGoodElectronicCircuit(GameTestHelper h) {
        boolean phenolic = PhenolicTrial.enabled();
        assertPermanentRecipeEpoch(h);
        CampaignStock s = new CampaignStock(h);
        s.provisionSteamSupplies();
        var q = h.startSequence();
        q.thenExecute(() -> {
            // Nothing from the production contract is pre-seeded: no completed boards, no vacuum
            // tube components, no earned MV circuit catalyst and no machine controller.
            List<Item> forbidden = new ArrayList<>(List.of(
                    ThermalMachines.LV_HEAT_INPUT_HATCH.asStack().getItem(),
                    ThermalMachines.HEAT_INPUT_HATCH[GTValues.MV].asStack().getItem(),
                    GTMachines.ITEM_IMPORT_BUS[GTValues.ULV].asStack().getItem(),
                    GTMachines.ITEM_EXPORT_BUS[GTValues.ULV].asStack().getItem(),
                    GTMachines.FLUID_IMPORT_HATCH[GTValues.ULV].asStack().getItem(),
                    GTMachines.FLUID_EXPORT_HATCH[GTValues.ULV].asStack().getItem(),
                    GTMachines.STEAM_TURBINE[GTValues.LV].asStack().getItem(),
                    GTMachines.GAS_TURBINE[GTValues.LV].asStack().getItem(),
                    GTMultiMachines.ELECTRIC_BLAST_FURNACE.asStack().getItem(),
                    GTItems.GLASS_TUBE.get(), GTItems.VACUUM_TUBE.get(),
                    GTItems.ELECTRONIC_CIRCUIT_LV.get(), GTItems.ELECTRONIC_CIRCUIT_MV.get(),
                    GTItems.INTEGRATED_CIRCUIT_LV.get(), GTItems.INTEGRATED_CIRCUIT_MV.get(),
                    GTItems.INTEGRATED_CIRCUIT_HV.get(),
                    GTItems.RESISTOR.get(), GTItems.DIODE.get(), GTItems.TRANSISTOR.get(),
                    GTItems.CAPACITOR.get(), GTItems.INDUCTOR.get(),
                    GTItems.COATED_BOARD.get(), GTItems.PHENOLIC_BOARD.get(),
                    GTItems.BASIC_CIRCUIT_BOARD.get(), GTItems.GOOD_CIRCUIT_BOARD.get()));
            for (var controller : ThermalMachines.CONTROLLERS) forbidden.add(controller.asStack().getItem());
            forbidden.add(BronzePressureMachines.BRONZE_STEAM_EJECTOR.asStack().getItem());
            forbidden.add(BronzePressureMachines.BRONZE_VACUUM_CHAMBER.asStack().getItem());
            forbidden.add(BronzePressureMachines.BRONZE_PRESSURE_PIPE.asStack().getItem());
            forbidden.add(SteamItems.VACUUM_TUBE_COMPONENTS.asStack().getItem());
            forbidden.add(SteamItems.IMPREGNATED_SUBSTRATE.asStack().getItem());
            for (Item item : forbidden) {
                String id = optionalItemId(item);
                if (id != null) h.assertTrue(s.count(id) == 0, "The starting bank must not contain " + id);
            }
            for (String id : ABSENT_STAGE_ITEM_IDS) assertItemAbsent(s, id);
            assertAbsent(s, TagPrefix.gem, GTMaterials.Coke);
            assertAbsent(s, TagPrefix.dust, GTMaterials.Coke);
            assertAbsent(s, TagPrefix.dust, GTMaterials.Gallium, GTMaterials.Arsenic,
                    GTMaterials.GalliumArsenide);
            assertAbsent(s, TagPrefix.dustSmall, GTMaterials.Gallium, GTMaterials.Arsenic,
                    GTMaterials.GalliumArsenide);
            assertAbsent(s, TagPrefix.ingot, GTMaterials.Aluminium);
            assertAbsent(s, TagPrefix.nugget, GTMaterials.Aluminium);
            assertAbsent(s, TagPrefix.plate, GTMaterials.Aluminium);
            assertAbsent(s, TagPrefix.dust, GTMaterials.Aluminium);
            assertAbsent(s, TagPrefix.ingot, GTMaterials.Rubber);
            assertAbsent(s, TagPrefix.dust, GTMaterials.Rubber);
            assertAbsent(s, TagPrefix.plate, GTMaterials.Rubber);
            assertAbsent(s, TagPrefix.ring, GTMaterials.Rubber);
            assertAbsent(s, TagPrefix.foil, GTMaterials.Rubber);
            assertAbsent(s, TagPrefix.cableGtSingle, GTMaterials.Tin, GTMaterials.Copper);
            assertFluidAbsent(s, GTMaterials.Glue, GTMaterials.SeedOil, GTMaterials.Rubber,
                    GTMaterials.TinAlloy, GTMaterials.Glass, GTMaterials.Aluminium,
                    GTMaterials.CoalTar, GTMaterials.Creosote, GTMaterials.CoalGas,
                    CoalChemistryMaterials.RAW_COAL_GAS, CoalChemistryMaterials.CALCIMINE,
                    CoalChemistryMaterials.SULFURIC_WASTE_FLUID, CoalChemistryMaterials.ASPHALT);
            for (String id : ABSENT_STAGE_FLUID_IDS) assertFluidIdAbsent(s, id);
        });
        // The finished vacuum tube has no workbench route in the campaign: the bronze pressure
        // stage physically produces every tube the LV heat hatches and the LV circuits consume.
        CampaignGlass.append(q, s);
        CampaignPressure.append(q, s);
        CampaignSteam.append(q, s);
        CampaignIndustry.appendSealedWood(q, s);
        CampaignHeat.appendLv(q, s);
        if (phenolic) {
            String lvCircuit = registeredId(GTItems.ELECTRONIC_CIRCUIT_LV.get());
            q.thenExecute(() -> {
                int earned = s.count(lvCircuit);
                h.assertTrue(earned >= 4, "The phenolic distillation tower needs four earned "
                        + lvCircuit + ", found " + earned);
            });
            CampaignDryDistillation.append(q, s);
            CampaignPhenolicChemistry.append(q, s);
            String phenolicBoard = registeredId(GTItems.PHENOLIC_BOARD.get());
            q.thenExecute(() -> {
                int earned = s.count(phenolicBoard);
                h.assertTrue(earned == 1, "CampaignPhenolicChemistry must earn exactly one "
                        + phenolicBoard + ", found " + earned);
            });
        }
        CampaignAluminium.append(q, s);
        CampaignIndustry.appendMvComponents(q, s);
        CampaignHeat.appendMv(q, s);
        // The legacy campaign and the phenolic upgrade both start from the same single first MV
        // circuit; only the phenolic run spends it on the real electric simplification.
        q.thenExecute(() -> assertExactlyOneFirstMv(s));
        if (phenolic) {
            CampaignMvUpgrade.append(q, s);
        }
        q.thenSucceed();
    }

    /** Proves the first MV circuit is the only one, before the phenolic electric simplification. */
    private static void assertExactlyOneFirstMv(CampaignStock s) {
        String mvCircuit = registeredId(GTItems.ELECTRONIC_CIRCUIT_MV.get());
        int earned = s.count(mvCircuit);
        s.h.assertTrue(earned == 1, "The campaign must prove exactly one first " + mvCircuit
                + " before the electric simplification, got " + earned);
    }

    /**
     * The pressure epoch is baseline on every server, not a JVM-selected trial: the native hand
     * vacuum tube route is gone and the chamber's replacement receipt must be loaded by the recipe
     * manager before the campaign can rely on it.
     */
    private static void assertPermanentRecipeEpoch(GameTestHelper h) {
        ResourceLocation handTube = ResourceLocation.fromNamespaceAndPath("gtceu", "shaped/vacuum_tube");
        h.assertTrue(h.getLevel().getRecipeManager().byKey(handTube).isEmpty(),
                "The permanent pressure epoch must remove the native hand tube route " + handTube);
        PressureLabContract.requiredGt(h, PressureLabContract.TUBE_RECIPE,
                BronzePressureRecipes.VACUUM_CHAMBER_RECIPES);
    }

    /** Resolves an optional stage item by registry id; an absent item cannot be pre-seeded. */
    private static void assertItemAbsent(CampaignStock s, String id) {
        ResourceLocation key = CampaignStock.id(id);
        Item item = ForgeRegistries.ITEMS.getValue(key);
        if (item == null) return;
        s.h.assertTrue(s.count(key.toString()) == 0,
                "The starting bank must not contain " + key);
    }

    /** Resolves an optional stage fluid by registry id; an absent fluid cannot be pre-seeded. */
    private static void assertFluidIdAbsent(CampaignStock s, String id) {
        ResourceLocation key = CampaignStock.id(id);
        if (ForgeRegistries.FLUIDS.getValue(key) == null) return;
        int held = s.fluidCount(key.toString());
        s.h.assertTrue(held == 0,
                "The starting bank must not contain " + key + ", found " + held + " mB");
    }

    private static void assertAbsent(CampaignStock s, TagPrefix prefix, Material... materials) {
        for (Material material : materials) {
            ItemStack stack = ChemicalHelper.get(prefix, material);
            if (stack.isEmpty()) continue;
            String id = optionalItemId(stack.getItem());
            if (id != null) s.h.assertTrue(s.count(id) == 0, "The starting bank must not contain " + id);
        }
    }

    private static void assertFluidAbsent(CampaignStock s, Material... materials) {
        for (Material material : materials) {
            if (!material.hasFluid()) continue;
            ResourceLocation id = BuiltInRegistries.FLUID.getKey(material.getFluid(1).getFluid());
            if (id == null) continue;
            int held = s.fluidCount(id.toString());
            s.h.assertTrue(held == 0, "The starting bank must not contain " + id + ", found " + held + " mB");
        }
    }

    private static String optionalItemId(Item item) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        return id == null ? null : id.toString();
    }

    private static String registeredId(Item item) {
        String id = optionalItemId(item);
        if (id == null) throw new IllegalArgumentException("Unregistered campaign item " + item);
        return id;
    }
}
