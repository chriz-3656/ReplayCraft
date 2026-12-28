package org.replaycraft.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Complete ReplayCraft session state. Persisted scalar/list settings are plain fields; bulky
 * per-player timelines are transient maps and are stored separately (see {@code ReplayStorage}).
 */
public class ReplaySession {
    public static final List<String> DEFAULT_SOUND_IDS = List.of(
            "place.amethyst_block", "place.amethyst_cluster", "place.azalea", "place.azalea_leaves",
            "place.bamboo_wood", "place.big_dripleaf", "place.calcite", "place.cherry_leaves",
            "place.cherry_wood", "place.chiseled_bookshelf", "place.copper", "place.copper_bulb",
            "place.deepslate", "place.deepslate_bricks", "place.dirt_with_roots", "place.dripstone_block",
            "place.hanging_roots", "place.large_amethyst_bud", "place.medium_amethyst_bud", "place.moss",
            "place.nether_wood", "place.pink_petals", "place.pointed_dripstone", "place.powder_snow",
            "place.sculk", "place.sculk_catalyst", "place.sculk_sensor", "place.sculk_shrieker",
            "place.small_amethyst_bud", "place.spore_blossom", "place.tuff", "place.tuff_bricks",
            "use.ancient_debris", "use.basalt", "use.bone_block", "use.candle", "use.cave_vines",
            "use.chain", "use.cloth", "use.copper", "use.coral", "use.deepslate", "use.deepslate_bricks",
            "use.dirt_with_roots", "use.dripstone_block", "use.grass", "use.gravel", "use.hanging_roots",
            "use.honey_block", "use.ladder", "use.moss", "use.nether_brick", "use.nether_gold_ore",
            "use.nether_sprouts", "use.nether_wart", "use.netherite", "use.netherrack", "use.nylium",
            "use.pointed_dripstone", "use.roots", "use.sand", "use.sculk_sensor", "use.shroomlight",
            "use.slime", "use.snow", "use.soul_sand", "use.soul_soil", "use.spore_blossom", "use.stem",
            "use.stone", "use.vines", "use.wood");

    public static final List<String> DEFAULT_EASE_TYPES = List.of(
            "Linear", "InBack", "InBounce", "InCirc", "InCubic", "InElastic", "InExpo",
            "InOutBack", "InOutBounce", "InOutCirc", "InOutCubic", "InOutElastic", "InOutExpo",
            "InOutQuad", "InOutQuart", "InOutQuint", "InOutSine", "InQuad", "InQuart", "InQuint",
            "InSine", "OutBack", "OutBounce", "OutCirc", "OutCubic", "OutElastic", "OutExpo",
            "OutQuad", "OutQuart", "OutQuint", "OutSine", "Spring");

    public static final List<String> DEFAULT_SKIN_TYPES = buildSkinTypes();

    public static final List<String> DEFAULT_CAPE_TYPES = List.of("Cape Disabled", "Cape Enabled");

    public static final List<String> DEFAULT_TWO_PART_BLOCKS = List.of(
            "minecraft:copper_door", "minecraft:exposed_copper_door", "minecraft:weathered_copper_door",
            "minecraft:oxidized_copper_door", "minecraft:waxed_copper_door", "minecraft:waxed_exposed_copper_door",
            "minecraft:waxed_weathered_copper_door", "minecraft:waxed_oxidized_copper_door",
            "minecraft:acacia_door", "minecraft:bamboo_door", "minecraft:birch_door", "minecraft:cherry_door",
            "minecraft:crimson_door", "minecraft:dark_oak_door", "minecraft:iron_door", "minecraft:jungle_door",
            "minecraft:mangrove_door", "minecraft:spruce_door", "minecraft:warped_door", "minecraft:wooden_door",
            "minecraft:sunflower", "minecraft:double_plant", "minecraft:tall_grass", "minecraft:large_fern");

    private static List<String> buildSkinTypes() {
        List<String> skins = new ArrayList<>(65);
        skins.add("Default Skin");
        for (int i = 1; i <= 64; i++) {
            skins.add("Custom Skin" + i);
        }
        return List.copyOf(skins);
    }

    // ------------------------------------------------------------------ persisted settings
    public String playerName = "";
    public List<String> soundIds = new ArrayList<>(DEFAULT_SOUND_IDS);
    public List<String> easeTypes = new ArrayList<>(DEFAULT_EASE_TYPES);
    public List<String> skinTypes = new ArrayList<>(DEFAULT_SKIN_TYPES);
    public List<String> capeTypes = new ArrayList<>(DEFAULT_CAPE_TYPES);
    public List<String> twoPartBlocks = new ArrayList<>(DEFAULT_TWO_PART_BLOCKS);

    public int recordingEndTick = 0;
    public List<String> trackedPlayerIds = new ArrayList<>();
    public List<String> cameraAffectedPlayers = new ArrayList<>();
    public String replayController;
    public String cameraFocusPlayer;
    public boolean multiPlayerReplayEnabled = false;

    public boolean toggleSound = false;
    public int selectedSound = 0;
    public int targetFrameTick = 0;
    public boolean frameLoaded = false;
    public int startingValueTick = 0;
    public List<CameraPosPoint> replayCamPos = new ArrayList<>();
    public List<CameraRotPoint> replayCamRot = new ArrayList<>();
    public boolean soundCue = true;
    public boolean textPrompt = true;
    public int startingValueSecs = 0;
    public int startingValueMins = 0;
    public int startingValueHrs = 0;
    public int settingCameraType = 1;
    public int replayCamEase = 0;
    public int settingReplayType = 0;
    public boolean isFollowCamActive = false;
    public int chosenReplaySkin = 0;
    public int settingNameType = 1;
    public String settingCustomName = "Type Custom Name";
    public boolean isReplayActive = false;
    public int currentTick = 0;
    public double replaySpeed = 1;
    public boolean isTopDownFixedCamActive = false;
    public boolean isTopDownDynamicCamActive = false;
    public int topDownCamHight = 8;
    public int focusPlayerSelection = 0;
    public int affectCameraSelection = 0;
    public String buildName;
    public String userInput;
    public boolean hideHUD = false;
    public boolean showCameraSetupUI = false;
    public boolean useFullRecordingRange = true;
    public PlaybackHud playbackHUD = new PlaybackHud();
    public boolean entityRecordingEnabled = true;
    public boolean multiplayerRecording = true;

    // ------------------------------------------------------------------ transient runtime state
    public transient String state = "default";
    public transient String nextStateData;
    public transient int editingCamIndex = -1;
    public transient final Set<String> trackedPlayerIdsRuntime = new LinkedHashSet<>();
    public transient boolean skinCapeEnabled = false;

    // ------------------------------------------------------------------ runtime camera scheduling
    public transient int cameraStartPoint = 0;
    public transient int cameraBasePlaybackTick = 0;
    public transient final Set<Integer> firedCameraTransitions = new LinkedHashSet<>();
    public transient boolean cameraInitialApplied = false;
    public transient boolean ambientCleanupDone = false;

    // ------------------------------------------------------------------ transient per-player timelines
    public transient Map<String, BlockStateData> replayBlockStateMap = new LinkedHashMap<>();
    public transient Map<String, InteractionAfterData> replayBlockInteractionAfterMap = new LinkedHashMap<>();
    public transient Map<String, InteractionBeforeData> replayBlockInteractionBeforeMap = new LinkedHashMap<>();
    public transient Map<String, PositionData> replayPositionDataMap = new LinkedHashMap<>();
    public transient Map<String, RotationData> replayRotationDataMap = new LinkedHashMap<>();
    public transient Map<String, ActionData> replayActionDataMap = new LinkedHashMap<>();
    public transient Map<String, PlaybackEntityData> replayEntityDataMap = new LinkedHashMap<>();
    public transient Map<String, EquipmentData> replayEquipmentDataMap = new LinkedHashMap<>();
    public transient Map<String, Map<String, AmbientEntityRec>> replayAmbientEntityMap = new LinkedHashMap<>();
    public transient Set<String> allRecordedPlayerIds = new LinkedHashSet<>();
    public transient Map<String, TrackedJoin> trackedPlayerJoinTicks = new LinkedHashMap<>();
    public transient Map<String, List<DamageRecord>> playerDamageEventsMap = new LinkedHashMap<>();
    public transient Map<String, List<ItemUseRecord>> playerItemUseDataMap = new LinkedHashMap<>();
    public transient Map<String, Object> currentCamTransitionData = new LinkedHashMap<>();
    public transient Map<String, String> recordedPlayerNames = new LinkedHashMap<>();
    public transient Map<String, Map<Integer, String>> pendingCameraEvents = null;

    public static ReplaySession createDefault(String playerName, PlayerSettings settings) {
        ReplaySession session = new ReplaySession();
        session.playerName = playerName == null ? "" : playerName;
        if (settings != null) {
            session.entityRecordingEnabled = settings.entityRecording;
            session.multiplayerRecording = settings.multiplayerRecording;
        }
        return session;
    }

    /** Mirrors initializePlayerMaps() for a single player. */
    public void initializePlayerMaps(String playerId) {
        replayBlockStateMap.put(playerId, new BlockStateData());
        replayBlockInteractionAfterMap.put(playerId, new InteractionAfterData());
        replayBlockInteractionBeforeMap.put(playerId, new InteractionBeforeData());
        replayPositionDataMap.put(playerId, new PositionData());
        replayRotationDataMap.put(playerId, new RotationData());
        replayActionDataMap.put(playerId, new ActionData());
        replayEntityDataMap.put(playerId, new PlaybackEntityData());
        replayAmbientEntityMap.put(playerId, new LinkedHashMap<>());
        replayEquipmentDataMap.put(playerId, new EquipmentData());
        allRecordedPlayerIds.add(playerId);
        trackedPlayerJoinTicks.put(playerId, new TrackedJoin(0, null));
        playerDamageEventsMap.remove(playerId);
        playerItemUseDataMap.remove(playerId);
    }

    public int recordingLengthFor(String playerId) {
        PositionData data = replayPositionDataMap.get(playerId);
        if (data == null) {
            return 0;
        }
        return data.recordedPositions.size();
    }
}
