package fr.guimex.redstoneengineering.client.instruments;

import org.jspecify.annotations.NonNull;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;

import java.util.*;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Maintient les secteurs déjà observés. Aucune inscription dans la liste des chunks forcés. */
final class ProbeRange {
    private static final int LIMIT=16;
    private static final @NonNull TicketType HOLD=new TicketType(60,TicketType.FLAG_LOADING|TicketType.FLAG_SIMULATION);
    private final Map<BlockPos,Block> anchors=new HashMap<>();
    // Ces collections sont réservées au fil serveur et réutilisées entre les acquisitions.
    private final LinkedHashSet<@NonNull BlockPos> wanted=new LinkedHashSet<>();
    private Set<@NonNull ChunkPos> held=new HashSet<>(), next=new HashSet<>();
    private volatile long revision=Permissions.revision();
    private volatile boolean requested=true;
    private volatile boolean enabled;
    private volatile int count;
    private volatile boolean full;

    boolean active() { return requested && enabled && revision==Permissions.revision(); }

    void controls(Panel p) {
        var player=Minecraft.getInstance().player;
        if (player==null || !player.isCreative()) return;
        p.toggle(tr("Suivi à distance","Remote tracking"),requested,()->{
            setRequested(!requested);
            p.refresh();
        });
        if (enabled) p.live(()->count+tr(" / 16 secteurs maintenus actifs"," / 16 chunks kept active")
                +(full?tr(" · limite atteinte · réduis la zone"," · limit reached · reduce coverage"):""));
    }

    void setRequested(boolean value) { requested=value; }

    void update(CircuitSession session,ServerLevel level) {
        var player=session.server.getPlayerList().getPlayer(session.owner);
        if (revision!=Permissions.revision()) {
            release(level);
            revision=Permissions.revision();
        }
        if (!requested || !Permissions.allowed(Right.ADVANCED)
                || player==null || !player.isCreative() || !player.isAlive() || session.server.getPlayerCount()!=1) {
            release(level);return;
        }
        enabled=true;
        wanted.clear();
        for (int j=0;j<session.pins.size();j++) if (!session.disabled[j]) wanted.add(session.pins.get(j).pos());
        var cpu=session.study.cpu();
        if (cpu!=null && Permissions.allowed(Right.LAB)) cpu.layout.ports().values().forEach(wanted::addAll);
        var scan=session.study.result;
        if (scan!=null && scan.graph().path.size()<=64) {
            for (var pos:scan.graph().path) wanted.add(Objects.requireNonNull(pos));
        }
        refresh(session,level,wanted);
    }

    // Sondes, ports et trajets partagent le même quota, dans cet ordre.
    void refresh(CircuitSession session,ServerLevel level,Set<@NonNull BlockPos> wanted) {
        anchors.keySet().retainAll(wanted);
        next.clear();
        var cache=level.getChunkSource();
        boolean overflow=false;
        for (var pos:wanted) {
            var key=ChunkPos.containing(pos);
            if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
                anchors.remove(pos);
                continue;
            }
            var chunk=cache.getChunkNow(key.x(),key.z());
            if (chunk==null) { anchors.remove(pos);continue; }
            var state=chunk.getBlockState(pos);
            if (state.isAir()) { anchors.remove(pos);continue; }
            if (anchors.get(pos)!=state.getBlock()) {
                anchors.remove(pos);
                // Seule une sonde active fournit une face. Les ports CPU et trajets
                // sans sonde conservent leur contrôle au centre du bloc.
                net.minecraft.core.Direction face=null;
                for (int i=0;i<session.pins.size();i++) {
                    var pin=session.pins.get(i);
                    if (!session.disabled[i] && pin.pos().equals(pos)) {
                        face=pin.face();
                        break;
                    }
                }
                if (!session.visible(level,pos,face)) continue;
            }
            if (!next.contains(key) && next.size()>=LIMIT) {
                overflow=true;anchors.remove(pos);continue;
            }
            next.add(key);
            anchors.put(pos.immutable(),state.getBlock());
        }
        for (var key:held) if (!next.contains(key)) cache.removeTicketWithRadius(HOLD,key,1);
        for (var key:next) if (!held.contains(key) || session.server.getTickCount()%20==0)
            cache.addTicketWithRadius(HOLD,key,1);
        var old=held;
        held=next;
        next=old;
        next.clear();
        count=held.size();
        full=overflow;
    }

    boolean follows(BlockPos pos) { return requested && active() && anchors.containsKey(pos); }

    void release(ServerLevel level) {
        enabled=false;
        if (level!=null) for (var key:held) level.getChunkSource().removeTicketWithRadius(HOLD,key,1);
        anchors.clear();
        wanted.clear();
        next.clear();
        held.clear();
        count=0;
        full=false;
    }
}
