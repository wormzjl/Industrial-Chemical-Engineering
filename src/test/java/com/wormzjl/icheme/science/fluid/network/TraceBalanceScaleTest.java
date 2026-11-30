package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A balance row is stated no finer than the step resolves an amount (batch 2026-11-30-trace-floor, WP1;
 * {@link PhaseLayout#BALANCE_RESOLUTION}): in a layout that resolves traces (a liquid-full seed), a component's row is scaled by
 * its own amount, but not below 1e-5 of the node's amount (1e-10 in the package's first form; BUNDLED_241_CRAWL_REVIEW.md). Bundled random seed 241 held at island 26 from tick 3,224 on an
 * iteration limit at 2.26e-4 in tank id 7's water balance row, scaled by its water, 6.6e-15 of the tank's amount (2.7e-11 mol in about 4,040 mol of liquid)
 * (REMAINING_HOLDS_REVIEW.md). The lane's island ran on its own 21-compound axis, which the report does not name, so the
 * rigs below are of the trace's shape on the network model's crude pseudo-components: a 1 m3 tank full of oil and a 1 m3
 * tank of the same oil with 290.8 mol of free water (tank id 9's), at the committed temperature and pressure of tick 3,224.
 */
class TraceBalanceScaleTest {
    private static final Runnable NOOP=()->{};
    private static final double T=304.53739973410416,P=294468.18904691836;
    private final FluidThermodynamics model=FluidTestSupport.networkModel();
    private final int water=model.components().indexOf("Water"),nitrogen=model.components().indexOf("Nitrogen"),methane=model.components().indexOf("Methane");
    /** Tank id 7's 19 compound amounts at the committed tick (tmp/holds-locate/bundled-241-report.txt), mol. */
    private static final double[] TANK_7={19.887635138750664,4.736835151054065,42.12964053954126,25.89760178124584,88.53677791285621,66.1532919694885,
            97.66942891690628,661.437398718192,489.82638771985717,468.35013103717404,416.41140974779995,346.1108480173036,291.8094934553368,244.78433602775246,
            240.91890844863414,262.8137279325668,118.03833606806221,59.66824485841922,32.3465943091917};
    private static double sum(double[] v){double s=0;for(double x:v)s+=x;return s;}
    /** The oil: tank id 7's amounts in order on the network model's crude pseudo-components (the last takes what is left). */
    private double[] oil() {
        var pcs=new ArrayList<Integer>();for(int c=0;c<model.componentCount();c++)if(model.components().get(c).startsWith("crude_pc"))pcs.add(c);
        assertFalse(pcs.isEmpty(),"the network model has crude pseudo-components");
        double[] n=new double[model.componentCount()];
        for(int i=0;i<TANK_7.length;i++)n[pcs.get(Math.min(i,pcs.size()-1))]+=TANK_7[i];
        return n;
    }
    /** {@code n} scaled to fill {@code volume} m3 at (T, P). */
    private FluidThermodynamics.State charge(double[] n,double volume) {
        var unit=model.flashTP(T,P,n,NOOP);double[] m=n.clone();for(int i=0;i<m.length;i++)m[i]*=volume/unit.volume();
        return model.flashTP(T,P,m,NOOP);
    }

    @Test void aTraceRowIsFlooredAtTheResolutionAndABulkRowKeepsItsOwnAmount() {
        assertEquals(1e-5,PhaseLayout.BALANCE_RESOLUTION,1e-20);
        double[] n=oil();double total=sum(n);
        n[methane]=1e-4*total;n[water]=1e-18*total;
        var liquid=model.flashTP(T,P,n,NOOP);
        assertEquals(0,liquid.vaporVolume(),"the seed is liquid-full");
        var layout=new PhaseLayout(model,liquid);
        assertEquals(1e-4*total,layout.componentScale(methane),1e-15*total,"a component at 1e-4 of the node keeps its own amount");
        assertEquals(PhaseLayout.BALANCE_RESOLUTION*layout.amountScale(),layout.componentScale(water),1e-20*total,"a trace at 1e-18 is floored at 1e-5 of the node");
        // A seed with a gas space does not resolve traces: both rows at the node's amount, as before.
        double[] g=n.clone();g[nitrogen]=200;
        var gas=model.flashTP(T,101325,g,NOOP);
        assertTrue(gas.vaporVolume()/gas.volume()>=.01,"the seed has a gas space");
        var open=new PhaseLayout(model,gas);
        assertEquals(open.amountScale(),open.componentScale(methane));assertEquals(open.amountScale(),open.componentScale(water));
    }

    @Test void twoTanksOfTheTraceShapeStepTheirIntervalWithNoIterationLimit() {
        // A tank full of oil and a tank of the same oil with free water (id 9 held 290.8 mol in 1 m3), joined by a 20 mm pipe
        // (its length is not in the report: 1 m), at one height and one pressure: what reaches the first tank is a trace.
        double[] wet=oil();wet[water]=290.806562848086;
        var before=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(7,0,charge(oil(),1)),new PassiveNetwork.Reservoir(9,0,charge(wet,1))),
                List.of(new PassiveNetwork.Pipe(4,0,1,new PipeResistance.Geometry(1,.02,PipeResistance.DEFAULT_ROUGHNESS_METRES,0))));
        var result=new PassiveIntervalSolver(model).solve(before,8,PassiveIntervalSolver.Settings.defaults(),NOOP);
        assertEquals(8,result.advancedSeconds(),1e-9,"the 8 s interval completes");
        for(var reason:result.rejectionReasons().keySet())assertFalse(reason.contains("iteration limit"),"no rejection on the Newton iteration limit: "+result.rejectionReasons());
        // The interval's ledger: owned after - owned before = the boundary transfers, component by component.
        double[] external=new double[model.componentCount()];
        for(var b:result.boundaries())for(int c=0;c<external.length;c++)external[c]+=b.moles()[c];
        for(int c=0;c<external.length;c++) {
            double a=0,b=0;for(var node:before.reservoirs())a+=node.inventory().moles()[c];for(var node:result.graph().reservoirs())b+=node.inventory().moles()[c];
            assertEquals(a+external[c],b,1e-12*Math.max(1e-300,Math.max(a,b)),"component "+c+" ledger");
        }
    }
}
