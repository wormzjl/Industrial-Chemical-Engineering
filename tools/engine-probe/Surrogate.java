package com.wormzjl.icheme.science.fluid.network;

import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.GRAVITY;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.boreArea;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.saturated;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.saturationSlope;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.unsaturated;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The pressure and flow model of tools/engine-probe (review of 2026-12-30, second look). It is compiled beside the build's classes by build.sh and is no part of the mod.
 *
 * <p>A pressure and flow model of one step with no modes, no phases and no thermodynamic call: one unknown a fitting (its pressure)
 * and one a connection (its law flow). The rows are the engine's own, on the fluid the step starts with:
 * <ul>
 * <li>a connection: P_a - P_b - column + rise(q) - loss(q) / opening^2 = 0, with the pipe's loss ({@code Pipe.loss}), a mover's
 * rise ({@code lawRise}, {@code riseLimit}) and the velocity cap ({@code saturated}) as the step states them, read from the balance's
 * prepared data ({@link BalanceStart.BalanceNet});</li>
 * <li>a device is a bound on its connection's flow and never a mode: a one-way end 0 &lt;= q, a flow valve q &lt;= its set, a pressure
 * valve an opening that goes from shut to open over a band above its set;</li>
 * <li>a fitting: C (P - P0) / dt + flows out - flows in = 0, C what it takes in as its pressure rises (gas m / P, liquid m / 1e9 Pa);</li>
 * <li>each line stands in one fluid for the step, the one the engine's column rule names at the start.</li>
 * <li>with -Dsur.vessels a vessel that answers has a row too: rho_v (P - P0) / (K dt) + sum over its connections of rho_v q / rho_e = 0, K the pressure its fluid gains for the volume
 * that enters ({@link #answers}), rho_e the density at the vessel's pressure of what the connection carries; it is implicit, as the engine's step is.</li>
 * <li>a pump's rise fades as its suction comes down to the engine's suction limit; a fitting's pressure is at least the floor, and on the floor it gives its own content.</li>
 * </ul>
 * The loss rises with the flow, a fitting holds more at more pressure, and a bound only cuts a flow off, so the step has one
 * answer. It is found by a Newton on the fittings' pressures with the connections' flows eliminated and projected on their bounds.
 * Where the Newton's line search stalls, each fitting in turn takes the pressure that balances it ({@code sweep}).
 */
public final class Surrogate {
    public static final boolean ON=Boolean.getBoolean("sur"),APPLY=Boolean.getBoolean("sur.apply"),TRACE=Boolean.getBoolean("sur.trace"),DEBUG=Boolean.getBoolean("sur.debug");
    static final double BAND=Double.parseDouble(System.getProperty("sur.band","1e-3")),LIQUID_MODULUS=1e9,SHUT=1e-4;
    static final boolean SUCTION=!Boolean.getBoolean("sur.nosuction");
    // -Dsur.exact: each row's slope with its end pressures by difference. -Dsur.settle=N: the step solved again from its own answer, at most N times, until the fittings' pressures stand
    // (-Dsur.grow: the pseudo-time's growth a round, 1): the engine's fitting stores nothing, so the spring is only the way to the answer.
    static final boolean EXACT=Boolean.getBoolean("sur.exact");static final int SETTLE=Integer.getInteger("sur.settle",0);static final double GROW=Double.parseDouble(System.getProperty("sur.grow","1"));
    static int settles,settled,settleFailed;
    // -Dsur.vessels: a vessel whose pressure answers what enters it has a row. -Dsur.secant=N: after a booking its K is corrected by the booked change of pressure, at most N times a step;
    // -Dsur.secantRounds: the most bookings after the first in each round but the last (default: as sur.rounds).
    static final boolean VESSELS=Boolean.getBoolean("sur.vessels");static final int SECANT=Integer.getInteger("sur.secant",0),SECANT_ROUNDS=Integer.getInteger("sur.secantRounds",Integer.getInteger("sur.rounds",12));
    static final double SECANT_RANGE=20;static int secantSteps,secantRounds,secantOpen,answering,restated;static final int[] secantHistogram=new int[SECANT+1];
    static final int ITERATIONS=Integer.getInteger("sur.iterations",Integer.getInteger("sur.fluid",0)>0?60:400);
    record Prediction(int edges,double dt,double[] flows,FlowControl.Mode[] modes,boolean[] valve,double scale,double[] law,double[] heads,double[] pressures,boolean[] settable) {}
    static Prediction last;
    /** -Dsur.told=true: per step, what each vessel's mass changed by beyond the flows the step reports, over 0.01 kg. */
    static final boolean TOLD=Boolean.getBoolean("sur.told");
    /** -Dsur.refuse=true: the model's step is worked out and then refused, every time: the exact steps that follow must give today's ends to the last digit. */
    static final boolean REFUSE=Boolean.getBoolean("sur.refuse");
    /** -Dsur.nofill=true: package C's first scope. A model pass is refused where an empty line is first reached in it, or a dry vessel is in it. */
    static final boolean NOFILL=Boolean.getBoolean("sur.nofill");
    /** -Dsur.twice=true: the rounds stand where two in a row are under the bound. */
    static final boolean TWICE=Boolean.getBoolean("sur.twice");private boolean near;
    /** -Dsur.noearly=true: no answer on the step's start before the pass closes its connections; the first is the pass's own. */
    static final boolean EARLY=!Boolean.getBoolean("sur.noearly");static void forget(){last=null;current=null;gives=null;}
    static void otherFailure(RuntimeException other){fallbackWhy.merge("FIRST FAILURE OF ANOTHER KIND "+other.getClass().getSimpleName(),1,Integer::sum);if(TRACE)System.out.println("SUR first failure of another kind "+other);}
    static PassiveStepSolver.Result told(String who,PassiveNetwork g,PassiveStepSolver.Result r,double dt) {
        if(!TOLD)return r;
        double[] net=new double[g.reservoirs().size()];for(int e=0;e<g.pipes().size();e++){var p=g.pipes().get(e);net[p.first()]-=r.massFlows()[e]*dt;net[p.second()]+=r.massFlows()[e]*dt;}
        var b=new StringBuilder();for(int i=0;i<net.length;i++){var n=g.reservoirs().get(i);if(n.kind()!=PassiveNetwork.NodeKind.RESERVOIR||n.junction())continue;double d=r.states().get(i).mass()-n.state().mass()-net[i];if(Math.abs(d)>.01)b.append(String.format(" node %d: %.4f kg of %.4f told",i,d,net[i]));}
        System.out.println("TOLD "+who+" dt "+dt+(b.length()==0?" balanced":b));return r;}
    static{if(ON&&Boolean.getBoolean("sur.report"))Runtime.getRuntime().addShutdownHook(new Thread(()->System.out.println("PROBE "+report())));}
    // What the run has seen.
    public static int predictions,unsolved,refused,compared,flowValves,flowValvesAgree,pressureValves,pressureValvesAgree,applied,unknowns;
    public static long nanos,iterations,lossCalls;
    public static double flowDifference,flowWeight;public static int bigMisses,bigEdges;
    public static final java.util.Map<String,Integer> pairs=new java.util.TreeMap<>();

    private final PassiveStepSolver solver;private final FluidThermodynamics model;private final PassiveNetwork graph,origin;private final BalanceStart.BalanceNet net;
    private final int edges,n;private final int[] index,nodeOf,kind;private final double[] capacity,set,dz,low,high,floor;private final boolean[] closed,vessel;private final double[] first,built,anchor,taken0;private final double[][] weight,gasShare;
    // One evaluation's rows.
    private final double[] row,slope,moved,movedSlope,inlet,outlet,target;private final int[] state;
    private int newtons;

    private Surrogate(PassiveStepSolver solver,FluidThermodynamics model,PassiveNetwork graph,List<FlowControl.Mode> modes,double[] carried,PassiveNetwork origin) {
        this.origin=origin;this.solver=solver;this.model=model;this.graph=graph;edges=graph.pipes().size();int nodes=graph.reservoirs().size();
        var open=new ArrayList<>(modes);closed=new boolean[edges];kind=new int[edges];set=new double[edges];Arrays.fill(set,Double.NaN);
        for(int e=0;e<edges;e++) {
            var pipe=graph.pipes().get(e);var mode=modes.get(e);
            if(pipe.effectiveBlockedDirections()==3||mode==FlowControl.Mode.INLET_WRONG_PHASE){closed[e]=true;continue;}
            if(pipe.control() instanceof FlowControl.Mover){if(mode==FlowControl.Mode.CLOSED)closed[e]=true;else open.set(e,FlowControl.Mode.MOVER_LAW);}
            else if(pipe.control() instanceof FlowControl.Valve valve&&!valve.bare()&&!(valve instanceof FlowControl.Turbine)){open.set(e,FlowControl.Mode.VALVE_OPEN);kind[e]=valve.pressureControl()?2:1;}
        }
        net=solver.balance.new BalanceNet(graph,graph,open,closed,()->{},solver.constants.heldOpenings);
        dz=new double[edges];low=new double[edges];high=new double[edges];floor=new double[edges];Arrays.fill(floor,Double.NaN);
        for(int e=0;e<edges;e++) {
            var pipe=graph.pipes().get(e);dz[e]=graph.reservoirs().get(pipe.second()).elevation()-graph.reservoirs().get(pipe.first()).elevation();
            if(closed[e]||!Double.isNaN(net.fixedOpenings[e])&&net.fixedOpenings[e]==0){closed[e]=true;continue;}
            low[e]=net.allowed[e][1]&&!net.mover[e]?Double.NEGATIVE_INFINITY:0;high[e]=net.allowed[e][0]?Double.POSITIVE_INFINITY:0;
            // One fluid a line for the step: the engine's own rule at the start (PassiveStepSolver.columnFromFirst), whichever way the trial then flows.
            if(!net.mover[e]&&dz[e]!=0) {
                double first=net.column[e][0],second=net.column[e][1];
                if(!PassiveStepSolver.donates(graph,pipe,pipe.first()))first=second;else if(!PassiveStepSolver.donates(graph,pipe,pipe.second()))second=first;
                double difference=net.endP[e][0]-net.endP[e][1];boolean forward=carried!=null&&carried.length==edges?carried[e]>=0:difference>=0;
                double c=PassiveStepSolver.columnFromFirst(first,second,difference,dz[e],forward)?first:second;net.column[e][0]=c;net.column[e][1]=c;
            }
            // A pump loses its rise as its suction comes down to its floor (the engine's suction limit, at no flow): a law of the suction pressure, no mode.
            if(net.mover[e]&&SUCTION){double limit=solver.suctions.suctionLimitPressure(origin,e,FLUID>0&&carried!=null&&carried.length==edges?solver.suctions.breakdown(origin,e,Math.max(0,carried[e])/net.rho[e][0]):0);if(limit<Double.POSITIVE_INFINITY&&limit>0)floor[e]=limit;}
            if(kind[e]==0)continue;var valve=(FlowControl.Valve)pipe.control();
            set[e]=kind[e]==2?valve.targetPressure():solver.lines.target(e,valve,net.rho[e][0]);
            if(Double.isNaN(set[e])){kind[e]=0;continue;}
            if(kind[e]==1){if(set[e]<=0){closed[e]=true;continue;}high[e]=Math.min(high[e],unsaturated(Math.min(set[e],.999999*net.cap[e][0]),net.cap[e][0]));}
        }
        index=new int[nodes];Arrays.fill(index,-1);int count=0;
        for(int i=0;i<nodes;i++)if(graph.reservoirs().get(i).junction())index[i]=count++;
        int fittings=count;if(VESSELS)for(int i=0;i<nodes;i++)if(answers(graph.reservoirs().get(i)))index[i]=count++;
        n=count;nodeOf=new int[n];capacity=new double[n];first=new double[n];built=new double[n];stock=new double[n];held=new double[n];anchor=new double[n];tabled=new double[n];Arrays.fill(tabled,Double.NaN);taken0=new double[n];vessel=new boolean[n];weight=new double[edges][];gasShare=new double[edges][];answering+=n-fittings;
        for(int i=0;i<nodes;i++) {
            if(index[i]<0)continue;first[index[i]]=built[index[i]]=anchor[index[i]]=graph.reservoirs().get(i).state().pressure();if(!graph.reservoirs().get(i).junction()){vessel(i);continue;}nodeOf[index[i]]=i;var node=graph.reservoirs().get(i);var s=node.state();
            double mass=PassiveNetwork.bufferMass(node,model),gasShare=s.volume()>0?Math.min(1,Math.max(0,s.vaporVolume()/s.volume())):1;
            // By volume: the gas part gives m/P, the liquid part m/K. A two-phase fitting's gas is taken at a tenth of its share of the mass at least.
            double gasMass=gasShare>=1?mass:gasShare<=0?0:Math.max(.1*gasShare*mass,1e-6*mass);
            capacity[index[i]]=Math.max(gasMass/Math.max(s.pressure(),1)+(mass-gasMass)/LIQUID_MODULUS,1e-12);
        }
        lastDrive=new double[edges];lastLoss=new double[edges];lastRise=new double[edges];
        row=new double[edges];slope=new double[edges];moved=new double[edges];movedSlope=new double[edges];inlet=new double[edges];outlet=new double[edges];target=new double[edges];state=new int[edges];
    }
    /** Whether the pressure of {@code node} answers what enters it over the step: a vessel with a wall its content presses on. One open to the air, a slack bag and an empty one stand at the ambient. */
    private static boolean answers(PassiveNetwork.Reservoir node) {
        if(node.kind()!=PassiveNetwork.NodeKind.RESERVOIR||node.inventory().open()||node.empty()||!FluidThermodynamics.holdsFluid(node.state())||!(node.state().mass()>0))return false;
        return com.wormzjl.icheme.science.fluid.solver.PhaseLayout.taut(node.state(),node.inventory().wallCapacity());
    }
    /**
     * The row of vessel {@code node}. K = dP/dV, its fluid's own: the gas gives V_gas / P to a pascal, the liquid V_liquid / 1e9. What a connection brings takes the volume it has at the
     * vessel's pressure: the gas in it {@code P_donor / P_vessel} times its volume at the donor (a compressor's gas is read at its suction), the liquid its own.
     */
    private void vessel(int node) {
        int j=index[node];nodeOf[j]=node;vessel[j]=true;var s=graph.reservoirs().get(node).state();double gas=Math.min(s.volume(),Math.max(0,s.vaporVolume())),rho=s.mass()/s.volume();
        capacity[j]=rho*(gas/Math.max(s.pressure(),1)+(s.volume()-gas)/LIQUID_MODULUS);
        for(int e=0;e<edges;e++) {
            if(closed[e])continue;var pipe=graph.pipes().get(e);if(pipe.first()!=node&&pipe.second()!=node)continue;
            if(weight[e]==null){weight[e]=new double[]{1,1,1,1};gasShare[e]=new double[2];}
            for(int dir=0;dir<2;dir++) {
                int donor=dir==0?pipe.first():pipe.second();var d=graph.reservoirs().get(donor).state();double share=gasShare(d,net.rho[e][dir]);gasShare[e][dir]=share;
                double ratio=donor==node?1:Math.max(d.pressure(),1)/Math.max(s.pressure(),1);
                weight[e][(pipe.first()==node?0:2)+dir]=rho/net.rho[e][dir]*(share*ratio+1-share);
            }
        }
    }
    /** The gas's share of the volume of a stream of {@code rho} kg/m3 drawn from {@code s}: 1 a gas stream, 0 a liquid, between them a stream of both. */
    private double gasShare(FluidThermodynamics.State s,double rho) {
        if(!(s.vaporVolume()>0))return 0;double liquid=s.volume()-s.vaporVolume();if(!(liquid>0))return 1;
        double gas=model.vaporDensity(s),dense=(s.mass()-gas*s.vaporVolume())/liquid;return dense>gas?Math.min(1,Math.max(0,(dense-rho)/(dense-gas))):0;
    }
    /** The weight, in the row of the unknown {@code side} of connection {@code e} stands at, of what it carries in its present direction: 1 at a fitting. */
    private double weight(int e,int side){return weight[e]==null?1:weight[e][2*side+(moved[e]<0||moved[e]==0&&q0(e)?1:0)];}
    private boolean q0(int e){return lastDrive[e]<0;}
    private double end(int e,int side,double[] p){var pipe=graph.pipes().get(e);int node=side==0?pipe.first():pipe.second(),j=index[node];return j<0?net.endP[e][side]:vessel[j]?net.endP[e][side]+(p[j]-built[j]):p[j];}
    // -Dsur.tables: a fitting that holds a liquid at its bubble pressure, or a liquid with gas, reads its density at the trial pressure from the engine's own table (BalanceStart.Table: five flashes at its enthalpy).
    static final boolean TABLES=Boolean.getBoolean("sur.tables");private final double[] tabled;
    /**
     * What full fitting {@code j} gives at pressure {@code p}, kg/s: its stock less what its volume holds of the fluid it ends with, whose density follows the pressure. The row must carry that:
     * lagged, the flow it gives raises the pressure, at which it gives nothing, and the rounds never meet.
     */
    private double given(int j,double p){if(held[j]==0)return 0;if(stock[j]==0)return -held[j]/this.dt;return Math.max(0,stock[j]-held[j]*density(j,p))/this.dt;}
    private final double[] stock,held;
    /** The density of fitting {@code j}'s fluid at {@code p} over the one its rows are stated on. */
    private double density(int j,double p){int node=nodeOf[j];return scale(-1,0,node,p);}
    /** How the density of what connection {@code e} draws in direction {@code dir} follows its donor's pressure: a gas's, a fitting's or an answering vessel's. */
    private double scale(int e,int dir,int node,double pressure) {
        int j=index[node];if(j<0)return 1;
        if(!vessel[j]) {
            if(net.gas[node])return pressure/net.reference[node];var table=TABLES?net.tables[node]:null;if(table==null||!table.reads(model,pressure,()->{}))return 1;
            if(Double.isNaN(tabled[j]))tabled[j]=table.reads(model,built[j],()->{})?table.density(built[j]):graph.reservoirs().get(node).state().mass()/graph.reservoirs().get(node).state().volume();
            return table.density(pressure)/tabled[j];
        }

        double share=gasShare[e]==null?0:gasShare[e][dir];return share>.999?Math.max(pressure,1)/Math.max(net.endP[e][dir],1):1;
    }
    private double opening(int e,double pa){if(kind[e]!=2)return 1;double band=Math.max(BAND*set[e],50);return Math.min(1,Math.max(SHUT,(pa-set[e])/band));}
    /**
     * Connection {@code e}'s row at flow {@code q} and pressures {@code p}: into {@code row} what drives it less what it loses (Pa),
     * into {@code slope} that loss's rise with the flow (Pa s/kg, over 0), into {@code moved} and {@code movedSlope} the flow the
     * cap lets through and its slope, into {@code inlet} the row's rise with the inlet pressure.
     */
    private void edge(int e,double q,double[] p) {
        double pa=end(e,0,p),pb=end(e,1,p);
        if(!EXACT){core(e,q,pa,pb);outlet[e]=-1;return;}
        // The row's own rise with each end pressure, by difference: a compressor's rise and a gas line's density follow the inlet, which the fixed 1 and -1 leave out.
        double ha=Math.max(1,1e-6*pa),hb=Math.max(1,1e-6*pb);
        core(e,q,pa+ha,pb);double ra=row[e];core(e,q,pa,pb+hb);double rb=row[e];core(e,q,pa,pb);
        inlet[e]=Math.max((ra-row[e])/ha,1e-9);outlet[e]=Math.min((rb-row[e])/hb,-1e-9);
    }
    private void core(int e,double q,double pa,double pb) {
        var pipe=graph.pipes().get(e);int dir=q>0||q==0&&pa-pb-net.column[e][0]*GRAVITY*dz[e]>=0?0:1;
        int donor=dir==0?pipe.first():pipe.second();double k=scale(e,dir,donor,dir==0?pa:pb),rho=net.rho[e][dir]*k,cap=net.cap[e][dir]*k,column=net.column[e][dir]*k;
        double magnitude=Math.abs(q),sign=dir==0?1:-1,loss,lossSlope;lossCalls++;
        if(net.filterR[e][dir]>0){loss=net.filterR[e][dir]*magnitude;lossSlope=net.filterR[e][dir];}
        else {
            var l=pipe.loss(magnitude,rho,net.mu[e][dir]);double restriction=Double.isNaN(net.fixedOpenings[e])?0:.5/(rho*boreArea(pipe)*boreArea(pipe))*(1/(net.fixedOpenings[e]*net.fixedOpenings[e])-1);
            loss=l.pressureDrop()+restriction*magnitude*magnitude;lossSlope=l.massFlowDerivative()+2*restriction*magnitude;
        }
        double through=cap>0?saturated(magnitude,cap):0,throughSlope=cap>0?saturationSlope(magnitude,cap):0;
        double rise=0,riseSlope=0;
        if(net.mover[e]) {
            double rhoA=net.rho[e][0]*scale(e,0,pipe.first(),pa);
            if(net.onLaw[e]){rise=solver.lawRise(graph,e,through/rhoA,rhoA,pa);riseSlope=solver.lawRiseSlope(graph,e,through/rhoA,rhoA,pa)*throughSlope/rhoA;}
            else rise=solver.riseLimit(graph,e,rhoA,pa);
        }
        double o=opening(e,pa),band=kind[e]==2?Math.max(BAND*set[e],50):1,head=1,headSlope=0;
        if(!Double.isNaN(floor[e])){double width=Math.max(.05*floor[e],2000);head=Math.min(1,Math.max(0,(pa-floor[e])/width));headSlope=head>0&&head<1?rise/width:0;rise*=head;riseSlope*=head;}
        row[e]=pa-pb-column*GRAVITY*dz[e]+rise-sign*loss/(o*o);lastDrive[e]=pa-pb-column*GRAVITY*dz[e];lastLoss[e]=sign*loss;lastRise[e]=rise;
        slope[e]=Math.max(lossSlope/(o*o)-riseSlope,1e-9);
        moved[e]=sign*through;movedSlope[e]=throughSlope;
        inlet[e]=1+headSlope+(kind[e]==2&&o>SHUT&&o<1?2*sign*loss/(o*o*o)/band:0);
    }
    /** The flows the connections' own rows ask at pressures {@code p}, projected on their bounds: {@code target}; and each one's {@code state}: 0 free, 1 on its upper bound, -1 on its lower. */
    private void evaluate(double[] p,double[] q) {
        for(int e=0;e<edges;e++) {
            if(closed[e]){state[e]=2;target[e]=0;moved[e]=0;continue;}
            edge(e,q[e],p);double asked=q[e]+row[e]/slope[e];
            if(asked>=high[e]){state[e]=1;target[e]=high[e];}else if(asked<=low[e]){state[e]=-1;target[e]=low[e];}else{state[e]=0;target[e]=asked;}
        }
    }
    /** The fittings' rows and the connections' natural residuals, kg/s: the largest, and into {@code f} the fittings'. */
    private double residual(double[] p,double[] q,double[] from,double dt,double[] f) {
        evaluate(p,q);double worst=0;
        for(int j=0;j<n;j++)f[j]=vessel[j]?capacity[j]*(p[j]-anchor[j])/this.dt+taken0[j]:capacity[j]*(p[j]-from[j])/dt-given(j,p[j]);
        for(int e=0;e<edges;e++) {
            if(closed[e])continue;var pipe=graph.pipes().get(e);int a=index[pipe.first()],b=index[pipe.second()];
            if(a>=0)f[a]+=weight(e,0)*moved[e];if(b>=0)f[b]-=weight(e,1)*moved[e];
            worst=Math.max(worst,Math.abs(q[e]-target[e])*movedSlope[e]);
        }
        // A fitting on the pressure floor that still gives liquid: its line no longer stands full, and what leaves is its own content (the bound p >= floor, like a device bound).
        for(int j=0;j<n;j++){floored[j]=FLOOR&&!vessel[j]&&p[j]<=1.000001&&f[j]>0;if(floored[j]){drained=Math.max(drained,f[j]);f[j]=0;}worst=Math.max(worst,Math.abs(f[j]));}
        return worst;
    }
    private double square(double[] q,double[] f){double m=0;for(double v:f)m+=v*v;for(int e=0;e<edges;e++)if(!closed[e]){double d=(q[e]-target[e])*movedSlope[e];m+=d*d;}return m;}
    /** The step of {@code dt} from {@code from}: {@code p} and {@code q} in place; whether it closed. */
    private boolean solve(double[] p,double[] q,double[] from,double dt,double tolerance) {
        double[] f=new double[n],trialP=new double[n],trialQ=new double[edges],ft=new double[n],dq=new double[edges];
        floored=new boolean[n];double worst=residual(p,q,from,dt,f),merit=square(q,f);int stalls=0;
        for(int it=0;it<ITERATIONS;it++) {
            if(worst<=tolerance)return true;newtons++;
            // The fittings' pressures with each free connection's flow eliminated: dq = (inlet dPa - dPb + row) / slope; one on a bound goes to its bound.
            var jac=new double[n][n];double[] rhs=new double[n];
            for(int j=0;j<n;j++){jac[j][j]=capacity[j]/(vessel[j]?this.dt:dt);if(stock[j]>0){double h=Math.max(1,1e-6*p[j]);jac[j][j]+=Math.max(0,given(j,p[j])-given(j,p[j]+h))/h;}rhs[j]=-f[j];}
            boolean[] held=floored.clone();
            for(int e=0;e<edges;e++) {
                if(closed[e])continue;var pipe=graph.pipes().get(e);int a=index[pipe.first()],b=index[pipe.second()];
                double fixed=state[e]==0?row[e]/slope[e]:target[e]-q[e],g=state[e]==0?movedSlope[e]/slope[e]:0;
                if(a>=0){double w=weight(e,0);rhs[a]-=w*(movedSlope[e]*fixed);jac[a][a]+=w*(g*inlet[e]);if(b>=0)jac[a][b]+=w*(g*outlet[e]);}
                if(b>=0){double w=weight(e,1);rhs[b]+=w*(movedSlope[e]*fixed);jac[b][b]-=w*(g*outlet[e]);if(a>=0)jac[b][a]-=w*(g*inlet[e]);}
            }
            for(int j=0;j<n;j++)if(held[j]){Arrays.fill(jac[j],0);jac[j][j]=1;rhs[j]=0;}
            double[] dp=n==0?new double[0]:linear(jac,rhs);if(dp==null)return false;
            for(int e=0;e<edges;e++) {
                if(closed[e]){dq[e]=0;continue;}var pipe=graph.pipes().get(e);int a=index[pipe.first()],b=index[pipe.second()];
                dq[e]=state[e]==0?(inlet[e]*(a>=0?dp[a]:0)+outlet[e]*(b>=0?dp[b]:0)+row[e])/slope[e]:target[e]-q[e];
            }
            double alpha=1;boolean accepted=false;
            for(int back=0;back<30;back++,alpha*=.5) {
                for(int j=0;j<n;j++)trialP[j]=Math.max(1,p[j]+alpha*dp[j]);
                for(int e=0;e<edges;e++)trialQ[e]=closed[e]?0:Math.min(high[e],Math.max(low[e],q[e]+alpha*dq[e]));
                double w=residual(trialP,trialQ,from,dt,ft),m=square(trialQ,ft);
                if(m<merit*(1-1e-4*alpha)||w<=tolerance){System.arraycopy(trialP,0,p,0,n);System.arraycopy(trialQ,0,q,0,edges);System.arraycopy(ft,0,f,0,n);worst=w;merit=m;accepted=true;break;}
            }
            if(DEBUG){System.out.println(String.format(Locale.ROOT,"SUR it %d worst %.4g merit %.4g alpha %.3g",it,worst,merit,alpha));if(it==0||it==6)dump(p,q,f,dp,dq);}
            if(!accepted||alpha<1e-3){
                // No decrease along the linear step (a kink it straddles): each fitting in turn takes the pressure that balances it, its connections at the flows their own rows ask.
                // Every row is monotone (a flow rises with its inlet pressure and falls with its outlet's), so these sweeps always go toward the one answer.
                stalls++;for(int k=0;k<(stalls>3?6:2);k++)sweep(p,q,from,dt,tolerance);
                worst=residual(p,q,from,dt,f);merit=square(q,f);
            }
        }
        return worst<=tolerance;
    }
    /** The flow connection {@code e}'s own row asks at pressures {@code p}, on its bounds: a bracketed scalar solve from {@code start}. The connection's fields are left at that flow. */
    private double flowAt(int e,double[] p,double start) {
        if(closed[e])return 0;
        double a=low[e],b=high[e];
        if(b<Double.POSITIVE_INFINITY){edge(e,b,p);if(row[e]>=0)return b;}
        if(a>Double.NEGATIVE_INFINITY){edge(e,a,p);if(row[e]<=0)return a;}
        double x=Math.min(b,Math.max(a,start));
        for(int it=0;it<200;it++) {
            edge(e,x,p);double r=row[e];
            if(r>0)a=x;else if(r<0)b=x;else return x;
            double next=x+r/slope[e];
            if(!(next>a&&next<b)||it>60)next=a==Double.NEGATIVE_INFINITY?b-Math.max(1,2*Math.abs(b)):b==Double.POSITIVE_INFINITY?a+Math.max(1,2*Math.abs(a)):.5*(a+b);
            if(Math.abs(next-x)<=1e-13*Math.max(1e-6,Math.abs(x))||b-a<=1e-13*Math.max(1e-6,Math.abs(x))){x=next;break;}
            x=next;
        }
        edge(e,x,p);return x;
    }
    /** Fitting {@code j}'s row at pressure {@code x}, its connections at the flows their rows ask. */
    private double nodeRow(int j,double x,double[] p,double[] q,double[] from,double dt) {
        p[j]=x;double f=vessel[j]?capacity[j]*(x-anchor[j])/this.dt+taken0[j]:capacity[j]*(x-from[j])/dt-given(j,x);
        for(int e:incident[j]){q[e]=flowAt(e,p,q[e]);var pipe=graph.pipes().get(e);if(index[pipe.first()]==j)f+=weight(e,0)*moved[e];if(index[pipe.second()]==j)f-=weight(e,1)*moved[e];}
        return f;
    }
    /** One pass over the fittings: each takes the pressure that balances it with the others held. */
    private void sweep(double[] p,double[] q,double[] from,double dt,double tolerance) {
        sweeps++;
        if(incident==null){
            var lists=new java.util.ArrayList<java.util.ArrayList<Integer>>();for(int j=0;j<n;j++)lists.add(new java.util.ArrayList<>());
            for(int e=0;e<edges;e++){if(closed[e])continue;var pipe=graph.pipes().get(e);int a=index[pipe.first()],b=index[pipe.second()];if(a>=0)lists.get(a).add(e);if(b>=0&&b!=a)lists.get(b).add(e);}
            incident=new int[n][];for(int j=0;j<n;j++)incident[j]=lists.get(j).stream().mapToInt(Integer::intValue).toArray();
        }
        for(int j=0;j<n;j++) {
            double x=p[j],fx=nodeRow(j,x,p,q,from,dt);
            if(Math.abs(fx)<=.1*tolerance)continue;
            double a=x,fa=fx,b=x,fb=fx,step=Math.max(100,1e-3*x);
            if(fx>0){while(fa>0&&a>1){b=a;fb=fa;a=Math.max(1,a-step);fa=nodeRow(j,a,p,q,from,dt);step*=2;}if(fa>0){nodeRow(j,a,p,q,from,dt);continue;}}
            else{while(fb<0&&b<1e10){a=b;fa=fb;b+=step;fb=nodeRow(j,b,p,q,from,dt);step*=2;}if(fb<0){nodeRow(j,b,p,q,from,dt);continue;}}
            for(int it=0;it<80&&b-a>1e-9*Math.max(1,b);it++) {
                double m=it%3==2||!(fb>fa)?.5*(a+b):a-fa*(b-a)/(fb-fa);if(!(m>a&&m<b))m=.5*(a+b);
                double fm=nodeRow(j,m,p,q,from,dt);
                if(fm<0){a=m;fa=fm;}else{b=m;fb=fm;}
                if(Math.abs(fm)<=.1*tolerance)break;
            }
            nodeRow(j,Math.abs(fa)<Math.abs(fb)?a:b,p,q,from,dt);
        }
    }
    // The model's point for the step's first pass: law flows, and the head a regulating flow valve takes, Pa.
    static double[] startFlows,startHeads;static long startPass;static final boolean FLOWS=Boolean.getBoolean("sur.flows");static int handed;
    static double startFlow(int e,double carried){if(startFlows==null||e>=startFlows.length||com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.activeSetPasses.sum()>startPass+1)return carried;handed++;return startFlows[e];}
    static double startHead(int e,double carried){if(startHeads==null||e>=startHeads.length||Double.isNaN(startHeads[e])||com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.activeSetPasses.sum()>startPass+1)return carried;return startHeads[e];}
    private final double[] lastDrive,lastLoss,lastRise;
    private int[][] incident;
    private boolean[] floored;private double drained;
    static final boolean FLOOR=!Boolean.getBoolean("sur.nofloor");static int floors;
    static long sweeps;
    private void dump(double[] p,double[] q,double[] f,double[] dp,double[] dq) {
        for(int j=0;j<n;j++)System.out.println(String.format(Locale.ROOT,"SUR  node %d j%d p %.7g F %.4g C %.3g dp %.4g gas %b placeholder %b",nodeOf[j],j,p[j],f[j],capacity[j],dp[j],net.gas[nodeOf[j]],graph.reservoirs().get(nodeOf[j]).inventory().placeholder()));
        for(int e=0;e<edges;e++){var pipe=graph.pipes().get(e);System.out.println(String.format(Locale.ROOT,"SUR  edge %d %d>%d %s k%d closed %b state %d q %.5g target %.5g row %.5g slope %.4g moved %.5g mslope %.3g pa %.7g pb %.7g lo %.3g hi %.4g dq %.4g dz %.3g col %.4g rho %.4g/%.4g cap %.4g mover %b law %b",e,pipe.first(),pipe.second(),pipe.control().getClass().getSimpleName(),kind[e],closed[e],state[e],q[e],target[e],row[e],slope[e],moved[e],movedSlope[e],end(e,0,p),end(e,1,p),low[e],high[e],dq[e],dz[e],net.column[e][0],net.rho[e][0],net.rho[e][1],net.cap[e][0],net.mover[e],net.onLaw[e]));}
    }
    private static double[] linear(double[][] a,double[] b) {
        int n=b.length;double[] x=b.clone();
        for(int c=0;c<n;c++) {
            int pivot=c;for(int r=c+1;r<n;r++)if(Math.abs(a[r][c])>Math.abs(a[pivot][c]))pivot=r;
            if(!(Math.abs(a[pivot][c])>0))return null;
            if(pivot!=c){var t=a[pivot];a[pivot]=a[c];a[c]=t;double v=x[pivot];x[pivot]=x[c];x[c]=v;}
            for(int r=c+1;r<n;r++){double m=a[r][c]/a[c][c];if(m==0)continue;for(int k=c;k<n;k++)a[r][k]-=m*a[c][k];x[r]-=m*x[c];}
        }
        for(int c=n-1;c>=0;c--){double v=x[c];for(int k=c+1;k<n;k++)v-=a[c][k]*x[k];x[c]=v/a[c][c];}
        return x;
    }

    /** Before a step's passes: the model's answer on the step's start, kept for {@link #after}; with APPLY its valve modes start the passes. */
    static void before(PassiveStepSolver solver,FluidThermodynamics model,PassiveNetwork graph,List<FlowControl.Mode> modes,double dt,double[] carried) {
        last=null;current=null;gives=null;startFlows=null;startHeads=null;if(!ON||graph.pipes().isEmpty())return;
        long t0=System.nanoTime();predictions++;
        try {
            var s=new Surrogate(solver,model,graph,modes,carried,graph);int n=s.n,edges=s.edges;unknowns+=n+edges;
            double[] from=s.first.clone(),q=new double[edges];
            if(carried!=null&&carried.length==edges)for(int e=0;e<edges;e++)q[e]=s.closed[e]?0:Math.min(s.high[e],Math.max(s.low[e],carried[e]));
            double scale=Math.max(s.net.scale,1e-9),tolerance=1e-7*scale;double[] p=from.clone();s.dt=dt;
            boolean solved=s.stand(p,q,from,dt,tolerance);iterations+=s.newtons;
            if(!solved){unsolved++;if(TRACE){double[] f=new double[n];System.out.println("SUR unsolved n="+n+" edges="+edges+" dt="+dt+" worst "+s.residual(p,q,from,dt,f)+" tolerance "+tolerance);if(DEBUG)s.dump(p,q,f,new double[n],new double[edges]);}nanos+=System.nanoTime()-t0;return;}
            s.p=p;s.q=q;s.dt=dt;s.tolerance=tolerance;current=s;
            var told=s.tell();last=told;s.booked=told.flows;double[] flows=told.flows;var predicted=told.modes;boolean[] valve=told.valve;nanos+=System.nanoTime()-t0;
            if(APPLY&&FLOWS){startFlows=new double[edges];startHeads=new double[edges];Arrays.fill(startHeads,Double.NaN);startPass=com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.activeSetPasses.sum();
                for(int e=0;e<edges;e++){startFlows[e]=s.closed[e]?0:q[e];if(s.kind[e]==1&&s.state[e]==1&&!s.closed[e])startHeads[e]=s.row[e];}}
            if(APPLY)for(int e=0;e<edges;e++) {
                if(!valve[e]||predicted[e]==modes.get(e)||modes.get(e)==FlowControl.Mode.VALVE_CONFLICT||solver.constants.standing.get(e)||!Double.isNaN(solver.constants.heldOpenings[e]))continue;
                // A valve the start has closed and the model passes nothing through stays as it is: the two agree, only the label differs.
                if(modes.get(e)==FlowControl.Mode.CLOSED&&Math.abs(flows[e])<=1e-6*scale)continue;
                if(TRACE)System.out.println(String.format(Locale.ROOT,"SUR apply pipe %d %s: %s -> %s, model %.5g kg/s of set bound %.5g, carried %.5g",e,s.kind[e]==1?"flow":"pressure",modes.get(e),predicted[e],flows[e],s.high[e],carried[e]));
                modes.set(e,predicted[e]);applied++;
            }
        } catch(RuntimeException failed){refused++;if(TRACE){System.out.println("SUR refused "+failed);failed.printStackTrace(System.out);}}
    }
    static Surrogate current;private double[] p,q;private double dt,tolerance;
    /** The step's answer from {@code from}, then solved again from its own answer until the pressures stand (SETTLE): the fittings' spring is the way there; a vessel's row keeps the step's start. */
    private boolean stand(double[] p,double[] q,double[] from,double dt,double tolerance) {
        double pace=1;int missed=0;double[] pFirst=p.clone(),qFirst=q.clone();
        // Where the first solve has no answer the fittings start on a stiffer spring (a shorter pseudo-time), which the rounds then relax; a vessel's row keeps the real step.
        while(!solve(p,q,from,dt*pace,tolerance)){if(FLUID==0||pace<1e-5)return false;pace*=.03;retried++;System.arraycopy(pFirst,0,p,0,n);System.arraycopy(qFirst,0,q,0,edges);}
        unsettled=SETTLE>0;double last=0;
        for(int k=0;k<SETTLE;k++) {
            double[] p0=p.clone(),q0=q.clone(),base=p0.clone();double pseudo=FLUID>0?dt*pace:dt*Math.pow(GROW,k+1);int spent=newtons;for(int j=0;j<n;j++)if(vessel[j])base[j]=first[j];
            if(!solve(p,q,base,pseudo,tolerance)){System.arraycopy(p0,0,p,0,n);System.arraycopy(q0,0,q,0,edges);if(FLUID>0&&++missed<=6){pace*=.1;continue;}settleFailed++;if(TRACE)System.out.println("SUR settle failed at round "+k);break;}
            double move=0;for(int j=0;j<n;j++)move=Math.max(move,Math.abs(p[j]-p0[j])/Math.max(p0[j],1));
            settles++;last=move/Math.min(1,pace);if(move<1e-7&&pace>=1){settled++;unsettled=false;break;}if(FLUID>0&&newtons-spent<=6)pace=Math.min(1e6,3*pace);
        }
        if(unsettled&&last>0&&last<1e-4)unsettled=false;
        return true;
    }
    /** Whether the fittings' pressures still moved when the settling ended: the answer still holds what the spring took in, which the engine's fitting does not. */
    private boolean unsettled;
    /** What the answer {@code p}, {@code q} says of the step: moved flows, valve states, law flows, the head each device takes or gives (a pump's rise, a valve's own drop), the fittings' pressures. */
    /** With -Dsur.fluid: a flow under what the solve closes to is none. Told as a flow, 1e-12 kg/s fills an empty line with a cubic metre of liquid (the engine's fill of a placeholder). */
    private boolean still(int e){return FLUID>0&&Math.abs(moved[e])<=1e-7*Math.max(net.scale,1e-9);}
    private Prediction tell() {
        evaluate(p,q);var flows=new double[edges];var predicted=new FlowControl.Mode[edges];boolean[] valve=new boolean[edges];
        for(int e=0;e<edges;e++) {
            flows[e]=closed[e]||still(e)?0:moved[e];if(kind[e]==0)continue;valve[e]=true;
            if(kind[e]==1)predicted[e]=closed[e]?FlowControl.Mode.CLOSED:state[e]==1?FlowControl.Mode.VALVE_REGULATING:FlowControl.Mode.VALVE_OPEN;
            else{double o=closed[e]?0:opening(e,end(e,0,p));predicted[e]=o<=SHUT||state[e]==-1&&low[e]==0?FlowControl.Mode.CLOSED:o>=1?FlowControl.Mode.VALVE_OPEN:FlowControl.Mode.VALVE_REGULATING;}
            if(FLUID>0&&predicted[e]==FlowControl.Mode.CLOSED)flows[e]=0;
        }
        if(drained>tolerance){boolean any=false;for(boolean b:floored)any|=b;if(any){floors++;if(TRACE)System.out.println("SUR floor: a fitting gives its content, kg/s "+drained);}}
        double[] law=new double[edges],taken=new double[edges],pressures=new double[graph.reservoirs().size()];Arrays.fill(taken,Double.NaN);Arrays.fill(pressures,Double.NaN);boolean[] settable=new boolean[edges];
        for(int j=0;j<n;j++)if(!vessel[j])pressures[nodeOf[j]]=p[j];
        for(int e=0;e<edges;e++) {
            if(closed[e])continue;law[e]=still(e)||FLUID>0&&predicted[e]==FlowControl.Mode.CLOSED?0:q[e];
            taken[e]=net.mover[e]?lastRise[e]:kind[e]!=0?lastDrive[e]-lastLoss[e]:Double.NaN;
            settable[e]=valve[e]&&!solver.constants.standing.get(e)&&Double.isNaN(solver.constants.heldOpenings[e]);
        }
        return new Prediction(edges,dt,flows,predicted,valve,Math.max(net.scale,1e-9),law,taken,pressures,settable);
    }
    /**
     * The secant (-Dsur.secant): the vessels' booked end pressures against the model's. Where one differs by more than max(100 Pa, 1e-3 P) its K takes the ratio of the booked change to the
     * model's, within {@link #SECANT_RANGE} of its first, and the model is solved again from its answer. Whether it was: false where every vessel agrees, none can be corrected, or it has no answer.
     */
    static boolean corrected(List<FluidThermodynamics.State> booked,int round) {
        var s=current;if(s==null)return false;boolean off=false,moved=false;if(s.firstCapacity==null)s.firstCapacity=s.capacity.clone();
        for(int j=0;j<s.n;j++) {
            if(!s.vessel[j])continue;double end=booked.get(s.nodeOf[j]).pressure(),own=s.p[j];if(Math.abs(end-own)<=Math.max(100,1e-3*own))continue;off=true;
            double model=own-s.first[j],real=end-s.first[j];if(TRACE)System.out.println(String.format(Locale.ROOT,"SUR secant round %d node %d: from %.7g model %.7g booked %.7g, K %.4g of its first",round,s.graph.reservoirs().get(s.nodeOf[j]).id(),s.first[j],own,end,s.firstCapacity[j]/s.capacity[j]));
            if(Math.abs(model)<10)continue;double next=Math.min(SECANT_RANGE*s.firstCapacity[j],Math.max(s.firstCapacity[j]/SECANT_RANGE,real/model>0?s.capacity[j]*model/real:Double.POSITIVE_INFINITY));
            if(Math.abs(next/s.capacity[j]-1)>1e-6){s.capacity[j]=next;moved=true;}
        }
        if(!off)return false;if(!moved||round>=SECANT){secantOpen++;return false;}
        double[] p0=s.p.clone(),q0=s.q.clone(),base=s.p.clone();for(int j=0;j<s.n;j++)if(s.vessel[j])base[j]=s.first[j];
        int before=s.newtons;boolean solved=s.stand(s.p,s.q,base,s.dt,s.tolerance);iterations+=s.newtons-before;
        if(!solved){s.p=p0;s.q=q0;secantOpen++;if(TRACE)System.out.println("SUR secant: no answer at round "+round);return false;}
        last=s.tell();secantRounds++;return true;
    }
    private double[] firstCapacity;
    // -Dsur.fluid=N: after a booking the model is stated again on the states it was booked to end with and solved again, at most N times a step, until the flows and the vessels' pressures stand.
    static final int FLUID=Integer.getInteger("sur.fluid",0);static final double STANDS=Double.parseDouble(System.getProperty("sur.stands","1e-2"));static int retried,fullSteps,donorSteps,fluidRounds,fluidOpen;static final int[] fluidHistogram=new int[FLUID+1];static long fluidCalls;
   
    /**
     * The step's end from its last booking (T6): each line's densities, viscosities and columns, the ports' levels, the pumps' limits are those of the booked end; the fittings' pressures and the
     * vessels' K start there. A vessel's row stands on the booking, rho_v (p - p_booked) / (K dt) = what enters now less what entered as booked: K is only the slope between two bookings, so heat,
     * evaporation and mixing need no law here, and the rounds close for any true K from 0 to twice this one. Whether another booking is due.
     */
    static boolean onEnd(ConservativeTransport.Projection booked,double[] flows,int round,ConservativeTransport.Emptying[] emptying,boolean restated) {
        var s=current;if(s==null)return false;open=null;var states=booked.states();var nodes=new ArrayList<PassiveNetwork.Reservoir>();
        for(int i=0;i<states.size();i++){var r=s.graph.reservoirs().get(i);nodes.add(r.fixed()?r:new PassiveNetwork.Reservoir(r.id(),r.elevation(),states.get(i),r.kind(),booked.inventories().get(i)));}
        boolean off=restated;for(int j=0;j<s.n;j++)if(s.vessel[j]&&Math.abs(states.get(s.nodeOf[j]).pressure()-s.p[j])>Math.max(100,1e-3*s.p[j]))off=true;
        long calls=com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.stateCalls.sum();
        var t=new Surrogate(s.solver,s.model,new PassiveNetwork(nodes,s.graph.pipes(),s.graph.scheduledTransfers()),s.net.modes,flows,s.origin);fluidCalls+=com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.stateCalls.sum()-calls;
        double[] p=new double[t.n],q=s.q.clone(),gave=gives;gives=new double[states.size()];double unbooked=0;
        for(int j=0;j<t.n;j++){int i=t.nodeOf[j],old=s.index[i];p[j]=t.vessel[j]||old<0?t.built[j]:s.p[old];t.first[j]=s.origin.reservoirs().get(i).state().pressure();}
        for(int e=0;e<t.edges;e++) {
            if(t.closed[e]){q[e]=0;continue;}q[e]=Math.min(t.high[e],Math.max(t.low[e],q[e]));t.moved[e]=flows[e];var pipe=t.graph.pipes().get(e);int a=t.index[pipe.first()],b=t.index[pipe.second()];
            if(a>=0&&t.vessel[a])t.taken0[a]-=t.weight(e,0)*flows[e];if(b>=0&&t.vessel[b])t.taken0[b]+=t.weight(e,1)*flows[e];
        }
        // A fitting that a lighter fluid fills gives what its volume no longer takes (the engine's full fittings, PhaseActiveSet.full), as last booked.
        if(emptying!=null)for(int j=0;j<t.n;j++) {
            int i=t.nodeOf[j];if(t.vessel[j]||emptying[i]==null||emptying[i].stands())continue;double arrives=0;
            for(int e=0;e<t.edges;e++){var pipe=t.graph.pipes().get(e);if(pipe.second()==i&&flows[e]>0||pipe.first()==i&&flows[e]<0)arrives+=Math.abs(flows[e]);}
            double now=emptying[i].passes(states.get(i),arrives);unbooked=Math.max(unbooked,Math.abs(now-(gave==null?0:gave[i])));if(!(emptying[i].volume()>0)||emptying[i].taken()<Double.POSITIVE_INFINITY){t.held[j]=-now*s.dt;continue;}
            t.stock[j]=emptying[i].stock();t.held[j]=emptying[i].ends(arrives)*states.get(i).mass()/states.get(i).volume();
        }
        t.dt=s.dt;t.tolerance=1e-7*Math.max(t.net.scale,1e-9);t.p=p;t.q=q;boolean solved=t.stand(p,q,p.clone(),t.dt,t.tolerance);iterations+=t.newtons;
        if(!solved){fluidOpen++;open="no answer";if(TRACE)System.out.println("SUR fluid: no answer at round "+round);return false;}
        for(int j=0;j<t.n;j++)if(!t.vessel[j])gives[t.nodeOf[j]]=t.given(j,p[j]);
        var told=t.tell();double most=0,big=0,moved=0;int at=-1;double[] move=new double[t.edges];
        for(int e=0;e<t.edges;e++){big=Math.max(big,Math.abs(flows[e]));move[e]=told.flows[e]-flows[e];double d=Math.abs(move[e]);if(d>moved){moved=d;at=e;}}
        for(int j=0;j<t.n;j++)if(t.vessel[j])most=Math.max(most,Math.abs(p[j]-t.built[j])/t.built[j]);
        // The booking passes on what a full fitting's stock is over its own end density: the flows stand only where they were solved with that amount, or a vessel is booked more than its lines are said to bring.
        boolean again=off||unbooked>STANDS*Math.max(big,1e-3*t.net.scale)||moved>STANDS*Math.max(big,1e-3*t.net.scale)||most>STANDS;
        t.near=!(unbooked>STANDS*Math.max(big,1e-3*t.net.scale)||moved>STANDS*Math.max(big,1e-3*t.net.scale)||most>STANDS);if(TWICE&&!s.near)again=true;
        // Anderson's step on the flows (depth MIX): a line's fluid follows the flows and the flows the fluid, and in a loop of light drives the plain round passes over the point where they
        // agree. The mix of balanced flows is balanced; one it puts past a one-way end is cut there.
        if(!restated&&s.history!=null)t.history.addAll(s.history);t.history.add(new double[][]{flows.clone(),move});while(t.history.size()>MIX+1)t.history.remove(0);
        t.booked=told.flows;double[] mixed=mix(t.history);
        if(mixed!=null){t.booked=mixed;for(int e=0;e<t.edges;e++){if(t.closed[e])mixed[e]=0;else mixed[e]=Math.min(t.high[e]==Double.POSITIVE_INFINITY?1e300:t.high[e],Math.max(t.low[e]==Double.NEGATIVE_INFINITY?-1e300:t.low[e],mixed[e]));}}
        if(TRACE)System.out.println(String.format(Locale.ROOT,"SUR fluid round %d: flows move %.3g of %.4g kg/s at %d (%.4g > %.4g), vessels %.3g, stock %.3g, history %d, restated %b again %b",round,moved,big,at,at<0?0:flows[at],at<0?0:told.flows[at],most,unbooked,t.history.size(),restated,again));
        if(!again){open=t.unsettled?"fittings not settled":null;return false;}if(round>=FLUID){fluidOpen++;open="rounds";return false;}
        // Rounds that no longer come closer are given up: the least move of the last PATIENCE is not under half of the least before them.
        if(!restated)t.moves.addAll(s.moves);t.moves.add(Math.max(Math.max(moved,unbooked)/Math.max(big,1e-9),most));int m=t.moves.size();
        if(PATIENCE>0&&m>2*PATIENCE-2){double late=Double.POSITIVE_INFINITY,early=late;for(int k=0;k<m;k++)if(k>=m-PATIENCE)late=Math.min(late,t.moves.get(k));else early=Math.min(early,t.moves.get(k));if(late>.5*early){fluidOpen++;open="no closer";return false;}}
        current=t;last=told;fluidRounds++;return true;
    }
    // -Dsur.strict: a step whose rounds do not stand is refused, and the exact step is taken in its place.
    static final boolean STRICT=Boolean.getBoolean("sur.strict");static String open;
    static final int PATIENCE=Integer.getInteger("sur.patience",4);private final List<Double> moves=new ArrayList<>();
    static final int MIX=Integer.getInteger("sur.mix",5);static final boolean FULL=!Boolean.getBoolean("sur.nofull"),WARM=!Boolean.getBoolean("sur.nowarm");
    private final List<double[][]> history=new ArrayList<>();
    /** The flows that make the combination of the past rounds' moves least: sum w_k (x_k + m_k), sum w_k = 1, |sum w_k m_k| least. Null with one round. */
    private static double[] mix(List<double[][]> h) {
        int k=h.size()-1;if(k<1)return null;var last=h.get(k);int n=last[0].length;double[][] a=new double[k][k];double[] b=new double[k];double trace=0;
        for(int i=0;i<k;i++)for(int j=0;j<k;j++)for(int e=0;e<n;e++)a[i][j]+=(last[1][e]-h.get(i)[1][e])*(last[1][e]-h.get(j)[1][e]);
        for(int i=0;i<k;i++){for(int e=0;e<n;e++)b[i]+=(last[1][e]-h.get(i)[1][e])*last[1][e];trace+=a[i][i];}
        if(!(trace>0))return null;for(int i=0;i<k;i++)a[i][i]+=1e-8*trace;
        double[] w=linear(a,b);if(w==null)return null;double[] x=new double[n];for(int e=0;e<n;e++)x[e]=last[0][e]+last[1][e];
        for(int i=0;i<k;i++){if(!(Math.abs(w[i])<1e3))return null;var o=h.get(i);for(int e=0;e<n;e++)x[e]-=w[i]*(last[0][e]+last[1][e]-o[0][e]-o[1][e]);}
        return x;
    }
    /** Per node, kg/s, what a full fitting gives of its stock as last booked. */
    static double[] gives;private double[] booked;
    /** The flows the fallback pass books: null on the first round, where the pass's own equations read them. */
    static double[] toldFlows(){return current.booked.clone();}
    // The step of last resort (-Dsur.fallback=fail: where the exact step fails; =always: every step): the model's flows, booked by the engine's own booking.
    static final int FALLBACK="always".equals(System.getProperty("sur.fallback"))?2:"fail".equals(System.getProperty("sur.fallback"))?1:0;
    static final int ROUNDS=Integer.getInteger("sur.rounds",12),FAIL_EVERY=Integer.getInteger("sur.failEvery",0);static long stepCount;
    static boolean fallbackNow;static int fallbacks,fallbackRefused,balancedSteps;static double worstImbalance;
    static final java.util.Map<String,Integer> fallbackWhy=new java.util.TreeMap<>();
    static void fallbackFailed(RuntimeException why){fallbackRefused++;fallbackWhy.merge(why.getClass().getSimpleName()+" "+String.valueOf(why.getMessage()).replaceAll("[0-9.eE+-]{3,}","#").replaceAll("(.{90}).*","$1"),1,Integer::sum);if(TRACE){System.out.println("SUR fallback refused "+why);if(DEBUG)why.printStackTrace(System.out);}}
    /** The modes the step entered its passes with: the passes shut a mover whose line the start pressures seal, which the model finds for itself. */
    static List<FlowControl.Mode> entered;static List<FlowControl.Mode> asEntered(List<FlowControl.Mode> modes) {
        var open=new ArrayList<>(modes);if(entered!=null&&entered.size()==modes.size())for(int e=0;e<open.size();e++)if(open.get(e)==FlowControl.Mode.CLOSED)open.set(e,entered.get(e));return open;
    }
    /** The valves take the model's states before the fallback pass's equations are stated. */
    static void modes(List<FlowControl.Mode> modes,boolean[] boundaryClosed) {
        var p=last;if(p==null)return;
        // What the start pressures shut and the model runs is open: the model needs no such guess, its bounds are the devices.
        if(FLUID>0&&current!=null)for(int e=0;e<p.edges;e++) {
            if(Math.abs(p.flows[e])<=1e-6*p.scale)continue;boundaryClosed[e]=false;
            if(modes.get(e)==FlowControl.Mode.CLOSED&&current.graph.pipes().get(e).control() instanceof FlowControl.Mover)modes.set(e,FlowControl.Mode.MOVER_LAW);
        }
        for(int e=0;e<p.edges;e++) {
            if(!p.settable[e]||boundaryClosed[e]||p.modes[e]==null||p.modes[e]==modes.get(e)||modes.get(e)==FlowControl.Mode.VALVE_CONFLICT)continue;
            if(modes.get(e)==FlowControl.Mode.CLOSED&&Math.abs(p.flows[e])<=1e-6*p.scale)continue;
            modes.set(e,p.modes[e]);
        }
    }
    /** The pass's start point with the model's law flows and device heads in place of its own: the point the booking is read at. Null without a model answer. */
    static double[] point(StepEquations equations,List<FlowControl.Mode> modes,boolean[] boundaryClosed) {
        var p=last;if(p==null||p.edges!=modes.size())return null;
        double[] x=equations.initial();
        for(int e=0;e<p.edges;e++) {
            boolean shut=boundaryClosed[e]||modes.get(e)==FlowControl.Mode.CLOSED||modes.get(e)==FlowControl.Mode.INLET_WRONG_PHASE;
            x[equations.edgeOffset+e]=shut?0:p.law[e];
            if(equations.controlOffsets[e]>=0&&!Double.isNaN(p.heads[e]))x[equations.controlOffsets[e]]=shut?0:p.heads[e]/1e5;
        }
        return x;
    }
    /**
     * The flows with every fitting passing exactly what it receives, as the booking of a fixed-mass fitting asks: the model's fittings take a little in as
     * their pressure rises, and the engine's own cap on a law flow is read on its own densities. The least change, each connection moved in proportion to its flow.
     */
    static double[] balanced(PassiveNetwork graph,double[] flows) {
        double[] given=gives;
        int nodes=graph.reservoirs().size(),edges=flows.length;int[] at=new int[nodes];Arrays.fill(at,-1);int n=0;
        for(int i=0;i<nodes;i++)if(graph.reservoirs().get(i).junction())at[i]=n++;
        if(n==0)return flows;
        double[] net=new double[n];double[][] l=new double[n][n];double scale=0,worst=0;
        for(int e=0;e<edges;e++) {
            double q=flows[e];if(q==0)continue;var pipe=graph.pipes().get(e);int a=at[pipe.first()],b=at[pipe.second()];double w=Math.abs(q);scale=Math.max(scale,w);
            if(a>=0){net[a]-=q;l[a][a]+=w;if(b>=0)l[a][b]-=w;}
            if(b>=0){net[b]+=q;l[b][b]+=w;if(a>=0)l[b][a]-=w;}
        }
        if(given!=null)for(int i=0;i<nodes;i++)if(at[i]>=0)net[at[i]]+=given[i];
        for(int j=0;j<n;j++){worst=Math.max(worst,Math.abs(net[j]));l[j][j]+=1e-12*Math.max(scale,1e-300);}
        worstImbalance=Math.max(worstImbalance,scale>0?worst/scale:0);
        if(!(worst>0))return flows;
        double[] mu=linear(l,net);if(mu==null)return flows;
        double[] out=flows.clone();
        // A connection from a to b gains w (mu_a - mu_b): a fitting that receives too much (net > 0, mu > 0) sends more on and takes less.
        for(int e=0;e<edges;e++){double q=flows[e];if(q==0)continue;var pipe=graph.pipes().get(e);int a=at[pipe.first()],b=at[pipe.second()];out[e]=q+Math.abs(q)*((a>=0?mu[a]:0)-(b>=0?mu[b]:0));}
        balancedSteps++;return out;
    }
    /** Per node, the pressure, Pa, the model ends each fitting at; NaN for a vessel. */
    static double[] pressures(){return last.pressures;}
    /**
     * -Dsur.check=true: the accepted step's own flows booked from its start (ConservativeTransport.bookFromStart), against the booking on its converged end: what the
     * booking alone misses, apart from the model's flows. A fitting that differs by more than sur.checkKelvin (0.5) is printed with its connections.
     */
    static void check(FluidThermodynamics model,PassiveNetwork graph,StepEquations equations,ConservativeTransport.Projection exact,List<FluidThermodynamics.State> ends,double[] flows,double[] heads,ConservativeTransport.Emptying[] emptying,double dt,Runnable checkpoint) {
        if(TRACE&&current!=null&&current.dt==dt) {
            var s=current;for(int j=0;j<s.n;j++){double end=ends.get(s.nodeOf[j]).pressure();var node=graph.reservoirs().get(s.nodeOf[j]);if(Math.abs(end-s.p[j])>Math.max(1000,2e-3*end))System.out.println(String.format(Locale.ROOT,"SUR %s %d (node %d%s) from %.7g model %.7g step %.7g Pa",s.vessel[j]?"vessel":"fitting",node.id(),s.nodeOf[j],node.inventory().placeholder()?", placeholder":"",s.first[j],s.p[j],end));}
            System.out.println("SUR step dt "+dt+" accepted");
        }
        if(ROWS&&current!=null&&current.dt==dt)try{current.rows(ends,flows);}catch(RuntimeException refused){System.out.println("SUR rows refused "+refused);}
        if(!CHECK)return;
        int nodes=graph.reservoirs().size();double[] pressures=new double[nodes];for(int i=0;i<nodes;i++)pressures[i]=graph.reservoirs().get(i).junction()?ends.get(i).pressure():Double.NaN;
        checks++;ConservativeTransport.Projection own;
        try{own=ConservativeTransport.bookFromStart(graph,graph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList(),flows,heads,dt,model,checkpoint,null,guide->{bookings++;return equations.draws(flows,guide);},equations.supports,emptying,equations.releases,equations::bookedHeat,equations::moverPower,pressures,ROUNDS).projection();}
        catch(com.wormzjl.icheme.science.fluid.solver.SparseNewton.Nonconvergence|IllegalArgumentException refused){checksRefused++;System.out.println("PROBE CHECK step "+checks+" dt "+dt+" refused: "+refused.getMessage());if(DEBUG)refused.printStackTrace(System.out);return;}
        double kelvin=0,amount=0;
        for(int i=0;i<nodes;i++) {
            var node=graph.reservoirs().get(i);if(node.fixed()||node.inventory().placeholder())continue;
            double a=0,b=0,n0=0;for(double x:exact.inventories().get(i).moles())a+=x;for(double x:own.inventories().get(i).moles())b+=x;for(double x:node.inventory().moles())n0+=x;
            if(!node.junction()){if(a>0)amount=Math.max(amount,Math.abs(a-b)/a);continue;}
            var s=exact.states().get(i);var o=own.states().get(i);double d=Math.abs(s.temperature()-o.temperature());kelvin=Math.max(kelvin,d);
            if(d<=CHECK_KELVIN)continue;
            System.out.println(String.format(Locale.ROOT,"PROBE CHECK step %d dt %.4g fitting %d T %.3f exact %.3f own %.3f, p %.6g -> %.6g, mol %.4g exact %.4g own %.4g, state h exact %.6g own %.6g, record h exact %.6g own %.6g J/mol, emptying %b",checks,dt,node.id(),node.state().temperature(),s.temperature(),o.temperature(),
                    node.state().pressure(),s.pressure(),n0,a,b,s.enthalpy()/moles(s),o.enthalpy()/moles(o),exact.inventories().get(i).internalEnergy()/a,own.inventories().get(i).internalEnergy()/b,emptying!=null&&emptying[i]!=null));
            for(int e=0;e<flows.length;e++){var pipe=graph.pipes().get(e);if(pipe.first()!=i&&pipe.second()!=i||flows[e]==0)continue;boolean in=(flows[e]>0?pipe.second():pipe.first())==i;int other=pipe.first()==i?pipe.second():pipe.first();var r=graph.reservoirs().get(other);
                System.out.println(String.format(Locale.ROOT,"PROBE CHECK    %s %d (%s, exact %.3f own %.3f) dt q %.4g kg %s%s ports %s %s",in?"from":"to",r.id(),r.junction()?"fitting":r.fixed()?"fixed":"vessel",exact.states().get(other).temperature(),own.states().get(other).temperature(),dt*Math.abs(flows[e]),pipe.control().getClass().getSimpleName(),pipe.heat()==null?"":" heat "+pipe.heat(),pipe.firstPort(),pipe.secondPort()));}
        }
        checkKelvin=Math.max(checkKelvin,kelvin);checkAmount=Math.max(checkAmount,amount);
        System.out.println(String.format(Locale.ROOT,"PROBE CHECK step %d dt %.4g worst fitting %.3f K, worst vessel amount %.3g",checks,dt,kelvin,amount));
    }
    private static double moles(FluidThermodynamics.State s){double n=0;for(double x:com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(s))n+=x;return n;}
    static final boolean CHECK=Boolean.getBoolean("sur.check");static final double CHECK_KELVIN=Double.parseDouble(System.getProperty("sur.checkKelvin",".5"));static int checks,checksRefused,bookings;static double checkKelvin,checkAmount;
    static final boolean ROWS=Boolean.getBoolean("sur.rows");
    /**
     * -Dsur.rows=true: the model's own rows at the accepted exact step's end, which names the law that differs. Per connection what is left of its row, Pa, on the fluid the step starts with
     * (start) and on the fluid it ends with (end): one that closes only on the second differs by the fluid alone, one that closes on neither by its law. Per vessel its pressure against what
     * its row says of the exact flows.
     */
    private void rows(List<FluidThermodynamics.State> ends,double[] flows) {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();for(int i=0;i<ends.size();i++){var r=graph.reservoirs().get(i);nodes.add(new PassiveNetwork.Reservoir(r.id(),r.elevation(),ends.get(i),r.kind(),r.inventory()));}
        var ended=new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers());var modes=new ArrayList<FlowControl.Mode>(net.modes);
        Surrogate last=null;try{last=new Surrogate(solver,model,ended,modes,flows,graph);}catch(RuntimeException none){System.out.println("SUR rows: no end net "+none);}
        double[] p0=new double[n],p1=last==null?null:new double[last.n];for(int j=0;j<n;j++)p0[j]=ends.get(nodeOf[j]).pressure();if(last!=null)for(int j=0;j<last.n;j++)p1[j]=ends.get(last.nodeOf[j]).pressure();
        double[] into=new double[n];
        for(int e=0;e<edges;e++) {
            var pipe=graph.pipes().get(e);String name=e+" "+pipe.first()+">"+pipe.second()+" "+pipe.control().getClass().getSimpleName();
            if(closed[e]){if(Math.abs(flows[e])>1e-4)System.out.println(String.format(Locale.ROOT,"ROW %s: closed in the model, step %.5g kg/s",name,flows[e]));continue;}
            double cap=net.cap[e][flows[e]>=0?0:1],q=Math.signum(flows[e])*(cap>0?unsaturated(Math.min(Math.abs(flows[e]),.999999*cap),cap):Math.abs(flows[e]));
            edge(e,q,p0);double r0=row[e],s0=slope[e],loss=lastLoss[e],drive=lastDrive[e],rise=lastRise[e],r1=Double.NaN;if(index[pipe.first()]>=0)into[index[pipe.first()]]-=weight(e,0)*flows[e];if(index[pipe.second()]>=0)into[index[pipe.second()]]+=weight(e,1)*flows[e];
            // A bound explains a row that is left with the sign that presses on it.
            if(q>=high[e]*(1-1e-4)&&r0>=0||q<=low[e]+1e-9&&r0<=0)continue;double off=Math.abs(r0)/s0;
            if(last!=null&&!last.closed[e]){last.edge(e,q,p1);r1=last.row[e];}
            if(off<=Math.max(1e-3*Math.abs(q),1e-4*net.scale))continue;
            System.out.println(String.format(Locale.ROOT,"ROW %s k%d q %.5g of %.5g (off %.4g): row start %.5g end %.5g Pa; drive %.5g loss %.5g rise %.5g; rho %.4g/%.4g > %.4g/%.4g mu %.3g > %.3g column %.4g > %.4g dz %.3g pa %.6g pb %.6g ports %s %s",name,kind[e],flows[e],q>=0?high[e]:low[e],off,r0,r1,drive,loss,rise,net.rho[e][0],net.rho[e][1],last==null?0:last.net.rho[e][0],last==null?0:last.net.rho[e][1],net.mu[e][q>=0?0:1],last==null?0:last.net.mu[e][q>=0?0:1],net.column[e][q>=0?0:1],last==null?0:last.net.column[e][q>=0?0:1],dz[e],end(e,0,p0),end(e,1,p0),pipe.firstPort(),pipe.secondPort()));
        }
        for(int j=0;j<n;j++)if(vessel[j]) {
            double own=first[j]+into[j]*dt/capacity[j],end=p0[j];if(Math.abs(own-end)<=Math.max(100,1e-3*end))continue;var s=graph.reservoirs().get(nodeOf[j]).state();var t=ends.get(nodeOf[j]);
            System.out.println(String.format(Locale.ROOT,"ROW vessel %d (id %d) from %.7g row says %.7g step %.7g Pa; gas %.4g of %.4g m3 > %.4g, T %.5g > %.5g, slack %b",nodeOf[j],graph.reservoirs().get(nodeOf[j]).id(),first[j],own,end,s.vaporVolume(),s.volume(),t.vaporVolume(),s.temperature(),t.temperature(),!answers(graph.reservoirs().get(nodeOf[j]))));
        }
        System.out.println("ROW step dt "+dt);
    }
    /** At a step's accepted pass: the model's flows and valve modes against the step's. */
    static void after(PassiveNetwork graph,double[] flows,List<FlowControl.Mode> accepted,double dt) {
        var p=last;if(p==null||p.edges!=flows.length||p.dt!=dt)return;last=null;compared++;
        double difference=0,weight=0;
        for(int e=0;e<flows.length;e++) {
            double big=Math.max(Math.abs(flows[e]),Math.abs(p.flows[e]));
            if(big>1e-6*p.scale){double d=Math.abs(flows[e]-p.flows[e]);difference+=d;weight+=big;bigEdges++;if(d>.2*big&&big>1e-3*p.scale){bigMisses++;if(TRACE)System.out.println(String.format(Locale.ROOT,"SUR miss pipe %d %s: model %.5g step %.5g kg/s mode %s",e,graph.pipes().get(e).control().getClass().getSimpleName(),p.flows[e],flows[e],accepted.get(e)));}}
            if(!p.valve[e])continue;var mode=accepted.get(e);boolean pressure=((FlowControl.Valve)graph.pipes().get(e).control()).pressureControl();
            // A valve in conflict stands at an opening the engine holds for it: the model has no such state.
            if(mode==FlowControl.Mode.VALVE_CONFLICT)continue;
            boolean agree=mode==p.modes[e]||mode==FlowControl.Mode.CLOSED&&Math.abs(p.flows[e])<=1e-6*p.scale||p.modes[e]==FlowControl.Mode.CLOSED&&Math.abs(flows[e])<=1e-6*p.scale;
            if(pressure){pressureValves++;if(agree)pressureValvesAgree++;}else{flowValves++;if(agree)flowValvesAgree++;}
            if(!agree){pairs.merge((pressure?"pressure ":"flow ")+p.modes[e]+" -> step "+mode,1,Integer::sum);if(TRACE)System.out.println(String.format(Locale.ROOT,"SUR mode pipe %d: model %s %.5g kg/s, step %s %.5g kg/s",e,p.modes[e],p.flows[e],mode,flows[e]));}
        }
        flowDifference+=difference;flowWeight+=weight;
    }
    public static String report() {
        return String.format(Locale.ROOT,"SURROGATE predictions=%d unsolved=%d refused=%d compared=%d flowValves=%d agree=%d pressureValves=%d agree=%d flowDifference=%.4g bigMisses=%d of %d applied=%d unknowns=%d newtonIterations=%d lossCalls=%d ms=%d sweeps="+sweeps+" floors="+floors+" handed="+handed+" fallbacks="+fallbacks+" fallbackRefused="+fallbackRefused+" imbalance="+String.format(Locale.ROOT,"%.3g",worstImbalance)+" checks="+checks+" bookings="+bookings+" checksRefused="+checksRefused+" checkKelvin="+String.format(Locale.ROOT,"%.3g",checkKelvin)+" checkAmount="+String.format(Locale.ROOT,"%.3g",checkAmount)+" settles="+settles+" settled="+settled+" settleFailed="+settleFailed+" answering="+answering+" secantRounds="+secantRounds+" secantOpen="+secantOpen+" secantSteps="+Arrays.toString(secantHistogram)+" retried="+retried+" fullSteps="+fullSteps+" donorSteps="+donorSteps+" fluidRounds="+fluidRounds+" fluidOpen="+fluidOpen+" fluidCalls="+fluidCalls+" fluidSteps="+Arrays.toString(fluidHistogram)+" restated="+restated+" why="+fallbackWhy+" disagreements=%s",
                predictions,unsolved,refused,compared,flowValves,flowValvesAgree,pressureValves,pressureValvesAgree,flowWeight==0?0:flowDifference/flowWeight,bigMisses,bigEdges,applied,unknowns,iterations,lossCalls,nanos/1_000_000,pairs);
    }
}
