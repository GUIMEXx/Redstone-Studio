package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.lab.Cpu;
import fr.guimex.redstoneengineering.lab.CpuScenario;
import fr.guimex.redstoneengineering.workbench.Notebook;
import fr.guimex.redstoneengineering.lab.CpuBridge;
import fr.guimex.redstoneengineering.lab.CpuBackups;
import fr.guimex.redstoneengineering.lab.Assembly;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Locale;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;
import static fr.guimex.redstoneengineering.client.lab.LabTools.*;

/** Moniteur du CPU virtuel. Chaque écriture de ROM est précédée d'un aperçu. */
final class CpuPanel {
    private static final Cpu cpu = new Cpu();
    private static final Cpu.Image DEMO_IMAGE = cpu.read();
    private static String program=Cpu.DEMO, isa=Cpu.ISA, microcode=Cpu.ISA;
    private static String romAddress="0";
    private static String breakpoint="-1", address="0", input="0", target="0", expected="15", observed="";
    private static CpuScenario.Report report;
    private static String physical="", instruction="ADD R0 R1", code="", slot="addition";
    private static String width="4", provenance="";
    private static String previousProgram, previousIsa, previousMicrocode, feedback;
    private static Cpu.Image preview;
    private static final CpuBackups backups = new CpuBackups(
            FabricLoader.getInstance().getConfigDir().resolve("re-cpu-history.json"));
    private static String patchValue="0";
    private static Cpu.MemoryEdit pendingPatch;
    private static List<String> alternatives=List.of();
    private static boolean previousLight;

    private CpuPanel() {}
    static void resetMeasurements() { observed=""; physical=""; provenance=""; }
    static int register(int index) { return cpu.register(index); }

    private static Cpu.Profile profile(){return Cpu.Profile.parse(isa,microcode);}
    private static Cpu.Image draft(){return Cpu.Image.program(profile(),program);}

    private static void load(Panel p,Cpu.Image image) {
        String[] parts=image.export().split("\\|");
        isa=parts[1];microcode=parts[2];program=parts[3];
        preview=null;
        alternatives=List.of();
        code="";
        p.tab(1);
        p.message(tr("Brouillon chargé · vérifie l’aperçu ROM avant d’écrire","Draft loaded. Preview the ROM before writing."));
    }

    private static Path file(){
        if(!slot.matches("[a-zA-Z0-9_-]{1,32}") || slot.toUpperCase(Locale.ROOT).matches("CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]"))
            throw new IllegalArgumentException("A-Z 0-9 _ -");
        return FabricLoader.getInstance().getConfigDir().resolve("re-cpu-"+slot+".txt");
    }

    private static void archive(Panel p,boolean save){
        var file=file();
        try{
            if(save){
                Files.writeString(file,draft().export(),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
                p.message(tr("Créé · ","Created · ")+file.getFileName());
            }else{
                if(!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)||Files.size(file)>1500)
                    throw new LabTools.PlayerHint(tr("Vérifie le nom et la taille du fichier", "Check file name and size."));
                try (var stream=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)) {
                    byte[] data=stream.readNBytes(1501);
                    if (data.length>1500) throw new IllegalArgumentException("1500");
                    load(p,Cpu.Image.read(java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                            .decode(java.nio.ByteBuffer.wrap(data)).toString()));
                }
            }
        }catch(IOException|SecurityException ex){
            p.message(tr("Fichier inaccessible ou déjà existant · change de nom","File unavailable or name already in use. Try another name."));
        }
    }

    private static void execute(Panel p){
        int stop=integer(breakpoint,-1,31);
        cpu.input(integer(input,0,65535));
        cpu.run(stop);
        p.message(cpu.halted()?"HALT":cpu.pc()==stop?
                tr("Point d’arrêt","Breakpoint"):tr("Limite de 1 024 instructions · vérifie les boucles de saut","Reached 1,024 instructions. Check for loops in your jumps."));
        p.refresh();
    }

    private static void scenario(Panel p){
        int reg=integer(target,0,3), goal=integer(expected,0,65535);
        int start=integer(input,0,65535);
        report=new CpuScenario(start,reg,goal).run(cpu);
        pendingPatch=null;
        p.refresh();
        p.revealResult();
    }

    private static void exportReport(Panel p,CpuScenario.Report result) {
        try {
            var book=new Notebook(FabricLoader.getInstance().getConfigDir().resolve("re-lab.json"));
            var file=book.export("# Redstone Studio · CPU\n\n```text\n"+result.export()+"\n```\n");
            p.message("config/"+file.getParent().getFileName()+"/"+file.getFileName());
        } catch (IOException | RuntimeException error) {
            p.message(tr("Export impossible. Vérifie le dossier et l’espace disponible.",
                    "Can’t export. Check the folder and available space."));
        }
    }

    private static boolean debug, traceVisible, physicalMode, isaMode, showHistory;

    static String status() {
        return "R0 "+cpu.register(0)+" · "+(cpu.halted()?"HALT":"PC "+cpu.pc());
    }

    static void show(Panel p) {
        switch (p.tabs(tr("Suivi","Run"),"ROM",tr("Essais","Tests"),tr("Outils","Tools"))) {
            case 1 -> rom(p);
            case 2 -> tests(p);
            case 3 -> tools(p);
            default -> monitor(p);
        }
    }

    private static void monitor(Panel p) {
        p.heading(tr("Registres · 16 bits par valeur","Registers · 16 bits per value"));
        p.live(()->"PC "+cpu.pc()+"  "+(cpu.halted()?"HALT":cpu.phase())+"  ·  t"+cpu.tick()+(cpu.halted()?"":"  ·  "+cpu.current())
                +"\nR0  "+cpu.register(0)+"    R1  "+cpu.register(1)+"    R2  "+cpu.register(2)+"    R3  "+cpu.register(3)
                +"\nBUS  "+cpu.bus()+"    OUT  "+cpu.output());
        p.pair(tr("Micro-pas","Microstep"),safe(p,()->{cpu.input(integer(input,0,65535));cpu.step();p.refresh();}),
                "Instruction",safe(p,()->{cpu.input(integer(input,0,65535));cpu.instruction();p.refresh();}));
        p.pair(tr("Exécuter","Run"),safe(p,()->execute(p)),tr("Réinitialiser","Reset"),()->{cpu.reset();p.refresh();});
        p.toggle(tr("Pause, entrée et mémoire de travail (RAM)","Pause, input and working memory (RAM)"),debug,()->{debug=!debug;p.refresh();});
        if(debug) {
            p.field(tr("Arrêter avant la ligne 0 à 31 · −1 désactive la pause","Pause before row 0 to 31 · −1 turns this off"),breakpoint,2,s->breakpoint=s);
            p.field(tr("Entrée IN · 0 à 65 535","Input IN · 0 to 65,535"),input,5,s->input=s);
            p.field(tr("Adresse RAM 0–255","RAM address 0–255"),address,3,s->{ address=s; pendingPatch=null; });
            p.live(()->{
                try{return "RAM["+address+"] = "+cpu.memory(integer(address,0,255));}
                catch(IllegalArgumentException ex){return "RAM  ·  ?";}
            });
            patch(p);
        }
        var trace=cpu.trace();
        if(!trace.isEmpty()){
            p.toggle(tr("Six dernières étapes du processeur","Last six processor steps"),traceVisible,()->{traceVisible=!traceVisible;p.refresh();});
            if(traceVisible) p.text(String.join("\n",trace.subList(Math.max(0,trace.size()-6),trace.size())));
        }
        else if (DEMO_IMAGE.equals(cpu.read()))
            p.text(tr("Clique sur Exécuter · pour 10 + 5, vérifie que R0 et OUT valent 15",
                    "Click Run. For 10 + 5, check that R0 and OUT both read 15."));
        else p.text(tr("Instruction avance d’une opération · OUT affiche la dernière sortie",
                "Click Instruction to run one operation. OUT shows the last output."));
    }

    private static void patch(Panel p) {
        p.field(tr("Valeur à écrire en RAM · 0 à 65 535","Value to write to RAM · 0 to 65,535"),patchValue,5,
                s->{patchValue=s;pendingPatch=null;});
        p.button(tr("Aperçu RAM","Preview RAM"),safe(p,()->{
            pendingPatch=cpu.preview(integer(address,0,255),integer(patchValue,0,65535));
            p.refresh();
        }));
        var undo=cpu.undoPreview();
        if (undo!=null) p.button(tr("Revoir le mot","Review saved word"),()->{
            pendingPatch=undo;
            address=Integer.toString(undo.address());
            patchValue=Integer.toString(undo.after());
            p.refresh();
        });
        var edit=pendingPatch;
        if(edit==null) return;
        p.text(edit.difference());
        p.pair(tr("Écrire en RAM","Write to RAM"),()->{
            boolean ok=edit==pendingPatch && cpu.patch(edit,true);
            pendingPatch=null;
            p.message(ok?tr("Valeur écrite et vérifiée dans la RAM simulée.","Value written and verified in simulated RAM."):
                    tr("Aperçu expiré. Clique sur Aperçu RAM pour vérifier la valeur.","Preview expired. Click Preview RAM to check the value."));
            p.refresh();
        },tr("Fermer l’aperçu RAM","Close RAM preview"),()->{pendingPatch=null;p.refresh();});
    }

    private static void complete(Panel p, String suggestion) {
        if(!alternatives.contains(suggestion)) return;
        program=suggestion;
        alternatives=List.of();
        preview=null;
        p.refresh();
    }

    private static void rom(Panel p) {
        p.field(tr("Programme en édition","Program draft"),program,1024,s->{
            program=s;preview=null;alternatives=List.of();
        });
        p.pair(tr("Compléter","Complete"),safe(p,()->{
            alternatives=Assembly.complete(profile(),program);
            if(alternatives.isEmpty())p.message(tr("Vérifie le début de l’instruction","Check the instruction prefix."));
            if(alternatives.size()==1)complete(p,alternatives.getFirst());
            p.refresh();
        }),tr("Démo 10 + 5","Demo 10 + 5"),()->load(p,Cpu.Image.program(Cpu.Profile.parse(Cpu.ISA,Cpu.ISA),Cpu.DEMO)));
        for (String line:alternatives) {
            String name=line.substring(line.lastIndexOf(';')+1).strip();
            p.button("→ "+name,()->complete(p,line));
        }
        p.live(()->diagnostic(p.lightTheme()));
        p.primary(tr("Prévisualiser les bits modifiés","Preview changed bits"),safe(p,()->{
            preview=draft();p.message(tr("Aperçu prêt. La ROM ne changera qu’après confirmation.","Preview ready. The ROM changes only after you confirm."));p.refresh();
        }));
        if(preview!=null){
            var changes=cpu.differences(preview);
            p.text(changes.isEmpty()?tr("ROM identique (aucun changement)","ROM unchanged"):String.join("\n",changes));
            p.text(tr("Écrire remet à zéro le compteur, les registres et la RAM du processeur simulé.",
                    "Writing resets the simulated processor’s counter, registers and RAM."));
            p.pair(tr("Autoriser l’écriture","Approve write"),safe(p,()->{
                if(preview==null || !preview.equals(draft()))throw new IllegalArgumentException("Δ ROM");
                var old=cpu.read();
                if(!backups.keep(old)) {
                    p.message(tr("Écriture refusée · vérifie le fichier de sauvegarde","Write failed. Check the backup file."));
                    return;
                }
                if(cpu.write(preview,true)){
                    pendingPatch=null;
                    preview=null;
                    p.message(tr("Programme écrit et vérifié dans la ROM simulée.","Program written and verified in simulated ROM."));
                    p.refresh();
                }
            }),tr("Annuler","Cancel"),()->{preview=null;p.message("");p.refresh();});
        }
        p.text(tr("R0–R3 · valeurs 0–255 · sauts 0–31 · séparateur entre instructions : ;",
                "R0–R3 · values 0–255 · jumps 0–31. Instruction separator · ;"));
        transfer(p);
        var history=backups.images();
        if(backups.readOnly()) p.text(tr("Vérifie le fichier des sauvegardes CPU.","Check the CPU backup file."));
        if(!history.isEmpty()) {
            p.button((showHistory?"− ":"+ ")+tr("Sauvegardes","Backups")+"  ·  "+history.size(),()->{
                showHistory=!showHistory;
                p.refresh();
            });
            if(!showHistory) return;
        }
        if(!history.isEmpty()){
            p.heading(tr("Sauvegardes · 1 = la plus récente", "Backups · 1 = newest"));
            for (int i=0; i<history.size(); i++) {
                Cpu.Image old=history.get(history.size()-1-i);
                p.button(tr("Aperçu ", "Preview ")+(i+1)+"  ·  "+old.source(),()->{
                    load(p,old);
                    preview=old;
                    p.message(tr("Sauvegarde en aperçu · vérifie avant d’écrire","Backup preview · check before writing"));
                });
            }
        }
    }

    /** Un deuxième clic confirme le remplacement du brouillon, jamais une écriture CPU. */
    private static void transfer(Panel p) {
        class Transfer {
            private String pending="";
            private long until;

            boolean confirmed(String direction,String warning) {
                long now=System.nanoTime();
                if (direction.equals(pending) && now<until) {
                    pending="";
                    return true;
                }
                pending=direction;
                until=now+5_000_000_000L;
                p.message(warning);
                return false;
            }

            void exportImage() {
                if (!confirmed("export",tr("Reclique pour remplacer le brouillon de l’assembleur",
                        "Click again to replace the assembler draft."))) return;
                var loaded=cpu.read();
                Programs.edit(CpuBridge.definition(loaded.profile()),CpuBridge.source(loaded));
                Programs.compile();
                net.minecraft.client.Minecraft.getInstance().gui.setScreen(new AssemblerScreen(p));
            }

            void importImage() {
                var image=Programs.image();
                if (image==null) {
                    p.message(tr("Assemble le programme avant la simulation.","Assemble your program before running the simulation."));
                    return;
                }
                Cpu.Image proposed;
                try {
                    proposed=CpuBridge.executable(cpu.read().profile(),Programs.profile(),image);
                } catch (IllegalArgumentException ex) {
                    p.message(tr("Profil incompatible · utilise CPU → ASM et limite le programme à 32 mots",
                            "Profile mismatch. Use CPU → ASM and limit your program to 32 words."));
                    return;
                }
                if (!confirmed("import",tr("Reclique pour remplacer le brouillon CPU · ROM inchangée",
                        "Click again to replace the CPU draft. ROM unchanged."))) return;
                load(p,proposed);
            }
        }
        var transfer=new Transfer();
        p.pair("CPU → ASM", transfer::exportImage,"ASM → CPU",transfer::importImage);
    }

    private static void tests(Panel p) {
        p.pair(tr("Test CPU","CPU test"),()->{physicalMode=false;p.refresh();},
                tr("Bus réel","Real bus"),()->{physicalMode=true;p.refresh();});
        if(physicalMode) {
            p.heading(tr("Comparer au circuit","Compare with circuit"));
            p.field(tr("Registre cible 0–3","Target register 0–3"),target,1,s->{target=s;physical="";});
            probes(p);
            return;
        }
        p.heading(tr("Test du programme en mémoire","Test the loaded program"));
        p.field(tr("Registre cible 0–3","Target register 0–3"),target,1,s->{target=s;physical="";});
        p.field(tr("Résultat attendu","Expected result"),expected,5,s->expected=s);
        p.field(tr("Entrée IN · 0 à 65 535","Input IN · 0 to 65,535"),input,5,s->input=s);
        p.primary(tr("Repartir de zéro et tester","Reset and test"),safe(p,()->scenario(p)));
        var result=report;
        if(result!=null){
            var scenario=result.test();
            String verdict=!result.halted() ? tr("Aucun arrêt (HALT) en 1 024 instructions. Vérifie les boucles.","No stop (HALT) in 1,024 instructions. Check for loops.")
                    : result.passed() ? tr("Conforme","Passed") : tr("Écart","Mismatch");
            p.text(tr("Dernier test · ","Last test · ")+verdict+" · IN="+scenario.input()+" · R"+scenario.register()
                    +tr("\nAttendu ","\nExpected ")+scenario.expected()+tr(" · obtenu "," · observed ")+result.observed()
                    +" · "+result.tick()+tr(" micro-pas"," microsteps"));
            if(!result.image().equals(cpu.read())) p.text(tr("La ROM a changé depuis ce test.",
                    "The loaded ROM has changed since this test."));
            p.button(tr("Rejouer sur une copie","Replay on a copy"),safe(p,()->{
                var replay=result.replay();
                p.message(result.equals(replay)
                        ? tr("Même résultat et mêmes étapes. Processeur actif inchangé.","Same result and steps. Active processor unchanged.")
                        : tr("Résultat ou étapes différents. Processeur actif inchangé.","Different result or steps. Active processor unchanged."));
            }));
            p.button(tr("Copier le rapport et les étapes","Copy report and steps"),()->copy(p,result.export()));
            p.button(tr("Exporter le dernier rapport","Export last report"),()->exportReport(p,result));
        }
    }

    private static void probes(Panel p) {
        p.field(tr("Lecture du registre physique","Physical register reading"),
                observed,5,s->{observed=s;provenance="";physical="";});
        p.field(tr("Largeur du bus réel · 1–16 bits","Physical bus width · 1–16 bits"),width,2,s->width=s);
        p.button(tr("Relever le bus","Sample bus"),safe(p,()->{
            var capture=capture(integer(width,1,16),1,1,0);
            String bits=capture.observation();
            observed=bits.equals("?") ? "" : Integer.toString(Integer.parseInt(bits,2));
            provenance=tr("Capture réelle  ·  GT ","Physical snapshot  ·  GT ")+capture.end()+"  ·  "+bits;
            physical="";
            p.refresh();
        }));
        p.live(()->provenance);
        p.button(tr("Comparer au registre","Compare with register"),safe(p,()->{
            int reg=integer(target,0,3),value=integer(observed,0,65535);
            physical="t"+cpu.tick()+" · R"+reg+" "+cpu.register(reg)+(value==cpu.register(reg)?" = ":" ≠ ")+value;
            p.refresh();
        }));
        p.live(()->physical);
    }

    private static void tools(Panel p) {
        p.pair(tr("Fichiers","Files"),()->{isaMode=false;p.refresh();},
                tr("Microcode","Microcode"),()->{isaMode=true;p.refresh();});
        if (isaMode) {
            microcode(p);
            return;
        }
        p.heading(tr("Programmes sur cet ordinateur","Programs on this computer"));
        p.field(tr("Nom du programme · 32 caractères max.","Program name · up to 32 characters"),slot,32,s->slot=s);
        p.pair(tr("Créer une copie","Save new copy"),safe(p,()->archive(p,true)),
                tr("Ouvrir","Open"),safe(p,()->archive(p,false)));
        p.pair(tr("Copier programme","Copy program"),safe(p,()->copy(p,draft().export())),
                tr("Importer","Import"),safe(p,()->load(p,Cpu.Image.read(paste()))));
        p.heading(tr("ROM chargée  ·  32 × 16","Loaded ROM  ·  32 × 16"));
        p.field(tr("Adresse ROM 0–31", "ROM address 0–31"),romAddress,2,s->romAddress=s);
        p.button(tr("Copier les 16 bits","Copy 16 bits"),safe(p,()->{
            int word=cpu.read().words().get(integer(romAddress,0,31));
            copy(p,Integer.toBinaryString(65536|word).substring(1));
        }));
        p.text(tr("Pour les leviers, colle ce mot dans Construction → ROM physique.",
                "For levers, paste this word in Builder → Physical ROM."));
    }

    private static void microcode(Panel p) {
        p.heading(tr("Organisation du processeur simulé","Simulated processor layout"));
        p.text(tr("Le CPU calcule sur 16 bits. Ses 4 registres gardent les valeurs de travail. La ROM contient 32 instructions (0 à 31). La RAM garde 256 valeurs. Chaque entrée et sortie utilise 16 bits.",
                "The CPU processes 16 bits at a time. Four registers hold working values. ROM holds 32 instructions (0 to 31). RAM stores 256 values. Inputs and outputs use 16 bits."));
        p.pair(tr("Copier profil","Copy profile"),safe(p,()->copy(p,profile().export())),
                tr("Copier les instructions","Copy instruction set"),safe(p,()->copy(p,profile().exportIsa())));
        p.button(tr("Importer profil ou instructions","Import profile or instruction set"),safe(p,()->{
            var next=Cpu.Profile.read(paste());
            load(p,Cpu.Image.program(next,program));
        }));
        p.text(tr("L’import reconvertit le brouillon en bits. La ROM change seulement après confirmation.",
                "Import converts the draft into bits again. ROM changes only after confirmation."));
        p.heading(tr("Instructions et étapes internes (microcode)","Instructions and internal steps (microcode)"));
        p.text(tr("La position donne le code de l’instruction. La deuxième ligne choisit l’action à la troisième étape. Vérifie les valeurs que chaque instruction attend.",
                "Position sets the instruction code. The second row chooses the action for step three. Check the values each instruction expects."));
        p.field(tr("Instructions (ISA) · 0 à 15","Instruction set (ISA) · 0 to 15"),isa,160,s->{isa=s;preview=null;alternatives=List.of();code="";p.message("");});
        p.field(tr("Étapes (microcode) · 0 à 15","Steps (microcode) · 0 to 15"),microcode,160,s->{microcode=s;preview=null;alternatives=List.of();code="";p.message("");});
        p.field(tr("Instruction à convertir","Instruction to encode"),instruction,48,s->{ instruction=s; code=""; p.message(""); });
        p.button(tr("Encoder puis décoder","Encode and decode"),safe(p,()->{
            var profile=profile();int word=profile.encode(instruction);
            code="%04X   ".formatted(word)+Integer.toBinaryString(65536|word).substring(1)+" → "+profile.decode(word);
            p.refresh();
            p.revealResult();
        }));
        if (!code.isBlank()) p.live(() -> code);
    }

    private static String cpuHint(IllegalArgumentException issue) {
        if (issue instanceof NumberFormatException)
            return tr("Vérifie les nombres saisis dans le programme", "Check the numbers in the program.");
        return switch (String.valueOf(issue.getMessage())) {
            case "R0…R3" -> tr("Registre invalide · utilise R0 à R3", "Invalid register. Use R0 to R3.");
            case "1024" -> tr("Programme trop long · 1 024 caractères maximum", "Shorten the program to 1,024 characters or fewer.");
            case "160" -> tr("Ligne de profil trop longue · 160 caractères maximum", "Each profile line can contain up to 160 characters.");
            default -> tr("Vérifie les instructions et les étapes du processeur.", "Check the instruction set and processor steps.");
        };
    }

    private static String diagnostic(boolean light){
        if(light==previousLight && program.equals(previousProgram) && isa.equals(previousIsa) && microcode.equals(previousMicrocode)){
            return feedback;
        }
        previousLight=light;
        previousProgram=program;
        previousIsa=isa;
        previousMicrocode=microcode;
        try{
            feedback="✓  ROM\n"+Assembly.listing(draft(),light);
        }catch(IllegalArgumentException ex){
            feedback=(light?"§4":"§c")+"×  "+cpuHint(ex).replace("§","")+"§r";
        }
        return feedback;
    }
}
