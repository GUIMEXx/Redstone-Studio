package fr.guimex.redstoneengineering.lab;

/** Décodeur à horloge manuelle du banc Episode 5. Les positions ignorées restent nulles
 * dans les encodages canoniques. RomListing préserve les autres sous forme .bits. */
public final class EpisodeFive {
    private EpisodeFive() {}

    public static final String PROFILE = """
            16
            NOP 0000 z12
            ADD 0010 r4 r4 r4
            SUB 0011 r4 r4 r4
            NOR 0100 r4 r4 r4
            AND 0101 r4 r4 r4
            XOR 0110 r4 r4 r4
            RSH 0111 r4 z4 r4
            LDI 1000 r4 u8""";

    public static final String DEMO = "LDI R1 8\nADD R1 R1 R2";
}
