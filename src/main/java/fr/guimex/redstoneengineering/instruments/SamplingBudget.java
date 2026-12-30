package fr.guimex.redstoneengineering.instruments;

/** Une acquisition allégée conserve la grille des ticks et marque les lectures omises. */
public final class SamplingBudget {
    private int sustained;
    private volatile boolean limited;

    public boolean limited() { return limited; }

    public boolean skip(long tick, double mspt, float rate, int channels, boolean precise) {
        if (precise || channels < 8 || rate <= 0) {
            limited = false;
            sustained = 0;
            return false;
        }
        double pressure = mspt * rate / 1000;
        boolean change = limited ? pressure < .70 : pressure > .95;
        sustained = change ? sustained + 1 : 0;
        if (sustained >= (limited ? 40 : 20)) {
            limited = !limited;
            sustained = 0;
        }
        return limited && (tick & 1) != 0;
    }
}
