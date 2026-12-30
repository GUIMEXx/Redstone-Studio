# Redstone Studio 0.9.17 · Test plan / Plan de test

[127 scenarios / scénarios](SCENARIOS.md) · [CSV](SCENARIOS.csv) · [Offline tracker / Carnet hors ligne](Player-Tests.html) · [Report / Rapport](REPORT-TEMPLATE.md) · [#4](https://github.com/GUIMEXx/Redstone-Studio/issues/4)

## English

1. Claim a small batch in #4. Start with JEU-01 to JEU-15. There are 126 active cases and one deferred item (EXT-03). Do not run scripts for EXT-03.
2. Use a disposable Minecraft Java 26.3 profile, Java 25, Fabric Loader 0.20.1, Fabric API 0.170.0+26.3 and one mod JAR. Use a private creative flat world unless otherwise specified. Back up before edits. Only test permissions on authorized servers. Report missing tools, fixtures or hardware as blocked.
3. For a reference line, place eight connected dust pieces on solid blocks with a lever powering the first. Verify 15 down to 8. GT = game tick, RT = redstone tick. MES-06 corrects a conflicting expectation in the original checklist. A 2 RT repeater adds 4 GT. Record sampling offsets separately.
4. Download the raw HTML file and open locally. Switch language without losing entries. Export CSV before closing. No automatic storage or upload. Alternatively edit a copy of the CSV. One row per case. English steps condense the French instructions. Key bindings refer to defaults.
5. Record observed behavior and evidence for the same build. A passing automated suite alone cannot close a player case. Post a redacted report in #4 and link individual bugs. Never share credentials, private paths or personal saves.

## Français

1. Réserve un petit lot dans le ticket nº 4. Commence par JEU-01 à JEU-15. Il y a 126 cas actifs et un report, EXT-03. Aucun script à lancer pour ce dernier.
2. Prépare un profil jetable Minecraft Java 26.3 avec Java 25, Fabric Loader 0.20.1, Fabric API 0.170.0+26.3 et un seul JAR du mod. Par défaut, choisis un monde plat créatif privé. Sauvegarde avant toute édition. Teste les droits uniquement sur serveur autorisé. Si un outil, un montage ou du matériel manque, indique « Bloqué ».
3. Pour la ligne témoin, relie huit poudres sur blocs pleins avec un levier alimentant la première. Vérifie les niveaux 15 à 8. GT = tick de jeu, RT = tick de redstone. MES-06 corrige la contradiction du carnet initial. Un répéteur à 2 RT ajoute 4 GT. Note séparément le décalage d’échantillonnage.
4. Télécharge le HTML brut et ouvre-le localement. Les saisies sont conservées au changement de langue. Exporte le CSV avant de fermer. Aucun enregistrement automatique ni envoi. Tu peux aussi remplir une copie du CSV. Les touches indiquées sont celles par défaut.
5. Note observations et preuves pour la même version. Un succès automatisé seul ne valide pas une fiche joueur. Publie un rapport anonymisé dans le ticket nº 4 et relie les bugs individuels. Ne partage ni identifiants, ni chemins privés, ni sauvegardes personnelles.
