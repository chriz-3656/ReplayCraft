package org.replaycraft.core;

import org.powernukkitx.Player;
import org.powernukkitx.Server;
import org.powernukkitx.entity.Entity;
import org.powernukkitx.inventory.HumanInventory;
import org.powernukkitx.item.Item;
import org.powernukkitx.level.Level;
import org.powernukkitx.level.Location;
import org.powernukkitx.level.Position;
import org.powernukkitx.math.Vector3;
import org.replaycraft.entity.ReplayEntityAlex;
import org.replaycraft.entity.ReplayEntitySteve;
import org.replaycraft.model.AmbientEntityRec;
import org.replaycraft.model.BlockChange;
import org.replaycraft.model.BlockStateData;
import org.replaycraft.model.EquipmentData;
import org.replaycraft.model.InteractionAfterData;
import org.replaycraft.model.InteractionBeforeData;
import org.replaycraft.model.PlaybackEntityData;
import org.replaycraft.model.PositionData;
import org.replaycraft.model.ReplaySession;
import org.replaycraft.model.RotationData;
import org.replaycraft.model.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** World/entity side effects shared by the recording, playback and camera flows. */
public final class WorldActions {
    private WorldActions() {
    }

    // ------------------------------------------------------------------ online lookups
    public static Player onlinePlayer(Server server, String id) {
        if (server == null || id == null || id.isEmpty()) {
            return null;
        }
        try {
            Player player = server.getPlayer(UUID.fromString(id)).orElse(null);
            return player != null && player.isOnline() ? player : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static List<Player> trackedPlayers(Server server, ReplaySession session) {
        List<Player> result = new ArrayList<>();
        if (server == null || session == null) {
            return result;
        }
        for (String id : session.trackedPlayerIds) {
            Player player = onlinePlayer(server, id);
            if (player != null && !result.contains(player)) {
                result.add(player);
            }
        }
        return result;
    }

    public static boolean isTracked(ReplaySession session, Player player) {
        return session != null && player != null && session.trackedPlayerIds.contains(player.getUniqueId().toString());
    }

    // ------------------------------------------------------------------ structure restore
    /**
     * Restores every block in the "before interactions" map across all recorded players (highest tick
     * first, matching clear-structure.js).
     */
    public static void clearStructure(Player player, ReplaySession session) {
        if (player == null || session == null) {
            return;
        }
        Level level = player.getLevel();
        for (String playerId : session.allRecordedPlayerIds) {
            InteractionBeforeData playerData = session.replayBlockInteractionBeforeMap.get(playerId);
            if (playerData == null || playerData.blockStateBeforeInteractions == null) {
                continue;
            }
            TreeMap<Integer, BlockChange> ticks = playerData.blockStateBeforeInteractions;
            for (Integer tick : ticks.descendingKeySet()) {
                BlockChange data = ticks.get(tick);
                if (data == null) {
                    continue;
                }
                BlockUtil.applyChange(level, data);
            }
        }
    }

    /** Re-applies all block changes up to and including {@code targetTick} (load-blocks-upto-tick.js). */
    public static void loadBlocksUpToTick(int targetTick, ReplaySession session, String playerId, Level level) {
        if (session == null || level == null) {
            return;
        }
        BlockStateData playerData = session.replayBlockStateMap.get(playerId);
        InteractionAfterData blockBreaks = session.replayBlockInteractionAfterMap.get(playerId);
        for (int tick = 0; tick <= targetTick; tick++) {
            if (blockBreaks != null && blockBreaks.blockSateAfterInteractions != null) {
                BlockChange breakEntry = blockBreaks.blockSateAfterInteractions.get(tick);
                if (breakEntry != null) {
                    BlockUtil.applyChange(level, breakEntry);
                }
            }
            if (playerData == null || playerData.blockStateChanges == null) {
                continue;
            }
            BlockChange blockData = playerData.blockStateChanges.get(tick);
            if (blockData != null) {
                BlockUtil.applyChange(level, blockData);
            }
        }
    }

    // ------------------------------------------------------------------ entities
    public static void removeEntities(Player player, boolean replayOnly) {
        if (player == null) {
            return;
        }
        Level level = player.getLevel();
        if (level == null) {
            return;
        }
        try {
            for (Entity entity : level.getEntities()) {
                String id = entity.getIdentifier();
                boolean internal = ReplayEntitySteve.IDENTIFIER.equals(id) || ReplayEntityAlex.IDENTIFIER.equals(id);
                if (!internal && replayOnly) {
                    continue;
                }
                if (internal) {
                    try {
                        entity.close();
                    } catch (Throwable ignored) {
                        // Already removed.
                    }
                }
            }
        } catch (Throwable ignored) {
            // Entity sweep is best-effort.
        }
    }

    /** Closes replay entities recorded in the per-player playback entity map. */
    public static void cleanupReplayEntities(ReplaySession session) {
        if (session == null) {
            return;
        }
        for (String playerId : new ArrayList<>(session.replayEntityDataMap.keySet())) {
            PlaybackEntityData data = session.replayEntityDataMap.get(playerId);
            if (data == null) {
                continue;
            }
            if (data.customEntity != null) {
                try {
                    if (!data.customEntity.isClosed()) {
                        data.customEntity.close();
                    }
                } catch (Throwable ignored) {
                    // Already gone.
                }
                data.customEntity = null;
            }
        }
    }

    /** Closes all spawned ambient playback entities. */
    public static void cleanupAmbientEntities(ReplaySession session) {
        if (session == null) {
            return;
        }
        for (Map<String, AmbientEntityRec> map : session.replayAmbientEntityMap.values()) {
            if (map == null) {
                continue;
            }
            for (AmbientEntityRec rec : map.values()) {
                if (rec.replayEntity != null) {
                    try {
                        if (!rec.replayEntity.isClosed()) {
                            rec.replayEntity.close();
                        }
                    } catch (Throwable ignored) {
                        // Already gone.
                    }
                    rec.replayEntity = null;
                }
            }
        }
    }

    /**
     * Spawns the playback human entity for a recorded player (summon-replay-entity.js).
     * The entity copies the controller's skin; the recorded skin model selects Steve/Alex geometry.
     */
    public static Entity summonReplayEntity(ReplaySession session, Player controller, String targetPlayerId,
                                            String offlinePlayerName, int modelId) {
        if (session == null || controller == null || !controller.isOnline()) {
            return null;
        }
        PositionData posData = session.replayPositionDataMap.get(targetPlayerId);
        if (posData == null || posData.recordedPositions.isEmpty()) {
            return null;
        }
        int totalTicks = Math.min(posData.recordedPositions.size(), session.recordingEndTick);
        int startTick = session.targetFrameTick;
        int clampedTick = Math.min(Math.max(startTick, 0), Math.max(totalTicks - 1, 0));
        if (clampedTick >= posData.recordedPositions.size()) {
            clampedTick = posData.recordedPositions.size() - 1;
        }
        Vec3 spawn = posData.recordedPositions.get(clampedTick);
        Level level = controller.getLevel();
        String entityType = modelId == 0 ? ReplayEntitySteve.IDENTIFIER : ReplayEntityAlex.IDENTIFIER;
        Entity entity;
        try {
            entity = Entity.createEntity(entityType, new Position(spawn.x, spawn.y, spawn.z, level));
        } catch (Throwable t) {
            return null;
        }
        if (entity == null) {
            return null;
        }
        entity.setPersistent(false);
        try {
            if (entity instanceof org.powernukkitx.entity.EntityHuman human) {
                human.setSkin(controller.getSkin());
            }
        } catch (Throwable ignored) {
            // Skin copy is optional; default skin stays.
        }
        String name;
        switch (session.settingNameType) {
            case 0:
                name = "";
                break;
            case 2:
                name = session.settingCustomName == null ? "" : session.settingCustomName;
                break;
            case 1:
            default:
                name = offlinePlayerName != null ? offlinePlayerName : controller.getName();
                break;
        }
        entity.setNameTag(name);
        RotationData rotData = session.replayRotationDataMap.get(targetPlayerId);
        Vec3 posAtTick = posData.recordedPositions.get(clampedTick);
        try {
            if (rotData != null && clampedTick < rotData.recordedRotations.size()) {
                org.replaycraft.model.Vec2 rot = rotData.recordedRotations.get(clampedTick);
                entity.teleport(new Location(posAtTick.x, posAtTick.y, posAtTick.z, rot.y, rot.x, level));
            } else {
                entity.teleport(new Location(posAtTick.x, posAtTick.y, posAtTick.z, level));
            }
        } catch (Throwable ignored) {
            // Position sync is retried on the next tick.
        }
        PlaybackEntityData entry = session.replayEntityDataMap.computeIfAbsent(targetPlayerId, k -> new PlaybackEntityData());
        entry.typeId = entityType;
        entry.customEntity = entity;
        return entity;
    }

    // ------------------------------------------------------------------ equipment
    public static String itemIdOf(Item item) {
        if (item == null || item.isNull()) {
            return "air";
        }
        try {
            String id = item.getId();
            return id == null || id.isEmpty() ? "air" : id;
        } catch (Throwable t) {
            return "air";
        }
    }

    public static Item itemFor(String id) {
        if (id == null || id.isEmpty() || "air".equals(id)) {
            return Item.get("minecraft:air");
        }
        try {
            Item item = Item.get(id);
            return item == null ? Item.get("minecraft:air") : item;
        } catch (Throwable t) {
            return Item.get("minecraft:air");
        }
    }

    /** Applies a full equipment snapshot to a replay human entity. */
    public static void applyEquipment(Entity entity, String mainhand, String offhand,
                                      String head, String chest, String legs, String feet) {
        if (!(entity instanceof org.powernukkitx.entity.EntityHuman human)) {
            return;
        }
        try {
            HumanInventory inv = human.getInventory();
            inv.setItemInMainHand(itemFor(mainhand));
            inv.setArmorItem(0, itemFor(head));
            inv.setArmorItem(1, itemFor(chest));
            inv.setArmorItem(2, itemFor(legs));
            inv.setArmorItem(3, itemFor(feet));
            human.getOffhandInventory().setItem(itemFor(offhand));
        } catch (Throwable ignored) {
            // Entity may have been removed mid-tick.
        }
    }

    public static String equipmentSignature(String mainhand, String offhand, String head, String chest, String legs, String feet) {
        return mainhand + "|" + offhand + "|" + head + "|" + chest + "|" + legs + "|" + feet;
    }

    // ------------------------------------------------------------------ sound
    public static void playBlockSound(ReplaySession session, Level level, BlockChange change, boolean interaction) {
        if (session == null || level == null || change == null) {
            return;
        }
        BlockChange primary = change;
        if (change.isBed() || change.isTwoPart()) {
            var parts = change.parts();
            if (!parts.isEmpty()) {
                primary = BlockChange.single(parts.get(0).location, parts.get(0).typeId, parts.get(0).states);
                primary.eventType = change.eventType;
            }
        }
        if (primary == null || primary.location == null || primary.typeId == null) {
            return;
        }
        Vector3 pos = new Vector3(primary.location.x, primary.location.y, primary.location.z);
        try {
            if (interaction) {
                if ("break".equals(change.eventType)) {
                    level.addSound(pos, "random.break", 1.0f, 1.0f);
                } else {
                    level.addSound(pos, "random.click", 0.8f, 1.0f);
                }
            } else {
                level.addSound(pos, "block.stone.place", 0.9f, 1.2f);
            }
        } catch (Throwable ignored) {
            // Sound playback is cosmetic.
        }
    }
}
