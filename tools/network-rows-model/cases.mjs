// node cases.mjs: eight held networks of NETWORK_FAULTS_REVIEW.md at fitting volumes of 0, 1 and 20 m of line.
import {gas,liquid,solve as step} from './model.mjs';
const H2=gas(.0033),W=liquid(1000);const A=d=>Math.PI*d*d/4;
const fit=(fluid,p,V)=>({fluid,p,V}),src=(fluid,p)=>({fluid,p,V:0,fixed:true});
const run=(name,mk)=>{for(const [lab,L] of [['no volume',0],['1 m of line',1],['20 m of line',20]]){const {N,E,dt,steps=1,show}=mk(L);let r,its=0,ok=0,sw=0;for(let s=0;s<steps;s++){r=step(N,E,dt);its+=r.it;sw+=r.extra;if(!r.ok)break;ok++;r.p.forEach((p,i)=>{if(!N[i].fixed)N[i].p=p;});}
  console.log(name.padEnd(34),lab.padEnd(13),r.ok?'solved':r.why.padEnd(6),`${ok}/${steps} steps`,`${(its/Math.max(1,ok)).toFixed(1)} it/step, ${sw} extra-storage solves`,r.ok?show(r):'');}};
const f=(x,d=3)=>x.toFixed(d);
// 1: header 156 bar import (check), spillback set 160 back to a 22 bar suction header, one compressor, user on a set
const header=(make,user,p0,open)=>L=>({dt:4,steps:15,N:[src(H2,40),fit(H2,22,L*A(.25)),fit(H2,p0,L*A(.15)),src(H2,150),src(H2,156)],
 E:[{kind:'flow',a:0,b:1,K:2,set:make,scale:1},{kind:'mover',a:1,b:2,Q:.65,ratio:9,scale:1},{kind:'flow',a:2,b:3,K:.5,set:user,scale:1},{kind:'check',a:4,b:2,K:.5,scale:1},{kind:'back',a:2,b:1,K:2,set:160,g:1,scale:1}],
 show:r=>`header ${f(r.p[2],1)} bar, suction ${f(r.p[1],1)}, user ${f(r.q[2])}, import ${f(r.q[3])}, spillback ${f(r.q[4])}`});
run('N1 header rises (+0.070 kg/s)',header(1.415,1.344,156));
run('N1 header falls (0.362 for 1.344)',header(.362,1.344,160));
run('N20 flows balance to 1e-10',header(.75450356649,.75450356640,158));
// 4: a quench asks 0.94 of a compressor that gives 0.004; rest goes through a one-way port
run('N4 starved quench',L=>({dt:4,steps:10,N:[src(H2,.5),fit(H2,152,L*A(.25)),src(H2,140),src(H2,150)],E:[{kind:'mover',a:0,b:1,Q:.1,ratio:400,scale:1},{kind:'flow',a:1,b:2,K:.5,set:.94,scale:1},{kind:'check',a:1,b:3,K:.5,scale:1}],
 show:r=>`make ${f(r.q[0],4)}, quench ${f(r.q[1],4)}, port ${f(r.q[2],4)}, header ${f(r.p[1],1)} bar`}));
// 17: one valve short of its set beside one that is not
run('N17 one valve short',L=>({dt:4,steps:3,N:[src(W,6.4),fit(W,5,L*A(.15)),src(W,1.72),fit(W,5,L*A(.05)),src(W,1)],E:[{kind:'pipe',a:0,b:1,K:3,scale:10},{kind:'flow',a:1,b:2,K:2,set:1000,scale:10},{kind:'pipe',a:0,b:3,K:30,scale:3},{kind:'flow',a:3,b:4,K:30,set:3,scale:3}],
 show:r=>`short valve ${f(r.q[1],1)} of 1000, other ${f(r.q[3])} of 3`}));
// 41: water through a volume valve (9 kg/s) into a boundary that takes 2.36
run('N41 water before a set of 2.36',L=>({dt:4,steps:5,N:[src(W,131),fit(W,20,L*A(.1)),src(W,1.2)],E:[{kind:'flow',a:0,b:1,K:20,set:9.8,scale:3},{kind:'flow',a:1,b:2,K:20,set:2.36,scale:3}],show:r=>`${f(r.q[0])} in, ${f(r.q[1])} out, between ${f(r.p[1],2)} bar`}));
// seed 156 / D58: pump against a shut check valve before a flow valve
run('C18 pump on a reversed check valve',L=>({dt:4,steps:5,N:[src(W,1.5),fit(W,1.5,L*A(.1)),fit(W,1.5,L*A(.1)),src(W,.95)],E:[{kind:'mover',a:0,b:1,Q:.01,rise:5,scale:10},{kind:'check',a:2,b:1,K:20,scale:10},{kind:'flow',a:2,b:3,K:20,set:2,scale:2}],show:r=>`before the valve ${f(r.p[1],2)} bar, behind it ${f(r.p[2],2)}, flows ${r.q.map(x=>f(x,4)).join(' ')}`}));
run('S156 sealed pocket',L=>({dt:4,steps:5,N:[src(W,.95),fit(W,1.03,L*A(.1)),fit(W,1.04,L*A(.1)),{fluid:W,p:1.04,V:5}],E:[{kind:'check',a:1,b:0,K:20,scale:2},{kind:'flow',a:1,b:2,K:20,set:2,scale:2},{kind:'pipe',a:3,b:2,K:20,scale:2}],show:r=>r.p.map(x=>f(x,3)).join(' ')+' bar, flows '+r.q.map(x=>x.toExponential(1)).join(' ')}));
// 29: three compressors in a row before a flow valve
run('N29 three compressors in a row',L=>({dt:4,steps:40,N:[src(gas(.028),21.8),fit(gas(.028),21.8,L*A(.3)),fit(gas(.028),21.8,L*A(.25)),fit(gas(.028),112,L*A(.2)),src(gas(.028),112.2)],E:[{kind:'mover',a:0,b:1,Q:.4094,ratio:3,scale:9},{kind:'mover',a:1,b:2,Q:.2263,ratio:3,scale:9},{kind:'mover',a:2,b:3,Q:.1231,ratio:3,scale:9},{kind:'flow',a:3,b:4,K:1,set:9,scale:9}],show:r=>`${f(r.q[3],2)} kg/s, ${r.p.slice(1,4).map(x=>f(x,1)).join(' / ')} bar`}));
