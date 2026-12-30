package fr.guimex.redstoneengineering.lab;

import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

/** Table de A B C. Le bit d'indice 0 correspond à 000. */
public final class Logic {
    private Logic() {}

    public record Formula(int table, int gates, int depth) {
        public String rows() {
            return new StringBuilder(Integer.toBinaryString(256 | table).substring(1)).reverse().toString();
        }

        public boolean equivalent(Formula other) {
            return table == other.table;
        }
    }

    /** Accepte les noms anglais et français, ainsi que !, &, ^ et |. */
    public static Formula parse(String input) {
        return parse(input,false);
    }

    /** Le XOR décomposé est (A OU B) ET NON (A ET B), avec entrées partagées. */
    public static Formula parse(String input, boolean expandedXor) {
        if (input.length() > 200) throw new IllegalArgumentException("200");
        var parser = new Parser(input,expandedXor);
        var formula = parser.expression(0);
        if (!parser.token.isEmpty()) throw parser.error();
        return formula;
    }

    public static int fromRows(String text) {
        if (!text.matches("[01]{8}")) throw new IllegalArgumentException("000…111");
        return Integer.parseInt(new StringBuilder(text).reverse().toString(), 2);
    }

    /** Cherche une couverture minimale de la table par des produits de littéraux. */
    public static String simplify(int table) {
        if (table < 0 || table > 255) throw new IllegalArgumentException("0…255");
        String[] result = new String[256];
        int[] cost = new int[256];
        Arrays.fill(cost, Integer.MAX_VALUE);
        result[0] = "0";
        cost[0] = 0;
        // Chaque variable est libre, positive ou négative, soit 27 possibilités.
        for (int mask = 0; mask < 8; mask++) {
            for (int value = 0; value < 8; value++) {
                if ((value & ~mask) != 0) continue;
                int cover = 0;
                for (int i = 0; i < 8; i++) {
                    if ((i & mask) == value) cover |= 1 << i;
                }
                if ((cover & ~table) != 0) continue;
                var term = new StringBuilder();
                for (int i = 0; i < 3; i++) {
                    int bit = 4 >> i;
                    if ((mask & bit) == 0) continue;
                    if (!term.isEmpty()) term.append(" & ");
                    if ((value & bit) == 0) term.append('!');
                    term.append("ABC".charAt(i));
                }
                if (term.isEmpty()) term.append('1');
                for (int prev = 0; prev < 256; prev++) {
                    if (result[prev] == null) continue;
                    int next = prev | cover;
                    int candidate = cost[prev] + 1 + Integer.bitCount(mask);
                    if (candidate < cost[next]) {
                        cost[next] = candidate;
                        result[next] = (prev == 0 ? "" : result[prev] + " | ") + term;
                    }
                }
            }
        }
        return result[table];
    }

    public record Cost(int gates, int depth) {}
    public record Comparison(int mismatch, java.util.Optional<Cost> secondMinusFirst, String rows) {}

    public static String abc(int i) { return Integer.toBinaryString(8|i).substring(1); }

    /** N'évalue les gains qu'après comparaison des huit sorties, dans l'ordre ABC. */
    public static Comparison compare(Formula left,Formula right) {
        int mismatch=-1;
        var rows=new StringBuilder("ABC    I   II");
        for (int i=0; i<8; i++) {
            int a=(left.table>>i)&1, b=(right.table>>i)&1;
            if (a!=b && mismatch<0) mismatch=i;
            rows.append('\n').append(abc(i)).append("    ").append(a).append("    ").append(b);
            if (a!=b) rows.append("  Δ");
        }
        var cost=new Cost(right.gates-left.gates,right.depth-left.depth);
        return new Comparison(mismatch,mismatch<0?java.util.Optional.<Cost>of(cost):java.util.Optional.empty(),rows.toString());
    }

    /** Associe chaque terme retenu aux entrées qu'il couvre. */
    public static String groups(int table) {
        if (table==0) return "∅ → 0";
        var out=new StringBuilder();
        for (var term : simplify(table).split("[|]")) {
            int covered=parse(term).table();
            for (int i=0;i<8;i++) if ((covered & 1<<i)!=0) out.append(abc(i)).append(' ');
            out.append("→ ").append(term.strip()).append('\n');
        }
        return out.toString().strip();
    }

    private static final class Parser {
        static final Pattern TOKEN = Pattern.compile("[A-Z]+|.");
        final java.util.regex.Matcher matcher;
        String token;

        final boolean expandedXor;

        Parser(String s, boolean expandedXor) {
            this.expandedXor=expandedXor;
            matcher = TOKEN.matcher(s.toUpperCase(Locale.ROOT));
            advance();
        }

        IllegalArgumentException error() {
            return new IllegalArgumentException(token.isEmpty() ? "…" : token);
        }

        void advance() {
            do {
                token = matcher.find() ? matcher.group() : "";
            } while (!token.isEmpty() && token.isBlank());
            token = switch (token) {
                case "AND", "ET" -> "&";
                case "OU", "OR" -> "|";
                case "NON", "NOT" -> "!";
                case "XOR" -> "^";
                default -> token;
            };
        }

        Formula expression(int min) {
            String first = token;
            if (first.isEmpty()) throw error();
            advance();
            Formula f = switch (first) {
                case "0" -> new Formula(0, 0, 0);
                case "1" -> new Formula(255, 0, 0);
                case "A" -> new Formula(240, 0, 0);
                case "B" -> new Formula(204, 0, 0);
                case "C" -> new Formula(170, 0, 0);
                case "!" -> {
                    var x = expression(3);
                    yield new Formula(255 ^ x.table, x.gates + 1, x.depth + 1);
                }
                case "(" -> {
                    var x = expression(0);
                    if (!token.equals(")")) throw error();
                    advance();
                    yield x;
                }
                default -> throw new IllegalArgumentException(first);
            };
            while (!token.isEmpty()) {
                int precedence = "|^&".indexOf(token);
                if (precedence < min) break;
                advance();
                Formula g = expression(precedence + 1);
                int bits = switch (precedence) {
                    case 0 -> f.table | g.table;
                    case 1 -> f.table ^ g.table;
                    default -> f.table & g.table;
                };
                boolean expanded = expandedXor && precedence == 1;
                f = new Formula(bits, f.gates + g.gates + (expanded?4:1), Math.max(f.depth, g.depth) + (expanded?3:1));
            }
            return f;
        }
    }
}
