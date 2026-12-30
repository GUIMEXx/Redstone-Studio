package fr.guimex.redstoneengineering.workbench;

import fr.guimex.redstoneengineering.workbench.ProjectBoard.View;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.NullMarked;

import java.util.HashMap;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

/** Échange facultatif de texte dans la partie. Le serveur lit sa propre liste de droits. */
@NullMarked
public final class BoardProtocol {
    private static ProjectBoard board = new ProjectBoard();
    private static final HashMap<UUID,Long> last = new HashMap<>();

    private static final HashMap<UUID,Integer> sent = new HashMap<>();

    private BoardProtocol() {}

    private static Notebook rules(MinecraftServer server) {
        return new Notebook(server.getWorldPath(LevelResource.ROOT).resolve("re-access.json"));
    }

    /** Un changement de version invalide les anciennes vues sans diffuser le contenu. */
    private static void refresh(MinecraftServer server,Notebook policy,boolean boardChanged) {
        for (var player:server.getPlayerList().getPlayers()) {
            if (player==null || !ServerPlayNetworking.canSend(player,Reply.TYPE)) continue;
            var id=player.getUUID();
            int mask=ProjectBoard.rights(policy,id);
            var previous=sent.put(id,mask);
            if (previous==null || previous!=mask || boardChanged && (mask&(ProjectBoard.SHARE|ProjectBoard.ADMIN))!=0)
                ServerPlayNetworking.send(player,new Reply(new View(mask,-1,"","","",true)));
        }
    }

    public record Request(int action,long revision,String text) implements CustomPacketPayload {
        public static final Type<Request> TYPE=new Type<>(Identifier.fromNamespaceAndPath("redstoneengineering","board_request_v1"));
        @Override public Type<Request> type() { return TYPE; }
    }

    public record Reply(View view) implements CustomPacketPayload {
        public static final Type<Reply> TYPE=new Type<>(Identifier.fromNamespaceAndPath("redstoneengineering","board_reply_v1"));
        @Override public Type<Reply> type() { return TYPE; }
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Request.TYPE,CustomPacketPayload.codec((request,b)->{
            b.writeInt(request.action); b.writeLong(request.revision); b.writeUtf(request.text,ProjectBoard.MAX);
        }, b->new Request(b.readInt(),b.readLong(),b.readUtf(ProjectBoard.MAX))));
        PayloadTypeRegistry.clientboundPlay().register(Reply.TYPE,CustomPacketPayload.codec((reply,b)->{
            var v=reply.view;
            b.writeInt(v.mask()); b.writeLong(v.revision()); b.writeUtf(java.util.Objects.requireNonNull(v.published()),ProjectBoard.MAX);
            b.writeUtf(java.util.Objects.requireNonNull(v.pending()),ProjectBoard.MAX); b.writeUtf(java.util.Objects.requireNonNull(v.author()),36); b.writeBoolean(v.accepted());
        }, b->new Reply(new View(b.readInt(),b.readLong(),b.readUtf(ProjectBoard.MAX),b.readUtf(ProjectBoard.MAX),b.readUtf(36),b.readBoolean()))));
        ServerLifecycleEvents.SERVER_STOPPING.register(_ -> { last.clear(); sent.clear(); board=new ProjectBoard(); });
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler,_) -> {
            last.remove(handler.player.getUUID());
            sent.remove(handler.player.getUUID());
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if ((!server.isDedicatedServer() && !server.isPublished()) || server.getPlayerCount()==0
                    || server.getTickCount()%40!=0) return;
            var policy=rules(server);
            refresh(server,policy,board.revokePending(id->ProjectBoard.rights(policy,id)));
        });
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE,(req,context)->{
            var player=context.player();
            var server=context.server();
            if (!ServerPlayNetworking.canSend(player,Reply.TYPE)) return;
            long now=server.getTickCount();
            var id=player.getUUID();
            if (now-last.getOrDefault(id,-10L)<5) {
                if (req.action==-1) sent.remove(id);
                return;
            }
            last.put(id,now);
            var policy=rules(server);
            int mask=ProjectBoard.rights(policy,id);
            if (board.revokePending(author->ProjectBoard.rights(policy,author))) refresh(server,policy,true);
            sent.put(id,mask);
            if (req.action==-1) {
                ServerPlayNetworking.send(player,new Reply(new View(mask,-1,"","","",true)));
                return;
            }
            var result=board.process(id,mask,req.action,req.revision,req.text);
            if (result.accepted() && req.action()!=ProjectBoard.FETCH) refresh(server,policy,true);
            ServerPlayNetworking.send(player,new Reply(java.util.Objects.requireNonNull(result)));
        });
    }
}
