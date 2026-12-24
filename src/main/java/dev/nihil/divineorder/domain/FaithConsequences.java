package dev.nihil.divineorder.domain;

import dev.nihil.divineorder.domain.DivineRelations.Pair;
import dev.nihil.divineorder.domain.DivineRelations.Stance;
import dev.nihil.divineorder.domain.Religion.Player;
import dev.nihil.divineorder.domain.Religion.Rank;
import java.util.*;
import java.util.function.Function;

/**
 * Rules that turn acts of faith into typed consequences. Faith, affinity and support keep their 0.1.0 rules:
 * nothing here changes them, and an act that already succeeded is never undone.
 */
public final class FaithConsequences {
    private FaithConsequences() {}
    public static final int SHARED_DEVOTION = 40;

    public sealed interface Consequence {}
    /** Grants or renews a blessing. Ignored while the same divinity's curse is active. */
    public record Bless(Divinity divinity, long duration) implements Consequence {}
    /** Inflicts or renews a curse, replacing the same divinity's blessing. */
    public record Curse(Divinity divinity, long duration) implements Consequence {}
    public record Withdraw(Divinity divinity) implements Consequence {}
    public record Absolve(Divinity divinity) implements Consequence {}
    /** Halves the remaining duration of a curse. */
    public record Ease(Divinity divinity) implements Consequence {}
    public record Relate(Pair pair, int delta) implements Consequence {}
    /** Changes the reputation of the acting player in the village where the act happened. */
    public record Esteem(int delta) implements Consequence {}
    public record Proclaim(DivineEvent.Key event) implements Consequence {}

    /** The player is given after the successful prayer. */
    public static List<Consequence> prayer(Player player, boolean cursedByPatron) {
        var result = new ArrayList<Consequence>();
        var patron = player.affiliation();
        if (cursedByPatron) result.add(new Ease(patron));
        else if (player.rank() == Rank.EXEMPLAR) result.add(new Bless(patron, 3600));
        else if (player.rank() == Rank.DEVOTEE) result.add(new Bless(patron, 2400));
        Divinity shared = null;
        for (var other : Divinity.values()) {
            if (other == patron || player.affinities().get(other) < SHARED_DEVOTION) continue;
            if (shared == null || player.affinities().get(other) > player.affinities().get(shared)) shared = other;
        }
        if (shared != null) result.add(new Relate(new Pair(patron, shared), 1));
        return result;
    }
    /** Only an APPLIED manifestation reaches this rule. Failed and uncertain ones have no consequence. */
    public static List<Consequence> manifestation(Player player) {
        long duration = switch (player.rank()) {
            case UNINITIATED -> 0;
            case INITIATE -> 1200;
            case DEVOTEE -> 3600;
            case EXEMPLAR -> 4800;
        };
        return duration == 0 ? List.of() : List.of(new Bless(player.affiliation(), duration));
    }
    /**
     * Leaving a patron. Initiates leave freely, as in 0.1.0. An allied new patron makes the change acceptable,
     * a hostile one makes it worse. A player already cursed by the former patron is not punished twice.
     */
    public static List<Consequence> departure(Player before, Divinity next, Stance stance, boolean alreadyCursed) {
        var former = before.affiliation();
        if (former == null || former == next || next != null && stance == Stance.ALLIED) return List.of();
        if (alreadyCursed) return List.of();
        if (before.rank().compareTo(Rank.DEVOTEE) < 0) return List.of(new Withdraw(former));
        long duration = before.rank() == Rank.EXEMPLAR ? 12_000 : 6000;
        if (next == null) return List.of(new Curse(former, duration));
        return List.of(new Curse(former, stance == Stance.HOSTILE ? duration * 2 : duration), new Relate(new Pair(former, next), -2));
    }
    /** Attunement is atonement with the patron, and with any divinity allied to it. */
    public static List<Consequence> attunement(Divinity patron, Set<Divinity> curses, Function<Divinity, Stance> stance) {
        var result = new ArrayList<Consequence>();
        for (var divinity : Divinity.values())
            if (curses.contains(divinity) && (divinity == patron || stance.apply(divinity) == Stance.ALLIED)) result.add(new Absolve(divinity));
        return result;
    }
    public static List<Consequence> consecration(Divinity patron) {
        return List.of(new Esteem(30), new Proclaim(new DivineEvent.Key(DivineEvent.Type.ASCENDANCY, patron, null)));
    }
    /** An offering for a divinity in a village whose patron was before and is now after. */
    public static List<Consequence> offering(Divinity giver, Divinity before, Divinity after) {
        if (giver == before) return List.of(new Esteem(5));
        if (after == before) return List.of(new Esteem(-3), new Relate(new Pair(before, giver), -1));
        return List.of(new Esteem(10), new Relate(new Pair(before, after), -15),
            new Proclaim(new DivineEvent.Key(DivineEvent.Type.ASCENDANCY, after, null)));
    }
    public static List<Consequence> stanceChanged(Pair pair, Stance before, Stance after) {
        if (before == after || after == Stance.NEUTRAL) return List.of();
        var type = after == Stance.ALLIED ? DivineEvent.Type.CONCORD : DivineEvent.Type.DISCORD;
        return List.of(new Proclaim(new DivineEvent.Key(type, pair.first(), pair.second())));
    }
    /** What one pulse does to one player inside the event radius. */
    public static List<Consequence> pulse(DivineEvent event, Player player) {
        var patron = player.affiliation();
        if (patron == null || patron != event.divinity() && patron != event.other()) return List.of();
        return switch (event.type()) {
            case ASCENDANCY -> List.of(new Bless(patron, DivineEvent.PULSE_MARK));
            case CONCORD -> List.of(new Bless(event.divinity(), DivineEvent.PULSE_MARK), new Bless(event.other(), DivineEvent.PULSE_MARK));
            // Exemplars are shielded by their own patron.
            case DISCORD -> player.rank() == Rank.EXEMPLAR ? List.of()
                : List.of(new Curse(patron == event.divinity() ? event.other() : event.divinity(), DivineEvent.PULSE_MARK));
        };
    }
}
