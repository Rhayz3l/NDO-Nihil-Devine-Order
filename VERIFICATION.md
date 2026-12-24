# NDO 0.2.0 — rapporto di verifica

## Risultati

| Prova | Esito |
| --- | --- |
| Test JUnit | 71 su 71 |
| GameTest in sviluppo, con Common Protection API | 43 su 43 |
| GameTest dopo il riavvio dello stesso mondo | 43 su 43, dati ripristinati |
| GameTest con il JAR su server di produzione, solo NDO e Fabric API | 43 su 43 |
| GameTest con il JAR accanto a Flan 1.11.0, Common Protection API 1.0.0, Lithium 0.15.4 e FerriteCore 7.0.2 | 43 su 43 |
| GameTest con il JAR accanto a una mod non classificata con quattro mod al suo interno, senza configurazione | 43 su 43 |
| GameTest con il JAR senza il punto di iniezione della pesca | 43 su 43 |
| Client di produzione con il JAR | superato |
| Client di produzione con il JAR e Sodium 0.6.13 | superato |
| `python3 verification/verify-jar.py` | superato |

Le prove girano in GitHub Actions a ogni push. Il riepilogo dei log è in `verification/0.2.0/ci-results.txt`, le schermate nella stessa cartella. I test JUnit e il GameTest della 0.1.0 non sono stati modificati, salvo aggiunte in `NetworkingTest`. In `ModSurveyTest` la prova sulle mod che non dichiarano nulla ora si aspetta un rifiuto, perché la regola è cambiata. I server e i client di produzione usano il file distribuito di Fabric API, con i moduli al suo interno.

## Revisione di sicurezza

I primi sei difetti sono stati riprodotti dall'esecuzione 51550801331 sul commit `fb1cbdf`, che contiene solo i test nuovi. Il settimo era una regola scritta nel codice. Gli ultimi due sono stati riprodotti fuori da Minecraft con le classi vere di prima e dopo.

| Difetto | Correzione |
| --- | --- |
| Una porta di rame cambiava anche con la metà superiore protetta | Servono i permessi su entrambe le metà |
| Un provider lento veniva creduto, e poteva fermare il server a ogni posizione cercata | La risposta oltre 100 ms è rifiutata e per un minuto nessuno viene più interrogato. L'attesa già avvenuta non si può evitare. Vedere la sezione seguente |
| Un giocatore in modalità avventura cambiava blocchi. Anche per lo spettatore mancava ogni controllo | Rifiutato |
| La fortuna di pesca non ricontrollava il permesso alla cattura, fino a 10 secondi dopo | Ricontrollato alla cattura |
| Tyche rivelava un minerale senza chiedere il permesso di lettura, previsto dal progetto | Servono lettura e rivelazione |
| Il gossip dei villager cambiava anche in aree chiuse | Serve un'area aperta |
| Una mod che non dichiarava nulla era considerata innocua, e così ogni mod solo client | È sconosciuta e nega, finché non viene classificata |
| Con il file principale danneggiato, due salvataggi cancellavano l'ultima copia della 0.1.0 | La copia è conservata anche in quel caso |
| Una seconda migrazione sovrascriveva la copia della prima | La nuova copia prende un numero |

I file di partenza sono scritti dalle classi del commit `5f29732`, che dopo la correzione riaprono la copia conservata.

Le dodici manifestazioni sono state rilette nel codice dopo le correzioni, senza trovare altri difetti:

- La ricerca e l'effetto leggono solo chunk già caricati. Nessuna scansione globale: al massimo 256 letture di blocchi per ricerca e 512 per tick.
- Il permesso è chiesto di nuovo nello stesso tick dell'effetto, dopo la scelta.
- Un rifiuto o un errore chiude l'opportunità. La preghiera resta valida e nessun'altra manifestazione la sostituisce.
- Nessuna manifestazione cambia blocchi in modo temporaneo, quindi non c'è nulla da ripristinare nel mondo. Debolezza, permesso di pesca, contorno del minerale e prenotazione del composter scadono da soli.

## Provider e versioni

### Un provider può fermare il server?

1. **Thread.** I provider sono chiamati sul thread principale del server, durante la ricerca e di nuovo subito prima dell'effetto.
2. **Limite di 100 ms.** Non è un timeout. Il tempo è misurato quando la chiamata è già tornata. Serve solo a rifiutare la risposta e a non fare altre domande.
3. **Un provider che non torna mai** ferma il server per sempre. Nessuna autorizzazione viene concessa, ma il server non risponde più.
4. **Un esecutore separato non è sicuro.** Fuori dal thread del server la lettura di un blocco aspetta il thread del server. Se questo aspetta la risposta, la chiamata resta ferma fino alla scadenza. Così fa anche Lithium 0.15.4, letto nel codice. Le raccolte di Flan e della Common Protection API non sono fatte per più thread. Java inoltre non può fermare un thread che non collabora, quindi una chiamata abbandonata continuerebbe a leggere il mondo insieme al server.
5. **Soluzione.** NDO chiama solo provider controllati in quella versione: Flan 1.21.1-1.11.0, letto fino all'ultima chiamata, oppure quelli elencati dall'amministratore sotto `providers`. Gli altri non vengono né creati né chiamati, e ciò che proteggono resta negato.

Quando un provider controllato risponde comunque in ritardo, NDO rifiuta e per un minuto non interroga nessuno. Un provider diventato lento costa così un'attesa al minuto, non una a ogni preghiera.

### Fiducia per versione

ID e versione devono corrispondere esattamente. Dopo un aggiornamento la mod torna sconosciuta. Una versione illeggibile non è mai accettata. Le regole e gli esempi sono nel README, "Other mods". La regola vale anche per le mod contenute in altre mod.

## Mod annidate

### I due difetti

Sono stati riprodotti nel gioco sul codice precedente (`a14a22f`), con i soli test nuovi, dalle esecuzioni [51570572349](https://github.com/Rhayz3l/NDO/actions/runs/51570572349) e [51571110884](https://github.com/Rhayz3l/NDO/actions/runs/51571110884). Le righe sono in `verification/0.2.0/nested-reproduction.txt`. L'amministratore aveva dichiarato solo il contenitore `nihil_stranger@1.0.0`.

| Difetto | Cosa è successo | Ora |
| --- | --- | --- |
| Una libreria annidata passava per innocua se il suo `fabric.mod.json` non dichiarava codice | `nihil_stranger_library@1.0.0` contiene una classe e un servizio Java. Il servizio è stato eseguito, ma NDO la chiamava "a library that starts no code" | Sconosciuta, nega |
| Un contenitore fidato trasmetteva la fiducia a versioni mai verificate | Lithium 99.0.0 e un falso modulo di Fabric API, con ID e versione giusti, sono stati accettati. La manifestazione ha rimosso la ragnatela | Sconosciuti, negano |

### Il modello corretto

- **Ogni mod caricata è giudicata da sola**, per ID e versione. Il contenitore è mostrato, ma non decide nulla.
- **`fabric.mod.json` non è una prova** in favore di una mod. Può solo farla riconoscere come protezione.
- **Nessun provider risponde per una mod sconosciuta.** Prima un provider poteva coprirla. Ora può parlare solo per una protezione riconosciuta.
- **Due mod che rivendicano lo stesso ID**, anche attraverso `provides`, sono entrambe sconosciute e nessuna riga può cambiarlo.
- **Fabric API** è l'unica eccezione. Per i suoi 49 moduli servono insieme ID, versione, SHA-256 del file caricato, la presenza del file distribuito di Fabric API 0.116.19+1.21.1, anch'esso controllato con SHA-256, e la provenienza: il modulo deve essere tenuto da quel file. Una copia dello stesso file di un modulo tenuta da un'altra mod, o installata da sola, non è il modulo di quel Fabric API ed è sconosciuta finché l'amministratore non nomina quella versione. Un test confronta l'elenco con i file scaricati da Fabric e da Modrinth, che sono identici. Lo SHA-256 del file esterno è quello pubblicato da Fabric.
- **Una mod sotto `providers` è una protezione.** La stessa mod sotto una chiave `non-protection` rende il file non valido. Prima la riga innocua vinceva, anche se il provider non si registrava mai.
- **Il Loader non nasconde nulla.** Secondo il codice di Fabric Loader 0.20.1, un JAR annidato senza `fabric.mod.json` non viene caricato e tutti gli altri compaiono nell'elenco che NDO legge. Se più mod contengono la stessa libreria ne parte una sola copia, giudicata una volta.

### Le prove richieste

| Caso | Prova |
| --- | --- |
| 1. Contenitore fidato con libreria sconosciuta | `TrustGameTest.aTrustedModDoesNotVouchForWhatItHolds`, nel gioco. Ogni parte, tolta da sola dalla configurazione, basta a negare |
| 2. Contenitore fidato con libreria classificata | Stesso test: con tutte le righe la manifestazione avviene |
| 3. Libreria con codice eseguibile | La libreria di prova contiene `dev.nihil.stranger.Regions` |
| 4. Libreria con servizio Java | Il test avvia davvero il servizio con `ServiceLoader`, poi controlla che la libreria neghi |
| 5. Versione diversa da quella autorizzata | Stesso test, e `ModSurveyTest` |
| 6. Lithium 99 in un contenitore autorizzato | Stesso test, sul server dove Lithium 99.0.0 è annidato |
| 7. ID duplicato o in conflitto | Nel gioco: due file annidati con lo stesso ID, il Loader ne carica uno e NDO giudica quello. In `ModSurveyTest`: due mod con lo stesso ID o con `provides` in conflitto |
| 8. Moduli verificati di Fabric API | `TrustGameTest.onlyTheRealModulesOfFabricApiNeedNoLine`: 38 file sul server. Sul client tutti e 50 |
| 9. Modulo non verificato | Un falso `fabric-sound-api-v1` con ID e versione giusti nega. In sviluppo negano anche i moduli veri, perché Loom ne riscrive i file. `FabricApiTest` sostituisce il contenuto di un modulo vero. `ModSurveyTest` prova anche lo stesso file verificato tenuto da un'altra mod o installato da solo: senza provenienza da Fabric API nega |
| 10. Elenco completo nel comando di stato | `TrustGameTest.theStatusShowsEveryLoadedMod` confronta il comando con l'elenco del Loader |

### Test esistenti cambiati

Tre gruppi di test affermavano la regola difettosa. Nessuno è stato tolto senza un sostituto più severo.

- `ModSurveyTest`: due prove davano per innocue le librerie passive e le parti di un contenitore fidato. Ora si aspettano un rifiuto.
- `ProtectionGameTest`: un provider copriva anche una mod sconosciuta, e la libreria annidata non richiedeva una riga.
- `TrustGameTest`: le configurazioni accettate ora nominano ogni mod, e il controllo dello stato copre tutte le mod caricate.

### Una prova instabile sul riavvio

Le esecuzioni [51575560555](https://github.com/Rhayz3l/NDO/actions/runs/51575560555) e [51583873386](https://github.com/Rhayz3l/NDO/actions/runs/51583873386) sono fallite in `consequencesSurviveARestart`, mentre altre sullo stesso commit sono passate. Il difetto era nella prova, non nella mod.

- **Causa.** La maledizione e l'evento usati dalla prova durano 6000 tick. Il server di prova non aspetta fra un tick e l'altro, quindi il numero di tick di un'esecuzione dipende dalla macchina: ne sono stati misurati da 1825 a oltre 7600. I dati potevano scadere prima o dopo il riavvio. Un primo correttivo copriva solo il secondo caso.
- **Prova attuale.** Quando il server si ferma, la prova crea una maledizione e un evento nuovi e scrive tutte le conseguenze, con la durata che resta. Al riavvio ciò che NDO ha ripristinato deve essere identico, riga per riga. Prima erano controllati solo quattro valori.
- **Esito.** In dodici riavvii su dodici, sei con il processore sovraccarico, nulla è andato perso o cambiato. Le misure sono in `verification/0.2.0/restart-comparison.txt`.

## Copertura

- **Versioni**: per ognuna delle mod verificate, cinque versioni diverse da quella controllata sono rifiutate. Sul server reale sono provati provider non controllato, provider controllato in un'altra versione, mod dichiarata in un'altra versione e versione corretta.
- **Provider che non risponde**: un provider che aspetta fino a 20 secondi, registrato nella Common Protection API da una mod non controllata, non viene mai chiamato. Sul server senza configurazione il provider delle prove non viene nemmeno creato.
- **Provider lento**: uno che risponde ALLOW dopo 1,5 secondi ferma il server per quel tempo, viene rifiutato e non è più interrogato. Nei server di produzione è attesa anche la fine del minuto, dopo la quale torna a rispondere.
- **Comando di stato**: eseguito dalla console, mostra versione e motivo di ogni mod, il file rifiutato e la riga pronta da copiare.

- **Manifestazioni**: ognuna delle dodici è eseguita con una preghiera reale sull'altare e ne è verificato l'effetto sul mondo. Per Ptah sono verificati consumo singolo, maturazione, scadenza, cambio di patrono e rifiuto. Per Eris zombie e husk sono provati separatamente. Per Tyche la pesca passa dal tiro di loot reale.
- **Altre mod**: le mod verificate o dichiarate dall'amministratore non bloccano nulla. Una mod sconosciuta blocca tutto, anche accanto a una protezione che risponde. Una mod di protezione senza risposta blocca blocchi, creature e attrezzi. Un provider vale solo per la propria mod e per le protezioni che dichiara, mai per una mod sconosciuta. Con la Common Protection API vale per la mod di cui porta il nome e per quella che lo contiene. Risposta sconosciuta, risposta assente, risposta in ritardo, eccezione, errore di collegamento e stack esaurito negano. Con la Common Protection API sono provati terreno libero, terreno reclamato, animale reclamato, provider che fallisce e provider ritirato.
- **Flan reale**: un claim creato con il comando di Flan protegge il blocco e l'animale al suo interno, mentre la manifestazione sceglie il bersaglio vicino fuori dal claim. Eliminato il claim, il blocco torna disponibile. Senza la Common Protection API tutto è negato.
- **Mod non classificata**: un JAR che non dichiara nulla, con altre mod al suo interno, è installato davvero. Senza configurazione nega blocchi, creature e attrezzi. Smette di bloccare solo quando anche ogni mod interna ha la sua riga.
- **Classificazione**: id, nomi e descrizioni di 21 mod che non parlano di protezione del territorio e 19 che ne parlano, quasi tutte reali. Delle prime sono accettate solo le 6 verificate. File di configurazione con chiavi sconosciute o ripetute, caratteri jolly, intervalli, versioni mancanti, ID non validi, voci ripetute, una mod dichiarata insieme protezione o provider e innocua, una mod di claim nota dichiarata innocua o testo illeggibile: rifiutato per intero.
- **Momento del controllo**: un provider che autorizza solo la prima volta permette la scelta ma non l'effetto, per colture, rame, ragnatele, ametista, animali, attrezzi e minerali. Per la pesca il rifiuto è provato alla cattura.
- **Confini**: altare sull'ultimo blocco di un chunk, con bersagli dentro e fuori. Provate tutte le combinazioni di aree aperte e chiuse, la stessa area aperta in un'altra dimensione e il bordo del mondo, per blocchi e creature.
- **Client**: in un mondo reale il client riceve il contorno del minerale rivelato, lo mostra nella posizione giusta e lo toglie quando il blocco viene scavato. La prova ha scoperto che il minerale appariva nero, difetto corretto.
- **Pesca**: su 20.000 tiri per caso, con semi fissi, i tesori riconoscibili passano dal 4,15% al 5,67%. I pesi della tabella danno 4,17% e 5,89%.
- **Autosalvataggio**: il salvataggio automatico è atteso fino alla sua scadenza naturale e il file è riletto dal disco.
- **Permessi**: area chiusa, provider che risponde DENY o UNKNOWN e provider che fallisce non cambiano nulla. Il comando di apertura richiede il livello operatore.
- **Limiti di lavoro**: folla oltre 32 entità chiusa senza scelta arbitraria, quattro ammissioni per area.
- **Stati incerti**: un errore dopo una possibile modifica viene registrato come UNCERTAIN, non viene ripetuto, non benedice e resta disponibile per la revisione.
- **Persistenza**: formato v4, lettura di v1, v2 e v3, copia conservata della versione precedente anche dopo un danno o una seconda migrazione, corruzione con ripresa dal backup, versione futura bloccata senza sovrascrittura, orologio del mondo tornato indietro.

## JAR

`nihil-divine-order-0.2.0.jar`, 260.863 byte
SHA-256 `a77fa0dbd4fc462c205dd9f0fa9230cf16fbb490e127eaca9c276cee14fabebc`

È l'artifact `nihil-divine-order` dell'esecuzione indicata in `verification/0.2.0/ci-results.txt`. Il controllo del suo contenuto fa parte della build.

## Limiti

### Risolti dopo il primo rapporto

| Limite | Soluzione |
| --- | --- |
| Ogni mod diversa da Fabric API negava tutte le manifestazioni | Le mod verificate o dichiarate non contano. Vedere README, "Other mods" |
| Un provider qualsiasi copriva anche le altre mod di protezione | Un provider vale solo per la propria mod e per quelle dichiarate |
| La fortuna di pesca richiedeva una prima pesca normale per sessione | Il punto di iniezione è controllato quando la classe viene caricata |
| Il minerale rivelato restava visibile dopo il cambio di patrono | L'indicazione finisce con il legame |
| Una mod di protezione che non si descrive come tale passava per innocua | È sconosciuta e nega |
| Una mod fidata garantiva per ciò che conteneva | Ogni mod annidata è giudicata da sola |
| Il file della 0.1.0 spariva dal backup al secondo salvataggio | Resta accanto al nuovo come `nihil-religion.dat.v2` |
| Contorno visto da un client, mod di protezione reale, avvio senza punto di iniezione, statistica del bottino e autosalvataggio naturale non provati | Provati in automatico a ogni push |

### Da provare a mano

- **Due client reali insieme**: il contorno di Tyche deve essere visibile a un solo giocatore, e due preghiere vicine non devono disturbarsi. Nei GameTest i giocatori sono simulati.
- **Tempi in aree molto dense** su un server vero. I limiti di lavoro per tick sono provati, i millisecondi no.
- **GOML, Cadmus e ItsOurs**: registrano un provider nella Common Protection API secondo il loro codice, ma non sono stati avviati con NDO. Vale lo stesso per FTB Chunks con FTB XMod Compat.
- **AntiXray**: classificata dal codice sorgente, provata solo con una simulazione.
- **Un provider controllato che non torna mai**: il server resta fermo. È dedotto dal codice e non provato, perché bloccherebbe la prova stessa.
- **Arresto forzato fra il salvataggio NDO e quello del mondo**: il comportamento è dedotto dall'ordine dei salvataggi nel codice, non provato.
- **Schede grafiche reali**: i client di prova usano uno schermo virtuale.

### Che restano, per scelta o per natura

- Le aree sono chiuse per impostazione predefinita e si aprono un chunk alla volta con `/nihil influence allow`. È la regola del documento di progetto.
- Open Parties and Claims, YAWP, Factions e Leukocyte non offrono la Common Protection API. Accanto a loro le manifestazioni restano negate finché qualcuno non scrive un provider.
- Ogni mod fuori dall'elenco verificato richiede una riga di configurazione, anche nel mondo locale e anche per le mod solo client. È il prezzo di UNKNOWN = DENY.
- NDO non può interrompere un provider. Chi ne elenca uno sotto `providers` garantisce che risponda senza aspettare. Se sbaglia, il server può fermarsi.
- Flan consulta un proprio evento, a cui altre mod possono collegarsi. Il loro codice gira allora dentro la risposta di Flan. Quelle mod devono comunque essere classificate.
- La fiducia riguarda ID e versione dichiarati, non il contenuto del file. Un JAR modificato con la stessa versione passa per quello controllato. Solo per Fabric API è controllato anche il contenuto.
- NDO giudica le mod che il Loader conosce. Una libreria copiata direttamente fra le classi di una mod non è una mod a sé: fa parte di quella mod, e chi la dichiara innocua risponde anche per lei.
- Se un'altra mod contiene la stessa identica copia di un modulo di Fabric API, il Loader può indicare quella come contenitore. Il modulo allora nega finché non ha una riga. È un rifiuto in più, mai un permesso in più.
- Una mod con librerie interne richiede una riga per ognuna. Una versione di Fabric API diversa da quella verificata ne richiede circa quaranta sul server e cinquanta sul client.
- Un amministratore che dichiara innocua una mod di protezione sconosciuta a NDO la disattiva per NDO. Se la mod si descrive come protezione, serve una chiave apposita.
- Ogni aggiornamento di una mod dichiarata richiede di aggiornare la riga e riavviare.
- NDO vede le mod, non i datapack.
- Rimuovere una ragnatela o cambiare un blocco ha le normali conseguenze di Minecraft sui vicini, come la sabbia che cade, senza chiedere altri permessi.
- Benedizioni, maledizioni ed eventi agiscono solo sui giocatori e non dipendono dalle aree aperte.
- Mondo, inventari e dati NDO sono salvati separatamente. Un arresto fra i salvataggi può farli divergere. Nessuna garanzia exactly-once.
- Un mondo salvato con la 0.2.0 non si apre con la 0.1.0, se non rimettendo il file conservato e perdendo i dati religiosi successivi.
- La definizione del principio di Aethon è in attesa dell'autore. Le manifestazioni implementate restano invariate.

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
