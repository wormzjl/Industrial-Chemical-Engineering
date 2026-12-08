package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.math.DeterministicMath;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A boiler drum's saturation table (steam generation batch, plan section 3.3 "The drum's state"; WP3 step 4). Pure water on
 * the network model's own phases: on a temperature grid of {@link #STEP} from the triple point to saturation at
 * {@link #TOP_PRESSURE}, each row holds the model's saturation pressure and each saturated phase's volume, internal energy
 * and enthalpy per kg, each phase stated by {@link FluidThermodynamics#state} with all the water in one slot (no flash), on
 * the network's datum. A drum's contents are its water (liquid and vapour together, kg) and internal energy (J) in a fixed
 * volume; the closure finds the temperature whose saturated mixture fills the volume with that energy. Built once per model
 * on a worker ({@link #of}), cached per whole model, and read on the server thread by arithmetic only.
 */
public final class BoilerTable {
    /** The grid's step, K. */
    public static final double STEP=1;
    /** The lowest row's temperature, K: water's triple point (the grid's start, not a validity bound). */
    public static final double LOW=273.16;
    /**
     * The pressure the grid reaches, Pa: 1.2 times the highest {@code P_high} (1.1 times
     * {@code EquipmentShape.MAX_OPERATING_PRESSURE}, 101 bar), plan section 3.3.
     */
    public static final double TOP_PRESSURE=133e5;

    private final FluidThermodynamics model;
    private final double mw;
    private final double[] lnP,vf,vg,uf,ug,hf,hg;
    private final FluidThermodynamics.State[] liquid;

    private BoilerTable(FluidThermodynamics model,double mw,double[] lnP,double[] vf,double[] vg,double[] uf,double[] ug,double[] hf,double[] hg,FluidThermodynamics.State[] liquid) {
        this.model=model;this.mw=mw;this.lnP=lnP;this.vf=vf;this.vg=vg;this.uf=uf;this.ug=ug;this.hf=hf;this.hg=hg;this.liquid=liquid;
    }

    private record Slot(FluidThermodynamics whole,Map<FluidThermodynamics,BoilerTable> byModel) {}
    private static volatile Slot tables;

    /** {@code model}'s table, built here on first use (a worker's call) and kept per whole model. */
    public static BoilerTable of(FluidThermodynamics model) {
        var whole=model.whole();var slot=tables;
        if(slot==null||slot.whole()!=whole)synchronized(BoilerTable.class) {
            slot=tables;
            if(slot==null||slot.whole()!=whole)tables=slot=new Slot(whole,new ConcurrentHashMap<>());
        }
        return slot.byModel().computeIfAbsent(model,BoilerTable::build);
    }
    /** {@code model}'s table where one is built, else null: the server thread's read, never a build. */
    public static BoilerTable cached(FluidThermodynamics model) {
        var slot=tables;
        return slot==null||slot.whole()!=model.whole()?null:slot.byModel().get(model);
    }

    /** Builds the table on {@code model}, whose list holds water (the last component). */
    static BoilerTable build(FluidThermodynamics model) {
        Objects.requireNonNull(model);
        int n=model.components().size();
        if(n==0||!com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER.equals(model.components().get(n-1)))throw new IllegalArgumentException("A boiler table needs a model with water");
        double mw=model.molecularWeights()[n-1];
        double top=model.saturationTemperature(TOP_PRESSURE);
        int rows=(int)Math.ceil((top-LOW)/STEP)+2;
        double[] lnP=new double[rows],vf=new double[rows],vg=new double[rows],uf=new double[rows],ug=new double[rows],hf=new double[rows],hg=new double[rows];
        var liquid=new FluidThermodynamics.State[rows];
        var none=new double[n];
        for(int i=0;i<rows;i++) {
            double t=LOW+i*STEP,p=model.saturationPressure(t);
            var one=new double[n];one[n-1]=1;
            var l=model.state(t,p,none,none,one);var g=model.state(t,p,one,none,none);
            lnP[i]=DeterministicMath.log(p);
            vf[i]=l.volume()/mw;vg[i]=g.volume()/mw;uf[i]=l.internalEnergy()/mw;ug[i]=g.internalEnergy()/mw;hf[i]=l.enthalpy()/mw;hg[i]=g.enthalpy()/mw;
            liquid[i]=l;
        }
        return new BoilerTable(model,mw,lnP,vf,vg,uf,ug,hf,hg,liquid);
    }

    /** The model the table was built on: the liquid states' list. */
    public FluidThermodynamics model(){return model;}
    /** Water's molar mass, kg/mol. */
    public double molarMass(){return mw;}
    /** The grid's highest temperature, K. */
    public double top(){return LOW+(lnP.length-1)*STEP;}

    // ---------------- interpolation ----------------

    private double position(double t){return Math.max(0,Math.min(lnP.length-1,(t-LOW)/STEP));}
    private static double at(double[] column,double x) {
        int i=Math.min(column.length-2,(int)Math.floor(x));double f=x-i;
        return column[i]+f*(column[i+1]-column[i]);
    }
    /** The model's saturation pressure at {@code t}, Pa: ln P linear between rows. */
    public double saturationPressure(double t){return DeterministicMath.exp(at(lnP,position(t)));}
    /** The temperature whose {@link #saturationPressure} is {@code p}, K (the grid's ends outside it). */
    public double saturationTemperature(double p) {
        if(!(p>0))return LOW;
        double y=DeterministicMath.log(p);
        if(y<=lnP[0])return LOW;
        int last=lnP.length-1;if(y>=lnP[last])return top();
        int lo=0,hi=last;
        while(hi-lo>1){int mid=(lo+hi)>>>1;if(lnP[mid]<=y)lo=mid;else hi=mid;}
        return LOW+(lo+(y-lnP[lo])/(lnP[hi]-lnP[lo]))*STEP;
    }
    /** The saturated liquid's enthalpy per kg at {@code t}, J/kg. */
    public double liquidEnthalpy(double t){return at(hf,position(t));}
    /** The saturated vapour's enthalpy per kg at {@code t}, J/kg. */
    public double vapourEnthalpy(double t){return at(hg,position(t));}
    /** The saturated liquid's volume per kg at {@code t}, m³/kg. */
    public double liquidVolume(double t){return at(vf,position(t));}
    /** The saturated vapour's volume per kg at {@code t}, m³/kg. */
    public double vapourVolume(double t){return at(vg,position(t));}
    /** The saturated liquid's internal energy per kg at {@code t}, J/kg. */
    public double liquidEnergy(double t){return at(uf,position(t));}
    /** The saturated vapour's internal energy per kg at {@code t}, J/kg. */
    public double vapourEnergy(double t){return at(ug,position(t));}
    /**
     * The drum's marginal energy at saturation at {@code t}, J/kg: the internal energy a kg more or less of water moves in a
     * saturated mixture of fixed volume held at its pressure, {@code (u_f v_g − u_g v_f)/(v_g − v_f)} (the liquid's energy less
     * {@code v_f/(v_g − v_f)} of its latent energy). Mass that leaves or enters at it leaves the drum's state as it was.
     */
    public double marginalEnergy(double t) {
        double x=position(t),f=at(vf,x),g=at(vg,x);
        return g>f?(at(uf,x)*g-at(ug,x)*f)/(g-f):at(uf,x);
    }
    /** The saturated liquid's state of the row at or under {@code t} (one mole of water on {@link #model}): a wall's read. */
    public FluidThermodynamics.State liquidState(double t){return liquid[(int)Math.floor(position(t))];}

    // ---------------- the closure ----------------

    /**
     * A drum's state: its temperature (K) and pressure (Pa) at saturation, the vapour's mass share {@code quality} (0 to 1,
     * clamped: 0 a drum full of liquid, 1 one with no liquid), the liquid's volume (m³) and the liquid's and vapour's mass (kg).
     */
    public record Closure(double temperature,double pressure,double quality,double liquidVolume,double liquidMass,double vapourMass) {}
    private static final Closure EMPTY=new Closure(Double.NaN,Double.NaN,Double.NaN,0,0,0);
    private static final int BISECTIONS=80;

    /** The quality of {@code v} m³/kg at row position {@code x}, clamped to 0 to 1. */
    private double quality(double x,double v) {
        double f=at(vf,x),g=at(vg,x);
        return g>f?Math.max(0,Math.min(1,(v-f)/(g-f))):0;
    }
    /** The energy per kg of a saturated mixture of {@code v} m³/kg at row position {@code x}, J/kg. */
    private double energy(double x,double v){double q=quality(x,v);return at(uf,x)+q*(at(ug,x)-at(uf,x));}

    /**
     * The state of {@code water} kg holding {@code energy} J (internal energy, the network's datum) in {@code volume} m³: the
     * temperature where {@code u_f + x (u_g − u_f) = u}, {@code x = (v − v_f)/(v_g − v_f)}, by bisection on the table. An empty
     * drum has no state (NaN temperature and pressure).
     */
    public Closure closure(double water,double energy,double volume) {
        if(!(water>0)||!(volume>0)||!Double.isFinite(energy))return EMPTY;
        double v=volume/water,u=energy/water;
        double lo=0,hi=lnP.length-1;
        if(energy(lo,v)>=u)hi=lo;
        else if(energy(hi,v)<=u)lo=hi;
        else for(int k=0;k<BISECTIONS&&hi-lo>1e-12;k++){double mid=.5*(lo+hi);if(energy(mid,v)<u)lo=mid;else hi=mid;}
        double x=.5*(lo+hi),t=LOW+x*STEP,q=quality(x,v);
        double vapour=water*q,liq=water-vapour;
        return new Closure(t,DeterministicMath.exp(at(lnP,x)),q,liq*at(vf,x),liq,vapour);
    }
    /** The pressure of {@link #closure}, Pa (NaN for an empty drum). */
    public double pressure(double water,double energy,double volume){return closure(water,energy,volume).pressure();}

    /**
     * The steam whose release takes the drum down to {@code floor} Pa, kg: a release δ at {@code enthalpy} J/kg leaves the
     * water less δ and the energy less δ times it. The drum flashes, so the release is not bounded by the vapour it holds.
     * 0 where the drum stands at or below its floor; at most the whole water.
     */
    public double releaseTo(double water,double energy,double volume,double floor,double enthalpy) {
        if(!(water>0)||!(pressure(water,energy,volume)>floor))return 0;
        double lo=0,hi=water*(1-1e-9);
        if(pressure(water-hi,energy-hi*enthalpy,volume)>floor)return hi;
        for(int k=0;k<BISECTIONS&&hi-lo>1e-12*water;k++){double mid=.5*(lo+hi);if(pressure(water-mid,energy-mid*enthalpy,volume)>floor)lo=mid;else hi=mid;}
        return lo;
    }

    /** The internal energy of {@code water} kg in {@code volume} m³ at saturation at {@code pressure} Pa, J: the drum's energy at its set. */
    public double energyAt(double water,double volume,double pressure) {
        if(!(water>0)||!(volume>0))return 0;
        double x=position(saturationTemperature(pressure));
        return water*energy(x,volume/water);
    }
}
