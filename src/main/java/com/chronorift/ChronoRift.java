package com.chronorift;

import com.chronorift.item.ModItems;
import com.chronorift.time.ChronoManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ChronoRift implements ModInitializer {
    public static final String MOD_ID = "chronorift";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        LOGGER.info("Initializing ChronoRift (Fabric 26.2)...");
        ModItems.initialize();
        ServerTickEvents.END_SERVER_TICK.register(ChronoManager::onServerTick);
        LOGGER.info("ChronoRift ready!");
    }
}
