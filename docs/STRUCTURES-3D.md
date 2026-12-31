# Quatre structures de bus en 3D

Dans un monde de test créatif solo, ouvrir F7 → Bâtir → Routage et bus. Marquer A et B sur les supports du bit 0. Les coordonnées données ici désignent la poudre, un bloc au-dessus des supports. Dans Bus → Réglages avancés, choisir Compact, garder les marches, la création des supports et l’alignement des délais activés. Utiliser une zone vide et chargée. Les modèles supposent une entrée de puissance 15.

## Repère des modèles

F indique l’avant et D la droite quand on regarde vers F. Y monte. A vaut (0, 0, 0) et les triplets se lisent dans l’ordre (F, Y, D). Chaque position reçoit de la poudre ou un répéteur et son support en Y − 1. Pour une marche, dégager la case au-dessus de la poudre la plus basse. Dans la montée alternée, du verre peut occuper ce dégagement. Garder libres les accès au dos de A et devant B. Le pas est mesuré entre poudres.

| F | Axe A et B des tours | Déplacement horizontal des escaliers |
|---|---|---|
| Est | +Z | +X |
| Sud | −X | +Z |
| Ouest | −Z | −X |
| Nord | +X | −Z |

Les deux tours ont A et B à la même verticale. L’axe explicite des bits détermine alors D. Avec le réglage horizontal relatif, F reste l’est. Pour les deux escaliers choisir les axes A et B verticaux +Y. Les valeurs suivantes décrivent les montages de référence en espace libre. Les contraintes du monde peuvent conduire à une autre solution ou à un refus.

## 1 · Montée en verre, B = (0, 48, 0)

Choisir la laine violette et un pas de 2. Le bit i part en (0, 0, 2i). Le motif initial alterne (1, 1, 2i), (0, 2, 2i), (1, 3, 2i). Là où un support opaque couperait la montée, le routeur utilise du verre de la couleur du bit. Les quatre paliers aux hauteurs 10, 20, 30 et 40 décalent la piste de deux cases, alternativement vers −F et +F. Chaque palier reçoit un relais dans le sens du trajet. L’arrivée reprend l’axe initial. Les autres hauteurs utilisent les règles de volées de ladder.

## 2 · Spirale sur laine, B = (0, −24, 0)

Choisir la laine violette et un pas de **3**. Chaque spire utilise deux colonnes latérales, la troisième laisse un intervalle entre voies. Le pas de 2 ne garantit pas cette forme. Pour un bit partant en (0, 0, 3i), un tour haut suit +F, +D, −F, −D en descendant à chaque pas. La recherche peut inverser D pour l’enroulement. Après trois tours, le palier avance deux fois vers −F à hauteur −12, avec un relais au premier pas. Les quatre marches suivantes suivent +D, +F, −D, +F pour rejoindre l’axe. Les deux derniers tours suivent +D, −F, −D, +F. Placer une lampe une case devant B après la pose.

Le palier unique en Compact concerne les dénivelés de 16, 20 ou 24 blocs. Les autres hauteurs gardent le découpage historique. La dernière volée descendante est orientée pour que la poudre rejoigne B vers +F. Un dernier pas latéral pouvait laisser une lampe éteinte malgré une poudre alimentée en B.

## 3 · Escalier descendant, B = (24, −20, 0)

Choisir la laine gris clair, pas 2. Le bit i part en (0, 2i, 0). Les bits impairs commencent par un pas vers +D. Chaque voie avance d’une case à plat, descend dix marches, avance deux cases à plat, descend dix marches et termine à plat. Le relais se trouve au milieu du palier, en (12, 2i − 10, i modulo 2). Les pistes impaires reviennent sur l’axe. Les paliers sont décalés latéralement et en hauteur.

## 4 · Escalier montant, B = (23, 20, 1)

Choisir la laine gris clair, pas 2. Les bits pairs commencent par un pas vers +D. Après un pas à plat et sept marches, chaque ligne atteint un relais en (9, 2i + 7, 1 − i modulo 2), où la coordonnée latérale vaut 1 pour les bits pairs et 0 pour les impairs. Le relais alimente la marche conductrice suivante. Treize marches et la reprise à plat complètent le profil. Les pistes impaires rejoignent la colonne de sortie. Ne pas remplacer le support conducteur après le relais par du verre.

## Dimensions

Pour N voies, dimensions maximales du modèle, supports inclus, en blocs **longueur × largeur × hauteur**. La comparaison prend un escalier classique montant ou descendant d’un bloc par pas, avec N pistes horizontales au pas de 2 et deux pas plats par volée de douze marches au plus. C’est une référence géométrique calculée, sans les adaptateurs nécessaires si les ports changent de disposition.

| Forme | Modèle | Escalier classique de même dénivelé |
|---|---|---|
| Verre +48 | 5 × (2N − 1) × 50 | 57 × (2N − 1) × 50 |
| Spirale −24 | 4 × (3N − 1) × 26 | 29 × (2N − 1) × 26 |
| Escalier −20 | 25 × 2 × (20 + 2N) | 25 × (2N − 1) × 22 |
| Escalier +20 | 24 × 2 × (20 + 2N) | 25 × (2N − 1) × 22 |

Les deux escaliers imbriqués économisent de la largeur au prix d’une hauteur plus grande. Les deux tours reviennent à l’aplomb de A. Ces dimensions excluent sources, lampes et accès extérieurs.

## Vérification

StructureRouteTest vérifie les géométries dans les quatre rotations. StructureJourney compare le tracé du serveur intégré au modèle, relit les blocs et contrôle chaque position de signal après stabilisation, avec 2, 4 et 8 bits. Les essais ne certifient ni les impulsions courtes ni toutes les hauteurs.
