# Routage et bus

Dans **F7 → Bâtir → Routage et bus**, choisis A et B, la largeur, le sens des bits et le bloc. La Multiclé permet de fixer A au clic gauche et B au clic droit. Utilise Maj + clic droit pour ajouter C ou répète ce geste sur C pour la retirer. **Voir le trajet** prépare un aperçu. **Construire** confirme la pose.

Clique sur le bloc pour choisir la laine, le béton, le verre ou la terre cuite, puis une couleur. **Confirmer** mémorise le bloc. Les marches qui le demandent utilisent automatiquement le verre de la même couleur. Pour descendre, privilégie un support conducteur. Dans **Paramètres avancés → Couleurs des bits**, choisis une palette automatique ou personnalise chaque bit. Réduire temporairement la largeur conserve les choix des bits masqués.

Les grands aperçus passent automatiquement en construction progressive. La barre compte les modifications réellement posées. Pour le retirer pendant la pose, mets le chantier en pause et choisis **Annuler et restaurer**, puis confirme le retrait après vérification. Pour garder les blocs déjà posés, choisis **Arrêter et garder les blocs** et confirme.

## Stratégies de routage du bus

Dans **F7 → Bâtir → Routage et bus → Bus → Paramètres avancés**, cliquer sur **Mode** pour passer au choix suivant. Le changement invalide l’aperçu. **Auto** reste le mode initial. **Sync**, **Passage imposé** et **Côté imposé** restent disponibles. Le bouton **Synchroniser les bits** est indépendant des six stratégies.

## Comment les candidats sont comparés

Le serveur compare les plans terminés après insertion des répéteurs et éventuelle compensation. Un échec de calcul est écarté dès qu’il existe un plan complet. Parmi les plans complets, le plus petit nombre de risques de contact détectés passe avant les critères du tableau. Les contrôles des supports, des raccordements, de l’aperçu et du monde restent en vigueur. Si la variante X ou Z préférée échoue lors de la préparation des blocs, le serveur essaie l’autre plan complet disponible. Une proposition à risque reste soumise à la confirmation historique. Le classement ne simule pas toute la physique électrique.

Chaque colonne de critères se lit de gauche à droite. Une égalité sur un critère fait passer au suivant. Les valeurs sont à minimiser.

| Français / English | Critères successifs |
|---|---|
| Rapide / Fast | D, L, R, V |
| Court / Short | L, D, R, V |
| Compact / Compact | E, L, D, V, R |
| Économe / Economy | C, D, L, R, V |
| Ordonné / Ordered | V, G, L, D, R |
| Équilibré / Balanced | 8D + 2L + 3V + E + C + G, puis D, L, R, V |

- **D** est le maximum des sommes de crans des répéteurs de chaque ligne, en RT. Si les délais sont alignés, c’est le délai commun estimé. Une ligne longue de faible délai peut gagner en Rapide, même avec plus de 100 cases supplémentaires.
- **L** est la somme des nombres de positions de signal, extrémités comprises, sur les trajets logiques. La source commune de deux trajets apparaît dans les deux longueurs.
- **R** compte les répéteurs prévus. **V** compte chaque changement du vecteur de déplacement en trois dimensions sur une ligne.
- **E** additionne les surfaces des enveloppes par tranche. L’axe longitudinal est celui du plus grand déplacement horizontal de la première ligne, X à égalité. Pour chaque coordonnée longitudinale visitée, la largeur vaut 1 + l’écart latéral maximal et la hauteur vaut 2 + l’écart vertical maximal, support compris. On additionne largeur × hauteur, vides intérieurs inclus. Cela pénalise un détour large localement, même si les extrémités imposent la même boîte globale.
- **G** additionne les écarts latéraux et verticaux de chaque tranche, soit largeur + hauteur − 3. À nombre de virages égal, une dispersion moins importante gagne en Ordonné.
- **C** compte une unité pour une nouvelle poudre, trois pour un nouveau répéteur et une pour un support créé ou remplacé. Une poudre ou un support conservé coûte zéro. Une cellule commune n’est facturée qu’une fois. Ces poids expriment une préférence de construction, sans conversion en ingrédients de fabrication. Tous les matériaux de support ont le même poids.
- L’indice Équilibré valorise un RT comme quatre positions de trajet, puis tient compte de l’espace, du regroupement, des ressources et des virages. Les coefficients sont des choix de conception, sans étalonnage sur un serveur particulier.

À égalité complète, le nombre de lignes, leurs indices, leurs longueurs, les coordonnées dans l’ordre naturel de BlockPos, les crans et enfin le libellé interne du plan départagent les candidats. L’ordre de présentation n’intervient pas.

## Étendue de la recherche

Le classement s’applique aux variantes X/Z et aux coudes comparés pour les ports décalés. La première recherche utilise les pondérations du mode choisi. Pour diversifier les résultats, la seconde recherche générale privilégie la longueur pour Rapide et Ordonné, et limite les virages pour les quatre autres stratégies. Elle conserve la priorité Z. Les critères de choix final restent ceux du joueur. Les modes historiques conservent leurs scores propres.

Les générateurs spécialisés peuvent encore retourner leur première solution valide. Des ports imposés, un axe prioritaire ou une ligne déjà directe peuvent limiter les variantes comparées. La recherche pondérée mémorise un meilleur coût par position, pas toutes les directions d’arrivée et puissances possibles. Elle est bornée et ne garantit aucun optimum global.

Les limites restent de 32 bits et 8 192 cellules. Une recherche dispose initialement de 65 000 expansions, avec des tranches de 1 200 et un plafond cumulé de 156 000 dans le calcul fractionné. Un calcul limité ne démontre pas l’impossibilité du trajet. Un candidat complet déjà disponible peut rester utilisable. La pose et les générateurs 3D sont inchangés.

## Copier des bits vers C

Dans **Routage et bus → Bus**, A alimente B en entier. Viser le support de C puis choisir **Sortie C visée** pour dupliquer le bus. Le préréglage vertical à 8 bits est un bon point de départ. Le choisir avant de désigner C, car il réinitialise les sorties.

Dans **Paramètres avancés**, laisser le champ vide pour tout copier ou saisir des indices à partir de zéro, par exemple `5`, `1-4` ou `0,3,5,12`. Le moteur classe les indices par ordre croissant et compacte la rangée C selon l’axe et le pas de B. Ainsi `2,5` donne A2 → C0 et A5 → C1. Les doublons sont refusés. **Retirer C** rétablit A vers B et efface la sélection. Le panneau **Sorties** répartit les bits sans les dupliquer et conserve les groupes, l’alternance et les tailles personnalisées.

La synchronisation globale, active par défaut avec C, aligne tous les bits des deux sorties sur le délai maximal. Le mode **par sortie** calcule un maximum pour B et un autre pour C. Cela suppose des entrées simultanées. Les réglages de délai propres à une sortie se font après la bifurcation. Chaque trajet inclut le délai des relais communs une fois et la construction ne les pose qu’une fois.

Sur une liaison A–B droite et horizontale sans passage imposé, le moteur essaie de bifurquer à la projection de C. Sinon il peut repartir de A. Il faut une portion droite et plate pour le relais d’isolation sur chaque bras. Les contacts parasites bloquent la pose. L’algorithme ne cherche pas tous les embranchements possibles. Le plafond de cellules compte les deux chemins logiques, y compris leurs parties communes. En cas de manque de place, écarter C ou empiler les bits.

## Construire un bus par sections

Dans **Routage et bus → Bus → Paramètres avancés**, activer **Construire par étapes**. Le calcul inclut les virages, les escaliers et les dérivations que le planificateur peut isoler. Au-delà des 8 192 cellules du routeur général, le mode par sections est demandé automatiquement pour un bus simple. Les positions de A et B sont incluses. Une distance de 300 blocs correspond donc à 301 positions par bit.

- Activer la création des supports. Pour un pas différent à la sortie, choisir **Pas en B**. Tous les blocs du couloir et son voisinage doivent être libres et chargés. Le mod ne force aucun chargement. Laisser les entrées débranchées jusqu'au contrôle final.
- Un passage ou une sortie C peut guider le calcul. Pour des ports personnalisés ou deux pas différents, utiliser un bus simple sans C ni passage. Le remplacement de matériaux et la distribution historique restent dans le routeur général. Avant confirmation, le moteur peut recalculer jusqu’à huit fois autour de blocs rencontrés. Après confirmation, un conflit arrête la pose.
- Vérifier les coordonnées, le nombre de blocs, la puissance et le délai avant de confirmer. Le chantier continue si le panneau est fermé. Le retrouver dans **Routage et bus**. Ajuster le plafond à 16, 32, 64 ou 128 blocs par tick. La pause suspend aussi le calcul.
- Arrêter annule la suite de la pose. Fermer le bilan et utiliser **Annuler** pour retirer la dernière section, même incomplète. Répéter pour remonter le trajet. Un conflit peut empêcher une restauration. L'historique des 12 dernières opérations est celui de la session. Pour reprendre après fermeture, mettre en pause au lieu d’arrêter.

Le serveur calcule un profil électrique complet commun à toutes les voies sur la base d'une entrée de puissance 15. Il utilise les positions absolues des répéteurs, y compris les renforcements de sortie. Les sections de 32 positions couvrent deux périodes ordinaires de régénération, sans remise à zéro du signal. Pour les autres trajets, le moteur calcule la géométrie complète par tranches en dehors du fil serveur. Ce calcul ne reçoit que des paramètres et des coordonnées. Les lectures, contrôles et poses restent sur le serveur. Chaque voie conserve ses positions de répéteurs et les troncs communs ne sont posés qu’une fois. Le plan est limité à 12 288 cellules logiques, avec une distance minimale admissible entre A et B de 1 024 positions au maximum. Le profil droit de 32 bits peut donc couvrir 384 positions. Chaque section contient au plus 1 024 cellules et 2 048 changements. Le contrôle initial et la relecture finale traitent au plus 128 cellules par tick. La cible de 3 ms par tranche est coopérative. La dernière opération Minecraft et l'enregistrement de l'historique peuvent dépasser cette cible.

### Retrouver un chantier

Le chantier en cours est enregistré avec le monde, par joueur et dimension. Après réouverture, charger le couloir et ouvrir **Routage et bus**. Choisir **Vérifier avant reprise**, puis confirmer. Pour revenir au terrain vide, choisir **Vérifier avant retrait** et confirmer le nombre de blocs. L’option **Oublier la reprise et garder les blocs** abandonne le journal sans retirer de blocs.

Les chantiers par sections partent exclusivement de blocs d’air. Le journal conserve les paramètres, la vitesse et le nombre de blocs posés. Pour les formes complexes, les exclusions rencontrées sont conservées et une empreinte de la géométrie est vérifiée avant reprise. Il est remplacé atomiquement et supprimé quand le chantier est terminé. Une panne peut laisser la sauvegarde Minecraft et le journal à des étapes différentes. En cas de divergence, le chantier s’arrête sans écraser les blocs. Examiner les coordonnées indiquées avant de recommencer. Une sauvegarde de chantier ne remplace pas une copie de sécurité du monde.

## Modifier un bus

Couper le signal, fixer A sur le premier fil puis choisir **Bus → Retrouver un bus depuis A**. Pour un bus simple construit en une fois dans l’air, la fiche du monde restitue les réglages. Pour une ligne vanilla droite, le mod cherche l’autre extrémité et les rangées parallèles. En cas de doute, marquer aussi B et indiquer la largeur, l’orientation et le pas. Vérifier les lignes colorées et le nombre de bits avant d’aller plus loin. Une branche inconnue, un circuit actif ou un bloc modifié bloque le retrait. Une reconnaissance ne modifie aucun bloc.

Avec le bus sélectionné, changer les repères, le passage, les couleurs ou les paramètres de C, puis choisir **Tracer le bus**. Le calcul tient compte des emplacements libérés. Seules les différences sont proposées. **Aperçu du retrait** prépare la suppression entière. Les supports vanilla sont conservés. Confirmer dans **Zone**, ou abandonner. **Annuler** et **Rétablir** utilisent l’historique de la session.

Les fiches sont locales au monde, au joueur et à la dimension. Les circuits avec ports personnalisés, remplacement de matériaux, distribution historique ou pose progressive n’ont pas de fiche d’édition automatique. Le mode vanilla ne déduit pas l’appartenance d’une dérivation, d’un croisement ou d’une ligne courbe à partir de sa seule forme.

## Vérification

- JUnit sous Windows avec Java 25 — `.\gradlew.bat test --tests "*builder.*Bus*Test" --tests "*builder.*Route*Test"`.
- Le GameTest client `RouteSelectionJourney` parcourt les menus français et anglais. Sur un monde jetable, il demande les six modes au serveur intégré, mesure le premier front en ticks de jeu et vérifie l’extinction. La suite graphique utilise un répertoire temporaire que Gradle nettoie au lancement. Sauvegarder les captures utiles avant de la relancer.
- Le montage `RouteFixture` propose deux couloirs en pierre de A (−19, 200, 0) à B (19, 200, 0), sans création de supports ni marches. Le couloir de 45 positions impose trois relais et celui de 47 positions en demande deux. Ne pas généraliser ces chiffres à d’autres géométries.
