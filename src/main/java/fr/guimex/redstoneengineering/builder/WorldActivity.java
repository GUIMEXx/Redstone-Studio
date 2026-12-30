package fr.guimex.redstoneengineering.builder;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Travail demandé au serveur intégré depuis le démarrage du processus.
 * Aucun compteur ne dépend de la durée de vie du monde ou du panneau.
 * Les parcours comptent une préparation de chantier ou un lot ROM, même interrompu.
 */
public final class WorldActivity {
    private static final AtomicLong acquisitions = new AtomicLong();
    private static final AtomicLong rays = new AtomicLong();
    private static final AtomicLong scans = new AtomicLong();
    private static final AtomicLong checks = new AtomicLong();

    private WorldActivity() {}

    public record Counts(long acquisitions, long rays, long scans, long checks) {}

    public static void acquisition() { acquisitions.incrementAndGet(); }
    public static void ray() { rays.incrementAndGet(); }
    static void scan() { scans.incrementAndGet(); }
    static void checkReach() { checks.incrementAndGet(); }

    /** À relever entre deux opérations sur le fil du serveur. */
    public static Counts snapshot() {
        return new Counts(acquisitions.get(), rays.get(), scans.get(), checks.get());
    }
}
