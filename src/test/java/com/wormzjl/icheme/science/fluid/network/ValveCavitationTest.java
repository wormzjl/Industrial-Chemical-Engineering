package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.PipeObservation.Cavitation.*;

/**
 * A flowing liquid valve's noise regime (batch 2026-11-10-custom-shader-system; owner 2026-11-10, option A): by
 * σ = (P1 − Pv) / (P1 − P2), plain above 1 / x_Fz, cavitating at or below it with the outlet above Pv, flashing with the
 * outlet below Pv.
 */
class ValveCavitationTest extends PortFixture {
    @Test void theRegimeFollowsSigma() {
        double p1=1e6,pv=3170,x=StepObservations.VALVE_INCIPIENT;
        // σ = 5: plain; σ = 1.66: cavitating; the outlet below Pv: flashing.
        assertEquals(PLAIN,StepObservations.regime(pv,8e5,p1-(p1-8e5)/x));
        assertEquals(CAVITATING,StepObservations.regime(pv,4e5,p1-(p1-4e5)/x));
        assertEquals(FLASHING,StepObservations.regime(pv,2e3,p1-(p1-2e3)/x));
        assertEquals(NONE,StepObservations.regime(Double.POSITIVE_INFINITY,4e5,0),"no vapour pressure, no read");
        // The onset: σ = 1 / x_Fz exactly cavitates.
        double p2=p1-x*(p1-pv);
        assertEquals(CAVITATING,StepObservations.regime(pv,p2,p1-(p1-p2)/x));
    }

    @Test void aWaterValveReadsItsDropAndItsTemperature() {
        assertEquals(PLAIN,cavitation(298.15,1e6,8e5),"cold water, 1 to 0.8 MPa: σ ≈ 5");
        assertEquals(CAVITATING,cavitation(298.15,1e6,4e5),"cold water, 1 to 0.4 MPa: σ ≈ 1.7");
        assertEquals(FLASHING,cavitation(423.15,1e6,3e5),"water at 150 °C (Pv 476 kPa) let down to 0.3 MPa");
    }

    /**
     * What wears the trim besides particles (batch 2026-11-28-engine-equipment-tweaks, CONTROL_VALVE_DAMAGE_PLAN.md), on the
     * solver's row: a cold water letdown's σ = (P1 − Pv)/(P1 − P2), water's Pv at 25 °C 3.17 kPa; a valve that cavitates above
     * the highest incipient damage (σ_id 1.917) reads none.
     */
    @Test void aCavitatingValveReadsItsSigmaWhereItCanDamage() {
        var row=row(water(298.15,1e6),2e5,List.of(LINE),PassiveNetwork.PhasePort.BULK,PassiveNetwork.NodeKind.GENERATOR);
        assertEquals(CAVITATING,row.cavitation());
        double p1=row.firstPressure()+row.valveDrop();
        assertEquals((p1-3170)/row.valveDrop(),row.valveWear().sigma(),1e-3,"σ at 1.0 to 0.2 MPa: "+row.valveWear());
        assertEquals(0,row.valveWear().liquidShare());
        // 1.0 to 0.5 MPa: σ ≈ 2, cavitating (σ ≤ 1 / x_Fz) but above σ_id at any pressure: no read.
        var mild=row(water(298.15,1e6),5e5,List.of(LINE),PassiveNetwork.PhasePort.BULK,PassiveNetwork.NodeKind.GENERATOR);
        assertEquals(CAVITATING,mild.cavitation());
        assertTrue(Double.isNaN(mild.valveWear().sigma()),"σ "+mild.valveWear());
    }

    /**
     * A flashing valve reads the stream it passes at its outlet pressure: water at 150 °C (632 kJ/kg) let down to 0.3 MPa
     * flashes 3.27 % by mass (steam tables: h_f 561, h_fg 2164 kJ/kg; steam 1.65, water 932 kg/m³), at its mass flow in the
     * first section's 50 mm bore, not the 100 mm line after it.
     */
    @Test void aFlashingValveReadsItsOutletStreamInItsOwnBore() {
        var sections=List.of(new PipeResistance.Geometry(1,.05,.000045,0),new PipeResistance.Geometry(4,.1,.000045,0));
        var row=row(water(423.15,1e6),3e5,sections,PassiveNetwork.PhasePort.BULK,PassiveNetwork.NodeKind.GENERATOR);
        assertEquals(FLASHING,row.cavitation());
        var w=row.valveWear();
        double x=.0327,specific=x/1.65+(1-x)/932;
        assertEquals(1-x,w.liquidShare(),.005,"the liquid's mass share: "+w);
        assertEquals(x/1.65/specific,w.vapourShare(),.01,"the vapour's volume share");
        double speed=row.massFlow()*specific/(Math.PI*.05*.05/4);
        assertEquals(speed,w.mixtureSpeed(),.05*speed,"in the valve's own bore");
        assertTrue(Double.isNaN(w.sigma()));
    }

    /** A valve on a drum's gas port passes nitrogen and water vapour, though the drum holds water: no liquid, no flashing wear. */
    @Test void aValveOnADrumsGasPortPassesNoLiquid() {
        var row=row(waterUnderNitrogen(.5,5e5),1e5,List.of(LINE),PassiveNetwork.PhasePort.VAPOR,PassiveNetwork.NodeKind.RESERVOIR);
        assertEquals(FLASHING,row.cavitation(),"a donor holding gas reads its own pressure as Pv");
        assertEquals(0,row.valveWear().liquidShare(),"the stream it passes: "+row.valveWear());
        assertTrue(row.valveWear().vapourShare()>.999);
        assertEquals(0,com.wormzjl.icheme.science.integrity.ErosionLaw.flashing(row.valveWear().vapourShare(),row.valveWear().liquidShare(),row.valveWear().mixtureSpeed()));
    }

    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(5,.05,.000045,0);

    private FluidThermodynamics.State water(double t,double p) {
        double[] n=new double[mw.length];n[water]=1;
        return model.flashTP(t,p,n,NOOP);
    }

    /** The cavitation the solver reads on a valve from water at {@code t} and {@code p1} into a void at {@code p2}. */
    private PassiveStepSolver.PipeObservation.Cavitation cavitation(double t,double p1,double p2) {
        var row=row(water(t,p1),p2,List.of(LINE),PassiveNetwork.PhasePort.BULK,PassiveNetwork.NodeKind.GENERATOR);
        // The row's pressures include the valve's drop; its own drop is the node's pressure less the line's, nearly all of it.
        assertEquals(p1-p2,row.valveDrop(),.02*(p1-p2),"the valve's own drop, not the line's loss after it");
        return row.cavitation();
    }

    /** The row of a 0.5 kg/s control valve from {@code supply} (a node of {@code kind}, drawn at {@code port}) into a void at {@code p2}. */
    private PassiveStepSolver.PipeObservation row(FluidThermodynamics.State supply,double p2,List<PipeResistance.Geometry> sections,PassiveNetwork.PhasePort port,PassiveNetwork.NodeKind kind) {
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,supply,kind),new PassiveNetwork.Reservoir(2,0,waterSupply(p2),PassiveNetwork.NodeKind.VOID));
        var valve=new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,.5,new java.util.UUID(1,1),1);
        var pipe=new PassiveNetwork.Pipe(10,0,1,sections,valve,0,null,port,PassiveNetwork.PhasePort.BULK);
        var row=new PassiveStepSolver(model).solve(new PassiveNetwork(nodes,List.of(pipe)),.1,NOOP).observations().getFirst();
        assertTrue(row.flowing()&&row.massFlow()>0,"the valve passes flow");
        return row;
    }
}
