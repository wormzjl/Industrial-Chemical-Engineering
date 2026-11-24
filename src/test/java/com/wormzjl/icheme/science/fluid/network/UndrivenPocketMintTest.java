package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.machine.CentrifugalPump;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A pocket no source drives keeps the state it was built with at the mint (batch 2026-11-24-test-world-desalter, F6, the test
 * world's crude train at the crude's opening, reduced): a 4 bar water supply into a stopped pump (its connection closed), beyond
 * it two junctions of placed-line gas at 1 atm, then a 1 atm void. Nothing can enter the two junctions: the stopped pump passes
 * nothing and a void sends nothing, so their inflow is zero at every pressure below the void's and the balance cannot state
 * them. They keep their built gas, not the mint's round 0 (the supply's 4 bar water, decision D55, a start for the balance's
 * pressures and no answer; a junction's buffer is no material, D46). Solved as unknowns, they fell to the balance's hull floor,
 * a thousandth of the supply's 4 bar, 400 Pa, from where the step's Newton left the numerical box; kept at round 0, they stood
 * as 4 bar liquid water behind the stopped pump, and the first step refused them below 1 Pa.
 */
class UndrivenPocketMintTest extends PortFixture {
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(5,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);

    @Test void aPocketBehindAStoppedPumpKeepsItsBuiltState() {
        var supply=waterSupply(4e5);var gas=nitrogenAt(101325);
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,supply,PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,supply,PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,0,gas,PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(4,10,gas,PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(5,0,gas,PassiveNetwork.NodeKind.VOID));
        var pump=new FlowControl.Machine(new CentrifugalPump(.02,50,.7,1475),0,true);
        var pipes=List.of(new PassiveNetwork.Pipe(11,0,1,LINE),new PassiveNetwork.Pipe(12,1,2,LINE,pump),new PassiveNetwork.Pipe(13,2,3,LINE),
                new PassiveNetwork.Pipe(14,3,4,LINE));
        var minted=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
        assertEquals(4e5,minted.reservoirs().get(1).state().pressure(),1,"the suction junction stands at its supply's pressure");
        for(int i=2;i<=3;i++)assertSame(gas,minted.reservoirs().get(i).state(),"junction "+minted.reservoirs().get(i).id()+" behind the stopped pump keeps its built gas, at "
                +minted.reservoirs().get(i).state().pressure()+" Pa");
    }
}
