# Nihil: Divine Order 0.2.0

A server-authoritative Fabric religion mod for Minecraft Java 1.21.1. Use Java 21, Fabric Loader 0.20.1 and Fabric API 0.116.19+1.21.1. Install the release JAR and Fabric API on the server and each client.

## Play

Press **K** to open Divine Order. Small screens use page navigation and the Rites guide scrolls. Follow or leave a patron, inspect faith, rank and all six affinities, and open **Rites** for instructions. Hover over a deity for its identity and pronouns. `/nihil` opens the same screen and `/nihil status` prints a chat fallback. Commands `/nihil follow <eloah|ptah|tet|tyche|eris|aethon>` and `/nihil leave` also work.

- Right-click a lodestone with an amethyst shard to pray. The shard is reusable. Prayer grants 10 faith and 2 affinity with your patron, once per 60 seconds of world time. At 40 affinity it grants 12 faith.
- Sneak and right-click the lodestone with a shard to attune. This spends 25 faith for up to 5 patron affinity.
- Right-click a bell within a generated village to inspect its patron and support. Sneak and right-click to consecrate an unclaimed village with 100 faith and 20 patron affinity. Consecration costs 50 faith.
- At a consecrated village bell, sneak and right-click to offer support to your patron. This costs 10 faith, requires 10 affinity and has a 60-second per-player cooldown. Each offer adds 10 support. A rival becomes patron when it leads the current patron by 25 support. When a support value exceeds 990 before an offer, all support is halved to keep the scale usable.

Faith is shared and capped at 1000. Each affinity is independent and bounded from -100 to 100. Switching patrons preserves all values and cooldowns. Initiate is the initial affiliated rank. Devotee requires 100 faith and 20 patron affinity. Exemplar requires 300 faith and 60 patron affinity. Rank is derived from current values, so spending faith can lower it.

## Divine influence

A prayer that succeeds can move your patron to act once. The server looks near the lodestone and at what you hold, then picks one manifestation. When both kinds are possible it alternates between the environment and a creature or tool, starting with the environment. A prayer always keeps its faith and affinity, even when the manifestation fails. A failed or uncertain manifestation is never repeated or replaced.

| Patron | Environment (4 blocks) | Creature or tool (6 blocks) |
| --- | --- | --- |
| Eloah | A wheat, carrot, potato or beetroot crop grows by one age | A wounded animal regains up to 2 health |
| Ptah | Reserves a composter for 5 seconds. Your next compostable item always raises it by one level | A plain damaged iron pickaxe in your other hand regains 2 durability |
| Tet | A copper block ages by one stage. Waxed copper is ignored | A drowning animal regains 40 ticks of air |
| Tyche | Shows one ore within 5 blocks to you alone, for 15 seconds | Adds 1 luck to your next catch with the cast rod in your other hand, for 10 seconds |
| Eris | A cobweb is removed without drops | A zombie or husk that hunts you gets Weakness I for 3 seconds |
| Aethon | A small amethyst bud on budding amethyst becomes a medium bud | A burning mob outside fire and lava is put out |

Ptah's composter also needs a compostable item in your hotbar. Tyche's catch is never offered when another mod has removed the call that NDO changes in the fishing hook.

### Blessings and curses

A Devotee or Exemplar is blessed at each prayer, for 2 or 3 minutes. A manifestation that takes place blesses any rank, for 1 to 4 minutes. A Devotee or Exemplar who leaves a patron is cursed for 5 or 10 minutes, twice as long when the new patron is hostile to the old one and not at all when it is allied. Praying to that patron again halves the curse, and attuning lifts it. An Initiate leaves freely.

| Divinity | Blessing | Curse |
| --- | --- | --- |
| Eloah | 2 more hearts | 2 fewer hearts |
| Ptah | 15% faster mining | 15% slower mining |
| Tet | 25% less fall damage | 25% more fall damage |
| Tyche | 2 more experience per ore | 1 more tool wear per ore |
| Eris | 10% more melee damage | 10% less melee damage |
| Aethon | Burning lasts half as long | Burning lasts 50% longer |

### Relations, events and reputation

Relations between divinities start neutral in each world and move with offerings, rivalries, changes of patron and shared devotion. At 30 or -30 they become allied or hostile. A new village patron starts an Ascendancy, an alliance starts a Concord and a hostility starts a Discord. Each event covers 48 blocks for a few minutes and blesses the faithful inside it, or curses them in a Discord. Exemplars are safe from a Discord.

Reputation belongs to one player in one village. Consecrating and making offerings to its patron raise it, supporting a rival lowers it. In an open chunk, villagers near the bell remember it through vanilla gossip, which changes their prices. Relations and reputation drift one point toward zero per world day.

**Rites** shows your marks, relations and events. At a village bell it also shows your reputation there. `/nihil status` prints the same in chat, except for the reputation.

### Server administration

Divine influence is closed by default. An operator opens the current chunk with `/nihil influence allow` and closes it with `/nihil influence deny`. Players in Adventure or Spectator mode change no block. Ptah's repair and Tyche's catch need no open area. `/nihil influence status` explains what is allowed where you stand.

#### Other mods

NDO acts only when every loaded mod is accounted for. **A mod that NDO does not know, or knows only in another version, denies every manifestation**, because saying nothing about protection does not prove that a mod protects nothing. An open chunk is still required in every case.

**This holds for mods inside other mods too.** Many mods carry libraries in their own file, and Fabric starts each of them as a mod. The mod around a library does not vouch for it: NDO judges every one by its own ID and version, wherever it comes from. Its `fabric.mod.json` proves nothing either, because a library that declares no code can still run, for example as a Java service.

| Group | How a mod gets there | Effect |
| --- | --- | --- |
| Protects nothing | The list inside NDO or your `non-protection` names it in the installed version | None |
| Protection | It is a known claim mod or stands in for one, you wrote it under `protection` or `providers`, it brings a provider for NDO, or its ID, name or description speaks of claims, griefing or the protection of land | Denies until it answers |
| Protection with a provider that was checked | The list inside NDO or your `providers` names the mod in the installed version, and it registered in the Common Protection API or for NDO | Its answer decides |
| Unknown | Every other mod, every other version, a version that cannot be read, and two mods that claim the same ID | Denies until you classify it. No provider can answer for it |

**Trust belongs to one version.** The lists hold exact versions, without ranges. After an update a mod is unknown again until its new version is named. The list inside NDO holds only mods whose source was checked for code that decides who may act in the world, and that the build runs next to NDO:

| Mod | Version |
| --- | --- |
| Fabric Loader, with MixinExtras | 0.20.1, with 0.5.5 |
| Fabric API, with its 49 modules | 0.116.19+1.21.1, only as the distributed file |
| Common Protection API | 1.0.0 |
| Sodium | 0.6.13+mc1.21.1 |
| Lithium | 0.15.4+mc1.21.1 |
| FerriteCore | 7.0.2-hotfix |
| Flan, as a protection with a checked provider | 1.21.1-1.11.0 |
| Lingua Bibliotheca and rtree-3i-lite, both inside Flan | 1.21.1-1.0.0 and 0.3.0 |

AntiXray 1.4.8 hides ores, so it stops only Tyche's reveal.

**Fabric API is the only exception for a group of mods, and it is a narrow one.** Its modules need no line when all of this is true: the ID and the version are in the list, the SHA-256 of the loaded file is the one of the module in the distributed Fabric API, that Fabric API itself is installed as the distributed file, and it is the mod that holds the module. A copy of a module file held by another mod, or installed by itself, is not trusted for its content: it is unknown until you name that version. Nothing is trusted for being inside Fabric API or for having the name of a module. In another version of Fabric API every module needs its line, like any other mod.

**To classify your mods**, start the server once and run `/nihil influence status`, or read the lines of NDO in the log. The command also works in the console, which is better for a long list, because the chat keeps only 100 lines. It shows every loaded mod on a line of its own, the trusted ones first:

```text
fabric-api-base@0.4.42+6573ed8c19 | inside fabric-api@0.116.19+1.21.1 | protects nothing | trusted | verified in this version, file unchanged
some_mod@1.4.0 | installed by itself, holds 1 | protects nothing | trusted | declared under non-protection for this version
some_library@2.0.1 | inside some_mod@1.4.0 | unknown | denied | nobody has classified it | once checked: non-protection=some_library@2.0.1
```

The parts are the mod with its version, where it comes from, its group, whether it is trusted, the reason, and the line that would change this. At the end the command writes all unknown mods in one line, the way the file needs them. Check what each of them does, then write `config/nihil-protection.properties` and restart:

```properties
# Mods you have checked in this version: they never decide who may change the world
# A mod and the library inside it are two entries
non-protection=trinkets@3.10.0,some_mod@1.4.0,some_library@2.0.1
# Mods that protect the world although nothing about them says so. In any version, so without one
protection=quiet_guard
# Mods whose provider you have checked in this version: it answers from memory and never waits
providers=goml@1.12.0+1.21
# Mods that describe themselves as a protection, but do not decide who may change the world
non-protection-despite-description=some_other_mod@2.1.0
```

- Copy each version from the status. Wildcards, ranges and entries without a version are refused.
- To trust a mod in two versions, name both: `non-protection=trinkets@3.9.0,trinkets@3.10.0`.
- A file with a mistake denies every manifestation until you correct it: an unknown or repeated key, an invalid ID or version, the same entry twice, a mod that is both a protection and none, a mod under both `providers` and one of the two `non-protection` keys, or a known claim mod under one of the two `non-protection` keys.
- A known claim mod cannot be declared harmless at all. A mod that describes itself as a protection needs the last key. `non-protection` is not enough for it.
- When several mods hold the same library, Fabric starts one copy, and the status names one of the mods that hold it. Your line is about the library, so it does not matter which. Only for a module of Fabric API it does: if the status names another mod than Fabric API, the module needs a line.
- Two loaded mods that claim the same ID both deny, and no line changes that. Remove one of them.
- A line about a mod that is not installed, or installed in another version, changes nothing and causes a warning in the log.
- The file is read once, when the game starts. There is no command to read it again. After an update of a mod or a change of the file, restart.
- The same rules apply to a world on your own computer, where client mods count too.

A protection mod can answer in two ways:

- **Common Protection API** ([Patbox](https://github.com/Patbox/common-protection-api), optional). NDO uses it when it is installed. Flan is tested with it. GOML, Cadmus and ItsOurs also register with it, but their providers were not checked, so they need a line under `providers`. Changing a block needs the rights to break, place and interact there. Changing a creature needs the rights to interact with it and to hurt it. The API asks all its providers at once, so one that may not be asked closes all of them.
- **A provider for NDO**: a class that implements `WorldProtection`, registered under the Fabric entrypoint `nihil:protection`. It answers for its own mod, and for other mods only when `covers()` names them.

Every provider must answer ALLOW, right before the act and not only during the search. DENY, UNKNOWN, no answer and an error all refuse.

**NDO cannot stop a provider that does not return.** Providers run on the server thread, where the world is. On another thread, reading a block would wait for the server, which would be waiting for the answer. So NDO never calls, and never even creates, a provider that nobody has checked. This is why `providers` is a promise that you make: if a provider named there waits forever, the server stops. A provider that is only slow does return. When all providers together took more than 100 ms in one tick, NDO refuses the answer and asks nobody for a minute. This measures the call afterwards and does not shorten it.

Open Parties and Claims, YAWP, Factions and Leukocyte offer no provider, so manifestations stay denied next to them until someone writes one. FTB Chunks registers with the API only through FTB XMod Compat. A provider can answer for another protection in this way, but never for an unknown mod. `providers` always names the mod that contains the provider, so in this case FTB XMod Compat, which then counts as a protection that answers for itself and for FTB Chunks. Do not name it under `non-protection` as well.

NDO sees mods, not data packs. Blessings, curses and events act only on players and do not depend on open chunks.

`/nihil influence incidents` lists manifestations that ended as partial or uncertain, and `/nihil influence incidents acknowledge` closes them. At most 4 manifestations are admitted per altar chunk per minute.

## Canon

The central definitions are in `domain/Divinity.java`. Eloah is male, blue, and associated with the seed and Life. Ptah is male, grey, and associated with the anvil and Work. Tet is a pink femboy, uses primarily it/its pronouns and represents Destiny. No symbol was specified for Tet. Tyche is female, green, and associated with the emerald and Fortune. Eris is female, red, and associated with the shield and Conflict. Aethon is androgynous, uses it/its, and is associated with the purple and black droplet. No principle was specified for Aethon.

## Build and verification

Run `./gradlew build` and `./gradlew runGametest` with Java 21. The wrapper pins Gradle 8.14.4 and the build pins Loom 1.11.8. The remapped distributable is `build/libs/nihil-divine-order-0.2.0.jar`. The sources JAR is not a mod installation. The Game Test mod is separate and excluded from the release JAR. `./gradlew runProductionGametest` and `./gradlew runProductionClient` run the distributable on a production Fabric server and client. `./gradlew runCompatibilityGametest` does the same next to Flan, the Common Protection API, Lithium and FerriteCore, `./gradlew runCompatibilityClient` next to Sodium, `./gradlew runStrangerGametest` next to a mod that nobody has classified, and `./gradlew runGametestWithoutFishingHook` without the fishing call that NDO needs. GitHub Actions runs all of them on each push and uploads the JAR. The other mods are only downloaded for these runs and are not part of the JAR.

See `VERIFICATION.md` and `verification/` for results and limitations. The client can be exercised with `./gradlew runClient`.

## 0.3.0 in development: The Seven

The sin-bearer system is in development for 0.3.0. Each of the seven sins has at most one living bearer at a time, acting through one named character owned by one player. When a bearer stops being active, the sin stays vacant until a successor is appointed; every appointment is kept in an append-only succession history. Each character also carries an affinity value for every sin, within the same -100..100 bounds as divinity affinities and starting neutral. Every character progresses through each sin's tree in tier order: an ability unlocks only when the character's affinity meets its requirement and the previous tier is unlocked, and every unlock stamps that tree's current revision. A character converts to one sin's path only, irreversibly, when its affinity toward that sin is at least 75 and that sin's most recent bearer is dead; the conversion then locks progression to that sin's tree and loses every unlock in the other trees. Characters, bearers, history, affinities, progressions and conversions are server-side state, persisted in format version 8 and restored with the world. Server operators can inspect these registers in game with `/nihil sin status` (permission level 2). Worlds saved by 0.2.0 (format 4) load with these registers empty, and the last format-4 file is kept next to the migrated one.

## Architecture and storage

- `domain` owns immutable validated values, transitions, rank rules and canonical definitions.
- `application` owns world-session maps and coordinates atomic player and village transitions.
- `persistence` owns the versioned binary format. Version 1 is read without losing existing affiliations, affinities or village founders. Existing village patrons start with 50 support. Version 2 includes contribution cooldowns and all support values. Version 3 adds the influence history, area windows, open areas and incidents. Version 4 adds marks, relations, reputation and events. Version 5 adds characters, sin-bearers and their succession history. Version 6 adds per-character sin affinities. Version 7 adds per-character sin progressions. Version 8 adds irreversible sin conversions. Older versions load with these registers empty, and an unknown newer version blocks loading and saving instead of being overwritten. A world saved by 0.2.0 cannot be opened with 0.1.0. The last file written by an older version stays next to the new one as `nihil-religion.dat.v2`, or with the number of its format. It is also kept when the main file is damaged and only its backup is left. A later migration never replaces it: the next copy is called `.v2-2`. To go back to 0.1.0, stop the server and put that file in place of `nihil-religion.dat`. Everything done with 0.2.0 in the religion data is then lost.
- `platform` owns server lifecycle, commands, block interaction and bounded network messages. All mutations are performed on the owning server thread. Manifestations read at most 512 blocks and run 4 entity queries per tick, only in loaded chunks. Client requests can only open the view or change the requesting player's affiliation.
- `client` owns the screen and key binding. The screen renders server snapshots and sends requests without deciding gameplay outcomes.

Village keys use dimension and generated village start chunk. Only the clicked block's structure is checked. No world scans or chunk tickets are used. State is saved under the world root at `data/nihil-religion.dat`. The save hook writes a checksummed snapshot by atomic replacement and retains the previous file as `.bak`. Loading validates the main file and falls back to `.bak` when the main file is missing or invalid. A valid backup is required for recovery. If both files are absent, the world starts with empty religion data. If existing data cannot be recovered, loading fails without overwriting either file.

After recovery, the next save repairs the main file even if gameplay has not changed. An invalid main file is preserved as `.rejected-<UUID>` before replacement, and the valid backup is left untouched. Normal saves rotate only a validated main file into the backup. Writes and backup copies use temporary files, forced file contents and atomic moves. A failed save propagates the error and leaves the session dirty or recovery pending. Atomic moves must be supported by the world filesystem.

World chunks, inventories and NDO data are saved separately. A crash between those saves can lose or keep a manifestation in only one of them. NDO does not promise exactly-once effects and never repeats an uncertain one after a restart. Reservations and fishing permits are not saved.

## Network and release checks

The 0.1.0 messages are unchanged. Marks, relations, events and reputation use the separate `nihil:influence_v1` message, sent only to clients that support it.

The server validates request actions and deity names, rate-limits requests per player to one per five world ticks and clears the limit on disconnect. The client receives validated snapshots and cannot set faith, affinity or village support. If the screen channel is unavailable, `/nihil` and `/nihil status` provide clickable chat output.

Run `python3 verification/verify-jar.py` after copying the remapped JAR to `release/`. The script checks the archive against the source tree, metadata, mixin and resources. `verification/SHA256SUMS` records the release checksum.
