package fr.guimex.redstoneengineering.client.workbench;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Les recherches des cours, des outils et des réglages traitent les accents de la même façon. */
final class ToolSearch {
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}]+");

    private ToolSearch() {}

    static String normalize(String value) {
        String plain = Normalizer.normalize(value, Normalizer.Form.NFD);
        plain = MARKS.matcher(plain).replaceAll("").toLowerCase(Locale.ROOT);
        return SEPARATORS.matcher(plain).replaceAll(" ").strip();
    }

    static boolean matches(String words, String query) {
        if (query.isBlank()) return false;
        String text = normalize(words);
        for (String token : query.split(" ")) if (!text.contains(token)) return false;
        return true;
    }

    static boolean wrench(String term) {
        return matches("multiclé multi clé clé molette wrench souris mouse", term);
    }
}
