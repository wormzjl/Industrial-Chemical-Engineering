package com.wormzjl.icheme.runtime.fluid;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The hold report (batch 2026-12-01-hold-report, HOLD_REPORT_PLAN.md section 6): the zip carries the fluid world as a
 * save writes it, which the store reads back, and a report.txt that names the hold; the chat notice is due once per
 * five minutes; a folder keeps the ten newest reports and nothing else is touched.
 */
class HoldReportTest extends CertifyingRig.Islands {
    @TempDir Path temporary;
    /** A report's core record carries the game's data version, as a world save's does; the game sets the version at start. */
    @org.junit.jupiter.api.BeforeAll static void gameVersion(){net.minecraft.SharedConstants.tryDetectVersion();}

    private static FluidCheckpointCodec.IslandEntry entry(IslandCoordinator.Snapshot snapshot){return new FluidCheckpointCodec.IslandEntry("minecraft:overworld",PACKAGE,snapshot);}
    /** A held island (as FluidCheckpointStoreTest's start-up hold) and a running one, at online tick 1,234. */
    private FluidSavedData.Capture capture() {
        var held=new IslandCoordinator.Snapshot(5,3,loneTank(900),new IslandClock.Snapshot(1_234,1_100,1_260,100),Optional.empty(),"HELD: Substep refinement exhausted: test hold at the one-tick slice");
        var running=new IslandCoordinator.Snapshot(7,0,loneTank(910),new IslandClock.Snapshot(1_234,1_200,0,100),Optional.empty(),"READY");
        return new FluidSavedData.Capture(new FluidCheckpointCodec.Checkpoint(List.of(entry(running),entry(held))),world(1_234));
    }
    private static void unzip(Path zip,Path into) throws IOException {
        try(var in=new ZipInputStream(Files.newInputStream(zip))) {
            for(var e=in.getNextEntry();e!=null;e=in.getNextEntry()){var target=into.resolve(e.getName());Files.createDirectories(target.getParent());Files.copy(in,target);}
        }
    }

    @Test void aReportHoldsTheFluidWorldAndNamesTheHold() throws IOException {
        var capture=capture();var folder=temporary.resolve("icheme-reports");Files.createDirectories(folder);
        var environment=List.of("mod=icheme version=test","data_packs=vanilla,mod_icheme");
        var text=HoldReport.text(environment,capture,Set.of(5L),id->Optional.empty(),id->List.of("reservoir at 1, 64, 0"),List.of("fluid_island=5 committed_tick=1100 online_tick=1234 status=HELD: test"));
        String name=HoldReport.PREFIX+"20261201-120000";
        String processor="processor: Test CPU 9000, 8 physical and 16 logical cores, 3.40 GHz";
        var written=HoldReport.prepare(folder,name,text,capture,key->key.on(model)).write(processor);
        assertEquals(folder.resolve(name+".zip"),written.zip());assertEquals(Files.size(written.zip()),written.bytes());
        assertFalse(Files.exists(folder.resolve(name)),"the unzipped folder is gone");

        var unzipped=temporary.resolve("unzipped");unzip(written.zip(),unzipped);
        var loaded=FluidCheckpointStore.directory(unzipped.resolve("data"),Runnable::run,false).read(key->key.on(model)).orElseThrow();
        assertEquals(1_234,loaded.world().orElseThrow().onlineTick());
        assertEquals(2,loaded.checkpoint().islands().size());
        for(int i=0;i<2;i++) {
            var a=capture.checkpoint().islands().get(i).snapshot();var b=loaded.checkpoint().islands().get(i).snapshot();String what="island "+a.id();
            assertEquals(a.id(),b.id());assertEquals(a.revision(),b.revision(),what);assertEquals(a.clock(),b.clock(),what+" clock, exact");assertEquals(a.status(),b.status(),what);
            assertEquals(a.graph().reservoirs().size(),b.graph().reservoirs().size(),what);
            for(int n=0;n<a.graph().reservoirs().size();n++)assertEquals(a.graph().reservoirs().get(n).inventory(),b.graph().reservoirs().get(n).inventory(),what+": inventory, bit for bit");
        }
        var report=Files.readString(unzipped.resolve("report.txt"),StandardCharsets.UTF_8);
        assertTrue(report.contains("island=5 dimension=minecraft:overworld status=HELD: Substep refinement exhausted: test hold at the one-tick slice committed_tick=1100"),report);
        assertTrue(report.startsWith(String.join("\n",HoldReport.HOLDS)+"\n"),"report.txt starts with what it holds: "+report);
        assertTrue(report.contains("\n"+processor+"\n"),"the processor line it was given");
        assertTrue(report.contains(" UNSOLVABLE"),report);
        assertTrue(report.contains("[unsolvable island 5]"),report);assertFalse(report.contains("[unsolvable island 7]"),report);
        assertTrue(report.contains("reservoir at 1, 64, 0"),report);
        for(var line:environment)assertTrue(report.contains(line+"\n"),line);
        assertTrue(report.indexOf("island=5 ")<report.indexOf("island=7 "),"held islands first");
        assertFalse(report.contains("\r"),"\\n line ends");
    }

    @Test void theNoticeIsDueOncePerFiveMinutes() {
        var notice=new HoldReport.Notice();
        assertTrue(notice.due(10_000),"due the first time");
        assertFalse(notice.due(10_000+HoldReport.NOTICE_TICKS-1),"not 5,999 ticks later");
        assertTrue(notice.due(10_000+HoldReport.NOTICE_TICKS),"due 6,000 ticks later");
        assertFalse(notice.due(10_000+HoldReport.NOTICE_TICKS+1));
        notice.reset();
        assertTrue(notice.due(10_000+HoldReport.NOTICE_TICKS+2),"due again after a reset");
    }

    @Test void onlyTheTenNewestReportsAreKept() throws IOException {
        var folder=temporary.resolve("icheme-reports");Files.createDirectories(folder);
        var other=Files.writeString(folder.resolve("notes.txt"),"kept");var otherZip=Files.writeString(folder.resolve("icheme-hold-report-old.zip"),"kept");
        var capture=capture();var names=new ArrayList<String>();
        for(int i=0;i<11;i++) {
            String name=HoldReport.PREFIX+String.format(Locale.ROOT,"20261201-1200%02d",i);names.add(name+".zip");
            HoldReport.prepare(folder,name,new HoldReport.Text("report "+i+"\n",""),capture,key->key.on(model)).write("processor: unknown");
        }
        var left=new TreeSet<String>();try(var list=Files.list(folder)){list.forEach(p->left.add(p.getFileName().toString()));}
        var expected=new TreeSet<>(names.subList(1,11));expected.add("notes.txt");expected.add("icheme-hold-report-old.zip");
        assertEquals(expected,left,"the ten newest reports, and no other file touched");
        assertEquals("kept",Files.readString(other));assertEquals("kept",Files.readString(otherZip));
    }
}
