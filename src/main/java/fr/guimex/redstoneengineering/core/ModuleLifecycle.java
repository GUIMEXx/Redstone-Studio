package fr.guimex.redstoneengineering.core;

import java.util.Objects;

/**
 * État temporaire d'une fonctionnalité, géré sur un seul fil d'exécution par son propriétaire.
 * Le propriétaire traduit les changements du jeu en ouvertures et fermetures de contexte.
 */
public final class ModuleLifecycle {
    public enum State {
        OUT_OF_SESSION,
        DISABLED,
        ACTIVE
    }

    /** Référence propre à une ouverture de contexte. Deux ouvertures donnent deux objets distincts. */
    public static final class Context {
        private Context() {
        }
    }

    private final String id;
    private final Runnable onStop;
    private Context currentContext;
    private boolean active;

    /**
     * Crée une fonctionnalité hors session.
     *
     * @param id identifiant stable choisi au point de composition
     * @param onStop action synchrone qui libère les ressources de l'activation en cours.
     *               Elle peut consulter l'état et doit laisser les transitions au propriétaire.
     * @throws NullPointerException si l'identifiant ou l'action est nul
     * @throws IllegalArgumentException si l'identifiant est vide ou composé d'espaces blancs
     */
    public ModuleLifecycle(String id, Runnable onStop) {
        this.id = Objects.requireNonNull(id, "id");
        if (id.isBlank()) {
            throw new IllegalArgumentException("L’identifiant du module est vide");
        }
        this.onStop = Objects.requireNonNull(onStop, "onStop");
    }

    /** Renvoie l'identifiant fourni à la construction. */
    public String id() {
        return id;
    }

    /** Renvoie l'état courant à partir du contexte et de l'activation. */
    public State state() {
        if (currentContext == null) {
            return State.OUT_OF_SESSION;
        }
        return active ? State.ACTIVE : State.DISABLED;
    }

    /**
     * Ouvre un contexte admissible et désactivé après avoir fermé l'ancien.
     * Le propriétaire appelle cette méthode à l'entrée, au retour de l'éligibilité ou au changement
     * de contexte. Si la libération de l'ancien contexte échoue, l'exception remonte et l'état reste hors session.
     *
     * @return référence du nouveau contexte à joindre aux demandes
     */
    public Context openContext() {
        closeContext();
        currentContext = new Context();
        return currentContext;
    }

    /**
     * Termine le contexte lors d'un départ ou d'une perte d'éligibilité.
     * Une fermeture répétée est sans effet. Une erreur de libération est propagée après la fermeture.
     */
    public void closeContext() {
        currentContext = null;
        stop();
    }

    /**
     * Accepte une demande manuelle pour le contexte admissible courant.
     *
     * @return vrai uniquement si la demande fait passer de désactivé à actif. Un contexte nul,
     *         ancien ou fourni par une autre instance est refusé.
     */
    public boolean activate(Context context) {
        if (context == null || context != currentContext || active) {
            return false;
        }
        active = true;
        return true;
    }

    /**
     * Coupe immédiatement le traitement avant d'appeler l'action de libération.
     *
     * @return vrai si la demande concernait le contexte actif. Si la libération échoue,
     *         l'exception remonte et le module reste désactivé.
     */
    public boolean deactivate(Context context) {
        if (!isActiveIn(context)) {
            return false;
        }
        stop();
        return true;
    }

    /**
     * Exécute une action synchrone uniquement pour le contexte actif courant.
     *
     * @return vrai si l'action a été exécutée avec succès, faux si le contexte est inactif ou invalide
     * @throws NullPointerException si l'action est nulle
     */
    public boolean runIfActive(Context context, Runnable action) {
        Objects.requireNonNull(action, "action");
        if (!isActiveIn(context)) {
            return false;
        }
        action.run();
        return true;
    }

    private boolean isActiveIn(Context context) {
        return active && currentContext == context;
    }

    private void stop() {
        if (active) {
            active = false;
            onStop.run();
        }
    }
}
