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
    private record Run(double[] makeup,double[] blowdown,double volume,double concentration,boolean high,boolean held,boolean low) {}

    private static Run run(double volume0,double c0,int decisions,boolean blowdownHeld){return run(volume0,c0,decisions,blowdownHeld,Double.POSITIVE_INFINITY);}
    /** The loop with a makeup line that carries at most {@code line} kg/s (0: a dry line). */
    private static Run run(double volume0,double c0,int decisions,boolean blowdownHeld,double line) {
        var tower=CoolingTower.induced(8,2,2,1);var controls=new TowerControls();
        double water=volume0*DENSITY,salts=c0*water,t=0;var booked=TowerControls.Booked.NONE;
        double[] makeup=new double[decisions],blowdown=new double[decisions];boolean high=false,held=false,low=false;
        for(int k=0;k<decisions;k++) {
            var d=controls.decide(1,tower,TowerLaws.TDS_DEFAULT,new TowerControls.Sample(k,t,water/DENSITY,water,salts,DENSITY),booked,CADENCE,true,blowdownHeld);
            makeup[k]=d.makeup();blowdown[k]=d.blowdown();high|=d.alarms().contains(EquipmentAlarm.HIGH_TDS);held|=d.alarms().contains(EquipmentAlarm.BLOWDOWN_HELD);low|=d.alarms().contains(EquipmentAlarm.LEVEL_LOW);
            // One cadence under the decision: makeup in as far as its line carries, blowdown out at the basin's concentration,
            // evaporation out as pure water.
            double c=water>0?salts/water:0,in=Math.min(d.makeup(),line)*CADENCE,out=Math.min(d.blowdown()*CADENCE,water);
            double outSalts=out*c;
            water+=in-out-EVAPORATION*CADENCE;salts+=in*MAKEUP_SALTS-outSalts;t+=CADENCE;
            booked=new TowerControls.Booked(in/DENSITY,outSalts);
        }
        return new Run(makeup,blowdown,water/DENSITY,salts/water,high,held,low);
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

    /**
     * A step of the level is taken back without overshoot by the paired balance (WP3's lesson (d)), and with no makeup bound
     * (batch 2026-12-10-test-world-utilities, WP1) in its first decision: 28 m³ low, the law asks the whole step over one
     * cadence. A refill that rises raises no LEVEL_LOW.
     */
    @Test void aLowBasinRefillsWithoutAlternating(){
        var r=run(100,550e-6,2000,false);
        var m=r.makeup();
        for(int k=2;k<m.length;k++)assertFalse(m[k]>m[k-1]+1e-9&&m[k-1]<m[k-2]-1e-9,"no alternation at "+k+": "+m[k-2]+", "+m[k-1]+", "+m[k]);
        assertEquals(128,r.volume(),.05);
        assertEquals((128-100)*DENSITY/CADENCE,m[0],.01*(128-100)*DENSITY/CADENCE,"the first plan asks the whole step: no bound");
        assertFalse(r.low(),"a rising refill raises no LEVEL_LOW");
    }

    /**
     * LEVEL_LOW (batch 2026-12-10-test-world-utilities, WP1): below 0.9 of the level and not rising over the last cycle. An
     * empty basin on a line that carries 20 kg/s fills, rising, and raises none; a basin at half its level on a dry makeup line
     * falls by its evaporation and raises it; the water a cycle in transit counts as having come in.
     */
    @Test void levelLowStandsOnlyWhereTheLevelDoesNotRise(){
        assertFalse(run(0,550e-6,200,false,20).low(),"a fill on a small line rises");
        assertTrue(run(64,550e-6,4,false,0).low(),"a dry line under 0.9 of the level");
        var tower=CoolingTower.induced(8,2,2,1);var controls=new TowerControls();
        double water=50*DENSITY;
        controls.decide(1,tower,TowerLaws.TDS_DEFAULT,new TowerControls.Sample(0,0,water/DENSITY,water,0,DENSITY),TowerControls.Booked.NONE,CADENCE,true,false);
        // The basin unchanged over the cycle, its makeup's void took 1 m³ that has not reached it yet: the water came in.
        var d=controls.decide(1,tower,TowerLaws.TDS_DEFAULT,new TowerControls.Sample(1,CADENCE,water/DENSITY,water,0,DENSITY),new TowerControls.Booked(0,0,1,1),CADENCE,true,false);
        assertFalse(d.alarms().contains(EquipmentAlarm.LEVEL_LOW),"the water in transit counts: "+d.alarms());
        // The basin rose by what GIVE gave it, the void took nothing: the basin rises.
        water+=DENSITY;
        d=controls.decide(1,tower,TowerLaws.TDS_DEFAULT,new TowerControls.Sample(2,2*CADENCE,water/DENSITY,water,0,DENSITY),new TowerControls.Booked(1,0,0,0),CADENCE,true,false);
        assertFalse(d.alarms().contains(EquipmentAlarm.LEVEL_LOW),"a basin GIVE fills rises: "+d.alarms());
        // Nothing taken and the basin unchanged: not rising.
        d=controls.decide(1,tower,TowerLaws.TDS_DEFAULT,new TowerControls.Sample(3,3*CADENCE,water/DENSITY,water,0,DENSITY),new TowerControls.Booked(0,0,0,0),CADENCE,true,false);
        assertTrue(d.alarms().contains(EquipmentAlarm.LEVEL_LOW),"nothing came in: "+d.alarms());
        // A last sample that is not the last cycle's (NaN taken): nothing judged.
        d=controls.decide(1,tower,TowerLaws.TDS_DEFAULT,new TowerControls.Sample(4,4*CADENCE,water/DENSITY,water,0,DENSITY),new TowerControls.Booked(0,0,Double.NaN,0),CADENCE,true,false);
        assertFalse(d.alarms().contains(EquipmentAlarm.LEVEL_LOW),"no last cycle's sample: "+d.alarms());
    }

    /**
     * The water in transit (batch 2026-12-10-test-world-utilities, WP1): the unit's makeup reaches the basin a cycle after its
     * void takes it, through GIVE, and GIVE's run into the basin may carry less than the line. An empty basin on a line of
     * 2000 kg/s (10 t a cycle) whose give run carries 400 kg/s: the level law counts GIVE in its inventory, so the void
     * stops once the basin and GIVE hold the level, and the basin fills to its level from GIVE with no overshoot (it
     * stood 82 % over its level in the world before, 185 mm under the spill). GIVE's bound ({@code TowerCut}: two cycles of
     * the plan in force, at least the steady makeup) stops the makeup on the way and lets it resume. No LEVEL_LOW.
     */
    @Test void waterInTransitCountsSoAFillDoesNotOvershoot(){
        var tower=CoolingTower.induced(8,2,2,1);var controls=new TowerControls();
        double level=TowerLaws.level(tower),line=2000,run=400;
        double water=0,salts=0,give=0,plan=0,t=0,most=0;var booked=TowerControls.Booked.NONE;boolean low=false;
        for(int k=0;k<400;k++){
            // The cycle: MAKEUP (what the void took over the last cadence) moves into GIVE; GIVE's bound may stop the makeup.
            double taken=Math.min(plan,line)*CADENCE;give+=taken;
            boolean held=give>TowerCut.HELD_CYCLES*CADENCE*Math.max(plan,TowerLaws.steadyMakeup(tower));
            if(k>0)booked=new TowerControls.Booked(booked.makeupVolume(),booked.blowdownSalts(),taken/DENSITY,give/DENSITY);
            var d=controls.decide(1,tower,TowerLaws.TDS_DEFAULT,new TowerControls.Sample(k,t,water/DENSITY,water,salts,DENSITY),booked,CADENCE,true,false);
            low|=d.alarms().contains(EquipmentAlarm.LEVEL_LOW);
            plan=held?0:d.makeup();
            // One cadence: GIVE gives what it held over the cadence, at most its run; the basin evaporates.
            double gave=Math.min(give,run*CADENCE);give-=gave;
            water+=gave-EVAPORATION*CADENCE;salts+=gave*MAKEUP_SALTS;t+=CADENCE;
            most=Math.max(most,water/DENSITY);
            booked=new TowerControls.Booked(gave/DENSITY,0,0,0);
        }
        System.out.printf(java.util.Locale.ROOT,"TOWER_TRANSIT most=%.3f level=%.3f (%+.3f %%) end=%.3f give=%.1f kg%n",most,level,100*(most-level)/level,water/DENSITY,give);
        assertTrue(most<=1.005*level,"no overshoot over the level: "+most);
        assertEquals(level,water/DENSITY,.01*level,"the basin at its level");
        assertFalse(low,"no LEVEL_LOW on the way");
    }

    /** A held blowdown line: the salts climb; at the most with the basin over 1.1 times its target, HIGH_TDS and BLOWDOWN_HELD. */
    @Test void aHeldBlowdownRaisesBothAlarms(){
        var r=run(128,700e-6,4,true);
        assertTrue(r.held());
        assertTrue(r.high(),"the law asks its most at 700 mg/kg");
        for(double b:r.blowdown())assertEquals(0,b);
    }
}
