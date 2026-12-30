package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.lab.Assembler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Géométrie immuable d'une ROM, sans lecture du monde. Les repères bit et word sont
 * des positions absolues. Le serveur doit encore contrôler la dimension, sa hauteur,
 * la frontière du monde, la visibilité, les droits et la portée de chaque case.
 */
public record RomGrid(@NonNull BlockPos origin, @NonNull BlockPos bit, @NonNull BlockPos word,
                      int width, int capacity, boolean reverseBits, boolean reverseWords, @Nullable MirrorLayout layout,
                      @NonNull Wiring wiring,List<Bank> banks) {
    public RomGrid(@NonNull BlockPos origin,@NonNull BlockPos bit,@NonNull BlockPos word,
                   int width,int capacity,boolean reverseBits,boolean reverseWords,@Nullable MirrorLayout layout,
                   @NonNull Wiring wiring) {
        this(origin,bit,word,width,capacity,reverseBits,reverseWords,layout,wiring,List.of());
    }

    /**
     * Les rangs sont physiques, avant application du câblage logique. Les distances explicites
     * comptent des pas entiers sur la direction réduite. Une liste vide garde le pas mesuré.
     */
    public record Bank(@NonNull BlockPos origin,@NonNull BlockPos bit,@NonNull BlockPos word,
                       int count,List<Integer> bitOffsets,List<Integer> wordOffsets) {
        public Bank {
            check(count>=1 && count<=4096,"capacity");
            check(valid(origin) && valid(bit) && valid(word),"bounds");
            origin=origin.immutable();
            bit=bit.immutable();
            word=word.immutable();
            bitOffsets=offsets(bitOffsets);
            wordOffsets=offsets(wordOffsets);
            check(wordOffsets.isEmpty() || wordOffsets.size()==count,"axis");
        }

        private static List<Integer> offsets(List<Integer> source) {
            if (source==null || source.size()>4096) throw new IllegalArgumentException("axis");
            int previous=-1;
            for (var n:source) {
                if (n==null || n<=previous || previous<0 && n!=0) throw new IllegalArgumentException("axis");
                previous=n;
            }
            return List.copyOf(source);
        }

        private void append(int width,BlockPos[] positions,int start,java.util.Set<BlockPos> occupied) {
            check(bitOffsets.isEmpty() || bitOffsets.size()==width,"axis");
            Vector u=Vector.from(origin,bit), v=Vector.from(origin,word);
            check(width==1 || !u.zero(),"axis");
            check(count==1 || !v.zero(),"axis");
            check(width==1 || count==1 || !u.cross(v).zero(),"axis");
            if (!bitOffsets.isEmpty()) u=u.unit();
            if (!wordOffsets.isEmpty()) v=v.unit();
            for(int a=0;a<count;a++) for(int b=0;b<width;b++) {
                var p=position(origin,u,v,bitOffsets.isEmpty()?b:bitOffsets.get(b),
                        wordOffsets.isEmpty()?a:wordOffsets.get(a));
                check(occupied.add(p),"axis");
                positions[start+a*width+b]=p;
            }
        }
    }

    /** Index immuable des seules cases admises, pour éviter de reparcourir les banques à chaque pose. */
    private static final class Banks extends java.util.AbstractList<Bank> {
        private final List<Bank> entries;
        private final BlockPos[] positions;
        private final java.util.Set<BlockPos> occupied=new java.util.HashSet<>();

        Banks(List<Bank> source,int width,int capacity) {
            entries=List.copyOf(source);
            positions=new BlockPos[width*capacity];
            int start=0;
            for(var bank:entries) {
                check(start+bank.count()<=capacity,"capacity");
                bank.append(width,positions,start*width,occupied);
                start+=bank.count();
            }
            check(start==capacity,"capacity");
        }

        @Override public Bank get(int index) { return entries.get(index); }
        @Override public int size() { return entries.size(); }
    }

    public RomGrid withBanks(List<Bank> selected) {
        if (layout!=null || selected==null || selected.isEmpty() || selected.size()>4096)
            throw new IllegalArgumentException("axis");
        int total=0;
        for(var bank:selected) {
            if (bank==null) throw new IllegalArgumentException("axis");
            total+=bank.count();
        }
        var first=selected.getFirst();
        return new RomGrid(first.origin(),first.bit(),first.word(),width,total,reverseBits,reverseWords,
                null,wiring,selected);
    }
    /** Permutations avant inversion. Les listes vides signifient l'ordre naturel. */
    public record Wiring(List<Integer> bits,List<Integer> words,String inputs) {
        public Wiring(List<Integer> bits,List<Integer> words) { this(bits,words,""); }
        public static final @NonNull Wiring DIRECT=new Wiring(List.of(),List.of());

        public Wiring {
            check(inputs.length()<=4096 && inputs.matches("[NSEW]*"),"axis");
            bits=validate(bits);
            words=validate(words);
        }

        private static List<Integer> validate(List<Integer> values) {
            check(values.size()<=4096,"axis");
            var copy=List.copyOf(values);
            boolean direct=true;
            var seen=new boolean[copy.size()];
            for(int i=0;i<seen.length;i++) {
                int n=copy.get(i);
                check(n>=0 && n<seen.length && !seen[n],"axis");
                seen[n]=true;
                direct &= n==i;
            }
            return direct ? List.of() : copy;
        }

        private static List<Integer> order(int[] physical,int count,boolean reverse) {
            if (physical==null || physical.length!=count) throw new IllegalArgumentException("axis");
            var order=new ArrayList<Integer>(count);
            for (int n:physical) order.add(reverse?count-1-n:n);
            return order;
        }

        String suffix() {
            if (equals(DIRECT)) return "";
            var buf=java.nio.ByteBuffer.allocate(4+2*(bits.size()+words.size())+inputs.length());
            for (var order:List.of(bits,words)) {
                buf.putShort((short)order.size());
                for(int n:order) buf.putShort((short)n);
            }
            buf.put(inputs.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            return "|map="+java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(buf.array());
        }

        private static List<Integer> read(java.nio.ByteBuffer buf) {
            int length=buf.getShort();
            check(length>=0 && length<=4096,"rom.format");
            var order=new ArrayList<Integer>(length);
            for(int i=0;i<length;i++) order.add((int)buf.getShort());
            return order;
        }

        static @NonNull Wiring decode(String encoded) {
            try {
                var buf=java.nio.ByteBuffer.wrap(java.util.Base64.getUrlDecoder().decode(encoded));
                var bits=read(buf);
                var words=read(buf);
                var result=new Wiring(bits,words,java.nio.charset.StandardCharsets.US_ASCII.decode(buf).toString());
                check(!buf.hasRemaining(),"rom.format");
                return result;
            } catch (java.nio.BufferUnderflowException | IllegalArgumentException e) {
                throw new IllegalArgumentException("rom.format",e);
            }
        }
    }

    public RomGrid(@NonNull BlockPos origin,@NonNull BlockPos bit,@NonNull BlockPos word,
                   int width,int capacity,boolean reverseBits,boolean reverseWords,@Nullable MirrorLayout layout) {
        this(origin,bit,word,width,capacity,reverseBits,reverseWords,layout,Wiring.DIRECT);
    }

    public RomGrid remap(int[] physicalBits,int[] physicalWords) {
        var order=new Wiring(Wiring.order(physicalBits,width,reverseBits),Wiring.order(physicalWords,capacity,reverseWords),wiring.inputs());
        return new RomGrid(origin,bit,word,width,capacity,reverseBits,reverseWords,layout,order,banks);
    }

    public int physicalBit(int index) {
        check(index>=0 && index<width,"address");
        int n=wiring.bits().isEmpty()?index:wiring.bits().get(index);
        return reverseBits?width-1-n:n;
    }

    public int physicalWord(int address) {
        check(address>=0 && address<capacity,"address");
        int n=wiring.words().isEmpty()?address:wiring.words().get(address);
        return reverseWords?capacity-1-n:n;
    }

    public int logicalIndex(int physicalBit) {
        check(physicalBit>=0 && physicalBit<width,"address");
        int n=reverseBits?width-1-physicalBit:physicalBit;
        return wiring.bits().isEmpty()?n:wiring.bits().indexOf(n);
    }

    public int logicalWord(int physicalWord) {
        check(physicalWord>=0 && physicalWord<capacity,"address");
        int n=reverseWords?capacity-1-physicalWord:physicalWord;
        return wiring.words().isEmpty()?n:wiring.words().indexOf(n);
    }

    public RomGrid(@NonNull BlockPos origin, @NonNull BlockPos bit, @NonNull BlockPos word,
                   int width, int capacity, boolean reverseBits, boolean reverseWords) {
        this(origin,bit,word,width,capacity,reverseBits,reverseWords,null);
    }

    public boolean mirror() { return layout!=null; }

    public int partner(int address) {
        var layout=this.layout;
        if (layout==null || address<0 || address>=capacity) throw new IllegalArgumentException("address");
        return logicalWord(layout.partner(physicalWord(address)));
    }

    public @NonNull BlockPos output(int address,int index) {
        var layout=this.layout;
        if (layout==null) throw new IllegalArgumentException("axis");
        var p=at(address,index);
        return p.relative(layout.inward(),layout.side(physicalWord(address))==0?1:-1);
    }

    // Même réserve de 32 blocs que DimensionType.Y_SIZE, sans initialiser les registres de jeu.
    private static final int HEIGHT_LIMIT = ((1 << BlockPos.PACKED_Y_LENGTH) - 32) / 2;

    public RomGrid {
        check(width >= 1 && width <= 4096,"width");
        check(capacity >= 1 && capacity <= 4096,"capacity");
        check(wiring.inputs().isEmpty() || layout==null && wiring.inputs().length()==width*capacity,"axis");
        check(wiring.bits().isEmpty() || wiring.bits().size()==width,"axis");
        check(wiring.words().isEmpty() || wiring.words().size()==capacity,"axis");
        check(width * capacity <= 65536,"limit");
        origin = origin.immutable();
        bit = bit.immutable();
        word = word.immutable();
        check(valid(origin) && valid(bit) && valid(word),"bounds");
        Vector u = Vector.from(origin,bit);
        Vector v = Vector.from(origin,word);
        if (banks==null || banks.size()>capacity) throw new IllegalArgumentException("capacity");
        if (!banks.isEmpty()) {
            var first=banks.getFirst();
            check(layout==null && first.origin().equals(origin) && first.bit().equals(bit)
                    && first.word().equals(word),"axis");
            banks=new Banks(banks,width,capacity);
        } else if (layout!=null) layout.validate(origin,bit,word,width,capacity);
        else {
            check(width == 1 || !u.zero(),"axis");
            check(capacity == 1 || !v.zero(),"axis");
            check(width == 1 || capacity == 1 || !u.cross(v).zero(),"axis");
            // Les extrema de chaque coordonnée affine sont atteints sur ces quatre sommets.
            position(origin,u,v,width - 1,0);
            position(origin,u,v,0,capacity - 1);
            position(origin,u,v,width - 1,capacity - 1);
        }
        if (banks.isEmpty()) banks=List.of();
    }

    /** Un seul bit d'un mot, avec son adresse logique et son emplacement physique. */
    public record Cell(int address, int index, @NonNull BlockPos pos, boolean one) {}

    /** Nombre de cases de la mémoire, indépendamment du programme chargé. */
    public int size() { return width * capacity; }

    /** L’indice zéro correspond au poids fort. Les deux inversions portent sur la grille entière. */
    public @NonNull BlockPos at(int address, int index) {
        check(address >= 0 && address < capacity,"address");
        check(index >= 0 && index < width,"index");
        int row=physicalWord(address),line=physicalBit(index);
        if (banks instanceof Banks indexed)
            return java.util.Objects.requireNonNull(indexed.positions[row*width+line]);
        var mirror=layout;
        if (mirror!=null) return mirror.position(origin,word,row,line);
        return position(origin,Vector.from(origin,bit),Vector.from(origin,word),line,row);
    }

    /** Vérification exacte en temps constant, y compris pour un plan oblique ou une seule ligne. */
    public boolean contains(BlockPos p) {
        if (p == null || !valid(p)) return false;
        if (banks instanceof Banks indexed) return indexed.occupied.contains(p);
        if (layout!=null) {
            for (int bitIndex=0;bitIndex<width;bitIndex++) {
                if (at(0,bitIndex).getY()!=p.getY()) continue;
                for (int a=0;a<capacity;a++) if (at(a,bitIndex).equals(p)) return true;
            }
            return false;
        }
        if (width == 1 && capacity == 1) return origin.equals(p);
        Vector u = Vector.from(origin,bit);
        Vector v = Vector.from(origin,word);
        Vector delta = Vector.from(origin,p);
        long j = 0, k = 0;
        if (width == 1) k = delta.ratio(v);
        else if (capacity == 1) j = delta.ratio(u);
        else {
            // Si delta = j*u + k*v alors delta × v = j*(u × v) et u × delta = k*(u × v).
            Vector normal = u.cross(v);
            j = delta.cross(v).ratio(normal);
            k = u.cross(delta).ratio(normal);
        }
        // L'égalité finale élimine aussi les quotients non entiers et les points hors du plan.
        return j >= 0 && j < width && k >= 0 && k < capacity
                && p.equals(position(origin,u,v,j,k));
    }

    /** Décrit uniquement les mots fournis, dans l'ordre des adresses puis des poids décroissants. */
    public List<Cell> plan(Assembler.Image image) {
        return plan(image,0);
    }

    /** Conserve les repères, la capacité et l'adresse physique du partenaire miroir. */
    public List<Cell> plan(Assembler.Image image,int firstAddress) {
        check(image.width() == width,"width");
        check(firstAddress>=0 && firstAddress<capacity,"address");
        check(image.words().size() <= capacity-firstAddress,"capacity");
        List<Cell> cells = new ArrayList<>(width * image.words().size());
        for (var entry : image.words()) {
            for (int i = 0; i < width; i++) {
                int address=entry.address()+firstAddress;
                cells.add(new Cell(address,i,at(address,i),entry.bits().charAt(i) == '1'));
            }
        }
        return List.copyOf(cells);
    }

    // Après contrôle des repères, chaque composante est < 60 millions en valeur absolue.
    // Les produits croisés tiennent donc dans un long, contrairement à un int.
    private record Vector(long x, long y, long z) {
        static Vector from(BlockPos a, BlockPos b) {
            return new Vector((long)b.getX() - a.getX(),(long)b.getY() - a.getY(),(long)b.getZ() - a.getZ());
        }
        boolean zero() { return x == 0 && y == 0 && z == 0; }
        private static long gcd(long a,long b) { return b==0?a:gcd(b,a%b); }
        Vector unit() {
            long step=gcd(gcd(Math.abs(x),Math.abs(y)),Math.abs(z));
            return step==0?this:new Vector(x/step,y/step,z/step);
        }
        Vector cross(Vector b) { return new Vector(y*b.z - z*b.y,z*b.x - x*b.z,x*b.y - y*b.x); }
        long ratio(Vector divisor) {
            if (divisor.x != 0) return x / divisor.x;
            if (divisor.y != 0) return y / divisor.y;
            return z / divisor.z;
        }
    }

    private static @NonNull BlockPos position(BlockPos origin, Vector u, Vector v, long j, long k) {
        long x = origin.getX() + j*u.x + k*v.x;
        long y = origin.getY() + j*u.y + k*v.y;
        long z = origin.getZ() + j*u.z + k*v.z;
        check(valid(x,y,z),"bounds");
        return new BlockPos((int)x,(int)y,(int)z);
    }

    static boolean valid(BlockPos p) { return valid(p.getX(),p.getY(),p.getZ()); }
    private static boolean valid(long x, long y, long z) {
        return x >= -Level.MAX_LEVEL_SIZE && x < Level.MAX_LEVEL_SIZE
                && z >= -Level.MAX_LEVEL_SIZE && z < Level.MAX_LEVEL_SIZE
                && y >= -HEIGHT_LIMIT && y < HEIGHT_LIMIT;
    }

    private static void check(boolean ok, String code) {
        if (!ok) throw new IllegalArgumentException(code);
    }
}
