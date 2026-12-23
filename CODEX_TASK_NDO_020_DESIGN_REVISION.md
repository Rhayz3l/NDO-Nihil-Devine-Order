# CODEX TASK — NDO 0.2.0 DESIGN REVISION

## Obiettivo

Revisionare esclusivamente il documento:
NDO_020_DIVINE_INFLUENCE_DESIGN.md

Preparare il design definitivo di NDO 0.2.0 — Divine Influence & Manifestation.

NON implementare codice.

## Vincolo fondamentale

La release 0.2.0 deve contenere 12 manifestazioni:
- 6 manifestazioni ambientali, una per divinità.
- 6 manifestazioni su entità, una per divinità.

Ogni manifestazione deve produrre una conseguenza concreta e osservabile nel gameplay.

Le manifestazioni problematiche o rinviate nel design precedente devono essere sostituite con alternative più semplici, non eliminate.

## Decisioni già approvate

1. Ptah — compostaggio assistito:
   includibile solo dopo verifica tecnica del comportamento vanilla e delle autorizzazioni.

2. Tyche — occasione mineraria:
   rivelazione privata al giocatore, senza modificare blocchi e senza divulgare informazioni agli altri giocatori.

3. Fallimento:
   la preghiera resta valida anche se la manifestazione fallisce.
   Nessun rimborso automatico.

4. Autorità:
   server authoritative.

5. Tempo:
   utilizzare il game tick del mondo, non il tempo reale.

6. Persistenza:
   estendere ReligionStore mantenendo compatibilità con i salvataggi 0.1.0.
   Le nuove registrazioni devono essere inizializzate vuote durante la migrazione.
   Non sovrascrivere salvataggi validi in caso di formato sconosciuto o errore di migrazione.

7. Manifestazioni:
   identificatori stabili e namespaced.
   Operazioni idempotenti.
   Nessun chunk forcing, nessuna scansione globale e nessun lavoro non limitato.

8. Blocchi:
   modifiche permanenti soltanto in aree autorizzate.
   Modifiche temporanee soltanto quando il ripristino è dimostrabilmente sicuro.
   Non ripristinare sopra modifiche successive effettuate da giocatori o altre meccaniche.

9. Entità:
   non sovrascrivere arbitrariamente AI, target di combattimento, percorsi, memorie o effetti applicati da altre fonti.

10. Nessuno spawn di mob è richiesto per la 0.2.0.

11. Ptah compostaggio resta condizionato alla verifica tecnica.
    Non dichiararlo garantito se le API vanilla non consentono di rispettare il contratto previsto.

## Manifestazioni da rivalutare

Il catalogo precedente comprende:

ELOAH
- Crescita delle colture.
- Cura degli animali.

PTAH
- Compostaggio assistito.
- Abitante verso postazione di lavoro.

TET
- Passaggio del rame.
- Bivio locale di un animale.

TYCHE
- Occasione mineraria.
- Attrazione di un animale verso una risorsa.

ERIS
- Terreno di intralcio con ragnatela temporanea.
- Attrito tra mob ostili.

AETHON
- Luce anomala temporanea.
- Caduta rallentata.

Le seguenti idee erano state considerate problematiche o da rinviare:
- Navigazione dei villager.
- Bivio animale.
- Attrazione verso ItemEntity.
- Ragnatela temporanea.
- Blocco luce temporaneo.
- Effetti sui mob che possano interferire con effetti di altre fonti.

Non conservarle obbligatoriamente. Proporre alternative concrete, semplici e verificabili.

## Requisiti per ogni manifestazione

Descrivere:

1. Divinità e identificatore stabile.
2. Categoria: ambientale o entità.
3. Effetto effettivo sul gameplay.
4. Condizioni di attivazione.
5. Raggio e limiti spaziali.
6. Costo e risorse coinvolte, se presenti.
7. Durata e comportamento alla scadenza.
8. Autorizzazioni e protezioni.
9. API Minecraft 1.21.1 pertinenti.
10. Rischi di compatibilità con altre mod.
11. Persistenza e comportamento dopo il riavvio.
12. Idempotenza e gestione dei fallimenti.
13. Test necessari.
14. Valutazione di fattibilità: alta, media o bassa.

Le alternative devono essere proporzionate alla release 0.2.0.
Preferire interventi locali, deterministici, economici e con effetti chiaramente verificabili.

## Verifiche tecniche

Verificare le API rispetto alla versione effettiva del progetto:
Minecraft 1.21.1, Fabric, Java 21.

Non inventare metodi, firme o garanzie di comportamento.
Distinguere chiaramente:
- API verificata;
- comportamento dedotto;
- comportamento da testare in ambiente Minecraft;
- compatibilità non garantita.

Non confondere la presenza di un metodo con la garanzia che il suo comportamento sia sicuro in presenza di altre mod.

## Architettura

Conservare la separazione:
- Domain: regole e stato indipendenti da Minecraft.
- Application: coordinamento e validazione.
- Platform: esecuzione concreta su Minecraft/Fabric.

La logica di dominio non deve dipendere da classi Minecraft.

Mantenere:
- budget per operazioni;
- query spaziali locali;
- esecuzione sul server thread;
- nessun caricamento forzato di chunk;
- gestione esplicita degli esiti incerti;
- protezione dei dati sconosciuti;
- persistenza coerente e migrazione esplicita.

## Output richiesto

Aggiornare il documento esistente, senza creare un secondo design concorrente.

Il documento finale deve contenere:
- catalogo definitivo delle 12 manifestazioni;
- architettura aggiornata;
- lifecycle e gestione degli esiti;
- persistenza e migrazione;
- protezioni;
- limiti e budget;
- strategia di test;
- criteri di accettazione;
- decisioni ancora aperte, chiaramente elencate.

Aggiungere una sezione finale con:
- modifiche effettuate;
- manifestazioni sostituite e motivazioni;
- problemi tecnici ancora irrisolti;
- decisioni che richiedono approvazione umana.

## Divieti

NON modificare:
- file Java;
- file Kotlin;
- build.gradle o settings.gradle;
- gradle.properties;
- fabric.mod.json;
- configurazioni;
- test;
- JAR;
- release 0.1.0.

NON eseguire build o test.
NON iniziare l'implementazione.
NON cancellare documenti preesistenti.

Prima di concludere, verificare che l'unica modifica sia quella al documento di design.
