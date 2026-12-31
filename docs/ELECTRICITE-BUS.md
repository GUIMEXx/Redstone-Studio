# Puissance et synchronisation des bus

Dans **F7 → Bâtir → Routage et bus → Bus → Paramètres avancés**, cliquer sur **Sortie min.** pour parcourir Auto, puis les valeurs de 2 à 15. Après 15, le bouton revient à Auto. Le changement invalide l’aperçu.

**Auto** garde une sortie active d’au moins 1 sur chaque trajet. Le minimum demandé concerne la dernière poudre à chaque sortie. Une ligne très courte peut ne pas avoir de place pour un répéteur. Ajouter une section droite à plat avant l’arrivée ou diminuer le minimum si le calcul le signale.

## Lire l’aperçu

La puissance prévue est donnée pour une entrée active. Pour plusieurs lignes, la plage va de la plus faible à la plus forte. Le serveur lit la puissance de la poudre en A si elle est active. Si A reste à poser, il prend en compte la perte depuis la poudre active directement en amont dans l’axe du départ. Pour une entrée éteinte ou inconnue, il suppose 15. Une source réelle plus faible peut changer le résultat. Refaire le calcul avec la source active en cas de doute.

Chaque liaison de poudre à poudre perd un niveau, même sur une marche. Le premier fil après un répéteur alimenté reçoit 15. Une dérivation ne divise pas la puissance entre les sorties. Le calcul suit chacun des trajets depuis sa source. Un répéteur supplémentaire peut relever la puissance avant l’arrivée si une position droite et horizontale est disponible. Les extrémités restent libres. Aucun bloc spécial n’est nécessaire.

**Synchroniser les bits** cible la durée du trajet le plus lent après régénération. Le calcul augmente les réglages des répéteurs jusqu’à quatre crans puis ajoute les relais nécessaires sur les sections admissibles. Le serveur vérifie de nouveau le délai total et la puissance finale avant de proposer le plan. Un RT correspond à deux ticks de jeu. La durée réelle en secondes dépend du serveur. L’alignement suppose des entrées simultanées et ne garantit pas la conservation des impulsions brèves.

## Contacts

La continuité d’une poudre ou d’une diode orientée dans l’axe extérieur du port est distinguée d’un contact latéral. Les raccords explicitement sélectionnés restent vérifiés. Examiner les voisins indiqués dans l’aperçu, notamment les diodes latérales capables de verrouiller un relais et les blocs conducteurs alimentés. Un contact signalé nécessite l’accord explicite déjà prévu par l’outil. Le confirmer peut relier des circuits.

Le contrôle est local. Il ne simule ni toutes les mises à jour de blocs ni les futurs changements d’état d’un circuit externe. Le minimum porte sur les plans admissibles trouvés dans le budget de recherche. Un refus ne prouve pas l’impossibilité de tous les autres tracés.
