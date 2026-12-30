package fr.guimex.redstoneengineering.core;

import org.jspecify.annotations.NonNull;

import java.util.EnumSet;
import java.util.Set;

/** Restrictions locales supplémentaires pour la partie privée en cours.
 * Elles ne confèrent jamais des droits Minecraft ou des privilèges sur un serveur. */
public final class Permissions {
    public enum Right { STUDY, MEASURE, ADVANCED, HIDDEN, PLACE, BULK, TIME, LAB, ADMIN, SHARE }

    private static final Set<@NonNull Right> DEFAULTS = Set.of(Right.STUDY, Right.MEASURE, Right.ADVANCED,
            Right.PLACE, Right.LAB);
    private static volatile Set<@NonNull Right> enabled = DEFAULTS;

    private static volatile long revision;
    private static volatile long measurementRevision;
    private static volatile long placementRevision;

    public static long placementRevision() { return placementRevision; }

    /** Une révocation puis réattribution entre deux ticks doit casser la trace. */
    public static long measurementRevision() { return measurementRevision; }

    private static int measurements() {
        return (allowed(Right.MEASURE)?1:0) | (allowed(Right.ADVANCED)?2:0);
    }
    private static final int LOCAL = (1<<Right.STUDY.ordinal()) | (1<<Right.MEASURE.ordinal())
            | (1<<Right.ADVANCED.ordinal()) | (1<<Right.PLACE.ordinal()) | (1<<Right.BULK.ordinal())
            | (1<<Right.TIME.ordinal()) | (1<<Right.LAB.ordinal());
    private static volatile int limit = LOCAL;


    private Permissions() {}

    public static int localMask(String value) {
        try {
            int mask=Integer.parseInt(value);
            return (mask & ~Permissions.localRights())==0 ? mask : 0;
        } catch (NumberFormatException invalid) { return 0; }
    }

    public static int localRights() { return LOCAL; }

    public static long revision() { return revision; }

    public static boolean allowed(Right right) {
        return enabled.contains(right) && (limit & bit(right)) != 0;
    }

    public static int bit(Right right) { return 1 << right.ordinal(); }
    public static int selected() {
        int mask=0;
        for (var right:enabled) mask |= bit(right);
        return mask;
    }

    /** Les droits réseau en lecture n’accordent jamais une écriture du monde. */
    public static synchronized void restrict(int ceiling, int choices) {
        apply(networkMask(ceiling) & ~NO_HINTS,choices);
    }

    public static final int NO_HINTS=1<<10;

    public static int networkMask(int ceiling) {
        // Une décision réseau ne doit jamais pouvoir ouvrir les droits réservés au monde privé.
        int remote=bit(Right.STUDY)|bit(Right.LAB)|bit(Right.MEASURE)|bit(Right.ADVANCED)
                |bit(Right.SHARE)|bit(Right.ADMIN);
        if ((ceiling & ~(remote|NO_HINTS))!=0
                || (ceiling & bit(Right.ADVANCED))!=0 && (ceiling & bit(Right.MEASURE))==0) ceiling=0;
        return ceiling;
    }

    private static void apply(int ceiling,int choices) {
        var next=EnumSet.noneOf(Right.class);
        int before=measurements();
        boolean couldPlace=allowed(Right.PLACE);
        limit=ceiling;
        for (var right:Right.values()) if ((choices & bit(right))!=0) next.add(right);
        enabled=Set.copyOf(next);
        if (before!=measurements()) measurementRevision++;
        if (couldPlace!=allowed(Right.PLACE)) placementRevision++;
        revision++;
    }

    public static synchronized void privateWorld(int choices) {
        apply(LOCAL,choices);
    }

    /** Le serveur lit un instantané immuable, y compris si tous les droits ont été retirés. */
    public static synchronized void toggle(@NonNull Right right) {
        if (right == Right.HIDDEN || right == Right.ADMIN || right == Right.SHARE) {
            return;
        }
        var copy = EnumSet.noneOf(Right.class);
        copy.addAll(enabled);
        if (!copy.remove(right)) {
            copy.add(right);
        }
        enabled = Set.copyOf(copy);
        if (right==Right.MEASURE || right==Right.ADVANCED) measurementRevision++;
        if (right==Right.PLACE) placementRevision++;
        revision++;
    }

    public static synchronized void reset() {
        enabled = DEFAULTS;
        limit = LOCAL;
        placementRevision++;
        measurementRevision++;
        revision++;
    }
}
