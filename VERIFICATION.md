# NDO 0.2.0 — rapporto di verifica

## Risultati

| Prova | Esito |
| --- | --- |
| Test JUnit | 51 su 51 |
| GameTest in sviluppo | 24 su 24 |
| GameTest dopo il riavvio dello stesso mondo | 24 su 24, dati ripristinati |
| GameTest con il JAR distribuibile su server Fabric di produzione | 24 su 24 |
| Client di produzione con il JAR distribuibile | avviato, schermata religione e Riti aperte e fotografate |
| `python3 verification/verify-jar.py` | superato |

Le prove girano in GitHub Actions a ogni push. Il riepilogo dei log è in `verification/0.2.0/ci-results.txt`, le schermate nella stessa cartella. I test JUnit e il GameTest della 0.1.0 non sono stati modificati, salvo aggiunte in `NetworkingTest`.

## Copertura

- **Manifestazioni**: ognuna delle dodici è eseguita con una preghiera reale sull'altare e ne è verificato l'effetto sul mondo. Per Ptah sono verificati consumo singolo, maturazione, scadenza, cambio di patrono e rifiuto. Per Eris zombie e husk sono provati separatamente. Per Tyche la pesca passa dal tiro di loot reale e il Mixin è osservato anche nel JAR rimappato.
- **Permessi**: area chiusa, provider che risponde DENY o UNKNOWN e provider che fallisce non cambiano nulla. Il comando di apertura richiede il livello operatore.
- **Limiti di lavoro**: folla oltre 32 entità chiusa senza scelta arbitraria, quattro ammissioni per area.
- **Stati incerti**: un errore dopo una possibile modifica viene registrato come UNCERTAIN, non viene ripetuto, non benedice e resta disponibile per la revisione.
- **Persistenza**: formato v4, lettura di v1, v2 e v3, corruzione con ripresa dal backup, versione futura bloccata senza sovrascrittura, orologio del mondo tornato indietro.

## JAR

`release/nihil-divine-order-0.2.0.jar`, 223.816 byte
SHA-256 `2f1b1fe63cd8214128da4239b0a84e97050417a66fa8e7e7313ce7efd7911ad9`

Due build separate hanno prodotto lo stesso hash.

## Limiti

- Con qualunque mod diversa da Fabric API installata, senza un provider `nihil:protection`, tutte le manifestazioni sono negate. È la regola approvata UNKNOWN uguale a DENY. Nessun provider per mod di protezione esistenti è incluso.
- La fortuna di pesca richiede una prima pesca normale in ogni sessione del server.
- Non provati: due client reali collegati insieme, contorno privato del minerale visto da un client reale, mod di protezione reali, avvio con il punto di iniezione della pesca assente, distribuzione statistica del bottino, tempi in aree molto dense e intervallo naturale di autosalvataggio.
- Mondo, inventari e dati NDO sono salvati separatamente. Un arresto fra i salvataggi può farli divergere. Nessuna garanzia exactly-once.
- Un mondo salvato con la 0.2.0 non si apre con la 0.1.0. Fare una copia prima dell'aggiornamento.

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
