package io.github.dragonswithin.nomobgriefing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

/**
 * Executor and tab completer for {@code /nmg} (alias {@code /nomobgriefing}).
 * {@code source} offers the corresponding source to every user. {@code list [world]} shows a
 * world's rules and {@code <rule> <enable|disable> [world]} changes one through {@link GriefingConfig}. The
 * sender hears why when that change is in force and cannot be saved.
 *
 * <p>Players default to their current world; the console must name one, and a named world must be known
 * to {@link GriefingConfig}. Listing requires {@code nmg.list} and changing a rule requires that rule's
 * {@link ProtectionKey#permission()}; the console bypasses permission checks. Runs on the server thread.
 */
final class NoMobGriefingCommand implements CommandExecutor, TabCompleter {
    private static final List<String> ACTIONS = List.of("enable", "disable");
    private static final List<String> ROOT_COMMANDS = List.of("list", "source");

    private final GriefingConfig config;

    NoMobGriefingCommand(GriefingConfig config) {
        this.config = config;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendUsage(sender, label);
            return true;
        }

        if (args[0].equalsIgnoreCase("source")) {
            MessageHelper.sendSource(sender);
            return true;
        }

        if (args[0].equalsIgnoreCase("list")) {
            listRules(sender, label, args);
            return true;
        }

        setRule(sender, label, args);
        return true;
    }

    private void listRules(CommandSender sender, String label, String[] args) {
        if (args.length > 2) {
            MessageHelper.send(sender, "Usage: /" + label + " list [world]");
            return;
        }

        if (!hasPermission(sender, "nmg.list")) {
            MessageHelper.send(sender, "You do not have permission to list HEL-NoMobGriefing settings.");
            return;
        }

        String worldName = resolveWorldName(sender, args.length == 2 ? args[1] : null, label);
        if (worldName == null) {
            return;
        }

        MessageHelper.send(sender, "Settings for " + worldName + ":");
        for (ProtectionKey key : ProtectionKey.CONFIG_ORDER) {
            MessageHelper.send(sender, key.configKey() + ": " + status(config.isAllowed(worldName, key)));
        }
    }

    private void setRule(CommandSender sender, String label, String[] args) {
        if (args.length < 2 || args.length > 3) {
            sendUsage(sender, label);
            return;
        }

        ProtectionKey key = ProtectionKey.fromConfigKey(args[0]).orElse(null);
        if (key == null) {
            MessageHelper.send(sender, "Unknown mob setting: " + args[0]);
            return;
        }

        if (!hasPermission(sender, key.permission())) {
            MessageHelper.send(sender, "You do not have permission to change " + key.displayName() + ".");
            return;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        if (!ACTIONS.contains(action)) {
            MessageHelper.send(sender, "Usage: /" + label + " " + key.configKey() + " <enable|disable> [world]");
            return;
        }

        String worldName = resolveWorldName(sender, args.length == 3 ? args[2] : null, label);
        if (worldName == null) {
            return;
        }

        boolean allowed = action.equals("enable");
        Optional<String> problem = config.setAllowed(worldName, key, allowed);
        MessageHelper.send(sender, key.displayName() + " is now " + status(allowed) + " in " + worldName + ".");
        problem.ifPresent(reason -> MessageHelper.send(sender, "This counts until the server stops and is not saved, because "
                + reason + ". Give the command again once that is repaired."));
    }

    private String resolveWorldName(CommandSender sender, String requestedWorldName, String label) {
        if (requestedWorldName != null && !requestedWorldName.isBlank()) {
            String worldName = config.findKnownWorldName(requestedWorldName).orElse(null);
            if (worldName == null) {
                MessageHelper.send(sender, "Unknown world: " + requestedWorldName);
                MessageHelper.send(sender, "Known worlds: " + String.join(", ", config.getKnownWorldNames()));
                return null;
            }
            config.addDefaultsForWorld(worldName);
            return worldName;
        }

        if (sender instanceof Player player) {
            String worldName = player.getWorld().getName();
            config.addDefaultsForWorld(worldName);
            return worldName;
        }

        MessageHelper.send(sender, "Console must specify a world.");
        MessageHelper.send(sender, "Usage: /" + label + " list <world>");
        MessageHelper.send(sender, "Usage: /" + label + " <mob> <enable|disable> <world>");
        return null;
    }

    private static String status(boolean allowed) {
        return allowed ? "enabled" : "disabled";
    }

    private static boolean hasPermission(CommandSender sender, String permission) {
        return sender instanceof ConsoleCommandSender || sender.hasPermission(permission);
    }

    private static void sendUsage(CommandSender sender, String label) {
        MessageHelper.sendSource(sender);
        MessageHelper.send(sender, "Usage: /" + label + " list [world]");
        MessageHelper.send(sender, "Usage: /" + label + " <mob> <enable|disable> [world]");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> values = new ArrayList<>();
            ROOT_COMMANDS.stream()
                    .filter(commandName -> canUseRootCommand(sender, commandName))
                    .forEach(values::add);
            ProtectionKey.CONFIG_ORDER.stream()
                    .filter(key -> hasPermission(sender, key.permission()))
                    .map(ProtectionKey::configKey)
                    .forEach(values::add);
            return filter(values, args[0]);
        }

        if (args.length == 2) {
            if (args[0].equalsIgnoreCase("list") && hasPermission(sender, "nmg.list")) {
                return filter(config.getKnownWorldNames(), args[1]);
            }

            return ProtectionKey.fromConfigKey(args[0])
                    .filter(key -> hasPermission(sender, key.permission()))
                    .map(ignored -> filter(ACTIONS, args[1]))
                    .orElse(Collections.emptyList());
        }

        if (args.length == 3) {
            return ProtectionKey.fromConfigKey(args[0])
                    .filter(key -> hasPermission(sender, key.permission()))
                    .filter(ignored -> ACTIONS.contains(args[1].toLowerCase(Locale.ROOT)))
                    .map(ignored -> filter(config.getKnownWorldNames(), args[2]))
                    .orElse(Collections.emptyList());
        }

        return Collections.emptyList();
    }

    private static boolean canUseRootCommand(CommandSender sender, String commandName) {
        return switch (commandName) {
            case "source" -> true;
            case "list" -> hasPermission(sender, "nmg.list");
            default -> false;
        };
    }

    private static List<String> filter(List<String> values, String prefix) {
        String normalizedPrefix = Objects.requireNonNullElse(prefix, "").toLowerCase(Locale.ROOT);
        return values.stream()
                .filter(value -> value.toLowerCase(Locale.ROOT).startsWith(normalizedPrefix))
                .collect(Collectors.toList());
    }
}
