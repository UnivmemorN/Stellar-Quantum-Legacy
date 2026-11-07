package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.addon.GTAddon;
import com.gregtechceu.gtceu.api.addon.IGTAddon;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;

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
}
