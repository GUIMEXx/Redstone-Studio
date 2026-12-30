package fr.guimex.redstoneengineering.client;

import fr.guimex.redstoneengineering.client.shortcut.ClientShortcuts;
import fr.guimex.redstoneengineering.config.ConfigurationStore;
import fr.guimex.redstoneengineering.config.ConfigurationStore.LoadStatus;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class RedstoneEngineeringClient implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("redstoneengineering");
    private static final String CONFIG_FILE = "redstoneengineering.json";

    @Override
    public void onInitializeClient() {
        var configuration = new ConfigurationStore(FabricLoader.getInstance().getConfigDir().resolve(CONFIG_FILE));
        ConfigurationStore.LoadResult loaded = configuration.current();
        LoadStatus primary = loaded.primaryStatus();
        LoadStatus backup = loaded.backupStatus();
        if (primary != LoadStatus.LOADED && (primary != LoadStatus.MISSING || backup != LoadStatus.MISSING)) {
            LOGGER.warn("[Redstone Studio] Lecture de config/{} · principal={} · secours={}",
                    CONFIG_FILE, primary, backup == null ? "non consulté" : backup);
        }
        ClientShortcuts.register(configuration);
        fr.guimex.redstoneengineering.client.lab.RomGuide.register();
        LOGGER.info("[Redstone Studio] Initialisation client");
    }
}
