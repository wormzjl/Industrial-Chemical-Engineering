package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.machine.CentrifugalPump;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A pocket no source drives at the mint (batch 2026-11-24-test-world-desalter, F6, the test world's crude train at the crude's
 * opening, reduced): a 4 bar water supply into a stopped pump (its connection closed), beyond it two junctions of placed-line
 * gas at 2 bar, the upper 10 m higher, then a 1 atm void. Nothing can enter the two junctions: the stopped pump passes nothing
 * and a void sends nothing, so they carry nothing at any pressure up to the void's. The physical root is the top of that
 * range, the pocket drained into the void: its built gas at the void's pressure and the head from it. Solved as unknowns they
 * fell to the range's floor, the balance's hull floor, a thousandth of the supply's 4 bar, 400 Pa, from where the step's Newton
 * left the numerical box; kept at the mint's round 0 they held the supply's 4 bar water. Built below the void's pressure, or
 * sealed at both ends, the pocket keeps the state it was built with.
 */
class UndrivenPocketMintTest extends PortFixture {
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(5,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);

    private PassiveNetwork pocket(FluidThermodynamics.State gas,boolean sealed) {
        var supply=waterSupply(4e5);
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,supply,PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,supply,PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,0,gas,PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(4,10,gas,PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(5,0,nitrogenAt(101325),PassiveNetwork.NodeKind.VOID));
        var pipes=List.of(new PassiveNetwork.Pipe(11,0,1,LINE),new PassiveNetwork.Pipe(12,1,2,LINE,stopped()),new PassiveNetwork.Pipe(13,2,3,LINE),
                sealed?new PassiveNetwork.Pipe(14,3,4,LINE,stopped()):new PassiveNetwork.Pipe(14,3,4,LINE));
        return PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
    }

    private static FlowControl.Machine stopped(){return new FlowControl.Machine(new CentrifugalPump(.02,50,.7,1475),0,true);}

    @Test void aPocketOpenToAVoidRestsAtTheVoidsPressure() {
        var gas=nitrogenAt(2e5);var minted=pocket(gas,false);
        assertEquals(4e5,minted.reservoirs().get(1).state().pressure(),1,"the suction junction stands at its supply's pressure");
        double rho=gas.mass()/gas.volume();
        for(int i=2;i<=3;i++) {
            var s=minted.reservoirs().get(i).state();double z=minted.reservoirs().get(i).elevation();
            assertEquals(101325-rho*PassiveStepSolver.GRAVITY*z,s.pressure(),1,"junction "+minted.reservoirs().get(i).id()+" rests at the void's pressure and the head from it (2 bar built, 400 Pa as the hull's floor)");
            assertTrue(FluidThermodynamics.holdsPhase(s,FluidThermodynamics.GAS)&&s.condensedVolume()==0,"junction "+minted.reservoirs().get(i).id()+" holds its built gas, not the supply's water");
            assertEquals(gas.mass(),s.mass(),1e-9*gas.mass(),"junction "+minted.reservoirs().get(i).id()+" keeps its built content");
            assertEquals(gas.temperature(),s.temperature(),1e-6,"at its built temperature");
        }
    }

    @Test void aPocketBelowItsReceiverKeepsItsPressure() {
        // Half an atmosphere under the 1 atm void: nothing can enter, and it is still at its own pressure (a root of its range).
        var gas=nitrogenAt(5e4);var minted=pocket(gas,false);
        for(int i=2;i<=3;i++)assertSame(gas,minted.reservoirs().get(i).state(),"junction "+minted.reservoirs().get(i).id()+" below the void's pressure keeps its built gas, at "
                +minted.reservoirs().get(i).state().pressure()+" Pa");
    }

    @Test void aSealedPocketKeepsItsBuiltState() {
        var gas=nitrogenAt(2e5);var minted=pocket(gas,true);
        for(int i=2;i<=3;i++)assertSame(gas,minted.reservoirs().get(i).state(),"junction "+minted.reservoirs().get(i).id()+" sealed between two stopped pumps keeps its built gas, at "
                +minted.reservoirs().get(i).state().pressure()+" Pa");
    }
}
