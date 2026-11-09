package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.machines.GTMultiMachines;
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
    private static final String CIRCUIT_REPLACEMENT_PROPERTY = "stellar_quantum_steam.circuitReplacement";

    private CircuitCampaignGameTest() {}

    @GameTest(template = "circuit_workshop", timeoutTicks = 800000)
    public static void theCampaignProducesExactlyOneGoodElectronicCircuit(GameTestHelper h) {
        String replacement = System.getProperty(CIRCUIT_REPLACEMENT_PROPERTY);
        h.assertTrue("true".equalsIgnoreCase(replacement),
                "The circuit campaign must run with -D" + CIRCUIT_REPLACEMENT_PROPERTY + "=true, got " + replacement);
        CampaignStock s = new CampaignStock(h);
        s.provisionSteamSupplies();
        var q = h.startSequence();
        q.thenExecute(() -> {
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
            for (Item item : forbidden) {
                String id = optionalItemId(item);
                if (id != null) h.assertTrue(s.count(id) == 0, "The starting bank must not contain " + id);
            }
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
                    GTMaterials.TinAlloy, GTMaterials.Glass, GTMaterials.Aluminium);
        });
        CampaignGlass.append(q, s);
        q.thenExecute(() -> {
            String tube = registeredId(GTItems.VACUUM_TUBE.get());
            ItemStack proofTube = s.make(tube, 1);
            h.assertTrue(proofTube.getCount() == 1 && proofTube.is(GTItems.VACUUM_TUBE.get()),
                    "The steam stock must hand-craft exactly one " + tube + ", got " + proofTube);
            s.put(proofTube);
            h.assertTrue(s.count(tube) == 1,
                    "The proven hand vacuum tube must be returned to the shared bank");
        });
        CampaignSteam.append(q, s);
        CampaignIndustry.appendSealedWood(q, s);
        CampaignHeat.appendLv(q, s);
        CampaignAluminium.append(q, s);
        CampaignIndustry.appendMvComponents(q, s);
        CampaignHeat.appendMv(q, s);
        String goodCircuit = registeredId(GTItems.ELECTRONIC_CIRCUIT_MV.get());
        q.thenExecute(() -> {
            int exactlyOne = s.count(goodCircuit);
            h.assertTrue(exactlyOne == 1,
                    "The campaign must leave exactly one " + goodCircuit + ", got " + exactlyOne);
        }).thenSucceed();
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
