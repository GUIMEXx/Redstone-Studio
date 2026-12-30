package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BuilderServer.Edit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NonNull;

import fr.guimex.redstoneengineering.workbench.Notebook;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.LevelResource;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** Sauvegarde horizontale privée. Seules les écritures reconnues de l’atelier déplacent l’état attendu. */
final class ZoneBackup {
    private static final class Cell {
        final @NonNull BlockState original;
        final @NonNull BlockState support;
        @NonNull BlockState expected;

        Cell(BlockState original,BlockState support,BlockState expected) {
            this.original = java.util.Objects.requireNonNull(original);
            this.support = java.util.Objects.requireNonNull(support);
            this.expected = java.util.Objects.requireNonNull(expected);
        }

        Cell(ServerLevel level, BlockPos pos) {
            original = expected = level.getBlockState(java.util.Objects.requireNonNull(pos));
            support = level.getBlockState(pos.below());
        }
    }

    private final LinkedHashMap<BlockPos, Cell> cells = new LinkedHashMap<>();
    static final int LIMIT=512;
    private BlockPos conflict;
    private Notebook file;
    private boolean diskFailure;

    private static Notebook storage(ServerLevel level, UUID owner) {
        String scope=owner+"|"+level.dimension().identifier();
        var id=UUID.nameUUIDFromBytes(scope.getBytes(StandardCharsets.UTF_8));
        return new Notebook(level.getServer().getWorldPath(LevelResource.ROOT).resolve("re-zone-"+id+".json"));
    }

    boolean save(ServerLevel level,UUID owner) {
        file=storage(level,owner);
        return persist();
    }

    private boolean persist() {
        if (file==null) return true;
        if (conflict!=null) return file.put("zone","conflict "+conflict.asLong());
        var palette=new LinkedHashMap<BlockState,Integer>();
        var rows=new StringBuilder();
        for (var entry:cells.entrySet()) {
            var c=entry.getValue();
            rows.append(entry.getKey().asLong());
            for (var state:List.of(c.original,c.support,c.expected))
                rows.append(' ').append(palette.computeIfAbsent(state,_ -> palette.size()));
            rows.append('\n');
        }
        var data=new StringBuilder("RE-ZONE-1\n");
        for (var state:palette.keySet()) data.append(Block.getId(state)).append(' ').append(state).append('\n');
        return file.put("zone",data.append("#\n").append(rows).toString());
    }

    // Un changement de registre, une archive tronquée ou un état inconnu interdit la restauration.
    static ZoneBackup open(ServerLevel level,UUID owner) {
        var file=storage(level,owner);
        String data=file.get("zone","");
        if (file.recovered() || !data.startsWith("RE-ZONE-1\n")) return null;
        try {
            var zone=new ZoneBackup(level,List.of());
            zone.file=file;
            var palette=new ArrayList<BlockState>();
            String[] lines=data.split("\n");
            int i=1;
            while (!lines[i].equals("#")) {
                var line=lines[i++];
                int at=line.indexOf(' ');
                int id=Integer.parseInt(line.substring(0,at));
                var state=Block.stateById(id);
                if (id!=Block.getId(state) || !state.toString().equals(line.substring(at+1))) return null;
                palette.add(state);
            }
            while (++i<lines.length) {
                String[] row=lines[i].split(" ");
                if (row.length!=4 || zone.cells.size()>=LIMIT) return null;
                var pos=BlockPos.of(Long.parseLong(row[0]));
                var cell=new Cell(palette.get(Integer.parseInt(row[1])),palette.get(Integer.parseInt(row[2])),
                        palette.get(Integer.parseInt(row[3])));
                if (cell.original.hasBlockEntity() || cell.expected.hasBlockEntity()
                        || zone.cells.put(pos,cell)!=null) return null;
            }
            return zone.cells.isEmpty()?null:zone;
        } catch (IllegalArgumentException | IndexOutOfBoundsException invalid) { return null; }
    }

    boolean diskFailure() { return diskFailure; }

    ZoneBackup(ServerLevel level, List<BlockPos> positions) {
        for (var pos : positions) cells.put(pos, new Cell(level, pos));
    }

    /** Un changement inconnu ne devient pas légitime si une autre opération touche ensuite la même case. */
    void record(List<Edit> applied, List<Edit> reverse) {
        boolean touched=false;
        for (int i = 0; i < applied.size(); i++) {
            var change = applied.get(i);
            var cell = cells.get(change.pos());
            if (cell == null) continue;
            touched=true;
            if (change.before() != cell.expected || change.support() != cell.support || change.after().hasBlockEntity()
                    || i >= reverse.size() || !reverse.get(i).pos().equals(change.pos())) {
                if (conflict == null) conflict = change.support() != cell.support ? change.pos().below() : change.pos();
            } else cell.expected = reverse.get(i).before();
        }
        if (touched) diskFailure=!persist();
    }

    record Plan(List<Edit> edits, String error) {
        static Plan blocked(String cause, BlockPos pos) {
            return new Plan(List.of(), cause + " · " + pos.toShortString());
        }
    }

    /** Revalide aussi les blocs inchangés, absents du plan de restauration. */
    Plan restore(ServerPlayer player, BuilderServer.Request r) {
        if (conflict != null) return Plan.blocked(r.tr("Conflit enregistré", "Recorded conflict"), conflict);
        var changes = new ArrayList<Edit>();
        for (var entry : cells.entrySet()) {
            var pos = java.util.Objects.requireNonNull(entry.getKey());
            var cell = entry.getValue();
            if (!BuilderServer.reachable(player, pos))
                return Plan.blocked(r.tr("Zone inaccessible", "Area unavailable"), pos);
            if (player.level().getBlockState(pos) != cell.expected)
                return Plan.blocked(r.tr("Bloc modifié", "Block changed"), pos);
            if (player.level().getBlockState(pos.below()) != cell.support)
                return Plan.blocked(r.tr("Support modifié", "Support changed"), pos.below());
            if (cell.expected != cell.original)
                changes.add(new Edit(pos, cell.expected, cell.original, cell.support, false));
        }
        return new Plan(List.copyOf(changes), "");
    }
}
