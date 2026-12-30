// patch.cjs: a scratch copy of PassiveStepSolver with the surrogate's two hooks (bytes kept, CRLF or LF as found)
const fs=require('fs');const from='src/main/java/com/wormzjl/icheme/science/fluid/network/PassiveStepSolver.java',to='tmp/engine-probe/patch/com/wormzjl/icheme/science/fluid/network/PassiveStepSolver.java';
let s=fs.readFileSync(from,'utf8');const nl=s.includes('\r\n')?'\r\n':'\n';
function before(mark,line){const i=s.indexOf(mark);if(i<0||s.indexOf(mark,i+1)>=0)throw new Error('mark not unique: '+mark);const start=s.lastIndexOf(nl,i)+nl.length;s=s.slice(0,start)+line+nl+s.slice(start);}
before('// A mover the previous point left on its suction limit opens there where this step','        if(!rateOnly){Surrogate.before(this,model,graph,modes,dt,carry.flows());Surrogate.entered=List.copyOf(modes);}');
before('// The retained last solve keeps its equations and point, not their per-node decode caches','            if(!rateOnly){Surrogate.after(graph,flows,acceptedModes,dt);Surrogate.check(model,graph,equations,projection,states,flows,heads,emptyings,dt,checkpoint);}');
// The step of last resort (-Dsur.fallback): the entry takes the model's step where the exact one fails, or always; the pass books the model's point.
function swap(a,b){if(s.split(a).length!==2)throw new Error('not unique: '+a);s=s.replace(a,b);}
swap('    private Result solve(PassiveNetwork inputGraph,double dt,Runnable checkpoint,boolean rateOnly,List<FlowControl.Mode> acceptedEndpointModes) {',
['    private Result solve(PassiveNetwork inputGraph,double dt,Runnable checkpoint,boolean rateOnly,List<FlowControl.Mode> acceptedEndpointModes) {',
'        if(rateOnly||Surrogate.FALLBACK==0)return solveExact(inputGraph,dt,checkpoint,rateOnly,acceptedEndpointModes);',
'        // What a solve takes up at its start and must find again after a try that is refused: the point, the lines just reopened, the first fill, the take.',
'        var entry=carry;var keptF=keepOpen;boolean fillsF=fillsFirst;var takeF=beforeTake;',
'        // -Dsur.failEvery=N: every N-th step is treated as failed, to try the fallback where the exact step would have passed.',
'        if(Surrogate.FALLBACK==1&&!(Surrogate.FAIL_EVERY>0&&++Surrogate.stepCount%Surrogate.FAIL_EVERY==0)) {',
'            try{return solveExact(inputGraph,dt,checkpoint,rateOnly,acceptedEndpointModes);}',
'            catch(SparseNewton.Nonconvergence failed) {',
'                carry=entry;keepOpen=keptF;fillsFirst=fillsF;beforeTake=takeF;',
'                try{return fallbackStep(inputGraph,dt,checkpoint,acceptedEndpointModes);}',
'                catch(RuntimeException none){carry=entry;Surrogate.fallbackFailed(none);throw failed;}',
'            }',
'        }',
'        try{return Surrogate.told("model",inputGraph,fallbackStep(inputGraph,dt,checkpoint,acceptedEndpointModes),dt);}',
'        catch(RuntimeException none){carry=entry;keepOpen=keptF;fillsFirst=fillsF;beforeTake=takeF;balanceFor=null;Surrogate.fallbackFailed(none);return Surrogate.told("exact",inputGraph,solveExact(inputGraph,dt,checkpoint,rateOnly,acceptedEndpointModes),dt);}',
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
'            // -Dsur.secant: the round solves the model again on the vessels\' booked response; its valve states may ask for new equations.',
'            StepEquations askedF=equations;int donorsF=0;List<FluidThermodynamics.State> guideF=null;if(Surrogate.fallbackNow&&!rateOnly)for(int roundF=0;;roundF++) {',
'                if(roundF==0&&Surrogate.FLUID>0) {',
'                    // The pass has shut what cannot run (a mover with a sealed side) and given the empty lines what reaches them: the model is stated on that.',
'                    Surrogate.before(this,model,graph,Surrogate.asEntered(modes),dt,carry.flows());var stoodF=List.copyOf(modes);Surrogate.modes(modes,boundaryClosed);',
'                    if(!stoodF.equals(modes))askedF=new StepEquations(this,model,graph,dt,modes,boundaryClosed,seeds,reachable,supports,pipeIdentities,checkpoint,PassStart.NONE);',
'                }',
'                final StepEquations equationsF=askedF;',
'                // The model\'s point in place of a Newton: its law flows and heads on this pass\'s start states, read and booked as a converged point is.',
'                double[] xf=Surrogate.point(equationsF,modes,boundaryClosed);if(xf==null)throw new SparseNewton.Nonconvergence("The pressure and flow model has no answer for this step");',
'                equationsF.residual(xf);var statesF=equationsF.states(xf);double[] flowsF=new double[graph.pipes().size()],headsF=new double[flowsF.length];',
'                double[] lawF=Arrays.copyOfRange(xf,equationsF.edgeOffset,equationsF.edgeOffset+flowsF.length);',
'                for(int i=0;i<flowsF.length;i++){flowsF[i]=equationsF.flow(i,xf[equationsF.edgeOffset+i],equationsF.cachedTransport);headsF[i]=equationsF.controlOffsets[i]<0?0:xf[equationsF.controlOffsets[i]]*1e5;',
'                    if(boundaryClosed[i]||modes.get(i)==FlowControl.Mode.CLOSED){flowsF[i]=0;lawF[i]=0;}}',
'                if(Surrogate.FLUID>0)flowsF=Surrogate.toldFlows();',
'                flowsF=Surrogate.balanced(graph,flowsF);',
'                final var movedF=flowsF;',
'                var bookingF=ConservativeTransport.bookFromStart(graph,guideF!=null&&Surrogate.WARM?guideF:statesF,flowsF,headsF,dt,model,checkpoint,transport,guide->equationsF.draws(movedF,guide),equationsF.supports,emptyings,equationsF.releases,equationsF::bookedHeat,equationsF::moverPower,Surrogate.pressures(),Surrogate.SECANT>0||Surrogate.FLUID>0?Surrogate.SECANT_ROUNDS:Surrogate.ROUNDS);',
'                if(Surrogate.FLUID>0) {',
'                    guideF=bookingF.projection().states();',
'                    boolean goF=Surrogate.onEnd(bookingF.projection(),flowsF,roundF,emptyings,false),anewF=false;',
'                    // Where the rounds stand: the fittings that ended full and the heat sides whose donors changed, as at the engine\'s converged point.',
'                    if(!goF&&roundF<Surrogate.FLUID) {',
'                        var endsF=bookingF.projection().states();var fullerF=!Surrogate.FULL?null:phaseSet.full(graph,endsF,flowsF,full,settled,dt,checkpoint);',
'                        if(fullerF!=null){full=fullerF;emptyings=phaseSet.emptyings(original,emptying,full,dt);Surrogate.fullSteps++;}',
'                        if(donorsF<DONOR_SAMPLES&&resampledDonors(graph,equationsF,flowsF,endsF)){donorsF++;anewF=true;Surrogate.donorSteps++;}',
'                        if(fullerF!=null||anewF)goF=Surrogate.onEnd(bookingF.projection(),flowsF,roundF,emptyings,true);',
'                    }',
'                    if(goF) {',
'                        var stoodF=List.copyOf(modes);Surrogate.modes(modes,boundaryClosed);',
'                        if(anewF||!stoodF.equals(modes)){Surrogate.restated++;askedF=new StepEquations(this,model,graph,dt,modes,boundaryClosed,seeds,reachable,supports,pipeIdentities,checkpoint,PassStart.NONE);}',
'                        continue;',
'                    }',
'                    if(Surrogate.STRICT&&Surrogate.open!=null)throw new SparseNewton.Nonconvergence("The rounds of the pressure and flow model do not stand: "+Surrogate.open);',
'                    Surrogate.fluidHistogram[Math.min(roundF,Surrogate.FLUID)]++;if(Surrogate.TRACE)System.out.println("SUR step "+dt+" booked after round "+roundF);',
'                    if(Surrogate.SECANT_ROUNDS<Surrogate.ROUNDS)bookingF=ConservativeTransport.bookFromStart(graph,guideF,flowsF,headsF,dt,model,checkpoint,transport,guide->equationsF.draws(movedF,guide),equationsF.supports,emptyings,equationsF.releases,equationsF::bookedHeat,equationsF::moverPower,Surrogate.pressures(),Surrogate.ROUNDS);',
'                }',
'                if(Surrogate.SECANT>0) {',
'                    if(Surrogate.corrected(bookingF.projection().states(),roundF)) {',
'                        var stoodF=List.copyOf(modes);Surrogate.modes(modes,boundaryClosed);',
'                        if(!stoodF.equals(modes)){Surrogate.restated++;askedF=new StepEquations(this,model,graph,dt,modes,boundaryClosed,seeds,reachable,supports,pipeIdentities,checkpoint,PassStart.NONE);}',
'                        continue;',
'                    }',
'                    Surrogate.secantHistogram[Math.min(roundF,Surrogate.SECANT)]++;',
'                    if(Surrogate.SECANT_ROUNDS<Surrogate.ROUNDS)bookingF=ConservativeTransport.bookFromStart(graph,statesF,flowsF,headsF,dt,model,checkpoint,transport,guide->equationsF.draws(movedF,guide),equationsF.supports,emptyings,equationsF.releases,equationsF::bookedHeat,equationsF::moverPower,Surrogate.pressures(),Surrogate.ROUNDS);',
'                }',
'                if(Surrogate.REFUSE)throw new SparseNewton.Nonconvergence("refused for the check");',
'                var bookedF=bookingF.projection();var drawsF=bookingF.draws();',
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
'                return new Result(endF,flowsF,dt,new SparseNewton.Result(xf,0,0,1,0,0),modesF,headsF,bookedF.pumpWork(),bookedF.externalMoles(),bookedF.externalEnergy(),bookedF.inventories(),bookedF.boundaries(),PipeTransfer.sample(model,graph,bookedF.states(),flowsF,dt,drawsF),bookedF.filters(),observations.observe(equationsF,statesF,flowsF,lawF,headsF,modesF,checkpoint),TowerExchange.readings(original,statesF,flowsF,drawsF,model));',
'            }'].join(nl)+nl;
 s=s.slice(0,end)+block+s.slice(end);}
fs.writeFileSync(to,s);console.log('patched',nl==='\r\n'?'CRLF':'LF');
// The start point takes the model's flows and regulating heads on a step's first pass (-Dsur.flows)
{const from2='src/main/java/com/wormzjl/icheme/science/fluid/network/StartSeeds.java',to2='tmp/engine-probe/patch/com/wormzjl/icheme/science/fluid/network/StartSeeds.java';
let t=fs.readFileSync(from2,'utf8');const a='flows[i]=boundaryAllowed(graph,pipe,solver.carry.lawFlows()[i])?solver.carry.lawFlows()[i]:0;heads[i]=solver.carry.heads()[i]/1e5;headSet[i]=true;';
if(t.split(a).length!==2)throw new Error('start point line not unique');
t=t.replace(a,'{double handed=Surrogate.startFlow(i,solver.carry.lawFlows()[i]);flows[i]=boundaryAllowed(graph,pipe,handed)?handed:0;heads[i]=Surrogate.startHead(i,solver.carry.heads()[i])/1e5;headSet[i]=true;}');
fs.writeFileSync(to2,t);console.log('patched StartSeeds');}
