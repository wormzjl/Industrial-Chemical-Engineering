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
    static final int ITERATIONS=Integer.getInteger("sur.iterations",400);
    record Prediction(int edges,double dt,double[] flows,FlowControl.Mode[] modes,boolean[] valve,double scale,double[] law,double[] heads,double[] pressures,boolean[] settable) {}
    static Prediction last;
    // What the run has seen.
    public static int predictions,unsolved,refused,compared,flowValves,flowValvesAgree,pressureValves,pressureValvesAgree,applied,unknowns;
    public static long nanos,iterations,lossCalls;
    public static double flowDifference,flowWeight;public static int bigMisses,bigEdges;
    public static final java.util.Map<String,Integer> pairs=new java.util.TreeMap<>();

    private final PassiveStepSolver solver;private final PassiveNetwork graph;private final BalanceStart.BalanceNet net;
    private final int edges,n;private final int[] index,nodeOf,kind;private final double[] capacity,set,dz,low,high,floor;private final boolean[] closed;
    // One evaluation's rows.
    private final double[] row,slope,moved,movedSlope,inlet,target;private final int[] state;
    private int newtons;

    private Surrogate(PassiveStepSolver solver,FluidThermodynamics model,PassiveNetwork graph,List<FlowControl.Mode> modes,double[] carried) {
        this.solver=solver;this.graph=graph;edges=graph.pipes().size();int nodes=graph.reservoirs().size();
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
            if(net.mover[e]&&SUCTION){double limit=solver.suctions.suctionLimitPressure(graph,e,0);if(limit<Double.POSITIVE_INFINITY&&limit>0)floor[e]=limit;}
            if(kind[e]==0)continue;var valve=(FlowControl.Valve)pipe.control();
            set[e]=kind[e]==2?valve.targetPressure():solver.lines.target(e,valve,net.rho[e][0]);
            if(Double.isNaN(set[e])){kind[e]=0;continue;}
            if(kind[e]==1){if(set[e]<=0){closed[e]=true;continue;}high[e]=Math.min(high[e],unsaturated(Math.min(set[e],.999999*net.cap[e][0]),net.cap[e][0]));}
        }
        index=new int[nodes];Arrays.fill(index,-1);int count=0;
        for(int i=0;i<nodes;i++)if(graph.reservoirs().get(i).junction())index[i]=count++;
        n=count;nodeOf=new int[n];capacity=new double[n];
        for(int i=0;i<nodes;i++) {
            if(index[i]<0)continue;nodeOf[index[i]]=i;var node=graph.reservoirs().get(i);var s=node.state();
            double mass=PassiveNetwork.bufferMass(node,model),gasShare=s.volume()>0?Math.min(1,Math.max(0,s.vaporVolume()/s.volume())):1;
            // By volume: the gas part gives m/P, the liquid part m/K. A two-phase fitting's gas is taken at a tenth of its share of the mass at least.
            double gasMass=gasShare>=1?mass:gasShare<=0?0:Math.max(.1*gasShare*mass,1e-6*mass);
            capacity[index[i]]=Math.max(gasMass/Math.max(s.pressure(),1)+(mass-gasMass)/LIQUID_MODULUS,1e-12);
        }
        lastDrive=new double[edges];lastLoss=new double[edges];lastRise=new double[edges];
        row=new double[edges];slope=new double[edges];moved=new double[edges];movedSlope=new double[edges];inlet=new double[edges];target=new double[edges];state=new int[edges];
    }
    private double end(int e,int side,double[] p){var pipe=graph.pipes().get(e);int node=side==0?pipe.first():pipe.second();return index[node]>=0?p[index[node]]:net.endP[e][side];}
    private double scale(int node,double pressure){return index[node]>=0&&net.gas[node]?pressure/net.reference[node]:1;}
    private double opening(int e,double pa){if(kind[e]!=2)return 1;double band=Math.max(BAND*set[e],50);return Math.min(1,Math.max(SHUT,(pa-set[e])/band));}
    /**
     * Connection {@code e}'s row at flow {@code q} and pressures {@code p}: into {@code row} what drives it less what it loses (Pa),
     * into {@code slope} that loss's rise with the flow (Pa s/kg, over 0), into {@code moved} and {@code movedSlope} the flow the
     * cap lets through and its slope, into {@code inlet} the row's rise with the inlet pressure.
     */
    private void edge(int e,double q,double[] p) {
        var pipe=graph.pipes().get(e);double pa=end(e,0,p),pb=end(e,1,p);int dir=q>0||q==0&&pa-pb-net.column[e][0]*GRAVITY*dz[e]>=0?0:1;
        int donor=dir==0?pipe.first():pipe.second();double k=scale(donor,dir==0?pa:pb),rho=net.rho[e][dir]*k,cap=net.cap[e][dir]*k,column=net.column[e][dir]*k;
        double magnitude=Math.abs(q),sign=dir==0?1:-1,loss,lossSlope;lossCalls++;
        if(net.filterR[e][dir]>0){loss=net.filterR[e][dir]*magnitude;lossSlope=net.filterR[e][dir];}
        else {
            var l=pipe.loss(magnitude,rho,net.mu[e][dir]);double restriction=Double.isNaN(net.fixedOpenings[e])?0:.5/(rho*boreArea(pipe)*boreArea(pipe))*(1/(net.fixedOpenings[e]*net.fixedOpenings[e])-1);
            loss=l.pressureDrop()+restriction*magnitude*magnitude;lossSlope=l.massFlowDerivative()+2*restriction*magnitude;
        }
        double through=cap>0?saturated(magnitude,cap):0,throughSlope=cap>0?saturationSlope(magnitude,cap):0;
        double rise=0,riseSlope=0;
        if(net.mover[e]) {
            double rhoA=net.rho[e][0]*scale(pipe.first(),pa);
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
        for(int j=0;j<n;j++)f[j]=capacity[j]*(p[j]-from[j])/dt;
        for(int e=0;e<edges;e++) {
            if(closed[e])continue;var pipe=graph.pipes().get(e);int a=index[pipe.first()],b=index[pipe.second()];
            if(a>=0)f[a]+=moved[e];if(b>=0)f[b]-=moved[e];
            worst=Math.max(worst,Math.abs(q[e]-target[e])*movedSlope[e]);
        }
        // A fitting on the pressure floor that still gives liquid: its line no longer stands full, and what leaves is its own content (the bound p >= floor, like a device bound).
        for(int j=0;j<n;j++){floored[j]=FLOOR&&p[j]<=1.000001&&f[j]>0;if(floored[j]){drained=Math.max(drained,f[j]);f[j]=0;}worst=Math.max(worst,Math.abs(f[j]));}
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
            for(int j=0;j<n;j++){jac[j][j]=capacity[j]/dt;rhs[j]=-f[j];}
            boolean[] held=floored.clone();
            for(int e=0;e<edges;e++) {
                if(closed[e])continue;var pipe=graph.pipes().get(e);int a=index[pipe.first()],b=index[pipe.second()];
                double fixed=state[e]==0?row[e]/slope[e]:target[e]-q[e],g=state[e]==0?movedSlope[e]/slope[e]:0;
                if(a>=0){rhs[a]-=movedSlope[e]*fixed;jac[a][a]+=g*inlet[e];if(b>=0)jac[a][b]-=g;}
                if(b>=0){rhs[b]+=movedSlope[e]*fixed;jac[b][b]+=g;if(a>=0)jac[b][a]-=g*inlet[e];}
            }
            for(int j=0;j<n;j++)if(held[j]){Arrays.fill(jac[j],0);jac[j][j]=1;rhs[j]=0;}
            double[] dp=n==0?new double[0]:linear(jac,rhs);if(dp==null)return false;
            for(int e=0;e<edges;e++) {
                if(closed[e]){dq[e]=0;continue;}var pipe=graph.pipes().get(e);int a=index[pipe.first()],b=index[pipe.second()];
                dq[e]=state[e]==0?(inlet[e]*(a>=0?dp[a]:0)-(b>=0?dp[b]:0)+row[e])/slope[e]:target[e]-q[e];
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
        p[j]=x;double f=capacity[j]*(x-from[j])/dt;
        for(int e:incident[j]){q[e]=flowAt(e,p,q[e]);var pipe=graph.pipes().get(e);if(index[pipe.first()]==j)f+=moved[e];if(index[pipe.second()]==j)f-=moved[e];}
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
        last=null;startFlows=null;startHeads=null;if(!ON||graph.pipes().isEmpty())return;
        long t0=System.nanoTime();predictions++;
        try {
            var s=new Surrogate(solver,model,graph,modes,carried);int n=s.n,edges=s.edges;unknowns+=n+edges;
            double[] from=new double[n],q=new double[edges];for(int j=0;j<n;j++)from[j]=graph.reservoirs().get(s.nodeOf[j]).state().pressure();
            if(carried!=null&&carried.length==edges)for(int e=0;e<edges;e++)q[e]=s.closed[e]?0:Math.min(s.high[e],Math.max(s.low[e],carried[e]));
            double scale=Math.max(s.net.scale,1e-9),tolerance=1e-7*scale;double[] p=from.clone();
            boolean solved=s.solve(p,q,from,dt,tolerance);iterations+=s.newtons;
            if(!solved){unsolved++;if(TRACE){double[] f=new double[n];System.out.println("SUR unsolved n="+n+" edges="+edges+" dt="+dt+" worst "+s.residual(p,q,from,dt,f)+" tolerance "+tolerance);if(DEBUG)s.dump(p,q,f,new double[n],new double[edges]);}nanos+=System.nanoTime()-t0;return;}
            s.evaluate(p,q);var flows=new double[edges];var predicted=new FlowControl.Mode[edges];boolean[] valve=new boolean[edges];
            for(int e=0;e<edges;e++) {
                flows[e]=s.closed[e]?0:s.moved[e];if(s.kind[e]==0)continue;valve[e]=true;
                if(s.kind[e]==1)predicted[e]=s.closed[e]?FlowControl.Mode.CLOSED:s.state[e]==1?FlowControl.Mode.VALVE_REGULATING:FlowControl.Mode.VALVE_OPEN;
                else{double o=s.closed[e]?0:s.opening(e,s.end(e,0,p));predicted[e]=o<=SHUT||s.state[e]==-1&&s.low[e]==0?FlowControl.Mode.CLOSED:o>=1?FlowControl.Mode.VALVE_OPEN:FlowControl.Mode.VALVE_REGULATING;}
            }
            if(s.drained>tolerance){boolean any=false;for(boolean b:s.floored)any|=b;if(any){floors++;if(TRACE)System.out.println("SUR floor: a fitting gives its content, kg/s "+s.drained);}}
            // For a step taken on the model: its law flows, the head each device takes or gives (a pump's rise, a valve's own drop), the fittings' pressures.
            double[] law=new double[edges],taken=new double[edges],pressures=new double[graph.reservoirs().size()];Arrays.fill(taken,Double.NaN);Arrays.fill(pressures,Double.NaN);boolean[] settable=new boolean[edges];
            for(int j=0;j<n;j++)pressures[s.nodeOf[j]]=p[j];
            for(int e=0;e<edges;e++) {
                if(s.closed[e])continue;law[e]=q[e];
                taken[e]=s.net.mover[e]?s.lastRise[e]:s.kind[e]!=0?s.lastDrive[e]-s.lastLoss[e]:Double.NaN;
                settable[e]=valve[e]&&!solver.constants.standing.get(e)&&Double.isNaN(solver.constants.heldOpenings[e]);
            }
            last=new Prediction(edges,dt,flows,predicted,valve,scale,law,taken,pressures,settable);nanos+=System.nanoTime()-t0;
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
    // The step of last resort (-Dsur.fallback=fail: where the exact step fails; =always: every step): the model's flows, booked by the engine's own booking.
    static final int FALLBACK="always".equals(System.getProperty("sur.fallback"))?2:"fail".equals(System.getProperty("sur.fallback"))?1:0;
    static final boolean RESTATE=!Boolean.getBoolean("sur.norestate");
    static final int ROUNDS=Integer.getInteger("sur.rounds",2),FAIL_EVERY=Integer.getInteger("sur.failEvery",0);static long stepCount;static final boolean IMPLICIT=!Boolean.getBoolean("sur.explicit");
    static boolean fallbackNow;static int fallbacks,fallbackRefused,restated,restateKept,restateHalved,balancedSteps;static double basisGap,worstImbalance;
    static final java.util.Map<String,Integer> fallbackWhy=new java.util.TreeMap<>();
    static void fallbackFailed(RuntimeException why){fallbackRefused++;fallbackWhy.merge(why.getClass().getSimpleName()+" "+String.valueOf(why.getMessage()).replaceAll("[0-9.eE+-]{3,}","#").replaceAll("(.{90}).*","$1"),1,Integer::sum);if(TRACE){System.out.println("SUR fallback refused "+why);if(DEBUG)why.printStackTrace(System.out);}}
    /** The valves take the model's states before the fallback pass's equations are stated. */
    static void modes(List<FlowControl.Mode> modes,boolean[] boundaryClosed) {
        var p=last;if(p==null)return;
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
        int nodes=graph.reservoirs().size(),edges=flows.length;int[] at=new int[nodes];Arrays.fill(at,-1);int n=0;
        for(int i=0;i<nodes;i++)if(graph.reservoirs().get(i).junction())at[i]=n++;
        if(n==0)return flows;
        double[] net=new double[n];double[][] l=new double[n][n];double scale=0,worst=0;
        for(int e=0;e<edges;e++) {
            double q=flows[e];if(q==0)continue;var pipe=graph.pipes().get(e);int a=at[pipe.first()],b=at[pipe.second()];double w=Math.abs(q);scale=Math.max(scale,w);
            if(a>=0){net[a]-=q;l[a][a]+=w;if(b>=0)l[a][b]-=w;}
            if(b>=0){net[b]+=q;l[b][b]+=w;if(a>=0)l[b][a]-=w;}
        }
        for(int j=0;j<n;j++){worst=Math.max(worst,Math.abs(net[j]));l[j][j]+=1e-12*Math.max(scale,1e-300);}
        worstImbalance=Math.max(worstImbalance,scale>0?worst/scale:0);
        if(!(worst>0))return flows;
        double[] mu=linear(l,net);if(mu==null)return flows;
        double[] out=flows.clone();
        // A connection from a to b gains w (mu_a - mu_b): a fitting that receives too much (net > 0, mu > 0) sends more on and takes less.
        for(int e=0;e<edges;e++){double q=flows[e];if(q==0)continue;var pipe=graph.pipes().get(e);int a=at[pipe.first()],b=at[pipe.second()];out[e]=q+Math.abs(q)*((a>=0?mu[a]:0)-(b>=0?mu[b]:0));}
        balancedSteps++;return out;
    }
    /**
     * The guide of the next booking, from one booking's result. The booking takes what leaves a fitting at the guide's enthalpy; on a guide from the
     * step's start that is an explicit step of a holdup of a few kilograms that passes many times its mass, and its record ends far from what its
     * state holds. Here each fitting's enthalpy is moved by d so that its record and its state agree at the step's end:
     * (m + out) d_j - sum over fittings i that feed j of moved_ij d_i = record_j - m h_j, one linear solve. The vessels are guided by what was booked.
     */
    static List<FluidThermodynamics.State> implicitGuide(FluidThermodynamics model,PassiveNetwork graph,ConservativeTransport.Projection booked,double[] flows,double[][] draws,double dt,Runnable checkpoint) {
        int nodes=graph.reservoirs().size();int[] at=new int[nodes];Arrays.fill(at,-1);int n=0;double[] guide=new double[nodes],held=new double[nodes];
        var states=new ArrayList<>(booked.states());
        for(int i=0;i<nodes;i++) {
            var node=graph.reservoirs().get(i);var s=states.get(i);
            if(!node.junction()||node.inventory().placeholder()||!(s.mass()>0)||s.solidMoments().mass()>0)continue;
            double m=0;var moles=booked.inventories().get(i).moles();for(int c=0;c<moles.length;c++)m+=moles[c]*model.molecularWeight(c);
            if(!(m>0))continue;
            at[i]=n++;guide[i]=s.enthalpy()/s.mass();held[i]=m;
        }
        if(n==0)return states;
        double[][] a=new double[n][n];double[] r=new double[n];
        for(int i=0;i<nodes;i++)if(at[i]>=0){a[at[i]][at[i]]+=held[i];r[at[i]]=booked.inventories().get(i).internalEnergy()-held[i]*guide[i];}
        for(int e=0;e<flows.length;e++) {
            if(flows[e]==0)continue;var pipe=graph.pipes().get(e);int donor=flows[e]>0?pipe.first():pipe.second(),receiver=flows[e]>0?pipe.second():pipe.first();double moved=dt*Math.abs(flows[e]);
            if(at[donor]<0)continue;a[at[donor]][at[donor]]+=moved;
            // Across a heat side the receiver takes what the heat law gives it (a cooler set to an outlet temperature gives the same whatever arrives): no shift is carried over, the next booking reads the law again.
            if(at[receiver]>=0&&(draws==null||draws[e]==null)&&pipe.filter()==null&&pipe.heat()==null)a[at[receiver]][at[donor]]-=moved;
        }
        double[] d=linear(a,r);if(d==null)return states;
        var p=last;
        for(int i=0;i<nodes;i++) {
            if(at[i]<0)continue;var old=states.get(i);double h=guide[i]+d[at[i]];guideShift=Math.max(guideShift,Math.abs(d[at[i]]));
            try{var next=atEnthalpy(model,old,p!=null&&p.pressures[i]>FLOOR_SHOWN?p.pressures[i]:old.pressure(),h,checkpoint);if(next!=null)states.set(i,next);}
            catch(RuntimeException refused){restateKept++;}
        }
        guides++;return states;
    }
    static int guides;static double guideShift;static final double FLOOR_SHOWN=100;
    /** {@code old}'s fluid at {@code pressure} and specific enthalpy {@code h}: the PH flash, or where it gives no answer the temperature that gives the enthalpy, by halving. */
    private static FluidThermodynamics.State atEnthalpy(FluidThermodynamics model,FluidThermodynamics.State old,double pressure,double h,Runnable checkpoint) {
        double fluid=old.mass()-old.solidMoments().mass();if(!(fluid>0))return null;
        double[] y=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(old);for(int c=0;c<y.length;c++)y[c]/=fluid;
        var answer=model.equilibriumPH(old.temperature(),pressure,h,y,checkpoint);
        if(answer==null||!FluidThermodynamics.holdsFluid(answer)) {
            double lower=Math.max(old.temperature()-60,com.wormzjl.icheme.science.thermo.NumericalBox.MINIMUM_TEMPERATURE),upper=Math.min(old.temperature()+60,com.wormzjl.icheme.science.thermo.NumericalBox.MAXIMUM_TEMPERATURE);
            for(int k=0;k<60&&upper-lower>1e-9;k++){double t=.5*(lower+upper);var point=model.flashTP(t,pressure,y.clone(),checkpoint);if(point.enthalpy()/point.mass()<h)lower=t;else upper=t;}
            var below=model.flashTP(lower,pressure,y.clone(),checkpoint);var above=model.flashTP(upper,pressure,y.clone(),checkpoint);
            answer=Math.abs(below.enthalpy()/below.mass()-h)<=Math.abs(above.enthalpy()/above.mass()-h)?below:above;restateHalved++;
        }
        return model.folded(answer,true).withSolids(old.solids());
    }
    /** The booked fittings shown at the model's pressures and at the enthalpy the booking gave them (PH); one the flash does not answer, or one with solids, stays as booked. */
    static ConservativeTransport.Projection restated(FluidThermodynamics model,PassiveNetwork graph,ConservativeTransport.Projection booked,Runnable checkpoint) {
        var p=last;if(p==null||!RESTATE)return booked;
        var states=new ArrayList<>(booked.states());boolean any=false;
        for(int i=0;i<states.size();i++) {
            var node=graph.reservoirs().get(i);if(!node.junction()||Double.isNaN(p.pressures[i])||node.inventory().placeholder())continue;
            var old=states.get(i);double fluid=old.mass()-old.solidMoments().mass();
            if(!(fluid>0)||old.solidMoments().mass()>0){restateKept++;continue;}
            var inventory=booked.inventories().get(i);double held=0;var moles=inventory.moles();for(int c=0;c<moles.length;c++)held+=moles[c]*model.molecularWeight(c);
            if(!(held>0)){restateKept++;continue;}
            double h=inventory.internalEnergy()/held;
            // How far the fitting's record and its start state stand apart, as a check of the basis: both are enthalpy per kilogram.
            var before=node.inventory();double was=0;var m0=before.moles();for(int c=0;c<m0.length;c++)was+=m0[c]*model.molecularWeight(c);
            var s0=node.state();if(was>0&&s0.mass()>0)basisGap=Math.max(basisGap,Math.abs(before.internalEnergy()/was-s0.enthalpy()/s0.mass())/Math.max(1,Math.abs(s0.enthalpy()/s0.mass())));
            try {
                var next=atEnthalpy(model,old,p.pressures[i]>FLOOR_SHOWN?p.pressures[i]:old.pressure(),h,checkpoint);
                if(next==null){restateKept++;continue;}
                states.set(i,next);any=true;restated++;
            } catch(RuntimeException refused){restateKept++;if(TRACE)System.out.println("SUR restate refused at node "+node.id()+": "+refused);}
        }
        return any?new ConservativeTransport.Projection(booked.inventories(),states,booked.boundaries(),booked.externalMoles(),booked.externalEnergy(),booked.pumpWork(),booked.filters(),booked.held(),booked.melted()):booked;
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
        return String.format(Locale.ROOT,"SURROGATE predictions=%d unsolved=%d refused=%d compared=%d flowValves=%d agree=%d pressureValves=%d agree=%d flowDifference=%.4g bigMisses=%d of %d applied=%d unknowns=%d newtonIterations=%d lossCalls=%d ms=%d sweeps="+sweeps+" floors="+floors+" handed="+handed+" fallbacks="+fallbacks+" fallbackRefused="+fallbackRefused+" drawSweeps="+ConservativeTransport.implicitSweeps+" guides="+guides+" guideShift="+String.format(Locale.ROOT,"%.3g",guideShift)+" restated="+restated+" halved="+restateHalved+" kept="+restateKept+" imbalance="+String.format(Locale.ROOT,"%.3g",worstImbalance)+" basisGap="+String.format(Locale.ROOT,"%.3g",basisGap)+" why="+fallbackWhy+" disagreements=%s",
                predictions,unsolved,refused,compared,flowValves,flowValvesAgree,pressureValves,pressureValvesAgree,flowWeight==0?0:flowDifference/flowWeight,bigMisses,bigEdges,applied,unknowns,iterations,lossCalls,nanos/1_000_000,pairs);
    }
}
