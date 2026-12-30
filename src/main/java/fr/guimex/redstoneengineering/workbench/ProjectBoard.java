package fr.guimex.redstoneengineering.workbench;

import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import java.util.UUID;

/** Une proposition par serveur, publiée seulement après validation d’un modérateur. */
public final class ProjectBoard {
    public static final int READ = Permissions.bit(Right.STUDY) | Permissions.bit(Right.LAB);
    public static final int MEASURE = Permissions.bit(Right.MEASURE), ADVANCED = Permissions.bit(Right.ADVANCED);
    /** Restriction de l'interface, indépendante des droits du joueur et du partage du tableau. */
    public static final int NO_HINTS = Permissions.NO_HINTS;
    public static final int SHARE = Permissions.bit(Right.SHARE), ADMIN = Permissions.bit(Right.ADMIN);
    public static final int MAX = 4096;
    public static final int FETCH=0, SUBMIT=1, APPROVE=2, REJECT=3, WITHDRAW=4;

    private String pending="", published="";
    private UUID author;
    private long revision;

    public record View(int mask, long revision, String published, String pending, String author, boolean accepted) {
        public View {
            mask = permissions(mask);
            if ((mask&(ADMIN|SHARE))==0) { pending=""; published=""; author=""; }
        }
    }

    static int rights(Notebook rules, UUID id) {
        if (rules.readOnly()) return 0;
        String rule=rules.get(id.toString(),rules.get("default",Integer.toString(ProjectBoard.READ)));
        try { return ProjectBoard.permissions(Integer.parseInt(rule)); }
        catch (NumberFormatException ignored) { return 0; }
    }

    public static int permissions(int mask) {
        return Permissions.networkMask(mask);
    }

    /** Le droit de l’auteur est relu avant une décision, même si ce joueur est déconnecté. */
    boolean revokePending(java.util.function.ToIntFunction<UUID> rights) {
        if (author==null || (permissions(rights.applyAsInt(author))&SHARE)!=0) return false;
        author=null;
        pending="";
        revision++;
        return true;
    }

    public View process(UUID player,int granted,int operation,long expected,String payload) {
        int mask=permissions(granted);
        boolean share=(mask&SHARE)!=0, admin=(mask&ADMIN)!=0;
        boolean accepted=operation==FETCH;
        if (operation==SUBMIT && share && pending.isEmpty() && expected==revision && valid(payload)) {
            pending=payload;
            author=player;
            accepted=true;
            revision++;
        } else if (expected==revision && admin && !pending.isEmpty() && (operation==APPROVE && !player.equals(author) || operation==REJECT)) {
            if (operation==APPROVE) published=pending;
            pending="";
            author=null;
            revision++;
            accepted=true;
        } else if (operation==WITHDRAW && admin && expected==revision) {
            published="";
            revision++;
            accepted=true;
        }
        return new View(mask,revision,share||admin?published:"",admin||player.equals(author)&&share?pending:"",
                admin && author!=null?author.toString():"",accepted);
    }

    private static boolean valid(String text) {
        return !text.isBlank() && text.length()<=MAX && text.chars().noneMatch(c ->
                (Character.isISOControl(c) && c!='\n') || Character.getType(c)==Character.FORMAT || c=='§');
    }
}
