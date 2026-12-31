package fr.guimex.redstoneengineering.client.builder;

import org.jspecify.annotations.NonNull;
import java.util.Objects;
import fr.guimex.redstoneengineering.builder.BusCopy;
import fr.guimex.redstoneengineering.builder.BusPlanner;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DiodeBlock;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Réglages du monde courant. Le serveur reçoit une copie immuable à chaque calcul. */
final class BusSettings {
    private @NonNull Layout start=Layout.RIGHT,end=Layout.RIGHT;
    private @NonNull Mode mode=Mode.AUTO;
    private @NonNull Vertical ascent=Vertical.AUTO,descent=Vertical.AUTO;
    private static final int LIMIT=BusPlanner.MAX_BITS;
    private int minOutput=1;
    private int width=2,pitch=2,columns=4,bit=-1;
    private boolean sync=true,stairs=true,supports=true,advanced;

    private final HashMap<Integer,BlockPos> pinsA=new HashMap<>(),pinsB=new HashMap<>();
    private boolean reverse;
    private int port;
    void resetPorts() { pinsA.clear(); pinsB.clear(); endPitch=0; reverse=false; port=0; }
    fr.guimex.redstoneengineering.builder.BuilderServer.Pins pins() {
        return new fr.guimex.redstoneengineering.builder.BuilderServer.Pins(pinsA,pinsB,reverse);
    }
    fr.guimex.redstoneengineering.builder.BuilderServer.Pins outputPins(BlockPos a,BlockPos b,Config cfg) {
        if (endPitch==0 || b==null || a==null || !progressive() || branch!=null || end==Layout.MATRIX) return pins();
        var ports=new HashMap<>(BusPlanner.spacedOutput(a,b,cfg,endPitch));
        ports.putAll(pinsB);
        return new fr.guimex.redstoneengineering.builder.BuilderServer.Pins(pinsA,ports,reverse);
    }

    private void pin(Panel p,HashMap<Integer,BlockPos> pins) {
        var pos=aim();
        if (pos==null) { p.message(tr("Vise un fil ou un support.","Aim at a wire or support.")); return; }
        pins.put(port,pos);
        BuilderTools.refresh(p);
    }
    void loadBus(Config cfg) {
        resetPorts();
        resetBranch();
        width(cfg.width());
        start=java.util.Objects.requireNonNull(cfg.start());
        end=java.util.Objects.requireNonNull(cfg.end());
        pitch=cfg.pitch();
        columns=cfg.columns();
        mode=java.util.Objects.requireNonNull(cfg.mode());
        sync=cfg.sync();
        stairs=cfg.stairs();
        ascent=Objects.requireNonNull(cfg.ascent());
        descent=Objects.requireNonNull(cfg.descent());
        supports=cfg.supports();
        minOutput=cfg.minOutput();
        base=cfg.base();
        overrides.clear();
        overrides.putAll(cfg.overrides());
        colors=overrides.isEmpty()?Colors.UNIFORM:Colors.CUSTOM;
        branch=cfg.branch();
        independent=cfg.copy().independent();
        copyText=String.join(",",cfg.copy().bits().stream().map(i->i.toString()).toList());
        progressive=false;
    }

    void retryMode() { mode=Mode.AUTO; }

    void auto() {
        ascent=descent=Vertical.AUTO;
        start=end=Layout.RIGHT;
        mode=Mode.AUTO;
        pitch=2;
        minOutput=1;
        progressive=false;
        sync=stairs=supports=true;
        resetPorts();
        clearCopy();
        replace=null;
        BuilderTools.automaticPath();
    }

    private Finish base=new Finish(Material.WOOL,DyeColor.BLUE), replace;
    private final HashMap<Integer,Finish> overrides=new HashMap<>();
    private BlockPos branch;
    private final ArrayList<BlockPos> outlets=new ArrayList<>();
    private boolean alternating,showOutputs;
    private String custom;

    private List<Integer> sizes() {
        if (custom==null) return List.of();
        var values=new ArrayList<Integer>();
        for (String part:custom.split("[+,]",-1)) values.add(number(part.strip()));
        return values;
    }

    private void customize(Panel p) {
        if (custom==null) {
            var auto=snapshot(0,false);
            var initial=new java.util.StringJoiner(" + ");
            for (int i=0;i<=outlets.size();i++) initial.add(Integer.toString(auto.count(i)));
            custom=initial.toString();
            alternating=false;
        } else custom=null;
        BuilderTools.refresh(p);
    }

    String splitError(Config cfg) {
        int n=cfg.outlets().size()+1;
        if (cfg.sizes().size()!=n) return tr("Nombre de fils par sortie · ","Lines per output · ")+n;
        if (cfg.sizes().contains(0)) return tr("Utilise des nombres positifs séparés par +.","Use positive numbers separated by +.");
        int total=cfg.sizes().stream().mapToInt(size->size).sum();
        return total+" / "+cfg.width()+tr(" bits · ajuste le total."," bits · adjust the total.");
    }

    Config snapshot(int bits,boolean audit) {
        return new Config(bits==0?width:bits,LIMIT,start,end,pitch,columns,mode,sync,stairs,supports,
                base,active(bits==0?width:bits),branch,replace,audit,bits==1?List.of():outlets,alternating,bits==1?List.of():sizes(),minOutput,
                branch==null?BusCopy.ALL:BusCopy.parse(copyText,independent),ascent,descent);
    }
    void width(int bits) {
        if (width!=bits || this==BuilderTools.settings() && bits!=BuilderTools.routeBits()) {
            resetPorts();
            if (this==BuilderTools.settings()) BuilderTools.clear();
        }
        width=bits;
        bit=-1;
    }
    void resetBranch() { pickingOutputs=false;clearCopy();replace=null;outlets.clear();custom=null;showOutputs=alternating=false; }

    boolean pickingOutputs;

    private String outputError(BlockPos a,BlockPos b) {
        if (a==null || b==null) return tr("Fixe A puis B dans Zone.","Set A and B in Area.");
        if (branch!=null) return tr("Retire la copie C.","Remove copy C.");
        if (outlets.size()+1>=width) return tr("Augmente la largeur du bus.","Increase the bus width.");
        return "";
    }

    String addOutput(BlockPos a,BlockPos b) {
        var error=outputError(a,b);
        if (!error.isEmpty()) return error;
        var pos=aim();
        if (pos==null) return tr("Vise un fil ou un support.","Aim at a wire or support.");
        if (Objects.equals(pos,a) || Objects.equals(pos,b) || outlets.contains(pos))
            return tr("Point déjà choisi.","Point already selected.");
        var client=Minecraft.getInstance();
        var level=client.level;
        if (level==null || !level.getChunkSource().hasChunk(pos.getX()>>4,pos.getZ()>>4))
            return tr("Rapproche-toi de la sortie.","Move closer to the output.");
        if (DiodeBlock.isDiode(level.getBlockState(pos)))
            return tr("Vise le support avant le relais.","Aim at the support before the repeater.");
        resetPorts();
        outlets.add(pos.immutable());
        custom=null;
        BuilderTools.clear();
        return tr("Sortie ","Output ")+(outlets.size()+1)+" · "+pos.toShortString();
    }

    private void outputs(Panel p,BlockPos a,BlockPos b) {
        p.text(tr("B est la première sortie. Multiclé en main, clic droit pour ajouter, clic gauche pour terminer.",
                "B is the first output. Hold the wrench. Right-click to add, left-click to finish."));
        p.button(tr("Pointer en jeu","Pick in world"),()->{
            var client=Minecraft.getInstance();
            var error=outputError(a,b);
            if (!error.isEmpty()) { p.message(error);return; }
            if (!Wrench.equipped(client) || !Permissions.allowed(Permissions.Right.MEASURE)) {
                p.message(tr("Prends la Multiclé et active les mesures.","Hold the wrench and enable measurements."));return;
            }
            BuilderTools.clear();
            client.gui.setScreen(null);
            pickingOutputs=true;
            DiodeControls.notice(tr("Droit · ajouter   Gauche · terminer","Right · add   Left · finish"));
        });
        p.pair(tr("Ajouter une sortie","Add output"),()->{
            var message=addOutput(a,b);
            p.refresh();
            p.message(message);
        },tr("Retirer la dernière sortie","Remove last output"),()->{
            if (!outlets.isEmpty()) { outlets.removeLast();custom=null; }
            BuilderTools.refresh(p);
        });
        var preview=new Object() { Config cfg=snapshot(0,false); };
        if (!outlets.isEmpty()) {
            p.button(custom==null?tr("Choisir les tailles","Set output sizes"):tr("Répartir automatiquement","Split automatically"),
                    ()->customize(p));
        }
        if (custom==null) {
            p.button(alternating?tr("Répartition · alternée","Split · alternating"):tr("Répartition · par groupes","Split · groups"),
                    ()->{alternating=!alternating;BuilderTools.refresh(p);});
        } else {
            p.field(tr("Bits par sortie · total ","Bits per output · total ")+width,custom,1536,
                    value->{custom=value;preview.cfg=snapshot(0,false);BuilderTools.clear();p.message("");});
            p.live(()->{
                var current=preview.cfg;
                return current.validSizes()?tr("Total correct · ","Total OK · ")+width+" bits":splitError(current);
            });
        }
        if (b==null) return;
        var cfg=snapshot(0,false);
        int n=outlets.size()+1;
        if (width<n) {p.text(tr("Prévois un bit par sortie.","Allow one bit per output."));return;}
        for (int group=0;group<n;group++) {
            int index=group;
            String name=group==0?"B":""+(group+1);
            String pos=(group==0?b:outlets.get(group-1)).toShortString();
            if (custom==null) p.text(name+" · "+range(cfg,index)+" → "+pos);
            else p.live(()->{
                var current=preview.cfg;
                return name+" · "+(current.validSizes()?range(current,index):"…")+" → "+pos;
            });
        }
    }

    private static String range(Config cfg,int group) {
        int step=cfg.alternating()?cfg.outlets().size()+1:1;
        int first=cfg.first(group),last=first+step*(cfg.count(group)-1);
        return first==last?"Bit "+first:"Bits "+first+"–"+last+(step==1?"":tr(" · pas "," · step ")+step);
    }

    private static String axis(Layout l) {
        return switch(l) {
            case RIGHT -> tr("Horizontal","Horizontal");
            case UP -> tr("↑ Haut","↑ Up");
            case DOWN -> tr("↓ Bas","↓ Down");
            case EAST -> tr("→ Est","→ East");
            case WEST -> tr("← Ouest","← West");
            case SOUTH -> tr("Sud","South");
            case NORTH -> tr("Nord","North");
            case MATRIX -> tr("Matrice","Matrix");
        };
    }

    private static <T extends Enum<T>> @NonNull T next(@NonNull T value) {
        var all=value.getDeclaringClass().getEnumConstants();
        return Objects.requireNonNull(all[(value.ordinal()+1)%all.length]);
    }

    private BlockPos aim() {
        var target=BuilderTools.target();
        var level=Minecraft.getInstance().level;
        if (target==null || level==null || !Permissions.allowed(Permissions.Right.MEASURE)) return null;
        var state=level.getBlockState(target);
        return DiodeBlock.isDiode(state)||state.is(Blocks.REDSTONE_WIRE)?target:target.above();
    }

    private void infer(Panel p,BlockPos origin,boolean first,boolean automatic) {
        if (origin==null || !Permissions.allowed(Permissions.Right.MEASURE)) {
            p.message(tr("Marque le premier fil (bit 0) et active les mesures.","Mark the first line (bit 0) and enable measurements."));return;
        }
        var level=Minecraft.getInstance().level;
        if (level==null) return;
        var last=automatic?null:aim();
        Direction chosen=null;
        int count=1;
        for(var direction:Direction.values()) {
            int n=1;
            for(int i=1;i<LIMIT;i++) {
                var cell=origin.relative(direction,i*pitch);
                if (!automatic) {
                    if (Objects.equals(cell,last)) { n=i+1;break; }
                    continue;
                }
                if (!level.getChunkSource().hasChunk(cell.getX()>>4,cell.getZ()>>4)) break;
                var state=level.getBlockState(cell);
                if (!state.is(Blocks.REDSTONE_WIRE) && !DiodeBlock.isDiode(state)
                        && !(state.isAir() && !level.getBlockState(cell.below()).isAir()
                        && level.getBlockState(cell.below().relative(direction.getOpposite())).isAir())) break;
                n++;
            }
            if (n>count) { count=n;chosen=direction; }
            else if (n==count && n>1) chosen=null;
        }
        if (chosen==null) {
            p.message(tr("Plusieurs choix possibles. Vise le dernier fil et vérifie l’écart.","Several matches. Aim at the last line and check the spacing."));return;
        }
        if(first) start=Layout.valueOf(chosen.name()); else end=Layout.valueOf(chosen.name());
        width(count);
        BuilderTools.refresh(p);
        p.message(count+tr(" bits proposés. Vérifie A et B."," suggested bits. Check A and B."));
    }

    private enum Colors { UNIFORM, AUTO, CUSTOM }
    private Colors colors=Colors.UNIFORM;
    private Finish draft;
    private boolean colorsPage;
    Finish draftChoice() { return draft; }
    boolean hints=true;
    private static final java.nio.file.Path PREFS=net.fabricmc.loader.api.FabricLoader.getInstance()
            .getConfigDir().resolve("redstone-studio-routing.properties");

    BusSettings() {
        var values=new java.util.Properties();
        if (java.nio.file.Files.isRegularFile(PREFS)) try (var in=java.nio.file.Files.newInputStream(PREFS)) {
            values.load(in);
            hints=Boolean.parseBoolean(values.getProperty("hints","true"));
            base=new Finish(Material.valueOf(values.getProperty("material","WOOL")),
                    DyeColor.valueOf(Objects.requireNonNull(values.getProperty("color","BLUE"))));
        } catch (java.io.IOException | IllegalArgumentException ignored) {
            // Les préférences sont facultatives, indépendantes du monde.
        }
    }

    private void save(Panel p) {
        var values=new java.util.Properties();
        values.setProperty("material",base.material().name());
        values.setProperty("color",base.color().name());
        values.setProperty("hints",Boolean.toString(hints));
        try (var out=java.nio.file.Files.newOutputStream(PREFS)) {
            values.store(out,null);
        } catch (java.io.IOException error) {
            p.message(tr("Préférences non enregistrées.","Could not save preferences."));
        }
    }

    static @NonNull String text(String key) {
        return Objects.requireNonNull(net.minecraft.network.chat.Component.translatable("routing.redstoneengineering."+key).getString());
    }

    private static @NonNull ItemStack icon(Finish style) {
        var block=switch(style.material()) {
            case WOOL -> Blocks.WOOL.pick(style.color());
            case GLASS -> Blocks.STAINED_GLASS.pick(style.color());
            case CONCRETE -> Blocks.CONCRETE.pick(style.color());
            case TERRACOTTA -> Blocks.DYED_TERRACOTTA.pick(style.color());
        };
        return new ItemStack(Objects.requireNonNull(block));
    }

    private ItemStack cachedIcon;
    private Finish cachedBase;
    @NonNull ItemStack blockIcon() {
        if (cachedBase!=base) { cachedBase=base; cachedIcon=icon(base); }
        return Objects.requireNonNull(cachedIcon);
    }

    int bits() { return width; }
    boolean submenu() { return draft!=null || colorsPage; }

    private Finish style(int i) {
        return switch(colors) {
            case UNIFORM -> base;
            case AUTO -> new Finish(base.material(),Objects.requireNonNull(DyeColor.values()[i%16]));
            case CUSTOM -> overrides.getOrDefault(i,base);
        };
    }

    private java.util.Map<Integer,Finish> active(int count) {
        if (colors==Colors.UNIFORM) return java.util.Map.of();
        var result=new HashMap<Integer,Finish>();
        for (int i=0;i<Math.min(LIMIT,count);i++) result.put(i,style(i));
        return result;
    }

    private void finish(Panel p,Finish choice) {
        if (bit<0) { base=choice; save(p); }
        else overrides.put(bit,choice);
        draft=null;
        bit=-1;
        BuilderTools.refresh(p);
        p.top();
    }

    private void block(Panel p,Finish choice,Runnable action) {
        var item=icon(choice);
        p.choices(List.of(new Panel.Choice(Objects.requireNonNull(item.getHoverName().getString()),item,false,action)),1,false);
    }

    private void palette(Panel p) {
        var current=draft;
        p.heading(bit<0?text("material"):"Bit "+bit);
        var materials=new ArrayList<Panel.Choice>();
        for (var material:Material.values()) {
            var choice=new Finish(material,current.color());
            materials.add(new Panel.Choice(text(material.name().toLowerCase(java.util.Locale.ROOT)),icon(choice),
                    current.material()==material,()->{draft=choice;p.refresh();}));
        }
        p.choices(materials,2,false);
        p.heading(text("color"));
        var swatches=new ArrayList<Panel.Choice>();
        for (var color:DyeColor.values()) {
            var choice=new Finish(current.material(),Objects.requireNonNull(color));
            var item=icon(choice);
            swatches.add(new Panel.Choice(Objects.requireNonNull(item.getHoverName().getString()),item,
                    color==current.color(),()->{draft=choice;p.refresh();}));
        }
        p.choices(swatches,4,true);
        block(p,current,()->finish(p,current));
        if (bit>=0) p.button(text("all"),()->{base=current;overrides.clear();colors=Colors.UNIFORM;bit=-1;draft=null;save(p);BuilderTools.refresh(p);p.top();});
        if (current.material()==Material.GLASS) p.text(text("glass_warning"));
        p.primary(tr("Confirmer","Confirm"),()->finish(p,current));
        p.button(tr("Retour","Back"),()->{draft=null;bit=-1;p.top();});
    }

    private void colorPage(Panel p) {
        p.heading(text("bits"));
        var options=new ArrayList<Panel.Choice>();
        for (var value:Colors.values()) options.add(new Panel.Choice(text(value.name().toLowerCase(java.util.Locale.ROOT)),
                ItemStack.EMPTY,colors==value,()->{
                    if (value==Colors.CUSTOM && overrides.isEmpty()) overrides.putAll(active(width));
                    colors=value;
                    BuilderTools.refresh(p);
                }));
        p.choices(options,1,false);
        if (colors==Colors.UNIFORM) block(p,base,()->{draft=base;p.top();});
        else {
            var bits=new ArrayList<Panel.Choice>();
            for (int i=0;i<width;i++) {
                int n=i;
                bits.add(new Panel.Choice(""+n,icon(style(n)),false,()->{
                    if (colors==Colors.AUTO) {
                        overrides.putAll(active(width));
                        colors=Colors.CUSTOM;
                    }
                    bit=n;
                    draft=style(n);
                    p.top();
                }));
            }
            p.choices(bits,4,false);
        }

        p.button(text("reset"),()->{overrides.clear();colors=Colors.UNIFORM;BuilderTools.refresh(p);});
        p.button(tr("Retour","Back"),()->{colorsPage=false;p.top();});
    }

    private void suggestWidth(Panel panel,BlockPos a,BlockPos b) {
        var level=Minecraft.getInstance().level;
        if (level==null || !Permissions.allowed(Permissions.Right.MEASURE)) return;
        java.util.function.Function<BlockPos,net.minecraft.world.level.block.state.BlockState> read=pos->
                level.getChunkSource().hasChunk(pos.getX()>>4,pos.getZ()>>4)?level.getBlockState(pos):null;
        int left=fr.guimex.redstoneengineering.builder.BusRows.suggestWidth(a,LIMIT,read);
        int right=fr.guimex.redstoneengineering.builder.BusRows.suggestWidth(b,LIMIT,read);
        if (left==0 && right==0 || left>0 && right>0 && left!=right) {
            panel.message(tr("Largeur incertaine. Choisis le nombre de bits.","Width unclear. Choose the bit count."));
            return;
        }
        width(Math.max(left,right));
        BuilderTools.refresh(panel);
        panel.message(width+tr(" bits détectés. Vérifie les extrémités."," bits detected. Check the endpoints."));
    }

    String capacity(BlockPos a,BlockPos b) {
        String cap=tr("Limite · 32 fils et 8 192 cases","Limit · 32 lines and 8,192 cells");
        if (a==null || b==null || branch!=null || !outlets.isEmpty()) return cap;
        int n=BusPlanner.parallelWidth(a,b);
        if (width>n) return tr("Grand bus · pose par sections, 12 288 cases au maximum.",
                "Large bus · built in sections, up to 12,288 cells.");
        if (n==LIMIT) return cap;
        return cap+tr(" · En parallèle ≈ "," · Parallel estimate ≈ ")+n+" bits";
    }

    private String copyText="";
    private boolean independent,progressive;
    private int endPitch;
    boolean progressive() { return progressive && outlets.isEmpty(); }

    BlockPos outputC() { return branch; }
    void clearCopy() { branch=null;copyText="";independent=false; }

    String chooseC(BlockPos a,BlockPos b,boolean toggle) {
        if (!outlets.isEmpty()) return tr("Retire les sorties multiples avant de choisir C.",
                "Clear the multiple outputs before choosing C.");
        var pos=aim();
        if (pos==null) return tr("Vise un fil ou un support.","Aim at a wire or support.");
        if (toggle && Objects.equals(pos,branch)) { clearCopy();return ""; }
        if (Objects.equals(pos,a) || Objects.equals(pos,b))
            return tr("Choisis un autre emplacement que A ou B.","Choose a position other than A or B.");
        resetPorts();
        branch=pos;
        showOutputs=false;
        return "";
    }

    private void copySettings(Panel p,BlockPos a,BlockPos b) {
        if (branch==null) p.text(tr("Pour envoyer aussi le signal ailleurs, vise une sortie C.","To send the signal to a second output, aim at C."));
        p.pair(tr("Choisir la sortie C","Set output C"),()->{
            var error=chooseC(a,b,false);
            if (!error.isEmpty()) { p.message(error);return; }
            BuilderTools.refresh(p);
        },tr("Retirer C","Clear C"),()->{clearCopy();BuilderTools.refresh(p);});
        if (branch==null) return;
        p.heading(tr("B complet · C en ","Full B · C at ")+branch.toShortString());
        if (advanced) p.field(tr("Bits de C · vide = tous · ex. 0,3-5","C bits · blank = all · e.g. 0,3-5"),
                copyText,128,value->{copyText=value;BuilderTools.clear();p.message("");});
        p.live(()->{
            var copy=BusCopy.parse(copyText,independent);
            return copy.valid(width)?copy.mapping(width):copyError();
        });
        p.button(independent?tr("Synchro · par sortie","Sync · per output"):tr("Synchro · globale","Sync · global"),
                ()->{independent=!independent;BuilderTools.refresh(p);});
    }

    static String copyError() {
        return tr("Vérifie les bits de C, sans doublons, à partir de 0.","Check C bits, starting at 0, without duplicates.");
    }

    boolean advanced() { return advanced; }

    private String structure(Vertical style,boolean up) {
        return switch(style) {
            case AUTO -> tr("Automatique","Auto");
            case STAIR -> tr("Escalier","Stairs");
            case COMPACT -> tr("Escalier compact","Compact stairs");
            case TOWER -> up?tr("Escalier en verre","Glass stairs"):tr("Spirale","Spiral");
        };
    }

    private void selectMode(Panel p,@NonNull Mode choice) {
        mode=choice;
        BuilderTools.refresh(p);
    }

    private boolean activeGlass() {
        for (int i=0;i<width;i++) if (style(i).material()==Material.GLASS) return true;
        return false;
    }

    void show(Panel p,BlockPos a,BlockPos b,BlockPos via) {
        if (draft!=null) { palette(p);return; }
        if (colorsPage) { colorPage(p);return; }
        if (!advanced) {
            p.pair(tr("A · Départ","A · Start")+(a==null?"":" ✓"),()->BuilderTools.mark(p,true),
                    tr("B · Arrivée","B · End")+(b==null?"":" ✓"),()->BuilderTools.mark(p,false));
            if (outlets.isEmpty()) p.toggle(text("extra"),branch!=null,()->{
                if (branch!=null) clearCopy();
                else {
                    var error=chooseC(a,b,false);
                    if (!error.isEmpty()) {p.message(error);return;}
                }
                BuilderTools.refresh(p);
            });
            var sizes=new ArrayList<Panel.Choice>();
            sizes.add(new Panel.Choice("−",ItemStack.EMPTY,false,()->{width(Math.max(1,width-1));BuilderTools.refresh(p);}));
            sizes.add(new Panel.Choice(width+(width==1?" bit":" bits"),ItemStack.EMPTY,true,()->{advanced=true;p.top();}));
            sizes.add(new Panel.Choice("+",ItemStack.EMPTY,false,()->{width(Math.min(LIMIT,width+1));BuilderTools.refresh(p);}));
            p.choices(sizes,3,false);
            sizes.clear();
            for (int n:new int[]{1,4,8,16,32})
                sizes.add(new Panel.Choice(""+n,ItemStack.EMPTY,width==n,()->{width(n);BuilderTools.refresh(p);}));
            p.choices(sizes,5,false);
            Runnable stack=()->{
                resetPorts();
                start=end=switch(start) {
                    case RIGHT -> Layout.UP;
                    case UP -> Layout.DOWN;
                    case DOWN -> Layout.WEST;
                    case WEST -> Layout.EAST;
                    case EAST -> Layout.NORTH;
                    case NORTH -> Layout.SOUTH;
                    default -> Layout.RIGHT;
                };
                BuilderTools.refresh(p);
            };
            p.pair(tr("Empiler les bits","Stack bits"),stack,start==end?axis(start):"A ≠ B",stack);
            block(p,base,()->{draft=base;p.top();});
            if (branch==null) p.toggle(tr("Synchroniser les bits","Sync bits"),sync,()->{
                sync=!sync;if (!sync && mode==Mode.SYNC) mode=Mode.AUTO;BuilderTools.refresh(p);
            });
            else p.button(independent?tr("Synchro · par sortie","Sync · per output"):tr("Synchro · globale","Sync · global"),
                    ()->{independent=!independent;BuilderTools.refresh(p);});
            p.heading(tr("Trajet","Path"));
            p.choices(List.of(
                    new Panel.Choice("Auto",ItemStack.EMPTY,mode==Mode.AUTO,()->selectMode(p,Mode.AUTO)),
                    new Panel.Choice(tr("Court","Short"),ItemStack.EMPTY,mode==Mode.SHORT,()->selectMode(p,Mode.SHORT)),
                    new Panel.Choice(tr("Rapide","Fast"),ItemStack.EMPTY,mode==Mode.FAST,()->selectMode(p,Mode.FAST)),
                    new Panel.Choice("Compact",ItemStack.EMPTY,mode==Mode.COMPACT,()->selectMode(p,Mode.COMPACT))),4,false);
            p.text(switch(mode) {
                case SHORT -> tr("Privilégie la longueur.","Favors shorter paths.");
                case FAST -> tr("Privilégie le délai du signal.","Favors lower delay.");
                case COMPACT -> tr("Réduit l’espace occupé.","Saves space.");
                case AUTO -> tr("Choix automatique du trajet.","Chooses a path automatically.");
                default -> tr("Mode avancé","Advanced mode");
            });
            if (a!=null && b!=null && b.getY()<a.getY() && activeGlass()) p.text(text("glass_warning"));
            p.button("▸ "+text("advanced"),()->{advanced=true;p.top();});
            p.primary(text("preview"),()->BuilderTools.planBus(p,0,false));
            return;
        }
        p.button("▾ "+text("advanced"),()->{advanced=false;p.top();});
        p.primary(text("preview"),()->BuilderTools.planBus(p,0,false));
        p.hint(text("bits"),text("bits_hint"),()->{colorsPage=true;p.top();});
        p.pair(tr("Départ A","Start A")+(a==null?"":" ✓"),()->BuilderTools.mark(p,true),
                tr("Arrivée B","End B")+(b==null?"":" ✓"),()->BuilderTools.mark(p,false));
        p.live(()->capacity(a,b));
        p.hint(tr("Sorties · ","Outputs · ")+(1+outlets.size()),text("split_hint"),()->{
            if (branch!=null) {p.message(tr("Retire C pour répartir les bits.","Clear C to split bits."));return;}
            showOutputs=!showOutputs;p.refresh();
        });
        if(showOutputs) {
            p.heading(tr("Distribution avancée · sans copie","Advanced split · no copy"));
            outputs(p,a,b);
        }
        p.button(tr("Bus vertical · 8 bits gris","Vertical bus · 8 gray bits"),()->{
            resetPorts();
            width(8);
            start=end=Layout.UP;
            pitch=2;
            sync=true;
            mode=Mode.AUTO;
            ascent=descent=Vertical.AUTO;
            supports=true;
            stairs=true;
            resetBranch();
            colors=Colors.UNIFORM;
            finish(p,new Finish(Material.WOOL,DyeColor.LIGHT_GRAY));
        });
        p.button(tr("Analyser","Analyze"),()->BuilderTools.planBus(p,0,true));
        p.hint(tr("Mode · ","Mode · ")+switch(mode) {
            case AUTO -> "Auto";
            case FIXED -> tr("Côté imposé","Fixed side");
            case FAST -> tr("Rapide","Fast");
            case SHORT -> tr("Court","Short");
            case ORDERED -> tr("Ordonné","Ordered");
            case BALANCED -> tr("Équilibré","Balanced");
            case ECONOMY -> tr("Économe","Economy");
            case COMPACT -> "Compact";
            case MANUAL -> tr("Passage imposé","Manual waypoint");
            case SYNC -> "Sync";
        },switch(mode) {
            case FAST -> tr("Réduit le délai du bit le plus lent.","Minimizes the slowest bit’s delay.");
            case SHORT -> tr("Réduit la longueur totale.","Reduces total length.");
            case ORDERED -> tr("Favorise les lignes groupées avec peu de virages.","Groups lines and limits turns.");
            case ECONOMY -> tr("Économise les blocs, la poudre et les répéteurs.","Saves blocks, dust and repeaters.");
            case COMPACT -> tr("Réduit l’espace occupé.","Reduces the space used.");
            default -> tr("Clique pour changer la priorité du trajet.","Click to change the routing priority.");
        },()->{mode=next(mode);if(mode==Mode.SYNC)sync=true;BuilderTools.refresh(p);});
        if (advanced && stairs) {
            p.hint(tr("Montée · ","Ascent · ")+structure(ascent,true),tr("Les marches superposées utilisent du verre de même couleur.","Stacked steps use matching stained glass."),()->{ascent=next(ascent);BuilderTools.refresh(p);});
            p.hint(tr("Descente · ","Descent · ")+structure(descent,false),tr("La spirale descend sur des supports conducteurs.","Spirals need conductive supports."),()->{descent=next(descent);BuilderTools.refresh(p);});
        }
        p.pair(tr("Réinitialiser","Reset"),()->{
            auto();
            BuilderTools.refresh(p);
        },tr("Vue simple","Simple view"),()->{advanced=false;p.top();});
        if (outlets.isEmpty() && !showOutputs) copySettings(p,a,b);
        boolean auto=pitch==2 && start==Layout.RIGHT && end==Layout.RIGHT && mode==Mode.AUTO && branch==null && replace==null && outlets.isEmpty();
        if (advanced || via!=null) p.text(via!=null?tr("Passage · ","Waypoint · ")+via.toShortString():auto?tr("Sens et espacement automatiques.","Automatic direction and spacing."):
                "A · "+axis(start)+"   B · "+axis(end)+tr(" · écart "," · spacing ")+pitch);
        if (auto && a!=null && b!=null && via==null) p.button(tr("Détecter la largeur","Detect width"),()->suggestWidth(p,a,b));
        var style=overrides.getOrDefault(bit,base);
        p.heading(tr("Sens des bits","Bit direction"));
        p.text(text("axis_hint"));
        p.pair("A · "+axis(start),()->{start=next(start);BuilderTools.refresh(p);},
                "B · "+axis(end),()->{end=next(end);BuilderTools.refresh(p);});
        if (advanced) {
            if (outlets.isEmpty()) {
                if (a!=null && b!=null && width>BusPlanner.parallelWidth(a,b))
                    p.text(tr("Construction par étapes activée","Automatic section building"));
                else p.toggle(tr("Construire par étapes","Build in sections"),
                        progressive,()->{progressive=!progressive;BuilderTools.refresh(p);});
            }
            if (width>1 && outlets.isEmpty() && branch==null && via==null) {
                if (end!=Layout.MATRIX && (progressive || a!=null && b!=null && width>BusPlanner.parallelWidth(a,b)))
                    p.button(tr("Écart en B · ","Spacing at B · ")+(endPitch==0?tr("comme A","same as A"):endPitch),
                            ()->{endPitch=endPitch==16?0:Math.max(2,endPitch+1);progressive=true;BuilderTools.refresh(p);});
                p.toggle(tr("Inverser l’ordre en B","Reverse order at B"),reverse,()->{ reverse=!reverse; BuilderTools.refresh(p); });
                p.pair(tr("Fil · ","Wire · ")+port,()->{ port=(port+1)%width; p.refresh(); },
                        tr("Réinitialiser les extrémités","Reset endpoints"),()->{resetPorts(); BuilderTools.refresh(p);});
                p.pair(tr("Désigner A","Pick A")+" "+port,()->pin(p,pinsA),
                        tr("Désigner B","Pick B")+" "+port,()->pin(p,pinsB));
                if (!pinsA.isEmpty() || !pinsB.isEmpty()) {
                    p.text(tr("Axes manuels pour les autres bits.","Other bits use the selected axes."));
                    if (pinsA.containsKey(port)) p.text("A · "+pinsA.get(port).toShortString());
                    if (pinsB.containsKey(port)) p.text("B · "+pinsB.get(port).toShortString());
                }
            }
            if (a!=null && b!=null && start==end) {
                var other=fr.guimex.redstoneengineering.builder.BusPlanner.oppositeSide(a,b);
                if (start==Layout.RIGHT || start==other)
                    p.button(tr("Changer de côté","Swap sides")+" · "+(start==Layout.RIGHT?axis(other):axis(Layout.RIGHT)),
                            ()->{start=end=start==Layout.RIGHT?other:Layout.RIGHT;
                                if(mode==Mode.AUTO) mode=Mode.FIXED;
                                BuilderTools.refresh(p);});
            }
            p.button(tr("Sortie min. · ","Min output · ")+(minOutput==1?"Auto":Integer.toString(minOutput)),()->{
                minOutput=minOutput%15+1;
                BuilderTools.refresh(p);
            });
            if (branch==null) p.toggle(tr("Synchroniser les bits","Sync bits"),sync,()->{sync=!sync;if (!sync && mode==Mode.SYNC) mode=Mode.AUTO;BuilderTools.refresh(p);});
        }
        p.toggle(text("hints"),hints,()->{hints=!hints;save(p);p.refresh();});
        p.button(tr("Copier le bloc visé","Pick targeted block"),()->{
            var client=Minecraft.getInstance();
            var pos=BuilderTools.target();
            var level=client.level;
            if (pos!=null && level!=null && Permissions.allowed(Permissions.Right.MEASURE)) {
                var state=level.getBlockState(pos);
                for (var color:DyeColor.values()) {
                    Material material=state.is(Blocks.WOOL.pick(color))?Material.WOOL:
                            state.is(Blocks.CONCRETE.pick(color))?Material.CONCRETE:
                            state.is(Blocks.DYED_TERRACOTTA.pick(color))?Material.TERRACOTTA:
                            state.is(Blocks.STAINED_GLASS.pick(color))?Material.GLASS:null;
                    if (material!=null) { finish(p,new Finish(material,color));return; }
                }
            }
            p.message(tr("Vise de la laine, du béton ou du verre coloré.","Aim at wool, concrete or stained glass."));
        });
        if (replace!=null) p.text(tr("Remplacement ciblé · ","Replace only · ")+replace.material()+" "+BuilderTools.dyeName(replace.color()));
        p.field(tr("Fils du bus (1–32 bits)","Bus lines (1–32 bits)"),""+width,3,s->{width(Math.clamp(number(s),1,LIMIT));BuilderTools.clear();});
        p.pair(tr("Pas · ","Pitch · ")+pitch,()->{pitch=pitch%16+1;if(pitch<2)pitch=2;BuilderTools.refresh(p);},
                tr("Colonnes · ","Columns · ")+columns,()->{columns=columns%Math.max(1,width)+1;BuilderTools.refresh(p);});
        p.pair(tr("Détecter A","Detect A"),()->infer(p,a,true,true),tr("Détecter B","Detect B"),()->infer(p,b,false,true));
        p.pair(tr("Dernier A","Last A"),()->infer(p,a,true,false),tr("Dernier B","Last B"),()->infer(p,b,false,false));
        p.text(tr("Vise le dernier support ou détecte la rangée. Le pas est l’écart entre deux fils, en blocs.",
                "Aim at the last support or detect the row. Spacing is the distance between lines in blocks."));
        p.toggle(tr("Autoriser les marches","Allow stairs"),stairs,()->{
            stairs=!stairs;
            if (!stairs) ascent=descent=Vertical.AUTO;
            BuilderTools.refresh(p);
        });
        p.toggle(tr("Créer les supports","Build supports"),supports,()->{supports=!supports;BuilderTools.refresh(p);});
        p.button(replace==null?tr("Remplacer ce matériau…","Replace this material…"):
                tr("Garder les supports","Keep supports"),()->{replace=replace==null?style:null;BuilderTools.refresh(p);});
    }

    private static int number(String value) { return value.matches("[0-9]{1,3}")?Integer.parseInt(value):0; }
}
