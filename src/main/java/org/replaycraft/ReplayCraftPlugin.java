package org.replaycraft;

import org.powernukkitx.Player;
import org.powernukkitx.Server;
import org.powernukkitx.plugin.PluginBase;
import org.powernukkitx.registry.Registries;
import org.powernukkitx.scheduler.TaskHandler;
import org.replaycraft.commands.RcCommands;
import org.replaycraft.engine.ReplayEngine;
import org.replaycraft.entity.ReplayEntityAlex;
import org.replaycraft.entity.ReplayEntitySteve;
import org.replaycraft.listener.ReplayListener;
import org.replaycraft.persistence.ReplayStorage;
import org.replaycraft.session.SessionManager;
import org.replaycraft.ui.Menus;

import java.io.File;

/**
 * ReplayCraft v3.2.0 for PowerNukkitX. A native port of the Bedrock add-on: record player
 * movement, blocks, entities and equipment, then preview and replay it with cinematic cameras.
 */
public class ReplayCraftPlugin extends PluginBase {
    public static final String VERSION = "3.2.0";

    private ReplayStorage storage;
    private SessionManager sessions;
    private ReplayEngine engine;
    private Menus menus;
    private TaskHandler tickTask;

    @Override
    public void onLoad() {
        // Custom content must be registered during onLoad(), before worlds are loaded.
        try {
            Registries.ENTITY.registerCustomEntity(this, ReplayEntitySteve.class);
            Registries.ENTITY.registerCustomEntity(this, ReplayEntityAlex.class);
            getLogger().info("Registered ReplayCraft playback entities.");
        } catch (Throwable t) {
            getLogger().error("Failed to register ReplayCraft entities: " + t, t);
        }
    }

    @Override
    public void onEnable() {
        File dataDir = new File(getDataFolder(), "data");
        storage = new ReplayStorage(dataDir, getLogger());
        sessions = new SessionManager(storage);
        menus = new Menus(this);
        engine = new ReplayEngine(this);

        Server server = getServer();
        server.getPluginManager().registerEvents(new ReplayListener(this), this);
        RcCommands.register(this);

        tickTask = server.getScheduler().scheduleRepeatingTask(this, engine::tick, 1);
        getLogger().info("ReplayCraft v" + VERSION + " enabled (PNX " + server.getVersion() + ").");
    }

    @Override
    public void onDisable() {
        if (tickTask != null) {
            try {
                tickTask.cancel();
            } catch (Throwable ignored) {
                // Scheduler may already be shutting down.
            }
            tickTask = null;
        }
        if (storage != null) {
            storage.clearCache();
        }
        getLogger().info("ReplayCraft disabled; player data flushed to disk.");
    }

    public SessionManager sessions() {
        return sessions;
    }

    public Menus menus() {
        return menus;
    }

    public ReplayEngine engine() {
        return engine;
    }

    public ReplayStorage storage() {
        return storage;
    }

    public void setSetting(Player player,
                           java.util.function.Consumer<org.replaycraft.model.ReplaySession> sessionUpdate,
                           java.util.function.Consumer<org.replaycraft.model.PlayerSettings> settingsUpdate) {
        if (sessionUpdate != null) {
            org.replaycraft.model.ReplaySession session = sessions.getSession(player.getUniqueId());
            if (session != null) {
                sessionUpdate.accept(session);
            }
        }
        if (settingsUpdate != null) {
            sessions.updateSettings(player.getUniqueId(), settingsUpdate);
        }
    }
}
