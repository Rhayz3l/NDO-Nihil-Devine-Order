# NDO 0.2.0 — rapporto di verifica

## Risultati

| Prova | Esito |
| --- | --- |
| Test JUnit | 56 su 56 |
| GameTest in sviluppo, con Common Protection API | 29 su 29 |
| GameTest dopo il riavvio dello stesso mondo | 29 su 29, dati ripristinati |
| GameTest con il JAR su server di produzione, solo NDO e Fabric API | 29 su 29 |
| GameTest con il JAR accanto a Flan 1.11.0, Common Protection API 1.0.0, Lithium 0.15.4 e FerriteCore 7.0.2 | 29 su 29 |
| GameTest con il JAR senza il punto di iniezione della pesca | 29 su 29 |
| Client di produzione con il JAR | superato |
| Client di produzione con il JAR e Sodium 0.6.13 | superato |
| `python3 verification/verify-jar.py` | superato |

Le prove girano in GitHub Actions a ogni push. Il riepilogo dei log è in `verification/0.2.0/ci-results.txt`, le schermate nella stessa cartella. I test JUnit e il GameTest della 0.1.0 non sono stati modificati, salvo aggiunte in `NetworkingTest`.

## Copertura

- **Manifestazioni**: ognuna delle dodici è eseguita con una preghiera reale sull'altare e ne è verificato l'effetto sul mondo. Per Ptah sono verificati consumo singolo, maturazione, scadenza, cambio di patrono e rifiuto. Per Eris zombie e husk sono provati separatamente. Per Tyche la pesca passa dal tiro di loot reale.
- **Altre mod**: le mod generiche non bloccano nulla. Una mod di protezione senza risposta blocca blocchi, creature e attrezzi. Un provider vale solo per la propria mod e per quelle che dichiara. Risposta sconosciuta, eccezione ed errore di collegamento negano. Con la Common Protection API sono provati terreno libero, terreno reclamato, animale reclamato, provider che fallisce e provider ritirato.
- **Flan reale**: un claim creato con il comando di Flan protegge il blocco e l'animale al suo interno, mentre la manifestazione sceglie il bersaglio vicino fuori dal claim. Eliminato il claim, il blocco torna disponibile. Senza la Common Protection API tutto è negato.
- **Classificazione**: id, nomi e descrizioni di 21 mod generiche e 19 di protezione, quasi tutte reali. Provati anche il file di configurazione corretto, con chiavi sconosciute e illeggibile.
- **Client**: in un mondo reale il client riceve il contorno del minerale rivelato, lo mostra nella posizione giusta e lo toglie quando il blocco viene scavato. La prova ha scoperto che il minerale appariva nero, difetto corretto.
- **Pesca**: su 20.000 tiri per caso, con semi fissi, i tesori riconoscibili passano dal 4,15% al 5,67%. I pesi della tabella danno 4,17% e 5,89%.
- **Autosalvataggio**: il salvataggio automatico è atteso fino alla sua scadenza naturale e il file è riletto dal disco.
- **Permessi**: area chiusa, provider che risponde DENY o UNKNOWN e provider che fallisce non cambiano nulla. Il comando di apertura richiede il livello operatore.
- **Limiti di lavoro**: folla oltre 32 entità chiusa senza scelta arbitraria, quattro ammissioni per area.
- **Stati incerti**: un errore dopo una possibile modifica viene registrato come UNCERTAIN, non viene ripetuto, non benedice e resta disponibile per la revisione.
- **Persistenza**: formato v4, lettura di v1, v2 e v3, copia conservata della versione precedente, corruzione con ripresa dal backup, versione futura bloccata senza sovrascrittura, orologio del mondo tornato indietro.

## JAR

`release/nihil-divine-order-0.2.0.jar`, 239.751 byte
SHA-256 `12a8cde8a0ac5def4f2334288e62a6d1e37ac5937ba7d0bd215160165ecd6b77`

## Limiti

### Risolti dopo il primo rapporto

| Limite | Soluzione |
| --- | --- |
| Ogni mod diversa da Fabric API negava tutte le manifestazioni | Contano solo i sistemi di protezione. Vedere README, "Other mods" |
| Un provider qualsiasi copriva anche le altre mod di protezione | Un provider vale solo per la propria mod e per quelle dichiarate |
| La fortuna di pesca richiedeva una prima pesca normale per sessione | Il punto di iniezione è controllato quando la classe viene caricata |
| Il minerale rivelato restava visibile dopo il cambio di patrono | L'indicazione finisce con il legame |
| Il file della 0.1.0 spariva dal backup al secondo salvataggio | Resta accanto al nuovo come `nihil-religion.dat.v2` |
| Contorno visto da un client, mod di protezione reale, avvio senza punto di iniezione, statistica del bottino e autosalvataggio naturale non provati | Provati in automatico a ogni push |

### Da provare a mano

- **Due client reali insieme**: il contorno di Tyche deve essere visibile a un solo giocatore, e due preghiere vicine non devono disturbarsi. Nei GameTest i giocatori sono simulati.
- **Tempi in aree molto dense** su un server vero. I limiti di lavoro per tick sono provati, i millisecondi no.
- **GOML, Cadmus e ItsOurs**: registrano un provider nella Common Protection API secondo il loro codice, ma non sono stati avviati con NDO. Vale lo stesso per FTB Chunks con FTB XMod Compat.
- **Schede grafiche reali**: i client di prova usano uno schermo virtuale.

### Che restano, per scelta o per natura

- Le aree sono chiuse per impostazione predefinita e si aprono un chunk alla volta con `/nihil influence allow`. È la regola del documento di progetto.
- Open Parties and Claims, YAWP, Factions e Leukocyte non offrono la Common Protection API. Accanto a loro le manifestazioni restano negate finché qualcuno non scrive un provider.
- Una mod di protezione che non si descrive come tale non viene riconosciuta. Va aggiunta a `protection` in `config/nihil-protection.properties`. Il log del server elenca le mod considerate generiche.
- Mondo, inventari e dati NDO sono salvati separatamente. Un arresto fra i salvataggi può farli divergere. Nessuna garanzia exactly-once.
- Un mondo salvato con la 0.2.0 non si apre con la 0.1.0, se non rimettendo il file conservato e perdendo i dati religiosi successivi.
- Aethon non ha un principio definito, come nel documento di progetto.

---

# NDO 0.1.0 — rapporto di consolidamento

## Stato iniziale

La struttura Domain, Application, Persistence, Platform e Client è stata conservata. Prima delle modifiche sono stati copiati sorgenti, configurazione, documentazione, release e verifiche in `.audit-backup/baseline/`. La build iniziale, i test e il GameTest sono passati. Il log è in `.audit-backup/baseline/build.log` e l'hash del JAR precedente in `jar-sha256.txt` nella stessa cartella.

## Correzioni

- **Persistenza** — il caricamento valida il file principale e usa il backup valido se il principale manca o è danneggiato. Se entrambi sono inutilizzabili, il caricamento fallisce. Il salvataggio successivo ripara il principale, conserva quello danneggiato con suffisso `.rejected-<UUID>` e non ruota un file invalido sul backup. La riparazione resta pendente fino al successo.
- **Networking** — validazione di azione, divinità, fede, rank, affinità e dati del villaggio. I soli comandi di rete ammessi sono apertura, adesione e abbandono. Le richieste ripetute sono limitate per giocatore. La sessione continua a verificare il thread del server.
- **UI** — testi in `en_us.json`, dati del villaggio strutturati, pagine per finestre piccole e guida scorrevole. Rimangono il tasto K, il font e la direzione artistica. Il fallback dei comandi usa componenti traducibili con testo inglese di riserva letto dalle risorse, anche per client senza le risorse NDO.
- **Salvataggi** — il mixin esistente intercetta `saveAllChunks`. Il percorso di autosalvataggio di Minecraft chiama `saveEverything`, che richiama `saveAllChunks`. Un errore non marca la sessione come salvata. Il punto di chiamata è stato controllato nel bytecode di Minecraft e la traccia è in `verification/autosave-callsite.txt`.

## File modificati

- `src/main/java/dev/nihil/divineorder/persistence/ReligionStore.java`
- `src/main/java/dev/nihil/divineorder/platform/{ReligionNetworking,ReligionSessions,ReligionInteractions,ReligionCommands}.java`
- `src/main/java/dev/nihil/divineorder/client/{NihilClient,ReligionScreen}.java`
- `src/main/resources/assets/nihil/lang/en_us.json`
- `src/test/java/dev/nihil/divineorder/ReligionTest.java`
- `src/gametest/java/dev/nihil/divineorder/platform/ReligionGameTest.java`
- `README.md`, `VERIFICATION.md`, JAR di release e risultati in `verification/`.

## File aggiunti

- `src/main/java/dev/nihil/divineorder/client/ScreenLayout.java`
- `src/main/java/dev/nihil/divineorder/platform/{ReligionText,RequestGate}.java`
- `src/test/java/dev/nihil/divineorder/{NetworkingTest,ReligionRecoveryTest}.java`
- `verification/verify-jar.py`, XML JUnit, log sintetici, checksum e schermate UI.
- `.audit-backup/` contiene la copia iniziale e i log di lavoro.

## Risultati

`compileJava`, `compileTestJava`, `test`, `runGametest` e `build` completati con successo. **15 test JUnit** superati e **1 GameTest** superato. I risultati sono in `verification/TEST-*.xml` e `verification/gametest-results.txt`.

I test di recupero verificano salvataggio iniziale, rotazione, corruzione, principale assente, coppia invalida, versione futura con checksum valido, conservazione del backup e salvataggio successivo con dati di giocatori e villaggi. I test di rete coprono validazione, round trip del payload e limite per giocatore. Il GameTest esegue comandi, preghiera, attunement, transizioni del villaggio e salvataggio completo. Un marcatore è stato recuperato in una successiva esecuzione del server.

Il client di sviluppo è stato osservato a 260×190, 480×320 e 1280×800. Sono stati provati navigazione, scorrimento della guida e aggiornamento della schermata dopo l'adesione. Le immagini sono in `verification/ui-*.png`. L'ultima modifica grafica ha aggiunto spazio tra i paragrafi.

## JAR

`release/nihil-divine-order-0.1.0.jar`  
Dimensione **57.368 byte**  
SHA-256 `1ad168a6bdaf44e00ac551cbb44caa61002aef30c750e1f399bbc26eca8cf3b4`

Il controllo ZIP, metadata, versione, mixin, classi principali e risorse è passato. Il controllo è ripetibile con `python3 verification/verify-jar.py`.

## Criteri di accettazione

1. Compilazione riuscita. Confermato.
2. JUnit superati. Confermato, 15 su 15.
3. GameTest superato. Confermato, 1 su 1.
4. Recupero backup dimostrato. Confermato con test su file reali temporanei.
5. Validazione networking. Confermata dai test di payload e del limite di richieste.
6. UI senza regressioni osservate nei percorsi provati. Confermato sul client di sviluppo.
7. Persistenza tra riavvii. Confermata dal GameTest ripetuto e dal salvataggio letto su disco.
8. JAR integro. Confermato tramite verifica ZIP e contenuti.
9. Documentazione aggiornata. Confermato.

## Limiti

Non è stato avviato un launcher di produzione con il JAR remappato. Non è stata eseguita una sessione simultanea con due client reali. Il percorso dell'autosalvataggio è stato verificato nel bytecode e il salvataggio completo nel GameTest, senza attendere un intervallo automatico reale. Il fallback è stato esercitato tramite comandi nel GameTest con un giocatore simulato, senza un client reale privo del canale. Il client locale ha segnalato una libreria Linux del narratore mancante. Nessuna regola di gioco è stata modificata.
