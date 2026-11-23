package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 2026-11-23-drum-island-hold (G1): a column outlet whose plan jumps. The owner's island took its gas from a column
 * port at 2.5 bar and 332.15 K; the account ran dry on a crumb at the enthalpy of 624 K, the port stood idle, and the
 * column gave again at 0.148 kg/s. One solver carries its point from slice to slice whatever the valve's target
 * ({@code PassiveStepSolver.sameLines}), so the regulated pass of the new plan started from the old plan's flows and stalled,
 * the valve was solved open, and the regulated pass the balance then starts was refused as a repeat: an active-set cycle
 * at every step size, at both jumps.
 */
class PortRestartTest {
    private final FluidThermodynamics model=com.wormzjl.icheme.fluid.support.FluidTestSupport.model(MaterialCatalog.bundled(),"icheme:refinery");
    private int index(String name){int i=model.compounds().indexOf(name);if(i<0)throw new IllegalStateException(name+" not in "+model.compounds());return i;}
    private static final double P=250000,T=332.15;

    /** The island's stream at the port, mol: light gases, two crude cuts and water, a trace of oil at 332.15 K. */
    private double[] stream() {
        double[] a=new double[model.componentCount()];
        a[index("Methane")]=.887;a[index("Ethane")]=1.749;a[index("Propane")]=3.740;a[index("Isobutane")]=1.465;a[index("N-butane")]=2.829;
        a[index("Isopentane")]=1.407;a[index("N-pentane")]=1.535;a[index("crude_pc01")]=2.720;a[index("crude_pc02")]=.576;a[index("crude_pc03")]=1.67e-6;a[model.componentCount()-1]=1.394;
        return a;
    }

    @Test void anOutletsPlanThatJumpsIsSolvedOnTheCarriedSolver() {
        double[] a=stream();double total=0;for(double n:a)total+=n;
        var at=model.flashTP(T,P,a,()->{});var low=model.flashTP(T,101325,a,()->{});
        double h=at.enthalpy()/total,hot=model.flashTP(624,P,a,()->{}).enthalpy()/total;
        // The port, a junction 1 m above it, the column's flow valve, a junction, a void at 1 atm.
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,at,PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,1,at,PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,2,low,PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(4,3,low,PassiveNetwork.NodeKind.VOID));
        var line=new PipeResistance.Geometry(1,.1,.000045,0);
        var graph=new PassiveNetwork(nodes,List.of(new PassiveNetwork.Pipe(9,1,0,line,new FlowControl.Passive()),
                new PassiveNetwork.Pipe(10,1,2,new PipeResistance.Geometry(10,.1,.000045,0),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,1,PortPlan.COLUMN_SENSOR,1)),
                new PassiveNetwork.Pipe(11,2,3,line,new FlowControl.Passive())));
        var solver=new PassiveIntervalSolver(model);var settings=PassiveIntervalSolver.Settings.defaults();
        double[] crumb=a.clone();for(int c=0;c<crumb.length;c++)crumb[c]*=1e-7;
        double[] back=a.clone();for(int c=0;c<back.length;c++)back[c]*=30;
        String[] slices={"flowing","flowing","crumb","idle","idle","idle","restart","restart"};
        for(int slice=0;slice<slices.length;slice++) {
            PortPlan plan=switch(slices[slice]) {
                case "flowing"->new PortPlan(1,2,2,T,a,SolidInventory.EMPTY,h);
                case "crumb"->new PortPlan(1,2,7e-6,T,crumb,SolidInventory.EMPTY,hot);
                case "idle"->PortAccounts.idle(graph.reservoirs().get(0),2);
                default->new PortPlan(1,2,.148,T,back,SolidInventory.EMPTY,h);
            };
            var result=solver.solve(graph,20,settings,()->{},Math.min(settings.initialStep(),20),Map.of(),Map.of(1L,plan));
            graph=result.graph();
            double through=result.averageMassFlows()[1];var port=graph.reservoirs().get(0).state();
            String label="slice "+slice+" ("+slices[slice]+")";
            assertEquals(20,result.advancedSeconds(),1e-9,label+" is solved whole");
            assertEquals(plan.massTarget(),through,1e-6*Math.max(plan.massTarget(),1e-3),label+": the valve passes its plan");
            if(slices[slice].equals("crumb")||slices[slice].equals("idle")) {
                assertEquals(624,port.temperature(),.5,label+": the port stands where the crumb's enthalpy left it");
                // The junction rests under 1 m of the port's hot gas: the column the restart then meets 25 Pa heavier.
                assertEquals(P-port.mass()/port.volume()*PassiveStepSolver.GRAVITY,graph.reservoirs().get(1).state().pressure(),1,label+": the junction under the port's column");
            }
            else assertEquals(T,port.temperature(),.01,label+": the port at its stream's temperature");
        }
    }

    /** The port, a junction, the column's flow valve, a closed drum of 50 m3 and a void at 1 atm: the drum is still blowing down
     * when the port goes idle, so the idle slice is solved with the valve closed. */
    private PassiveNetwork rig() {
        double[] a=stream();double[] held=a.clone();for(int c=0;c<held.length;c++)held[c]*=100;
        var at=model.flashTP(T,P,a,()->{});var low=model.flashTP(T,101325,a,()->{});var drum=model.flashTP(T,101325,held,()->{});
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,at,PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,1,at,PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,2,drum,PassiveNetwork.NodeKind.RESERVOIR),new PassiveNetwork.Reservoir(4,3,low,PassiveNetwork.NodeKind.VOID));
        var line=new PipeResistance.Geometry(1,.1,.000045,0);
        return new PassiveNetwork(nodes,List.of(new PassiveNetwork.Pipe(9,1,0,line,new FlowControl.Passive()),
                new PassiveNetwork.Pipe(10,1,2,new PipeResistance.Geometry(10,.1,.000045,0),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,1,PortPlan.COLUMN_SENSOR,1)),
                new PassiveNetwork.Pipe(11,2,3,line,new FlowControl.Passive())));
    }
    /** The slices of one solver on {@link #rig}: the port idle, then giving {@code target} kg/s; the last slice's result
     * and the active-set passes it took. */
    private Object[] restart(double target) {
        double[] a=stream();double total=0;for(double n:a)total+=n;
        double h=model.flashTP(T,P,a,()->{}).enthalpy()/total;
        double[] back=a.clone();for(int c=0;c<back.length;c++)back[c]*=3000;
        var graph=rig();var solver=new PassiveIntervalSolver(model);var settings=PassiveIntervalSolver.Settings.defaults();
        var flowing=solver.solve(graph,20,settings,()->{},Math.min(settings.initialStep(),20),Map.of(),Map.of(1L,new PortPlan(1,2,2,T,a,SolidInventory.EMPTY,h)));
        var idle=solver.solve(flowing.graph(),20,settings,()->{},Math.min(settings.initialStep(),20),Map.of(),Map.of(1L,PortAccounts.idle(flowing.graph().reservoirs().get(0),2)));
        assertEquals(0,idle.averageMassFlows()[1],0,"the idle port gives nothing");
        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reset();com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED=true;
        try {
            var result=solver.solve(idle.graph(),20,settings,()->{},Math.min(settings.initialStep(),20),Map.of(),Map.of(1L,new PortPlan(1,2,target,T,back,SolidInventory.EMPTY,h)));
            return new Object[]{result,com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.activeSetPasses.sum()};
        } finally{com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED=false;}
    }

    /**
     * Batch 2026-11-23-drum-island-hold (K1): a closed flow valve that is given a target again reopens regulating where
     * its open line would pass more. The first step takes two passes, the valve closed and the valve regulating; no pass
     * solves the line wide open, which here passes 25 times the target. Every later step is one pass.
     */
    @Test void aClosedValveWithATargetReopensRegulating() {
        var run=restart(.148);var result=(PassiveIntervalSolver.Result)run[0];long passes=(Long)run[1];
        assertEquals(20,result.advancedSeconds(),1e-9);
        assertEquals(.148,result.averageMassFlows()[1],1e-9,"the valve passes its target");
        assertEquals(0,result.rejectedSubsteps(),"no step is refused");
        assertEquals(result.acceptedSubsteps()+1,passes,"closed, then regulating, then one pass a step");
    }

    /** Where the open line passes less than the target the valve reopens open, as before, and passes what the line does. */
    @Test void aTargetAboveWhatTheLinePassesReopensOpen() {
        var run=restart(40);var result=(PassiveIntervalSolver.Result)run[0];
        assertEquals(20,result.advancedSeconds(),1e-9);
        double through=result.averageMassFlows()[1];
        assertTrue(through>1&&through<40,"the open line passes what it can: "+through+" kg/s");
    }
}
