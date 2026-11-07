package dev.stellarquantum.steam;

import com.tterrag.registrate.util.entry.ItemEntry;
import net.minecraft.world.item.Item;

public final class SteamItems {
    public static final ItemEntry<Item> ULV_ELECTRIC_MOTOR = GTSteamModern.REGISTRATE
            .item("ulv_electric_motor", Item::new)
            .lang("ULV Electric Motor")
            .register();
    public static final ItemEntry<Item> ULV_ELECTRIC_PUMP = GTSteamModern.REGISTRATE
            .item("ulv_electric_pump", Item::new)
            .lang("ULV Electric Pump")
            .register();

    private SteamItems() {}

    public static void init() {
        // Load item definitions before Forge's item registry event.
    }
}
