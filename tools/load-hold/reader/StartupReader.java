package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** SCRATCH (tmp/column-startup-world, never committed): reads the copied test world's fluid checkpoint. Prints only. */
public final class StartupReader {
    static void out(String s){System.out.println("SR "+s);}
    static String where(WorldTopologyLedger.Snapshot w,long id){var r=w.active().get(id);return r==null?"-":r.device().kind()+"@"+r.device().position().x()+","+r.device().position().y()+","+r.device().position().z();}
    static double sum(double[] a){double s=0;for(double v:a)s+=v;return s;}
    static String summary(IslandCoordinator.Snapshot s) {
        var g=s.graph();var kinds=new TreeMap<String,Integer>();var controls=new TreeMap<String,Integer>();
        for(var r:g.reservoirs())kinds.merge(String.valueOf(r.kind()),1,Integer::sum);
        for(var p:g.pipes())controls.merge(p.control().getClass().getSimpleName()+(p.heat()==null?"":"+"+p.heat().getClass().getSimpleName()),1,Integer::sum);
        return "island "+s.id()+" rev="+s.revision()+" clock="+s.clock()+" status=\""+s.status().replaceAll("(.{160}).*","$1")+"\" nodes="+g.reservoirs().size()+" "+kinds+" pipes="+g.pipes().size()+" "+controls
                +" lastResult="+s.lastResult().isPresent()+" certificate="+s.certificate().isPresent();
    }

    public static void main(String[] args) throws Exception {
        var folder=Path.of(args[0]);
        var time=SimulationTime.of(4);
        var model=FluidThermodynamics.forNetwork(MaterialCatalog.bundled(),"icheme:refinery").withTime(time);
        var loaded=FluidSavedData.read(FluidCheckpointStore.directory(folder,Runnable::run,false),key->key.on(model)).orElseThrow();
        var world=loaded.world().orElseThrow();
        out("route="+loaded.route()+" reason="+loaded.reason()+" tick="+world.onlineTick()+" islands="+loaded.checkpoint().islands().size()+" events="+world.events().size()+" columns="+world.columns().size()+" desalters="+world.desalters().size()+" shafts="+world.shafts().size());
        for(var e:world.events())out("  queued event "+String.valueOf(e).replaceAll("(.{300}).*","$1"));
        var owner=new HashMap<Long,Long>();
        for(var e:loaded.checkpoint().islands()){var s=e.snapshot();out("  "+summary(s)+" compounds="+(e.compounds()==null?"whole":e.compounds().size()));
            for(var r:s.graph().reservoirs())owner.put(r.id(),s.id());for(var p:s.graph().pipes())owner.put(p.id(),s.id());}
        for(var c:world.columns().values()){
            out("column="+c.id()+" master="+c.master()+" running="+c.running()+" leaving="+c.leaving()+" setpoints="+c.setpoints()+" state="+(c.state()!=null)+" condensers="+c.condensers()+" trayFouling="+c.trayFouling());
            for(var st:c.stations()){var r=st.device()==0?null:world.active().get(st.device());
                out(String.format(Locale.ROOT,"  station %s[%d] device=%d island=%s valve=%d(%s island=%s) account_mol=%.6g energy_J=%.6g registered=%s rev=%s",st.port(),st.index(),st.device(),owner.get(st.device()),st.valve(),where(world,st.valve()),owner.get(st.valve()),
                        sum(st.account().moles()),st.account().energy(),r==null?"-":String.format(Locale.ROOT,"%.3fkPa/%.2fK",r.spec().pressure()/1e3,r.spec().temperature()),r==null?"-":String.valueOf(r.revision())));}
            out(String.format(Locale.ROOT,"  totals taken_mol=%.6g produced_mol=%.6g reboiler=%.4g condenser=%.4g pumparounds=%.4g",sum(c.totals().taken().moles()),sum(c.totals().produced().moles()),c.totals().reboiler(),c.totals().condenser(),c.totals().pumparounds()));
            var s=c.state();if(s==null)continue;var ref=s.table().reference();
            out(String.format(Locale.ROOT,"  state table_tick=%d applied=%d solved_condenser_W=%.6g alpha=%.6g feed_T=%.3f levels=%d credits=%d",s.tableTick(),s.applied(),s.solvedCondenser(),ref.alpha(),ref.feedTemperature(),s.levels().size(),s.credits().size()));
            out("  reference setpoints="+ref.setpoints());
            long lastCredit=-1;for(var cr:s.credits())lastCredit=Math.max(lastCredit,cr.tick());
            long lastLevel=-1;for(var lv:s.levels())lastLevel=Math.max(lastLevel,lv.tick());
            out("  last credit tick="+lastCredit+" last level tick="+lastLevel);
        }
        for(var u:world.desalters().values()){out("desalter="+u.id()+" "+where(world,u.id())+" state="+String.valueOf(u.state()).replaceAll("(.{300}).*","$1"));
            for(int i=0;i<u.accounts().size();i++)out(String.format(Locale.ROOT,"  account %d mol=%.6g energy=%.6g",i,sum(u.accounts().get(i).account().moles()),u.accounts().get(i).account().energy()));
            out(String.format(Locale.ROOT,"  contents mol=%.6g",sum(u.contents().account().moles())));}
        // The islands that are not at rest: every non-passive pipe and its flow, every node.
        for(var e:loaded.checkpoint().islands()){var s=e.snapshot();
            boolean detail=s.status().startsWith("HELD")||Arrays.asList(args).contains("island="+s.id())||Arrays.asList(args).contains("all");
            if(!detail)continue;var g=s.graph();var last=s.lastResult().orElse(null);
            out("== detail "+summary(s));
            for(int i=0;i<g.reservoirs().size();i++){var r=g.reservoirs().get(i);var st=r.state();
                out(String.format(Locale.ROOT,"   node %d id=%d %s z=%.2f P=%.2fkPa T=%.2fK m=%.5gkg V=%.4g vap=%.4g %s",i,r.id(),r.kind(),r.elevation(),st.pressure()/1e3,st.temperature(),st.mass(),st.volume(),st.vaporVolume(),where(world,r.id())));}
            for(int k=0;k<g.pipes().size();k++){var p=g.pipes().get(k);
                if(p.control() instanceof FlowControl.Passive&&p.heat()==null&&!Arrays.asList(args).contains("pipes"))continue;
                out(String.format(Locale.ROOT,"   pipe %d id=%d %d->%d %s heat=%s avg=%.6g kg/s mode=%s %s",k,p.id(),p.first(),p.second(),String.valueOf(p.control()).replaceAll("(.{260}).*","$1"),p.heat()==null?"-":p.heat().getClass().getSimpleName(),
                        last==null?Double.NaN:last.averageMassFlows()[k],last==null?"-":String.valueOf(last.endpointModes().get(k)),where(world,p.id())));}
        }
        // Unit headers of every pack file present (kind, id, revision, generation, offset), to find older states.
        try(var files=Files.list(folder.resolve(FluidCheckpointStore.UNIT_DIRECTORY))){for(var f:(Iterable<Path>)files.sorted()::iterator){
            byte[] d=Files.readAllBytes(f);var b=ByteBuffer.wrap(d);var t=new StringBuilder();int n=0;
            for(int o=16;o+30<=d.length;o++){if(b.getInt(o)!=FluidCheckpointCodec.UNIT_MAGIC||d[o+4]!=FluidCheckpointCodec.UNIT_ENVELOPE)continue;
                t.append(String.format(" [@%d kind=%d id=%d rev=%d gen=%d]",o,d[o+5],b.getLong(o+6),b.getLong(o+14),b.getLong(o+22)));n++;}
            out("pack "+f.getFileName()+" bytes="+d.length+" units="+n+t);}}
    }
}
