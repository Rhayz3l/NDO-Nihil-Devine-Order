# Nihil: Divine Order 0.1.0

A server-authoritative Fabric religion mod for Minecraft Java 1.21.1. Use Java 21, Fabric Loader 0.20.1 and Fabric API 0.116.19+1.21.1. Install the release JAR and Fabric API on the server and each client.

## Play

Press **K** to open Divine Order. Small screens use page navigation and the Rites guide scrolls. Follow or leave a patron, inspect faith, rank and all six affinities, and open **Rites** for instructions. Hover over a deity for its identity and pronouns. `/nihil` opens the same screen and `/nihil status` prints a chat fallback. Commands `/nihil follow <eloah|ptah|tet|tyche|eris|aethon>` and `/nihil leave` also work.

- Right-click a lodestone with an amethyst shard to pray. The shard is reusable. Prayer grants 10 faith and 2 affinity with your patron, once per 60 seconds of world time. At 40 affinity it grants 12 faith.
- Sneak and right-click the lodestone with a shard to attune. This spends 25 faith for up to 5 patron affinity.
- Right-click a bell within a generated village to inspect its patron and support. Sneak and right-click to consecrate an unclaimed village with 100 faith and 20 patron affinity. Consecration costs 50 faith.
- At a consecrated village bell, sneak and right-click to offer support to your patron. This costs 10 faith, requires 10 affinity and has a 60-second per-player cooldown. Each offer adds 10 support. A rival becomes patron when it leads the current patron by 25 support. When a support value exceeds 990 before an offer, all support is halved to keep the scale usable.

Faith is shared and capped at 1000. Each affinity is independent and bounded from -100 to 100. Switching patrons preserves all values and cooldowns. Initiate is the initial affiliated rank. Devotee requires 100 faith and 20 patron affinity. Exemplar requires 300 faith and 60 patron affinity. Rank is derived from current values, so spending faith can lower it.

## Canon

The central definitions are in `domain/Divinity.java`. Eloah is male, blue, and associated with the seed and Life. Ptah is male, grey, and associated with the anvil and Work. Tet is a pink femboy, uses primarily it/its pronouns and represents Destiny. No symbol was specified for Tet. Tyche is female, green, and associated with the emerald and Fortune. Eris is female, red, and associated with the shield and Conflict. Aethon is androgynous, uses it/its, and is associated with the purple and black droplet. No principle was specified for Aethon.

## Build and verification

Run `./gradlew build` and `./gradlew runGametest` with Java 21. The wrapper pins Gradle 8.14.4 and the build pins Loom 1.11.8. The remapped distributable is `build/libs/nihil-divine-order-0.1.0.jar`. The sources JAR is not a mod installation. The Game Test mod is separate and excluded from the release JAR.

See `VERIFICATION.md` and `verification/` for results and limitations. The client can be exercised with `./gradlew runClient`.

## Architecture and storage

- `domain` owns immutable validated values, transitions, rank rules and canonical definitions.
- `application` owns world-session maps and coordinates atomic player and village transitions.
- `persistence` owns the versioned binary format. Version 1 is read without losing existing affiliations, affinities or village founders. Existing village patrons start with 50 support. Version 2 includes contribution cooldowns and all support values.
- `platform` owns server lifecycle, commands, block interaction and bounded network messages. All mutations are performed on the owning server thread. Client requests can only open the view or change the requesting player's affiliation.
- `client` owns the screen and key binding. The screen renders server snapshots and sends requests without deciding gameplay outcomes.

Village keys use dimension and generated village start chunk. Only the clicked block's structure is checked. No world scans or chunk tickets are used. State is saved under the world root at `data/nihil-religion.dat`. The save hook writes a checksummed snapshot by atomic replacement and retains the previous file as `.bak`. Loading validates the main file and falls back to `.bak` when the main file is missing or invalid. A valid backup is required for recovery. If both files are absent, the world starts with empty religion data. If existing data cannot be recovered, loading fails without overwriting either file.

After recovery, the next save repairs the main file even if gameplay has not changed. An invalid main file is preserved as `.rejected-<UUID>` before replacement, and the valid backup is left untouched. Normal saves rotate only a validated main file into the backup. Writes and backup copies use temporary files, forced file contents and atomic moves. A failed save propagates the error and leaves the session dirty or recovery pending. Atomic moves must be supported by the world filesystem.

## Network and release checks

The server validates request actions and deity names, rate-limits requests per player to one per five world ticks and clears the limit on disconnect. The client receives validated snapshots and cannot set faith, affinity or village support. If the screen channel is unavailable, `/nihil` and `/nihil status` provide clickable chat output.

Run `python3 verification/verify-jar.py` after copying the remapped JAR to `release/`. The script checks the archive against the source tree, metadata, mixin and resources. `verification/SHA256SUMS` records the release checksum.
