package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;

import java.util.List;

/**
 * The isolated bronze-pressure-trial recipe catalogue.
 *
 * <p>Every expected id lives here so the datapack/network acceptance only has to follow this one
 * helper when the production ids move. Recipe and page ids are in the {@code stellar_quantum_steam}
 * namespace; GT item and fluid ids are material forms and are resolved through
 * {@link ChemicalHelper} and the real fluid registry at acceptance runtime, so a form whose
 * registry pattern is not the obvious material-first spelling is never a hard-coded guess. The
 * catalogue describes raw recipe-manager data only; it never reads a production class or a
 * client-local trial property to decide what the other JVM should see.</p>
 *
 * <p>Pressure metadata is stored in {@link GTRecipe#data} under {@link #PRESSURE_KEY}, exactly as
 * the recipe serializer delivers it over the network. Item and fluid amounts are matched through
 * the real {@link ItemRecipeCapability}/{@link FluidRecipeCapability} contents, so a sized
 * ingredient or a tag ingredient is measured by its effective amount rather than by an assumed
 * stack shape.</p>
 */
final class PressureTrialCatalog {

    static final String NAMESPACE = "stellar_quantum_steam";
    static final String PRESSURE_KEY = "pressure";
    static final String VACUUM_CHAMBER_TYPE = NAMESPACE + ":vacuum_chamber";

    /** The native hand route removed only by the pressure trial. */
    static final ResourceLocation HAND_TUBE = gtceu("shaped/vacuum_tube");
    /** The plain assembler route stays loaded in every mode. */
    static final ResourceLocation PLAIN_TUBE = gtceu("assembler/vacuum_tube_plain");

    /** Pressure values are the declared double in {@code recipe.data}; no rounded/derived value. */
    static final double GLUE_PRESSURE = 101325.0D;
    static final double VACUUM_TUBE_PRESSURE = 20000.0D;

    /** One shaped workbench page that exists only in the pressure trial. */
    record CraftingPage(String path, String result, int count) {}

    /** One item amount keyed by its full registry id. */
    record ItemAmount(String item, int amount) {}

    /** One fluid amount keyed by its full registry id. */
    record FluidAmount(String fluid, int amount) {}

    /**
     * One GT recipe expectation. A {@code null} content list is not asserted; an empty list means
     * the list must be empty. A duration or EU value below zero is not asserted. A {@code NaN}
     * pressure asserts that the route carries <em>no</em> {@code pressure} metadata (the
     * assembler routes); a real value asserts the exact stored double.
     * {@code fluidAnywhere} checks a fluid amount across the combined input and output contents.
     */
    record GtRecipe(String path, String type, int duration, long eu, double pressure,
                    List<ItemAmount> itemInputs, List<FluidAmount> fluidInputs,
                    List<ItemAmount> itemOutputs, List<FluidAmount> fluidOutputs,
                    List<FluidAmount> fluidAnywhere) {}

    /** The three machine pages required by the trial. */
    static final List<CraftingPage> MACHINE_PAGES = List.of(
            new CraftingPage("shaped/bronze_steam_ejector", NAMESPACE + ":bronze_steam_ejector", 1),
            new CraftingPage("shaped/bronze_vacuum_chamber", NAMESPACE + ":bronze_vacuum_chamber", 1),
            new CraftingPage("shaped/bronze_pressure_pipe", NAMESPACE + ":bronze_pressure_pipe", 2));

    /** Every trial-only shaped page: the three machines plus the vacuum tube core handcraft. */
    static final List<CraftingPage> CRAFTING_PAGES = List.of(
            MACHINE_PAGES.get(0), MACHINE_PAGES.get(1), MACHINE_PAGES.get(2),
            new CraftingPage("shaped/vacuum_tube_core",
                    NAMESPACE + ":vacuum_tube_component", 4));

    private static final String COMPONENT = NAMESPACE + ":vacuum_tube_component";
    private static final String PRESSURE_PIPE = NAMESPACE + ":bronze_pressure_pipe";
    private static final String TUBE = "gtceu:vacuum_tube";
    private static final String STICKY_RESIN = "gtceu:sticky_resin";
    private static final String GLASS_TUBE = "gtceu:glass_tube";
    private static final String WATER = fluidId(GTMaterials.Water.getFluid());
    private static final String GLUE = fluidId(GTMaterials.Glue.getFluid());

    /** The LV processing recipes whose exact active amounts and pressure metadata are observed. */
    static final List<GtRecipe> RECIPES = List.of(
            // Vacuum chamber: 4 sticky resin + a non-consumed long iron rod + 1000 mB water ->
            // 200 mB glue at standard pressure. 600 ticks, 8 EU/t.
            new GtRecipe("vacuum_chamber/glue", VACUUM_CHAMBER_TYPE, 600, 8L, GLUE_PRESSURE,
                    List.of(new ItemAmount(STICKY_RESIN, 4)),
                    List.of(new FluidAmount(WATER, 1000)),
                    List.of(), List.of(new FluidAmount(GLUE, 200)), null),
            // 20 kPa vacuum: one component + two steel rings + four fine copper wires + 200 mB
            // glue -> two native vacuum tubes. 200 ticks, 8 EU/t.
            new GtRecipe("vacuum_chamber/vacuum_tube", VACUUM_CHAMBER_TYPE, 200, 8L,
                    VACUUM_TUBE_PRESSURE,
                    List.of(new ItemAmount(COMPONENT, 1),
                            materialItem(TagPrefix.ring, GTMaterials.Steel, 2),
                            materialItem(TagPrefix.wireFine, GTMaterials.Copper, 4)),
                    List.of(new FluidAmount(GLUE, 200)),
                    List.of(new ItemAmount(TUBE, 2)), List.of(), null),
            // Mass assembler routes: one component, two steel rings, four fine wires and 100 mB
            // glue produce four native vacuum tubes. 120 ticks, 30 EU/t.
            new GtRecipe("assembler/vacuum_tube_batch_copper", "gtceu:assembler", 120, 30L,
                    Double.NaN,
                    List.of(new ItemAmount(COMPONENT, 1),
                            materialItem(TagPrefix.ring, GTMaterials.Steel, 2),
                            materialItem(TagPrefix.wireFine, GTMaterials.Copper, 4)),
                    List.of(new FluidAmount(GLUE, 100)),
                    List.of(new ItemAmount(TUBE, 4)), List.of(), null),
            new GtRecipe("assembler/vacuum_tube_batch_annealed_copper", "gtceu:assembler", 120, 30L,
                    Double.NaN,
                    List.of(new ItemAmount(COMPONENT, 1),
                            materialItem(TagPrefix.ring, GTMaterials.Steel, 2),
                            materialItem(TagPrefix.wireFine, GTMaterials.AnnealedCopper, 4)),
                    List.of(new FluidAmount(GLUE, 100)),
                    List.of(new ItemAmount(TUBE, 4)), List.of(), null),
            // Source lead core route: one glass tube, two lead fine wires and one tin foil ->
            // two vacuum-tube components. 60 ticks, 7 EU/t.
            new GtRecipe("assembler/vacuum_tube_core_lead", "gtceu:assembler", 60, 7L,
                    Double.NaN,
                    List.of(new ItemAmount(GLASS_TUBE, 1),
                            materialItem(TagPrefix.wireFine, GTMaterials.Lead, 2),
                            materialItem(TagPrefix.foil, GTMaterials.Tin, 1)),
                    List.of(),
                    List.of(new ItemAmount(COMPONENT, 2)), List.of(), null),
            // First-tier pressure pipe: one normal bronze fluid pipe, four wrought iron screws and
            // 576 mB glue -> two pipe blocks. 200 ticks, 7 EU/t.
            new GtRecipe("assembler/bronze_pressure_pipe", "gtceu:assembler", 200, 7L,
                    Double.NaN,
                    List.of(materialItem(TagPrefix.pipeNormalFluid, GTMaterials.Bronze, 1),
                            materialItem(TagPrefix.screw, GTMaterials.WroughtIron, 4)),
                    List.of(new FluidAmount(GLUE, 576)),
                    List.of(new ItemAmount(PRESSURE_PIPE, 2)), List.of(), null));

    private PressureTrialCatalog() {}

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, path);
    }

    static ResourceLocation gtceu(String path) {
        return ResourceLocation.fromNamespaceAndPath("gtceu", path);
    }

    /** Resolves a registered item by id; a missing id is a failure, never a silent skip. */
    static Item item(String id) {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        if (item == null || item == Items.AIR) {
            throw new AssertionError("The pressure-trial item is not registered: " + id);
        }
        return item;
    }

    /** Resolves a registered fluid by id; a missing id is a failure, never a silent skip. */
    static Fluid fluid(String id) {
        Fluid fluid = BuiltInRegistries.FLUID.get(ResourceLocation.parse(id));
        if (fluid == null || fluid == net.minecraft.world.level.material.Fluids.EMPTY) {
            throw new AssertionError("The pressure-trial fluid is not registered: " + id);
        }
        return fluid;
    }

    /**
     * Canonical registry id of one GT material form. The real form stack is resolved through
     * {@link ChemicalHelper} at acceptance runtime, then keyed by its registry name, so an id whose
     * actual pattern differs from the obvious material-first spelling is never re-typed by hand.
     */
    static String itemId(TagPrefix prefix, Material material) {
        ItemStack stack = ChemicalHelper.get(prefix, material);
        if (stack.isEmpty()) {
            throw new AssertionError("The pressure-trial material form is not registered: "
                    + prefix + " x " + material.getName() + " (expected item "
                    + prefix.idPattern().formatted(material.getName()) + ")");
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /** One material-form item amount, keyed by the canonical id resolved at acceptance runtime. */
    static ItemAmount materialItem(TagPrefix prefix, Material material, int amount) {
        return new ItemAmount(itemId(prefix, material), amount);
    }

    /** Canonical registry id of a real fluid, resolved at acceptance runtime. */
    static String fluidId(Fluid fluid) {
        return BuiltInRegistries.FLUID.getKey(fluid).toString();
    }

    /** Effective input amount for one item, summing sized and expanded tag ingredients. */
    static int inputItemAmount(GTRecipe recipe, Item wanted) {
        int total = 0;
        for (Content content : recipe.getInputContents(ItemRecipeCapability.CAP)) {
            if (content == null || content.getContent() == null) continue;
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            if (!ingredient.test(new ItemStack(wanted))) continue;
            ItemStack[] stacks = ingredient.getItems();
            total += ingredient instanceof SizedIngredient sized ? sized.getAmount()
                    : stacks.length == 0 ? 0 : stacks[0].getCount();
        }
        return total;
    }

    /** Effective output amount for one item, summed over every matching output content. */
    static int outputItemAmount(GTRecipe recipe, Item wanted) {
        int total = 0;
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            if (content == null || content.getContent() == null) continue;
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            for (ItemStack stack : ingredient.getItems()) {
                if (stack.is(wanted)) total += stack.getCount();
            }
        }
        return total;
    }

    /** Effective fluid amount for one fluid in one content list. */
    static int fluidAmount(List<Content> contents, Fluid wanted) {
        int total = 0;
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            var ingredient = FluidRecipeCapability.CAP.of(content.getContent());
            for (FluidStack stack : ingredient.getStacks()) {
                if (stack.getFluid() == wanted) total += stack.getAmount();
            }
        }
        return total;
    }
}
