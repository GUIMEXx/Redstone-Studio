package fr.guimex.redstoneengineering.workbench;

import java.util.List;

/** Les anciens carnets associaient la réponse au libellé exact de la question. */
public final class LessonProgress {
    private LessonProgress() {}

    private static final List<List<String>> LEGACY = List.of(
            List.of("6Combien de ticks de jeu (GT) durent 3 ticks redstone (RT) ?", "6How many game ticks (GT) are in 3 redstone ticks (RT)?"),
            List.of("0Quelle est la sortie XOR pour 11 ?", "0What does XOR output for 11?"),
            List.of("11Combien vaut 1011 en décimal non signé ?", "11What is unsigned 1011 in decimal?"),
            List.of("1000Donne 0111 + 0001 sur quatre bits en binaire.", "1000Give 0111 + 0001 as four binary bits."),
            List.of("25Pour 2 ticks hauts et 6 bas, quel pourcentage du temps est haut ?", "25For 2 ticks high and 6 low, what percentage of time is high?"),
            List.of("31Quelle est la dernière adresse d’une ROM de 32 mots ?", "31What is the final address in a 32 word ROM?"),
            List.of("15Quel résultat décimal donne l’addition de 10 et de 5 ?", "15What is 10 plus 5 in decimal?"),
            List.of("2Deux lignes arrivent à 3 et 5 ticks. Quel retard faut-il ajouter à la première pour les aligner ?", "2Two lines arrive after 3 and 5 ticks. How much delay aligns the first one?"),
            List.of("8Une montée toutes les 8 GT (0,4 s). Quelle période en GT ?", "8The signal rises every 8 GT (0.4 s). What is its period in GT?"),
            List.of("1Quelle est la retenue pour 1 + 1 ?", "1Carry for one plus one?"),
            List.of("7Que vaut 12 moins 5 en mode soustraction ?", "7What is 12 minus 5 in subtract mode?"),
            List.of("8Force au huitième fil ?", "8Level on the eighth dust?"),
            List.of("BPour S=1, quelle entrée est transmise ?", "BWhich input passes when S=1?"),
            List.of("31Dernière adresse d’une ROM de 32 mots ?", "31Last address in a 32-word ROM?"),
            List.of("127Plus grand entier positif signé sur huit bits ?", "127Largest positive signed number on eight bits?"),
            List.of("8Combien de GT pour un répéteur réglé à 4 RT (0,4 s) ?", "8How many GT does a repeater set to 4 RT (0.4 s) delay a signal?"));

    public static String key(int index, Course.Lesson lesson) {
        if (index >= 0 && index < LEGACY.size()) return "lesson-v1/" + index + "/" + lesson.answer();
        return lesson.answer() + lesson.question();
    }

    public static boolean completed(int index, Course.Lesson lesson, String saved) {
        return key(index,lesson).equals(saved)
                || index >= 0 && index < LEGACY.size() && LEGACY.get(index).contains(saved);
    }
}
