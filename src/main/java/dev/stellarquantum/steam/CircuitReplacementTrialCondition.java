package dev.stellarquantum.steam;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.crafting.CraftingHelper;
import net.minecraftforge.common.crafting.conditions.ICondition;
import net.minecraftforge.common.crafting.conditions.IConditionSerializer;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

/**
 * Reports {@link CircuitReplacementTrial#enabled()} while the server loads the recipe datapack, so
 * the selected heat input hatch branch is the one synchronized.
 */
public enum CircuitReplacementTrialCondition
        implements ICondition, IConditionSerializer<CircuitReplacementTrialCondition> {

    INSTANCE;

    public static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "circuit_replacement_trial");

    /**
     * Registers the serializer in Forge's condition map while the recipe-serializer registry
     * event is open, the same registration point Forge uses for its built-in conditions.
     */
    public static void register(RegisterEvent event) {
        if (event.getRegistryKey().equals(ForgeRegistries.Keys.RECIPE_SERIALIZERS)) {
            CraftingHelper.register(INSTANCE);
        }
    }

    @Override
    public ResourceLocation getID() {
        return ID;
    }

    @Override
    public boolean test(IContext context) {
        return CircuitReplacementTrial.enabled();
    }

    @Override
    public void write(JsonObject json, CircuitReplacementTrialCondition value) {
        // The condition has no payload.
    }

    @Override
    public CircuitReplacementTrialCondition read(JsonObject json) {
        return INSTANCE;
    }
}
