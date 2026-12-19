package io.github.dragonswithin.nomobgriefing;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;

/**
 * Sends player and console feedback with the shared gold {@code [HEL-NoMobGriefing]} prefix. Stateless
 * utility used by {@link NoMobGriefingCommand}, including its public source link.
 */
final class MessageHelper {
    private static final Component PREFIX = Component.text("[", NamedTextColor.DARK_GRAY)
            .append(Component.text("HEL-NoMobGriefing", NamedTextColor.GOLD))
            .append(Component.text("] ", NamedTextColor.DARK_GRAY));

    private MessageHelper() {
    }

    static void sendSource(CommandSender sender) {
        String url = "https://github.com/Dragonswithin/HELNoMobGriefing";
        sender.sendMessage(PREFIX.append(Component.text("Source (AGPLv3): " + url, NamedTextColor.AQUA)
                .clickEvent(ClickEvent.openUrl(url))));
    }

    static void send(CommandSender sender, String message) {
        sender.sendMessage(PREFIX.append(Component.text(message, NamedTextColor.GRAY)));
    }
}
