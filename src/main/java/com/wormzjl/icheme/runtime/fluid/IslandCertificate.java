package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;

/**
 * A certificate (plan section 3.3; one kind since the backward-Euler basis, BE_INTEGRATOR_PLAN.md section 4): the
 * evidence that an island's interval map is stationary, carrying its per-interval change {@link #drift() d} (zero
 * for the identity map of an island at rest), and the arithmetic that advances the island without solving.
 * A checkpoint keeps it as a {@link Saved} record with its validity {@link Signature} (plan section 3.5); a
 * restart restores it while the signature still holds, and otherwise discards it and keeps the inventory.
 *
 * <p>Replay is arithmetic on the last solved interval, never a model evaluation: from the base tick b to a tick
 * t the island holds {@code base + f * delta} with {@code f = (t - b) / D} in every finite node (vessel or junction
 * holdup), component and energy field, and the boundary transfers, pump work and pipe history of the replayed span are the recorded
 * ones scaled by the replayed fraction. States are the base states. Conservation is exact by construction
 * because the recorded interval conserved and the scaling is linear. Solids never move under replay: the entry
 * evidence requires unchanged node solids, and an island on which anything moves carries no solids in transport and
 * has no filter.
 *
 * <p>Tags (batch 2026-11-16-solute-reaction-system, WP2 decisions D-h and D-j) do not replay linearly: over a span of k
 * recorded intervals a vessel keeps {@code N / (N + k O)} of what it had and received, not {@code 1 - k O / (N + O)}. A
 * certified island's tags at a tick are therefore the base's tags moved over the whole span base to tick in one implicit
 * step ({@link TagTransport#apply} on the span's scaled interval), so they do not depend on when the island was
 * materialised; a replayed span's tag bookings are the difference of two such spans. A base without tags costs nothing.
 * Tags never enter the evidence: they have no physical effect.</p>
 */
public final class IslandCertificate {

    /** One accepted solved interval, with the graph it started from. */
    public record Interval(long startTick,long endTick,PassiveNetwork before,PassiveIntervalSolver.Result result) {
        public Interval {
            Objects.requireNonNull(before);Objects.requireNonNull(result);
            if(startTick<0||endTick<=startTick)throw new IllegalArgumentException("Invalid certified interval");
        }
    }

    /**
     * What the evidence compares, derived once per solved interval. Row n is null for a node that owns no stock (a
     * generator, void or port). A vessel and a junction own stock: a junction's holdup m_J (BE_INTEGRATOR_PLAN.md
     * section 2) keeps its mass, but where a gas replaces its liquid, and moves its composition and energy, so its change enters the evidence, the drift,
     * the zero-crossing limit and the replay exactly like a vessel's.
     */
    static final class Summary {
        final Interval interval;
        final long startTick,endTick;final int durationTicks;
        /** The process time the interval spans: its ticks under the island's time factor. */
        final SimulationTime time;final double seconds;
        final PassiveNetwork before,after;final PassiveIntervalSolver.Result result;
        final double[][] moles;final double[] energy;final int[] phases;
        /**
         * The largest relative change of any finite node's (vessel's or junction's) temperature or pressure over the interval,
         * from the states it started from after its start refresh ({@code Result.startStates}; slow-drift plan T1), so a
         * replayed graph's stale base states never read as drift; from {@code before}'s states where the result records none.
         */
        final double stateChange;
        /**
         * Per pipe, the fluid mass (kg) of the smaller finite inventory its flow draws on at the end of the
         * interval: the smaller of its endpoints' masses, a junction standing for the island's smallest vessel
         * inventory (its small holdup passes the flow on), a generator, void or port for none (infinity).
         */
        final double[] referenceMass;
        final boolean transitionFree,closuresUnchanged,solidsUnchanged,phasesUnchanged,exactZero,grossWithoutNet,solidsInTransport,hasFilter;
        /** A connection of the interval carries a reaction heat (WPK-3): a slice input set from a wall that changes. */
        final boolean reacting;
        /** The interval booked a transfer at a node the island owns (a vessel or a junction): a trace flush
         * ({@code PassiveIntervalSolver.flushTraces}), a one-time removal that linear replay must not repeat. */
        final boolean flushed;
        /**
         * The interval booked a vessel's cracking part (T2, {@code SoluteExchange.cracks}): a conversion of moles between
         * compounds that a replay must not repeat as a rate, so the interval certifies nothing.
         */
        final boolean crackingExchanged;
        /** The island model's tag axis ({@link FluidThermodynamics#tagModel}), on which a replay moves the base's tags; null
         * for a summary built without a model, whose base must then hold no tags to be replayed. */
        final TagModel tagModel;
        /**
         * The transformations the interval was solved with (WP4r): a replay's tag pass applies them over the span, so one span
         * is computed with one plan. {@code TagPlan.EMPTY} for a summary built without one (a load rebuilds with none: the
         * coefficients are state, not saved).
         */
        final com.wormzjl.icheme.science.reaction.TagPlan plan;
        /**
         * The island's model (WPX-1), on which {@link IslandCertificate#issue} tests a replayed graph for a due exchange
         * ({@code SoluteExchange.pending}); null for a summary built without one, whose certificate then ends at no exchange.
         */
        final FluidThermodynamics model;
        /** {@code molecularWeights} (kg/mol, conserved-component order) weigh the finite inventories for {@link #referenceMass}. */
        Summary(Interval interval,double[] molecularWeights){this(interval,molecularWeights,SimulationTime.ONLINE);}
        /** {@code time} is the island's time factor ({@link FluidThermodynamics#time}). */
        Summary(Interval interval,double[] molecularWeights,SimulationTime time){this(interval,molecularWeights,time,null,null,com.wormzjl.icheme.science.reaction.TagPlan.EMPTY);}
        /** The summary on the island's {@code model}: its molecular weights, its time factor and its tag axis. */
        Summary(Interval interval,FluidThermodynamics model){this(interval,model,com.wormzjl.icheme.science.reaction.TagPlan.EMPTY);}
        /** That summary of an interval solved with the transformations {@code plan} (WP4r). */
        Summary(Interval interval,FluidThermodynamics model,com.wormzjl.icheme.science.reaction.TagPlan plan){this(interval,model.molecularWeights(),model.time(),model,model.tagModel(),plan);}
        private Summary(Interval interval,double[] molecularWeights,SimulationTime time,FluidThermodynamics model,TagModel tagModel,com.wormzjl.icheme.science.reaction.TagPlan plan) {
            this.model=model;this.tagModel=tagModel;this.plan=java.util.Objects.requireNonNull(plan);this.interval=interval;startTick=interval.startTick;endTick=interval.endTick;durationTicks=Math.toIntExact(endTick-startTick);
            this.time=java.util.Objects.requireNonNull(time);seconds=time.seconds(durationTicks);
            before=interval.before;result=interval.result;after=result.graph();
            if(before.reservoirs().size()!=after.reservoirs().size()||before.pipes().size()!=after.pipes().size())throw new IllegalArgumentException("Interval changed the island's structure");
            int nodes=after.reservoirs().size();moles=new double[nodes][];energy=new double[nodes];phases=new int[nodes];
            var nodeMass=new double[nodes];double smallest=Double.POSITIVE_INFINITY;
            boolean zero=true,solids=true,phase=true;double state=0;
            var start=result.startStates();boolean started=start.length==2*nodes;
            for(int n=0;n<nodes;n++) {
                var a=before.reservoirs().get(n);var b=after.reservoirs().get(n);
                if(a.id()!=b.id()||a.kind()!=b.kind())throw new IllegalArgumentException("Interval changed the island's structure");
                nodeMass[n]=Double.POSITIVE_INFINITY;
                if(b.kind()!=PassiveNetwork.NodeKind.RESERVOIR&&!b.junction())continue;
                phases[n]=phases(b.state());if(phases(a.state())!=phases[n])phase=false;
                // An empty vessel's state is a numerical guess, not a physical temperature or pressure.
                double t0=started?start[2*n]:a.state().temperature(),p0=started?start[2*n+1]:a.state().pressure();
                if(!a.empty()&&!b.empty())state=Math.max(state,Math.max(Math.abs(b.state().temperature()-t0)/b.state().temperature(),
                        Math.abs(b.state().pressure()-p0)/b.state().pressure()));
                var m0=a.inventory().moles();var m1=b.inventory().moles();moles[n]=new double[m1.length];
                if(m1.length!=molecularWeights.length)throw new IllegalArgumentException("Molecular weights do not match the component basis");
                double mass=0;
                for(int c=0;c<m1.length;c++){moles[n][c]=m1[c]-m0[c];if(moles[n][c]!=0)zero=false;mass+=m1[c]*molecularWeights[c];}
                if(!b.junction()){nodeMass[n]=mass;smallest=Math.min(smallest,mass);}
                energy[n]=b.inventory().internalEnergy()-a.inventory().internalEnergy();if(energy[n]!=0)zero=false;
                if(!a.inventory().solids().equals(b.inventory().solids()))solids=false;
            }
            referenceMass=new double[after.pipes().size()];
            for(int p=0;p<referenceMass.length;p++) {
                var pipe=after.pipes().get(p);
                referenceMass[p]=Math.min(endpointMass(after,nodeMass,smallest,pipe.first()),endpointMass(after,nodeMass,smallest,pipe.second()));
            }
            for(double q:result.averageMassFlows())if(q!=0)zero=false;
            if(result.pumpWorkJoule()!=0)zero=false;
            for(var boundary:result.boundaries()){for(double n:boundary.moles())if(n!=0)zero=false;if(boundary.totalEnergyJoule()!=0||!boundary.solids().empty())zero=false;}
            boolean flush=false;
            // A boundary transfer at a vessel is a flush when it carries material; the wall's work on the ambient (decision
            // D54) is booked there as energy alone, and an open vessel's vent and spill and a tower's exchange with the air are rates a steady island repeats.
            for(var boundary:result.boundaries())for(var node:after.reservoirs())if(node.id()==boundary.nodeId()&&!node.fixed()&&carriesMaterial(boundary)&&!rate(boundary))flush=true;
            flushed=flush;
            boolean crack=false;
            if(tagModel!=null)for(var boundary:result.boundaries())if(com.wormzjl.icheme.science.fluid.network.SoluteExchange.cracks(tagModel,boundary))crack=true;
            crackingExchanged=crack;
            boolean closures=true,filter=false,reaction=false;
            for(int p=0;p<after.pipes().size();p++) {
                var x=before.pipes().get(p);var y=after.pipes().get(p);
                if(x.id()!=y.id()||x.blockedDirections()!=y.blockedDirections()||x.forbiddenDirections()!=y.forbiddenDirections()||!Objects.equals(x.filter(),y.filter()))closures=false;
                if(y.filter()!=null)filter=true;
                if(x.reactionHeat()!=0||y.reactionHeat()!=0)reaction=true;
            }
            reacting=reaction;
            boolean transport=false,gross=false;
            for(var pipe:result.pipeTransfers()) {
                if(!pipe.forward().solids().empty()||!pipe.reverse().solids().empty())transport=true;
                if(pipe.forward().massKg()!=0||pipe.reverse().massKg()!=0)gross=true;
            }
            transitionFree=transitionFree(result.rejectionReasons());
            closuresUnchanged=closures;solidsUnchanged=solids;phasesUnchanged=phase;solidsInTransport=transport;hasFilter=filter;stateChange=state;
            // Rest is the identity of the map: nothing may move, not even back and forth inside the interval.
            exactZero=zero&&!gross;grossWithoutNet=zero&&gross;
        }
        /** Which of vapour, oil and aqueous liquid a node holds. */
        static int phases(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.State state) {
            return (state.vaporVolume()>0?1:0)|(state.labelVolume(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.OIL)>0?2:0)
                    |(state.labelVolume(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.AQUEOUS)>0?4:0);
        }
        private static boolean rate(com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer boundary) {
            var kind=boundary.kind();
            return kind==com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.VENT||kind==com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.SPILL
                ||kind==com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.ATMOSPHERE
                // What a contact vessel's solvent takes and what drains to its sump (batch 2026-12-25-amine-absorption).
                ||kind==com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.CONTACT||kind==com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.DRAIN
                // WP4b-2: a steady vessel's speciation exchange repeats each interval, and a span scales it with its length.
                ||kind.conversion();
        }
        private static boolean carriesMaterial(com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer boundary) {
            if(!boundary.solids().empty())return true;
            for(double n:boundary.moles())if(n!=0)return true;
            return false;
        }
        private static double endpointMass(PassiveNetwork graph,double[] nodeMass,double smallest,int node) {
            return graph.reservoirs().get(node).junction()?smallest:nodeMass[node];
        }
        double largestFlow(){double q=0;for(double v:result.averageMassFlows())q=Math.max(q,Math.abs(v));return q;}
        /**
         * The largest relative change of the interval: of any finite node's component (against that inventory),
         * internal energy (against {@link #energyScale}), temperature or pressure. Infinite when a component or
         * energy appears in a node that held none. This is the d of the plan's horizon {@code budget / d}.
         */
        double drift(){return Math.max(stateChange,inventoryDrift());}
        /**
         * d_inv of the slow-drift plan's horizon (T1): the largest relative change of any finite node's component (against
         * that inventory) or internal energy (against {@link #energyScale}); infinite when a component or energy appears in a
         * node that held none. {@link #drift} without the temperature and pressure.
         */
        double inventoryDrift() {
            double relative=0;
            for(int n=0;n<moles.length;n++) {
                if(moles[n]==null)continue;var node=after.reservoirs().get(n);var inventory=node.inventory().moles();
                if(energy[n]!=0){double scale=energyScale(node);if(scale<=0)return Double.POSITIVE_INFINITY;relative=Math.max(relative,Math.abs(energy[n])/scale);}
                for(int c=0;c<inventory.length;c++) {
                    double delta=moles[n][c];if(delta==0)continue;
                    if(inventory[c]<=0)return Double.POSITIVE_INFINITY;
                    relative=Math.max(relative,Math.abs(delta)/inventory[c]);
                }
            }
            return relative;
        }
    }
    /**
     * The energy a node's internal energy is compared with: its magnitude, but at least the thermal scale
     * {@code n R T}, since internal energy is measured from a reference state and may pass near zero where a
     * relative test on it alone would demand an absurdly small change.
     */
    static double energyScale(PassiveNetwork.Reservoir node) {
        double n=0;for(double v:node.inventory().moles())n+=v;
        return Math.max(Math.abs(node.inventory().internalEnergy()),n*8.314462618*node.state().temperature());
    }

    /** A solver rejection that records a solid transport transition inside the interval, as opposed to ordinary
     * step control or a closure the interval already started with (reported again at its own t = 0). */
    static boolean transitionFree(Map<String,Integer> reasons) {
        for(var key:reasons.keySet()) {
            if(key.startsWith("Solid transport transition"))return false;
            // A step on the pressure and flow model stands for one the exact solve could not take: no trajectory to replay.
            if(key.equals(PassiveIntervalSolver.MODEL_STEP))return false;
            // An interval whose step control met a phase hold (a phase set the network cannot carry, or the critical band,
            // counted under the hold's key prefix) is not replayed: the replay would carry the island along a trajectory
            // the solve itself could only just keep inside what the network carries.
            if(key.startsWith(com.wormzjl.icheme.science.fluid.thermo.ThermoHold.REASON_PREFIX))return false;
            int at=key.lastIndexOf("; t=");if(at<0)continue;
            try{if(Double.parseDouble(key.substring(at+4))>0)return false;}catch(NumberFormatException unreadable){return false;}
        }
        return true;
    }

    /**
     * How far the later of two intervals {@code span} intervals apart is from a stationary trend of the earlier one: the first discrete
     * difference, or null when there is none, and for each continuous test the smallest tolerance it passes at. The
     * pair is stationary at a tolerance {@code eps} exactly when {@code discrete} is null and every measure is at most
     * {@code eps} ({@link #refusal}); {@link #measure} is the smallest such {@code eps}. Slow-drift plan T1: the component,
     * energy and flow differences are per interval (divided by the span), and a steady temperature, pressure or flow drift is
     * not refused: {@code state} and {@code flowDrift} set the horizon against the state and flow budgets. {@code discrete}: unequal
     * durations; an interval not FULL, or with a solid transport transition, a closure, cake, phase or node-solid change
     * inside it; unequal modes, phases, blocked masks, filter cakes or fixed-node states. {@code state}: the larger
     * interval's largest relative temperature or pressure drift of a finite node (T1: it sets the horizon
     * against the state budget, it refuses nothing). {@code component} and {@code energy}: the largest change between the intervals of a finite node's
     * component or internal-energy change, relative to that inventory or {@link #energyScale}. {@code flow}: per pipe
     * the smaller of two ratios, the largest over the pipes: the change of its flow relative to the larger of that flow
     * and the island's largest flow, and the mass it moves in one interval relative to the smaller finite inventory it
     * draws on ({@link Summary#referenceMass}), so a pipe that moves less than {@code eps} of that inventory is quiet
     * (otherwise the relative test is ill-conditioned wherever the island's largest flow is solver noise, a settled
     * closed island at 1e-10 kg/s). {@code flowChange} and {@code flowMoves} are the two ratios of the pipe that sets
     * {@code flow}; {@code largestRelativeFlowChange} the largest first ratio over all pipes, for diagnostics. Nothing
     * here decides accounting: replay scales the recorded interval, so conservation is exact whatever the tolerance.
     * {@code flowDrift}: d_flow of the horizon, the largest relative flow change per interval over the pipes that are not
     * quiet (that move more than the tolerance the pair was measured at of the inventory they draw on).
     */
    public record Stationarity(String discrete,double state,double component,String componentAt,double energy,String energyAt,
                               double flow,String flowAt,double flowChange,double flowMoves,double largestRelativeFlowChange,double flowDrift) {
        /** The smallest tolerance at which the pair counts as stationary; infinity after a discrete difference. */
        public double measure(){return discrete!=null?Double.POSITIVE_INFINITY:Math.max(component,energy);}
        /** Why the pair is not stationary at {@code tolerance}, or null when it is: a discrete difference, a component or an energy. */
        public String refusal(double tolerance) {
            if(discrete!=null)return discrete;
            if(component>tolerance)return componentAt+" changed by "+component+" of its inventory per interval";
            if(energy>tolerance)return energyAt+" changed by "+energy+" of its scale per interval";
            return null;
        }
    }
    /** Two consecutive intervals, quiet pipes judged at the default tolerance. */
    static Stationarity stationarity(Summary a,Summary b){return stationarity(a,b,1,CertificatePolicy.defaults().stationaryTolerance());}
    /**
     * Interval {@code b} against {@code a}, whose start is {@code span} intervals before {@code b}'s (1 for consecutive
     * intervals; a horizon's revalidating slice against its certified interval spans the replay); a pipe that moves at most
     * {@code tolerance} of the inventory it draws on is quiet and sets no {@code flowDrift}.
     */
    static Stationarity stationarity(Summary a,Summary b,long span,double tolerance) {
        if(span<1)throw new IllegalArgumentException("Invalid stationarity span "+span);
        String discrete=discreteDifference(a,b);
        if(discrete!=null)return new Stationarity(discrete,0,0,null,0,null,0,null,0,0,0,0);
        double state=a.exactZero&&b.exactZero?0:Math.max(a.stateChange,b.stateChange);
        var y=b.after;double component=0,energy=0;String componentAt=null,energyAt=null;
        for(int n=0;n<y.reservoirs().size();n++) {
            if(b.moles[n]==null)continue;var t=y.reservoirs().get(n);
            var inventory=t.inventory().moles();
            for(int c=0;c<inventory.length;c++) {
                double change=Math.abs(b.moles[n][c]-a.moles[n][c])/span;if(change==0)continue;
                double ratio=inventory[c]>0?change/inventory[c]:Double.POSITIVE_INFINITY;
                if(ratio>component){component=ratio;componentAt="node "+t.id()+" component "+c;}
            }
            double change=Math.abs(b.energy[n]-a.energy[n])/span;
            if(change!=0){double scale=energyScale(t);double ratio=scale>0?change/scale:Double.POSITIVE_INFINITY;if(ratio>energy){energy=ratio;energyAt="node "+t.id()+" energy";}}
        }
        var q1=a.result.averageMassFlows();var q2=b.result.averageMassFlows();double reference=b.largestFlow(),seconds=b.seconds;
        double flow=0,worstChange=0,moves=0,largest=0,drift=0;String flowAt=null;
        for(int i=0;i<q2.length;i++) {
            double change=Math.abs(q2[i]-q1[i])/span;if(change==0)continue;
            double scale=Math.max(Math.abs(q2[i]),reference);
            double relative=scale>0?change/scale:Double.POSITIVE_INFINITY;
            double moved=Math.max(Math.abs(q1[i]),Math.abs(q2[i]))*seconds,mass=Math.min(a.referenceMass[i],b.referenceMass[i]);
            // No finite inventory behind the pipe (both ends boundaries) or an empty one: never quiet.
            double fraction=mass>0&&mass<Double.POSITIVE_INFINITY?moved/mass:Double.POSITIVE_INFINITY;
            double pipe=Math.min(relative,fraction);largest=Math.max(largest,relative);
            if(fraction>tolerance)drift=Math.max(drift,relative);
            if(pipe>flow){flow=pipe;worstChange=relative;moves=fraction;flowAt="pipe "+y.pipes().get(i).id();}
        }
        return new Stationarity(null,state,component,componentAt,energy,energyAt,flow,flowAt,worstChange,moves,largest,drift);
    }
    /** Everything that must repeat exactly between the two intervals, or null when it does. */
    private static String discreteDifference(Summary a,Summary b) {
        if(a.durationTicks!=b.durationTicks)return "interval lengths differ";
        if(!a.transitionFree||!b.transitionFree)return "a solid transport transition, a phase-hold rejection or a step on the pressure and flow model";
        if(!a.closuresUnchanged||!b.closuresUnchanged)return "a closure or filter cake changed";
        if(!a.solidsUnchanged||!b.solidsUnchanged)return "node solids changed";
        if(a.crackingExchanged||b.crackingExchanged)return "a cracking exchange";
        if(!a.phasesUnchanged||!b.phasesUnchanged||!Arrays.equals(a.phases,b.phases))return "a phase appeared or disappeared";
        if(!a.result.endpointModes().equals(b.result.endpointModes()))return "endpoint modes changed";
        var x=a.after;var y=b.after;
        if(x.reservoirs().size()!=y.reservoirs().size()||x.pipes().size()!=y.pipes().size())return "structure changed";
        for(int p=0;p<y.pipes().size();p++) {
            var s=x.pipes().get(p);var t=y.pipes().get(p);
            if(s.id()!=t.id()||s.blockedDirections()!=t.blockedDirections()||s.forbiddenDirections()!=t.forbiddenDirections()||!Objects.equals(s.filter(),t.filter()))return "a closure or filter cake changed";
        }
        for(int n=0;n<y.reservoirs().size();n++) {
            var s=x.reservoirs().get(n);var t=y.reservoirs().get(n);
            if(s.id()!=t.id()||s.kind()!=t.kind())return "structure changed";
            if(t.fixed()&&(!s.inventory().equals(t.inventory())||Double.doubleToLongBits(s.state().temperature())!=Double.doubleToLongBits(t.state().temperature())
                    ||Double.doubleToLongBits(s.state().pressure())!=Double.doubleToLongBits(t.state().pressure())))return "a fixed node changed";
        }
        return null;
    }
    /** Why the later interval is not a stationary repeat of the earlier one at {@code tolerance}, or null when it is; see {@link Stationarity}. */
    static String stationaryRefusal(Summary a,Summary b,double tolerance){return stationarity(a,b,1,tolerance).refusal(tolerance);}

    private final long baseTick,horizonTick;
    private final Summary summary;
    /** d_flow, the flow drift per interval the horizon was set from (T1): measured on the pair that issued the certificate. */
    private final double flowDrift;
    /**
     * Whether a replay moves tags: the base holds some, and the map is not the identity or the plan transforms tags (WP4r: a
     * hot vessel at rest still reacts over its span); otherwise a replay moves none and books none, at no cost.
     */
    private final boolean tagged;
    private IslandCertificate(Summary summary,long horizonTick,double flowDrift){this.summary=summary;baseTick=summary.endTick;this.horizonTick=horizonTick;this.flowDrift=flowDrift;tagged=(!summary.exactZero||!summary.plan.empty())&&tagged(summary.after);}
    private static boolean tagged(PassiveNetwork base) {
        for(var node:base.reservoirs())if(node.inventory().tags()!=null)return true;
        return false;
    }

    /**
     * The certificate the last interval supports, or empty with the reason. When every change, flow, gross pipe
     * transfer, boundary transfer and pump work of the interval is exactly zero (the identity map, d = 0) its horizon is
     * the policy's recheck period, or {@link Long#MAX_VALUE} without one; none when the averages are zero but something
     * still moved back and forth. Otherwise it also needs no solids in transport and no filter on the island, and a
     * horizon of at least one interval (slow-drift plan T1): {@code min(K_max, B_inv / d_inv, B_state / d_state,
     * B_flow / d_flow)} intervals, d_inv the largest relative per-interval change of any finite node component or
     * internal energy, d_state of its temperature or pressure, d_flow ({@code flowDrift}) of a pipe flow that is not quiet,
     * cut short before any extrapolated component could reach zero. A reacting certificate's horizon is then cut at the first interval whose start
     * makes an exchange ({@link #due}, WPX-1).
     */
    static Result issue(Summary last,CertificatePolicy policy){return issue(last,policy,0);}
    /** {@code flowDrift}: d_flow, measured on the pair that issues it ({@link Stationarity#flowDrift}). */
    static Result issue(Summary last,CertificatePolicy policy,double flowDrift) {
        var plain=unbounded(last,policy,flowDrift);
        return plain.certificate()==null?plain:due(plain.certificate(),policy);
    }
    /** {@link #issue} without the exchange's bound: the horizon of rest or drift only. */
    static Result unbounded(Summary last,CertificatePolicy policy){return unbounded(last,policy,0);}
    static Result unbounded(Summary last,CertificatePolicy policy,double flowDrift) {
        if(!(flowDrift>=0)||flowDrift==Double.POSITIVE_INFINITY)throw new IllegalArgumentException("Invalid flow drift "+flowDrift);
        if(!last.transitionFree||!last.closuresUnchanged||!last.solidsUnchanged||!last.phasesUnchanged)return Result.refused("the interval changed a closure, a cake, a phase or node solids");
        if(last.flushed)return Result.refused("the interval flushed a trace component");
        if(last.grossWithoutNet)return Result.refused("gross flow with a zero average is not rest");
        // WPK-3: a reaction heat is set per slice (CK-2: from a wall that changes); no steady interval repeats it.
        if(last.reacting)return Result.refused("a reaction heat on a connection");
        if(last.exactZero) {
            // The recheck period is play time, a schedule quantity: ticks, whatever the time factor.
            long horizon=policy.recheckSeconds()==0?Long.MAX_VALUE:Math.addExact(last.endTick,20L*policy.recheckSeconds());
            return Result.of(new IslandCertificate(last,horizon,0));
        }
        if(last.solidsInTransport)return Result.refused("solids in transport");
        if(last.hasFilter)return Result.refused("a filter on the island");
        double relative=last.inventoryDrift();long zeroLimit=Long.MAX_VALUE;
        if(relative==Double.POSITIVE_INFINITY)return Result.refused("material or energy appears in an empty node");
        for(int n=0;n<last.moles.length;n++) {
            if(last.moles[n]==null)continue;var inventory=last.after.reservoirs().get(n).inventory().moles();
            for(int c=0;c<inventory.length;c++){double delta=last.moles[n][c];if(delta<0)zeroLimit=Math.min(zeroLimit,(long)Math.ceil(inventory[c]/-delta)-1);}
        }
        long intervals=policy.maximumIntervals();
        if(relative>0)intervals=Math.min(intervals,(long)Math.floor(policy.inventoryBudget()/relative));
        intervals=Math.min(intervals,zeroLimit);
        if(intervals<1)return Result.refused("drift of "+relative+" per interval exceeds the inventory budget");
        // T1: a steady temperature, pressure or flow drift bounds the replay instead of refusing it.
        double state=last.stateChange;
        if(state>0){intervals=Math.min(intervals,(long)Math.floor(policy.stateBudget()/state));if(intervals<1)return Result.refused("a node's temperature or pressure drift of "+state+" per interval exceeds the state budget");}
        if(flowDrift>0){intervals=Math.min(intervals,(long)Math.floor(policy.flowBudget()/flowDrift));if(intervals<1)return Result.refused("pipe flow drift of "+flowDrift+" per interval exceeds the flow budget");}
        return Result.of(new IslandCertificate(last,Math.addExact(last.endTick,Math.multiplyExact(intervals,last.durationTicks)),flowDrift));
    }
    /**
     * {@code certificate} with its horizon cut at the first interval whose start makes an exchange (WPX-1): a replay runs no
     * exchange beyond the {@code SOLUTE} and {@code AQUEOUS} transfers its interval holds, so a certificate whose replay reaches a start where a
     * vessel's solid part, or a speciation part its interval does not book, is pending ({@link #exchangeDue}) ends there, and
     * the slice its horizon wakes makes the exchange. Refused when its base already holds one.
     * <p>
     * The interval starts are {@code base + n duration}. Under a certificate the tags that feed a solid record only grow
     * toward their limit along the replay: at rest a first-order record leaves {@code (1 + k t / p)^-p} of its use over p
     * equal parts ({@link #parts}), which falls with t and with p, so its products grow; the at-once transfer (D-r9) turns
     * the excess {@code max(0, cores - factor resins)} into fines, and that excess grows as the cores grow and the resins
     * fall; nothing takes fines out of a resting vessel. A flowing vessel's tags move in one implicit step
     * {@code (I + t A)^-1 (x0 + t b)} from a base the stationary intervals left at its steady values. So once due, due later
     * on: the test runs first at the last start the horizon allows (one evaluation for a certificate that never exchanges),
     * then at n = 1, 2, 4, ... up to it, then by bisection between the last start not due and the first due. Where a vessel's
     * tags were not monotone, a transient passing of the flag between two tested starts would go unseen, as before; the start
     * found is always one where the exchange is due. Each test is one {@link #graphAt}: one tag pass, or at most
     * {@link #MOST_PARTS} at rest, whatever n is; at most {@code 2 log2(n) + 3} tests per certificate, where it is issued
     * (the server thread, after a round's closure) or restored.
     */
    private static Result due(IslandCertificate certificate,CertificatePolicy policy) {
        var last=certificate.summary;
        if(!certificate.tagged||last.plan.empty()||last.model==null)return Result.of(certificate);
        long base=certificate.baseTick,d=last.durationTicks,horizon=certificate.horizonTick;
        if(certificate.exchangeDue(certificate.graphAt(base)))return Result.refused("an exchange is due at its base");
        long most=(horizon-base)/d;
        if(most<1||!certificate.exchangeDue(certificate.graphAt(base+most*d)))return Result.of(certificate);
        long below=0,above=most;
        for(long n=1;n<most;n=n>most/2?most:2*n){if(certificate.exchangeDue(certificate.graphAt(base+n*d))){above=n;break;}below=n;}
        while(above-below>1){long mid=below+(above-below)/2;if(certificate.exchangeDue(certificate.graphAt(base+mid*d)))above=mid;else below=mid;}
        return Result.of(new IslandCertificate(last,base+above*d,certificate.flowDrift));
    }
    /**
     * Whether an interval starting from {@code graph}, a replay of this certificate, would make an exchange its interval does
     * not hold (WPX-1): a vessel's solid part pending ({@code SoluteExchange.pending}; a certified interval holds no solid
     * exchange, a vessel whose solids change is refused one), or its speciation part pending where the certified interval
     * books no {@code SOLUTE} or {@code AQUEOUS} transfer without solids ({@link #speciationExchanged}). A vessel its interval asked, and that kept its
     * split, is not pending: its nodes say so, and nothing here solves a water.
     */
    boolean exchangeDue(PassiveNetwork graph) {
        if(summary.model==null)return false;
        var pending=SoluteExchange.pending(graph,summary.model);
        // T2: a certified interval holds no cracking exchange (crackingExchanged), so a vessel whose cracking part is due ends it.
        if(!pending.solid().isEmpty()||!pending.cracking().isEmpty())return true;
        if(pending.speciation().isEmpty())return false;
        var booked=speciationExchanged();
        for(long node:pending.speciation())if(!booked.contains(node))return true;
        return false;
    }
    /** A certificate, or the reason there is none. */
    record Result(IslandCertificate certificate,String refusal) {
        static Result of(IslandCertificate certificate){return new Result(certificate,null);}
        static Result refused(String reason){return new Result(null,reason);}
    }

    // ---------------- persistence (plan section 3.5) ----------------

    /**
     * The revision of what replay takes as fixed about an island and of how a saved certificate's interval is read back
     * (AGENTS.md, "Saves and data formats": an identity is a declared revision). Bump it when a change alters what a
     * replayed island holds fixed (the laws, settings or node facts a replay carries over from its interval's graph), or
     * when the saved interval's decoding changes so that a restored certificate would replay another result than the one it
     * was issued with. A saved certificate of another replay revision is discarded on load and its island keeps its
     * inventory. Saves before this constant carry a 64-digit graph digest here (identity 10 and older), which is never a
     * declared revision. A token of letters, digits, {@code _}, {@code .} and {@code -}, at most 32 characters (the
     * checkpoint's field, {@link FluidCheckpointCodec#replayField}).
     */
    public static final String REPLAY_REVISION="replay-3";

    /**
     * The validity signature of a certificate: the model's full property revision ({@link FluidThermodynamics#revision},
     * which also carries the velocity clamp, the trace cutoff and the solid settings) with the revisions of the water chemistry's records its
     * list reads ({@code AqueousPlan.revision}: no other identity names them, and a resting vessel would keep their old split), the six certificate policy values
     * it was issued under, and the {@link #REPLAY_REVISION replay revision} of the code that issued it. Replay repeats one
     * solved interval of one graph under one model and one policy, so a certificate holds only under the signature it was
     * issued with; a saved one whose signature is not its island's current one is discarded on load and the island keeps
     * its inventory. A change of the graph while the island runs (a topology event, a setting, a device edit, a partner's
     * commit) ends the certificate where it happens, never through the signature.
     */
    public record Signature(String propertyRevision,String policy,String replay) {
        /** The longest property revision: the model's carries the package's fluid identity about three times (its
         * hydrocarbon model's revision about twice, its viscosity's once: 19,888 and 10,339 characters on a fluid identity of
         * 10,086 for {@code icheme:refinery}, 30,244 in all), each identity at most
         * {@link com.wormzjl.icheme.science.material.MaterialCatalog#MAX_IDENTITY}, and its tags; the model itself refuses a
         * revision above 65,535 UTF-8 bytes ({@code FluidThermodynamics.MAX_THERMODYNAMIC_REVISION_BYTES}). */
        static final int MAXIMUM_PROPERTY_REVISION=1<<16;
        public Signature {
            Objects.requireNonNull(propertyRevision);Objects.requireNonNull(policy);Objects.requireNonNull(replay);
            if(propertyRevision.isBlank()||propertyRevision.length()>MAXIMUM_PROPERTY_REVISION||policy.isBlank()||policy.length()>512||!replay.matches("[A-Za-z0-9_.-]{1,64}"))
                throw new IllegalArgumentException("Invalid certificate signature");
        }
        /** The signature a certificate gets under this model and policy from this code. */
        public static Signature of(FluidThermodynamics model,CertificatePolicy policy) {
            var water=model.tagModel().aqueous();
            return new Signature(water==null?model.revision():model.revision()+";aqueous="+water.revision(),policyValues(policy),REPLAY_REVISION);
        }
        /** Which part of this signature differs from {@code current}, or null when none does. */
        public String difference(Signature current) {
            if(!propertyRevision.equals(current.propertyRevision))return "property revision";
            if(!policy.equals(current.policy))return "certificate policy ("+policy+" when saved, "+current.policy+" now)";
            if(!replay.equals(current.replay))return "replay revision";
            return null;
        }
    }
    /** The eight policy values, exactly (doubles in hexadecimal), in a fixed order. */
    static String policyValues(CertificatePolicy policy) {
        return "restDetection="+policy.enabled()+";stationaryTolerance="+Double.toHexString(policy.stationaryTolerance())
                +";inventoryBudget="+Double.toHexString(policy.inventoryBudget())+";maximumIntervals="+policy.maximumIntervals()
                +";confirmIntervals="+policy.confirmIntervals()+";recheckSeconds="+policy.recheckSeconds()
                +";stateBudget="+Double.toHexString(policy.stateBudget())+";flowBudget="+Double.toHexString(policy.flowBudget());
    }
    /**
     * A certificate as a checkpoint keeps it: the tick its island first certified (a renewal keeps it), its horizon,
     * the solved interval it replays together with the graph that interval started from, and the signature it was
     * issued under. The interval's end is the certificate's base tick; its result's graph is the base graph. {@code plan}
     * is the transformations the certificate's span applies (WP4r-2: one span, one plan); {@code planDropped} is not saved:
     * the reason a load dropped the saved plan (a record the catalog no longer holds at its revision), null otherwise, and
     * such a certificate is discarded after its island is materialised with the empty plan.
     */
    public record Saved(long sinceTick,long horizonTick,Interval interval,Signature signature,com.wormzjl.icheme.science.reaction.TagPlan plan,String planDropped,double flowDrift) {
        /** A certificate without transformations. */
        public Saved(long sinceTick,long horizonTick,Interval interval,Signature signature){this(sinceTick,horizonTick,interval,signature,com.wormzjl.icheme.science.reaction.TagPlan.EMPTY,null);}
        /** A certificate with its span's {@code plan}. */
        public Saved(long sinceTick,long horizonTick,Interval interval,Signature signature,com.wormzjl.icheme.science.reaction.TagPlan plan){this(sinceTick,horizonTick,interval,signature,plan,null);}
        /** A certificate whose horizon no flow drift limited. */
        public Saved(long sinceTick,long horizonTick,Interval interval,Signature signature,com.wormzjl.icheme.science.reaction.TagPlan plan,String planDropped){this(sinceTick,horizonTick,interval,signature,plan,planDropped,0);}
        public Saved {
            Objects.requireNonNull(interval);Objects.requireNonNull(signature);Objects.requireNonNull(plan);
            if(!(flowDrift>=0)||flowDrift==Double.POSITIVE_INFINITY)throw new IllegalArgumentException("Invalid saved flow drift "+flowDrift);
            if(planDropped!=null&&!plan.empty())throw new IllegalArgumentException("A dropped saved plan replays with the empty plan");
            if(sinceTick<0||sinceTick>interval.endTick()||horizonTick<=interval.endTick())
                throw new IllegalArgumentException("Saved certificate needs 0 <= since <= base < horizon: since "+sinceTick+", base "+interval.endTick()+", horizon "+horizonTick);
        }
        public long baseTick(){return interval.endTick();}
        @Override public String toString(){return "Saved[since "+sinceTick+", base "+baseTick()+", horizon "+horizonTick+", "+signature.replay()+"]";}
    }
    /**
     * The replay arithmetic of a saved certificate, rebuilt from its interval without judging whether it still holds:
     * what a load materialises its island from, from the base tick to the saved committed tick. Refuses an interval
     * whose length disagrees with its result, a structure change inside it, or nonfinite per-interval deltas.
     */
    static IslandCertificate rebuild(Saved saved,double[] molecularWeights){return rebuild(saved,molecularWeights,SimulationTime.ONLINE);}
    /** {@code time} is the factor the island runs under: a saved interval's seconds must be its ticks under it. */
    static IslandCertificate rebuild(Saved saved,double[] molecularWeights,SimulationTime time){return rebuild(saved,interval->new Summary(interval,molecularWeights,time),time);}
    /** {@link #rebuild(Saved,double[],SimulationTime)} on the island's {@code model}, on whose tag axis a replay moves tags. Its base's waters are read again:
     * a replay solves none, and no save holds them. */
    static IslandCertificate rebuild(Saved saved,FluidThermodynamics model) {
        return rebuild(saved,interval->new Summary(new Interval(interval.startTick(),interval.endTick(),interval.before(),
                interval.result().on(com.wormzjl.icheme.science.fluid.network.WaterReadings.read(interval.result().graph(),model))),model,saved.plan()),model.time());
    }
    private static IslandCertificate rebuild(Saved saved,java.util.function.Function<Interval,Summary> summarise,SimulationTime time) {
        var interval=saved.interval();
        if(interval.result().advancedSeconds()!=time.seconds(interval.endTick()-interval.startTick()))
            throw new IllegalArgumentException("Saved certificate interval ["+interval.startTick()+", "+interval.endTick()+"] disagrees with its result of "+interval.result().advancedSeconds()+" s");
        var summary=summarise.apply(interval);
        for(int n=0;n<summary.moles.length;n++) {
            if(summary.moles[n]==null)continue;
            for(double delta:summary.moles[n])if(!Double.isFinite(delta))throw new IllegalArgumentException("Saved certificate has a nonfinite component delta at node "+summary.after.reservoirs().get(n).id());
            if(!Double.isFinite(summary.energy[n]))throw new IllegalArgumentException("Saved certificate has a nonfinite energy delta at node "+summary.after.reservoirs().get(n).id());
        }
        return new IslandCertificate(summary,saved.horizonTick(),saved.flowDrift());
    }
    /** A saved certificate judged for its island now: the certificate, or null with the reason it is discarded. */
    record Restored(IslandCertificate certificate,String discarded) {}
    /**
     * Whether a saved certificate still holds under the island's current model and policy: off when certificates are
     * off, discarded when any part of its signature differs. A matching signature with a horizon that the saved
     * interval does not give under that same policy is inconsistent data, and the load is refused.
     */
    static Restored restore(Saved saved,FluidThermodynamics model,CertificatePolicy policy) {
        if(!policy.enabled())return new Restored(null,"certificates are off (restDetection=false)");
        String difference=saved.signature().difference(Signature.of(model,policy));
        if(difference!=null)return new Restored(null,"its "+difference+" changed");
        if(saved.planDropped()!=null)return new Restored(null,"its reactions' plan "+saved.planDropped());
        var rebuilt=rebuild(saved,model);
        var issued=issue(rebuilt.summary,policy,saved.flowDrift());
        // A certificate saved before its horizon was cut at a due exchange (WPX-1): its state, discarded; the island solves again.
        if((issued.certificate()==null||issued.certificate().horizonTick!=saved.horizonTick())&&unbounded(rebuilt.summary,policy,saved.flowDrift()).certificate() instanceof IslandCertificate plain
                &&plain.horizonTick==saved.horizonTick())
            return new Restored(null,"its horizon was set before a due exchange ended a certificate");
        if(issued.certificate()==null||issued.certificate().horizonTick!=saved.horizonTick())
            throw new IllegalArgumentException("Saved certificate with horizon "+saved.horizonTick()+" is not the certificate its interval gives under its own signature: "
                    +(issued.certificate()==null?issued.refusal():"horizon "+issued.certificate().horizonTick));
        return new Restored(issued.certificate(),null);
    }
    /** The solved interval this certificate replays, with the graph it started from. */
    public Interval interval(){return summary.interval;}
    private java.util.Set<Long> speciationExchanged;
    /**
     * The nodes at which the certified interval books a {@code SOLUTE} or {@code AQUEOUS} transfer without solids, a speciation exchange its
     * span replays as a rate (WP4c fix-up): built once per certificate.
     */
    public java.util.Set<Long> speciationExchanged() {
        var out=speciationExchanged;
        if(out==null) {
            var set=new java.util.HashSet<Long>();
            for(var b:summary.interval.result().boundaries())if(b.kind().conversion()&&b.solids().empty())set.add(b.nodeId());
            speciationExchanged=out=java.util.Set.copyOf(set);
        }
        return out;
    }

    /**
     * The per-interval change d the horizon was set from: the largest of d_inv, d_state and d_flow (T1); zero for the
     * identity map, where every change, flow and transfer of the interval is exactly zero.
     */
    public double drift(){return summary.exactZero?0:Math.max(summary.drift(),flowDrift);}
    /** d_flow, the flow drift per interval the horizon was set from; saved with the certificate. */
    public double flowDrift(){return flowDrift;}
    /** The committed tick the certificate was issued at: the end of its qualifying interval. */
    public long baseTick(){return baseTick;}
    /** The last tick replay may reach; {@link Long#MAX_VALUE} for an identity map that is never rechecked. */
    public long horizonTick(){return horizonTick;}
    Summary summary(){return summary;}
    /** The island's largest pipe flow in kg/s, which the certificate keeps replaying (zero at rest). */
    public double largestFlow(){return summary.largestFlow();}

    /**
     * The island at tick t: base inventories plus the replayed fraction of the recorded change, base states, and the base's
     * tags moved over the span base to t ({@link #span}; D-j: a preview, a load and a materialisation agree).
     */
    PassiveNetwork graphAt(long tick) {
        if(tick<baseTick||tick>horizonTick)throw new IllegalArgumentException("Replay outside the certificate window");
        return span(tick).graph();
    }
    /** {@link #graphAt}'s moles and energy, with the base's tags as they are: the graph the span's tag pass reads its end moles from. */
    private PassiveNetwork moved(long tick) {
        var base=summary.after;if(summary.exactZero||tick==baseTick)return base;
        double f=(tick-baseTick)/(double)summary.durationTicks;var nodes=new ArrayList<PassiveNetwork.Reservoir>(base.reservoirs().size());
        for(int n=0;n<base.reservoirs().size();n++) {
            var node=base.reservoirs().get(n);
            if(summary.moles[n]==null){nodes.add(node);continue;}
            var inventory=node.inventory();var moles=inventory.moles();
            for(int c=0;c<moles.length;c++)moles[c]+=f*summary.moles[n][c];
            nodes.add(new PassiveNetwork.Reservoir(node.id(),node.elevation(),node.state(),node.kind(),
                    inventory.with(moles,inventory.internalEnergy()+f*summary.energy[n],inventory.solids()),node.water()));
        }
        return new PassiveNetwork(nodes,base.pipes(),base.scheduledTransfers());
    }
    /**
     * The tags of the span base to {@code tick}: the graph at {@code tick} with its tags, and what crossed the island's
     * boundary over the whole span (cumulative, from the base).
     */
    private record Span(long tick,PassiveNetwork graph,List<TagTransport.Boundary> tagBoundaries) {}
    /**
     * The last span with tags computed, so that the usual sequence (materialise to t1, then to t2) runs one tag pass per
     * materialisation. Read and written on the server thread only: the coordinator's materialisation and its presentation
     * read ({@code IslandCoordinator.presentation} checks its owner); a load's certificate ({@code FluidCheckpointCodec}) is
     * its own, not shared.
     */
    private Span cached;
    /**
     * The span base to {@code tick} (D-h): the span's interval scaled as {@link #replay} scales it, on the graph
     * {@link #moved} builds, and the base's tags moved over it in one implicit step ({@link TagTransport#apply}). The base
     * itself at the base tick and for the identity map.
     */
    private Span span(long tick) {
        if(!tagged||tick==baseTick)return new Span(tick,moved(tick),List.of());
        var last=cached;if(last!=null&&last.tick()==tick)return last;
        if(summary.tagModel==null)throw new IllegalStateException("A certificate without a tag model replays a base that holds tags");
        var whole=scaled(baseTick,tick,moved(tick));
        int n=parts(whole.advancedSeconds());
        if(n==1) {
            var result=TagTransport.apply(summary.tagModel,summary.after,whole,summary.plan);
            var span=new Span(tick,result.graph(),result.tagBoundaries());cached=span;return span;
        }
        // A resting island (nothing moves): the same part, of the span's seconds over n, on the graph the part before left.
        var part=seconds(whole,whole.advancedSeconds()/n);var graph=summary.after;var boundaries=new ArrayList<TagTransport.Boundary>();
        for(int k=0;k<n;k++){var result=TagTransport.apply(summary.tagModel,graph,part,summary.plan);graph=result.graph();boundaries.addAll(result.tagBoundaries());}
        var span=new Span(tick,graph,List.copyOf(boundaries));cached=span;return span;
    }
    /** The largest share of one part of a resting span's first-order loss, {@code k dt / n} (WP4r-2). */
    static final double PART_SHARE=.1;
    /** The most parts a resting span's pass runs in (WP4r-2): above them less than 0.3 % of the start is left. */
    static final int MOST_PARTS=64;
    /**
     * In how many equal parts the tag pass runs over a span of {@code seconds} (WP4r-2): {@code min(64, ceil(kmax seconds /
     * 0.1))} for a resting ({@code exactZero}) summary whose plan has a first-order term at a node, so that a closed vessel at
     * rest reacts as its slices would ({@code exp(-k t)} within 4.7 % of its rate); one otherwise. A function of the plan and
     * the span's length only, so one tick gives one graph (D-h, D-j).
     */
    private int parts(double seconds) {
        double k=summary.plan.largestNodeCoefficient();
        if(!summary.exactZero||!(k>0))return 1;
        return (int)Math.max(1,Math.min(MOST_PARTS,Math.ceil(k*seconds/PART_SHARE)));
    }
    /** {@code result} with its seconds set to {@code seconds}: a resting span's part, whose transfers are all zero. */
    private static PassiveIntervalSolver.Result seconds(PassiveIntervalSolver.Result result,double seconds) {
        return new PassiveIntervalSolver.Result(result.graph(),seconds,result.averageMassFlows(),result.acceptedSubsteps(),result.rejectedSubsteps(),result.pumpWorkJoule(),result.boundaries(),
                result.rejectionReasons(),result.endpointModes(),result.endpointHeads(),result.endpointFlows(),result.pipeTransfers(),result.observations(),result.towers());
    }
    /**
     * The accounting of the replayed span [from, to]: the recorded interval scaled by its fraction, on the graph at {@code to};
     * its tag bookings the span base to {@code to} less the span base to {@code from} ({@link #span}).
     */
    PassiveIntervalSolver.Result replay(long from,long to) {
        if(to<=from)throw new IllegalArgumentException("Empty replay");
        if(to<baseTick||to>horizonTick||tagged&&from<baseTick)throw new IllegalArgumentException("Replay outside the certificate window");
        // The earlier span first: in the usual sequence it is the one the last materialisation cached.
        var start=!tagged||from==baseTick?List.<TagTransport.Boundary>of():span(from).tagBoundaries();var end=span(to);
        var scaled=scaled(from,to,end.graph());
        var tags=difference(end.tagBoundaries(),start);
        return tags.isEmpty()?scaled:new PassiveIntervalSolver.Result(scaled.graph(),scaled.advancedSeconds(),scaled.averageMassFlows(),scaled.acceptedSubsteps(),scaled.rejectedSubsteps(),
                scaled.pumpWorkJoule(),scaled.boundaries(),scaled.rejectionReasons(),scaled.endpointModes(),scaled.endpointHeads(),scaled.endpointFlows(),scaled.pipeTransfers(),
                scaled.observations(),scaled.towers(),tags);
    }
    /**
     * {@code to} less {@code from}, per (node, kind, direction) and per (tag, carrier); a difference below 0 is booked with
     * the other direction (a booking's amounts are never negative). Ordered by node, kind, then entered before left, as
     * {@link TagTransport} orders its own.
     */
    static List<TagTransport.Boundary> difference(List<TagTransport.Boundary> to,List<TagTransport.Boundary> from) {
        if(from.isEmpty())return to;
        record Site(long nodeId,ConservativeTransport.BoundaryTransfer.Kind kind) {}
        var net=new HashMap<Site,double[][][]>();int tags=0,carriers=0;
        for(int side=0;side<2;side++)for(var b:side==0?to:from) {
            var kg=b.kg();tags=kg.tags();carriers=kg.carriers();
            var at=net.computeIfAbsent(new Site(b.nodeId(),b.kind()),key->new double[2][][]);int d=b.direction()==1?0:1;
            if(at[d]==null)at[d]=new double[kg.tags()][kg.carriers()];
            for(int t=0;t<kg.tags();t++)for(int c=0;c<kg.carriers();c++)at[d][t][c]+=side==0?kg.get(t,c):-kg.get(t,c);
        }
        var sites=new ArrayList<>(net.keySet());sites.sort(Comparator.comparingLong(Site::nodeId).thenComparing(Site::kind));
        var out=new ArrayList<TagTransport.Boundary>();
        for(var site:sites) {
            var at=net.get(site);var entered=new double[tags][carriers];var left=new double[tags][carriers];
            for(int t=0;t<tags;t++)for(int c=0;c<carriers;c++) {
                double in=at[0]==null?0:at[0][t][c],away=at[1]==null?0:at[1][t][c];
                if(in>0)entered[t][c]+=in;else left[t][c]-=in;
                if(away>0)left[t][c]+=away;else entered[t][c]-=away;
            }
            var e=TagSet.of(entered,carriers);var l=TagSet.of(left,carriers);
            if(!e.zero())out.add(new TagTransport.Boundary(site.nodeId(),site.kind(),e,1));
            if(!l.zero())out.add(new TagTransport.Boundary(site.nodeId(),site.kind(),l,-1));
        }
        return out;
    }
    /** The recorded interval scaled to the span [from, to], on {@code graph}. */
    private PassiveIntervalSolver.Result scaled(long from,long to,PassiveNetwork graph) {
        var recorded=summary.result;double g=(to-from)/(double)summary.durationTicks;
        var boundaries=new ArrayList<ConservativeTransport.BoundaryTransfer>(recorded.boundaries().size());
        for(var b:recorded.boundaries()) {
            var moles=b.moles();for(int c=0;c<moles.length;c++)moles[c]*=g;
            boundaries.add(new ConservativeTransport.BoundaryTransfer(b.nodeId(),moles,g*b.totalEnergyJoule(),b.solids().scale(g),b.solidDirection(),b.kind()));
        }
        var pipes=new ArrayList<PipeTransfer>(recorded.pipeTransfers().size());
        for(var p:recorded.pipeTransfers())pipes.add(new PipeTransfer(p.pipeId(),scale(p.forward(),g),scale(p.reverse(),g)));
        return new PassiveIntervalSolver.Result(graph,summary.time.seconds(to-from),recorded.averageMassFlows(),0,0,g*recorded.pumpWorkJoule(),boundaries,Map.of(),
                recorded.endpointModes(),recorded.endpointHeads(),recorded.endpointFlows(),pipes,recorded.observations(),recorded.towers());
    }
    private static PipeTransfer.Stream scale(PipeTransfer.Stream stream,double g) {
        var phases=stream.phaseMoles();for(var phase:phases)for(int c=0;c<phase.length;c++)phase[c]*=g;
        var volumes=stream.phaseVolumes();for(int p=0;p<volumes.length;p++)volumes[p]*=g;
        return new PipeTransfer.Stream(g*stream.massKg(),phases,volumes,stream.solids().empty()?SolidInventory.EMPTY:stream.solids().scale(g));
    }
}
