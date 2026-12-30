package com.wormzjl.icheme.runtime.fluid;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.ExchangerRelay;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.HeatCurve;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.solute.TagSet;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * One job of the network solver as text (P7 of batch 2026-12-30-engine-structure-review): the network it starts from, its
 * seconds and step bounds, the interval committed before it, the exchangers' reads and the ports' plans. A case outlives the
 * save's formats: it names each record's fields, each compound, tag, enum value and control by name, and holds no state format,
 * facts schema or data identity. Numbers are written so that they read back to the bit; a value left out is null, 0, false or
 * an empty list.
 *
 * <p>{@code shapes} lists the fields each record had when the case was written. A field the code has and the case does not is
 * read from {@link #ADDED}, a field the case has and the code does not is skipped where {@link #REMOVED} names it; any other
 * difference is refused, so a changed record asks for its line here and never reads as 0 by accident.</p>
 *
 * <p>Left out, for the solve does not read them: the plan of the tags' reactions, and the committed interval's nodes, bookings and,
 * without a gas blanket, transfers. A cracking coil's and a burning side's heat stand on the job's pipes already. The exporter
 * ({@code tools/held-job-cases/}) solves each case beside the job it was cut from and compares them to the bit.</p>
 */
final class SolverJobText {
    private SolverJobText(){}
    /** What a case holds. {@code committed}: the interval before the job, null for none. */
    record Job(FluidThermodynamics model,PassiveNetwork network,double seconds,PassiveIntervalSolver.Settings settings,@Nullable PassiveIntervalSolver.Result committed,
               Map<Long,ExchangerRelay.Read> reads,Map<Long,PortPlan> ports) {}

    /** The value of a field a record gained after cases were written, by {@code Record.field}: the behaviour before it existed. */
    private static final Map<String,Object> ADDED=new java.util.HashMap<>();
    static {
        // The free water read with the last interval, kept on its node (2026-12-29; its pH alone before): none, as for every node made anew.
        ADDED.put("Reservoir.water",com.wormzjl.icheme.science.fluid.network.WaterReadings.Reading.NONE);
        // Whether a unit asked for its outlet's set (2026-12-30).
        ADDED.put("PortPlan.asked",false);
        // What a vessel's circulating solvent takes of the gas that arrives (GasContact, 2026-12-28): no contact.
        ADDED.put("Inventory.contact",null);
        // What an exchanger's other side's node holds, and whether solids can be left there (2026-12-29): an end of no network's node.
        ADDED.put("PortEnd.held",null);ADDED.put("PortEnd.room",true);
    }
    /** Fields a record lost after cases were written, by {@code Record.field}. */
    private static final java.util.Set<String> REMOVED=java.util.Set.of(
            // Now part of Reservoir.water, a reading the engine takes again.
            "Reservoir.pH");
    /** The amounts per compound, by {@code Record.field}. */
    private static final java.util.Set<String> BY_COMPOUND=java.util.Set.of("Inventory.moles","PortPlan.moles","GasContact.kept","GasContact.given","GasContact.price");

    // ---------------- writing ----------------

    static String write(Job job,Map<String,String> notes) {
        var writer=new Writer(job.model);var root=new JsonObject();
        notes.forEach(root::addProperty);
        root.add("model",model(job.model));root.addProperty("seconds",job.seconds);root.add("settings",writer.record(job.settings));
        var nodes=new JsonArray();for(var node:job.network.reservoirs())nodes.add(writer.record(node));root.add("nodes",nodes);
        var pipes=new JsonArray();for(var pipe:job.network.pipes())pipes.add(writer.record(pipe));root.add("pipes",pipes);
        if(!job.network.scheduledTransfers().isEmpty())throw new IllegalArgumentException("A case holds no scheduled transfer");
        if(job.committed!=null)root.add("committed",writer.committed(job));
        root.add("reads",writer.map(job.reads,ExchangerRelay.Read.class));root.add("ports",writer.map(job.ports,PortPlan.class));
        var shapes=new JsonObject();writer.shapes.forEach((name,fields)->shapes.add(name,strings(fields)));root.add("shapes",shapes);
        return lines(root);
    }
    /** One node, pipe, read, port plan and record shape a line: a change of a case reads in a diff. */
    private static String lines(JsonObject root) {
        var b=new StringBuilder("{\n");int left=root.size();
        for(var e:root.entrySet()) {
            b.append(new JsonPrimitive(e.getKey())).append(": ");var v=e.getValue();boolean rows=List.of("nodes","pipes","reads","ports","shapes").contains(e.getKey());
            if(rows&&v instanceof JsonArray a){b.append("[\n");for(int i=0;i<a.size();i++)b.append(a.get(i)).append(i+1<a.size()?",\n":"\n");b.append(']');}
            else if(rows&&v instanceof JsonObject o){b.append("{\n");int k=o.size();for(var f:o.entrySet())b.append(new JsonPrimitive(f.getKey())).append(": ").append(f.getValue()).append(--k>0?",\n":"\n");b.append('}');}
            else b.append(v);
            b.append(--left>0?",\n":"\n");
        }
        return b.append("}\n").toString();
    }
    /** A model as its compounds and time: it is made on the package's data of today. */
    private static JsonObject model(FluidThermodynamics m){var out=new JsonObject();out.add("compounds",strings(m.components()));out.addProperty("wet",m.wet());out.addProperty("timeFactor",m.time().factor());return out;}
    private static JsonArray strings(List<String> values){var a=new JsonArray();values.forEach(a::add);return a;}
    private static JsonPrimitive number(double v){return Double.isFinite(v)?new JsonPrimitive(v):new JsonPrimitive(Double.toString(v));}

    private static final class Writer {
        final List<String> compounds,tags;final int count;final Map<String,List<String>> shapes;
        Writer(FluidThermodynamics model){this(model,new TreeMap<>());}
        private Writer(FluidThermodynamics model,Map<String,List<String>> shapes){this.shapes=shapes;compounds=model.components();count=compounds.size();tags=tagIds(model);}

        JsonObject record(Object value) {
            var out=new JsonObject();var type=value.getClass();var fields=type.getRecordComponents();
            shapes.computeIfAbsent(type.getSimpleName(),k->names(fields));
            for(var field:fields) {
                var v=get(value,field);String at=type.getSimpleName()+"."+field.getName();
                var json=v instanceof double[] a&&BY_COMPOUND.contains(at)?amounts(a):value(v,field.getGenericType(),at);
                if(json!=null)out.add(field.getName(),json);
            }
            return out;
        }
        /** Null for a value that is left out. */
        @Nullable JsonElement value(@Nullable Object v,Type declared,String at) {
            return switch(v) {
                case null->null;
                case FluidThermodynamics.State s->state(s);
                case TagSet s->tags(s);
                // An exchanger's other side stands in another network, on that one's compounds.
                case ExchangerRelay.Partner p when p.model()!=null->new Writer(p.model(),shapes).record(p);
                case FluidThermodynamics m->model(m);
                case HeatCurve c->curve(c);
                case Double d->Double.doubleToRawLongBits(d)==0?null:number(d);
                case Long l->l==0?null:new JsonPrimitive(l);
                case Integer i->i==0?null:new JsonPrimitive(i);
                case Boolean b->b?new JsonPrimitive(true):null;
                case String s->new JsonPrimitive(s);
                case UUID u->new JsonPrimitive(u.toString());
                case Enum<?> e->new JsonPrimitive(e.name());
                case double[] a->{var out=new JsonArray();for(double d:a)out.add(number(d));yield out;}
                case List<?> list->{if(list.isEmpty())yield null;var out=new JsonArray();var of=argument(declared,0);
                    for(var item:list){var json=value(item,of,at);if(json==null)throw new IllegalArgumentException(at+" holds an empty item");out.add(json);}yield out;}
                case Record r->{var out=record(r);if(declared!=r.getClass())out.addProperty("is",r.getClass().getSimpleName());yield out;}
                default->throw new IllegalArgumentException(at+": no text for "+v.getClass().getName());
            };
        }
        JsonObject map(Map<Long,?> values,Class<?> type){var out=new JsonObject();new TreeMap<>(values).forEach((id,v)->out.add(Long.toString(id),value(v,type,type.getSimpleName())));return out;}
        JsonObject amounts(double[] a) {
            if(a.length!=count)throw new IllegalArgumentException(a.length+" amounts of "+count+" compounds");
            var out=new JsonObject();for(int c=0;c<count;c++)if(a[c]!=0)out.add(compounds.get(c),number(a[c]));return out;
        }
        /** Its properties follow from these ({@code FluidCheckpointCodec} restores a saved state so). */
        JsonObject state(FluidThermodynamics.State s) {
            var out=new JsonObject();out.add("T",number(s.temperature()));out.add("P",number(s.pressure()));
            double[][] slots={s.vaporAmounts(),s.liquidAmounts(),s.aqueousAmounts()};
            for(int p=0;p<3;p++){var a=amounts(slots[p]);if(!a.isEmpty())out.add(SLOTS[p],a);}
            if(!s.solids().empty())out.add("solids",record(s.solids()));
            return out;
        }
        JsonObject tags(TagSet s) {
            if(s.carriers()!=count||s.tags()!=tags.size())throw new IllegalArgumentException("Tags off the model's axes");
            var out=new JsonObject();for(int t=0;t<s.tags();t++){var row=new JsonObject();for(int c=0;c<count;c++)if(s.get(t,c)!=0)row.add(compounds.get(c),number(s.get(t,c)));if(!row.isEmpty())out.add(tags.get(t),row);}
            return out;
        }
        JsonObject curve(HeatCurve c) {
            var out=new JsonObject();
            for(var name:CURVE)try{var f=HeatCurve.class.getDeclaredField(name);f.setAccessible(true);var a=(double[])f.get(c);if(a!=null)out.add(name,value(a,double[].class,"HeatCurve."+name));}catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
            return out;
        }
        /** The committed interval: what the job's start reads of it. Its pipes are the job's but for those listed. */
        JsonObject committed(Job job) {
            var r=job.committed;var out=new JsonObject();out.addProperty("seconds",r.advancedSeconds());
            var pipes=new JsonArray();var now=job.network.pipes();var then=r.graph().pipes();
            if(then.size()!=now.size()||r.graph().reservoirs().size()!=job.network.reservoirs().size()){out.addProperty("otherNetwork",true);return out;}
            for(int i=0;i<then.size();i++)if(!then.get(i).equals(now.get(i))){var row=new JsonObject();row.addProperty("at",i);row.add("pipe",record(then.get(i)));pipes.add(row);}
            if(!pipes.isEmpty())out.add("pipes",pipes);
            var modes=new JsonArray();for(var m:r.endpointModes())modes.add(m.name());out.add("modes",modes);
            out.add("heads",value(r.endpointHeads(),double[].class,"heads"));out.add("flows",value(r.endpointFlows(),double[].class,"flows"));
            if(blanketed(job.network)) {
                var transfers=new JsonArray();
                for(var t:r.pipeTransfers()){var row=new JsonObject();row.addProperty("pipe",t.pipeId());row.add("forward",stream(t.forward()));row.add("reverse",stream(t.reverse()));transfers.add(row);}
                out.add("transfers",transfers);
            }
            return out;
        }
        private JsonObject stream(PipeTransfer.Stream s) {
            var out=new JsonObject();
            for(var field:PipeTransfer.Stream.class.getRecordComponents()) {
                var v=get(s,field);
                if(v instanceof double[][] a){var rows=new JsonArray();for(var row:a)rows.add(amounts(row));out.add(field.getName(),rows);}
                else{var json=value(v,field.getGenericType(),"Stream."+field.getName());if(json!=null)out.add(field.getName(),json);}
            }
            shapes.computeIfAbsent("Stream",k->names(PipeTransfer.Stream.class.getRecordComponents()));
            return out;
        }
    }
    private static final String[] SLOTS={"vapour","liquid","aqueous"},CURVE={"h","t","film","vapour","liquidLike","resistance"};
    private static List<String> tagIds(FluidThermodynamics model){return model.tagModel().tags().stream().map(com.wormzjl.icheme.science.solute.TagKind::id).toList();}
    private static boolean blanketed(PassiveNetwork graph){return graph.reservoirs().stream().anyMatch(n->n.inventory().blanket()>0);}
    private static List<String> names(RecordComponent[] fields){return java.util.Arrays.stream(fields).map(RecordComponent::getName).toList();}
    private static Object get(Object record,RecordComponent field) {
        try{var m=field.getAccessor();m.setAccessible(true);return m.invoke(record);}catch(ReflectiveOperationException e){throw new IllegalStateException(field.toString(),e);}
    }
    private static Type argument(Type list,int i){return ((ParameterizedType)list).getActualTypeArguments()[i];}

    // ---------------- reading ----------------

    /** The case on {@code network}, the package's whole model. */
    static Job read(String text,FluidThermodynamics network) {
        var root=JsonParser.parseString(text).getAsJsonObject();
        var model=model(root.getAsJsonObject("model"),network);var reader=new Reader(network,model,root.getAsJsonObject("shapes"));
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();for(var n:root.getAsJsonArray("nodes"))nodes.add((PassiveNetwork.Reservoir)reader.record(n.getAsJsonObject(),PassiveNetwork.Reservoir.class));
        var pipes=new ArrayList<PassiveNetwork.Pipe>();for(var p:root.getAsJsonArray("pipes"))pipes.add((PassiveNetwork.Pipe)reader.record(p.getAsJsonObject(),PassiveNetwork.Pipe.class));
        var settings=(PassiveIntervalSolver.Settings)reader.record(root.getAsJsonObject("settings"),PassiveIntervalSolver.Settings.class);
        var committed=root.has("committed")?reader.committed(root.getAsJsonObject("committed"),nodes,pipes):null;
        return new Job(model,new PassiveNetwork(nodes,pipes),root.get("seconds").getAsDouble(),settings,committed,
                reader.map(root.getAsJsonObject("reads"),ExchangerRelay.Read.class),reader.map(root.getAsJsonObject("ports"),PortPlan.class));
    }

    private static FluidThermodynamics model(JsonObject json,FluidThermodynamics network) {
        var compounds=new ArrayList<String>();for(var c:json.getAsJsonArray("compounds"))compounds.add(c.getAsString());compounds.remove("Water");
        return network.on(compounds,json.get("wet").getAsBoolean()).withTime(SimulationTime.of(json.get("timeFactor").getAsInt()));
    }

    private static final class Reader {
        final FluidThermodynamics network,model;final JsonObject shapes;final Map<String,Integer> axis=new LinkedHashMap<>();final List<String> tags;
        Reader(FluidThermodynamics network,FluidThermodynamics model,JsonObject shapes){this.network=network;this.model=model;this.shapes=shapes;tags=tagIds(model);for(var c:model.components())axis.put(c,axis.size());}

        Object record(JsonObject json,Class<?> type) {
            var fields=type.getRecordComponents();var name=type.getSimpleName();var had=new java.util.LinkedHashSet<String>();
            if(!shapes.has(name))throw new IllegalArgumentException("The case has no record "+name);
            for(var f:shapes.getAsJsonArray(name))had.add(f.getAsString());
            var types=new Class<?>[fields.length];var values=new Object[fields.length];
            for(int i=0;i<fields.length;i++) {
                var field=fields[i];String at=name+"."+field.getName();types[i]=field.getType();
                if(!had.remove(field.getName())) {
                    if(!ADDED.containsKey(at))throw new IllegalArgumentException(at+" is newer than the case: give its value of before in SolverJobText.ADDED");
                    values[i]=ADDED.get(at);continue;
                }
                values[i]=BY_COMPOUND.contains(at)&&json.has(field.getName())?amounts(json.getAsJsonObject(field.getName())):value(json.get(field.getName()),field.getGenericType(),at);
            }
            for(var gone:had)if(!REMOVED.contains(name+"."+gone))throw new IllegalArgumentException(name+"."+gone+" is no field any more: name it in SolverJobText.REMOVED, or cut the case again");
            try{var make=type.getDeclaredConstructor(types);make.setAccessible(true);return make.newInstance(values);}
            catch(java.lang.reflect.InvocationTargetException e){throw new IllegalArgumentException(name+": "+e.getCause().getMessage(),e.getCause());}
            catch(ReflectiveOperationException e){throw new IllegalStateException(name,e);}
        }
        @Nullable Object value(@Nullable JsonElement json,Type declared,String at) {
            var type=declared instanceof ParameterizedType p?(Class<?>)p.getRawType():(Class<?>)declared;
            if(json==null) {
                if(type==double.class)return 0.;if(type==long.class)return 0L;if(type==int.class)return 0;if(type==boolean.class)return false;
                if(type==List.class)return List.of();return null;
            }
            if(type==double.class)return json.getAsDouble();if(type==long.class)return json.getAsLong();if(type==int.class)return json.getAsInt();if(type==boolean.class)return json.getAsBoolean();
            if(type==String.class)return json.getAsString();if(type==UUID.class)return UUID.fromString(json.getAsString());
            if(type==double[].class)return numbers(json);
            if(type==List.class){var out=new ArrayList<Object>();for(var item:json.getAsJsonArray())out.add(value(item,argument(declared,0),at));return List.copyOf(out);}
            if(type==FluidThermodynamics.State.class)return state(json.getAsJsonObject());
            if(type==TagSet.class)return tags(json.getAsJsonObject());
            if(type==HeatCurve.class)return curve(json.getAsJsonObject());
            if(type==FluidThermodynamics.class)return model(json.getAsJsonObject(),network);
            if(type==ExchangerRelay.Partner.class&&json.getAsJsonObject().has("model"))return new Reader(network,model(json.getAsJsonObject().getAsJsonObject("model"),network),shapes).record(json.getAsJsonObject(),type);
            if(type.isEnum()){for(var e:type.getEnumConstants())if(((Enum<?>)e).name().equals(json.getAsString()))return e;throw new IllegalArgumentException(at+": no value "+json);}
            var o=json.getAsJsonObject();if(!o.has("is"))return record(o,type);
            var found=named(type,o.get("is").getAsString());if(found==null)throw new IllegalArgumentException(at+": no "+type.getSimpleName()+" "+o.get("is"));
            return record(o,found);
        }
        /** The record {@code name} among what the sealed {@code type} permits. */
        private static @Nullable Class<?> named(Class<?> type,String name) {
            if(type.isRecord())return type.getSimpleName().equals(name)?type:null;
            if(type.getPermittedSubclasses()!=null)for(var c:type.getPermittedSubclasses()){var found=named(c,name);if(found!=null)return found;}
            return null;
        }
        <T> Map<Long,T> map(JsonObject json,Class<T> type){var out=new LinkedHashMap<Long,T>();for(var e:json.entrySet())out.put(Long.parseLong(e.getKey()),type.cast(value(e.getValue(),type,type.getSimpleName())));return out;}
        private static double[] numbers(JsonElement json){var a=json.getAsJsonArray();var out=new double[a.size()];for(int i=0;i<out.length;i++)out[i]=a.get(i).getAsDouble();return out;}
        double[] amounts(@Nullable JsonObject json) {
            var out=new double[axis.size()];if(json==null)return out;
            for(var e:json.entrySet()){var c=axis.get(e.getKey());if(c==null)throw new IllegalArgumentException("The model has no compound "+e.getKey());out[c]=e.getValue().getAsDouble();}
            return out;
        }
        FluidThermodynamics.State state(JsonObject json) {
            double t=json.get("T").getAsDouble(),p=json.get("P").getAsDouble();
            var solids=json.has("solids")?(com.wormzjl.icheme.science.fluid.state.SolidInventory)record(json.getAsJsonObject("solids"),com.wormzjl.icheme.science.fluid.state.SolidInventory.class):com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY;
            if(!json.has(SLOTS[0])&&!json.has(SLOTS[1])&&!json.has(SLOTS[2])&&!solids.empty())return model.solidState(t,p,solids);
            return model.state(t,p,amounts(json.getAsJsonObject(SLOTS[0])),amounts(json.getAsJsonObject(SLOTS[1])),amounts(json.getAsJsonObject(SLOTS[2]))).withSolids(solids);
        }
        TagSet tags(JsonObject json) {
            var kg=new double[tags.size()][axis.size()];
            for(var e:json.entrySet()){int t=tags.indexOf(e.getKey());if(t<0)throw new IllegalArgumentException("The model has no tag "+e.getKey());kg[t]=amounts(e.getValue().getAsJsonObject());}
            var accounts=new boolean[tags.size()];for(int t=0;t<accounts.length;t++)accounts[t]=model.tagModel().accountAt(t);
            return TagSet.of(kg,axis.size(),accounts);
        }
        HeatCurve curve(JsonObject json) {
            var values=new Object[CURVE.length];var types=new Class<?>[CURVE.length];
            for(int i=0;i<CURVE.length;i++){types[i]=double[].class;values[i]=json.has(CURVE[i])?numbers(json.get(CURVE[i])):null;}
            try{var make=HeatCurve.class.getDeclaredConstructor(types);make.setAccessible(true);return (HeatCurve)make.newInstance(values);}catch(ReflectiveOperationException e){throw new IllegalStateException("HeatCurve",e);}
        }
        @Nullable PassiveIntervalSolver.Result committed(JsonObject json,List<PassiveNetwork.Reservoir> nodes,List<PassiveNetwork.Pipe> pipes) {
            if(json.has("otherNetwork"))return null;
            var then=new ArrayList<>(pipes);if(json.has("pipes"))for(var row:json.getAsJsonArray("pipes"))then.set(row.getAsJsonObject().get("at").getAsInt(),(PassiveNetwork.Pipe)record(row.getAsJsonObject().getAsJsonObject("pipe"),PassiveNetwork.Pipe.class));
            var modes=new ArrayList<FlowControl.Mode>();for(var m:json.getAsJsonArray("modes"))modes.add(FlowControl.Mode.valueOf(m.getAsString()));
            var transfers=new ArrayList<PipeTransfer>();
            if(json.has("transfers"))for(var row:json.getAsJsonArray("transfers")){var o=row.getAsJsonObject();transfers.add(new PipeTransfer(o.get("pipe").getAsLong(),stream(o.getAsJsonObject("forward")),stream(o.getAsJsonObject("reverse"))));}
            var flows=numbers(json.get("flows"));
            return new PassiveIntervalSolver.Result(new PassiveNetwork(nodes,then),json.get("seconds").getAsDouble(),flows,1,0,0,List.of(),Map.of(),modes,numbers(json.get("heads")),flows,transfers);
        }
        private PipeTransfer.Stream stream(JsonObject json) {
            var fields=PipeTransfer.Stream.class.getRecordComponents();var types=new Class<?>[fields.length];var values=new Object[fields.length];
            for(int i=0;i<fields.length;i++){types[i]=fields[i].getType();var v=json.get(fields[i].getName());
                if(types[i]==double[][].class){var rows=v.getAsJsonArray();var a=new double[rows.size()][];for(int k=0;k<a.length;k++)a[k]=amounts(rows.get(k).getAsJsonObject());values[i]=a;}
                else values[i]=value(v,fields[i].getGenericType(),"Stream."+fields[i].getName());}
            try{var make=PipeTransfer.Stream.class.getDeclaredConstructor(types);make.setAccessible(true);return (PipeTransfer.Stream)make.newInstance(values);}catch(ReflectiveOperationException e){throw new IllegalStateException("Stream",e);}
        }
    }
}
