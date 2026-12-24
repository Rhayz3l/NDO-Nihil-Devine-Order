# NDO 0.2.0 — Audit della baseline 0.1.0

## Perimetro e metodo

Progetto esaminato in `/home/rhayzel/Documenti/mods/NDO/`. Audit statico dei sorgenti, configurazioni, risorse, test e risultati già presenti. Nessuna build, esecuzione di Minecraft o modifica del codice durante questo audit. L'unico nuovo file è questo report.

**Stati usati:** presente significa che esiste codice; verificato significa che esiste evidenza specifica nei risultati precedenti indicati; incompleto indica un limite osservabile; pianificato indica una proposta, senza implementazione. I risultati storici non sono una nuova esecuzione.

## Inventario effettivo

- `build.gradle` configura Loom 1.11.8, Java 21, Minecraft 1.21.1, mapping ufficiali, Loader 0.20.1 e API 0.116.19+1.21.1. Definisce JUnit 5.11.4 e source set/task `runGametest`. `settings.gradle`, `gradle.properties`, `gradlew* ` e `gradle/wrapper/` configurano il progetto e Gradle 8.14.4.
- `src/main/java/dev/nihil/divineorder/domain/` contiene `Divinity` e `Religion`. `application/` contiene `ReligionService`. `persistence/` contiene `ReligionStore`. `platform/` contiene `NihilMod`, `ReligionSessions`, `ReligionCommands`, `ReligionInteractions`, `ReligionNetworking`, `ReligionText` e `RequestGate`. `mixin/` contiene `ServerSaveMixin`. `client/` contiene `NihilClient`, `ReligionScreen` e `ScreenLayout`.
- `src/main/resources/` contiene `fabric.mod.json`, `nihil.mixins.json`, font bitmap `assets/nihil/font/pantheon.json`, atlante PNG e lingua `assets/nihil/lang/en_us.json`. Metadata e mixin registrano gli entry point e l'hook di salvataggio.
- `src/test/java/dev/nihil/divineorder/` contiene `ReligionTest`, `ReligionRecoveryTest`, `NetworkingTest`. `src/gametest/` contiene `ReligionGameTest` e metadata del mod di test separato.
- `README.md`, `VERIFICATION.md`, `verification/` contengono istruzioni, rapporti, XML, screenshot, script di controllo JAR e checksum. `release/nihil-divine-order-0.1.0.jar` è il distributabile. `.audit-backup/` conserva materiali dell'audit precedente. `build/`, `run/`, `logs/` contengono artefatti, mondi e log generati. Non sono moduli sorgente aggiuntivi.

## Dipendenze osservate

```text
NihilMod -> ReligionSessions / ReligionCommands / ReligionInteractions / ReligionNetworking
Minecraft + Fabric -> platform / mixin
client (NihilClient, ReligionScreen) -> payload ReligionNetworking, ReligionText, domain
platform -> application ReligionService -> domain Religion, Divinity
platform ReligionSessions -> persistence ReligionStore -> application Snapshot + domain
platform ReligionText -> Minecraft Component + Gson + risorsa en_us
ServerSaveMixin -> ReligionSessions.save
```

Il dominio e il servizio non importano Minecraft/Fabric. La persistenza dipende dal tipo applicativo `ReligionService.Snapshot`. Il client dipende dai tipi di payload nella classe di piattaforma server e la classe contiene anche registrazione server. Questa è una dipendenza di packaging da tenere sotto controllo, non una prova di errore di caricamento.

## Domain e Application

`Divinity` è l'enum centrale delle sei identità, con principi, simboli, pronomi e colori. È il catalogo effettivo, senza registry estensibile. Tet non ha simbolo, Aethon non ha principio assegnato. `secondaryColor` è definito, ma il disegno UI usa prevalentemente `color`.

`Religion.Player` è un value object immutabile indicizzato esternamente per UUID, con fede 0–1000, affiliazione nullable, sei affinità −100…100 e due timestamp. `rank()` è derivato. `pray`, `attune`, `contribute`, `consecrate` restituiscono nuovi valori e verificano precondizioni. `Village` identifica dimensione e chunk iniziale. `VillageFaith` conserva patrono, fondatore e supporto per divinità; `support()` applica soglia di cambio e normalizzazione. `ReligionService` coordina le transizioni dei due aggregati logici, possiede le mappe mutabili e produce `Snapshot` immutabili. Non esiste un manager di personaggi o un registry di relazioni divine.

`ReligionService.affiliate/pray/attune/consecrate/contribute` sono i casi d'uso. Il servizio non conosce coordinate o permessi Minecraft. `ReligionSessions.state` impone l'accesso sul thread del server. Le mappe sono world-scoped tramite il ciclo di vita della sessione.

## Platform e religione

`NihilMod.onInitialize` registra una volta per inizializzazione sessioni, rete, comandi e interazioni. `ReligionCommands.register` implementa `/nihil`, `status`, `follow`, `leave`. `ReligionInteractions.register` usa `UseBlockCallback` per lodestone con shard e campane. Il server risolve la struttura con `getStructureWithPieceAt` e la chiave del villaggio dal chunk iniziale. Non ci sono scansioni per tick o thread NPC. La preghiera usa tempo del mondo, l'attunement spende fede, il supporto può cambiare patrono. Sono presenti soglie di fondazione, cooldown e regole di progressione. Il supporto è un punteggio collettivo, senza elettori, voto o simulazione sociale. Il cambio patrono è una soglia numerica, non un'elezione.

`ReligionNetworking` registra payload C2S/S2C, valida valori e stringhe nei record, risponde con snapshot. `RequestGate` limita richieste per UUID a cinque tick e viene ripulito su disconnessione e arresto. Le mutazioni passano da `ReligionSessions.state`. Il client può chiedere apertura/adesione/abbandono, non assegnare fede o supporto. `ReligionText` fornisce fallback inglese dalle risorse e componenti traducibili.

## Persistence

`ReligionStore` salva UUID, fede, affiliazione, affinità, timestamp, chiavi villaggio, patrono, fondatore e supporto. Formato binario con magic, versione 2 e CRC32C. La lettura accetta v1 e assegna supporto iniziale 50 e cooldown contributo −1. Controlla limiti, duplicati e valori tramite i record. Se il principale manca o è invalido, prova `.bak`. Se nessun file esiste, crea uno stato vuoto in memoria. Se esistono dati ma nessuna copia è valida, fallisce. Un recupero valido lascia `recoveryPending` fino al salvataggio. Il principale danneggiato viene copiato in `.rejected-UUID`, il backup valido resta intatto durante la riparazione. Salvataggi normali ruotano il principale validato e usano file temporanei e move atomici.

`ReligionSessions.register/save` carica all'avvio, salva allo stop e azzera allo stop completato. `ServerSaveMixin` intercetta `saveAllChunks`. Errori I/O propagano eccezioni e `saved()` viene chiamato solo dopo successo. Il salvataggio è sincrono sul thread server e serializza l'intero snapshot; costo da misurare su mondi grandi. Non è presente un journal o un coordinamento atomico con i file vanilla.

## Client e UI

`NihilClient` registra K e riceve `View`, aggiornando o aprendo `ReligionScreen`. `ScreenLayout.fit` calcola pagine e spazio per i controlli. La schermata mostra fede, rank, patrono, sei affinità, guida e informazioni villaggio ricevute dal server. I pulsanti inviano richieste. Non esiste HUD persistente. Gli aggiornamenti arrivano su risposta o interazione, senza sottoscrizione continua. La guida è scorrevole; `en_us.json` contiene le traduzioni disponibili.

## Personaggi e Divine Influence

**Character System assente.** `Religion.Player` è soltanto lo stato religioso di un UUID. Non sono presenti schede personaggio, attributi generali, identità NPC, relazioni personali o ciclo di vita dei personaggi in `src/main`. Nessuna implementazione viene dedotta dai documenti.

| Area 0.2.0 | Fondamento reale | Mancante |
| --- | --- | --- |
| Divine Influence | `Divinity`, affinità e transizioni in `Religion.Player` | Stato di influenza distinto, regole di applicazione e scadenza |
| Blessings / Curses | Affiliazione, rank e hook interazioni | Definizioni, effetti, durata, rimozione e applicazione |
| Divine Events | `ReligionInteractions` e tempo del mondo | Modello eventi, pianificazione e deduplicazione |
| Faith Consequences | Costi, limiti, rank e bonus al rendimento in `Player` | Conseguenze generali tipizzate oltre alle regole attuali |
| Divine Relations | Sei valori individuali di affinità e catalogo | Relazioni divinità-divinità e loro regole |
| Religious Reputation | Supporto villaggio e fondatore | Reputazione verso gruppi/personaggi, fonte e decadimento |

Queste assenze sono rilevate dai sorgenti inventariati. Il supporto di un villaggio e l'affinità non costituiscono già un sistema di reputazione o di influenza generale.

## Problemi e debito tecnico

1. **Compatibilità di rete** — `ReligionNetworking.View` e `Request` non hanno negoziazione di versione applicativa. Un futuro cambio del layout con lo stesso ID può rompere client misti. Il gate può scartare silenziosamente un'azione rapida dopo un'apertura.
2. **Identificatori persistenti** — `ReligionStore` usa nomi enum e ordine di `Divinity.values()` per gli array. Rinominare o riordinare senza migrazione altera i dati. `Village` dipende dal chunk iniziale della struttura e dalla dimensione.
3. **Scalabilità** — `ReligionStore.save` serializza e rilegge file integralmente, con copie in memoria e I/O sincrono. `ReligionService.snapshot` copia entrambe le mappe. Nessuna misura di carico è disponibile.
4. **Robustezza I/O** — `ATOMIC_MOVE` richiede supporto del filesystem. Non è presente fsync esplicito della directory dopo il rename. CRC32C rileva corruzione accidentale, non autenticità. Backup precedente può perdere l'ultimo intervallo di modifiche.
5. **Interazioni** — `ReligionInteractions` riconosce campane dentro pezzi di strutture villaggio, anche se piazzate dal giocatore. Villaggi personalizzati senza struttura compatibile non sono riconosciuti. Il callback client restituisce SUCCESS per tutte le campane prima della verifica della struttura sul server, con possibile interferenza da verificare sulle campane ordinarie.
6. **Modello** — `ReligionService` conserva coordinamento e stato in un unico servizio. Nessun contratto di eventi di dominio, causa di transizione o idempotenza delle future conseguenze. Evitare di aggiungere effetti direttamente al rendering o ai callback.
7. **UI e canon** — `Divinity` e `en_us.json` duplicano parte delle descrizioni. `ReligionScreen` usa ordinali per icone e dati. Estensioni devono mantenere coerenti atlante, traduzioni e wire format. Solo inglese disponibile.
8. **Qualità** — test numerosi sulle regole attuali, nessun test di concorrenza reale multi-client, carico o pacchetto produzione in launcher. `ReligionGameTest` concentra più verifiche in un solo scenario, parte delle transizioni è invocata direttamente sul servizio.

## Contratti mancanti e punti di estensione

- Definire prima semantica, identificatori stabili, limiti e cause di influenza. `Religion.Player` e `Divinity` sono punti di lettura esistenti, non contratti di effetti. Specificare durata, stacking, rimozione, morte, cambio dimensione e riavvio.
- Separare esiti di dominio e applicazione di effetti Minecraft. `ReligionService` può coordinare transizioni; `ReligionInteractions` è il confine per autorizzare azioni nel mondo. Per eventi periodici servono budget e criteri di eleggibilità, non scansioni globali.
- Estendere `ReligionStore` solo con versione e migrazione esplicite, backup verificato e fixture di v1/v2. Definire chiavi stabili prima di ampliare enum o vettori.
- Versionare il contratto `ReligionNetworking` prima di cambiare payload. Mantenere autorità server, validazione e limiti. `ReligionScreen` può presentare snapshot aggiuntivi con pagine dedicate.
- Per relazioni e reputazione definire soggetti, ambito, intervalli e persistenza prima di scegliere strutture. Nessun soggetto NPC o personaggio generale è disponibile nella baseline.

## Verifiche effettivamente svolte in questo audit

Letti tutti i sorgenti Java, risorse principali, configurazioni, test, README, rapporto precedente, XML e risultati in `verification/`. Confrontato SHA-256 del JAR letto dal disco con il valore registrato, coincidente con `1ad168a6bdaf44e00ac551cbb44caa61002aef30c750e1f399bbc26eca8cf3b4`.

Gli XML esistenti riportano 15 test senza errori o fallimenti. `ReligionTest` copre regole, isolamento e migrazione; `ReligionRecoveryTest` copre recupero, backup e versione futura; `NetworkingTest` copre codec, validazione, gate e geometria layout. `verification/gametest-results.txt` riporta un GameTest passato e marcatore di riavvio ripristinato. `ReligionGameTest.worshipAndSave` usa un giocatore simulato, comandi, callback, transizioni e `saveEverything`. Le immagini UI e `VERIFICATION.md` documentano precedenti prove di sviluppo.

Non sono stati eseguiti test, compilazione, launcher, autosave temporizzato o sessioni multiplayer durante questo audit. Il JAR non è stato rieseguito né ricontrollato integralmente tramite lo script. Le prove storiche non dimostrano il comportamento di sistemi futuri.

## Ordine proposto per 0.2.0

1. Fissare specifiche e fixture della baseline, identificatori stabili e compatibilità di salvataggi/payload. Aggiungere prove di regressione prima delle modifiche.
2. Definire nel dominio il contratto minimo di Divine Influence e le transizioni pure, con limiti, cause e durata. Nessuna dipendenza Minecraft nel dominio.
3. Integrare l'applicazione con persistenza versionata e migrazione verificata, inclusi recupero e riavvio.
4. Definire Blessings e Curses con ciclo di vita esplicito. Applicare effetti nel confine server con controlli di eleggibilità e rimozione.
5. Collegare Faith Consequences agli esiti già esistenti. Aggiungere Divine Events solo con contratto di scheduling limitato e verificabile.
6. Specificare Divine Relations e Religious Reputation separatamente, evitando di reinterpretare i dati di affinità o supporto. Rinviare ciò che richiede un Character System finché non ne esiste una specifica approvata.
7. Aggiornare UI e snapshot, testare client misti secondo la politica scelta, quindi eseguire GameTest, prove multi-client, misure di salvataggio e verifica del JAR in launcher.

Nessuna delle attività proposte è stata implementata in questo audit.
