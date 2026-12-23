package io.github.dragonswithin.nomobgriefing.tools;

import io.github.dragonswithin.nomobgriefing.GriefingConfig;
import io.github.dragonswithin.nomobgriefing.ProtectionKey;
import io.github.dragonswithin.nomobgriefing.RuleCoverage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * What an AI assistant can ask the running plugin about griefing protection, {@code status}, {@code rules}
 * and {@code explain}, and the one thing that it can change, {@code set_rule}. {@link ToolSocket} serves them
 * as far as the server's owner allows, and the plugin's entry class opens it.
 *
 * <p>Every decision comes from {@link GriefingConfig}, which {@code /nmg} and the event listener ask too, and
 * every statement on what a rule covers from {@link ProtectionKey#coverage()}.
 *
 * <p>{@link ToolPlans} plans a change first, and {@link GriefingConfig#setAllowed(String, ProtectionKey, boolean)}
 * makes it, as for {@code /nmg <rule> <enable|disable>}. That writes this one rule into {@code config.yml} and keeps what
 * the server's owner has edited there since the start. So the file may say something else than the settings in force, and
 * {@code set_rule} shows both: {@code state} counts now, and {@code saved} counts from the next start. While
 * {@link GriefingConfig#readSaved} refuses the file, a change counts until the server stops, and the plan says so.
 *
 * <p>All operations run on the server thread, because that thread owns the settings and the list of loaded
 * worlds. The three reads look up memory only. Answers name worlds and rules and hold nothing about players.
 */
public final class GriefingTools {
    private static final List<ProtectionKey> RULES = List.of(ProtectionKey.values());
    private static final List<String> RULE_NAMES = RULES.stream().map(ProtectionKey::configKey).toList();
    private static final ToolCatalog.Field RULE =
            ToolCatalog.Field.choice("rule", "The rule, such as creeper", RULE_NAMES).mandatory();
    private static final ToolCatalog.Field WORLD = ToolCatalog.Field.text("world",
            "A world that is loaded or has settings, such as world; upper and lower case are the same");
    private static final ToolCatalog.Field LIMIT =
            ToolCatalog.Field.integer("limit", "The most worlds to answer with", 1, 100, 25);
    private static final ToolCatalog.Field OFFSET =
            ToolCatalog.Field.integer("offset", "How many worlds to skip: nextOffset of the last answer", 0, 1_000_000, 0);
    private static final int NAMED_WORLDS = 10;

    private final GriefingConfig config;
    private final String version;
    private final Logger log;

    private GriefingTools(GriefingConfig config, String version, Logger log) {
        this.config = config;
        this.version = version;
        this.log = log;
    }

    /**
     * Declares the operations, and the command that changes a rule.
     *
     * @param config the running plugin's settings
     * @param version the running plugin's version
     * @param log the plugin's logger, for a change that is in force and not saved
     * @return the catalog to serve
     */
    public static ToolCatalog catalog(GriefingConfig config, String version, Logger log) {
        GriefingTools tools = new GriefingTools(config, version, log);
        return ToolCatalog.of("HEL-NoMobGriefing", version,
                        "Which mob griefing is allowed or blocked in each world, and what each rule covers.")
                .read("status", "Status",
                        "The version, the version of the settings file, the number of rules, and each world that is loaded "
                                + "or has settings, with how many rules are blocked there. Start here.",
                        ToolCatalog.Lane.SERVER, List.of(LIMIT, OFFSET), tools::status)
                .read("rules", "Rules by world",
                        "Whether each rule is allowed or blocked in each world, from the settings that the running plugin uses; "
                                + "it does not see edits to config.yml while the server runs. /nmg list shows the same for one "
                                + "world, with enabled for allowed and disabled for blocked.",
                        ToolCatalog.Lane.SERVER, List.of(
                                ToolCatalog.Field.optionalText("world",
                                        "Only this world, such as world_nether; upper and lower case are the same. "
                                                + "Every world without it"),
                                ToolCatalog.Field.choice("rule", "Only this rule. Every rule without it", RULE_NAMES),
                                LIMIT, OFFSET), tools::rules)
                .read("explain", "Explain a rule",
                        "One rule in one world: whether its griefing is allowed or blocked there and why, who causes it, "
                                + "what the rule covers and what it does not. An edit to config.yml shows here after the next "
                                + "start of the server.",
                        ToolCatalog.Lane.SERVER, List.of(RULE, WORLD), tools::explain)
                .change("set_rule", "Set a rule",
                        "Allows or blocks the griefing of one rule in one world, at once and without a restart, and saves it in "
                                + "config.yml, as /nmg <rule> <enable|disable> [world] does. Nothing else in that file changes. "
                                + "explain says first what the rule covers and what it does not. In the answer, state counts "
                                + "now, and saved is what config.yml says, which counts from the next start: allowed, blocked, "
                                + "nothing, or unreadable.",
                        List.of(RULE, WORLD, ToolCatalog.Field.flag("allowed",
                                "true lets this griefing happen in the world, false blocks it").mandatory()),
                        tools::setRule)
                .command("/nmg <mob> <enable|disable> [world]",
                        "Allows (enable) or blocks (disable) the griefing of one rule in one world, at once and without a "
                                + "restart, and saves it to config.yml. <mob> is a rule name. The console must name the world. "
                                + "The same command with the other word undoes it.")
                .build();
    }

    private Map<String, Object> status(ToolCatalog.Input input) {
        List<String> worlds = config.getKnownWorldNames();
        List<String> loaded = config.getLoadedWorldNames();
        Map<String, Object> answer = ToolJson.object(
                "version", version,
                "configurationVersion", config.getConfigVersion(),
                "rules", RULES.size(),
                "worldsLoaded", loaded.size(),
                "worldsConfiguredButNotLoaded", worlds.stream()
                        .filter(world -> !loaded.contains(world) && config.isConfigured(world))
                        .count()
        );
        answer.putAll(page(input, worlds, (world, entry) -> entry.put("blockedRules", RULES.stream()
                .filter(rule -> !config.isAllowed(world, rule))
                .count())));
        return answer;
    }

    private Map<String, Object> rules(ToolCatalog.Input input) throws ToolFailure {
        List<String> worlds = input.text("world") == null ? config.getKnownWorldNames() : List.of(knownWorld(input));
        List<ProtectionKey> rules = input.text("rule") == null ? RULES : List.of(rule(input));
        return page(input, worlds, (world, entry) -> {
            Map<String, Object> states = new LinkedHashMap<>();
            rules.forEach(rule -> states.put(rule.configKey(), state(world, rule)));
            entry.put("rules", states);
        });
    }

    private Map<String, Object> explain(ToolCatalog.Input input) throws ToolFailure {
        ProtectionKey rule = rule(input);
        String world = knownWorld(input);
        RuleCoverage coverage = rule.coverage();
        boolean allowed = config.isAllowed(world, rule);
        return ToolJson.object(
                "rule", rule.configKey(),
                "world", world,
                "loaded", config.getLoadedWorldNames().contains(world),
                "state", state(world, rule),
                "source", source(world, rule),
                "reason", reason(world, rule, allowed),
                "causedBy", coverage.causedBy(),
                "covers", coverage.changes().stream()
                        .map(change -> ToolJson.object("change", change.description(), "event", change.event().getSimpleName()))
                        .toList(),
                "doesNotCover", coverage.notCovered(),
                "toChange", "/nmg " + rule.configKey() + (allowed ? " disable " : " enable ") + world
        );
    }

    /** Plans what {@code /nmg <rule> <enable|disable> <world>} does. The other value of {@code allowed} undoes it. */
    private ToolCatalog.Change setRule(ToolCatalog.Input input) throws ToolFailure {
        ProtectionKey rule = rule(input);
        String world = knownWorld(input);
        boolean allowed = input.flag("allowed");
        boolean inForce = config.isAllowed(world, rule);
        Saved saved = saved(world, rule);
        if (inForce == allowed && (saved.says(allowed) || saved.fault() != null)) {
            throw new ToolFailure(ToolFailure.Code.REFUSED, "The rule " + rule.configKey() + " is already " + word(allowed)
                    + " in " + world + (saved.fault() == null
                            ? ", and config.yml says so too. There is nothing to change."
                            : ". That cannot be saved now, because " + saved.fault() + ". Repair that first."));
        }
        String undo = inForce == allowed
                ? "There is nothing to undo now: the rule is " + word(allowed) + " before and after."
                : "Call set_rule again with the same rule and world and allowed " + inForce + ".";
        if (saved.says(!inForce)) {
            undo += " For the next start, set " + GriefingConfig.path(world, rule) + " in config.yml back to " + !inForce + ".";
        }
        return new ToolCatalog.Change(effect(world, rule, allowed, saved), setting(world, rule, saved), undo,
                () -> apply(world, rule, allowed, saved));
    }

    /** What will be different, for the person who decides. A rule that is as wished already only gets written down. */
    private String effect(String world, ProtectionKey rule, boolean allowed, Saved saved) {
        String change;
        if (config.isAllowed(world, rule) == allowed) {
            change = "The rule " + rule.configKey() + " stays " + word(allowed) + " in " + world + ". config.yml says "
                    + (saved.says(!allowed)
                            ? !allowed + " for it, which would count from the next start,"
                            : "neither true nor false for it")
                    + " and gets " + allowed + ", which is saved.";
        } else {
            change = "From now on the rule " + rule.configKey() + " is " + word(allowed) + " in " + world
                    + (saved.fault() == null ? ", also after a restart, because it is saved in config.yml."
                            : ", but only until the server stops. It is not saved, because " + saved.fault() + ".");
        }
        RuleCoverage coverage = rule.coverage();
        return change
                + (config.getLoadedWorldNames().contains(world) ? "" : " This world is not loaded now.")
                + " Griefing caused by: " + coverage.causedBy()
                + ". The plugin " + (allowed ? "does not stop: " : "stops: ")
                + coverage.changes().stream().map(RuleCoverage.Change::description).collect(Collectors.joining("; ")) + ".";
    }

    /** Makes the change, then reads it back from the settings in force and from the file. */
    private Map<String, Object> apply(String world, ProtectionKey rule, boolean allowed, Saved planned) throws ToolFailure {
        Map<String, Object> before = setting(world, rule, planned);
        Optional<String> problem = config.setAllowed(world, rule, allowed);
        Saved saved = saved(world, rule);
        Map<String, Object> after = setting(world, rule, saved);
        if (config.isAllowed(world, rule) != allowed || problem.isEmpty() && !saved.says(allowed)) {
            throw new IllegalStateException("The rule is now " + ToolJson.write(after));
        }
        if (problem.isPresent() && planned.fault() == null) {
            // The shared code does not log a ToolFailure of a change, because it takes one to mean that nothing was done.
            log.warning("An AI assistant changed something that config.yml does not hold: set_rule. Before: "
                    + ToolJson.write(before) + ". Now: " + ToolJson.write(after) + ".");
            throw new ToolFailure(ToolFailure.Code.FAILED, "The rule " + rule.configKey() + " is now " + word(allowed) + " in "
                    + world + ", but only until the server stops. It is not saved, because " + problem.get()
                    + ". Call set_rule again once that is repaired.");
        }
        return after;
    }

    /**
     * What {@code config.yml} says for a rule now.
     *
     * @param state allowed, blocked, nothing or unreadable
     * @param fault why {@link GriefingConfig#readSaved} refuses the file, or null when it does not
     */
    private record Saved(String state, String fault) {
        boolean says(boolean allowed) {
            return state.equals(word(allowed));
        }
    }

    private Saved saved(String world, ProtectionKey rule) {
        try {
            return new Saved(config.readSaved(world, rule).map(GriefingTools::word).orElse("nothing"), null);
        } catch (IOException unreadable) {
            return new Saved("unreadable", unreadable.getMessage());
        }
    }

    /** One rule in one world as it is now: what a change replaces, and what it leaves. */
    private Map<String, Object> setting(String world, ProtectionKey rule, Saved saved) {
        return ToolJson.object(
                "rule", rule.configKey(),
                "world", world,
                "state", state(world, rule),
                "source", source(world, rule),
                "saved", saved.state()
        );
    }

    /** One page of worlds, each with whether it is loaded and has settings, and with what {@code facts} adds. */
    private Map<String, Object> page(
            ToolCatalog.Input input,
            List<String> worlds,
            BiConsumer<String, Map<String, Object>> facts
    ) {
        Set<String> loaded = Set.copyOf(config.getLoadedWorldNames());
        int from = Math.min(input.integer("offset"), worlds.size());
        int to = Math.min(from + input.integer("limit"), worlds.size());
        List<Map<String, Object>> entries = new ArrayList<>();
        for (String world : worlds.subList(from, to)) {
            Map<String, Object> entry = ToolJson.object(
                    "world", world,
                    "loaded", loaded.contains(world),
                    "configured", config.isConfigured(world)
            );
            facts.accept(world, entry);
            entries.add(entry);
        }
        Map<String, Object> page = ToolJson.object("total", worlds.size(), "worlds", entries);
        if (to < worlds.size()) {
            page.put("nextOffset", to);
        }
        return page;
    }

    private String state(String world, ProtectionKey rule) {
        return word(config.isAllowed(world, rule));
    }

    private static String word(boolean allowed) {
        return allowed ? "allowed" : "blocked";
    }

    private String source(String world, ProtectionKey rule) {
        return config.isConfigured(world, rule) ? "configured" : "default";
    }

    private String reason(String world, ProtectionKey rule, boolean allowed) {
        String setting = GriefingConfig.path(world, rule);
        String cause;
        if (config.isConfigured(world, rule)) {
            cause = "The setting " + setting + " is " + allowed;
        } else if (config.isConfigured(world)) {
            cause = "The setting " + setting + " is missing, or neither true nor false, which counts as allowed";
        } else {
            cause = "This world has no settings, and without them every rule is allowed";
        }
        return allowed
                ? cause + ", so this plugin does not stop it. A game rule such as mob_griefing or another plugin still can."
                : cause + ", so this plugin blocks what the rule covers.";
    }

    private String knownWorld(ToolCatalog.Input input) throws ToolFailure {
        String requested = input.text("world");
        return config.findKnownWorldName(requested).orElseThrow(() -> new ToolFailure(ToolFailure.Code.NOT_FOUND,
                "Unknown world: " + requested + ". It is not loaded and has no settings. A new world starts with every rule "
                        + "allowed. Known worlds, which status lists in full: "
                        + String.join(", ", config.getKnownWorldNames().stream().limit(NAMED_WORLDS).toList())));
    }

    private static ProtectionKey rule(ToolCatalog.Input input) {
        return ProtectionKey.fromConfigKey(input.text("rule")).orElseThrow();
    }
}
