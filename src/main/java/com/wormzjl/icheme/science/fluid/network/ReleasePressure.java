package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.function.DoubleUnaryOperator;

/**
 * The pressures at which a liquid releases vapour (W3B_NETWORK_PLAN.md sections 17 and 44): one rule, read by the world's
 * pump suction limit ({@link PassiveStepSolver}, on its constant-enthalpy equilibrium) and by the process simulator's
 * sizing ({@code FlowThermo}, on its TP flash). Each reader brings its own trial, a pressure's vapour volume share; the
 * search, the reading of a trial state, the compounds that count as condensable and the limit are here.
 *
 * <ul>
 * <li>p_v: the lowest pressure at which the liquid's condensable compounds ({@link #leaveOutGases}) hold no vapour.</li>
 * <li>E, the clean zone's edge: the lowest pressure at which the whole stream holds at most the clean share of vapour
 * ({@link com.wormzjl.icheme.science.machine.GasEntrainment#cleanShare}).</li>
 * <li>The suction limit: the greater of E and p_v plus the breakdown NPSH ({@link #limit}).</li>
 * </ul>
 */
public final class ReleasePressure {
    /** {@link #leaveOutGases}: a compound was left out; a compound is left. */
    public static final int REMOVED=1,LEFT=2;

    private ReleasePressure() {}

    /**
     * The lowest pressure between {@code lo} and {@code hi} at which {@code trial}'s vapour volume share is at most
     * {@code share} at that pressure: a bisection in ln P to the relative width {@code width} that returns the high end, so a
     * liquid held there holds no more vapour than {@code share}; with {@code share} 0 it is the bubble pressure. Midpoints
     * are geometric means ({@link Math#sqrt}, correctly rounded, the same on every runtime). {@code trial} gives 0 for
     * liquid alone, the smallest positive double for a vapour too small to have a volume ({@link #vapourVolumeShare}),
     * and NaN where it cannot say; a NaN trial does not pass, and the pressure stands only where some trial below the end
     * stated a vapour. {@code hi} where the liquid holds more than {@code share} there; positive infinity where the top
     * trial is NaN, where the liquid passes at {@code lo}, and where no trial stated a vapour: no such pressure, never a
     * failure (AGENTS.md, thermo validity).
     *
     * <p>The bisection's end depends only on which of its midpoints pass, and a liquid that passes at one pressure passes at
     * every higher one, so the search asks few of them ({@link Search}): it closes in on the edge by the vapour the trials
     * below it state and asks only the midpoints beside it. The pressure is the bisection's to the bit; about 9 trials
     * where the bisection asked 26 (batch 2026-12-22-slow-tests). A trial that says nothing above the edge, which the
     * bisection could stop on, is passed over where no asked midpoint meets it.
     */
    public static double lowest(DoubleUnaryOperator trial,DoubleUnaryOperator share,double lo,double hi,double width) {
        return search(trial,share,lo,hi,width,false).pressure();
    }
    /**
     * {@link #lowest} where the stream holds a vapour at the pressure it returns: its trial there above 0 (a vapour beside a
     * liquid; the smallest positive double counts); positive infinity where it reads exactly 0 there. What the clean zone's
     * edge of one dense fluid reads (S4b of batch 2026-11-15-supercritical-fluids): such a fluid has no second phase, so an
     * edge stands only where its isenthalp really flashes. From the bubble side the share rises continuously from 0 at the
     * bubble pressure to the clean share at E, and the search's last passing pressure lies between them, above 0; where the
     * isenthalp crosses the critical temperature on the gas side, the last passing trial is still one fluid, exactly 0: a
     * change of label, not a flash. The same bisection and the same pressure as {@link #lowest}.
     */
    public static double lowestHeld(DoubleUnaryOperator trial,DoubleUnaryOperator share,double lo,double hi,double width) {
        var found=search(trial,share,lo,hi,width,true);
        return found.share()>0?found.pressure():Double.POSITIVE_INFINITY;
    }
    /** {@link #lowest}'s pressure and its trial's value there (NaN with no pressure, and where the caller does not read it). */
    private record Found(double pressure,double share) {
        static final Found NONE=new Found(Double.POSITIVE_INFINITY,Double.NaN);
    }
    private static Found search(DoubleUnaryOperator trial,DoubleUnaryOperator share,double lo,double hi,double width,boolean held) {
        if(!(hi>lo))return Found.NONE;
        double top=trial.applyAsDouble(hi);
        if(Double.isNaN(top))return Found.NONE;
        if(!(top<=share.applyAsDouble(hi)))return new Found(hi,top);
        var search=new Search(trial,share,lo,hi,width,top);
        if(!search.run())return Found.NONE;
        // No trial that failed stated a vapour: the bisection's own midpoints say whether one does.
        if(!search.vapour)return bisect(trial,share,lo,hi,width,top);
        return new Found(search.high,!held?Double.NaN:search.high==search.pass?search.passShare:trial.applyAsDouble(search.high));
    }
    /** The bisection of {@link #lowest} with every midpoint asked. */
    private static Found bisect(DoubleUnaryOperator trial,DoubleUnaryOperator share,double lo,double hi,double width,double top) {
        double bottom=trial.applyAsDouble(lo);
        if(bottom<=share.applyAsDouble(lo))return Found.NONE;
        boolean vapour=bottom>0;double held=top;
        for(int k=0;k<200&&hi>lo*(1+width);k++){double mid=Math.sqrt(lo*hi),at=trial.applyAsDouble(mid);if(at<=share.applyAsDouble(mid)){hi=mid;held=at;}else{lo=mid;vapour|=at>0;}}
        return vapour?new Found(hi,held):Found.NONE;
    }
    /**
     * The search behind {@link #lowest}: the greatest pressure known to fail and the lowest known to pass, and the last two
     * trials that stated a vapour. Each round guesses the edge, walks the bisection's midpoints with that guess standing in
     * for those not known yet, and asks an end of the cell it stops in; it is done when no midpoint of the walk is a guess.
     * The guess is the secant of {@code (V/L - V/L at the share) p}, about the vapour's moles, which near a bubble pressure
     * fall to none along a line in p.
     */
    private static final class Search {
        /** The first pressure asked under the top one, as a share of it. */
        private static final double FIRST=1./8;
        final DoubleUnaryOperator trial,share;
        final double floor,ceiling,width;
        double fail,pass,passShare;boolean failed,vapour;
        /** The last two trials that stated a vapour: their pressures and secant values; NaN for none. */
        double p0=Double.NaN,g0,p1=Double.NaN,g1;
        /** The cell the walk stopped in. */
        double low,high;
        /** How far past the last failure to look where the secant points back at it, relative. */
        double step;
        Search(DoubleUnaryOperator trial,DoubleUnaryOperator share,double lo,double hi,double width,double top) {
            this.trial=trial;this.share=share;floor=lo;ceiling=hi;this.width=width;fail=lo;pass=hi;passShare=top;step=4*width;
            note(hi,top,share.applyAsDouble(hi));
        }
        /** Closes the bracket; false where the liquid passes at the floor. */
        boolean run() {
            if(ceiling*FIRST>floor)ask(ceiling*FIRST);
            if(!failed){ask(floor);if(pass==floor)return false;}
            for(int k=0;;k++) {
                walk(guess(k));
                if(low<=fail&&high>=pass)return true;
                ask(low>fail?low:high);
            }
        }
        private void ask(double p) {
            double at=trial.applyAsDouble(p),most=share.applyAsDouble(p);
            if(at<=most){pass=p;passShare=at;}
            else{fail=p;failed=true;vapour|=at>0;}
            note(p,at,most);
        }
        private void note(double p,double at,double most) {
            if(!(at>0&&at<1&&most<1))return;
            p0=p1;g0=g1;p1=p;g1=(at/(1-at)-most/(1-most))*p;
        }
        /** Where the edge is taken to lie, strictly between the failure and the pass. */
        private double guess(int k) {
            double middle=Math.sqrt(fail*pass);
            // A secant that creeps cannot hold the search: every fourth round halves the bracket, and each one past the 24th.
            if(k%4==3&&k>8||k>24)return middle;
            double at=p1-g1*(p1-p0)/(g1-g0);
            if(!Double.isFinite(at)||at>=pass)return middle;
            if(at>fail)return at;
            at=fail*(1+step);step*=16;
            return Math.min(at,middle);
        }
        /** The cell the bisection stops in where the edge lies at {@code edge}, on what is known of its midpoints. */
        private void walk(double edge) {
            low=floor;high=ceiling;
            for(int k=0;k<200&&high>low*(1+width);k++){double mid=Math.sqrt(low*high);if(mid>=pass||mid>fail&&mid>=edge)high=mid;else low=mid;}
        }
    }
    /**
     * The vapour volume share of trial state {@code at}: 0 for liquid alone, the smallest positive double for a vapour
     * too small to have a volume, NaN for no state and for one that holds no liquid. One dense fluid
     * ({@link FluidThermodynamics.State#dense()}), in either slot, reads 0: it has no second phase, so it releases no vapour
     * (S4b of batch 2026-11-15-supercritical-fluids; before S4 the liquid slot read 0 and the vapour slot NaN).
     */
    public static double vapourVolumeShare(FluidThermodynamics.State at) {
        if(at!=null&&at.dense())return 0;
        if(at==null||!(FluidThermodynamics.holdsPhase(at,FluidThermodynamics.OIL)||FluidThermodynamics.holdsPhase(at,FluidThermodynamics.AQUEOUS)))return Double.NaN;
        if(!FluidThermodynamics.holdsPhase(at,FluidThermodynamics.GAS))return 0;
        double v=at.vaporVolume(),total=v+at.condensedVolume();
        return total>0&&v>0?v/total:Double.MIN_VALUE;
    }
    /**
     * Leaves out of {@code amounts}, in place, the compounds above their critical temperature at {@code temperature}: a
     * gas dissolved in the liquid is no part of its vapour pressure (nitrogen or air in water: none of it; CO2 in water at
     * 298 K counts, its Tc is 304.1 K). {@link #REMOVED} and {@link #LEFT} say whether one was left out and whether one is left.
     */
    public static int leaveOutGases(FluidThermodynamics model,double temperature,double[] amounts) {
        boolean removed=false,left=false;
        for(int k=0;k<amounts.length;k++){if(amounts[k]>0&&model.hydrocarbon.criticalTemperature(k)<=temperature){amounts[k]=0;removed=true;}left|=amounts[k]>0;}
        return (removed?REMOVED:0)|(left?LEFT:0);
    }
    /**
     * The suction limit of section 17 from its two edges: the larger of those that exist, p_v with the breakdown NPSH added
     * and E without it; positive infinity (no limit) only where neither exists. A heavy dead oil under a blanket has no
     * p_v (its condensables stay liquid down to the box's floor) and an E; a liquid whose top trial the engine refused has
     * a p_v and no E.
     */
    public static double limit(double vapourPressure,double zoneEdge,double breakdown) {
        boolean vapour=vapourPressure<Double.POSITIVE_INFINITY,zone=zoneEdge<Double.POSITIVE_INFINITY;
        if(vapour&&zone)return Math.max(zoneEdge,vapourPressure+breakdown);
        return vapour?vapourPressure+breakdown:zone?zoneEdge:Double.POSITIVE_INFINITY;
    }
}
