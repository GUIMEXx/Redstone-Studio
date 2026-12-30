package fr.guimex.redstoneengineering.lab;

/** Mesure locale hors du jeu. Ne fixe aucun seuil dépendant du matériel dans JUnit. */
public final class BenchTiming {
    private BenchTiming() {}

    public static void main(String[] args) {
        for (int samples : new int[]{0, 65536}) {
            var plan = new Bench.Plan(8, Bench.Operation.ADD, Bench.Operation.ADD, 255, 255, 987654321L, samples, 16);
            for (int trial = 0; trial < 10; trial++) {
                long start = System.nanoTime();
                var report = Bench.run(plan);
                long elapsed = System.nanoTime() - start;
                System.out.printf("n=%d %d pairs %.3f ms%n", samples, report.tested(), elapsed / 1e6);
            }
        }
    }
}
