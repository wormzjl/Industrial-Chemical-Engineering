package com.wormzjl.icheme.science.plant.port;

import com.wormzjl.icheme.science.thermo.NumericalBox;

/**
 * What a check valve that parts two networks shows each of them for the next cycle (batch 2026-12-25-amine-absorption,
 * {@code CHECK_VALVE_CUT_PLAN.md} section 3.3; form A, ruled 2026-12-29). Its upstream line ends in a void, its downstream line starts at a
 * generator, and between them stands an account. Nothing here holds a fluid or a graph: pressures (Pa), flows (kg/s) and masses (kg) in, two
 * offers and the state out.
 *
 * <p>In a real plant the two sides stand at one pressure and pass one flow. Here each is solved for a cycle against what the other showed
 * before, so the law finds that pressure and flow from what each side's last solve says of it:
 * <ol>
 * <li>Each side's local law is P = E - r q^2 upstream and P = E + r q^2 downstream: r from the slope of its pressure in its flow, E the pressure
 * it stands at without flow. A side whose r q^2 is over {@link #HOLDS} times its pressure, downstream over its pressure, for no line starts under a vacuum, holds its flow whatever the pressure (a level
 * valve, a displacement pump, a flow valve behind the check valve, a pipe near the greatest speed): its r is infinite.</li>
 * <li>Where the two laws meet is the flow and the pressure of the joined line.</li>
 * <li>The side with the larger r hands the flow over and the other the pressure: the error of either shrinks by the ratio of the two each cycle.
 * Of two sides that both hold a flow, the smaller flow is the line's.</li>
 * <li>While the valve passes anything the answer goes {@link #DAMPING} of the way: valves side by side answer at once and would overshoot.</li>
 * <li>The flow is corrected to bring the account from outside {@link #LEAST} to {@link #MOST} cycles back to {@link #REST}; over {@link #FULL} cycles
 * the void shuts, as behind a blocked line, and what is over them leaves in four, however small the flow is by then: of two check valves in a row the second
 * takes the first one's starved trickle for the flow its line holds, and gave a stock of a hundred cycles of it back at one and a half times that trickle.</li>
 * <li>Before a flow the void stands half way between the two sides' still pressures, or the upstream line runs down to the downstream one's in
 * its first cycle, and it lets in little until the downstream line has shown what it takes. A shut valve gives its stock at the pressure its source stood at while it came in ({@link State#inlet}), so the stock leaves.</li>
 * <li>Where the downstream side stands no lower than the upstream one can reach, the valve is shut: the void shows the downstream pressure, and
 * what the account holds goes out at the pressure it came in at.</li>
 * <li>Nothing is given over the pressure the upstream line has at the valve in that cycle, for a check valve raises none; where nothing comes in, the stock gives at the pressure it came in at. What an upstream line that holds
 * its flow could reach it does not say, so its void is shown the pressure the downstream line needs, a vessel that fills what the next cycle brings it to, up to {@link #GROWTH} times the highest either line has shown: the line passes its flow there, and that pressure is given from the
 * next cycle on, or it passes none, and what it stands at then is all there is and the line's flow what the downstream one takes there.</li>
 * </ol>
 *
 * <p>Three stated limits: of two or three valves in a row between a pump and an open line about one case in fifty keeps swinging by some hundredths; four or more pumps side by side that their line throttles to under half their flow keep swinging, which
 * {@link State#settled} says; and two gas volumes that would equalise within a cycle end up to 8 % off their common pressure, the downstream one over the upstream one, as a real valve
 * leaves them after a surge; what came in last, up to a cycle of it, may stay in the account at the pressure it came in at, until the downstream one stands under that.
 */
public final class CheckLaw {
    /** The upstream side holds its flow where its law's drop at that flow is over this many times its pressure; the downstream one where it is over its pressure. */
    public static final double HOLDS=10;
    /**
     * How many times what the downstream line took in the last cycle, or the first flow, the next one may bring. A side's law says little that far from where it was seen: from 2.7 kg/s taken and .4 given of
     * an all but empty valve the two laws met at 2,650, and 2,250 kg stood in it before it shut.
     * The pressure an upstream line that holds its flow is asked for goes no further than this many times the highest either line has shown: a downstream line of 12.5 bar that took 1e-6 kg/s was read as needing 109,000 bar
     * for 3.8 kg/s. Shown more than it stands at, the upstream line passes nothing and says so; where it does pass its flow, the next cycle asks for more.
     */
    static final double GROWTH=4;
    /** The share of the way to the new answer taken each cycle from the last one with a flow. */
    public static final double DAMPING=.6;
    /** The account, in cycles of the flow: left alone from {@link #LEAST} to {@link #MOST}, brought back to {@link #REST} from outside; the void shuts over {@link #FULL}, of the flow the downstream line takes where the
     * upstream one brings less: the second of two valves in a row shut for ten cycles on a trickle the empty first one gave it, and ran dry. */
    public static final double LEAST=1.25,MOST=2,REST=1.5,FULL=3;
    /** The two sides change over who hands the flow once the one's r is this many times the other's. */
    static final double CHANGE=1.5;
    /** The share of the account a wide-open generator offers at most: twice the valves' deadband under it, or its makeup may not stand from cycle to cycle (as the storage tank's outlet). */
    public static final double OFFERED=.998;
    /** How far from the answer's pressure the side that is told the flow may be shown its own, so that its valve regulates. */
    static final double BAND=.1;
    /** How far over the pressure its flow needs behind the valve a line that holds that flow is shown its void at least: a shown pressure may stand off by a hundredth, and what is given is never over the void's. */
    static final double MARGIN=.005;
    /**
     * A drop r q^2 under this share of the pressure does not raise a known r. A pump that passes a trickle just under the pressure it stands still at has
     * a slope that says nothing of its flow: taken as it is, the law stood at no flow for good. The smaller r moves the pressure by no more than this share.
     */
    static final double FAINT=1e-3;
    /** The cycles of swinging after which a valve reads not settled, and those of a steady flow that end the reading; and those that end the count before it shows. */
    public static final int RESTLESS=8;
    static final int STEADY=3;
    /** No flow, kg/s; the least and the greatest pressure shown, Pa, over which no state is formed; a flow no line reaches: wide open. */
    static final double STILL=1e-9,FLOOR=1e3,CEILING=NumericalBox.MAXIMUM_PRESSURE;
    public static final double OPEN=1e9;

    private CheckLaw(){}

    /**
     * What one side's line did in the cycle that ended. {@code mass}: what passed, kg. {@code flow}: at its end, kg/s. {@code pressure}: at the valve at
     * its end, Pa: the port's own where its valve stood wide open, the line's where it regulated. {@code still}: the pressure the line stands at
     * there without flow, Pa (behind a blocked line, the one it was offered). {@code slope}: |dP/dq| at the valve, Pa s/kg; infinite where the pressure
     * does not move the flow, NaN where the solve could not say.
     */
    public record Side(double mass,double flow,double pressure,double still,double slope) {
        public Side {
            if(!(mass>=0)||!(flow>=0)||!(pressure>0)||!(still>=0)||slope<0||!Double.isFinite(mass)||!Double.isFinite(flow)||!Double.isFinite(pressure)||!Double.isFinite(still))
                throw new IllegalArgumentException("Invalid check valve side: "+mass+" kg, "+flow+" kg/s, "+pressure+" Pa, "+still+" Pa, "+slope+" Pa s/kg");
        }
    }
    /** What the two ports show for the next cycle: a pressure (Pa) and the most each passes (kg/s; {@link #OPEN}: wide open). */
    public record Offer(double voidPressure,double voidFlow,double givePressure,double giveFlow) {
        /** Whether a state is formed at both pressures. */
        public boolean stands(){return voidPressure>=NumericalBox.MINIMUM_PRESSURE&&voidPressure<=CEILING&&givePressure>=NumericalBox.MINIMUM_PRESSURE&&givePressure<=CEILING;}
    }
    /**
     * The swings of the flow given, for the page only: the flow {@code last} cycle and at its last {@code turn}, the size of the last {@code swing}
     * between two turns, the way it goes, the cycles it has stood within a hundredth, and the cycles since its swings last halved, both counted to
     * {@link #RESTLESS}. At {@link #RESTLESS} the reading shows, and holds until the flow has stood for as many cycles.
     */
    public record Swings(double last,double turn,double swing,int way,int quiet,int restless) {
        static final Swings NONE=new Swings(0,0,0,0,0,0);
        Swings after(double given) {
            double move=given-last;boolean shown=restless>=RESTLESS;int more=Math.min(RESTLESS,restless+1);
            if(!(Math.abs(move)>.01*Math.max(given,last))) {
                int still=Math.min(RESTLESS,quiet+1);
                return still>=(shown?RESTLESS:STEADY)?new Swings(given,turn,0,0,still,0):new Swings(given,turn,swing,way,still,swing>0?more:restless);
            }
            int now=move>0?1:-1;
            if(now!=-way)return new Swings(given,now!=way?last:turn,swing,now,0,swing>0?more:restless);
            double size=Math.abs(last-turn);
            return new Swings(given,last,size,now,0,shown||swing>0&&size>=.5*swing?more:0);
        }
    }
    /**
     * What a check valve keeps from cycle to cycle beside its account. {@code flowDown}: the generator is told the flow and the void the pressure, or the
     * other way round. {@code upR}, {@code downR}: each side's r, Pa s2/kg2 (NaN before its first flow, infinite for a side that holds its flow), and
     * {@code upHeld}, {@code downHeld} the flow it held last. {@code pressure}: the last answer, NaN where the valve was shut. {@code flow}: the
     * last answer's. {@code reached}: the pressure the upstream line stands at without flow, as the last cycle left it, or the one at which one that holds its flow passed it. {@code inlet}: what that was while the
     * account's stock came in, its mean by mass. {@code offer}: what the ports show in the cycle under way.
     */
    public record State(boolean flowDown,double upR,double downR,double upHeld,double downHeld,double pressure,double flow,double reached,double inlet,Offer offer,Swings swings) {
        /** A valve that has passed nothing yet, between lines that stand at {@code up} and {@code down}: its void half way between them, never under the downstream's, and open to {@code first} kg/s. */
        public static State start(double up,double down,double first) {
            double shown=Math.max(FLOOR,down);
            return new State(true,Double.NaN,Double.NaN,0,0,Double.NaN,0,up,shown,new Offer(Math.max(shown,(up+down)/2),first,shown,0),Swings.NONE);
        }
        /** Whether the flow has come to rest or its swings shrink: not from where they have gone on without halving for {@link #RESTLESS} cycles until the flow has stood for as many. A reading, no action. */
        public boolean settled(){return swings.restless()<RESTLESS;}
    }
    /** A side's local law: {@code e} the pressure without flow, {@code r}, the flow it stands for, the slope of its pressure there and whether it flowed. */
    private record Local(double e,double r,double q,double slope,boolean flows) {
        boolean holds(){return r==Double.POSITIVE_INFINITY;}
        /** Whether r is known: the side has flowed once. */
        boolean known(){return r>=0;}
        /** What the side loses at {@code flow}: the square of the flow up to twice what it had, a straight line past that. A trickle into a volume is a straight line, and its square 500 times on once read 11 bar for 0.04. */
        double lost(double flow){return flows?Math.min(r*flow*flow,slope*flow):r*flow*flow;}
        /** The r to keep for a cycle without a flow, for the answer's {@code flow}: that of a trickle is read off a slope that is no square's, and at the full flow it once gave 557 bar. */
        double kept(double flow){return flows&&!holds()&&flow>q&&slope>=0?Math.min(r,slope/flow):r;}
    }
    /**
     * {@code sign}: 1 upstream, -1 downstream. {@code open}: the port was open to it. A side that held its flow and has none stands by itself only where the pressure shown to it says so: the upstream line at no more than
     * the void's, and it then passes its flow up to what it stands at and none over it; the downstream one at no less than the generator's. One that stands on the other side of it got no room or no stock, and holds what it held.
     */
    private static Local local(Side side,int sign,double r,double held,boolean open) {
        double q=side.flow();
        if(!(q>STILL)) {
            // One that never passed anything, and took nothing of what stood ready at a pressure, stands no lower whatever its last node shows: an empty line before a flow valve shows what it was built with.
            if(r!=Double.POSITIVE_INFINITY)return new Local(sign<0&&open&&Double.isNaN(r)?Math.max(side.still(),side.pressure()):side.still(),r,0,Double.NaN,false);
            boolean stands=open&&sign*(side.still()-side.pressure())<=FAINT*side.pressure();
            return new Local(side.still(),r,stands&&sign<0?0:held,Double.NaN,false);
        }
        if(Double.isNaN(side.slope())&&!(r<Double.POSITIVE_INFINITY))return r>0?new Local(sign*Double.POSITIVE_INFINITY,r,q,Double.NaN,true):new Local(side.pressure(),r,q,Double.NaN,true);
        double drop=Double.isNaN(side.slope())?r*q*q:side.slope()*q/2;
        if(!(drop<(sign>0?HOLDS:1)*side.pressure()))return new Local(sign*Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,q,Double.NaN,true);
        double now=drop/(q*q);
        return new Local(side.pressure()+sign*drop,drop<FAINT*side.pressure()&&r<now?r:now,q,2*drop/q,true);
    }
    /**
     * The state and offers of the next cycle, from what both sides did in the last one of {@code seconds}, and {@code account}, the stock (kg) after
     * both were booked. {@code first}, kg/s: the most the void lets in before the downstream line has shown its law. Wide open, a short wide pipe once put 580 kg into the valve ahead of a flow valve of
     * 2 kg/s, sixty cycles of it.
     */
    public static State cycle(State s,double seconds,double account,Side up,Side down,double first) {
        if(!(seconds>0)||!(account>=0))throw new IllegalArgumentException("Invalid check valve cycle: "+seconds+" s, "+account+" kg");
        var a=local(up,1,s.upR(),s.upHeld(),s.offer().voidFlow()>0);var b=local(down,-1,s.downR(),s.downHeld(),s.offer().giveFlow()>FAINT*first);
        // A line that held its flow and got all its port had, less than that flow, says nothing new: a valve behind it stood wide open for want of stock, and read as a line that takes thousands of kg/s.
        if(s.downR()==Double.POSITIVE_INFINITY&&b.flows()&&b.q()<=1.01*s.downHeld()&&b.q()>=.99*s.offer().giveFlow()&&down.pressure()<s.offer().givePressure()*(1-1e-6))b=new Local(down.still(),Double.POSITIVE_INFINITY,s.downHeld(),Double.NaN,b.q()>=.99*s.downHeld());
        // Nor does a held line behind a shut void show what it stands at: its last node keeps the pressure of its last flow. It reaches what it delivered at.
        if(a.holds()&&!a.flows()&&!(s.offer().voidFlow()>0))a=new Local(Math.max(a.e(),s.reached()),a.r(),a.q(),Double.NaN,false);
        double upHeld=a.holds()&&a.flows()?a.q():s.upHeld(),downHeld=b.holds()&&b.flows()?b.q():s.downHeld();
        // What the upstream line has at the valve now, over which nothing is given: without flow on its law, for the pressure told is then of the last node before the valve. A law that loses more than the pressure
        // it is read at says nothing that far off (a vessel of 1.5 bar was once taken for one of 10), nor does a held flow: there it is the higher of that node's pressure and the valve's. What came in stood at the higher of the pressures before and after it: a volume that ran down stood at the first.
        double reached=a.flows()?a.holds()||a.e()>2*up.pressure()?Math.max(up.still(),up.pressure()):a.e():a.holds()?a.e():up.still(),came=Math.min(up.mass(),account),stood=Math.max(s.reached(),reached);
        double inlet=account>0?((account-came)*s.inlet()+came*stood)/account:stood,all=OFFERED*account/seconds;
        var swings=s.swings().after(down.mass()/seconds);
        // No more comes in than the downstream line has shown it takes: a few times its flow, or the first flow where it took nothing; twice the flow it holds.
        double most=b.holds()?Math.max(first,2*(b.flows()?b.q():downHeld)):b.flows()?GROWTH*Math.max(first,b.q()):first;
        boolean both=a.flows()&&b.flows(),twoFlows=a.holds()&&b.holds(),stands=both&&twoFlows;
        double p,q,need=0;boolean bounded=false;
        // Between two sides that hold their flow nothing drives the pressure: it stands. Where one holds more, its port cuts it off at the other's flow below, and its line then tells
        // the pressure at which it stands wide open, which is no held flow any more. One whose port was shut tells what it stands at: the pressure told to it says nothing, and a void shut
        // on a full valve once talked itself and the generator 10 % down every cycle until the line behind it stopped.
        if(twoFlows){q=a.q()>0?Math.min(a.q(),b.q()):b.q();p=stands?s.flowDown()?s.offer().voidPressure():s.offer().givePressure():a.q()>b.q()?a.flows()?up.pressure():up.still():b.flows()?down.pressure():down.still();
            // Not under what the downstream line stood at with that flow: a vessel that filled is above the pressure told to it before.
            if(stands&&down.pressure()>1.002*p)p=down.pressure();
        }
        else if(a.e()<=b.e()||!a.flows()&&a.e()<=down.still()) {
            // By what the downstream line stands at too: the law of a volume, read over a cycle in which it filled, starts far under it.
            // Shut: the upstream line meets the pressure it would have to pass, so the next flow starts when that pressure is there.
            var offer=new Offer(Math.max(FLOOR,b.flows()?down.pressure():b.e()),most,Math.max(FLOOR,inlet),all);
            return new State(true,a.r(),b.r(),upHeld,downHeld,Double.NaN,0,reached,inlet,offer,swings);
        }
        else if(a.holds()) {
            double behind=b.flows()?down.pressure():b.e();
            need=Math.min(Math.max(b.known()?b.e()+b.lost(a.q()):b.e()*1.05,behind),GROWTH*Math.max(reached,behind));q=a.q();p=Math.min(need,reached);
            // Shown more than it stands at, it passed nothing: that is all it has, and the line's flow is what the downstream one takes there.
            bounded=!a.flows()&&need>reached&&(s.offer().voidFlow()>0||!s.flowDown());
            if(bounded&&b.known()&&b.r()>0)q=Math.min(q,Math.sqrt((reached-b.e())/b.r()));
        }
        else if(b.holds()){q=b.q();p=a.known()?a.e()-a.lost(q):a.e()*.95;}
        else if(a.known()&&b.known()&&a.r()+b.r()>0){double square=(a.e()-b.e())/(a.r()+b.r());q=Math.min(Math.sqrt(square),most);p=b.e()+b.r()*square;}
        // The first flow: half way between what the two sides show.
        else{q=Math.max(a.q(),b.q());p=(a.e()+b.e())/2;}
        // From the last answer, also where a side stood still in between: in a row the next valve's pressure, not this line's own, had stopped it, and without the memory two in a row swung for good.
        if(s.flow()>0&&s.pressure()>0){if(!stands)p=s.pressure()+DAMPING*(p-s.pressure());q=s.flow()+DAMPING*(q-s.flow());}
        p=Math.max(FLOOR,p);
        boolean flowDown=twoFlows?a.q()<=b.q():a.holds()?!bounded:s.flowDown()?!(b.r()>CHANGE*a.r()):b.r()<a.r()/CHANGE;
        double hold=q*seconds,off=account<LEAST*hold||account>MOST*hold?account-REST*hold:0,surplus=(account-FULL*hold)/(4*seconds),more=Math.clamp(off/(4*seconds),-.5*q,Math.max(.5*q,surplus));
        // A line that does not hold its flow runs out against a downstream line that has not shown its law: no second gulp before it has.
        boolean closed=a.known()&&!a.holds()&&!b.known()||account>FULL*Math.max(hold,b.q()*seconds);
        // Where nothing comes in, what stands in the valve gives at the pressure it came in at.
        double gives=a.flows()?reached:Math.max(reached,inlet);
        // The line told the flow is shown a little over the answer's pressure, and nothing is given over what the upstream one has. Where that is short of what a held flow needs, the void is shown that need:
        // the line behind it passes its flow there, and gives at that pressure from the next cycle on, or it stands, and what it stands at is all there is.
        double shown=p,over=p*(1+BAND);
        if(need>0&&!bounded) {
            // What a cycle's flow adds to a volume: the slope less the line's own loss, which a surge does not make a vessel of; before a slope is known, by how much more it needs than at the last answer.
            double fills=b.flows()&&Double.isFinite(b.slope())?b.slope()*b.q()-2*Math.max(0,down.pressure()-down.still()):s.flow()>0?need-s.pressure():0,rise=Math.max(MARGIN*need,fills);
            // One that took less than it was given gets all the pressure there is, and the void is shown a step more where that may fall short.
            boolean less=s.offer().giveFlow()>0&&b.q()<.99*s.offer().giveFlow();
            if(less&&reached<need+Math.max(BAND*need,fills))rise=Math.max(rise,BAND*need);
            // Two cycles' rise, for a vessel shown one stands at it when the cycle ends.
            over=less?gives:need+Math.max(BAND*need,2*fills);
            // It comes back from a pressure the line passed at by halves, for the next cycle of a vessel that fills needs more than this one; and from one it did not pass at to half way to what it stands at.
            shown=need+Math.max(rise,.5*(s.offer().voidPressure()-need));
            if(!a.flows()&&s.offer().voidFlow()>0)shown=Math.min(shown,(need+reached)/2);
        }
        // A full valve that is short of that pressure takes a little on: a shut line shows nothing of what it reaches.
        double room=!closed?most:need>reached?.25*q:0;
        var offer=flowDown
                ?new Offer(Math.min(CEILING,shown),room,Math.min(gives,stands?p*1.001:over),Math.min(b.known()||need>0?q+more:OPEN,all))
                :new Offer(stands?p*.999:Math.clamp(b.e(),p*(1-BAND),p*.999),closed?0:Math.max(0,q-more),Math.min(gives,bounded?gives:p),all);
        return new State(flowDown,a.kept(q),b.kept(q),upHeld,downHeld,p,q,reached,inlet,offer,swings);
    }
}
