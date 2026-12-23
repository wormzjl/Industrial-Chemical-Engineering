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
    private record Run(double[] makeup,double[] blowdown,double[] volumes,boolean[] lows,double volume,double concentration,boolean high,boolean held) {
        /** LEVEL_LOW at any decision. */
        boolean low(){for(boolean l:lows)if(l)return true;return false;}
        /** The decisions whose LEVEL_LOW differs from the plain rule (D2): the basin under 0.9 of {@code level}. */
        int mismatched(double level){int n=0;for(int k=0;k<lows.length;k++)if(lows[k]!=volumes[k]<.9*level)n++;return n;}
    }

    private static Run run(double volume0,double c0,int decisions,boolean blowdownHeld){return run(volume0,c0,decisions,blowdownHeld,Double.POSITIVE_INFINITY);}
    /** The loop with a makeup line that carries at most {@code line} kg/s (0: a dry line). */
    private static Run run(double volume0,double c0,int decisions,boolean blowdownHeld,double line) {
        var tower=CoolingTower.induced(8,2,2,1);var controls=new TowerControls();
        double water=volume0*DENSITY,salts=c0*water,t=0,feed=0,drain=0;var booked=TowerControls.Booked.NONE;
        double[] makeup=new double[decisions],blowdown=new double[decisions],volumes=new double[decisions];boolean[] lows=new boolean[decisions];boolean high=false,held=false;
        for(int k=0;k<decisions;k++) {
            var d=controls.decide(1,tower,TowerLaws.TDS_DEFAULT,new TowerControls.Sample(k,t,water/DENSITY,water,salts,DENSITY),booked,feed,drain,CADENCE,true,blowdownHeld);
            feed=d.makeup();drain=d.blowdown();
            makeup[k]=d.makeup();blowdown[k]=d.blowdown();high|=d.alarms().contains(EquipmentAlarm.HIGH_TDS);held|=d.alarms().contains(EquipmentAlarm.BLOWDOWN_HELD);
            volumes[k]=water/DENSITY;lows[k]=d.alarms().contains(EquipmentAlarm.LEVEL_LOW);
            // One cadence under the decision: makeup in as far as its line carries, blowdown out at the basin's concentration,
            // evaporation out as pure water.
            double c=water>0?salts/water:0,in=Math.min(d.makeup(),line)*CADENCE,out=Math.min(d.blowdown()*CADENCE,water);
            double outSalts=out*c;
            water+=in-out-EVAPORATION*CADENCE;salts+=in*MAKEUP_SALTS-outSalts;t+=CADENCE;
            booked=new TowerControls.Booked(in/DENSITY,outSalts);
        }
        return new Run(makeup,blowdown,volumes,lows,water/DENSITY,salts/water,high,held);
    }

    /**
     * From the level and concentration it holds, the basin stays there: 550 mg/kg, blowdown E/1.5 and makeup E + B, and both rates
     * stand there ({@link com.wormzjl.icheme.runtime.control.InventoryControl#steady}).
     */
    @Test void aTenMegawattBasinHoldsItsLevelAndItsTarget(){
        // Two days of process time, from a basin at its level with intake water.
        var r=run(128,MAKEUP_SALTS,2*86400/(int)CADENCE,false);
        int n=r.makeup().length;
        assertEquals(128,r.volume(),.01,"the level");
        assertEquals(550e-6,r.concentration(),550e-6*.01,"the target");
        double b=EVAPORATION/1.5;
        assertEquals(b,r.blowdown()[n-1],b*.01,"the blowdown");
        assertEquals(EVAPORATION+b,r.makeup()[n-1],(EVAPORATION+b)*.01,"the makeup");
        // The rates stand: over the last ten thousand decisions they move past the valves' deadband at most ten times (none as built),
        // with the level within a thousandth of its set.
        int moves=0,drains=0;double off=0;
        for(int k=n-10000;k<n;k++){if(UnitCut.moved(r.makeup()[k-1],r.makeup()[k],0))moves++;if(UnitCut.moved(r.blowdown()[k-1],r.blowdown()[k],0))drains++;off=Math.max(off,Math.abs(r.volumes()[k]/128-1));}
        System.out.println("TOWER_STANDS in 10000 decisions: makeup moves="+moves+" blowdown moves="+drains+" level off by at most "+off);
        assertTrue(moves<=10&&drains<=10,"the rates stand: "+moves+" and "+drains+" moves in 10000 decisions");
        assertTrue(off<=1.1e-3,"the level within a thousandth: "+off);
        assertFalse(r.high(),"no HIGH_TDS on the way");
    }

    /**
     * A step of the level is taken back without overshoot by the paired balance (WP3's lesson (d)), and with no makeup bound
     * (batch 2026-12-10-test-world-utilities, WP1) in its first decision: 28 m³ low, the law asks the whole step over one
     * cadence. LEVEL_LOW stands at the first decision (100 m³, under 0.9 of 128) and clears with the level.
     */
    @Test void aLowBasinRefillsWithoutAlternating(){
        var r=run(100,550e-6,2000,false);
        var m=r.makeup();
        for(int k=2;k<m.length;k++)assertFalse(m[k]>m[k-1]+1e-9&&m[k-1]<m[k-2]-1e-9,"no alternation at "+k+": "+m[k-2]+", "+m[k-1]+", "+m[k]);
        assertEquals(128,r.volume(),.05);
        assertEquals((128-100)*DENSITY/CADENCE,m[0],.01*(128-100)*DENSITY/CADENCE,"the first plan asks the whole step: no bound");
        assertTrue(r.lows()[0],"LEVEL_LOW at 100 m³");
        assertEquals(0,r.mismatched(128),"LEVEL_LOW exactly under 0.9 of the level");
        assertFalse(r.lows()[r.lows().length-1],"none at the level");
    }

    /**
     * LEVEL_LOW, a plain level alarm (the owner's decision D2, batch 2026-12-10-test-world-utilities): it stands at a decision
     * exactly where the basin is under 0.9 of its level (115.2 of 128 m³), whatever flows in. An empty basin on a line that
     * carries 20 kg/s raises it while it fills and clears it at 115.2 m³; a basin at half its level on a dry makeup line keeps
     * it; a basin at 120 m³ on a dry line falls by its evaporation and blowdown (about 0.03 m³ a decision) and raises it at 115.2 m³. A tower
     * without a makeup line holds the player's level and raises none.
     */
    @Test void levelLowIsAPlainLevelAlarm(){
        var fill=run(0,550e-6,3000,false,20);
        assertTrue(fill.lows()[0],"an empty basin");
        assertEquals(0,fill.mismatched(128),"a fill on a small line: LEVEL_LOW exactly under 0.9 of the level");
        assertEquals(128,fill.volume(),.13,"the fill reaches the level");
        var dry=run(64,550e-6,4,false,0);
        assertTrue(dry.lows()[0]&&dry.lows()[3],"a dry line under 0.9 of the level");
        var falling=run(120,550e-6,400,false,0);
        assertFalse(falling.lows()[0],"120 m³, over 0.9 of the level");
        assertTrue(falling.lows()[399],"under 0.9 of the level: "+falling.volume());
        assertEquals(0,falling.mismatched(128),"a falling basin: LEVEL_LOW from 115.2 m³ on");
        var tower=CoolingTower.induced(8,2,2,1);
        var d=new TowerControls().decide(1,tower,TowerLaws.TDS_DEFAULT,new TowerControls.Sample(0,0,50,50*DENSITY,0,DENSITY),TowerControls.Booked.NONE,0,0,CADENCE,false,false);
        assertFalse(d.alarms().contains(EquipmentAlarm.LEVEL_LOW),"no makeup line: the player's level: "+d.alarms());
    }

    /**
     * The water in transit (batch 2026-12-10-test-world-utilities, WP1): the unit's makeup reaches the basin a cycle after its
     * void takes it, through GIVE, and GIVE's run into the basin may carry less than the line. An empty basin on a line of
     * 2000 kg/s (10 t a cycle) whose give run carries 400 kg/s: the level law counts GIVE in its inventory, so the void
     * stops once the basin and GIVE hold the level, and the basin fills to its level from GIVE with no overshoot (it
     * stood 82 % over its level in the world before, 185 mm under the spill). GIVE's bound ({@code TowerCut}: three cycles of
     * the plan in force, at least the steady makeup) stops the makeup on the way and lets it resume. LEVEL_LOW stands while
     * the basin is under 0.9 of its level, the water in GIVE not counted, and at none after.
     */
    @Test void waterInTransitCountsSoAFillDoesNotOvershoot(){
        var tower=CoolingTower.induced(8,2,2,1);var controls=new TowerControls();
        double level=TowerLaws.level(tower),line=2000,run=400;
        double water=0,salts=0,give=0,plan=0,t=0,most=0;var booked=TowerControls.Booked.NONE;int mismatched=0;boolean low=false,lowAtLevel=false,reached=false;
        for(int k=0;k<400;k++){
            // The cycle: MAKEUP (what the void took over the last cadence) moves into GIVE; GIVE's bound may stop the makeup.
            double taken=Math.min(plan,line)*CADENCE;give+=taken;
            boolean held=give>TowerCut.HELD_CYCLES*CADENCE*Math.max(plan,TowerLaws.steadyMakeup(tower));
            if(k>0)booked=new TowerControls.Booked(booked.makeupVolume(),booked.blowdownSalts(),give/DENSITY);
            var d=controls.decide(1,tower,TowerLaws.TDS_DEFAULT,new TowerControls.Sample(k,t,water/DENSITY,water,salts,DENSITY),booked,plan,0,CADENCE,true,false);
            boolean lowNow=d.alarms().contains(EquipmentAlarm.LEVEL_LOW);
            if(lowNow!=water/DENSITY<.9*level)mismatched++;
            reached|=water/DENSITY>=level*(1-1e-3);low|=lowNow;lowAtLevel|=reached&&lowNow;
            plan=held?0:d.makeup();
            // One cadence: GIVE gives what it held over the cadence, at most its run; the basin evaporates.
            double gave=Math.min(give,run*CADENCE);give-=gave;
            water+=gave-EVAPORATION*CADENCE;salts+=gave*MAKEUP_SALTS;t+=CADENCE;
            most=Math.max(most,water/DENSITY);
            booked=new TowerControls.Booked(gave/DENSITY,0,0);
        }
        System.out.printf(java.util.Locale.ROOT,"TOWER_TRANSIT most=%.3f level=%.3f (%+.3f %%) end=%.3f give=%.1f kg%n",most,level,100*(most-level)/level,water/DENSITY,give);
        assertTrue(most<=1.005*level,"no overshoot over the level: "+most);
        assertEquals(level,water/DENSITY,.01*level,"the basin at its level");
        assertTrue(low,"LEVEL_LOW while the basin fills");
        assertEquals(0,mismatched,"LEVEL_LOW exactly under 0.9 of the level");
        assertFalse(lowAtLevel,"none once the level is reached");
    }

    /** A held blowdown line: the salts climb; at the most with the basin over 1.1 times its target, HIGH_TDS and BLOWDOWN_HELD. */
    @Test void aHeldBlowdownRaisesBothAlarms(){
        var r=run(128,700e-6,4,true);
        assertTrue(r.held());
        assertTrue(r.high(),"the law asks its most at 700 mg/kg");
        for(double b:r.blowdown())assertEquals(0,b);
    }
}
