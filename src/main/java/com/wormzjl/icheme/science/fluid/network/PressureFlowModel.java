package com.wormzjl.icheme.science.fluid.network;

import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.GRAVITY;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.boreArea;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.saturated;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.saturationSlope;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.unsaturated;

import com.wormzjl.icheme.science.fluid.diagnostics.SolveWork;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.linalg.SparseLuSolver;
import com.wormzjl.icheme.science.fluid.linalg.SparseMatrix;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import org.jetbrains.annotations.Nullable;

/**
 * The pressures and flows of one step, for a step whose exact solve failed (owner decision of 2026-12-30, batch 2026-12-30-work-limit-and-last-resort): the step is
 * booked on these flows by {@link ConservativeTransport#bookFromStart}. One unknown a fitting and a vessel (its pressure) and one a connection (its flow); no device
 * mode, no phase and no composition is an unknown. The rows are the engine's own, on one fluid a line ({@link Rows}):
 * <ul>
 * <li>a connection: P_a - P_b - column + rise(q) - loss(q) / opening^2 = 0, with the pipe's loss, a mover's rise and the velocity cap as the step states them;</li>
 * <li>a device is a bound on its connection's flow: a one-way end 0 &lt;= q, a flow valve q &lt;= its set; a pressure valve is an opening that goes from shut to open
 * over a narrow band above its set; a pump's rise fades as its suction comes down to its suction limit;</li>
 * <li>a fitting passes on what it receives, and what a full fitting gives of its stock ({@link ConservativeTransport.Emptying});</li>
 * <li>a vessel: rho_v (P - P0) / (K dt) + what leaves - what enters = 0, K the pressure its fluid gains for the volume that enters.</li>
 * </ul>
 * A loss rises with the flow, a vessel holds more at more pressure, and a bound only cuts a flow off, so the rows have one answer whatever they start from. A Newton
 * with each flow projected on its bounds finds it; where its line search stalls, each unknown in turn takes the pressure that balances it ({@link Rows#sweep}).
 *
 * <p>The fluid of the lines follows the flows, so the step is stated again on the states it was booked to end with until flows, pressures and stock stand
 * ({@link #again}). An instance serves one step on its worker's thread and keeps nothing static. The constants' values were measured in the trial of the same batch
 * (EVERY_STEP_TRIAL_REVIEW.md), on 29 held jobs and 19 jobs of four saves; none is fitted to one of them.
 */
final class PressureFlowModel {
    /** The share of a pressure valve's set over which it opens, and its least width, Pa: well under the 0.1 % its controller holds. */
    private static final double BAND=1e-3,LEAST_BAND=50;
    /** The opening of a shut pressure valve: its loss is then 1e8 times the open valve's, and the row keeps a slope. */
    private static final double SHUT=1e-4;
    /** The pressure a liquid gains for its volume pressed in once more, Pa: the order of water's and oil's. */
    private static final double LIQUID_MODULUS=1e9;
    /** The share of a pump's suction limit over which its rise fades above it, and the least width, Pa. */
    private static final double FADE=.05,LEAST_FADE=2000;
    /** The closure of the rows, a share of the network's flow scale. A flow under it is none: told as a flow, 1e-12 kg/s would reach an empty line. */
    private static final double TOLERANCE=1e-7;
    /**
     * The least weight of a connection's distance from the flow it asks. Far past the velocity cap the flow no longer follows the row, and weighed by that alone a trial
     * there would pass for an answer: a 200 m line at rest, opened wide, read 0.67 kg/s, its cap, for 0.25. The law flow then closes to 1e-4 of the flow scale.
     */
    private static final double PAST_CAP=1e-3;
    /** Newton iterations of one solve: the rounds start close, and one that needs more starts again on a stiffer spring ({@link Rows#stand}). */
    private static final int ITERATIONS=60;
    /** How often the fittings' spring is relaxed at most: a fitting stores nothing, so the spring is only the way to the answer. With 40 some networks had not settled. */
    private static final int RELAXATIONS=80;
    /** How often the step is stated again at most. More rounds let a pair of lines that alternates come to rest on a false answer (job U-500-2752_4514, round 14 of 20). */
    static final int ROUNDS=8;
    /** The rounds stand where no flow moves by more than this share of the largest and no vessel's pressure by more than this share of itself, two rounds in a row:
     * where a pair of lines alternates, one round can come under the bound by chance. */
    static final double STANDS=1e-2;
    /** Rounds that no longer come closer are given up: the least move of the last so many is not under half the least before them. */
    private static final int PATIENCE=4;
    /** The past rounds the next round's flows are mixed from ({@link #mix}). */
    private static final int MIXED=5;
    /** The bookings after the first that settle what each stream leaves with ({@link ConservativeTransport#bookFromStart}): ten settled every fitting measured. */
    static final int BOOKINGS=12;

    private final PassiveStepSolver solver;private final FluidThermodynamics model;private final PassiveNetwork origin;private final double dt;private final Runnable checkpoint;
    /** The rows of the last round and what they answer. */
    private Rows rows;private Answer answer;
    /** The flows the next booking is made with, kg/s: the answer's, or the mix of the past rounds'. */
    private double[] booked;
    /** Per node, kg/s, what a full fitting gives of its stock at the answer; null before the first booking. */
    private double @Nullable [] gives;
    /** Per round, the flows it was booked with and how far the next answer moved from them; and the largest move, as a share. */
    private final List<double[][]> history=new ArrayList<>();private final List<Double> moves=new ArrayList<>();
    /** Why the rounds do not stand; null where they do. */
    private @Nullable String refusal;

    /** What the rows' answer says of the step. {@code law}: the flows before the velocity cap; {@code heads}: what a mover gives or a valve takes, Pa, NaN elsewhere;
     * {@code modes}: a valve's state, null elsewhere; {@code pressures}: the fittings', NaN for a vessel. */
    private record Answer(double[] flows,double[] law,double[] heads,FlowControl.Mode[] modes,double[] pressures) {}

    PressureFlowModel(PassiveStepSolver solver,FluidThermodynamics model,PassiveNetwork origin,double dt,Runnable checkpoint) {
        this.solver=solver;this.model=model;this.origin=origin;this.dt=dt;this.checkpoint=checkpoint;
    }
    /** The answer on the fluid the step starts with, from {@code carried}, the flows of the step before (null: from rest). Whether there is one. */
    boolean start(List<FlowControl.Mode> modes,double @Nullable [] carried) {
        var r=new Rows(origin,modes,carried);
        if(carried!=null&&carried.length==r.edges)for(int e=0;e<r.edges;e++)r.q[e]=r.closed[e]?0:Math.min(r.high[e],Math.max(r.low[e],carried[e]));
        if(!r.stand())return false;
        rows=r;answer=r.answer();booked=answer.flows;return true;
    }
    /** The flows of the next booking, kg/s: they close to the rows' tolerance, and a booking takes them balanced ({@link #balanced}). */
    double[] flows(){return booked.clone();}
    /** Per node, kg/s, what a full fitting gives of its stock with those flows; null: nothing. */
    double @Nullable [] gives(){return gives;}
    /** Per node, the pressure, Pa, the step ends each fitting at; NaN for a vessel. */
    double[] pressures(){return answer.pressures;}
    /** Why the rounds do not stand; null where they do. */
    @Nullable String refusal(){return refusal;}

    /**
     * Gives the valves of a pass their states at the answer, and opens what the start pressures had shut and the answer runs: the rows need no such guess, their
     * bounds are the devices. A valve the pass holds shut and the answer passes nothing through stays as it is.
     */
    void state(List<FlowControl.Mode> modes,boolean[] boundaryClosed) {
        double none=1e-6*rows.scale();
        for(int e=0;e<rows.edges;e++) {
            boolean still=Math.abs(answer.flows[e])<=none;
            if(!still)boundaryClosed[e]=false;
            // A mover only the start pressures had shut is on its law, whether it lifts anything through or stands dead-headed: its rise is a bound of the rows.
            if(modes.get(e)==FlowControl.Mode.CLOSED&&!rows.closed[e]&&!boundaryClosed[e]&&origin.pipes().get(e).control() instanceof FlowControl.Mover)modes.set(e,FlowControl.Mode.MOVER_LAW);
            var own=answer.modes[e];
            if(own==null||own==modes.get(e)||boundaryClosed[e]||modes.get(e)==FlowControl.Mode.VALVE_CONFLICT||solver.constants.standing.get(e)||!Double.isNaN(solver.constants.heldOpenings[e]))continue;
            if(modes.get(e)==FlowControl.Mode.CLOSED&&still)continue;
            modes.set(e,own);
        }
    }
    /**
     * Gives the movers of an accepted step the modes the exact step gives them for the same end, read from what bounds them at the answer: the exact step's come from its
     * passes and, for a pump bound by gas, from a failed iterate ({@link DeviceModes#nextMode}, {@link DeviceModes#cavitates}), which this step has not. One that passes
     * nothing is shut where its line asks for more than it lifts there ({@link Rows#opposed}), and on its law where the line is shut and holds its head. One whose
     * suction limit takes of its rise while it runs is on that limit; any other is on its law.
     */
    void movers(List<FlowControl.Mode> modes) {
        for(int e=0;e<rows.edges;e++) {
            var mode=modes.get(e);if(!(origin.pipes().get(e).control() instanceof FlowControl.Mover)||mode==FlowControl.Mode.CLOSED||mode==FlowControl.Mode.INLET_WRONG_PHASE)continue;
            modes.set(e,answer.flows[e]==0?rows.opposed(e)?FlowControl.Mode.CLOSED:FlowControl.Mode.MOVER_LAW:rows.cut(e)?FlowControl.Mode.PUMP_SUCTION_LIMIT:FlowControl.Mode.MOVER_LAW);
        }
    }
    /** {@code equations}' start point with the answer's law flows and heads in place of its own: the point the booking reads its draws, heats and works at. */
    double[] point(StepEquations equations,List<FlowControl.Mode> modes,boolean[] boundaryClosed) {
        double[] x=equations.initial();
        for(int e=0;e<rows.edges;e++) {
            boolean shut=boundaryClosed[e]||modes.get(e)==FlowControl.Mode.CLOSED||modes.get(e)==FlowControl.Mode.INLET_WRONG_PHASE;
            x[equations.edgeOffset+e]=shut?0:answer.law[e];
            if(equations.controlOffsets[e]>=0&&!Double.isNaN(answer.heads[e]))x[equations.controlOffsets[e]]=shut?0:answer.heads[e]/1e5;
        }
        return x;
    }

    /**
     * States the step again on {@code projection}, the end it was booked to with {@code flows}: each line's fluid, column and level, the pumps' limits and the full
     * fittings' stock ({@code emptying}) are those of that end. A vessel's row then stands on the booking, rho_v (p - p_booked) / (K dt) = what enters now less what
     * was booked to enter: K is only the slope between two bookings, so heat, evaporation and mixing need no law here. Whether another booking is due; where none is,
     * {@link #refusal} says whether the rounds stand. {@code restated}: the pass's own statement changed (a full fitting, a heat side's donor), so this answer cannot
     * stand and is no measure of how close the rounds are.
     */
    boolean again(ConservativeTransport.Projection projection,double[] flows,int round,ConservativeTransport.Emptying @Nullable [] emptying,boolean restated) {
        checkpoint.run();SolverDiagnostics.count(SolverDiagnostics.modelRounds);
        var s=rows;refusal=null;var states=projection.states();var nodes=new ArrayList<PassiveNetwork.Reservoir>(states.size());
        for(int i=0;i<states.size();i++) {
            var node=origin.reservoirs().get(i);
            nodes.add(node.fixed()?node:new PassiveNetwork.Reservoir(node.id(),node.elevation(),states.get(i),node.kind(),projection.inventories().get(i)));
        }
        boolean off=restated;
        for(int j=0;j<s.n;j++)if(s.vessel[j]&&Math.abs(states.get(s.nodeOf[j]).pressure()-s.p[j])>Math.max(100,1e-3*s.p[j]))off=true;
        var t=new Rows(new PassiveNetwork(nodes,origin.pipes(),origin.scheduledTransfers()),s.net.modes,flows);
        var gave=gives;gives=new double[states.size()];double unbooked=0;
        for(int j=0;j<t.n;j++){int old=s.index[t.nodeOf[j]];if(!t.vessel[j]&&old>=0)t.p[j]=s.p[old];}
        for(int e=0;e<t.edges;e++) {
            if(t.closed[e])continue;
            t.q[e]=Math.min(t.high[e],Math.max(t.low[e],s.q[e]));t.moved[e]=flows[e];
            if(t.a[e]>=0&&t.vessel[t.a[e]])t.taken[t.a[e]]-=t.weight(e,0)*flows[e];
            if(t.b[e]>=0&&t.vessel[t.b[e]])t.taken[t.b[e]]+=t.weight(e,1)*flows[e];
        }
        // A fitting that a lighter fluid fills gives what its volume no longer takes ({@link PhaseActiveSet#full}), as last booked.
        if(emptying!=null)for(int j=0;j<t.n;j++) {
            int i=t.nodeOf[j];var full=emptying[i];if(t.vessel[j]||full==null||full.stands())continue;double arrives=0;
            for(int e=0;e<t.edges;e++)if(t.b[e]==j&&flows[e]>0||t.a[e]==j&&flows[e]<0)arrives+=Math.abs(flows[e]);
            double now=full.passes(states.get(i),arrives);unbooked=Math.max(unbooked,Math.abs(now-(gave==null?0:gave[i])));
            if(!(full.volume()>0)||full.taken()<Double.POSITIVE_INFINITY){t.held[j]=-now*dt;continue;}
            t.stock[j]=full.stock();t.held[j]=full.ends(arrives)*states.get(i).mass()/states.get(i).volume();
        }
        if(!t.stand()){refusal="no answer on the fluid the step ends with";return false;}
        for(int j=0;j<t.n;j++)if(!t.vessel[j])gives[t.nodeOf[j]]=t.given(j,t.p[j]);
        var told=t.answer();double big=0,moved=0,most=0;double[] move=new double[t.edges];
        for(int e=0;e<t.edges;e++){big=Math.max(big,Math.abs(flows[e]));move[e]=told.flows[e]-flows[e];moved=Math.max(moved,Math.abs(move[e]));}
        for(int j=0;j<t.n;j++)if(t.vessel[j])most=Math.max(most,Math.abs(t.p[j]-t.built[j])/t.built[j]);
        // The booking passes on what a full fitting's stock is over its own end density: the flows stand only where they were solved with that amount, or a vessel
        // is booked more than its lines are said to bring.
        double bound=STANDS*Math.max(big,1e-3*t.net.scale);t.near=unbooked<=bound&&moved<=bound&&most<=STANDS;boolean due=off||!t.near||!s.near;
        history.add(new double[][]{flows.clone(),move});while(history.size()>MIXED+1)history.removeFirst();
        if(restated){history.clear();history.add(new double[][]{flows.clone(),move});moves.clear();}
        double[] next=mix(history);if(next==null)next=told.flows;else for(int e=0;e<t.edges;e++)next[e]=t.closed[e]?0:Math.min(t.high[e],Math.max(t.low[e],next[e]));
        if(!due){if(t.unsettled)refusal="its fittings' pressures did not settle";return false;}
        if(round>=ROUNDS){refusal="too many rounds";return false;}
        moves.add(Math.max(Math.max(moved,unbooked)/Math.max(big,1e-9),most));
        if(!closer()){refusal="they came no closer";return false;}
        rows=t;answer=told;booked=next;return true;
    }
    private boolean closer() {
        int m=moves.size();if(m<=2*PATIENCE-2)return true;double late=Double.POSITIVE_INFINITY,early=late;
        for(int k=0;k<m;k++)if(k>=m-PATIENCE)late=Math.min(late,moves.get(k));else early=Math.min(early,moves.get(k));
        return late<=.5*early;
    }
    /**
     * Anderson's step on the flows: a line's fluid follows the flows and the flows the fluid, and in a loop of light drives the plain round passes over the point where
     * they agree. The combination of the past rounds whose moves together are least, sum w_k (x_k + m_k) with sum w_k = 1; a mix of balanced flows is balanced. Null
     * with one round, or where no combination is sound.
     */
    private static double @Nullable [] mix(List<double[][]> rounds) {
        int k=rounds.size()-1;if(k<1)return null;
        var last=rounds.get(k);int n=last[0].length;double[][] a=new double[k][k];double[] b=new double[k];double trace=0;
        for(int i=0;i<k;i++) {
            var mi=rounds.get(i)[1];
            for(int j=0;j<k;j++){var mj=rounds.get(j)[1];for(int e=0;e<n;e++)a[i][j]+=(last[1][e]-mi[e])*(last[1][e]-mj[e]);}
            for(int e=0;e<n;e++)b[i]+=(last[1][e]-mi[e])*last[1][e];
            trace+=a[i][i];
        }
        if(!(trace>0))return null;
        int[] columns=new int[k+1],at=new int[k*k];double[] values=new double[k*k];
        for(int c=0;c<k;c++){columns[c+1]=(c+1)*k;for(int r=0;r<k;r++){at[c*k+r]=r;values[c*k+r]=a[r][c]+(r==c?1e-8*trace:0);}}
        double[] w=solved(new SparseMatrix(k,columns,at,values),b);if(w==null)return null;
        double[] x=new double[n];for(int e=0;e<n;e++)x[e]=last[0][e]+last[1][e];
        for(int i=0;i<k;i++) {
            if(!(Math.abs(w[i])<1e3))return null;
            var old=rounds.get(i);for(int e=0;e<n;e++)x[e]-=w[i]*(last[0][e]+last[1][e]-old[0][e]-old[1][e]);
        }
        return x;
    }
    /** The solution, or null where the matrix is singular to working precision. */
    private static double @Nullable [] solved(SparseMatrix matrix,double[] right) {
        try{return SparseLuSolver.solve(matrix,right);}
        catch(SparseLuSolver.SolveFailure|IllegalArgumentException none){return null;}
    }
    /**
     * {@code flows} with every fitting passing exactly what it receives and what it gives of its stock ({@code given}, per node, kg/s; null: nothing), as the booking
     * of a fitting asks: the rows close to a tolerance, and the engine reads the velocity cap on its own densities. The least change, each connection moved in
     * proportion to its flow, so none turns round or starts.
     */
    static double[] balanced(PassiveNetwork graph,double[] flows,double @Nullable [] given) {
        int nodes=graph.reservoirs().size(),edges=flows.length,n=0;int[] at=new int[nodes];Arrays.fill(at,-1);
        for(int i=0;i<nodes;i++)if(graph.reservoirs().get(i).junction())at[i]=n++;
        if(n==0)return flows;
        int[] a=new int[edges],b=new int[edges];
        for(int e=0;e<edges;e++){var pipe=graph.pipes().get(e);a[e]=flows[e]==0?-1:at[pipe.first()];b[e]=flows[e]==0?-1:at[pipe.second()];}
        var pattern=new Pattern(n,a,b);double[] values=new double[pattern.rows.length],gap=new double[n];double scale=0,worst=0;
        for(int e=0;e<edges;e++) {
            double q=flows[e],w=Math.abs(q);if(q==0)continue;scale=Math.max(scale,w);
            if(a[e]>=0){gap[a[e]]-=q;values[pattern.diagonal[a[e]]]+=w;}
            if(b[e]>=0){gap[b[e]]+=q;values[pattern.diagonal[b[e]]]+=w;}
            if(a[e]>=0&&b[e]>=0){values[pattern.across[e]]-=w;values[pattern.back[e]]-=w;}
        }
        if(given!=null)for(int i=0;i<nodes;i++)if(at[i]>=0)gap[at[i]]+=given[i];
        for(int j=0;j<n;j++){worst=Math.max(worst,Math.abs(gap[j]));values[pattern.diagonal[j]]+=1e-12*Math.max(scale,1e-300);}
        if(!(worst>0))return flows;
        double[] shift=solved(pattern.matrix(values),gap);if(shift==null)return flows;
        double[] out=flows.clone();
        // A connection from a to b gains |q| (shift_a - shift_b): a fitting that receives too much sends more on and takes less.
        for(int e=0;e<edges;e++)if(flows[e]!=0)out[e]=flows[e]+Math.abs(flows[e])*((a[e]>=0?shift[a[e]]:0)-(b[e]>=0?shift[b[e]]:0));
        return out;
    }
    /** The places of a matrix whose unknowns are coupled by the connections {@code a[e]} to {@code b[e]} (-1: none): the diagonal, and per connection (a, b) and (b, a). */
    private static final class Pattern {
        final int[] columns,rows,diagonal,across,back;
        Pattern(int n,int[] a,int[] b) {
            var entries=new ArrayList<TreeSet<Integer>>(n);for(int j=0;j<n;j++)entries.add(new TreeSet<>(List.of(j)));
            for(int e=0;e<a.length;e++)if(a[e]>=0&&b[e]>=0){entries.get(b[e]).add(a[e]);entries.get(a[e]).add(b[e]);}
            columns=new int[n+1];for(int j=0;j<n;j++)columns[j+1]=columns[j]+entries.get(j).size();
            rows=new int[columns[n]];for(int j=0;j<n;j++){int k=columns[j];for(int r:entries.get(j))rows[k++]=r;}
            diagonal=new int[n];for(int j=0;j<n;j++)diagonal[j]=place(j,j);
            across=new int[a.length];back=new int[a.length];
            for(int e=0;e<a.length;e++)if(a[e]>=0&&b[e]>=0){across[e]=place(a[e],b[e]);back[e]=place(b[e],a[e]);}
        }
        private int place(int row,int column){return Arrays.binarySearch(rows,columns[column],columns[column+1],row);}
        SparseMatrix matrix(double[] values){return SparseMatrix.adopting(columns.length-1,columns,rows,values);}
    }

    /** The step's rows on one fluid a line, that of {@code graph}'s states, and the point that solves them ({@link #p}, {@link #q}). */
    private final class Rows {
        final PassiveNetwork graph;final BalanceStart.BalanceNet net;
        /** Connections; unknown pressures, the fittings' first and then the answering vessels'. */
        final int edges,n;
        /** Per node its unknown (-1: a pressure that stands), per unknown its node; per connection the unknowns at its ends. */
        final int[] index,nodeOf,a,b;
        /** Per connection: 0 no bound of its own, 1 a flow valve, 2 a pressure valve; its set; its rise in height; its flow's bounds; its pump's suction limit, NaN for none. */
        private final int[] kind;private final double[] set,dz,floor;final double[] low,high;final boolean[] closed;
        final boolean[] vessel;
        /** Per unknown: kg it takes in per Pa; the pressure its fluid is stated at; the one a vessel's row stands on. */
        private final double[] capacity,anchor;final double[] built;
        /** Per unknown, a full fitting's stock, kg, and what its volume holds at the stated density; or, with no stock, less the kg it gives whatever its pressure. */
        final double[] stock,held;
        /** Per vessel, kg/s, what left it less what entered as last booked: its row stands on that. */
        final double[] taken;
        /** What a connection's flow counts for in the row of a vessel at its first and second end, per direction; null where both ends are 1. {@code gasShare}: the gas's share of its stream's volume. */
        private final double[][] weight,gasShare;
        /** The point: pressures, Pa, and law flows, kg/s. */
        final double[] p,q;
        /** One evaluation: what drives a connection less what it loses, Pa; its loss's slope; the flow the velocity cap lets through and its slope; the row's rise with
         * each end pressure; the flow the row asks, on its bounds; whether it stands on one (1 the upper, -1 the lower, 2 shut). */
        private final double[] row,slope,movedSlope,inlet,outlet,target,drive,loss,rise;final double[] moved;private final int[] bound;
        /** The table density each flashing fitting's data stand at ({@link BalanceStart.Table}), NaN before it is read. */
        private final double[] tabled;
        private final Pattern pattern;private SparseLuSolver.@Nullable Ordering ordering;private int @Nullable [][] incident;
        /** The fittings that stand on the least pressure and still give: their line no longer stands full, and what leaves is their own content. */
        private boolean[] floored;
        /** Whether the fittings' pressures still moved when the relaxation ended: the answer then holds what the spring took in, which a fitting does not. */
        boolean unsettled;
        /** Whether this answer moved from the flows and pressures it was stated on by less than the bound. */
        boolean near;private final double tolerance;private int newtons;

        /** {@code flows}: the step's as last known, by which a line's column is read and a pump's suction limit with the head it asks at that flow; null: none. */
        Rows(PassiveNetwork graph,List<FlowControl.Mode> modes,double @Nullable [] flows) {
            this.graph=graph;edges=graph.pipes().size();int nodes=graph.reservoirs().size();boolean known=flows!=null&&flows.length==edges;
            var open=new ArrayList<>(modes);closed=new boolean[edges];kind=new int[edges];set=new double[edges];Arrays.fill(set,Double.NaN);
            for(int e=0;e<edges;e++) {
                var pipe=graph.pipes().get(e);var mode=modes.get(e);
                if(pipe.effectiveBlockedDirections()==3||mode==FlowControl.Mode.INLET_WRONG_PHASE){closed[e]=true;continue;}
                if(pipe.control() instanceof FlowControl.Mover){if(mode==FlowControl.Mode.CLOSED)closed[e]=true;else open.set(e,FlowControl.Mode.MOVER_LAW);}
                else if(pipe.control() instanceof FlowControl.Valve valve&&!valve.bare()&&!(valve instanceof FlowControl.Turbine)){open.set(e,FlowControl.Mode.VALVE_OPEN);kind[e]=valve.pressureControl()?2:1;}
            }
            net=solver.balance.new BalanceNet(graph,graph,open,closed,checkpoint,solver.constants.heldOpenings);
            dz=new double[edges];low=new double[edges];high=new double[edges];floor=new double[edges];Arrays.fill(floor,Double.NaN);
            for(int e=0;e<edges;e++) {
                var pipe=graph.pipes().get(e);dz[e]=graph.reservoirs().get(pipe.second()).elevation()-graph.reservoirs().get(pipe.first()).elevation();
                if(closed[e]||!Double.isNaN(net.fixedOpenings[e])&&net.fixedOpenings[e]==0){closed[e]=true;continue;}
                low[e]=net.allowed[e][1]&&!net.mover[e]?Double.NEGATIVE_INFINITY:0;high[e]=net.allowed[e][0]?Double.POSITIVE_INFINITY:0;
                // One fluid a line for the step, whichever way the trial then flows: the engine's own rule at a step's start.
                if(!net.mover[e]&&dz[e]!=0) {
                    double first=net.column[e][0],second=net.column[e][1];
                    if(!PassiveStepSolver.donates(graph,pipe,pipe.first()))first=second;else if(!PassiveStepSolver.donates(graph,pipe,pipe.second()))second=first;
                    double difference=net.endP[e][0]-net.endP[e][1];
                    double c=PassiveStepSolver.columnFromFirst(first,second,difference,dz[e],known?flows[e]>=0:difference>=0)?first:second;net.column[e][0]=c;net.column[e][1]=c;
                }
                if(net.mover[e]) {
                    double limit=solver.suctions.suctionLimitPressure(origin,e,known?solver.suctions.breakdown(origin,e,Math.max(0,flows[e])/net.rho[e][0]):0);
                    if(limit<Double.POSITIVE_INFINITY&&limit>0)floor[e]=limit;
                }
                if(kind[e]==0)continue;
                var valve=(FlowControl.Valve)pipe.control();set[e]=kind[e]==2?valve.targetPressure():solver.lines.target(e,valve,net.rho[e][0]);
                if(Double.isNaN(set[e])){kind[e]=0;continue;}
                if(kind[e]==1){if(set[e]<=0){closed[e]=true;continue;}high[e]=Math.min(high[e],unsaturated(Math.min(set[e],.999999*net.cap[e][0]),net.cap[e][0]));}
            }
            index=new int[nodes];Arrays.fill(index,-1);int count=0;
            for(int i=0;i<nodes;i++)if(graph.reservoirs().get(i).junction())index[i]=count++;
            int fittings=count;
            for(int i=0;i<nodes;i++)if(answers(graph.reservoirs().get(i)))index[i]=count++;
            n=count;nodeOf=new int[n];for(int i=0;i<nodes;i++)if(index[i]>=0)nodeOf[index[i]]=i;
            a=new int[edges];b=new int[edges];for(int e=0;e<edges;e++){var pipe=graph.pipes().get(e);a[e]=index[pipe.first()];b[e]=index[pipe.second()];}
            capacity=new double[n];built=new double[n];anchor=new double[n];stock=new double[n];held=new double[n];taken=new double[n];vessel=new boolean[n];
            tabled=new double[n];Arrays.fill(tabled,Double.NaN);weight=new double[edges][];gasShare=new double[edges][];floored=new boolean[n];
            for(int j=0;j<n;j++) {
                var node=graph.reservoirs().get(nodeOf[j]);var s=node.state();built[j]=anchor[j]=s.pressure();
                if(j>=fittings){vessel[j]=true;vessel(j);continue;}
                double mass=PassiveNetwork.bufferMass(node,model),share=s.volume()>0?Math.min(1,Math.max(0,s.vaporVolume()/s.volume())):1;
                // The spring, by volume: the gas part gives m/P, the liquid part m/K. A two-phase fitting's gas is taken at a tenth of its share of the mass at least.
                double gas=share>=1?mass:share<=0?0:Math.max(.1*share*mass,1e-6*mass);
                capacity[j]=Math.max(gas/Math.max(s.pressure(),1)+(mass-gas)/LIQUID_MODULUS,1e-12);
            }
            row=new double[edges];slope=new double[edges];moved=new double[edges];movedSlope=new double[edges];inlet=new double[edges];outlet=new double[edges];
            target=new double[edges];drive=new double[edges];loss=new double[edges];rise=new double[edges];bound=new int[edges];
            pattern=new Pattern(n,open(a),open(b));p=built.clone();q=new double[edges];tolerance=TOLERANCE*scale();
        }
        double scale(){return Math.max(net.scale,1e-9);}
        private int[] open(int[] ends){int[] out=ends.clone();for(int e=0;e<edges;e++)if(closed[e])out[e]=-1;return out;}
        /** Whether a node's pressure answers what enters it over the step: a vessel with a wall its content presses on. One open to the air, a slack bag and an empty
         * one stand at the ambient. */
        private static boolean answers(PassiveNetwork.Reservoir node) {
            if(node.kind()!=PassiveNetwork.NodeKind.RESERVOIR||node.inventory().open()||node.empty()||!FluidThermodynamics.holdsFluid(node.state())||!(node.state().mass()>0))return false;
            return PhaseLayout.taut(node.state(),node.inventory().wallCapacity());
        }
        /**
         * The row of vessel {@code j}. K = dP/dV is its fluid's own: the gas gives V_gas / P to a pascal, the liquid V_liquid / modulus. What a connection brings takes
         * the volume it has at the vessel's pressure: the gas in it P_donor / P_vessel times its volume at the donor (a compressor's gas is read at its suction), the
         * liquid its own.
         */
        private void vessel(int j) {
            int node=nodeOf[j];var s=graph.reservoirs().get(node).state();double gas=Math.min(s.volume(),Math.max(0,s.vaporVolume())),rho=s.mass()/s.volume();
            capacity[j]=rho*(gas/Math.max(s.pressure(),1)+(s.volume()-gas)/LIQUID_MODULUS);
            for(int e=0;e<edges;e++) {
                if(closed[e]||a[e]!=j&&b[e]!=j)continue;
                if(weight[e]==null){weight[e]=new double[]{1,1,1,1};gasShare[e]=new double[2];}
                var pipe=graph.pipes().get(e);
                for(int way=0;way<2;way++) {
                    int donor=way==0?pipe.first():pipe.second();var d=graph.reservoirs().get(donor).state();double share=gasShare(d,net.rho[e][way]);gasShare[e][way]=share;
                    double ratio=donor==node?1:Math.max(d.pressure(),1)/Math.max(s.pressure(),1);
                    weight[e][(a[e]==j?0:2)+way]=rho/net.rho[e][way]*(share*ratio+1-share);
                }
            }
        }
        /** The gas's share of the volume of a stream of {@code rho} kg/m3 drawn from {@code s}. */
        private double gasShare(FluidThermodynamics.State s,double rho) {
            if(!(s.vaporVolume()>0))return 0;double liquid=s.volume()-s.vaporVolume();if(!(liquid>0))return 1;
            double gas=model.vaporDensity(s),dense=(s.mass()-gas*s.vaporVolume())/liquid;return dense>gas?Math.min(1,Math.max(0,(dense-rho)/(dense-gas))):0;
        }
        /** What connection {@code e}'s present flow counts for in the row of the unknown at its end {@code side}: 1 at a fitting. */
        double weight(int e,int side){return weight[e]==null?1:weight[e][2*side+(moved[e]<0||moved[e]==0&&drive[e]<0?1:0)];}
        private double end(int e,int side,double[] p){int j=side==0?a[e]:b[e];return j<0?net.endP[e][side]:vessel[j]?net.endP[e][side]+(p[j]-built[j]):p[j];}
        /**
         * What fitting {@code j} gives of its stock at pressure {@code at}, kg/s: a full one its stock less what its volume holds of the fluid it ends with, whose
         * density follows the pressure. The row must carry that: lagged, the flow it gives raises the pressure, at which it gives nothing, and the rounds never meet.
         */
        double given(int j,double at) {
            if(held[j]==0)return 0;
            return stock[j]==0?-held[j]/dt:Math.max(0,stock[j]-held[j]*density(-1,0,nodeOf[j],at))/dt;
        }
        /** The density of what connection {@code e} draws from {@code node} in direction {@code way}, at pressure {@code at} over the one its data stand at. */
        private double density(int e,int way,int node,double at) {
            int j=index[node];if(j<0)return 1;
            if(vessel[j])return e<0||gasShare[e]==null||!(gasShare[e][way]>.999)?1:Math.max(at,1)/Math.max(net.endP[e][way],1);
            if(net.gas[node])return at/net.reference[node];
            // A fitting that flashes reads the engine's own table of its density along the pressure.
            var table=net.tables[node];if(table==null||!table.reads(model,at,checkpoint))return 1;
            if(Double.isNaN(tabled[j])){var s=graph.reservoirs().get(node).state();tabled[j]=table.reads(model,built[j],checkpoint)?table.density(built[j]):s.mass()/s.volume();}
            return table.density(at)/tabled[j];
        }
        private double band(int e){return Math.max(BAND*set[e],LEAST_BAND);}
        private double opening(int e,double pa){return kind[e]!=2?1:Math.min(1,Math.max(SHUT,(pa-set[e])/band(e)));}
        /** Connection {@code e}'s row at flow {@code flow} and pressures {@code p}, with its rise with each end pressure by difference: a compressor's rise and a gas
         * line's density follow the inlet, which 1 and -1 leave out (91 solves of 13,600 without an answer became 1). */
        private void edge(int e,double flow,double[] p) {
            double pa=end(e,0,p),pb=end(e,1,p),ha=Math.max(1,1e-6*pa),hb=Math.max(1,1e-6*pb);
            SolveWork.law(3);
            core(e,flow,pa+ha,pb);double atA=row[e];core(e,flow,pa,pb+hb);double atB=row[e];core(e,flow,pa,pb);
            inlet[e]=Math.max((atA-row[e])/ha,1e-9);outlet[e]=Math.min((atB-row[e])/hb,-1e-9);
        }
        private void core(int e,double flow,double pa,double pb) {
            var pipe=graph.pipes().get(e);int way=flow>0||flow==0&&pa-pb-net.column[e][0]*GRAVITY*dz[e]>=0?0:1;
            double k=density(e,way,way==0?pipe.first():pipe.second(),way==0?pa:pb),rho=net.rho[e][way]*k,cap=net.cap[e][way]*k,column=net.column[e][way]*k;
            double magnitude=Math.abs(flow),sign=way==0?1:-1,lost,lostSlope;
            if(net.filterR[e][way]>0){lost=net.filterR[e][way]*magnitude;lostSlope=net.filterR[e][way];}
            else {
                var l=pipe.loss(magnitude,rho,net.mu[e][way]);double area=boreArea(pipe),opened=net.fixedOpenings[e],restriction=Double.isNaN(opened)?0:.5/(rho*area*area)*(1/(opened*opened)-1);
                lost=l.pressureDrop()+restriction*magnitude*magnitude;lostSlope=l.massFlowDerivative()+2*restriction*magnitude;
            }
            double through=cap>0?saturated(magnitude,cap):0,throughSlope=cap>0?saturationSlope(magnitude,cap):0,up=0,upSlope=0;
            if(net.mover[e]) {
                double suction=net.rho[e][0]*density(e,0,pipe.first(),pa);
                if(net.onLaw[e]){up=solver.lawRise(graph,e,through/suction,suction,pa);upSlope=solver.lawRiseSlope(graph,e,through/suction,suction,pa)*throughSlope/suction;}
                else up=solver.riseLimit(graph,e,suction,pa);
            }
            if(!Double.isNaN(floor[e])){double head=Math.min(1,Math.max(0,(pa-floor[e])/Math.max(FADE*floor[e],LEAST_FADE)));up*=head;upSlope*=head;}
            double o=opening(e,pa);
            drive[e]=pa-pb-column*GRAVITY*dz[e];loss[e]=sign*lost;rise[e]=up;row[e]=drive[e]+up-sign*lost/(o*o);
            slope[e]=Math.max(lostSlope/(o*o)-upSlope,1e-9);moved[e]=sign*through;movedSlope[e]=throughSlope;
        }
        /** The flow each connection's own row asks at {@code p}, on its bounds ({@link #target}). */
        private void evaluate(double[] p,double[] q) {
            for(int e=0;e<edges;e++) {
                if(closed[e]){bound[e]=2;target[e]=0;moved[e]=0;continue;}
                edge(e,q[e],p);double asked=q[e]+row[e]/slope[e];
                bound[e]=asked>=high[e]?1:asked<=low[e]?-1:0;target[e]=bound[e]==1?high[e]:bound[e]==-1?low[e]:asked;
            }
        }
        /** The row of unknown {@code j} at {@code at} but for what its connections carry: a fitting's spring from {@code from} over {@code pseudo} s, a vessel's own over the step. */
        private double own(int j,double at,double[] from,double pseudo) {
            return vessel[j]?capacity[j]*(at-anchor[j])/dt+taken[j]:capacity[j]*(at-from[j])/pseudo-given(j,at);
        }
        /** The unknowns' rows into {@code f}; the largest of them and of the connections' distances from the flows they ask, kg/s. */
        private double residual(double[] p,double[] q,double[] from,double pseudo,double[] f) {
            evaluate(p,q);double worst=0;
            for(int j=0;j<n;j++)f[j]=own(j,p[j],from,pseudo);
            for(int e=0;e<edges;e++) {
                if(closed[e])continue;
                if(a[e]>=0)f[a[e]]+=weight(e,0)*moved[e];
                if(b[e]>=0)f[b[e]]-=weight(e,1)*moved[e];
                worst=Math.max(worst,Math.abs(off(e,q)));
            }
            for(int j=0;j<n;j++){floored[j]=!vessel[j]&&p[j]<=1.000001&&f[j]>0;if(floored[j])f[j]=0;worst=Math.max(worst,Math.abs(f[j]));}
            return worst;
        }
        /** How far connection {@code e} is from the flow its row asks, kg/s. */
        private double off(int e,double[] q){return (q[e]-target[e])*Math.max(movedSlope[e],PAST_CAP);}
        private double square(double[] q,double[] f) {
            double sum=0;for(double v:f)sum+=v*v;
            for(int e=0;e<edges;e++)if(!closed[e]){double d=off(e,q);sum+=d*d;}
            return sum;
        }
        /** Solves the rows with the fittings' springs from {@code from} over {@code pseudo} s, {@link #p} and {@link #q} in place; whether they closed. */
        private boolean solve(double[] from,double pseudo) {
            double[] f=new double[n],trialP=new double[n],trialQ=new double[edges],trialF=new double[n],dq=new double[edges];
            double worst=residual(p,q,from,pseudo,f),merit=square(q,f);int stalls=0;
            for(int iteration=0;iteration<ITERATIONS;iteration++) {
                if(worst<=tolerance)return true;
                checkpoint.run();newtons++;SolverDiagnostics.count(SolverDiagnostics.modelIterations);
                double[] dp=n==0?new double[0]:direction(f,pseudo);if(dp==null)return false;
                for(int e=0;e<edges;e++)dq[e]=closed[e]?0:bound[e]!=0?target[e]-q[e]:(inlet[e]*(a[e]>=0?dp[a[e]]:0)+outlet[e]*(b[e]>=0?dp[b[e]]:0)+row[e])/slope[e];
                double alpha=1;boolean accepted=false;
                for(int back=0;back<30;back++,alpha*=.5) {
                    for(int j=0;j<n;j++)trialP[j]=Math.max(1,p[j]+alpha*dp[j]);
                    for(int e=0;e<edges;e++)trialQ[e]=closed[e]?0:Math.min(high[e],Math.max(low[e],q[e]+alpha*dq[e]));
                    double w=residual(trialP,trialQ,from,pseudo,trialF),m=square(trialQ,trialF);
                    if(!(m<merit*(1-1e-4*alpha)||w<=tolerance))continue;
                    System.arraycopy(trialP,0,p,0,n);System.arraycopy(trialQ,0,q,0,edges);System.arraycopy(trialF,0,f,0,n);worst=w;merit=m;accepted=true;break;
                }
                if(accepted&&alpha>=1e-3)continue;
                // No decrease along the linear step, a kink it straddles. Every row is monotone (a flow rises with its inlet pressure and falls with its outlet's), so
                // the sweeps always go toward the one answer.
                stalls++;for(int k=0;k<(stalls>3?6:2);k++)sweep(from,pseudo);
                worst=residual(p,q,from,pseudo,f);merit=square(q,f);
            }
            return worst<=tolerance;
        }
        /** The pressures' step with each free connection's flow eliminated, dq = (inlet dPa + outlet dPb + row) / slope; one on a bound goes to its bound. Null: singular. */
        private double @Nullable [] direction(double[] f,double pseudo) {
            double[] values=new double[pattern.rows.length],right=new double[n];
            for(int j=0;j<n;j++) {
                double own=capacity[j]/(vessel[j]?dt:pseudo);
                if(stock[j]>0){double h=Math.max(1,1e-6*p[j]);own+=Math.max(0,given(j,p[j])-given(j,p[j]+h))/h;}
                values[pattern.diagonal[j]]=own;right[j]=-f[j];
            }
            for(int e=0;e<edges;e++) {
                if(closed[e])continue;
                double fixed=bound[e]==0?row[e]/slope[e]:target[e]-q[e],g=bound[e]==0?movedSlope[e]/slope[e]:0;
                if(a[e]>=0){double w=weight(e,0);right[a[e]]-=w*movedSlope[e]*fixed;values[pattern.diagonal[a[e]]]+=w*g*inlet[e];if(b[e]>=0)values[pattern.across[e]]+=w*g*outlet[e];}
                if(b[e]>=0){double w=weight(e,1);right[b[e]]+=w*movedSlope[e]*fixed;values[pattern.diagonal[b[e]]]-=w*g*outlet[e];if(a[e]>=0)values[pattern.back[e]]-=w*g*inlet[e];}
            }
            for(int j=0;j<n;j++)if(floored[j])right[j]=0;
            for(int k=0;k<values.length;k++)if(floored[pattern.rows[k]])values[k]=0;
            for(int j=0;j<n;j++)if(floored[j])values[pattern.diagonal[j]]=1;
            try{var matrix=pattern.matrix(values);if(ordering==null)ordering=SparseLuSolver.prepareOrdering(matrix);return SparseLuSolver.factor(matrix,ordering).solve(right);}
            catch(SparseLuSolver.SolveFailure|IllegalArgumentException none){return null;}
        }
        /** The flow connection {@code e}'s own row asks at {@code p}, on its bounds: a bracketed scalar solve from {@code start}, which leaves its evaluation at that flow. */
        private double flowAt(int e,double[] p,double start) {
            double from=low[e],to=high[e];
            if(to<Double.POSITIVE_INFINITY){edge(e,to,p);if(row[e]>=0)return to;}
            if(from>Double.NEGATIVE_INFINITY){edge(e,from,p);if(row[e]<=0)return from;}
            double x=Math.min(to,Math.max(from,start));
            for(int it=0;it<200;it++) {
                edge(e,x,p);double r=row[e];
                if(r>0)from=x;else if(r<0)to=x;else return x;
                double next=x+r/slope[e];
                if(!(next>from&&next<to)||it>60)next=from==Double.NEGATIVE_INFINITY?to-Math.max(1,2*Math.abs(to)):to==Double.POSITIVE_INFINITY?from+Math.max(1,2*Math.abs(from)):.5*(from+to);
                double close=1e-13*Math.max(1e-6,Math.abs(x));boolean done=Math.abs(next-x)<=close||to-from<=close;
                x=next;if(done)break;
            }
            edge(e,x,p);return x;
        }
        /** The row of unknown {@code j} at pressure {@code x}, its connections at the flows their rows ask; the point is left there. */
        private double balance(int j,double x,double[] from,double pseudo) {
            checkpoint.run();p[j]=x;double f=own(j,x,from,pseudo);
            for(int e:incident[j]){q[e]=flowAt(e,p,q[e]);if(a[e]==j)f+=weight(e,0)*moved[e];if(b[e]==j)f-=weight(e,1)*moved[e];}
            return f;
        }
        /** One pass over the unknowns: each takes the pressure that balances it with the others held; a connection between two pressures that stand takes the flow its row asks. */
        private void sweep(double[] from,double pseudo) {
            if(incident==null) {
                var lists=new ArrayList<List<Integer>>(n);for(int j=0;j<n;j++)lists.add(new ArrayList<>());
                for(int e=0;e<edges;e++){if(closed[e])continue;if(a[e]>=0)lists.get(a[e]).add(e);if(b[e]>=0&&b[e]!=a[e])lists.get(b[e]).add(e);}
                incident=lists.stream().map(l->l.stream().mapToInt(Integer::intValue).toArray()).toArray(int[][]::new);
            }
            for(int e=0;e<edges;e++)if(!closed[e]&&a[e]<0&&b[e]<0)q[e]=flowAt(e,p,q[e]);
            for(int j=0;j<n;j++) {
                double x=p[j],fx=balance(j,x,from,pseudo);if(Math.abs(fx)<=.1*tolerance)continue;
                double lower=x,atLower=fx,upper=x,atUpper=fx,step=Math.max(100,1e-3*x);
                while(atLower>0&&lower>1){upper=lower;atUpper=atLower;lower=Math.max(1,lower-step);atLower=balance(j,lower,from,pseudo);step*=2;}
                if(atLower>0)continue;
                while(atUpper<0&&upper<1e10){lower=upper;atLower=atUpper;upper+=step;atUpper=balance(j,upper,from,pseudo);step*=2;}
                if(atUpper<0)continue;
                for(int it=0;it<80&&upper-lower>1e-9*Math.max(1,upper);it++) {
                    double middle=it%3==2||!(atUpper>atLower)?.5*(lower+upper):lower-atLower*(upper-lower)/(atUpper-atLower);if(!(middle>lower&&middle<upper))middle=.5*(lower+upper);
                    double at=balance(j,middle,from,pseudo);
                    if(at<0){lower=middle;atLower=at;}else{upper=middle;atUpper=at;}
                    if(Math.abs(at)<=.1*tolerance)break;
                }
                balance(j,Math.abs(atLower)<Math.abs(atUpper)?lower:upper,from,pseudo);
            }
        }
        /**
         * Solves the rows with the fittings' springs, then again from its own answer until the pressures stand, each round on a softer spring while the Newton follows
         * easily and on a stiffer one where it finds no answer; a vessel's row keeps the step. Whether there is an answer.
         */
        boolean stand() {
            double pace=1,last=0;int missed=0;double[] firstP=p.clone(),firstQ=q.clone();
            while(!solve(firstP,dt*pace)){if(pace<1e-5)return false;pace*=.03;System.arraycopy(firstP,0,p,0,n);System.arraycopy(firstQ,0,q,0,edges);}
            unsettled=true;
            for(int k=0;k<RELAXATIONS;k++) {
                checkpoint.run();double[] p0=p.clone(),q0=q.clone();int spent=newtons;
                if(!solve(p0,dt*pace)){System.arraycopy(p0,0,p,0,n);System.arraycopy(q0,0,q,0,edges);if(++missed<=6){pace*=.1;continue;}break;}
                double move=0;for(int j=0;j<n;j++)move=Math.max(move,Math.abs(p[j]-p0[j])/Math.max(p0[j],1));
                last=move/Math.min(1,pace);if(move<1e-7&&pace>=1){unsettled=false;break;}
                if(newtons-spent<=6)pace=Math.min(1e6,3*pace);
            }
            if(last>0&&last<1e-4)unsettled=false;
            return true;
        }
        /** Whether the suction of pump {@code e} has come down to where its limit takes of its rise; a compressor has no such limit. */
        boolean cut(int e){return !Double.isNaN(floor[e])&&end(e,0,p)-floor[e]<Math.max(FADE*floor[e],LEAST_FADE);}
        /** Whether the ends of mover {@code e} ask for more than it gives there, by more than the head the exact step's own modes resolve ({@link DeviceModes#shutoffBand}). */
        boolean opposed(int e){return drive[e]+rise[e]<-DeviceModes.shutoffBand(Math.max(end(e,0,p),end(e,1,p)),PassiveStepSolver.NEWTON_TOLERANCE);}
        /** What the point says of the step. */
        Answer answer() {
            evaluate(p,q);double[] flows=new double[edges],law=new double[edges],heads=new double[edges],pressures=new double[graph.reservoirs().size()];
            Arrays.fill(heads,Double.NaN);Arrays.fill(pressures,Double.NaN);var modes=new FlowControl.Mode[edges];
            for(int j=0;j<n;j++)if(!vessel[j])pressures[nodeOf[j]]=p[j];
            for(int e=0;e<edges;e++) {
                if(closed[e])continue;
                if(kind[e]==1)modes[e]=bound[e]==1?FlowControl.Mode.VALVE_REGULATING:FlowControl.Mode.VALVE_OPEN;
                if(kind[e]==2) {
                    double o=opening(e,end(e,0,p));
                    modes[e]=o<=SHUT||bound[e]==-1&&low[e]==0?FlowControl.Mode.CLOSED:o>=1?FlowControl.Mode.VALVE_OPEN:FlowControl.Mode.VALVE_REGULATING;
                }
                heads[e]=net.mover[e]?rise[e]:kind[e]!=0?drive[e]-loss[e]:Double.NaN;
                // A flow under what the rows close to is none, and a shut valve passes none.
                if(Math.abs(moved[e])<=tolerance||modes[e]==FlowControl.Mode.CLOSED)continue;
                flows[e]=moved[e];law[e]=q[e];
            }
            return new Answer(flows,law,heads,modes,pressures);
        }
    }
}
