# Redstone Studio 0.9.19-pre.1 · Player checklist / Carnet de tests

[Instructions / Consignes](TEST-PLAN.md) · [CSV](SCENARIOS.csv) · [Offline tracker / Suivi hors ligne](Player-Tests.html)

Use disposable copies only. Unverified expectations, not test results. / Utiliser uniquement des copies jetables. Résultats attendus à vérifier.

## JEU-01

Priority / Priorité

**EN** · Install one 0.9.19-pre.1 JAR and compatible Fabric API in a fresh Minecraft Java 26.3 Fabric profile with Java 25. Open a private creative flat world. Press F7 then Esc.

**Expected** · Workshop opens once, play resumes, Multikey appears in the creative Redstone tab. No crash.

**FR** · Dans un profil neuf Minecraft Java 26.3 avec Java 25 et Fabric, installe Fabric API compatible et une seule copie du JAR 0.9.19-pre.1. Ouvre un monde plat créatif privé. Appuie sur F7 puis Échap.

**Attendu** · L’atelier s’ouvre une seule fois, le jeu reprend, la Multiclé est dans l’onglet Redstone du créatif. Aucun plantage.

## JEU-02

Priority / Priorité

**EN** · On AZERTY, hold the Multikey in your main hand. Shift-scroll through six modes, opening K and closing each time. Middle-click a repeater in build mode. Stow the tool with a number key.

**Expected** · K follows the mode, no blocks break, picking respects settings and scrolling selects slots again.

**FR** · Prends la Multiclé en main principale. Fais défiler les six modes avec Maj + molette. Dans chaque mode presse K puis ferme. En construction, prélève un répéteur au clic molette. Range la clé avec une touche numérique.

**Attendu** · K suit le mode actif. Aucun bloc cassé en parcourant les modes. Le prélèvement respecte le réglage. Après rangement la molette change à nouveau de case.

## JEU-03

Priority / Priorité

**EN** · Open F7 → Build → Routing and buses → Bus. Scroll wool, concrete and glass at 960×720 scale 3 and fullscreen. Click colors 1, 8 and 16 in both languages.

**Expected** · All 16 icons per family are reachable. Icon, name, outline and click target match.

**FR** · Ouvre F7 → Bâtir → Routage et bus → Bus. Fais défiler jusqu’aux couleurs. Compare laine, béton et verre à 960 × 720 échelle 3 puis en plein écran. Clique sur la première, la huitième et la dernière couleur. Refais en anglais.

**Attendu** · Les 16 icônes de chaque famille sont visibles en faisant défiler. L’icône, le nom et le contour correspondent. Aucune case vide, aucun clic décalé.

## JEU-04

Priority / Priorité

**EN** · On clear supports with room below, set B relative to A at (−34,+2,−20). Choose 8 bits, −Y, spacing 2. Try Auto then a waypoint. Power each lane then all eight.

**Expected** · Eight downward-stacked independent lanes. No coupling or partial placement. Record any failure reason, spacing and obstacles.

**FR** · Choisis deux points dans l’air libre sur supports, avec assez de place en dessous. Place B à 34 blocs vers −X, 2 vers +Y et 20 vers −Z par rapport à A. Règle 8 bits, disposition −Y, écart 2. Essaie Auto puis un passage intermédiaire si nécessaire.

**Attendu** · Sur terrain dégagé, cherche huit pistes superposées vers le bas. Contrôle chaque entrée seule puis les huit ensemble. Aucune piste voisine ne s’allume. Si aucun trajet n’est trouvé, note le motif, l’espacement et les obstacles. Aucune pose partielle.

## JEU-05

Priority / Priorité

**EN** · Fix A and B for eight wires. With Multikey select Bus → Outputs → Point in world. Right-click two new supports, repeat the last, finish with left click. Choose Auto and draw.

**Expected** · B and both outputs remain, no duplicate, widths sum to eight. Check each destination. No placement before approval.

**FR** · Fixe A puis B avec huit fils. Multiclé en main, ouvre Bus → Sorties → Pointer en jeu. Clic droit sur deux autres supports distincts puis sur le dernier une seconde fois. Termine au clic gauche. Choisis Auto puis Tracer le bus.

**Attendu** · B et les deux nouvelles sorties sont conservées. Le doublon est refusé. La somme des largeurs vaut huit. Vérifie les destinations bit par bit et que rien ne se pose avant accord.

## JEU-06

Priority / Priorité

**EN** · Connect external dust sideways at a green endpoint, then midway. Force a nearby waypoint, choose Avoid and recalculate.

**Expected** · End connection allowed. Midpoint detour or orange warning with bit and position. Cross-lane risk stays red even at ends. No placement without consent. New preview needs fresh consent.

**FR** · Sur deux pistes espacées, raccorde latéralement une poudre extérieure à une extrémité verte. Compare avec une branche au milieu. Impose un passage proche de la branche. Choisis Éviter puis recalcule.

**Attendu** · Le raccord extérieur en bout est admis. Au milieu, détour ou alerte orange avec bit et position. Un risque entre deux pistes reste rouge même en bout. Sans accord, zéro pose. Un autre aperçu demande un nouvel accord.

## JEU-07

Priority / Priorité

**EN** · Stop clock, photograph cells. Auto-aim at a known ROM then a rotated or mirrored one. If unsure, set Bits and Words manually and choose landmarks. For air use the adjacent cell on the support face.

**Expected** · Compare words 0, 1 and last and both outer bits to the plan in world view. Verify direction and weights beyond repeating patterns. Correct ambiguous markers without writing.

**FR** · Horloge arrêtée, photographie les cases. Essaie ROM physique → Assistant → Auto · viser sur une ROM connue puis une autre tournée ou en miroir. En cas de doute, choisis Pas à pas, renseigne Bits et Mots, puis Choisir le prochain repère. Pour l’air, utilise Case voisine sur la face du support.

**Attendu** · Dans Voir en jeu, compare les mots 0, 1 et le dernier, puis les deux bits extrêmes à ton plan. Le sens et les poids doivent correspondre. En cas d’ambiguïté, corrige les repères sans écrire. Une répétition de motifs ne suffit pas à valider l’ordre.

## JEU-08

Priority / Priorité

**EN** · On a disposable ROM stage a one-cell change. Alter it before confirmation under controlled conditions or introduce an unknown block before reading. Retry and manually restore the control.

**Expected** · Address, bit and position identify the conflict. Retry rereads without writing. No change if caught before first write. Capture false positives.

**FR** · Sur une petite ROM jetable correctement lue, prépare le changement d’une case. Avant de confirmer, fais modifier cette case dans la copie par une intervention contrôlée si possible. Sinon place un bloc non reconnu avant la lecture. Relance le relevé via Réessayer.

**Attendu** · La case inconnue ou modifiée est identifiée, avec adresse, bit et position. Réessayer relit sans écrire. Si la détection a lieu avant la première écriture, rien ne change. Restaure manuellement le témoin. Une case valide signalée à tort mérite une capture.

## JEU-09

Priority / Priorité

**EN** · Stage a known ROM change. Hover the bit, open 3D view, orbit, return via F7, exit preview and reread.

**Expected** · Aligned arrows. Green addition, orange replacement, crossed red removal. Counter shows visible subset, at most 256 nearby changes within 160 blocks. Word intact.

**FR** · Prépare un changement connu sur la ROM de test. Survole le bit puis clique Voir en 3D. Tourne autour, reviens avec F7 puis Quitter l’aperçu. Relis le mot.

**Attendu** · Projection alignée et flèches dans le bon sens. Vert pour ajout, orange pour remplacement, rouge barré pour retrait. Le compteur précise la partie visible, au plus 256 changements proches à 160 blocs. Le mot reste intact.

## JEU-10

Priority / Priorité

**EN** · On a copy preview a short program with and without NOP padding. Hover the next address. Compare a single-word edit. Exit without writing.

**Expected** · Unpadded tail preserved. Padding addresses labeled NOP without false line 1 attribution. Target word keeps logical address.

**FR** · Sur la copie, prépare un programme plus court que la ROM, d’abord sans remplissage puis avec remplissage NOP. Survole la première adresse après le programme. Compare à une écriture ciblée d’un seul mot. Quitte sans écrire.

**Attendu** · Sans remplissage, la suite reste préservée. Avec remplissage, les adresses concernées sont annoncées et identifiées comme NOP, sans fausse attribution à la ligne 1. Le mot ciblé conserve son adresse logique.

## JEU-11

Priority / Priorité

**EN** · Save a small area in A, open B at matching coordinates, check another dimension without writing, return to A.

**Expected** · Neither B nor the other dimension claims A’s restore. Verify owner and area before approval.

**FR** · Enregistre une petite zone A. Ouvre un autre monde de test B aux mêmes coordonnées puis reviens dans A. Vérifie aussi une autre dimension sans y écrire.

**Attendu** · Le monde B et l’autre dimension ne proposent pas la sauvegarde de A comme leur propre restauration. De retour en A, vérifie la zone et le propriétaire avant tout accord.

## JEU-12

Priority / Priorité

**EN** · Track a slow clock remotely under Analysis → Instruments in private creative. Go beyond simulation range, stop tracking, wait for unload, return and switch worlds.

**Expected** · Authorized tracking respects limits. Missing data produces no invented edge or zero. No stale probes.

**FR** · Sur une horloge lente, active Analyse → Instruments → Suivi à distance en créatif privé. Éloigne-toi au-delà de la simulation. Coupe le suivi, attends le déchargement, reviens puis change de monde.

**Attendu** · Le suivi autorisé conserve les mesures dans ses limites. Sans données, aucun faux front ni zéro inventé. Aucune ancienne sonde du premier monde dans le second.

## JEU-13

Priority / Priorité

**EN** · Close Minecraft. Duplicate an older compatible profile, settings and disposable world. Replace the JAR only in the copy. Open twice with a save between.

**Expected** · Check favorites, notebook, profiles and circuit twice. No duplicates or silent loss. Record source version and resets.

**FR** · Ferme Minecraft. Duplique un ancien profil compatible, son dossier de configuration et un monde jetable. Dans la copie seule remplace l’ancien JAR. Ouvre, vérifie les favoris, le carnet, les profils et un circuit, sauvegarde puis ouvre de nouveau.

**Attendu** · Les données compatibles et le circuit restent lisibles aux deux ouvertures. Aucun doublon ni perte silencieuse. Note la version d’origine et chaque préférence réinitialisée.

## JEU-14

Priority / Priorité

**EN** · Use one point for both CPU probes, then distinct points with at least two simultaneous rises. Offset one channel.

**Expected** · Reject identical points. Warn about repeated coincidences without automatically rejecting one instruction per cycle. Clear after a distinct edge.

**FR** · Sélectionne le même emplacement pour les deux sondes CPU. Essaie ensuite deux points distincts reproduisant au moins deux montées simultanées. Décale enfin une des deux voies.

**Attendu** · Le point identique est refusé. Les coïncidences répétées sont signalées sans invalider automatiquement un CPU à une instruction par cycle. L’avertissement disparaît après un front distinct.

## JEU-15

Priority / Priorité

**EN** · Play 30 min on a copy. Cycle ten times through probes, bus preview without placement, closing and switching worlds. Record memory and smoothness at 0/10/20/30 min and after 2 min idle.

**Expected** · No crash, persistent ghosts, cross-world signals or lasting freezes. Document continued growth after rest. One reading cannot establish a leak.

**FR** · Joue 30 minutes sur une copie. Alterne dix fois sondes, aperçu de bus sans pose, fermeture de l’outil et changement de monde. Note mémoire et fluidité à 0, 10, 20 et 30 minutes puis après deux minutes au repos.

**Attendu** · Aucun plantage, fantôme persistant, signal d’un autre monde ni gel durable. Une hausse continue après retour au repos est à documenter. Une valeur de mémoire isolée ne prouve pas une fuite.

## UI-01

Solo / Solo

**EN** · Rebind workshop in Controls, press twice separately with Esc between, restore F7.

**Expected** · One opening per press. Normal play resumes.

**FR** · Dans Options → Contrôles, cherche Redstone Studio. Note la touche de l’atelier, remplace-la par une touche libre. Appuie deux fois séparément en refermant chaque fois avec Échap. Rétablis F7.

**Attendu** · Une seule ouverture par appui. Le jeu reprend normalement à la fermeture.

## UI-02

Solo / Solo

**EN** · Try AutoDust over snow and slate. Cycle HUD sizes, toggle F1 twice, hold, toggle and stop.

**Expected** · Three readable formats, compact default. F1 and context respected. Hold temporarily minimizes without changing preference. Optional stop notification.

**FR** · Active AutoDust sur fond de neige puis d’ardoise. Passe les trois formats du HUD, presse F1 deux fois, essaie maintien et bascule, puis coupe la pose.

**Attendu** · Le HUD reste lisible sur fond clair et sombre. Il propose trois formats, compact par défaut, et respecte F1 et les changements de contexte. Le maintien affiche le format minimal jusqu’au relâchement sans modifier la préférence. Une notification facultative accompagne l’arrêt explicite par bascule.

## AD-01

Solo / Solo

**EN** · With AutoDust off, place blue wool under air and wait.

**Expected** · Only wool appears.

**FR** · Désactive AutoDust. Pose une laine bleue avec de l’air au-dessus. Regarde aussi après quelques secondes.

**Attendu** · Le support seul apparaît. Aucune poudre ajoutée.

## AD-02

Solo / Solo

**EN** · Allow blue wool, toggle on, place eight blocks in line, leave and return.

**Expected** · Eight dust pieces, no duplicates after neighbor updates.

**FR** · Autorise la laine bleue, active la bascule. Pose huit blocs à la main en ligne. Éloigne-toi puis reviens compter les poudres.

**Attendu** · Huit poudres, une par case libre. Aucun doublon après mise à jour des voisins.

## AD-03

Solo / Solo

**EN** · Allow full concrete and glass except red. Try white concrete, blue glass, red concrete and a bottom slab.

**Expected** · Dust only on allowed blocks. Excluded colors and panes unchanged.

**FR** · Dans le filtre autorise béton et verre pleins sauf rouge. Pose un béton blanc, un verre bleu, un béton rouge et une dalle basse.

**Attendu** · Les supports admis reçoivent la poudre. La couleur exclue et les vitres restent intactes.

## AD-04

Solo / Solo

**EN** · Place under a one-block gap, in open air and near the build limit. Compare ceiling.

**Expected** · No replacement or out-of-bounds write. Accepted support remains.

**FR** · Laisse un trou d’un bloc sous un plafond. Place un support dans ce trou, puis un autre à ciel ouvert. Compare le plafond avant et après.

**Attendu** · Aucun bloc remplacé, aucune écriture hors limites. Le support accepté reste présent.

## AD-05

Solo / Solo

**EN** · Revoke assisted placement in world permissions, enable requesting profile, place wool, restore permissions.

**Expected** · Denied without indirect bypass.

**FR** · Interdis la pose assistée dans les droits du monde puis active le profil qui la demande. Pose une laine à la main. Rétablis les droits après observation.

**Attendu** · La demande est refusée. Aucun placement indirect ne contourne le refus.

## AD-06

Technical / Technique

**EN** · On a test rig replay a placement twice. In a second trial occupy the cell before processing.

**Expected** · At most one placement. New occupant preserved. Manual timing alone is inconclusive.

**FR** · Sur le banc technique, soumets deux fois le même événement de pose, puis occupe la case avant traitement lors du deuxième essai. À la main, une pose rapide fournit seulement un indice.

**Attendu** · Au plus une pose. Le nouvel occupant de la case est préservé.

## AD-07

Solo / Solo

**EN** · Exclude blue, enable AutoDust, switch worlds, inspect before placement and return.

**Expected** · Filter restored, automation initially off.

**FR** · Exclus le bleu, active AutoDust, quitte le monde puis ouvre un autre monde de test. Vérifie l’état avant toute pose et reviens au premier.

**Attendu** · Le filtre est restauré. L’automatisme repart désactivé, selon le réglage prudent proposé.

## AD-08

Environment / Environnement

**EN** · Remove Multikey from inventory on a copy. Reopen without mods on same vanilla version and toggle the eight-dust line.

**Expected** · Circuit works without mod blocks.

**FR** · Sur une copie sans Multiclé en inventaire, ferme le jeu puis ouvre la copie dans Minecraft vanilla de même version. Actionne un levier au bout de la ligne de huit poudres.

**Attendu** · La ligne reste un circuit vanilla fonctionnel, sans dépendance à un bloc du mod.

## AD-09

Solo / Solo

**EN** · Toggle a color off and on. Compare cards, palette and preview, test two colors, restore settings.

**Expected** · Readable controls, 49 supports with full filter. Clear glass independent. Closing respects protected files.

**FR** · Décoche puis recoche une couleur, compare la palette à l’aperçu. Parcours les supports, essaie deux couleurs dans le monde et rétablis le filtre.

**Attendu** · Les cartes et la palette restent lisibles. L’aperçu présente 49 supports avec le filtre complet, et le verre incolore reste indépendant des teintes. La sauvegarde à la fermeture respecte les fichiers protégés.

## AD-10

Solo / Solo

**EN** · Shrink AutoDust panel, scroll to last control, click handle edge, enlarge and Esc at multiple scales.

**Expected** · Hitboxes align, all controls reachable. Without animation close immediately and save changes at most once.

**FR** · Réduis le panneau AutoDust au minimum, fais défiler jusqu’au dernier réglage, clique au bord de la poignée, agrandis et ferme avec Échap.

**Attendu** · La poignée et les commandes suivent le rendu. Le contenu reste accessible aux dimensions limites. La fermeture est immédiate sans animation et enregistre au plus une fois le filtre modifié.

## PER-01

Environment / Environnement

**EN** · On 16 GB integrated graphics hold world, weather, route, distance and resolution fixed. Warm up then run three 60 s passes each vanilla, idle and placing.

**Expected** · Report hardware and differences in FPS, tick time and memory.

**FR** · Sur un PC à 16 Go avec graphique intégré, conserve monde, résolution, distance, météo et trajet. Après échauffement, fais trois passages de 60 s par profil. Note images/s, temps par tick et mémoire, sans mod puis au repos et avec pose.

**Attendu** · Comparer le même monde sans mod, avec le mod inactif et avec AutoDust. Publier les écarts et le matériel testé.

## PER-02

Technical / Technique

**EN** · Stop probes, tracking and tasks. Stand still for one minute on instrumented profile.

**Expected** · Acquisition and scan counters stay at zero.

**FR** · Coupe toutes les sondes, suivis et tâches. Reste immobile une minute. Compare les compteurs d’acquisition et de balayage au début et à la fin sur un profil instrumenté.

**Attendu** · Sans sonde ni tâche active, les compteurs d’acquisition et de balayage restent à zéro.

## PER-03

Solo / Solo

**EN** · Gradually add channels during long recording. Leave without tracking and return.

**Expected** · Resolution loss announced and gaps marked.

**FR** · Dans une copie, ajoute progressivement des voies et lance un relevé long. Observe la résolution puis quitte la zone sans suivi. Inspecte le trou dans l’historique au retour.

**Attendu** · Sous charge, annoncer toute baisse de résolution. Une trace incomplète porte des repères de lacune.

## PER-04

Solo / Solo

**EN** · Preview 32 straight lanes over 48 blocks in loaded terrain, then add a central obstacle. Record pauses and refusals.

**Expected** · Large work splits, pauses or explains refusal before overload. Clear long buses processed in batches.

**FR** · Prépare 32 pistes droites entre deux points distants de 48 blocs dans une zone chargée. Note la progression sans poser. Recommence avec un obstacle central et relève les pauses et le motif d’un éventuel refus.

**Attendu** · Une sélection trop importante est découpée, suspendue ou refusée avec explication avant saturation. Fractionner les grands bus droits dégagés.

## DAT-01

Solo / Solo

**EN** · Export a short trace, overflow history and reopen after restart. Compare endpoints.

**Expected** · Oldest events evicted. Saved export remains readable.

**FR** · Enregistre une courte trace, exporte-la puis laisse tourner assez longtemps pour dépasser la capacité de l’historique. Rouvre l’export et compare le premier et le dernier échantillon.

**Attendu** · Un historique plein évince les événements les plus anciens. Un export sauvegardé reste lisible après redémarrage.

## DAT-02

Technical / Technique

**EN** · On isolated disposable rig save A, interrupt B under control and reopen. Never force-close normal game.

**Expected** · Last valid version recoverable. Export, purge and restore work.

**FR** · Sur un banc jetable isolé, sauvegarde une version A, interromps de manière contrôlée la sauvegarde B puis rouvre. Compare avec A et teste la restauration. Ne force pas la fermeture de ton jeu habituel.

**Attendu** · Après fermeture interrompue, récupérer la dernière version valide. L’utilisateur peut exporter, purger ou restaurer.

## DAT-03

Environment / Environnement

**EN** · With cached assets go offline, open solo, read lessons, measure and export. Separate Minecraft service failures.

**Expected** · No extra account, telemetry, ads or subscription. Optional connections require consent.

**FR** · Prépare le profil avec les ressources déjà disponibles. Mets le poste de test hors connexion et ouvre le monde en solo. Consulte les cours, crée une mesure puis exporte-la. Note séparément les services Minecraft indisponibles.

**Attendu** · Tester sans réseau. Aucun compte additionnel, télémétrie, publicité ou abonnement. Les connexions facultatives exigent un accord.

## UI-03

Solo / Solo

**EN** · Search AutoDust in F7, pin, restart same save and open favorite.

**Expected** · Search and saved favorite work.

**FR** · Dans F7, recherche AutoDust, ajoute-le aux favoris, ferme le jeu puis reviens dans la même sauvegarde et ouvre le favori.

**Attendu** · Retrouver AutoDust par son nom, l’épingler et le rouvrir au prochain lancement.

## UI-04

Solo / Solo

**EN** · Tap F7, close, hold then release centrally and on a sector. Compare shortcuts.

**Expected** · One view per gesture. Screen center remains usable.

**FR** · Appuie brièvement sur F7 puis ferme. Maintiens F7, relâche au centre. Recommence sur un secteur. Ouvre ensuite le même outil depuis les accès rapides.

**Attendu** · Appui bref et appui long ouvrent chacun une seule vue. Le centre de l’écran reste disponible en jeu.

## UI-05

Solo / Solo

**EN** · Move an instrument to a corner, minimize, shrink window, restore, resize and reopen.

**Expected** · Panel remains accessible.

**FR** · Ouvre Instruments, déplace la fenêtre dans un coin, réduis-la, rétrécis Minecraft puis restaure-la. Déplace la poignée et rouvre le panneau.

**Attendu** · Réduire un instrument puis le restaurer après changement de résolution sans le perdre hors champ.

## UI-06

Solo / Solo

**EN** · Assign duplicate key, resolve, export to new location and reload if offered.

**Expected** · Conflict flagged and alternative offered without changing another mod.

**FR** · Dans les commandes, affecte temporairement la même touche à deux outils. Corrige le conflit. Exporte le profil dans un nouvel emplacement puis recharge-le si proposé.

**Attendu** · Signaler un doublon détectable et proposer une autre touche sans modifier le réglage de l’autre mod.

## UI-07

Solo / Solo

**EN** · Arrange Build, Analysis and Study differently. Cycle twice.

**Expected** · Each layout returns. Editing tools stay off.

**FR** · Place un panneau différent dans Bâtir, Analyse et Étude. Fais deux tours entre les trois espaces. Vérifie le monde après chaque changement.

**Attendu** · Changer d’espace replace ses panneaux. Les outils qui modifient le monde ne se réactivent pas seuls.

## UI-08

Solo / Solo

**EN** · Find AutoDust options, expand advanced settings, change and reset one color.

**Expected** · Descriptions, individual resets and high-cost warnings available. Other settings intact.

**FR** · Recherche un paramètre AutoDust. Déplie les options avancées, change une couleur et réinitialise ce seul réglage. Vérifie les autres valeurs.

**Attendu** · Chaque réglage possède une description, une remise à zéro et un avertissement si son coût peut être élevé.

## UI-09

Solo / Solo

**EN** · Compare Bus, wool, tips, ROM refusal and an unlit east-facing wall torch in French and English, light/dark, narrow/fullscreen.

**Expected** · No clipping. States distinguishable without color. Record overflow and meaning changes.

**FR** · Compare en français puis anglais le menu Bus, les couleurs de laine, les aides et un refus ROM. Alterne clair et sombre, fenêtre étroite et plein écran. Survole une torche murale éteinte orientée est.

**Attendu** · Changer la langue et le contraste. Les valeurs ne sont pas tronquées et chaque état reste lisible sans couleur. Signaler les risques de débordement et documenter les changements de sens.

## UI-10

Solo / Solo

**EN** · Scale text and HUD independently, try accessible colors, skip and reopen tutorial, hover disabled button.

**Expected** · Independent scaling, readable guidance and recoverable tutorial.

**FR** · Augmente le texte seul puis le HUD seul. Essaie les couleurs accessibles. Passe le tutoriel, rouvre-le et survole un bouton désactivé.

**Attendu** · Agrandir le texte sans agrandir le HUD. Passer le tutoriel et le retrouver ensuite.

## UI-11

Solo / Solo

**EN** · Disable effects, blur and sound. Trigger read-only refusal and close mid-transition.

**Expected** · Refusal visible. Educational animation available on demand.

**FR** · Coupe animations, flou et sons. Provoque un refus en lecture seule et ferme le panneau pendant une transition.

**Attendu** · Sans animations ni sons, le refus d’une action reste visible. Une animation pédagogique peut être lancée à la demande.

## BLD-01

Solo / Solo

**EN** · Place two supports while holding, release before third. Toggle on for allowed wool and excluded concrete.

**Expected** · Release stops placement. Excluded concrete stays clear.

**FR** · Pose deux supports pendant le maintien, relâche et pose le troisième. En bascule, pose une laine autorisée puis un béton exclu.

**Attendu** · Un relâchement en mode maintien arrête les poses. Le béton exclu ne reçoit rien.

## BLD-02

Solo / Solo

**EN** · Select eight supports with one obstructed. Preview dust, cancel, clear obstruction, place, remove and try substitution.

**Expected** · Counts and conflicts correct. Removal preserves supports and other components.

**FR** · Sélectionne huit supports dont un couvert de pierre. Prépare la poudre, note le décompte et annule. Libère la case, pose, retire puis teste une substitution proposée.

**Attendu** · La prévisualisation compte les cibles et les conflits. Le retrait préserve le support et les autres composants.

## BLD-03

Solo / Solo

**EN** · Set repeater direction by left click. Aim from opposite sides, right-click to place and test output.

**Expected** · Face and direction match arrows. Reach enforced.

**FR** · Multiclé en construction, choisis le répéteur, règle le sens au clic gauche. Vise deux supports depuis des côtés opposés puis pose au clic droit. Compare les flèches et teste la sortie.

**Attendu** · L’aperçu indique la face et la direction. Le placement respecte la portée autorisée.

## BLD-04

Solo / Solo

**EN** · Middle-click a 3 RT repeater. Apply to two repeaters beside control dust. Try comparator subtraction.

**Expected** · Only compatible targets change to requested settings.

**FR** · Clique à la molette sur un répéteur réglé à 3 RT. Applique le réglage à deux répéteurs avec une poudre témoin voisine. Essaie aussi le mode soustraction d’un comparateur.

**Attendu** · Copier un répéteur à 3 RT sur deux cibles compatibles. Les autres blocs restent inchangés.

## BLD-05

Solo / Solo

**EN** · Favorite a color and recolor three wool supports with dust and repeater.

**Expected** · Component type, delay, direction and outside block preserved.

**FR** · Sélectionne trois laines avec poudre et répéteur. Ajoute une couleur favorite, recolore, vérifie le délai, le sens et le bloc juste hors sélection.

**Attendu** · Recolorer les supports choisis. Le type et les réglages des composants sont conservés.

## BLD-06

Solo / Solo

**EN** · Copy a five-block line and asymmetric stairs. Rotate 90° and mirror.

**Expected** · Preview matches steps and component directions.

**FR** · Prépare une ligne de cinq blocs puis un escalier asymétrique. Copie dans un emplacement libre, tourne de 90°, applique le miroir et compare les marches et les directions après pose.

**Attendu** · Comparer l’aperçu et le résultat pour une ligne puis sa copie tournée. Recontrôler l’orientation des composants.

## BLD-07

Solo / Solo

**EN** · Route eight bits 24 blocks apart at spacing 2. Approve only separate lanes. Power individually and duplicate slice twice.

**Expected** · Correct width, no bridges, labels in order.

**FR** · Dans Routage et bus, règle huit bits, écart deux, A et B à 24 blocs. Confirme seulement si les huit pistes sont distinctes. Allume une entrée à la fois, puis copie une tranche deux fois à côté.

**Attendu** · Tracer huit lignes espacées. Vérifier la largeur, l’absence de pont entre bits et l’ordre des étiquettes.

## BLD-08

Solo / Solo

**EN** · Route 32 cells starting at measured dust strengths 15 then 4. Probe output and delay.

**Expected** · Warn about range and added delay before suggesting relays. Account for initial strength.

**FR** · Trace 32 cases en ligne droite. Compare les relais avec une entrée à 15 puis à 4 mesurée sur la première poudre. Contrôle la sortie et le délai avec deux sondes.

**Attendu** · Signaler la perte de portée et indiquer le délai ajouté avant de proposer un emplacement. Tenir compte du niveau de poudre alimentée au départ du bus.

## BLD-09

Solo / Solo

**EN** · Select inclusive 3×2×4 solid volume. Save marker, leave and recall.

**Expected** · Dimensions and count of 24 match.

**FR** · Marque un pavé plein de 3 × 2 × 4 blocs, coins inclus. Note les dimensions et les 24 blocs. Sauvegarde le repère, éloigne-toi et rappelle la vue.

**Attendu** · La sélection d’un volume connu donne ses dimensions et un décompte vérifiable.

## BLD-10

Solo / Solo

**EN** · Save asymmetric input, 2 RT repeater and output. Reopen library and project onto clear ground.

**Expected** · Record ports, delays, dimensions and version. No third-party model needed.

**FR** · Enregistre un motif asymétrique avec entrée, répéteur à 2 RT et sortie dans un emplacement libre. Rouvre la bibliothèque, lis la fiche, projette le motif sur un sol vierge.

**Attendu** · Enregistrer une tranche avec entrées, sorties, délais, dimensions et version. La réutiliser sans afficher de modèle tiers.

## RTE-01

Solo / Solo

**EN** · Route 16 blocks around a forbidden wall. Close last gap and recalculate without placing.

**Expected** · Explain blockage versus interrupted search. No edits. Keep completed alternative if another times out.

**FR** · Marque deux points à 16 blocs. Intercale un mur et déclare la zone à éviter. Laisse un passage, puis ferme tous les passages autorisés et recalcule sans poser.

**Attendu** · Une barrière sans passage produit un diagnostic sans modifier la construction. Distinguer une recherche interrompue d’un blocage. Conserver un trajet complet si une autre variante épuise le calcul.

## RTE-02

Solo / Solo

**EN** · Vary only routing goal between fixed endpoints around an obstacle.

**Expected** · Show length, relay count, delay, costs and assumptions per solution.

**FR** · Sur les mêmes A et B avec obstacle, change seulement l’objectif de trajet. Relève longueur, nombre de relais et délai pour chaque solution disponible.

**Attendu** · Afficher des variantes avec leurs coûts respectifs sur une même sélection. Indiquer les hypothèses du calcul.

## RTE-03

Solo / Solo

**EN** · Connect dust at ends then branch midway in a narrow corridor. Recalculate and decline risk. Compare two lanes after safe approval.

**Expected** · No unapproved changes. Compare predicted and measured arrival skew.

**FR** · Raccorde une poudre existante en A et B. Ajoute ensuite une dérivation à mi-parcours dans un couloir étroit. Recalcule, refuse le risque s’il subsiste et vérifie le terrain. Compare les fronts de deux pistes après pose sûre.

**Attendu** · Comparer les temps d’arrivée de deux lignes. Vérifier physiquement les écarts après approbation de la pose.

## RTE-04

Solo / Solo

**EN** · Preview crossing buses then move second route.

**Expected** · Unresolved conflicts shown. Partial solution stays preview only.

**FR** · Prépare un premier bus puis un second qui le croise. Inspecte les deux aperçus et les conflits. Déplace le second trajet sans valider une solution incomplète.

**Attendu** · Sur deux bus, indiquer les conflits non résolus. Une solution partielle reste un aperçu.

## SAFE-01

Solo / Solo

**EN** · In read-only mode try Multikey placement, fill and ROM write despite local settings.

**Expected** · Blocks, inventory and ROM remain unchanged.

**FR** · Active la lecture seule puis tente une pose Multiclé, un remplissage et une écriture ROM. Compare les blocs, l’inventaire et le contenu avant/après.

**Attendu** · Une action interdite ne modifie aucun bloc, même si le profil local la demande.

## SAFE-02

Solo / Solo

**EN** · Decline an eight-cell placement then exceed displayed volume limit. Inspect center and edges.

**Expected** · Zero writes. Report requested volume and limit.

**FR** · Sélectionne une zone de huit cases. Prépare une pose puis refuse. Recommence avec une sélection dépassant la limite affichée. Inspecte les bords et le centre.

**Attendu** · Le refus de confirmation produit zéro écriture. Un dépassement indique le volume et la limite.

## SAFE-03

Solo / Solo

**EN** · Save area, recolor, undo, redo, reopen and replace one cell with glass before restore.

**Expected** · Persist by world, dimension and owner. Restore saved blocks without overwriting conflicts. Partial undo permits redo and preserves remaining undo.

**FR** · Sauvegarde une petite zone accessible. Recolore, annule, rétablis. Quitte et rouvre. Change manuellement une case en verre puis demande la restauration. Inspecte les conflits avant de confirmer.

**Attendu** · Conserver la dernière sauvegarde explicite par monde, dimension et joueur après réouverture. Après édition, restaurer les blocs sauvegardés. Détecter une modification concurrente sans l’écraser. Après une annulation partielle, rendre la partie exécutée rétablissable et garder la suite à annuler.

## SAFE-04

Solo / Solo

**EN** · On survival copy try assisted placement with zero then two dust. Record if unavailable.

**Expected** · Reject missing resources. Successful placement consumes one.

**FR** · Sur une copie de survie, garde un support et zéro poudre. Essaie la pose assistée. Ajoute deux poudres, recommence et compte les objets avant et après. Note si le mode entier est indisponible.

**Attendu** · Quand les ressources manquent, refuser la pose automatique. Une réussite ne consomme qu’une unité de poudre.

## INS-01

Solo / Solo

**EN** · Side-lock a 3 RT repeater facing a lamp with another repeater. Inspect then unlock.

**Expected** · Distinguish direction, state, delay and lock.

**FR** · Oriente un répéteur à 3 RT vers une lampe. Alimente son côté avec un autre répéteur orienté vers lui. Vise le premier avec l’inspecteur, puis retire le verrou.

**Attendu** · Sur un répéteur verrouillé, distinguer direction, état, délai et verrouillage.

## INS-02

Solo / Solo

**EN** · Feed repeater from eighth dust. Toggle lever and inspect input and output.

**Expected** · Input 8, output 15 when powered. Observation start shown.

**FR** · Raccorde la huitième poudre de la ligne témoin à l’arrière d’un répéteur. Active le levier, vise la poudre puis le répéteur et sa sortie. Coupe le levier.

**Attendu** · Sur un répéteur actif alimenté à 8, distinguer entrée 8 et sortie 15. Afficher la date de début de l’observation.

## INS-03

Solo / Solo

**EN** · Toggle value, direction, delay and connection overlays separately. Orbit then disable.

**Expected** · Normal view returns without edits.

**FR** · Sur le même montage, active successivement valeurs, directions, délais et connexions. Tourne autour du montage puis désactive tous les calques.

**Attendu** · Activer séparément chaque calque et revenir à la vue normale sans toucher aux blocs.

## INS-04

Solo / Solo

**EN** · Compare solid blocks powered by repeater versus dust. Check piston predictions after update.

**Expected** · Match control. Potential quasi-connectivity labeled as hypothesis.

**FR** · Compare un bloc plein alimenté par un répéteur à un autre alimenté par la poudre. Affiche les zones potentielles près d’un piston et compare au déclenchement réel après mise à jour.

**Attendu** · Comparer à un montage témoin. Une zone potentielle est identifiée comme hypothèse.

## INS-05

Solo / Solo

**EN** · Label points around 2 and 3 RT repeaters. Isolate, compare total to edges and return.

**Expected** · Keep landmarks and distinguish estimated from measured delay.

**FR** · Nomme deux points avant et après deux répéteurs de 2 et 3 RT. Isole le trajet, affiche le délai cumulé puis compare aux fronts mesurés. Reviens en vue normale.

**Attendu** · La vue isolée conserve les repères. Une durée estimée est distinguée d’une durée mesurée.

## MES-01

Solo / Solo

**EN** · Sample 0, 8, 15, 3 at one point. Reset at 3.

**Expected** · Min 0, max 15. Reset starts fresh range.

**FR** · Sur un même point initialement éteint, déplace la source pour avoir 8, 15 puis 3. Lis les extrêmes, remets à zéro à 3 et vérifie le nouvel historique.

**Attendu** · Une acquisition 0, 8, 15, 3 indique 0 et 15 comme extrêmes. Une remise à zéro démarre une nouvelle plage.

## MES-02

Solo / Solo

**EN** · J on dust, name CLK, move to output, disable, change signal, re-enable, hide/show with U and remove with Shift+J. Embed a redstone block at (0,90,0) in a stone floor at Y=90. Turn off remote tracking and hidden readings. From (0.5,91,3.5), aim at the top and press J. Then cover the source with stone.

**Expected** · No physical blocks. Disabling stops sampling and releases subscription. The visible top reads 15. Once covered, the reading is unavailable, never 0.

**FR** · Vise une poudre et appuie sur J. Nomme la sonde CLK, déplace-la vers la sortie, désactive-la puis change le signal. Réactive-la, masque par U, réaffiche et retire par Maj + J en visant la cible. Sur un sol en pierre à Y=90, encastre un bloc de redstone en (0,90,0). Coupe le suivi à distance et la lecture à travers les blocs. Depuis (0.5,91,3.5), vise le dessus et appuie sur J. Couvre ensuite la source de pierre.

**Attendu** · Une sonde sur CLK ne pose aucun bloc. Sa désactivation arrête l’acquisition et libère son abonnement. Face visible, la sonde indique 15. Une fois la source masquée, la mesure devient indisponible, jamais 0.

**[Issue #12](https://github.com/GUIMEXx/Redstone-Studio/issues/12) · 2026-12-30 · 0.9.17 beta · 8dc0e26 + local fix · 3 min 52 s**

[RecessedProbeJourney](../../src/gametest/java/fr/guimex/redstoneengineering/client/instruments/RecessedProbeJourney.java) · Minecraft Java 26.3 · Fabric Loader 0.20.1 · Fabric API 0.170.0+26.3 · Java 25 · Windows.

- **FR** · Régression automatisée ciblée réussie sur monde créatif jetable. Depuis (0.5, 92.62, 3.5) au niveau des yeux, le centre reste masqué. Face supérieure visible, mesure inconnue avant correction puis 15 après. Face opposée refusée, suivi initial autorisé sur face visible et refusé sous la pierre. Sans suivi, source couverte illisible, pierre sans signal à 0, source surélevée à 15. Le test vérifie la visée du client et échantillonne directement la session serveur. La touche J, le rendu des messages FR/EN et le parcours manuel complet restent à vérifier.
- **EN** · Targeted regression passed in a disposable Creative world. From eye position (0.5, 92.62, 3.5), the center remains obstructed. The visible top changed from unknown to 15. The opposite face was rejected. Initial remote tracking succeeded on the visible face and failed under stone. With tracking off, the covered source was unreadable, unpowered stone read 0 and the raised source read 15. This checks client aim and server sampling directly. The J key, FR/EN message rendering and full manual checklist remain unverified.

## MES-03

Solo / Solo

**EN** · Open lesson from repeater and comparator inspection, then return.

**Expected** · Correct articles and previous selection restored.

**FR** · Vise un répéteur puis un comparateur. Depuis leur inspection, ouvre la fiche correspondante et reviens à l’outil précédent.

**Attendu** · Le lien sur un composant ouvre la bonne fiche puis ramène le joueur à sa sélection.

## MES-04

Solo / Solo

**EN** · Generate three pulses, freeze scope, zoom and pan. Toggle circuit then resume.

**Expected** · Recenter stored edge. Simulation continues while view frozen.

**FR** · Dans Oscillo, produis trois impulsions, fige, zoome et déplace la courbe. Pendant le gel, actionne le circuit puis reprends le direct.

**Attendu** · Recentrer un front mémorisé après zoom. Le gel de l’affichage laisse la simulation continuer.

## MES-05

Solo / Solo

**EN** · Mark rises 10 GT apart then capture only one. At 20 GT/s compare markers.

**Expected** · 0.5 s and 2 Hz. Indicate missing period without two matching edges and flag irregular cycles.

**FR** · Place une sonde sur une horloge régulière. Marque deux montées espacées de 10 GT si possible, puis observe une nouvelle acquisition avec une seule montée. À 20 GT/s, 10 GT valent 0,5 s et 2 Hz.

**Attendu** · Comparer la période mesurée à celle des deux repères. En l’absence de deux fronts de même sens, indiquer que la mesure manque.

## MES-06

Solo / Solo

**EN** · Use J before and after a 2 RT repeater. Color CLK and WRITE differently and mark edges.

**Expected** · Same scale. Physical delay 4 GT. Record sampling offset separately.

**FR** · Pose J avant et après un répéteur à 2 RT. Nomme les sondes CLK et WRITE, choisis deux couleurs et marque les deux fronts. Compare à 4 GT de délai physique, en notant le décalage d’échantillonnage.

**Attendu** · Comparer CLK et WRITE sur la même échelle. Délai physique attendu de 4 GT. Noter séparément tout décalage d’échantillonnage.

## MES-07

Solo / Solo

**EN** · Compare 2 GT observer pulse and long pulse against 4 GT threshold. Record gaps.

**Expected** · Flag short pulse if resolution permits, otherwise indicate limitation.

**FR** · Compare une impulsion d’observateur de 2 GT et une impulsion longue avec seuil de 4 GT. Note la résolution et les intervalles non observés.

**Attendu** · Détecter une impulsion plus courte que le seuil déclaré quand la résolution le permet. Sinon, afficher la limite.

## BUS-01

Solo / Solo

**EN** · Probe eight independent lines MSB first. Enable positions 1, 2, 4, 6, 7. Switch base and signed mode.

**Expected** · 11010110 equals 214, D6 and signed −42.

**FR** · Pose huit lignes indépendantes avec levier et sonde, dans l’ordre du poids fort vers le faible. Active 1, 2, 4, 6 et 7 en comptant depuis 1. Change la base et le mode signé.

**Attendu** · Pour 11010110 sur 8 bits, obtenir 214, D6 et −42 en complément à deux.

## BUS-02

Solo / Solo

**EN** · Power last of four channels, reverse reading order, change input and review history.

**Expected** · 0001 becomes 1000. Save bit order with trace.

**FR** · Sur quatre voies n’allume que le dernier bit. Lis le mot, inverse l’ordre, puis change une entrée et consulte l’historique.

**Attendu** · Passer de 0001 à 1000 en inversant l’ordre de lecture. Enregistrer cet ordre avec la trace.

## TMP-01

Solo / Solo

**EN** · In authorized solo freeze clock. Step 1 GT, 1 RT then 5 GT and resume normal speed.

**Expected** · 1 RT advances 2 GT. Controls unavailable without permission.

**FR** · En solo privé, autorise le contrôle temporel, ouvre Temps puis fige une horloge. Note le tick, avance de 1 GT, de 1 RT puis de 5 GT. Reprends la vitesse normale avant de quitter.

**Attendu** · Un pas de 1 RT avance de 2 GT. L’action est indisponible si le monde n’autorise pas le contrôle temporel.

## TMP-02

Solo / Solo

**EN** · Break on CLK rise, toggle, disarm and resume. Repeat with two high probes and bus condition if available.

**Expected** · Log condition and actual stop tick. Check rights before pause.

**FR** · Arme un arrêt sur montée de CLK. Bascule le levier, note le tick, désarme et reprends. Recommence avec deux sondes hautes et une condition de bus si proposée.

**Attendu** · Le déclenchement consigne la condition et le tick d’arrêt réel. Les droits sont vérifiés avant une pause.

## TMP-03

Solo / Solo

**EN** · Step aligned traces 0110 and 0100 sample by sample.

**Expected** · First mismatch at third sample, index 2. Show resolution.

**FR** · Enregistre deux suites alignées 0,1,1,0 et 0,1,0,0. Fige et avance échantillon par échantillon. Cherche le troisième échantillon, indice 2 si la numérotation commence à zéro.

**Attendu** · Sur deux séquences alignées, repérer le premier échantillon divergent, avec sa résolution.

## DIA-01

Solo / Solo

**EN** · Bridge independent lines with dust, diagnose, remove bridge and break one line.

**Expected** · Locate both faults by coordinates.

**FR** · Déclare deux lignes indépendantes. Ajoute une poudre qui les relie et lance le diagnostic. Retire le pont puis coupe une des lignes au milieu. Compare les coordonnées proposées.

**Attendu** · Sur deux lignes déclarées indépendantes, localiser le pont ajouté puis signaler une interruption volontaire.

## DIA-02

Solo / Solo

**EN** · Change DATA inside and outside CLK write window. Compare trace.

**Expected** · Explain first violating transition.

**FR** · Observe CLK et DATA sur deux voies. Définis la fenêtre d’écriture, change DATA pendant cette fenêtre puis hors fenêtre. Compare le premier écart signalé et le tracé.

**Attendu** · Avec une fenêtre d’écriture déclarée, expliquer le premier changement de donnée qui la viole.

## DIA-03

Solo / Solo

**EN** · On copy observe fast torch and chunk boundary line. Disable tracking, leave and return.

**Expected** · Show available history and confidence. No component removal.

**FR** · Sur une copie, observe une torche commutée rapidement puis une ligne à la limite du chargement. Désactive le suivi à distance, éloigne-toi et reviens. Compare les avertissements aux faits observés.

**Attendu** · Afficher l’historique disponible et le degré de confiance. Ne retirer aucun composant.

## DIA-04

Solo / Solo

**EN** · Compare actual OR against expected XOR for 00,01,10,11.

**Expected** · At 11 observe 1 instead of 0. Suggest an experiment.

**FR** · Dans le banc, utilise un OU réel avec les sorties attendues de XOR. Essaye 00, 01, 10 et 11. Pour 11, le OU donne 1 et le XOR attend 0.

**Attendu** · Sur une porte OU attendue comme XOR, retrouver le désaccord pour 11, puis proposer une expérience.

## DIA-05

Solo / Solo

**EN** · Analyze gate, replace inferred input with actual one and recalculate.

**Expected** · Dependent results update.

**FR** · Sélectionne une porte simple. Lance l’étude, échange l’entrée proposée avec une autre entrée réelle et recalcule. Compare les déductions avant et après correction.

**Attendu** · Le joueur peut corriger une entrée déduite. Les résultats dépendants sont recalculés.

## DIA-06

Solo / Solo

**EN** · Scan area, disconnect branch, add isolated repeater and rescan.

**Expected** · Locate anomalies and retain unknowns.

**FR** · Relève une zone, débranche une branche et ajoute un répéteur isolé. Relève à nouveau et compare les deux versions. Vérifie les positions dans le monde.

**Attendu** · Comparer deux versions et associer chaque anomalie à des coordonnées. Les parties inconnues restent visibles.

## DIA-07

Solo / Solo

**EN** · Record TPS, time per tick and memory for one minute idle then one minute clocked.

**Expected** · Show changes with duration and source.

**FR** · Note pendant une minute les ticks par seconde, le temps par tick et la mémoire au repos. Recommence une minute avec l’horloge active. Note la durée et les variations.

**Attendu** · Rejouer un scénario témoin et présenter les variations avec la durée d’acquisition et la source des données.

## DIA-08

Solo / Solo

**EN** · Use distinct probes for four CLK edges and two instruction completions. Repeat synchronized then offset.

**Expected** · Count separately, flag ambiguity and reject identical points.

**FR** · Dans les mesures CPU, affecte CLK et fin d’instruction à deux points différents. Fais quatre fronts CLK et deux fins. Recommence avec deux signaux synchrones puis une fin décalée.

**Attendu** · Compter les validations d’instructions définies par le joueur séparément des fronts d’horloge. Refuser les points identiques et signaler les mesures ambiguës.

## DIA-09

Solo / Solo

**EN** · Compare 1 and 3 RT paths on same edge. Reduce slow path to 2 RT, repeat with gap.

**Expected** · Show path and assumptions. Compare measurements excluding ambiguous edges, gaps and glass descents.

**FR** · Compare deux branches de 1 et 3 RT recevant le même front. Identifie la branche lente, réduis-la à 2 RT et remesure. Essaie ensuite avec un intervalle sans mesure.

**Attendu** · Montrer le chemin et ses délais supposés. Écarter les fronts ambigus, les lacunes et les descentes sur verre. Comparer les temps observés avant et après correction.

## ACA-01

Solo / Solo

**EN** · Search repeater, favorite expert entry, visit another, return via history and resume beginner path.

**Expected** · Direct expert access and beginner progress preserved.

**FR** · Dans l’Académie, cherche « répéteur », ouvre le niveau expert et ajoute un favori. Consulte une autre fiche puis retrouve la première via l’historique.

**Attendu** · Ouvrir directement une fiche experte sans prérequis, puis reprendre le parcours débutant.

## ACA-02

Solo / Solo

**EN** · Read all three repeater levels and reproduce side locking.

**Expected** · Explain range, amplification, delay, locking and a failure.

**FR** · Parcours les trois niveaux du répéteur. Retrouve la portée, le délai et le verrouillage latéral puis reproduis ce dernier sur la ligne témoin.

**Attendu** · La fiche du répéteur explique amplification, délai, verrouillage et un cas de panne.

## ACA-03

Solo / Solo

**EN** · Change demo delay from 1 to 3 RT, advance and close.

**Expected** · Timeline matches diagram. Simulation clearly labeled. World intact.

**FR** · Ouvre une démonstration de délai. Passe de 1 à 3 RT, avance l’animation et compare le schéma à la chronologie. Vérifie le monde après fermeture.

**Attendu** · Modifier un délai dans une démo et actualiser la chronologie. La simulation reste identifiée comme telle.

## ACA-04

Solo / Solo

**EN** · In clock lesson compute 10 GT at 20 GT/s. Follow frequency and edge references then return.

**Expected** · 0.5 s and 2 Hz. No automatic external access.

**FR** · Depuis une leçon d’horloge, calcule la période pour 10 GT à 20 GT/s. Suis le renvoi aux fréquences puis reviens. Valeurs de référence 0,5 s et 2 Hz.

**Attendu** · Calculer la période d’une horloge et retrouver le cours sur les fronts. Aucun accès externe automatique.

## ACA-05

Solo / Solo

**EN** · Place reversed repeater in guided build, show layers, fix manually and advance.

**Expected** · Hint identifies error without building for player.

**FR** · Lance une construction guidée sur terrain vide. Place volontairement un répéteur à l’envers, affiche les couches, corrige à la main puis avance d’une étape.

**Attendu** · Le joueur pose les blocs. Une aide indique une erreur sans construire à sa place.

## ACA-06

Solo / Solo

**EN** · Predict logic output, try wrong answer then alternate equivalent circuit.

**Expected** · Accept equivalent solution where functional checks apply.

**FR** · Choisis un exercice logique. Prédis la sortie, essaie une réponse fausse puis une réalisation différente donnant la même table. Note comment la réussite est jugée.

**Attendu** · Un autre montage satisfaisant la même spécification est accepté quand la validation fonctionnelle le permet.

## ACA-07

Solo / Solo

**EN** · Answer carry 0 for 1+1, request hints, open refresher and correct.

**Expected** · Offer half-adder lesson and allow choice.

**FR** · Dans un exercice d’addition, donne 0 pour la retenue de 1 + 1. Demande les indices un à un et ouvre le rappel proposé. Reviens corriger la réponse.

**Attendu** · Sur une erreur de retenue, proposer le demi-additionneur et laisser le joueur choisir la suite.

## ACA-08

Solo / Solo

**EN** · Export one-question course. Import in free slot, answer and try invalid copy.

**Expected** · Preserve alternative answers and hint restrictions. Reject incompatible formats without replacement.

**FR** · Crée un petit parcours avec une question et sa réponse, exporte-le, importe la copie dans un emplacement libre et réponds. Tente ensuite une copie au format invalide.

**Attendu** · Exporter et réimporter un parcours enseignant avec ses réponses alternatives et ses restrictions d’indices. Refuser les formats incompatibles sans remplacer le pack.

## ACA-09

Solo / Solo

**EN** · Compare beginner and expert hints. Customize and try forbidden tool.

**Expected** · Server restrictions persist across profiles.

**FR** · Compare les aides débutant puis expert. Personnalise un réglage et tente d’employer un outil interdit dans le monde. Contrôle les droits après le changement.

**Attendu** · Les règles du serveur limitent les aides. Un profil de joueur ne réactive pas une solution interdite.

## LAB-01

Solo / Solo

**EN** · Connect two inputs to XOR in Study → Circuit. In Lab wait for settling at each 00,01,10,11.

**Expected** · Observe 0,1,1,0 after configured settling.

**FR** · Dans Étude → Circuit, relie deux entrées à XOR puis à une sortie. Dans Laboratoire, attends la stabilisation à chaque ligne et teste 00, 01, 10, 11 avec résultats 0, 1, 1, 0.

**Attendu** · Les quatre lignes d’une table XOR sont évaluées après stabilisation définie par le concepteur.

## LAB-02

Solo / Solo

**EN** · Pick two 8-bit inputs. Compare equal-size random runs with same seed.

**Expected** · 65,536 possible pairs. Same sampled sequence.

**FR** · Sélectionne deux entrées de 8 bits. Lis le nombre de cas avant lancement. Lance deux séries aléatoires de même taille avec la même graine et compare les premiers couples.

**Attendu** · Afficher 65 536 couples pour deux entrées de 8 bits. Une graine sauvegardée permet de rejouer le même échantillon.

## LAB-03

Solo / Solo

**EN** · Set false expectation at cycle 3, stop on mismatch, correct expectation only and replay.

**Expected** · Stop at first divergence and reproduce same cycle.

**FR** · Introduis une fausse attente au cycle 3, active l’arrêt au premier écart et démarre. Corrige uniquement l’attente puis rejoue ce cycle.

**Attendu** · Interrompre à la première divergence, puis rejouer le même cycle sur la version corrigée.

## LAB-04

Solo / Solo

**EN** · Expect 14 instead of 15 in CPU addition. Export new report and replay on copy.

**Expected** · Include expected, observed, tick and settings. Active program unchanged.

**FR** · Ouvre le programme d’addition du CPU. Demande volontairement 14 en sortie au lieu de 15. Lance le scénario et exporte le rapport dans un nouveau fichier. Ouvre-le.

**Attendu** · Un rapport exporté contient l’attendu, la valeur observée, le tick et les paramètres du test. Rejouer le dernier rapport sur une copie sans modifier le programme actif.

## LOG-01

Solo / Solo

**EN** · Simplify (NOT A AND B AND C) OR (A AND B AND C). Compare truth tables.

**Expected** · B AND C matches all eight rows.

**FR** · Saisis (NON A ET B ET C) OU (A ET B ET C) avec les opérateurs de l’outil. Génère la table puis simplifie. Compare les huit lignes pour les deux expressions.

**Attendu** · La fonction (NON A ET B ET C) OU (A ET B ET C) se réduit à B ET C. Comparer les huit sorties.

## LOG-02

Solo / Solo

**EN** · Compare previous expression with B AND C then B OR C before size and speed.

**Expected** · Check equivalence first. Karnaugh option remains unconfirmed.

**FR** · Compare cette formule à B ET C, puis à B OU C. Vérifie la table avant de consulter la taille et la vitesse annoncées.

**Attendu** · Vérifier l’équivalence avant de comparer les coûts. Karnaugh reste une option pédagogique à confirmer.

## PRJ-01

Solo / Solo

**EN** · Create ALU with output task depending on adder. Finish adder and reopen.

**Expected** · Dependencies and validation states distinguishable.

**FR** · Crée un projet ALU avec une tâche additionneur et une tâche sortie dépendante. Termine la première et rouvre le projet pour vérifier la dépendance.

**Attendu** · Un schéma expose les dépendances d’une ALU et distingue les composants validés de ceux à tester.

## PRJ-02

Solo / Solo

**EN** · Record three wool blocks, replace center, compare versions and export.

**Expected** · Show provenance and center difference. Distinguish additions, removals, changes and unknowns.

**FR** · Enregistre une zone de trois laines, remplace uniquement celle du centre. Fais une deuxième version. Compare, exporte et lis la fiche obtenue.

**Attendu** · Exporter les fiches avec provenance. Comparer deux relevés de la même zone bloc par bloc. Séparer ajouts, retraits, états modifiés et cellules non observables.

## PRJ-03

Solo / Solo

**EN** · Mark module, move 30 blocks, recall guide, toggle ghost and switch dimension.

**Expected** · Navigation places nothing. Teleport requires permission.

**FR** · Crée un repère de module, pars à 30 blocs et rappelle le guidage. Affiche puis coupe le fantôme. Change de dimension et contrôle la destination indiquée.

**Attendu** · Retrouver un module sans placer de blocs. La téléportation dépend d’une permission explicite.

## PRJ-04

Solo / Solo

**EN** · Compare named A and B circuits under identical inputs, duration and conditions.

**Expected** · Both traces and calculation method retained.

**FR** · Relève deux circuits avec les mêmes entrées et la même durée. Nomme les mesures A et B, compare-les et vérifie que les deux séries restent consultables.

**Attendu** · Utiliser mêmes données, durée et conditions. Conserver les deux traces et la méthode de calcul.

## SIM-01

Solo / Solo

**EN** · Build half-adder with XOR sum and AND carry. Move gate, reuse and export/import.

**Expected** · All four input pairs give correct outputs after import.

**FR** · Dans Circuit, relie A et B à XOR pour la somme et à ET pour la retenue. Ajoute deux sorties. Déplace une porte, réutilise le montage et teste les quatre couples.

**Attendu** · Construire un demi-additionneur, le réutiliser et retrouver les quatre résultats après export puis import.

## SIM-02

Solo / Solo

**EN** · Delay output by two units. Play 010 at two speeds and reopen.

**Expected** · Logical sequence and simulated times match. Tick, latches and registers restored paused.

**FR** · Ajoute un délai de deux unités à la sortie du simulateur. Joue la suite 0,1,0 à deux vitesses. Compare ordre et dates simulées, indépendamment du temps réel.

**Attendu** · Rejouer les mêmes entrées à deux vitesses. Conserver la séquence logique. À la réouverture, restaurer le tick, les bascules et les registres en pause.

## SIM-03

Solo / Solo

**EN** · On virtual copy break at output, step one event, inject fault and rewind.

**Expected** · Return to healthy state without world edits. Manual step and reset undoable.

**FR** · Sur une copie du circuit virtuel, pose un arrêt sur la sortie, avance d’un événement, injecte la panne proposée puis remonte au dernier état correct.

**Attendu** · Injecter un défaut dans une copie et revenir au dernier état sain sans modifier le monde. Permettre l’annulation du pas manuel et de la remise à zéro.

## SIM-04

Solo / Solo

**EN** · Align virtual and physical repeater rises. Change only virtual delay.

**Expected** · Locate first divergence and show available event chain.

**FR** · Compare un répéteur simulé et un répéteur réel de même délai. Aligne les montées, modifie uniquement le délai virtuel et repère la première divergence.

**Attendu** · Aligner deux traces, repérer la première divergence et montrer la chaîne d’événements disponible.

## SIM-05

Solo / Solo

**EN** · Convert supported link then unknown component. Inspect before placing and try reverse conversion.

**Expected** · Declare supported subset. Reject ambiguity or request annotation.

**FR** · Essaie la conversion proposée sur une liaison prise en charge puis sur un composant non reconnu. Inspecte le résultat avant tout placement. Essaie le retour vers le schéma.

**Attendu** · Déclarer le sous-ensemble pris en charge. Refuser les éléments ambigus ou demander leur annotation.

## CPU-01

Solo / Solo

**EN** · Load four registers and 32×16 ROM. Compare addresses 0,31,32.

**Expected** · 31 maximum. 32 never overwrites 0.

**FR** · Dans Étude → CPU, ouvre un profil de quatre registres avec ROM de 32 mots de 16 bits. Compare les adresses 0, 31 et 32. Vérifie que 32 ne remplace jamais 0.

**Attendu** · Charger un profil avec quatre registres et une ROM 32 × 16. L’adresse maximale est 31.

## CPU-02

Solo / Solo

**EN** · Break at second demo instruction. Record counter, instruction and register at microsteps.

**Expected** · Effects match full step.

**FR** · Charge la démonstration. Place un arrêt à la deuxième instruction. Avance par micro-étapes en notant compteur, instruction et registre. Compare au pas complet.

**Attendu** · Suivre une instruction identifiée, s’arrêter à son adresse et examiner ses effets sur les registres.

## CPU-03

Solo / Solo

**EN** · Duplicate sample instruction by keyboard, rename UNKNOWN, correct, encode and decode. Try invalid microcode.

**Expected** · Highlight, completion and diagnostics work. Valid instruction round-trips.

**FR** · Ouvre l’assembleur. Duplique une instruction de l’exemple avec le clavier physique, remplace son nom par INCONNU puis corrige-le. Assemble et désassemble. Teste aussi une valeur de microcode invalide.

**Attendu** · Colorer, compléter et diagnostiquer une instruction invalide. Encoder puis décoder une instruction valide.

## CPU-04

Solo / Solo

**EN** · Run CPU demo 10+5. Save under new name, switch programs, return and rerun.

**Expected** · R0 and output show 15. Compare physical circuit.

**FR** · Dans F7 → Étude → CPU, exécute la démonstration 10 + 5. Contrôle R0 et la sortie. Enregistre sous un nom neuf, ouvre un second programme, reviens au premier et relance.

**Attendu** · Exécuter une addition de 10 et 5, contrôler 15 dans le registre cible et comparer au circuit physique.

## CPU-05

Solo / Solo

**EN** · Stop readable test ROM and save words. Preview authorized bit, check address and projection, write, reread neighbors, undo and reread.

**Expected** · Only intended bit changes. Exact original blocks restored including colors.

**FR** · Sur une ROM de test arrêtée et entièrement lisible, sauvegarde les mots. Modifie un seul bit autorisé. Compare l’adresse et la projection, confirme, relis le mot et ses voisins puis annule et relis.

**Attendu** · Prévisualiser les bits modifiés, sauvegarder le contenu initial et vérifier par relecture après écriture.

## NET-01

Solo / Solo

**EN** · Switch between worlds allowing measurement but denying time control in second.

**Expected** · Keep authorized probe and trace on unrelated changes. Revoke pending proposals when sharing ends.

**FR** · Dans deux mondes de test, autorise les mesures mais refuse le temps dans le second. Passe de l’un à l’autre en vérifiant les droits et le fonctionnement d’une sonde.

**Attendu** · Refuser le contrôle du temps sans bloquer les mesures autorisées. Conserver la trace lors d’un changement sans lien avec les mesures. Invalider les propositions en attente après retrait du partage.

## NET-02

Multiplayer / Multijoueur

**EN** · With two authorized players compare server without and with module. Share, revoke, reconnect reader and retry.

**Expected** · Explain client visibility. Unknown data stays unknown. Revoked access denied.

**FR** · Avec deux joueurs autorisés, connecte le client au serveur sans module puis avec module. Partage un projet de test, révoque le droit, reconnecte le lecteur et tente une nouvelle lecture.

**Attendu** · Sur serveur sans module distant, indiquer ce que le client peut réellement observer. Une donnée inaccessible reste inconnue.

## NET-03

Environment / Environnement

**EN** · Start minimal Fabric then add one compatible tool and dependencies per profile. Record versions.

**Expected** · Check placement, selection, rendering or readings. Two AutoDust modes never duplicate placement.

**FR** · Pars du profil Fabric minimal. Ajoute un seul outil compatible et ses dépendances par profil. Pour chacun, note version et résultat. Vérifie pose unique, sélection, rendu ou mesures selon le rôle.

**Attendu** · Vérifier sur une installation minimale puis avec les mods ciblés. Deux modes AutoDust actifs ne doivent pas doubler une action.

## EXT-01

Technical / Technique

**EN** · Load trusted example API component on separate development profile. Observe output, close, remove and restart.

**Expected** · Example works without core edits. Core works alone.

**FR** · Sur un profil de développement séparé, charge l’exemple de composant de l’API indiquée dans le guide. Observe sa sortie, ferme le jeu, retire l’exemple du profil puis rouvre.

**Attendu** · Un exemple externe compatible se charge sans modifier le cœur. Le désactiver rend le cœur autonome.

## EXT-02

Solo / Solo

**EN** · Import valid RE-ASM-1, cancel then confirm. Attempt unknown version.

**Expected** · Validate before confirmation. Rejection preserves previous configuration.

**FR** · Depuis les exemples locaux, importe un profil RE-ASM-1 reconnu. Annule avant confirmation puis recommence et confirme. Essaie une copie dont la version est inconnue. Compare le profil actif.

**Attendu** · Valider les profils d’instructions RE-ASM-1 avant confirmation. Détecter les versions incompatibles et conserver la configuration précédente après un import refusé.

## EXT-03

Deferred / Reporté

**EN** · Deferred. Do not execute scripts. Record unexpected execution requests.

**Expected** · Imported content stays passive. Define permissions and limits before support.

**FR** · Ne lance aucun script. Ce développement est reporté. Un contenu importé doit rester passif. Consigne toute demande d’exécution inattendue.

**Attendu** · Un pack de contenu ne peut pas activer un script automatiquement. Définir les droits et limites avant toute prise en charge.

## ACL-01

Multiplayer / Multijoueur

**EN** · Allow lessons only. Open course, request dust probe and retry after reconnect.

**Expected** · Reader can study but cannot start probes.

**FR** · Avec le compte lecteur, autorise uniquement les fiches. Ouvre un cours, vise une poudre et demande une sonde. Vérifie aussi après reconnexion.

**Attendu** · Accéder aux fiches sans pouvoir déclencher de sonde sur un serveur restreint.

## ACL-02

Multiplayer / Multijoueur

**EN** · Allow measurements on visible points. Hide circuit behind wall. Compare traces, maps and history after revocation.

**Expected** · Timing on allowed points only. Hidden blocks stay undisclosed.

**FR** · Autorise les mesures simples et avancées sur points visibles. Masque un circuit de test derrière un mur puis vise une cible visible. Compare mesures, cartes et historique après révocation.

**Attendu** · Autoriser un chronogramme sur les points accessibles sans dévoiler les blocs cachés.

## ACL-03

Multiplayer / Multijoueur

**EN** · Allow single placement only if supported. Try AutoDust then area fill.

**Expected** · No bulk edits. Remote limits may reject both. Record effective permissions.

**FR** · Si le profil le permet, autorise la pose simple seule puis essaie AutoDust et un remplissage. Sur serveur distant vérifie le plafond réel, qui peut refuser les deux.

**Attendu** · Autoriser AutoDust bloc par bloc et interdire un remplissage de zone.

## ACL-04

Multiplayer / Multijoueur

**EN** · Step virtual lab and attempt unauthorized shared pause while partner watches clock.

**Expected** · Isolated step works. Shared clock continues.

**FR** · Ouvre un laboratoire virtuel et fais un pas. Tente de figer le serveur partagé sans autorisation. L’autre joueur surveille l’horloge du monde.

**Attendu** · Autoriser une expérience isolée sans pouvoir geler le monde partagé.

## ACL-05

Multiplayer / Multijoueur

**EN** · Share one project. Reader tries private project and changing third-party rights. Revoke and reconnect.

**Expected** · Only approved project readable before revocation. No administration or retained access.

**FR** · Autorise le partage d’un seul projet au lecteur. Essaie de lire un projet privé et de modifier les droits d’un tiers. Retire le partage et reconnecte le lecteur.

**Attendu** · Partager un projet approuvé sans pouvoir modifier les droits d’un autre joueur.
