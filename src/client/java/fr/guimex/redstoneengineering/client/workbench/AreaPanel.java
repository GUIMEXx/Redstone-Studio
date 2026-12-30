package fr.guimex.redstoneengineering.client.workbench;

import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.workbench.ProjectArea;
import fr.guimex.redstoneengineering.workbench.ProjectArea.Box;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import java.io.IOException;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Relevés A/B indépendants des points de navigation historiques. */
final class AreaPanel {
    private static final int PAGE=8;
    private static BlockPos first;
    private static String world="", pending="", previous="";
    private static long until;
    private static Box box;
    private static ProjectArea.Diff result;
    private static int page;

    static void reset() {
        job=null;
        first=null;
        box=null;
        result=null;
        world=pending=previous="";
        page=0;
    }

    static String context() throws IOException {
        var client=Minecraft.getInstance();
        var server=client.getSingleplayerServer();
        var player=client.player;
        var level=client.level;
        if (Workbench.online() || server==null || server.isPublished() || player==null || !player.isCreative()
                || level==null || !Permissions.allowed(Permissions.Right.MEASURE)
                || !Permissions.allowed(Permissions.Right.ADVANCED)) throw new IOException();
        return Projects.pointPrefix(server.getWorldPath(LevelResource.ROOT),level.dimension().identifier().toString());
    }

    private static void corner(Panel p,boolean start) {
        try {
            String id=context();
            if (!(Minecraft.getInstance().hitResult instanceof BlockHitResult hit)
                    || hit.getType()!=HitResult.Type.BLOCK) throw new IOException();
            BlockPos pos=hit.getBlockPos();
            if (start) {
                reset();
                first=pos;
                world=id;
            } else {
                if (first==null || !id.equals(world)) throw new IOException();
                box=new Box(id,Math.min(first.getX(),pos.getX()),Math.min(first.getY(),pos.getY()),
                        Math.min(first.getZ(),pos.getZ()),1+Math.abs(first.getX()-pos.getX()),
                        1+Math.abs(first.getY()-pos.getY()),1+Math.abs(first.getZ()-pos.getZ()));
                pending="";
                result=null;
            }
            p.message((start ? tr("Coin 1 fixé · vise le coin opposé.","Corner 1 set. Aim at the opposite corner.")
                    : tr("Zone prête · enregistre A ou B.","Area ready. Save A or B.")));
        } catch (IOException | SecurityException ex) {
            p.message(tr("En créatif solo privé, active les mesures et les enregistrements. Vise le bloc du premier coin.",
                    "In private single-player Creative, enable readings and recording. Aim at the first corner block."));
        } catch (IllegalArgumentException ex) {
            box=null;
            p.message(tr("Zone trop grande · maximum 4 096 blocs","Area too large · 4,096 blocks maximum"));
        }
        p.refresh();
    }

    private record Job(Panel owner,String key,String old,long revision,Scan scan) {}
    private static Job job;

    static void cancel(Panel panel) {
        if (job!=null && job.owner()==panel) job=null;
    }

    static final class Scan {
        private final ClientLevel level;
        private final @org.jspecify.annotations.NonNull Vec3 eye;
        private final Box bounds;
        private final String[] states;
        private int index;

        Scan(ClientLevel level,@org.jspecify.annotations.NonNull Vec3 eye,Box bounds) {
            this.level=level;
            this.eye=eye;
            this.bounds=bounds;
            states=new String[bounds.size()];
        }

        boolean advance(ClientLevel current,@org.jspecify.annotations.NonNull Vec3 position) {
            if (level!=current || !eye.equals(position)) throw new IllegalArgumentException("moved");
            var reader=visible(level,eye,bounds);
            int stop=Math.min(index+256,states.length);
            while (index<stop) {
                states[index]=reader.read(bounds.px(index),bounds.py(index),bounds.pz(index));
                index++;
            }
            return index==states.length;
        }

        ProjectArea finish() {
            if (index!=states.length) throw new IllegalStateException("incomplete");
            return ProjectArea.capture(bounds,(x,y,z)->states[x-bounds.x()+bounds.width()*
                    (z-bounds.z()+bounds.depth()*(y-bounds.y()))]);
        }
    }

    static ProjectArea read(ClientLevel level,@org.jspecify.annotations.NonNull Vec3 eye,Box bounds) {
        return ProjectArea.capture(bounds,visible(level,eye,bounds));
    }

    private static ProjectArea.Reader visible(ClientLevel level,@org.jspecify.annotations.NonNull Vec3 eye,Box bounds) {
        int x2=bounds.x()+bounds.width()-1,y2=bounds.y()+bounds.height()-1,z2=bounds.z()+bounds.depth()-1;
        for (int x:new int[]{bounds.x(),x2}) for (int y:new int[]{bounds.y(),y2})
            for (int z:new int[]{bounds.z(),z2})
                if (eye.distanceToSqr(x+.5,y+.5,z+.5)>64*64) throw new IllegalArgumentException("distance");
        // Refuser une lacune de chunk avant toute lecture, même sur le trajet des rayons.
        var origin=BlockPos.containing(eye);
        for (int x=Math.min(bounds.x(),origin.getX())>>4;x<=Math.max(x2,origin.getX())>>4;x++)
            for (int z=Math.min(bounds.z(),origin.getZ())>>4;z<=Math.max(z2,origin.getZ())>>4;z++)
                if (!level.getChunkSource().hasChunk(x,z)) throw new IllegalArgumentException("chunk");
        return (x,y,z)->{
            var pos=new BlockPos(x,y,z);
            var hit=level.clip(new ClipContext(eye,Vec3.atCenterOf(pos),ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,CollisionContext.empty()));
            if (hit.getType()!=HitResult.Type.MISS && !hit.getBlockPos().equals(pos)) return ProjectArea.UNKNOWN;
            var state=level.getBlockState(pos);
            return state.isAir()?ProjectArea.AIR:state.toString();
        };
    }

    private static void save(Panel p,String key) {
        if (job!=null) return;
        capture(p,key,null);
    }

    static void tick(Panel p) {
        if (job!=null && job.owner()==p) capture(p,job.key(),job);
    }

    private static void capture(Panel p,String key,Job current) {
        job=null;
        try {
            if (box==null || !context().equals(box.world())) throw new IOException();
            String old=Workbench.book.get(key,"");
            if (current==null && !old.isEmpty() && (!key.equals(pending) || !old.equals(previous) || System.nanoTime()>until)) {
                pending=key;
                previous=old;
                until=System.nanoTime()+5_000_000_000L;
                p.message(tr("Reclique sous 5 s pour remplacer ce relevé.","Click again within 5 s to replace this capture."));
                return;
            }
            pending=previous="";
            var mc=Minecraft.getInstance();
            var player=mc.player;
            var level=mc.level;
            if (player==null || level==null) throw new IOException();
            if (current==null)
                current=new Job(p,key,old,Permissions.revision(),new Scan(level,player.getEyePosition(),box));
            if (current.revision()!=Permissions.revision() || current.scan().bounds!=box || !current.old().equals(old))
                throw new IOException();
            if (!current.scan().advance(level,player.getEyePosition())) {
                job=current;
                p.message(tr("Relevé en cours · reste immobile · ","Scanning · stay still · ")+current.scan().index+" / "+box.size());
                return;
            }
            var snapshot=current.scan().finish();
            if (!Workbench.save(p,key,snapshot.encode())) return;
            result=null;
            p.message(tr("Relevé enregistré · inconnus ","Saved · unknown ")+snapshot.missing()+" / "+box.size());
            p.refresh();
        } catch (IOException | SecurityException e) {
            p.message(tr("Vérifie le monde, la dimension et les droits.","Check world, dimension and permissions."));
        } catch (IllegalArgumentException e) {
            p.message(switch (String.valueOf(e.getMessage())) {
                case "moved" -> tr("Relevé annulé · reste immobile et réessaie.","Scan cancelled. Stay still and retry.");
                case "distance" -> tr("Reste à moins de 64 blocs de chaque coin.","Stay within 64 blocks of every corner.");
                case "chunk" -> tr("Zone non chargée · relevé conservé","Unloaded area · previous capture kept");
                case "visibility" -> tr("Zone masquée · change de point de vue","Area hidden · change viewpoint");
                default -> tr("Relevé trop volumineux · réduis la zone","Capture too large · shrink the area");
            });
        }
    }

    static void show(Panel p,int slot) {
        String left="area."+slot+".a",right="area."+slot+".b";
        p.heading(tr("Comparer une zone avant et après","Compare an area before and after"));
        String id;
        try { id=context(); } catch (IOException | SecurityException ex) {
            reset();
            p.text(tr("En créatif solo sans partage réseau, active Mesures simples et Enregistrements dans Droits.","In Creative with LAN sharing off, enable Simple measurements and Recording under Rights."));
            return;
        }
        if (!world.isEmpty() && !world.equals(id)) reset();
        p.text(tr("Vise un bloc et clique sur Coin 1. Fais de même pour le coin opposé. Enregistre A avant tes travaux, puis B après. Les blocs cachés restent inconnus.",
                "Aim at a block and click Corner 1. Repeat for the opposite corner. Save A before your changes and B afterwards. Hidden blocks stay unknown."));
        p.pair(tr("Coin 1","Corner 1"),()->corner(p,true),tr("Coin 2","Corner 2"),()->corner(p,false));
        if (first!=null && box==null) p.text("1 · "+first.toShortString());
        boolean[] ready={false,false};
        for (int i=0;i<2;i++) {
            String data=Workbench.book.get(i==0?left:right,"");
            if (data.isEmpty()) continue;
            String label=i==0?"A":"B";
            try {
                var saved=ProjectArea.decode(data).box();
                if (!id.equals(saved.world())) {
                    p.text(label+tr(" · autre monde ou dimension"," · other world or dimension"));
                    continue;
                }
                ready[i]=true;
                p.button(tr("Reprendre ","Reuse ")+label+" · "+describe(saved),()->{
                    reset(); world=id; box=saved; p.refresh();
                });
            } catch (RuntimeException invalid) {
                p.text(label+tr(" · relevé illisible, conservé"," · unreadable capture kept"));
            }
        }
        if (box!=null) {
            p.text(tr("Sélection · ","Selection · ")+describe(box));
            p.pair(tr("Enregistrer A","Save A"),()->save(p,left),tr("Enregistrer B","Save B"),()->save(p,right));
        }
        if (ready[0] && ready[1]) p.button(tr("Comparer A → B","Compare A → B"),()->{
            result=null;
            pending="";
            try {
                var before=ProjectArea.decode(Workbench.book.get(left,""));
                if (!context().equals(before.box().world())) throw new IOException();
                result=before.compare(ProjectArea.decode(Workbench.book.get(right,"")));
                page=0;
                p.message(tr("A → B · les blocs cachés sont exclus des changements.",
                        "A → B · hidden blocks are excluded from changes."));
            } catch (IOException | RuntimeException ex) {
                p.message(tr("Reprends la zone A et refais B sur les mêmes coordonnées.",
                        "Reuse area A and record B at the same coordinates."));
            }
            p.refresh();
        });
        if (result==null) return;
        p.text(tr("Ajouts ","Added ")+result.added()+tr(" · retraits "," · removed ")+result.removed()
                +tr(" · modifiés "," · modified ")+result.modified()+tr(" · inconnus "," · unknown ")+result.unknown());
        var list=result.changes();
        if (list.size()>PAGE) {
            int pages=(list.size()+PAGE-1)/PAGE;
            int start=1+page*PAGE, end=Math.min(list.size(),(page+1)*PAGE);
            p.heading("Page "+(page+1)+" / "+pages+" · "+(start==end ? "#"+start : start+"–"+end));
            p.pair(tr("‹ Précédente","‹ Previous"),()->{ page=(page+pages-1)%pages; p.refresh(); },
                    tr("Suivante ›","Next ›"),()->{ page=(page+1)%pages; p.refresh(); });
        }
        for (var change:list.subList(page*PAGE,Math.min(list.size(),(page+1)*PAGE)))
            p.text(change.x()+", "+change.y()+", "+change.z()+" · "+describeChange(change.before(),change.after()));
    }

    // La sauvegarde reste exacte. Ici seuls les réglages qui changent sont mis en avant.
    static String describeState(String state) {
        String name=blockName(state);
        if (state.equals(name)) return state;
        var text=new java.util.StringJoiner(" · ").add(name);
        settings(state).forEach((key,value)->text.add(term(key)+" "+term(value)));
        return text.toString();
    }

    private static String blockName(String state) {
        if (state.equals(ProjectArea.AIR)) return tr("vide","empty");
        int end=state.indexOf('}');
        if (!state.startsWith("Block{") || end<7) return state;
        var id=Identifier.tryParse(java.util.Objects.requireNonNull(state.substring(6,end)));
        if (id==null || !BuiltInRegistries.BLOCK.containsKey(id)) return state;
        return BuiltInRegistries.BLOCK.getValue(id).getName().getString();
    }

    private static java.util.Map<String,String> settings(String state) {
        var values=new java.util.LinkedHashMap<String,String>();
        int start=state.indexOf('[');
        if (start>=0 && state.endsWith("]"))
            for (String part:state.substring(start+1,state.length()-1).split(",")) {
                int eq=part.indexOf('=');
                if (eq>0) values.put(part.substring(0,eq).strip(),part.substring(eq+1).strip());
            }
        return values;
    }

    private static String term(String key) {
        return switch (key) {
            case "powered" -> tr("alimenté","powered");
            case "lit" -> tr("allumé","lit");
            case "locked" -> tr("verrouillé","locked");
            case "delay" -> tr("délai (RT)","delay (RT)");
            case "facing" -> tr("orientation","facing");
            case "power" -> tr("puissance","power");
            case "open" -> tr("ouvert","open");
            case "true" -> tr("oui","yes");
            case "false" -> tr("non","no");
            case "north" -> tr("nord","north");
            case "south" -> tr("sud","south");
            case "west" -> tr("ouest","west");
            case "east" -> tr("est","east");
            case "up" -> tr("haut","up");
            case "down" -> tr("bas","down");
            case "subtract" -> tr("soustraction","subtract");
            case "compare" -> tr("comparaison","compare");
            default -> key.replace('_',' ');
        };
    }

    static String describeChange(String before,String after) {
        String name=blockName(before), next=blockName(after);
        if (!name.equals(next)) return describeState(before)+" → "+describeState(after);
        var a=settings(before);
        var b=settings(after);
        var changes=new java.util.StringJoiner(" · ");
        for (var entry:a.entrySet()) {
            String key=entry.getKey(),value=b.get(key);
            if (value!=null && !value.equals(entry.getValue()))
                changes.add(term(key)+" "+term(entry.getValue())+" → "+term(value));
        }
        return changes.length()==0 ? before+" → "+after : name+" · "+changes;
    }

    private static String describe(Box b) {
        return b.x()+", "+b.y()+", "+b.z()+" · "+b.width()+"×"+b.height()+"×"+b.depth();
    }
}
