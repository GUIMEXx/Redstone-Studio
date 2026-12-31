# Redstone Studio · 0.9.19-pre.1

[English below](#english) · Minecraft Java 26.3 · Java 25 · Fabric Loader 0.20.1 · Fabric API 0.170.0+26.3

[Téléchargements / Downloads](https://github.com/GUIMEXx/Redstone-Studio/releases) · [Notes FR](docs/releases/0.9.19-pre.1/RELEASE-NOTES-FR.md) · [Release notes EN](docs/releases/0.9.19-pre.1/RELEASE-NOTES-EN.md) · [Changelog](CHANGELOG.md)

## Français

Redstone Studio est un atelier pour construire et étudier des circuits dans Minecraft. En créatif solo, ouvre l’atelier avec **F7**. Pour commencer, trace deux pistes de bus et observe si alimenter un seul fil perturbe son voisin. Tu peux aussi explorer AutoDust, les sondes et la programmation de ROM.

[Routage et bus](docs/ROUTAGE.md) · [Continuité électrique](docs/ELECTRICITE-BUS.md)

**Pré-release expérimentale.** Utilise un monde jetable. La prise en charge complète du multijoueur et la stabilité de la migration ne sont pas établies.

Pour contribuer, commence par la [feuille de route](ROADMAP.md) et les [conditions de contribution](CONTRIBUTING.md). Un rapport reproductible avec le résultat attendu et le résultat observé est utile même sans correctif.

## English

Redstone Studio is a Minecraft workshop for building and studying redstone circuits. Press **F7** in a disposable single-player creative world. Try routing two parallel lines and checking whether powering one affects the other. The workshop also includes AutoDust, probes and ROM programming.

**Experimental pre-release.** Test on a copy of your world. Multiplayer and migration are not fully qualified. Please report reproducible bugs, including expected and observed behavior, or help with the [roadmap](ROADMAP.md). Read the [contribution terms](CONTRIBUTING.md) before submitting code.

## Développement / Development

Windows PowerShell, JDK 25. Avec un cache vide, Gradle télécharge les dépendances. Back up test screenshots before rerunning graphical tests.

| Objectif / Goal | Commande / Command |
|---|---|
| JUnit | `.\\gradlew.bat test` |
| Serveur / Server | `.\\gradlew.bat runGameTest` |
| Client graphique / Graphical client | `.\\gradlew.bat runClientGameTest` |
| JAR | `.\\gradlew.bat jar` |

## Droits et transparence / Rights and transparency

GUIMEX a dirigé le projet et effectué les essais manuels. Codex a généré le code initial. / GUIMEX directed the project and tested it manually. Codex generated the initial code.

[Déclaration IA / AI disclosure](AI_DISCLOSURE.md) · [Conditions / License](LICENSE) · [Mentions / Notices](NOTICE.txt) · [Sécurité / Security](SECURITY.md)

Les éléments précédemment diffusés sous MIT conservent leurs permissions. Previously MIT-licensed material retains its permissions. Other protected material is subject to the applicable custom terms.

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
