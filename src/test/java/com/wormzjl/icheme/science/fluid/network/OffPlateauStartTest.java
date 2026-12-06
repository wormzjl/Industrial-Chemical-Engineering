package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * The start of a flow valve's regulated pass ({@link PassiveStepSolver#offPlateau}, batch
 * 2026-12-04-test-world-pump-control, STOPPED_PARTNER_REVIEW.md section 7), on island 1808's numbers: the open pass choked its
 * outlet valve at 674.02 kg/s on a law flow of 6 686 kg/s, and the feed valve then regulated at 63.40 kg/s. The choked line
 * starts at a law flow equal to its transported flow, off the plateau; a saturated line under its cap, an unsaturated one and
 * a closed one keep the open pass's law flow to the bit.
 */
class OffPlateauStartTest {
    @Test void aLawFlowPastItsCapStartsAtItsTransportedFlow() {
        double cap=674.0215932510523;
        double choked=6685.6886275550005,under=-682.2672976928444,underCap=906;
        double[] law={choked,under,63.40375776046518,0,-2*cap};
        double[] caps={cap,underCap,Double.POSITIVE_INFINITY,cap,cap};
        double[] transported=new double[law.length];for(int i=0;i<law.length;i++)transported[i]=PassiveStepSolver.saturated(law[i],caps[i]);
        assertEquals(674.0215923519585,transported[0],1e-6,"the open pass's choked flow, at its cap");
        assertTrue(PassiveStepSolver.saturationSlope(choked,cap)<1e-8,"on the plateau: slope "+PassiveStepSolver.saturationSlope(choked,cap));
        double[] start=PassiveStepSolver.offPlateau(law,transported);
        assertEquals(transported[0],start[0],"the choked line starts at its transported flow");
        assertEquals(618.08,PassiveStepSolver.saturated(start[0],cap),.01,"which carries 618 kg/s");
        assertTrue(PassiveStepSolver.saturationSlope(start[0],cap)>.45,"off the plateau: slope "+PassiveStepSolver.saturationSlope(start[0],cap));
        assertEquals(transported[4],start[4],"past its cap the other way too");
        assertTrue(start[4]<0&&Math.abs(start[4])<cap,"the reverse start keeps its sign, under its cap");
        assertEquals(under,start[1],"a saturated line under its cap keeps its law flow");
        assertEquals(law[2],start[2],"an unsaturated line keeps its law flow");
        assertEquals(0,start[3],"a closed line stays closed");
        assertEquals(choked,law[0],"the open pass's flows are not written");
        // The test needs no cap: a law flow stands past its cap exactly where it is 2^(1/8) times its transported flow.
        for(double r:new double[]{.5,.99,1.01,2,10}){double q=PassiveStepSolver.saturated(r*cap,cap);
            assertEquals(r>1,PassiveStepSolver.offPlateau(new double[]{r*cap},new double[]{q})[0]==q,"past the cap at "+r+" caps");}
    }
}
