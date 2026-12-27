package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.solver.StepPhaseRules;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A pipe junction where wash water meets a hydroprocessing separator's gas (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md): 40 mol
 * of hydrogen, 15 of water and 1.3e-4 of heavy oil. A solve left it laid out as water alone, its hydrogen dissolved at 166 K. The phase check's
 * equilibrium at its enthalpy is gas, water and 1e-6 mol of oil; the oil emptied in the junction's own split, whose failure refused the gas
 * too, and the point was accepted without it.
 */
class OilFilmJunctionTest extends PortFixture {
    private static final Object[][] HELD={{"crude_pc04",9.519e-7},{"crude_pc05",2.7524e-5},{"crude_pc06",9.8007e-5},{"crude_pc07",5.348e-7},{"crude_pc08",2.669e-7},{"crude_pc09",2.071e-7},
            {"crude_pc10",1.097e-7},{"crude_pc11",5.338e-8},{"crude_pc12",2.998e-8},{"Nitrogen",8.0302e-4},{"Hydrogen",40.0922},{"HydrogenSulfide",1.66855e-3},{"CarbonMonoxide",2.6479e-2},{"Water",15.42068}};

    @Test void aFilmOfOilLeavesTheJunctionItsGas() {
        double[] held=new double[mw.length],none=new double[mw.length];
        for(var part:HELD)held[index((String)part[0])]=(double)part[1];
        var wet=model.adoptingState(166.14786,92620,none,none,held,null);
        assertEquals(-559980,wet.enthalpy(),600,"the enthalpy the network's junction had");
        int[] refused=new int[1];
        var checked=StepPhaseRules.phaseCheck(model,wet,true,null,refused,0,null,null,NOOP);
        assertEquals(306,checked.temperature(),.5);
        assertEquals(42.4,sum(checked.vaporAmountsView()),.2,"mol of gas");
        assertEquals(13.1,sum(checked.aqueousAmountsView()),.2,"mol of water");
        assertEquals(wet.enthalpy(),checked.enthalpy(),1e-6*Math.abs(wet.enthalpy()),"its enthalpy");
        assertArrayEquals(held,checked.totals(),1e-12,"its amounts");
        assertEquals(0,refused[0]&FluidThermodynamics.phaseBits(checked),"no phase it holds is refused");
    }
    private static double sum(double[] amounts){double sum=0;for(double n:amounts)sum+=n;return sum;}
}
