package fr.guimex.redstoneengineering.lab;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * Assemblage indépendant du processeur historique et du monde.
 * Première ligne utile : largeur. Puis, par exemple, « CHARGE 001 u3 s8 z2 ».
 * Les champs sont décrits du bit de poids fort au bit de poids faible.
 * u et s consomment un entier, r un registre R0, R1… et z réserve des zéros. Une plage peut être
 * précisée, par exemple u8[1..20]. Le caractère # débute un commentaire.
 * La directive .bits conserve un mot binaire de largeur exacte, même sans opcode reconnu.
 */
public final class Assembler {
    private static final int MAX_WIDTH = 4096;
    private static final int MAX_WORDS = 4096;
    private static final int MAX_RULES = 256;
    private static final int MAX_TEXT = 262144;
    private static final Pattern NAME = Pattern.compile("[\\p{L}_][\\p{L}\\p{N}_]*");
    private static final Pattern BITS = Pattern.compile("[01]+");
    private static final Pattern FIELD = Pattern.compile("([rRuUsSzZ])([0-9]+)(?:\\[([+-]?[0-9]+)\\.\\.([+-]?[0-9]+)])?");
    private static final Pattern TOKEN = Pattern.compile("[^\\s,]+|,", Pattern.UNICODE_CHARACTER_CLASS);

    private static final Pattern REGISTER = Pattern.compile("[rR]([0-9]+)");
    public static final String LDI_SOURCE = "LDI R0 5";
    public static final String LDI_12 = "12\nLDI 0011 r4 u4";
    public static final String LDI_16 = "16\nLDI 0011 r4 u8";

    private Assembler() {}

    /** Adresse à partir de zéro, bits exacts et ligne d'origine à partir de un. */
    public record Word(int address, String bits, int line) {
        public Word {
            if (address < 0 || address >= MAX_WORDS || line < 1 || bits.length() > MAX_WIDTH
                    || !BITS.matcher(bits).matches()) throw new IllegalArgumentException("word");
        }
    }

    /** L'image contient les seules adresses écrites, sans bourrage de la fin de la ROM. */
    public record Image(int width, List<Word> words) {
        public Image {
            if (width < 1 || width > MAX_WIDTH || words.isEmpty() || words.size() > MAX_WORDS)
                throw new IllegalArgumentException("image");
            words = List.copyOf(words);
            for (int i = 0; i < words.size(); i++) {
                Word word = words.get(i);
                if (word.address() != i || word.bits().length() != width)
                    throw new IllegalArgumentException("address/width");
            }
        }
    }

    private record Token(boolean profile, int line, int column, String text) {
        Problem expected(String fr, String en) { return new Problem(this,fr,en); }
    }

    /** Diagnostic localisé dans le texte brut. Ligne et colonne commencent à un. */
    public static final class Problem extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        private final boolean profile;
        private final int line;
        private final int column;
        private final String french;

        private Problem(Token at, String fr, String en) {
            super(format(at,en,false));
            profile = at.profile;
            line = at.line;
            column = at.column;
            french = format(at,fr,true);
        }

        private static String format(Token at, String expected, boolean fr) {
            String found = at.text;
            if (found.isEmpty()) found = fr ? "fin de ligne" : "end of line";
            if (found.length() > 64) found = found.substring(0,64) + "…";
            String origin = at.profile ? (fr ? "Profil" : "Profile") : (fr ? "Programme" : "Program");
            return origin + (fr ? " · ligne " : " · line ") + at.line
                    + (fr ? ", colonne " : ", column ") + at.column
                    + (fr ? " · attendu " : " · expected ") + expected
                    + (fr ? " · trouvé " : " · found ") + found;
        }

        public boolean profile() { return profile; }
        public int line() { return line; }
        public int column() { return column; }
        public String message(boolean french) { return french ? this.french : getMessage(); }
    }

    private record Field(int start, int width, boolean signed, boolean register, BigInteger min, BigInteger max) {
        String operand(BigInteger value) {
            return register ? "R" + value : value.toString();
        }

        Problem registerExpected(Token at) {
            String range = operand(min) + "…" + operand(max);
            return at.expected("registre " + range, "register " + range);
        }

        BigInteger check(BigInteger value, Token at) {
            if (value.compareTo(min) < 0 || value.compareTo(max) > 0) {
                if (register) throw registerExpected(at);
                String range = min + "…" + max;
                throw at.expected("entier " + range, "integer " + range);
            }
            return value;
        }

        String encode(Token token) {
            Token numeric = token;
            if (register) {
                var match = REGISTER.matcher(token.text);
                if (!match.matches()) throw registerExpected(token);
                String digits=match.group(1);
                int start=0;
                while (start+1<digits.length() && digits.charAt(start)=='0') start++;
                if (digits.length()-start>width) throw registerExpected(token);
                numeric = new Token(token.profile,token.line,token.column,digits.substring(start));
            }
            BigInteger value = check(number(numeric,width),token);
            if (value.signum() < 0) value = value.add(BigInteger.ONE.shiftLeft(width));
            String bits = value.toString(2);
            return "0".repeat(width - bits.length()) + bits;
        }
    }

    /** Le masque fixe l'opcode et les champs z. Les plages n'arbitrent jamais deux opcodes. */
    private record Rule(String name, int opcodeWidth, String template, List<Field> fields, BigInteger mask, BigInteger fixed) {
        boolean overlaps(Rule other) {
            return fixed.xor(other.fixed).and(mask).and(other.mask).signum() == 0;
        }

        String encode(List<Token> tokens) {
            int required = fields.size() + 1;
            if (tokens.size() != required) {
                Token at = tokens.size() > required ? tokens.get(required) : after(tokens.getLast());
                throw at.expected(fields.size() + " valeur(s) après le nom", fields.size() + " value(s) after the name");
            }
            StringBuilder result = new StringBuilder(template);
            for (int i = 0; i < fields.size(); i++) {
                Field field = fields.get(i);
                result.replace(field.start,field.start + field.width,field.encode(tokens.get(i + 1)));
            }
            return result.toString();
        }

        String decode(String bits) {
            StringBuilder line = new StringBuilder(name);
            for (Field field : fields) {
                String raw = bits.substring(field.start,field.start + field.width);
                BigInteger value = new BigInteger(raw,2);
                if (field.signed && raw.startsWith("1")) value = value.subtract(BigInteger.ONE.shiftLeft(field.width));
                line.append(" ").append(field.operand(field.check(value,new Token(false,1,field.start + 1,raw))));
            }
            return line.toString();
        }
    }

    private record Profile(int width, Map<String,Rule> rules) {}

    /** Produit une image entière ou lève Problem à la première erreur. */
    /** Le presse-papiers transporte la définition seule, indépendamment du brouillon. */
    public static String exportProfile(String definition) {
        if (definition.length()>30000) throw new IllegalArgumentException("size");
        parse(definition);
        return "RE-ASM-1\n"+definition;
    }

    public static String importProfile(String data) {
        if (!data.startsWith("RE-ASM-1\n")) throw new IllegalArgumentException("RE-ASM-1");
        String definition=data.substring("RE-ASM-1\n".length());
        if (definition.length()>30000) throw new IllegalArgumentException("size");
        parse(definition);
        return definition;
    }

    public static Image assemble(String profile, String source) {
        Profile parsed = parse(profile);
        String[] lines = lines(source,false);
        List<Word> words = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            var tokens = tokens(lines[i],i + 1,false);
            if (tokens.isEmpty()) continue;
            Token first = tokens.getFirst();
            if (words.size() >= MAX_WORDS)
                throw first.expected(MAX_WORDS + " mots maximum", "at most " + MAX_WORDS + " words");
            if (first.text.equalsIgnoreCase(".bits")) {
                if (tokens.size()!=2) {
                    Token at=tokens.size()>2 ? tokens.get(2) : after(first);
                    throw at.expected("un mot binaire","one binary word");
                }
                Token raw=tokens.get(1);
                if (raw.text.length()!=parsed.width || !BITS.matcher(raw.text).matches())
                    throw raw.expected(parsed.width+" bits",parsed.width+" bits");
                words.add(new Word(words.size(),raw.text,first.line));
                continue;
            }
            Rule rule = parsed.rules.get(first.text.toUpperCase(Locale.ROOT));
            if (rule == null) throw first.expected("instruction du profil","instruction from profile");
            words.add(new Word(words.size(),rule.encode(tokens),first.line));
        }
        if (words.isEmpty()) throw new Token(false,1,1,"").expected("une instruction","an instruction");
        return new Image(parsed.width,words);
    }

    /** Vérifie le mot entier, y compris les zéros imposés, puis rend une instruction réassemblable. */
    public static String decode(String profile, String bits) {
        return decode(parse(profile),bits);
    }

    /** Un seul profil analysé pour une lecture. Les mots bruts restent distincts des instructions valides. */
    static UnaryOperator<String> decoder(String profile,int width) {
        Profile parsed=parse(profile);
        if (parsed.width!=width) throw new Token(true,1,1,Integer.toString(parsed.width))
                .expected(width+" bits",width+" bits");
        return bits -> decode(parsed,bits);
    }

    /** Un seul contrôle du profil pour tous les mots d’une mémoire enregistrée. */
    public static void validate(String profile, Image image) {
        Profile parsed = parse(profile);
        for (Word word : image.words()) decode(parsed,word.bits());
    }

    /** Rôle du bit, avec le même profil et les mêmes masques que le désassemblage. */
    public enum BitRole { OPCODE, REGISTER, VALUE, PADDING, UNKNOWN }

    public static BitRole role(String profile,String bits,int weight) {
        if (weight<0 || weight>=bits.length() || !BITS.matcher(bits).matches()) return BitRole.UNKNOWN;
        try {
            var parsed=parse(profile);
            if (parsed.width!=bits.length()) return BitRole.UNKNOWN;
            int index=bits.length()-1-weight;
            var word=new BigInteger(bits,2);
            for (Rule rule:parsed.rules.values()) {
                if (!word.and(rule.mask).equals(rule.fixed)) continue;
                for (Field field:rule.fields) if(index>=field.start && index<field.start+field.width)
                    return field.register ? BitRole.REGISTER : BitRole.VALUE;
                return index<rule.opcodeWidth?BitRole.OPCODE:BitRole.PADDING;
            }
        } catch(Problem invalid) { return BitRole.UNKNOWN; }
        return BitRole.UNKNOWN;
    }

    private static String decode(Profile parsed, String bits) {
        Token at = new Token(false,1,1,bits);
        if (bits.length() != parsed.width || !BITS.matcher(bits).matches())
            throw at.expected(parsed.width + " bits",parsed.width + " bits");
        BigInteger word = new BigInteger(bits,2);
        for (Rule rule : parsed.rules.values()) {
            if (word.and(rule.mask).equals(rule.fixed)) return rule.decode(bits);
        }
        throw at.expected("code d’instruction connu et bits libres à zéro","known instruction code and unused bits set to zero");
    }

    /** Propose des lignes valides. Une saisie incorrecte n'est jamais écrasée par une suggestion. */
    public static List<String> complete(String profile, String line) {
        if (line.length() > MAX_TEXT || line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0) return List.of();
        try {
            Profile parsed = parse(profile);
            int hash = line.indexOf('#');
            String code = hash < 0 ? line : line.substring(0,hash);
            if (hash >= 0 && code.isBlank()) return List.of();
            boolean comma = code.stripTrailing().endsWith(",");
            var tokens = tokens(comma ? code.substring(0,code.lastIndexOf(',')) : code,1,false);
            if (comma && tokens.isEmpty()) return List.of();
            String prefix = tokens.isEmpty() ? "" : tokens.getFirst().text.toUpperCase(Locale.ROOT);
            int supplied = Math.max(0,tokens.size() - 1);
            List<String> suggestions = new ArrayList<>();
            for (Rule rule : parsed.rules.values()) {
                if (!rule.name.startsWith(prefix) || supplied + (comma ? 1 : 0) > rule.fields.size()) continue;
                StringBuilder candidate = new StringBuilder(code.substring(0,code.length() - code.stripLeading().length()));
                candidate.append(rule.name);
                try {
                    for (int i = 0; i < rule.fields.size(); i++) {
                        Field field = rule.fields.get(i);
                        if (i < supplied) {
                            Token value = tokens.get(i + 1);
                            field.encode(value);
                            candidate.append(" ").append(value.text);
                        } else candidate.append(" ").append(field.operand(BigInteger.ZERO.max(field.min).min(field.max)));
                    }
                } catch (Problem invalidOperand) {
                    continue;
                }
                if (hash >= 0) candidate.append(" ").append(line.substring(hash));
                suggestions.add(candidate.toString());
            }
            return List.copyOf(suggestions);
        } catch (Problem invalidDraft) {
            return List.of();
        }
    }

    private static Profile parse(String profile) {
        String[] lines = lines(profile,true);
        int width = 0;
        Map<String,Rule> rules = new LinkedHashMap<>();
        for (int i = 0; i < lines.length; i++) {
            var tokens = tokens(lines[i],i + 1,true);
            if (tokens.isEmpty()) continue;
            Token first = tokens.getFirst();
            if (width == 0) {
                if (tokens.size() > 1) throw tokens.get(1).expected("largeur seule","width alone");
                width = width(first,first.text);
                continue;
            }
            String name = first.text.toUpperCase(Locale.ROOT);
            if (!NAME.matcher(name).matches()) throw first.expected("nom d’instruction","instruction name");
            if (rules.containsKey(name)) throw first.expected("nom unique","unique name");
            if (rules.size() >= MAX_RULES)
                throw first.expected(MAX_RULES + " instructions maximum","at most " + MAX_RULES + " instructions");
            if (tokens.size() < 2) throw after(first).expected("code d’instruction en 0 et 1","instruction code in zeros and ones");
            Token opcode = tokens.get(1);
            if (!BITS.matcher(opcode.text).matches() || opcode.text.length() > width)
                throw opcode.expected("code de l’instruction sur 1 à " + width + " bits","instruction code of 1 to " + width + " bits");
            Rule rule = rule(width,name,tokens);
            for (Rule other : rules.values()) {
                if (rule.overlaps(other))
                    throw opcode.expected("code distinct de " + other.name,"code distinct from " + other.name);
            }
            rules.put(name,rule);
        }
        Token end = new Token(true,lines.length,lines[lines.length - 1].length() + 1,"");
        if (width == 0) throw end.expected("largeur du mot","word width");
        if (rules.isEmpty()) throw end.expected("une instruction","an instruction");
        return new Profile(width,rules);
    }

    private static Rule rule(int width, String name, List<Token> tokens) {
        StringBuilder bits = new StringBuilder(tokens.get(1).text);
        StringBuilder mask = new StringBuilder("1".repeat(bits.length()));
        List<Field> fields = new ArrayList<>();
        for (int i = 2; i < tokens.size(); i++) {
            Token token = tokens.get(i);
            var match = FIELD.matcher(token.text);
            if (!match.matches()) throw token.expected("type de valeur (r, u, s ou z) suivi du nombre de bits","value type (r, u, s or z) followed by its bit count");
            int size = width(token,match.group(2));
            if (bits.length() + size > width) throw token.expected(width + " bits maximum","at most " + width + " bits");
            char type = Character.toLowerCase(token.text.charAt(0));
            if (type == 'z') {
                if (match.group(3) != null) throw token.expected("remplissage sans plage","padding without range");
            } else {
                boolean signed = type == 's';
                BigInteger limit = BigInteger.ONE.shiftLeft(signed ? size - 1 : size);
                BigInteger min = signed ? limit.negate() : BigInteger.ZERO;
                BigInteger max = limit.subtract(BigInteger.ONE);
                if (match.group(3) != null) {
                    BigInteger lo = number(new Token(true,token.line,token.column + match.start(3),match.group(3)),size);
                    BigInteger hi = number(new Token(true,token.line,token.column + match.start(4),match.group(4)),size);
                    if (lo.compareTo(min) < 0 || hi.compareTo(max) > 0 || lo.compareTo(hi) > 0)
                        throw token.expected("plage croissante dans " + min + "…" + max,
                                "ascending range within " + min + "…" + max);
                    min = lo;
                    max = hi;
                }
                fields.add(new Field(bits.length(),size,signed,type=='r',min,max));
            }
            mask.append((type == 'z' ? "1" : "0").repeat(size));
            bits.append("0".repeat(size));
        }
        if (bits.length() != width)
            throw after(tokens.getLast()).expected(width + " bits, ajoute z" + (width - bits.length()),
                    width + " bits, add z" + (width - bits.length()));
        return new Rule(name,tokens.get(1).text.length(),bits.toString(),fields,new BigInteger(mask.toString(),2),new BigInteger(bits.toString(),2));
    }

    private static BigInteger number(Token token, int width) {
        String value = token.text;
        int sign = value.startsWith("-") || value.startsWith("+") ? 1 : 0;
        int radix = value.regionMatches(true,sign,"0x",0,2) ? 16
                : value.regionMatches(true,sign,"0b",0,2) ? 2 : 10;
        int start = sign + (radix == 10 ? 0 : 2);
        while (start + 1 < value.length() && value.charAt(start) == '0') start++;
        if (value.length() - start > width) throw token.expected("entier sur " + width + " bits",width + "-bit integer");
        if (start >= value.length() || value.charAt(start) == '-' || value.charAt(start) == '+')
            throw token.expected("entier","integer");
        try {
            BigInteger n = new BigInteger(value.substring(start),radix);
            return value.startsWith("-") ? n.negate() : n;
        } catch (NumberFormatException invalid) {
            throw token.expected("nombre en base 10, en hexadécimal (0x) ou en binaire (0b)","decimal, hexadecimal (0x) or binary (0b) number");
        }
    }

    private static int width(Token token, String value) {
        try {
            int n = Integer.parseUnsignedInt(value);
            if (n > 0 && n <= MAX_WIDTH) return n;
        } catch (NumberFormatException invalid) {
            // Le diagnostic du profil localise aussi les dépassements de capacité.
        }
        throw token.expected("largeur de 1 à " + MAX_WIDTH,"width from 1 to " + MAX_WIDTH);
    }

    private static String[] lines(String text, boolean profile) {
        if (text.length() > MAX_TEXT)
            throw new Token(profile,1,1,Integer.toString(text.length()))
                    .expected(MAX_TEXT + " caractères maximum","at most " + MAX_TEXT + " characters");
        return text.split("\\r\\n|\\r|\\n",-1);
    }

    private static List<Token> tokens(String line, int index, boolean profile) {
        int comment = line.indexOf('#');
        var lexer = TOKEN.matcher(comment < 0 ? line : line.substring(0,comment));
        List<Token> result = new ArrayList<>();
        Token comma = null;
        while (lexer.find()) {
            Token token = new Token(profile,index,lexer.start() + 1,lexer.group());
            if (token.text.equals(",")) {
                if (result.isEmpty() || comma != null) throw token.expected("élément avant la virgule","value before comma");
                comma = token;
            } else {
                result.add(token);
                comma = null;
            }
        }
        if (comma != null) throw after(comma).expected("élément après la virgule","value after comma");
        return result;
    }

    private static Token after(Token token) {
        return new Token(token.profile,token.line,token.column + token.text.length(),"");
    }
}
