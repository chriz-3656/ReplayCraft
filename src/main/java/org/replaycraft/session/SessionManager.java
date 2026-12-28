package org.replaycraft.session;

import org.powernukkitx.Player;
import org.replaycraft.model.ActionData;
import org.replaycraft.model.AmbientEntityRec;
import org.replaycraft.model.BlockStateData;
import org.replaycraft.model.DamageRecord;
import org.replaycraft.model.EquipmentData;
import org.replaycraft.model.InteractionAfterData;
import org.replaycraft.model.InteractionBeforeData;
import org.replaycraft.model.ItemUseRecord;
import org.replaycraft.model.PlaybackEntityData;
import org.replaycraft.model.PlayerSettings;
import org.replaycraft.model.PositionData;
import org.replaycraft.model.ReplaySession;
import org.replaycraft.model.ReplayStates;
import org.replaycraft.model.RotationData;
import org.replaycraft.model.SkinRecord;
import org.replaycraft.model.TrackedJoin;
import org.replaycraft.persistence.PlayerFile;
import org.replaycraft.persistence.ReplayStorage;
import org.replaycraft.persistence.SavedPlayerData;
import org.replaycraft.persistence.SavedSession;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Owns live sessions, player preferences and persistence conversion. */
public class SessionManager {
    private final ReplayStorage storage;
    private final Map<UUID, ReplaySession> sessions = new LinkedHashMap<>();

    public SessionManager(ReplayStorage storage) {
        this.storage = storage;
    }

    // ------------------------------------------------------------------ preferences & skin
    public PlayerSettings settings(UUID playerId) {
        return storage.file(playerId).settings;
    }

    public void updateSettings(UUID playerId, Consumer<PlayerSettings> update) {
        PlayerSettings settings = settings(playerId);
        update.accept(settings);
        storage.save(playerId);
    }

    public SkinRecord skin(UUID playerId) {
        return storage.file(playerId).skin;
    }

    public void setSkin(UUID playerId, SkinRecord record) {
        storage.file(playerId).skin = record;
        storage.save(playerId);
    }

    // ------------------------------------------------------------------ live sessions
    public ReplaySession getSession(UUID playerId) {
        return sessions.get(playerId);
    }

    public ReplaySession getOrCreateSession(Player player) {
        ReplaySession session = sessions.get(player.getUniqueId());
        if (session == null) {
            session = createSession(player);
        }
        return session;
    }

    public ReplaySession createSession(Player player) {
        ReplaySession session = ReplaySession.createDefault(player.getName(), settings(player.getUniqueId()));
        sessions.put(player.getUniqueId(), session);
        return session;
    }

    public void setSession(UUID playerId, ReplaySession session) {
        sessions.put(playerId, session);
    }

    public void removeSession(UUID playerId) {
        sessions.remove(playerId);
    }

    public Map<UUID, ReplaySession> sessions() {
        return sessions;
    }

    // ------------------------------------------------------------------ persistence
    /** Mirrors saveToDB(): writes per-player timelines and settings under the build name. */
    public void saveSession(Player player, ReplaySession session) {
        if (session.buildName == null) {
            session.buildName = "rcData" + (session.userInput == null ? "build" : session.userInput);
        }
        UUID playerId = player.getUniqueId();
        PlayerFile file = storage.file(playerId);
        SavedSession saved = new SavedSession();
        // Copy settings through a shallow field copy: the live session keeps its maps.
        saved.settings = copySettings(session);
        saved.allRecordedPlayerIds = new ArrayList<>(session.allRecordedPlayerIds);
        for (String recordedId : session.allRecordedPlayerIds) {
            SavedPlayerData data = new SavedPlayerData();
            data.blockStateData = session.replayBlockStateMap.getOrDefault(recordedId, new BlockStateData());
            data.positionData = session.replayPositionDataMap.getOrDefault(recordedId, new PositionData());
            data.rotationData = session.replayRotationDataMap.getOrDefault(recordedId, new RotationData());
            data.actionData = session.replayActionDataMap.getOrDefault(recordedId, new ActionData());
            data.interactionAfterData = session.replayBlockInteractionAfterMap.getOrDefault(recordedId, new InteractionAfterData());
            data.interactionBeforeData = session.replayBlockInteractionBeforeMap.getOrDefault(recordedId, new InteractionBeforeData());
            data.playbackEntityData = session.replayEntityDataMap.getOrDefault(recordedId, new PlaybackEntityData());
            data.equipmentData = session.replayEquipmentDataMap.getOrDefault(recordedId, new EquipmentData());
            data.ambientEntities = session.replayAmbientEntityMap.getOrDefault(recordedId, new LinkedHashMap<>());
            data.join = session.trackedPlayerJoinTicks.getOrDefault(recordedId, new TrackedJoin(0, null));
            data.damageEvents = session.playerDamageEventsMap.getOrDefault(recordedId, new ArrayList<>());
            data.itemUseEvents = session.playerItemUseDataMap.getOrDefault(recordedId, new ArrayList<>());
            saved.players.put(recordedId, data);
        }
        file.sessions.put(session.buildName, saved);
        storage.save(playerId);
    }

    private ReplaySession copySettings(ReplaySession live) {
        // Serializing the live session directly would include transient runtime fields only if
        // they were not transient; transient maps/state are skipped by Gson, leaving settings.
        // We still construct a detached copy so later live mutations do not alter saved data.
        com.google.gson.Gson gson = new com.google.gson.Gson();
        ReplaySession copy = gson.fromJson(gson.toJson(live), ReplaySession.class);
        if (copy == null) {
            copy = new ReplaySession();
        }
        sanitizeTransient(copy);
        return copy;
    }

    private void sanitizeTransient(ReplaySession session) {
        // Transient fields are re-initialised by the no-arg constructor during Gson deserialization,
        // but guard against a nulled instance just in case.
        if (session.replayBlockStateMap == null) session.replayBlockStateMap = new LinkedHashMap<>();
        if (session.replayBlockInteractionAfterMap == null) session.replayBlockInteractionAfterMap = new LinkedHashMap<>();
        if (session.replayBlockInteractionBeforeMap == null) session.replayBlockInteractionBeforeMap = new LinkedHashMap<>();
        if (session.replayPositionDataMap == null) session.replayPositionDataMap = new LinkedHashMap<>();
        if (session.replayRotationDataMap == null) session.replayRotationDataMap = new LinkedHashMap<>();
        if (session.replayActionDataMap == null) session.replayActionDataMap = new LinkedHashMap<>();
        if (session.replayEntityDataMap == null) session.replayEntityDataMap = new LinkedHashMap<>();
        if (session.replayEquipmentDataMap == null) session.replayEquipmentDataMap = new LinkedHashMap<>();
        if (session.replayAmbientEntityMap == null) session.replayAmbientEntityMap = new LinkedHashMap<>();
        if (session.allRecordedPlayerIds == null) session.allRecordedPlayerIds = new LinkedHashSet<>();
        if (session.trackedPlayerJoinTicks == null) session.trackedPlayerJoinTicks = new LinkedHashMap<>();
        if (session.playerDamageEventsMap == null) session.playerDamageEventsMap = new LinkedHashMap<>();
        if (session.playerItemUseDataMap == null) session.playerItemUseDataMap = new LinkedHashMap<>();
        if (session.recordedPlayerNames == null) session.recordedPlayerNames = new LinkedHashMap<>();
        if (session.currentCamTransitionData == null) session.currentCamTransitionData = new LinkedHashMap<>();
        if (session.playbackHUD == null) session.playbackHUD = new org.replaycraft.model.PlaybackHud();
        if (session.trackedPlayerIds == null) session.trackedPlayerIds = new ArrayList<>();
        if (session.cameraAffectedPlayers == null) session.cameraAffectedPlayers = new ArrayList<>();
        if (session.replayCamPos == null) session.replayCamPos = new ArrayList<>();
        if (session.replayCamRot == null) session.replayCamRot = new ArrayList<>();
        if (session.easeTypes == null || session.easeTypes.isEmpty()) session.easeTypes = new ArrayList<>(ReplaySession.DEFAULT_EASE_TYPES);
        if (session.skinTypes == null || session.skinTypes.isEmpty()) session.skinTypes = new ArrayList<>(ReplaySession.DEFAULT_SKIN_TYPES);
        if (session.capeTypes == null || session.capeTypes.isEmpty()) session.capeTypes = new ArrayList<>(ReplaySession.DEFAULT_CAPE_TYPES);
        if (session.soundIds == null || session.soundIds.isEmpty()) session.soundIds = new ArrayList<>(ReplaySession.DEFAULT_SOUND_IDS);
        if (session.twoPartBlocks == null || session.twoPartBlocks.isEmpty()) session.twoPartBlocks = new ArrayList<>(ReplaySession.DEFAULT_TWO_PART_BLOCKS);
        session.state = ReplayStates.DEFAULT;
        session.nextStateData = null;
        session.editingCamIndex = -1;
    }

    /**
     * Mirrors loadFromDB(): restores settings and every recorded player's timelines for the build.
     *
     * @return the restored live session, or {@code null} if the build does not exist
     */
    public ReplaySession loadFromDB(Player player, String buildName) {
        UUID playerId = player.getUniqueId();
        PlayerFile file = storage.file(playerId);
        SavedSession saved = file.sessions.get(buildName);
        if (saved == null) {
            return null;
        }
        ReplaySession session = saved.settings;
        if (session == null) {
            session = new ReplaySession();
        }
        sanitizeTransient(session);
        session.buildName = buildName;
        session.isReplayActive = false;
        session.currentTick = 0;

        // Resolve tracked players against online players (keep their ids).
        List<String> resolved = new ArrayList<>();
        for (String id : session.trackedPlayerIds) {
            resolved.add(id);
        }
        session.trackedPlayerIds = resolved;
        if (session.replayController == null || session.replayController.isEmpty()) {
            session.replayController = playerId.toString();
        }
        if (session.cameraFocusPlayer == null || session.cameraFocusPlayer.isEmpty()) {
            session.cameraFocusPlayer = playerId.toString();
        }

        // Clear maps for all recorded player ids, then reload them.
        session.replayBlockStateMap.clear();
        session.replayBlockInteractionAfterMap.clear();
        session.replayBlockInteractionBeforeMap.clear();
        session.replayPositionDataMap.clear();
        session.replayRotationDataMap.clear();
        session.replayActionDataMap.clear();
        session.replayEntityDataMap.clear();
        session.replayEquipmentDataMap.clear();
        session.replayAmbientEntityMap.clear();
        session.trackedPlayerJoinTicks.clear();
        session.playerDamageEventsMap.clear();
        session.playerItemUseDataMap.clear();
        session.allRecordedPlayerIds = new LinkedHashSet<>();
        session.recordedPlayerNames = new LinkedHashMap<>();

        for (String recordedId : saved.allRecordedPlayerIds) {
            session.allRecordedPlayerIds.add(recordedId);
            SavedPlayerData data = saved.players.get(recordedId);
            if (data == null) {
                session.initializePlayerMaps(recordedId);
                continue;
            }
            session.replayBlockStateMap.put(recordedId, data.blockStateData);
            session.replayPositionDataMap.put(recordedId, data.positionData);
            session.replayRotationDataMap.put(recordedId, data.rotationData);
            session.replayActionDataMap.put(recordedId, data.actionData);
            session.replayBlockInteractionAfterMap.put(recordedId, data.interactionAfterData);
            session.replayBlockInteractionBeforeMap.put(recordedId, data.interactionBeforeData);
            PlaybackEntityData playbackEntity = data.playbackEntityData == null ? new PlaybackEntityData() : data.playbackEntityData;
            playbackEntity.customEntity = null;
            session.replayEntityDataMap.put(recordedId, playbackEntity);
            session.replayEquipmentDataMap.put(recordedId, data.equipmentData);
            session.replayAmbientEntityMap.put(recordedId, data.ambientEntities == null ? new LinkedHashMap<>() : data.ambientEntities);
            for (AmbientEntityRec ambient : session.replayAmbientEntityMap.get(recordedId).values()) {
                ambient.replayEntity = null;
                ambient.owned = false;
            }
            TrackedJoin join = data.join == null ? new TrackedJoin(0, null) : data.join;
            session.trackedPlayerJoinTicks.put(recordedId, join);
            if (join.name != null) {
                session.recordedPlayerNames.put(recordedId, join.name);
            }
            if (data.damageEvents != null && !data.damageEvents.isEmpty()) {
                session.playerDamageEventsMap.put(recordedId, data.damageEvents);
            }
            if (data.itemUseEvents != null && !data.itemUseEvents.isEmpty()) {
                session.playerItemUseDataMap.put(recordedId, data.itemUseEvents);
            }
        }
        sessions.put(playerId, session);
        return session;
    }

    public boolean deleteFromDB(UUID playerId, String buildName) {
        PlayerFile file = storage.file(playerId);
        if (file.sessions.remove(buildName) != null) {
            storage.save(playerId);
            return true;
        }
        return false;
    }

    public List<String> listBuilds(UUID playerId) {
        return new ArrayList<>(storage.file(playerId).sessions.keySet());
    }

    public void deleteAllBuilds(UUID playerId) {
        PlayerFile file = storage.file(playerId);
        file.sessions.clear();
        storage.save(playerId);
    }

    public ReplayStorage storage() {
        return storage;
    }

    /** Resolves an online player by stored id string. */
    public Player onlinePlayer(String id, org.powernukkitx.Server server) {
        if (id == null) {
            return null;
        }
        try {
            return server.getPlayer(UUID.fromString(id)).orElse(null);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
