package io.github.dragonswithin.nomobgriefing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeElement;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.reflect.Method;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.bukkit.event.EventHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Keeps the words of {@link RuleCoverage} from drifting away from {@link NoMobGriefingListener}: every rule is
 * described, and names exactly the events in which the compiled listener asks for it. Whom a rule affects in
 * those events is proved with real events in {@link NoMobGriefingListenerTest}.
 */
class RuleCoverageTest {
    private static final String LISTENER = NoMobGriefingListener.class.getName().replace('.', '/');
    private static final String RULES = ProtectionKey.class.getName().replace('.', '/');

    @ParameterizedTest
    @EnumSource
    void everyRuleSaysWhoCausesItWhatItStopsAndWhatItLeaves(ProtectionKey rule) {
        RuleCoverage coverage = rule.coverage();

        assertNotNull(coverage, "Describe this rule in ProtectionKey");
        assertFalse(coverage.causedBy().isBlank());
        assertFalse(coverage.changes().isEmpty());
        assertFalse(coverage.notCovered().isEmpty());
        coverage.changes().forEach(change -> assertFalse(change.description().isBlank()));
        coverage.notCovered().forEach(left -> assertFalse(left.isBlank()));
    }

    @Test
    void everyRuleNamesExactlyTheEventsInWhichTheListenerAsksForIt() throws IOException {
        Map<ProtectionKey, List<String>> described = new EnumMap<>(ProtectionKey.class);
        for (ProtectionKey rule : ProtectionKey.values()) {
            described.put(rule, rule.coverage().changes().stream()
                    .map(change -> change.event().getSimpleName())
                    .sorted()
                    .toList());
        }

        assertEquals(eventsInListener(), described);
    }

    /** Reads the compiled listener, because a rule in the wrong handler or in a new one shows nowhere else. */
    private static Map<ProtectionKey, List<String>> eventsInListener() throws IOException {
        Map<String, MethodModel> methods;
        try (InputStream compiled = NoMobGriefingListener.class.getResourceAsStream("NoMobGriefingListener.class")) {
            methods = ClassFile.of().parse(compiled.readAllBytes()).methods().stream()
                    .collect(Collectors.toMap(method -> method.methodName().stringValue(), method -> method));
        }

        Map<ProtectionKey, Set<String>> events = new EnumMap<>(ProtectionKey.class);
        for (Method handler : NoMobGriefingListener.class.getDeclaredMethods()) {
            if (handler.isAnnotationPresent(EventHandler.class)) {
                String event = handler.getParameterTypes()[0].getSimpleName();
                for (ProtectionKey rule : rulesIn(handler.getName(), methods, new HashSet<>())) {
                    events.computeIfAbsent(rule, _ -> new HashSet<>()).add(event);
                }
            }
        }
        return events.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().stream().sorted().toList()));
    }

    /** The rules that a method of the listener names, itself or through another method of the listener. */
    private static Set<ProtectionKey> rulesIn(String name, Map<String, MethodModel> methods, Set<String> visited) {
        Set<ProtectionKey> rules = EnumSet.noneOf(ProtectionKey.class);
        if (!visited.add(name)) {
            return rules;
        }
        for (CodeElement element : methods.get(name).code().orElseThrow()) {
            if (element instanceof FieldInstruction field && field.owner().asInternalName().equals(RULES)) {
                rules.add(ProtectionKey.valueOf(field.name().stringValue()));
            } else if (element instanceof InvokeInstruction call && call.owner().asInternalName().equals(LISTENER)) {
                rules.addAll(rulesIn(call.name().stringValue(), methods, visited));
            }
        }
        return rules;
    }
}
