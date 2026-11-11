/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.bukkit.Bukkit
 *  org.bukkit.World
 *  org.bukkit.World$Environment
 *  org.bukkit.command.Command
 *  org.bukkit.command.CommandSender
 *  org.bukkit.command.TabCompleter
 *  org.bukkit.configuration.ConfigurationSection
 *  org.bukkit.configuration.file.FileConfiguration
 *  org.bukkit.entity.Player
 *  org.bukkit.event.EventHandler
 *  org.bukkit.event.HandlerList
 *  org.bukkit.event.Listener
 *  org.bukkit.event.player.PlayerChangedWorldEvent
 *  org.bukkit.event.player.PlayerJoinEvent
 *  org.bukkit.plugin.Plugin
 *  org.bukkit.plugin.java.JavaPlugin
 */
package drqad.fairXaero;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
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
            this.registerCommands();
            this.getServer().getPluginManager().registerEvents((Listener)this, (Plugin)this);
            this.logger.info("FairXaero has been enabled successfully!");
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
            this.saveConfig();
            this.logger.info("FairXaero has been disabled successfully!");
        }
        catch (Exception e) {
            this.logger.severe("Error during plugin disable: " + e.getMessage());
        }
    }

    private void loadConfiguration() {
        this.reloadConfig();
        FileConfiguration config = this.getConfig();
        String currentVersion = config.getString("config-version", "1.0");
        if (config.contains("auto-settings")) {
            this.logger.info("Old configuration detected. Migrating to new format...");
            boolean oldAutoDisable = config.getBoolean("auto-settings.auto-disable", false);
            boolean oldAutoFair = config.getBoolean("auto-settings.auto-fair", false);
            boolean oldDebug = config.getBoolean("debug", false);
            File configFile = new File(this.getDataFolder(), "config.yml");
            if (configFile.exists()) {
                configFile.delete();
            }
            this.saveDefaultConfig();
            this.reloadConfig();
            config = this.getConfig();
            config.set("global.disable", (Object)oldAutoDisable);
            config.set("global.fair-mode", (Object)oldAutoFair);
            config.set("debug", (Object)oldDebug);
            this.saveConfig();
            this.logger.info("Migration complete. Old settings preserved.");
        }
        this.debugEnabled = config.getBoolean("debug", false);
        boolean gFair = config.getBoolean("global.fair-mode", false);
        boolean gDisable = config.getBoolean("global.disable", false);
        this.globalSettings = new Settings(gFair, gDisable);
        this.worldOverrides.clear();
        ConfigurationSection overrides = config.getConfigurationSection("overrides");
        if (overrides != null) {
            for (String key : overrides.getKeys(false)) {
                Boolean disable;
                ConfigurationSection section = overrides.getConfigurationSection(key);
                if (section == null) continue;
                Boolean fair = section.contains("fair-mode") ? Boolean.valueOf(section.getBoolean("fair-mode")) : null;
                Boolean bl = disable = section.contains("disable") ? Boolean.valueOf(section.getBoolean("disable")) : null;
                if (fair == null && disable == null) continue;
                this.worldOverrides.put(key, new Settings(fair, disable));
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
        switch (arg0 = args[0].toLowerCase()) {
            case "reload": {
                this.handleReload(sender);
                return true;
            }
            case "manual-disable": {
                this.sendTellrawAsync(PACKET_DISABLE);
                return true;
            }
            case "manual-fair": {
                this.sendTellrawAsync(PACKET_FAIR);
                return true;
            }
            case "manual-reset": {
                this.sendTellrawAsync(PACKET_RESET);
                return true;
            }
            case "manual-fairnether": {
                this.sendTellrawAsync(PACKET_FAIRNETHER);
                return true;
            }
        }
        String scope = args[0];
        if (args.length < 2) {
            this.showSettings(sender, scope);
            return true;
        }
        String setting = args[1].toLowerCase();
        if (setting.equals("fair")) {
            setting = "fair-mode";
        }
        if (!setting.equals("fair-mode") && !setting.equals("disable")) {
            sender.sendMessage("\u00a7cUnknown setting: " + setting + ". Valid: fair-mode, disable");
            return true;
        }
        if (args.length == 2) {
            this.showSpecificSetting(sender, scope, setting);
            return true;
        }
        String valueStr = args[2].toLowerCase();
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
                sender.sendMessage("\u00a7cCannot unset global value. defaulting to false.");
                value = false;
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
        for (Player p : Bukkit.getOnlinePlayers()) {
            this.handleWorldAction(p, p.getWorld().getName());
        }
    }

    private void showSettings(CommandSender sender, String scope) {
        boolean isGlobal = scope.equalsIgnoreCase("global");
        sender.sendMessage("\u00a76Settings for " + scope + ":");
        if (isGlobal) {
            sender.sendMessage("\u00a7e disable: " + this.globalSettings.disable);
            sender.sendMessage("\u00a7e fair-mode: " + this.globalSettings.fairMode);
        } else {
            Settings ov = this.worldOverrides.get(scope);
            if (ov == null) {
                sender.sendMessage("\u00a77 (Inherits Global)");
                sender.sendMessage("\u00a77 disable: " + this.globalSettings.disable + " (global)");
                sender.sendMessage("\u00a77 fair-mode: " + this.globalSettings.fairMode + " (global)");
            } else {
                sender.sendMessage("\u00a7e disable: " + String.valueOf(ov.disable != null ? ov.disable : "\u00a77" + this.globalSettings.disable + " (global)"));
                sender.sendMessage("\u00a7e fair-mode: " + String.valueOf(ov.fairMode != null ? ov.fairMode : "\u00a77" + this.globalSettings.fairMode + " (global)"));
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
        sender.sendMessage("\u00a77Settings: disable, fair-mode");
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
                for (World col : Bukkit.getWorlds()) {
                    suggestions.add(col.getName());
                }
            } else if (args.length == 2) {
                String arg02 = args[0].toLowerCase();
                if (!arg02.equals("reload") && !arg02.startsWith("manual-")) {
                    suggestions.add("disable");
                    suggestions.add("fair-mode");
                }
            } else if (args.length == 3 && !(arg0 = args[0].toLowerCase()).equals("reload") && !arg0.startsWith("manual-")) {
                suggestions.add("true");
                suggestions.add("false");
                if (!arg0.equals("global")) {
                    suggestions.add("null");
                }
            }
        }
        Collections.sort(suggestions);
        return suggestions;
    }

    private void sendTellrawAsync(String message) {
        CompletableFuture.runAsync(() -> Bukkit.getScheduler().runTask((Plugin)this, () -> Bukkit.dispatchCommand((CommandSender)Bukkit.getConsoleSender(), (String)("tellraw @a \"" + message + "\""))));
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private synchronized void handleReload(CommandSender sender) {
        if (this.isReloading) {
            sender.sendMessage("\u00a7cPlugin is already reloading!");
        } else {
            try {
                this.isReloading = true;
                this.reloadConfig();
                this.loadConfiguration();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    this.handleWorldAction(p, p.getWorld().getName());
                }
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
        Bukkit.getScheduler().runTaskLater((Plugin)this, () -> {
            Player player = event.getPlayer();
            if (player.isOnline()) {
                this.handleWorldAction(player, player.getWorld().getName());
            }
        }, 20L);
    }

    @EventHandler
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        Bukkit.getScheduler().runTaskLater((Plugin)this, () -> {
            Player player = event.getPlayer();
            if (player.isOnline()) {
                this.handleWorldAction(player, player.getWorld().getName());
            }
        }, 20L);
    }

    private void handleWorldAction(Player player, String worldName) {
        boolean effectiveFair;
        Settings override = this.worldOverrides.get(worldName);
        boolean effectiveDisable = this.globalSettings.disable != null ? this.globalSettings.disable : false;
        boolean bl = effectiveFair = this.globalSettings.fairMode != null ? this.globalSettings.fairMode : false;
        if (override != null) {
            if (override.disable != null) {
                effectiveDisable = override.disable;
            }
            if (override.fairMode != null) {
                effectiveFair = override.fairMode;
            }
        }
        if (this.debugEnabled) {
            this.logger.info("Applying settings for " + player.getName() + " in " + worldName + " | Disable: " + effectiveDisable + " | Fair: " + effectiveFair);
        }
        this.applyMode(player, effectiveDisable, effectiveFair);
    }

    private void applyMode(Player player, boolean disable, boolean fair) {
        if (disable && player.hasPermission("xaero.ignoredisable")) {
            if (this.debugEnabled) {
                this.logger.info("Player " + player.getName() + " has ignoredisable permission. Skipping disable packet.");
            }
            disable = false;
        }
        if (fair && player.hasPermission("xaero.ignorefair")) {
            if (this.debugEnabled) {
                this.logger.info("Player " + player.getName() + " has ignorefair permission. Skipping fair packet.");
            }
            fair = false;
        }
        boolean finalDisable = disable;
        boolean finalFair = fair;
        Bukkit.getScheduler().runTask((Plugin)this, () -> {
            boolean globalFair;
            boolean isNether = player.getWorld().getEnvironment() == World.Environment.NETHER;
            boolean bl = globalFair = this.globalSettings.fairMode != null && this.globalSettings.fairMode != false;
            if (!finalDisable && !finalFair) {
                if (isNether && globalFair) {
                    Bukkit.dispatchCommand((CommandSender)Bukkit.getConsoleSender(), (String)("tellraw " + player.getName() + " \"\u00a7f\u00a7a\u00a7i\u00a7r\u00a7x\u00a7a\u00a7e\u00a7r\u00a7o\""));
                    Bukkit.dispatchCommand((CommandSender)Bukkit.getConsoleSender(), (String)("tellraw " + player.getName() + " \"\u00a7x\u00a7a\u00a7e\u00a7r\u00a7o\u00a7m\u00a7m\u00a7n\u00a7e\u00a7t\u00a7h\u00a7e\u00a7r\u00a7i\u00a7s\u00a7f\u00a7a\u00a7i\u00a7r\""));
                    Bukkit.dispatchCommand((CommandSender)Bukkit.getConsoleSender(), (String)("tellraw " + player.getName() + " \"\u00a7x\u00a7a\u00a7e\u00a7r\u00a7o\u00a7w\u00a7m\u00a7n\u00a7e\u00a7t\u00a7h\u00a7e\u00a7r\u00a7i\u00a7s\u00a7f\u00a7a\u00a7i\u00a7r\""));
                } else {
                    Bukkit.dispatchCommand((CommandSender)Bukkit.getConsoleSender(), (String)("tellraw " + player.getName() + " \"\u00a7r\u00a7e\u00a7s\u00a7e\u00a7t\u00a7x\u00a7a\u00a7e\u00a7r\u00a7o\""));
                }
            } else {
                if (finalDisable) {
                    Bukkit.dispatchCommand((CommandSender)Bukkit.getConsoleSender(), (String)("tellraw " + player.getName() + " \"\u00a7n\u00a7o\u00a7m\u00a7i\u00a7n\u00a7i\u00a7m\u00a7a\u00a7p\""));
                }
                if (finalFair) {
                    Bukkit.dispatchCommand((CommandSender)Bukkit.getConsoleSender(), (String)("tellraw " + player.getName() + " \"\u00a7f\u00a7a\u00a7i\u00a7r\u00a7x\u00a7a\u00a7e\u00a7r\u00a7o\""));
                }
            }
        });
    }

    private static final class Settings {
        Boolean fairMode;
        Boolean disable;

        Settings(Boolean fairMode, Boolean disable) {
            this.fairMode = fairMode;
            this.disable = disable;
        }
    }
}

