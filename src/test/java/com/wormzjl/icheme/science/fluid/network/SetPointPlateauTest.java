package com.wormzjl.icheme.science.fluid.network;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;
import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * A set point solved in the step, on a plateau too (batch 2026-11-23-drum-island-hold, HEAT_CONTROL_PLAN.md section 9): an
 * air cooler on an outlet temperature takes the cooling its target wants at the step's own flow, inlet and outlet pressure,
 * between the louvers shut and the most air, and reads its air share back from the booked heat; on a pure stream's plateau
 * the target is a part condensed (a ramp of {@link SetPointRamp#BAND} about saturation). A fired coil boiling a pure stream
 * takes the same ramp. The rigs are step 0's (HeatSideTopologyTest's 3 x 6 m bay; water and steam from the network model).
 */
class SetPointPlateauTest {
    private static final Runnable NOOP=()->{};
    private final FluidThermodynamics model=FluidTestSupport.networkModel();
    private static final PipeResistance.Geometry STUB=new PipeResistance.Geometry(1,.05,.000045,0);
    private static final long BAY=10,BAY_PIPE=PhysicalFluidTopology.sideIdentity(BAY);

    private static PhysicalFluidTopology.Position at(int x,int y,int z){return new PhysicalFluidTopology.Position("minecraft:overworld",x,y,z);}
    private static PhysicalFluidTopology.Device run(long id,int x,int y,int z,Kind kind,PipeResistance.Geometry geometry){return PhysicalFluidTopology.Device.builder(id,at(x,y,z),kind,EAST,geometry,new FlowControl.Passive()).build();}
    private static PhysicalFluidTopology.Port port(PhysicalFluidTopology.Position cell,PhysicalFluidTopology.Direction face,PhysicalFluidTopology.ConnectionRole role){return new PhysicalFluidTopology.Port(cell,face,PassiveNetwork.PhasePort.BULK,role);}
    private FluidThermodynamics.State water(double temperature,double pressure) {
        double[] n=new double[model.componentCount()];n[n.length-1]=1;
        n[n.length-1]/=model.flashTP(temperature,pressure,n,NOOP).volume();
        return model.flashTP(temperature,pressure,n,NOOP);
    }
    /** Water's saturation temperature at {@code p}, K: a bisection on the flash's vapour. */
    private double saturation(double p) {
        double lo=300,hi=500;
        for(int k=0;k<60;k++){double mid=(lo+hi)/2;var s=water(mid,p);if(model.vaporMass(s)/s.mass()>.5)hi=mid;else lo=mid;}
        return (lo+hi)/2;
    }
    private double vapour(FluidThermodynamics.State s){return model.vaporMass(s)/s.mass();}
    private static int index(PassiveNetwork graph,long pipe){for(int e=0;e<graph.pipes().size();e++)if(graph.pipes().get(e).id()==pipe)return e;throw new AssertionError("no pipe "+pipe);}
    private static double booked(List<ConservativeTransport.BoundaryTransfer> boundaries,long pipe) {
        double sum=0;for(var b:boundaries)if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.HEAT&&b.nodeId()==pipe)sum+=b.totalEnergyJoule();
        return sum;
    }
    /** One 3 x 6 m air cooler bay under {@code control}, fed {@code feed} from a generator through {@code inletRun} and out through {@code outletRun} into a void at {@code sink} Pa. */
    private PassiveNetwork bay(HeatUnit.Control control,FluidThermodynamics.State feed,double sink,PipeResistance.Geometry inletRun,PipeResistance.Geometry outletRun) {
        var shape=com.wormzjl.icheme.science.equipment.EquipmentShape.unit(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.AIR_COOLER,3,6,
                com.wormzjl.icheme.science.equipment.EquipmentShape.Heading.SOUTH,4);
        var definition=HeatSides.of(shape).getFirst();
        var unit=new HeatUnit(HeatSides.Unit.AIR_COOLER,HeatSides.Side.PROCESS,definition.area(),0).withControl(control);
        var ports=List.of(port(at(10,0,10),WEST,PhysicalFluidTopology.ConnectionRole.INLET),port(at(0,0,0),EAST,PhysicalFluidTopology.ConnectionRole.OUTLET));
        var side=PhysicalFluidTopology.Device.builder(BAY,ports.getFirst().cell(),Kind.HEAT_SIDE,NORTH,definition.passage(),new FlowControl.Passive()).ports(ports).heat(unit).build();
        var devices=List.of(run(1,8,0,10,Kind.GENERATOR,STUB),run(20,9,0,10,Kind.PIPE,inletRun),side,run(30,1,0,0,Kind.PIPE,outletRun),run(2,2,0,0,Kind.VOID,STUB));
        return PhysicalFluidTopology.compile(devices,Map.of(1L,new PassiveNetwork.Reservoir(1,0,feed,PassiveNetwork.NodeKind.GENERATOR),
                2L,new PassiveNetwork.Reservoir(2,0,water(300,sink),PassiveNetwork.NodeKind.VOID))).islands().getFirst().graph();
    }
    private PassiveNetwork bay(HeatUnit.Control control,FluidThermodynamics.State feed,double sink){return bay(control,feed,sink,STUB,STUB);}
    private static HeatUnit.Control outlet(double target){return new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE,target,0,1);}
    /** {@code graph} with fixed node {@code id} holding {@code state}. */
    private static PassiveNetwork withFixed(PassiveNetwork graph,long id,FluidThermodynamics.State state) {
        var nodes=new ArrayList<>(graph.reservoirs());
        for(int i=0;i<nodes.size();i++)if(nodes.get(i).id()==id)nodes.set(i,new PassiveNetwork.Reservoir(id,nodes.get(i).elevation(),state,nodes.get(i).kind()));
        return new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers());
    }
    /** {@code graph} with the bay's controller on {@code value} K. */
    private static PassiveNetwork withTarget(PassiveNetwork graph,double value) {
        var pipes=new ArrayList<>(graph.pipes());int e=index(graph,BAY_PIPE);var law=(AirCooled)pipes.get(e).heat();
        pipes.set(e,pipes.get(e).withHeat(new AirCooled(law.area(),law.air(),law.draught(),new HeatControl(HeatControl.Target.OUTLET_TEMPERATURE,value,0,1),law.limit(),law.fanLimit(),law.conductance())));
        return new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
    }
    /** An island as the game runs it: one retained solver, each 5 s interval started from the committed one. */
    private final class Island {
        final PassiveIntervalSolver solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result last;PassiveNetwork graph;
        Island(PassiveNetwork graph){this.graph=graph;}
        PassiveIntervalSolver.Result interval() {
            var settings=PassiveIntervalSolver.Settings.defaults();
            solver.replayStart(graph,last);
            last=solver.solve(graph,5,settings,NOOP,Math.min(settings.initialStep(),5),Map.of(),Map.of());
            graph=last.graph();return last;
        }
        Island settle(int count){for(int i=0;i<count;i++)interval();return this;}
    }
    /** The bay as it stands at the end of an interval. */
    private record Bay(double outlet,double outletPressure,double saturation,double vapour,double inletPressure,double flow,double heat,double draught,HeatControl.Limit limit,String steps) {}
    private Bay bayAt(PassiveNetwork graph,PassiveIntervalSolver.Result r) {
        int e=index(graph,BAY_PIPE);var pipe=graph.pipes().get(e);var law=(AirCooled)pipe.heat();var out=graph.reservoirs().get(pipe.second()).state();
        long heats=r.boundaries().stream().filter(b->b.kind()==ConservativeTransport.BoundaryTransfer.Kind.HEAT&&b.nodeId()==BAY_PIPE).count();
        String steps=String.format(Locale.ROOT,"%d steps, %d rejected, %.4f s, %d heat bookings, average flow %.5f kg/s",r.acceptedSubsteps(),r.rejectedSubsteps(),r.advancedSeconds(),heats,r.averageMassFlows()[e]);
        return new Bay(out.temperature(),out.pressure(),saturation(out.pressure()),vapour(out),graph.reservoirs().get(pipe.first()).state().pressure(),r.endpointFlows()[e],booked(r.boundaries(),BAY_PIPE)/r.advancedSeconds(),law.draught(),law.limit(),steps);
    }
    private String line(Bay b,double target) {
        return String.format(Locale.ROOT,"outlet %.4f K at %.3f kPa (Tsat %.4f K, Tsat - target %+.4f K, vapour %.4f); inlet node %.3f kPa; flow %.5f kg/s; heat %.1f W; air share %.6f %s; %s",
                b.outlet,b.outletPressure/1000,b.saturation,b.saturation-target,b.vapour,b.inletPressure/1000,b.flow,b.heat,b.draught,b.limit,b.steps);
    }
    /**
     * The steps of a 5 s interval as the interval solver takes them (1, 2, 2 s; step 0 measured that they end on its result),
     * by hand so each can be printed: plan on the start flows, solve, replace, read back. Prints each step's start pressure of
     * the side's curve, its form (ramp or parabola), the saturation temperature at its outlet's end pressure and its heat.
     */
    private PassiveNetwork traced(String label,PassiveStepSolver solver,PassiveNetwork graph,double[][] flows,double target,int intervals){return traced(label,solver,graph,flows,target,intervals,new ArrayList<>());}
    /** {@link #traced} that also lists each step's form, true on the ramp. */
    private PassiveNetwork traced(String label,PassiveStepSolver solver,PassiveNetwork graph,double[][] flows,double target,int intervals,List<Boolean> forms) {
        graph=PassiveNetwork.sizeJunctionHoldups(graph,model);
        for(int k=1;k<=intervals;k++)for(double dt:new double[]{1,2,2}) {
            var planned=solver.plan(graph,flows[0],NOOP);var s=solver.solve(planned,dt,NOOP);
            int e=index(planned,BAY_PIPE);var pipe=planned.pipes().get(e);int donor=s.massFlows()[e]>=0?pipe.first():pipe.second();
            var ramp=solver.setRamp(pipe,donor);double p0=planned.reservoirs().get(donor).state().pressure();forms.add(ramp!=null);
            graph=solver.readBack(PassiveIntervalSolver.replace(planned,s));var law=(AirCooled)graph.pipes().get(e).heat();var out=s.states().get(pipe.second());
            System.out.printf(Locale.ROOT,"SP %s interval %d step %.0f s: start %.3f kPa, form %s; outlet %.3f kPa, Tsat %.4f K (%+.4f K), %.4f K, vapour %.4f; heat %.1f W; air share %.6f %s%n",
                    label,k,dt,p0/1000,ramp==null?"parabola":String.format(Locale.ROOT,"ramp (Tsat at P0 %.4f K)",ramp.saturationAt(0)),out.pressure()/1000,saturation(out.pressure()),saturation(out.pressure())-target,out.temperature(),vapour(out),
                    booked(s.boundaries(),BAY_PIPE)/dt,law.draught(),law.limit());
            flows[0]=s.massFlows();
        }
        return graph;
    }

    /**
     * Rig A of step 0: steam at 400 K from 2 bar through a 5 cm stub into the bay, its pressure following its condensing,
     * the target 391.3172 K. Started once from a low-pressure state (the bay held at 330 K first: all condensed) and once from
     * a high one (held at 399 K: nothing condensed). From both it settles with the outlet's saturation temperature within
     * the band of the target at every interval's end, a part condensed, the air share and the heat repeating to 1 % from
     * interval to interval once the ramp has engaged; before and after the sink's pressure is raised 20 %.
     */
    @Test void aCondenserWhosePressureFollowsItsCondensingSettlesOnTheRamp() {
        double target=391.3172;var failures=new ArrayList<String>();
        for(double start:new double[]{330,399}) {
            String label=start<350?"A-low":"A-high";
            var island=new Island(bay(outlet(start),water(400,200_000),101_325)).settle(12);
            System.out.printf(Locale.ROOT,"SP %s prepared: %s%n",label,line(bayAt(island.graph,island.last),start));
            var graph=withTarget(island.graph,target);
            var forms=new ArrayList<Boolean>();
            traced(label,new PassiveStepSolver(model),graph,new double[][]{island.last.endpointFlows()},target,4,forms);
            if(!forms.getFirst())failures.add(label+": the first step is not on the ramp");
            island.graph=graph;
            var ends=new ArrayList<Bay>();
            for(int k=1;k<=16;k++) {
                var from=island.graph;
                var first=firstStart(island,target);
                System.out.printf(Locale.ROOT,"SP %s interval %d first step: %s%n",label,k,first.line());
                if(!(first.difference()<1e-6))failures.add(label+" interval "+k+": the first step starts "+first.difference()+" off the last converged law flows");
                if(first.subcooledVapour())failures.add(label+" interval "+k+": the first step leaves the outlet one vapour phase more than 0.5 K under saturation");
                com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED=true;com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reset();
                try{island.interval();}finally{com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED=false;}
                var b=bayAt(island.graph,island.last);ends.add(b);System.out.printf(Locale.ROOT,"SP %s interval %d: %s%n",label,k,line(b,target));
                // The interval of the set point's change is a real transient: its rejections are printed, not asserted.
                if(k>1&&island.last.rejectedSubsteps()!=0)failures.add(label+" interval "+k+": "+island.last.rejectedSubsteps()+" steps rejected");
                if(b.vapour>=1-1e-9&&b.saturation-b.outlet>.5)failures.add(label+" interval "+k+": the outlet one vapour phase "+(b.saturation-b.outlet)+" K under saturation");
                var attempts=new StringBuilder();for(var a:com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.attempts())attempts.append(String.format(Locale.ROOT," %.4f%s(%s %.3g)",a.step(),a.accepted()?"+":"-",a.dominant(),a.error()));
                double before=0,after=0,inflow=0;var kinds=new TreeMap<String,Double>();
                for(int i=0;i<from.reservoirs().size();i++)if(!from.reservoirs().get(i).fixed()){before+=from.reservoirs().get(i).inventory().internalEnergy();after+=island.graph.reservoirs().get(i).inventory().internalEnergy();}
                for(var t:island.last.boundaries())kinds.merge(t.kind()+"@"+t.nodeId(),t.totalEnergyJoule(),Double::sum);
                System.out.printf(Locale.ROOT,"SP %s interval %d attempts:%s; energy held %.6e -> %.6e J (%+.3f J); boundaries %s; pump %.3f J%n",label,k,attempts,before,after,after-before,kinds,island.last.pumpWorkJoule());
            }
            island.graph=withFixed(island.graph,2,water(300,1.2*101_325));
            for(int k=1;k<=12;k++){island.interval();var b=bayAt(island.graph,island.last);ends.add(b);System.out.printf(Locale.ROOT,"SP %s sink+20%% interval %d: %s%n",label,k,line(b,target));}
            // Settled: the last four intervals before the sink's change and the last four after it.
            for(int k:new int[]{12,13,14,15,24,25,26,27}) {
                var b=ends.get(k);var before=ends.get(k-1);String at=label+" interval "+(k+1)+": ";
                if(!(Math.abs(b.saturation-target)<=SetPointRamp.BAND))failures.add(at+"the outlet's saturation temperature off the band, "+(b.saturation-target));
                if(!(b.vapour>0&&b.vapour<1))failures.add(at+"no part condensed, "+b.vapour);
                if(!(Math.abs(b.heat-before.heat)<=.01*Math.abs(before.heat)))failures.add(at+"the heat moved, "+before.heat+" to "+b.heat);
                if(!(Math.abs(b.draught-before.draught)<=.01*Math.max(before.draught,1e-3)))failures.add(at+"the air share moved, "+before.draught+" to "+b.draught);
            }
        }
        assertEquals(List.of(),failures);
    }
    /**
     * A job whose committed interval is on another compound list than its solver (the island's list, the job on the whole
     * package's, as {@code IslandSets.graph} re-bases the start graph): rig A's low start at the set point's change, its
     * committed result narrowed to water alone. The start takes the cap on the start graph's states, so it starts on the law
     * flows the last step converged on, as from the island's own committed result.
     */
    @Test void aStartOnAnotherCompoundListTakesTheCapOnTheStartGraph() {
        double target=391.3172;
        var island=new Island(bay(outlet(330),water(400,200_000),101_325)).settle(12);
        island.graph=withTarget(island.graph,target);
        var own=firstStart(island,island.last);
        var narrow=model.on(List.of());var c=island.last;
        var other=new PassiveIntervalSolver.Result(com.wormzjl.icheme.runtime.fluid.IslandSets.graph(c.graph(),model,narrow),c.advancedSeconds(),c.averageMassFlows(),c.acceptedSubsteps(),c.rejectedSubsteps(),
                c.pumpWorkJoule(),c.boundaries(),c.rejectionReasons(),c.endpointModes(),c.endpointHeads(),c.endpointFlows(),c.pipeTransfers(),c.observations(),c.towers(),c.tagBoundaries());
        var narrowed=firstStart(island,other);
        System.out.printf(Locale.ROOT,"SP basis: model %d compounds, committed on %d; own committed: %s%nSP basis: narrowed committed: %s%n",model.componentCount(),narrow.componentCount(),own.line(),narrowed.line());
        assertNotEquals(model.componentCount(),narrow.componentCount(),"the committed result is on another list");
        assertTrue(own.difference()<1e-6,"the island's own committed result starts on the converged law flows: "+own.difference());
        assertTrue(narrowed.difference()<1e-6,"a committed result on another list starts on them too: "+narrowed.difference());
    }
    /**
     * A settled controlled air cooler keeps its graph from step to step: the plan leaves a set point's air share
     * read back under the same control standing, and a share read back within {@link PassiveStepSolver#VALVE_DEADBAND} of it stands, so the accepted
     * graph's cooler is the same object. A water bay (liquid in, the target 345 K in the liquid) and rig A (steam condensing on the
     * ramp, low start), each settled, then stepped by hand from its committed interval as the interval solver steps (1, 2, 2 s) for three intervals.
     */
    @Test void aSettledControlledCoolerKeepsItsGraphFromStepToStep() {
        var failures=new ArrayList<String>();
        var liquid=new Island(bay(outlet(345),water(350,200_000),101_325)).settle(16);
        var steam=new Island(bay(outlet(330),water(400,200_000),101_325)).settle(12);steam.graph=withTarget(steam.graph,391.3172);steam.settle(16);
        for(var entry:List.of(Map.entry("water bay",liquid),Map.entry("rig A",steam))) {
            var island=entry.getValue();String label=entry.getKey();
            var solver=new PassiveStepSolver(model);var graph=PassiveNetwork.sizeJunctionHoldups(island.graph,model);solver.replayStart(graph,island.last);double[] flows=island.last.endpointFlows();int e=index(graph,BAY_PIPE);
            for(int k=1;k<=3;k++)for(double dt:new double[]{1,2,2}) {
                var law=(AirCooled)graph.pipes().get(e).heat();
                var planned=solver.plan(graph,flows,NOOP);var s=solver.solve(planned,dt,NOOP);
                var next=solver.readBack(PassiveIntervalSolver.replace(planned,s));var after=(AirCooled)next.pipes().get(e).heat();
                boolean plannedSame=planned.pipes().get(e).heat()==law,readSame=after==law;
                System.out.printf(Locale.ROOT,"SP keeps %s interval %d step %.0f s: share %.12f %s -> %.12f %s (moved %.3g); plan keeps the law %s, read-back keeps it %s; heat %.1f W%n",
                        label,k,dt,law.draught(),law.limit(),after.draught(),after.limit(),after.draught()-law.draught(),plannedSame,readSame,booked(s.boundaries(),BAY_PIPE)/dt);
                if(!plannedSame)failures.add(label+" interval "+k+" step "+dt+" s: the plan replaced the cooler");
                if(!readSame)failures.add(label+" interval "+k+" step "+dt+" s: the read-back replaced the cooler, share "+law.draught()+" to "+after.draught());
                graph=next;flows=s.massFlows();
            }
        }
        assertEquals(List.of(),failures);
    }
    /** An interval's first step as {@link #firstStart} measured it. */
    private record Start(double difference,boolean subcooledVapour,String line) {}
    /**
     * The start of an interval's first step on {@code island} (a replayed 1 s step from its committed interval, as the
     * interval solver takes it) against the law flows its own step solver last converged on: the largest relative difference
     * of an edge unknown, and whether the step leaves the bay's outlet one vapour phase more than 0.5 K under saturation.
     */
    private Start firstStart(Island island,double target){return firstStart(island,island.last);}
    /** {@link #firstStart} with {@code committed} as the committed interval (the island's, or the same on another basis). */
    private Start firstStart(Island island,PassiveIntervalSolver.Result committed) {
        double[] converged;
        try{var f=PassiveIntervalSolver.class.getDeclaredField("implicit");f.setAccessible(true);converged=((PassiveStepSolver)f.get(island.solver)).carry.lawFlows().clone();}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        var graph=PassiveNetwork.sizeJunctionHoldups(island.graph,model);var s=new PassiveStepSolver(model);s.replayStart(graph,committed);
        var r=s.solve(s.plan(graph,committed.endpointFlows(),NOOP),1,NOOP);
        var pass=s.preparedPass;double[] x=pass.initial();double worst=0;int at=-1;
        for(int e=0;e<converged.length;e++){double a=x[pass.edgeOffset+e],c=converged[e],d=Math.abs(a-c)/Math.max(1e-12,Math.max(Math.abs(a),Math.abs(c)));if(d>worst){worst=d;at=e;}}
        // Each line the inverse moved: the cap its start implies, and its donor's state on the start graph and on the committed one.
        for(int e=0;e<converged.length;e++) {
            double q=committed.endpointFlows()[e],a=x[pass.edgeOffset+e];
            if(q==0||!(Math.abs(a)>Math.abs(q)*(1+1e-12)))continue;
            double ratio=a/q,r8=ratio*ratio*ratio*ratio*ratio*ratio*ratio*ratio,cap=Math.abs(a)/Math.pow(r8-1,1/PassiveStepSolver.CAP_EXPONENT);
            var pipe=graph.pipes().get(e);int donor=q>=0?pipe.first():pipe.second();var held=graph.reservoirs().get(donor).state();var then=committed.graph().reservoirs().get(donor).state();
            System.out.printf(Locale.ROOT,"SP start pipe %d: carried %.8g, start %.8g, implied cap %.6g kg/s; donor on the start graph %.4f K %.3f kPa vapour %.5f (%d amounts), committed %.4f K %.3f kPa (%d amounts)%n",
                    pipe.id(),q,a,cap,held.temperature(),held.pressure()/1000,vapour(held),held.liquidAmounts().length,then.temperature(),then.pressure()/1000,then.liquidAmounts().length);
        }
        int e=index(graph,BAY_PIPE);var out=r.states().get(graph.pipes().get(e).second());double under=saturation(out.pressure())-out.temperature();
        String line=String.format(Locale.ROOT,"start off the last converged law flows by %.3g at pipe %s (%.8g against %.8g); Newton %d iterations; outlet %.4f K, %.4f K under saturation, vapour %.5f; heat %.1f W",
                worst,at<0?"-":String.valueOf(graph.pipes().get(at).id()),at<0?0:x[pass.edgeOffset+at],at<0?0:converged[at],r.numerical().iterations(),out.temperature(),under,vapour(out),booked(r.boundaries(),BAY_PIPE));
        return new Start(worst,vapour(out)>=1-1e-9&&under>.5,line);
    }
    /**
     * Rig B of step 0: the side's pressure held by a wide inlet run, out through a restriction; the target 0.5 K under the
     * saturation temperature at the inlet node's settled pressure; the sink's pressure raised 20 %. Step 0 measured -0.30 K at
     * the end of the interval of the change and -0.0005 K at the next.
     */
    /**
     * The ramp's fit (owner, 2026-11-23): 1/T_sat and the saturated ends as quadratics in ln P through the plateau at P0 / 2,
     * P0 and 2 P0. Against the plateau sampled on its own at nine pressures across the span (P0 / sqrt 2 and P0 sqrt 2 among
     * them, the span's ends exact by construction), for water at rig A's start (122 kPa), rig A settled (190 kPa) and the
     * coil's feed (300 kPa): the error in T_sat within BAND / 5, printed with the ends' errors in J/kg and in K of the stream.
     */
    @Test void thePlateauFitHoldsTheSaturationTemperatureWithinAFifthOfTheBand() {
        var films=((AirCooled)bay(outlet(391.3172),water(400,200_000),101_325).pipes().get(index(bay(outlet(391.3172),water(400,200_000),101_325),BAY_PIPE)).heat()).films();
        double[] n=new double[model.componentCount()];n[n.length-1]=1;var solver=new PassiveStepSolver(model);var particles=model.defaultParticles();
        double worst=0;
        for(double p0:new double[]{122_000,190_000,300_000}) {
            double t0=saturation(p0);
            var ramp=solver.plateauRamp(HeatCurve.sample(model,n,p0,t0-10,t0+10,films,particles,NOOP),n,p0,films,particles,NOOP);
            assertNotNull(ramp,"a ramp at "+p0);
            for(int k=-4;k<=4;k++) {
                double p=p0*Math.exp(Math.log(SetPointRamp.PLATEAU_SPAN)*k/4),ts=saturation(p);
                var plateau=HeatCurve.sample(model,n,p,ts-10,ts+10,films,particles,NOOP).plateau(SetPointRamp.BAND);
                assertNotNull(plateau,"a plateau at "+p);
                double dt=ramp.saturationAt(p-p0)-plateau[0],dl=ramp.saturatedLiquidAt(p-p0)-SetPointRamp.saturatedLiquid(plateau),dv=ramp.saturatedVapourAt(p-p0)-SetPointRamp.saturatedVapour(plateau);
                System.out.printf(Locale.ROOT,"SP fit P0 %.0f kPa at P0 x 2^(%d/4) = %.3f kPa: Tsat %.4f K, fit %+.5f K; liquid end %+.2f J/kg (%+.5f K); vapour end %+.2f J/kg (%+.5f K)%n",
                        p0/1000,k,p/1000,plateau[0],dt,dl,dl/plateau[3],dv,dv/plateau[6]);
                worst=Math.max(worst,Math.abs(dt));
            }
        }
        assertTrue(worst<=SetPointRamp.BAND/5,"the fit's worst saturation error "+worst+" K");
    }
    @Test void aCondenserBehindARestrictionHoldsItsTargetWithinTheInterval() {
        var wide=new PipeResistance.Geometry(1,.2,.000045,0);var narrow=new PipeResistance.Geometry(10,.01,.000045,0);
        var island=new Island(bay(outlet(saturation(195_000)-.5),water(400,200_000),101_325,wide,narrow)).settle(24);
        var pipe=island.graph.pipes().get(index(island.graph,BAY_PIPE));double target=saturation(island.graph.reservoirs().get(pipe.first()).state().pressure())-.5;
        island.graph=withTarget(island.graph,target);island.settle(24);
        System.out.printf(Locale.ROOT,"SP B steady: %s%n",line(bayAt(island.graph,island.last),target));
        island.graph=withFixed(island.graph,2,water(300,1.2*101_325));
        double[] miss=new double[4];
        for(int k=0;k<4;k++){island.interval();var b=bayAt(island.graph,island.last);miss[k]=b.outlet-target;System.out.printf(Locale.ROOT,"SP B sink+20%% interval %d: %s, miss %+.4f K%n",k+1,line(b,target),miss[k]);}
        assertTrue(Math.abs(miss[0])<=.30,"no worse than step 0 at the end of the interval of the change: "+miss[0]);
        assertEquals(0,miss[1],.05,"within the next interval");
    }
    /**
     * Water at 85 C (the gate's bay): the flow raised 20 % at 65 C, the inlet raised 10 K at 72 C (off the bound). Step 0
     * measured +0.09 K and +1.01 K at the end of the interval of the change; the set point solved in the step holds it.
     */
    @Test void waterHoldsItsTargetAtTheEndOfTheIntervalOfAChange() {
        double raised=101_325+1.44*(130_000-101_325);
        for(var c:List.of(new Object[]{"flow+20%",338.15,water(358.15,raised)},new Object[]{"inlet+10K",345.15,water(368.15,130_000)})) {
            String label=(String)c[0];double target=(double)c[1];
            var island=new Island(bay(outlet(target),water(358.15,130_000),101_325)).settle(60);
            var steady=bayAt(island.graph,island.last);
            System.out.printf(Locale.ROOT,"SP water %s steady: %s, miss %+.5f K%n",label,line(steady,target),steady.outlet-target);
            traced("water "+label,new PassiveStepSolver(model),withFixed(island.graph,1,(FluidThermodynamics.State)c[2]),new double[][]{island.last.endpointFlows()},target,1);
            island.graph=withFixed(island.graph,1,(FluidThermodynamics.State)c[2]);
            double first=0;
            for(int k=1;k<=4;k++){island.interval();var b=bayAt(island.graph,island.last);if(k==1)first=b.outlet-target;System.out.printf(Locale.ROOT,"SP water %s interval %d: %s, miss %+.5f K%n",label,k,line(b,target),b.outlet-target);}
            assertEquals(0,first,.05,label+": within 0.05 K at the end of the interval of the change");
            // Check 4 of section 9: a steady cooler's read-back repeats.
            var before=(AirCooled)island.graph.pipes().get(index(island.graph,BAY_PIPE)).heat();island.interval();
            var after=(AirCooled)island.graph.pipes().get(index(island.graph,BAY_PIPE)).heat();
            System.out.printf(Locale.ROOT,"SP water %s steady read-back: %.17g then %.17g (%s), %s then %s; the graphs' laws equal: %s%n",label,before.draught(),after.draught(),
                    Double.compare(before.draught(),after.draught())==0?"bit for bit":String.format(Locale.ROOT,"%+.3e",after.draught()-before.draught()),before.limit(),after.limit(),before.equals(after));
        }
    }
    /**
     * At full fans (the gate's 45 C, out of reach): the cooling the step books is the law's at the most air, and the read-back
     * share is the most with HIGHEST. The booked heat is the row's, and the island's energy closes.
     */
    @Test void atFullFansTheCoolingIsTheMostAndTheRowIsBooked() {
        var island=new Island(bay(outlet(318.15),water(358.15,130_000),101_325)).settle(12);
        var solver=new PassiveStepSolver(model);var graph=PassiveNetwork.sizeJunctionHoldups(island.graph,model);
        var planned=solver.plan(graph,island.last.endpointFlows(),NOOP);var s=solver.solve(planned,1,NOOP);
        int e=index(planned,BAY_PIPE);var law=(AirCooled)planned.pipes().get(e).heat();var booking=solver.acceptedEquations().booking(e);
        var curve=(HeatCurve)booking[0];double inlet=(double)booking[1],q=Math.abs((double)booking[2]),heat=booked(s.boundaries(),BAY_PIPE);
        double most=q*(inlet-curve.withFilms(law.air().films(law.air().draught(law.fanLimit()))).march(inlet,q,law.area(),law.air().temperature()));
        var read=(AirCooled)solver.readBack(PassiveIntervalSolver.replace(planned,s)).pipes().get(e).heat();
        var equations=solver.acceptedEquations();var point=equations.states(solver.acceptedPoint());int receiver=planned.pipes().get(e).second();
        double row=equations.sideHeat(e,inlet,(double)booking[2],point.get(receiver).pressure(),q);
        double before=0,after=0;
        for(int i=0;i<graph.reservoirs().size();i++)if(!planned.reservoirs().get(i).fixed()){before+=planned.reservoirs().get(i).inventory().internalEnergy();after+=s.inventories().get(i).internalEnergy();}
        System.out.printf(Locale.ROOT,"SP full fans: booked %.6f W, the law at the most air %.6f W, the row at the Newton's point %.6f W; read back %.6f %s; energy before %.6e, external %.6e, pump %.6e, after %.6e%n",
                heat,-most,row,read.draught(),read.limit(),before,s.externalEnergyJoule(),s.pumpWorkJoule(),after);
        assertEquals(-most,heat,1e-9*most,"the cooling at the most air");
        assertEquals(row,heat,1e-9*Math.abs(row),"the booked heat is the row's");
        assertEquals(1,read.draught());assertEquals(HeatControl.Limit.HIGHEST,read.limit());
        assertEquals(before+s.externalEnergyJoule()+s.pumpWorkJoule(),after,1e-9*Math.max(1,Math.abs(after)),"the island's energy closes");
    }

    // ---- a fired coil boiling water whose pressure follows its boiling

    private static final long SUPPLY=1,FITTING=2,SINK=3,COIL=10,RESTRICTION=11;
    private PassiveNetwork boiler(double set) {
        var supply=new PassiveNetwork.Reservoir(SUPPLY,0,water(360,300_000),PassiveNetwork.NodeKind.GENERATOR);
        var fitting=new PassiveNetwork.Reservoir(FITTING,0,water(360,150_000),PassiveNetwork.NodeKind.JUNCTION);
        var sink=new PassiveNetwork.Reservoir(SINK,0,water(300,101_325),PassiveNetwork.NodeKind.VOID);
        var tube=new PipeResistance.Geometry(50,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);var narrow=new PipeResistance.Geometry(10,.02,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
        return new PassiveNetwork(List.of(supply,fitting,sink),List.of(new PassiveNetwork.Pipe(COIL,0,1,tube).withHeat(new FiredCoil(set,1e8,1,0)),new PassiveNetwork.Pipe(RESTRICTION,1,2,narrow)));
    }
    private static PassiveNetwork withSet(PassiveNetwork graph,double set) {
        var pipes=new ArrayList<>(graph.pipes());var coil=(FiredCoil)pipes.get(0).heat();
        pipes.set(0,pipes.get(0).withHeat(new FiredCoil(set,coil.duty(),coil.firing(),coil.partner(),coil.limit(),coil.reaction())));
        return new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
    }
    /**
     * Water at 360 K from 3 bar through a fired coil into a fitting and on through a restriction to 1 atm: more vapour raises
     * the fitting's pressure. Set between the saturation temperature at the fitting's liquid pressure and the supply's, the
     * coil boils a part, and the fitting's saturation temperature ends each interval within the band of the set point, no
     * flip between intervals. Each step also prints the vapour end at P0 the committed law named (computed on the step's
     * curve, not run).
     */
    @Test void aCoilBoilingWaterSettlesWithItsSaturationOnTheSetPoint() {
        var island=new Island(boiler(370)).settle(12);
        var fitting=island.graph.reservoirs().get(1).state();double liquid=saturation(fitting.pressure()),top=saturation(300_000),set=(liquid+top)/2;
        System.out.printf(Locale.ROOT,"SP coil prepared: fitting %.4f K at %.3f kPa, vapour %.4f; Tsat there %.4f K, at the supply %.4f K -> set %.4f K%n",fitting.temperature(),fitting.pressure()/1000,vapour(fitting),liquid,top,set);
        var graph=PassiveNetwork.sizeJunctionHoldups(withSet(island.graph,set),model);
        var solver=new PassiveStepSolver(model);double[] flows=island.last.endpointFlows();
        for(int k=1;k<=4;k++)for(double dt:new double[]{1,2,2}) {
            var planned=solver.plan(graph,flows,NOOP);var s=solver.solve(planned,dt,NOOP);var pipe=planned.pipes().get(0);
            var ramp=solver.setRamp(pipe,0);var curve=solver.sideCurve(planned,pipe,0,NOOP);double p0=planned.reservoirs().get(1).state().pressure();
            var out=s.states().get(1);
            System.out.printf(Locale.ROOT,"SP coil interval %d step %.0f s: start %.3f kPa, form %s; fitting %.3f kPa, Tsat %.4f K (%+.4f K), vapour %.4f; heat %.1f W at %.5f kg/s; the committed law's target (vapour end at P0) %.1f J/kg, the ramp's at the end %s%n",
                    k,dt,p0/1000,ramp==null?"parabola":String.format(Locale.ROOT,"ramp (Tsat at P0 %.4f K)",ramp.saturationAt(0)),out.pressure()/1000,saturation(out.pressure()),saturation(out.pressure())-set,vapour(out),
                    booked(s.boundaries(),COIL)/dt,s.massFlows()[0],curve==null?Double.NaN:curve.enthalpyAt(set),ramp==null?"-":String.format(Locale.ROOT,"%.1f J/kg",ramp.enthalpy(set,out.pressure()-p0)));
            graph=PassiveIntervalSolver.replace(planned,s);flows=s.massFlows();
        }
        island.graph=withSet(island.graph,set);
        var ends=new ArrayList<double[]>();
        for(int k=1;k<=16;k++) {
            var r=island.interval();var j=island.graph.reservoirs().get(1).state();double heat=booked(r.boundaries(),COIL)/r.advancedSeconds();
            ends.add(new double[]{saturation(j.pressure()),vapour(j),heat});
            System.out.printf(Locale.ROOT,"SP coil interval %d: fitting %.4f K at %.3f kPa, Tsat %.4f K (%+.4f K), vapour %.4f; heat %.1f W at %.5f kg/s; %d steps%n",k,j.temperature(),j.pressure()/1000,ends.getLast()[0],ends.getLast()[0]-set,ends.getLast()[1],heat,r.endpointFlows()[0],r.acceptedSubsteps());
        }
        for(int k=12;k<16;k++) {
            var b=ends.get(k);var before=ends.get(k-1);
            assertEquals(set,b[0],SetPointRamp.BAND,"interval "+(k+1)+": the fitting's saturation temperature within the band");
            assertTrue(b[1]>0&&b[1]<1,"interval "+(k+1)+": a part boiled, "+b[1]);
            assertEquals(before[2],b[2],.01*Math.abs(before[2]),"interval "+(k+1)+": the heat repeats");
        }
    }
}
