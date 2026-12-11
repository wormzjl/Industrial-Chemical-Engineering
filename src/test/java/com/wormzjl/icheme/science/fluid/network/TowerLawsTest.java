package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import org.junit.jupiter.api.Test;

/** A cooling tower basin's makeup and blowdown laws (steam generation batch, plan section 3.8; WP7). */
class TowerLawsTest {
    /** The default and the range: a saved 0 reads 550 mg/kg; the bounds scale with the tower's declared loading. */
    @Test void theTargetAndTheBounds(){
        assertEquals(550e-6,TowerLaws.target(0));
        assertEquals(800e-6,TowerLaws.target(800e-6));
        assertTrue(TowerLaws.settable(0));
        assertTrue(TowerLaws.settable(TowerLaws.TDS_MIN)&&TowerLaws.settable(TowerLaws.TDS_MAX));
        assertFalse(TowerLaws.settable(100e-6)||TowerLaws.settable(6000e-6));
        var tower=CoolingTower.induced(8,2,2,1);
        assertEquals(256,tower.referenceWater(),1e-12);
        assertEquals(.02*256,TowerLaws.mostBlowdown(tower),1e-12);
        assertEquals(tower.basinVolume(),TowerLaws.level(tower),1e-12);
        assertEquals(128,TowerLaws.level(tower),1e-12);
    }

    /** The tower's dissolved solids count hardness (a basin does not boil), the dissolved salts and the chlorides as sodium chloride. */
    @Test void theTowersDissolvedSolids(){
        assertEquals(220e-6,TowerLaws.tds(110e-6,110e-6,0,0),1e-18);
        assertEquals(1e-3+58.443/35.453*(2e-4+1e-4),TowerLaws.tds(0,1e-3,2e-4,1e-4),1e-15);
        assertEquals(0,TowerLaws.tds(-1,0,0,0));
    }

    /**
     * The blowdown is the salts' flow over their concentration, from 0 to its most: at 2.5 cycles the steady blowdown is
     * {@code E/1.5}; HIGH_TDS stands at the most with the basin 10 % over its target.
     */
    @Test void theBlowdownLaw(){
        var tower=CoolingTower.induced(8,2,2,1);
        double c=550e-6,b=2.7;
        assertEquals(b,TowerLaws.blowdown(b*c,c,tower),1e-12);
        assertEquals(0,TowerLaws.blowdown(0,c,tower));
        assertEquals(TowerLaws.mostBlowdown(tower),TowerLaws.blowdown(100*c,c,tower),1e-12);
        assertEquals(4.1/1.5,TowerLaws.steadyBlowdown(4.1,2.5),1e-12);
        assertTrue(TowerLaws.high(TowerLaws.mostBlowdown(tower),1.11*c,c,tower));
        assertFalse(TowerLaws.high(TowerLaws.mostBlowdown(tower),1.09*c,c,tower));
        assertFalse(TowerLaws.high(1,2*c,c,tower));
        // The makeup has no bound of its own (batch 2026-12-10-test-world-utilities, WP1): its line sets what arrives.
        assertEquals(1000,TowerLaws.makeup(1,1000),1e-12);
        assertEquals(1e6,TowerLaws.makeup(1000,1000),1e-6,"no bound however large the decision");
        assertEquals(0,TowerLaws.makeup(-1,1000));
        assertEquals(0,TowerLaws.makeup(Double.NaN,1000));
        // The steady makeup at the most, the give account's floor: the reference duty's evaporation, all latent, plus the most blowdown.
        assertEquals(tower.referenceDuty()/TowerLaws.LATENT+TowerLaws.mostBlowdown(tower),TowerLaws.steadyMakeup(tower),1e-12);
        assertEquals(9.50,TowerLaws.steadyMakeup(tower),.01,"two 8 m cells");
    }

    /**
     * Plan 3.8's numbers on the game's model [measured, printed for the review]: a 10 MW tower (two 8 m cells, 2 m fill,
     * leaving water at 298.15 K) on water returning at 308.15 K. The plan's 4.1 kg/s is 10 MW as latent heat alone; Merkel's
     * rating with a Lewis number of one gives what the fill evaporates at the declared ambient (298.15 K, RH 0.5).
     */
    @Test void aTenMegawattTowerOnTheModel(){
        var model=FluidTestSupport.networkModel();
        var tower=CoolingTower.induced(8,2,2,1);
        var amounts=new double[model.componentCount()];amounts[amounts.length-1]=1;
        double perMole=model.flashTP(308.15,101325,amounts,()->{}).mass();
        double flow=239;
        amounts[amounts.length-1]=flow/perMole;
        var feed=model.flashTP(308.15,101325,amounts,()->{});
        var rates=TowerExchange.spray(model,tower,feed);
        double duty=rates.coolingDutyWatt(),evaporation=rates.waterLoss(),blowdown=TowerLaws.steadyBlowdown(evaporation,2.5);
        System.out.printf(java.util.Locale.ROOT,"WP7_TEN_MW flow=%.1f duty=%.4e evaporation=%.4f blowdown=%.4f makeup=%.4f outlet=%.3f%n",
                flow,duty,evaporation,blowdown,evaporation+blowdown,rates.fill().outletTemperature());
        assertTrue(duty>8e6&&duty<12e6,"about 10 MW: "+duty);
        assertTrue(evaporation>0&&evaporation<4.5,"at most the latent share: "+evaporation);
    }
}
