package org.replaycraft.ui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.powernukkitx.Player;
import org.powernukkitx.Server;
import org.powernukkitx.form.response.CustomResponse;
import org.powernukkitx.form.window.CustomForm;
import org.powernukkitx.form.window.ModalForm;
import org.powernukkitx.form.window.SimpleForm;
import org.powernukkitx.level.Level;
import org.powernukkitx.level.Location;
import org.replaycraft.ReplayCraftPlugin;
import org.replaycraft.core.WorldActions;
import org.replaycraft.model.CameraPosPoint;
import org.replaycraft.model.CameraRotPoint;
import org.replaycraft.model.PlayerSettings;
import org.replaycraft.model.ReplaySession;
import org.replaycraft.model.ReplayStates;
import org.replaycraft.model.SkinRecord;
import org.replaycraft.model.Vec2;
import org.replaycraft.model.Vec3;
import org.replaycraft.persistence.PlayerFile;
import org.replaycraft.persistence.SavedPlayerData;
import org.replaycraft.persistence.SavedSession;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * All ReplayCraft forms, ported from {@code replay/ui/*} of the Bedrock add-on. ActionFormData
 * becomes {@link SimpleForm}, ModalFormData becomes {@link CustomForm} and MessageFormData /
 * confirmation dialogs become {@link ModalForm}.
 */
public class Menus {
    public static final String NO_SESSION = "\u00a7c[ReplayCraft] Error: No replay session found for you.";
    public static final String PLEASE_CLICK_SUBMIT = "\u00a7f\u00a74[ReplayCraft] \u00a7f\u00a7cPlease Click Submit";
    public static final String WELCOME_CONTROLS =
            "\u00a7f\u00a74[ReplayCraft]\u00a7f Type /rc:controls in chat to be given the ReplayCraft control sticks!";

    private static final List<String> NAME_TYPES = List.of("Disable", "Player's Name", "Custom Name");
    private static final List<String> REPLAY_TYPES = List.of("Default Replay", "Ghost Replay");
    private static final List<String> PREVIEW_TYPES = List.of("Default Preview", "Ghost Preview");
    private static final List<String> CAMERA_TYPES = List.of(
            "None (Free Cam)", "Cinematic Cam", "Focus Cam", "Top-Down Focus (Fixed)", "Top-Down Focus (Dynamic)");
    private static final List<String> SKIN_MODELS = List.of("Steve 4px", "Alex 3px");

    /** ReplayCraft DBs shown in the database UI, in the original order. */
    public record DbColumn(String label, String id) {
    }

    public static final List<DbColumn> DB_COLUMNS = List.of(
            new DbColumn("Block Data", "replayCraftDatabase"),
            new DbColumn("Player Position", "replayCraftPlayerPosDatabase"),
            new DbColumn("Player Rotation", "replayCraftPlayerRotDatabase"),
            new DbColumn("Player Actions", "replayCraftPlayerActionsDatabase"),
            new DbColumn("Block Interactions", "replayCraftBlockInteractionsDatabase"),
            new DbColumn("Before Block Interactions", "replayCraftBeforeBlockInteractionsDatabase"),
            new DbColumn("Playback Entities", "replayCraftPlaybackEntityDatabase"),
            new DbColumn("Armor & Weapons", "replayCraftPlayerArmorWeaponsDatabase"),
            new DbColumn("Player Skins", "replayCraftSkinDatabase"),
            new DbColumn("Settings", "replayCraftSettingsDatabase"),
            new DbColumn("Ambient Entity's", "replayAmbientEntityDatabase"),
            new DbColumn("All Recorded Plater IDs", "replayAllRecordedPlayerIdsDatabase"),
            new DbColumn("Tracked Player Join Ticks", "replayTrackedPlayerJoinTicksDatabase"),
            new DbColumn("Player Damage Events", "replayCraftPlayerDamageEventsDataBase"));

    private static final List<String> EXTRA_DB_IDS = List.of(
            "replayCraftActiveSessionsDatabase",
            "replayCraftPlayerItemUseEventsDataBase",
            "replayCraftPlayerSettingsDatabase");

    private final ReplayCraftPlugin plugin;
    private final Gson pretty = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public Menus(ReplayCraftPlugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ small helpers

    private static int clamp(int value, int min, int max) {
        if (max < min) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static List<String> safeList(List<String> list, List<String> fallback) {
        if (list == null || list.isEmpty()) {
            return fallback;
        }
        return list;
    }

    private static double parseDouble(String raw) {
        if (raw == null) {
            return Double.NaN;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return Double.NaN;
        }
        try {
            return Double.parseDouble(trimmed);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private void playSound(Player player, String sound) {
        try {
            Level level = player.getLevel();
            if (level != null) {
                level.addSound(player, sound, 1f, 1f, player);
            }
        } catch (Throwable ignored) {
            // Sound playback is cosmetic.
        }
    }

    private void bass(Player player) {
        playSound(player, "note.bass");
    }

    private void noSession(Player player) {
        player.sendMessage(NO_SESSION);
    }

    private ReplaySession liveSession(Player player) {
        return plugin.sessions().getSession(player.getUniqueId());
    }

    // ------------------------------------------------------------------ state dispatcher

    /** Opens the menu belonging to the player's current replay state (replay-state-machine.js). */
    public void openStateMenu(Player player) {
        if (player == null) {
            return;
        }
        ReplaySession session = liveSession(player);
        if (session == null) {
            noSession(player);
            return;
        }
        String state = session.state == null ? ReplayStates.DEFAULT : session.state;
        switch (state) {
            case ReplayStates.REC_PENDING -> recordingMenu(player, session);
            case ReplayStates.REC_PAUSED -> pauseMenu(player, session);
            case ReplayStates.REC_SAVED -> previewMenu(player, session);
            case ReplayStates.REC_CAM_SETUP -> cameraMainMenu(player);
            case ReplayStates.REC_COMPLETED -> {
                boolean showCameraSetup = session.showCameraSetupUI;
                session.showCameraSetupUI = false;
                if (showCameraSetup) {
                    cameraMainMenu(player);
                } else {
                    replayMenu(player, session);
                }
            }
            case ReplayStates.EDITING_CAMERA_POS -> confirmEditedCameraPoint(player, session);
            case ReplayStates.REC_START_REP -> replayMenu(player, session);
            case ReplayStates.VIEW_START_REP -> previewMenu(player, session);
            default -> mainMenu(player);
        }
    }

    /** State-machine completion transition: camera menu when a camera replay finished, else replay menu. */
    public void openCompletedMenu(Player player, boolean showCameraSetup) {
        ReplaySession session = liveSession(player);
        if (session == null) {
            noSession(player);
            return;
        }
        session.showCameraSetupUI = false;
        if (showCameraSetup) {
            cameraMainMenu(player);
        } else {
            replayMenu(player, session);
        }
    }

    // ------------------------------------------------------------------ new session / main menu

    /** Confirm-new-session flow used by commands and the control stick when no session exists. */
    public void newSession(Player player) {
        ReplaySession existing = liveSession(player);
        if (existing != null) {
            String playerId = player.getUniqueId().toString();
            if (existing.replayController == null || existing.replayController.equals(playerId)) {
                if (!existing.multiPlayerReplayEnabled && existing.trackedPlayerIds.isEmpty()) {
                    existing.trackedPlayerIds.add(playerId);
                }
                existing.replayController = playerId;
            }
            openStateMenu(player);
            return;
        }
        ModalForm form = new ModalForm("\u00a79ReplayCraft: Confirm New Session.");
        form.content("Starting a new session will prevent you from being included in other replays. Are you sure you want to continue?");
        form.yes("Yes", p -> {
            String playerId = p.getUniqueId().toString();
            ReplaySession session = plugin.sessions().getOrCreateSession(p);
            if (!session.multiPlayerReplayEnabled && session.trackedPlayerIds.isEmpty()) {
                session.trackedPlayerIds.add(playerId);
            }
            session.replayController = playerId;
            openStateMenu(p);
        });
        form.no("No", p -> p.sendMessage("Session cancelled."));
        form.send(player);
    }

    /** uiReplayCraftMainMenu. */
    private void mainMenu(Player player) {
        SimpleForm form = new SimpleForm("\u00a79ReplayCraft [Replay Menu] v3.1.5\u00a7r");
        form.content("Recording: \u00a7bOff");
        form.addButton("Start Recording", this::setBuildNameForm);
        form.addButton("Load A Replay", p -> loadBuildName(p, 0));
        form.addButton("Delete A Replay", this::deleteBuildUi);
        form.addButton("Settings", this::mainSettings);
        form.send(player);
    }

    /** set-buildname.js. */
    public void setBuildNameForm(Player player) {
        CustomForm form = new CustomForm("Set Your Replay Name.");
        form.addInput("Replay Name:", "Enter Your Replay Name Here.");
        form.onSubmit((p, response) -> {
            String input = response.getInputResponse(0);
            if (input == null || input.trim().isEmpty()) {
                p.sendMessage("\u00a7f\u00a74[ReplayCraft]\u00a7f You must provide a valid name to start a new replay session.");
                bass(p);
                return;
            }
            String name = input.trim();
            ReplaySession session = plugin.sessions().getOrCreateSession(p);
            session.buildName = "rcData" + name;
            session.userInput = name;
            plugin.engine().startRecording(p, name);
            openStateMenu(p);
        });
        form.send(player);
    }

    /** load-buildname.js. */
    public void loadBuildName(Player player, int page) {
        UUID uuid = player.getUniqueId();
        List<String> builds = plugin.sessions().listBuilds(uuid);
        if (builds.isEmpty()) {
            player.sendMessage("No builds found for your ID.");
            return;
        }
        PlayerFile file = plugin.storage().file(uuid);
        List<String[]> options = new ArrayList<>(); // [name, "1" valid / "0" invalid]
        for (String buildKey : builds) {
            SavedSession saved = file.sessions.get(buildKey);
            boolean valid = saved != null && saved.settings != null && saved.settings.playerName != null;
            options.add(new String[]{buildKey.replaceFirst("^rcData", ""), valid ? "1" : "0"});
        }
        Collections.reverse(options);
        final int pageSize = 7;
        int totalPages = (int) Math.ceil(options.size() / (double) pageSize);
        final int currentPage = clamp(page, 0, totalPages - 1);
        List<String[]> pageOptions = options.subList(currentPage * pageSize,
                Math.min((currentPage + 1) * pageSize, options.size()));

        SimpleForm form = new SimpleForm("Select a Build to Load");
        for (String[] option : pageOptions) {
            String display = "1".equals(option[1]) ? option[0] : "\u00a7c" + option[0] + " (Incompatible)";
            form.addButton(display, p -> {
                if (!"1".equals(option[1])) {
                    p.sendMessage("\u00a7cThis build is incompatible with the current version of rc1.");
                    loadBuildName(p, currentPage);
                    return;
                }
                ReplaySession session = plugin.sessions().getOrCreateSession(p);
                String fullBuildName = "rcData" + option[0];
                session.buildName = fullBuildName;
                plugin.engine().loadFromDB(p, fullBuildName, true);
            });
        }
        if (currentPage > 0) {
            form.addButton("Back", p -> loadBuildName(p, currentPage - 1));
        }
        if (currentPage < totalPages - 1) {
            form.addButton("Next", p -> loadBuildName(p, currentPage + 1));
        }
        form.onClose(p -> p.sendMessage("Build selection canceled."));
        form.send(player);
    }

    /** remove-session-from-database.js. */
    public void deleteBuildUi(Player player) {
        UUID uuid = player.getUniqueId();
        List<String> builds = plugin.sessions().listBuilds(uuid);
        if (builds.isEmpty()) {
            player.sendMessage("No builds found for your ID.");
            return;
        }
        List<String> names = new ArrayList<>();
        for (String build : builds) {
            names.add(build.replaceFirst("^rcData", ""));
        }
        CustomForm form = new CustomForm("Please choose a replay to delete.");
        form.addDropdown("Available Builds", names, 0);
        form.onSubmit((p, response) -> {
            int index = response.getDropdownResponse(0).elementId();
            if (index < 0 || index >= names.size()) {
                return;
            }
            plugin.sessions().deleteFromDB(p.getUniqueId(), "rcData" + names.get(index));
        });
        form.send(player);
    }

    // ------------------------------------------------------------------ recording / pause / preview / replay menus

    /** replaycraft-recording-menu.js (state recPending). */
    private void recordingMenu(Player player, ReplaySession session) {
        SimpleForm form = new SimpleForm("\u00a79ReplayCraft: Recording Menu");
        form.content("Recording: \u00a7bOn (Background)");
        form.addButton("Save Recording", p -> {
            plugin.engine().doSave(p);
            openStateMenu(p);
        });
        form.addButton("Pause Recording", p -> {
            plugin.engine().doPause(p);
            openStateMenu(p);
        });
        form.addButton("Cancel Recording", this::cancelRec);
        form.send(player);
    }

    /** replaycraft-pause-menu.js (state recPaused). */
    private void pauseMenu(Player player, ReplaySession session) {
        SimpleForm form = new SimpleForm("\u00a79ReplayCraft: Recording Menu");
        form.content("Recording: \u00a7bPaused");
        form.addButton("Save Recording", p -> {
            plugin.engine().doSave(p);
            openStateMenu(p);
        });
        form.addButton("Resume Recording", p -> {
            plugin.engine().doResume(p);
            openStateMenu(p);
        });
        form.addButton("Cancel Recording", this::cancelRec);
        form.send(player);
    }

    /** replaycraft-preview-menu.js (state recSaved). */
    private void previewMenu(Player player, ReplaySession session) {
        SimpleForm form = new SimpleForm("\u00a79ReplayCraft: Preview Menu");
        form.content("Recording: \u00a7bSaved (Off)");
        form.addButton("Preview Replay [Free Cam]", p -> {
            plugin.engine().doViewReplay(p);
            openStateMenu(p);
        });
        form.addButton("Stop Preview", p -> {
            plugin.engine().doStopPreview(p);
            openStateMenu(p);
        });
        form.addButton("Skin Setup", this::setSkinForm);
        form.addButton("Preview Settings", this::previewSettings);
        form.addButton("Start Camera Setup", p -> plugin.engine().doCamSetup(p));
        form.addButton("Cancel Recording", this::cancelRec);
        form.addButton("Load A Replay", p -> loadBuildName(p, 0));
        form.send(player);
    }

    /** replaycraft-replay-menu.js (state recCompleted without camera setup). */
    private void replayMenu(Player player, ReplaySession session) {
        SimpleForm form = new SimpleForm("\u00a79ReplayCraft: Finalize & Record");
        form.content("Select options below to finalize your replay and start recording your screen.");
        form.addButton("Start Replay", p -> {
            plugin.engine().doReplay(p, 0);
            openStateMenu(p);
        });
        form.addButton("Stop Replay", p -> {
            plugin.engine().doStopReplay(p);
            openStateMenu(p);
        });
        form.addButton("Settings", this::replaySettings);
        form.addButton("Go Back (Cam Setup)", p -> plugin.engine().doCamSetupGoBack(p));
        form.addButton("Load Structure Or Reset", this::cancelRec);
        form.addButton("Load A Replay", p -> loadBuildName(p, 0));
        form.send(player);
    }

    /** cancel-recording.js. */
    public void cancelRec(Player player) {
        SimpleForm form = new SimpleForm("\u00a79ReplayCraft [Replay Menu] v3.1.5\u00a7r");
        form.content("Made By \u00a76DarkBlock Gaming\u00a7r");
        form.addButton("Load Build & Reset", p -> plugin.engine().doSaveReset(p));
        form.addButton("Delete Progress", p -> plugin.engine().deletePro(p));
        form.send(player);
    }

    // ------------------------------------------------------------------ settings forms

    /** settings/main-settings.js. */
    public void mainSettings(Player player) {
        ReplaySession session = liveSession(player);
        if (session == null) {
            noSession(player);
            return;
        }
        CustomForm form = new CustomForm("\u00a7bReplayCraft Settings\u00a7r");
        form.addToggle("Sound Cues", session.soundCue);
        form.addToggle("Text Prompts", session.textPrompt);
        form.addToggle("Hide HUD During Replay? ", session.hideHUD);
        form.onSubmit((p, response) -> {
            session.soundCue = response.getToggleResponse(0);
            session.textPrompt = response.getToggleResponse(1);
            session.hideHUD = response.getToggleResponse(2);
        });
        form.onClose(p -> {
            if (session.textPrompt) {
                p.sendMessage(PLEASE_CLICK_SUBMIT);
            }
            bass(p);
        });
        form.send(player);
    }

    /** settings/preview-settings.js. */
    public void previewSettings(Player player) {
        ReplaySession session = liveSession(player);
        if (session == null) {
            noSession(player);
            return;
        }
        if (session.isReplayActive) {
            if (session.textPrompt) {
                player.sendMessage("\u00a7f\u00a74[ReplayCraft] \u00a7f\u00a7cWait For Replay Preview End");
            }
            if (session.soundCue) {
                bass(player);
            }
            return;
        }
        List<String> skins = safeList(session.skinTypes, ReplaySession.DEFAULT_SKIN_TYPES);
        CustomForm form = new CustomForm("Preview Settings");
        form.addDropdown("Preview Type", PREVIEW_TYPES, clamp(session.settingReplayType, 0, PREVIEW_TYPES.size() - 1));
        form.addDropdown("Choose Preview Player Skin", skins, clamp(session.chosenReplaySkin, 0, skins.size() - 1));
        form.addDropdown("Name Of Preview Player", NAME_TYPES, clamp(session.settingNameType, 0, NAME_TYPES.size() - 1));
        form.addInput("Custom Name", "", session.settingCustomName == null ? "" : session.settingCustomName);
        form.onSubmit((p, response) -> {
            session.settingReplayType = response.getDropdownResponse(0).elementId();
            session.chosenReplaySkin = response.getDropdownResponse(1).elementId();
            session.settingNameType = response.getDropdownResponse(2).elementId();
            session.settingCustomName = response.getInputResponse(3);
        });
        form.onClose(p -> {
            if (session.textPrompt) {
                p.sendMessage(PLEASE_CLICK_SUBMIT);
            }
            if (session.soundCue) {
                bass(p);
            }
        });
        form.send(player);
    }

    /** settings/replay-settings.js. */
    public void replaySettings(Player player) {
        ReplaySession session = liveSession(player);
        if (session == null) {
            noSession(player);
            return;
        }
        if (session.isReplayActive) {
            if (session.textPrompt) {
                player.sendMessage("\u00a7f\u00a74[ReplayCraft] \u00a7f\u00a7cPlease Wait For Replay To Be Completed or Click Stop Replay");
            }
            if (session.soundCue) {
                bass(player);
            }
            return;
        }
        Server server = plugin.getServer();
        List<String> trackedIds = new ArrayList<>();
        if (session.trackedPlayerIds != null) {
            for (String id : session.trackedPlayerIds) {
                if (id != null && !trackedIds.contains(id)) {
                    trackedIds.add(id);
                }
            }
        }
        List<String> playerNames = new ArrayList<>();
        for (String id : trackedIds) {
            Player tp = WorldActions.onlinePlayer(server, id);
            if (tp != null) {
                playerNames.add(tp.getName());
            } else if (session.recordedPlayerNames != null && session.recordedPlayerNames.containsKey(id)) {
                playerNames.add(String.valueOf(session.recordedPlayerNames.get(id)));
            } else {
                playerNames.add(id);
            }
        }
        if (playerNames.isEmpty()) {
            trackedIds.add(player.getUniqueId().toString());
            playerNames.add(player.getName());
        }
        final List<String> idsFinal = trackedIds;
        final List<String> namesFinal = playerNames;
        List<String> skins = safeList(session.skinTypes, ReplaySession.DEFAULT_SKIN_TYPES);
        List<String> easeTypes = safeList(session.easeTypes, ReplaySession.DEFAULT_EASE_TYPES);
        List<String> affectOptions = new ArrayList<>();
        affectOptions.add("All Players");
        affectOptions.addAll(namesFinal);

        CustomForm form = new CustomForm("Replay Settings");
        form.addDropdown("Replay Type", REPLAY_TYPES, clamp(session.settingReplayType, 0, REPLAY_TYPES.size() - 1));
        form.addDropdown("Choose Replay Player Skin", skins, clamp(session.chosenReplaySkin, 0, skins.size() - 1));
        form.addDropdown("Name Of Replay Player", NAME_TYPES, clamp(session.settingNameType, 0, NAME_TYPES.size() - 1));
        form.addInput("Custom Name", "", session.settingCustomName == null ? "" : session.settingCustomName);
        form.addDropdown("Camera Ease Type", easeTypes, clamp(session.replayCamEase, 0, easeTypes.size() - 1));
        form.addDropdown("Camera Type", CAMERA_TYPES, clamp(session.settingCameraType, 0, CAMERA_TYPES.size() - 1));
        form.addDropdown("Focus On (Player)", namesFinal, clamp(session.focusPlayerSelection, 0, namesFinal.size() - 1));
        form.addDropdown("Affect Camera Of Players", affectOptions, clamp(session.affectCameraSelection, 0, affectOptions.size() - 1));
        form.addSlider("Top-down Cam Height ", 2, 20, 1, clamp(session.topDownCamHight, 2, 20));
        form.onSubmit((p, response) -> {
            session.settingReplayType = response.getDropdownResponse(0).elementId();
            session.chosenReplaySkin = response.getDropdownResponse(1).elementId();
            session.settingNameType = response.getDropdownResponse(2).elementId();
            session.settingCustomName = response.getInputResponse(3);
            session.replayCamEase = response.getDropdownResponse(4).elementId();
            session.settingCameraType = response.getDropdownResponse(5).elementId();
            session.focusPlayerSelection = response.getDropdownResponse(6).elementId();
            int focusIdx = clamp(session.focusPlayerSelection, 0, idsFinal.size() - 1);
            session.cameraFocusPlayer = idsFinal.get(focusIdx);
            session.affectCameraSelection = response.getDropdownResponse(7).elementId();
            if (session.affectCameraSelection == 0) {
                session.cameraAffectedPlayers = new ArrayList<>(idsFinal);
            } else {
                int affectIdx = clamp(session.affectCameraSelection - 1, 0, idsFinal.size() - 1);
                session.cameraAffectedPlayers = new ArrayList<>();
                session.cameraAffectedPlayers.add(idsFinal.get(affectIdx));
            }
            session.topDownCamHight = Math.round(response.getSliderResponse(8));
        });
        form.onClose(p -> {
            if (session.textPrompt) {
                p.sendMessage(PLEASE_CLICK_SUBMIT);
            }
            if (session.soundCue) {
                bass(p);
            }
        });
        form.send(player);
    }

    /** settings/set-skin.js. */
    public void setSkinForm(Player player) {
        UUID uuid = player.getUniqueId();
        ReplaySession session = liveSession(player);
        SkinRecord rec = plugin.sessions().skin(uuid);
        List<String> skins = session != null
                ? safeList(session.skinTypes, ReplaySession.DEFAULT_SKIN_TYPES) : ReplaySession.DEFAULT_SKIN_TYPES;
        List<String> capes = session != null
                ? safeList(session.capeTypes, ReplaySession.DEFAULT_CAPE_TYPES) : ReplaySession.DEFAULT_CAPE_TYPES;
        CustomForm form = new CustomForm("\u00a7bReplayCraft Settings\u00a7r");
        form.addDropdown("Choose Replay Player Skin", skins, clamp(rec.skin, 0, skins.size() - 1));
        form.addDropdown("Choose Skin Type", SKIN_MODELS, clamp(rec.model, 0, SKIN_MODELS.size() - 1));
        form.addDropdown("Cape", capes, clamp(rec.cape, 0, capes.size() - 1));
        form.onSubmit((p, response) -> {
            int skin = response.getDropdownResponse(0).elementId();
            int model = response.getDropdownResponse(1).elementId();
            int cape = response.getDropdownResponse(2).elementId();
            plugin.sessions().setSkin(p.getUniqueId(), new SkinRecord(skin, model, cape));
        });
        form.send(player);
    }

    /** settings/instant-camera-point.js. */
    public void isInstantCameraPoint(Player player) {
        CustomForm form = new CustomForm("Instant Camera Point");
        form.addToggle("Make this camera point instant?", false);
        form.onSubmit((p, response) -> plugin.engine().addCameraPoint(p, response.getToggleResponse(0)));
        form.send(player);
    }

    // ------------------------------------------------------------------ camera setup menus

    /** replaycraft-camera-menu.js — camera main menu. */
    public void cameraMainMenu(Player player) {
        SimpleForm form = new SimpleForm("\u00a79ReplayCraft: Camera Main Menu");
        form.content("Select a category below to continue:");
        form.addButton("Timeline / Playback", this::showTimelineMenu);
        form.addButton("Recording Controls", this::showCameraRecordingMenu);
        form.addButton("Save / Load", this::showSaveLoadMenu);
        form.send(player);
    }

    private void showTimelineMenu(Player player) {
        SimpleForm form = new SimpleForm("\u00a79ReplayCraft: Timeline / Playback");
        form.addButton("Load Frame (Ticks)", this::loadFrameTicksForm);
        form.addButton("Load Frame (Seconds)", this::loadFrameSecondsForm);
        form.addButton("Add Camera Point", this::handleAddCameraPoint);
        form.addButton("Timeline (Ticks)", p -> openCameraReplaySelectForm(p, false));
        form.addButton("Timeline (Seconds)", p -> openCameraReplaySelectForm(p, true));
        form.addButton("Back", this::cameraMainMenu);
        form.onClose(this::cameraMainMenu);
        form.send(player);
    }

    private void handleAddCameraPoint(Player player) {
        if (player.getGamemode() != Player.CREATIVE) {
            // Non-creative players fly to position their camera (hardcore worlds are not detectable in PNX).
            plugin.engine().enableFlight(player);
            return;
        }
        isInstantCameraPoint(player);
    }

    private void showCameraRecordingMenu(Player player) {
        SimpleForm form = new SimpleForm("\u00a79ReplayCraft: Recording Controls");
        form.addButton("Cancel Recording", this::cancelRec);
        form.addButton("Reset Camera Setup", p -> {
            ReplaySession session = liveSession(p);
            if (session == null) {
                noSession(p);
                return;
            }
            plugin.engine().resetCamSetup(session, p, true);
        });
        form.addButton("Proceed Further", p -> plugin.engine().doProceedFurther(p));
        form.addButton("Back", this::cameraMainMenu);
        form.onClose(this::cameraMainMenu);
        form.send(player);
    }

    private void showSaveLoadMenu(Player player) {
        SimpleForm form = new SimpleForm("\u00a79ReplayCraft: Save / Load");
        form.addButton("Save Current Camera Points", p -> {
            ReplaySession session = liveSession(p);
            if (session == null) {
                noSession(p);
                return;
            }
            plugin.sessions().saveSession(p, session);
        });
        form.addButton("Load Existing Camera Points", p -> plugin.engine().respawnCameraEntities(p));
        form.addButton("Back", this::cameraMainMenu);
        form.onClose(this::cameraMainMenu);
        form.send(player);
    }

    /** load-frame-ticks-form.js. */
    private void loadFrameTicksForm(Player player) {
        ReplaySession session = liveSession(player);
        if (session == null) {
            noSession(player);
            return;
        }
        int currentTick = session.targetFrameTick;
        int maxTick = Math.max(session.recordingEndTick, 0);
        int lastCamTick = lastCameraTick(session);
        int sliderMin = lastCamTick;
        int sliderMax = Math.max(maxTick, sliderMin);
        int defaultSlider = clamp(currentTick, sliderMin, sliderMax);
        CustomForm form = new CustomForm("Load Frames - Ticks");
        form.addSlider("This is the most accurate way of loading frames.\n\nSelect Frame (Ticks)",
                sliderMin, sliderMax, 1, defaultSlider);
        form.addInput("Enter Frame Tick", "Enter Frame Tick", String.valueOf(lastCamTick));
        form.onSubmit((p, response) -> {
            ReplaySession s = liveSession(p);
            if (s == null) {
                noSession(p);
                return;
            }
            int sliderTick = Math.round(response.getSliderResponse(0));
            double textTick = parseDouble(response.getInputResponse(1));
            double selected = Double.isNaN(textTick) || sliderTick > textTick ? sliderTick : textTick;
            int target = clamp((int) selected, sliderMin, sliderMax);
            plugin.engine().loadFrameAtTick(p, s, target);
        });
        form.send(player);
    }

    /** load-frame-seconds-form.js. */
    private void loadFrameSecondsForm(Player player) {
        ReplaySession session = liveSession(player);
        if (session == null) {
            noSession(player);
            return;
        }
        int totalTicks = Math.max(session.recordingEndTick, 0);
        int totalSeconds = totalTicks / 20;
        int currentSeconds = Math.max(session.targetFrameTick, 0) / 20;
        int lastCamTick = lastCameraTick(session);
        int lastCamSeconds = lastCamTick / 20;
        int sliderMin = lastCamSeconds;
        int sliderMax = Math.max(totalSeconds, sliderMin);
        int defaultSlider = clamp(currentSeconds, sliderMin, sliderMax);
        session.targetFrameTick = Math.min(session.targetFrameTick, totalTicks);
        String label = "These values are slightly rounded off.\n\u00a7bAccurate time: \u00a7r"
                + String.format(Locale.ROOT, "%.2f", totalTicks / 20.0) + "\n\nSelect Frame (Secs)";
        CustomForm form = new CustomForm("Load Frames - Seconds");
        form.addSlider(label, sliderMin, sliderMax, 1, defaultSlider);
        form.addInput("Enter Frame Seconds", "Enter Frame Seconds", String.valueOf(lastCamSeconds));
        form.onSubmit((p, response) -> {
            ReplaySession s = liveSession(p);
            if (s == null) {
                noSession(p);
                return;
            }
            double sliderVal = response.getSliderResponse(0);
            double textVal = parseDouble(response.getInputResponse(1));
            double selectedSeconds = Double.isNaN(textVal) || sliderVal > textVal ? sliderVal : textVal;
            int targetTick = (int) Math.min(Math.round(selectedSeconds * 20), totalTicks);
            plugin.engine().loadFrameAtTick(p, s, targetTick);
        });
        form.send(player);
    }

    private static int lastCameraTick(ReplaySession session) {
        int last = 0;
        if (session.replayCamPos != null) {
            for (CameraPosPoint point : session.replayCamPos) {
                if (point != null) {
                    last = Math.max(last, point.tick);
                }
            }
        }
        return last;
    }

    /**
     * timeline/select-camera-point-ticks.js and select-camera-point-seconds.js: reloads camera
     * points, then lists them with play/edit/remove actions.
     */
    public void openCameraReplaySelectForm(Player player, boolean seconds) {
        ReplaySession session = liveSession(player);
        if (session == null) {
            noSession(player);
            return;
        }
        // Persist in-memory camera points first so the reload cannot lose unsaved changes.
        plugin.sessions().saveSession(player, session);
        WorldActions.removeEntities(player, false);
        plugin.engine().respawnCameraEntities(player);
        ReplaySession refreshed = liveSession(player);
        if (refreshed == null) {
            noSession(player);
            return;
        }
        session = refreshed;
        plugin.sessions().saveSession(player, session);
        if (seconds) {
            session.showCameraSetupUI = false;
        }
        if (session.replayCamPos == null || session.replayCamPos.isEmpty()) {
            player.sendMessage("\u00a7f\u00a74[ReplayCraft] \u00a7f\u00a7cNo Camera Points Found");
            return;
        }
        final List<CameraPosPoint> camPoints = new ArrayList<>(session.replayCamPos);
        SimpleForm form = new SimpleForm("Select Camera Point");
        form.content(seconds
                ? "Choose a camera point (by seconds) to load, edit, or remove:"
                : "Choose a camera point (by tick) to load, edit, or remove:");
        form.addButton(seconds ? "\u00a72\u25b6 Start from Beginning (0s)" : "\u00a72\u25b6 Start from Beginning (Tick 0)",
                p -> openManageCameraPoint(p, -1, 0, seconds));
        for (int i = 0; i < camPoints.size(); i++) {
            final int index = i;
            CameraPosPoint point = camPoints.get(i);
            String label = seconds
                    ? "Point " + (i + 1) + " - " + Math.round(point.tick / 20.0) + "s"
                    : "Point " + (i + 1) + " - Tick " + point.tick;
            form.addButton(label, p -> openManageCameraPoint(p, index, point.tick, seconds));
        }
        form.send(player);
    }

    private void openManageCameraPoint(Player player, int pointIndex, int tickToUse, boolean seconds) {
        ReplaySession session = liveSession(player);
        if (session == null) {
            noSession(player);
            return;
        }
        SimpleForm form = new SimpleForm(pointIndex == -1 ? "Manage Start Point" : "Manage Point " + (pointIndex + 1));
        form.content(seconds ? "Time: " + Math.round(tickToUse / 20.0) + "s" : "Tick: " + tickToUse);
        form.addButton("\u00a7a\u25b6 Play from this Point", p -> playFromCameraPoint(p, pointIndex, tickToUse));
        if (pointIndex != -1) {
            form.addButton(seconds ? "\u00a7e\u270f Edit Time (Seconds)" : "\u00a7e\u270f Edit Tick",
                    p -> {
                        if (seconds) {
                            editCameraPointSeconds(p, pointIndex);
                        } else {
                            editCameraPointTick(p, pointIndex);
                        }
                    });
            form.addButton("\u00a76\u270f Edit Position/Rotation", p -> editCameraPointPosition(p, pointIndex));
            form.addButton("\u00a7c\u2718 Remove Point",
                    p -> removeCameraPoint(p, pointIndex, seconds));
        }
        form.send(player);
    }

    /** startReplay() inside the timeline forms. */
    private void playFromCameraPoint(Player player, int pointIndex, int tickToUse) {
        ReplaySession session = liveSession(player);
        if (session == null) {
            noSession(player);
            return;
        }
        session.targetFrameTick = tickToUse;
        session.currentTick = tickToUse;
        session.showCameraSetupUI = true;
        session.frameLoaded = true;
        WorldActions.removeEntities(player, false);
        for (Player tracked : WorldActions.trackedPlayers(plugin.getServer(), session)) {
            WorldActions.clearStructure(tracked, session);
        }
        for (String recordedId : session.allRecordedPlayerIds) {
            WorldActions.loadBlocksUpToTick(session.targetFrameTick, session, recordedId, player.getLevel());
        }
        plugin.engine().doReplay(player, pointIndex == -1 ? 0 : pointIndex);
    }

    /** timeline/edit-camera-point-tick.js. */
    private void editCameraPointTick(Player player, int index) {
        ReplaySession session = liveSession(player);
        if (session == null) {
            noSession(player);
            return;
        }
        if (index < 0 || index >= session.replayCamPos.size()) {
            return;
        }
        int oldTick = session.replayCamPos.get(index).tick;
        CustomForm form = new CustomForm("Edit Camera Point");
        form.addInput("Enter new tick value:", "e.g. 240", String.valueOf(oldTick));
        form.onSubmit((p, response) -> {
            ReplaySession s = liveSession(p);
            if (s == null) {
                noSession(p);
                return;
            }
            if (index >= s.replayCamPos.size() || index >= s.replayCamRot.size()) {
                return;
            }
            String raw = response.getInputResponse(0);
            int newTick;
            try {
                newTick = Integer.parseInt(raw == null ? "" : raw.trim());
            } catch (NumberFormatException e) {
                p.sendMessage("\u00a7cInvalid tick value.");
                return;
            }
            for (int i = 0; i < s.replayCamPos.size(); i++) {
                if (i != index && s.replayCamPos.get(i).tick == newTick) {
                    p.sendMessage("\u00a7cA camera point already exists at that tick.");
                    return;
                }
            }
            s.replayCamPos.get(index).tick = newTick;
            s.replayCamRot.get(index).tick = newTick;
            p.sendMessage("\u00a7aCamera point updated to tick " + newTick + ".");
        });
        form.send(player);
    }

    /** timeline/edit-camera-point-seconds.js. */
    private void editCameraPointSeconds(Player player, int index) {
        ReplaySession session = liveSession(player);
        if (session == null) {
            noSession(player);
            return;
        }
        if (index < 0 || index >= session.replayCamPos.size()) {
            return;
        }
        long oldSeconds = Math.round(session.replayCamPos.get(index).tick / 20.0);
        CustomForm form = new CustomForm("Edit Camera Point");
        form.addInput("Enter new time in seconds:", "e.g. 240", String.valueOf(oldSeconds));
        form.onSubmit((p, response) -> {
            ReplaySession s = liveSession(p);
            if (s == null) {
                noSession(p);
                return;
            }
            if (index >= s.replayCamPos.size() || index >= s.replayCamRot.size()) {
                return;
            }
            String raw = response.getInputResponse(0);
            int newSeconds;
            try {
                newSeconds = Integer.parseInt(raw == null ? "" : raw.trim());
            } catch (NumberFormatException e) {
                p.sendMessage("\u00a7cInvalid time value.");
                return;
            }
            int newTick = newSeconds * 20;
            for (int i = 0; i < s.replayCamPos.size(); i++) {
                if (i != index && s.replayCamPos.get(i).tick == newTick) {
                    p.sendMessage("\u00a7cA camera point already exists at that time.");
                    return;
                }
            }
            s.replayCamPos.get(index).tick = newTick;
            s.replayCamRot.get(index).tick = newTick;
            p.sendMessage("\u00a7aCamera point updated to " + newSeconds + " second(s).");
        });
        form.send(player);
    }

    /** "Edit Position/Rotation": teleports to the point and arms the control-stick confirm state. */
    private void editCameraPointPosition(Player player, int index) {
        ReplaySession session = liveSession(player);
        if (session == null) {
            noSession(player);
            return;
        }
        if (index < 0 || index >= session.replayCamPos.size() || index >= session.replayCamRot.size()) {
            return;
        }
        CameraPosPoint cam = session.replayCamPos.get(index);
        CameraRotPoint rot = session.replayCamRot.get(index);
        if (cam.position == null) {
            return;
        }
        session.editingCamIndex = index;
        session.state = ReplayStates.EDITING_CAMERA_POS;
        Vec2 rotation = rot.rotation == null ? new Vec2() : rot.rotation;
        try {
            player.teleport(new Location(cam.position.x, cam.position.y, cam.position.z,
                    rotation.y, rotation.x, player.getLevel()));
        } catch (Throwable ignored) {
            // Teleport may fail if the chunk is unloaded; the state is still armed.
        }
        player.sendMessage("\u00a7f\u00a74[ReplayCraft]\u00a7fYou have been Teleported to camera point. "
                + "Use the Replay stick to confirm the new location and rotation.");
    }

    /** timeline/remove-camera-point.js and remove-camera-point-seconds.js. */
    private void removeCameraPoint(Player player, int index, boolean seconds) {
        ReplaySession session = liveSession(player);
        if (session == null) {
            noSession(player);
            return;
        }
        if (index < 0 || index >= session.replayCamPos.size() || index >= session.replayCamRot.size()) {
            return;
        }
        session.replayCamPos.remove(index);
        session.replayCamRot.remove(index);
        int lastCamTick = 0;
        for (CameraPosPoint cam : session.replayCamPos) {
            lastCamTick = Math.max(lastCamTick, cam.tick);
        }
        if (seconds) {
            session.targetFrameTick = Math.min(session.targetFrameTick, lastCamTick);
        } else {
            session.startingValueTick = lastCamTick;
        }
        WorldActions.removeEntities(player, false);
        plugin.sessions().saveSession(player, session);
        WorldActions.cleanupReplayEntities(session);
        plugin.engine().respawnCameraEntities(player);
        player.sendMessage("\u00a7cCamera point " + (index + 1) + " removed.");
    }

    /**
     * State "editingCameraPos": stores the player's current head position and rotation into the
     * camera point selected from the timeline editor and returns to the camera main menu.
     */
    public void confirmEditedCameraPoint(Player player, ReplaySession session) {
        int camIndex = session.editingCamIndex;
        if (camIndex < 0 || camIndex >= session.replayCamPos.size() || camIndex >= session.replayCamRot.size()) {
            player.sendMessage("\u00a7cNo camera point selected to edit.");
            if (session.soundCue) {
                bass(player);
            }
            return;
        }
        session.replayCamPos.get(camIndex).position =
                new Vec3(player.getX(), player.getY() + player.getEyeHeight(), player.getZ());
        session.replayCamRot.get(camIndex).rotation = new Vec2(player.getPitch(), player.getYaw());
        session.editingCamIndex = -1;
        plugin.sessions().saveSession(player, session);
        WorldActions.removeEntities(player, false);
        plugin.engine().respawnCameraEntities(player);
        ReplaySession refreshed = liveSession(player);
        if (refreshed == null) {
            refreshed = session;
        }
        refreshed.editingCamIndex = -1;
        refreshed.state = ReplayStates.REC_CAM_SETUP;
        player.sendMessage("\u00a7f\u00a74[ReplayCraft] \u00a7fCamera point " + (camIndex + 1) + " updated successfully.");
        if (refreshed.soundCue) {
            playSound(player, "random.orb");
        }
        openStateMenu(player);
    }

    // ------------------------------------------------------------------ session manager UI (debug)

    /** active-sessions.js: lists live sessions and lets an admin browse/delete one. */
    public void openSessionManagerUi(Player player) {
        Map<UUID, ReplaySession> live = plugin.sessions().sessions();
        List<String> ids = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (Map.Entry<UUID, ReplaySession> entry : live.entrySet()) {
            ReplaySession session = entry.getValue();
            if (session == null) {
                continue;
            }
            String id = entry.getKey().toString();
            String name = session.playerName == null || session.playerName.isEmpty() ? "(unknown)" : session.playerName;
            ids.add(id);
            labels.add(id + " (" + name + ")");
        }
        if (labels.isEmpty()) {
            CustomForm form = new CustomForm("Active Replay Sessions");
            form.addDropdown("Select a player", List.of("No active sessions"), 0);
            form.onSubmit((p, r) -> p.sendMessage("\u00a7cThere are no active replay sessions right now."));
            form.onClose(p -> p.sendMessage("\u00a7cThere are no active replay sessions right now."));
            form.send(player);
            return;
        }
        CustomForm form = new CustomForm("Active Replay Sessions");
        form.addDropdown("Select a player", labels, 0);
        form.onSubmit((p, response) -> {
            int index = response.getDropdownResponse(0).elementId();
            if (index < 0 || index >= ids.size()) {
                return;
            }
            String sessionId = ids.get(index);
            if (!plugin.sessions().sessions().containsKey(UUID.fromString(sessionId))) {
                p.sendMessage("\u00a7cNo session found for " + sessionId);
                return;
            }
            showSessionExplorerPage(p, sessionId, 0);
        });
        form.send(player);
    }

    private void showSessionExplorerPage(Player player, String sessionId, int page) {
        ReplaySession session;
        try {
            session = plugin.sessions().sessions().get(UUID.fromString(sessionId));
        } catch (IllegalArgumentException e) {
            session = null;
        }
        if (session == null) {
            player.sendMessage("\u00a7cNo session found for " + sessionId);
            return;
        }
        List<Field> fields = new ArrayList<>();
        for (Field field : ReplaySession.class.getDeclaredFields()) {
            int mods = field.getModifiers();
            if (Modifier.isStatic(mods) || field.isSynthetic()) {
                continue;
            }
            field.setAccessible(true);
            fields.add(field);
        }
        final int pageLimit = 25;
        int totalPages = Math.max((int) Math.ceil(fields.size() / (double) pageLimit), 1);
        final int currentPage = clamp(page, 0, totalPages - 1);
        List<Field> pageFields = fields.subList(currentPage * pageLimit,
                Math.min((currentPage + 1) * pageLimit, fields.size()));

        SimpleForm form = new SimpleForm("Session: " + sessionId + " (Page " + (currentPage + 1) + "/" + totalPages + ")");
        form.content("Select a key to view its value:");
        for (Field field : pageFields) {
            String label = field.getName();
            Object value = readField(field, session);
            if (value instanceof Map<?, ?> map) {
                label += " \u00a77(" + formatBytes(estimateMapMemory(map)) + ")";
            }
            final String key = field.getName();
            form.addButton(label, p -> showSessionKeyValuePage(p, sessionId, key, 0));
        }
        if (totalPages > 1) {
            if (currentPage > 0) {
                form.addButton("\u23ea Previous Page", p -> showSessionExplorerPage(p, sessionId, currentPage - 1));
            }
            if (currentPage + 1 < totalPages) {
                form.addButton("Next Page \u23e9", p -> showSessionExplorerPage(p, sessionId, currentPage + 1));
            }
        }
        form.addButton("\u00a7cDelete Session", p -> confirmDeleteSession(p, sessionId));
        form.send(player);
    }

    private void showSessionKeyValuePage(Player player, String sessionId, String key, int page) {
        ReplaySession session;
        try {
            session = plugin.sessions().sessions().get(UUID.fromString(sessionId));
        } catch (IllegalArgumentException e) {
            session = null;
        }
        if (session == null) {
            player.sendMessage("\u00a7cNo session found for " + sessionId);
            return;
        }
        String json;
        try {
            Field field = ReplaySession.class.getDeclaredField(key);
            field.setAccessible(true);
            Object value = field.get(session);
            json = value == null ? "null" : pretty.toJson(value);
        } catch (Throwable t) {
            json = "[Unserializable]";
        }
        final int pageLimit = 800;
        int pageCount = Math.max((int) Math.ceil(json.length() / (double) pageLimit), 1);
        final int currentPage = clamp(page, 0, pageCount - 1);
        int start = currentPage * pageLimit;
        int end = Math.min(start + pageLimit, json.length());
        String chunk = json.substring(start, end);
        final String jsonFinal = json;

        SimpleForm form = new SimpleForm(sessionId + " \u27a1 " + key + " (Page " + (currentPage + 1) + "/" + pageCount + ")");
        form.content(chunk);
        form.addButton("Back", p -> showSessionExplorerPage(p, sessionId, 0));
        boolean hasNext = currentPage + 1 < pageCount;
        form.addButton(hasNext ? "Next" : "Close", p -> {
            if (hasNext) {
                showSessionKeyValuePageChunk(p, sessionId, key, jsonFinal, currentPage + 1);
            }
        });
        form.send(player);
    }

    private void showSessionKeyValuePageChunk(Player player, String sessionId, String key, String json, int page) {
        final int pageLimit = 800;
        int pageCount = Math.max((int) Math.ceil(json.length() / (double) pageLimit), 1);
        final int currentPage = clamp(page, 0, pageCount - 1);
        int start = currentPage * pageLimit;
        int end = Math.min(start + pageLimit, json.length());
        String chunk = json.substring(start, end);
        SimpleForm form = new SimpleForm(sessionId + " \u27a1 " + key + " (Page " + (currentPage + 1) + "/" + pageCount + ")");
        form.content(chunk);
        form.addButton("Back", p -> showSessionExplorerPage(p, sessionId, 0));
        boolean hasNext = currentPage + 1 < pageCount;
        form.addButton(hasNext ? "Next" : "Close", p -> {
            if (hasNext) {
                showSessionKeyValuePageChunk(p, sessionId, key, json, currentPage + 1);
            }
        });
        form.send(player);
    }

    private void confirmDeleteSession(Player player, String sessionId) {
        ModalForm form = new ModalForm("Confirm Deletion");
        form.content("Are you sure you want to delete the session for \"" + sessionId + "\"?");
        form.yes("\u00a7cYes, delete", p -> {
            UUID id;
            try {
                id = UUID.fromString(sessionId);
            } catch (IllegalArgumentException e) {
                p.sendMessage("\u00a7cNo session found for " + sessionId);
                return;
            }
            plugin.sessions().removeSession(id);
            p.sendMessage("\u00a7aDeleted session for " + sessionId + ".");
        });
        form.no("Cancel", p -> p.sendMessage("\u00a77Session deletion cancelled."));
        form.send(player);
    }

    private static Object readField(Field field, Object target) {
        try {
            return field.get(target);
        } catch (Throwable t) {
            return null;
        }
    }

    private long estimateMapMemory(Map<?, ?> map) {
        if (map == null || map.isEmpty()) {
            return 0;
        }
        int count = 0;
        long total = 0;
        for (Object value : map.values()) {
            if (count >= 50) {
                break;
            }
            try {
                String str = pretty.toJson(value);
                total += str == null ? 0 : str.length();
            } catch (Throwable ignored) {
                // Skip unserializable sample values.
            }
            count++;
        }
        if (count == 0) {
            return 0;
        }
        return Math.round(((double) total / count) * map.size());
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.2f KB", bytes / 1024.0);
        }
        return String.format(Locale.ROOT, "%.2f MB", bytes / (1024.0 * 1024.0));
    }

    // ------------------------------------------------------------------ database UI / admin helpers

    public static boolean isValidDatabaseId(String dbId) {
        if (dbId == null) {
            return false;
        }
        for (DbColumn column : DB_COLUMNS) {
            if (column.id().equals(dbId)) {
                return true;
            }
        }
        return EXTRA_DB_IDS.contains(dbId);
    }

    private static Object dbFieldValue(String dbId, SavedPlayerData data) {
        return switch (dbId) {
            case "replayCraftDatabase" -> data.blockStateData;
            case "replayCraftPlayerPosDatabase" -> data.positionData;
            case "replayCraftPlayerRotDatabase" -> data.rotationData;
            case "replayCraftPlayerActionsDatabase" -> data.actionData;
            case "replayCraftBlockInteractionsDatabase" -> data.interactionAfterData;
            case "replayCraftBeforeBlockInteractionsDatabase" -> data.interactionBeforeData;
            case "replayCraftPlaybackEntityDatabase" -> data.playbackEntityData;
            case "replayCraftPlayerArmorWeaponsDatabase" -> data.equipmentData;
            case "replayAmbientEntityDatabase" -> data.ambientEntities;
            case "replayTrackedPlayerJoinTicksDatabase" -> data.join;
            case "replayCraftPlayerDamageEventsDataBase" -> data.damageEvents;
            case "replayCraftPlayerItemUseEventsDataBase" -> data.itemUseEvents;
            default -> null;
        };
    }

    /**
     * Flattens one of the original Bedrock databases onto the JSON file layout: returns entry key
     * (same "&lt;playerId&gt;&lt;buildName&gt;" convention where applicable) to pretty JSON.
     */
    public LinkedHashMap<String, String> dbEntries(String dbId) {
        LinkedHashMap<String, String> entries = new LinkedHashMap<>();
        if (!isValidDatabaseId(dbId)) {
            return entries;
        }
        if ("replayCraftActiveSessionsDatabase".equals(dbId)) {
            for (Map.Entry<UUID, ReplaySession> entry : plugin.sessions().sessions().entrySet()) {
                if (entry.getValue() != null) {
                    entries.put(entry.getKey().toString(), pretty.toJson(entry.getValue()));
                }
            }
            return entries;
        }
        for (UUID ownerId : plugin.storage().playerIds()) {
            PlayerFile file = plugin.storage().file(ownerId);
            String owner = ownerId.toString();
            if ("replayCraftSkinDatabase".equals(dbId)) {
                entries.put(owner, pretty.toJson(file.skin));
                continue;
            }
            if ("replayCraftPlayerSettingsDatabase".equals(dbId)) {
                entries.put(owner, pretty.toJson(file.settings));
                continue;
            }
            for (Map.Entry<String, SavedSession> sessionEntry : file.sessions.entrySet()) {
                SavedSession saved = sessionEntry.getValue();
                if (saved == null) {
                    continue;
                }
                String buildKey = sessionEntry.getKey();
                if ("replayCraftSettingsDatabase".equals(dbId)) {
                    entries.put(owner + buildKey, pretty.toJson(saved.settings));
                    continue;
                }
                if ("replayAllRecordedPlayerIdsDatabase".equals(dbId)) {
                    entries.put(owner + buildKey, pretty.toJson(saved.allRecordedPlayerIds));
                    continue;
                }
                for (Map.Entry<String, SavedPlayerData> playerEntry : saved.players.entrySet()) {
                    Object value = dbFieldValue(dbId, playerEntry.getValue());
                    if (value == null) {
                        continue;
                    }
                    entries.put(playerEntry.getKey() + buildKey, pretty.toJson(value));
                }
            }
        }
        return entries;
    }

    private String dbTotalSizeMb(String dbId) {
        long chars = 0;
        LinkedHashMap<String, String> entries = dbEntries(dbId);
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            chars += entry.getKey().length() + entry.getValue().length();
        }
        return String.format(Locale.ROOT, "%.4f", chars / (1024.0 * 1024.0));
    }

    /** debug/db-size.js — ReplayCraft DB Overview. */
    public void openDatabaseUi(Player player) {
        SimpleForm form = new SimpleForm("ReplayCraft DB Overview");
        form.content("Select a database to view entry sizes:");
        for (DbColumn column : DB_COLUMNS) {
            form.addButton(column.label() + "\n\u00a77" + dbTotalSizeMb(column.id()) + " MB",
                    p -> showDatabaseEntryUi(p, column.id()));
        }
        form.send(player);
    }

    private void showDatabaseEntryUi(Player player, String dbId) {
        LinkedHashMap<String, String> entries = dbEntries(dbId);
        StringBuilder body = new StringBuilder();
        body.append("\u00a7l\u00a7e[").append(dbId).append("] Entries:\u00a7r\n\n");
        double totalMb = 0;
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            long chars = entry.getKey().length() + entry.getValue().length();
            double mb = chars / (1024.0 * 1024.0);
            totalMb += mb;
            body.append("\u00a76").append(entry.getKey()).append("\u00a7r: \u00a7b")
                    .append(String.format(Locale.ROOT, "%.4f", mb)).append(" MB\n");
        }
        body.append("\n\u00a77Total size: \u00a7a").append(String.format(Locale.ROOT, "%.4f", totalMb)).append(" MB");
        SimpleForm form = new SimpleForm(dbId);
        form.content(body.toString());
        form.addButton("Back", this::openDatabaseUi);
        form.addButton("Explore Data", p -> showEntryKeysUi(p, dbId, 0));
        form.send(player);
    }

    private void showEntryKeysUi(Player player, String dbId, int page) {
        List<String> keys = new ArrayList<>(dbEntries(dbId).keySet());
        final int keysPerPage = 23;
        int totalPages = Math.max((int) Math.ceil(keys.size() / (double) keysPerPage), 1);
        int currentPage = clamp(page, 0, totalPages - 1);
        int start = currentPage * keysPerPage;
        int end = Math.min(start + keysPerPage, keys.size());
        List<String> pagedKeys = keys.subList(start, end);

        SimpleForm form = new SimpleForm("Entries in " + dbId + " (Page " + (currentPage + 1) + ")");
        form.content("Select an entry:");
        for (String key : pagedKeys) {
            form.addButton(key, p -> showEntryDataUi(p, dbId, key, 0));
        }
        if (currentPage > 0) {
            form.addButton("Previous Page", p -> showEntryKeysUi(p, dbId, currentPage - 1));
        }
        if (end < keys.size()) {
            form.addButton("Next Page", p -> showEntryKeysUi(p, dbId, currentPage + 1));
        }
        form.send(player);
    }

    private void showEntryDataUi(Player player, String dbId, String key, int page) {
        String json = dbEntries(dbId).get(key);
        if (json == null) {
            json = "null";
        }
        final int pageLimit = 800;
        int pageCount = Math.max((int) Math.ceil(json.length() / (double) pageLimit), 1);
        final int currentPage = clamp(page, 0, pageCount - 1);
        int start = currentPage * pageLimit;
        int end = Math.min(start + pageLimit, json.length());
        String chunk = json.substring(start, end);
        final String jsonFinal = json;
        SimpleForm form = new SimpleForm(key + " (Page " + (currentPage + 1) + "/" + pageCount + ")");
        form.content(chunk);
        form.addButton("Back", p -> showEntryKeysUi(p, dbId, 0));
        boolean hasNext = currentPage + 1 < pageCount;
        form.addButton(hasNext ? "Next" : "Close", p -> {
            if (hasNext) {
                showEntryDataUi(p, dbId, key, currentPage + 1);
            }
        });
        form.send(player);
    }

    /**
     * Deletes one key from a database view (used by /rc:dbdelete). Maps the Bedrock key format
     * back onto the JSON files.
     */
    public boolean deleteDbEntry(String dbId, String value) {
        if (!isValidDatabaseId(dbId) || value == null) {
            return false;
        }
        if ("replayCraftActiveSessionsDatabase".equals(dbId)) {
            try {
                UUID id = UUID.fromString(value);
                if (plugin.sessions().sessions().containsKey(id)) {
                    plugin.sessions().removeSession(id);
                    return true;
                }
            } catch (IllegalArgumentException ignored) {
                // Invalid uuid.
            }
            return false;
        }
        if ("replayCraftSkinDatabase".equals(dbId)) {
            try {
                UUID id = UUID.fromString(value);
                PlayerFile file = plugin.storage().file(id);
                file.skin = new SkinRecord();
                plugin.storage().save(id);
                return true;
            } catch (IllegalArgumentException e) {
                return false;
            }
        }
        if ("replayCraftPlayerSettingsDatabase".equals(dbId)) {
            try {
                UUID id = UUID.fromString(value);
                PlayerFile file = plugin.storage().file(id);
                file.settings = new PlayerSettings();
                plugin.storage().save(id);
                return true;
            } catch (IllegalArgumentException e) {
                return false;
            }
        }
        if (value.length() <= 36) {
            return false;
        }
        String first = value.substring(0, 36);
        String buildName = value.substring(36);
        if ("replayCraftSettingsDatabase".equals(dbId) || "replayAllRecordedPlayerIdsDatabase".equals(dbId)) {
            try {
                UUID owner = UUID.fromString(first);
                return plugin.sessions().deleteFromDB(owner, buildName);
            } catch (IllegalArgumentException e) {
                return false;
            }
        }
        try {
            UUID.fromString(first);
        } catch (IllegalArgumentException e) {
            return false;
        }
        for (UUID owner : plugin.storage().playerIds()) {
            PlayerFile file = plugin.storage().file(owner);
            SavedSession saved = file.sessions.get(buildName);
            if (saved == null) {
                continue;
            }
            boolean removed = saved.allRecordedPlayerIds.remove(first);
            if (saved.players.remove(first) != null) {
                removed = true;
            }
            if (removed) {
                plugin.storage().save(owner);
                return true;
            }
        }
        return false;
    }

    /** Removes every persisted player file and live session. */
    public void wipeAllData() {
        plugin.storage().wipeAll();
        plugin.sessions().sessions().clear();
    }
}
