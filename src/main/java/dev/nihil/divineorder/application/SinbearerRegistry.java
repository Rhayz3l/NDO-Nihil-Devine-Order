package dev.nihil.divineorder.application;

import dev.nihil.divineorder.domain.Character;
import dev.nihil.divineorder.domain.Sin;
import dev.nihil.divineorder.domain.Sinbearer;
import dev.nihil.divineorder.domain.ProgressionAbility;
import dev.nihil.divineorder.domain.SinAffinities;
import dev.nihil.divineorder.domain.SinConversion;
import dev.nihil.divineorder.domain.SinProgression;
import dev.nihil.divineorder.domain.SinTrees;
import dev.nihil.divineorder.domain.SinbearerArchive;
import dev.nihil.divineorder.domain.Succession;
import dev.nihil.divineorder.domain.Succession.Reason;
import java.util.*;

/**
 * Server-thread owner of the seven sin-bearers, their succession history, and — through its {@link CharacterManager}
 * — the characters they act through. At most one living bearer serves a sin; when one stops being active the sin
 * stays vacant until a successor is appointed, and every appointment is appended to the history. Nothing here is
 * reachable from a client: the platform only exposes this registry behind its server-thread access check.
 */
public final class SinbearerRegistry {
    /** Minimum affinity toward the chosen sin for a conversion: 75% of the -100..100 affinity scale. */
    public static final int MIN_CONVERSION_AFFINITY = 75;
    private final CharacterManager characters;
    private final SinAffinityManager affinities;
    private final SinProgressionManager progressions;
    private final SinConversionManager conversions;
    private final Map<UUID, Sinbearer> bearers = new LinkedHashMap<>();
    private final List<Succession> history = new ArrayList<>();
    private boolean dirty;

    public SinbearerRegistry() { this(new CharacterManager(), new SinAffinityManager(), new SinProgressionManager(), new SinConversionManager()); }
    private SinbearerRegistry(CharacterManager characters, SinAffinityManager affinities, SinProgressionManager progressions,
                               SinConversionManager conversions) {
        this.characters = characters; this.affinities = affinities; this.progressions = progressions; this.conversions = conversions;
    }

    public boolean createCharacter(UUID id, UUID player, String name) {
        boolean created = characters.create(id, player, name);
        if (created) dirty = true;
        return created;
    }
    public Optional<Character> character(UUID id) { return characters.find(id); }
    public List<Character> charactersOf(UUID player) { return characters.ofPlayer(player); }
    /** The affinities of a known character; a character that never moved them reads as neutral. */
    public Optional<SinAffinities> affinitiesOf(UUID characterId) {
        if (characters.find(characterId).isEmpty()) return Optional.empty();
        return Optional.of(affinities.find(characterId));
    }
    /** Sets one affinity of a known character. Out-of-range values change nothing. */
    public boolean setAffinity(UUID characterId, Sin sin, int value) {
        Objects.requireNonNull(sin);
        if (characters.find(characterId).isEmpty()) return false;
        return affinities.set(characterId, sin, value);
    }
    /** Moves one affinity of a known character by {@code delta}, clamped to the affinity bounds. */
    public boolean adjustAffinity(UUID characterId, Sin sin, int delta) {
        Objects.requireNonNull(sin);
        if (characters.find(characterId).isEmpty()) return false;
        return affinities.adjust(characterId, sin, delta);
    }
    public Optional<Sin> strongestSin(UUID characterId) {
        return affinitiesOf(characterId).map(SinAffinities::strongest);
    }
    /** The affinity of a bearer's character toward the sin that bearer carries, when the bearer is known. */
    public Optional<Integer> bearerAffinity(UUID bearerId) {
        var found = bearer(bearerId);
        if (found.isEmpty()) return Optional.empty();
        var sinbearer = found.get();
        return affinitiesOf(sinbearer.character()).map(a -> a.get(sinbearer.sin()));
    }
    /** The conversion of a known character, when it has one. A conversion is never undone or changed. */
    public Optional<SinConversion> conversionOf(UUID characterId) {
        if (characters.find(characterId).isEmpty()) return Optional.empty();
        return conversions.find(characterId);
    }
    /**
     * Server-side conversion check: the character is known and not converted yet, its affinity toward the sin reaches
     * {@link #MIN_CONVERSION_AFFINITY}, the sin's most recent bearer is dead, and the tick does not go back before
     * the last appointment in the history.
     */
    public boolean canConvert(UUID characterId, Sin sin, long tick) {
        Objects.requireNonNull(sin);
        if (tick < 0 || characters.find(characterId).isEmpty()) return false;
        if (conversions.find(characterId).isPresent()) return false;
        if (!history.isEmpty() && tick < history.getLast().tick()) return false;
        if (affinities.find(characterId).get(sin) < MIN_CONVERSION_AFFINITY) return false;
        return deceasedBearerFor(sin).isPresent();
    }
    /**
     * Converts a character to one sin's path, irreversibly. The conversion unlocks only that sin's tree from now on:
     * every unlock in the other trees is lost, and no other tree can be unlocked by this character again.
     */
    public boolean convert(UUID characterId, Sin sin, long tick) {
        if (!canConvert(characterId, sin, tick)) return false;
        conversions.record(characterId, new SinConversion(sin, deceasedBearerFor(sin).orElseThrow(), tick));
        progressions.clearOtherTrees(characterId, sin);
        return true;
    }
    private Optional<UUID> deceasedBearerFor(Sin sin) {
        var forSin = historyFor(sin);
        if (forSin.isEmpty()) return Optional.empty();
        var last = bearer(forSin.getLast().next());
        if (last.isEmpty() || last.get().active()) return Optional.empty();
        return Optional.of(last.get().id());
    }
    /** The exact revision of the current canonical tree of a sin. */
    public int currentTreeRevision(Sin sin) { return SinTrees.treeFor(sin).revision(); }
    /** The progression of a known character; a character that unlocked nothing reads as empty at revision 0. */
    public Optional<SinProgression> progressionOf(UUID characterId) {
        if (characters.find(characterId).isEmpty()) return Optional.empty();
        return Optional.of(progressions.find(characterId));
    }
    public Optional<Integer> progressionRevision(UUID characterId, Sin sin) {
        Objects.requireNonNull(sin);
        return progressionOf(characterId).map(p -> p.revision(sin));
    }
    /**
     * Server-side unlock check: the ability must exist in the current tree of the sin, not be unlocked already, the
     * character's affinity toward that sin must meet the ability's requirement, and its prerequisite must be unlocked.
     */
    public boolean canUnlock(UUID characterId, Sin sin, String abilityId) {
        Objects.requireNonNull(sin);
        Objects.requireNonNull(abilityId);
        if (characters.find(characterId).isEmpty()) return false;
        var conversion = conversions.find(characterId);
        if (conversion.isPresent() && conversion.get().sin() != sin) return false;
        var ability = SinTrees.treeFor(sin).ability(abilityId);
        if (ability.isEmpty()) return false;
        var progression = progressions.find(characterId);
        if (progression.isUnlocked(sin, abilityId)) return false;
        if (affinities.find(characterId).get(sin) < ability.get().requiredAffinity()) return false;
        String prerequisite = ability.get().prerequisite();
        return prerequisite == null || progression.isUnlocked(sin, prerequisite);
    }
    /** Unlocks an ability that {@link #canUnlock} allows, stamping the current tree revision on the sin. */
    public boolean unlock(UUID characterId, Sin sin, String abilityId) {
        if (!canUnlock(characterId, sin, abilityId)) return false;
        progressions.recordUnlock(characterId, sin, abilityId, SinTrees.treeFor(sin).revision());
        return true;
    }
    /** The abilities of one sin's current tree that this character could unlock right now. */
    public List<ProgressionAbility> availableAbilities(UUID characterId, Sin sin) {
        Objects.requireNonNull(sin);
        if (characters.find(characterId).isEmpty()) return List.of();
        var available = new ArrayList<ProgressionAbility>();
        for (var ability : SinTrees.treeFor(sin).abilities()) if (canUnlock(characterId, sin, ability.id())) available.add(ability);
        return List.copyOf(available);
    }
    /** A character that any bearer ever acted through stays in the register, so the history never dangles. */
    public boolean removeCharacter(UUID id) {
        Objects.requireNonNull(id);
        if (bearers.values().stream().anyMatch(b -> b.character().equals(id))) return false;
        boolean removed = characters.remove(id);
        if (removed) { affinities.remove(id); progressions.remove(id); conversions.remove(id); dirty = true; }
        return removed;
    }
    /**
     * Appoints a living bearer for a vacant sin, through an existing character that has never borne a sin.
     * The bearer's player is the character's player, so the two relations cannot disagree.
     */
    public boolean appoint(UUID bearerId, Sin sin, UUID characterId, long tick) {
        Objects.requireNonNull(bearerId);
        Objects.requireNonNull(sin);
        Objects.requireNonNull(characterId);
        if (tick < 0 || bearers.containsKey(bearerId) || characters.find(characterId).isEmpty()) return false;
        if (bearers.values().stream().anyMatch(b -> b.character().equals(characterId))) return false;
        if (activeFor(sin).isPresent()) return false;
        Succession last = null;
        for (var step : history) if (step.sin() == sin) last = step;
        if (!history.isEmpty() && tick < history.getLast().tick()) return false;
        bearers.put(bearerId, new Sinbearer(bearerId, sin, characterId, Sinbearer.Vital.ALIVE));
        history.add(new Succession(sin, last == null ? null : last.next(), bearerId,
            last == null ? Reason.FIRST : Reason.SUCCESSION, tick));
        dirty = true;
        return true;
    }
    /** Ends a bearer's active service. The sin is vacant from this moment until a successor is appointed. */
    public boolean markDead(UUID bearerId, long tick) {
        Objects.requireNonNull(bearerId);
        if (tick < 0) return false;
        var bearer = bearers.get(bearerId);
        if (bearer == null || !bearer.active()) return false;
        bearers.put(bearerId, bearer.markDead());
        dirty = true;
        return true;
    }
    public Optional<Sinbearer> activeFor(Sin sin) {
        Objects.requireNonNull(sin);
        return bearers.values().stream().filter(b -> b.sin() == sin && b.active()).findFirst();
    }
    public Optional<Sinbearer> bearer(UUID id) { return Optional.ofNullable(bearers.get(Objects.requireNonNull(id))); }
    /** The player whose character acts through this bearer, when the bearer is known. */
    public Optional<UUID> playerOf(UUID bearerId) {
        return bearer(bearerId).flatMap(b -> characters.find(b.character())).map(Character::player);
    }
    public List<Sinbearer> bearers() { return List.copyOf(bearers.values()); }
    public List<Succession> history() { return List.copyOf(history); }
    public List<Succession> historyFor(Sin sin) {
        Objects.requireNonNull(sin);
        return history.stream().filter(s -> s.sin() == sin).toList();
    }
    public boolean dirty() { return dirty || characters.dirty() || affinities.dirty() || progressions.dirty() || conversions.dirty(); }
    public void saved() { dirty = false; characters.saved(); affinities.saved(); progressions.saved(); conversions.saved(); }
    public SinbearerArchive snapshot() {
        return new SinbearerArchive(characters.characters(), bearers(), history(), affinities.snapshot(), progressions.snapshot(), conversions.snapshot());
    }
    public static SinbearerRegistry restore(SinbearerArchive archive) {
        Objects.requireNonNull(archive);
        var registry = new SinbearerRegistry(CharacterManager.restore(archive.characters()), SinAffinityManager.restore(archive.affinities()), SinProgressionManager.restore(archive.progressions()), SinConversionManager.restore(archive.conversions()));
        for (var bearer : archive.bearers()) registry.bearers.put(bearer.id(), bearer);
        registry.history.addAll(archive.history());
        return registry;
    }
}
