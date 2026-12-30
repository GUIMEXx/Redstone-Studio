"""Vérifie les sorties du build et écrit le résumé de Redstone Studio CI."""

import argparse
from collections import Counter
import json
import os
from pathlib import Path
import re
import sys
from xml.etree import ElementTree
from zipfile import BadZipFile, ZipFile
from zlib import error as ZlibError


MANIFEST = Path("src/main/resources/fabric.mod.json")
MOD_ID = "redstoneengineering"
ARCHIVE_NAME = "redstone-studio"
ENTRYPOINTS = {
    "main": "fr.guimex.redstoneengineering.RedstoneEngineering",
    "client": "fr.guimex.redstoneengineering.client.RedstoneEngineeringClient",
}
TEST_CLASS_DIRS = (Path("build/classes/java/test"), Path("build/classes/java/gametest"))
TEST_LIBRARY_PACKAGES = (
    "junit/",
    "org/junit/",
    "org/opentest4j/",
    "org/apiguardian/",
    "org/hamcrest/",
    "net/fabricmc/fabric/api/gametest/",
    "net/fabricmc/fabric/impl/gametest/",
)
JUNIT_HTML = Path("build/reports/tests/test/index.html")
JUNIT_XML = Path("build/test-results/test")
GAMETEST_XML = Path("build/run/gameTest/reports/results.xml")
SUITE_TAGS = {"testsuite", "testsuites"}
CASE_STATUS = {"failure": "failures", "error": "errors", "skipped": "skipped"}


def suite_counts(suite):
    counts = Counter()
    for case in suite.findall("testcase"):
        if not case.get("name"):
            raise ValueError("cas de test sans nom")
        statuses = {CASE_STATUS[child.tag] for child in case if child.tag in CASE_STATUS}
        if len(statuses) > 1:
            raise ValueError(f"statuts incompatibles pour le cas {case.get('name')!r}")
        counts[next(iter(statuses), "passed")] += 1

    # Minecraft utilise un élément testsuite qui contient d'autres testsuite.
    for child in suite:
        if child.tag in SUITE_TAGS:
            counts.update(suite_counts(child))

    expected = {"tests": counts.total()}
    expected.update({status: counts[status] for status in CASE_STATUS.values()})
    for name, count in expected.items():
        reported = suite.get(name)
        if reported is not None and int(reported) != count:
            raise ValueError(f"compteur {name} incohérent ({reported!r}, {count} observé)")
    return counts


def read_reports(label, paths, problems):
    counts = Counter()
    if not paths:
        problems.append(f"{label} : aucun rapport XML trouvé.")
        return None

    try:
        for path in paths:
            root = ElementTree.parse(path).getroot()
            if root.tag not in SUITE_TAGS:
                raise ValueError(f"racine XML inattendue {root.tag!r}")
            counts.update(suite_counts(root))
    except (OSError, ElementTree.ParseError, ValueError) as error:
        problems.append(f"{label} : rapport XML inutilisable ({path}) : {error}")
        return None

    if not counts.total():
        problems.append(f"{label} : aucun cas de test dans les rapports XML.")
    if counts["failures"] or counts["errors"] or counts["skipped"]:
        problems.append(f"{label} : le XML signale des échecs, des erreurs ou des cas ignorés.")
    return counts


def verify_jar(version, problems):
    jar_path = Path("build/libs") / f"{ARCHIVE_NAME}-{version}.jar"
    try:
        with ZipFile(jar_path) as jar:
            names = jar.namelist()
            entries = set(names)
            if len(entries) != len(names):
                raise ValueError("l’archive contient des entrées en double")
            damaged_entry = jar.testzip()
            if damaged_entry is not None:
                raise ValueError(f"entrée corrompue {damaged_entry!r}")
            if MANIFEST.name not in entries:
                raise ValueError("manifeste Fabric principal absent")
            metadata = json.loads(jar.read(MANIFEST.name))
            if not isinstance(metadata, dict) or (metadata.get("id"), metadata.get("version")) != (
                MOD_ID, version
            ):
                raise ValueError("l’identifiant Fabric ou la version du manifeste embarqué est incorrect")

            entrypoints = metadata.get("entrypoints")
            for role, class_name in ENTRYPOINTS.items():
                declarations = entrypoints.get(role) if isinstance(entrypoints, dict) else None
                if not isinstance(declarations, list) or class_name not in declarations:
                    raise ValueError(f"point d’entrée {role} absent ou incorrect dans le manifeste")
                if class_name.replace(".", "/") + ".class" not in entries:
                    raise ValueError(f"classe d’initialisation absente ({class_name})")

            test_classes = {
                path.relative_to(directory).as_posix()
                for directory in TEST_CLASS_DIRS
                for path in directory.rglob("*.class")
            }
            if included_tests := sorted(entries & test_classes):
                raise ValueError(f"classes de test embarquées ({', '.join(included_tests)})")
            # Le mod principal ne déclare aucune dépendance JAR embarquée.
            if included_libraries := sorted(
                name for name in entries
                if name.lower().endswith(".jar") or name.startswith(TEST_LIBRARY_PACKAGES)
            ):
                raise ValueError(f"bibliothèque de test ou archive imbriquée ({included_libraries[0]})")
    except (OSError, BadZipFile, KeyError, RuntimeError, ValueError, ZlibError) as error:
        problems.append(f"JAR principal invalide ou absent ({jar_path}) : {error}")
        return None
    return jar_path


def observed_gradle_version(version_file):
    if version_file is None or not version_file.is_file():
        return None
    for line in version_file.read_text(encoding="utf-8-sig").splitlines():
        match = re.fullmatch(r"Gradle ([\w.+-]+)", line)
        if match:
            return match.group(1)
    return None


def report_row(label, counts):
    if counts is None:
        return f"| {label} | Indisponible | — | — | — | — |"
    return (
        f"| {label} | {counts.total()} | {counts['passed']} | "
        f"{counts['failures']} | {counts['errors']} | {counts['skipped']} |"
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--build-outcome", required=True, choices=("success", "failure", "skipped"))
    parser.add_argument("--java-version")
    parser.add_argument("--gradle-version-file", type=Path)
    args = parser.parse_args()

    problems = []
    try:
        version = json.loads(MANIFEST.read_text(encoding="utf-8"))["version"]
        if not isinstance(version, str) or not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9.+_-]*", version):
            raise ValueError("version incompatible avec le nom du JAR")
    except (OSError, KeyError, TypeError, ValueError) as error:
        problems.append(f"Version de Redstone Studio indisponible : {error}")
        version = None

    junit = read_reports("JUnit", sorted(JUNIT_XML.glob("TEST-*.xml")), problems)
    gametest = read_reports("GameTest", [GAMETEST_XML] if GAMETEST_XML.is_file() else [], problems)
    if not JUNIT_HTML.is_file() or JUNIT_HTML.stat().st_size == 0:
        problems.append(f"Rapport HTML JUnit absent ou vide ({JUNIT_HTML}).")

    jar_path = None
    if args.build_outcome == "success" and version is not None:
        jar_path = verify_jar(version, problems)

    build_status = {"success": "réussie", "failure": "échouée"}.get(args.build_outcome, "non exécutée")
    if args.build_outcome != "success":
        problems.append(f"La commande Gradle est {build_status}.")
    gradle_version = observed_gradle_version(args.gradle_version_file)

    summary = "\n".join([
        "## Redstone Studio CI",
        "",
        f"- Redstone Studio — {version or 'indisponible'}",
        f"- Java (Temurin) — {args.java_version or 'indisponible'}",
        f"- Gradle — {gradle_version or 'indisponible'}",
        f"- Commande `clean build` — {build_status}",
        f"- JAR principal vérifié — {jar_path.name if jar_path else 'indisponible'}",
        f"- Validation des sorties — {'échouée' if problems else 'réussie'}",
        "",
        "| Suite | Cas dans le XML | Réussis | Échecs | Erreurs | Ignorés |",
        "| --- | ---: | ---: | ---: | ---: | ---: |",
        report_row("JUnit", junit),
        report_row("GameTest", gametest),
        "",
    ])
    if summary_path := os.getenv("GITHUB_STEP_SUMMARY"):
        with Path(summary_path).open("a", encoding="utf-8") as summary_file:
            summary_file.write(summary)
    else:
        print(summary)

    for problem in problems:
        print(f"Validation CI — {problem}", file=sys.stderr)
    if problems:
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
