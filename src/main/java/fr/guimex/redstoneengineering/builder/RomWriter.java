package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.lab.Assembler;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.concurrent.atomic.AtomicLong;

/** Une transaction par serveur intégré. Seul l’instantané immuable est lu par le client. */
public final class RomWriter {
    public enum Phase { IDLE, SCAN, PREVIEW, WRITE, VERIFY, DONE, RESTORE_PREVIEW, RESTORE, RESTORED, STOPPED }
    public record Row(int address,int sourceLine,int bit,BlockPos pos,String before,String after,BlockState projected) {}
    public record View(Phase phase,String name,int done,int total,int changes,@Nullable BlockPos next,
                       String issue,long token,List<Row> rows,int unused,int width,boolean saved,
                       boolean resumable,boolean undoable,RomSafety.@Nullable Diagnostic diagnostic,@Nullable UUID operation) {
        public View { rows=List.copyOf(rows); }
        public View problem(String code) {
            return new View(phase,name,done,total,changes,next,code,token,rows,unused,width,saved,resumable,undoable,null,operation);
        }
    }

    private static final AtomicLong SERIAL=new AtomicLong();
    private static final int BATCH=16;
    private static volatile RomWriter current;
    private final RomAccess access;
    private RomArchive archive;
    private boolean readingHistory;
    private volatile View snapshot=idle("");
    public record History(int slotsLeft, long bytesLeft, int pending, String name,
                          long timestamp, long token, String state, int entries, @Nullable UUID operation) {}
    private volatile @Nullable History history;
    private RomArchive.Ticket ticket;

    public static @Nullable History history(RomAccess access) {
        var writer=current;
        return writer!=null && writer.access.equals(access) ? writer.history : null;
    }

    private boolean selectable() {
        return !busy() && phase!=Phase.PREVIEW && phase!=Phase.RESTORE_PREVIEW;
    }

    public void inspectHistory() {
        access.authorize(true);
        history=null;
        ticket=null;
        if (!selectable()) throw new IllegalArgumentException("changed");
        displayHistory(archive.usage(),saved && id!=null && phase!=Phase.IDLE
                && complete && pending.isEmpty()?archive.ticket(id):null);
    }

    private void displayHistory(RomArchive.Usage usage, RomArchive.@Nullable Ticket candidate) {
        ticket=null;
        String state="empty";
        String name="";
        if (saved && id!=null && phase!=Phase.IDLE) {
            name=memory.name();
            state=!pending.isEmpty() ? "ambiguous" : !complete ? "interrupted"
                    : restoring ? "restored" : "done";
            if (complete && pending.isEmpty()) ticket=candidate;
        }
        history=new History(usage.slotsLeft(),usage.bytesLeft(),usage.pending(),name,
                ticket==null?0:ticket.timestamp(),ticket==null?0:SERIAL.incrementAndGet(),state,usage.occupied()-usage.pending(),saved?id:null);
    }

    public void shelve(long confirmation) {
        access.authorize(true);
        var selected=history;
        if (!selectable() || selected==null || ticket==null || selected.token()!=confirmation
                || !saved || !complete || !pending.isEmpty() || phase==Phase.IDLE)
            throw new IllegalArgumentException("changed");
        var accepted=ticket;
        ticket=null;
        history=null;
        archive.shelve(accepted);
        phase=Phase.IDLE;
        saved=complete=false;
        id=null;
        issue="";
        publish();
        inspectHistory();
    }
    private Phase phase=Phase.IDLE;
    private BooleanSupplier valid=()->true;
    private RomMemory memory;
    private Assembler.Image image;
    private int firstAddress;
    private RomStation station;
    private boolean workshop;

    private RomStation stationFor() {
        var grid=memory.grid();
        var layout=grid.layout();
        if (layout==null || !layout.decoder())
            return workshop ? RomStation.manual(access,grid) : null;
        return RomStation.open(access,grid);
    }

    private void examples(ServerPlayer player) {
        RomAccess.verifyExample(player,new RomAccess.Sample(memory.onePos(),memory.one()),true);
        RomAccess.verifyExample(player,new RomAccess.Sample(memory.zeroPos(),memory.zero()),true);
    }
    private List<RomGrid.Cell> cells=List.of();
    private List<Row> rows=List.of();
    private BlockState[] before;
    private String[] supports;
    private final BitSet written=new BitSet(), pending=new BitSet(), todo=new BitSet();
    private final BitSet changed=new BitSet();
    private final List<BlockPos> mutations=new ArrayList<>();
    private boolean restoring, saved, complete, restoreStarted;
    private UUID id;
    private int deadline, stableAt, cursor, total;
    private long token;
    private BlockPos next;
    private String issue="";
    private RomSafety.@Nullable Diagnostic diagnostic;

    private boolean live;

    private RomWriter(RomAccess access,ServerPlayer player) {
        this.access=access;
        archive=new RomArchive(player.level(),access.owner());
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            var w=current;
            if (w!=null && w.access.server()==server) w.tick();
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (current!=null && current.access.server()==server) current=null;
        });
        ServerPlayConnectionEvents.DISCONNECT.register((_,server) -> {
            if (current!=null && current.access.server()==server) current=null;
        });
    }

    private static View idle(String issue) {
        return new View(Phase.IDLE,"",0,0,0,null,issue,0,List.of(),0,0,false,false,false,null,null);
    }
    public static View view(RomAccess access) {
        var w=current;
        return w!=null && w.access.equals(access) ? w.snapshot : idle("");
    }

    /** À appeler exclusivement sur le fil serveur. Un accès renouvelé ne réactive jamais une opération. */
    public static @NonNull RomWriter session(RomAccess access) {
        var player=access.authorize(true);
        var writer=current;
        if (writer==null || !writer.access.equals(access)) {
            writer=new RomWriter(access,player);
            current=writer;
        }
        if (writer.readingHistory) throw new IllegalArgumentException("changed");
        return writer;
    }

    public List<BlockPos> mutations() {
        access.authorize(false);
        return List.copyOf(mutations);
    }

    private void publish() {
        if (phase==Phase.IDLE) { snapshot=idle(issue); return; }
        snapshot=new View(phase,memory.name(),Math.max(0,total-todo.cardinality()),total,
                restoring?rows.size():changed.cardinality(),next,issue,token,rows,
                memory.grid().capacity()-image.words().size(),memory.grid().width(),saved,
                saved && !complete && (!restoring || written.isEmpty()) && pending.isEmpty() && !"changed".equals(issue),
                saved && pending.isEmpty() && !written.isEmpty(),phase==Phase.STOPPED?diagnostic:null,saved?id:null);
    }

    private void reset(RomMemory target, Assembler.Image program,int address) {
        var plan=target.grid().plan(program,address);
        history=null;
        ticket=null;
        firstAddress=address;
        station=null;
        preflight=-1;
        workshop=false;
        memory=target;
        image=program;
        cells=plan;
        byPosition.clear();
        for (int i=0;i<plan.size();i++) byPosition.put(plan.get(i).pos(),i);
        before=new BlockState[plan.size()];
        supports=new String[plan.size()];
        changed.clear();
        written.clear();
        pending.clear();
        mutations.clear();
        diagnostic=null;
        todo.clear();
        token=0;
        next=null;
        issue="";
        rows=List.of();
        saved=restoring=complete=restoreStarted=false;
        valid=()->true;
        cursor=total=0;
    }

    private boolean busy() {
        return phase==Phase.SCAN || phase==Phase.WRITE || phase==Phase.RESTORE || phase==Phase.VERIFY;
    }

    public void prepare(RomMemory target, Assembler.Image program, BooleanSupplier stillValid) {
        access.authorize(true);
        prepare(target,program,0,stillValid,false);
    }

    /** Un seul mot à une adresse logique. Ni redimensionnement de grille ni remplissage des adresses précédentes. */
    public void prepareAt(RomMemory target,Assembler.Image program,int address,BooleanSupplier stillValid) {
        access.authorize(true);
        if (program.words().size()!=1 || address<0 || address>=target.grid().capacity())
            throw new IllegalArgumentException("address");
        prepare(target,program,address,stillValid,false);
    }

    /** L’atelier peut programmer une ligne de répéteurs alimentée dont le câblage est connu. */
    public void prepareConnected(RomMemory target,Assembler.Image program,int address,boolean single,BooleanSupplier stillValid) {
        access.authorize(true);
        if (single && (program.words().size()!=1 || address<0 || address>=target.grid().capacity())
                || !single && address!=0) throw new IllegalArgumentException("address");
        prepare(target,program,address,stillValid,true);
    }

    private static boolean wired(RomMemory target) {
        return target.grid().mirror() || !target.grid().wiring().inputs().isEmpty();
    }

    private void prepare(RomMemory target,Assembler.Image program,int address,BooleanSupplier stillValid,boolean connected) {
        if (busy() || phase==Phase.PREVIEW || phase==Phase.RESTORE_PREVIEW) return;
        access.verify(target);
        archive.requireSpace();
        reset(target,program,address);
        workshop=connected;
        live=connected && wired(target);
        valid=stillValid;
        id=UUID.randomUUID();
        phase=Phase.SCAN;
        total=cells.size()+2;
        todo.set(0,total);
        publish();
    }

    private void stop(String reason) {
        diagnostic=null;
        if (next!=null && (memory.grid().mirror() && "unsafe".equals(reason) || "conflict".equals(reason))) {
            var index=byPosition.get(next);
            if (index!=null) {
                try {
                    diagnostic=RomSafety.diagnose(access.authorize(true),memory,cells.get(index),station);
                } catch (IllegalArgumentException ex) {
                    // Les droits ont pu changer. Le refus reste acquis sans publier de mesure.
                    reason="rights";
                }
            }
        }
        issue=reason;
        token=0;
        phase=Phase.STOPPED;
        publish();
    }

    public void cancel() {
        access.authorize(true);
        if (phase==Phase.RESTORE_PREVIEW) {
            token=0;
            restoring=restoreStarted;
            listRows(restoring);
            if (complete) { phase=Phase.DONE; publish(); }
            else stop("ready");
            return;
        }
        if (busy() && phase!=Phase.SCAN) return;
        phase=Phase.IDLE;
        issue="";
        token=0;
        publish();
    }

    private @NonNull BlockPos position(int i) {
        if (i==cells.size() || i==cells.size()+1) {
            var example=i==cells.size()?memory.onePos():memory.zeroPos();
            if (example==null) throw new IllegalArgumentException("missing");
            return example;
        }
        var c=cells.get(i);
        var pos=memory.grid().at(c.address(),c.index());
        if (!pos.equals(c.pos())) throw new IllegalArgumentException("unsafe");
        return pos;
    }

    private BlockState target(int i) {
        var cell=cells.get(i);
        var original=before[i];
        if (original!=null && memory.colorBit(original)==(cell.one()?'1':'0')) return original;
        if (memory.grid().mirror() && original!=null && original.isAir()
                && memory.air()==(cell.one()?'1':'0')) return original;
        return memory.state(cell);
    }

    private String support(ServerPlayer player,@NonNull BlockPos pos) {
        return RomSafety.support(player.level(),pos,RomMemory.torch(memory.one())?memory.one():memory.zero());
    }

    private void observe(ServerPlayer player,int i) {
        var pos=position(i);
        if (i>=cells.size()) {
            RomAccess.verifyExample(player,new RomAccess.Sample(pos,i==cells.size()?memory.one():memory.zero()),station!=null);
            return;
        }
        var state=RomSafety.physical(player.level().getBlockState(pos),live);
        var cell=cells.get(i);
        if (memory.grid().mirror() || !memory.grid().wiring().inputs().isEmpty()) {
            if (memory.logical(cell.address(),cell.index(),state)=='?') throw new IllegalArgumentException("conflict");
        } else if (!state.isAir() && state!=memory.one() && state!=memory.zero() && memory.colorBit(state)=='?')
            throw new IllegalArgumentException("conflict");
        var base=support(player,pos);
        before[i]=state;
        if (station!=null && memory.grid().layout() instanceof MirrorLayout layout && layout.decoder() && memory.logical(cell.address(),cell.index(),state)==(cell.one()?'1':'0')) {
            // Le journal conserve le modèle physique sans l'alimentation transitoire, jamais restauré ici.
            before[i]=target(i);
            station.unchanged(player,memory,cell,before[i],base);
            supports[i]=base;
            return;
        }
        // Une torche voisine invaliderait le contrôle de l'autre case une fois le lot posé.
        // Refuser le plan avant l'aperçu, même si les deux cases sont encore vides.
        if (memory.torchPair() && RomMemory.torch(target(i))) {
            for (var p:BlockPos.betweenClosed(pos.offset(-2,-2,-2),pos.offset(2,2,2)))
                if (!p.equals(pos) && pos.distManhattan(p)<=2 && byPosition.containsKey(p))
                    throw new IllegalArgumentException("unsafe");
        }
        RomSafety.check(player,memory,cell,state,target(i),base,station,live);
        supports[i]=base;
        if (state!=target(i)) changed.set(i);
    }

    private void listRows(boolean undo) {
        var lines=new ArrayList<Row>();
        for(int i=0;i<cells.size();i++) {
            if (undo && !written.get(i)) continue;
            var cell=cells.get(i);
            String a=RomMemory.describe(before[i]), b=RomMemory.describe(target(i));
            int sourceLine=image.words().get(cell.address()-firstAddress).line();
            lines.add(new Row(cell.address(),sourceLine,cell.index(),cell.pos(),undo?b:a,undo?a:b,undo?before[i]:target(i)));
        }
        rows=List.copyOf(lines);
    }

    private void preview(boolean undo) {
        history=null;
        ticket=null;
        restoring=undo;
        phase=undo ? Phase.RESTORE_PREVIEW : Phase.PREVIEW;
        token=SERIAL.incrementAndGet();
        deadline=access.server().getTickCount()+2400;
        issue="";
        next=null;
        todo.clear();
        total=undo?written.cardinality():cells.size();
        listRows(undo);
        publish();
    }

    private void requireFresh() {
        access.authorize(true);
        if (access.server().getTickCount()>deadline) throw new IllegalArgumentException("expired");
        if (!restoring && !valid.getAsBoolean()) throw new IllegalArgumentException("changed");
    }

    public void confirm(long offered) {
        if (token==0 || offered!=token || phase!=Phase.PREVIEW && phase!=Phase.RESTORE_PREVIEW) return;
        token=0;
        try {
            requireFresh();
            var player=access.authorize(true);
            station=stationFor();
            if (workshop && station==null) throw new IllegalArgumentException("range");
            if (station!=null && !restoring) examples(player);
            if (!restoring) {
                access.verify(memory);
                archive.create(new RomArchive.Data(id,memory,image,Arrays.asList(before),Arrays.asList(supports),firstAddress));
                saved=true;
            } else {
                var original=archive.read(id);
                if (!original.equals(new RomArchive.Data(id,memory,image,Arrays.asList(before),Arrays.asList(supports),firstAddress)))
                    throw new IllegalArgumentException("storage");
            }
            start();
        } catch (IllegalArgumentException ex) { stop(ex.getMessage()); }
    }

    private int preflight=-1;

    private void start() {
        complete=false;
        phase=restoring?Phase.RESTORE:Phase.WRITE;
        issue="";
        cursor=0;
        next=null;
        todo.clear();
        if (restoring) {
            todo.or(written);
            restorationScope.clear();
            restorationScope.or(written);
        }
        else todo.set(0,cells.size());
        total=todo.cardinality();
        preflight=workshop ? todo.nextSetBit(0) : -1;
        if (preflight<0 && restoring) beginRestore();
        publish();
    }

    private void beginRestore() {
        journal(false);
        restoreStarted=true;
    }

    private void journal(boolean finished) {
        archive.update(id,new RomArchive.Progress((BitSet)written.clone(),(BitSet)pending.clone(),finished,restoring));
    }

    public void undo() {
        access.authorize(true);
        if (phase==Phase.IDLE || phase==Phase.RESTORED || !saved || phase==Phase.RESTORE_PREVIEW || phase==Phase.RESTORE || phase==Phase.SCAN) return;
        if (!pending.isEmpty()) { stop("ambiguous"); return; }
        if (written.isEmpty()) { stop("empty"); return; }
        preview(true);
    }

    public void previous() { selectPrevious(false); }

    public void historyPrevious() { selectPrevious(true); }

    private void selectPrevious(boolean all) {
        access.authorize(true);
        boolean refresh=all || history!=null;
        if (busy() || phase==Phase.PREVIEW || phase==Phase.RESTORE_PREVIEW) return;
        var selected=archive.previous(id,all).orElseThrow(() -> new IllegalArgumentException("empty"));
        loadSnapshot(selected);
        if (refresh) inspectHistory();
    }

    private void loadSnapshot(RomArchive.Snapshot selected) {
        var data=selected.data();
        var state=selected.progress();
        reset(data.memory(),data.image(),data.firstAddress());
        workshop=true;
        live=wired(data.memory());
        id=data.id();
        saved=true;
        before=data.before().toArray(BlockState[]::new);
        supports=data.supports().toArray(String[]::new);
        written.or(state.written());
        pending.or(state.pending());
        for(int i=0;i<cells.size();i++) if (before[i]!=target(i)) changed.set(i);
        if (!subset(written,changed) || !subset(pending,changed)) { stop("ambiguous"); return; }
        total=changed.cardinality();
        todo.or(changed); todo.andNot(written);
        complete=state.complete();
        restoring=restoreStarted=state.restoring();
        listRows(restoring);
        if (!pending.isEmpty()) { next=position(pending.nextSetBit(0)); stop("ambiguous"); return; }
        phase=complete ? (restoring ? Phase.RESTORED : Phase.DONE) : Phase.STOPPED;
        issue="ready";
        publish();
    }

    /** Le lecteur ne voit ni joueur ni monde. Seul le serveur installe le résultat. */
    private record Lookup(RomArchive reader, @Nullable UUID reference, boolean previous, boolean all, boolean completed) {
        LookupResult read() {
            if (all) {
                var page=reader.page(reference,previous,completed);
                return new LookupResult(page.selection(),page.usage(),page.ticket());
            }
            var entry=previous ? reader.previous(reference,false)
                    .orElseThrow(() -> new IllegalArgumentException("empty")) : null;
            return new LookupResult(entry,null,null);
        }
    }

    private record LookupResult(RomArchive.@Nullable Snapshot entry, RomArchive.@Nullable Usage usage,
                                RomArchive.@Nullable Ticket token) {}

    public void browse(boolean previous, boolean all, java.util.function.Consumer<String> done) {
        var player=access.authorize(true);
        if (!selectable() || readingHistory) throw new IllegalArgumentException("changed");
        var expected=snapshot;
        var query=new Lookup(previous ? new RomArchive(player.level(),access.owner()) : archive,id,
                previous,all,saved && id!=null && phase!=Phase.IDLE && complete && pending.isEmpty());
        readingHistory=true;
        history=null;
        ticket=null;
        java.util.concurrent.CompletableFuture.supplyAsync(query::read).whenCompleteAsync((result,error)->{
            readingHistory=false;
            String problem="";
            try {
                access.authorize(true);
                if (current!=this || snapshot!=expected || !selectable()) throw new IllegalArgumentException("changed");
                if (error!=null) {
                    if (error.getCause() instanceof IllegalArgumentException e) throw e;
                    throw new IllegalArgumentException("storage");
                }
                if (result.entry()!=null) {
                    archive=query.reader();
                    loadSnapshot(result.entry());
                }
                if (result.usage()!=null) displayHistory(result.usage(),result.token());
            } catch (IllegalArgumentException ex) { problem=String.valueOf(ex.getMessage()); }
            done.accept(problem);
        },access.server());
    }

    private static boolean subset(BitSet a,BitSet b) {
        var diff=(BitSet)a.clone();
        diff.andNot(b);
        return diff.isEmpty();
    }

    private void requireSelection(View shown) {
        access.authorize(true);
        if (readingHistory || current!=this || !saved || id==null || !id.equals(shown.operation())
                || phase!=shown.phase() || token!=shown.token()) throw new IllegalArgumentException("changed");
    }

    public void undo(View shown) {
        requireSelection(shown);
        undo();
    }

    public void resume(View shown) {
        requireSelection(shown);
        if (phase!=Phase.STOPPED || !saved || !pending.isEmpty() || complete) return;
        if (restoreStarted) {
            if (!written.isEmpty()) { undo(); return; }
            // Dernier retrait journalisé, mais vérification interrompue. Relire sans poser.
            phase=Phase.VERIFY;
            stableAt=access.server().getTickCount()+10;
            issue="";
            cursor=0;
            todo.clear();
            todo.or(changed);
            total=todo.cardinality();
            next=null;
            publish();
            return;
        }
        if (restoring) return;
        if (!valid.getAsBoolean()) { stop("changed"); return; }
        start();
    }

    private final java.util.Map<BlockPos,Integer> byPosition=new java.util.HashMap<>();
    private String expectedSupport(int i) {
        Integer below=byPosition.get(position(i).below());
        if (below==null || !written.get(below)) return supports[i];
        return target(below).toString();
    }

    private void check(ServerPlayer player,int i) {
        if (station!=null && memory.grid().layout() instanceof MirrorLayout layout && layout.decoder() && !changed.get(i)) {
            station.unchanged(player,memory,cells.get(i),before[i],expectedSupport(i));
            return;
        }
        var state=written.get(i)?target(i):before[i];
        var after=phase==Phase.VERIFY ? state : restoring?before[i]:target(i);
        RomSafety.check(player,memory,cells.get(i),state,after,expectedSupport(i),station,live);
    }

    /** Journaliser les intentions avant de poser, puis seulement les changements constatés. */
    private void batch(List<Integer> group) {
        for(int i:group) if (changed.get(i) && written.get(i)==restoring) pending.set(i);
        boolean write=!pending.isEmpty();
        if (write) journal(false);
        int applying=-1;
        try {
            for(int i:group) {
                var player=access.authorize(true);
                var pos=position(i);
                next=pos;
                check(player,i);
                if (pending.get(i)) {
                    if (!restoring && !valid.getAsBoolean()) throw new IllegalArgumentException("changed");
                    var original=restoring?target(i):before[i];
                    var requested=restoring?before[i]:target(i);
                    applying=i;
                    if (!RomSafety.apply(player,memory,cells.get(i),original,requested,expectedSupport(i),station,live))
                        throw new IllegalArgumentException("conflict");
                    applying=-1;
                    mutations.add(pos);
                    written.set(i,!restoring);
                    pending.clear(i);
                    // Si une notification vanilla a modifié le câblage, arrêter le lot après avoir
                    // enregistré le bit effectivement posé, pour permettre son annulation.
                    if (memory.grid().mirror() || !memory.grid().wiring().inputs().isEmpty() || memory.torchPair())
                        RomSafety.check(player,memory,cells.get(i),requested,requested,expectedSupport(i),station,live);
                }
                todo.clear(i);
            }
        } catch (IllegalArgumentException ex) {
            // Les autres intentions du lot n’ont pas encore été exécutées.
            pending.clear();
            if (applying>=0) pending.set(applying);
            if (write) journal(false);
            throw ex;
        }
        if (write) journal(false);
    }

    /** Toujours revisiter le repère indiqué au joueur. Les autres candidats restent
     * bornés, même si les coordonnées physiques ne suivent pas l’ordre des mots. */
    private int[] candidates(ServerPlayer player) {
        int count=Math.min(96,todo.cardinality());
        int[] result=new int[count];
        int size=0;
        var seen=new BitSet();
        if (count==96) {
            int first=todo.nextSetBit(0);
            result[size++]=first;
            seen.set(first);
            var feet=player.blockPosition();
            // Priorité aux couches proches du joueur. Conserver au moins la moitié
            // du budget pour les axes verticaux, les exemples et les cases masquées.
            outer: for (int dy=-1;dy<=2;dy++) {
                for (int dz=-3;dz<=3;dz++) for (int dx=-3;dx<=3;dx++) {
                    var i=byPosition.get(feet.offset(dx,dy,dz));
                    if (i==null || !todo.get(i) || seen.get(i)) continue;
                    result[size++]=i;
                    seen.set(i);
                    if (size==48) break outer;
                }
            }
        }
        while (size<count) {
            int i=todo.nextSetBit(cursor);
            if (i<0) i=todo.nextSetBit(0);
            cursor=i+1;
            if (seen.get(i)) continue;
            result[size++]=i;
            seen.set(i);
        }
        return result;
    }

    private void advance(ServerPlayer player) {
        WorldActivity.scan();
        station=stationFor();
        if (workshop && station==null) {
            issue="range";
            next=memory.grid().origin();
            return;
        }
        if (station!=null && phase==Phase.WRITE) examples(player);
        // Une case éloignée a pu changer depuis l’aperçu. Vérifier tout le plan
        // par tranches avant le premier lot, puis revérifier chaque pose dans batch.
        if (station!=null && preflight>=0 && (phase==Phase.WRITE || phase==Phase.RESTORE)) {
            issue="";
            for (int n=0;n<96 && preflight>=0;n++) {
                int i=preflight;
                next=position(i);
                station.require(player,memory.grid(),cells.get(i));
                check(player,i);
                preflight=todo.nextSetBit(i+1);
            }
            if (preflight<0 && restoring) beginRestore();
            return;
        }
        int limit=station==null?BATCH:96;
        int changes=0;
        var group=new ArrayList<Integer>(limit);
        for (int i:candidates(player)) {
            if (group.size()==limit) break;
            if ((phase==Phase.WRITE || phase==Phase.RESTORE) && changed.get(i) && changes++>=BATCH) break;
            var pos=position(i);
            if (station==null && !RomSafety.reachable(player,pos)) continue;
            next=pos;
            if (station!=null && i<cells.size()) station.require(player,memory.grid(),cells.get(i));
            try {
                if (phase==Phase.SCAN) observe(player,i);
                else check(player,i);
            } catch (IllegalArgumentException ex) {
                if ("range".equals(ex.getMessage()) && station==null) continue;
                throw ex;
            }
            group.add(i);
        }
        if (group.isEmpty() && !todo.isEmpty()) {
            int first=todo.nextSetBit(0);
            var target=position(first);
            next=target;
            issue=player.isWithinBlockInteractionRange(target,0)?"blocked":"range";
            return;
        }
        issue="";
        if (phase==Phase.WRITE || phase==Phase.RESTORE) batch(group);
        else for(int i:group) todo.clear(i);
        next=todo.isEmpty()?null:position(todo.nextSetBit(0));
        if (!todo.isEmpty()) return;
        if (phase==Phase.SCAN) { preview(false); return; }
        if (phase==Phase.VERIFY) {
            journal(true);
            complete=true;
            phase=restoring?Phase.RESTORED:Phase.DONE;
            return;
        }
        phase=Phase.VERIFY;
        stableAt=access.server().getTickCount()+10;
        cursor=0;
        if (restoring) todo.or(restorationScope);
        else todo.set(0,cells.size());
        total=todo.cardinality();
    }

    private final BitSet restorationScope=new BitSet();

    private void tick() {
        if (!busy() && phase!=Phase.PREVIEW && phase!=Phase.RESTORE_PREVIEW) return;
        try {
            var player=access.authorize(true);
            if (phase==Phase.PREVIEW || phase==Phase.RESTORE_PREVIEW) { requireFresh(); return; }
            if (!restoring && !valid.getAsBoolean()) throw new IllegalArgumentException("changed");
            if (phase==Phase.VERIFY && access.server().getTickCount()<stableAt) return;
            advance(player);
            publish();
        } catch (IllegalArgumentException ex) {
            stop(ex.getMessage());
        }
    }
}
