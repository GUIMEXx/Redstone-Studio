# Redstone Studio 0.9.19-pre.1 · Test plan / Plan de test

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

## [#6](https://github.com/GUIMEXx/Redstone-Studio/issues/6) · ROM miroir / Mirrored ROM · 512

2026-12-30 · 0.9.17 beta · 8dc0e26 + local changes · Windows · Java 25 · Minecraft 26.3 · Fabric Loader 0.20.1 · Fabric API 0.170.0+26.3 · 3 min 50 s

[SingleRomWriteGameTest](../../src/gametest/java/fr/guimex/redstoneengineering/gametest/SingleRomWriteGameTest.java#L85-L98) · [CPU-05](SCENARIOS.md#cpu-05) · [JEU-09](SCENARIOS.md#jeu-09)

**FR** · Régression automatisée ciblée. Le montage initial déclarait 16 banques décodées sans construire les sélecteurs. Le serveur a refusé la grille avant toute modification. Le montage corrigé ajoute les quatre sélecteurs de banque et les six sélecteurs de chaque face pour la paire 0/512, avec un groupe de largeur 1. Deux essais sur mondes jetables ont confirmé le refus sans décodeur puis la réussite avec décodeur. Aucun changement du code du mod. Les scénarios manuels restent indépendants.

**EN** · Targeted automated regression. The original fixture declared 16 decoded banks without building selectors. The server correctly rejected it before any mutation. The corrected single-bit fixture adds four bank selectors and six selectors per side for the 0/512 pair. Two disposable-world runs verified rejection without the decoder and success with it. Production code is unchanged. Manual scenarios remain independent.

| Contrôle / Check | Résultat / Result |
| --- | --- |
| Position / Position | Feet (0.5, 91, 3.5), eyes (0.5, 92.62, 3.5), yaw 180°, pitch 40° |
| Grille / Grid | 1024 × 1, origin (1, 91, 0), inward WEST, word step +2 Z |
| Refus / Rejection | STOPPED, origin, 0/3, 0 changes. Observed at server tick 71 before the fix and tick 70 in the final negative control. |
| Aperçu / Preview | PREVIEW, address 512, one planned change, world unchanged |
| Écriture / Write | DONE, only (−1, 91, 0), repeater WEST, delay 3 |
| Annulation / Undo | RESTORE_PREVIEW → RESTORED, initial snapshot restored |

RomWriter.advance → stationFor → RomStation.open → RomDetector.visibleCell. Without selectors the grid cannot be recognized, so execution stops before RomStation.require. With selectors, the normal owner, tick, grid and position checks apply. Only the mirrored portion of the client test was run via an isolated local entrypoint.

## [#13](https://github.com/GUIMEXx/Redstone-Studio/issues/13) · Reprise après interruption / Interrupted edits

2026-12-30 · 0.9.18 · `feca50f44d85169f631377e45b65133917ef4296` + [test](../../src/gametest/java/fr/guimex/redstoneengineering/builder/RestartRecoveryJourney.java) · Minecraft 26.3 · Java 25.0.5 · Fabric Loader 0.20.1 · Fabric API 0.170.0+26.3. [Extraits horodatés / Timestamped evidence](recovery-13.txt).

**Réussi sur le périmètre ciblé.** Trois processus Minecraft distincts ont utilisé les mêmes données sauvegardées, recopiées dans des répertoires jetables. Le serveur a enregistré le monde entre deux écritures, avant la fin de l’opération. L’interruption est simulée et les redémarrages sont réels. La pile Annuler disparaît au redémarrage. La sauvegarde explicite de zone et le journal ROM permettent une restauration après confirmation.

**Targeted checks passed.** Fresh JVMs reopened disposable copies of flushed checkpoints taken on the server thread. The zone test injects an interruption after A. The ROM test pauses the actual writer after one batch. Session undo resets on restart. Explicit zone backups and ROM history survive. No power loss, torn file, export or purge was tested. SAFE-03 and DAT-02 retain their separate manual status.

`minecraft:overworld` · A (0,151,0) · B (1,151,0) · témoin / sentinel (−1,151,0) = `minecraft:diamond_block` throughout. Wool IDs below use `minecraft:<color>_wool`. All fixture blocks have no state properties. ROM (x = −2…2, y = 151, z = −4…−1), x first, `minecraft:stone` → `minecraft:glass` × 20.

| Étape / Stage | A, B | Résultat observé / Observed |
|---|---|---|
| Initial | red, yellow | Undo unavailable |
| Clean save → reload | blue, blue | 2/2 → restore both → red, yellow |
| Before recording A → reload | blue, yellow | Bloc modifié · 0, 151, 0. No confirmation token |
| Recorded → reload | blue, yellow | 1/2. ROM indices 0…15 match disk journal, 16/20 written, 0 pending. Resume and undo available |
| Manual edit before recovery | emerald_block, yellow | Same conflict, emerald preserved |
| Confirm restore | red, yellow | One zone block and exactly 16 ROM writes. 20 stone, 0 pending, journal complete |
| Second reload | red, yellow | Zone already matches, no eligible ROM operation, 20 stone |
| Independent world, same coordinates | red, yellow | No backup or ROM history |

### Reproduire / Reproduce

PowerShell · JDK 25 · session graphique / graphical session · [sélecteur / selector](recovery.init.gradle). Use a new case ID each time. Local checkpoints stay under `.gradle/recovery/`.

```powershell
$id = [guid]::NewGuid().ToString('N')
try {
    foreach ($phase in 'seed','recover','verify') {
        .\gradlew.bat -I docs/testing/recovery.init.gradle "-Pcase13=$id" "-Pphase13=$phase" runClientGameTest
        if ($LASTEXITCODE) { throw "Échec / Failure ($phase)" }
    }
} finally {
    .\gradlew.bat processGametestResources
}
```
