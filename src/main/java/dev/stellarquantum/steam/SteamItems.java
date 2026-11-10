package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.item.ComponentItem;
import com.gregtechceu.gtceu.common.item.CoverPlaceBehavior;
import com.gregtechceu.gtceu.common.item.TooltipBehavior;
import com.tterrag.registrate.util.entry.ItemEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

public final class SteamItems {
    public static final ItemEntry<Item> ULV_ELECTRIC_MOTOR = GTSteamModern.REGISTRATE
            .item("ulv_electric_motor", Item::new)
            .lang("ULV Electric Motor")
            .register();
    public static final ItemEntry<ComponentItem> ULV_ELECTRIC_PUMP = GTSteamModern.REGISTRATE
            .item("ulv_electric_pump", ComponentItem::create)
            .lang("ULV Electric Pump")
            .onRegister(item -> item.attachComponents(new CoverPlaceBehavior(SteamPump.DEFINITION),
                    new TooltipBehavior(lines -> {
                        lines.add(Component.translatable("item.gtceu.electric.pump.tooltip"));
                        lines.add(Component.translatable("stellar_quantum_steam.ulv_electric_pump.rate",
                                SteamPump.TRANSFER_RATE));
                    })))
            .register();
    public static final ItemEntry<Item> ULV_ELECTRIC_PISTON = GTSteamModern.REGISTRATE
            .item("ulv_electric_piston", Item::new)
            .lang("ULV Electric Piston")
            .register();
    public static final ItemEntry<ComponentItem> ULV_ROBOT_ARM = GTSteamModern.REGISTRATE
            .item("ulv_robot_arm", ComponentItem::create)
            .lang("ULV Robot Arm")
            .onRegister(item -> item.attachComponents(new CoverPlaceBehavior(SteamRobotArm.DEFINITION),
                    new TooltipBehavior(lines -> {
                        lines.add(Component.translatable("item.gtceu.robot.arm.tooltip"));
                        lines.add(Component.translatable("gtceu.universal.tooltip.item_transfer_rate",
                                SteamRobotArm.ITEMS_PER_SECOND));
                    })))
            .register();
    public static final ItemEntry<ComponentItem> ULV_CONVEYOR_MODULE = GTSteamModern.REGISTRATE
            .item("ulv_conveyor_module", ComponentItem::create)
            .lang("ULV Conveyor Module")
            .onRegister(item -> item.attachComponents(new CoverPlaceBehavior(SteamConveyor.DEFINITION),
                    new TooltipBehavior(lines -> {
                        lines.add(Component.translatable("item.gtceu.conveyor.module.tooltip"));
                        lines.add(Component.translatable("gtceu.universal.tooltip.item_transfer_rate",
                                SteamConveyor.ITEMS_PER_SECOND));
                    })))
            .register();
    public static final ItemEntry<Item> ULV_EMITTER = GTSteamModern.REGISTRATE
            .item("ulv_emitter", Item::new)
            .lang("ULV Emitter")
            .register();
    public static final ItemEntry<Item> ULV_SENSOR = GTSteamModern.REGISTRATE
            .item("ulv_sensor", Item::new)
            .lang("ULV Sensor")
            .register();
    public static final ItemEntry<Item> ULV_FIELD_GENERATOR = GTSteamModern.REGISTRATE
            .item("ulv_field_generator", Item::new)
            .lang("ULV Field Generator")
            .register();
    // Component of the 1.9 vacuum tube chain. It is produced by the heat electronic processor's
    // native HU recipe and consumed by its copper/annealed-copper vacuum tube conversions. The
    // item id stays unchanged for existing saves and recipes.
    public static final ItemEntry<Item> VACUUM_TUBE_COMPONENTS = GTSteamModern.REGISTRATE
            .item("vacuum_tube_component", Item::new)
            .lang("Vacuum Tube Component")
            .register();
    // Intermediary of the opt-in phenolic board chain. It is always registered for client/server
    // registry symmetry; only the phenolic-trial recipes that produce and use it are gated. The
    // item model reuses GTM's phenolic circuit-board texture.
    public static final ItemEntry<Item> IMPREGNATED_SUBSTRATE = GTSteamModern.REGISTRATE
            .item("impregnated_substrate", Item::new)
            .lang("Impregnated Substrate")
            .register();

    private SteamItems() {}

    public static void init() {
        // Load item definitions before Forge's item registry event.
    }
}
