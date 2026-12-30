# Priorités de la bêta / Beta priorities

1. **ROM miroir / Mirrored ROM.** Reproduire SingleRomWriteGameTest à l’adresse 512. Isoler la visibilité, les coordonnées et le tick. Préserver les contrôles d’accès. Reproduce the preview failure without bypassing access checks.
2. **Bus.** Tester huit fils orientés vers −Y avec un écart de deux blocs. Vérifier chaque sortie puis les huit ensemble. Check each output separately, then all eight together.
3. **Interface / UI.** Comparer les palettes en français et anglais à 960 × 720, échelle 3. Report clipped labels or misaligned clicks.
4. **Endurance.** Sur une copie, relever mémoire et fluidité à 0, 10, 20 et 30 minutes puis après deux minutes au repos. Record memory and responsiveness, including after idle time.

Avant de proposer un grand changement, ouvrir une discussion technique dans une issue. Discuss major changes before implementation.
