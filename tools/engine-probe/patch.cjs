// patch.cjs: a scratch copy of PassiveStepSolver with the surrogate's two hooks (bytes kept, CRLF or LF as found)
const fs=require('fs');const from='src/main/java/com/wormzjl/icheme/science/fluid/network/PassiveStepSolver.java',to='tmp/engine-probe/patch/com/wormzjl/icheme/science/fluid/network/PassiveStepSolver.java';
let s=fs.readFileSync(from,'utf8');const nl=s.includes('\r\n')?'\r\n':'\n';
function before(mark,line){const i=s.indexOf(mark);if(i<0||s.indexOf(mark,i+1)>=0)throw new Error('mark not unique: '+mark);const start=s.lastIndexOf(nl,i)+nl.length;s=s.slice(0,start)+line+nl+s.slice(start);}
before('// A mover the previous point left on its suction limit opens there where this step','        if(!rateOnly)Surrogate.before(this,model,graph,modes,dt,carry.flows());');
before('// The retained last solve keeps its equations and point, not their per-node decode caches','            if(!rateOnly)Surrogate.after(graph,flows,acceptedModes,dt);');
// The step of last resort (-Dsur.fallback): the entry takes the model's step where the exact one fails, or always; the pass books the model's point.
function swap(a,b){if(s.split(a).length!==2)throw new Error('not unique: '+a);s=s.replace(a,b);}
swap('    private Result solve(PassiveNetwork inputGraph,double dt,Runnable checkpoint,boolean rateOnly,List<FlowControl.Mode> acceptedEndpointModes) {',
['    private Result solve(PassiveNetwork inputGraph,double dt,Runnable checkpoint,boolean rateOnly,List<FlowControl.Mode> acceptedEndpointModes) {',
'        if(rateOnly||Surrogate.FALLBACK==0)return solveExact(inputGraph,dt,checkpoint,rateOnly,acceptedEndpointModes);',
'        var entry=carry;',
'        // -Dsur.failEvery=N: every N-th step is treated as failed, to try the fallback where the exact step would have passed.',
'        if(Surrogate.FALLBACK==1&&!(Surrogate.FAIL_EVERY>0&&++Surrogate.stepCount%Surrogate.FAIL_EVERY==0)) {',
'            try{return solveExact(inputGraph,dt,checkpoint,rateOnly,acceptedEndpointModes);}',
'            catch(SparseNewton.Nonconvergence failed) {',
'                carry=entry;',
'                try{return fallbackStep(inputGraph,dt,checkpoint,acceptedEndpointModes);}',
'                catch(RuntimeException none){carry=entry;Surrogate.fallbackFailed(none);throw failed;}',
'            }',
'        }',
'        try{return fallbackStep(inputGraph,dt,checkpoint,acceptedEndpointModes);}',
'        catch(RuntimeException none){carry=entry;Surrogate.fallbackFailed(none);return solveExact(inputGraph,dt,checkpoint,rateOnly,acceptedEndpointModes);}',
'    }',
'    private Result fallbackStep(PassiveNetwork inputGraph,double dt,Runnable checkpoint,List<FlowControl.Mode> acceptedEndpointModes) {',
'        Surrogate.fallbackNow=true;',
'        try{return solvePasses(inputGraph,dt,checkpoint,false,acceptedEndpointModes);}',
'        finally{Surrogate.fallbackNow=false;movedDonors.clear();}',
'    }',
'    private Result solveExact(PassiveNetwork inputGraph,double dt,Runnable checkpoint,boolean rateOnly,List<FlowControl.Mode> acceptedEndpointModes) {'].join(nl));
before('var origin=new PassOrigin(carry,seeds,balanceLawFlows,passStart);','            if(Surrogate.fallbackNow&&!rateOnly)Surrogate.modes(modes,boundaryClosed);');
{const mark2='var equations=new StepEquations(this,model,graph,dt,modes,boundaryClosed,seeds,reachable,supports,pipeIdentities,checkpoint,passStart);passStart=PassStart.NONE;';
 const i=s.indexOf(mark2);if(i<0||s.indexOf(mark2,i+1)>=0)throw new Error('equations mark');const end=s.indexOf(nl,i)+nl.length;
 const block=[
'            if(Surrogate.fallbackNow&&!rateOnly) {',
'                // The model\'s point in place of a Newton: its law flows and heads on this pass\'s start states, read and booked as a converged point is.',
'                double[] xf=Surrogate.point(equations,modes,boundaryClosed);if(xf==null)throw new SparseNewton.Nonconvergence("The pressure and flow model has no answer for this step");',
'                equations.residual(xf);var statesF=equations.states(xf);double[] flowsF=new double[graph.pipes().size()],headsF=new double[flowsF.length];',
'                double[] lawF=Arrays.copyOfRange(xf,equations.edgeOffset,equations.edgeOffset+flowsF.length);',
'                for(int i=0;i<flowsF.length;i++){flowsF[i]=equations.flow(i,xf[equations.edgeOffset+i],equations.cachedTransport);headsF[i]=equations.controlOffsets[i]<0?0:xf[equations.controlOffsets[i]]*1e5;',
'                    if(boundaryClosed[i]||modes.get(i)==FlowControl.Mode.CLOSED){flowsF[i]=0;lawF[i]=0;}}',
'                flowsF=Surrogate.balanced(graph,flowsF);',
'                // The booking reads each drawn stream on a guide state, which a converged point gives it as the step\'s end. Here the guide is the start, so every',
'                // drawn stream is booked on its donor\'s end fractions (ConservativeTransport.implicitDraws); the guide is then refreshed with what was booked.',
'                var guideF=statesF;double[][] drawsF=null;ConservativeTransport.Projection bookedF=null;',
'                for(int round=0;round<=Surrogate.ROUNDS;round++) {',
'                    drawsF=equations.draws(flowsF,guideF);ConservativeTransport.implicitDraws=Surrogate.IMPLICIT;',
'                    try{bookedF=ConservativeTransport.reconstruct(graph,guideF,flowsF,headsF,dt,model,checkpoint,transport,rateOnly,drawsF,equations.supports,emptyings,equations.releases,equations::bookedHeat,equations::moverPower);}',
'                    finally{ConservativeTransport.implicitDraws=false;}',
'                    if(round<Surrogate.ROUNDS)guideF=Surrogate.implicitGuide(model,graph,bookedF,flowsF,drawsF,dt,checkpoint);',
'                }',
'                bookedF=Surrogate.restated(model,graph,bookedF,checkpoint);',
'                if(!takes.empty())bookedF=takes.merged(bookedF);',
'                observations.checkConservation(takes.empty()?original:takes.beforeTake(original),bookedF);',
'                carry=new CarriedPoint(pipeIdentities,nodeIds,inputStates,bookedF.states(),rateOnly,flowsF.clone(),lawF,headsF.clone(),List.copyOf(modes),taken);',
'                acceptedPipes=pipeIdentities;acceptedNodeIds=nodeIds;lastSolve=null;',
'                var modesF=new ArrayList<>(modes);',
'                for(int edge=0;edge<flowsF.length;edge++)if(boundaryClosed[edge]&&graph.pipes().get(edge).control() instanceof FlowControl.Passive)modesF.set(edge,FlowControl.Mode.CLOSED);',
'                var endF=bookedF.states();List<FluidThermodynamics.State> shownF=null;',
'                for(int i=0;i<endF.size();i++) {',
'                    var node=original.reservoirs().get(i);var end=bookedF.inventories().get(i);',
'                    boolean dry=node.kind()==PassiveNetwork.NodeKind.RESERVOIR&&!end.equals(node.inventory())&&new PassiveNetwork.Reservoir(node.id(),node.elevation(),endF.get(i),node.kind(),end).empty();',
'                    if(!dry)continue;',
'                    if(shownF==null)shownF=new ArrayList<>(endF);',
'                    shownF.set(i,end.ambient()==PhaseLayout.AMBIENT_PRESSURE?ambient():NetworkReduction.ambient(model,end.ambient()));',
'                }',
'                if(shownF!=null)endF=shownF;',
'                Surrogate.fallbacks++;',
'                return new Result(endF,flowsF,dt,new SparseNewton.Result(xf,0,0,1,0,0),modesF,headsF,bookedF.pumpWork(),bookedF.externalMoles(),bookedF.externalEnergy(),bookedF.inventories(),bookedF.boundaries(),PipeTransfer.sample(model,graph,bookedF.states(),flowsF,dt,drawsF),bookedF.filters(),observations.observe(equations,statesF,flowsF,lawF,headsF,modesF,checkpoint),TowerExchange.readings(original,statesF,flowsF,drawsF,model));',
'            }'].join(nl)+nl;
 s=s.slice(0,end)+block+s.slice(end);}
fs.writeFileSync(to,s);console.log('patched',nl==='\r\n'?'CRLF':'LF');
// The start point takes the model's flows and regulating heads on a step's first pass (-Dsur.flows)
{const from2='src/main/java/com/wormzjl/icheme/science/fluid/network/StartSeeds.java',to2='tmp/engine-probe/patch/com/wormzjl/icheme/science/fluid/network/StartSeeds.java';
let t=fs.readFileSync(from2,'utf8');const a='flows[i]=boundaryAllowed(graph,pipe,solver.carry.lawFlows()[i])?solver.carry.lawFlows()[i]:0;heads[i]=solver.carry.heads()[i]/1e5;headSet[i]=true;';
if(t.split(a).length!==2)throw new Error('start point line not unique');
t=t.replace(a,'{double handed=Surrogate.startFlow(i,solver.carry.lawFlows()[i]);flows[i]=boundaryAllowed(graph,pipe,handed)?handed:0;heads[i]=Surrogate.startHead(i,solver.carry.heads()[i])/1e5;headSet[i]=true;}');
fs.writeFileSync(to2,t);console.log('patched StartSeeds');}
// The booking, with one print where it refuses a node whose fractions do not sum to one (-Dsur.debug); nothing else differs.
{const from3='src/main/java/com/wormzjl/icheme/science/fluid/network/ConservativeTransport.java',to3='tmp/engine-probe/patch/com/wormzjl/icheme/science/fluid/network/ConservativeTransport.java';
let t=fs.readFileSync(from3,'utf8');const a='if(Math.abs(total-1)>CLOSES)throw new SparseNewton.Nonconvergence("Junction mass continuity does not close");';
if(t.split(a).length!==2)throw new Error('continuity line not unique');
t=t.replace('    private static final double CLOSES=1e-8;','    private static final double CLOSES=1e-8;\n    static double continuity=CLOSES;\n    /** Probe: every phase stream out of a solved node is booked at the candidate\'s partition times the donor\'s own end fraction (the booking of a component that came out negative, for all of them), its fractions scaled to sum to what the stream drew. */\n    static boolean implicitDraws;static long implicitSweeps;static double lastOff;static int lastSweep;');if(!t.includes('static double continuity=CLOSES;'))throw new Error('CLOSES line');
{const sw=(x,y)=>{if(t.split(x).length!==2)throw new Error('booking: not unique: '+x.slice(0,60));t=t.replace(x,y);};
 const neg='boolean negative=false;for(int node=0;node<nodes;node++)if(index[node]>=0&&solved[c][index[node]]<0){negative=true;break;}';
 const at=t.indexOf(neg);if(at<0)throw new Error('negative line');const head=t.lastIndexOf('for(int c=0;c<components;c++) {',at);if(head<0||at-head>80)throw new Error('component loop head');
 t=t.slice(0,head)+'boolean implicitNow=implicitDraws;double[][] drawn0=null,loss0=null;double[] took=new double[nodes];if(implicitNow&&contacts!=null){for(int n=0;n<nodes;n++)if(contacts[n]!=null)took[n]=contacts[n].mass(molecularWeight);loss0=new double[nodes][];for(int n=0;n<nodes;n++)if(contacts[n]!=null){loss0[n]=new double[components];for(int c=0;c<components;c++)loss0[n][c]=contacts[n].loss(c);}}double[] zed=new double[flows.length];Arrays.fill(zed,1);if(implicitNow){drawn0=new double[flows.length][];for(int e=0;e<flows.length;e++)if(drawn[e]!=null)drawn0[e]=drawn[e].clone();}\n        for(int sweep=0;sweep<(implicitNow?60:1);sweep++) {\n        '+t.slice(head);
 sw(neg,'boolean negative=implicitNow;for(int node=0;node<nodes&&!negative;node++)if(index[node]>=0&&solved[c][index[node]]<0){negative=true;break;}');
 sw('b[index[n]]+=dt*(contacts[n].loss(c)+contacts[n].given()[c])*molecularWeight[c];','b[index[n]]+=dt*((loss0!=null?loss0[n][c]:contacts[n].loss(c))+contacts[n].given()[c])*molecularWeight[c];');
 sw('ratio[edge]=share>0?drawn[edge][c]/share:0;','double stream=drawn0!=null?drawn0[edge][c]:drawn[edge][c];ratio[edge]=share>0?stream/share/zed[edge]:0;');
 sw('b[index[donor]]+=weight*drawn[edge][c];if(index[receiver]>=0)b[index[receiver]]-=weight*drawn[edge][c];','b[index[donor]]+=weight*stream;if(index[receiver]>=0)b[index[receiver]]-=weight*stream;');
 sw('        double[][] moles=new double[nodes][];var states=new ArrayList<FluidThermodynamics.State>();',
    '            if(!implicitNow)break;\n            double off=0;\n            for(int edge=0;edge<flows.length;edge++) {\n                if(drawn[edge]==null||flows[edge]==0)continue;var pipe=graph.pipes().get(edge);if(index[flows[edge]>=0?pipe.first():pipe.second()]<0)continue;\n                double sum=0,asked=0;for(int c=0;c<components;c++){sum+=drawn[edge][c];asked+=drawn0[edge][c];}\n                if(!(sum>0)||!(asked>0))continue;zed[edge]*=sum/asked;off=Math.max(off,Math.abs(sum/asked-1));\n            }\n            if(loss0!=null)for(int n=0;n<nodes;n++)if(contacts[n]!=null&&index[n]>=0){double now=contacts[n].mass(molecularWeight),moved=dt*(took[n]-now);if(moved!=0){endMass[n]+=moved;add(columns,index[n],index[n],moved);off=Math.max(off,Math.abs(moved)/Math.max(endMass[n],1e-300));took[n]=now;}}\n            implicitSweeps++;lastOff=off;lastSweep=sweep;if(off<1e-14)break;\n        }\n        double[][] moles=new double[nodes][];var states=new ArrayList<FluidThermodynamics.State>();');}
t=t.replace(a,'if(Math.abs(total-1)>continuity){if(Boolean.getBoolean("sur.debug")){double was=reservoir.inventory().solids().massKg();for(int c=0;c<components;c++)was+=old[node][c]*molecularWeight[c];System.out.println("SUR continuity node "+reservoir.id()+" index "+node+" fitting "+reservoir.junction()+" total-1 "+(total-1)+" in "+incoming[node]+" out "+outgoing[node]+" held "+was+" endMass "+endMass[node]+" aside "+aside[node]+" open "+reservoir.inventory().open()+" tower "+(reservoir.inventory().tower()!=null)+" releases "+(releases!=null&&releases[node]!=null)+" implicit "+implicitNow+" asked "+implicitDraws+" contacts "+(contacts!=null)+" sweeps "+lastSweep+" off "+lastOff+" emptying "+(emptying!=null&&emptying[node]!=null));int dn=0;for(int e=0;e<flows.length;e++){if(flows[e]==0)continue;var pp=graph.pipes().get(e);int dd=flows[e]>=0?pp.first():pp.second(),rr=flows[e]>=0?pp.second():pp.first();if(dd==node||rr==node){double sm=0;if(drawn[e]!=null)for(int c=0;c<components;c++)sm+=drawn[e][c];System.out.println("SUR   pipe "+e+(dd==node?" out ":" in ")+flows[e]+" drawn "+(drawn[e]!=null)+" sum "+sm+" other solved "+(index[dd==node?rr:dd]>=0)+" filter "+(pp.filter()!=null));}}}throw new SparseNewton.Nonconvergence("Junction mass continuity does not close");}');
fs.writeFileSync(to3,t);console.log('patched ConservativeTransport');}
