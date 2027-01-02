# CPULab · 0.9.19-pre.2

<img src="src/main/resources/assets/redstoneengineering/icon.png" width="112" alt="CPULab">

**CPULab, formerly Redstone Studio**

[English below](#english) · Minecraft Java 26.3 · Java 25 · Fabric Loader 0.20.1 · Fabric API 0.170.0+26.3

[Téléchargements / Downloads](https://github.com/GUIMEXx/CPULab/releases) · [Notes FR](docs/releases/0.9.19-pre.2/RELEASE-NOTES-FR.md) · [Release notes EN](docs/releases/0.9.19-pre.2/RELEASE-NOTES-EN.md) · [Changelog](CHANGELOG.md)

## Français

CPULab est un atelier pour construire et étudier des circuits dans Minecraft. En créatif solo, ouvre l’atelier avec **F7**. Pour commencer, trace deux pistes de bus et observe si alimenter un seul fil perturbe son voisin. Tu peux aussi explorer AutoDust, les sondes et la programmation de ROM.

[Routage et bus](docs/ROUTAGE.md) · [Continuité électrique](docs/ELECTRICITE-BUS.md)

**Mise à jour.** Retire l’ancien JAR de Redstone Studio du dossier `mods` avant d’y placer `CPULab-0.9.19-pre.2.jar`. Les deux utilisent le même identifiant Fabric. Garde tes configurations et sauvegarde tes mondes.

**Pré-release expérimentale.** Utilise un monde jetable. La prise en charge complète du multijoueur et la stabilité de la migration ne sont pas établies.

**Projet open source sous [licence MIT](LICENSE).** Crée un fork pour expérimenter, propose une traduction ou ouvre une pull request. Tu peux aussi [signaler un bug ou proposer une fonctionnalité](https://github.com/GUIMEXx/CPULab/issues/new/choose). Consulte le [guide de contribution](CONTRIBUTING.md) et la [feuille de route](ROADMAP.md).

## English

CPULab is a Minecraft workshop for building and studying redstone circuits. Press **F7** in a disposable single-player creative world. Try routing two parallel lines and checking whether powering one affects the other. The workshop also includes AutoDust, probes and ROM programming.

**Upgrading.** Remove the old Redstone Studio JAR from `mods` before installing `CPULab-0.9.19-pre.2.jar`. Both use the same Fabric ID. Keep your settings and back up your worlds.

**Experimental pre-release.** Test on a copy of your world. Multiplayer and migration are not fully qualified.

**Open source under the [MIT License](LICENSE).** Fork the project to experiment, improve a translation or open a pull request. You can also [report a bug or suggest a feature](https://github.com/GUIMEXx/CPULab/issues/new/choose). See the [contributing guide](CONTRIBUTING.md) and [roadmap](ROADMAP.md).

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

GUIMEX confirme que la texture de la Multiclé a été générée par IA spécialement pour Redstone Studio, sans reprise déclarée de ressource tierce. / GUIMEX confirms that the wrench texture was generated with AI specifically for Redstone Studio and reports no reuse of third-party assets.

[Déclaration IA / AI disclosure](AI_DISCLOSURE.md) · [Conditions / License](LICENSE) · [Mentions / Notices](NOTICE.txt) · [Sécurité / Security](SECURITY.md)

La licence MIT couvre les éléments propres au projet dans cette révision. Les tiers conservent leurs droits. Le wrapper Gradle reste sous [Apache 2.0](gradle/wrapper/LICENSE-2.0.txt). Les versions antérieures conservent leurs licences respectives.

MIT covers the project’s own material in this revision. Third parties retain their rights. The Gradle wrapper remains under [Apache 2.0](gradle/wrapper/LICENSE-2.0.txt). Earlier releases retain their respective licenses.

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
