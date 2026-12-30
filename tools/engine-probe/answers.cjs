// answers.cjs: writes a copy of PassiveStepSolver into tmp/engine-probe/answers/ in which every answer to a failed pass prints a line where it is given
// ("ANSWER <name>"), a failed pass "ANSWER failedPass", the second start of a solve "ANSWER secondStart[Solved]", the model's step "ANSWER model[Stood|Refused]".
// -Dout=<name>,<name> leaves those answers out. Nothing under src/ is changed. Used by answers.sh.
const fs=require('fs');const F='src/main/java/com/wormzjl/icheme/science/fluid/network/PassiveStepSolver.java';
let s=fs.readFileSync(F,'utf8').replace(/\r\n/g,'\n');
const sub=(a,b,n=1)=>{const k=s.split(a).length-1;if(k!==n)throw new Error(`${k} times, not ${n}: ${a.slice(0,100)}`);s=s.split(a).join(b);};
sub('    Result solveExact(',`    private static final Set<String> OUT=Set.of(System.getProperty("out","none").split(","));
    private static boolean out(String name){return OUT.contains(name);}
    private static <T> T given(String name,T answer){if(answer!=null)System.out.println("ANSWER "+name);return answer;}
    private static boolean given(String name,boolean answer){if(answer)System.out.println("ANSWER "+name);return answer;}
    Result solveExact(`);
// The second start of a solve.
sub('            if(acceptedEndpointModes!=null&&!rateOnly&&!stepTooLong&&Double.isInfinite(shutFailed)){shutFailed=dt;throw failed;}\n','            if(out("secondStart"))throw failed;\n            if(acceptedEndpointModes!=null&&!rateOnly&&!stepTooLong&&Double.isInfinite(shutFailed)){shutFailed=dt;throw failed;}\n');
sub('            carry=CarriedPoint.none();keepOpen=kept;balanceFor=null;valvesShut=true;\n            try{return solvePasses(inputGraph,dt,checkpoint,rateOnly,null);}','            carry=CarriedPoint.none();keepOpen=kept;balanceFor=null;valvesShut=true;given("secondStart",true);\n            try{var second=solvePasses(inputGraph,dt,checkpoint,rateOnly,null);given("secondStartSolved",true);return second;}');
// The answers, in the order the pass loop asks them.
sub('                tally.failed();\n                if(beforeStrike!=null){','                tally.failed();given("failedPass",true);\n                if(!out("unstruck")&&given("unstruck",beforeStrike!=null)){');
sub('if(!rateOnly&&!filledOnFailure) {\n                    filledOnFailure=true;var filled=seeding.startedPumps(','if(!rateOnly&&!filledOnFailure&&!out("startedPumps")) {\n                    filledOnFailure=true;var filled=seeding.startedPumps(');
sub('                        seeds=filled.states();passStart=new PassStart(null,false,filled.flashRestated());filledLine=true;continue;','                        given("startedPumps",true);seeds=filled.states();passStart=new PassStart(null,false,filled.flashRestated());filledLine=true;continue;');
sub('if(DeviceModes.shutReversed(graph,modes,boundaryClosed,trialFlows,shutOnFailure))','if(!out("shutReversed")&&given("shutReversed",DeviceModes.shutReversed(graph,modes,boundaryClosed,trialFlows,shutOnFailure)))');
sub('if(devices.openForLevel(equations,failure.lastVariables(),modes,boundaryClosed,startClosed))','if(!out("openForLevel")&&given("openForLevel",devices.openForLevel(equations,failure.lastVariables(),modes,boundaryClosed,startClosed)))');
sub('if(DeviceModes.liftForLevel(graph,()->equations.states(failure.lastVariables()),modes,boundaryClosed,startClosed,liftedOnFailure))continue;','if(!out("liftForLevel")&&given("liftForLevel",DeviceModes.liftForLevel(graph,()->equations.states(failure.lastVariables()),modes,boundaryClosed,startClosed,liftedOnFailure)))continue;');
sub('if(devices.cavitates(equations,failure.lastVariables(),modes,boundaryClosed,tolerance,offLimit))continue;','if(!out("cavitates")&&given("cavitates",devices.cavitates(equations,failure.lastVariables(),modes,boundaryClosed,tolerance,offLimit)))continue;');
sub('var flashed=phaseSet.flashes(equations,failure.lastVariables(),seeds,flashedNodes,checkpoint);','var flashed=out("flashes")?null:given("flashes",phaseSet.flashes(equations,failure.lastVariables(),seeds,flashedNodes,checkpoint));');
sub('var drained=equations.runsDry(failure.lastVariables(),emptying);','var drained=out("runsDry")?null:given("runsDry",equations.runsDry(failure.lastVariables(),emptying));');
sub('if(DeviceModes.openStarved(original,modes,emptying))','if(!out("openStarved")&&given("openStarved",DeviceModes.openStarved(original,modes,emptying)))');
sub('                    if(refuted!=0){','                    if(!out("refuted")&&given("refuted",refuted!=0)){');
sub('var changedSeeds=phaseSet.foldedIterate(graph,seeds,iterate);','var changedSeeds=out("foldedIterate")?null:phaseSet.foldedIterate(graph,seeds,iterate);boolean folded=changedSeeds!=null;');
sub('if(changedSeeds!=null&&devices.openPumping(graph,modes,boundaryClosed,openedOnFailure,iterate))','if(changedSeeds!=null&&!out("openPumping")&&given("openPumping",devices.openPumping(graph,modes,boundaryClosed,openedOnFailure,iterate)))');
sub('if(changedSeeds==null)changedSeeds=equations.drainedSeeds(checkpoint);','if(folded)given("foldedIterate",true);\n                if(changedSeeds==null&&!out("drainedSeeds"))changedSeeds=given("drainedSeeds",equations.drainedSeeds(checkpoint));');
sub('var carried=lines.throttle(equations,modes,boundaryClosed,seeds,iterate,trialFlows,checkpoint);','var carried=out("throttle")?null:given("throttle",lines.throttle(equations,modes,boundaryClosed,seeds,iterate,trialFlows,checkpoint));');
sub('var bubbled=seeding.bubbleFlashes(equations.graph,equations.modes,equations.boundaryClosed,seeds,iterate,flashedNodes,checkpoint);','var bubbled=out("bubbleFlashes")?null:given("bubbleFlashes",seeding.bubbleFlashes(equations.graph,equations.modes,equations.boundaryClosed,seeds,iterate,flashedNodes,checkpoint));');
sub('if(changedSeeds==null){changedSeeds=phaseSet.stalled(equations,failure.lastVariables(),seeds,unstalled,checkpoint);','if(changedSeeds==null&&!out("stalled")){changedSeeds=given("stalled",phaseSet.stalled(equations,failure.lastVariables(),seeds,unstalled,checkpoint));');
sub('if(changedSeeds==null&&devices.openPumping(graph,modes,boundaryClosed,openedOnFailure,iterate))','if(changedSeeds==null&&!out("openPumping")&&given("openPumping",devices.openPumping(graph,modes,boundaryClosed,openedOnFailure,iterate)))');
sub('if(changedSeeds==null&&DeviceModes.openFailedRegulators(original,modes,openedOnFailure,failuresAllowed==SHORT_FAILURES))','if(changedSeeds==null&&!out("openFailedRegulators")&&given("openFailedRegulators",DeviceModes.openFailedRegulators(original,modes,openedOnFailure,failuresAllowed==SHORT_FAILURES)))');
// The step on the model.
sub('        onModel=true;\n','        given("model",true);onModel=true;\n');
sub('SolverDiagnostics.count(SolverDiagnostics.modelSteps);return step;}','SolverDiagnostics.count(SolverDiagnostics.modelSteps);given("modelStood",true);return step;}');
sub('{SolverDiagnostics.count(SolverDiagnostics.modelStepsRefused);stand(left);throw failed;}','{given("modelRefused",true);SolverDiagnostics.count(SolverDiagnostics.modelStepsRefused);stand(left);throw failed;}');
fs.mkdirSync('tmp/engine-probe/answers/src',{recursive:true});fs.writeFileSync('tmp/engine-probe/answers/src/PassiveStepSolver.java',s);
