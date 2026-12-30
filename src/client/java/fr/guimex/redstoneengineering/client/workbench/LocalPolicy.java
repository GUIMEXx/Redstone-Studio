package fr.guimex.redstoneengineering.client.workbench;

import org.jspecify.annotations.NonNull;
import fr.guimex.redstoneengineering.client.instruments.RemoteMeasurements;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import fr.guimex.redstoneengineering.workbench.BoardProtocol;
import fr.guimex.redstoneengineering.workbench.Notebook;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;
import static fr.guimex.redstoneengineering.client.workbench.Workbench.book;
import static fr.guimex.redstoneengineering.workbench.ProjectBoard.*;

/** Choix locaux bornés par les capacités du monde. Aucun envoi de carnet automatique. */
final class LocalPolicy {
    private static final Notebook policies = new Notebook(FabricLoader.getInstance().getConfigDir().resolve("re-worlds.json"));
    private static String world="", draft="";
    private static Panel awaiting;
    private static int ceiling;
    private static View remote;
    private static boolean online;
    private static int defaults, ordinaryChoices, creativeChoices;
    private static boolean creative;

    private static void updateMode(Minecraft mc) {
        if (online) return;
        var server=mc.getSingleplayerServer();
        var player=mc.player;
        boolean eligible=server!=null && player!=null && player.isCreative()
                && fr.guimex.redstoneengineering.builder.BuilderServer.privateCreative(
                        server,player.getUUID(),player.level().dimension());
        if (eligible==creative) return;
        if (creative) creativeChoices=Permissions.selected();
        else ordinaryChoices=Permissions.selected();
        creative=eligible;
        Permissions.privateWorld(creative?creativeChoices:ordinaryChoices);
        if (mc.gui.screen() instanceof Panel current) current.refresh();
    }

    private static String policyKey() { return creative ? world+".creative" : world; }

    static void register() {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc->{
            var server=mc.getSingleplayerServer();
            if (!online && server!=null && server.isPublished() && mc.level!=null) {
                Projects.reset();
                Navigation.reset();
                Permissions.reset();
                enter(mc);
                if (mc.gui.screen() instanceof Panel p) p.onClose();
            }
            updateMode(mc);
            if (mc.gui.screen()!=awaiting) awaiting=null;
            else if (awaiting!=null && System.nanoTime()-replyDeadline>=0) {
                var panel=awaiting;
                awaiting=null;
                remote=null;
                panel.refresh();
                panel.message(tr("Serveur sans réponse. Actualise le tableau avant de renvoyer le texte.",
                        "No reply. Refresh the board before submitting again."));
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(BoardProtocol.Reply.TYPE,(reply,context)->{
            if (!online || context.player()!=Minecraft.getInstance().player) return;
            var view=reply.view();
            // View valide déjà le masque. Une consultation ne doit pas invalider les acquisitions.
            if (view.mask()!=ceiling) {
                apply(view.mask());
                if (Minecraft.getInstance().gui.screen() instanceof Panel current) current.refresh();
            }
            if (view.revision()<0) {
                remote=null;
                if (Minecraft.getInstance().gui.screen() instanceof Panel current) current.refresh();
                return;
            }
            remote=view;
            if (Minecraft.getInstance().gui.screen() instanceof Panel p && p==awaiting) {
                awaiting=null;
                p.refresh();
                p.message(remote.accepted()?tr("Tableau actualisé","Board updated"):tr("Envoi refusé ou tableau modifié. Actualise avant de réessayer.","Request denied or board changed. Refresh before trying again."));
            }
        });
    }

    static boolean online() { return online; }

    static boolean serverAllows(Right right) {
        return !online || (ceiling & Permissions.bit(right))!=0;
    }

    static boolean hintsAllowed() {
        return !online || (serverAllows(Right.STUDY) && (ceiling & NO_HINTS)==0);
    }

    static void leave() {
        RemoteMeasurements.clear();
        ceiling=0;
        world=draft="";
        awaiting=null;
        remote=null;
        online=false;
        creative=false;
        creativeChoices=Permissions.localRights();
        Guidance.clear();
    }

    static void enter(Minecraft mc) {
        leave();
        var server=mc.getSingleplayerServer();
        defaults=Permissions.selected();
        if (server!=null && !server.isPublished()) {
            var path=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            int mask=0;
            creativeChoices=0;
            try {
                world=WorldIdentity.id(path).toString();
                if (!policies.readOnly()) {
                    String legacy=UUID.nameUUIDFromBytes(path.toString().getBytes(StandardCharsets.UTF_8)).toString();
                    String stored=policies.get(world,"");
                    mask=stored.isEmpty() ? defaults & Permissions.localMask(policies.get(legacy,""+defaults))
                            : Permissions.localMask(stored);
                    creativeChoices=Permissions.localMask(policies.get(world+".creative",""+Permissions.localRights()));
                }
            } catch (java.io.IOException | SecurityException | NumberFormatException unavailable) {
                mask=0;
            }
            Permissions.privateWorld(mask);
            updateMode(mc);
        } else enterRemote(mc);
    }

    static void enterRemote(Minecraft mc) {
        beginRemote(mc.getConnection()!=null && ClientPlayNetworking.canSend(BoardProtocol.Request.TYPE));
    }

    static void beginRemote(boolean module) {
        Projects.reset();
        Academy.leaveLesson();
        RemoteMeasurements.clear();
        remote=null;
        draft="";
        awaiting=null;
        online=true;
        if (module) {
            apply(0);
            ClientPlayNetworking.send(new BoardProtocol.Request(-1,0,""));
        } else apply(READ);
    }

    private static void apply(int mask) {
        int next=permissions(mask);
        if (((ceiling ^ next)&(MEASURE|ADVANCED))!=0) RemoteMeasurements.clear();
        if ((next&SHARE)==0) draft="";
        if (ceiling!=next) remote=null;
        ceiling=next;
        if (!hintsAllowed()) Guidance.clear();
        Permissions.restrict(ceiling,Permissions.selected()|(ceiling&(SHARE|ADMIN)));
    }

    static void defaults() {
        if (online) Permissions.restrict(ceiling,ceiling);
        else Permissions.privateWorld(creative ? Permissions.localRights() : defaults);
    }

    static void toggle(@NonNull Right right) {
        if (!serverAllows(right)) return;
        Permissions.toggle(right);
        if (online && (right==Right.MEASURE || right==Right.ADVANCED)) RemoteMeasurements.clear();
    }

    private static long replyDeadline;

    private static void send(Panel p,int action) {
        send(p,action,null);
    }

    private static void send(Panel p,int action,View displayed) {
        if (action!=FETCH && (displayed==null || displayed!=remote
                || (ceiling & (action==SUBMIT ? SHARE : ADMIN))==0)) {
            p.refresh();
            p.message(tr("Le tableau a changé · relis la proposition","The board changed. Review the proposal again."));
            return;
        }
        if (!online || !ClientPlayNetworking.canSend(BoardProtocol.Request.TYPE)) {
            p.message(tr("Tableau indisponible sur ce serveur","This server has no project board"));
            return;
        }
        if (awaiting!=null) {
            p.message(tr("Demande déjà envoyée. Attends la réponse du serveur.",
                         "Request already sent. Wait for the server to respond."));
            return;
        }
        replyDeadline=System.nanoTime()+5_000_000_000L;
        awaiting=p;
        ClientPlayNetworking.send(new BoardProtocol.Request(action,displayed==null?0:displayed.revision(),action==SUBMIT?java.util.Objects.requireNonNull(draft):""));
    }

    static void board(Panel p) {
        p.heading(tr("Tableau de projets","Project board"));
        p.text(tr("Seul ton texte est partagé. Les données du monde restent privées.",
                "Only your text is shared. World data stays private."));
        if (!online || !ClientPlayNetworking.canSend(BoardProtocol.Request.TYPE)) {
            p.text(tr("Module compatible absent du serveur.","This server has no compatible module."));
            return;
        }
        p.button(tr("Consulter les droits et le tableau","Check access and board"),()->send(p,FETCH));
        var displayed=remote;
        if (displayed==null) return;
        if ((displayed.mask()&(ADMIN|SHARE))==0) { p.text(tr("Partage désactivé sur ce serveur.","Sharing is disabled on this server.")); return; }
        if (!displayed.published().isEmpty()) p.text(displayed.published());
        if (!displayed.pending().isEmpty()) {
            p.heading(tr("À modérer","Pending review"));
            p.text(displayed.pending());
            if ((displayed.mask()&ADMIN)!=0) p.text(tr("Auteur · ","Author · ")+displayed.author());
            if ((displayed.mask()&ADMIN)!=0)
                p.pair(tr("Approuver","Approve"),()->send(p,APPROVE,displayed),tr("Refuser","Reject"),()->send(p,REJECT,displayed));
        } else if ((displayed.mask()&SHARE)!=0) {
            p.field(tr("Texte à proposer","Proposed text"),draft,MAX,s->draft=s);
            p.button(tr("Envoyer pour validation","Submit for review"),()->send(p,SUBMIT,displayed));
        }
        if ((displayed.mask()&ADMIN)!=0 && !displayed.published().isEmpty())
            p.button(tr("Retirer du tableau","Withdraw publication"),()->send(p,WITHDRAW,displayed));
    }

    static void settings(Panel p) {
        if (online) {
            p.text(tr("Sur serveur, vérifie tes droits pour mesurer les blocs visibles. Tu ne peux pas commander le monde depuis cet écran.",
                    "On a server, check your rights to measure visible blocks. World controls are unavailable here."));
            p.button(tr("Vérifier mes droits","Check access"),()->send(p,FETCH));
        } else if (!world.isEmpty()) {
            p.text(creative ? tr("En créatif solo sans partage réseau, tout est autorisé au départ. Tes choix enregistrés s’appliquent uniquement au créatif.",
                    "Private single-player Creative starts with all tools available. Saved choices apply only in Creative.") :
                    tr("En solo privé, mémorise tes choix pour les retrouver. Les circuits hors de vue restent protégés.",
                    "In private single-player, save your choices to keep them. Hidden circuits stay protected."));
            p.button(tr("Mémoriser pour ce monde","Remember for this world"),()->p.message(
                    policies.put(policyKey(),""+Permissions.selected())?tr("Droits enregistrés","Permissions saved"):tr("Enregistrement refusé · vérifie le carnet local","Can't save. Check the local notebook.")));
        }
        if (!online && world.isEmpty()) p.text(tr("Monde non reconnu · tes choix restent temporaires.",
                "World not recognized. Your choices apply to this session only."));
        p.heading(tr("Carnet local","Local notebook"));
        if (book.recovered()) p.text(tr("Copie de secours ouverte en lecture seule.","Backup opened in read-only mode."));
        var confirmation = new Confirmation();
        p.button(tr("Créer une archive du carnet","Back up notebook"),()->confirmation.confirm(p,"zip",book::compress));
        if (book.hasArchive() || book.recovered()) p.button(tr("Restaurer le carnet","Restore notebook"),()->confirmation.confirm(p,"restore",book::restore));
        p.button(tr("Supprimer les exports","Delete exports"),()->confirmation.confirm(p,"purge",book::purgeExports));
    }

    private static final class Confirmation {
        private String action="";
        private long until;
        private java.util.List<String> files=java.util.List.of();

        private void confirm(Panel p,String key,java.util.function.BooleanSupplier operation) {
            var current=book.stamp(key);
            if (!key.equals(action) || System.nanoTime()>until || !current.equals(files)) {
                files=current;
                action=key;
                until=System.nanoTime()+5_000_000_000L;
                p.message(tr("Reclique pour confirmer","Click again to confirm"));
                return;
            }
            action="";
            boolean ok=operation.getAsBoolean();
            if (ok && key.equals("restore")) Projects.reset();
            p.refresh();
            p.message(ok?tr("Terminé · relance le jeu pour tout recharger","Done. Restart the game to reload everything."):tr("Action refusée. Vérifie tes droits et le fichier.","Action denied. Check permissions and the file."));
        }
    }
}
