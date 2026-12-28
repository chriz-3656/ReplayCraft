package org.replaycraft.engine;

import org.powernukkitx.Player;
import org.powernukkitx.Server;
import org.powernukkitx.block.Block;
import org.powernukkitx.entity.Entity;
import org.powernukkitx.inventory.HumanInventory;
import org.powernukkitx.item.Item;
import org.powernukkitx.level.Level;
import org.powernukkitx.level.Location;
import org.powernukkitx.level.Position;
import org.powernukkitx.math.Vector3;
import org.replaycraft.ReplayCraftPlugin;
import org.replaycraft.core.BlockUtil;
import org.replaycraft.core.Text;
import org.replaycraft.core.WorldActions;
import org.replaycraft.model.ActionData;
import org.replaycraft.model.AmbientEntityRec;
import org.replaycraft.model.AmbientTick;
import org.replaycraft.model.BlockChange;
import org.replaycraft.model.BlockStateData;
import org.replaycraft.model.CameraPosPoint;
import org.replaycraft.model.CameraRotPoint;
import org.replaycraft.model.DamageRecord;
import org.replaycraft.model.EquipEntry;
import org.replaycraft.model.EquipmentData;
import org.replaycraft.model.InteractionAfterData;
import org.replaycraft.model.InteractionBeforeData;
import org.replaycraft.model.ItemUseRecord;
import org.replaycraft.model.PlaybackEntityData;
import org.replaycraft.model.PositionData;
import org.replaycraft.model.ReplaySession;
import org.replaycraft.model.ReplayStates;
import org.replaycraft.model.RotationData;
import org.replaycraft.model.SkinRecord;
import org.replaycraft.model.TrackedJoin;
import org.replaycraft.model.Vec2;
import org.replaycraft.model.Vec3;
import org.replaycraft.session.SessionManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Native port of the ReplayCraft single-tick loop (main.js) plus every session control action
 * (start, pause, resume, save, load, playback, preview, camera setup and frame loading).
 */
public class ReplayEngine {
    private static final int TRACK_RADIUS = 16;

    private final ReplayCraftPlugin plugin;
    private final Server server;
    private final SessionManager sessions;
    private final Map<Long, String> lastEquip = new HashMap<>();
    private final Map<UUID, FlightState> flightStates = new HashMap<>();

    public ReplayEngine(ReplayCraftPlugin plugin) {
        this.plugin = plugin;
        this.server = plugin.getServer();
        this.sessions = plugin.sessions();
    }

    private static final class FlightState {
        final double x;
        final double y;
        final double z;
        final int gameMode;

        FlightState(double x, double y, double z, int gameMode) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.gameMode = gameMode;
        }
    }

    // ================================================================== tick loop
    public void tick() {
        List<UUID> keys = new ArrayList<>(sessions.sessions().keySet());
        for (UUID key : keys) {
            ReplaySession session = sessions.sessions().get(key);
            if (session == null) {
                continue;
            }
            try {
                tickSession(key, session);
            } catch (Throwable t) {
                plugin.getLogger().warning("ReplayCraft tick error for " + key + ": " + t);
            }
        }
    }

    private void tickSession(UUID controllerId, ReplaySession session) {
        Player controller = server.getPlayer(controllerId).orElse(null);
        if (controller == null || !controller.isOnline()) {
            return;
        }
        List<Player> tracked = WorldActions.trackedPlayers(server, session);
        if (tracked.isEmpty()) {
            tracked.add(controller);
        }
        String state = session.state == null ? ReplayStates.DEFAULT : session.state;
        boolean isView = ReplayStates.VIEW_START_REP.equals(state);
        boolean isPlayback = ReplayStates.REC_START_REP.equals(state);
        boolean isRecording = ReplayStates.REC_PENDING.equals(state);
        boolean isReplaying = isView || isPlayback;

        // --- Recording Timer ---
        if (isRecording) {
            session.recordingEndTick++;
        }

        // --- Handle End of Replay ---
        if (isView && session.currentTick >= session.recordingEndTick - 1) {
            session.state = ReplayStates.REC_SAVED;
            for (Player p : tracked) {
                session.isReplayActive = false;
                finishReplayArtifacts(session, p, false);
            }
            session.currentTick = 0;
            plugin.menus().openStateMenu(controller);
            return;
        } else if (isPlayback && session.currentTick >= session.recordingEndTick - 1) {
            session.state = ReplayStates.REC_COMPLETED;
            boolean showCameraSetup = session.showCameraSetupUI;
            session.showCameraSetupUI = false;
            for (Player p : tracked) {
                session.isReplayActive = false;
                session.isFollowCamActive = false;
                session.isTopDownFixedCamActive = false;
                session.isTopDownDynamicCamActive = false;
                finishReplayArtifacts(session, p, true);
            }
            session.currentTick = 0;
            plugin.menus().openCompletedMenu(controller, showCameraSetup);
            return;
        }

        // --- Block State Replay ---
        if (isReplaying && session.replayController != null) {
            Player replayController = WorldActions.onlinePlayer(server, session.replayController);
            if (replayController == null) {
                replayController = controller;
            }
            Level level = replayController.getLevel();
            for (String playerId : session.allRecordedPlayerIds) {
                BlockStateData playerData = session.replayBlockStateMap.get(playerId);
                BlockChange blockData = playerData == null ? null : playerData.blockStateChanges.get(session.currentTick);
                if (blockData != null) {
                    BlockUtil.applyChange(level, blockData);
                    if (blockData.isSingle()) {
                        WorldActions.playBlockSound(session, level, blockData, false);
                    }
                }
                InteractionAfterData interactionData = session.replayBlockInteractionAfterMap.get(playerId);
                BlockChange interactionBlock = interactionData == null ? null
                        : interactionData.blockSateAfterInteractions.get(session.currentTick);
                if (interactionBlock != null) {
                    BlockUtil.applyChange(level, interactionBlock);
                }
                InteractionBeforeData beforeInteractionData = session.replayBlockInteractionBeforeMap.get(playerId);
                BlockChange beforeBlock = beforeInteractionData == null ? null
                        : beforeInteractionData.blockStateBeforeInteractions.get(session.currentTick);
                if (beforeBlock != null) {
                    WorldActions.playBlockSound(session, level, beforeBlock, true);
                }
            }
        }

        // --- Position and Rotation Recording ---
        if (isRecording) {
            for (Player player : tracked) {
                String id = player.getUniqueId().toString();
                ensurePlayerMaps(session, id);
                PositionData pos = session.replayPositionDataMap.get(id);
                RotationData rot = session.replayRotationDataMap.get(id);
                pos.recordedPositions.add(new Vec3(player.getX(), player.getY(), player.getZ()));
                rot.recordedRotations.add(new Vec2(player.getPitch(), player.getYaw()));
                Vector3 velocity = player.getMotion();
                pos.recordedVelocities.add(new Vec3(velocity.getX(), velocity.getY(), velocity.getZ()));
            }
        }

        // --- Multiplayer Player Tracking ---
        if (isRecording && session.multiplayerRecording) {
            updateTrackedPlayers(session, controller);
        }

        // --- Action Recording ---
        if (isRecording) {
            for (Player player : tracked) {
                ActionData data = session.replayActionDataMap.get(player.getUniqueId().toString());
                if (data == null) {
                    continue;
                }
                data.isSneaking.add(flag(player.isSneaking()));
                data.isSleeping.add(flag(player.isSleeping()));
                data.isClimbing.add(flag(isClimbing(player)));
                data.isFalling.add(flag(isFalling(player)));
                data.isFlying.add(flag(player.isFlying()));
                data.isGliding.add(flag(player.isGliding()));
                data.isSprinting.add(flag(player.isSprinting()));
                data.isSwimming.add(flag(player.isSwimming()));
                Entity ridden = player.getRider();
                data.isRiding.add(flag(ridden != null));
                data.ridingTypeId.add(ridden == null ? null : ridden.getIdentifier());
                data.isCrawling.add(flag(player.isCrawling()));
            }
        }
        if (isReplaying && session.settingReplayType == 0) {
            applyActionPlayback(session);
        }

        // --- Ambient Entity Recording ---
        if (isRecording && session.entityRecordingEnabled) {
            recordAmbientEntities(session, tracked);
        }

        // --- Entity Spawning at join tick ---
        if (isReplaying && !ReplayStates.REC_SAVED.equals(session.state)) {
            for (String playerId : session.allRecordedPlayerIds) {
                TrackedJoin joinData = session.trackedPlayerJoinTicks.get(playerId);
                if (joinData == null) {
                    continue;
                }
                PlaybackEntityData entityData = session.replayEntityDataMap.get(playerId);
                Entity entity = entityData == null ? null : entityData.customEntity;
                boolean alive = entity != null && entity.isAlive() && !entity.isClosed();
                if (session.currentTick == joinData.joinTick && !alive && session.currentTick <= session.recordingEndTick) {
                    summonEntityFor(session, controller, playerId, joinData.name);
                }
            }
        }

        // --- Entity Positioning Playback ---
        if (isReplaying && session.settingReplayType == 0) {
            applyEntityPositionPlayback(session, controller);
        }

        // --- Ambient Entity Playback ---
        if (isReplaying && session.settingReplayType == 0) {
            applyAmbientPlayback(session, controller);
        }

        // --- Equipment Recording ---
        if (isRecording) {
            for (Player player : tracked) {
                EquipmentData data = session.replayEquipmentDataMap.get(player.getUniqueId().toString());
                if (data == null) {
                    continue;
                }
                HumanInventory inv = player.getInventory();
                recordEquip(data.weapon1, inv.getItemInMainHand());
                recordEquip(data.weapon2, inv.getItemInOffhand());
                recordEquip(data.armor1, inv.getArmorItem(0));
                recordEquip(data.armor2, inv.getArmorItem(1));
                recordEquip(data.armor3, inv.getArmorItem(2));
                recordEquip(data.armor4, inv.getArmorItem(3));
            }
        }

        // --- Equipment Playback ---
        if (isReplaying && session.settingReplayType == 0) {
            applyEquipPlayback(session);
            applyChargeItemPlayback(session);
            applyDamagePlayback(session);
        }

        // --- Camera Updates ---
        if (isReplaying) {
            if (session.settingCameraType == 1) {
                applyCinematicCamera(session);
            }
            updateFollowCameras(session);
        }

        // --- Advance Tick ---
        if (isReplaying) {
            session.currentTick++;
        }

        // --- Playback HUD Updates ---
        if (isReplaying && session.playbackHUD != null && session.playbackHUD.isVisible) {
            updateHud(session, controller);
        }
    }

    private static int flag(boolean value) {
        return value ? 1 : 0;
    }

    private void ensurePlayerMaps(ReplaySession session, String id) {
        session.replayBlockStateMap.putIfAbsent(id, new BlockStateData());
        session.replayBlockInteractionAfterMap.putIfAbsent(id, new InteractionAfterData());
        session.replayBlockInteractionBeforeMap.putIfAbsent(id, new InteractionBeforeData());
        session.replayPositionDataMap.putIfAbsent(id, new PositionData());
        session.replayRotationDataMap.putIfAbsent(id, new RotationData());
        session.replayActionDataMap.putIfAbsent(id, new ActionData());
        session.replayEntityDataMap.putIfAbsent(id, new PlaybackEntityData());
        session.replayAmbientEntityMap.putIfAbsent(id, new LinkedHashMap<>());
        session.replayEquipmentDataMap.putIfAbsent(id, new EquipmentData());
        session.allRecordedPlayerIds.add(id);
    }

    private boolean isClimbing(Player player) {
        Level level = player.getLevel();
        for (int dy = 0; dy <= 1; dy++) {
            try {
                Block block = level.getBlock(player.getFloorX(), player.getFloorY() + dy, player.getFloorZ());
                if (block != null) {
                    String id = block.getId().toLowerCase(Locale.ROOT);
                    if (id.contains("ladder") || id.contains("vine") || id.contains("scaffolding")) {
                        return true;
                    }
                }
            } catch (Throwable ignored) {
                break;
            }
        }
        return false;
    }

    private boolean isFalling(Player player) {
        if (player.isOnGround() || player.isFlying() || player.isSwimming() || player.isGliding()) {
            return false;
        }
        return player.getMotion().getY() < -0.01;
    }

    private void finishReplayArtifacts(ReplaySession session, Player player, boolean clearCamera) {
        if (clearCamera) {
            try {
                player.getCamera().clear();
            } catch (Throwable ignored) {
                // Camera might not be active.
            }
        }
        WorldActions.clearStructure(player, session);
        WorldActions.removeEntities(player, true);
        WorldActions.cleanupAmbientEntities(session);
        WorldActions.cleanupReplayEntities(session);
        lastEquip.clear();
    }

    private void updateTrackedPlayers(ReplaySession session, Player controller) {
        List<Player> current = WorldActions.trackedPlayers(server, session);
        Player main = current.isEmpty() ? controller : current.get(0);
        if (main == null || !main.isOnline()) {
            return;
        }
        List<Player> nearby = new ArrayList<>();
        for (Player candidate : server.getOnlinePlayers().values()) {
            if (candidate.getUniqueId().equals(main.getUniqueId()) || !candidate.isOnline()) {
                continue;
            }
            if (candidate.getLevel() != main.getLevel()) {
                continue;
            }
            double distSq = candidate.distanceSquared(main);
            if (distSq > (double) TRACK_RADIUS * TRACK_RADIUS) {
                continue;
            }
            ReplaySession other = sessions.getSession(candidate.getUniqueId());
            if (other != null && (ReplayStates.REC_PENDING.equals(other.state) || ReplayStates.REC_PAUSED.equals(other.state))) {
                continue;
            }
            nearby.add(candidate);
        }
        List<Player> newTracked = new ArrayList<>();
        newTracked.add(main);
        newTracked.addAll(nearby);
        List<String> oldIds = new ArrayList<>(session.trackedPlayerIds);
        List<String> newIds = new ArrayList<>();
        for (Player p : newTracked) {
            newIds.add(p.getUniqueId().toString());
        }
        if (new LinkedHashSet<>(oldIds).equals(new LinkedHashSet<>(newIds)) && oldIds.size() == newIds.size()) {
            return;
        }
        session.trackedPlayerIds = newIds;
        for (Player p : newTracked) {
            String id = p.getUniqueId().toString();
            if (!oldIds.contains(id)) {
                ensurePlayerMaps(session, id);
                session.trackedPlayerJoinTicks.putIfAbsent(id, new TrackedJoin(session.recordingEndTick, p.getName()));
                session.recordedPlayerNames.put(id, p.getName());
            }
        }
    }

    private void applyActionPlayback(ReplaySession session) {
        for (String playerId : session.allRecordedPlayerIds) {
            TrackedJoin joinData = session.trackedPlayerJoinTicks.get(playerId);
            if (joinData == null) {
                continue;
            }
            int tickOffset = session.currentTick - joinData.joinTick;
            if (tickOffset < 0) {
                continue;
            }
            ActionData playerData = session.replayActionDataMap.get(playerId);
            PlaybackEntityData entityData = session.replayEntityDataMap.get(playerId);
            if (playerData == null || entityData == null || entityData.customEntity == null) {
                continue;
            }
            Entity entity = entityData.customEntity;
            if (entity.isClosed()) {
                continue;
            }
            try {
                entity.setSneaking(ActionData.at(playerData.isSneaking, tickOffset) == 1);
                entity.setSwimming(ActionData.at(playerData.isSwimming, tickOffset) == 1);
                entity.setSprinting(ActionData.at(playerData.isSprinting, tickOffset) == 1);
                entity.setCrawling(ActionData.at(playerData.isCrawling, tickOffset) == 1);
            } catch (Throwable ignored) {
                // Entity state flags are best-effort.
            }
        }
    }

    // ------------------------------------------------------------------ ambient recording / playback
    private void recordAmbientEntities(ReplaySession session, List<Player> tracked) {
        int tick = session.recordingEndTick;
        for (Player player : tracked) {
            String playerId = player.getUniqueId().toString();
            Map<String, AmbientEntityRec> playerMap = session.replayAmbientEntityMap.computeIfAbsent(playerId, k -> new LinkedHashMap<>());
            Set<String> seenThisTick = new LinkedHashSet<>();
            List<Entity> nearby;
            try {
                nearby = player.getLevel().getEntities(player.getPosition(), 16.0, false);
            } catch (Throwable t) {
                nearby = new ArrayList<>();
            }
            for (Entity entity : nearby) {
                String typeId = entity.getIdentifier();
                if (typeId == null || "minecraft:player".equals(typeId)
                        || typeId.startsWith("dbg:replayentity") || "dbg:rccampos".equals(typeId)) {
                    continue;
                }
                if (!entity.isAlive() || entity.isClosed()) {
                    continue;
                }
                String key = "entity:" + entity.getId();
                AmbientEntityRec entry = playerMap.get(key);
                if (entry == null) {
                    entry = new AmbientEntityRec();
                    entry.typeId = typeId;
                    entry.id = key;
                    entry.spawnTick = tick;
                    entry.lastSeenTick = tick;
                    entry.isProjectile = typeId.contains("arrow") || typeId.contains("trident") || typeId.contains("snowball")
                            || typeId.contains("egg") || typeId.contains("pearl") || typeId.contains("fireball")
                            || typeId.contains("potion") || typeId.contains("wither_skull") || typeId.contains("shulker_bullet");
                    Vector3 vel = entity.getMotion();
                    entry.velocity = new Vec3(vel.getX(), vel.getY(), vel.getZ());
                    playerMap.put(key, entry);
                }
                AmbientTick data = new AmbientTick();
                data.location = new Vec3(entity.getX(), entity.getY(), entity.getZ());
                data.rotation = new Vec2(entity.getPitch(), entity.getYaw());
                entry.recordedData.put(tick, data);
                entry.lastSeenTick = tick;
                seenThisTick.add(key);
            }
            for (Map.Entry<String, AmbientEntityRec> e : playerMap.entrySet()) {
                AmbientEntityRec data = e.getValue();
                if (!seenThisTick.contains(e.getKey()) && data.despawnTick == null && data.lastSeenTick != tick) {
                    data.despawnTick = tick;
                }
            }
        }
    }

    private void applyAmbientPlayback(ReplaySession session, Player fallback) {
        Map.Entry<String, Map<String, AmbientEntityRec>> recorderEntry = null;
        for (Map.Entry<String, Map<String, AmbientEntityRec>> e : session.replayAmbientEntityMap.entrySet()) {
            recorderEntry = e;
            break;
        }
        if (recorderEntry == null) {
            return;
        }
        Player player = WorldActions.onlinePlayer(server, recorderEntry.getKey());
        if (player == null) {
            player = fallback;
        }
        if (player == null) {
            return;
        }
        Level level = player.getLevel();
        Map<String, AmbientEntityRec> ambientMap = recorderEntry.getValue();
        if (ambientMap == null) {
            return;
        }
        int tick = session.currentTick;
        for (Map.Entry<String, AmbientEntityRec> e : ambientMap.entrySet()) {
            String id = e.getKey();
            if (!id.startsWith("entity:")) {
                continue;
            }
            AmbientEntityRec data = e.getValue();
            if ("minecraft:item".equals(data.typeId) || "minecraft:xp_orb".equals(data.typeId)) {
                continue;
            }
            AmbientTick tickData = data.recordedData.get(tick);
            Entity entity = data.replayEntity;
            boolean valid = entity != null && entity.isAlive() && !entity.isClosed();
            if (!valid) {
                data.replayEntity = null;
                entity = null;
                if (tickData != null && tick >= data.spawnTick) {
                    if (data.isProjectile && tick != data.spawnTick) {
                        continue;
                    }
                    try {
                        if (data.isProjectile && tick == data.spawnTick && data.velocity != null && !data.typeId.contains("arrow")
                                && !data.typeId.contains("trident") && !data.typeId.contains("pearl")) {
                            // Keep projectiles simple: spawn as static entity at their first recorded frame.
                        }
                        Entity spawned = Entity.createEntity(data.typeId,
                                new Position(tickData.location.x, tickData.location.y, tickData.location.z, level));
                        if (spawned != null) {
                            spawned.setPersistent(false);
                            spawned.teleport(new Location(tickData.location.x, tickData.location.y, tickData.location.z,
                                    tickData.rotation.y, tickData.rotation.x, level));
                            data.replayEntity = spawned;
                            entity = spawned;
                            valid = true;
                            data.wasSpawned = true;
                        }
                    } catch (Throwable ignored) {
                        // Unknown or unspawnable entity type: skip it this tick.
                    }
                }
            }
            if (valid && tickData != null && !data.isProjectile) {
                try {
                    entity.teleport(new Location(tickData.location.x, tickData.location.y, tickData.location.z,
                            tickData.rotation.y, tickData.rotation.x, level));
                } catch (Throwable ignored) {
                    data.replayEntity = null;
                }
            }
            if (valid && data.hurtTicks != null && data.hurtTicks.containsKey(tick)) {
                Float dmg = data.hurtTicks.get(tick);
                if (dmg != null) {
                    try {
                        entity.attack(dmg);
                    } catch (Throwable ignored) {
                        // Damage replay is best-effort.
                    }
                }
            }
            if (valid && data.despawnTick != null && data.despawnTick == tick) {
                try {
                    entity.close();
                } catch (Throwable ignored) {
                    // Already removed.
                }
                data.replayEntity = null;
            }
        }
    }

    // ------------------------------------------------------------------ entity playback
    private boolean summonEntityFor(ReplaySession session, Player controller, String targetPlayerId, String name) {
        int modelId = 0;
        try {
            SkinRecord skin = sessions.storage().file(UUID.fromString(targetPlayerId)).skin;
            if (skin != null) {
                modelId = skin.model;
            }
        } catch (Throwable ignored) {
            // Player id may not be a UUID (legacy data); keep default Steve model.
        }
        Entity entity = WorldActions.summonReplayEntity(session, controller, targetPlayerId, name, modelId);
        return entity != null && entity.isAlive() && !entity.isClosed();
    }

    private void applyEntityPositionPlayback(ReplaySession session, Player controller) {
        for (String playerId : session.allRecordedPlayerIds) {
            TrackedJoin joinData = session.trackedPlayerJoinTicks.get(playerId);
            if (joinData == null) {
                continue;
            }
            PositionData pos = session.replayPositionDataMap.get(playerId);
            RotationData rot = session.replayRotationDataMap.get(playerId);
            PlaybackEntityData entityWrapper = session.replayEntityDataMap.get(playerId);
            Entity entity = entityWrapper == null ? null : entityWrapper.customEntity;
            boolean alive = entity != null && entity.isAlive() && !entity.isClosed();
            if (!alive) {
                if (!session.isReplayActive) {
                    continue;
                }
                if (controller == null || !controller.isOnline()) {
                    continue;
                }
                String name = joinData.name != null ? joinData.name : session.recordedPlayerNames.get(playerId);
                entity = summonEntityFor(session, controller, playerId, name) ? session.replayEntityDataMap.get(playerId).customEntity : null;
                if (entity == null) {
                    continue;
                }
            }
            if (pos == null || rot == null) {
                continue;
            }
            int tickOffset = session.currentTick - joinData.joinTick;
            if (tickOffset >= 0 && tickOffset < pos.recordedPositions.size() && tickOffset < rot.recordedRotations.size()) {
                Vec3 loc = pos.recordedPositions.get(tickOffset);
                Vec2 rotation = rot.recordedRotations.get(tickOffset);
                Level level = entity.getLevel();
                if (level == null) {
                    level = controller != null ? controller.getLevel() : null;
                }
                if (level != null) {
                    try {
                        entity.teleport(new Location(loc.x, loc.y, loc.z, rotation.y, rotation.x, level));
                    } catch (Throwable ignored) {
                        // Entity removed mid-tick.
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ equipment / items / damage
    private static void recordEquip(List<EquipEntry> list, Item item) {
        String current = WorldActions.itemIdOf(item);
        if (list.isEmpty() || !current.equals(list.get(list.size() - 1).item)) {
            list.add(new EquipEntry(0, current));
        }
    }

    /** Fixes the tick stamp for the just-appended equipment entries (called through recordEquipStamped). */
    private void recordEquipStamped(ReplaySession session, List<EquipEntry> list, Item item) {
        String current = WorldActions.itemIdOf(item);
        if (list.isEmpty() || !current.equals(list.get(list.size() - 1).item)) {
            list.add(new EquipEntry(session.recordingEndTick, current));
        }
    }

    private void applyEquipPlayback(ReplaySession session) {
        for (String playerId : session.allRecordedPlayerIds) {
            EquipmentData data = session.replayEquipmentDataMap.get(playerId);
            PlaybackEntityData entityData = session.replayEntityDataMap.get(playerId);
            if (data == null || entityData == null || entityData.customEntity == null) {
                continue;
            }
            Entity entity = entityData.customEntity;
            if (entity.isClosed()) {
                continue;
            }
            TrackedJoin joinData = session.trackedPlayerJoinTicks.get(playerId);
            int joinTick = joinData == null ? 0 : joinData.joinTick;
            int tickOffset = session.currentTick - joinTick;
            if (tickOffset < 0) {
                continue;
            }
            String w1 = EquipmentData.itemAt(data.weapon1, tickOffset);
            String w2 = EquipmentData.itemAt(data.weapon2, tickOffset);
            String a1 = EquipmentData.itemAt(data.armor1, tickOffset);
            String a2 = EquipmentData.itemAt(data.armor2, tickOffset);
            String a3 = EquipmentData.itemAt(data.armor3, tickOffset);
            String a4 = EquipmentData.itemAt(data.armor4, tickOffset);
            String signature = WorldActions.equipmentSignature(w1, w2, a1, a2, a3, a4);
            Long entityId = entity.getId();
            if (!signature.equals(lastEquip.get(entityId))) {
                WorldActions.applyEquipment(entity, w1, w2, a1, a2, a3, a4);
                lastEquip.put(entityId, signature);
            }
        }
    }

    private void applyChargeItemPlayback(ReplaySession session) {
        for (String playerId : session.allRecordedPlayerIds) {
            List<ItemUseRecord> uses = session.playerItemUseDataMap.get(playerId);
            if (uses == null || uses.isEmpty()) {
                continue;
            }
            PlaybackEntityData entityData = session.replayEntityDataMap.get(playerId);
            if (entityData == null || entityData.customEntity == null || entityData.customEntity.isClosed()) {
                continue;
            }
            Entity attackerEntity = entityData.customEntity;
            for (ItemUseRecord event : uses) {
                if (event == null || event.endTime <= 0) {
                    continue;
                }
                if (session.currentTick == event.endTime && attackerEntity instanceof org.powernukkitx.entity.EntityHuman human) {
                    try {
                        human.getInventory().setItemInMainHand(WorldActions.itemFor(event.typeId));
                    } catch (Throwable ignored) {
                        // Ignore entity inventory failures.
                    }
                }
            }
        }
    }

    private void applyDamagePlayback(ReplaySession session) {
        for (String playerId : session.allRecordedPlayerIds) {
            List<DamageRecord> events = session.playerDamageEventsMap.get(playerId);
            if (events == null || events.isEmpty()) {
                continue;
            }
            for (DamageRecord event : events) {
                if (event == null || event.hurtTick != session.currentTick) {
                    continue;
                }
                PlaybackEntityData attackerData = session.replayEntityDataMap.get(event.playerID);
                PlaybackEntityData victimData = session.replayEntityDataMap.get(event.VictimID);
                Entity victim = victimData == null ? null : victimData.customEntity;
                if (victim == null || victim.isClosed()) {
                    continue;
                }
                try {
                    victim.attack(event.DamageDealt);
                } catch (Throwable ignored) {
                    // Damage playback is cosmetic.
                }
            }
        }
    }

    // ------------------------------------------------------------------ camera
    private void applyCinematicCamera(ReplaySession session) {
        List<CameraPosPoint> camPos = session.replayCamPos;
        if (camPos == null || camPos.isEmpty()) {
            return;
        }
        int startPoint = Math.min(Math.max(session.cameraStartPoint, 0), camPos.size() - 1);
        int baseTick = camPos.get(startPoint).tick;
        int elapsed = session.currentTick - session.cameraBasePlaybackTick;
        if (!session.cameraInitialApplied) {
            CameraPosPoint first = camPos.get(startPoint);
            Vec2 rot = cameraRotation(session, startPoint);
            applyFreeCameraToAffected(session, first.position, (float) rot.x, (float) rot.y);
            session.cameraInitialApplied = true;
        }
        for (int i = startPoint; i < camPos.size() - 1; i++) {
            CameraPosPoint from = camPos.get(i);
            int relativeTick = from.tick - baseTick;
            if (elapsed >= relativeTick && !session.firedCameraTransitions.contains(i)) {
                session.firedCameraTransitions.add(i);
                CameraPosPoint to = camPos.get(i + 1);
                Vec2 toRot = cameraRotation(session, i + 1);
                applyFreeCameraToAffected(session, to.position, (float) toRot.x, (float) toRot.y);
                double distance = distance(from.position, to.position);
                double easeTime = to.instant ? 0.05 : Math.max((to.tick - from.tick) / 20.0, 0.05);
                session.currentCamTransitionData.put("fromIndex", i);
                session.currentCamTransitionData.put("toIndex", i + 1);
                session.currentCamTransitionData.put("startTick", from.tick);
                session.currentCamTransitionData.put("endTick", to.tick);
                session.currentCamTransitionData.put("easeTime", easeTime);
                session.currentCamTransitionData.put("speedBPS", distance / easeTime);
            }
        }
    }

    private Vec2 cameraRotation(ReplaySession session, int index) {
        if (session.replayCamRot != null && index >= 0 && index < session.replayCamRot.size()
                && session.replayCamRot.get(index).rotation != null) {
            return session.replayCamRot.get(index).rotation;
        }
        return new Vec2();
    }

    private List<Player> cameraTargets(ReplaySession session) {
        List<Player> targets = new ArrayList<>();
        if (session.cameraAffectedPlayers != null) {
            for (String id : session.cameraAffectedPlayers) {
                Player p = WorldActions.onlinePlayer(server, id);
                if (p != null && !targets.contains(p)) {
                    targets.add(p);
                }
            }
        }
        if (targets.isEmpty() && session.replayController != null) {
            Player p = WorldActions.onlinePlayer(server, session.replayController);
            if (p != null) {
                targets.add(p);
            }
        }
        return targets;
    }

    private void applyFreeCameraToAffected(ReplaySession session, Vec3 position, float pitch, float yaw) {
        if (position == null) {
            return;
        }
        Vector3 pos = new Vector3(position.x, position.y, position.z);
        for (Player p : cameraTargets(session)) {
            try {
                p.getCamera().setCamera("minecraft:free", pos, pitch, yaw);
            } catch (Throwable ignored) {
                // Camera packet failure should never break playback.
            }
        }
    }

    private void updateFollowCameras(ReplaySession session) {
        if (session.cameraFocusPlayer == null) {
            return;
        }
        PlaybackEntityData entityData = session.replayEntityDataMap.get(session.cameraFocusPlayer);
        if (entityData == null || entityData.customEntity == null || entityData.customEntity.isClosed()) {
            return;
        }
        Entity focus = entityData.customEntity;
        double baseX = focus.getX();
        double baseY = focus.getY();
        double baseZ = focus.getZ();
        double baseYaw = focus.getYaw();
        if (session.isFollowCamActive) {
            for (Player p : cameraTargets(session)) {
                try {
                    double eyeX = p.getX();
                    double eyeY = p.getY() + p.getEyeHeight();
                    double eyeZ = p.getZ();
                    double dx = baseX - eyeX;
                    double dy = (baseY + 1.5) - eyeY;
                    double dz = baseZ - eyeZ;
                    double horizontal = Math.sqrt(dx * dx + dz * dz);
                    float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                    float pitch = (float) -Math.toDegrees(Math.atan2(dy, horizontal));
                    p.getCamera().setCamera("minecraft:free", new Vector3(eyeX, eyeY, eyeZ), pitch, yaw);
                } catch (Throwable ignored) {
                    // Ignore.
                }
            }
        }
        if (session.isTopDownFixedCamActive) {
            Vector3 loc = new Vector3(baseX, baseY + session.topDownCamHight, baseZ);
            for (Player p : cameraTargets(session)) {
                try {
                    p.getCamera().setCamera("minecraft:free", loc, 90f, 0f);
                } catch (Throwable ignored) {
                    // Ignore.
                }
            }
        }
        if (session.isTopDownDynamicCamActive) {
            Vector3 loc = new Vector3(baseX, baseY + session.topDownCamHight, baseZ);
            float yaw = (float) baseYaw;
            for (Player p : cameraTargets(session)) {
                try {
                    p.getCamera().setCamera("minecraft:free", loc, 90f, yaw);
                } catch (Throwable ignored) {
                    // Ignore.
                }
            }
        }
    }

    private static double distance(Vec3 a, Vec3 b) {
        double dx = b.x - a.x;
        double dy = b.y - a.y;
        double dz = b.z - a.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private void updateHud(ReplaySession session, Player fallback) {
        String currentSec = String.format(Locale.ROOT, "%.1f", session.currentTick / 20.0);
        String totalSec = String.format(Locale.ROOT, "%.1f", session.recordingEndTick / 20.0);
        String camInfo = "";
        Object endTickObj = session.currentCamTransitionData.get("endTick");
        if (endTickObj instanceof Number endTickNum) {
            int endTick = endTickNum.intValue();
            if (endTick > session.currentTick || session.currentTick <= endTick) {
                Object fromIdx = session.currentCamTransitionData.get("fromIndex");
                Object toIdx = session.currentCamTransitionData.get("toIndex");
                Object easeTime = session.currentCamTransitionData.get("easeTime");
                Object speed = session.currentCamTransitionData.get("speedBPS");
                double ticksRemaining = Math.max(0, endTick - session.currentTick);
                double secsRemaining = ticksRemaining / 20.0;
                int toIndex = toIdx instanceof Number n ? n.intValue() : 0;
                int nextIndex = session.replayCamPos != null && toIndex + 1 < session.replayCamPos.size() ? toIndex + 1 : -1;
                String base = String.format(Locale.ROOT, "P%s->P%s %.1fs/%.1fs (%.1f B/s)",
                        fromIdx, toIdx, secsRemaining, easeTime instanceof Number e ? e.doubleValue() : 0.0,
                        speed instanceof Number s ? s.doubleValue() : 0.0);
                if (session.playbackHUD.compactMode) {
                    camInfo = " | " + base + (nextIndex >= 0 ? " | Next: P" + nextIndex : "");
                } else {
                    camInfo = "\nCamera Transition\nFrom: P" + fromIdx + "\nTo: P" + toIdx
                            + String.format(Locale.ROOT, "\nTime: %.1fs / %.1fs\nSpeed: %.1f B/s",
                            secsRemaining, easeTime instanceof Number e2 ? e2.doubleValue() : 0.0,
                            speed instanceof Number s2 ? s2.doubleValue() : 0.0)
                            + (nextIndex >= 0 ? "\nNext: P" + nextIndex : "");
                }
            }
        }
        String text = currentSec + "s / " + totalSec + "s" + camInfo;
        Player viewer = WorldActions.onlinePlayer(server, session.replayController);
        if (viewer == null) {
            viewer = fallback;
        }
        if (viewer == null) {
            return;
        }
        try {
            if (session.playbackHUD.elementToUse == 0) {
                viewer.sendActionBar(text);
            } else {
                viewer.sendTitle(text, "", 0, 20, 0);
            }
        } catch (Throwable ignored) {
            // HUD delivery is cosmetic.
        }
    }

    /** Starts cinematic/follow/top-down camera playback from the given camera point index. */
    public void startReplayCam(ReplaySession session, Player fallback, int startPoint) {
        if (session == null || session.settingCameraType == 0) {
            return;
        }
        if (session.replayCamPos == null || session.replayCamPos.isEmpty() || startPoint < 0 || startPoint >= session.replayCamPos.size()) {
            if (session.textPrompt && fallback != null) {
                fallback.sendMessage(Text.rc("No camera points found."));
            }
            return;
        }
        session.cameraStartPoint = startPoint;
        session.cameraBasePlaybackTick = session.currentTick;
        session.firedCameraTransitions.clear();
        session.cameraInitialApplied = false;
        session.isFollowCamActive = false;
        session.isTopDownFixedCamActive = false;
        session.isTopDownDynamicCamActive = false;
        session.currentCamTransitionData.clear();
        switch (session.settingCameraType) {
            case 1 -> {
                CameraPosPoint first = session.replayCamPos.get(startPoint);
                Vec2 rot = cameraRotation(session, startPoint);
                applyFreeCameraToAffected(session, first.position, (float) rot.x, (float) rot.y);
                session.cameraInitialApplied = true;
            }
            case 2 -> session.isFollowCamActive = true;
            case 3 -> session.isTopDownFixedCamActive = true;
            case 4 -> session.isTopDownDynamicCamActive = true;
            default -> {
            }
        }
    }

    // ================================================================== session controls
    public ReplaySession getOrCreate(Player player) {
        return sessions.getOrCreateSession(player);
    }

    /** Resets the controller's data and drops all guest data (reset-replay.js). */
    public void resetRec(Player player, ReplaySession session) {
        String controllerId = player.getUniqueId().toString();
        for (String mapId : new ArrayList<>(session.replayBlockStateMap.keySet())) {
            if (!mapId.equals(controllerId)) session.replayBlockStateMap.remove(mapId);
        }
        for (String mapId : new ArrayList<>(session.replayBlockInteractionAfterMap.keySet())) {
            if (!mapId.equals(controllerId)) session.replayBlockInteractionAfterMap.remove(mapId);
        }
        for (String mapId : new ArrayList<>(session.replayBlockInteractionBeforeMap.keySet())) {
            if (!mapId.equals(controllerId)) session.replayBlockInteractionBeforeMap.remove(mapId);
        }
        for (String mapId : new ArrayList<>(session.replayPositionDataMap.keySet())) {
            if (!mapId.equals(controllerId)) session.replayPositionDataMap.remove(mapId);
        }
        for (String mapId : new ArrayList<>(session.replayRotationDataMap.keySet())) {
            if (!mapId.equals(controllerId)) session.replayRotationDataMap.remove(mapId);
        }
        for (String mapId : new ArrayList<>(session.replayActionDataMap.keySet())) {
            if (!mapId.equals(controllerId)) session.replayActionDataMap.remove(mapId);
        }
        for (String mapId : new ArrayList<>(session.replayEntityDataMap.keySet())) {
            if (!mapId.equals(controllerId)) session.replayEntityDataMap.remove(mapId);
        }
        for (String mapId : new ArrayList<>(session.replayAmbientEntityMap.keySet())) {
            if (!mapId.equals(controllerId)) session.replayAmbientEntityMap.remove(mapId);
        }
        for (String mapId : new ArrayList<>(session.replayEquipmentDataMap.keySet())) {
            if (!mapId.equals(controllerId)) session.replayEquipmentDataMap.remove(mapId);
        }
        for (String mapId : new ArrayList<>(session.trackedPlayerJoinTicks.keySet())) {
            if (!mapId.equals(controllerId)) session.trackedPlayerJoinTicks.remove(mapId);
        }
        for (String mapId : new ArrayList<>(session.playerDamageEventsMap.keySet())) {
            if (!mapId.equals(controllerId)) session.playerDamageEventsMap.remove(mapId);
        }
        for (String mapId : new ArrayList<>(session.playerItemUseDataMap.keySet())) {
            if (!mapId.equals(controllerId)) session.playerItemUseDataMap.remove(mapId);
        }
        for (String mapId : new ArrayList<>(session.recordedPlayerNames.keySet())) {
            if (!mapId.equals(controllerId)) session.recordedPlayerNames.remove(mapId);
        }

        session.replayController = null;
        session.isReplayActive = false;
        session.recordingEndTick = 0;
        session.currentTick = 0;
        session.replaySpeed = 1;
        session.targetFrameTick = 0;
        session.frameLoaded = false;

        session.replayBlockStateMap.put(controllerId, new BlockStateData());
        session.replayBlockInteractionAfterMap.put(controllerId, new InteractionAfterData());
        session.replayBlockInteractionBeforeMap.put(controllerId, new InteractionBeforeData());
        session.replayPositionDataMap.put(controllerId, new PositionData());
        session.replayRotationDataMap.put(controllerId, new RotationData());
        session.replayActionDataMap.put(controllerId, new ActionData());
        PlaybackEntityData entityData = new PlaybackEntityData();
        entityData.customEntity = null;
        session.replayEntityDataMap.put(controllerId, entityData);
        session.replayAmbientEntityMap.put(controllerId, new LinkedHashMap<>());
        session.replayEquipmentDataMap.put(controllerId, new EquipmentData());
        session.trackedPlayerJoinTicks.put(controllerId, new TrackedJoin(0, player.getName()));
        session.playerDamageEventsMap.remove(controllerId);
        session.playerItemUseDataMap.remove(controllerId);
        session.recordedPlayerNames.put(controllerId, player.getName());
        session.allRecordedPlayerIds.clear();
        session.allRecordedPlayerIds.add(controllerId);
        session.trackedPlayerIds = new ArrayList<>();
        if (!session.trackedPlayerIds.contains(controllerId)) {
            session.trackedPlayerIds.add(controllerId);
        }
    }

    /** Starts recording under {@code buildInput} (set-buildname.js + start-replay-recording.js). */
    public void startRecording(Player player, String buildInput) {
        ReplaySession session = getOrCreate(player);
        String trimmed = buildInput == null ? "" : buildInput.trim();
        session.buildName = "rcData" + trimmed;
        session.userInput = trimmed;
        session.playerName = player.getName();
        String controllerId = player.getUniqueId().toString();
        if (!session.trackedPlayerIds.contains(controllerId)) {
            session.trackedPlayerIds.add(0, controllerId);
        }
        for (Player p : WorldActions.trackedPlayers(server, session)) {
            WorldActions.removeEntities(p, false);
        }
        resetRec(player, session);
        session.state = ReplayStates.REC_PENDING;
        session.replayController = controllerId;
        session.cameraFocusPlayer = controllerId;
        session.cameraAffectedPlayers = new ArrayList<>();
        if (session.multiPlayerReplayEnabled) {
            session.cameraAffectedPlayers.addAll(session.trackedPlayerIds);
        } else {
            session.cameraAffectedPlayers.add(controllerId);
        }
        session.trackedPlayerJoinTicks.put(controllerId, new TrackedJoin(0, player.getName()));
        if (session.textPrompt) {
            player.sendMessage(Text.rc("Recording started for build " + Text.YELLOW + trimmed + Text.WHITE + "."));
        }
    }

    public void doPause(Player player) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Text.rcError("Error: No replay session found for you."));
            return;
        }
        session.state = ReplayStates.REC_PAUSED;
        if (session.textPrompt) {
            player.sendMessage(Text.rc("Recording paused."));
        }
    }

    public void doResume(Player player) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Text.rcError("Error: No replay session found for you."));
            return;
        }
        session.state = ReplayStates.REC_PENDING;
        session.replayController = player.getUniqueId().toString();
        if (session.textPrompt) {
            player.sendMessage(Text.rc("Recording resumed."));
        }
    }

    public void doSave(Player player) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Text.rcError("Error: No replay session found for you."));
            return;
        }
        session.state = ReplayStates.REC_SAVED;
        if (session.textPrompt) {
            player.sendMessage(Text.rc("Recording saved successfully."));
        }
        for (Player p : WorldActions.trackedPlayers(server, session)) {
            WorldActions.clearStructure(p, session);
        }
        WorldActions.cleanupReplayEntities(session);
        sessions.saveSession(player, session);
    }

    public void doSaveReset(Player player) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Text.rcError("Error: No replay session found for you."));
            return;
        }
        if (session.isReplayActive) {
            if (session.textPrompt) {
                player.sendMessage(Text.rc("Please wait for the replay or preview to complete."));
            }
            return;
        }
        resetCamSetup(session, player, true);
        session.state = ReplayStates.DEFAULT;
        WorldActions.clearStructure(player, session);
        WorldActions.removeEntities(player, false);
        WorldActions.cleanupReplayEntities(session);
        WorldActions.cleanupAmbientEntities(session);
        WorldActions.loadBlocksUpToTick(session.recordingEndTick, session, player.getUniqueId().toString(), player.getLevel());
        resetRec(player, session);
        plugin.menus().openStateMenu(player);
    }

    public void deletePro(Player player) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Text.rcError("Error: No replay session found for you."));
            return;
        }
        if (session.isReplayActive) {
            if (session.textPrompt) {
                player.sendMessage(Text.rc("Please wait for the replay or preview to complete."));
            }
            return;
        }
        resetCamSetup(session, player, true);
        session.state = ReplayStates.DEFAULT;
        for (Player p : WorldActions.trackedPlayers(server, session)) {
            WorldActions.removeEntities(p, false);
            WorldActions.clearStructure(p, session);
        }
        WorldActions.cleanupReplayEntities(session);
        WorldActions.cleanupAmbientEntities(session);
        resetRec(player, session);
        plugin.menus().openStateMenu(player);
    }

    public void resetCamSetup(ReplaySession session, Player player, boolean announce) {
        if (session == null) {
            return;
        }
        for (Player p : WorldActions.trackedPlayers(server, session)) {
            WorldActions.clearStructure(p, session);
            WorldActions.removeEntities(p, false);
        }
        session.isReplayActive = false;
        session.frameLoaded = false;
        session.replayCamPos = new ArrayList<>();
        session.replayCamRot = new ArrayList<>();
        session.targetFrameTick = 0;
        session.startingValueTick = 0;
        session.startingValueSecs = 0;
        session.startingValueMins = 0;
        session.startingValueHrs = 0;
        if (announce && player != null) {
            player.sendMessage(Text.rc("Interaction successful."));
        }
    }

    // ------------------------------------------------------------------ loading
    public ReplaySession loadFromDB(Player player, String buildName, boolean showUI) {
        ReplaySession session = sessions.loadFromDB(player, buildName);
        if (session == null) {
            player.sendMessage(Text.rcError("Failed to restore settings: No data found using buildName: " + buildName));
            return null;
        }
        String controllerId = player.getUniqueId().toString();
        if (session.trackedPlayerIds == null || session.trackedPlayerIds.isEmpty()) {
            session.trackedPlayerIds = new ArrayList<>();
            session.trackedPlayerIds.add(controllerId);
        }
        if (session.replayController == null || session.replayController.isEmpty()) {
            session.replayController = controllerId;
        }
        if (session.cameraFocusPlayer == null || session.cameraFocusPlayer.isEmpty()) {
            session.cameraFocusPlayer = session.replayController;
        }
        if (session.cameraAffectedPlayers == null) {
            session.cameraAffectedPlayers = new ArrayList<>();
        }
        if (session.cameraAffectedPlayers.isEmpty()) {
            session.cameraAffectedPlayers.add(session.replayController);
        }
        player.sendMessage(Text.rc("Replay " + Text.YELLOW + buildName.replaceFirst("^rcData", "") + Text.WHITE + " loaded."));
        if (showUI) {
            plugin.menus().openStateMenu(player);
        }
        return session;
    }

    // ------------------------------------------------------------------ playback
    public void doReplay(Player player, int pointIndex) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Text.rcError("Error: No replay session found for you."));
            return;
        }
        if (session.isReplayActive) {
            if (session.textPrompt) {
                player.sendMessage(Text.rc("Replay is already in progress."));
            }
            return;
        }
        String controllerId = session.replayController != null ? session.replayController : player.getUniqueId().toString();
        Player controller = WorldActions.onlinePlayer(server, controllerId);
        if (controller == null) {
            controller = player;
            controllerId = player.getUniqueId().toString();
            session.replayController = controllerId;
        }
        PositionData posData = session.replayPositionDataMap.get(controllerId);
        if (posData == null || posData.recordedPositions.isEmpty()) {
            player.sendMessage(Text.rcError("No recorded positions found for the replay controller."));
            return;
        }
        session.state = ReplayStates.REC_START_REP;
        session.isReplayActive = true;
        session.currentTick = 0;
        WorldActions.removeEntities(player, true);
        WorldActions.cleanupReplayEntities(session);
        WorldActions.cleanupAmbientEntities(session);
        lastEquip.clear();
        int startTick = Math.min(Math.max(session.targetFrameTick, 0), Math.max(posData.recordedPositions.size() - 1, 0));
        String targetId = player.getUniqueId().toString();
        if (!session.replayPositionDataMap.containsKey(targetId)) {
            targetId = controllerId;
        }
        TrackedJoin join = session.trackedPlayerJoinTicks.get(targetId);
        String name = join != null ? join.name : session.recordedPlayerNames.get(targetId);
        summonEntityFor(session, controller, targetId, name);
        // Apply the start frame immediately so the entity appears where preview left off.
        applyStartFrame(session, targetId, startTick);
        if (session.settingCameraType != 0) {
            startReplayCam(session, controller, Math.max(0, pointIndex));
        }
    }

    private void applyStartFrame(ReplaySession session, String targetId, int startTick) {
        PlaybackEntityData entityData = session.replayEntityDataMap.get(targetId);
        if (entityData == null || entityData.customEntity == null || entityData.customEntity.isClosed()) {
            return;
        }
        PositionData posData = session.replayPositionDataMap.get(targetId);
        RotationData rotData = session.replayRotationDataMap.get(targetId);
        if (posData == null || posData.recordedPositions.isEmpty() || startTick >= posData.recordedPositions.size()) {
            return;
        }
        Vec3 loc = posData.recordedPositions.get(startTick);
        Vec2 rot = rotData != null && startTick < rotData.recordedRotations.size() ? rotData.recordedRotations.get(startTick) : new Vec2();
        Entity entity = entityData.customEntity;
        Level level = entity.getLevel();
        if (level != null) {
            try {
                entity.teleport(new Location(loc.x, loc.y, loc.z, rot.y, rot.x, level));
            } catch (Throwable ignored) {
                // Next tick will position the entity anyway.
            }
        }
    }

    public void doViewReplay(Player player) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Text.rcError("Error: No replay session found for you."));
            return;
        }
        if (session.isReplayActive) {
            if (session.textPrompt) {
                player.sendMessage(Text.rc("Replay preview is already on."));
            }
            return;
        }
        String controllerId = session.replayController;
        if (controllerId == null || controllerId.isEmpty()) {
            player.sendMessage(Text.rcError("Error: No replay controller player found."));
            return;
        }
        Player controller = WorldActions.onlinePlayer(server, controllerId);
        if (controller == null) {
            controller = player;
            controllerId = player.getUniqueId().toString();
            session.replayController = controllerId;
        }
        PositionData posData = session.replayPositionDataMap.get(controllerId);
        if (posData == null || posData.recordedPositions.isEmpty()) {
            player.sendMessage(Text.rcError("Replay position data not found for controller player."));
            return;
        }
        session.state = ReplayStates.VIEW_START_REP;
        session.currentTick = 0;
        WorldActions.removeEntities(player, true);
        WorldActions.cleanupReplayEntities(session);
        WorldActions.cleanupAmbientEntities(session);
        lastEquip.clear();
        String targetId = player.getUniqueId().toString();
        if (!session.replayPositionDataMap.containsKey(targetId)) {
            targetId = controllerId;
        }
        TrackedJoin join = session.trackedPlayerJoinTicks.get(targetId);
        String name = join != null ? join.name : session.recordedPlayerNames.get(targetId);
        summonEntityFor(session, controller, targetId, name);
        applyStartFrame(session, targetId, Math.min(Math.max(session.targetFrameTick, 0), posData.recordedPositions.size() - 1));
        session.isReplayActive = true;
    }

    public void doStopReplay(Player player) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Text.rcError("Error: No replay session found for you."));
            return;
        }
        if (!session.isReplayActive) {
            if (session.textPrompt) {
                player.sendMessage(Text.rc("Replay is already stopped."));
            }
            return;
        }
        session.state = ReplayStates.REC_COMPLETED;
        if (session.settingReplayType == 0) {
            session.isFollowCamActive = false;
            session.isTopDownFixedCamActive = false;
            session.isTopDownDynamicCamActive = false;
            for (Player p : WorldActions.trackedPlayers(server, session)) {
                WorldActions.clearStructure(p, session);
                try {
                    p.getCamera().clear();
                } catch (Throwable ignored) {
                    // Ignore.
                }
            }
            WorldActions.cleanupReplayEntities(session);
            WorldActions.cleanupAmbientEntities(session);
            lastEquip.clear();
        }
        session.currentTick = 0;
        session.isReplayActive = false;
        if (session.textPrompt) {
            try {
                player.sendActionBar(Text.rc("Replay stopped."));
            } catch (Throwable ignored) {
                // Ignore.
            }
        }
    }

    public void doStopPreview(Player player) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Text.rcError("Error: No replay session found for you."));
            return;
        }
        if (session.isReplayActive) {
            if (session.textPrompt) {
                player.sendMessage(Text.rc("Replay preview stopped successfully."));
            }
            session.state = ReplayStates.REC_SAVED;
            for (Player p : WorldActions.trackedPlayers(server, session)) {
                WorldActions.clearStructure(p, session);
                WorldActions.removeEntities(p, true);
            }
            WorldActions.cleanupReplayEntities(session);
            WorldActions.cleanupAmbientEntities(session);
            lastEquip.clear();
            session.currentTick = 0;
            session.isReplayActive = false;
        } else {
            if (session.textPrompt) {
                try {
                    player.sendActionBar(Text.rc("Replay preview is already off."));
                } catch (Throwable ignored) {
                    // Ignore.
                }
            }
        }
    }

    /** Loads the replay state at the given tick (blocks, entities, targetFrameTick). */
    public void loadFrameAtTick(Player player, ReplaySession session, int tick) {
        int totalTicks = Math.max(session.recordingEndTick, 0);
        int clamped = Math.min(Math.max(tick, 0), totalTicks);
        session.targetFrameTick = clamped;
        session.frameLoaded = true;
        WorldActions.removeEntities(player, true);
        WorldActions.cleanupReplayEntities(session);
        WorldActions.cleanupAmbientEntities(session);
        lastEquip.clear();
        for (Player p : WorldActions.trackedPlayers(server, session)) {
            WorldActions.clearStructure(p, session);
        }
        Level level = player.getLevel();
        for (String playerId : session.allRecordedPlayerIds) {
            TrackedJoin join = session.trackedPlayerJoinTicks.get(playerId);
            if (join != null && clamped >= join.joinTick && clamped <= session.recordingEndTick) {
                Player controller = WorldActions.onlinePlayer(server, session.replayController);
                summonEntityFor(session, controller != null ? controller : player, playerId, join.name);
                applyStartFrame(session, playerId, clamped - join.joinTick);
            }
            WorldActions.loadBlocksUpToTick(clamped, session, playerId, level);
        }
    }

    /** /rc:load <seconds> (load-replay-seconds.js). */
    public void loadReplaySeconds(Player player, ReplaySession session, int seconds) {
        int totalTicks = session.recordingEndTick;
        double totalSeconds = totalTicks / 20.0;
        double targetSeconds = Math.min(Math.max(0, seconds), totalSeconds);
        int targetTick = (int) Math.round(targetSeconds * 20);
        boolean forceReload = targetSeconds == 0;
        if (targetTick == session.targetFrameTick && !forceReload) {
            player.sendMessage(Text.YELLOW + "[ReplayCraft] Already at this frame.");
            return;
        }
        String direction = targetTick > session.targetFrameTick ? "forward" : "backward";
        if (targetSeconds == 0) {
            player.sendMessage(Text.GOLD + "[ReplayCraft] Loaded start of replay (tick 0).");
        } else if (targetSeconds == totalSeconds) {
            player.sendMessage(Text.rc("Loaded end of replay (tick " + totalTicks + ")."));
        } else {
            player.sendMessage(Text.rc("Loading " + Text.GREEN + direction + Text.WHITE + " to " + Text.YELLOW
                    + String.format(Locale.ROOT, "%.2f", targetSeconds) + "s" + Text.WHITE + " (tick " + Text.YELLOW + targetTick + Text.WHITE + ")..."));
        }
        loadFrameAtTick(player, session, targetTick);
        player.sendMessage(Text.rc("Frame loaded successfully."));
    }

    // ------------------------------------------------------------------ camera setup flows
    public void doCamSetup(Player player) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Text.rcError("Error: No replay session found for you."));
            return;
        }
        if (session.isReplayActive) {
            if (session.textPrompt) {
                player.sendMessage(Text.rc("Please wait for the replay or preview to be completed."));
            }
            return;
        }
        session.state = ReplayStates.REC_CAM_SETUP;
        if (session.textPrompt) {
            player.sendMessage(Text.rc("Camera setup started."));
        }
        plugin.menus().openStateMenu(player);
    }

    public void doProceedFurther(Player player) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Text.rcError("Error: No replay session found for you."));
            return;
        }
        if (session.replayCamPos == null || session.replayCamPos.size() <= 1) {
            if (session.textPrompt) {
                player.sendMessage(Text.rc("At least two camera points are recommended."));
            }
            return;
        }
        session.state = ReplayStates.REC_COMPLETED;
        for (Player p : WorldActions.trackedPlayers(server, session)) {
            WorldActions.clearStructure(p, session);
        }
        WorldActions.removeEntities(player, false);
        sessions.saveSession(player, session);
        plugin.menus().openCompletedMenu(player, false);
    }

    public void doCamSetupGoBack(Player player) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Text.rcError("Error: No replay session found for you."));
            return;
        }
        if (session.isReplayActive) {
            if (session.textPrompt) {
                player.sendMessage(Text.rc("Please wait for the replay to be completed."));
            }
            return;
        }
        session.state = ReplayStates.REC_CAM_SETUP;
        session.replayCamPos = new ArrayList<>();
        session.replayCamRot = new ArrayList<>();
        session.targetFrameTick = 0;
        if (session.textPrompt) {
            player.sendMessage(Text.rc("Please do the cinematic camera setup."));
        }
        plugin.menus().openStateMenu(player);
    }

    public void respawnCameraEntities(Player player) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Text.rcError("Error: No replay session found for you."));
            return;
        }
        if (session.buildName != null) {
            sessions.loadFromDB(player, session.buildName);
            session = sessions.getSession(player.getUniqueId());
        }
        if (session != null) {
            session.state = ReplayStates.REC_CAM_SETUP;
            player.sendMessage(Text.rc("Loaded " + (session.replayCamPos == null ? 0 : session.replayCamPos.size()) + " camera point(s)."));
        }
    }

    public boolean addCameraPoint(Player player, boolean isInstant) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session == null) {
            player.sendMessage(Text.rcError("No session found for player."));
            return false;
        }
        if (!session.frameLoaded) {
            if (session.textPrompt) {
                player.sendMessage(Text.rc("Please load a frame before adding a camera point."));
            }
            return false;
        }
        for (CameraPosPoint point : session.replayCamPos) {
            if (point.tick == session.targetFrameTick) {
                if (session.textPrompt) {
                    player.sendMessage(Text.rc("A camera point already exists at this tick."));
                }
                return false;
            }
        }
        session.startingValueTick = session.targetFrameTick;
        session.startingValueSecs = session.targetFrameTick / 20;
        double eyeY = player.getY() + player.getEyeHeight();
        CameraPosPoint posPoint = new CameraPosPoint();
        posPoint.position = new Vec3(player.getX(), eyeY, player.getZ());
        posPoint.tick = session.targetFrameTick;
        posPoint.instant = isInstant;
        CameraRotPoint rotPoint = new CameraRotPoint();
        rotPoint.rotation = new Vec2(player.getPitch(), player.getYaw());
        rotPoint.tick = session.targetFrameTick;
        session.replayCamPos.add(posPoint);
        session.replayCamRot.add(rotPoint);
        if (session.textPrompt) {
            player.sendMessage(Text.rc(Text.AQUA + "Camera point added successfully at about "
                    + Math.round(session.targetFrameTick / 20) + " second(s)."));
        }
        restoreFlight(player);
        return true;
    }

    /** /rc:fly — saves the player's position, switches to spectator and enables flight. */
    public void enableFlight(Player player) {
        int gameMode = player.getGamemode();
        flightStates.put(player.getUniqueId(), new FlightState(player.getX(), player.getY(), player.getZ(), gameMode));
        player.setGamemode(Player.SPECTATOR);
        player.setAllowFlight(true);
        player.setFlying(true);
        player.sendMessage(Text.rc("Move to the required position and then run " + Text.YELLOW + "/rc:add true" + Text.WHITE + " to add a camera point."));
    }

    /** Restores the player's pre-fly location and game mode after placing a camera point. */
    public void restoreFlight(Player player) {
        FlightState state = flightStates.remove(player.getUniqueId());
        if (state == null) {
            return;
        }
        try {
            player.teleport(new Position(state.x, state.y, state.z, player.getLevel()));
            player.setGamemode(state.gameMode);
            player.setFlying(false);
        } catch (Throwable ignored) {
            // Restore is best-effort.
        }
    }

    public boolean hasFlightState(Player player) {
        return flightStates.containsKey(player.getUniqueId());
    }

    public void clearFlightState(UUID playerId) {
        flightStates.remove(playerId);
    }

    // ------------------------------------------------------------------ settings toggles
    public void setSetting(Player player, java.util.function.Consumer<ReplaySession> sessionUpdate,
                           java.util.function.Consumer<org.replaycraft.model.PlayerSettings> settingsUpdate) {
        ReplaySession session = sessions.getSession(player.getUniqueId());
        if (session != null && sessionUpdate != null) {
            sessionUpdate.accept(session);
        }
        if (settingsUpdate != null) {
            sessions.updateSettings(player.getUniqueId(), settingsUpdate);
        }
    }
}
