package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.ConservationAssertions;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Steam that condenses in part: one component on its boiling point (batch 2026-12-23-test-world-hydroprocessing, fault 21). */
class CondensingSteamTest extends PortFixture {
    private static final double ATM=PhaseLayout.AMBIENT_PRESSURE;
    private static PassiveNetwork.Pipe pipe(long id,int a,int b,double diameter){return new PassiveNetwork.Pipe(id,a,b,new PipeResistance.Geometry(5,diameter,4.5e-5,0));}
    /** One kilogram of water at {@code pressure}, {@code share} of it steam, with {@code trace} mole of hydrogen a mole. */
    private FluidThermodynamics.State wet(double pressure,double share,double trace,int[] checks) {
        double[] n=new double[mw.length];n[water]=1/mw[water];
        double t=model.equilibriumPH(400,pressure,enthalpy(pressure,.5),n.clone(),NOOP).temperature();
        n[index("Hydrogen")]=trace*n[water];
        return model.equilibriumPH(t+3,pressure,enthalpy(pressure,share),n,()->checks[0]++);
    }
    /** The enthalpy between the liquid and the steam just off the boiling point at {@code pressure}, J/kg. */
    private double enthalpy(double pressure,double share) {
        double[] n=new double[mw.length];n[water]=1/mw[water];double low=280,high=600;
        while(high-low>1e-6){double t=.5*(low+high);if(FluidThermodynamics.holdsPhase(model.flashTP(t,pressure,n.clone(),NOOP),FluidThermodynamics.GAS))high=t;else low=t;}
        return (1-share)*model.flashTP(low,pressure,n.clone(),NOOP).enthalpy()+share*model.flashTP(high,pressure,n.clone(),NOOP).enthalpy();
    }

    /** Water with a trace of hydrogen boils over a range as narrow as the trace, and a PH answer inside it was none after 1,400 evaluations. */
    @Test void waterWithATraceOfGasHasItsTwoPhaseAnswer() {
        for(double pressure:new double[]{ATM,4e5,20e5})for(double trace:new double[]{0,1e-18,1e-12,5e-10})for(double share:new double[]{.01,.3,.9}) {
            int[] checks={0};var state=wet(pressure,share,trace,checks);String at=pressure+" Pa, trace "+trace+", steam "+share;
            assertNotNull(state,at);assertTrue(checks[0]<100,at+": "+checks[0]);
            assertEquals(share,state.vaporAmounts()[water]*mw[water],1e-4,at);
            assertEquals(trace/mw[water],PhaseLayout.totalAmounts(state)[index("Hydrogen")],1e-12*trace/mw[water],at);
        }
    }

    /** The balance states a fitting that wet steam reaches as wet steam, at its own density: not all liquid and not all steam. */
    @Test void theBalanceStatesWetSteam() {
        for(double share:new double[]{.1,.5,.9}) {
            var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,wet(1.5e5,share,0,new int[1]),PassiveNetwork.NodeKind.GENERATOR),PassiveNetwork.placeholderJunction(2,0,nitrogenAt(ATM)),
                    new PassiveNetwork.Reservoir(3,0,nitrogenAt(ATM),PassiveNetwork.NodeKind.VOID)),List.of(pipe(11,0,1,.05),pipe(12,1,2,.05)));
            var start=new PassiveStepSolver(model).balance.balanceStart(graph,List.of(FlowControl.Mode.PASSIVE,FlowControl.Mode.PASSIVE),new boolean[2],new boolean[2],NOOP);
            var fitting=start.graph().reservoirs().get(1).state();
            assertTrue(FluidThermodynamics.holdsPhase(fitting,FluidThermodynamics.GAS)&&FluidThermodynamics.holdsPhase(fitting,FluidThermodynamics.AQUEOUS),"two phases at "+share);
            // It flashes a little more on the way down to the fitting's pressure.
            assertEquals(share,fitting.vaporAmounts()[water]*mw[water]/fitting.mass(),.03,"steam share");
        }
    }

    /**
     * Steam at 420 K meets 0.3 kg/s of water at 330 K at a fitting between a vent and an empty drum. The fitting boils and condenses
     * in turn: its split overshot on the linearised rows and the Newton stalled close to the root, at every step size.
     */
    @Test void steamMeetsColdWaterAboveAnEmptyDrum() {
        double[] n=new double[mw.length];n[water]=1/mw[water];
        var nodes=List.of(new PassiveNetwork.Reservoir(1,8,model.flashTP(420,1.05e5,n.clone(),NOOP),PassiveNetwork.NodeKind.GENERATOR),PassiveNetwork.placeholderJunction(2,7,nitrogenAt(ATM)),PassiveNetwork.placeholderJunction(3,9,nitrogenAt(ATM)),
                new PassiveNetwork.Reservoir(4,10,nitrogenAt(ATM),PassiveNetwork.NodeKind.VOID),PassiveNetwork.emptyVessel(5,3,4,model),new PassiveNetwork.Reservoir(6,0,nitrogenAt(ATM),PassiveNetwork.NodeKind.VOID),
                new PassiveNetwork.Reservoir(7,8,model.flashTP(330,2e5,n.clone(),NOOP),PassiveNetwork.NodeKind.GENERATOR));
        var cold=new PassiveNetwork.Pipe(16,6,1,List.of(new PipeResistance.Geometry(5,.05,4.5e-5,0)),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,.3,PortPlan.COLUMN_SENSOR,0));
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,List.of(pipe(11,0,1,.03),pipe(12,1,2,.1),pipe(13,2,3,.1),pipe(14,1,4,.1),pipe(15,4,5,.05),cold)),model);
        var before=owned(graph);double energy=ownedEnergy(graph),externalEnergy=0,energyTurnover=0;var external=new double[mw.length];var turnover=new double[mw.length];
        var solver=new PassiveIntervalSolver(model);int[] checks={0};
        for(int second=0;second<20;second++) {
            var result=solver.solve(graph,1,PassiveIntervalSolver.Settings.defaults(),()->checks[0]++);graph=result.graph();
            // An attempt more where the drum's line, shut on the empty drum, is found open at the step's end. A few grams stand in the drum: where
            // one of their phases vanishes a pass can stall, and whether a run meets that point goes with its path. A smaller step passes it.
            assertTrue(result.rejectedSubsteps()<=4,second+" s: "+result.rejectionReasons());
            for(var b:result.boundaries()) {
                var moved=b.moles();for(int c=0;c<moved.length;c++){external[c]+=moved[c];turnover[c]+=Math.abs(moved[c]);}
                externalEnergy+=b.totalEnergyJoule();energyTurnover+=Math.abs(b.totalEnergyJoule());
            }
        }
        assertTrue(checks[0]<40_000,"checks "+checks[0]);
        ConservationAssertions.components(before,owned(graph),external,turnover);ConservationAssertions.energy(energy,ownedEnergy(graph),externalEnergy,energyTurnover);
    }
}
