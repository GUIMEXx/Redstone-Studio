package fr.guimex.redstoneengineering.client.workbench;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Démonstration ralentie, strictement locale. */
final class Tutorial {
    private int step, frame;
    private long started;
    private boolean playing;

    private int frame() {
        return playing ? (int)((frame + (System.nanoTime() - started) / 400_000_000L) % 8) : frame;
    }

    void pause() {
        frame = frame();
        playing = false;
    }

    private String signal() {
        int tick = frame();
        String input = tick < 4 ? "15" : "00";
        String output = tick >= 2 && tick < 6 ? "15" : "00";
        return tr("Pas ", "Step ") + (tick + 1) + "/8  " + tr("Entrée ", "Input ") + input + " → " + tr("Sortie ", "Output ") + output;
    }

    void show(Panel p) {
        p.heading((step + 1) + "/3 · " + tr("Premiers pas", "First steps"));
        switch (step) {
            case 0 -> p.text(tr("En créatif solo, pose un levier, de la poudre et un répéteur en ligne. Oriente la flèche vers la sortie. Clique droit pour atteindre 2 RT (0,2 s).",
                    "In single-player Creative, line up a lever, dust and a repeater. Point the arrow toward the output. Right-click until the delay is 2 RT (0.2 s)."));
            case 1 -> {
                p.text(tr("Observe le ralenti. La sortie s’allume puis s’éteint deux pas après l’entrée.",
                        "Watch in slow motion. The output turns on and off two steps after the input."));
                p.live(this::signal);
                p.pair(playing ? "Pause" : tr("Lecture", "Play"), () -> {
                    if (playing) pause();
                    else { started = System.nanoTime(); playing = true; }
                    p.refresh();
                }, tr("Un pas", "Step"), () -> { pause(); frame = (frame + 1) % 8; p.refresh(); });
            }
            default -> p.text(tr("Ajoute de la poudre à la sortie. Vise le répéteur et ouvre l’inspecteur. Lis le délai. Retrouve tes raccourcis dans le guide.",
                    "Add dust to the output. Aim at the repeater and open the inspector. Read the delay. The guide shows your keys."));
        }
        p.pair(step == 2 ? tr("Rejouer", "Replay") : tr("Suivant", "Next"), () -> {
            pause();
            frame = 0;
            step = (step + 1) % 3;
            p.top();
        }, tr("Passer", "Skip"), () -> { step = frame = 0; playing = false; p.tab(0); });
    }
}
