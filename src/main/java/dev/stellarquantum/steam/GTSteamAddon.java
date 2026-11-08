package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.addon.GTAddon;
import com.gregtechceu.gtceu.api.addon.IGTAddon;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import net.minecraft.data.recipes.FinishedRecipe;

import java.util.function.Consumer;

@GTAddon
public final class GTSteamAddon implements IGTAddon {
    @Override
    public GTRegistrate getRegistrate() {
        return GTSteamModern.REGISTRATE;
    }

    @Override
    public String addonModId() {
        return GTSteamModern.MOD_ID;
    }

    @Override
    public void initializeAddon() {}

    @Override
    public void registerCovers() {
        SteamConveyor.register();
        SteamPump.register();
        SteamRobotArm.register();
    }

    @Override
    public void addRecipes(Consumer<FinishedRecipe> provider) {
        SteamCeramics.addRecipes(provider);
        KilnRecipes.addRecipes(provider);
        PrimitiveFuels.addRecipes(provider);
        LigniteChainRecipes.addRecipes(provider);
        WoodChainRecipes.addRecipes(provider);
        UlvRecipeTypes.addRecipes(provider);
        UlvAgeRecipes.addRecipes(provider);
        VacuumComponentRecipes.addRecipes(provider, SteamItems.VACUUM_TUBE_COMPONENTS.get());
        GalvanizedSteelChain.addRecipes(provider);
    }

    @Override
    public void registerOreVeins() {
        PrimitiveLignite.registerOreVeins();
    }
}
