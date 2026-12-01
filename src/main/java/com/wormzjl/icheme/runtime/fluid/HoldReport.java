package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The hold report (batch 2026-12-01-hold-report, HOLD_REPORT_PLAN.md 4.1): what a player attaches to a GitHub issue when
 * a fluid network's hold is unsolvable ({@link IslandCoordinator#unsolvable}). One zip: {@code report.txt} (what it holds, versions, the processor,
 * mods, data packs, fluid options, every island on one line, each unsolvable island in full, this session's hold lines)
 * and {@code data/}, the fluid world as a save writes it, self-contained, which {@code tools/load-hold} reads. No server
 * types here: the command ({@link HoldReportCommand}) gathers the environment and the authority the capture.
 */
public final class HoldReport {
    public static final String ISSUES="https://github.com/wormzjl/Industrial-Chemical-Engineering/issues";
    public static final String NEW_ISSUE=ISSUES+"/new?template=hold-report.yml";
    /** The folder under the game folder the reports are written to. */
    public static final String FOLDER="icheme-reports";
    /** The newest reports kept in {@link #FOLDER}; older ones are deleted at each write. */
    public static final int KEPT=10;
    /** The hold lines of this session a report carries. */
    public static final int HISTORY=100;
    /** The least online ticks between two hold notices in chat (5 minutes). */
    public static final int NOTICE_TICKS=6000;
    /** The least server ticks between two reports (1 minute). */
    public static final int REPORT_TICKS=1200;
    /** The most member devices a report names for one unsolvable island. */
    static final int MEMBERS=100;
    static final String PREFIX="icheme-hold-report-";
    private static final Pattern NAME=Pattern.compile(Pattern.quote(PREFIX)+"[0-9]{8}-[0-9]{6}\\.zip");

    private HoldReport() {}

    /** What the zip holds and what it does not: the first lines of {@code report.txt}, the player's disclosure. */
    public static final List<String> HOLDS=List.of(
            "This report holds:",
            "- your plant's fluid network, as a save writes it (data/): devices, positions, contents and the names you gave",
            "- the game id (UUID) of any player still owed solids from a removed filter, as the save keeps it",
            "- the game's, the mods' and Java's versions",
            "- the enabled data packs",
            "- the fluid settings",
            "- the operating system",
            "- the processor's model and core counts",
            "- the heap size",
            "It does not hold: no log file, no world seed, no chunk data.");

    /**
     * {@code report.txt} without its processor line, which {@link #with} adds: the processor is read on the IO thread (it
     * can take long the first time), the rest on the server thread.
     */
    public record Text(String before,String after) {
        /** The whole {@code report.txt}, {@code processor} (one line, {@code processor: unknown} when it could not be read) after the environment lines. */
        public String with(String processor){return before+processor+"\n"+after;}
    }

    /**
     * {@code report.txt} but its processor line ({@link Text#with}): what the report holds ({@link #HOLDS}), the environment
     * lines as given, the online tick, every island on one line (held first, {@code UNSOLVABLE} where it is), each
     * unsolvable island in full and the hold lines. {@link Locale#ROOT}, {@code \n} line ends.
     */
    public static Text text(List<String> environment,FluidSavedData.Capture capture,Set<Long> unsolvable,
                            Function<Long,Optional<IslandCoordinator.Metrics>> metrics,Function<Long,List<String>> members,List<String> history) {
        var head=new StringBuilder();
        for(var h:HOLDS)line(head,h);
        line(head,"");
        line(head,"IChemE hold report. data/ holds icheme_fluid_core.dat and icheme_fluid/*.pack.");
        line(head,"");
        line(head,"[environment]");
        for(var e:environment)line(head,e);
        var out=new StringBuilder();
        line(out,"");
        long online=capture.world().onlineTick();
        line(out,"[islands] online_tick="+online+" count="+capture.checkpoint().islands().size());
        var entries=new ArrayList<>(capture.checkpoint().islands());
        entries.sort(Comparator.comparing((FluidCheckpointCodec.IslandEntry e)->!e.snapshot().status().startsWith("HELD")).thenComparingLong(e->e.snapshot().id()));
        for(var e:entries) {
            var s=e.snapshot();
            line(out,"island="+s.id()+" dimension="+e.dimension()+" status="+s.status()+" committed_tick="+s.clock().committedTick()+" cadence="+s.clock().cadenceTicks()
                    +" nodes="+s.graph().reservoirs().size()+" pipes="+s.graph().pipes().size()+(unsolvable.contains(s.id())?" UNSOLVABLE":""));
        }
        for(var e:entries) {
            var s=e.snapshot();if(!unsolvable.contains(s.id()))continue;
            line(out,"");
            line(out,"[unsolvable island "+s.id()+"]");
            line(out,"dimension="+e.dimension()+" package="+e.packageId()+" compounds="+(e.compounds()==null?"the package's list":String.join(",",e.compounds()))+" wet="+e.wet());
            line(out,"status="+s.status());
            var c=s.clock();
            line(out,"clock online_tick="+c.onlineTick()+" committed_tick="+c.committedTick()+" retry_at_tick="+c.retryAtTick()+" cadence="+c.cadenceTicks()+" revision="+s.revision());
            metrics.apply(s.id()).ifPresentOrElse(m->line(out,"last_job sequence="+m.sequence()+" start_tick="+m.startTick()+" end_tick="+m.endTick()+" dispatched_at_tick="+m.dispatchedAtTick()
                    +" published_at_tick="+m.publishedAtTick()+" worker_nanos="+m.workerNanos()+" worker_cpu_nanos="+m.workerCpuNanos()+" accepted="+m.accepted()+" advance="+m.advance()),
                    ()->line(out,"last_job none"));
            var names=members.apply(s.id());
            line(out,"members="+names.size());
            for(var name:names.subList(0,Math.min(MEMBERS,names.size())))line(out,"  "+name);
            if(names.size()>MEMBERS)line(out,"  and "+(names.size()-MEMBERS)+" more");
        }
        line(out,"");
        line(out,"[hold lines] last "+history.size()+" of this session");
        for(var h:history)line(out,h);
        return new Text(head.toString(),out.toString());
    }
    private static void line(StringBuilder out,String text){out.append(text).append('\n');}

    /**
     * Prepares a report on the calling (server) thread: the capture encoded as a self-contained save into
     * {@code folder/name/data}, nothing written yet. {@link Prepared#write} writes it, on an IO thread.
     */
    public static Prepared prepare(Path folder,String name,Text text,FluidSavedData.Capture capture,Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> models) {
        var staging=folder.resolve(name);
        var store=FluidCheckpointStore.directory(staging.resolve("data"),Runnable::run,true);
        var plan=store.prepare(capture.checkpoint(),Optional.of(capture.world()),capture.world().onlineTick(),models);
        return new Prepared(folder,name,text,store,plan);
    }

    /** Where a report was written, and its size in bytes. */
    public record Written(Path zip,long bytes) {}

    /** A prepared report: written by {@link #write}, in one task (the IO pool is not sequential). */
    public static final class Prepared {
        private final Path folder;private final String name;private final Text text;private final FluidCheckpointStore store;private final FluidCheckpointStore.Plan plan;
        private Prepared(Path folder,String name,Text text,FluidCheckpointStore store,FluidCheckpointStore.Plan plan) {
            this.folder=folder;this.name=name;this.text=text;this.store=store;this.plan=plan;
        }
        /** The zip this report writes. */
        public Path zip(){return folder.resolve(name+".zip");}
        /**
         * Commits the save, writes {@code report.txt}, zips both as {@code <name>.zip}, deletes the unzipped folder and
         * all but the {@link #KEPT} newest reports of the folder (only files named as a report). Throws when anything
         * failed; the unzipped folder is deleted then too. {@code processor}: the processor line of {@code report.txt}.
         */
        public Written write(String processor) throws IOException {
            var staging=folder.resolve(name);
            try {
                store.commit(plan);
                if(!store.committed())throw new IOException("the fluid world was not written; see the log");
                Files.writeString(staging.resolve("report.txt"),text.with(processor),StandardCharsets.UTF_8);
                var zip=zip();var partial=folder.resolve(name+".zip.part");
                try(OutputStream file=Files.newOutputStream(partial);var out=new ZipOutputStream(file)) {
                    put(out,staging.resolve("report.txt"),"report.txt");
                    var data=staging.resolve("data");
                    try(var walk=Files.walk(data)) {
                        for(var f:walk.filter(Files::isRegularFile).sorted().toList())put(out,f,"data/"+data.relativize(f).toString().replace('\\','/'));
                    }
                }
                Files.move(partial,zip,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                prune(folder);
                return new Written(zip,Files.size(zip));
            } finally {
                Files.deleteIfExists(folder.resolve(name+".zip.part"));
                delete(staging);
            }
        }
    }
    private static void put(ZipOutputStream out,Path file,String entry) throws IOException {
        out.putNextEntry(new ZipEntry(entry));Files.copy(file,out);out.closeEntry();
    }
    private static void delete(Path folder) throws IOException {
        if(!Files.exists(folder))return;
        try(var walk=Files.walk(folder)){for(var p:walk.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
    }
    /** Deletes all but the {@link #KEPT} newest reports of {@code folder}; the names sort by their time stamp. */
    static void prune(Path folder) throws IOException {
        List<Path> reports;
        try(var list=Files.list(folder)){reports=list.filter(p->Files.isRegularFile(p)&&NAME.matcher(p.getFileName().toString()).matches()).sorted(Comparator.comparing((Path p)->p.getFileName().toString()).reversed()).toList();}
        for(var old:reports.subList(Math.min(KEPT,reports.size()),reports.size()))Files.deleteIfExists(old);
    }

    /** The rate limit of the hold notice in chat: due the first time, then once per {@link #NOTICE_TICKS} online ticks. */
    public static final class Notice {
        private long last=Long.MIN_VALUE;
        /** Whether a notice is due at {@code onlineTick}; a due notice counts as sent. */
        public boolean due(long onlineTick) {
            if(last!=Long.MIN_VALUE&&onlineTick-last<NOTICE_TICKS)return false;
            last=onlineTick;return true;
        }
        /** The next notice is due at once (an eligible player logged in). */
        public void reset(){last=Long.MIN_VALUE;}
    }
}
