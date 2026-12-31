package fr.guimex.redstoneengineering.builder;

import com.google.gson.*;
import com.google.gson.stream.*;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.storage.LevelResource;

/** Format 1 pour les sections, format 2 pour les modifications exactes de l'aperçu. */
final class BusJournal {
    static final Gson JSON=new GsonBuilder().registerTypeAdapter(BlockPos.class,new TypeAdapter<BlockPos>() {
        @Override public void write(JsonWriter out,BlockPos pos) throws IOException { out.value(pos.asLong()); }
        @Override public BlockPos read(JsonReader in) throws IOException { return BlockPos.of(in.nextLong()); }
    }.nullSafe()).create();

    record Route(BlockPos a,BlockPos b,Options options,boolean french) {
        Route(Request r) { this(r.a(),r.b(),r.options(),r.french()); }
        Request request(ServerPlayer player) {
            return new Request(player.getUUID(),player.level().dimension(),a,b,Tool.BUS,Direction.EAST,1,false,
                    DyeColor.BLUE,options.bus().width(),french,null,null,"",options);
        }
    }

    record Entry(int format,String scope,Route route,int writes,int speed,List<BlockPos> obstacles,long signature) {
        Entry(int format,String scope,Route route,int writes,int speed) { this(format,scope,route,writes,speed,List.of(),0); }
    }
    private List<BlockPos> obstacles=List.of();
    private long signature;
    private boolean exact;
    private final Path plan;
    void exact(long id) { exact=true; signature=id; }
    void geometry(List<BlockPos> avoided,long shape) { obstacles=List.copyOf(avoided); signature=shape; }
    private final String scope;
    private final Path file;

    BusJournal(ServerPlayer player) {
        scope=player.getUUID()+"|"+player.level().dimension().identifier();
        file=path(player,"work");
        plan=path(player,"preview");
    }

    static Path path(ServerPlayer player,String kind) {
        var scope=player.getUUID()+"|"+player.level().dimension().identifier();
        var id=UUID.nameUUIDFromBytes(scope.getBytes(StandardCharsets.UTF_8));
        return player.level().getServer().getWorldPath(LevelResource.ROOT).resolve("re-bus-"+kind+"-"+id+".json");
    }

    static String encode(Object value) {
        String data=JSON.toJson(value);
        var crc=new CRC32();
        crc.update(data.getBytes(StandardCharsets.UTF_8));
        return crc.getValue()+"\n"+data;
    }

    static <T> T decode(String text,Class<T> type) throws IOException {
        int at=text.indexOf('\n');
        if (at<1) throw new IOException("header");
        String data=text.substring(at+1);
        var crc=new CRC32();
        crc.update(data.getBytes(StandardCharsets.UTF_8));
        if (!Long.toString(crc.getValue()).equals(text.substring(0,at))) throw new IOException("checksum");
        return Objects.requireNonNull(JSON.fromJson(data,type));
    }

    static void atomic(Path file,String text) throws IOException {
        var tmp=Files.createTempFile(file.getParent(),"re-bus-",".tmp");
        try {
            Files.writeString(tmp,text,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.SYNC);
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
    }

    Entry load() throws IOException {
        if (Files.notExists(file)) return null;
        if (Files.isSymbolicLink(file) || Files.size(file)>65536) throw new IOException("size");
        var entry=decode(Files.readString(file),Entry.class);
        if (entry.format!=1 && entry.format!=2 || !scope.equals(entry.scope) || entry.writes<0 || entry.format==1 && (entry.writes&1)!=0
                || !Set.of(16,32,64,128).contains(entry.speed)) throw new IOException("invalid");
        return entry;
    }

    boolean save(Request r,int writes,int speed) {
        try {
            var text=encode(new Entry(exact?2:1,scope,new Route(r),writes,speed,obstacles,signature));
            if (text.getBytes(StandardCharsets.UTF_8).length>65536) return false;
            atomic(file,text);
            return true;
        } catch (IOException | RuntimeException error) { return false; }
    }

    // Données primitives figées par le serveur. Seuls le codage et le disque quittent son fil.
    record Image(long id,Map<Integer,String> palette,long[] edits,long[] neighbors,boolean library,int inputs) {}
    boolean store(Image image) {
        try {
            var text=encode(image);
            if (text.getBytes(StandardCharsets.UTF_8).length>16*1024*1024) return false;
            atomic(plan,text);
            return true;
        } catch (IOException | RuntimeException error) { return false; }
    }

    Image read(long id) throws IOException {
        if (Files.isSymbolicLink(plan) || Files.size(plan)>16*1024*1024) throw new IOException("size");
        var image=decode(Files.readString(plan),Image.class);
        if (image.id!=id || image.edits.length==0 || image.edits.length%4!=0
                || image.inputs<0 || image.inputs>image.edits.length/4
                || image.edits.length>8*SectionRoute.LIMIT || image.neighbors.length%2!=0
                || image.neighbors.length>64*SectionRoute.LIMIT) throw new IOException("preview");
        return image;
    }

    boolean clear() {
        try { Files.deleteIfExists(file); if (exact) Files.deleteIfExists(plan); return true; }
        catch (IOException | SecurityException error) { return false; }
    }
}
