package fr.guimex.redstoneengineering.api;

import java.util.List;
import java.util.function.IntBinaryOperator;
import java.util.function.ToDoubleFunction;
import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;

/**
 * Entrée Fabric « redstoneengineering:tools » pour un mod client installé.
 * Les fonctions doivent être locales, déterministes, rapides et sans effets sur le monde.
 * Elles ne sont évaluées qu'à la demande du joueur.
 */
public interface EngineeringTool {
    /** L'identifiant de chaque contribution est préfixé par celui du mod fournisseur. */
    void register(Registry registry);

    interface Registry {
        /** Reçoit un historique immuable, dans l'ordre des ticks. Une valeur inconnue donne NaN. */
        void instrument(String name, String unit, ToDoubleFunction<List<Frame>> read);

        /** Décrit une porte à deux entrées binaires. Une autre valeur de sortie est refusée. */
        void gate(String name, IntBinaryOperator evaluate);
    }
}
