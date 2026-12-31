# Puissance et synchronisation des bus

Pour fixer les repères, régler l’empilement ou gérer une copie vers C, consulte le [guide du routage](ROUTAGE.md).

Dans **F7 → Bâtir → Routage et bus → Bus → Paramètres avancés**, cliquer sur **Sortie min.** pour parcourir Auto, puis les valeurs de 2 à 15. Après 15, le bouton revient à Auto. Le changement invalide l’aperçu.

**Auto** garde une sortie active d’au moins 1 sur chaque trajet. Le minimum demandé concerne la dernière poudre à chaque sortie. Une ligne très courte peut ne pas avoir de place pour un répéteur. Ajouter une section droite à plat avant l’arrivée ou diminuer le minimum si le calcul le signale.

## Lire l’aperçu

La puissance prévue est donnée pour une entrée active. Pour plusieurs lignes, la plage va de la plus faible à la plus forte. Le serveur lit la puissance de la poudre en A si elle est active. Si A reste à poser, il prend en compte la perte depuis la poudre active directement en amont dans l’axe du départ. Pour une entrée éteinte, il recherche un répéteur ou une source en amont et déduit les pertes jusqu’à A. Si la source reste inconnue, le détail indique que la valeur 15 est une hypothèse. Refaire le calcul avec la source active en cas de doute.

**Puissance requise en entrée (max.)** indique le plus grand des seuils nécessaires aux différents bits. Si un fil existant est éteint et que la source est inconnue, le routeur peut avancer le premier répéteur sur un trajet plat sans dérivation. Il conserve le délai, la portée jusqu’au relais suivant et le niveau demandé en sortie. Cette précaution ne garantit pas que la source fournira la puissance nécessaire.

Le réglage **Sortie min.** constitue un plancher. Sur un raccord à de la poudre existante, le routeur recherche la prochaine diode dans le sens du signal sur les sorties B et C. Avec cinq poudres après B avant un répéteur, il faut au moins 6 en B pour que la cinquième poudre reçoive 1. Avec quinze poudres après B, même une sortie à 15 ne suffit plus. Il faut alors rapprocher le point de raccordement ou intervenir manuellement sur le circuit existant.

L’analyse se limite à 48 positions de poudre et 16 pas par port et par direction. Un embranchement, une source analogique, un secteur déchargé ou la fin de la zone examinée peuvent laisser une incertitude. Les maxima de puissance requise et les minima de puissance disponible affichés pour un bus peuvent concerner des bits différents. La validation les compare ligne par ligne. Le nombre de relais de raccordement décrit les relais de portée aux extrémités du plan proposé. Ils sont déjà compris dans le total.

Chaque liaison de poudre à poudre perd un niveau, même sur une marche. Le premier fil après un répéteur alimenté reçoit 15. Une dérivation ne divise pas la puissance entre les sorties. Le calcul suit chacun des trajets depuis sa source. Un répéteur supplémentaire peut relever la puissance avant l’arrivée si une position droite et horizontale est disponible. Les extrémités restent libres. Aucun bloc spécial n’est nécessaire.

**Synchroniser les bits** cible la durée du trajet le plus lent après régénération. Le calcul augmente les réglages des répéteurs jusqu’à quatre crans puis ajoute les relais nécessaires sur les sections admissibles. Le serveur vérifie de nouveau le délai total et la puissance finale avant de proposer le plan. Un RT correspond à deux ticks de jeu. La durée réelle en secondes dépend du serveur. L’alignement suppose des entrées simultanées et ne garantit pas la conservation des impulsions brèves.

## Contacts

La continuité d’une poudre ou d’une diode orientée dans l’axe extérieur du port est distinguée d’un contact latéral. Les raccords explicitement sélectionnés restent vérifiés. Examiner les voisins indiqués dans l’aperçu, notamment les diodes latérales capables de verrouiller un relais et les blocs conducteurs alimentés. Un contact signalé nécessite l’accord explicite déjà prévu par l’outil. Le confirmer peut relier des circuits.

Sur deux étages espacés de deux blocs, une poudre directement sous le support de la sortie ne touche pas le dernier répéteur du bit supérieur. Le routeur vérifie les deux ports et le support avant d’écarter ce signalement. Une liaison latérale peut toujours nécessiter une confirmation.

Le contrôle est local. Il ne simule ni toutes les mises à jour de blocs ni les futurs changements d’état d’un circuit externe. Le minimum porte sur les plans admissibles trouvés dans le budget de recherche. Un refus ne prouve pas l’impossibilité de tous les autres tracés.
