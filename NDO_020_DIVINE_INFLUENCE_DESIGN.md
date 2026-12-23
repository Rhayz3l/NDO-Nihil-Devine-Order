# NDO 0.2.0 — Divine Influence & Manifestation

**IN ATTESA DI APPROVAZIONE UMANA**

Quinta revisione proposta per NDO 0.2.0. Baseline 0.1.0, Minecraft 1.21.1, Fabric, Java 21, mapping ufficiali Mojang. Il catalogo contiene sei manifestazioni ambientali e sei su entità. Le valutazioni di fattibilità restano condizionate alle verifiche indicate. Questa revisione comprende lettura dei sorgenti e ispezione statica di firme e bytecode. Nessuna build, test o GameTest eseguiti.

## 1. Architettura e responsabilità

- Domain Java puro conserva definizioni, identificatori, origine, causa, bersaglio, intensità, tempi e transizioni valide. Nessuna dipendenza da Minecraft o Fabric.
- Application coordina le opportunità, la selezione, i cooldown e gli esiti. Usa ReligionService senza alterare i contratti di Religion.Player e VillageFaith.
- Platform riceve eventi server, verifica mondo e permessi, risolve bersagli in chunk caricati ed esegue sul thread server. Solo Platform conosce Minecraft e Fabric.
- Persistence estende ReligionStore con snapshot versionato. UI e rete ricevono solo viste autorizzate.

~~~text
evento server -> ReligionService -> preghiera riuscita
                                      |
                                      v
Application: opportunità -> selezione -> tentativo -> esito
                              |              |
                         Domain puro    Platform -> mondo
                              |
                     Persistence: ReligionStore
~~~

ReligionInteractions usa già server.overworld().getGameTime(). ReligionCommands cambia l'affiliazione tramite ReligionService. Il nuovo coordinatore osserva solo transizioni riuscite. Una preghiera valida resta valida se la manifestazione fallisce, senza rimborso automatico.

## 2. Contratti e lifecycle

Le firme sono illustrative, senza classi implementate.

~~~text
openOpportunity(prayerEvent, prayerContext, religiousState, gameTick) -> Opportunity
prevalidate(opportunity, context, budget) -> Candidates | Unavailable
select(opportunity, candidates, history) -> Selection | NoCandidate
claim(selection, matchingEvent) -> Attempt | Rejected
execute(attempt, authorizedContext) -> ExecutionResult
record(attemptId, result, gameTick) -> Transition
~~~

La Platform acquisisce InteractionHand dal UseBlockCallback e passa all'Application un contesto immutabile con MAIN oppure OFF. ReligionService.pray(UUID, tick) resta invariato. Il callback attuale avvia la preghiera sull'altare con il frammento di ametista e gestisce anche la campana. Non gestisce il composter. Il supporto alle offerte richiede un'estensione esplicita degli eventi server. Senza mano identificabile la riparazione Ptah non è eleggibile.

Una preghiera è una transizione religiosa già conclusa. L'opportunità è la possibilità di una sola manifestazione. La selezione fissa categoria, tipo, bersaglio e trigger. Il tentativo inizia quando il server acquisisce in modo esclusivo l'evento corrispondente. L'esecuzione modifica il mondo o concede un'autorizzazione temporanea. L'esito descrive ciò che è stato osservato.

~~~text
OPEN -> SELECTED -> CLAIMED -> RUNNING -> APPLIED
  |         |          |          +--> REJECTED / PARTIAL / UNCERTAIN
  |         +--> EXPIRED / CANCELLED
  +--> NO_CANDIDATE / CANCELLED
~~~

Solo SELECTED può essere acquisito. CLAIMED impedisce la seconda acquisizione anche se callback della mano o eventi ripetuti arrivano nello stesso tick. Un bersaglio invalidato prima della modifica chiude il tentativo come REJECTED. Dopo CLAIMED non si torna a OPEN. PARTIAL e UNCERTAIN sono terminali per l'esecuzione. Nessun fallback dopo selezione, fallimento o esito incerto. Un evento non corrispondente non acquisisce nulla.

Per azioni immediate SELECTED e CLAIMED avvengono nello stesso evento di preghiera. Per Ptah il compostaggio può essere selezionato come azione in attesa di offerta esplicita, come precisato nella sezione 5. Per la pesca la concessione del permesso è l'effetto della manifestazione. Il suo successivo consumo non è una seconda manifestazione.

## 3. Identità delle opportunità

- Il server genera un UUID per ogni preghiera riuscita e un ID di intento derivato dall'UUID e dall'ID stabile del tipo. Nessun ID fornito dal client è autoritativo. Un nuovo evento di preghiera valido genera una nuova opportunità.
- Il record di sessione lega UUID del giocatore, divinità al successo, dimensione, tick iniziale, scadenza, categoria selezionata e stato. Le transizioni sono serializzate sul thread server.
- Conservare solo record attivi e dedup necessari entro il limite della sezione 7. Un record terminale non è acquisibile. Dopo la sua rimozione, l'assenza del record nega l'offerta. Nessuna callback può creare un record da un'offerta. Un evento di offerta risolve il record esistente per giocatore e verifica tipo, dimensione e posizione. Non crea opportunità. Eventi duplicati trovano uno stato terminale o nessun record.
- Logout, cambio affiliazione o dimensione, scadenza e stop invalidano le opportunità in attesa e i permessi di pesca. La rivalidazione avviene anche al momento dell'uso. Non ricrearli da lastPrayer al login o al riavvio.
- Il contesto volatile è necessario per collegare l'offerta Ptah alla preghiera precisa. Evita autorizzazioni obsolete dopo riavvio e riduce dati persistenti. Può perdere un'offerta non ancora eseguita dopo un arresto. Lo storico di selezione e le finestre di area seguono il checkpoint ordinario. La loro perdita recente è un rischio esplicito.

## 4. Catalogo delle dodici manifestazioni

Tutti i valori numerici sono proposte da approvare. Ogni azione eredita i contratti delle sezioni 2, 5 e 6. La preghiera mantiene gli effetti 0.1.0. Nessuna modifica aggiuntiva senza permesso. I test elencati sono futuri.

### Evidenze tecniche e limiti

Il build.gradle usa officialMojangMappings() per Minecraft 1.21.1. Le firme e i percorsi indicati derivano da lettura con javap del JAR common locale. Per alcuni percorsi è stato letto il bytecode. Le firme non provano il comportamento in gioco. Riferimenti a Minecraft 1.21.1

- [Mappings 1.21.1](https://mappings.dev/1.21.1/)
- [FishingHook](https://mappings.dev/1.21.1/net/minecraft/world/entity/projectile/FishingHook.html)
- [ComposterBlock](https://mappings.dev/1.21.1/net/minecraft/world/level/block/ComposterBlock.html)
- [ItemStack](https://mappings.dev/1.21.1/net/minecraft/world/item/ItemStack.html)
- [Entity](https://mappings.dev/1.21.1/net/minecraft/world/entity/Entity.html)
- [MobEffects](https://mappings.dev/1.21.1/net/minecraft/world/effect/MobEffects.html)


- insertItem verifica livello e COMPOSTABLES, chiama addItem e riduce lo stack. addItem è probabilistico e programma il tick al livello 7. Non garantisce il bonus Ptah.
- shouldRestock modifica contatori e restock modifica domanda e utilizzi. Non usarli per la prevalidazione. Il restock resta escluso.
- FishingHook.retrieve(ItemStack) ha descrittore (Lnet/minecraft/world/item/ItemStack;)I. Nel bytecode locale letto compare una invocazione di LootParams.Builder.withLuck(float) nel metodo, prima della costruzione del contesto FISHING.
- Mob.doHurtTarget legge Attributes.ATTACK_DAMAGE e WEAKNESS modifica tale attributo. Deduciamo una riduzione del contributo in mischia per i tipi ammessi. Danno effettivo, effetti aggiuntivi e modifiche di altre mod richiedono prove.
- BuddingAmethystBlock.randomTick conserva FACING e WATERLOGGED nel successore. ItemStack.setDamageValue limita il danno. Sincronizzazione e protezioni restano da provare.

### Mixin della pesca

Il target candidato di ModifyArg è `Lnet/minecraft/world/level/storage/loot/LootParams$Builder;withLuck(F)Lnet/minecraft/world/level/storage/loot/LootParams$Builder;`, argomento 0, dentro `retrieve(Lnet/minecraft/world/item/ItemStack;)I`. La lettura statica del bytecode locale mostra una sola invocazione corrispondente. Non dimostra unicità nel JAR remappato distribuito o dopo trasformazioni di altre mod.

La configurazione principale effettiva nihil.mixins.json è required=true, package dev.nihil.divineorder.mixin, JAVA_21, contiene solo ServerSaveMixin e defaultRequire=1. fabric.mod.json la registra. Un nuovo injector senza override potrebbe impedire l'avvio se non trova il target. Si propone un injector con require=0 e allow=1. expect=1 è un controllo di debug, non una garanzia di produzione. Le proprietà sono presenti nell'annotazione ModifyArg del JAR Mixin locale. require=0 da solo non prova l'aggancio. Un conteggio superiore al massimo o un errore di trasformazione può comunque impedire l'avvio con una configurazione required. Prima di abilitare la voce verificare il JAR remappato e l'avvio in assenza del target. Si propone una configurazione Mixin separata con required=false per isolare il rischio, preservando la configurazione principale e ServerSaveMixin. Un injection point assente con require=0 può lasciare il bonus inattivo, mentre errori di trasformazione possono ancora impedire l'avvio. Se il Mixin non viene applicato non arriva alcun segnale valido e il bonus resta disabilitato. Se il contesto dell'amo manca, restituire il valore originale senza consumare il permesso. Questa modifica futura alla configurazione richiede approvazione. La strategia di rilevamento e la configurazione effettiva dovranno essere verificate in una futura implementazione.

Per una modalità fail-closed si propone che il gestore segnali al server l'avvenuta invocazione effettiva del punto. Finché non è stata osservata una chiamata valida nella sessione, la voce resta disabilitata. Una prima pesca normale può quindi essere necessaria. Questa osservazione non prova compatibilità con ogni altra mod. Il gestore deve preservare il valore originale salvo bonus autorizzato per quello stesso amo, giocatore e dimensione. Consumare il permesso prima di restituire il valore modificato, una sola volta. Il segnale valido deve provenire dall'invocazione server verificata di FishingHook.retrieve con amo, proprietario e dimensione corrispondenti. Solo allora la voce può essere abilitata nella sessione. Se il contesto non genera loot, non si consuma. Altre trasformazioni possono cambiare ordine o valore, eliminare il punto o causare conflitti. Verificare remapping, unicità, avvio senza aggancio, compatibilità e consumo in ambiente reale prima di abilitare la voce. In assenza di prova lasciarla disabilitata. Nessun fallback a Luck globale.

### Manifestazioni

Tutti i valori numerici sono proposte da approvare. Ogni azione eredita i seguenti vincoli. Il server controlla attore, bersaglio, area, cooldown e protezioni. La preghiera segue gli effetti e il cooldown della 0.1.0. Non è previsto un costo aggiuntivo salvo indicazioni esplicite. Un tentativo fallito o incerto chiude l'opportunità senza rimborso o seconda azione. Ogni azione registra ID ed esito. Nessuna modifica permanente viene ripristinata automaticamente.

### Eloah — Life

#### Crescita delle colture

- ID `nihil:eloah_crop_growth`, ambientale, fattibilità alta.
- Effetto: avanza di un'età una coltura vanilla immatura con luce e terreno idonei. Raggio 4 blocchi, una coltura da lista ammessa. Permanente, nessun costo aggiuntivo.
- Autorizzazione: area coltivata abilitata. Ricontrollare stato e sopravvivenza prima della scrittura.
- API verificata: CropBlock.getAge, getMaxAge, getStateForAge, BlockState.canSurvive, Level.setBlock. Deduzione: un passo è possibile per le colture ammesse. Da provare luce, vicini e protezioni.
- Persistenza e rischi: blocco vanilla ed esito NDO, nessuna ricrescita su retry. Possibili modifiche di altre mod ai raccolti.
- Test: età massima, luce insufficiente, area negata, passo singolo, retry e reload.

#### Ristoro degli animali

- ID `nihil:eloah_animal_restoration`, entità, fattibilità alta.
- Effetto: cura fino a 2 punti salute un animale passivo ferito, vivo e non invulnerabile. Raggio 6 blocchi, un bersaglio, immediato, nessun costo aggiuntivo.
- Autorizzazione: tipi ammessi e permessi sugli animali di altri giocatori.
- API verificata: LivingEntity.heal, getHealth, getMaxHealth. Deduzione: salute limitata al massimo. Da provare eventi di cura e mod che li alterano.
- Persistenza e rischi: salute vanilla ed esito NDO, nessuna nuova cura al caricamento.
- Test: animale sano o ferito, limite salute, permesso negato, duplicato e isolamento.

### Ptah — Work

#### Compostaggio assistito

- ID `nihil:ptah_assisted_compost`, ambientale, fattibilità media e condizionata.
- Effetto: un'offerta esplicita a un composter autorizzato avanza di un livello per un oggetto compostabile. Richiede una recente preghiera a Ptah secondo la sezione 5. Raggio 4 blocchi, livello inferiore a 7. Consuma un oggetto secondo modalità di gioco. Il livello 7 matura secondo il ciclo vanilla.
- Autorizzazione: acquisire una sola interazione server dopo i controlli di protezione. Nessuna doppia gestione dell'uso vanilla o dell'altra mano.
- API verificata: ComposterBlock.COMPOSTABLES, LEVEL, insertItem, Level.setBlock e scheduleTick. Deduzione: insertItem è probabilistico e consuma lo stack, quindi non garantisce il bonus. Un percorso assistito deve rispettare evento di gioco, maturazione e consumo singolo. Da provare con callback Fabric e protezioni.
- Persistenza e rischi: blocco e inventario vanilla, esito NDO. In caso di consumo incerto non ripetere. Se non è possibile acquisire il percorso in sicurezza, lasciare l'uso vanilla e bloccare il bonus.
- Test: oggetto valido o invalido, livello 6 verso 7, maturazione, pieno, permesso negato, modalità creativa e consumo singolo.

#### Riparazione dello strumento

- ID `nihil:ptah_tool_repair`, entità, fattibilità media, alternativa proposta al restock.
- Effetto: durante una preghiera valida ripristina fino a 2 punti di durabilità del piccone di ferro danneggiato tenuto dal richiedente nella mano opposta a quella della preghiera. Un solo stack, effetto immediato. Nessun materiale aggiuntivo.
- Autorizzazione: solo oggetto proprio in mano, valido, danneggiabile, non incantato e con componenti vanilla riconosciuti. Ricontrollare mano opposta e snapshot dello stack sul server. Nessun accesso a inventari altrui.
- API verificata: LivingEntity.getItemInHand, ItemStack.isDamageableItem, isDamaged, getDamageValue, getMaxDamage, setDamageValue, isEnchanted. Deduzione: ridurre il danno senza cambiare gli altri componenti. Da provare sincronizzazione e mod degli oggetti.
- Persistenza e rischi: stack vanilla ed esito NDO, nessuna riparazione al reload. Possibile abuso economico, limitato dal costo di preghiera e cooldown. Se componenti o proprietà non sono verificabili, saltare.
- Test: mano principale e secondaria, mano assente o ambigua, stack sostituito o cambiato, mano errata, stack sano, incantato o personalizzato, limite zero, sincronizzazione inventario, duplicato e reload.

Il restock è escluso dal catalogo proposto. Anche se shouldRestock restituisse vero, può aggiornare contatori e restock modifica domanda e utilizzi. Non si propone di alterare il calendario o l'AI dei villager. L'alternativa richiede approvazione umana.

### Tet — Destiny

#### Passaggio del rame

- ID `nihil:tet_copper_transition`, ambientale, fattibilità alta.
- Effetto: un blocco di rame avanza di uno stadio di ossidazione. Raggio 4 blocchi, un successore valido, costo solo preghiera. Permanente.
- Autorizzazione: area abilitata, escludere rame cerato e stati sconosciuti. Ricontrollare lo stato prima della scrittura.
- API verificata: WeatheringCopper.getNext sullo stato dell'istanza appropriata, Level.setBlock. Deduzione: il successore è opzionale. Da provare conservazione delle proprietà e aggiornamenti.
- Persistenza e rischi: blocco vanilla, esito NDO, nessun secondo passaggio su esito incerto. Rischi estetici e mod di ossidazione.
- Test: successore assente, proprietà conservate, permesso negato, stato cambiato e retry.

#### Ultimo respiro

- ID `nihil:tet_last_breath`, entità, fattibilità media.
- Effetto: un mob terrestre immerso con aria bassa ma positiva recupera fino a 40 tick di aria, senza superare il massimo. Raggio 6 blocchi, un mob da lista fisiologica validata, immediato.
- Autorizzazione: escludere giocatori, acquatici e tipi non validati. Verificare area e immersione effettiva.
- API verificata: Entity.getAirSupply, getMaxAirSupply, setAirSupply, isEyeInFluid. Deduzione: il valore può essere aumentato con limite. Da provare relazione con il ciclo di annegamento vanilla.
- Persistenza e rischi: aria vanilla ed esito NDO, nessuna riapplicazione. Mod di fisiologia possono cambiare la semantica.
- Test: immersione, soglia, massimo, tipo escluso, duplicato e reload.

### Tyche — Fortune

#### Occasione mineraria

- ID `nihil:tyche_ore_opportunity`, ambientale, fattibilità alta con politica di rivelazione abilitata.
- Effetto: rivela al solo richiedente un minerale realmente presente. Campionamento locale nella sfera di raggio 5 blocchi, massimo un risultato e 256 letture esplicite. Indicazione privata per 300 tick, nessuna modifica o costo aggiuntivo.
- Autorizzazione: consenso server alla rivelazione e politica anti-xray compatibile. Se non autorizzato, nessuna ricerca. Algoritmo nella sezione 6.
- API verificata: Level.getBlockState e hasChunkAt. Deduzione: lettura locale dei blocchi già caricati. Da provare con protezioni e anti-xray.
- Persistenza e rischi: coordinate custodite solo sul server per deduplicazione a breve termine. Nessuna nuova ricerca al reload. La rivelazione è informazione sensibile.
- Test: geometria, budget, risultati multipli, chunk assenti, due client e permessi negati.

#### Fortuna di pesca circoscritta

- ID `nihil:tyche_fishing_luck`, entità, fattibilità media e condizionata.
- Effetto: una preghiera durante una pesca attiva concede all'amo del richiedente un bonus di fortuna pari a 1 per un solo calcolo del loot di pesca entro 200 tick. Raggio 0. Nessun oggetto creato da NDO, nessun attributo o effetto Luck globale. Il loot resta quello della pesca vanilla.
- Autorizzazione: solo amo attuale del richiedente, identificato per UUID, stesso server e dimensione. Non modificare altri contesti di loot. Nessun costo oltre alla preghiera.
- API verificata: Player.fishing, FishingHook.getPlayerOwner e retrieve, LootParams.Builder.withLuck(float). Il bytecode di retrieve passa la fortuna calcolata a withLuck. Proposta Platform da validare con Mixin già presente nel progetto, limitato all'argomento di quella chiamata in retrieve. Sommare 1 al valore originale solo per l'amo autorizzato. Il target candidato per ModifyArg è `Lnet/minecraft/world/level/storage/loot/LootParams$Builder;withLuck(F)Lnet/minecraft/world/level/storage/loot/LootParams$Builder;` dentro FishingHook.retrieve. Verificare che il punto sia unico nel bytecode remappato e che il riferimento all'amo corrente sia accessibile dal mixin. Nessun hook Fabric equivalente è dato per disponibile.
- Deduzione: il valore influenza solo quel contesto di pesca. Da provare remapping, unicità del punto di iniezione, compatibilità con altre mod e reale variazione statistica. Un amo senza tiro di loot non consuma il bonus. Consumare il bonus al primo uso del contesto, prima di restituire l'argomento modificato. Un errore successivo non lo riattiva.
- Persistenza e rischi: permesso di pesca temporaneo in memoria, al massimo uno per giocatore e amo. Scade per tick, cambio dimensione, perdita dell'amo, logout o stop. Non viene ricreato al riavvio. Lo storico di selezione e le finestre di area seguono il salvataggio normale. Se il punto di iniezione non è verificabile, disabilitare questa voce e richiedere un'alternativa approvata. Non usare Luck globale come ripiego.
- Test: pesca attiva o assente, stesso o altro amo, scadenza, singolo consumo, altre tabelle invariate, due giocatori, riavvio e collisioni Mixin.

### Eris — Conflict

#### Apertura della trama

- ID `nihil:eris_web_clearing`, ambientale, fattibilità alta con consenso.
- Effetto: rimuove una ragnatela esistente, liberando un passaggio. Raggio 4 blocchi, un COBWEB, permanente senza drop e senza costo aggiuntivo.
- Autorizzazione: area esplicitamente abilitata, stato e permesso ricontrollati. Nessuna creazione di ostacoli temporanei.
- API verificata: Blocks.COBWEB e Level.removeBlock. Deduzione: rimozione locale. Il parametro di movimento non regola drop o permessi. Da provare aggiornamenti e assenza di drop.
- Persistenza e rischi: blocco vanilla ed esito NDO. Non rimuovere una ragnatela nuova comparsa dopo l'evento. Altre mod possono reagire agli aggiornamenti.
- Test: ragnatela presente o assente, area negata, drop, modifica successiva e reload.

#### Tregua dell'ostile

- ID `nihil:eris_hostile_weakness`, entità, fattibilità media e condizionata.
- Effetto: un ostile coinvolto nel conflitto con il richiedente riceve Weakness I per 60 tick. Riduzione del contributo di attacco in mischia per i tipi validati. Raggio 6 blocchi, un mob, nessun impulso o cambio bersaglio.
- Whitelist proposta: esclusivamente EntityType.ZOMBIE ed EntityType.HUSK esatti, non sottoclassi o varianti. Escludere boss, immunità, invulnerabilità, effetti Weakness o Strength preesistenti e bersagli diversi dal richiedente. Verificare canBeAffected prima di addEffect.
- Autorizzazione: area e interazione consentite. Non rimuovere o estendere effetti di altre fonti. Se un'altra fonte interviene, lasciare a Minecraft la gestione vanilla senza pulizia NDO.
- API verificata: Mob.getTarget, LivingEntity.hasEffect, canBeAffected, addEffect, MobEffects.WEAKNESS, MobEffectInstance, Attributes.ATTACK_DAMAGE. Deduzione: il modificatore vanilla agisce sull'attributo letto dal percorso di attacco. Non riduce ogni fonte di danno, inclusi effetti aggiuntivi o modifiche di mod. Da provare separatamente per zombie e husk.
- Persistenza e rischi: effetto vanilla con scadenza naturale, esito NDO senza riapplicazione. Equipaggiamento, difficoltà e mod possono alterare il risultato. Escludere tipi che non superano le prove.
- Test: ciascun tipo contro il richiedente, danno in mischia controllato, effetti aggiuntivi separati, immunità, effetto già presente, bersaglio diverso, scadenza e reload.

### Aethon — Unknown

#### Cristallizzazione anomala

- ID `nihil:aethon_crystal_transition`, ambientale, fattibilità media.
- Effetto: un piccolo germoglio di ametista asciutto avanza a germoglio medio, ancora attaccato a un blocco di ametista in crescita. Raggio 4 blocchi, un germoglio, permanente, nessun costo aggiuntivo. Sostituisce lo spegnimento ambientale.
- Autorizzazione: area geode esplicitamente abilitata. Verificare orientamento, supporto BUDDING_AMETHYST nella posizione opposta a FACING e assenza di fluidi. Non creare blocchi in aria o sostituire altri materiali.
- API verificata: Blocks.SMALL_AMETHYST_BUD, MEDIUM_AMETHYST_BUD, BUDDING_AMETHYST, AmethystClusterBlock.FACING e WATERLOGGED, Level.setBlock. Deduzione dal randomTick vanilla: conservare orientamento e proprietà idonee nel successore. Da provare supporto e aggiornamenti.
- Persistenza e rischi: blocco vanilla ed esito NDO, nessuna nuova crescita su retry. Rischi di modifiche estetiche e interazioni con mod di crescita.
- Test: germoglio sostenuto o no, orientamento, stato bagnato escluso, area negata, passo singolo e reload.

#### Accensione interrotta

- ID `nihil:aethon_fire_release`, entità, fattibilità alta con filtri.
- Effetto: spegne un mob che brucia, interrompendo il danno da fiamma residua. Raggio 6 blocchi, un mob vivo non immune al fuoco, immediato. Escludere lava e contatto attuale con fuoco per evitare riaccensione immediata.
- Autorizzazione: lista di tipi ammessi, area consentita, nessun giocatore. Nessun costo aggiuntivo.
- API verificata: Entity.isOnFire, clearFire, isInLava. Deduzione: azzerare il fuoco residuo può interrompere il danno da combustione. Da provare immunità, riaccensione e mod.
- Persistenza e rischi: stato vanilla ed esito NDO, nessuna modifica al reload. Altre fonti possono riaccendere il mob. Nessuna protezione futura dal fuoco.
- Test: mob in fiamme o sano, lava, blocco di fuoco, danno interrotto, riaccensione, duplicato e reload.

Aethon conserva principio sconosciuto. Le due azioni hanno conseguenze diverse, crescita di un cristallo e interruzione della combustione. Nessuna nuova dottrina canonica.


## 5. Selezione contestuale

Proposta da approvare. La scelta automatica usa l'ultima categoria selezionata per coppia giocatore-divinità. Se entrambe sono eleggibili preferisce l'altra categoria, inizialmente ambiente. Se una sola è eleggibile usa quella. Se nessuna è eleggibile chiude senza effetto. Un errore di accesso, permesso sconosciuto o overflow chiude senza effetto. Fra bersagli validi ordinare per distanza quadratica e poi posizione o UUID. Aggiornare lo storico alla selezione, anche in caso di fallimento, per evitare incentivi al retry. Alla selezione registrare lo storico e l'ammissione nel limite di area. Non introdurre un secondo cooldown per giocatore. Consentire al massimo una opportunità selezionata e ancora aperta per giocatore e divinità. Una nuova preghiera non riapre un record precedente.

Per Ptah esiste una sola opportunità per giocatore e divinità. Dopo una preghiera riuscita si valutano entrambe le categorie. La riparazione esamina esclusivamente la mano opposta a quella identificata dalla Platform. Il compostaggio richiede un composter autorizzato entro 4 blocchi e almeno un oggetto compostabile nei nove slot della barra rapida, letti senza mutazioni. L'eleggibilità alla prenotazione non costituisce consenso all'offerta.

Selezionare una sola manifestazione. La riparazione è immediata. La Platform conserva solo uno snapshot immutabile di tipo, quantità, danno e componenti dello stack, mai un riferimento ItemStack mutabile. Prima della modifica sul thread server ricontrollare mano, identità osservabile, tipo e stato dello stack. Con dati ambigui o mancanti chiudere. Due stack identici non hanno necessariamente identità fisica distinguibile. Il controllo e l'esecuzione immediata avvengono nello stesso callback.

Se è scelto il compostaggio, prenotare il composter per massimo 100 tick. L'offerta esplicita non crea una nuova opportunità. Il primo evento corrispondente per attore, dimensione e posizione acquisisce una sola volta la prenotazione. Ricontrollare affiliazione, scadenza, composter, livello, oggetto offerto e permessi. Eseguire oppure chiudere definitivamente. Un'offerta estranea rimane vanilla. Un evento duplicato non consuma un secondo oggetto. Scadenza, logout, cambio dimensione o affiliazione invalidano la prenotazione. Nessuna riparazione dopo prenotazione del compostaggio e nessun fallback dopo un tentativo fallito.

L'uso del composter richiede una sola gestione server. Prima di acquisire l'interazione si può lasciare il percorso vanilla. Dopo un tentativo con possibile effetto parziale non invocare di nuovo l'uso vanilla né consumare un altro oggetto. Se non è possibile distinguere in sicurezza i percorsi, disabilitare il bonus Ptah. L'alternanza è uno storico limitato per coppia, salvato al checkpoint. Non garantisce pari frequenza quando una categoria non è eleggibile.

## 6. Autorizzazioni e protezioni

Il provider di protezione non è ancora implementato né verificato. ALLOW, DENY e UNKNOWN sono il contratto progettuale proposto per attore, dimensione, posizione o entità e operazione. UNKNOWN equivale a DENY. Senza un provider affidabile per una modifica protetta, la modifica resta disabilitata.

- La preghiera riuscita che genera l'opportunità esprime il consenso del richiedente all'interazione. Non autorizza modifiche a proprietà o aree di altri giocatori.
- Le modifiche permanenti richiedono un'area esplicitamente abilitata dal proprietario o dalla politica amministrativa del server. Per le entità verificare anche i diritti applicabili al bersaglio. La presenza di un blocco non prova la proprietà.
- Le protezioni vanilla e moddate devono comunque autorizzare l'operazione. ServerLevel.mayInteract, Player.mayUseItemAt e WorldBorder.isWithinBounds sono firme presenti nel JAR locale. Non provano copertura delle protezioni moddate. Nessun setBlock diretto aggira una protezione.
- L'offerta esplicita a Ptah autorizza esclusivamente l'oggetto offerto. Non sostituisce le autorizzazioni dell'area o del composter.
- La rivelazione privata di Tyche non modifica blocchi. Richiede permessi di lettura e rivelazione per posizione e una politica anti-xray compatibile. Le coordinate restano private.

Prevalidare senza mutazioni. Subito prima dell'effetto ricontrollare autorizzazione, chunk, identità del bersaglio e stato atteso. Sul thread server applicare solo se invariati. Non considerare il confronto di stato una prova di proprietà. Per modifiche temporanee future occorrerebbe tracciare anche modifiche intermedie, altrimenti non ripristinare. La politica usa le autorizzazioni disponibili senza introdurre GUI, dipendenze esterne o un sistema complesso di permessi.

### Ricerca mineraria privata

La sfera usa offset interi con 1 <= dx²+dy²+dz² <= 25. La sfera contiene 514 posizioni intere. Precalcolare un campione deterministico di massimo 255 offset distinti con maximin. Primo offset più vicino all'origine con spareggio lessicografico. Ogni successivo massimizza la distanza quadratica minima dai già scelti, con spareggio dx, dy, dz crescenti. Usare un array delle distanze minime aggiornato a ogni scelta. Il costo è O(255N) per N offset della sfera, in memoria O(N), senza accessi al mondo.

Generare una volta per versione dell'algoritmo fuori dal percorso dei tick, preferibilmente come tabella statica verificabile o inizializzazione anticipata controllata. Nessun calcolo maximin per preghiera. Una tabella generata in memoria evita nuovi file di risorse. Verificare costo di avvio prima di approvarla.

Saltare chunk scarichi, posizioni fuori altezza o non autorizzate, senza sostituire i campioni. Leggere fino a 255 stati e scegliere il minerale consentito più vicino, con spareggio lessicografico. Una lettura finale verifica il risultato, massimo 256. Nessun risultato se non valido o se il budget è esaurito. Il campionamento non garantisce di trovare ogni minerale. Nessun risultato non implica assenza di minerali nella sfera. Il massimo resta 255 campioni più una verifica, senza aumento a 515 letture. La politica anti-xray deve consentire la rivelazione per posizione. Inviare coordinate solo al richiedente, mai in broadcast o log pubblici. Indicazione privata per 300 tick.

## 7. Budget e prestazioni

Valori proposti dalla revisione precedente, da approvare. I contatori NDO misurano il proprio lavoro esplicito. Il costo interno di Minecraft, di una query o di altre mod può superare quello osservabile. A 20 tick/s i massimi teorici sono 160 tentativi, 80 query e 10.240 letture esplicite di blocchi al secondo. Sono tetti, non misure di prestazione.

| Limite | Motivo e costo atteso | Superamento e accumulo |
| --- | --- | --- |
| 8 tentativi/tick | Limita mutazioni e coordinamento sul thread server | Rinviare solo prima del tentativo entro scadenza, altrimenti chiudere |
| 32 scadenze/tick | Smaltisce lavori brevi senza una pulizia illimitata | Coda ordinata, il lavoro scaduto è già inattivo; monitorare il ritardo |
| 4 query spaziali/tick | Contiene il costo delle ricerche fino a raggio 8 | Nessuna query oltre quota, rinvio limitato o esito budget |
| 512 letture blocchi/tick | Tetto condiviso per letture esplicite NDO | Prenotare quota, chiudere se insufficiente |
| 256 letture/ricerca mineraria | 255 campioni più verifica | Nessun campione sostitutivo, nessuna rivelazione se verifica fallisce |
| 64 letture/candidato ambientale | Limita ricerca locale, vicini e ricontrolli | Ordine stabile, esito budget se non conclusa |
| 1200 tick/giocatore | Vincolo religioso 0.1.0 già applicato da Religion.Player.canPray tramite lastPrayer, anche dopo cambio affiliazione | Riutilizzare il successo di ReligionService.pray, senza stato duplicato |
| 4 ammissioni/1200 tick/area | Limite indipendente per dimensione e chunk di origine | Finestra mobile, contare alla selezione anche prenotazioni poi scadute |
| 128 lavori in attesa | Limita memoria e arretrato | Rifiutare nuovi lavori, mai espandere la coda senza limite |

Una query locale può chiedere al massimo 33 risultati per rilevare overflow oltre 32. In overflow chiudere senza scegliere un sottoinsieme arbitrario. Il limite ai risultati non limita necessariamente le entità visitate internamente. Misurare aree dense e protezioni moddate. Se il costo è eccessivo disabilitare la voce o rivedere la strategia. Nessun thread per entità, scansione globale o caricamento forzato.

Tutti i valori della tabella sono proposte configurabili entro massimi server validati. Valori inferiori riducono throughput o frequenza. Valori superiori richiedono misure. Il cooldown religioso globale per giocatore usa lastPrayer della 0.1.0. Poiché solo una preghiera riuscita apre l'opportunità, un ulteriore cooldown di 1200 tick per giocatore e divinità sarebbe ridondante. Non sono previsti trigger non legati alla preghiera. Per la finestra area conservare al massimo quattro timestamp di ammissione per dimensione e chunk. Rimuovere i contatori scaduti con il budget di pulizia. In caso di pressione sulla coda rifiutare nuove richieste senza creare record. Per il limite di 64 letture usare offset locali ordinati e includere i vicini nel conteggio. La ricerca è parziale e può non trovare un candidato oltre il limite. Applicare limiti anche alla prevalidazione e alle letture dei vicini. Contare il lavoro di selezione anche se non segue un effetto. Non rinviare dopo l'inizio di un tentativo. I rinvii precedenti conservano ID e scadono entro 100 tick. Nessuna scansione completa dei registri a ogni tick.

## 8. Persistenza e recupero

ReligionStore v2 serializza uno snapshot, forza il file temporaneo con FileChannel.force(true), copia il backup e usa ATOMIC_MOVE sul nome. Non forza la directory. ReligionSessions.save è sincrono, condizionato da dirty o recoveryPending. ServerSaveMixin lo richiama all'inizio di saveAllChunks, oltre al salvataggio in arresto. Non esiste una barriera durevole per singola manifestazione o atomicità con chunk e inventari.

Si propone il checkpoint ordinario. Persistono storico di selezione, finestre di area e influenze persistenti con il nuovo formato. lastPrayer resta nel dato religioso esistente. Conservare il game time di riferimento al checkpoint insieme alle finestre di area. Registrare selezione e ammissione in memoria alla scelta, tentativo prima dell'effetto ed esito osservato subito dopo. Tra checkpoint possono andare persi esiti, storico e ammissioni recenti, consentendo nuove selezioni o ammissioni dopo un arresto. Le opportunità di sessione e i permessi di pesca non vengono riprodotti al caricamento. Registrare ID e tentativo in memoria prima dell'effetto, poi esito osservato. Non promettere exactly-once. Scritture sincrone per ogni azione aggiungerebbero serializzazione, letture e copie sul thread server senza rendere atomico il mondo.

| Categoria | Registrazione e recupero |
| --- | --- |
| Blocchi permanenti | Registrare posizione, stato atteso e risultato in memoria al tentativo, snapshot al save. Non ripetere crescita o rimozione al reload. Se il chunk torna indietro il beneficio può perdersi. Nessun rollback sopra modifiche successive. |
| Inventari | Registrare mano, tipo e variazione osservata, senza conservare riferimenti mutabili. Riparazione e consumo non si ripetono. Inventario e NDO possono salvare in ordine diverso. Nessun rimborso automatico. |
| Entità | Registrare UUID, tipo e risultato osservato. Salute, aria e fuoco restano a Minecraft. Non riapplicare al reload. Un rollback può perdere l'effetto. |
| Effetti temporanei | Registrare tipo e scadenza osservata. Minecraft gestisce durata di Weakness. Non riapplicare o rimuovere effetti di altre fonti. Un ripristino del mondo può cambiare la durata residua. |
| Autorizzazioni temporanee | Permessi Ptah e pesca solo in memoria, legati a ID e scadenza. Consumare prima dell'uso. Scartare allo stop o reload. La perdita del permesso è accettata. |
| PARTIAL / UNCERTAIN | Registrare passi confermati e ignoti al tentativo. Non ripetere o compensare automaticamente. Conservare segnalazione al checkpoint per verifica amministrativa. Il crash può perdere la segnalazione recente. |

Nel compostaggio consumo, blocco e salvataggio NDO possono divergere. Un arresto dopo consumo ma prima della modifica, o tra salvataggi indipendenti, può perdere o duplicare risorse. Dopo un esito ambiguo non ripetere. Se non si può integrare l'interazione con consumo singolo, disabilitare il bonus. Il rischio di divergenza tra consumo, stato del composter e checkpoint resta da approvare esplicitamente.

Migrare v1/v2 con registri nuovi vuoti, validando limiti, checksum e riferimenti. Il load attuale tenta il backup anche dopo una IOException del principale. Distinguere versione futura ed errore di migrazione dalla corruzione recuperabile. Per formato sconosciuto bloccare scrittura e rotazione anche con backup leggibile. Conservare l'originale e richiedere recupero esplicito.

## 9. Tempo, scadenze e cooldown

Il tick di sessione, come MinecraftServer.getTickCount(), serve solo a budget e misure operative. Riparte al riavvio. Il game time canonico è server.overworld().getGameTime(), già usato dalla preghiera 0.1.0. Non è day time o tempo reale. A server spento non avanza. Non confrontare contatori di dimensioni diverse. Cambio dimensione non azzera cooldown, ma invalida opportunità legate al mondo precedente.

Intervalli attivi per start <= now < end. Controllare overflow aritmetico. Il canPray 0.1.0 richiede tick >= lastPrayer e intervallo di 1200 tick. Dopo rewind può attendere il recupero del contatore. Non modificare lastPrayer né introdurre avanzamento offline.

Al checkpoint conservare il game time osservato insieme alle ammissioni per dimensione e chunk. Se il game time caricato è precedente al riferimento persistito, rilevare il rewind. Per ogni ammissione valida calcolare age = riferimento persistito - tick di ammissione. Il residuo della finestra è 1200 - age per 0 <= age < 1200. Scartare le ammissioni già scadute. Trasferire quelle attive al nuovo riferimento con tick = nuovo game time - age, conservando il residuo entro 1200 tick e il conteggio per area. Verificare che l'aritmetica sia rappresentabile. Non azzerare la finestra al caricamento.

Validare riferimento, timestamp, chiavi di area, ordine e limite di quattro ammissioni. Timestamp futuri rispetto al riferimento, dati mancanti quando richiesti o incoerenze impediscono nuove ammissioni nell'area interessata. Se non è possibile identificare l'area, bloccare le ammissioni fino al recupero esplicito di dati validi. Per un'area identificata, una quarantena conservativa di 1200 tick di game time valido dal caricamento può consentire la ripresa, previa validazione della politica. Non trattare dati corrotti come un registro vuoto. Un rollback simultaneo di entrambi i salvataggi potrebbe non essere rilevabile.

## 10. Strategia di test futura

Unitari per identità, transizioni, duplicati, selezione, Ptah con offerta ripetuta o scaduta, cambio affiliazione e dimensione, budget e rewind. Round trip v1/v2, migrazione, corruzione e versione sconosciuta senza sovrascrittura.

GameTest per le dodici voci e casi negativi del catalogo. Verificare permessi e provider assente, modifiche dopo prevalidazione, chunk scarichi, due client, consumo singolo del composter e riparazione della mano corretta. Per pesca verificare aggancio presente e assente, altro Mixin, consumo singolo e altre tabelle invariate. Per Eris provare separatamente zombie e husk. Simulare arresti ai confini dei salvataggi e casi parziali.

Misurare query dense, overflow, tempi di save e distribuzione dei risultati di pesca. Verificare regressioni 0.1.0 e separare le prove manuali in gioco. Nessuna prova eseguibile è stata svolta in questa revisione.

## 11. Tabella finale del catalogo

| Divinità | Categoria | Manifestazione | Fattibilità proposta |
| --- | --- | --- | --- |
| Eloah | Ambiente | Crescita delle colture | Alta |
| Eloah | Entità | Ristoro degli animali | Alta |
| Ptah | Ambiente | Compostaggio assistito | Media, condizionata |
| Ptah | Entità | Riparazione dello strumento | Media |
| Tet | Ambiente | Passaggio del rame | Alta |
| Tet | Entità | Ultimo respiro | Media |
| Tyche | Ambiente | Occasione mineraria | Alta con autorizzazione |
| Tyche | Entità | Fortuna di pesca circoscritta | Media, condizionata |
| Eris | Ambiente | Apertura della trama | Alta con autorizzazione |
| Eris | Entità | Tregua dell'ostile | Media, whitelist condizionata |
| Aethon | Ambiente | Cristallizzazione anomala | Media |
| Aethon | Entità | Accensione interrotta | Alta con filtri |


## 12. Criteri di accettazione

1. Dodici manifestazioni con conseguenze osservabili, una ambientale e una su entità per divinità. Le voci condizionate restano disabilitate finché i gate tecnici non sono superati; eventuali sostituzioni richiedono approvazione.
2. Una sola acquisizione per opportunità. Nessun fallback dopo selezione, fallimento o esito incerto. Preghiera valida senza rimborso.
3. Domain indipendente, autorità server, budget rispettati e nessun caricamento forzato.
4. Consenso della preghiera limitato al richiedente, autorizzazioni di area e protezioni obbligatorie, UNKNOWN equivalente a DENY. Nessuna modifica non autorizzata o sovrascrittura di dati sconosciuti. Coordinate Tyche private e rivelazione autorizzata.
5. Migrazione e recupero preservano dati 0.1.0. Il rewind conserva il residuo delle finestre di area e blocca ammissioni con dati incoerenti. Nessuna riproduzione automatica delle operazioni incerte.
6. Unit test, GameTest e regressioni eseguiti e documentati prima della release. Le valutazioni di fattibilità restano preliminari.

## 13. Decisioni per l'approvazione

Il documento propone alternanza per categoria, opportunità Ptah legata alla singola offerta, checkpoint ordinario e bonus di pesca circoscritto. Le politiche di consenso e rewind sono definite nelle sezioni 6 e 9 per l'approvazione finale. Restano da approvare i valori numerici, le scelte progettuali non già approvate elencate nella sezione 14 e i rischi residui. Se un gate tecnico fallisce, disabilitare la voce e richiedere una nuova decisione.

## 14. Stato delle decisioni

### Già approvate dall'utente

Autorità server, Domain indipendente, dodici manifestazioni, compostaggio condizionato, rivelazione mineraria privata, nessuna Luck globale, preghiera valida senza rimborso dopo fallimento, nessun fallback dopo un tentativo, nessun chunk forcing, scansione globale o thread per entità. Nessuna garanzia exactly-once fra salvataggi indipendenti. Nessuna implementazione prima dell'approvazione finale.

### Proposte da approvare

Lifecycle e selezione delle sezioni 2, 3 e 5, prenotazione Ptah e integrazione della mano, contratto di autorizzazione e politica di consenso della sezione 6, algoritmo e budget, checkpoint, politica di rewind della sezione 9 e valori del catalogo.

### Verifiche tecniche ancora necessarie

Gate di sviluppo per consumo singolo del composter, provider di protezione, sincronizzazione inventario, compatibilità Mixin e remapping, efficacia dei filtri Eris, costi delle query e dei salvataggi. Le voci condizionate restano disabilitate senza esito positivo. La lettura statica non sostituisce le prove in gioco.

### Rischi residui da accettare esplicitamente

Perdita di opportunità volatile al riavvio, perdita recente di storico e ammissioni tra checkpoint, divergenza fra mondo e registro, possibili perdite o duplicazioni economiche dopo rollback. Il rischio del compostaggio e il rollback simultaneo non rilevabile richiedono accettazione esplicita. Una strategia più costosa richiede nuova valutazione se questi rischi non sono accettabili.

**IN ATTESA DI APPROVAZIONE UMANA**. Nessuna implementazione è iniziata.
