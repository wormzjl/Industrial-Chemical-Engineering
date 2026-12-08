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
 * left the numerical box; kept at the mint's round 0 they held the supply's 4 bar water.
 *
 * <p>Batch 2026-12-08-flow-valve-pocket-hold, O4: a junction holds nothing a placement put there, whatever it was built on,
 * so the pocket's junctions are placeholders on the ambient (1 atm nitrogen at 298.15 K), not on their built 2 bar or 0.5 bar
 * gas: open to the void, at the void's pressure and the ambient's head from it; built below the void's pressure the same;
 * sealed at both ends, the ambient itself. Before, the pocket kept its built gas, at its rest or at its own pressure.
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

    /** The pocket's junctions rest on the ambient at the void's pressure and the ambient's head from it, as placeholders. */
    private void restsOnTheAmbient(PassiveNetwork minted,String built) {
        var ambient=nitrogenAt(101325);double rho=ambient.mass()/ambient.volume();
        for(int i=2;i<=3;i++) {
            var node=minted.reservoirs().get(i);var s=node.state();double z=node.elevation();
            assertTrue(node.inventory().placeholder(),"junction "+node.id()+" is a placeholder");
            assertEquals(101325-rho*PassiveStepSolver.GRAVITY*z,s.pressure(),1,"junction "+node.id()+" rests at the void's pressure and the ambient's head from it ("+built+" built, 400 Pa as the hull's floor)");
            assertTrue(FluidThermodynamics.holdsPhase(s,FluidThermodynamics.GAS)&&s.condensedVolume()==0,"junction "+node.id()+" holds the ambient's gas, not the supply's water");
            assertEquals(ambient.temperature(),s.temperature(),1e-6,"at the ambient's temperature");
        }
    }

    @Test void aPocketOpenToAVoidRestsAtTheVoidsPressure() {
        var minted=pocket(nitrogenAt(2e5),false);
        assertEquals(4e5,minted.reservoirs().get(1).state().pressure(),1,"the suction junction stands at its supply's pressure");
        restsOnTheAmbient(minted,"2 bar");
    }

    @Test void aPocketBuiltBelowItsReceiverRestsOnTheAmbient() {
        // Built half an atmosphere under the 1 atm void: what it was built on is no fact, so it rests as the open pocket does.
        restsOnTheAmbient(pocket(nitrogenAt(5e4),false),"0.5 bar");
    }

    @Test void aSealedPocketHoldsTheAmbient() {
        var ambient=nitrogenAt(101325);var minted=pocket(nitrogenAt(2e5),true);
        for(int i=2;i<=3;i++) {
            var node=minted.reservoirs().get(i);var s=node.state();
            assertTrue(node.inventory().placeholder(),"junction "+node.id()+" is a placeholder");
            assertEquals(ambient.pressure(),s.pressure(),1e-6,"junction "+node.id()+" sealed between two stopped pumps holds the ambient, at its pressure");
            assertEquals(ambient.mass(),s.mass(),1e-9*ambient.mass(),"junction "+node.id()+" holds the ambient's gas");
        }
    }
}
