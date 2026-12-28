package org.replaycraft.commands;

import org.powernukkitx.Player;
import org.powernukkitx.Server;
import org.powernukkitx.command.Command;
import org.powernukkitx.command.CommandExecutor;
import org.powernukkitx.command.CommandSender;
import org.powernukkitx.command.PluginCommand;
import org.powernukkitx.entity.Entity;
import org.powernukkitx.inventory.HumanInventory;
import org.powernukkitx.item.Item;
import org.powernukkitx.level.GameRule;
import org.powernukkitx.level.Level;
import org.powernukkitx.math.Vector3;
import org.powernukkitx.level.Location;
import org.replaycraft.ReplayCraftPlugin;
import org.replaycraft.core.WorldActions;
import org.replaycraft.model.ReplaySession;
import org.replaycraft.model.ReplayStates;
import org.replaycraft.persistence.PlayerFile;

import com.google.gson.GsonBuilder;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Registers ReplayCraft's Bedrock-style {@code rc:*} commands and non-colon aliases. */
public final class RcCommands {
    private static final List<String> VALID_DB_IDS = List.of(
            "replayCraftDatabase", "replayCraftPlayerPosDatabase", "replayCraftPlayerRotDatabase",
            "replayCraftPlayerActionsDatabase", "replayCraftBlockInteractionsDatabase",
            "replayCraftBeforeBlockInteractionsDatabase", "replayCraftPlaybackEntityDatabase",
            "replayCraftPlayerArmorWeaponsDatabase", "replayCraftSkinDatabase",
            "replayCraftSettingsDatabase", "replayAmbientEntityDatabase",
            "replayAllRecordedPlayerIdsDatabase", "replayTrackedPlayerJoinTicksDatabase",
            "replayCraftPlayerDamageEventsDataBase", "replayCraftPlayerItemUseEventsDataBase",
            "replayCraftActiveSessionsDatabase", "replayCraftPlayerSettingsDatabase"
    );

    private RcCommands() {}

    public static void register(ReplayCraftPlugin plugin) {
        register(plugin, "rc:controls", "rccontrols", new ControlsExecutor(plugin));
        register(plugin, "rc:skin", "rcskin", new SkinExecutor(plugin));
        register(plugin, "rc:add", "rcadd", new AddExecutor(plugin));
        register(plugin, "rc:pause", "rcpause", new PauseExecutor(plugin));
        register(plugin, "rc:resume", "rcresume", new ResumeExecutor(plugin));
        register(plugin, "rc:playbackhud", "rcplaybackhud", new HudExecutor(plugin));
        register(plugin, "rc:load", "rcload", new LoadExecutor(plugin));
        register(plugin, "rc:fly", "rcfly", new FlyExecutor(plugin));
        register(plugin, "rc:entityrecording", "rcentityrecording", new EntityRecordingExecutor(plugin));
        register(plugin, "rc:multiplayerrecording", "rcmultiplayerrecording", new MultiplayerRecordingExecutor(plugin));
        register(plugin, "rc:newrecording", "rcnewrecording", new NewRecordingExecutor(plugin));
        register(plugin, "rc:previewrecording", "rcpreviewrecording", new PreviewExecutor(plugin));
        register(plugin, "rc:stopplayback", "rcstopplayback", new StopPlaybackExecutor(plugin));
        register(plugin, "rc:save", "rcsave", new SaveExecutor(plugin));
        register(plugin, "rc:sessions", "rcsessions", new SessionsExecutor(plugin));
        register(plugin, "rc:environment", "rcenvironment", new EnvironmentExecutor(plugin));
        register(plugin, "rc:database", "rcdatabase", new DatabaseExecutor(plugin));
        register(plugin, "rc:playcustomanimation", "rcplaycustomanimation", new AnimationExecutor(plugin));
        register(plugin, "rc:listdatabase", "rclistdatabase", new ListDatabaseExecutor(plugin));
        register(plugin, "rc:printsessiondata", "rcprintsessiondata", new PrintSessionExecutor(plugin));
        register(plugin, "rc:dbdelete", "rcdbdelete", new DbDeleteExecutor(plugin));
        register(plugin, "rc:wipealldatabases", "rcwipealldatabases", new WipeExecutor(plugin));
    }

    private static void register(ReplayCraftPlugin plugin, String label, String alias, CommandExecutor executor) {
        PluginCommand<?> command = new PluginCommand<>(label, plugin);
        command.setAliases(new String[]{alias});
        command.setDescription(label);
        command.setExecutor(executor);
        plugin.getServer().getCommandMap().register("replaycraft", command);
    }

    private static Player player(CommandSender sender) {
        return sender.isPlayer() ? sender.asPlayer() : null;
    }

    private static ReplaySession session(ReplayCraftPlugin plugin, Player player) {
        return plugin.sessions().getSession(player.getUniqueId());
    }

    private static void noSession(Player player) {
        player.sendMessage("\u00a7c[ReplayCraft] Error: No replay session found for you.");
    }

    private static boolean isAdmin(CommandSender sender) {
        return sender.isOp() || sender.hasPermission("replaycraft.admin");
    }

    private static boolean parseBool(String raw) {
        if (raw == null) return false;
        return raw.equalsIgnoreCase("true") || raw.equals("1") || raw.equalsIgnoreCase("yes");
    }

    private static class ControlsExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        ControlsExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender);
            if (p == null) { sender.sendMessage("\u00a7cThis command must be run by a player."); return true; }
            List<Integer> free = new ArrayList<>();
            HumanInventory inv = p.getInventory();
            for (int i = 0; i < inv.getSize() && free.size() < 2; i++) {
                try {
                    Item item = inv.getItem(i);
                    if (item == null || item.isNull()) free.add(i);
                } catch (Throwable ignored) {}
            }
            if (free.size() < 2) {
                p.sendMessage("Not enough free slots!");
                return true;
            }
            Item replay = Item.get("minecraft:stick");
            replay.setCustomName("Replay");
            inv.setItem(free.get(0), replay);
            Item cinematic = Item.get("minecraft:stick");
            cinematic.setCustomName("Cinematic");
            inv.setItem(free.get(1), cinematic);
            p.sendMessage("\u00a7f\u00a74[ReplayCraft]\u00a7f Type /rc:controls in chat to be given the ReplayCraft control sticks!");
            return true;
        }
    }

    private static class SkinExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        SkinExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender);
            if (p == null) { sender.sendMessage("\u00a7cThis command must be run by a player."); return true; }
            plugin.menus().setSkinForm(p);
            return true;
        }
    }

    private static class AddExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        AddExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender);
            if (p == null) { sender.sendMessage("\u00a7cThis command must be run by a player."); return true; }
            boolean instant = args.length > 0 && parseBool(args[0]);
            if (p.getGamemode() == Player.SPECTATOR && plugin.engine().hasFlightState(p)) {
                plugin.engine().addCameraPoint(p, instant);
            }
            return true;
        }
    }

    private static class PauseExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        PauseExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender); if (p == null) return true;
            ReplaySession s = session(plugin, p);
            if (s == null) { noSession(p); return true; }
            if (ReplayStates.REC_PENDING.equals(s.state)) {
                plugin.engine().doPause(p); plugin.menus().openStateMenu(p);
            }
            return true;
        }
    }

    private static class ResumeExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        ResumeExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender); if (p == null) return true;
            ReplaySession s = session(plugin, p);
            if (s == null) { noSession(p); return true; }
            if (ReplayStates.REC_PAUSED.equals(s.state)) {
                plugin.engine().doResume(p); plugin.menus().openStateMenu(p);
            }
            return true;
        }
    }

    private static class SaveExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        SaveExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender); if (p == null) return true;
            ReplaySession s = session(plugin, p);
            if (s == null) { noSession(p); return true; }
            if (ReplayStates.REC_PENDING.equals(s.state)) {
                plugin.engine().doSave(p); plugin.menus().openStateMenu(p);
            }
            return true;
        }
    }

    private static class PreviewExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        PreviewExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender); if (p == null) return true;
            ReplaySession s = session(plugin, p);
            if (s == null) { plugin.menus().newSession(p); return true; }
            if (ReplayStates.REC_SAVED.equals(s.state)) plugin.engine().doViewReplay(p);
            return true;
        }
    }

    private static class StopPlaybackExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        StopPlaybackExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender); if (p == null) return true;
            ReplaySession s = session(plugin, p);
            if (s == null) { noSession(p); return true; }
            if (ReplayStates.VIEW_START_REP.equals(s.state)) plugin.engine().doStopPreview(p);
            else if (ReplayStates.REC_START_REP.equals(s.state)) plugin.engine().doStopReplay(p);
            else noSession(p);
            return true;
        }
    }

    private static class NewRecordingExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        NewRecordingExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender); if (p == null) return true;
            ReplaySession s = session(plugin, p);
            if (s == null) plugin.menus().newSession(p);
            else if (ReplayStates.DEFAULT.equals(s.state)) plugin.menus().setBuildNameForm(p);
            return true;
        }
    }

    private static class HudExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        HudExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender); if (p == null) return true;
            ReplaySession s = session(plugin, p);
            if (s == null) { p.sendMessage("No replay session found for " + p.getName() + "."); return true; }
            if (args.length > 0) {
                boolean visible = parseBool(args[0]);
                s.playbackHUD.isVisible = visible;
                p.sendMessage(visible ? "[ReplayCraft] Playback HUD enabled." : "[ReplayCraft] Playback HUD disabled.");
            }
            if (args.length > 1 && (args[1].equals("0") || args[1].equals("1"))) {
                s.playbackHUD.elementToUse = Integer.parseInt(args[1]);
                p.sendMessage("Updated playback HUD settings.");
            }
            return true;
        }
    }

    private static class LoadExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        LoadExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender); if (p == null) { sender.sendMessage("\u00a7cThis command must be run by a player."); return true; }
            if (args.length != 1) { p.sendMessage("\u00a7cUsage: /load <seconds> (use 0 to reload current frame)"); return true; }
            ReplaySession s = session(plugin, p);
            if (s == null) { noSession(p); return true; }
            int seconds;
            try { seconds = Integer.parseInt(args[0]); } catch (NumberFormatException e) { p.sendMessage("\u00a7cUsage: /load <seconds> (use 0 to reload current frame)"); return true; }
            if (seconds < 0) { p.sendMessage("\u00a7cUsage: /load <seconds> (use 0 to reload current frame)"); return true; }
            p.sendMessage(seconds == 0
                    ? "\u00a77Loading from \u00a7bstart (tick 0)\u00a77..."
                    : "\u00a77Loading next \u00a7b" + seconds + "\u00a77 seconds...");
            plugin.engine().loadReplaySeconds(p, s, seconds);
            return true;
        }
    }

    private static class FlyExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        FlyExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender); if (p == null) return true;
            plugin.engine().enableFlight(p);
            p.sendMessage("flight mode enabled.");
            return true;
        }
    }

    private static class EntityRecordingExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        EntityRecordingExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender); if (p == null) return true;
            boolean val = args.length > 0 && parseBool(args[0]);
            plugin.setSetting(p, s -> s.entityRecordingEnabled = val, s -> s.entityRecording = val);
            p.sendMessage("entity recording mode " + (val ? "enabled" : "disabled") + ".");
            return true;
        }
    }

    private static class MultiplayerRecordingExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        MultiplayerRecordingExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender); if (p == null) return true;
            boolean val = args.length > 0 && parseBool(args[0]);
            plugin.setSetting(p, s -> s.multiplayerRecording = val, s -> s.multiplayerRecording = val);
            p.sendMessage("multiplayer recording mode " + (val ? "enabled" : "disabled") + ".");
            return true;
        }
    }

    private static class SessionsExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        SessionsExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            if (!isAdmin(sender)) return true;
            Player p = player(sender); if (p == null) return true;
            plugin.menus().openSessionManagerUi(p); p.sendMessage("Opening Session Manager.");
            return true;
        }
    }

    private static class DatabaseExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        DatabaseExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            if (!isAdmin(sender)) return true;
            Player p = player(sender); if (p == null) return true;
            plugin.menus().openDatabaseUi(p); p.sendMessage("Opening Database UI.");
            return true;
        }
    }

    private static class EnvironmentExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        EnvironmentExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            if (!isAdmin(sender)) return true;
            boolean day = args.length > 0 && parseBool(args[0]);
            boolean weather = args.length > 1 && parseBool(args[1]);
            Map<Integer, Level> levels = plugin.getServer().getLevels();
            for (Level level : levels.values()) {
                level.getGameRules().setGameRule(GameRule.DO_DAYLIGHT_CYCLE, day);
                level.getGameRules().setGameRule(GameRule.DO_WEATHER_CYCLE, weather);
            }
            String name = sender.getName();
            plugin.getServer().broadcastMessage("\u00a74[ReplayCraft]\u00a7aEnvironment settings updated by " + name
                    + ": Daylight Cycle is now " + (day ? "enabled" : "disabled")
                    + ", Weather Cycle is now " + (weather ? "enabled" : "disabled") + ".");
            return true;
        }
    }

    private static class AnimationExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        AnimationExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            if (!isAdmin(sender)) return true;
            Player p = player(sender); if (p == null) return true;
            if (args.length < 2) { p.sendMessage("Usage: /rc:playcustomanimation <prop> <value>"); return true; }
            Entity chosen = null;
            double best = 10.0;
            for (Entity entity : p.getLevel().getEntities()) {
                double dx = entity.getX() - p.getX(), dy = entity.getY() - p.getY(), dz = entity.getZ() - p.getZ();
                double dist = Math.sqrt(dx*dx + dy*dy + dz*dz);
                if (dist <= 10.0 && dist < best
                        && (entity.getIdentifier().equals("dbg:replayentity_steve") || entity.getIdentifier().equals("dbg:replayentity_alex"))) {
                    chosen = entity; best = dist;
                }
            }
            if (chosen == null) {
                chosen = WorldActions.summonReplayEntity(plugin.sessions().getOrCreateSession(p), p,
                        p.getUniqueId().toString(), p.getName(), 0);
                if (chosen != null) p.sendMessage("Spawned new playback entity.");
            }
            String prop = args[0].startsWith("rc:") ? args[0] : "rc:" + args[0];
            String raw = args[1];
            Object value;
            if (prop.startsWith("rc:is_")) {
                value = raw.equals("1") || raw.equalsIgnoreCase("true");
            } else {
                try { value = Double.parseDouble(raw); }
                catch (NumberFormatException e) { value = raw; }
            }
            p.sendMessage("Set " + prop + " to " + value);
            return true;
        }
    }

    private static class ListDatabaseExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        ListDatabaseExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            if (!isAdmin(sender)) return true;
            if (args.length == 0) {
                sender.sendMessage("\u00a7cUsage: /rc:listdatabase <database-id>");
                return true;
            }
            String db = args[0];
            if (!VALID_DB_IDS.contains(db) || !plugin.menus().isValidDatabaseId(db)) {
                sender.sendMessage("\u00a74[ReplayCraft]\u00a7cDatabase \"" + db + "\" not found or invalid.");
                return true;
            }
            Map<String, String> entries = plugin.menus().dbEntries(db);
            plugin.getLogger().info("[ReplayCraft DB " + db + "]");
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                plugin.getLogger().info("[" + entry.getKey() + "] " + entry.getValue());
            }
            sender.sendMessage("Check the server console.");
            return true;
        }
    }

    private static class PrintSessionExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        PrintSessionExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            if (!isAdmin(sender)) return true;
            Player p = player(sender); if (p == null) return true;
            ReplaySession s = session(plugin, p);
            if (s == null) {
                plugin.getLogger().warning("[ReplayCraft] No replay session found for " + p.getName());
            } else {
                String json = new GsonBuilder().setPrettyPrinting().create().toJson(s);
                plugin.getLogger().info("===== Replay Debug Dump for " + p.getName() + " (" + p.getUniqueId() + ") =====\n" + json
                        + "\n===== End of Replay Debug Dump =====");
            }
            p.sendMessage("Check the console for data.");
            return true;
        }
    }

    private static class DbDeleteExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        DbDeleteExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            if (!isAdmin(sender)) return true;
            if (args.length < 2) {
                sender.sendMessage("Usage: /rc:dbdelete <db> <value>");
                return true;
            }
            String db = args[0];
            String value = args[1];
            if (!VALID_DB_IDS.contains(db) || !plugin.menus().isValidDatabaseId(db)) {
                sender.sendMessage("\u00a74[ReplayCraft]\u00a7cDatabase \"" + db + "\" not found or invalid.");
                return true;
            }
            boolean deleted = plugin.menus().deleteDbEntry(db, value);
            if (deleted) {
                sender.sendMessage("\u00a74[ReplayCraft]\u00a7aDeleted entry with key \"" + value + "\" from " + db + ".");
            } else {
                sender.sendMessage("\u00a74[ReplayCraft]\u00a7cDatabase entry was not found.");
            }
            return true;
        }
    }

    private static class WipeExecutor implements CommandExecutor {
        private final ReplayCraftPlugin plugin;
        WipeExecutor(ReplayCraftPlugin plugin) { this.plugin = plugin; }
        @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            Player p = player(sender); if (p == null) { sender.sendMessage("Command must be run by a player."); return true; }
            if (!isAdmin(sender)) return true;
            String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
            Random random = new Random();
            StringBuilder code = new StringBuilder();
            for (int i = 0; i < 6; i++) code.append(chars.charAt(random.nextInt(chars.length())));
            String captcha = code.toString();
            org.powernukkitx.form.window.CustomForm form = new org.powernukkitx.form.window.CustomForm("Confirm Action");
            form.addLabel("Type the following phrase to confirm:\n\n\u00a7e" + captcha);
            form.addInput("Confirmation:", "", "");
            form.onSubmit((player, response) -> {
                String input = response.getInputResponse(1);
                if (input == null || input.trim().isEmpty()) return;
                if (captcha.equals(input.trim())) {
                    plugin.menus().wipeAllData();
                    player.sendMessage("\u00a76Clearing all databases... Please wait.");
                    player.sendMessage("\u00a7aAll databases have been wiped successfully!");
                } else {
                    player.sendMessage("\u00a7cAction cancelled. No data was deleted.");
                }
            });
            form.send(p);
            p.sendMessage("Confirmation pending...");
            return true;
        }
    }
}
