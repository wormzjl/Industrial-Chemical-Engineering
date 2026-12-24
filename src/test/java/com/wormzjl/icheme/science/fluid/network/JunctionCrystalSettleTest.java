package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.material.PilotCryogenicTestCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * A junction's buffer settles at its crystal equilibrium after a failed step ({@link JunctionCrystals#settle}; owner,
 * 2026-11-30, batch 2026-11-30-hold-trace-0380, amending D23 and D61). The literals are cold random seed 6's junction 1 at
 * run B4's stall (118.902688 K, 133,077.9 Pa, its vapour and liquid slot amounts), on the cold harness's package
 * ({@code icheme:pilot_cryogenic}, CO2-I its crystal). Step 0 of the batch's JUNCTION_DEPOSIT_PLAN.md measured on them, as
 * the settle presents the buffer (an open vessel at the junction's pressure): 0.0411425 kg of dry ice at 131.5295 K, a
 * stable ethane liquid, the enthalpy identity to 2.3e-16 relative.
 */
class JunctionCrystalSettleTest {
    private static final MaterialCatalog CATALOG=PilotCryogenicTestCatalog.catalog();
    private static final String PACKAGE=FluidMaterialCatalog.networkPackage(CATALOG);
    private static final Runnable NOOP=()->{};
    private static final double T=118.902688,P=1.330779e5;
    private static final double[] VAPOUR={19.884534668364097,19.025222335573265,0.9508238650385065,0.039035875555783854,0.0};
    private static final double[] LIQUID={9.60652488944154E-4,0.015360255301153924,0.059879980380920156,0.9109934088424045,0.0};
    /** The LNG generator of cold seed 6's island 39 (163.86 K, 5,608.6 kPa) and its feed's mole fractions (N2, CH4, C2H6, CO2). */
    private static final double[] LNG={1.672364e-03,9.051214e-01,4.804526e-02,4.516100e-02,0};
    private static final int CO2=3;

    private static void inCold(Runnable body){MaterialRuntime.with(CATALOG,PACKAGE,()->{body.run();return null;});}
    private static FluidThermodynamics cold(){return FluidThermodynamics.forNetwork(CATALOG,PACKAGE);}
    private static PassiveNetwork.Reservoir junction(long id,FluidThermodynamics.State state){return new PassiveNetwork.Reservoir(id,0,state,PassiveNetwork.NodeKind.JUNCTION,PassiveNetwork.mintedJunction(state,state.mass()));}
    private static PassiveNetwork alone(PassiveNetwork.Reservoir node){return new PassiveNetwork(List.of(node),List.of());}
    private static double crystalKg(PassiveNetwork.Reservoir node){double m=0;for(var p:node.inventory().solids().crystals())m+=p.massKg();return m;}
    private static FluidThermodynamics.State stall(FluidThermodynamics model){return model.state(T,P,VAPOUR,LIQUID,new double[5]);}

    @Test void coldSixsJunctionFreezesItsDryIceAndThenRests() {
        inCold(()->{
            var model=cold();var crystal=model.crystalSolids().all().getFirst();
            var before=junction(5,stall(model));
            var graph=JunctionCrystals.settle(alone(before),model,NOOP);
            assertNotNull(graph,"a supersaturated junction settles");
            var after=graph.reservoirs().getFirst();double kg=crystalKg(after);
            System.out.printf(Locale.ROOT,"JUNCTION_SETTLE cold 6 junction 1: %.7f kg of dry ice at %.4f K, %.1f Pa; buffer H %.9e -> %.9e J; liquid %s mol%n",
                    kg,after.state().temperature(),after.state().pressure(),before.inventory().internalEnergy(),after.inventory().internalEnergy(),
                    after.state().phase(FluidThermodynamics.State.LIQUID)==null?"0":String.valueOf(PhaseLayout.sum(after.state().liquidAmountsView())));
            assertEquals(0.0411425,kg,1e-6,"step 0's dry ice");
            assertEquals(131.5295,after.state().temperature(),1e-3,"step 0's temperature");
            assertEquals(P,after.state().pressure(),1e-6*P,"at the junction's pressure");
            assertFalse(after.inventory().placeholder());
            // Each component: the fluid's moles and the crystal's equal the buffer's before.
            double[] n0=before.inventory().moles(),n1=after.inventory().moles();
            for(int c=0;c<n0.length;c++) {
                double held=n1[c]+(c==crystal.component()?kg/crystal.molarMass():0);
                assertEquals(n0[c],held,1e-12*Math.max(1,n0[c]),"component "+c+" is conserved");
            }
            // The enthalpy identity: H' = H - m offset, the wall work cancelled.
            double expected=before.inventory().internalEnergy()-kg*crystal.material().crystal().energyOffset();
            assertEquals(expected,after.inventory().internalEnergy(),1e-12*Math.abs(expected),"H' = H - sum dm offset");
            // The state is at the buffer's own amounts, and at its crystal equilibrium.
            assertArrayEquals(n1,PhaseLayout.totalAmounts(after.state()),1e-9*PhaseLayout.sum(n1));
            assertTrue(Math.abs(VesselCrystals.drive(model,after.state(),crystal,after.state().temperature(),after.state().pressure()))<=VesselCrystals.DEADBAND,"at the crystal's equilibrium");
            assertNull(JunctionCrystals.settle(graph,model,NOOP),"a settled junction settles no further");
        });
    }

    @Test void aWarmJunctionAndAnUndersaturatedColdOneAreLeftAlone() {
        inCold(()->{
            var model=cold();
            var warm=model.flashTP(300,2e5,new double[]{.95,0,0,.05,0},NOOP);
            assertNull(JunctionCrystals.settle(alone(junction(1,warm)),model,NOOP),"300 K nitrogen with 5 % CO2");
            // 150 K, 200 kPa, 0.1 % CO2: about 200 Pa of CO2 against the solid's 0.8 kPa or so.
            var lean=model.flashTP(150,2e5,new double[]{.999,0,0,.001,0},NOOP);
            assertNull(JunctionCrystals.settle(alone(junction(2,lean)),model,NOOP),"150 K nitrogen below CO2's saturation");
        });
    }

    @Test void aFixedNodeAndAnUnsizedJunctionAreNeverTouched() {
        inCold(()->{
            var model=cold();var state=stall(model);
            var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,state,PassiveNetwork.NodeKind.GENERATOR),PassiveNetwork.placeholderJunction(2,0,state),
                    new PassiveNetwork.Reservoir(3,0,state,PassiveNetwork.NodeKind.VOID)),List.of());
            assertNull(JunctionCrystals.settle(graph,model,NOOP),"a generator, a void and an unsized junction holding the supersaturated state");
        });
    }

    /** The line: the LNG generator, a restriction (1 m of 5 mm pipe), a junction, 1 m of 50 mm pipe, a void at the ambient. */
    private static PassiveNetwork line(FluidThermodynamics model,boolean placeholder) {
        var air=NetworkReduction.ambient(model);var lng=model.flashTP(163.86,5608.6e3,LNG.clone(),NOOP);
        var restriction=new PipeResistance.Geometry(1,.005,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
        var outlet=new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
        var source=new PassiveNetwork.Reservoir(1,0,placeholder?air:lng,placeholder?PassiveNetwork.NodeKind.VOID:PassiveNetwork.NodeKind.GENERATOR);
        var minted=PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(source,PassiveNetwork.placeholderJunction(2,0,air),new PassiveNetwork.Reservoir(3,0,air,PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10,0,1,restriction),new PassiveNetwork.Pipe(11,1,2,outlet))),model);
        var nodes=new ArrayList<>(minted.reservoirs());nodes.set(0,new PassiveNetwork.Reservoir(1,0,lng,PassiveNetwork.NodeKind.GENERATOR));
        return new PassiveNetwork(nodes,minted.pipes(),minted.scheduledTransfers());
    }
    /** Component moles (crystals as their component) and energy (inventory fields, crystals with their offsets) of the
     * graph's finite nodes, as {@code WorldTopologyLedger.MaterialTotal.plus} books them. */
    private static double[] ledger(PassiveNetwork graph,FluidThermodynamics model) {
        int n=model.componentCount();double[] total=new double[n+1];
        for(var node:graph.reservoirs()) {
            if(node.fixed())continue;
            var moles=node.inventory().moles();for(int c=0;c<n;c++)total[c]+=moles[c];
            double energy=node.inventory().internalEnergy();
            for(var p:node.inventory().solids().crystals()){var crystal=model.crystalSolids().of(p.material());total[crystal.component()]+=p.massKg()/crystal.molarMass();energy+=p.massKg()*p.material().crystal().energyOffset();}
            total[n]+=energy;
        }
        return total;
    }
    /** Runs {@code slices} intervals of 0.1 s; returns the junction crystal settles they counted. Audits each interval's ledger. */
    private static long run(FluidThermodynamics model,PassiveNetwork graph,int slices,String label){var run=audited(model,graph,slices,label);assertTrue(run.maxDrive()>0,label+": the junction is supersaturated in CO2-I at a slice end");return run.settles();}
    private static PassiveNetwork runFrom(FluidThermodynamics model,PassiveNetwork graph,int slices,String label){var run=audited(model,graph,slices,label);assertTrue(run.accepted()>0,label+": the island steps");return run.end();}
    private record Run(long settles,PassiveNetwork end,double maxDrive,int accepted) {}
    private static Run audited(FluidThermodynamics model,PassiveNetwork graph,int slices,String label) {
        boolean was=SolverDiagnostics.ENABLED;SolverDiagnostics.ENABLED=true;long settles0=SolverDiagnostics.junctionCrystalSettles.sum();
        try {
            var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;double worstComponent=0,worstEnergy=0,maxDrive=Double.NEGATIVE_INFINITY;int accepted=0;
            var crystal=model.crystalSolids().all().getFirst();
            for(int slice=0;slice<slices;slice++) {
                solver.replayStart(graph,committed);
                var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);
                assertEquals(.1,result.advancedSeconds(),0,label+" slice "+slice+": the whole slice commits");
                accepted+=result.acceptedSubsteps();
                System.out.printf(Locale.ROOT,"JUNCTION_SLICE %s %d: %d accepted, %d rejected, flows %s kg/s, reasons %s%n",label,slice,result.acceptedSubsteps(),result.rejectedSubsteps(),java.util.Arrays.toString(result.averageMassFlows()),result.rejectionReasons());
                double[] before=ledger(graph,model),after=ledger(result.graph(),model);int n=model.componentCount();
                double[] external=new double[n];double externalEnergy=result.pumpWorkJoule(),turnoverEnergy=Math.abs(result.pumpWorkJoule());
                for(var b:result.boundaries()){for(int c=0;c<n;c++)external[c]+=b.moles()[c];externalEnergy+=b.totalEnergyJoule();turnoverEnergy+=Math.abs(b.totalEnergyJoule());}
                double[] turnover=new double[n];for(var t:result.pipeTransfers())for(double[] s:new double[][]{t.forward().componentMoles(),t.reverse().componentMoles()})for(int c=0;c<n;c++)turnover[c]+=s[c];
                for(int c=0;c<n;c++){double tol=1e-10+1e-8*Math.max(Math.max(before[c],after[c]),turnover[c]);worstComponent=Math.max(worstComponent,Math.abs(after[c]-before[c]-external[c])/tol);}
                double tolE=1e-4+1e-6*Math.max(Math.max(Math.abs(before[n]),Math.abs(after[n])),turnoverEnergy);
                worstEnergy=Math.max(worstEnergy,Math.abs(after[n]-before[n]-externalEnergy)/tolE);
                committed=result;graph=result.graph();
                var j=graph.reservoirs().get(1);maxDrive=Math.max(maxDrive,VesselCrystals.drive(model,j.state(),crystal,j.state().temperature(),j.state().pressure()));
            }
            long settles=SolverDiagnostics.junctionCrystalSettles.sum()-settles0;var j=graph.reservoirs().get(1);
            System.out.printf(Locale.ROOT,"JUNCTION_LINE %s: %d slices, %d accepted steps, %d settles; junction %.3f K, %.1f Pa, crystals %.6g kg; largest drive to CO2-I at a slice end %.4f; ledger worst %.3g (components) %.3g (energy) of its bound%n",
                    label,slices,accepted,settles,j.state().temperature(),j.state().pressure(),crystalKg(j),maxDrive,worstComponent,worstEnergy);
            assertTrue(worstComponent<=1,label+": the components close: "+worstComponent);
            assertTrue(worstEnergy<=1,label+": the energy closes: "+worstEnergy);
            return new Run(settles,graph,maxDrive,accepted);
        } finally {SolverDiagnostics.ENABLED=was;}
    }

    /** Cold 6's tank 4 (run B3's state), junction 1 at run B4's stall, unsettled, and tank 7 (run B3's), as EquilibriumRowSlopeTest builds them. */
    private static PassiveNetwork stalledRig(FluidThermodynamics model) {
        double[] tank4=new double[5],tank7=new double[5];double[] x4={1.672364e-03,9.051214e-01,4.804526e-02,4.516100e-02},y7={6.669003e-01,3.020007e-01,1.603067e-02,1.506831e-02};
        for(int c=0;c<4;c++){tank4[c]=381.6485*x4[c];tank7[c]=3.904458*y7[c];}
        var s4=model.flashTP(350*Math.exp(-1.097081),1e5*Math.exp(.2904793),tank4,NOOP);var s7=model.flashTP(350*Math.exp(-.7293456),1e5*Math.exp(.01316299),tank7,NOOP);
        var line=new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(23,0,s4,PassiveNetwork.NodeKind.RESERVOIR,new PassiveNetwork.Inventory(s4.volume(),PhaseLayout.totalAmounts(s4),s4.internalEnergy())),junction(5,stall(model)),
                new PassiveNetwork.Reservoir(30,0,s7,PassiveNetwork.NodeKind.RESERVOIR,new PassiveNetwork.Inventory(s7.volume(),PhaseLayout.totalAmounts(s7),s7.internalEnergy()))),
                List.of(new PassiveNetwork.Pipe(40,0,1,line),new PassiveNetwork.Pipe(41,1,2,line)));
    }

    /**
     * The step-level rig on the stalled state (no small line reaches cold 6's fold: the line below keeps its junction
     * supersaturated, drive 4.85, and every step solves). Cold 6's tank 4 (run B3's state), junction 1 at run B4's stall and
     * tank 7 (run B3's), as EquilibriumRowSlopeTest builds them: the junction settled first, three intervals of 0.1 s then run
     * from the settled graph. They complete, the ledger closes with the crystals counted as their component, and the dry ice
     * the settle froze is in the island at the end. The settled junction's crystals send the interval to the solid events,
     * whose guard closes pipe 41 (junction to tank 7) at t0 for deposition (0.0125 m/s against 2.09 m/s, first run of this
     * class); tank 4's own refresh freezes 0.753 kg. So this rig checks a settled graph as a start of the solid events, not a
     * flowing step out of the junction.
     */
    @Test void theSettledJunctionStepsAndItsCrystalsAreConserved() {
        inCold(()->{
            var model=cold();
            var graph=stalledRig(model);
            var settled=JunctionCrystals.settle(graph,model,NOOP);
            assertNotNull(settled,"the stalled junction settles");
            assertSame(graph.reservoirs().get(0),settled.reservoirs().get(0),"a vessel is not touched");
            assertSame(graph.reservoirs().get(2),settled.reservoirs().get(2),"a vessel is not touched");
            double frozen=crystalKg(settled.reservoirs().get(1));
            var end=runFrom(model,settled,3,"stalled state settled");
            double kg=0;for(var node:end.reservoirs())kg+=crystalKg(node);
            System.out.printf(Locale.ROOT,"JUNCTION_RIG settled %.7f kg; in the island after 0.3 s: %.7f kg (junction %.7f, tank 7 %.7f)%n",frozen,kg,crystalKg(end.reservoirs().get(1)),crystalKg(end.reservoirs().get(2)));
            assertTrue(kg>0,"the dry ice is in the island");
        });
    }

    /**
     * Test 6: the stalled rig with junction 1 unsettled, one interval of 0.1 s through the interval solver. The interval completes
     * and the ledger closes. Newton stalls on the junction's equilibrium at the fold; until batch 2026-12-23-test-world-hydroprocessing
     * every size of 21 did, and the settle rescued it. The fitting now starts again from its own flash (fault 58,
     * {@code PhaseActiveSet.stalled}), the first step solves, and so nothing settles.
     */
    @Test void theUnsettledStalledRigStepsFromItsOwnFlash() {
        inCold(()->{
            var model=cold();var run=audited(model,stalledRig(model),1,"stalled state unsettled");
            assertTrue(run.accepted()>0,"the interval steps");assertEquals(0,run.settles(),"no size is exhausted, so no junction settles");
        });
    }

    /** The line, its junction minted on the LNG and on a placeholder's nitrogen: its steps solve from the supersaturated fluid
     * (the largest drive to CO2-I at a slice end 4.85), and nothing settles. */
    @Test void aJunctionWhoseStepsSolveIsNotSettled() {
        inCold(()->{
            var model=cold();assertEquals(0,run(model,line(model,false),20,"minted on the feed"),"no step fails, so no junction settles");
            assertEquals(0,run(model,line(model,true),20,"placeholder"),"LNG displacing a placeholder's nitrogen: no step fails, so no junction settles");
        });
    }
}
