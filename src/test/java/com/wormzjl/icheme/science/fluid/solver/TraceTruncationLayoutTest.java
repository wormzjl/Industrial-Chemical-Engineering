package com.wormzjl.icheme.science.fluid.solver;

import static org.junit.jupiter.api.Assertions.*;
import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.thermo.PhaseSupport;
import com.wormzjl.icheme.science.thermo.TraceTruncationPolicy;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import com.wormzjl.icheme.science.fluid.thermo.TestPhases;

/**
 * The frozen per-component phase support and the node layout it reduces. The cutoff-0 cases are the
 * statement the whole work package rests on: the off switch is the pre-truncation path, not a very
 * small cutoff.
 */
class TraceTruncationLayoutTest {
    private static final String PACKAGE=FluidMaterialCatalog.NETWORK_PACKAGE;
    private final FluidThermodynamics model=FluidThermodynamics.forNetwork(MaterialCatalog.bundled(),PACKAGE);

    /** A wet crude at conditions that carry all three phases, which is the gameplay regime. */
    private FluidThermodynamics.State wetCrude(double temperature,double pressure) {
        double[] n=com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.worldCrude();
        n[com.wormzjl.icheme.science.material.MaterialTestBasis.NITROGEN]=.1;n[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK]=.2;
        return model.flashTP(temperature,pressure,n,()->{});
    }
    private static byte[] support(FluidThermodynamics.State seed,double cutoff) {
        return PhaseLayout.support(seed,null,TraceTruncationPolicy.of(cutoff),null);
    }
    /** A component's support between the oil liquid and the vapour (W3b: the masks are slot bits; the aqueous bit aside). */
    private static PhaseSupport kind(byte support) {
        int bits=support&(PhaseLayout.LIQUID|PhaseLayout.VAPOR);
        return bits==0?PhaseSupport.ABSENT:bits==PhaseLayout.LIQUID?PhaseSupport.LIQUID_ONLY:bits==PhaseLayout.VAPOR?PhaseSupport.VAPOR_ONLY:PhaseSupport.BOTH;
    }
    /** The slots the layout carries (the off switch's support of any present component). */
    private static int active(FluidThermodynamics.State seed) {
        int bits=0;for(byte b:support(seed,0))bits|=b;return bits;
    }
    /** W3b: the omitted (component, slot) unknowns of {@code support} against the carried slots {@code active}. */
    private static int omittedSlots(byte[] support,int active) {
        int n=0;for(byte b:support)if(b!=0)n+=Integer.bitCount(active)-Integer.bitCount(b&0xff);return n;
    }
    /** W3b: the components a support reduces (held in fewer than every carried slot). */
    private static int reduced(byte[] support,int active) {
        int n=0;for(byte b:support)if(b!=0&&(b&0xff)!=active)n++;return n;
    }
    /** The compounds (water, the last entry, aside) of {@code value}. */
    private static int count(byte[] support,PhaseSupport value) {
        int n=0;for(int i=0;i<support.length-1;i++)if(kind(support[i])==value)n++;return n;
    }

    @Test void supportFollowsTheSeedCompositionsAndNothingElse() {
        var seed=wetCrude(350,101325);
        double[] l=TestPhases.liquid(seed),v=TestPhases.vapor(seed);double nl=Arrays.stream(l).sum(),nv=Arrays.stream(v).sum();
        assertTrue(nl>0&&nv>0,"fixture must be two-phase");
        double na=Arrays.stream(seed.amountsView(FluidThermodynamics.AQUEOUS)).sum(),smallest=Math.min(na>0?na:Double.POSITIVE_INFINITY,Math.min(nl,nv));
        for(double cutoff:new double[]{1e-6,1e-5}) {
            var support=support(seed,cutoff);
            assertEquals(l.length+1,support.length,"the compounds and water");
            for(int i=0;i<l.length;i++) {
                boolean liquidTrace=l[i]<cutoff*smallest,vaporTrace=v[i]<cutoff*smallest;
                var expected=l[i]+v[i]==0?PhaseSupport.ABSENT
                        :liquidTrace&&!vaporTrace?PhaseSupport.VAPOR_ONLY
                        :vaporTrace&&!liquidTrace?PhaseSupport.LIQUID_ONLY:PhaseSupport.BOTH;
                assertEquals(expected,kind(support[i]),"component "+i+" at cutoff "+cutoff);
            }
            // The gameplay basis really does have vapour-side heavy ends to drop; a cutoff that
            // omitted nothing would make every other assertion here vacuous.
            assertTrue(count(support,PhaseSupport.LIQUID_ONLY)>0,"cutoff "+cutoff+" omitted no vapour trace");
        }
        // A cutoff that reaches both phases of a component keeps both: the reference cannot say
        // which phase such a component belongs to, so it is not the reference's decision to make.
        assertEquals(PhaseSupport.BOTH,PhaseSupport.of(1e-9,1e-9,1e-6));
        assertEquals(PhaseSupport.LIQUID_ONLY,PhaseSupport.of(1e-3,1e-9,1e-6));
        assertEquals(PhaseSupport.VAPOR_ONLY,PhaseSupport.of(1e-9,1e-3,1e-6));
        assertEquals(PhaseSupport.BOTH,PhaseSupport.of(1e-9,1e-9,0));
    }

    @Test void theOffSwitchIsThePreTruncationLayoutBitForBit() {
        var seed=wetCrude(350,101325);
        var off=support(seed,0);
        for(int i=0;i<off.length-1;i++)
            assertEquals(TestPhases.liquid(seed)[i]+TestPhases.vapor(seed)[i]==0?PhaseSupport.ABSENT:PhaseSupport.BOTH,kind(off[i]));
        var reference=new PhaseLayout(model,seed);
        var explicit=new PhaseLayout(model,seed,null,null,off);
        assertEquals(reference.size(),explicit.size());
        assertEquals(reference.componentBalanceCount(),explicit.componentBalanceCount());
        assertEquals(0,explicit.singlePhaseComponentCount());
        assertArrayEquals(reference.encode(seed),explicit.encode(seed),0,"encode must be bitwise identical");
        double[] n=PhaseLayout.totalAmounts(seed);
        double[] a=new double[reference.size()],b=new double[explicit.size()];
        var x=reference.encode(seed);
        reference.residual(seed,n,seed.internalEnergy(),seed.volume(),Double.NaN,a,0,x);
        explicit.residual(seed,n,seed.internalEnergy(),seed.volume(),Double.NaN,b,0,x);
        assertArrayEquals(a,b,0,"residual must be bitwise identical");
    }

    @Test void aReducedLayoutLosesOneUnknownAndOneRowPerOmittedPhase() {
        var seed=wetCrude(350,101325);
        var full=new PhaseLayout(model,seed);
        for(double cutoff:new double[]{1e-6,1e-5}) {
            var support=support(seed,cutoff);
            int active=active(seed),omitted=omittedSlots(support,active);
            var layout=new PhaseLayout(model,seed,null,null,support);
            assertEquals(reduced(support,active),layout.singlePhaseComponentCount());
            assertEquals(full.size()-omitted,layout.size(),"one unknown per omitted phase");
            // Square: the component balances, the water balance, the energy and volume closures and
            // the water/partial-pressure rows are untouched, so the rows it loses are exactly the
            // equilibrium rows of the components it reduced.
            assertEquals(full.componentBalanceCount(),layout.componentBalanceCount());
            double[] residual=new double[layout.size()];
            layout.residual(layout.decode(layout.encode(seed),0),PhaseLayout.totalAmounts(seed),
                    seed.internalEnergy(),seed.volume(),Double.NaN,residual,0,layout.encode(seed));
            assertTrue(Arrays.stream(residual).allMatch(Double::isFinite));
        }
    }

    @Test void theOmittedPhaseIsExactlyZeroAndTheComponentTotalIsExact() {
        var seed=wetCrude(350,101325);
        var support=support(seed,1e-5);
        var layout=new PhaseLayout(model,seed,null,null,support);
        var decoded=layout.decode(layout.encode(seed),0);
        double[] l=TestPhases.liquid(decoded),v=TestPhases.vapor(decoded),before=PhaseLayout.totalAmounts(seed),after=PhaseLayout.totalAmounts(decoded);
        int checked=0;
        // W3b: water is a compound of the layout like any other (it was a free-water slot carried apart, which the decode
        // returned to the last ulp); its split between the liquids and the vapour is a phase split like theirs, its total
        // exact with theirs.
        for(int i=0;i<support.length;i++) {
            if(kind(support[i])==PhaseSupport.LIQUID_ONLY){assertEquals(0,v[i],0,"vapour of component "+i);checked++;}
            if(kind(support[i])==PhaseSupport.VAPOR_ONLY){assertEquals(0,l[i],0,"liquid of component "+i);checked++;}
        }
        assertTrue(checked>0);
        // Folding an omitted trace into the retained phase is a phase-split approximation and never a
        // material one: the balance rows subtract the same totals the untruncated layout would.
        for(int i=0;i<before.length;i++)assertEquals(before[i],after[i],Math.max(1e-30,4*Math.ulp(before[i])),"total of component "+i);
    }

    @Test void aTruncatedInventorySolveReachesTheSameTemperaturePressureAndTotals() {
        double[] n=com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.worldCrude();
        // W3b: 1 mol of water, so the aqueous liquid is at both states (with 0.2 mol it holds 6e-4 mol at 350 K and none at
        // 351 K and 105 kPa: the step crosses water's dew point, which a layout of fixed phases does not follow).
        n[com.wormzjl.icheme.science.material.MaterialTestBasis.NITROGEN]=.1;n[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK]=1.0;
        var seed=model.flashTP(350,101325,n,()->{});var target=model.flashTP(351,105000,n,()->{});
        var layout=new PhaseLayout(model,seed,null,null,support(seed,1e-5));
        assertTrue(layout.singlePhaseComponentCount()>0);
        var equations=layout.wallClosure(n,target.internalEnergy(),target.volume(),Double.NaN);
        var solved=SparseNewton.solve(equations,layout.encode(seed),new SparseNewton.Settings(30,1e-10,1e-6,24),()->{});
        var actual=layout.decode(solved.variables(),0);
        assertEquals(target.temperature(),actual.temperature(),1e-3);
        assertEquals(target.pressure(),actual.pressure(),10);
        assertArrayEquals(n,PhaseLayout.totalAmounts(actual),1e-10);
    }

    @Test void aTraceThatCrossesTheReinsertionThresholdIsPutBackIntoBothPhases() {
        var equilibrium=wetCrude(350,101325);
        double[] l=TestPhases.liquid(equilibrium),v=TestPhases.vapor(equilibrium);
        // Methane is genuinely volatile here, so an artificial state that holds all of it in the
        // liquid is exactly the situation reactivation exists for: the seed says VAPOR is a trace,
        // the converged fugacity coefficients say it is not.
        int methane=0;
        assertTrue(v[methane]/Arrays.stream(v).sum()>1e-4,"fixture must have real methane vapour");
        l[methane]+=v[methane];v[methane]=0;
        var seed=TestPhases.state(model,equilibrium.temperature(),equilibrium.pressure(),l,v,
                TestPhases.waterLiquid(equilibrium),TestPhases.waterVapor(equilibrium));
        var policy=TraceTruncationPolicy.of(1e-6);
        var support=PhaseLayout.support(seed,null,policy,null);
        assertEquals(PhaseSupport.LIQUID_ONLY,kind(support[methane]));
        var layout=new PhaseLayout(model,seed,null,null,support);
        boolean[] promoted=new boolean[support.length];
        assertTrue(layout.reactivate(seed,policy,promoted)>0);
        assertTrue(promoted[methane],"methane must be reactivated");
        // Idempotent: a component already promoted is not counted again, which is what makes the
        // active-set loop's support sequence monotone and finite.
        assertEquals(0,layout.reactivate(seed,policy,promoted));
        // A promoted component comes back as BOTH on the next pass, seeded at the equilibrium ratio
        // the same expression states, and the unknown count grows back by one per component.
        var next=PhaseLayout.support(seed,null,policy,promoted);
        assertEquals(PhaseSupport.BOTH,kind(next[methane]));
        var restored=new PhaseLayout(model,seed,null,null,next);
        int restoredSlots=0;
        for(int i=0;i<next.length;i++)if(promoted[i])restoredSlots+=Integer.bitCount(next[i]&0xff)-Integer.bitCount(support[i]&0xff);
        assertEquals(layout.size()+restoredSlots,restored.size(),"one unknown back per restored slot");
        var decoded=restored.decode(restored.encode(seed),0);
        assertTrue(TestPhases.vapor(decoded)[methane]>0,"the restored phase must be seeded, not left at zero");
        assertEquals(l[methane],TestPhases.liquid(decoded)[methane]+TestPhases.vapor(decoded)[methane],1e-12*l[methane]);
        // The off switch reactivates nothing, because it omits nothing.
        assertEquals(0,new PhaseLayout(model,seed).reactivate(seed,TraceTruncationPolicy.OFF,new boolean[support.length]));
    }

    @Test void anEquilibriumStateReactivatesNothingItJustTruncated() {
        var seed=wetCrude(350,101325);
        var policy=TraceTruncationPolicy.of(1e-6);
        var support=PhaseLayout.support(seed,null,policy,null);
        var layout=new PhaseLayout(model,seed,null,null,support);
        assertTrue(layout.singlePhaseComponentCount()>0);
        // A state the support was derived from satisfies the equilibrium relation the reinsertion
        // test uses, so every omitted fraction is below the cutoff and none reaches ten times it.
        assertEquals(0,layout.reactivate(seed,policy,new boolean[support.length]),
                "a converged equilibrium point must not oscillate the support");
    }

    @Test void theNetworkCutoffIsCappedWellBelowTheColumnsAndZeroIsAccepted() {
        assertEquals(1e-5,FluidThermodynamics.MAX_TRACE_CUTOFF_MOLE_FRACTION);
        assertTrue(FluidThermodynamics.MAX_TRACE_CUTOFF_MOLE_FRACTION<TraceTruncationPolicy.MAX_CUTOFF_MOLE_FRACTION);
        var catalog=MaterialCatalog.bundled();
        assertEquals(TraceTruncationPolicy.OFF,
                FluidThermodynamics.forNetwork(catalog,PACKAGE,100,0).traceTruncation());
        assertEquals(1e-6,FluidThermodynamics.forNetwork(catalog,PACKAGE,100,1e-6).traceTruncation().cutoffMoleFraction());
        for(double refused:new double[]{1.1e-5,1e-4,1e-2,-1e-9,Double.NaN})
            assertThrows(IllegalArgumentException.class,
                    ()->FluidThermodynamics.forNetwork(catalog,PACKAGE,100,refused),"cutoff "+refused);
        // The column keeps its own ceiling, which is a thousand times larger.
        assertDoesNotThrow(()->TraceTruncationPolicy.of(1e-2));
    }

    @Test void freeWaterAndHeadspaceRegimesAreOutsideTheCutoffsReach() {
        // A nearly liquid-full vessel (the small-headspace regime) and a dry one: the water unknowns,
        // the water equilibrium row and the partial-pressure closure belong to the regime state, not
        // to the hydrocarbon trace support, so the cutoff may not move any of them.
        double[] wet=com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.worldCrude();
        wet[com.wormzjl.icheme.science.material.MaterialTestBasis.NITROGEN]=.001;wet[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK]=.2;
        double[] dry=Arrays.copyOf(wet,com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK+1);dry[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK]=0;
        for(double[] n:new double[][]{wet,dry})for(double pressure:new double[]{101325,1_500_000}) {
            var seed=model.flashTP(320,pressure,n,()->{});
            var full=new PhaseLayout(model,seed);
            var reduced=new PhaseLayout(model,seed,null,null,support(seed,1e-5));
            assertEquals(full.componentBalanceCount(),reduced.componentBalanceCount());
            assertEquals(full.size()-omittedSlots(support(seed,1e-5),active(seed)),reduced.size());
            var reference=full.decode(full.encode(seed),0);
            var decoded=reduced.decode(reduced.encode(seed),0);
            assertEquals(TestPhases.waterLiquid(reference),TestPhases.waterLiquid(decoded),0);
            assertEquals(TestPhases.waterVapor(reference),TestPhases.waterVapor(decoded),0);
            // W3b: the hydrocarbons' partial pressure is no unknown of its own any more (steam is in the vapour's cubic).
            assertEquals(reference.pressure(),decoded.pressure(),0);
            assertEquals(reference.temperature(),decoded.temperature(),0);
        }
    }

    /**
     * Fault 12 (batch 2026-12-23-test-world-hydroprocessing): the cold separator full of hot hydrogen while its loop fills, and the first mist the
     * cooler's line carries into it, 1e-9 of the moles: the start point of the step that was refused. The gas holds the lighter cuts at 1e-9 to
     * 2e-7, under the cutoff there and hundreds of times the whole mist. The layout reads the mist at the size the seed holds it.
     */
    @Test void aMistInAGasIsNotGivenWhatTheGasHolds() {
        double gas=27500,mist=1.031e-9*gas;
        var y=composition(java.util.Map.ofEntries(java.util.Map.entry("Water",7.183e-6),java.util.Map.entry("crude_pc05",1.168e-6),java.util.Map.entry("crude_pc04",1.578e-6),java.util.Map.entry("crude_pc03",1.968e-7),
                java.util.Map.entry("crude_pc02",6.286e-8),java.util.Map.entry("crude_pc01",1.412e-8),java.util.Map.entry("crude_pc06",1.329e-10),java.util.Map.entry("HydrogenSulfide",5.984e-8),
                java.util.Map.entry("N-pentane",3.057e-9),java.util.Map.entry("Isopentane",2.165e-9),java.util.Map.entry("N-butane",1.891e-9),java.util.Map.entry("Methane",5.188e-11)),gas);
        var x=composition(java.util.Map.ofEntries(java.util.Map.entry("Water",3.653e-4),java.util.Map.entry("crude_pc05",.5521),java.util.Map.entry("crude_pc04",.3778),java.util.Map.entry("crude_pc03",.01413),
                java.util.Map.entry("crude_pc02",1.164e-3),java.util.Map.entry("crude_pc01",6.485e-5),java.util.Map.entry("crude_pc06",7.959e-5),java.util.Map.entry("HydrogenSulfide",1.367e-5),
                java.util.Map.entry("N-pentane",7.815e-6),java.util.Map.entry("Isopentane",4.566e-6),java.util.Map.entry("N-butane",2.028e-6),java.util.Map.entry("Methane",2.185e-9)),mist);
        var seed=model.state(421.67991,4600950.06,y,x,new double[y.length]);
        var support=PhaseLayout.support(model,seed,null,null);
        var layout=new PhaseLayout(model,seed,null,null,support);
        var read=layout.decode(layout.encode(seed),0);
        assertEquals(mist,Arrays.stream(read.liquidAmountsView()).sum(),1e-5*mist,"what the layout moves is under the cutoff of either phase, a compound");
        for(var id:java.util.List.of("crude_pc03","crude_pc01","N-pentane","HydrogenSulfide"))assertEquals(PhaseSupport.BOTH,kind(support[model.components().indexOf(id)]),id);
        // and it still leaves out what neither phase would miss: 2e-9 of the mist is methane
        assertEquals(PhaseSupport.VAPOR_ONLY,kind(support[model.components().indexOf("Methane")]));
    }
    /** {@code moles} of a mixture of these mole fractions, the rest hydrogen. */
    private double[] composition(java.util.Map<String,Double> fractions,double moles) {
        double[] n=new double[model.componentCount()];double rest=1;
        for(var e:fractions.entrySet()){n[model.components().indexOf(e.getKey())]=e.getValue()*moles;rest-=e.getValue();}
        n[model.components().indexOf("Hydrogen")]=rest*moles;return n;
    }
}
