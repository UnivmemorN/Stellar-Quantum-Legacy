package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.event.PostMaterialEvent;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlag;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Enables the material parts required by the two GTSteam 1.9 steam vulcanizing presses.
 *
 * <p>GTM 7.5.3 registers {@code Rubber} with {@code GENERATE_RING} and {@code GENERATE_FOIL}
 * only, and {@code WroughtIron} without a small spring.  The 1.9 {@code RubberRecipes} table
 * emits rubber ingots, plates, rods, rings, foils and gears plus small springs for both press
 * bodies, so the missing parts are requested here instead of swapping in unrelated items.
 * The ingot, plate and rod forms already exist through {@code PolymerProperty} and the flag
 * dependencies of {@code GENERATE_FOIL}/{@code GENERATE_RING}; the guarded calls below keep
 * that independent of the order in which GTM applies dependencies.  Only flags are added, no
 * material is created and no GTM class is patched.</p>
 */
@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class VulcanizingParts {
    private VulcanizingParts() {}

    @SubscribeEvent
    public static void enableVulcanizingParts(PostMaterialEvent event) {
        // Source gear output; the ring/foil flags do not imply a gear.
        ensure(GTMaterials.Rubber, MaterialFlags.GENERATE_GEAR);
        // Source rod output; normally implied by GENERATE_RING.
        ensure(GTMaterials.Rubber, MaterialFlags.GENERATE_ROD);
        // Bronze press body uses an iron small spring, the steel body a wrought iron one.
        ensure(GTMaterials.Iron, MaterialFlags.GENERATE_SPRING_SMALL);
        ensure(GTMaterials.WroughtIron, MaterialFlags.GENERATE_SPRING_SMALL);
    }

    private static void ensure(Material material, MaterialFlag flag) {
        if (!material.hasFlag(flag)) {
            material.addFlags(flag);
        }
    }
}
