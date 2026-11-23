package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * A fitted bypass's share on numbers ({@link ExchangerRelay#mixing}, HEAT_CONTROL_PLAN.md section 10, batch
 * 2026-11-23-drum-island-hold): the share that puts the legs' mix, {@code s h_p + (1 - s) h_b}, on the target, clamped
 * with its limit; the duty's target; the low limit on a cooled side; the share standing where the legs do not differ.
 * The product curve is liquid water's line, 4185 J/kg/K about 0 J/kg at 300 K.
 */
class ExchangerMixingShareTest {
    private static final double CP=4185;
    /** A straight liquid line from 250 to 450 K: h = cp (T - 300). */
    private static final HeatCurve LINE=new HeatCurve(new double[]{CP*(250-300),CP*(450-300)},new double[]{250,450},new double[]{1000,1000});
    private static double h(double t){return CP*(t-300);}
    private static HeatControl outlet(double t,double low){return new HeatControl(HeatControl.Target.OUTLET_TEMPERATURE,t,low,.75);}

    @Test void theShareMixesTheLegsOnTheTarget() {
        // Heated: the passage leaves at 357.34 K, the bypass at 293.15 K, the target 338.55 K (step 0's settled station).
        var heated=ExchangerRelay.mixing(outlet(338.55,0),h(357.34),h(293.15),13.67,LINE,.7);
        double mix=heated.share()*h(357.34)+(1-heated.share())*h(293.15);
        System.out.printf(Locale.ROOT,"MS heated: share %.6f %s, mix %.6f K%n",heated.share(),heated.limit(),300+mix/CP);
        assertEquals((338.55-293.15)/(357.34-293.15),heated.share(),1e-12,"the share is the target's place between the legs");
        assertEquals(338.55,300+mix/CP,1e-9,"the mix stands on the target");
        assertEquals(HeatControl.Limit.NONE,heated.limit());
        // Cooled: the passage leaves at 310 K, the bypass at 360 K, the target 330 K.
        var cooled=ExchangerRelay.mixing(outlet(330,0),h(310),h(360),5,LINE,.5);
        assertEquals(.6,cooled.share(),1e-12,"a cooled side: (330 - 360) / (310 - 360)");
        // Past either end: the share at its stop, the limit says which.
        var high=ExchangerRelay.mixing(outlet(370,0),h(357.34),h(293.15),13.67,LINE,.7);
        assertEquals(1,high.share());assertEquals(HeatControl.Limit.HIGHEST,high.limit(),"a target past the passage takes all of it");
        var low=ExchangerRelay.mixing(outlet(290,0),h(357.34),h(293.15),13.67,LINE,.7);
        assertEquals(0,low.share());assertEquals(HeatControl.Limit.LOWEST,low.limit(),"a target past the bypass shuts the passage");
    }
    @Test void aDutyAndTheLowLimitAndAStandingShare() {
        // A duty of 2.594 MW on 13.67 kg/s heated: h_b + Q / F.
        var duty=ExchangerRelay.mixing(new HeatControl(HeatControl.Target.DUTY,2_594_000,0,.75),h(357.34),h(293.15),13.67,null,.7);
        assertEquals(2_594_000/13.67/(h(357.34)-h(293.15)),duty.share(),1e-12,"the duty's share: Q / (F (h_p - h_b))");
        // The same duty on a cooled side moves the mix down.
        var cooledDuty=ExchangerRelay.mixing(new HeatControl(HeatControl.Target.DUTY,100_000,0,.75),h(310),h(360),5,null,.5);
        assertEquals(100_000/5.0/(h(360)-h(310)),cooledDuty.share(),1e-12,"a cooled duty: the mix 20 kJ/kg under the bypass");
        // Cooled, the target 315 K under a low limit of 325 K: the mix held at the limit.
        var held=ExchangerRelay.mixing(outlet(315,325),h(310),h(360),5,LINE,.5);
        assertEquals(.7,held.share(),1e-12,"the low limit: (325 - 360) / (310 - 360)");assertEquals(HeatControl.Limit.LOW_LIMIT,held.limit());
        // In manual the low limit holds too; a heated side has none.
        var manual=ExchangerRelay.mixing(new HeatControl(HeatControl.Target.MANUAL,0,325,.9),h(310),h(360),5,LINE,.5);
        assertEquals(.7,manual.share(),1e-12,"manual 0.9 held at the low limit");assertEquals(HeatControl.Limit.LOW_LIMIT,manual.limit());
        assertEquals(.9,ExchangerRelay.mixing(new HeatControl(HeatControl.Target.MANUAL,0,0,.9),h(310),h(360),5,null,.5).share(),"manual without a limit");
        // The legs within 1 J/kg: the share stands (a stopped partner, no heat).
        var still=ExchangerRelay.mixing(outlet(330,0),h(300)+.5,h(300),5,LINE,.42);
        assertEquals(.42,still.share());assertEquals(HeatControl.Limit.NONE,still.limit());
        assertEquals(.9,ExchangerRelay.mixing(new HeatControl(HeatControl.Target.MANUAL,0,0,.9),h(300),h(300),5,null,.42).share(),"manual stands on its own share");
    }
}
