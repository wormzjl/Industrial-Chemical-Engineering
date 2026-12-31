package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.diagnostics.SolveWork;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What one island job has done so far, in counters: its passes, those that failed, its state calls and work, and each step size it
 * tried with whether the step was accepted. The worker writes it as it solves; the coordinator reads it when it cuts the
 * job off at its limit, for the log line of a job that returns nothing (batch 2026-12-25-amine-absorption). It decides nothing in the job it counts;
 * the next one after a cut-off starts from its {@link #smallest} step.
 */
public final class SolveTally {
    /** The step sizes a line names at most, the newest. */
    static final int SHOWN=40;
    private record Step(double size,boolean accepted) {}
    private final List<Step> steps=new ArrayList<>();
    /** How a job ended, to tell a retry that did the same again: every step it tried, accepted or refused, and its passes. */
    public record Ending(List<?> steps,int passes,int failed) {}
    private int passes,failed,pass,openedShort;
    private long before,states,workBefore,work;
    private double duration,elapsed,step;

    /** A new job over {@code seconds}, on the calling thread. */
    public synchronized void begin(double seconds) {
        steps.clear();passes=failed=pass=openedShort=0;states=work=0;before=FluidThermodynamics.stateCalls();workBefore=SolveWork.now();duration=seconds;elapsed=0;step=0;
    }
    /** The interval tries a step of {@code seconds}. */
    synchronized void step(double seconds){step=seconds;pass=0;}
    /** The step just tried, accepted or refused. */
    synchronized void ended(boolean accepted){steps.add(new Step(step,accepted));if(accepted)elapsed+=step;step=0;}
    /** A pass begins. */
    synchronized void pass(){passes++;pass++;states=FluidThermodynamics.stateCalls()-before;work=SolveWork.now()-workBefore;}
    /** The pass under way did not converge. */
    synchronized void failed(){failed++;}
    /** A failed pass opened the flow valves its iterate asks to pump ({@link DeviceModes#openPumping}). */
    synchronized void openedShort(){openedShort++;}
    /** The process seconds the job's accepted steps have advanced. */
    public synchronized double elapsed(){return elapsed;}
    /** The largest step size the job had accepted, s; NaN for none. */
    public synchronized double largest(){double most=Double.NaN;for(var s:steps)if(s.accepted&&!(s.size<=most))most=s.size;return most;}
    /** The smallest step size the job had accepted, s; NaN for none. */
    public synchronized double smallest(){double least=Double.NaN;for(var s:steps)if(s.accepted&&!(s.size>=least))least=s.size;return least;}
    /** How the job ended; null where it ended no step. */
    public synchronized Ending ending(){return steps.isEmpty()?null:new Ending(List.copyOf(steps),passes,failed);}
    /** Whether the job has ended a step, accepted or refused. */
    public synchronized boolean tried(){return !steps.isEmpty();}
    /** Failed passes that opened the valves short of their set. */
    public synchronized int openedShortPasses(){return openedShort;}
    public synchronized int passes(){return passes;}
    public synchronized int failedPasses(){return failed;}
    /** The state calls up to the start of the last pass. */
    public synchronized long states(){return states;}
    /** The work ({@link SolveWork}) up to the start of the last pass. */
    public synchronized long work(){return work;}

    /** The counters as one line; a refused size ends in {@code x}, equal neighbours are counted once ({@code 0.25x*3}). */
    public synchronized String line() {
        int accepted=0;for(var s:steps)if(s.accepted)accepted++;
        var sizes=new StringBuilder();int from=Math.max(0,steps.size()-SHOWN);if(from>0)sizes.append("..,");
        for(int i=from;i<steps.size();) {
            int end=i;while(end<steps.size()&&steps.get(end).equals(steps.get(i)))end++;
            if(i>from)sizes.append(',');
            sizes.append(number(steps.get(i).size)).append(steps.get(i).accepted?"":"x");if(end-i>1)sizes.append('*').append(end-i);
            i=end;
        }
        return "passes="+passes+" failed_passes="+failed+" state_calls="+states+" work="+work+" steps_accepted="+accepted+" steps_refused="+(steps.size()-accepted)
                +" at="+number(elapsed)+"/"+number(duration)+"s step="+number(step)+" pass="+pass+" opened_short="+openedShort+" sizes="+(sizes.isEmpty()?"none":sizes);
    }
    private static String number(double value){return String.format(Locale.ROOT,"%.4g",value);}
}
