package com.wormzjl.icheme.science.plant.port;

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
 * it stands at without flow. A side whose r q^2 is over {@link #HOLDS} times its pressure holds its flow whatever the pressure (a level
 * valve, a displacement pump, a flow valve behind the check valve): its r is infinite.</li>
 * <li>Where the two laws meet is the flow and the pressure of the joined line.</li>
 * <li>The side with the larger r hands the flow over and the other the pressure: the error of either shrinks by the ratio of the two each cycle.
 * Of two sides that both hold a flow, the smaller flow is the line's.</li>
 * <li>Where both sides flow the answer goes {@link #DAMPING} of the way: valves side by side answer at once and would overshoot.</li>
 * <li>The flow is corrected to bring the account from outside {@link #LEAST} to {@link #MOST} cycles back to {@link #REST}; over {@link #FULL} cycles
 * the void shuts, as behind a blocked line, and what is over them leaves in four, however small the flow is by then: of two check valves in a row the second
 * takes the first one's starved trickle for the flow its line holds, and gave a stock of a hundred cycles of it back at one and a half times that trickle.</li>
 * <li>Before a flow the void stands half way between the two sides' still pressures, or the upstream line runs down to the downstream one's in
 * its first cycle. A shut valve gives its stock at the pressure its source stood at while it came in ({@link State#inlet}), so the stock leaves.</li>
 * <li>Where the downstream side stands no lower than the upstream one can reach, the valve is shut: the void shows the downstream pressure, and
 * what the account holds goes out at the pressure it came in at.</li>
 * </ol>
 *
 * <p>Two stated limits: four or more pumps side by side that their line throttles to under half their flow keep swinging, which
 * {@link State#settled} says; and two gas volumes that would equalise within a cycle end up to 5 % off their common pressure, the downstream one over the upstream one, as a real valve
 * leaves them after a surge. Nothing stays in the account.
 */
public final class CheckLaw {
    /** A side holds its flow where its law's drop at that flow is over this many times its pressure. */
    public static final double HOLDS=10;
    /** The share of the way to the new answer taken each cycle while both sides flow. */
    public static final double DAMPING=.6;
    /** The account, in cycles of the flow: left alone from {@link #LEAST} to {@link #MOST}, brought back to {@link #REST} from outside; the void shuts over {@link #FULL}. */
    public static final double LEAST=1.25,MOST=2,REST=1.5,FULL=3;
    /** The two sides change over who hands the flow once the one's r is this many times the other's. */
    static final double CHANGE=1.5;
    /** The share of the account a wide-open generator offers at most: twice the valves' deadband under it, or its makeup may not stand from cycle to cycle (as the storage tank's outlet). */
    public static final double OFFERED=.998;
    /** How far from the answer's pressure the side that is told the flow may be shown its own, so that its valve regulates. */
    static final double BAND=.1;
    /**
     * A drop r q^2 under this share of the pressure does not raise a known r. A pump that passes a trickle just under the pressure it stands still at has
     * a slope that says nothing of its flow: taken as it is, the law stood at no flow for good. The smaller r moves the pressure by no more than this share.
     */
    static final double FAINT=1e-3;
    /** The cycles of swinging after which a valve reads not settled, and those of a steady flow that end the reading; and those that end the count before it shows. */
    public static final int RESTLESS=8;
    static final int STEADY=3;
    /** No flow, kg/s; the least pressure shown, Pa; a flow no line reaches: wide open. */
    static final double STILL=1e-9,FLOOR=1e3;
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
    public record Offer(double voidPressure,double voidFlow,double givePressure,double giveFlow) {}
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
     * {@code upHeld}, {@code downHeld} the flow it held last. {@code pressure}: the last answer while both sides flowed, else NaN. {@code flow}: the
     * last answer's. {@code reached}: the pressure the upstream line stands at without flow, as the last cycle left it. {@code inlet}: what that was while the
     * account's stock came in, its mean by mass. {@code offer}: what the ports show in the cycle under way.
     */
    public record State(boolean flowDown,double upR,double downR,double upHeld,double downHeld,double pressure,double flow,double reached,double inlet,Offer offer,Swings swings) {
        /** A valve that has passed nothing yet, between lines that stand at {@code up} and {@code down}: its void wide open half way between them, never under the downstream's. */
        public static State start(double up,double down) {
            double shown=Math.max(FLOOR,down);
            return new State(true,Double.NaN,Double.NaN,0,0,Double.NaN,0,up,shown,new Offer(Math.max(shown,(up+down)/2),OPEN,shown,0),Swings.NONE);
        }
        /** Whether the flow has come to rest or its swings shrink: not from where they have gone on without halving for {@link #RESTLESS} cycles until the flow has stood for as many. A reading, no action. */
        public boolean settled(){return swings.restless()<RESTLESS;}
    }
    /** A side's local law: {@code e} the pressure without flow, {@code r}, the flow it stands for and whether it flowed. */
    private record Local(double e,double r,double q,boolean flows) {
        boolean holds(){return r==Double.POSITIVE_INFINITY;}
        /** Whether r is known: the side has flowed once. */
        boolean known(){return r>=0;}
    }
    /** {@code sign}: 1 upstream, -1 downstream. {@code open}: the port was open to it, so a side that stands does so by itself. */
    private static Local local(Side side,int sign,double r,double held,boolean open) {
        double q=side.flow();
        if(!(q>STILL))return new Local(side.still(),r,r==Double.POSITIVE_INFINITY&&!open?held:0,false);
        if(Double.isNaN(side.slope())&&!(r<Double.POSITIVE_INFINITY))return r>0?new Local(sign*Double.POSITIVE_INFINITY,r,q,true):new Local(side.pressure(),r,q,true);
        double drop=Double.isNaN(side.slope())?r*q*q:side.slope()*q/2;
        if(!(drop<HOLDS*side.pressure()))return new Local(sign*Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,q,true);
        double now=drop/(q*q);
        return new Local(side.pressure()+sign*drop,drop<FAINT*side.pressure()&&r<now?r:now,q,true);
    }
    /**
     * The state and offers of the next cycle, from what both sides did in the last one of {@code seconds}, and {@code account}, the stock (kg) after
     * both were booked.
     */
    public static State cycle(State s,double seconds,double account,Side up,Side down) {
        if(!(seconds>0)||!(account>=0))throw new IllegalArgumentException("Invalid check valve cycle: "+seconds+" s, "+account+" kg");
        var a=local(up,1,s.upR(),s.upHeld(),s.offer().voidFlow()>0);var b=local(down,-1,s.downR(),s.downHeld(),s.offer().giveFlow()>0);
        double upHeld=a.holds()&&a.flows()?a.q():s.upHeld(),downHeld=b.holds()&&b.flows()?b.q():s.downHeld();
        // What the line reaches without flow: on its law while it flows, for the pressure told is then of the last node before the valve. What came in stood
        // at the higher of the pressures before and after it: a volume that ran down stood at the first.
        double reached=a.flows()&&Double.isFinite(a.e())?a.e():up.still(),came=Math.min(up.mass(),account),stood=Math.max(s.reached(),reached);
        double inlet=account>0?((account-came)*s.inlet()+came*stood)/account:stood,all=OFFERED*account/seconds;
        var swings=s.swings().after(down.mass()/seconds);
        boolean both=a.flows()&&b.flows(),twoFlows=a.holds()&&b.holds(),stands=both&&twoFlows;
        double p,q;
        // Between two sides that hold their flow nothing drives the pressure: it stands. Where one holds more, its port cuts it off at the other's flow below, and its line then tells
        // the pressure at which it stands wide open, which is no held flow any more.
        if(twoFlows){q=a.q()>0?Math.min(a.q(),b.q()):b.q();p=stands?s.flowDown()?s.offer().voidPressure():s.offer().givePressure():a.q()>b.q()?up.pressure():down.pressure();}
        else if(a.e()<=b.e()) {
            // Shut: the upstream line meets the pressure it would have to pass, so the next flow starts when that pressure is there.
            var offer=new Offer(Math.max(FLOOR,b.flows()?down.pressure():b.e()),OPEN,Math.max(FLOOR,inlet),all);
            return new State(true,a.r(),b.r(),upHeld,downHeld,Double.NaN,0,reached,inlet,offer,swings);
        }
        else if(a.holds()){q=a.q();p=b.known()?b.e()+b.r()*q*q:b.e()*1.05;}
        else if(b.holds()){q=b.q();p=a.known()?a.e()-a.r()*q*q:a.e()*.95;}
        else if(a.known()&&b.known()&&a.r()+b.r()>0){double square=(a.e()-b.e())/(a.r()+b.r());q=Math.sqrt(square);p=b.e()+b.r()*square;}
        // The first flow: half way between what the two sides show.
        else{q=Math.max(a.q(),b.q());p=(a.e()+b.e())/2;}
        if(both&&s.pressure()>0){if(!stands)p=s.pressure()+DAMPING*(p-s.pressure());q=s.flow()+DAMPING*(q-s.flow());}
        p=Math.max(FLOOR,p);
        boolean flowDown=twoFlows?a.q()<=b.q():s.flowDown()?!(b.r()>CHANGE*a.r()):b.r()<a.r()/CHANGE;
        double hold=q*seconds,off=account<LEAST*hold||account>MOST*hold?account-REST*hold:0,surplus=(account-FULL*hold)/(4*seconds),more=Math.clamp(off/(4*seconds),-.5*q,Math.max(.5*q,surplus));
        // A line that does not hold its flow runs out against a downstream line that has not shown its law: no second gulp before it has.
        boolean closed=a.known()&&!a.holds()&&!b.known()||account>FULL*hold;
        var offer=flowDown
                ?new Offer(p,closed?0:OPEN,stands?p*1.001:Math.clamp(a.e(),p*1.001,p*(1+BAND)),Math.min(b.known()?q+more:OPEN,all))
                :new Offer(stands?p*.999:Math.clamp(b.e(),p*(1-BAND),p*.999),closed?0:Math.max(0,q-more),p,all);
        return new State(flowDown,a.r(),b.r(),upHeld,downHeld,both?p:Double.NaN,q,reached,inlet,offer,swings);
    }
}
