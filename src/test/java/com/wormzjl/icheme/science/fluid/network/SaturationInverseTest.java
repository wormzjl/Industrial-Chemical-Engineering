package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The cap's inverse ({@link PassiveStepSolver#unsaturated}, batch 2026-11-23-drum-island-hold): a job start takes a saturating
 * connection's law flow from the committed transported flow. Round trip through {@link PassiveStepSolver#saturated} at
 * law flows of 0.001 to 10 caps: to 1e-12 relative where {@code 1 - (q/c)^8} stands above the floor, within 1.3e-7 of the
 * cap past it, and bit for bit at a thousandth of the cap.
 */
class SaturationInverseTest {
    @Test void theInverseCarriesTheTransportedFlowBack() {
        double cap=.2172;
        for(double r:new double[]{.001,.1,.5,1,2,5,10}) for(double sign:new double[]{1,-1}) {
            double law=sign*r*cap,q=PassiveStepSolver.saturated(law,cap),back=PassiveStepSolver.unsaturated(q,cap),again=PassiveStepSolver.saturated(back,cap);
            double x=Math.abs(q)/cap,x8=x*x*x*x*x*x*x*x;
            System.out.printf(Locale.ROOT,"SI r %.3f sign %+.0f: law %.12g, carried %.12g (1 - (q/c)^8 = %.3g), inverse %.12g (%.3g of the law), carried again %.12g (%.3g relative)%n",
                    r,sign,law,q,1-x8,back,back/law-1,again,again/q-1);
            assertEquals(Math.signum(law),Math.signum(back),"the inverse keeps the sign at r "+r);
            if(1-x8>PassiveStepSolver.SATURATION_FLOOR)assertEquals(q,again,1e-12*Math.abs(q),"the round trip at r "+r);
            else{assertEquals(cap,Math.abs(again),1.3e-7*cap,"past the floor the start carries the cap at r "+r);assertTrue(Math.abs(back)<=5.63*cap,"at most 5.62 caps at r "+r);}
        }
        double q=.001*cap;
        assertEquals(q,PassiveStepSolver.unsaturated(q,cap),"a thousandth of the cap keeps its bits");
        assertEquals(q,PassiveStepSolver.saturated(q,cap),"and the law carries it bit for bit");
        assertEquals(.5,PassiveStepSolver.unsaturated(.5,Double.POSITIVE_INFINITY),"no cap, no change");
    }
}
