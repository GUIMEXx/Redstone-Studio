# Redstone Studio 0.9.19-pre.1 · Routage des bus en 3D

**Passage à la licence MIT.** Le JAR joint à cette pré-release remplace le JAR initial de la 0.9.19-pre.1. La version et le fonctionnement restent inchangés. Les 433 classes compilées sont identiques. Seuls la licence, les mentions et l’identifiant de licence Fabric changent. Vérifie ton téléchargement avec le nouveau fichier `SHA256SUMS.txt`.

Pour obtenir les sources MIT correspondantes, télécharge **redstone-studio-0.9.19-pre.1-MIT-sources.zip** parmi les fichiers joints. Le tag d’origine est inchangé. Les archives « Source code » générées automatiquement par GitHub conservent la révision initiale et son ancienne licence.

**Pré-release expérimentale pour Minecraft Java 26.3.** Sauvegarde ton monde et teste cette version sur une copie en créatif solo. Le multijoueur et la migration depuis les anciennes versions restent à valider.

## Premier essai

Remplace l’ancien JAR dans le dossier `mods` de ton profil par **redstone-studio-0.9.19-pre.1.jar**. Utilise Java 25, Fabric Loader 0.20.1 et Fabric API 0.170.0+26.3. Garde une seule copie du mod.

Ouvre **F7 → Bâtir → Routage et bus**. Avec les mesures activées, utilise la Multiclé pour fixer A par clic gauche et B par clic droit. Commence avec deux bits en Auto. Vérifie l’aperçu et les contacts avant de construire, puis alimente chaque entrée séparément.

## Depuis la 0.9.18

- Le nouveau panneau réunit routage automatique en 3D, aperçu et diagnostic à copier. Choisis une priorité selon le délai, la longueur, l’encombrement, les ressources ou le regroupement des lignes. Le mode Équilibré combine ces critères.
- Dispose **1 à 32 bits** côte à côte ou en pile. Monte sur du verre, descends en spirale ou utilise des escaliers classiques ou compacts. Choisis laine, béton, verre ou terre cuite et personnalise la couleur de chaque bit.
- Dérive tout le bus ou une sélection de bits vers C. Aligne les délais internes des répéteurs sur le bit le plus lent, globalement ou par sortie. Pour raccorder des circuits existants, vérifie la puissance disponible en entrée et celle dont le récepteur a besoin.
- Les grands chantiers avancent par étapes. Suis la progression, mets la pose en pause, reprends-la ou annule les changements. Vérifie les conflits si le monde a changé depuis l’aperçu.

## Limites connues

Les impulsions courtes peuvent s’allonger. Vérifie manuellement les circuits analogiques complexes et les sources ambiguës. Un grand trajet avec passage imposé peut épuiser le budget de calcul même si un bus droit de même largeur fonctionne. Le premier calcul et les annulations importantes peuvent provoquer des ralentissements.

L’adressage ROM reste en qualification. Certains tests graphiques de ROUTE-08 ont échoué et restent à classer. Les essais ciblés du routage ne permettent pas de conclure à la réussite de toute la suite graphique.

Pour [signaler un problème](https://github.com/GUIMEXx/Redstone-Studio/issues), joins les détails du trajet, le résultat attendu et le résultat observé après avoir retiré les informations privées.
