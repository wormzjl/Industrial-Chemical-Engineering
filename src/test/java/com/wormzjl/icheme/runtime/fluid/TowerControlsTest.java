package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.CoolingTower;
import com.wormzjl.icheme.science.fluid.network.TowerLaws;
import org.junit.jupiter.api.Test;

/**
 * The tower basin's loops (steam generation batch, WP7) on a basin of their own arithmetic: a 10 MW tower (two 8 m cells,
 * 128 m³ basin) evaporating 3.64 kg/s, the model's value at 10 MW ({@code TowerLawsTest.aTenMegawattTowerOnTheModel}), its
 * makeup at 220 mg/kg of dissolved salts, every decision held for one cadence and each loop paired with the flow it booked.
 */
class TowerControlsTest {
    private static final double EVAPORATION=3.64,MAKEUP_SALTS=220e-6,DENSITY=995,CADENCE=5;
    private record Run(double[] makeup,double[] blowdown,double volume,double concentration,boolean high,boolean held) {}

    private static Run run(double volume0,double c0,int decisions,boolean blowdownHeld) {
        var tower=CoolingTower.induced(8,2,2,1);var controls=new TowerControls();
        double water=volume0*DENSITY,salts=c0*water,t=0;var booked=TowerControls.Booked.NONE;
        double[] makeup=new double[decisions],blowdown=new double[decisions];boolean high=false,held=false;
        for(int k=0;k<decisions;k++) {
            var d=controls.decide(1,tower,TowerLaws.TDS_DEFAULT,new TowerControls.Sample(k,t,water/DENSITY,water,salts,DENSITY),booked,CADENCE,true,blowdownHeld);
            makeup[k]=d.makeup();blowdown[k]=d.blowdown();high|=d.alarms().contains(EquipmentAlarm.HIGH_TDS);held|=d.alarms().contains(EquipmentAlarm.BLOWDOWN_HELD);
            // One cadence under the decision: makeup in, blowdown out at the basin's concentration, evaporation out as pure water.
            double c=salts/water,in=d.makeup()*CADENCE,out=Math.min(d.blowdown()*CADENCE,water);
            double outSalts=out*c;
            water+=in-out-EVAPORATION*CADENCE;salts+=in*MAKEUP_SALTS-outSalts;t+=CADENCE;
            booked=new TowerControls.Booked(in/DENSITY,outSalts);
        }
        return new Run(makeup,blowdown,water/DENSITY,salts/water,high,held);
    }

    /** From the level and concentration it holds, the basin stays there: 550 mg/kg, blowdown E/1.5 and makeup E + B, no alternation. */
    @Test void aTenMegawattBasinHoldsItsLevelAndItsTarget(){
        // Two days of process time, from a basin at its level with intake water.
        var r=run(128,MAKEUP_SALTS,2*86400/(int)CADENCE,false);
        int n=r.makeup().length;
        assertEquals(128,r.volume(),.01,"the level");
        assertEquals(550e-6,r.concentration(),550e-6*.01,"the target");
        double b=EVAPORATION/1.5;
        assertEquals(b,r.blowdown()[n-1],b*.01,"the blowdown");
        assertEquals(EVAPORATION+b,r.makeup()[n-1],(EVAPORATION+b)*.01,"the makeup");
        // No alternation: over the last hundred decisions the makeup moves by less than 0.1 %.
        for(int k=n-100;k<n;k++)assertEquals(r.makeup()[n-1],r.makeup()[k],r.makeup()[n-1]*1e-3,"makeup "+k);
        assertFalse(r.high(),"no HIGH_TDS on the way");
    }

    /** A step of the level is taken back without overshoot by the paired balance (WP3's lesson (d)). */
    @Test void aLowBasinRefillsWithoutAlternating(){
        var r=run(100,550e-6,2000,false);
        var m=r.makeup();
        for(int k=2;k<m.length;k++)assertFalse(m[k]>m[k-1]+1e-9&&m[k-1]<m[k-2]-1e-9&&m[k-1]<TowerLaws.mostMakeup(CoolingTower.induced(8,2,2,1))-1e-9,"no alternation at "+k+": "+m[k-2]+", "+m[k-1]+", "+m[k]);
        assertEquals(128,r.volume(),.05);
    }

    /** A held blowdown line: the salts climb; at the most with the basin over 1.1 times its target, HIGH_TDS and BLOWDOWN_HELD. */
    @Test void aHeldBlowdownRaisesBothAlarms(){
        var r=run(128,700e-6,4,true);
        assertTrue(r.held());
        assertTrue(r.high(),"the law asks its most at 700 mg/kg");
        for(double b:r.blowdown())assertEquals(0,b);
    }
}
