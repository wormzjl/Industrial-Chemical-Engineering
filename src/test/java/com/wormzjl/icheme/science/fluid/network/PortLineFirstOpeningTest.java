package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.fluid.RetainedSolver;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A line between two port valves opens whole (batch 2026-11-27-port-lines-and-desalter-unit, WP3 and WP4). Island 1587 of
 * the test world's run 2 (the desalter's oil to the column, through the two passes of the crude heater), rebuilt without a
 * world from its dump: the review branch's {@code tmp/island-1587-replay/inputs.out.txt} (worktree
 * {@code desalter-systems-review-e0b4ff}), every number below is that file's. An outlet port's generator, its mass-flow valve
 * (pipe 0), the two passes (a {@link ConvectionCoil} then a {@link FiredCoil} each), the header, the column's feed valve (pipe
 * 10) into the column's void. Pipes 11 and 12 are the exchanger passages of the dump; they carried no heat in the replays,
 * so here they are plain pipes.
 * <p>
 * Two flow valves in series carry one flow: the lower target regulates (the oil valve, 83.547 kg/s offered) and the other
 * stands open (the feed valve, planned at 318.845 kg/s; "Lower target wins", {@link ControlConstraints#standing}). At the
 * first opening the oil reaches the heater and the column's void at 83.547 kg/s; the line's junctions hold nothing of the
 * process before that.
 * <p>
 * The start, stated here rather than left to the build: every junction a placeholder (nitrogen at 298.15 K, at the oil
 * port's pressure from the oil valve to the header and at the column's two before the feed valve, as the dump has them);
 * both valves accepted CLOSED (a first interval with both plans at 0 committed with no flow starts the slice under test);
 * both radiant coils out, at limit 0, for the opening and the slice after it, and at limit 1 from then on: fire follows
 * flow (WP4), so the still line's coils are out and the fuel the opening's booking asks is delivered beside the next slice.
 * <p>
 * The hold's own start, both coils at firing 1 and limit 1 on the still line (burners that delivered, the state before
 * WP4), is not tested: after WP4 a still coil is out and a load starts every heater not delivering, so the plant cannot
 * reach it. Measured on it with WP3's steps B and (v1), one run: the opening committed whole in 13 attempts, 6 refused, 58
 * passes, 153 Newton solves, 845 iterations, 3,092 backtracks (before B: 17 attempts, 8 refused; with B alone: held). The
 * opening here measured 3 attempts, 1 refused. Each case bounds its slices at twice the attempts measured for them, a
 * guard against those 13 to 20 attempts, not a pin; the counters are printed.
 * <p>
 * The world's start (batch 2026-12-01-fouling-step-cold-restart): the same line as the column test world's island 1597 met
 * the desalter's first crude credit, every placeholder at the pressure of its mint (248.4 to 251.4 kPa) and the column's void
 * above them at 270.9 kPa, one slice of 6.4 s at 44.76 kg/s. The feed valve, a standing valve accepted CLOSED, used to start
 * shut there because the void stood above the last placeholder (a backward test on the start states); the oil valve then
 * regulated into a dead end, and the job held at every attempt. A junction's start pressure decides nothing (the hydraulics
 * do, and a placeholder holds only its mint's), so the backward test is gone and the valve starts open on a line not shut.
 */
class PortLineFirstOpeningTest {
    private static final Runnable NOOP=()->{};
    private static final long OIL=-72057594037927740L,FEED=1562;
    private static final int OIL_VALVE=0,FEED_VALVE=10,LAST_JUNCTION=7;
    /** The two passes' radiant coils (pipes 14 and 16). */
    private static final int[] RADIANT={14,16};
    private static final double OFFER=83.54686074653974,DEMAND=318.8451086953092,SLICE=.2;
    private static final double PORT_PRESSURE=1421019.656463519,COLUMN_PRESSURE=250000,ROUGHNESS=4.5e-5;
    /** The oil's account (`IN oil`): total moles, enthalpy per mole, and the 21 mole shares by compound. */
    private static final double OIL_MOLES=7482.564068449614,OIL_ENTHALPY=-24566.962520176487,PLAN_TEMPERATURE=298.15;
    private static final String[] COMPOUNDS={"Methane","Ethane","Propane","Isobutane","N-butane","Isopentane","N-pentane",
            "crude_pc01","crude_pc02","crude_pc03","crude_pc04","crude_pc05","crude_pc06","crude_pc07","crude_pc08","crude_pc09",
            "crude_pc10","crude_pc11","crude_pc12","Nitrogen","Water"};
    private static final double[] SHARES={.00346868,.00741756,.0189708,.00959788,.0211154,.0162412,.0208815,
            .0663777,.122304,.129662,.123394,.108252,.0894527,.0788961,.0714027,.0554300,
            .0293514,.0142858,.00802286,0,.00547590};
    /** The nodes (`IN node`): id, elevation (m), and for a junction the pressure its placeholder stands at. Index 0 is the
     * generator and 10 the void; the volume of the two column junctions' nitrogen is the dump's, the rest 1 m3. */
    private static final long[] IDS={OIL,13,16,18,19,21,22,30,985,1116,FEED,-702,-703,-704,-705,-706,-707};
    private static final double[] ELEVATIONS={-54,-59,-56,-40,-47,-40,-47,-50,-51,-57,-50,-57,-54,-42,-57,-42,-57};
    private static final double[] PLACEHOLDER_PRESSURE={0,PORT_PRESSURE,PORT_PRESSURE,PORT_PRESSURE,PORT_PRESSURE,PORT_PRESSURE,PORT_PRESSURE,
            250000,PORT_PRESSURE,251110,0,PORT_PRESSURE,PORT_PRESSURE,PORT_PRESSURE,PORT_PRESSURE,PORT_PRESSURE,PORT_PRESSURE};
    private static final double[] PLACEHOLDER_VOLUME={0,1,1,1,1,1,1,5.700,1,5.674,0,1,1,1,1,1,1};
    /** The pipes (`IN pipe`): id, ends (node indices), least area (m2), volume (m3). */
    private static final long[] PIPE_IDS={590097883390780605L,5545182562746704639L,2134616425826312317L,2792954534670391603L,6473238161943743257L,
            4218070584256235173L,414990019788940107L,8713958302536261097L,6088458587053554551L,8662786435849987913L,1969956696911867543L,
            -4611686018427387891L,-4611686018427387888L,-4611686018427387886L,-4611686018427387885L,-4611686018427387883L,-4611686018427387882L};
    private static final int[][] ENDS={{0,1},{11,2},{12,8},{3,8},{13,4},{14,9},{5,8},{15,6},{16,9},{7,9},{7,10},{1,11},{2,12},{3,13},{4,14},{5,15},{6,16}};
    private static final double A1=.09621127501618741,A2=.2827433388230814,COIL=.20089856701176007;
    private static final double[] AREAS={A1,A1,A1,A1,A2,A2,A1,A2,A2,A2,A2,.10838117663766357,.2439436642415983,COIL,COIL,COIL,COIL};
    private static final double[] VOLUMES={2.9344438879937162,2.5014931504208726,.2886338250485622,12.411254477088177,2.261946710584651,
            .8482300164692442,16.548339302784235,2.261946710584651,13.571680263507908,16.39911365173872,.1413716694115407,
            .8670494131013086,4.39098595634877,61.27605597992623,61.27605597992622,61.27605597992623,61.27605597992622};
    /** The coils: conductance of a convection coil (W/K, no flue), the fired coil's set temperature (K) and duty (W). */
    private static final double CONDUCTANCE=106053.9162158108,SET=638.15,DUTY=6.761178629423273E7;

    private static FluidThermodynamics model() {
        return FluidTestSupport.networkModel().on(List.of(COMPOUNDS).subList(0,COMPOUNDS.length-1));
    }
    private static double[] oil(FluidThermodynamics model) {
        double[] moles=new double[model.components().size()];
        for(int i=0;i<COMPOUNDS.length;i++){int c=model.components().indexOf(COMPOUNDS[i]);assertTrue(c>=0,COMPOUNDS[i]);moles[c]=SHARES[i]*OIL_MOLES;}
        return moles;
    }
    private static PassiveNetwork.Pipe pipe(int e) {
        double diameter=Math.sqrt(4*AREAS[e]/Math.PI),length=VOLUMES[e]/AREAS[e];
        FlowControl control=e==OIL_VALVE||e==FEED_VALVE?new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,200000,0,.01,PortPlan.COLUMN_SENSOR,0):new FlowControl.Passive();
        var pipe=new PassiveNetwork.Pipe(PIPE_IDS[e],ENDS[e][0],ENDS[e][1],List.of(new PipeResistance.Geometry(length,diameter,ROUGHNESS,0)),control);
        // The still line's radiant coils are out: limit 0 ({@link Line#slice} relights them).
        return switch(e) {
            case 13->pipe.withHeat(new ConvectionCoil(CONDUCTANCE,PIPE_IDS[14],0));
            case 14->pipe.withHeat(new FiredCoil(SET,DUTY,1,PIPE_IDS[13],0));
            case 15->pipe.withHeat(new ConvectionCoil(CONDUCTANCE,PIPE_IDS[16],0));
            case 16->pipe.withHeat(new FiredCoil(SET,DUTY,1,PIPE_IDS[15],0));
            default->pipe;
        };
    }
    /** Island 1587 as the dump holds it, every junction a placeholder on nitrogen (condition 1), each at {@code placeholders}
     * (Pa, by node index) and the column's void at {@code column} (Pa). */
    private static PassiveNetwork island(FluidThermodynamics model,double[] placeholders,double column) {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();
        for(int i=0;i<IDS.length;i++) {
            if(i==0)nodes.add(new PassiveNetwork.Reservoir(IDS[i],ELEVATIONS[i],model.initialNitrogenCharge(1,PLAN_TEMPERATURE,PORT_PRESSURE,NOOP),PassiveNetwork.NodeKind.GENERATOR));
            else if(i==10)nodes.add(new PassiveNetwork.Reservoir(IDS[i],ELEVATIONS[i],model.initialNitrogenCharge(1,SET,column,NOOP),PassiveNetwork.NodeKind.VOID));
            else nodes.add(PassiveNetwork.placeholderJunction(IDS[i],ELEVATIONS[i],model.initialNitrogenCharge(PLACEHOLDER_VOLUME[i],PLAN_TEMPERATURE,placeholders[i],NOOP)));
        }
        var pipes=new ArrayList<PassiveNetwork.Pipe>();for(int e=0;e<PIPE_IDS.length;e++)pipes.add(pipe(e));
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
        for(var node:graph.reservoirs())if(node.junction())assertTrue(node.inventory().placeholder(),"condition 1: junction "+node.id()+" is a placeholder");
        return graph;
    }
    /** One plan per port: the oil port at its offer with the oil's account, the column's feed port at its demand. */
    private static Map<Long,PortPlan> plans(FluidThermodynamics model,double offer,double demand) {
        return Map.of(OIL,new PortPlan(OIL,OIL,offer,PLAN_TEMPERATURE,oil(model),SolidInventory.EMPTY,OIL_ENTHALPY),FEED,new PortPlan(FEED,FEED,demand,0,null));
    }
    /** The island's slices as the runtime runs them: one retained solver, each job started from the committed interval. */
    private static final class Line {
        final FluidThermodynamics model=model();final RetainedSolver solver=new RetainedSolver();PassiveIntervalSolver.Result committed;
        /** The column's void pressure (Pa) the line was built with. */
        final double column;
        PassiveNetwork graph;
        /** The dump's start: the placeholders at the oil port's pressure and the column's two, the void at 250 kPa. */
        Line(){this(PLACEHOLDER_PRESSURE,COLUMN_PRESSURE);}
        /** The line built with its placeholders at {@code placeholders} (Pa, by node index) and the void at {@code column} (Pa). */
        Line(double[] placeholders,double column){this.column=column;graph=island(model,placeholders,column);}
        /** Slices since the opening (-1 before it): the coils are out for the opening and the slice after it, then lit. */
        int afterOpening=-1;
        /** The attempts of the last slice and the most of any slice after the opening, with that slice's counters. */
        long attempts,worst;String worstCounters="none",last="none";
        PassiveIntervalSolver.Result slice(double offer,double demand){return slice(offer,demand,SLICE);}
        /** One slice of {@code seconds}. */
        PassiveIntervalSolver.Result slice(double offer,double demand,double seconds) {
            if(afterOpening>=0)burners(++afterOpening<2?0:1);
            solver.committed(committed);
            SolverDiagnostics.reset();SolverDiagnostics.ENABLED=true;
            try{
                var result=solver.solve(model,graph,seconds,PassiveIntervalSolver.Settings.defaults(),NOOP,Map.of(),plans(model,offer,demand));
                committed=result;graph=result.graph();return result;
            }finally{SolverDiagnostics.ENABLED=false;var sample=SolverDiagnostics.sample();attempts=sample.value("stepAttempts");last=counters(sample,committed);
                if(afterOpening>0&&attempts>worst){worst=attempts;worstCounters="slice "+afterOpening+counters(sample,committed);}}
        }
        /** Condition 3: both valves accepted CLOSED, after an interval at plans of 0 that moved nothing. */
        Line closed() {
            var rest=slice(0,0);
            assertEquals(FlowControl.Mode.CLOSED,rest.endpointModes().get(OIL_VALVE),"condition 3: the oil valve accepted CLOSED");
            assertEquals(FlowControl.Mode.CLOSED,rest.endpointModes().get(FEED_VALVE),"condition 3: the feed valve accepted CLOSED");
            for(double flow:rest.endpointFlows())assertEquals(0,flow,1e-9,"condition 3: nothing moves");
            for(var node:rest.graph().reservoirs())if(node.junction())assertTrue(node.inventory().placeholder(),"condition 1 after the rest: "+node.id());
            return this;
        }
        /** The first opening, asserted: the slice commits whole in at most {@link #OPENING_ATTEMPTS} attempts, the oil valve
         * regulates the offer, the feed valve stands open at the same flow, no junction is left a placeholder, the last junction
         * stands at the column's pressure. */
        PassiveIntervalSolver.Result opened(String name){return opened(name,OFFER,SLICE,OPENING_ATTEMPTS);}
        /** The first opening at {@code offer} in one slice of {@code seconds}, in at most {@code bound} attempts, asserted as
         * {@link #opened(String)}; the last junction at the void's pressure the line was built with. */
        PassiveIntervalSolver.Result opened(String name,double offer,double seconds,long bound) {
            PassiveIntervalSolver.Result first;
            try{first=slice(offer,DEMAND,seconds);}finally{System.out.println(name+" first opening"+last);}
            afterOpening=0;
            assertEquals(seconds,first.advancedSeconds(),0,name+": the slice commits whole "+first.rejectionReasons());
            assertTrue(attempts<=bound,name+": the opening in at most "+bound+" attempts: "+attempts);
            assertEquals(FlowControl.Mode.VALVE_REGULATING,first.endpointModes().get(OIL_VALVE),name+": the oil valve regulates");
            assertEquals(offer,first.endpointFlows()[OIL_VALVE],1e-6*offer,name+": at the offer");
            assertEquals(FlowControl.Mode.VALVE_OPEN,first.endpointModes().get(FEED_VALVE),name+": the feed valve stands open");
            assertEquals(offer,first.endpointFlows()[FEED_VALVE],1e-2*offer,name+": the feed valve passes the offer");
            for(var node:first.graph().reservoirs())if(node.junction())assertFalse(node.inventory().placeholder(),name+": junction "+node.id()+" took the oil");
            assertEquals(column,first.graph().reservoirs().get(LAST_JUNCTION).state().pressure(),.01*column,name+": the last junction at the column's pressure");
            return first;
        }
        /** The radiant coils at the burners' limit {@code limit} for the next slice, as the heaters' plans set it. */
        Line burners(double limit) {
            var pipes=new ArrayList<>(graph.pipes());
            for(int e:RADIANT)pipes.set(e,pipes.get(e).withHeat(((FiredCoil)pipes.get(e).heat()).withLimit(limit)));
            graph=new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
            return this;
        }
        /** {@code slices} slices at {@code offer} and {@code demand}, each committed whole in at most {@code bound} attempts;
         * the most attempts of a slice printed with that slice's counters. */
        void whole(String name,int slices,double offer,double demand,long bound) {
            worst=0;worstCounters="none";
            for(int s=0;s<slices;s++){var result=slice(offer,demand);assertEquals(SLICE,result.advancedSeconds(),0,name+": slice "+s+" commits whole "+result.rejectionReasons());}
            System.out.println(name+": the most attempts in a slice "+worst+" at "+worstCounters);
            assertTrue(worst<=bound,name+": every slice in at most "+bound+" attempts: "+worst);
        }
    }
    /** The opening's bound: twice the 3 attempts it measured (WP4), a guard against the 13 to 20 of the other starts. */
    private static final long OPENING_ATTEMPTS=6;
    private static String counters(SolverDiagnostics.Sample sample,PassiveIntervalSolver.Result result) {
        var line=new StringBuilder();
        for(var counter:List.of("stepAttempts","stepAttemptsAccepted","activeSetPasses","newtonSolves","newtonIterations","newtonBacktracks"))
            line.append(" ").append(counter).append("=").append(sample.value(counter));
        if(result!=null)line.append(" oil=").append(result.endpointModes().get(OIL_VALVE)).append(" feed=").append(result.endpointModes().get(FEED_VALVE))
                .append(String.format(Locale.ROOT," flows=%.6g/%.6g rejected=%d reasons=%s",result.endpointFlows()[OIL_VALVE],result.endpointFlows()[FEED_VALVE],result.rejectedSubsteps(),result.rejectionReasons()));
        return line.toString();
    }

    /** The largest heat over duty of the radiant coils in {@code result}: each coil's HEAT boundary over the slice (a slice
     * average; the test reads no single step). */
    private static double heatOverDuty(PassiveIntervalSolver.Result result) {
        double worst=0;
        for(int e:RADIANT){double joule=0;
            for(var b:result.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.HEAT&&b.nodeId()==PIPE_IDS[e])joule+=b.totalEnergyJoule();
            worst=Math.max(worst,joule/result.advancedSeconds()/DUTY);}
        return worst;
    }
    /** The radiant coils' outlet nodes as {@code result} left them: the end each stream leaves by. */
    private static List<PassiveNetwork.Reservoir> outlets(PassiveIntervalSolver.Result result) {
        var graph=result.graph();var out=new ArrayList<PassiveNetwork.Reservoir>();
        for(int e:RADIANT){var pipe=graph.pipes().get(e);out.add(graph.reservoirs().get(result.endpointFlows()[e]>=0?pipe.second():pipe.first()));}
        return out;
    }
    /** A node's buffer, kg: its inventory's mass, not its state's. */
    private static double buffer(FluidThermodynamics model,PassiveNetwork.Reservoir node) {
        double mass=0;var moles=node.inventory().moles();
        for(int c=0;c<moles.length;c++)mass+=moles[c]*model.molecularWeight(c);
        return mass+node.inventory().solids().massKg();
    }

    /** The roles case's bound: twice the 7 attempts its worst slice measured (slice 1, the demand at 40 kg/s, 3 refused). The
     * shut case's slices measured no step attempt (0 in each of the 10); its bound is twice the one attempt a stepped slice
     * takes at least. Guards, not pins. */
    private static final long SHUT_ATTEMPTS=2,ROLES_ATTEMPTS=14;

    /**
     * The first opening, as the plant sees it after WP4 (fire follows flow): the opening commits whole in at most
     * OPENING_ATTEMPTS attempts and the 50 slices after it whole; no slice's coil heat is above its duty x (1 + 1e-3) (slice
     * averages); the radiant outlets stand within 6 K of 638.15 K at the 50th. Printed beside the old branch's replay (each
     * radiant outlet's buffer 580 kg; the outlets 636.3 and 632.7 K at its 51st slice): every junction's buffer after the
     * opening, the outlets at slices 2, 5, 10 and 50 after it.
     */
    @Test void theOpeningWithTheBurnersOutCommitsAndItsOutletsReachTheSetPoint() {
        var line=new Line().closed();
        var first=line.opened("burners out,");
        var buffers=new StringBuilder("buffers after the opening:");
        for(var node:first.graph().reservoirs())if(node.junction())buffers.append(String.format(Locale.ROOT," %d=%.2fkg",node.id(),buffer(line.model,node)));
        System.out.println(buffers);
        double worst=heatOverDuty(first);
        for(int s=1;s<=50;s++) {
            var result=line.slice(OFFER,DEMAND);
            assertEquals(SLICE,result.advancedSeconds(),0,"slice "+s+" commits whole "+result.rejectionReasons());
            worst=Math.max(worst,heatOverDuty(result));
            if(s==2||s==5||s==10||s==50) {
                var out=outlets(result);
                System.out.printf(Locale.ROOT,"slice %d: outlets %.2f and %.2f K, heat over duty %.4f, refused %d, oil %s %.4f, feed %s %.4f%n",s,out.get(0).state().temperature(),out.get(1).state().temperature(),
                        heatOverDuty(result),result.rejectedSubsteps(),result.endpointModes().get(OIL_VALVE),result.endpointFlows()[OIL_VALVE],result.endpointModes().get(FEED_VALVE),result.endpointFlows()[FEED_VALVE]);
            }
        }
        System.out.printf(Locale.ROOT,"the most heat over duty in a slice: %.4f%n",worst);
        assertTrue(worst<=1+1e-3,"no slice above the duty: "+worst);
        for(var out:outlets(line.committed))assertEquals(SET,out.state().temperature(),6,"the outlet "+out.id()+" at its set point");
    }
    /** The world's start (island 1597 of the column test world on motors, batch 2026-12-01-fouling-step-cold-restart): every
     * placeholder at the pressure of its mint, read from the held save (kPa, by node index), the column's void above them. */
    private static final double[] WORLD_PLACEHOLDERS={0,251420,250950,248420,249530,248420,249530,250000,250160,251110,0,
            251110,250630,248740,251110,248740,251110};
    /** The column's void at the world's first crude job (the held save, 270.927 kPa), the desalter's first credit over the
     * slice (kg/s) and that slice (s, 32 ticks at factor 4). */
    private static final double WORLD_COLUMN=270927,WORLD_OFFER=44.75921447894656,WORLD_SLICE=6.4;
    /** The world's start's bound: twice the 7 attempts this case measured (2 refused; the held save's own job took 5, on its
     * 5.7 m3 placeholders and the desalter's crude). A guard, not a pin. */
    private static final long WORLD_ATTEMPTS=14;
    /** The world's start: the feed valve starts open though the column's void stands 20.9 kPa above the last placeholder, and
     * the one slice of 6.4 s commits whole at the first credit, the feed valve passing it, the last junction at the void. */
    @Test void theWorldsStartOpensWithTheColumnAboveTheEmptyLine() {
        new Line(WORLD_PLACEHOLDERS,WORLD_COLUMN).closed().opened("the world's start,",WORLD_OFFER,WORLD_SLICE,WORLD_ATTEMPTS);
    }
    /** The offer returns to 0 after the opening: the oil valve closes, the line stands shut, and no slice holds. */
    @Test void theLineShutsWhenTheOfferReturnsToZero() {
        var line=new Line().closed();
        line.opened("shut");
        line.whole("the offer at 0",10,0,DEMAND,SHUT_ATTEMPTS);
        assertEquals(FlowControl.Mode.CLOSED,line.committed.endpointModes().get(OIL_VALVE),"the oil valve closes");
        assertEquals(0,line.committed.endpointFlows()[OIL_VALVE],1e-9,"nothing leaves the oil port");
    }
    /** The demand falls under the offer (feed plan 40 kg/s): the feed valve regulates and the oil valve stands open, with no hold. */
    @Test void theValvesChangeRolesWhenTheDemandFallsUnderTheOffer() {
        var line=new Line().closed();
        line.opened("roles");
        line.whole("the demand at 40 kg/s",20,OFFER,40,ROLES_ATTEMPTS);
        assertEquals(FlowControl.Mode.VALVE_REGULATING,line.committed.endpointModes().get(FEED_VALVE),"the feed valve regulates");
        assertEquals(40,line.committed.endpointFlows()[FEED_VALVE],1e-6*40,"at the demand");
        assertEquals(FlowControl.Mode.VALVE_OPEN,line.committed.endpointModes().get(OIL_VALVE),"the oil valve stands open");
    }
}
