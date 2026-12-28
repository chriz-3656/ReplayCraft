package org.replaycraft.listener;

import org.powernukkitx.Player;
import org.powernukkitx.block.Block;
import org.powernukkitx.entity.Entity;
import org.powernukkitx.event.EventHandler;
import org.powernukkitx.event.Listener;
import org.powernukkitx.event.block.BlockBreakEvent;
import org.powernukkitx.event.block.BlockPlaceEvent;
import org.powernukkitx.event.entity.EntityDamageByEntityEvent;
import org.powernukkitx.event.entity.EntityShootBowEvent;
import org.powernukkitx.event.entity.ProjectileLaunchEvent;
import org.powernukkitx.event.player.PlayerInteractEntityEvent;
import org.powernukkitx.event.player.PlayerInteractEvent;
import org.powernukkitx.event.player.PlayerItemConsumeEvent;
import org.powernukkitx.event.player.PlayerJoinEvent;
import org.powernukkitx.event.player.PlayerQuitEvent;
import org.powernukkitx.form.window.ModalForm;
import org.powernukkitx.item.Item;
import org.powernukkitx.level.Level;
import org.powernukkitx.math.BlockFace;
import org.powernukkitx.math.Vector3;
import org.replaycraft.ReplayCraftPlugin;
import org.replaycraft.core.BlockUtil;
import org.replaycraft.core.WorldActions;
import org.replaycraft.model.ActionData;
import org.replaycraft.model.AmbientEntityRec;
import org.replaycraft.model.BlockChange;
import org.replaycraft.model.BlockPart;
import org.replaycraft.model.BlockStateData;
import org.replaycraft.model.DamageRecord;
import org.replaycraft.model.InteractionAfterData;
import org.replaycraft.model.InteractionBeforeData;
import org.replaycraft.model.ItemUseRecord;
import org.replaycraft.model.ReplaySession;
import org.replaycraft.model.ReplayStates;
import org.replaycraft.model.TrackedJoin;
import org.replaycraft.model.Vec2;
import org.replaycraft.model.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Real-time recording listeners. Mirrors the {@code replay/classes/subscriptions} folder of the
 * original Bedrock add-on: control stick handling, block break/place/interact capture, damage
 * events, item use tracking and player join/quit housekeeping.
 */
public class ReplayListener implements Listener {
    private static final Pattern REPLAY_STICK = Pattern.compile(
            "^(Replay|replay|REPLAY|ReplayCraft2|replaycraft2|REPLAYCRAFT2|Replaycraft2)$");
    private static final String WELCOME =
            "\u00a7f\u00a74[ReplayCraft]\u00a7f Type /rc:controls in chat to be given the ReplayCraft control sticks!";
    private static final long STICK_DEBOUNCE_MS = 120L;

    private final ReplayCraftPlugin plugin;
    private final Map<UUID, Long> lastStickUse = new ConcurrentHashMap<>();

    public ReplayListener(ReplayCraftPlugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ helpers

    private static String id(Player player) {
        return player.getUniqueId().toString();
    }

    private static void playSound(Player player, String sound) {
        try {
            Level level = player.getLevel();
            if (level != null) {
                level.addSound(player, sound, 1f, 1f, player);
            }
        } catch (Throwable ignored) {
            // Sound playback is cosmetic.
        }
    }

    private static boolean isReplayStick(Item item) {
        if (item == null || item.isNull()) {
            return false;
        }
        if (!"minecraft:stick".equals(item.getId())) {
            return false;
        }
        String name = item.getCustomName();
        return name != null && REPLAY_STICK.matcher(name).matches();
    }

    /**
     * Session lookup used by all block capture listeners. Prefers the player's own session when it
     * exists (and then requires recPending + tracked), otherwise searches for another controller's
     * recPending session that tracks this player as a guest.
     */
    private ReplaySession recordingSession(Player player) {
        UUID uuid = player.getUniqueId();
        ReplaySession own = plugin.sessions().getSession(uuid);
        if (own != null) {
            if (!ReplayStates.REC_PENDING.equals(own.state)) {
                return null;
            }
            if (!WorldActions.isTracked(own, player)) {
                return null;
            }
            return own;
        }
        for (ReplaySession candidate : plugin.sessions().sessions().values()) {
            if (candidate == null || !ReplayStates.REC_PENDING.equals(candidate.state)) {
                continue;
            }
            if (WorldActions.isTracked(candidate, player)) {
                return candidate;
            }
        }
        return null;
    }

    private static InteractionBeforeData beforeMap(ReplaySession session, String playerId) {
        return session.replayBlockInteractionBeforeMap.computeIfAbsent(playerId, k -> new InteractionBeforeData());
    }

    private static InteractionAfterData afterMap(ReplaySession session, String playerId) {
        return session.replayBlockInteractionAfterMap.computeIfAbsent(playerId, k -> new InteractionAfterData());
    }

    private static BlockStateData stateMap(ReplaySession session, String playerId) {
        return session.replayBlockStateMap.computeIfAbsent(playerId, k -> new BlockStateData());
    }

    private static ActionData actionData(ReplaySession session, String playerId) {
        return session.replayActionDataMap.computeIfAbsent(playerId, k -> new ActionData());
    }

    // ------------------------------------------------------------------ control stick

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        if (isReplayStick(event.getItem())) {
            handleStickUse(player);
            return;
        }
        PlayerInteractEvent.Action action = event.getAction();
        if (action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK
                && action != PlayerInteractEvent.Action.RIGHT_HOLD_BLOCK) {
            return;
        }
        Block block = event.getBlock();
        if (block == null) {
            return;
        }
        ReplaySession session = recordingSession(player);
        if (session == null) {
            return;
        }
        captureInteraction(session, player, block, event.getItem(), event.getFace());
    }

    @EventHandler
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        if (isReplayStick(event.getItem())) {
            handleStickUse(player);
        }
    }

    /**
     * Control stick flow (itemUse before/after + confirm-new-session + replay state machine).
     * Replay sticks are {@code minecraft:stick} items named "Replay" (and legacy variants).
     */
    public void handleStickUse(Player player) {
        long now = System.currentTimeMillis();
        Long previous = lastStickUse.put(player.getUniqueId(), now);
        if (previous != null && now - previous < STICK_DEBOUNCE_MS) {
            return;
        }
        ReplaySession session = plugin.sessions().getSession(player.getUniqueId());
        String playerId = id(player);
        if (session != null) {
            if (ReplayStates.EDITING_CAMERA_POS.equals(session.state)) {
                confirmEditedCameraPoint(player, session);
                return;
            }
            // itemUse before-event: controller reset of tracked players for single-player replays.
            if (session.replayController == null || session.replayController.equals(playerId)) {
                if (!session.multiPlayerReplayEnabled) {
                    session.trackedPlayerIds = new ArrayList<>();
                }
                if (!session.multiPlayerReplayEnabled && session.trackedPlayerIds.isEmpty()) {
                    session.trackedPlayerIds.add(playerId);
                }
                session.replayController = playerId;
            }
            plugin.menus().openStateMenu(player);
            return;
        }
        // No live session: ask for confirmation first.
        ModalForm form = new ModalForm("\u00a79ReplayCraft: Confirm New Session.");
        form.content("Starting a new session will prevent you from being included in other replays. Are you sure you want to continue?");
        form.yes("Yes", p -> createFreshSession(p));
        form.no("No", p -> p.sendMessage("Session cancelled."));
        form.send(player);
    }

    /** Creates a new live session and dispatches the state machine (state "default" -> main menu). */
    public void createFreshSession(Player player) {
        String playerId = id(player);
        ReplaySession session = plugin.sessions().getOrCreateSession(player);
        if (!session.multiPlayerReplayEnabled && session.trackedPlayerIds.isEmpty()) {
            session.trackedPlayerIds.add(playerId);
        }
        session.replayController = playerId;
        plugin.menus().openStateMenu(player);
    }

    /**
     * State "editingCameraPos": stores the player's current head position and rotation into the
     * camera point selected from the timeline editor and returns to the camera main menu.
     */
    public void confirmEditedCameraPoint(Player player, ReplaySession session) {
        plugin.menus().confirmEditedCameraPoint(player, session);
    }

    // ------------------------------------------------------------------ block breaking

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlock();
        if (player == null || block == null) {
            return;
        }
        ReplaySession session = recordingSession(player);
        if (session == null) {
            return;
        }
        String playerId = id(player);
        int tick = session.recordingEndTick;
        String blockId = block.getId();

        if (isBed(blockId) || isTwoPart(session, blockId)) {
            if (isBed(blockId)) {
                BlockChange before = BlockUtil.captureTwoPartBefore(block, true);
                if (before != null) {
                    beforeMap(session, playerId).blockStateBeforeInteractions.put(tick, before);
                }
                BlockChange after = BlockUtil.captureBedBroken(block);
                if (after != null) {
                    stateMap(session, playerId).blockStateChanges.put(tick, after);
                }
            } else {
                BlockChange before = BlockUtil.captureTwoPartBefore(block, false);
                if (before != null) {
                    beforeMap(session, playerId).blockStateBeforeInteractions.put(tick, before);
                }
                BlockChange after = BlockUtil.captureDoorAfter(block);
                if (after != null) {
                    stateMap(session, playerId).blockStateChanges.put(tick, after);
                }
            }
            return;
        }
        // The block is still present at break-event time, so both snapshots describe it.
        BlockChange before = BlockUtil.captureChange(block);
        beforeMap(session, playerId).blockStateBeforeInteractions.put(tick, before);
        BlockChange after = BlockUtil.captureChange(block);
        after.eventType = "break";
        stateMap(session, playerId).blockStateChanges.put(tick, after);
    }

    // ------------------------------------------------------------------ block placing

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        Block target = event.getBlock();
        if (player == null || target == null) {
            return;
        }
        ReplaySession session = recordingSession(player);
        if (session == null) {
            return;
        }
        String playerId = id(player);
        int tick = session.recordingEndTick;
        Item item = event.getItem();
        String itemId = item == null || item.isNull() ? null : item.getId();
        // Prefer the actually placed block when available, otherwise derive it from the item.
        Block placed = null;
        if (item != null && !item.isNull()) {
            try {
                placed = item.getBlock();
            } catch (Throwable ignored) {
                placed = null;
            }
        }
        if (placed == null && itemId != null) {
            placed = Block.get(itemId);
        }
        String placedId = placedId(target, placed, itemId);
        if (placedId == null) {
            return;
        }

        if (isBed(placedId) || isTwoPart(session, placedId)) {
            Block existing = target;
            if (isBed(placedId)) {
                BlockChange before = BlockUtil.captureTwoPartBefore(existing, true);
                if (before != null) {
                    beforeMap(session, playerId).blockStateBeforeInteractions.put(tick, before);
                }
                // After-state for a newly placed bed: build from the default bed block at the target.
                Block bedBlock = Block.get(placedId, target.getLevel(),
                        target.getFloorX(), target.getFloorY(), target.getFloorZ());
                BlockChange after = buildPlacedChange(target, bedBlock != null ? bedBlock : placed, placedId);
                if (after != null) {
                    stateMap(session, playerId).blockStateChanges.put(tick, after);
                }
            } else {
                BlockChange before = BlockUtil.captureTwoPartBefore(existing, false);
                if (before != null) {
                    beforeMap(session, playerId).blockStateBeforeInteractions.put(tick, before);
                }
                // Only the lower half is recorded (mirrors saveDoorParts which skips the upper half).
                boolean upper = BlockUtil.boolState(existing, "upper_block_bit", "is_upper_block");
                if (!upper) {
                    BlockChange after = BlockUtil.captureDoorAfter(existing);
                    if (after != null) {
                        stateMap(session, playerId).blockStateChanges.put(tick, after);
                    }
                }
            }
            return;
        }

        BlockChange before = BlockUtil.captureChange(target);
        beforeMap(session, playerId).blockStateBeforeInteractions.put(tick, before);
        BlockChange after = buildPlacedChange(target, placed, placedId);
        if (after != null) {
            stateMap(session, playerId).blockStateChanges.put(tick, after);
        }
    }

    /**
     * The place event fires before the world block changes, so the after-snapshot uses the default
     * block/permutation for the placed id at the target coordinates.
     */
    private static BlockChange buildPlacedChange(Block target, Block placed, String placedId) {
        Vec3 loc = new Vec3(target.getFloorX(), target.getFloorY(), target.getFloorZ());
        Map<String, Object> states = new java.util.LinkedHashMap<>();
        if (placed != null) {
            try {
                states = BlockUtil.captureStates(placed);
            } catch (Throwable ignored) {
                states = new java.util.LinkedHashMap<>();
            }
        }
        return BlockChange.single(loc, placedId, states);
    }

    private static String placedId(Block target, Block placed, String itemId) {
        if (placed != null) {
            String pid = placed.getId();
            if (pid != null && !pid.isEmpty()) {
                return pid;
            }
        }
        if (itemId != null && !itemId.isEmpty()) {
            return itemId;
        }
        String tid = target.getId();
        return tid == null || tid.isEmpty() || "minecraft:air".equals(tid) ? null : tid;
    }

    // ------------------------------------------------------------------ block interaction

    private void captureInteraction(ReplaySession session, Player player, Block block, Item item, BlockFace face) {
        String playerId = id(player);
        int tick = session.recordingEndTick;
        String itemId = item == null || item.isNull() ? null : item.getId();
        String blockId = block.getId();
        boolean bucket = "minecraft:water_bucket".equals(itemId)
                || "minecraft:lava_bucket".equals(itemId)
                || "minecraft:powder_snow_bucket".equals(itemId);
        if (bucket) {
            int ox = face == null ? 0 : face.getXOffset();
            int oy = face == null ? 0 : face.getYOffset();
            int oz = face == null ? 0 : face.getZOffset();
            int px = block.getFloorX() + ox;
            int py = block.getFloorY() + oy;
            int pz = block.getFloorZ() + oz;
            Level level = block.getLevel();
            if (level == null) {
                return;
            }
            Block placedBlock = level.getBlock(px, py, pz);
            if (placedBlock == null) {
                return;
            }
            BlockChange before = BlockUtil.captureChange(placedBlock);
            beforeMap(session, playerId).blockStateBeforeInteractions.put(tick, before);
            String placedType;
            if ("minecraft:water_bucket".equals(itemId)) {
                placedType = "minecraft:flowing_water";
            } else if ("minecraft:lava_bucket".equals(itemId)) {
                placedType = "minecraft:flowing_lava";
            } else {
                placedType = "minecraft:powder_snow";
            }
            BlockChange after = BlockChange.single(new Vec3(px, py, pz), placedType, new java.util.LinkedHashMap<>());
            stateMap(session, playerId).blockStateChanges.put(tick, after);
            return;
        }
        if (isTwoPart(session, blockId)) {
            // PNX fires PlayerInteractEvent after the block's onActivate ran, so the live block
            // already holds the post-interaction state. "After" uses it as-is; "before" reconstructs
            // the pre-toggle state by flipping the open bit back.
            BlockChange after = BlockUtil.captureDoorInteract(block);
            if (after != null) {
                afterMap(session, playerId).blockSateAfterInteractions.put(tick, after);
            }
            BlockChange before = BlockUtil.captureTwoPartBefore(block, false);
            if (before != null) {
                flipState(before, "open_bit", "open");
                beforeMap(session, playerId).blockStateBeforeInteractions.put(tick, before);
            }
            return;
        }
        if ("minecraft:air".equals(blockId) || "minecraft:air".equals(itemId)) {
            return;
        }
        BlockChange after = BlockUtil.captureChange(block);
        beforeMap(session, playerId).blockStateBeforeInteractions.put(tick, copyChange(block));
        afterMap(session, playerId).blockSateAfterInteractions.put(tick, after);
        if (isToggleBlock(blockId)) {
            // Reconstruct the pre-interaction state for buttons/levers/trapdoors/fence gates.
            BlockChange before = beforeMap(session, playerId).blockStateBeforeInteractions.get(tick);
            flipState(before, "open_bit", "button_pressed_bit", "toggle_bit");
        }
    }

    private static BlockChange copyChange(Block block) {
        return BlockUtil.captureChange(block);
    }

    private static boolean isToggleBlock(String blockId) {
        if (blockId == null) {
            return false;
        }
        return blockId.endsWith("_button") || blockId.endsWith("_trapdoor") || blockId.endsWith("_fence_gate")
                || blockId.equals("minecraft:lever") || blockId.endsWith(":lever");
    }

    private static void flipState(BlockPart part, String... names) {
        if (part == null || part.states == null) {
            return;
        }
        for (String name : names) {
            Object value = part.states.get(name);
            if (value instanceof Boolean b) {
                part.states.put(name, !b);
                return;
            }
            if (value instanceof Number n) {
                part.states.put(name, n.intValue() == 0 ? 1 : 0);
                return;
            }
        }
    }

    private static void flipState(BlockChange change, String... names) {
        if (change == null) {
            return;
        }
        flipState(change.thisPart, names);
        flipState(change.otherPart, names);
        flipState(change.lowerPart, names);
        flipState(change.upperPart, names);
        if (change.states != null) {
            for (String name : names) {
                Object value = change.states.get(name);
                if (value instanceof Boolean b) {
                    change.states.put(name, !b);
                    return;
                }
                if (value instanceof Number n) {
                    change.states.put(name, n.intValue() == 0 ? 1 : 0);
                    return;
                }
            }
        }
    }

    private static boolean isBed(String blockId) {
        return blockId != null && (blockId.equals("minecraft:bed") || blockId.endsWith("_bed"));
    }

    private static boolean isTwoPart(ReplaySession session, String blockId) {
        return blockId != null && session.twoPartBlocks != null && session.twoPartBlocks.contains(blockId);
    }

    // ------------------------------------------------------------------ damage tracking

    @EventHandler
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        Entity victim = event.getEntity();
        Entity damager = event.getDamager();
        if (victim == null || damager == null) {
            return;
        }
        float damage = event.getFinalDamage();
        if (damage <= 0) {
            damage = event.getDamage();
        }

        if (!(damager instanceof Player attacker)) {
            // Non-player attacker: record against the victim's own session (any state).
            if (!(victim instanceof Player victimPlayer)) {
                return;
            }
            ReplaySession victimSession = plugin.sessions().getSession(victimPlayer.getUniqueId());
            if (victimSession == null) {
                return;
            }
            int tick = victimSession.recordingEndTick;
            DamageRecord record = new DamageRecord();
            record.playerID = String.valueOf(damager.getId());
            record.playerName = nameOf(damager);
            record.attackerTypeId = damager.getIdentifier();
            record.hurtTick = tick;
            record.DamageDealt = damage;
            record.Weapon = weaponOf(damager);
            record.VictimID = id(victimPlayer);
            record.VictimName = nameOf(victimPlayer);
            record.victimTypeId = "minecraft:player";
            addDamageRecord(victimSession, record.playerID, record);
            return;
        }

        String attackerId = id(attacker);
        ReplaySession session = recordingSession(attacker);
        if (session == null) {
            // Guest lookup in the original is not limited to own-session state checks beyond recPending.
            session = findTrackedPendingSession(attacker);
        }
        if (session == null || !ReplayStates.REC_PENDING.equals(session.state)) {
            return;
        }
        int tick = session.recordingEndTick;

        // Ambient entity hurt ticks (mobs/projectiles hurt by a recorded player).
        Map<String, AmbientEntityRec> ambientMap = session.replayAmbientEntityMap.get(attackerId);
        if (ambientMap != null) {
            AmbientEntityRec data = ambientMap.get("entity:" + victim.getId());
            if (data != null) {
                data.hurtTicks.put(tick, damage);
            }
        }

        if (victim instanceof Player victimPlayer) {
            DamageRecord record = new DamageRecord();
            record.playerID = attackerId;
            record.playerName = nameOf(attacker);
            record.attackerTypeId = "minecraft:player";
            record.hurtTick = tick;
            record.DamageDealt = damage;
            record.Weapon = weaponOf(attacker);
            record.VictimID = id(victimPlayer);
            record.VictimName = nameOf(victimPlayer);
            record.victimTypeId = "minecraft:player";
            addDamageRecord(session, attackerId, record);

            // Victim logging (own session preferred, otherwise tracked guest session).
            ReplaySession victimSession = plugin.sessions().getSession(victimPlayer.getUniqueId());
            if (victimSession == null) {
                victimSession = findTrackedPendingSession(victimPlayer);
            }
            if (victimSession != null && ReplayStates.REC_PENDING.equals(victimSession.state)) {
                DamageRecord victimRecord = new DamageRecord();
                victimRecord.playerID = id(victimPlayer);
                victimRecord.playerName = nameOf(victimPlayer);
                victimRecord.attackerTypeId = "minecraft:player";
                victimRecord.hurtTick = victimSession.recordingEndTick;
                victimRecord.DamageDealt = damage;
                victimRecord.Weapon = record.Weapon;
                victimRecord.VictimID = id(victimPlayer);
                victimRecord.VictimName = nameOf(victimPlayer);
                victimRecord.victimTypeId = "minecraft:player";
                addDamageRecord(victimSession, victimRecord.playerID, victimRecord);
            }
        } else {
            // Recorded player hitting a mob: stored against the attacker's session keyed by attacker.
            DamageRecord record = new DamageRecord();
            record.playerID = attackerId;
            record.playerName = nameOf(attacker);
            record.attackerTypeId = "minecraft:player";
            record.hurtTick = tick;
            record.DamageDealt = damage;
            record.Weapon = weaponOf(attacker);
            record.VictimID = String.valueOf(victim.getId());
            record.VictimName = nameOf(victim);
            record.victimTypeId = victim.getIdentifier();
            addDamageRecord(session, attackerId, record);
        }
    }

    private ReplaySession findTrackedPendingSession(Player player) {
        for (ReplaySession candidate : plugin.sessions().sessions().values()) {
            if (candidate != null && ReplayStates.REC_PENDING.equals(candidate.state) && WorldActions.isTracked(candidate, player)) {
                return candidate;
            }
        }
        return null;
    }

    private static void addDamageRecord(ReplaySession session, String key, DamageRecord record) {
        session.playerDamageEventsMap.computeIfAbsent(key, k -> new ArrayList<>()).add(record);
    }

    private static String nameOf(Entity entity) {
        if (entity instanceof Player p) {
            return p.getName();
        }
        String tag = entity.getNameTag();
        return tag == null || tag.isEmpty() ? "Unknown" : tag;
    }

    private static String weaponOf(Entity entity) {
        if (entity instanceof Player p) {
            try {
                Item item = p.getInventory().getItemInMainHand();
                if (item != null && !item.isNull() && item.getId() != null) {
                    return item.getId();
                }
            } catch (Throwable ignored) {
                // Fall through to "unknown".
            }
        }
        return "unknown";
    }

    // ------------------------------------------------------------------ item use tracking

    @EventHandler
    public void onEntityShootBow(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        String bowId = event.getBow() != null && !event.getBow().isNull() ? event.getBow().getId() : "minecraft:bow";
        recordRelease(player, bowId, true);
    }

    @EventHandler
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (!(event.getShooter() instanceof Player player)) {
            return;
        }
        String typeId = mainHandId(player);
        if (typeId == null) {
            return;
        }
        recordRelease(player, typeId, true);
    }

    @EventHandler
    public void onPlayerItemConsume(PlayerItemConsumeEvent event) {
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        ReplaySession session = plugin.sessions().getSession(player.getUniqueId());
        if (session == null || !ReplayStates.REC_PENDING.equals(session.state)) {
            return;
        }
        String typeId = event.getItem() != null && !event.getItem().isNull() ? event.getItem().getId() : mainHandId(player);
        if (typeId == null) {
            return;
        }
        int tick = session.recordingEndTick;
        List<ItemUseRecord> events = session.playerItemUseDataMap.computeIfAbsent(id(player), k -> new ArrayList<>());
        ItemUseRecord record = new ItemUseRecord();
        record.trackingTick = tick;
        record.typeId = typeId;
        record.startTime = tick;
        record.endTime = tick;
        record.chargeTime = 0;
        record.firedAt = 0;
        events.add(record);
    }

    private String mainHandId(Player player) {
        try {
            Item item = player.getInventory().getItemInMainHand();
            if (item != null && !item.isNull()) {
                return item.getId();
            }
        } catch (Throwable ignored) {
            // Ignore.
        }
        return null;
    }

    /**
     * Approximates itemStartUse/itemReleaseUse/itemCompleteUse for bows, crossbows, tridents and
     * throwables: on launch/release, extend the latest pending record or create a new completed one.
     */
    private void recordRelease(Player player, String typeId, boolean fired) {
        ReplaySession session = plugin.sessions().getSession(player.getUniqueId());
        if (session == null || !ReplayStates.REC_PENDING.equals(session.state)) {
            return;
        }
        int tick = session.recordingEndTick;
        List<ItemUseRecord> events = session.playerItemUseDataMap.computeIfAbsent(id(player), k -> new ArrayList<>());
        ItemUseRecord last = null;
        for (int i = events.size() - 1; i >= 0; i--) {
            ItemUseRecord candidate = events.get(i);
            if (candidate != null && typeId.equals(candidate.typeId)) {
                last = candidate;
                break;
            }
        }
        boolean crossbow = "minecraft:crossbow".equals(typeId);
        if (last != null) {
            if (last.endTime == 0) {
                last.endTime = tick;
                last.chargeTime = Math.max(0, last.endTime - last.startTime);
                if (crossbow && !fired) {
                    last.isCharged = true;
                }
                if (crossbow && fired) {
                    if (last.firedAt == 0) {
                        last.firedAt = tick;
                    }
                    last.isCharged = false;
                }
                if (!crossbow && fired && last.firedAt == 0) {
                    last.firedAt = tick;
                }
                return;
            }
            if (last.firedAt == tick) {
                return;
            }
            if (crossbow && last.isCharged && last.firedAt == 0 && fired) {
                last.firedAt = tick;
                last.isCharged = false;
                return;
            }
        }
        ItemUseRecord record = new ItemUseRecord();
        record.trackingTick = tick;
        record.typeId = typeId;
        record.startTime = tick;
        record.chargeTime = 0;
        record.endTime = tick;
        record.firedAt = fired ? tick : 0;
        record.isCharged = crossbow && !fired;
        events.add(record);
    }

    // ------------------------------------------------------------------ join / quit

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        // Ensure default settings exist on first join.
        plugin.sessions().settings(player.getUniqueId());
        try {
            plugin.getServer().getScheduler().scheduleDelayedTask(plugin, () -> {
                try {
                    if (player.isOnline()) {
                        player.sendMessage(WELCOME);
                    }
                } catch (Throwable ignored) {
                    // Player may have left.
                }
            }, 140);
        } catch (Throwable ignored) {
            // Scheduler shut down.
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        UUID uuid = player.getUniqueId();
        lastStickUse.remove(uuid);
        plugin.engine().clearFlightState(uuid);
        plugin.sessions().removeSession(uuid);
    }
}
