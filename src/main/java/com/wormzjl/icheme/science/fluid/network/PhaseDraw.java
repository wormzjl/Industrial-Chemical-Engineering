package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.Arrays;

import static com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.GAS;
import static com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.OIL;
import static com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.AQUEOUS;

/**
 * What a vessel's phase port draws (decision D11: ports carry mixed phases by priority). Priority: a bottom
 * ({@link PassiveNetwork.PhasePort#LIQUID}) port draws from the bottom up over the height of its bore: the heavier
 * liquid alone while its layer covers the bore, both by their layers' heights where the layer is thinner
 * ({@link #oilShare}, {@link Segment#mixed}); a liquid the share would draw past its capacity goes at its capacity, then the
 * other, then the gas. A top
 * ({@link PassiveNetwork.PhasePort#VAPOR}) port draws the gas, then the lighter liquid ({@link FluidThermodynamics#heavierLiquid}),
 * then the heavier; a boot's water port the heavier liquid first, its hydrocarbon port the oil first; an overflow the
 * lighter liquid first ({@link #order}). Each liquid carries its volume share of the solids
 * ({@link FluidThermodynamics#phaseSolidShare}). A BULK end draws the bulk, except on a donor whose gas
 * goes alone: beside solids with no liquid (owner decision D33), or over a liquid too viscous to move ({@link FluidThermodynamics#bulkDrawsGas}).
 *
 * <p>Capacity and the priority stream: a phase can be drawn through a port over one step only up to what the vessel
 * held of it at the step start, {@code c = m_start / (N dt)} (kg/s), {@code N} the vessel's phase-port ends whose
 * connection may carry outflow by the static rule, {@code dt} the step (infinite in a rate solve). A port carrying the
 * outflow {@code q} draws the first phase of its order up to its capacity, the second with what is left, and so on; the
 * last phase the vessel holds takes whatever the earlier ones do not (a port's total flow is limited by the hydraulics
 * and the velocity cap alone). A phase drawn at its capacity (pinned) is drawn at the composition, enthalpy and density
 * of the step's start state, which exists whatever the end state holds (a phase drawn at its capacity usually ends the
 * step at zero, on its own phase boundary); the phase that carries the rest (marginal) is drawn at the step's end state,
 * and must be held by the pass's seed. Which phases are pinned and which one is marginal is a kink in the stream's
 * composition as a function of {@code q}, so it is frozen for one active-set pass (a {@link Segment}, decided from the
 * pass's start flow and seeds) and re-decided from the converged flow by the pass loop.</p>
 */
final class PhaseDraw {
    private PhaseDraw() {}

    /** The priority order of {@code end} on {@code state} (phase ids of {@link FluidThermodynamics}): null for BULK, which
     * draws the bulk, but the gas alone where that is all of its donor that moves
     * ({@link FluidThermodynamics#bulkDrawsGas}). A BULK end has no segment either way: what it carries in a
     * step is its node's transport ({@code PassiveStepSolver.Equations}). An OVERFLOW port skims the surface: the lighter
     * liquid, then the heavier, then the gas ({@link OpenVessel}). A LIQUID port's order says what follows its liquids and
     * which one a single liquid is; two liquids go by their layers ({@link #oilShare}). */
    static int[] order(FluidThermodynamics model,FluidThermodynamics.State state,PortEnd end) {
        if(end.port()==PassiveNetwork.PhasePort.BULK)return model.bulkDrawsGas(state,end.particles(model),end.room())?new int[]{GAS}:null;
        return priority(model,state,end.port());
    }
    /** {@link #order} of a phase port. */
    static int[] priority(FluidThermodynamics model,FluidThermodynamics.State state,PassiveNetwork.PhasePort port) {
        int heavy=model.heavierLiquid(state),light=heavy==OIL?AQUEOUS:OIL;
        return switch(port) {
            case LIQUID,BOOT_HC->new int[]{OIL,AQUEOUS,GAS};
            // W3b: the boot holds the denser liquid, whichever it is.
            case BOOT_WATER->new int[]{heavy,light,GAS};
            case OVERFLOW->new int[]{light,heavy,GAS};
            default->new int[]{GAS,light,heavy};
        };
    }
    /** The phase a port draws at a vanishing flow: the first of its order {@code state} holds; -1 for a BULK end drawing the
     * bulk and for a state holding none of the three (then the port draws the bulk). The stream every reader of what a port
     * sends reads (a start flow's loss and velocity cap, a mover's suction, the mobility check): the priority stream's limit
     * as the flow goes to zero. What stands in the port's connection is its {@link #fill} (owner decision D34). A LIQUID
     * port on both liquids has -1 here too: which one it draws is its layers' question
     * ({@link #leading(FluidThermodynamics,FluidThermodynamics.State,PortEnd,double)}). */
    static int leading(FluidThermodynamics model,FluidThermodynamics.State state,PortEnd end) {
        if(mixedLiquids(state,end.port()))return -1;
        var order=order(model,state,end);if(order==null)return -1;
        for(int phase:order)if(FluidThermodynamics.holdsPhase(state,phase))return phase;
        return -1;
    }
    /** {@link #leading(FluidThermodynamics,FluidThermodynamics.State,PortEnd)} of an end whose {@link #oilShare}
     * on {@code state} is {@code oilShare}: the one liquid a LIQUID end draws at the share 1 or 0; -1 where it draws both
     * ({@link #mixed}: every reader asks that first and reads the two liquids there, never the bulk). */
    static int leading(FluidThermodynamics model,FluidThermodynamics.State state,PortEnd end,double oilShare) {
        return oilShare==1?OIL:oilShare==0?AQUEOUS:leading(model,state,end);
    }
    /** Whether a LIQUID {@code port} stands on two liquids. */
    static boolean mixedLiquids(FluidThermodynamics.State state,PassiveNetwork.PhasePort port){
        return port==PassiveNetwork.PhasePort.LIQUID&&FluidThermodynamics.holdsPhase(state,OIL)&&FluidThermodynamics.holdsPhase(state,AQUEOUS);
    }
    /** Whether an end of {@link #oilShare} {@code oilShare} draws both liquids. */
    static boolean mixed(double oilShare){return oilShare>0&&oilShare<1;}
    /**
     * The volume share of the oil in the liquid a LIQUID end draws from {@code state}, the water taking the rest: 1 with oil
     * alone, 0 with water alone, by the layers' heights over the bore with both ({@link #lowerShare}, the lower layer the
     * {@link FluidThermodynamics#heavierLiquid}). NaN for any other port and for a state holding no liquid.
     *
     * <p>A bottom nozzle opens on what stands over it: 5 L of water under 4.6 m3 of oil is a 6 mm layer over a 150 mm bore,
     * and 4 % of the stream. Drawn at the oil's volume rate instead, as the port did, that layer left at 19 kg/s for a
     * quarter of a second, and the draw's rate followed the step's length (batch 2026-12-25-amine-absorption, S34).</p>
     */
    static double oilShare(FluidThermodynamics model,FluidThermodynamics.State state,PortEnd end) {
        if(end.port()!=PassiveNetwork.PhasePort.LIQUID)return Double.NaN;
        boolean oil=FluidThermodynamics.holdsPhase(state,OIL),water=FluidThermodynamics.holdsPhase(state,AQUEOUS);
        if(!oil||!water)return oil?1:water?0:Double.NaN;
        int lower=model.heavierLiquid(state);
        double share=lowerShare(end.geometry(),end.bore(),FluidThermodynamics.phaseVolume(state,lower),FluidThermodynamics.phaseVolume(state,lower==OIL?AQUEOUS:OIL));
        return lower==OIL?share:1-share;
    }
    /**
     * The volume share of the lower of two liquid layers ({@code lowerVolume} under {@code upperVolume}, m3) in what a bottom
     * nozzle of {@code bore} (m) draws from a vessel of {@code geometry}: the lower layer's height over the bore, 1 where it
     * covers the bore; over the liquid's depth where that is less than a bore.
     */
    static double lowerShare(VesselGeometry geometry,double bore,double lowerVolume,double upperVolume) {
        double bottom=geometry.heightAt(0),layer=geometry.heightAt(lowerVolume)-bottom,window=Math.min(bore,geometry.heightAt(lowerVolume+upperVolume)-bottom);
        // Films too thin for the heights to resolve: by volume, which a flat floor's heights are.
        if(!(window>0))return lowerVolume/(lowerVolume+upperVolume);
        return layer>=window?1:Math.max(0,layer/window);
    }
    /**
     * What a LIQUID end fills {@code volume} (m3) with, by phase id: the two liquids at the oil's volume share
     * {@code oilShare} ({@link #oilShare}; 1 or 0 with one of them) until one is spent, then the oil, the water and the gas
     * up to what {@code state} holds of each over {@code ends}, the gas taking the rest (the larger liquid where the state
     * holds no gas). The LIQUID counterpart of {@link #fill}, for the same two readers.
     */
    static double[] fillMixed(FluidThermodynamics.State state,double volume,int ends,double oilShare){
        double[] result=new double[3];double oil=FluidThermodynamics.phaseVolume(state,OIL)/ends,water=FluidThermodynamics.phaseVolume(state,AQUEOUS)/ends;
        double drawn=Double.isNaN(oilShare)?0:volume;
        if(oilShare>0)drawn=Math.min(drawn,oil/oilShare);
        if(oilShare<1)drawn=Math.min(drawn,water/(1-oilShare));
        if(drawn>0){result[OIL]=oilShare*drawn;result[AQUEOUS]=(1-oilShare)*drawn;}
        double remaining=volume-drawn;
        for(int phase:new int[]{OIL,AQUEOUS,GAS}){
            if(!FluidThermodynamics.holdsPhase(state,phase))continue;
            double available=Math.max(0,FluidThermodynamics.phaseVolume(state,phase)/ends-result[phase]);
            double take=Math.min(remaining,available);result[phase]+=take;remaining-=take;
        }
        if(remaining>0){int last=FluidThermodynamics.holdsPhase(state,GAS)?GAS:oil>water?OIL:AQUEOUS;result[last]+=remaining;}
        return result;
    }
    /** Which of the three phases {@code state} holds. */
    static boolean[] held(FluidThermodynamics.State state) {
        return new boolean[]{FluidThermodynamics.holdsPhase(state,GAS),FluidThermodynamics.holdsPhase(state,OIL),FluidThermodynamics.holdsPhase(state,AQUEOUS)};
    }
    /**
     * A port's priority fill of {@code volume} (m3) from {@code state}: the volume of each phase stream that fills it, by
     * phase id ({@link FluidThermodynamics#phaseVolume}, a liquid with its share of the solids), in the port's
     * {@code order}: each phase the state holds up to its held volume over {@code ends}, the last one it holds taking the
     * rest, as the priority stream's last phase takes the rest of a flow. Null when the state holds none of the order's
     * phases. The one fill of both readers: the step's suction intake of a mover ({@link InletPhase}, its target volume
     * shared among the vessel's {@code ends} phase-port outlets) and the static column of a connection
     * ({@code PortStreams.columnDensity}, the connection's own volume, one end).
     */
    static double[] fill(FluidThermodynamics.State state,int[] order,double volume,int ends) {
        int last=-1;for(int phase:order)if(FluidThermodynamics.holdsPhase(state,phase))last=phase;
        if(last<0)return null;
        double[] filled=new double[3];double remaining=volume;
        for(int phase:order) {
            if(!FluidThermodynamics.holdsPhase(state,phase))continue;
            if(phase==last){filled[phase]=remaining;break;}
            double take=Math.min(remaining,FluidThermodynamics.phaseVolume(state,phase)/ends);
            filled[phase]=take;remaining-=take;
            if(!(remaining>0))break;
        }
        return filled;
    }

    /**
     * One port end's draw for one pass: its priority {@code order}, the per-phase {@code capacity} (kg/s, by phase id), the
     * phases {@code pinned} at their capacity (in order, drawn at the step's start state) and the {@code marginal} phase
     * (drawn at the end state) that carries the rest of the outflow; {@code marginal} is -1 when the seed holds no phase to
     * draw it from. {@code oilShare}: the oil's volume share where the end draws both liquids together, neither at its
     * capacity ({@link #mixed}); NaN for every other segment. It is the step's start state's, so the share of a step is
     * one number, whatever its iterates and its passes hold.
     */
    record Segment(int[] order,double[] capacity,int[] pinned,int marginal,double oilShare) {
        Segment(int[] order,double[] capacity,int[] pinned,int marginal){this(order,capacity,pinned,marginal,Double.NaN);}
        /** Whether this segment draws both liquids at {@link #oilShare}. */
        boolean mixed(){return !Double.isNaN(oilShare);}
        /**
         * A LIQUID end's segment at the start state's {@code oilShare} ({@link PhaseDraw#oilShare}), {@code oilDensity} and
         * {@code waterDensity} (kg/m3) the seed's, the start state's for a liquid the seed has lost. At the share 1 or 0 the
         * end draws one liquid, then the other, then the gas ({@link #decide}). Between them it draws both, each at its share
         * of the outflow, while that is within its capacity; a liquid past its capacity goes at its capacity and the other
         * takes the rest. A liquid the seed has lost while the share leaves some of it in the vessel (a thin layer that
         * evaporates within the step) keeps its share, drawn at the start state; the gas follows once both are gone.
         * {@code gasDisplaced}, {@code band} and {@code standing} as in {@link #decide}.
         */
        static Segment mixed(double oilShare,double[] capacity,boolean[] held,boolean[] startHeld,double outflow,double oilDensity,double waterDensity,boolean gasDisplaced,
                             double band,Segment standing) {
            if(!PhaseDraw.mixed(oilShare))return decide(oilShare==0?new int[]{AQUEOUS,OIL,GAS}:new int[]{OIL,AQUEOUS,GAS},capacity,held,startHeld,outflow,gasDisplaced,band,standing);
            double oil=oilShare*oilDensity,water=(1-oilShare)*waterDensity,oilMass=oil/(oil+water),waterMass=water/(oil+water);
            if((held[OIL]||held[AQUEOUS])&&!beyond(outflow*oilMass,capacity[OIL],band,standing,OIL)&&!beyond(outflow*waterMass,capacity[AQUEOUS],band,standing,AQUEOUS))
                return new Segment(new int[]{OIL,AQUEOUS,GAS},capacity,new int[0],held[OIL]?OIL:AQUEOUS,oilShare);
            int first=capacity[OIL]/oilMass<=capacity[AQUEOUS]/waterMass?OIL:AQUEOUS,second=first==OIL?AQUEOUS:OIL;
            return decide(new int[]{first,second,GAS},capacity,held,startHeld,outflow,gasDisplaced,band,standing);
        }
        /**
         * Whether the flow {@code flow} a phase is asked for exceeds its capacity {@code capacity} (hold fix 5, 2026-11-24): above
         * {@code capacity (1 + band)} it does, under {@code capacity (1 - band)} it does not, and inside the band the standing
         * segment {@code standing} keeps its answer (the phase pinned where it pins it). The band is the cap's saturation gap at
         * the decision's flow ({@code StepEquations.segmentBand}): the two segments' flows at a capacity differ by what the cap
         * takes, so a decision inside the gap has no consistent answer. With no band, or none standing, the flow exceeds the
         * capacity where it is above it, as before.
         */
        static boolean beyond(double flow,double capacity,double band,Segment standing,int phase) {
            if(flow>capacity*(1+band))return true;
            return band>0&&standing!=null&&standing.pins(phase)&&flow>=capacity*(1-band);
        }
        /** Whether this segment pins {@code phase}. */
        boolean pins(int phase){for(int p:pinned)if(p==phase)return true;return false;}
        /** {@link #rates(int,double)}, and a {@link #mixed} segment's: each liquid its share of {@code outflow}, at its density at
         * the end state ({@code oilEnd}, {@code waterEnd}, kg/m3) or, where that no longer holds it (0), at the start state's. */
        double[] rates(int marginal,double outflow,double oilEnd,double waterEnd,double oilStart,double waterStart) {
            if(!mixed())return rates(marginal,outflow);
            double oil=oilShare*(oilEnd>0?oilEnd:oilStart),water=(1-oilShare)*(waterEnd>0?waterEnd:waterStart),total=oil+water;
            double[] result=new double[6];
            result[oilEnd>0?OIL:3+OIL]=outflow*oil/total;result[waterEnd>0?AQUEOUS:3+AQUEOUS]=outflow*water/total;return result;
        }
        /**
         * The segment an outflow {@code outflow} (kg/s; zero or negative is no outflow) lands in. Walk the order over the
         * phases with a positive capacity: a phase whose capacity the remaining flow exceeds is pinned, provided a later
         * phase of the order the seed holds can take the rest; the first phase the seed holds that covers the remainder
         * (or that nothing after it could relieve) is marginal. A phase the step's start holds ({@code startHeld}) and the
         * seed no longer holds is pinned whatever the remainder, provided a later phase can take the rest: the port draws it
         * first, so it is gone from the seed because the port drew it whole (W3b stage A: a bottom port's last 6.8 g of
         * water, skipped while its pump ran on the gas, stood as vapour supersaturated at 282 K). A phase with capacity the
         * start does not hold (a rate solve's, a kettle's boil-up) and the seed does not hold, which the remainder does not
         * exceed, is not drawn. With no such phase, the first phase after the pinned ones the seed holds is marginal (a
         * capacity of zero: a phase that appeared within the step), then any the seed holds; none, -1.
         */
        static Segment decide(int[] order,double[] capacity,boolean[] seedHeld,boolean[] startHeld,double outflow) {
            return decide(order,capacity,seedHeld,startHeld,outflow,true);
        }
        /**
         * As above, with the outflow test for a gas the seed still holds replaced by {@code gasDisplaced} (W3b stage A group 5,
         * W3B_NETWORK_PLAN.md section 23): a gas runs out at a port when the liquid entering within the step fills the vapour
         * space, not when the port's flow exceeds its holdup over the step. Drawing a gas lowers the pressure and the port's
         * own law then passes less, so its holdup is no limit; liquid that fills the space is. Measured on three cases:
         * a kettle's vapour nozzle with the gas pinned on its start holdup passed its pool's liquid (107 kg/s at t = 4 s and
         * 171 kg/s at t = 23 s against a boil-up of 3.7 and 0.40 kg/s, baseline 48b4fb298, the 1 MW kettle; 8.14 kg/s mean
         * at W3b's end); a vented drum fed 106 kg/s, 11.4 of its 11.5 m3 vapour, passed liquid through its top port in 84
         * of 171 passes; a tank filled with liquid CO2 at 0.08 m3/s has its 0.16 m3 vapour space displaced within 2 s.
         */
        static Segment decide(int[] order,double[] capacity,boolean[] seedHeld,boolean[] startHeld,double outflow,boolean gasDisplaced) {
            return decide(order,capacity,seedHeld,startHeld,outflow,gasDisplaced,0,null);
        }
        /** As above, the remaining flow tested against each capacity within the band {@code band}, {@code standing} kept inside it ({@link #beyond}). */
        static Segment decide(int[] order,double[] capacity,boolean[] seedHeld,boolean[] startHeld,double outflow,boolean gasDisplaced,double band,Segment standing) {
            double remaining=Math.max(outflow,0);int[] pinned=new int[3];int count=0,marginal=-1,after=0;
            for(int i=0;i<order.length;i++) {
                int phase=order[i];if(!(capacity[phase]>0))continue;
                boolean relieved=false;for(int j=i+1;j<order.length;j++)relieved|=seedHeld[order[j]];
                if((beyond(remaining,capacity[phase],band,standing,phase)&&(phase!=GAS||!seedHeld[phase]||gasDisplaced)||!seedHeld[phase]&&startHeld[phase]&&Double.isFinite(capacity[phase]))&&relieved){pinned[count++]=phase;remaining=Math.max(0,remaining-capacity[phase]);after=i+1;continue;}
                if(seedHeld[phase]){marginal=phase;break;}
            }
            if(marginal<0)for(int i=after;i<order.length;i++)if(seedHeld[order[i]]){marginal=order[i];break;}
            if(marginal<0&&count==0)for(int phase:order)if(seedHeld[phase]){marginal=phase;break;}
            return new Segment(order,capacity,Arrays.copyOf(pinned,count),marginal);
        }
        /** A compact code of the pinned set and the marginal phase, for the pass loop's cycle key. */
        byte code() {
            int mask=0;for(int phase:pinned)mask|=1<<phase;
            return (byte)(marginal+1|mask<<2|(mixed()?64:0));
        }
        boolean samePhases(Segment other){return mixed()==other.mixed()&&marginal==other.marginal&&Arrays.equals(pinned,other.pinned);}
        /** Whether this segment pins the gas. */
        boolean pinsGas(){for(int phase:pinned)if(phase==GAS)return true;return false;}
        /** The pinned total, {@code C = sum c}. */
        double pinnedTotal() {
            double total=0;for(int phase:pinned)total+=capacity[phase];
            return total;
        }
        /**
         * The phase drawn at the end state from a state holding {@code held}: the marginal phase, or, if the state no
         * longer holds it (an iterate at which it vanished), the next phase of the order the state holds, else the
         * nearest earlier one that is not pinned; -1 when there is none (with pinned phases the pinned mixture then
         * carries the whole flow; without, the port draws the bulk). The same resolution serves the Newton's stream, the
         * reconstruction's booking and the transfer sample.
         */
        int marginalAt(boolean[] held) {
            if(marginal<0)return -1;
            int at=0;while(order[at]!=marginal)at++;
            for(int i=at;i<order.length;i++)if(held[order[i]])return order[i];
            for(int i=at-1;i>=0;i--){int phase=order[i];if(held[phase]&&Arrays.stream(pinned).noneMatch(p->p==phase))return phase;}
            return -1;
        }
        /**
         * The mass flow (kg/s) each phase supplies to an outflow {@code outflow}, as {@code [end-state rates by phase id,
         * start-state rates by phase id]} (six entries): the pinned phases their capacity at the start state and the
         * marginal phase {@code marginal} (from {@link #marginalAt}) the rest at the end state; below the pinned total (an
         * iterate or a point the segment does not describe), or with no marginal phase, the pinned phases in proportion to
         * their capacities and the marginal one nothing, which is continuous with the above at the pinned total and at zero
         * flow. They add up to {@code outflow}.
         */
        double[] rates(int marginal,double outflow) {
            double[] rates=new double[6];double total=pinnedTotal();
            if(pinned.length==0){if(marginal>=0)rates[marginal]=outflow;return rates;}
            if(marginal>=0&&outflow>=total){for(int phase:pinned)rates[3+phase]=capacity[phase];rates[marginal]=outflow-total;}
            else for(int phase:pinned)rates[3+phase]=capacity[phase]*(outflow/total);
            return rates;
        }
    }
}
