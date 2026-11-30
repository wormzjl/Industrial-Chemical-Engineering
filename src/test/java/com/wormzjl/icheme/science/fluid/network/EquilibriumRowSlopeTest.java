package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.material.PilotCryogenicTestCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The equilibrium rows' entries in a node's own columns are their closed form ({@link PhaseLayout#equilibriumEntries};
 * batch 2026-11-30-hold-trace-0380). Cold random seed 6 held because junction 1 of island 39 (LNG beside the ambient's
 * nitrogen at 118.9 K and 133 kPa, 2.4 % of its moles liquid) stood at {@code equilibrium#2 = -1.00001e-9} for every step
 * from 1e-14 s down: the block sweep's forward differences missed each entry by 1e-7 to 1.2e-5 of itself, and along the
 * direction that scales the small liquid the entries of order 1 cancel to about 2e-10, so the Newton step did not descend.
 * The states (a) and (b) are that junction and the tank beside it, rebuilt from the trace's unknowns (run B3,
 * {@code tmp/hold-trace/b-run3-head-trace.txt} of the batch's worktree, printed to 7 digits).
 */
class EquilibriumRowSlopeTest {
    private static final Runnable NOOP=()->{};
    private static final MaterialCatalog CATALOG=PilotCryogenicTestCatalog.catalog();
    private static final String PACKAGE=FluidMaterialCatalog.networkPackage(CATALOG);

    /** The rows {@link PhaseLayout#residual} states at {@code x}; the equilibrium rows read the decoded state alone. */
    private static double[] rows(PhaseLayout layout,double[] x) {
        var state=layout.decode(x,0);double[] r=new double[layout.size()];
        layout.residual(state,PhaseLayout.totalAmounts(state),state.internalEnergy(),state.volume(),Double.NaN,r,0,x);
        return r;
    }
    /** A layout on a flash of {@code moles} at {@code (t, p)}, its unknowns then set to the trace's {@code amounts} (over the
     * layout's amount scale, component by component), {@code ratios} ({@code ln(n_vapour/n_liquid)}), {@code ln(T/350)} and {@code ln(P/1e5)}. */
    private record Traced(PhaseLayout layout,double[] x,FluidThermodynamics.State state) {}
    private static Traced traced(FluidThermodynamics model,double total,double[] amounts,double[] ratios,double lnT,double lnP) {
        double[] moles=new double[model.componentCount()];for(int c=0;c<amounts.length;c++)moles[c]=total*amounts[c];
        double t=350*Math.exp(lnT),p=1e5*Math.exp(lnP);
        var seed=model.flashTP(t,p,moles,NOOP);
        assertTrue(seed.phase(FluidThermodynamics.State.LIQUID)!=null&&seed.phase(FluidThermodynamics.State.VAPOR)!=null,"the seed holds liquid and vapour");
        var layout=new PhaseLayout(model,seed);double[] x=layout.encode(seed);
        for(int c=0;c<amounts.length;c++) {
            x[layout.amountVariable(c)]=total*amounts[c]/layout.amountScale();
            for(int local=0;local<layout.size();local++)if(layout.ratioComponent(local)==c)x[local]=ratios[c];
        }
        // The temperature unknown sits just before the pressure unknown (PhaseLayout's construction).
        x[layout.pressureVariable()-1]=lnT;x[layout.pressureVariable()]=lnP;
        return new Traced(layout,x,layout.decode(x,0));
    }
    /** Every own-column entry of the equilibrium rows against central differences at h and h/2; returns the largest gap
     * over the difference's own error. Rows the closed form does not state are held to the forward difference's accuracy. */
    private static double checkEntries(FluidThermodynamics model,Traced at,String label) {
        var layout=at.layout();double[] x=at.x();int n=layout.size(),first=layout.conservationRows();
        var tangents=model.tangents(at.state(),null);double worst=0;int exactRows=0,differenced=0;var failures=new ArrayList<String>();
        double[] base=rows(layout,x);
        for(int local=0;local<n;local++) {
            double[] slopes=new double[n];boolean[] exact=new boolean[n];
            layout.equilibriumEntries(at.state(),tangents,x,0,local,slopes,exact);
            // The oracle's step: cbrt(eps) of the unknown or of 1, where the rows' rounding (about 2e-15 of terms of order 10)
            // stays under the truncation error. At cbrt(eps) of a small amount unknown (1.5e-7 for the junction's ethane) both
            // differences stood 2.2e-8 off the value the steps from 3e-7 to 2.4e-6 agree on, a rounding step of the residual.
            double h=Math.cbrt(Math.ulp(1.0))*Math.max(1,Math.max(Math.abs(x[local]),layout.differenceScale(local,x[local])));
            double[] d1=central(layout,x,local,h),d2=central(layout,x,local,h/2);
            double step=1e-6*layout.differenceStepScale(local,x[local]);double[] trial=x.clone();trial[local]+=step;double[] forward=rows(layout,trial);
            for(int r=first;r<n;r++) {
                double error=Math.abs(d1[r]-d2[r]),bound=4*error+1e-14/h+1e-9*Math.max(1,Math.abs(d2[r]));
                if(exact[r]) {
                    double gap=Math.abs(slopes[r]-d2[r]);worst=Math.max(worst,gap/bound);exactRows++;
                    if(gap>bound)failures.add(String.format(Locale.ROOT,"column %d row %d: closed form %.12e, central %.12e, gap %.2e (relative %.2e), error %.2e",local,r,slopes[r],d2[r],gap,gap/Math.max(1e-300,Math.abs(d2[r])),error));
                } else {
                    double f=(forward[r]-base[r])/step;differenced++;
                    assertEquals(d2[r],f,1e-4*Math.max(1,Math.abs(d2[r])),label+" column "+local+" row "+r+": the forward difference's accuracy");
                }
            }
        }
        System.out.printf(Locale.ROOT,"EQUILIBRIUM_SLOPES %s: %d entries in closed form, %d differenced; largest gap %.3f of its bound%n",label,exactRows,differenced,worst);
        for(var line:failures)System.out.println("EQUILIBRIUM_GAP "+label+" "+line);
        assertTrue(failures.isEmpty(),label+": "+failures.size()+" entries off their central difference, first "+(failures.isEmpty()?"":failures.get(0)));
        assertTrue(exactRows>0,label+": the closed form states the rows");
        return worst;
    }
    private static double along(PhaseLayout layout,double[] x,double[] d,int row,double e) {
        double[] up=x.clone(),down=x.clone();for(int c=0;c<x.length;c++){up[c]+=e*d[c];down[c]-=e*d[c];}
        return (rows(layout,up)[row]-rows(layout,down)[row])/(2*e);
    }
    private static double[] central(PhaseLayout layout,double[] x,int local,double h) {
        double[] up=x.clone(),down=x.clone();up[local]+=h;down[local]-=h;double[] a=rows(layout,up),b=rows(layout,down);
        double[] d=new double[a.length];for(int r=0;r<d.length;r++)d[r]=(a[r]-b[r])/(up[local]-down[local]);return d;
    }
    private static void inCold(Runnable body){MaterialRuntime.with(CATALOG,PACKAGE,()->{body.run();return null;});}
    private static FluidThermodynamics cold(){return FluidThermodynamics.forNetwork(CATALOG,PACKAGE);}
    /** Junction 1 of cold 6 at the stall: N2, CH4, C2H6, CO2 (run B3's columns n[c,s1] and ratio[c,s0]); about 51.4 mol (decoded vapour 50.16 mol, 2.41 % liquid). */
    private static Traced stalledJunction(FluidThermodynamics model) {
        return traced(model,51.405,new double[]{4.863548e-01,4.656901e-01,2.471956e-02,2.323559e-02},
                new double[]{9.937840e+00,7.121737e+00,2.764986e+00,-3.150055e+00},-1.079628e+00,2.857642e-01);
    }

    @Test void theStalledJunctionsEntriesAreTheRowsSlopes() {
        inCold(()->{
            var model=cold();var at=stalledJunction(model);
            checkEntries(model,at,"cold 6 junction 1");
            // The direction of the stalled Newton (run B1's DIRECTION, the junction's own columns; the amounts' parts, each
            // under 8.3e-9, left out): the closed form's directional slope of equilibrium#2 against the central difference along it.
            var layout=at.layout();double[] x=at.x();double[] d=new double[layout.size()];
            double[] ratio={-4.470e-04,-5.215e-04,-7.985e-04,4.302e-05};
            for(int local=0;local<layout.size();local++){int c=layout.ratioComponent(local);if(c>=0)d[local]=ratio[c];}
            d[layout.pressureVariable()-1]=1.975e-06;d[layout.pressureVariable()]=8.347e-09;
            int row=layout.conservationRows()+2;var tangents=model.tangents(at.state(),null);
            double exact=0,forward=0;double[] base=rows(layout,x);
            for(int local=0;local<layout.size();local++){if(d[local]==0)continue;
                double[] slopes=new double[layout.size()];boolean[] stated=new boolean[layout.size()];
                layout.equilibriumEntries(at.state(),tangents,x,0,local,slopes,stated);assertTrue(stated[row]);exact+=slopes[row]*d[local];
                double step=1e-6*layout.differenceStepScale(local,x[local]);double[] trial=x.clone();trial[local]+=step;forward+=(rows(layout,trial)[row]-base[row])/step*d[local];}
            double alongCentral=along(layout,x,d,row,1e-4),alongHalf=along(layout,x,d,row,5e-5),alongError=Math.abs(alongCentral-alongHalf);
            System.out.printf(Locale.ROOT,"EQUILIBRIUM_DIRECTION equilibrium#2 along the stall's direction: closed form %.6e, central %.6e and %.6e (e 1e-4, 5e-5), forward differences %.6e%n",exact,alongCentral,alongHalf,forward);
            // The central difference along d rounds at about 2e-15 of the row's terms over 2e |d|, about 1e-11 here.
            assertEquals(alongHalf,exact,4*alongError+2e-11,"the directional slope");
            assertTrue(Math.abs(forward-alongHalf)>5*(4*alongError+2e-11),"the forward differences miss it: "+forward);
        });
    }

    @Test void aTwoPhaseVesselsEntriesAreTheRowsSlopes() {
        // Tank 4 of the same island at the stall (381.65 mol at 116.85 K, 133.7 kPa; run B3's node 4 columns).
        inCold(()->{
            var model=cold();
            var at=traced(model,381.6485,new double[]{1.672364e-03,9.051214e-01,4.804526e-02,4.516100e-02},
                    new double[]{2.713063e+00,-3.712835e-01,-6.218027e+00,-4.404684e+00},-1.097081e+00,2.904793e-01);
            checkEntries(model,at,"cold 6 tank 4");
        });
    }

    @Test void aThreeSlotStateWithWaterKeepsItsRowsAtTheirSlopes() {
        var model=FluidTestSupport.networkModel().on(List.of("N-pentane","Nitrogen"));
        int water=model.componentCount()-1,pentane=model.components().indexOf("N-pentane"),nitrogen=model.components().indexOf("Nitrogen");
        double[] moles=new double[model.componentCount()];moles[water]=1;moles[pentane]=1;moles[nitrogen]=.5;
        var state=model.flashTP(298.15,200000,moles,NOOP);
        assertNotNull(state.phase(FluidThermodynamics.State.AQUEOUS),"free water");
        assertNotNull(state.phase(FluidThermodynamics.State.LIQUID),"liquid pentane");
        assertNotNull(state.phase(FluidThermodynamics.State.VAPOR),"vapour");
        var layout=new PhaseLayout(model,state);
        checkEntries(model,new Traced(layout,layout.encode(state),layout.decode(layout.encode(state),0)),"water, pentane and nitrogen");
    }

    /**
     * The step from the stalled junction converges: tank 4 feeds the junction, the junction feeds tank 7 (3.90 mol of the
     * LNG's vapour at 168.8 K and 101.3 kPa, run B3), at the trace's 1e-14 s and at 3.4 ms (where the row stood at -0.0176).
     */
    @Test void theStepFromTheStalledJunctionConverges() {
        inCold(()->{
            var model=cold();
            var junction=stalledJunction(model).state();
            var tank4=traced(model,381.6485,new double[]{1.672364e-03,9.051214e-01,4.804526e-02,4.516100e-02},
                    new double[]{2.713063e+00,-3.712835e-01,-6.218027e+00,-4.404684e+00},-1.097081e+00,2.904793e-01).state();
            double[] vapour=new double[model.componentCount()];double[] fractions={6.669003e-01,3.020007e-01,1.603067e-02,1.506831e-02};
            for(int c=0;c<fractions.length;c++)vapour[c]=3.904458*fractions[c];
            var tank7=model.flashTP(350*Math.exp(-7.293456e-01),1e5*Math.exp(1.316299e-02),vapour,NOOP);
            var nodes=List.of(new PassiveNetwork.Reservoir(23,0,tank4,PassiveNetwork.NodeKind.RESERVOIR),new PassiveNetwork.Reservoir(5,0,junction,PassiveNetwork.NodeKind.JUNCTION),
                    new PassiveNetwork.Reservoir(30,0,tank7,PassiveNetwork.NodeKind.RESERVOIR));
            var line=new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
            var graph=PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(nodes,List.of(new PassiveNetwork.Pipe(40,0,1,line),new PassiveNetwork.Pipe(41,1,2,line))),model);
            for(double dt:new double[]{1e-14,3.4e-3}) {
                var solver=new PassiveStepSolver(model);
                PassiveStepSolver.Result result;
                try{result=solver.solve(graph,dt,NOOP);}
                catch(SparseNewton.Nonconvergence failure){fail("the step of "+dt+" s is held: "+failure.getMessage());return;}
                System.out.printf(Locale.ROOT,"EQUILIBRIUM_STEP dt=%.1e s: %d Newton iterations, residual %.3e, flows %.6e %.6e kg/s%n",
                        dt,result.numerical().iterations(),result.numerical().residualNorm(),result.massFlows()[0],result.massFlows()[1]);
                assertTrue(result.numerical().residualNorm()<=1e-9,"converged under the tolerance");
                assertTrue(result.numerical().iterations()<=12,"in a handful of iterations: "+result.numerical().iterations());
            }
        });
    }
}
