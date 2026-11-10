package dev.stellarquantum.steam;

import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.resource.PathPackResources;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Mounts the addon's overriding {@code gtceu:steam_input_hatch} gateway as an embedded, required
 * client builtin pack.
 *
 * <p>GTCEu also ships that gateway, and Forge's combined {@code mod_resources} repository picks
 * GTCEu's copy, so plain addon assets lose that merge. A required pack at
 * {@link Pack.Position#TOP} wins without any player or pack configuration. Only the four steam
 * power hatch variants live in the pack; the private addon parent template stays in the regular
 * addon assets so nothing else about GTCEu's parts is overridden.
 */
@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SteamPartModels {
    public static final String PACK_ID = "stellar_quantum_steam:steam_part_models";
    private static final String PACK_DIRECTORY = "steam_part_models";

    private SteamPartModels() {}

    @SubscribeEvent
    public static void addPackFinders(AddPackFindersEvent event) {
        // Serve exactly one pack type; this event also fires for server data on a physical client.
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;

        var modFile = ModList.get().getModFileById(GTSteamModern.MOD_ID);
        if (modFile == null) {
            throw new IllegalStateException("Cannot mount " + PACK_ID
                    + ": this mod is absent from Forge's mod list");
        }
        Path packRoot = modFile.getFile().findResource("resourcepacks", PACK_DIRECTORY);
        if (packRoot == null || !Files.isDirectory(packRoot)
                || !Files.isRegularFile(packRoot.resolve("pack.mcmeta"))) {
            throw new IllegalStateException("Required " + PACK_ID
                    + " is missing or incomplete; expected resourcepacks/" + PACK_DIRECTORY
                    + "/pack.mcmeta inside the addon jar at " + packRoot
                    + ". Refusing to fall back to GTCEu's native steam part model.");
        }

        event.addRepositorySource(packs -> {
            Pack pack = Pack.readMetaAndCreate(PACK_ID,
                    Component.literal("Stellar Quantum Steam Part Models"), true,
                    id -> new PathPackResources(id, true, packRoot),
                    PackType.CLIENT_RESOURCES, Pack.Position.TOP, PackSource.BUILT_IN);
            if (pack == null) {
                throw new IllegalStateException("Required " + PACK_ID
                        + " could not be read; check resourcepacks/" + PACK_DIRECTORY
                        + "/pack.mcmeta in the addon jar at " + packRoot);
            }
            packs.accept(pack);
        });
    }
}
