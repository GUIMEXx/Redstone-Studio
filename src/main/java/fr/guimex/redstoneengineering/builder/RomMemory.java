package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.workbench.Notebook;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.NonNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.Objects;

/**
 * Description d'une mémoire physique. Aucun accès aux blocs ou aux chunks.
 * Le serveur revalide les états, les entités, les supports et les droits en jeu.
 */
public record RomMemory(String name, RomGrid grid, BlockPos onePos, BlockPos zeroPos,
                        BlockState one, BlockState zero, char air) {
    public RomMemory(String name, RomGrid grid, BlockPos onePos, BlockPos zeroPos, BlockState one, BlockState zero) {
        this(name,grid,onePos,zeroPos,one,zero,'?');
    }

    private static final String VERSION = "RE-ROM-1";

    public RomMemory {
        checkName(name);
        if (!supported(one) || !supported(zero)) throw new IllegalArgumentException("rom.state");
        if (torch(one) && !zero.is(Blocks.AIR) || torch(zero) && !one.is(Blocks.AIR))
            throw new IllegalArgumentException("rom.state");
        if (grid == null || onePos == null || zeroPos == null || !RomGrid.valid(onePos) || !RomGrid.valid(zeroPos)
                || onePos.equals(zeroPos) || one == zero || grid.contains(onePos) || grid.contains(zeroPos))
            throw new IllegalArgumentException("rom.examples");
        if (!grid.wiring().inputs().isEmpty() && (!one.is(Blocks.REPEATER) || zero.is(Blocks.REPEATER)))
            throw new IllegalArgumentException("rom.state");
        if (grid.mirror() && (!one.is(Blocks.REPEATER) || zero.isAir() || zero.is(Blocks.REPEATER)
                || zero.is(Blocks.COMPARATOR))) throw new IllegalArgumentException("rom.state");
        if (air!='?' && (!grid.mirror() || air!='0' && air!='1')) throw new IllegalArgumentException("rom.state");
        onePos = onePos.immutable();
        zeroPos = zeroPos.immutable();
    }

    static boolean torch(BlockState state) {
        return state.is(Blocks.REDSTONE_TORCH) || state.is(Blocks.REDSTONE_WALL_TORCH);
    }

    boolean torchPair() { return torch(one) || torch(zero); }

    /** FACING pointe à l'entrée du répéteur. La sortie se trouve sur la face opposée. */
    public @NonNull BlockState state(RomGrid.Cell cell) {
        if (!cell.one()) return Objects.requireNonNull(zero);
        var inputs=grid.wiring().inputs();
        if (!inputs.isEmpty()) {
            int physical=grid.physicalWord(cell.address())*grid.width()+grid.physicalBit(cell.index());
            var facing=switch(inputs.charAt(physical)) {
                case 'N' -> Direction.NORTH;
                case 'S' -> Direction.SOUTH;
                case 'E' -> Direction.EAST;
                default -> Direction.WEST;
            };
            return Objects.requireNonNull(one.setValue(RepeaterBlock.FACING,facing));
        }
        if (!grid.mirror()) return Objects.requireNonNull(one);
        var output=grid.output(cell.address(),cell.index());
        var layout=grid.layout();
        if (layout==null || !grid.at(cell.address(),cell.index()).equals(cell.pos()))
            throw new IllegalArgumentException("axis");
        var facing=output.relative(layout.inward()).equals(cell.pos()) ? layout.inward() : layout.inward().getOpposite();
        return Objects.requireNonNull(one.<Direction,Direction>setValue(RepeaterBlock.FACING,facing));
    }

    // Ordre fixe du journal. Les codes 0 à 2 restent réservés aux modèles exacts et à l’air.
    private static final class Colors {
        static final List<BlockState> STATES=states();
        static final Map<BlockState,Integer> IDS=new HashMap<>();
        static {
            for (int i=0;i<STATES.size();i++) IDS.put(STATES.get(i),i);
        }

        private static List<BlockState> states() {
            var result=new java.util.ArrayList<BlockState>();
            var colors=List.<@NonNull DyeColor>of(DyeColor.WHITE,DyeColor.ORANGE,DyeColor.MAGENTA,DyeColor.LIGHT_BLUE,
                    DyeColor.YELLOW,DyeColor.LIME,DyeColor.PINK,DyeColor.GRAY,DyeColor.LIGHT_GRAY,
                    DyeColor.CYAN,DyeColor.PURPLE,DyeColor.BLUE,DyeColor.BROWN,DyeColor.GREEN,DyeColor.RED,DyeColor.BLACK);
            for (var color:colors) result.add(Blocks.WOOL.pick(color).defaultBlockState());
            for (var color:colors) result.add(Blocks.CONCRETE.pick(color).defaultBlockState());
            for (var color:colors) result.add(Blocks.STAINED_GLASS.pick(color).defaultBlockState());
            return List.copyOf(result);
        }
    }

    static BlockState archivedColor(int code) {
        if (code<3 || code>=3+Colors.STATES.size()) throw new IllegalArgumentException("storage");
        return Colors.STATES.get(code-3);
    }

    int colorCode(BlockState actual) {
        int id=Colors.IDS.getOrDefault(actual,-1);
        return id<0 || colorBit(actual)=='?' ? -1 : id+3;
    }

    char colorBit(BlockState actual) {
        int id=Colors.IDS.getOrDefault(actual,-1);
        if (id<0) return '?';
        boolean low=Colors.IDS.getOrDefault(zero,-16)/16==id/16;
        boolean high=Colors.IDS.getOrDefault(one,-16)/16==id/16;
        return low==high?'?':low?'0':'1';
    }

    public char logical(int address,int index,BlockState actual) {
        if (actual==zero) return '0';
        if (actual==null) return '?';
        if (actual!=one && !actual.isAir() && !actual.is(Blocks.REPEATER)) return colorBit(actual);
        if (grid.mirror() && actual.is(Blocks.AIR)) return air;
        if ((grid.mirror() || !grid.wiring().inputs().isEmpty()) && actual.is(Blocks.REPEATER))
            actual=actual.setValue(RepeaterBlock.POWERED,false).setValue(RepeaterBlock.LOCKED,false);
        return actual==state(new RomGrid.Cell(address,index,grid.at(address,index),true))?'1':'?';
    }

    private static void checkName(String name) {
        if (name == null || name.length() > 32 || !name.equals(name.strip())
                || !name.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} ._-]*"))
            throw new IllegalArgumentException("rom.name");
    }

    /** Seuls les états vanilla reproductibles sont décodables. Aucun contenu d'entité n'est copié. */
    private static final class Palette {
        static final Map<String, BlockState> STATES = create();

        private static Map<String, BlockState> create() {
            Map<String, BlockState> map = new HashMap<>();
            for (Block block : List.of(Blocks.AIR, Blocks.STONE, Blocks.SMOOTH_STONE, Blocks.GLASS))
                add(map, block.defaultBlockState());
            for (var color : DyeColor.values()) {
                add(map, Blocks.WOOL.pick(color).defaultBlockState());
                add(map, Blocks.CONCRETE.pick(color).defaultBlockState());
                add(map, Blocks.STAINED_GLASS.pick(color).defaultBlockState());
            }
            for (var state : Blocks.REPEATER.getStateDefinition().getPossibleStates())
                if (!state.getValue(RepeaterBlock.POWERED) && !state.getValue(RepeaterBlock.LOCKED)) add(map, state);
            for (var state : Blocks.COMPARATOR.getStateDefinition().getPossibleStates())
                if (!state.getValue(ComparatorBlock.POWERED)) add(map, state);
            for (var block:List.of(Blocks.REDSTONE_TORCH,Blocks.REDSTONE_WALL_TORCH))
                for (var state:block.getStateDefinition().getPossibleStates())
                    if (state.getValue(BlockStateProperties.LIT)) add(map,state);
            return Map.copyOf(map);
        }

        private static void add(Map<String, BlockState> map, BlockState state) {
            if (map.put(describe(state), state) != null) throw new IllegalStateException("rom.state");
        }
    }

    /** Identifiant stable et propriétés sélectionnées, communs au fichier et à l'aperçu. */
    public static String describe(BlockState state) {
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (torch(state)) {
            String face=state.is(Blocks.REDSTONE_WALL_TORCH)
                    ? "facing="+state.getValue(BlockStateProperties.HORIZONTAL_FACING)+"," : "";
            return id+"["+face+"lit="+state.getValue(BlockStateProperties.LIT)+"]";
        }
        if (state.is(Blocks.REPEATER))
            return id + "[facing=" + state.getValue(RepeaterBlock.FACING) + ",delay=" + state.getValue(RepeaterBlock.DELAY) + "]";
        if (state.is(Blocks.COMPARATOR))
            return id + "[facing=" + state.getValue(ComparatorBlock.FACING) + ",mode=" + state.getValue(ComparatorBlock.MODE) + "]";
        return id;
    }

    /** Compare aussi l'état entier pour refuser une diode alimentée ou verrouillée. */
    public static boolean supported(BlockState state) {
        return state != null && state == Palette.STATES.get(describe(state));
    }

    /** Une ligne indépendante des numéros internes du registre Minecraft. */
    public String encode() {
        var layout=grid.layout();
        String header=String.join("|", VERSION, name, point(grid.origin()), point(grid.bit()), point(grid.word()),
                Integer.toString(grid.width()), Integer.toString(grid.capacity()),
                Boolean.toString(grid.reverseBits()), Boolean.toString(grid.reverseWords()),
                point(onePos), point(zeroPos), describe(one), describe(zero))
                + (layout==null ? "" : "|"+layout.encode()) + (air=='?' ? "" : "|air="+air) + grid.wiring().suffix();
        if (grid.banks().isEmpty()) return header;
        var result=new StringBuilder(header).append("|banks=");
        for(var bank:grid.banks()) {
            result.append(point(bank.origin())).append('/').append(point(bank.bit())).append('/')
                    .append(point(bank.word())).append('/').append(bank.count()).append('/');
            for(int offset:bank.bitOffsets()) result.append(offset).append(',');
            result.append('/');
            for(int offset:bank.wordOffsets()) result.append(offset).append(',');
            result.append(';');
            // Garder de la place pour les caractères multioctets du nom dans le journal writeUTF.
            if (result.length()>65000) throw new IllegalArgumentException("rom.limit");
        }
        return result.toString();
    }

    private static List<Integer> offsets(String field) {
        if (field.isEmpty()) return List.of();
        return java.util.Arrays.stream(field.split(",")).map(Integer::valueOf).toList();
    }

    private static List<RomGrid.Bank> parseBanks(String text) {
        var banks=new java.util.ArrayList<RomGrid.Bank>();
        for(String row:text.split(";")) {
            var parts=row.split("/",-1);
            if (parts.length!=6 || banks.size()>=4096) throw new IllegalArgumentException("rom.format");
            banks.add(new RomGrid.Bank(parsePoint(parts[0]),parsePoint(parts[1]),parsePoint(parts[2]),
                    Integer.parseInt(parts[3]),offsets(parts[4]),offsets(parts[5])));
        }
        return banks;
    }

    private static String point(BlockPos p) {
        return p.getX() + "," + p.getY() + "," + p.getZ();
    }

    private static @NonNull BlockPos parsePoint(String input) {
        String[] parts = input.split(",", -1);
        if (parts.length != 3) throw new IllegalArgumentException("rom.format");
        return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
    }

    /** Refuse les versions inconnues, les champs en trop et les écritures non canoniques. */
    public static RomMemory decode(String text) {
        if (text == null || text.length() > 65000) throw new IllegalArgumentException("rom.format");
        int bankStart=text.lastIndexOf("|banks=");
        String body=bankStart<0?text:text.substring(0,bankStart);
        int at=body.lastIndexOf("|map=");
        var wiring=at<0?RomGrid.Wiring.DIRECT:RomGrid.Wiring.decode(body.substring(at+5));
        String[] f = (at<0?body:body.substring(0,at)).split("\\|", -1);
        if ((f.length < 13 || f.length > 15) || !VERSION.equals(f[0])) throw new IllegalArgumentException("rom.format");
        try {
            var grid = new RomGrid(parsePoint(f[2]), parsePoint(f[3]), parsePoint(f[4]),
                    Integer.parseInt(f[5]), Integer.parseInt(f[6]), Boolean.parseBoolean(f[7]), Boolean.parseBoolean(f[8]),
                    f.length>=14 ? MirrorLayout.decode(f[13]) : null,wiring,
                    bankStart<0?List.of():parseBanks(text.substring(bankStart+7)));
            var memory = new RomMemory(f[1], grid, parsePoint(f[9]), parsePoint(f[10]),
                    Palette.STATES.get(f[11]), Palette.STATES.get(f[12]),
                    f.length==15 && f[14].length()==5 ? f[14].charAt(4) : '?');
            if (!memory.encode().equals(text)) throw new IllegalArgumentException("rom.format");
            return memory;
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("rom.format", error);
        }
    }

    private static Catalog catalog(ServerLevel level) {
        var server = level.getServer();
        if (!server.isSameThread()) throw new IllegalStateException("server");
        return new Catalog(server.getWorldPath(LevelResource.ROOT), level.dimension().identifier().toString());
    }

    /** Liste triée propre au monde et à la dimension, sur le fil serveur. */
    public static List<String> names(ServerLevel level) { return catalog(level).names(); }

    /** Enregistre une nouvelle mémoire. Le remplacement nécessite une confirmation distincte. */
    public void save(ServerLevel level) { save(level, false); }

    /** Le paramètre replace vaut vrai uniquement après accord explicite de remplacement. */
    public void save(ServerLevel level, boolean replace) { catalog(level).save(this, replace); }

    /** Un texte vide enregistre uniquement la géométrie. */
    public void save(ServerLevel level, boolean replace, String profile) {
        catalog(level).save(this,replace,profile);
    }

    public String profile(ServerLevel level) { return catalog(level).profile(this); }

    /** Recharge une description. L'appelant doit revalider ses exemples dans le monde. */
    public static RomMemory load(ServerLevel level, String name) { return catalog(level).load(name); }

    /** Un seul changement atomique pour les profils et leurs noms, sans chemin fourni par le joueur. */
    static final class Catalog {
        private static final int LIMIT = 128;
        private final Notebook book;
        private final String header;
        private final Map<String, RomMemory> profiles = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

        Catalog(Path root, String dimension) {
            var key = UUID.nameUUIDFromBytes(dimension.getBytes(StandardCharsets.UTF_8));
            var file = root.resolve("redstoneengineering-rom-" + key + ".json");
            header = "RE-MEMORIES-1|" + dimension;
            book = new Notebook(file);
            if (book.readOnly()) throw new IllegalArgumentException("rom.storage");
            String data = book.get("profiles", "");
            if (data.isEmpty() && Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return;
            String[] lines = data.split("\n", -1);
            if (!lines[0].equals(header) || lines.length < 2 || lines.length > LIMIT + 1)
                throw new IllegalArgumentException("rom.format");
            for (int i = 1; i < lines.length; i++) {
                RomMemory memory = decode(lines[i]);
                if (profiles.putIfAbsent(memory.name(), memory) != null)
                    throw new IllegalArgumentException("rom.format");
            }
        }

        List<String> names() { return profiles.values().stream().map(memory -> memory.name()).toList(); }

        RomMemory load(String name) {
            checkName(name);
            var result = profiles.get(name);
            if (result == null) throw new IllegalArgumentException("rom.missing");
            return result;
        }

        private static String key(String name) {
            // Même équivalence de casse que le catalogue, même pour les noms accentués.
            var folded = new StringBuilder();
            name.codePoints().map(Character::toUpperCase).map(Character::toLowerCase).forEach(folded::appendCodePoint);
            return "assembler." + UUID.nameUUIDFromBytes(folded.toString().getBytes(StandardCharsets.UTF_8));
        }

        private static void validate(RomMemory memory,String profile) {
            if (profile.isEmpty()) return;
            if (profile.length()>30_000 || profile.indexOf(0)>=0) throw new IllegalArgumentException("rom.profile");
            try {
                // La directive brute vérifie aussi la largeur, même sans programme prêt à assembler.
                fr.guimex.redstoneengineering.lab.Assembler.assemble(profile,
                        ".bits "+"0".repeat(memory.grid().width()));
            } catch (fr.guimex.redstoneengineering.lab.Assembler.Problem invalid) {
                throw new IllegalArgumentException("rom.profile",invalid);
            }
        }

        String profile(RomMemory memory) {
            if (!memory.equals(profiles.get(memory.name()))) return "";
            String profile=book.get(key(memory.name()),"");
            validate(memory,profile);
            return profile;
        }

        void save(RomMemory memory, boolean replace) {
            if (memory.equals(profiles.get(memory.name()))) return;
            save(memory,replace,"");
        }

        void save(RomMemory memory, boolean replace, String profile) {
            validate(memory,profile);
            var old = profiles.get(memory.name());
            String key=key(memory.name());
            if (memory.equals(old) && profile.equals(book.get(key,""))) return;
            if (old != null && !replace) throw new IllegalArgumentException("rom.exists");
            if (old == null && profiles.size() >= LIMIT) throw new IllegalArgumentException("rom.limit");
            var next = new TreeMap<String, RomMemory>(String.CASE_INSENSITIVE_ORDER);
            next.putAll(profiles);
            next.put(memory.name(), memory);
            var data = new StringBuilder(header);
            for (var value : next.values()) data.append('\n').append(value.encode());
            if (!book.putPair("profiles",data.toString(),key,profile)) throw new IllegalArgumentException("rom.storage");
            profiles.put(memory.name(), memory);
        }
    }
}
