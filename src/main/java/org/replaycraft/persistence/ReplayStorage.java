package org.replaycraft.persistence;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.replaycraft.model.PlayerSettings;
import org.replaycraft.model.SkinRecord;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * JSON disk store replacing the Bedrock dynamic-property databases. Each player gets one file
 * under {@code plugins/ReplayCraft/data/players/<uuid>.json} holding preferences, skin selection
 * and every saved build ({@code buildName}).
 */
public class ReplayStorage {
    private final org.powernukkitx.utils.Logger logger;
    private final File playersDir;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private final Map<UUID, PlayerFile> cache = new LinkedHashMap<>();

    public ReplayStorage(File dataFolder, org.powernukkitx.utils.Logger logger) {
        this.logger = logger;
        this.playersDir = new File(dataFolder, "players");
        if (!playersDir.exists() && !playersDir.mkdirs()) {
            logger.warning("Could not create ReplayCraft data directory: " + playersDir.getAbsolutePath());
        }
    }

    public synchronized PlayerFile file(UUID playerId) {
        PlayerFile cached = cache.get(playerId);
        if (cached != null) {
            return cached;
        }
        PlayerFile loaded = load(playerId);
        cache.put(playerId, loaded);
        return loaded;
    }

    private PlayerFile load(UUID playerId) {
        File file = new File(playersDir, playerId + ".json");
        if (!file.isFile()) {
            return new PlayerFile();
        }
        try (FileReader reader = new FileReader(file)) {
            PlayerFile parsed = gson.fromJson(reader, PlayerFile.class);
            if (parsed == null) {
                return new PlayerFile();
            }
            if (parsed.settings == null) {
                parsed.settings = new PlayerSettings();
            }
            if (parsed.skin == null) {
                parsed.skin = new SkinRecord();
            }
            if (parsed.sessions == null) {
                parsed.sessions = new LinkedHashMap<>();
            }
            return parsed;
        } catch (Exception e) {
            logger.warning("Failed to read ReplayCraft player file " + file.getName() + ", starting fresh.", e);
            return new PlayerFile();
        }
    }

    public synchronized void save(UUID playerId) {
        PlayerFile data = cache.get(playerId);
        if (data == null) {
            return;
        }
        File target = new File(playersDir, playerId + ".json");
        File temp = new File(playersDir, playerId + ".json.tmp");
        try (FileWriter writer = new FileWriter(temp)) {
            gson.toJson(data, writer);
        } catch (IOException e) {
            logger.warning("Failed to write ReplayCraft player file " + target.getName(), e);
            return;
        }
        try {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            logger.warning("Failed to replace ReplayCraft player file " + target.getName(), e);
        }
    }

    public synchronized void saveAll() {
        for (UUID playerId : cache.keySet()) {
            save(playerId);
        }
    }

    public synchronized void unload(UUID playerId) {
        if (cache.containsKey(playerId)) {
            save(playerId);
        }
    }

    public synchronized void clearCache() {
        saveAll();
        cache.clear();
    }

    /** Every player id that has cached data or an on-disk data file. */
    public synchronized java.util.List<UUID> playerIds() {
        java.util.LinkedHashSet<UUID> ids = new java.util.LinkedHashSet<>(cache.keySet());
        File[] files = playersDir.listFiles((dir, name) -> name.endsWith(".json"));
        if (files != null) {
            for (File file : files) {
                String name = file.getName();
                try {
                    ids.add(UUID.fromString(name.substring(0, name.length() - 5)));
                } catch (IllegalArgumentException ignored) {
                    // Not a player data file.
                }
            }
        }
        return new java.util.ArrayList<>(ids);
    }

    /** Deletes every persisted player file and drops the cache (used by /rc:wipealldatabases). */
    public synchronized void wipeAll() {
        cache.clear();
        File[] files = playersDir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isFile()) {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                }
            }
        }
    }
}
