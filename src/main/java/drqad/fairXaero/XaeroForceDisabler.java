package drqad.fairXaero;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

public class XaeroForceDisabler
extends JavaPlugin
implements Listener,
TabCompleter {
    private Settings globalSettings;
    private final Map<String, Settings> worldOverrides = new HashMap<String, Settings>();
    private volatile boolean debugEnabled = false;
    private Logger logger;
    private volatile boolean isReloading = false;
    private static final String PACKET_DISABLE = "\u00a7n\u00a7o\u00a7m\u00a7i\u00a7n\u00a7i\u00a7m\u00a7a\u00a7p";
    private static final String PACKET_FAIR = "\u00a7f\u00a7a\u00a7i\u00a7r\u00a7x\u00a7a\u00a7e\u00a7r\u00a7o";
    private static final String PACKET_RESET = "\u00a7r\u00a7e\u00a7s\u00a7e\u00a7t\u00a7x\u00a7a\u00a7e\u00a7r\u00a7o";
    private static final String PACKET_FAIRNETHER = "\u00a7x\u00a7a\u00a7e\u00a7r\u00a7o\u00a7w\u00a7m\u00a7n\u00a7e\u00a7t\u00a7h\u00a7e\u00a7r\u00a7i\u00a7s\u00a7f\u00a7a\u00a7i\u00a7r";
    private static final String PACKET_FAIRNETHER_MINIMAP = "\u00a7x\u00a7a\u00a7e\u00a7r\u00a7o\u00a7m\u00a7m\u00a7n\u00a7e\u00a7t\u00a7h\u00a7e\u00a7r\u00a7i\u00a7s\u00a7f\u00a7a\u00a7i\u00a7r";

    public void onEnable() {
        this.logger = this.getLogger();
        try {
            this.saveDefaultConfig();
            this.loadConfiguration();
            if (this.debugEnabled) {
                this.logger.info("Debugging is enabled");
            }
            this.getServer().getMessenger().registerOutgoingPluginChannel(this, XaeroRules.MINIMAP_CHANNEL);
            this.getServer().getMessenger().registerOutgoingPluginChannel(this, XaeroRules.WORLDMAP_CHANNEL);
            this.registerCommands();
            this.getServer().getPluginManager().registerEvents((Listener)this, (Plugin)this);
            this.applyToOnlinePlayers();
            this.logger.info("XaeroForceDisabler enabled: native radar/cave rules for Purpur 26.2.");
        }
        catch (Exception e) {
            this.logger.severe("Failed to enable FairXaero: " + e.getMessage());
            e.printStackTrace();
            this.getServer().getPluginManager().disablePlugin((Plugin)this);
        }
    }

    public void onDisable() {
        try {
            HandlerList.unregisterAll((Plugin)this);
            Bukkit.getScheduler().cancelTasks(this);
            this.getServer().getMessenger().unregisterOutgoingPluginChannel(this);
            this.logger.info("XaeroForceDisabler disabled.");
        }
        catch (Exception e) {
            this.logger.severe("Error during plugin disable: " + e.getMessage());
        }
    }

    private void loadConfiguration() {
        this.reloadConfig();
        FileConfiguration config = this.getConfig();
        if (config.contains("auto-settings")) {
            this.logger.info("Old configuration detected. Migrating to new format...");
            boolean oldAutoDisable = config.getBoolean("auto-settings.auto-disable", false);
            boolean oldAutoFair = config.getBoolean("auto-settings.auto-fair", false);
            boolean oldDebug = config.getBoolean("debug", false);
            config.set("auto-settings", null);
            config.set("global.disable", (Object)oldAutoDisable);
            config.set("global.fair-mode", (Object)oldAutoFair);
            config.set("debug", (Object)oldDebug);
            this.saveConfig();
            this.logger.info("Migration complete. Old settings preserved.");
        }
        this.debugEnabled = config.getBoolean("debug", false);
        boolean gFair = config.getBoolean("global.fair-mode", false);
        boolean gDisable = config.getBoolean("global.disable", false);
        this.globalSettings = new Settings(gFair, gDisable,
                config.getBoolean("global.disable-radar", true),
                config.getBoolean("global.allow-cave-mode", true));
        this.worldOverrides.clear();
        ConfigurationSection overrides = config.getConfigurationSection("overrides");
        if (overrides != null) {
            for (String key : overrides.getKeys(false)) {
                Boolean disable;
                ConfigurationSection section = overrides.getConfigurationSection(key);
                if (section == null) continue;
                Boolean fair = section.contains("fair-mode") ? Boolean.valueOf(section.getBoolean("fair-mode")) : null;
                disable = section.contains("disable") ? section.getBoolean("disable") : null;
                Boolean radar = section.contains("disable-radar") ? section.getBoolean("disable-radar") : null;
                Boolean caves = section.contains("allow-cave-mode") ? section.getBoolean("allow-cave-mode") : null;
                if (fair == null && disable == null && radar == null && caves == null) continue;
                this.worldOverrides.put(key, new Settings(fair, disable, radar, caves));
            }
        }
    }

    private void registerCommands() {
        if (this.getCommand("xaero") != null) {
            this.getCommand("xaero").setTabCompleter((TabCompleter)this);
        } else {
            this.logger.severe("Failed to register 'xaero' command!");
        }
    }

    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String arg0;
        if (!cmd.getName().equalsIgnoreCase("xaero")) {
            return false;
        }
        if (!sender.isOp() && !sender.hasPermission("xaero.edit")) {
            sender.sendMessage("\u00a7cYou don't have permission to use this command.");
            return true;
        }
        if (args.length == 0) {
            this.sendCommandUsage(sender);
            return true;
        }
        if (this.debugEnabled) {
            this.logger.info("Command received: " + String.join((CharSequence)" ", args));
        }
        switch (arg0 = args[0].toLowerCase(Locale.ROOT)) {
            case "reload": {
                this.handleReload(sender);
                return true;
            }
            case "manual-disable": {
                this.broadcastLegacyMode(PACKET_DISABLE);
                return true;
            }
            case "manual-fair": {
                this.broadcastLegacyMode(PACKET_FAIR);
                return true;
            }
            case "manual-reset": {
                this.broadcastLegacyMode(PACKET_RESET);
                return true;
            }
            case "manual-fairnether": {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    this.sendTellraw(player, PACKET_FAIRNETHER);
                    this.sendTellraw(player, PACKET_FAIRNETHER_MINIMAP);
                }
                return true;
            }
        }
        String scope = args[0];
        if (args.length < 2) {
            this.showSettings(sender, scope);
            return true;
        }
        String setting = args[1].toLowerCase(Locale.ROOT);
        if (setting.equals("fair")) {
            setting = "fair-mode";
        }
        if (!List.of("fair-mode", "disable", "disable-radar", "allow-cave-mode").contains(setting)) {
            sender.sendMessage("\u00a7cUnknown setting: " + setting + ". Valid: fair-mode, disable, disable-radar, allow-cave-mode");
            return true;
        }
        if (args.length == 2) {
            this.showSpecificSetting(sender, scope, setting);
            return true;
        }
        String valueStr = args[2].toLowerCase(Locale.ROOT);
        Boolean value = null;
        if (valueStr.equals("true")) {
            value = true;
        } else if (valueStr.equals("false")) {
            value = false;
        } else if (valueStr.equals("null") || valueStr.equals("unset")) {
            value = null;
        } else {
            sender.sendMessage("\u00a7cInvalid value. Use true, false, or unset/null");
            return true;
        }
        this.handleConfigSet(sender, scope, setting, value);
        return true;
    }

    private void handleConfigSet(CommandSender sender, String scope, String setting, Boolean value) {
        String path;
        boolean isGlobal = scope.equalsIgnoreCase("global");
        FileConfiguration config = this.getConfig();
        if (isGlobal) {
            path = "global." + setting;
            if (value == null) {
                sender.sendMessage("\u00a7cGlobal values require true or false; use unset only for world overrides.");
                return;
            }
        } else {
            path = "overrides." + scope + "." + setting;
        }
        config.set(path, (Object)value);
        this.saveConfig();
        this.loadConfiguration();
        if (value == null) {
            sender.sendMessage("\u00a7aUnset " + setting + " in " + scope);
        } else {
            sender.sendMessage("\u00a7aSet " + setting + " to " + value + " in " + scope);
        }
        this.applyToOnlinePlayers();
    }

    private void showSettings(CommandSender sender, String scope) {
        boolean isGlobal = scope.equalsIgnoreCase("global");
        sender.sendMessage("\u00a76Settings for " + scope + ":");
        if (isGlobal) {
            sender.sendMessage("\u00a7e disable: " + this.globalSettings.disable);
            sender.sendMessage("\u00a7e fair-mode: " + this.globalSettings.fairMode);
            sender.sendMessage("\u00a7e disable-radar: " + this.globalSettings.disableRadar);
            sender.sendMessage("\u00a7e allow-cave-mode: " + this.globalSettings.allowCaveMode);
        } else {
            Settings ov = this.worldOverrides.get(scope);
            if (ov == null) {
                sender.sendMessage("\u00a77 (Inherits Global)");
                sender.sendMessage("\u00a77 disable: " + this.globalSettings.disable + " (global)");
                sender.sendMessage("\u00a77 fair-mode: " + this.globalSettings.fairMode + " (global)");
                sender.sendMessage("\u00a77 disable-radar: " + this.globalSettings.disableRadar + " (global)");
                sender.sendMessage("\u00a77 allow-cave-mode: " + this.globalSettings.allowCaveMode + " (global)");
            } else {
                sender.sendMessage("\u00a7e disable: " + String.valueOf(ov.disable != null ? ov.disable : "\u00a77" + this.globalSettings.disable + " (global)"));
                sender.sendMessage("\u00a7e fair-mode: " + String.valueOf(ov.fairMode != null ? ov.fairMode : "\u00a77" + this.globalSettings.fairMode + " (global)"));
                sender.sendMessage("\u00a7e disable-radar: " + (ov.disableRadar != null ? ov.disableRadar : this.globalSettings.disableRadar + " (global)"));
                sender.sendMessage("\u00a7e allow-cave-mode: " + (ov.allowCaveMode != null ? ov.allowCaveMode : this.globalSettings.allowCaveMode + " (global)"));
            }
        }
    }

    private void showSpecificSetting(CommandSender sender, String scope, String setting) {
        this.showSettings(sender, scope);
    }

    private void sendCommandUsage(CommandSender sender) {
        sender.sendMessage("\u00a76XaeroUtils Usage:");
        sender.sendMessage("\u00a7e/xaero <scope> <setting> [value]");
        sender.sendMessage("\u00a77Scopes: global, world_nether, etc.");
        sender.sendMessage("\u00a77Settings: disable, fair-mode, disable-radar, allow-cave-mode");
    }

    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        ArrayList<String> suggestions = new ArrayList<String>();
        if (!sender.isOp() && !sender.hasPermission("xaero.edit")) {
            return suggestions;
        }
        if (cmd.getName().equalsIgnoreCase("xaero")) {
            String arg0;
            if (args.length == 1) {
                suggestions.add("global");
                suggestions.add("reload");
                suggestions.addAll(List.of("manual-disable", "manual-fair", "manual-reset", "manual-fairnether"));
                for (World col : Bukkit.getWorlds()) {
                    suggestions.add(col.getName());
                }
            } else if (args.length == 2) {
                String arg02 = args[0].toLowerCase(Locale.ROOT);
                if (!arg02.equals("reload") && !arg02.startsWith("manual-")) {
                    suggestions.add("disable");
                    suggestions.add("fair-mode");
                    suggestions.add("disable-radar");
                    suggestions.add("allow-cave-mode");
                }
            } else if (args.length == 3 && !(arg0 = args[0].toLowerCase(Locale.ROOT)).equals("reload") && !arg0.startsWith("manual-")) {
                suggestions.add("true");
                suggestions.add("false");
                if (!arg0.equals("global")) {
                    suggestions.add("null");
                }
            }
        }
        Collections.sort(suggestions);
        String prefix = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        suggestions.removeIf(value -> !value.toLowerCase(Locale.ROOT).startsWith(prefix));
        return suggestions;
    }

    private void broadcastLegacyMode(String message) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            this.sendTellraw(player, PACKET_RESET);
            this.sendNativeRules(player, new XaeroRules(false, false, false, true));
            if (!message.equals(PACKET_RESET)) {
                this.sendTellraw(player, message);
            }
        }
    }

    private synchronized void handleReload(CommandSender sender) {
        if (this.isReloading) {
            sender.sendMessage("\u00a7cPlugin is already reloading!");
        } else {
            try {
                this.isReloading = true;
                this.loadConfiguration();
                this.applyToOnlinePlayers();
                sender.sendMessage("\u00a7aConfiguration reloaded successfully!");
                if (this.debugEnabled) {
                    this.logger.info("Configuration reloaded");
                }
            }
            catch (Exception e) {
                this.logger.severe("Error reloading configuration: " + e.getMessage());
                sender.sendMessage("\u00a7cError reloading configuration!");
            }
            finally {
                this.isReloading = false;
            }
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        this.scheduleApply(event.getPlayer());
    }

    @EventHandler
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        this.scheduleApply(event.getPlayer());
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        this.scheduleApply(event.getPlayer());
    }

    @EventHandler
    public void onPlayerRegisterChannel(PlayerRegisterChannelEvent event) {
        if (event.getChannel().equals(XaeroRules.MINIMAP_CHANNEL)
                || event.getChannel().equals(XaeroRules.WORLDMAP_CHANNEL)) {
            this.scheduleApply(event.getPlayer());
        }
    }

    private void scheduleApply(Player player) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (player.isOnline()) {
                this.handleWorldAction(player, player.getWorld().getName());
            }
        }, 20L);
    }

    private void applyToOnlinePlayers() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            this.handleWorldAction(player, player.getWorld().getName());
        }
    }

    private void handleWorldAction(Player player, String worldName) {
        if (!player.isOnline()) {
            return;
        }
        Settings override = this.worldOverrides.get(worldName);
        XaeroRules rules = new XaeroRules(
                effective(override == null ? null : override.disable, this.globalSettings.disable),
                effective(override == null ? null : override.fairMode, this.globalSettings.fairMode),
                effective(override == null ? null : override.disableRadar, this.globalSettings.disableRadar),
                effective(override == null ? null : override.allowCaveMode, this.globalSettings.allowCaveMode))
                .withBypasses(player.hasPermission("xaero.ignoredisable"),
                        player.hasPermission("xaero.ignorefair"), player.hasPermission("xaero.ignoreradar"));
        if (this.debugEnabled) {
            this.logger.info("Applying to " + player.getName() + " in " + worldName + ": " + rules
                    + " | Native minimap channel: " + player.getListeningPluginChannels().contains(XaeroRules.MINIMAP_CHANNEL));
        }
        this.applyRules(player, rules);
    }

    private void applyRules(Player player, XaeroRules rules) {
        // Chat flags are sticky across world transitions. Clear them before the new policy.
        this.sendTellraw(player, PACKET_RESET);
        if (rules.disableMinimap()) {
            this.sendTellraw(player, PACKET_DISABLE);
        } else if (rules.fairMode()) {
            this.sendTellraw(player, PACKET_FAIR);
        }
        this.sendNativeRules(player, rules);
    }

    private static boolean effective(Boolean override, Boolean global) {
        return Boolean.TRUE.equals(override != null ? override : global);
    }

    private void sendNativeRules(Player player, XaeroRules rules) {
        if (player.getListeningPluginChannels().contains(XaeroRules.MINIMAP_CHANNEL)) {
            player.sendPluginMessage(this, XaeroRules.MINIMAP_CHANNEL, rules.minimapPayload());
        }
        if (player.getListeningPluginChannels().contains(XaeroRules.WORLDMAP_CHANNEL)) {
            player.sendPluginMessage(this, XaeroRules.WORLDMAP_CHANNEL, rules.worldMapPayload());
        }
    }

    private void sendTellraw(Player player, String message) {
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                "minecraft:tellraw " + player.getName() + " \"" + message + "\"");
    }

    private static final class Settings {
        final Boolean fairMode;
        final Boolean disable;
        final Boolean disableRadar;
        final Boolean allowCaveMode;

        Settings(Boolean fairMode, Boolean disable, Boolean disableRadar, Boolean allowCaveMode) {
            this.fairMode = fairMode;
            this.disable = disable;
            this.disableRadar = disableRadar;
            this.allowCaveMode = allowCaveMode;
        }
    }
}
