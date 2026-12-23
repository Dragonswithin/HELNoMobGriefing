package io.github.dragonswithin.nomobgriefing;

import java.util.List;
import java.util.stream.Stream;
import org.bukkit.event.Event;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;

/**
 * What one {@link ProtectionKey} covers, in words for the owner of a server: who causes the griefing, what
 * a blocked rule stops, and what it leaves although a reader might expect otherwise. The AI tools show it.
 * It describes {@link NoMobGriefingListener} and decides nothing.
 *
 * <p>Every change names the event in which the listener stops it. {@code RuleCoverageTest} compares these
 * with the compiled listener, so a handler that is added, removed or given another rule fails the build
 * until the words follow. What Paper itself does around an event was checked in Paper 26.3 build 277.
 *
 * <p>Immutable. A rule starts with {@link #by} and adds what it stops and leaves.
 *
 * @param causedBy who or what causes the griefing
 * @param changes what a blocked rule stops
 * @param notCovered what still happens when the rule is blocked
 */
public record RuleCoverage(String causedBy, List<Change> changes, List<String> notCovered) {
    /**
     * One kind of change that a blocked rule stops.
     *
     * @param event the event in which the listener stops it
     * @param description what would change in the world
     */
    public record Change(Class<? extends Event> event, String description) {
    }

    static RuleCoverage by(String causedBy) {
        return new RuleCoverage(causedBy, List.of(), List.of());
    }

    RuleCoverage stops(Class<? extends Event> event, String description) {
        return new RuleCoverage(causedBy, with(changes, new Change(event, description)), notCovered);
    }

    /** The three events in which the listener treats everything that explodes alike, and what they leave. */
    RuleCoverage stopsExplosion(String blocks) {
        return stops(EntityExplodeEvent.class, blocks)
                .stops(EntityDamageByEntityEvent.class, "Damage to armor stands and to things that are not alive, "
                        + "such as dropped items, end crystals and the items in item frames")
                .stops(HangingBreakByEntityEvent.class, "Paintings, item frames and leash knots that it knocks down")
                .leaves("The explosion itself: players, mobs and animals still take its damage and knockback")
                .leaves("Boats, minecarts and cushions, which Paper reports to plugins through other events");
    }

    /** The burst of a wind charge, which the listener cancels as a whole and not only for blocks. */
    RuleCoverage stopsWindBurst() {
        return stops(EntityExplodeEvent.class, "The whole burst of the wind charge: doors, gates, trapdoors, buttons, "
                        + "levers and bells that it moves, candles that it puts out, its sound and its push on players")
                .leaves("The damage of a wind charge that hits directly, and the push of a burst on mobs");
    }

    RuleCoverage leaves(String description) {
        return new RuleCoverage(causedBy, changes, with(notCovered, description));
    }

    private static <T> List<T> with(List<T> list, T added) {
        return Stream.concat(list.stream(), Stream.of(added)).toList();
    }
}
