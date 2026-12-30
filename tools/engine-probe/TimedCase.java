package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolveWork;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Tool (tools/engine-probe, never committed under src): the wall time of each text case ({@link SolverJobText}) beside every counter of
 * {@link SolverDiagnostics}, to choose what a job's work is counted in. All cases run once untimed, so that the compiler has seen every path; then each is
 * solved with the diagnostics off, again and again until {@code -Dleast} seconds have passed (1), and once with them on for its counters, which are the same on every run. A {@code TIME}
 * line: the case, its work ({@link SolveWork}) and the compounds in it, the mean time of a solve in ms, the solves, the counters.
 */
public class TimedCase {
    private static double solve(String text) {
        var c=SolverJobText.read(text,FluidTestSupport.networkModel());var solver=new RetainedSolver();solver.committed(c.committed());long start=System.nanoTime();
        solver.solve(c.model(),c.network(),c.seconds(),c.settings(),()->{},c.reads(),c.ports());return (System.nanoTime()-start)/1e6;
    }
    public static void main(String[] files) throws Exception {
        double least=1e3*Double.parseDouble(System.getProperty("least","1"));
        for(var file:files){String text=Files.readString(Path.of(file));solve(text);}
        for(var file:files) {
            String text=Files.readString(Path.of(file));double spent=0;int solves=0;
            do{spent+=solve(text);solves++;}while(spent<least);
            SolverDiagnostics.reset();SolverDiagnostics.ENABLED=true;long before=SolveWork.now();solve(text);long work=SolveWork.now()-before;
            var counters=new java.util.LinkedHashMap<>(SolverDiagnostics.sample().counters());SolverDiagnostics.ENABLED=false;counters.put("work",work);
            counters.put("compoundsEvaluated",(work-SolveWork.LAW*counters.get("modelLaws")-SolveWork.TANGENT_PHASE*counters.get("jacobianTangentPhases"))/SolveWork.COMPOUND);
            var line=new StringBuilder(String.format(Locale.ROOT,"TIME %s ms=%.3f solves=%d",Path.of(file).getFileName().toString().replace(".json",""),spent/solves,solves));
            counters.forEach((name,value)->{if(value!=0&&!name.endsWith("Nanos"))line.append(' ').append(name).append('=').append(value);});System.out.println(line);
        }
        System.out.println("DONE "+files.length);
    }
}
