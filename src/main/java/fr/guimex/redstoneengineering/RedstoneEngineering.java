package fr.guimex.redstoneengineering;

import fr.guimex.redstoneengineering.autodust.AutoDustServer;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class RedstoneEngineering implements ModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("redstoneengineering");

    @Override
    public void onInitialize() {
        FieldGuideItem.register();
        fr.guimex.redstoneengineering.wrench.WrenchItem.register();
        AutoDustServer.register();
        fr.guimex.redstoneengineering.workbench.BoardProtocol.register();
        fr.guimex.redstoneengineering.builder.BuilderServer.register();
        fr.guimex.redstoneengineering.builder.RomWriter.register();
        LOGGER.info("[Redstone Studio] Initialisation commune");
    }
}
