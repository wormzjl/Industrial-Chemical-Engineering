package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Tool (tools/held-job-cases, never committed under src): solves text cases ({@link SolverJobText}) one after the other and prints
 * one {@code SOLVE} line each: steps accepted and refused, passes, Newton iterations, state calls. {@code -Dshow=true} adds the
 * case's end: every connection's mean flow and mode and every node's pressure, temperature and mass. {@code -Dcap}: the most state
 * calls of a solve. {@code -Dstep}: the largest time step, s, to see whether an answer depends on it. With other solver classes first on the classpath it judges a form of the solver on every case.
 */
public class SolveCase {
    private static final class Capped extends RuntimeException {Capped(){super("state-call cap",null,false,false);}}
    private static PassiveIntervalSolver.Settings step(PassiveIntervalSolver.Settings s) {
        var h=System.getProperty("step");return h==null?s:new PassiveIntervalSolver.Settings(Math.min(Double.parseDouble(h),s.initialStep()),Double.parseDouble(h),20_000);
    }
    public static void main(String[] files) throws Exception {
        long cap=Long.getLong("cap",3_000_000L);SolverDiagnostics.ENABLED=true;int failed=0;
        for(var file:files) {
            var c=SolverJobText.read(Files.readString(Path.of(file)),FluidTestSupport.networkModel());var solver=new RetainedSolver();solver.committed(c.committed());
            SolverDiagnostics.reset();String outcome;
            try {
                var r=solver.solve(c.model(),c.network(),c.seconds(),step(c.settings()),()->{if(SolverDiagnostics.stateCalls.sum()>cap)throw new Capped();},c.reads(),c.ports());
                outcome="solved "+r.acceptedSubsteps()+"/"+r.rejectedSubsteps()+" steps";
                if(Boolean.getBoolean("show")) {
                    var g=r.graph();
                    for(int p=0;p<g.pipes().size();p++){var q=g.pipes().get(p);System.out.println(String.format(Locale.ROOT,"  pipe %d %d->%d id=%d %s mean=%.5g end=%.5g kg/s %s",p,q.first(),q.second(),q.id(),q.control().getClass().getSimpleName(),r.averageMassFlows()[p],r.endpointFlows()[p],r.endpointModes().get(p)));}
                    for(int n=0;n<g.reservoirs().size();n++){var v=g.reservoirs().get(n);var s=v.state();System.out.println(String.format(Locale.ROOT,"  node %d id=%d %s P=%.6g bar (from %.6g) T=%.5g K m=%.5g kg rho=%.4g",n,v.id(),v.kind(),s.pressure()/1e5,c.network().reservoirs().get(n).state().pressure()/1e5,s.temperature(),s.mass(),s.mass()/s.volume()));}
                }
            } catch(RuntimeException e){failed++;outcome="FAILED "+String.valueOf(e.getMessage()).replaceAll("(.{140}).*","$1");}
            var n=SolverDiagnostics.sample().counters();
            System.out.println("SOLVE "+Path.of(file).getFileName()+" "+outcome+", "+n.get("activeSetPasses")+" passes, "+n.get("newtonIterations")+" iterations, "+n.get("stateCalls")+" calls");
        }
        System.exit(failed==0?0:1);
    }
}
