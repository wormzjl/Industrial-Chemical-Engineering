package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.solute.TagSet;
import org.junit.jupiter.api.Test;

/** An outlet gives no compound below {@link PassiveIntervalSolver#TRACE_FLUSH_FRACTION} of its stream; its account keeps it (batch 2026-12-31-hold-17039). */
class PortPlanTest {
    private static PortPlan plan(double[] moles,TagSet tags){return new PortPlan(1,1,2,350,moles,SolidInventory.EMPTY,Double.NaN,tags);}

    @Test void aTraceUnderTheLimitIsNotGivenNorItsTags() {
        var account=new double[]{100,2e-22,5e-23,5.3e-317,0};
        var given=plan(account,TagSet.of(new double[][]{{1,2,3,4,0},{-5,6,-7,8,0}},5,new boolean[]{false,true}));
        assertArrayEquals(new double[]{100,2e-22,0,0,0},given.moles());
        assertArrayEquals(new double[]{100,2e-22,5e-23,5.3e-317,0},account,"the caller's own amounts stand");
        assertArrayEquals(new double[]{1,2,0,0,0},given.tags().kg()[0],1e-300);
        assertArrayEquals(new double[]{-5,6,0,0,0},given.tags().kg()[1],1e-300);
        assertEquals(given,given.at(Double.NaN),"a plan of a plan is the same");
    }
    /** A stock that passes on 93 % of itself a cycle and takes in water: what washes out of it stops at the limit, and every mole is given or still there. */
    @Test void aStockRenewedForFourHundredCyclesNeverGivesAVanishingAmount() {
        double water=1000,trace=1,given=0,least=Double.POSITIVE_INFINITY;
        for(int cycle=0;cycle<400;cycle++) {
            var moles=plan(new double[]{water,trace},null).moles();
            assertTrue(moles[1]==0||moles[1]>=PassiveIntervalSolver.TRACE_FLUSH_FRACTION*(water+trace),"cycle "+cycle+" gives "+moles[1]);
            if(moles[1]>0)least=moles[1];
            water-=.93*moles[0];trace-=.93*moles[1];given+=.93*moles[1];
            water+=.93*1000;
        }
        assertEquals(1,given+trace,1e-12);
        assertTrue(trace>1e-23&&trace<1e-21&&least>=1e-21,"the stock keeps "+trace+", the last given was "+least);
    }
}
