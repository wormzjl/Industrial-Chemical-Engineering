package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.equipment.RackGeometry;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.fluid.FluidCheckpointCodec.Reader;
import com.wormzjl.icheme.runtime.fluid.FluidCheckpointCodec.Writer;
import com.wormzjl.icheme.science.adsorption.SwingJob;
import com.wormzjl.icheme.science.adsorption.SwingSequencer;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.InlineFilter;
import com.wormzjl.icheme.science.fluid.network.NetworkReduction;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.network.PortAnswer;
import com.wormzjl.icheme.science.fluid.state.ParticleSize;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial;
import com.wormzjl.icheme.science.plant.port.CheckLaw;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The facts of the fluid checkpoint (AGENTS.md, "Saves and data formats"): what the player built and put in, in an
 * encoding every later build reads. The topology unit's facts are the device registry with every setting, the
 * ledger's totals, the pending solid recoveries and the identity counter; an island unit's facts are its vessels'
 * contents, its filters' cakes and, for a certified island, the drift its certificate replays. Everything else a unit
 * holds is state, which the engine can compute again. A build that cannot use a checkpoint's state (another state
 * format, changed property data, a state that does not validate) rebuilds the islands from these facts alone
 * ({@link #rebuild}); a build that can still reads every facts section and checks it against the state
 * ({@link #disagreement}), so the facts reader runs at every load.
 *
 * <p>Facts schema {@link #SCHEMA}, the baseline: before the first public release each saved format has one baseline, its
 * current number, and a save below it is refused whole (AGENTS.md, "Saves and data formats"). A section is its table of
 * texts, then one record. A record is its field count, then its fields in a fixed order. A field is only ever appended
 * to its record and never changes meaning or unit. A record holds every field of the baseline; a field appended after it
 * is read after the record's {@link Record#optional} mark, with the default written beside its read: the behaviour before
 * the field existed. A record with more fields than this build reads was written by a newer build and is refused. Enum
 * constants are written by name; {@link #ALIASES} maps a renamed or removed one. An optional value is a list of at most
 * one.</p>
 */
final class FluidFacts {
    /** The facts schema: 37, the baseline (batch 2026-11-24-obsolete-compat-review). The fields each schema up to 37 added
     *  are listed in {@code CHANGELOG.md} and {@code documentation/reference/FORMATS.md}; a field appended after the baseline
     *  is named here with the number that adds it. */
    static final int SCHEMA=37;
    /** Only the baseline: a lower schema is refused whole, a higher one was written by a newer build. */
    static boolean readsSchema(int schema){return schema==SCHEMA;}
    /** Renamed or removed enum constants, per enum: the saved name to the current one. None at schema 37. */
    private static final Map<Class<?>,Map<String,String>> ALIASES=Map.of();
    private static final int MAXIMUM_FIELDS=256,MAXIMUM_ITEMS=1<<22,MAXIMUM_TEXTS=1<<20,MAXIMUM_ARRAY=4096,MAXIMUM_CHANNELS=1<<20;
    /** The cadence an island rebuilt from facts starts at (ticks): the shortest the clock allows, as after a merge; an adapting world raises it to its minimum. */
    static final int REBUILT_CADENCE=20;
    private FluidFacts() {}

    // ---------------- the record encoding ----------------

    /** One section: its text table, then the root record {@code root} writes. */
    static byte[] section(Consumer<Fields> root) {
        var texts=new LinkedHashMap<String,Integer>();var body=new Fields(texts);root.accept(body);
        var w=new Writer();w.varint(texts.size());for(var text:texts.keySet())w.text(text);body.writeTo(w);return w.toByteArray();
    }
    /** The fields of one record, written in order. */
    static final class Fields {
        private final Map<String,Integer> texts;private final Writer w=new Writer();private int count;
        private Fields(Map<String,Integer> texts){this.texts=texts;}
        Fields f64(double value){w.f64(value);count++;return this;}
        /** A non-negative integer. */
        Fields count(long value){w.varlong(value);count++;return this;}
        Fields i64(long value){w.i64(value);count++;return this;}
        Fields i32(int value){w.i32(value);count++;return this;}
        Fields bool(boolean value){w.bool(value);count++;return this;}
        Fields text(String value){w.varint(texts.computeIfAbsent(Objects.requireNonNull(value),ignored->texts.size()));count++;return this;}
        Fields name(Enum<?> value){return text(value.name());}
        Fields doubles(double[] values){w.sparse(values);count++;return this;}
        Fields record(Consumer<Fields> fields){var nested=new Fields(texts);fields.accept(nested);nested.writeTo(w);count++;return this;}
        <T> Fields list(Collection<T> items,BiConsumer<Fields,T> each) {
            w.varint(items.size());for(var item:items){var nested=new Fields(texts);each.accept(nested,item);nested.writeTo(w);}count++;return this;
        }
        private void writeTo(Writer target){target.varint(count);target.append(w,0,w.size());}
    }
    /**
     * Reads one facts section {@link #section} wrote, with nothing after it. Its records hold every field of the baseline
     * schema {@link #SCHEMA} (AGENTS.md, "Saves and data formats"): a record that ends before a field refuses the section,
     * except after {@link Record#optional}.
     */
    static <T> T read(byte[] data,int offset,int length,String what,Function<Record,T> root){return read(data,offset,length,what,true,root);}
    /** {@link #read} of a state section: a record that ends early gives each read its default (state is dropped and rebuilt, not refused). */
    static <T> T readState(byte[] data,int offset,int length,String what,Function<Record,T> root){return read(data,offset,length,what,false,root);}
    private static <T> T read(byte[] data,int offset,int length,String what,boolean strict,Function<Record,T> root) {
        var r=new Reader(data,offset,length,what);int n=r.varint(MAXIMUM_TEXTS);var texts=new String[n];var seen=new HashSet<String>();
        for(int i=0;i<n;i++){texts[i]=r.text();if(!seen.add(texts[i]))throw r.invalid("duplicate text "+texts[i]);}
        var record=new Record(r,texts,strict);var value=root.apply(record);record.end();r.end();return value;
    }
    /**
     * One record being read: each read takes the next field. A facts record holds every field this build reads up to its
     * {@link #optional} mark; one that ends before them was written below the baseline and refuses. After the mark, and in
     * a state record, a read past the record's end gives its default.
     */
    static final class Record {
        private final Reader r;private final String[] texts;private final int count;private final boolean strict;private int next;private boolean optional;
        private Record(Reader r,String[] texts,boolean strict){this.r=r;this.texts=texts;this.strict=strict;count=r.varint(MAXIMUM_FIELDS);}
        private boolean present() {
            if(next++<count)return true;
            if(strict&&!optional)throw invalid("a record of "+count+" fields ends before field "+next+": written below the baseline facts schema "+SCHEMA);
            return false;
        }
        /**
         * Marks where this record may end: the fields read after it are written only when they hold something, or were
         * appended after the baseline, and each reads its default when absent.
         */
        Record optional(){optional=true;return this;}
        IllegalArgumentException invalid(String reason){return r.invalid(reason);}
        double f64(double absent){return present()?r.f64():absent;}
        long count(long absent){return present()?r.varlong():absent;}
        long i64(long absent){return present()?r.i64():absent;}
        int i32(int absent){return present()?r.i32():absent;}
        boolean bool(boolean absent){return present()?r.bool():absent;}
        String text(String absent){return present()?texts[r.varint(texts.length-1)]:absent;}
        <E extends Enum<E>> E name(Class<E> type,E absent) {
            if(!present())return absent;
            String saved=texts[r.varint(texts.length-1)];String name=ALIASES.getOrDefault(type,Map.of()).getOrDefault(saved,saved);
            try{return Enum.valueOf(type,name);}catch(IllegalArgumentException unknown){throw invalid("unknown "+type.getSimpleName()+" "+saved);}
        }
        /** Whether this record holds no field: a slot written empty where a later field follows it. */
        boolean empty(){return count==0;}
        double[] doubles(double[] absent){return present()?r.sparse(MAXIMUM_ARRAY):absent;}
        /** {@link #name} where an empty name, or none, reads null: a slot written empty where a later block follows it. */
        <E extends Enum<E>> E nameOrNone(Class<E> type) {
            if(!present())return null;
            String saved=texts[r.varint(texts.length-1)];if(saved.isEmpty())return null;String name=ALIASES.getOrDefault(type,Map.of()).getOrDefault(saved,saved);
            try{return Enum.valueOf(type,name);}catch(IllegalArgumentException unknown){throw invalid("unknown "+type.getSimpleName()+" "+saved);}
        }
        <T> T record(T absent,Function<Record,T> read){if(!present())return absent;var nested=new Record(r,texts,strict);var value=read.apply(nested);nested.end();return value;}
        <T> List<T> list(List<T> absent,Function<Record,T> read) {
            if(!present())return absent;int n=r.varint(MAXIMUM_ITEMS);var items=new ArrayList<T>(Math.min(n,1024));
            for(int i=0;i<n;i++){var nested=new Record(r,texts,strict);items.add(read.apply(nested));nested.end();}
            return items;
        }
        /** Refuses fields this build does not read: a newer build wrote them. */
        private void end(){if(next<count)throw invalid("a record of "+count+" fields, of which this build reads "+next+": written by a newer build");}
    }

    // ---------------- shared records ----------------

    /** A saved solid population, before a model names its material. */
    record Solid(String id,String revision,double density,double heatCapacity,String size,double mass) {
        static List<Solid> of(SolidInventory inventory) {
            var list=new ArrayList<Solid>(inventory.populations().size());
            for(var p:inventory.populations()){var m=p.material();list.add(new Solid(m.id(),m.revision(),m.density(),m.heatCapacity(),p.size().metres(),p.massKg()));}
            return list;
        }
        boolean same(SolidInventory.Population p) {
            var m=p.material();return id.equals(m.id())&&revision.equals(m.revision())&&density==m.density()&&heatCapacity==m.heatCapacity()&&size.equals(p.size().metres())&&mass==p.massKg();
        }
        /** A custom solid's ledger key, as {@link WorldTopologyLedger.MaterialTotal#plus} books it. */
        String key(){return id+"@"+size;}
    }
    static void solids(Fields f,List<Solid> solids) {
        f.list(solids,(s,p)->s.text(p.id).text(p.revision).f64(p.density).f64(p.heatCapacity).text(p.size).f64(p.mass));
    }
    static List<Solid> solids(Record r) {
        return r.list(List.of(),s->new Solid(s.text(""),s.text(""),s.f64(0),s.f64(0),s.text(""),s.f64(0)));
    }
    /** The saved populations as the records {@code record} names; a population it names no record for (null) is left out. */
    static SolidInventory inventory(List<Solid> saved,Function<Solid,SolidMaterial> record) {
        if(saved.isEmpty())return SolidInventory.EMPTY;
        var populations=new ArrayList<SolidInventory.Population>(saved.size());
        for(var s:saved){var material=record.apply(s);if(material!=null)populations.add(new SolidInventory.Population(material,new ParticleSize(s.size),s.mass));}
        if(populations.isEmpty())return SolidInventory.EMPTY;
        var inventory=new SolidInventory(populations);
        if(inventory.populations().size()!=populations.size())throw new IllegalArgumentException("Saved solid populations not in canonical form");
        return inventory;
    }
    static void uuid(Fields f,UUID id){f.record(u->u.i64(id.getMostSignificantBits()).i64(id.getLeastSignificantBits()));}
    static UUID uuid(Record r){return r.record(null,u->new UUID(u.i64(0),u.i64(0)));}
    /** A rack lane is written only when there is one: a block's position is its four fields. */
    static void position(Fields f,PhysicalFluidTopology.Position p){f.record(q->{q.text(p.dimension()).i32(p.x()).i32(p.y()).i32(p.z());if(p.lane()!=0)q.i32(p.lane());});}
    static PhysicalFluidTopology.Position position(Record r) {
        return r.record(null,q->{var dimension=q.text("");int x=q.i32(0),y=q.i32(0),z=q.i32(0),lane=q.optional().i32(0);
            try{return new PhysicalFluidTopology.Position(dimension,x,y,z,lane);}catch(IllegalArgumentException invalid){throw q.invalid(invalid.getMessage());}});
    }
    static <T> T required(T value,Record r,String what){if(value==null)throw r.invalid("missing "+what);return value;}
    static <T> T valid(Record r,String what,java.util.function.Supplier<T> build) {
        try{return build.get();}catch(IllegalArgumentException|NullPointerException invalid){throw r.invalid(what+": "+invalid.getMessage());}
    }

    // ---------------- the world (the topology unit) ----------------

    /** A pending solid recovery as saved. */
    record Recovery(UUID id,PhysicalFluidTopology.Position position,UUID player,List<Solid> solids,double energy) {}
    /**
     * The topology unit's facts as saved: compositions and totals lie on {@code basis}'s axis. A world is built by
     * {@link #builder}, each component empty unless set.
     */
    record World(long nextIdentity,WorldTopologyLedger.FluidBasis basis,List<WorldTopologyLedger.Registration> registrations,
                 WorldTopologyLedger.MaterialTotal constructed,WorldTopologyLedger.MaterialTotal destroyed,List<Recovery> recoveries,WorldTopologyLedger.Restated restated,
                 List<ColumnUnit> columns,List<ShaftUnit> shafts,Map<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts> stores,Map<Long,Double> health,WorldTopologyLedger.Builds builds,List<StillUnit> stills,List<ConverterUnit> converters,
                 Map<Long,WorldTopologyLedger.IntegrityFacts> integrity,List<DesalterUnit> desalters,List<BufferUnit> buffers,List<BoilerUnit> boilers,List<TowerUnit> towers,
                 List<ReactorUnit> reactors,List<PurifierUnit> purifiers,@org.jetbrains.annotations.Nullable List<StorageUnit> storages,List<CheckUnit> checks) {
        /** {@code storages}: null for a world written before the storage tanks were units, whose tanks were vessels of their islands ({@link #tank}). */
        World {checks=List.copyOf(checks);storages=storages==null?null:List.copyOf(storages);reactors=List.copyOf(reactors);purifiers=List.copyOf(purifiers);stores=Map.copyOf(stores);health=Map.copyOf(health);stills=List.copyOf(stills);converters=List.copyOf(converters);integrity=Map.copyOf(integrity);desalters=List.copyOf(desalters);buffers=List.copyOf(buffers);boilers=List.copyOf(boilers);towers=List.copyOf(towers);}
        /** The ledger these facts and {@code events} make at {@code onlineTick}, its recoveries' solids named by {@code record}. */
        WorldTopologyLedger.Snapshot snapshot(long onlineTick,List<WorldTopologyLedger.Event> events,Function<Solid,SolidMaterial> record) {            var active=new HashMap<Long,WorldTopologyLedger.Registration>();
            for(var r:registrations)if(active.put(r.device().id(),r)!=null)throw new IllegalArgumentException("Invalid saved topology: duplicate device "+r.device().id());
            var pending=new HashMap<UUID,WorldTopologyLedger.RecoveredSolid>();
            for(var r:recoveries)if(pending.put(r.id,new WorldTopologyLedger.RecoveredSolid(r.position,r.player,inventory(r.solids,record),r.energy))!=null)throw new IllegalArgumentException("Invalid saved topology: duplicate recovery "+r.id);
            var units=new HashMap<Long,ColumnUnit>();for(var u:columns)if(units.put(u.id(),u)!=null)throw new IllegalArgumentException("Invalid saved topology: duplicate column unit "+u.id());
            var parts=new HashMap<Long,ShaftUnit>();for(var u:shafts)if(parts.put(u.id(),u)!=null)throw new IllegalArgumentException("Invalid saved topology: duplicate shaft unit "+u.id());
            var batch=new HashMap<Long,StillUnit>();for(var u:stills)if(batch.put(u.id(),u)!=null)throw new IllegalArgumentException("Invalid saved topology: duplicate batch still "+u.id());
            var converting=new HashMap<Long,ConverterUnit>();for(var u:converters)if(converting.put(u.id(),u)!=null)throw new IllegalArgumentException("Invalid saved topology: duplicate fluid converter "+u.id());
            var cut=new HashMap<Long,DesalterUnit>();for(var u:desalters)if(cut.put(u.id(),u)!=null)throw new IllegalArgumentException("Invalid saved topology: duplicate desalter "+u.id());
            var buffering=units(buffers);
            var boiling=new HashMap<Long,BoilerUnit>();for(var u:boilers)if(boiling.put(u.id(),u)!=null)throw new IllegalArgumentException("Invalid saved topology: duplicate boiler unit "+u.id());
            var cooling=new HashMap<Long,TowerUnit>();for(var u:towers)if(cooling.put(u.id(),u)!=null)throw new IllegalArgumentException("Invalid saved topology: duplicate tower unit "+u.id());
            var reacting=new HashMap<Long,ReactorUnit>();for(var u:reactors)if(reacting.put(u.id(),u)!=null)throw new IllegalArgumentException("Invalid saved topology: duplicate reactor unit "+u.id());
            var purifying=new HashMap<Long,PurifierUnit>();for(var u:purifiers)if(purifying.put(u.id(),u)!=null)throw new IllegalArgumentException("Invalid saved topology: duplicate purifier unit "+u.id());
            var storing=new HashMap<Long,StorageUnit>();if(storages!=null)for(var u:storages)if(storing.put(u.id(),u)!=null)throw new IllegalArgumentException("Invalid saved topology: duplicate storage unit "+u.id());
            var standing=new HashMap<Long,CheckUnit>();for(var u:checks)if(standing.put(u.id(),u)!=null)throw new IllegalArgumentException("Invalid saved topology: duplicate check valve "+u.id());
            var snapshot=new WorldTopologyLedger.Snapshot(onlineTick,nextIdentity,active,events,constructed,destroyed,basis,pending,restated,units,parts,stores,health,builds,batch,converting,integrity,cut,buffering,boiling,cooling,reacting,purifying,storing,standing);
            new WorldTopologyLedger(snapshot);return snapshot;
        }
        /** The substations' buffer units by identity (brief 18); a repeated identity refuses the world. */
        static Map<Long,BufferUnit> units(List<BufferUnit> buffers) {
            var out=new HashMap<Long,BufferUnit>();
            for(var u:buffers)if(out.put(u.id(),u)!=null)throw new IllegalArgumentException("Invalid saved topology: duplicate buffer unit "+u.id());
            return out;
        }
        /**
         * A builder of these facts (batch 2026-11-13-codebase-review, D-R5): each component starts empty; the identity counter,
         * the basis and the two totals have none (the read requires them).
         */
        static Builder builder(){return new Builder();}
        /** The facts of a world as its {@link FactsSection sections} read them: one setter per component. */
        static final class Builder {
            private long nextIdentity;private WorldTopologyLedger.FluidBasis basis;private List<WorldTopologyLedger.Registration> registrations=List.of();
            private WorldTopologyLedger.MaterialTotal constructed,destroyed;private List<Recovery> recoveries=List.of();private WorldTopologyLedger.Restated restated=WorldTopologyLedger.Restated.NONE;
            private List<ColumnUnit> columns=List.of();private List<ShaftUnit> shafts=List.of();
            private Map<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts> stores=Map.of();private Map<Long,Double> health=Map.of();
            private WorldTopologyLedger.Builds builds=WorldTopologyLedger.Builds.NONE;private List<StillUnit> stills=List.of();private List<ConverterUnit> converters=List.of();
            private Map<Long,WorldTopologyLedger.IntegrityFacts> integrity=Map.of();
            private List<DesalterUnit> desalters=List.of();
            private List<BufferUnit> buffers=List.of();
            private List<BoilerUnit> boilers=List.of();
            private List<TowerUnit> towers=List.of();
            private List<ReactorUnit> reactors=List.of();
            private List<PurifierUnit> purifiers=List.of();
            private @org.jetbrains.annotations.Nullable List<StorageUnit> storages;
            private List<CheckUnit> checks=List.of();
            private Builder(){}
            Builder nextIdentity(long value){nextIdentity=value;return this;}
            Builder basis(WorldTopologyLedger.FluidBasis value){basis=value;return this;}
            Builder registrations(List<WorldTopologyLedger.Registration> value){registrations=value;return this;}
            Builder constructed(WorldTopologyLedger.MaterialTotal value){constructed=value;return this;}
            Builder destroyed(WorldTopologyLedger.MaterialTotal value){destroyed=value;return this;}
            Builder recoveries(List<Recovery> value){recoveries=value;return this;}
            Builder restated(WorldTopologyLedger.Restated value){restated=value;return this;}
            Builder columns(List<ColumnUnit> value){columns=value;return this;}
            Builder shafts(List<ShaftUnit> value){shafts=value;return this;}
            Builder stores(Map<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts> value){stores=value;return this;}
            Builder health(Map<Long,Double> value){health=value;return this;}
            Builder builds(WorldTopologyLedger.Builds value){builds=value;return this;}
            void ruptures(Map<PhysicalFluidTopology.Position,Set<Long>> value){
                if(!value.isEmpty())builds=new WorldTopologyLedger.Builds(builds.paints(),builds.structures(),builds.racks(),builds.names(),value);
            }
            Builder stills(List<StillUnit> value){stills=value;return this;}
            Builder converters(List<ConverterUnit> value){converters=value;return this;}
            /** The walls' facts: an entry only for a wall away from new and clean. */
            Builder integrity(Map<Long,WorldTopologyLedger.IntegrityFacts> value){integrity=value;return this;}
            /** The cut desalters' accounts (batch 2026-11-24-test-world-desalter). */
            Builder desalters(List<DesalterUnit> value){desalters=value;return this;}
            /** The substations' buffer units (batch 2026-12-01-control-system, brief 18). */
            Builder buffers(List<BufferUnit> value){buffers=value;return this;}
            /** The boiler units (steam generation batch, WP3). */
            Builder boilers(List<BoilerUnit> value){boilers=value;return this;}
            /** The cooling towers' makeup and blowdown units (steam generation batch, WP7). */
            Builder towers(List<TowerUnit> value){towers=value;return this;}
            /** The trickle-bed reactor units. */
            Builder reactors(List<ReactorUnit> value){reactors=value;return this;}
            /** The gas purifier units (batch 2026-12-23-test-world-hydroprocessing, PG). */
            Builder purifiers(List<PurifierUnit> value){purifiers=value;return this;}
            /** The storage tanks' units (batch 2026-12-25-amine-absorption); null where the facts end before them. */
            Builder storages(@org.jetbrains.annotations.Nullable List<StorageUnit> value){storages=value;return this;}
            /** The check valves something stands in (batch 2026-12-25-amine-absorption). */
            Builder checks(List<CheckUnit> value){checks=value;return this;}
            World build(){return new World(nextIdentity,basis,registrations,constructed,destroyed,recoveries,restated,columns,shafts,stores,health,builds,stills,converters,integrity,desalters,buffers,boilers,towers,reactors,purifiers,storages,checks);}
        }
        /** Whether {@code r}, of a world without storage units, is a storage tank: an open vessel with an overflow. Its load makes it a unit ({@link StorageCut}). */
        boolean tank(WorldTopologyLedger.Registration r) {
            return storages==null&&r.device().kind()==TopologyCompiler.Kind.RESERVOIR&&r.spec().open()&&r.spec().tower()==null&&!Placement.cutUnit(r)
                    &&r.device().ports().stream().anyMatch(p->p.port()==PassiveNetwork.PhasePort.OVERFLOW);
        }
    }
    /**
     * The topology unit's facts: one root record, whose fields are the runs of the {@link FactsSection sections} in the
     * order of {@link FactsSection#ALL}. Each section writes and reads its own fields; the record's required fields are
     * checked once every section has read.
     */
    static byte[] world(WorldTopologyLedger.Snapshot s) {
        return section(f->{for(var part:FactsSection.ALL)part.write(f,s);});
    }
    static World world(byte[] data,int offset,int length) {
        return read(data,offset,length,"facts of the topology unit",f->{
            var world=World.builder();
            for(var part:FactsSection.ALL)part.read(f,world);
            required(world.basis,f,"basis");required(world.constructed,f,"constructed total");required(world.destroyed,f,"destroyed total");
            return world.build();
        });
    }
    /** A purifier's settings; those after its product set are appended (batch 2026-12-25-pressure-swing-adsorption, W1), each absent one at its default. */
    private static FluidDeviceSpec.Purifier purifier(Record q) {
        double product=q.f64(0);var none=new FluidDeviceSpec.Purifier(product);
        return new FluidDeviceSpec.Purifier(product,q.f64(none.tailSet()),q.name(FluidDeviceSpec.Purifier.StepMode.class,none.stepMode()),q.f64(none.adsorptionSeconds()),q.f64(none.feedVolumes()),q.f64(none.purge()),q.i32(none.equalizations()),q.bool(none.run()));
    }
    /** A tower's facts; its blowdown target {@code tds} (steam generation batch, WP7) appended after the optional mark, written only when set (0 reads 550 mg/kg). */
    private static void tower(Fields f,com.wormzjl.icheme.science.fluid.network.CoolingTower t,double tds) {
        f.name(t.draft()).f64(t.width()).f64(t.fillDepth()).f64(t.height()).count(t.columns()).count(t.rows())
            .name(t.mode()).f64(t.speed()).f64(t.setPoint());
        if(tds>0)f.f64(tds);
    }
    private static com.wormzjl.icheme.science.fluid.network.CoolingTower tower(Record f) {
        var draft=f.name(com.wormzjl.icheme.science.fluid.network.CoolingTower.Draft.class,null);
        double w=f.f64(0),fill=f.f64(0),height=f.f64(0);int columns=(int)f.count(0),rows=(int)f.count(0);
        var mode=f.name(com.wormzjl.icheme.science.fluid.network.CoolingTower.Mode.class,null);
        double speed=f.f64(0),target=f.f64(298.15);
        return valid(f,"cooling tower",()->new com.wormzjl.icheme.science.fluid.network.CoolingTower(draft,w,fill,height,columns,rows,mode,speed,target));
    }
    /** A saved tower and its blowdown target, kg/kg (0: the default). */
    private record Tower(com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double tds) {}
    private static Tower towerFacts(Record f){var t=tower(f);return new Tower(t,f.optional().f64(0));}
    static void registration(Fields f,WorldTopologyLedger.Registration r) {
        var d=r.device();var g=d.geometry();var s=r.spec();
        f.count(d.id());position(f,d.position());f.name(d.kind()).name(d.facing())
                .record(q->q.f64(g.length()).f64(g.diameter()).f64(g.roughness()).f64(g.minorLoss()).count(g.channels()))
                .record(q->control(q,d.control())).bool(d.generatorEnabled()).name(d.cutoff()).bool(d.inlineFilter())
                .list(d.ports(),(q,p)->{position(q,p.cell());q.name(p.face()).name(p.port()).name(p.role());})
                .record(q->{q.f64(s.volume()).f64(s.temperature()).f64(s.pressure()).doubles(s.composition())
                        .record(feed->feed.f64(s.solids().volumeFraction()).list(s.solids().grades(),(e,grade)->e.text(grade.material()).text(grade.size().metres()).f64(grade.massShare())))
                        .f64(s.levelHeight()).bool(s.open()).record(shape->geometry(shape,s.geometry())).list(s.tower()==null?List.<com.wormzjl.icheme.science.fluid.network.CoolingTower>of():List.of(s.tower()),(e,t)->tower(e,t,s.towerTds())).f64(s.blanket()).f64(s.relief()).list(s.reliefFace()==null?List.<PhysicalFluidTopology.Direction>of():List.of(s.reliefFace()),(e,face)->e.name(face)).bool(s.breached()).bool(s.ambient()).name(s.metallurgy())
                        .list(s.contents().entrySet(),(e,tag)->e.text(tag.getKey()).list(tag.getValue().entrySet(),(row,c)->row.text(c.getKey()).f64(c.getValue()))).f64(s.gridArea());
                    // A desalter's controls (batch 2026-11-24-test-world-desalter, D0 to D2), after the optional mark: written
                    // only when one is set, all three then.
                    var b=s.boiler();var x=s.reactor();
                    // A storage tank's mark (batch 2026-12-25-amine-absorption) is appended after a purifier's settings, which then stand at their defaults and are read as none.
                    var purifier=s.storage()?FluidDeviceSpec.Purifier.NONE:s.purifier();
                    if(b!=null||x!=null||purifier!=null||s.operatingPressure()>0||s.desalterPressure()>0||s.interfaceHeight()>0||s.designFeed()>0||s.designRatio()>0||s.feedRate()>0||s.washRatio()>0)q.f64(s.operatingPressure()).f64(s.desalterPressure()).f64(s.interfaceHeight()).f64(s.designFeed()).f64(s.designRatio()).f64(s.feedRate()).f64(s.washRatio());
                    // A boiler's facts (steam generation batch, WP3), appended after the desalter's seven inside schema 37: written
                    // only for a boiler, all seven then, the heater by name; absent, no boiler. The old delivery slot (batch
                    // 2026-12-11-boiler-one-pressure) is written as the outlet, read and not used.
                    if(b!=null)q.f64(b.area()).f64(b.rating()).name(b.heater()).f64(b.outlet()).f64(b.set()).f64(b.tds()).f64(b.on()?1:0);
                    // A trickle-bed reactor's facts, appended after the boiler's seven
                    // inside schema 37: written only for a reactor, the boiler's seven then standing empty (no heater: an empty name).
                    else if(x!=null||purifier!=null)q.f64(0).f64(0).text("").f64(0).f64(0).f64(0).f64(0);
                    if(x!=null)q.record(e->reactor(e,x));
                    // A gas purifier's product set (batch 2026-12-23-test-world-hydroprocessing, PG), appended after the reactor's record
                    // inside schema 37: written only for a purifier, an empty record then standing for no reactor.
                    if(purifier!=null)q.record(e->{}).f64(purifier.productSet())
                            // The sequencer's settings (batch 2026-12-25-pressure-swing-adsorption, W1), appended.
                            .f64(purifier.tailSet()).name(purifier.stepMode()).f64(purifier.adsorptionSeconds()).f64(purifier.feedVolumes()).f64(purifier.purge()).i32(purifier.equalizations()).bool(purifier.run());
                    if(s.storage())q.bool(true);})
                .count(r.revision()).count(d.joints()).count(d.slots()).count(d.points())
                .list(d.heat()==null?List.<HeatUnit>of():List.of(d.heat()),FluidFacts::heatUnit).count(d.suspendedBy());
        // What a vessel is placed holding (batch 2026-12-25-amine-absorption), appended inside schema 37: written only by a placing that names it.
        var charge=r.charge();if(charge!=null)f.record(q->q.list(charge.moles().entrySet(),(e,n)->e.text(n.getKey()).f64(n.getValue())).f64(charge.temperature()));
        // A check valve's unit boundary (the same batch), appended after it inside schema 37: written only for a marked one, an empty record then standing for no charge.
        if(d.unitBoundary()!=PhysicalFluidTopology.UnitBoundary.NONE){if(charge==null)f.record(q->{});f.name(d.unitBoundary());}
    }
    /**
     * A trickle-bed reactor's facts ({@link FluidDeviceSpec.Reactor}): its diameter and zone heights, a retired list
     * (each zone's designed capacity, which no law read: written empty, not read), quench mask and valve capacities, thermowells, whether it was sent a design, its sets and its port pressure steps.
     */
    private static void reactor(Fields q,FluidDeviceSpec.Reactor x) {
        q.f64(x.diameter()).doubles(x.zoneHeights()).doubles(new double[0]).count(x.quenchMask()).doubles(x.valveCapacities())
         .doubles(java.util.Arrays.stream(x.wellZones()).asDoubleStream().toArray()).doubles(x.wellDepths()).bool(x.designed())
         .f64(x.outletSet()).doubles(x.quenchSets()).f64(x.inletStep()).f64(x.quenchStep());
    }
    private static FluidDeviceSpec.Reactor reactor(Record q) {
        double diameter=q.f64(0);var heights=required(q.doubles(null),q,"reactor zones");q.doubles(null);
        long mask=q.count(0);var valves=required(q.doubles(null),q,"reactor valves");var zones=required(q.doubles(null),q,"reactor thermowell zones");
        var depths=required(q.doubles(null),q,"reactor thermowell depths");boolean designed=q.bool(false);double outlet=q.f64(0);
        var sets=required(q.doubles(null),q,"reactor quench sets");double inlet=q.f64(0),quench=q.f64(0);
        if(mask>Integer.MAX_VALUE)throw q.invalid("reactor quench mask "+mask);
        var wellZones=new int[zones.length];for(int w=0;w<zones.length;w++){if(zones[w]!=Math.rint(zones[w])||zones[w]<0||zones[w]>8)throw q.invalid("reactor thermowell zone "+zones[w]);wellZones[w]=(int)zones[w];}
        return valid(q,"reactor",()->new FluidDeviceSpec.Reactor(diameter,heights,(int)mask,valves,wellZones,depths,designed,outlet,sets,inlet,quench));
    }
    /** A saved registration. A one-block pump or compressor (portless), which this build no longer has, does not read. */
    static WorldTopologyLedger.Registration registration(Record f) {
        long id=f.count(0);var position=position(f);
        var kind=f.name(TopologyCompiler.Kind.class,null);var facing=f.name(PhysicalFluidTopology.Direction.class,null);
        var geometry=f.record(null,q->{double length=q.f64(0),diameter=q.f64(0),roughness=q.f64(0),minorLoss=q.f64(0);
            long channels=q.count(1);if(channels<1||channels>MAXIMUM_CHANNELS)throw q.invalid("channels "+channels);
            return valid(q,"geometry",()->new PipeResistance.Geometry(length,diameter,roughness,minorLoss,(int)channels));});
        var control=f.record((FlowControl)new FlowControl.Passive(),FluidFacts::control);
        boolean generatorEnabled=f.bool(true);var cutoff=f.name(PhysicalFluidTopology.Cutoff.class,PhysicalFluidTopology.Cutoff.NONE);boolean filter=f.bool(false);
        var ports=f.list(List.of(),q->{var cell=required(position(q),q,"port cell");var face=q.name(PhysicalFluidTopology.Direction.class,null);
            var port=q.name(PassiveNetwork.PhasePort.class,PassiveNetwork.PhasePort.BULK);var role=q.name(PhysicalFluidTopology.ConnectionRole.class,PhysicalFluidTopology.ConnectionRole.VESSEL);
            return valid(q,"port",()->new PhysicalFluidTopology.Port(cell,face,port,role));});
        var spec=f.record(null,q->{double volume=q.f64(0),temperature=q.f64(0),pressure=q.f64(0);var composition=q.doubles(null);
            var feed=q.record(SlurryFeed.NONE,e->{double fraction=e.f64(0);var grades=e.list(List.of(),g->{var material=g.text("");var size=g.text("");double share=g.f64(0);
                return valid(g,"slurry grade",()->new SlurryFeed.Grade(material,new ParticleSize(size),share));});return valid(e,"slurry feed",()->new SlurryFeed(fraction,grades));});
            double levelHeight=q.f64(com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.LEVEL_HEAD_HEIGHT);boolean open=q.bool(false);
            var shape=q.record(com.wormzjl.icheme.science.fluid.network.VesselGeometry.prism(volume,levelHeight),FluidFacts::geometry);
            var towers=q.list(List.<Tower>of(),FluidFacts::towerFacts);if(towers.size()>1)throw q.invalid("Multiple cooling towers");
            double blanket=q.f64(0);
            double relief=q.f64(0);var faces=q.list(List.<PhysicalFluidTopology.Direction>of(),e->required(e.name(PhysicalFluidTopology.Direction.class,null),e,"relief face"));if(faces.size()>1)throw q.invalid("Multiple relief faces");
            boolean breached=q.bool(false);
            boolean ambient=q.bool(false);
            // A saved material of construction is read through the material's own aliases (Metallurgy.byName); a name it does not know refuses the world.
            String material=required(q.text(null),q,"metallurgy");var metallurgy=com.wormzjl.icheme.science.integrity.Metallurgy.byName(material);
            if(metallurgy==com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL&&!material.equals(metallurgy.name()))throw q.invalid("unknown Metallurgy "+material);
            var contents=new TreeMap<String,Map<String,Double>>();
            for(var tag:q.list(List.<Map.Entry<String,Map<String,Double>>>of(),e->{var stated=required(e.text(null),e,"stated tag");var row=new TreeMap<String,Double>();
                for(var c:e.list(List.<Map.Entry<String,Double>>of(),g->Map.entry(required(g.text(null),g,"stated compound"),g.f64(0))))if(row.put(c.getKey(),c.getValue())!=null)throw e.invalid("duplicate stated compound "+c.getKey());
                return Map.entry(stated,(Map<String,Double>)row);}))
                if(contents.put(tag.getKey(),tag.getValue())!=null)throw q.invalid("duplicate stated tag "+tag.getKey());
            double gridArea=q.f64(0);
            double operating=q.optional().f64(0),set=q.f64(0),height=q.f64(0),designFeed=q.f64(0),designRatio=q.f64(0),feedRate=q.f64(0),washRatio=q.f64(0);
            double boilerArea=q.f64(0),boilerRating=q.f64(0);var heater=q.nameOrNone(FluidDeviceSpec.Heater.class);double outlet=q.f64(0),drumSet=q.f64(0),tds=q.f64(0),limit=q.f64(0);
            // The old delivery slot (batch 2026-12-11-boiler-one-pressure), written as the outlet: read and not used.
            // The on/off switch in the field that held the firing limit (boiler revision): 0 off, any share above 0 on.
            if(heater!=null&&!(limit>=0&&limit<=1))throw q.invalid("boiler switch "+limit);
            var boiler=heater==null?null:valid(q,"boiler",()->new FluidDeviceSpec.Boiler(boilerArea,boilerRating,heater,drumSet,tds,limit>0));
            // A trickle-bed reactor's facts, after the boiler's seven: absent, no reactor.
            // An empty record: no reactor, a purifier's set follows it.
            boolean[] purifies=new boolean[1];
            var reactor=q.record(null,r->{if(!r.empty())return reactor(r);purifies[0]=true;return null;});
            var settings=purifies[0]?valid(q,"purifier",()->purifier(q)):null;
            boolean storage=q.bool(false);var purifier=storage?null:settings;
            required(composition,q,"composition");return valid(q,"device spec",()->new FluidDeviceSpec(volume,temperature,pressure,composition,feed,levelHeight,open,shape,towers.isEmpty()?null:towers.getFirst().tower(),blanket,relief,faces.isEmpty()?null:faces.getFirst(),breached,ambient,metallurgy,contents,gridArea,operating,set,height,designFeed,designRatio,feedRate,washRatio,boiler,towers.isEmpty()?0:towers.getFirst().tds(),reactor,purifier,storage));});
        long revision=f.count(0);
        long joints=f.count(PhysicalFluidTopology.ALL_FACES);if(joints>PhysicalFluidTopology.ALL_FACES)throw f.invalid("joints "+joints);
        long slots=f.count(0);if(slots>RackGeometry.GRID_MAX_WIDTH)throw f.invalid("lane width "+slots);
        long points=f.count(0);if(points>>>60!=0)throw f.invalid("lane points "+points);
        // A heat side's unit, an optional value.
        var heat=f.list(List.<HeatUnit>of(),FluidFacts::heatUnit);if(heat.size()>1)throw f.invalid("heat units "+heat.size());
        long suspendedBy=f.count(0);
        var charge=f.optional().record(null,q->{if(q.empty())return null;var moles=new HashMap<String,Double>();
            for(var n:q.list(List.<Map.Entry<String,Double>>of(),e->Map.entry(required(e.text(null),e,"charged compound"),e.f64(0))))if(moles.put(n.getKey(),n.getValue())!=null)throw q.invalid("duplicate charged compound "+n.getKey());
            double temperature=q.f64(0);return valid(q,"starting charge",()->new StartingCharge(moles,temperature));});
        var unitBoundary=f.name(PhysicalFluidTopology.UnitBoundary.class,PhysicalFluidTopology.UnitBoundary.NONE);
        required(position,f,"device position");required(kind,f,"device kind");required(facing,f,"device facing");required(geometry,f,"device geometry");required(spec,f,"device spec");
        if (!heat.isEmpty() && heat.getFirst().unit() == com.wormzjl.icheme.science.equipment.HeatSides.Unit.FIRED_HEATER
                && heat.getFirst().side() == com.wormzjl.icheme.science.equipment.HeatSides.Side.BURNER
                && kind != TopologyCompiler.Kind.RESERVOIR)
            throw f.invalid("registration " + id + ": furnace burner without a fuel receiver");
        if((kind==TopologyCompiler.Kind.PUMP||kind==TopologyCompiler.Kind.COMPRESSOR)&&ports.isEmpty())
            throw f.invalid("registration "+id+": a one-block "+kind.name().toLowerCase(Locale.ROOT)+", which this build no longer has");
        return valid(f,"registration "+id,()->new WorldTopologyLedger.Registration(new PhysicalFluidTopology.Device(id,position,kind,facing,geometry,control,ports,generatorEnabled,cutoff,filter,(int)joints,(int)slots,points,heat.isEmpty()?null:heat.getFirst(),suspendedBy,false,unitBoundary),spec,revision,charge));
    }
    /** A column's set points; an absorber's solvent flow, kg/s, after the optional mark (batch 2026-12-25-amine-absorption), written only when set. */
    static Fields setpoints(Fields q,com.wormzjl.icheme.science.plant.column.Setpoints s) {
        q.f64(s.designFeedRate()).f64(s.feedRate()).f64(s.condenserTemperature()).f64(s.refluxRatio()).f64(s.reboilerPerFeed())
                .doubles(s.steamPerFeed()).doubles(s.drawsPerFeed()).doubles(s.pumparoundsPerFeed());
        return s.solventFlow()>0?q.f64(s.solventFlow()):q;
    }
    static com.wormzjl.icheme.science.plant.column.Setpoints setpoints(Record q) {
        double design=q.f64(0),rate=q.f64(0),condenser=q.f64(0),reflux=q.f64(0),reboiler=q.f64(0);
        var steam=q.doubles(new double[0]);var draws=q.doubles(new double[0]);var pumparounds=q.doubles(new double[0]);double solvent=q.optional().f64(0);
        return valid(q,"column setpoints",()->new com.wormzjl.icheme.science.plant.column.Setpoints(design,rate,condenser,reflux,reboiler,steam,draws,pumparounds,solvent));
    }
    static void account(Fields f,com.wormzjl.icheme.science.plant.column.ColumnCycle.Account a){f.doubles(a.moles()).f64(a.energy());}
    static com.wormzjl.icheme.science.plant.column.ColumnCycle.Account account(Record f) {
        var moles=f.doubles(null);double energy=f.f64(0);required(moles,f,"account moles");
        return valid(f,"column account",()->new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(moles,energy));
    }
    /** What a unit holds at a nozzle or in its vessel: the account, its inert solids and its tags by id. */
    static void held(Fields q,DesalterUnit.Held h){q.record(a->account(a,h.account()));solids(q,Solid.of(h.solids()));tags(q,h.tags()==null?null:h.tags().byId());}
    /** {@link #held(Fields, DesalterUnit.Held)} read; {@code what} names it in a refusal. */
    static DesalterUnit.Held held(Record q,String what) {
        var account=q.record(null,FluidFacts::account);required(account,q,what);var held=solids(q);var tags=tags(q);
        // An account holds inert solids only (an arrival's crystals melt into its moles): its saved record is the whole material.
        return valid(q,what,()->new DesalterUnit.Held(account,inventory(held,s->new com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial(s.id(),s.revision(),s.density(),s.heatCapacity(),null)),tags==null?null:new AccountTags(new TreeMap<>(tags))));
    }
    /** A heat side's unit (schema 5): its unit and side by name, area, partner, control and heat in transit; an air cooler's fans (schema 11). */
    private static void heatUnit(Fields f,HeatUnit h) {
        var c=h.control();
        f.name(h.unit()).name(h.side()).f64(h.area()).count(h.partner()).record(q->q.name(c.mode()).f64(c.target()).f64(c.lowLimit()).f64(c.share())).f64(h.transitJoule())
                .count(h.fanCount()).name(h.exchangerType()).name(h.exchangerBypass())
                .record(q->q.name(h.trim().mode()).f64(h.trim().target()).f64(h.trim().lowLimit()).f64(h.trim().share()));
    }
    private static HeatUnit heatUnit(Record f) {
        var unit=f.name(com.wormzjl.icheme.science.equipment.HeatSides.Unit.class,null);var side=f.name(com.wormzjl.icheme.science.equipment.HeatSides.Side.class,null);double area=f.f64(0);long partner=f.count(0);
        var control=f.record(HeatUnit.Control.OFF,q->{var mode=q.name(HeatUnit.Mode.class,HeatUnit.Mode.OFF);double target=q.f64(0),lowLimit=q.f64(0),share=q.f64(0);
            return valid(q,"heat unit control",()->new HeatUnit.Control(mode,target,lowLimit,share));});
        double transit=f.f64(0);
        long fans=f.count(0);
        required(unit,f,"heat unit");required(side,f,"heat unit side");
        if(fans>HeatUnit.MAXIMUM_FANS)throw f.invalid("heat unit fans "+fans);
        var type=f.name(com.wormzjl.icheme.science.equipment.ExchangerType.class,com.wormzjl.icheme.science.equipment.ExchangerType.STANDARD);
        var bypass=required(f.name(com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass.class,null),f,"heat unit bypass layout");
        var trim=f.record(HeatUnit.Control.OFF,q->{
            var mode=q.name(HeatUnit.Mode.class,HeatUnit.Mode.OFF);double target=q.f64(0),lowLimit=q.f64(0),share=q.f64(0);
            return valid(q,"exchanger bypass trim",()->new HeatUnit.Control(mode,target,lowLimit,share));
        });
        return valid(f,"heat unit",()->new HeatUnit(unit,side,area,partner,control,transit,(int)fans,type,bypass,trim));
    }
    /**
     * A vessel's geometry. Appended inside schema 37 after the optional mark (batch 2026-12-09-boiler-revision, D3): its
     * internals' band, {@code internalsLow} and {@code internalsHigh} (m) and {@code internalsShare}, written only where it has
     * internals; absent, none (a vessel as before). The form {@code HORIZONTAL_CYLINDER} (a shell boiler's flat-ended shell)
     * is a constant appended to the form's enum, saved by name.
     */
    private static void geometry(Fields f,com.wormzjl.icheme.science.fluid.network.VesselGeometry g){f.name(g.form()).f64(g.capacity()).f64(g.height()).f64(g.diameter()).f64(g.length()).f64(g.bootDiameter()).f64(g.bootLength()).bool(g.demister());
        if(g.internals())f.f64(g.internalsLow()).f64(g.internalsHigh()).f64(g.internalsShare());}
    private static com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry(Record f){var form=f.name(com.wormzjl.icheme.science.fluid.network.VesselGeometry.Form.class,null);double capacity=f.f64(0),height=f.f64(0),d=f.f64(0),l=f.f64(0),bd=f.f64(0),bl=f.f64(0);boolean demister=f.bool(false);
        double low=f.optional().f64(0),high=f.f64(0),share=f.f64(0);
        return valid(f,"vessel geometry",()->new com.wormzjl.icheme.science.fluid.network.VesselGeometry(form,capacity,height,d,l,bd,bl,demister,low,high,share));}
    private static void control(Fields f,FlowControl control) {
        switch(control) {
            case FlowControl.Passive ignored->f.text("passive").f64(0).f64(0).bool(false).f64(0);
            case FlowControl.Pump pump->f.text("pump").f64(pump.requestedVolumeFlow()).f64(pump.maximumAddedPressure()).bool(pump.enabled()).f64(0);
            case FlowControl.Compressor compressor->f.text("compressor").f64(compressor.requestedVolumeFlow()).f64(compressor.maximumPressureRatio()).bool(compressor.enabled()).f64(0).f64(compressor.setFlow()).f64(compressor.setPressure());
            // Schema 10 (W3): a casing on its curve, its set points, switch and law; its speed is its train's, a slice input.
            // Schema 19: a vacuum pump's law, its capacity in the rated flow's place, its rated speed in the pump's, then its type.
            case FlowControl.Machine machine when machine.law() instanceof com.wormzjl.icheme.science.machine.VacuumPump law->
                f.text("machine").f64(machine.setFlow()).f64(machine.setPressure()).bool(machine.enabled()).f64(0)
                        .record(q->q.text("vacuum_pump").f64(law.capacity()).f64(0).f64(0).f64(law.ratedSpeed()).name(law.type()));
            // Schema 28 (batch 2026-11-15-supercritical-fluids, S8): a plunger pump's law, before the generic case, which would
            // save it as a centrifugal pump: its displacement, relief rise, efficiency and rated speed in the four fields.
            case FlowControl.Machine machine when machine.law() instanceof com.wormzjl.icheme.science.machine.PlungerPump law->
                f.text("machine").f64(machine.setFlow()).f64(machine.setPressure()).bool(machine.enabled()).f64(0)
                        .record(q->q.text("plunger_pump").f64(law.displacement()).f64(law.reliefRise()).f64(law.efficiency()).f64(law.ratedSpeed()));
            case FlowControl.Machine machine->{var law=machine.law();
                f.text("machine").f64(machine.setFlow()).f64(machine.setPressure()).bool(machine.enabled()).f64(0)
                        .record(q->q.text(law.liquid()?"centrifugal_pump":"centrifugal_compressor").f64(law.ratedFlow()).f64(law.ratedHead()).f64(law.efficiency())
                                .f64(law instanceof com.wormzjl.icheme.science.machine.CentrifugalPump pump?pump.ratedSpeed():0));}
            // Schema 17 (batch 2026-11-10-steam-ejector-flow): a steam ejector set, its suction's bore (m); its motive is a slice input.
            case FlowControl.Ejector ejector->f.text("ejector").f64(ejector.design().suction()).f64(0).bool(true).f64(0);
            // Schema 10 (W3): a steam turbine's rated power and isentropic efficiency.
            case FlowControl.Turbine turbine->f.text("turbine").f64(0).f64(0).bool(true).f64(0).f64(turbine.design().ratedPower()).f64(turbine.design().efficiency());
            case FlowControl.PressureValve valve->f.text("pressure_valve").f64(0).f64(0).bool(false).f64(valve.targetPressure());
            case FlowControl.ControlValve valve->{f.text("control_valve").f64(0).f64(0).bool(false).f64(valve.targetPressure()).name(valve.source());f.list(valve.sensor()==null?List.<java.util.UUID>of():List.of(valve.sensor()),FluidFacts::uuid).i64(valve.revision()).f64(valve.massTarget()).f64(valve.volumeTarget());}
        }
    }
    private static FlowControl control(Record f) {
        String kind=f.text("passive");double flow=f.f64(0),limit=f.f64(0);boolean enabled=f.bool(true);double target=f.f64(0);
        return valid(f,"control",()->switch(kind) {
            case "passive"->new FlowControl.Passive();
            case "pump"->new FlowControl.Pump(flow,limit,enabled);
            case "compressor"->new FlowControl.Compressor(flow,limit,enabled,f.f64(0),f.f64(0));
            case "pressure_valve"->new FlowControl.PressureValve(target);
            case "control_valve"->{var source=f.name(FlowControl.ValveSource.class,null);var sensor=f.list(List.of(),FluidFacts::uuid);long revision=f.i64(0);if(sensor.size()>1)throw f.invalid("multiple control sources");double mass=f.f64(1),volume=f.f64(.01);yield new FlowControl.ControlValve(source,target,mass,volume,sensor.isEmpty()?null:sensor.getFirst(),revision);}
            case "machine"->{var law=f.record(null,q->{var type=q.text("");double rated=q.f64(0),head=q.f64(0),efficiency=q.f64(0),rpm=q.f64(0);
                    return switch(type){case "centrifugal_pump"->new com.wormzjl.icheme.science.machine.CentrifugalPump(rated,head,efficiency,rpm);
                        case "centrifugal_compressor"->new com.wormzjl.icheme.science.machine.CentrifugalCompressor(rated,head,efficiency);
                        case "vacuum_pump"->{var vacuum=q.name(com.wormzjl.icheme.science.machine.VacuumPump.Type.class,null);if(vacuum==null)throw q.invalid("a vacuum pump without its type");
                            yield new com.wormzjl.icheme.science.machine.VacuumPump(vacuum,rated,rpm);}
                        case "plunger_pump"->new com.wormzjl.icheme.science.machine.PlungerPump(rated,head,rpm);
                        default->throw q.invalid("unknown machine law "+type);};});
                if(law==null)throw f.invalid("a machine without its law");
                yield new FlowControl.Machine(law,0,enabled,flow,limit);}
            case "turbine"->{double power=f.f64(0),efficiency=f.f64(0);yield new FlowControl.Turbine(new com.wormzjl.icheme.science.machine.SteamTurbine(power,efficiency));}
            case "ejector"->new FlowControl.Ejector(new com.wormzjl.icheme.science.machine.SteamEjector(flow));
            default->throw new IllegalArgumentException("unknown control "+kind);
        });
    }
    /**
     * The topology unit's state: its queued events, each with the registrations it would install; then the running column
     * units' engine state ({@link ColumnUnit.State}), by unit; then the held devices of {@code active} and the held shaft
     * parts (W5c C1), by identity. An
     * event lists, after its recovery, the edits whose replacement is held. Holding is state (decision S11, batch
     * 2026-11-03-save-corruption): a registration's facts never carry it. A checkpoint written before the column states, or
     * before holding, has none.
     */
    static byte[] topologyState(List<WorldTopologyLedger.Event> events,Map<Long,ColumnUnit> columns){return topologyState(events,columns,Map.of());}
    /** {@code shafts}: the shaft units whose engine state (a driver's speed, W3) is kept, after the column states. */
    static byte[] topologyState(List<WorldTopologyLedger.Event> events,Map<Long,ColumnUnit> columns,Map<Long,ShaftUnit> shafts){return topologyState(events,columns,shafts,Map.of());}
    /** {@code active}: the registrations whose hold (registry first, decision S11) is kept, after the shaft states. */
    static byte[] topologyState(List<WorldTopologyLedger.Event> events,Map<Long,ColumnUnit> columns,Map<Long,ShaftUnit> shafts,Map<Long,WorldTopologyLedger.Registration> active) {
        return topologyState(events,columns,shafts,active,Map.of());
    }
    /** {@code desalters}: the desalter units whose cycle state ({@link DesalterUnit.State}) is kept, after the held devices (state format 56). */
    static byte[] topologyState(List<WorldTopologyLedger.Event> events,Map<Long,ColumnUnit> columns,Map<Long,ShaftUnit> shafts,Map<Long,WorldTopologyLedger.Registration> active,Map<Long,DesalterUnit> desalters) {
        return topologyState(events,columns,shafts,active,desalters,Map.of());
    }
    /** {@code boilers}: the boiler units whose cycle state ({@link BoilerUnit.State}) is kept, after the desalters' (state format 57, steam generation batch WP3). */
    static byte[] topologyState(List<WorldTopologyLedger.Event> events,Map<Long,ColumnUnit> columns,Map<Long,ShaftUnit> shafts,Map<Long,WorldTopologyLedger.Registration> active,Map<Long,DesalterUnit> desalters,Map<Long,BoilerUnit> boilers) {
        return topologyState(events,columns,shafts,active,desalters,boilers,Map.of());
    }
    /** {@code towers}: the tower units whose cycle state ({@link TowerUnit.State}) is kept, after the boilers' (state format 57, steam generation batch WP7). */
    static byte[] topologyState(List<WorldTopologyLedger.Event> events,Map<Long,ColumnUnit> columns,Map<Long,ShaftUnit> shafts,Map<Long,WorldTopologyLedger.Registration> active,Map<Long,DesalterUnit> desalters,Map<Long,BoilerUnit> boilers,Map<Long,TowerUnit> towers) {
        return topologyState(events,columns,shafts,active,desalters,boilers,towers,Map.of(),Map.of(),Map.of(),Map.of());
    }
    /** {@code reactors}: the trickle-bed reactor units whose cycle state ({@link ReactorUnit.State}) is kept, after the towers' (state format 58, batch 2026-12-11-catalyst-trickle-bed W2.9); {@code purifiers}: the gas purifier units' ({@link PurifierUnit.State}), after them inside format 58; {@code storages}: the storage tanks' ({@link StorageUnit.State}), after them (state format 62, batch 2026-12-25-amine-absorption). */
    static byte[] topologyState(List<WorldTopologyLedger.Event> events,Map<Long,ColumnUnit> columns,Map<Long,ShaftUnit> shafts,Map<Long,WorldTopologyLedger.Registration> active,Map<Long,DesalterUnit> desalters,Map<Long,BoilerUnit> boilers,Map<Long,TowerUnit> towers,Map<Long,ReactorUnit> reactors,Map<Long,PurifierUnit> purifiers,Map<Long,StorageUnit> storages,Map<Long,CheckUnit> checks) {
        var standing=new ArrayList<CheckUnit>();for(var u:checks.values())if(u.state()!=null)standing.add(u);standing.sort(Comparator.comparingLong(CheckUnit::id));
        var storing=new ArrayList<StorageUnit>();for(var u:storages.values())if(u.state()!=null)storing.add(u);storing.sort(Comparator.comparingLong(StorageUnit::id));
        var purifying=new ArrayList<PurifierUnit>();for(var u:purifiers.values())if(u.state()!=null)purifying.add(u);purifying.sort(Comparator.comparingLong(PurifierUnit::id));
        var reacting=new ArrayList<ReactorUnit>();for(var u:reactors.values())if(u.state()!=null)reacting.add(u);reacting.sort(Comparator.comparingLong(ReactorUnit::id));
        var cooling=new ArrayList<TowerUnit>();for(var u:towers.values())if(u.state()!=null)cooling.add(u);cooling.sort(Comparator.comparingLong(TowerUnit::id));
        var boiling=new ArrayList<BoilerUnit>();for(var u:boilers.values())if(u.state()!=null)boiling.add(u);boiling.sort(Comparator.comparingLong(BoilerUnit::id));
        var cycles=new ArrayList<DesalterUnit>();for(var u:desalters.values())if(u.state()!=null)cycles.add(u);cycles.sort(Comparator.comparingLong(DesalterUnit::id));
        var states=new ArrayList<ColumnUnit>();for(var u:columns.values())if(u.state()!=null)states.add(u);states.sort(Comparator.comparingLong(ColumnUnit::id));
        var speeds=new ArrayList<ShaftUnit>();for(var u:shafts.values())if(u.state()!=null)speeds.add(u);speeds.sort(Comparator.comparingLong(ShaftUnit::id));
        var held=new ArrayList<Long>();for(var r:active.values())if(r.device().held())held.add(r.device().id());for(var u:shafts.values())if(u.held())held.add(u.id());Collections.sort(held);
        return section(f->f.list(events,(q,event)->{uuid(q,event.id());q.count(event.tick());
            q.list(event.edits(),(e,edit)->{
                e.count(edit.id()).list(edit.replacement()==null?List.<WorldTopologyLedger.Registration>of():List.of(edit.replacement()),FluidFacts::registration);
                if(edit.rupture())e.bool(true);
            });
            var touched=new ArrayList<>(event.touched());Collections.sort(touched);q.list(touched,(t,id)->t.count(id));
            var recovery=event.recovery();
            q.list(recovery==null?List.<WorldTopologyLedger.Recovery>of():List.of(recovery),(r,v)->r.count(v.filterId()).list(v.player()==null?List.<UUID>of():List.of(v.player()),FluidFacts::uuid));
            q.list(event.edits().stream().filter(edit->edit.replacement()!=null&&edit.replacement().device().held()).map(WorldTopologyLedger.Edit::id).toList(),(h,id)->h.count(id));
        }).list(states,(q,u)->columnState(q.count(u.id()),u.state()))
          .list(speeds,(q,u)->shaftState(q.count(u.id()),u.state())).list(held,(q,id)->q.count(id))
          .list(cycles,(q,u)->desalterState(q.count(u.id()),u.state()))
          .list(boiling,(q,u)->boilerState(q.count(u.id()),u.state()))
          .list(cooling,(q,u)->towerState(q.count(u.id()),u.state()))
          .list(reacting,(q,u)->reactorState(q.count(u.id()),u.state()))
          .list(purifying,(q,u)->purifierState(q.count(u.id()),u.state()))
          .list(storing,(q,u)->storageState(q.count(u.id()),u.state()))
          .list(standing,(q,u)->checkState(q.count(u.id()),u.state())));
    }
    static byte[] events(List<WorldTopologyLedger.Event> events){return topologyState(events,Map.of());}
    /**
     * A topology unit's state: its events, the column states that validate (one that does not is dropped: that unit solves
     * again), the shaft drivers' speeds (W3), and the identities of its held devices and shaft parts.
     */
    record TopologyState(List<WorldTopologyLedger.Event> events,Map<Long,ColumnUnit.State> columns,Map<Long,ShaftUnit.State> shafts,Set<Long> held,Map<Long,DesalterUnit.State> desalters,Map<Long,BoilerUnit.State> boilers,Map<Long,TowerUnit.State> towers,Map<Long,ReactorUnit.State> reactors,Map<Long,PurifierUnit.State> purifiers,Map<Long,StorageUnit.State> storages,Map<Long,CheckUnit.State> checks) {
        TopologyState(List<WorldTopologyLedger.Event> events,Map<Long,ColumnUnit.State> columns,Map<Long,ShaftUnit.State> shafts,Set<Long> held,Map<Long,DesalterUnit.State> desalters,Map<Long,BoilerUnit.State> boilers){this(events,columns,shafts,held,desalters,boilers,Map.of());}
        TopologyState(List<WorldTopologyLedger.Event> events,Map<Long,ColumnUnit.State> columns,Map<Long,ShaftUnit.State> shafts,Set<Long> held,Map<Long,DesalterUnit.State> desalters,Map<Long,BoilerUnit.State> boilers,Map<Long,TowerUnit.State> towers){this(events,columns,shafts,held,desalters,boilers,towers,Map.of(),Map.of(),Map.of(),Map.of());}
    }
    static TopologyState topologyState(byte[] data,int offset,int length) {
        return readState(data,offset,length,"state of the topology unit",f->{
            var events=f.list(List.<WorldTopologyLedger.Event>of(),q->{
                var id=required(uuid(q),q,"event identity");long tick=q.count(0);
                var edits=q.list(List.of(),e->{long device=e.count(0);var replacement=e.list(List.of(),FluidFacts::registration);if(replacement.size()>1)throw e.invalid("two replacements");
                    boolean rupture=e.bool(false);return valid(e,"edit",()->new WorldTopologyLedger.Edit(device,replacement.isEmpty()?null:replacement.getFirst(),rupture));});
                var touched=new HashSet<Long>();for(long t:q.list(List.<Long>of(),t->t.count(0)))if(!touched.add(t))throw q.invalid("duplicate touched device");
                var recovery=q.list(List.of(),r->{long filter=r.count(0);var player=r.list(List.of(),FluidFacts::uuid);return valid(r,"recovery",()->new WorldTopologyLedger.Recovery(filter,player.isEmpty()?null:player.getFirst()));});
                var holding=new HashSet<Long>();for(long h:q.list(List.<Long>of(),h->h.count(0)))if(!holding.add(h))throw q.invalid("duplicate held edit");
                var held=new ArrayList<WorldTopologyLedger.Edit>(edits.size());
                for(var edit:edits) {
                    if(!holding.remove(edit.id())){held.add(edit);continue;}
                    var r=edit.replacement();if(r==null)throw q.invalid("a held removal of "+edit.id());
                    held.add(valid(q,"held edit",()->new WorldTopologyLedger.Edit(edit.id(),new WorldTopologyLedger.Registration(r.device().withHeld(true),r.spec(),r.revision(),r.charge()))));
                }
                if(!holding.isEmpty())throw q.invalid("held edits of no edit "+holding);
                return valid(q,"event",()->new WorldTopologyLedger.Event(id,tick,held,touched,recovery.isEmpty()?null:recovery.getFirst()));
            });
            var columns=new HashMap<Long,ColumnUnit.State>();
            for(var entry:f.list(List.<Map.Entry<Long,ColumnUnit.State>>of(),q->{long id=q.count(0);var state=columnState(q);return new AbstractMap.SimpleEntry<>(id,state);}))
                if(entry.getValue()!=null&&columns.put(entry.getKey(),entry.getValue())!=null)throw new IllegalArgumentException("Invalid saved topology state: duplicate column unit "+entry.getKey());
            // W3: a driver's speed; one that does not validate is dropped and its train starts at its set speed.
            var shafts=new HashMap<Long,ShaftUnit.State>();
            for(var entry:f.list(List.<Map.Entry<Long,ShaftUnit.State>>of(),q->{long id=q.count(0);double speed=q.f64(0),previous=q.f64(Double.NaN),measured=q.f64(Double.NaN);
                    ShaftUnit.State state;try{state=new ShaftUnit.State(speed,previous,measured);}catch(IllegalArgumentException invalid){state=null;}return new AbstractMap.SimpleEntry<>(id,state);}))
                if(entry.getValue()!=null&&shafts.put(entry.getKey(),entry.getValue())!=null)throw new IllegalArgumentException("Invalid saved topology state: duplicate shaft unit "+entry.getKey());
            var held=new HashSet<Long>();for(long id:f.list(List.<Long>of(),q->q.count(0)))if(!held.add(id))throw f.invalid("duplicate held device "+id);
            // State format 56 (batch 2026-11-26-desalter-unit): each desalter unit's cycle state; one that does not validate is
            // dropped, and that unit starts its cycles again (its accounts and contents are facts).
            var desalters=new HashMap<Long,DesalterUnit.State>();
            for(var entry:f.list(List.<Map.Entry<Long,DesalterUnit.State>>of(),q->{long id=q.count(0);return new AbstractMap.SimpleEntry<>(id,desalterState(q));}))
                if(entry.getValue()!=null&&desalters.put(entry.getKey(),entry.getValue())!=null)throw new IllegalArgumentException("Invalid saved topology state: duplicate desalter unit "+entry.getKey());
            // State format 57 (steam generation batch, WP3): each boiler unit's cycle state, after the desalters'; one that does
            // not validate is dropped, and that unit starts its cycles again (its accounts, contents and scale are facts).
            var boilers=new HashMap<Long,BoilerUnit.State>();
            for(var entry:f.list(List.<Map.Entry<Long,BoilerUnit.State>>of(),q->{long id=q.count(0);return new AbstractMap.SimpleEntry<>(id,boilerState(q));}))
                if(entry.getValue()!=null&&boilers.put(entry.getKey(),entry.getValue())!=null)throw new IllegalArgumentException("Invalid saved topology state: duplicate boiler unit "+entry.getKey());
            // State format 57 (WP7): each tower unit's cycle state, after the boilers'; one that does not validate is dropped.
            var towers=new HashMap<Long,TowerUnit.State>();
            for(var entry:f.list(List.<Map.Entry<Long,TowerUnit.State>>of(),q->{long id=q.count(0);return new AbstractMap.SimpleEntry<>(id,towerState(q));}))
                if(entry.getValue()!=null&&towers.put(entry.getKey(),entry.getValue())!=null)throw new IllegalArgumentException("Invalid saved topology state: duplicate tower unit "+entry.getKey());
            // State format 58: each reactor unit's cycle state, after the towers';
            // one that does not validate is dropped, and that unit starts its cycles again (its accounts and zones are facts).
            var reactors=new HashMap<Long,ReactorUnit.State>();
            for(var entry:f.list(List.<Map.Entry<Long,ReactorUnit.State>>of(),q->{long id=q.count(0);return new AbstractMap.SimpleEntry<>(id,reactorState(q));}))
                if(entry.getValue()!=null&&reactors.put(entry.getKey(),entry.getValue())!=null)throw new IllegalArgumentException("Invalid saved topology state: duplicate reactor unit "+entry.getKey());
            // Appended inside format 58 (batch 2026-12-23-test-world-hydroprocessing, PG): each gas purifier unit's cycle state; a state that
            // ends before it holds none, and one that does not validate is dropped (its accounts are facts).
            var purifiers=new HashMap<Long,PurifierUnit.State>();
            for(var entry:f.optional().list(List.<Map.Entry<Long,PurifierUnit.State>>of(),q->{long id=q.count(0);return new AbstractMap.SimpleEntry<>(id,purifierState(q));}))
                if(entry.getValue()!=null&&purifiers.put(entry.getKey(),entry.getValue())!=null)throw new IllegalArgumentException("Invalid saved topology state: duplicate purifier unit "+entry.getKey());
            // State format 62 (batch 2026-12-25-amine-absorption): each storage tank's cycle state, after the purifiers'; one that does not
            // validate is dropped, and that tank starts its cycles again (its contents are facts).
            var storages=new HashMap<Long,StorageUnit.State>();
            for(var entry:f.list(List.<Map.Entry<Long,StorageUnit.State>>of(),q->{long id=q.count(0);return new AbstractMap.SimpleEntry<>(id,storageState(q));}))
                if(entry.getValue()!=null&&storages.put(entry.getKey(),entry.getValue())!=null)throw new IllegalArgumentException("Invalid saved topology state: duplicate storage unit "+entry.getKey());
            // State format 63 (batch 2026-12-25-amine-absorption): each check valve's cycle state, after the storage tanks'; one that does not
            // validate is dropped, and that valve stands shut until both its lines have told again (its stock is a fact).
            var checks=new HashMap<Long,CheckUnit.State>();
            for(var entry:f.list(List.<Map.Entry<Long,CheckUnit.State>>of(),q->{long id=q.count(0);return new AbstractMap.SimpleEntry<>(id,checkState(q));}))
                if(entry.getValue()!=null&&checks.put(entry.getKey(),entry.getValue())!=null)throw new IllegalArgumentException("Invalid saved topology state: duplicate check valve "+entry.getKey());
            return new TopologyState(events,columns,shafts,Set.copyOf(held),Map.copyOf(desalters),Map.copyOf(boilers),Map.copyOf(towers),Map.copyOf(reactors),Map.copyOf(purifiers),Map.copyOf(storages),Map.copyOf(checks));
        });
    }
    static List<WorldTopologyLedger.Event> events(byte[] data,int offset,int length){return topologyState(data,offset,length).events();}
    /**
     * A desalter unit's cycle state (batch 2026-11-26-desalter-unit, state format 56): its next cycle's tick; the job of the
     * table in force (a list of none or one) and of each table in flight; the interface's last sample (a list of none or one);
     * the accounts' logs. A job is its tick and the tick it applies at, its contents' compound list, moles, internal energy,
     * inert solids and tags by id, then its pressure, temperature guess, power and the five flows.
     */
    private static void desalterState(Fields f,DesalterUnit.State s) {
        f.i64(s.nextCycle()).list(s.inForce()==null?List.<DesalterUnit.Saved>of():List.of(s.inForce()),FluidFacts::desalterJob).list(s.pending(),FluidFacts::desalterJob)
         .list(s.sample()==null?List.<DesalterUnit.Sample>of():List.of(s.sample()),(q,x)->q.i64(x.tick()).f64(x.volume()).f64(x.decision()).f64(x.drawn()))
         .list(s.logs(),(q,e)->{q.name(e.nozzle()).i64(e.start()).i64(e.end()).bool(e.arrival()).doubles(e.moles()).f64(e.energy());solids(q,Solid.of(e.solids()));tags(q,e.tags()==null?null:e.tags().byId());q.f64(e.mass());});
    }
    /**
     * A storage tank's cycle state (batch 2026-12-25-amine-absorption, state format 62): its next cycle's tick; the job of the table in force and of the one in
     * flight (each a list of none or one: its tick, the tick it applies at, its contents' compound list, moles, internal energy, inert solids and tags by id, and
     * its temperature guess); the head over its foot; what its last cycle vented and spilled; what each nozzle may still give, in {@link StorageCut.Nozzle}
     * order; its nozzles' logs.
     */
    private static void storageState(Fields f,StorageUnit.State s) {
        f.i64(s.nextCycle()).list(s.inForce()==null?List.<StorageUnit.Saved>of():List.of(s.inForce()),FluidFacts::storageJob).list(s.pending()==null?List.<StorageUnit.Saved>of():List.of(s.pending()),FluidFacts::storageJob)
         .f64(s.head()).f64(s.vented()).f64(s.spilled()).list(s.allotted(),FluidFacts::held)
         .list(s.logs(),(q,e)->q.name(e.nozzle()).i64(e.start()).i64(e.end()).bool(e.arrival()).f64(e.mass()));
    }
    private static void storageJob(Fields q,StorageUnit.Saved j) {
        q.i64(j.tick()).i64(j.applyAt()).list(j.compounds(),(c,id)->c.text(id)).doubles(j.moles()).f64(j.energy());solids(q,Solid.of(j.solids()));tags(q,j.tags()==null?null:j.tags().byId());q.f64(j.temperatureGuess());
    }
    /** A storage tank's cycle state, or null where it does not validate (dropped: the tank starts its cycles again on its contents). */
    private static StorageUnit.State storageState(Record f) {
        long next=f.i64(0);
        var inForce=f.list(List.<StorageUnit.Saved>of(),FluidFacts::storageJob);var pending=f.list(List.<StorageUnit.Saved>of(),FluidFacts::storageJob);
        double head=f.f64(0),vented=f.f64(0),spilled=f.f64(0);var allotted=f.list(List.<DesalterUnit.Held>of(),q->held(q,"tank allotment"));
        var logs=f.list(List.<StorageUnit.Entry>of(),q->{var nozzle=q.name(StorageCut.Nozzle.class,null);long start=q.i64(0),end=q.i64(0);boolean arrival=q.bool(false);double mass=q.f64(0);
            try{return new StorageUnit.Entry(nozzle,start,end,arrival,mass);}catch(RuntimeException invalid){return null;}});
        if(inForce.size()>1||pending.size()>1||inForce.contains(null)||pending.contains(null)||logs.contains(null))return null;
        try{return new StorageUnit.State(next,inForce.isEmpty()?null:inForce.getFirst(),pending.isEmpty()?null:pending.getFirst(),head,allotted,vented,spilled,logs);}catch(RuntimeException invalid){return null;}
    }
    private static StorageUnit.Saved storageJob(Record q) {
        long tick=q.i64(0),applyAt=q.i64(0);var compounds=q.list(List.<String>of(),c->c.text(""));var moles=q.doubles(new double[0]);double energy=q.f64(0);
        var solids=inventory(solids(q),FluidFacts::plain);var tags=tags(q);double guess=q.f64(0);
        try{return new StorageUnit.Saved(tick,applyAt,compounds,moles,energy,solids,tags==null?null:new AccountTags(new TreeMap<>(tags)),guess);}catch(RuntimeException invalid){return null;}
    }
    /**
     * A check valve's cycle state (batch 2026-12-25-amine-absorption, state format 63): its next cycle's tick; the way it faced; its law (a list of none or
     * one: which side is told the flow, the two sides' resistances and held flows, the answer, what the upstream line reaches and the stock's pressure, the
     * two ports' offers, and the swings of its reading); what it took and gave since its last cycle; what its upstream and its downstream line last told
     * (each a list of none or one). A resistance or a slope that is not known is written as -1, an infinite one as -2, a pressure not known as 0.
     * An offer at a pressure no state is formed at does not validate.
     */
    private static void checkState(Fields f,CheckUnit.State s) {
        f.i64(s.nextCycle()).name(s.facing()).list(s.law()==null?List.<CheckLaw.State>of():List.of(s.law()),FluidFacts::checkLaw).f64(s.taken()).f64(s.given());
        for(var told:Arrays.asList(s.up(),s.down()))f.list(told==null?List.<PortAnswer>of():List.of(told),(q,a)->q.f64(a.flow()).f64(a.pressure()).f64(a.still()).f64(marked(a.slope())));
    }
    private static void checkLaw(Fields q,CheckLaw.State l) {
        var offer=l.offer();var swings=l.swings();
        q.bool(l.flowDown()).f64(marked(l.upR())).f64(marked(l.downR())).f64(l.upHeld()).f64(l.downHeld()).f64(Double.isNaN(l.pressure())?0:l.pressure()).f64(l.flow()).f64(l.reached()).f64(l.inlet())
         .f64(offer.voidPressure()).f64(offer.voidFlow()).f64(offer.givePressure()).f64(offer.giveFlow())
         .f64(swings.last()).f64(swings.turn()).f64(swings.swing()).i32(swings.way()).i32(swings.quiet()).i32(swings.restless());
    }
    private static double marked(double resistance){return Double.isNaN(resistance)?-1:Double.isInfinite(resistance)?-2:resistance;}
    private static double resistance(double marked){return marked==-1?Double.NaN:marked==-2?Double.POSITIVE_INFINITY:marked;}
    /** A check valve's cycle state, or null where it does not validate (dropped: its stock is a fact). */
    private static CheckUnit.State checkState(Record f) {
        long next=f.i64(0);var facing=f.name(PhysicalFluidTopology.Direction.class,null);var law=f.list(List.<CheckLaw.State>of(),FluidFacts::checkLaw);
        double taken=f.f64(0),given=f.f64(0);var up=f.list(List.<PortAnswer>of(),FluidFacts::portAnswer);var down=f.list(List.<PortAnswer>of(),FluidFacts::portAnswer);
        if(law.size()>1||up.size()>1||down.size()>1||law.contains(null)||up.contains(null)||down.contains(null))return null;
        try{return new CheckUnit.State(next,facing,law.isEmpty()?null:law.getFirst(),taken,given,up.isEmpty()?null:up.getFirst(),down.isEmpty()?null:down.getFirst());}catch(RuntimeException invalid){return null;}
    }
    private static CheckLaw.State checkLaw(Record q) {
        boolean flowDown=q.bool(true);double upR=resistance(q.f64(-1)),downR=resistance(q.f64(-1)),upHeld=q.f64(0),downHeld=q.f64(0),pressure=q.f64(0),flow=q.f64(0),reached=q.f64(0),inlet=q.f64(0);
        var offer=new CheckLaw.Offer(q.f64(0),q.f64(0),q.f64(0),q.f64(0));
        var swings=new CheckLaw.Swings(q.f64(0),q.f64(0),q.f64(0),q.i32(0),q.i32(0),q.i32(0));
        if(!offer.stands()||!(offer.voidFlow()>=0)||!(offer.giveFlow()>=0)||!(flow>=0)||upR<0||downR<0)return null;
        return new CheckLaw.State(flowDown,upR,downR,upHeld,downHeld,pressure>0?pressure:Double.NaN,flow,reached,inlet,offer,swings);
    }
    private static PortAnswer portAnswer(Record q) {
        double flow=q.f64(0),pressure=q.f64(0),still=q.f64(0),slope=resistance(q.f64(-1));
        try{return new PortAnswer(flow,pressure,still,slope);}catch(RuntimeException invalid){return null;}
    }
    /**
     * An adsorber set's cycle state (batch 2026-12-25-pressure-swing-adsorption, W2, state format 60): its next cycle's tick; the bed
     * cycle in force (a list of none or one): what it was computed for (the adsorbent's id and revision, the beds, their diameter and
     * the adsorbent's height, the held gases by id), the sequencer (its program in force and, a list of none or one, the one that
     * waits; what the beds held before, the feed taken, its time and temperature; the table; the equalizations' pressures; the place
     * in the cycle; a list of none or one, the table of a bed cycle that ends within the next booking; the unit's reservoir), the model bed (pressure, gas, loading, temperature, the first fill's temperature), the readings, the product's share, the feed's mass per mole of held gas and the product's enthalpy in the
     * bed cycle before; its accounts' logs.
     */
    private static void purifierState(Fields f,PurifierUnit.State s) {
        f.i64(s.nextCycle()).list(s.swing()==null?List.<PurifierUnit.Swing>of():List.of(s.swing()),FluidFacts::swing)
         .list(s.logs(),(q,e)->{q.name(e.nozzle()).i64(e.start()).i64(e.end()).bool(e.arrival()).doubles(e.moles()).f64(e.energy());solids(q,Solid.of(e.solids()));tags(q,e.tags()==null?null:e.tags().byId());q.f64(e.mass());});
    }
    private static void swing(Fields q,PurifierUnit.Swing s) {
        var b=s.basis();q.text(b.adsorbent()).text(b.revision()).i32(b.beds()).f64(b.diameter()).f64(b.height()).list(b.held(),(t,id)->t.text(id));
        var r=s.sequencer();program(q,r.program());q.list(r.pending()==null?List.<SwingSequencer.Program>of():List.of(r.pending()),FluidFacts::program);
        number(q.doubles(r.before()).doubles(r.taken()).f64(r.takenSeconds()),r.kelvin());
        table(q,r.table());q.doubles(r.eq()).f64(r.phase()).list(r.ended()==null?List.<SwingSequencer.Table>of():List.of(r.ended()),FluidFacts::table).f64(r.reservoir());
        var p=s.profile();q.f64(p.pressure()).doubles(p.gas()).doubles(p.loading()).doubles(p.kelvin()).f64(p.reference());
        var x=s.readings();q.f64(x.feedKelvin()).f64(x.flow()).f64(x.productEnthalpy());
        for(double reading:new double[]{x.productKelvin(),x.tailKelvin(),x.tailEnthalpy(),x.tailSlope(),x.purity(),x.recovery()})number(q,reading);
        q.f64(x.speed()).f64(x.lift()).f64(x.drop()).f64(x.hottest()).f64(x.volumes()).i64(x.steps());
        q.f64(s.share()).f64(s.kilograms()).f64(s.endedEnthalpy());
    }
    private static void table(Fields q,SwingSequencer.Table t) {
        number(q.name(t.mode()).doubles(t.yield()).doubles(t.held()).f64(t.cycleSeconds()).f64(t.perCycle()),t.productKelvin()).f64(t.reservoir()).f64(t.rise());
    }
    /** A number that may be none (NaN): an array of none or one. */
    private static Fields number(Fields q,double x){return q.doubles(Double.isNaN(x)?new double[0]:new double[]{x});}
    private static double number(Record q){var x=q.doubles(new double[0]);return x.length==0?Double.NaN:x[0];}
    private static void program(Fields q,SwingSequencer.Program p) {
        q.i32(p.beds()).i32(p.equalizations()).name(p.mode()).f64(p.adsorptionSeconds()).f64(p.volumes()).f64(p.purge()).f64(p.high()).f64(p.low());
    }
    /** A saved bed cycle, or null where it does not validate. */
    private static PurifierUnit.Swing swing(Record q) {
        String adsorbent=q.text(""),revision=q.text("");int beds=q.i32(0);double diameter=q.f64(0),height=q.f64(0);var held=q.list(List.<String>of(),t->t.text(""));
        var program=program(q);var pending=q.list(List.<SwingSequencer.Program>of(),FluidFacts::program);
        double[] none=new double[0],before=q.doubles(none),taken=q.doubles(none);double seconds=q.f64(0),kelvin=number(q);
        var table=table(q);double[] eq=q.doubles(none);double phase=q.f64(0);var ended=q.list(List.<SwingSequencer.Table>of(),FluidFacts::table);double reservoir=q.f64(0);
        double pressure=q.f64(0);double[] gas=q.doubles(none),loading=q.doubles(none),cells=q.doubles(none);double reference=q.f64(0);
        double feedKelvin=q.f64(0),flow=q.f64(0),productEnthalpy=q.f64(0),made=number(q),tailKelvin=number(q),tailEnthalpy=number(q),tailSlope=number(q),purity=number(q),recovery=number(q),
                speed=q.f64(0),lift=q.f64(0),drop=q.f64(0),hottest=q.f64(0),volumes=q.f64(0);long steps=q.i64(0);
        double share=q.f64(0),kilograms=q.f64(0),endedEnthalpy=q.f64(0);
        if(program==null||pending.size()>1||pending.contains(null)||ended.size()>1||ended.contains(null))return null;
        try {
            return new PurifierUnit.Swing(new PurifierUnit.Basis(adsorbent,revision,beds,diameter,height,held),
                    new SwingSequencer.Saved(program,pending.isEmpty()?null:pending.getFirst(),before,taken,seconds,kelvin,table,eq,phase,ended.isEmpty()?null:ended.getFirst(),reservoir),
                    new SwingJob.Profile(pressure,gas,loading,cells,reference),
                    new SwingJob.Readings(feedKelvin,flow,productEnthalpy,made,tailKelvin,tailEnthalpy,tailSlope,purity,recovery,speed,lift,drop,hottest,volumes,steps),share,kilograms,endedEnthalpy);
        } catch(RuntimeException invalid){return null;}
    }
    private static SwingSequencer.Table table(Record q) {
        var mode=q.name(SwingSequencer.StepMode.class,null);double[] none=new double[0],yield=q.doubles(none),holds=q.doubles(none);double cycle=q.f64(0),perCycle=q.f64(0),productKelvin=number(q),reservoir=q.f64(0),rise=q.f64(0);
        try{return new SwingSequencer.Table(mode,yield,holds,cycle,perCycle,productKelvin,reservoir,rise);}catch(RuntimeException invalid){return null;}
    }
    private static SwingSequencer.Program program(Record q) {
        int beds=q.i32(0),equalizations=q.i32(0);var mode=q.name(SwingSequencer.StepMode.class,null);double seconds=q.f64(0),volumes=q.f64(0),purge=q.f64(0),high=q.f64(0),low=q.f64(0);
        try{return new SwingSequencer.Program(beds,equalizations,Objects.requireNonNull(mode),seconds,volumes,purge,high,low);}catch(RuntimeException invalid){return null;}
    }
    /** An adsorber set's cycle state, or null where it does not validate (dropped: the unit starts its bed cycles again on its holdup). */
    private static PurifierUnit.State purifierState(Record f) {
        long next=f.i64(0);
        var swings=f.list(List.<PurifierUnit.Swing>of(),FluidFacts::swing);
        var logs=f.list(List.<PurifierUnit.Entry>of(),q->{var nozzle=q.name(PurifierCut.Nozzle.class,null);long start=q.i64(0),end=q.i64(0);boolean arrival=q.bool(false);var moles=q.doubles(new double[0]);double energy=q.f64(0);
            var solids=inventory(solids(q),FluidFacts::plain);var tags=tags(q);double mass=q.f64(0);
            try{return new PurifierUnit.Entry(nozzle,start,end,arrival,moles,energy,solids,tags==null?null:new AccountTags(new TreeMap<>(tags)),mass);}catch(RuntimeException invalid){return null;}});
        if(swings.size()>1||swings.contains(null)||logs.contains(null))return null;
        return new PurifierUnit.State(next,swings.isEmpty()?null:swings.getFirst(),logs);
    }
    /**
     * A boiler unit's cycle state (steam generation batch, WP3, state format 57): its next cycle's tick; the level's and the
     * dissolved salts' last samples (each a list of none or one); the feed, firing and fuel plans in force; the last cycle's
     * credits' and takes' enthalpy over the cycle; the accounts' logs.
     */
    private static void boilerState(Fields f,BoilerUnit.State s) {
        f.i64(s.nextCycle()).list(s.level()==null?List.<BoilerUnit.Sample>of():List.of(s.level()),FluidFacts::boilerSample)
         .list(s.salts()==null?List.<BoilerUnit.Sample>of():List.of(s.salts()),FluidFacts::boilerSample)
         .f64(s.feed()).f64(s.firing()).f64(s.fuel()).f64(s.out()).f64(s.in())
         .list(s.logs(),(q,e)->{q.name(e.nozzle()).i64(e.start()).i64(e.end()).bool(e.arrival()).doubles(e.moles()).f64(e.energy());solids(q,Solid.of(e.solids()));tags(q,e.tags()==null?null:e.tags().byId());q.f64(e.mass());});
    }
    /**
     * A tower unit's cycle state (WP7, state format 57): its next cycle's tick; the makeup and blowdown rates in force; the
     * basin's sample at the last decision (a list of none or one: tick, seconds, liquid volume, liquid water, dissolved solids,
     * density); the makeup given and the dissolved solids taken since; the GIVE and OUT accounts' bases; and, appended by batch
     * 2026-12-23-tower-rest, the last credit to GIVE and to OUT (each a list of none or one; absent, none known).
     */
    private static void towerState(Fields f,TowerUnit.State s) {
        var x=s.sample();f.i64(s.nextCycle()).f64(s.makeup()).f64(s.blowdown())
         .list(x==null?List.<TowerControls.Sample>of():List.of(x),(q,v)->q.i64(v.tick()).f64(v.seconds()).f64(v.liquidVolume()).f64(v.liquidWater()).f64(v.salts()).f64(v.density()))
         .f64(s.given()).f64(s.taken()).f64(s.giveBasis()).f64(s.outBasis()).list(credit(s.giveCredit()),FluidFacts::held).list(credit(s.outCredit()),FluidFacts::held);
    }
    private static List<DesalterUnit.Held> credit(DesalterUnit.Held held){return held==null?List.of():List.of(held);}
    /** A tower unit's cycle state, or null where it does not validate (dropped: the unit starts its cycles again). */
    private static TowerUnit.State towerState(Record f) {
        long next=f.i64(0);double makeup=f.f64(Double.NaN),blowdown=f.f64(Double.NaN);
        var sample=f.list(List.<TowerControls.Sample>of(),q->new TowerControls.Sample(q.i64(0),q.f64(Double.NaN),q.f64(Double.NaN),q.f64(Double.NaN),q.f64(Double.NaN),q.f64(Double.NaN)));
        double given=f.f64(Double.NaN),taken=f.f64(Double.NaN),giveBasis=f.f64(Double.NaN),outBasis=f.f64(Double.NaN);
        var give=f.list(List.<DesalterUnit.Held>of(),q->held(q,"tower give credit"));var out=f.list(List.<DesalterUnit.Held>of(),q->held(q,"tower out credit"));
        if(sample.size()>1||give.size()>1||out.size()>1)return null;
        try{return new TowerUnit.State(next,makeup,blowdown,sample.isEmpty()?null:sample.getFirst(),given,taken,giveBasis,outBasis,give.isEmpty()?null:give.getFirst(),out.isEmpty()?null:out.getFirst());}catch(RuntimeException invalid){return null;}
    }
    /**
     * A reactor unit's cycle state (state format 58): its next cycle's tick; the job of the table in force (a list of none
     * or one) and of each table in flight ({@link #reactorJob}); the last non-urgent request's tick; its accounts' logs, each
     * its nozzle by name, start and end ticks, arrival flag and mass (kg); the last credit to the effluent then its moles, energy, inert
     * solids and tags by id, appended by batch 2026-12-23-test-world-hydroprocessing (absent, a mass alone).
     */
    private static void reactorState(Fields f,ReactorUnit.State s) {
        f.i64(s.nextCycle()).list(s.inForce()==null?List.<ReactorUnit.Job>of():List.of(s.inForce()),FluidFacts::reactorJob).list(s.pending(),FluidFacts::reactorJob).i64(s.lastAsked())
         .list(s.logs(),(q,e)->{q.name(e.nozzle()).i64(e.start()).i64(e.end()).bool(e.arrival()).f64(e.mass());if(e.moles()!=null){q.doubles(e.moles()).f64(e.energy());solids(q,Solid.of(e.solids()));tags(q,e.tags()==null?null:e.tags().byId());}});
    }
    /** A reactor table's job: its ticks, its compounds, its feed, hydrogen and quench flows, its zones ({@link ReactorFacts#zone}), its sets and its step hours. */
    private static void reactorJob(Fields q,ReactorUnit.Job j) {
        q.i64(j.tick()).i64(j.applyAt()).list(j.compounds(),(c,id)->c.text(id)).record(r->reactorFlow(r,j.feed())).record(r->reactorFlow(r,j.hydrogen())).list(j.quench(),FluidFacts::reactorFlow)
         .list(j.zones(),ReactorFacts::zone).f64(j.outletSet()).doubles(j.quenchSets()).f64(j.stepHours());
    }
    private static void reactorFlow(Fields q,ReactorUnit.Flow x){q.doubles(x.moles());tags(q,x.tags()==null?null:x.tags().byId());q.f64(x.energy());}
    private static ReactorUnit.Flow reactorFlow(Record q){var moles=q.doubles(new double[0]);var tags=tags(q);double energy=q.f64(0);return new ReactorUnit.Flow(moles,tags==null?null:new AccountTags(new TreeMap<>(tags)),energy);}
    private static ReactorUnit.Job reactorJob(Record q) {
        long tick=q.i64(0),applyAt=q.i64(0);var compounds=q.list(List.<String>of(),c->c.text(""));
        var feed=q.record(null,FluidFacts::reactorFlow);var hydrogen=q.record(null,FluidFacts::reactorFlow);var quench=q.list(List.<ReactorUnit.Flow>of(),FluidFacts::reactorFlow);
        var zones=q.list(List.<ReactorUnit.Zone>of(),ReactorFacts::zone);double outlet=q.f64(0);var sets=q.doubles(new double[0]);double hours=q.f64(0);
        return new ReactorUnit.Job(tick,applyAt,compounds,feed,hydrogen,quench,zones,outlet,sets,hours);
    }
    /** A reactor unit's cycle state, or null where it does not validate (dropped: the unit starts its cycles again). */
    private static ReactorUnit.State reactorState(Record f) {
        try {
            long next=f.i64(0);var inForce=f.list(List.<ReactorUnit.Job>of(),FluidFacts::reactorJob);var pending=f.list(List.<ReactorUnit.Job>of(),FluidFacts::reactorJob);long asked=f.i64(0);
            var logs=f.list(List.<ReactorUnit.Entry>of(),q->{var nozzle=q.name(ReactorCut.Nozzle.class,null);long start=q.i64(0),end=q.i64(0);boolean arrival=q.bool(false);double mass=q.f64(0);
                var moles=q.doubles(new double[0]);if(moles.length==0)return new ReactorUnit.Entry(nozzle,start,end,arrival,mass);
                double energy=q.f64(0);var solids=inventory(solids(q),FluidFacts::plain);var tags=tags(q);
                return new ReactorUnit.Entry(nozzle,start,end,arrival,mass,moles,energy,solids,tags==null?null:new AccountTags(new TreeMap<>(tags)));});
            if(inForce.size()>1)return null;
            return new ReactorUnit.State(next,inForce.isEmpty()?null:inForce.getFirst(),pending,asked,logs);
        } catch(RuntimeException invalid){return null;}
    }
    private static void boilerSample(Fields q,BoilerUnit.Sample x){q.i64(x.tick()).f64(x.value()).f64(x.decision()).f64(x.drawn());}
    /** A boiler unit's cycle state, or null where it does not validate (dropped: the unit starts its cycles again). */
    private static BoilerUnit.State boilerState(Record f) {
        long next=f.i64(0);
        var level=f.list(List.<BoilerUnit.Sample>of(),q->new BoilerUnit.Sample(q.i64(0),q.f64(Double.NaN),q.f64(Double.NaN),q.f64(Double.NaN)));
        var salts=f.list(List.<BoilerUnit.Sample>of(),q->new BoilerUnit.Sample(q.i64(0),q.f64(Double.NaN),q.f64(Double.NaN),q.f64(Double.NaN)));
        double feed=f.f64(0),firing=f.f64(0),fuel=f.f64(0),out=f.f64(0),in=f.f64(0);
        var logs=f.list(List.<BoilerUnit.Entry>of(),q->{var nozzle=q.name(BoilerCut.Nozzle.class,null);long start=q.i64(0),end=q.i64(0);boolean arrival=q.bool(false);var moles=q.doubles(new double[0]);double energy=q.f64(0);
            var solids=inventory(solids(q),FluidFacts::plain);var tags=tags(q);double mass=q.f64(0);
            try{return new BoilerUnit.Entry(nozzle,start,end,arrival,moles,energy,solids,tags==null?null:new AccountTags(new TreeMap<>(tags)),mass);}catch(RuntimeException invalid){return null;}});
        if(level.size()>1||salts.size()>1||logs.contains(null)||!Double.isFinite(feed+firing+fuel+out+in))return null;
        try{return new BoilerUnit.State(next,level.isEmpty()?null:level.getFirst(),salts.isEmpty()?null:salts.getFirst(),feed,firing,fuel,out,in,logs);}catch(RuntimeException invalid){return null;}
    }
    private static void desalterJob(Fields q,DesalterUnit.Saved j) {
        q.i64(j.tick()).i64(j.applyAt()).list(j.compounds(),(c,id)->c.text(id)).doubles(j.moles()).f64(j.energy());solids(q,Solid.of(j.solids()));tags(q,j.tags()==null?null:j.tags().byId());
        q.f64(j.pressure()).f64(j.temperatureGuess()).bool(j.powered()).f64(j.oilIn()).f64(j.oilOut()).f64(j.waterIn()).f64(j.waterOut()).f64(j.wash());
    }
    private static com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial plain(Solid s){return new com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial(s.id(),s.revision(),s.density(),s.heatCapacity(),null);}
    /** A desalter unit's cycle state, or null where it does not validate (dropped: the unit starts its cycles again). */
    private static DesalterUnit.State desalterState(Record f) {
        long next=f.i64(0);
        var inForce=f.list(List.<DesalterUnit.Saved>of(),FluidFacts::desalterJob);var pending=f.list(List.<DesalterUnit.Saved>of(),FluidFacts::desalterJob);
        var sample=f.list(List.<DesalterUnit.Sample>of(),q->new DesalterUnit.Sample(q.i64(0),q.f64(Double.NaN),q.f64(Double.NaN),q.f64(Double.NaN)));
        var logs=f.list(List.<DesalterUnit.Entry>of(),q->{var nozzle=q.name(DesalterCut.Nozzle.class,null);long start=q.i64(0),end=q.i64(0);boolean arrival=q.bool(false);var moles=q.doubles(new double[0]);double energy=q.f64(0);
            var solids=inventory(solids(q),FluidFacts::plain);var tags=tags(q);double mass=q.f64(0);
            try{return new DesalterUnit.Entry(nozzle,start,end,arrival,moles,energy,solids,tags==null?null:new AccountTags(new TreeMap<>(tags)),mass);}catch(RuntimeException invalid){return null;}});
        if(inForce.size()>1||sample.size()>1||inForce.contains(null)||pending.contains(null)||logs.contains(null))return null;
        try{return new DesalterUnit.State(next,inForce.isEmpty()?null:inForce.getFirst(),pending,sample.isEmpty()?null:sample.getFirst(),logs);}catch(RuntimeException invalid){return null;}
    }
    private static DesalterUnit.Saved desalterJob(Record q) {
        long tick=q.i64(0),applyAt=q.i64(0);var compounds=q.list(List.<String>of(),c->c.text(""));var moles=q.doubles(new double[0]);double energy=q.f64(0);
        var solids=inventory(solids(q),FluidFacts::plain);var tags=tags(q);
        double pressure=q.f64(0),guess=q.f64(0);boolean powered=q.bool(true);double oilIn=q.f64(0),oilOut=q.f64(0),waterIn=q.f64(0),waterOut=q.f64(0),wash=q.f64(0);
        try{return new DesalterUnit.Saved(tick,applyAt,compounds,moles,energy,solids,tags==null?null:new AccountTags(new TreeMap<>(tags)),pressure,guess,powered,oilIn,oilOut,waterIn,waterOut,wash);}catch(RuntimeException invalid){return null;}
    }
    /** A driver's state: its speed, then the slice before's speed and measure while each is known; an absent one reads as NaN (none yet). */
    private static void shaftState(Fields f,ShaftUnit.State s) {
        f.f64(s.speed());
        if(!Double.isFinite(s.previousSpeed()))return;
        f.f64(s.previousSpeed());
        if(Double.isFinite(s.previousMeasured()))f.f64(s.previousMeasured());
    }
    private static Fields columnState(Fields f,ColumnUnit.State s) {
        var t=s.table();var ref=t.reference();
        var held=new double[t.held().length];for(int i=0;i<held.length;i++)held[i]=t.held()[i]?1:0;
        return f.list(t.axis(),(q,id)->q.text(id))
                .list(t.products(),(q,p)->q.name(p.port()).count(p.index()).doubles(p.recovery()).f64(p.temperature()).f64(p.pressure()))
                .f64(t.reboilerPerFeed()).doubles(t.pumparoundPerFeed()).f64(t.condenserPerFeed())
                .record(q->q.doubles(ref.feedFractions()).f64(ref.feedEnthalpy()).f64(ref.enthalpySlope()).doubles(ref.steamRatios()).f64(ref.alpha()).record(p->setpoints(p,ref.setpoints())).f64(ref.feedTemperature()).doubles(ref.steamTemperatures()).doubles(ref.pumparounds()))
                .doubles(held).list(Arrays.asList(s.enthalpy()),(q,row)->q.doubles(row)).i64(s.tableTick()).i64(s.applied()).f64(s.solvedCondenser())
                .list(s.levels(),(q,l)->q.count(l.device()).i64(l.tick()).f64(l.held()).f64(l.rate()).f64(l.molarMass()))
                // WP7a (state format 54): each credit's solids and tags after its product.
                .list(s.credits(),(q,c)->{q.count(c.device()).i64(c.tick()).record(a->account(a,c.product()));solids(q,Solid.of(c.solids()));tags(q,c.tags()==null?null:c.tags().byId());})
                .f64(t.condenserWaterPerFeed()).f64(t.waterBelow()).doubles(t.airArea())
                .record(q->{var p=s.probes();if(p!=null)q.f64(p.topPressure()).f64(p.topTemperature()).f64(p.bottomPressure()).f64(p.bottomTemperature()).f64(p.refluxPressure()).f64(p.refluxTemperature()).f64(p.refluxPerFeed()).f64(p.vapourPerFeed());})
                .record(q->{var h=t.flood();q.f64(h.perFeed()).count(h.tray()).bool(h.vapourLimited()).f64(h.dryPascal()).f64(h.liquidPascal());})
                .doubles(t.pumparoundDraw())
                // WP7d (state format 54): the sump, its volume and the bottoms' molar volume (both 0: no site).
                .record(q->q.f64(t.sump().volume()).f64(t.sump().molarVolume()))
                // Batch 2026-12-25-amine-absorption (state format 59): what water trays' solve says beside the rows, its shares by the compounds they are of; none on oil trays.
                .list(t.solvent()==null?List.of():List.of(t.solvent()),(q,v)->{q.list(v.trays().names(),(p,id)->p.text(id)).list(Arrays.asList(v.bound()),(p,row)->p.doubles(row)).list(Arrays.asList(v.ionised()),(p,row)->p.doubles(row)).doubles(v.arriving()).list(Arrays.asList(v.leaving()),(p,row)->p.doubles(row))
                        .f64(v.strong().strongAnion()).f64(v.strong().strongCation()).bool(false).f64(v.oil()).bool(v.idle()).bool(v.unboiled()).f64(Double.isNaN(v.boiling())?0:v.boiling());var foam=v.foaming(); // boiling 0: none, as an absorber's
                    // F1b: what foamed the solvent the solve read, where its trays were rated.
                    if(foam!=null)q.f64(foam.oil()).f64(foam.salts()).f64(foam.degraded()).f64(foam.solids()).f64(foam.clean()).f64(foam.gasOil()).f64(foam.condensing());})
                // A2.5 (state format 59): an absorber's solvent as it entered, and whether its table is still the one before its first solve; none for every other column.
                .list(ref.solvent()==null?List.of():List.of(ref.solvent()),(q,v)->q.bool(t.untreated()).f64(v.ratio()).doubles(v.fractions()).f64(v.enthalpy()).f64(v.slope()).f64(v.temperature()).bool(v.trays()!=null).f64(v.limit()));
    }
    private static double[][] rows(Record f){return f.list(List.<double[]>of(),q->q.doubles(new double[0])).toArray(new double[0][]);}
    /** A column unit's engine state as saved, or null where it does not validate. */
    private static ColumnUnit.State columnState(Record f) {
        var axis=f.list(List.<String>of(),q->q.text(""));
        var products=f.list(List.<com.wormzjl.icheme.science.plant.column.SplitTable.Product>of(),q->{
            var port=q.name(com.wormzjl.icheme.science.plant.column.Port.class,null);long index=q.count(0);var recovery=q.doubles(new double[0]);double t=q.f64(0),p=q.f64(0);
            try{return new com.wormzjl.icheme.science.plant.column.SplitTable.Product(port,Math.toIntExact(index),recovery,t,p);}catch(RuntimeException invalid){return null;}});
        double reboiler=f.f64(0);var pa=f.doubles(new double[0]);double condenser=f.f64(0);
        var reference=f.record(null,q->{var z=q.doubles(new double[0]);double h=q.f64(0),slope=q.f64(0);var steam=q.doubles(new double[0]);double alpha=q.f64(0);
            var setpoints=q.record(null,p->{try{return setpoints(p);}catch(IllegalArgumentException invalid){return null;}});double feedT=q.f64(Double.NaN);var steamT=q.doubles(new double[0]);
            // The pumparound duties it was solved at (batch 2026-11-17-column-cold-feed, L4): a state written before them was solved at its set points'.
            var duties=q.doubles(null);
            try{return duties==null?new com.wormzjl.icheme.science.plant.column.SplitTable.Reference(z,h,slope,steam,alpha,setpoints,feedT,steamT)
                    :new com.wormzjl.icheme.science.plant.column.SplitTable.Reference(z,h,slope,steam,alpha,setpoints,feedT,steamT,duties);}catch(RuntimeException invalid){return null;}});
        var held=f.doubles(new double[0]);var enthalpy=f.list(List.<double[]>of(),q->q.doubles(new double[0])).toArray(new double[0][]);long tableTick=f.i64(0),applied=f.i64(0);double solved=f.f64(0);
        var levels=f.list(List.<ColumnUnit.State.Level>of(),q->{long device=q.count(0),tick=q.i64(0);double amount=q.f64(0),rate=q.f64(0),molar=q.f64(0);return new ColumnUnit.State.Level(device,tick,amount,rate,molar);});
        var credits=f.list(List.<ColumnUnit.State.Credit>of(),q->{long device=q.count(0),tick=q.i64(0);
            var product=q.record(null,a->{try{return account(a);}catch(IllegalArgumentException invalid){return null;}});
            // WP7a: its solids and tags (a state written before them: none, and the default profile on its moles).
            var solids=inventory(solids(q),s->new com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial(s.id(),s.revision(),s.density(),s.heatCapacity(),null));var tags=tags(q);
            if(product==null)return null;
            try{return new ColumnUnit.State.Credit(device,tick,product,solids,tags==null?null:new AccountTags(new TreeMap<>(tags)));}catch(IllegalArgumentException invalid){return null;}});
        // The water's share of the condenser duty (COOLER_MODEL_PLAN.md section 6): a state written before it, the whole duty.
        double water=f.f64(condenser);
        // Where a booking difference goes (C1b): a state written before it follows the water's share.
        double below=f.f64(Double.NaN);
        // The air condenser's surface per feed at each fan step (U2): a state written before it has no air the world models.
        var air=f.doubles(new double[0]);
        var probes=f.record(null,q->{try{return new ColumnUnit.Probes(q.f64(0),q.f64(0),q.f64(0),q.f64(0),q.f64(0),q.f64(0),q.f64(-1),q.f64(-1));}catch(IllegalArgumentException invalid){return null;}});
        // The table's hydraulics (batch 2026-11-10-column-failure-modes, W3): a state written before them is dropped, and that unit solves again.
        var flood=f.record(null,q->{double per=q.f64(-1);long tray=q.count(-1);boolean vapour=q.bool(true);double dry=q.f64(-1),liquid=q.f64(-1);
            try{return new com.wormzjl.icheme.science.plant.column.SplitTable.Flood(per,Math.toIntExact(tray),vapour,dry,liquid);}catch(RuntimeException invalid){return null;}});
        // The pumparounds' draw temperatures (W4): a state written before them has none, and its coolers' utilities read the hottest product.
        var draws=f.doubles(new double[0]);
        // The sump (WP7d): a state written before it is dropped, and that unit solves again (rules/saves.md: state).
        var sump=f.record(null,q->{try{return new com.wormzjl.icheme.science.plant.column.SplitTable.Sump(q.f64(-1),q.f64(-1));}catch(RuntimeException invalid){return null;}});
        // Water trays (state format 59): a part this build cannot read, or of other compounds than its records bind and ionise, drops the state, and that unit solves again.
        var solvent=f.list(List.<Optional<com.wormzjl.icheme.science.plant.column.SplitTable.Solvent>>of(),q->{
            var names=q.list(List.<String>of(),p->p.text(""));var bound=rows(q);var ionised=rows(q);var arriving=q.doubles(new double[0]);var leaving=rows(q);
            double anion=q.f64(0),cation=q.f64(0);boolean perAmine=q.bool(false);/* ions once counted per mole of amine: such a table is solved again */double oil=q.f64(0);boolean idle=q.bool(false),unboiled=q.bool(false);double boiling=q.f64(0);if(boiling==0)boiling=Double.NaN;
            double wet=q.f64(-1),salts=q.f64(0),degraded=q.f64(0),solids=q.f64(0),clean=q.f64(1),gasOil=q.f64(0),condensing=q.f64(0);
            try{var trays=com.wormzjl.icheme.science.plant.column.WaterTrays.on(axis);if(perAmine||!trays.names().equals(names))return Optional.empty();
                return Optional.of(new com.wormzjl.icheme.science.plant.column.SplitTable.Solvent(trays,bound,ionised,arriving,leaving,new com.wormzjl.icheme.science.column.v3.V3Chemistry(anion,cation),oil,idle,boiling,unboiled,
                        wet<0?null:new com.wormzjl.icheme.science.plant.column.SolventFoaming(wet,salts,degraded,solids,clean,gasOil,condensing)));}catch(RuntimeException invalid){return Optional.empty();}});
        // An absorber's solvent (state format 59): one this build cannot read drops the state, and the column passes both streams until it has solved.
        var untreated=new boolean[1];
        var entered=f.list(List.<Optional<com.wormzjl.icheme.science.plant.column.SplitTable.Reference.Entering>>of(),q->{
            untreated[0]=q.bool(false);double ratio=q.f64(-1);var x=q.doubles(new double[0]);double h=q.f64(0),slope=q.f64(0),kelvin=q.f64(Double.NaN);boolean wet=q.bool(false);double limit=q.f64(0);
            try{return Optional.of(new com.wormzjl.icheme.science.plant.column.SplitTable.Reference.Entering(ratio,x,h,slope,kelvin,wet?com.wormzjl.icheme.science.plant.column.WaterTrays.on(axis):null,limit));}catch(RuntimeException invalid){return Optional.empty();}});
        if(entered.size()>1||entered.contains(Optional.<com.wormzjl.icheme.science.plant.column.SplitTable.Reference.Entering>empty()))return null;
        if(flood==null||sump==null||solvent.size()>1||solvent.contains(Optional.<com.wormzjl.icheme.science.plant.column.SplitTable.Solvent>empty()))return null;
        try {
            var kept=new boolean[held.length];for(int i=0;i<kept.length;i++)kept[i]=held[i]!=0;
            if(products.contains(null)||credits.contains(null))return null;
            if(!entered.isEmpty())reference=reference.withSolvent(entered.getFirst().orElseThrow());
            var table=Double.isNaN(below)?new com.wormzjl.icheme.science.plant.column.SplitTable(axis,products,reboiler,pa,condenser,reference,kept,water)
                    :new com.wormzjl.icheme.science.plant.column.SplitTable(axis,products,reboiler,pa,condenser,reference,kept,water,below,air);
            return new ColumnUnit.State(table.withFlood(flood).withPumparoundDraw(draws).withSump(sump).withSolvent(solvent.isEmpty()?null:solvent.getFirst().orElseThrow()).withUntreated(untreated[0]),enthalpy,tableTick,applied,solved,levels,credits,probes);
        }catch(RuntimeException invalid){return null;}
    }

    // ---------------- an island ----------------

    /**
     * A vessel's contents as saved: its inventory and the phase split of its state, on the island's component axis.
     * {@code oil} and {@code aqueous} are the amounts of its state's LIQUID and AQUEOUS slots on that axis, water last, as
     * {@code moles} is; {@code liquid}, {@code vapor} and the water fields are the same state in the two-liquid record
     * ({@link FluidThermodynamics#legacySplit}), which the comparison reads. {@code tags}: kg of each tag by id on that axis, a
     * tag of all zeros left out; null for a vessel with no tags (its default contents), an empty map for one that holds
     * explicitly none.
     */
    record Vessel(long id,double volume,double levelHeight,boolean open,double[] moles,double energy,List<Solid> solids,
                  double temperature,double pressure,double[] liquid,double[] vapor,double waterLiquid,double waterVapor,double hydrocarbonPressure,boolean rigid,
                  double[] oil,double[] aqueous,Map<String,double[]> tags) {
        /** The state these facts give on {@code held}, without its solids: the three slots as saved (no placement rule, no flash). */
        FluidThermodynamics.State state(FluidThermodynamics held) {
            var gas=Arrays.copyOf(vapor,moles.length);gas[moles.length-1]=waterVapor;
            return held.state(temperature,pressure,gas,oil,aqueous);
        }
    }
    /** A filter's cake as saved, by the filter's device identity. */
    record Filter(long device,double capacity,List<Solid> captured,double energy,boolean stopped) {}
    /** The change a certified island's certificate replays per {@code duration} ticks from {@code baseTick}, per vessel. */
    record Drift(long baseTick,int duration,Map<Long,double[]> moles,Map<Long,Double> energy) {}
    /** An island unit's facts as saved. */
    record Island(String dimension,String packageId,List<String> components,List<Vessel> vessels,List<Filter> filters,Drift drift) {
        /** The vessels' moles and energy at {@code committed}: the saved ones plus the drift's replayed fraction, the arithmetic of {@link IslandCertificate}'s replay. */
        List<Vessel> at(long committed) {
            if(drift==null||committed==drift.baseTick)return vessels;
            if(committed<drift.baseTick)throw new IllegalArgumentException("Island committed at tick "+committed+" before its certificate base "+drift.baseTick);
            double f=(committed-drift.baseTick)/(double)drift.duration;var result=new ArrayList<Vessel>(vessels.size());
            for(var v:vessels) {
                var delta=drift.moles.get(v.id);if(delta==null){result.add(v);continue;}
                var moles=v.moles.clone();for(int c=0;c<moles.length;c++)moles[c]+=f*delta[c];
                result.add(new Vessel(v.id,v.volume,v.levelHeight,v.open,moles,v.energy+f*drift.energy.get(v.id),v.solids,v.temperature,v.pressure,v.liquid,v.vapor,v.waterLiquid,v.waterVapor,v.hydrocarbonPressure,v.rigid,v.oil,v.aqueous,
                        rescaled(v.tags,v.moles,moles)));
            }
            return result;
        }
    }
    /**
     * A certified vessel's base tags at its committed moles (WP2 decision D-m): the content per kg of each carrier kept,
     * {@code tags[c] * moles[c] / base[c]}. On the FACTS route no interval survives to move the tags as the replay does
     * (WP2b's span pass); this is exact for a steady tag field, which a certified island tends to. A carrier with no base
     * moles keeps its amount: a certificate never fills an empty slot, so its moles there stay 0 and the amount is a dry
     * residue, not a content per kg.
     */
    static Map<String,double[]> rescaled(Map<String,double[]> tags,double[] base,double[] moles) {
        if(tags==null)return null;
        var result=new TreeMap<String,double[]>();
        for(var e:tags.entrySet()){var a=e.getValue().clone();for(int c=0;c<a.length;c++)if(base[c]!=0)a[c]=a[c]*(moles[c]/base[c]);result.put(e.getKey(),a);}
        return result;
    }
    /** {@code tags} by tag id, the ids {@code ids} on its tag axis, a tag of all zeros left out; null stays null. */
    static Map<String,double[]> byId(com.wormzjl.icheme.science.solute.TagSet tags,List<String> ids) {
        if(tags==null)return null;
        if(ids==null)throw new IllegalArgumentException("A stock with tags written without its tag ids");
        if(tags.tags()!=ids.size())throw new IllegalArgumentException("Tags on an axis of "+tags.tags()+", ids of "+ids.size());
        var result=new TreeMap<String,double[]>();var kg=tags.kg();
        for(int t=0;t<kg.length;t++){boolean zero=true;for(double x:kg[t])if(x!=0){zero=false;break;}if(!zero)result.put(ids.get(t),kg[t]);}
        return result;
    }
    /** The tag ids of {@code model}'s tag axis, in its order. */
    static List<String> tagIds(FluidThermodynamics model){return model.tagModel().tags().stream().map(com.wormzjl.icheme.science.solute.TagKind::id).toList();}
    /** The facts of {@code entry} on the component axis {@code components}, refusing a stock with tags (see {@link #island(FluidCheckpointCodec.IslandEntry,List,List)}). */
    static byte[] island(FluidCheckpointCodec.IslandEntry entry,List<String> components){return island(entry,components,null);}
    /** The facts of {@code entry} on the component axis {@code components} and the tag axis {@code tagIds}: a certified island's certificate base and drift, an awake one's state. */
    static byte[] island(FluidCheckpointCodec.IslandEntry entry,List<String> components,List<String> tagIds) {
        var s=entry.snapshot();var saved=s.certificate().flatMap(IslandCoordinator.Certified::saved);
        var graph=saved.map(c->c.interval().result().graph()).orElse(s.graph());
        return section(f->{
            f.text(entry.dimension()).text(entry.packageId()).list(components,(c,id)->c.text(id));
            var vessels=graph.reservoirs().stream().filter(n->n.kind()==PassiveNetwork.NodeKind.RESERVOIR).toList();
            f.list(vessels,(q,n)->{var i=n.inventory();var t=n.state();
                q.i64(n.id()).f64(i.volume()).f64(i.levelHeight()).bool(i.open()).doubles(i.moles()).f64(i.internalEnergy());solids(q,Solid.of(i.solids()));
                var split=FluidThermodynamics.legacySplit(t);
                q.f64(t.temperature()).f64(t.pressure()).doubles(split.liquid()).doubles(split.vapor()).f64(split.waterLiquid()).f64(split.waterVapor()).f64(split.hydrocarbonPressure()).bool(i.rigid())
                        .doubles(t.liquidAmountsView()).doubles(t.aqueousAmountsView());
                tags(q,byId(i.tags(),tagIds));});
            var filters=graph.pipes().stream().filter(p->p.filter()!=null).toList();
            f.list(filters,(q,p)->{var cake=p.filter();q.i64(device(p.id())).f64(cake.capacity());solids(q,Solid.of(cake.captured()));q.f64(cake.energyJoule()).bool(cake.stoppedAtCapacity());});
            var drift=new ArrayList<Consumer<Fields>>();
            saved.ifPresent(c->{
                var interval=c.interval();var before=interval.before().reservoirs();var after=interval.result().graph().reservoirs();
                var nodes=new ArrayList<Consumer<Fields>>();
                for(int n=0;n<after.size();n++) {
                    var b=after.get(n);if(b.kind()!=PassiveNetwork.NodeKind.RESERVOIR)continue;
                    var m0=before.get(n).inventory().moles();var m1=b.inventory().moles();var delta=new double[m1.length];boolean zero=true;
                    for(int k=0;k<m1.length;k++){delta[k]=m1[k]-m0[k];zero&=delta[k]==0;}
                    double energy=b.inventory().internalEnergy()-before.get(n).inventory().internalEnergy();
                    for(double d:delta)if(!Double.isFinite(d))throw new IllegalArgumentException("Island "+s.id()+": a certificate with a nonfinite moles delta at node "+b.id());
                    if(!Double.isFinite(energy))throw new IllegalArgumentException("Island "+s.id()+": a certificate with a nonfinite energy delta at node "+b.id());
                    if(!zero||energy!=0)nodes.add(q->q.i64(b.id()).doubles(delta).f64(energy));
                }
                if(!nodes.isEmpty())drift.add(q->q.count(interval.endTick()).count(interval.endTick()-interval.startTick()).list(nodes,(e,node)->node.accept(e)));
            });
            f.list(drift,(q,d)->d.accept(q));
        });
    }
    /** Optional tags by id (schema 37, a vessel's and a column station's): none, nothing; else the map, a list of one. */
    static void tags(Fields q,Map<String,double[]> tags) {
        q.list(tags==null?List.<Map<String,double[]>>of():List.of(tags),(e,held)->e.list(held.entrySet(),(g,tag)->g.text(tag.getKey()).doubles(tag.getValue())));
    }
    /** Optional tags (schema 37, a vessel's and a column station's): absent, null; present, a map by tag id (no duplicate). */
    static Map<String,double[]> tags(Record q) {
        var held=q.list(List.<Map<String,double[]>>of(),e->{var map=new TreeMap<String,double[]>();
            for(var tag:e.list(List.<Map.Entry<String,double[]>>of(),g->Map.entry(required(g.text(null),g,"tag id"),required(g.doubles(null),g,"tag amounts"))))
                if(map.put(tag.getKey(),tag.getValue())!=null)throw e.invalid("duplicate tag "+tag.getKey());
            return (Map<String,double[]>)map;});
        if(held.size()>1)throw q.invalid("two tag sets");
        return held.isEmpty()?null:held.getFirst();
    }
    static Island island(byte[] data,int offset,int length,String what) {
        return read(data,offset,length,"facts of "+what,f->{
            var dimension=f.text(null);var packageId=f.text(null);var components=f.list(List.of(),c->c.text(""));
            var vessels=f.list(List.of(),q->new Vessel(q.i64(0),q.f64(0),q.f64(com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.LEVEL_HEAD_HEIGHT),q.bool(false),
                    required(q.doubles(null),q,"vessel moles"),q.f64(0),solids(q),q.f64(0),q.f64(0),required(q.doubles(null),q,"vessel liquid"),required(q.doubles(null),q,"vessel vapour"),q.f64(0),q.f64(0),q.f64(0),q.bool(false),required(q.doubles(null),q,"vessel oil slot"),required(q.doubles(null),q,"vessel aqueous slot"),tags(q)));
            var filters=f.list(List.of(),q->new Filter(q.i64(0),q.f64(0),solids(q),q.f64(0),q.bool(false)));
            var drifts=f.list(List.of(),q->{long base=q.count(0);long duration=q.count(0);var moles=new HashMap<Long,double[]>();var energy=new HashMap<Long,Double>();
                for(var node:q.list(List.of(),e->Map.entry(e.i64(0),Map.entry(required(e.doubles(null),e,"drift moles"),e.f64(0))))){
                    if(moles.put(node.getKey(),node.getValue().getKey())!=null)throw q.invalid("duplicate drift node");energy.put(node.getKey(),node.getValue().getValue());}
                if(duration<1||duration>Integer.MAX_VALUE)throw q.invalid("drift over "+duration+" ticks");
                return new Drift(base,(int)duration,moles,energy);});
            required(dimension,f,"dimension");required(packageId,f,"package");if(drifts.size()>1)throw f.invalid("two drifts");
            var ids=new HashSet<Long>();for(var v:vessels){if(!ids.add(v.id))throw f.invalid("duplicate vessel "+v.id);if(v.moles.length!=components.size())throw f.invalid("vessel "+v.id+" off the island's axis");
                for(var slot:List.of(v.oil,v.aqueous)){
                    if(slot.length!=v.moles.length)throw f.invalid("vessel "+v.id+" liquid slot off the island's axis");
                    for(double amount:slot)if(!Double.isFinite(amount)||amount<0)throw f.invalid("vessel "+v.id+" liquid slot amount "+amount);}
                if(v.tags!=null)for(var tag:v.tags.entrySet()){
                    if(tag.getValue().length!=v.moles.length)throw f.invalid("vessel "+v.id+" tag "+tag.getKey()+" off the island's axis");
                    // WP4d-1: an amount may be below 0 on an account (a debt); the row does not know the axis, so the rebuild's
                    // tag axis refuses a negative amount on any other tag (Axis.tags).
                    for(double amount:tag.getValue())if(!Double.isFinite(amount))throw f.invalid("vessel "+v.id+" tag "+tag.getKey()+" amount "+amount);}}
            return new Island(dimension,packageId,components,vessels,filters,drifts.isEmpty()?null:drifts.getFirst());
        });
    }
    /**
     * Where the facts of an island and the island its state gives at {@code committed} disagree, or null: every vessel's
     * inventory and saved phase split, every filter's cake (equality, so a zero of either sign agrees). The facts path
     * rebuilds exactly what these facts say, so this is what it would get wrong. A vessel's tags (on the tag axis
     * {@code tagIds}) are compared bit for bit only where the facts apply no drift (WP2 decision D-n): where one applies,
     * the facts' tags are D-m's content per kg by design ({@link Island#at}), the state's the span pass's.
     */
    static String disagreement(Island facts,PassiveNetwork graph,long committed){return disagreement(facts,graph,committed,null);}
    static String disagreement(Island facts,PassiveNetwork graph,long committed,List<String> tagIds){return disagreement(facts,graph,committed,tagIds,false);}
    /**
     * {@code reacted}: the state's span applied transformations since the certificate's base (WP4r-2), so its tags are the
     * span pass's and the facts' the base's, as where a drift applies.
     */
    static String disagreement(Island facts,PassiveNetwork graph,long committed,List<String> tagIds,boolean reacted) {
        boolean drifted=reacted||facts.drift!=null&&committed!=facts.drift.baseTick;
        var vessels=new HashMap<Long,Vessel>();for(var v:facts.at(committed))vessels.put(v.id,v);
        for(var n:graph.reservoirs()) {
            if(n.kind()!=PassiveNetwork.NodeKind.RESERVOIR)continue;
            var v=vessels.remove(n.id());if(v==null)return "vessel "+n.id()+" has no facts";
            var i=n.inventory();var t=n.state();
            if(v.volume!=i.volume()||v.levelHeight!=i.levelHeight()||v.open!=i.open()||v.rigid!=i.rigid()||!same(v.moles,i.moles())||v.energy!=i.internalEnergy())return "vessel "+n.id()+" inventory";
            if(!same(v.solids,i.solids()))return "vessel "+n.id()+" solids";
            var split=FluidThermodynamics.legacySplit(t);
            // An empty vessel's state is the engine's to compute again: one restated at its surface's pressure (C1 B, T1)
            // answers to no row of before.
            boolean restated=n.empty()&&t.pressure()==i.ambient()&&v.pressure!=t.pressure();
            if(!restated&&(v.temperature!=t.temperature()||v.pressure!=t.pressure()||!same(v.liquid,split.liquid())||!same(v.vapor,split.vapor())||v.waterLiquid!=split.waterLiquid()||v.waterVapor!=split.waterVapor()||v.hydrocarbonPressure!=split.hydrocarbonPressure()))
                return "vessel "+n.id()+" state";
            if(!same(v.oil,t.liquidAmountsView())||!same(v.aqueous,t.aqueousAmountsView()))return "vessel "+n.id()+" liquid slots";
            if(!drifted&&!sameTags(v.tags,i.tags()==null?null:byId(i.tags(),tagIds)))return "vessel "+n.id()+" tags";
        }
        if(!vessels.isEmpty())return "vessels "+vessels.keySet()+" are in no node";
        var cakes=new HashMap<Long,Filter>();for(var c:facts.filters)cakes.put(c.device,c);
        for(var p:graph.pipes()) {
            if(p.filter()==null)continue;var c=cakes.remove(device(p.id()));
            if(c==null||c.energy!=p.filter().energyJoule()||!same(c.captured,p.filter().captured()))return "filter "+device(p.id())+" cake";
        }
        return cakes.isEmpty()?null:"filters "+cakes.keySet()+" are in no pipe";
    }
    /** The device a filter pipe belongs to: the inverse of {@link PhysicalFluidTopology#filterIdentity}. */
    private static long device(long filterPipe){return filterPipe-Long.MIN_VALUE;}
    private static boolean sameTags(Map<String,double[]> a,Map<String,double[]> b) {
        if(a==null||b==null)return a==b;
        if(!a.keySet().equals(b.keySet()))return false;
        for(var e:a.entrySet())if(!same(e.getValue(),b.get(e.getKey())))return false;
        return true;
    }
    private static boolean same(double[] a,double[] b){if(a.length!=b.length)return false;for(int i=0;i<a.length;i++)if(a[i]!=b[i])return false;return true;}
    private static boolean same(List<Solid> saved,SolidInventory inventory) {
        var p=inventory.populations();if(saved.size()!=p.size())return false;
        for(int i=0;i<saved.size();i++)if(!saved.get(i).same(p.get(i)))return false;return true;
    }

    // ---------------- the facts path ----------------

    /**
     * An island's facts, the committed tick its index row gives, and whether its contents restate: an island restates only
     * when the records of its own compounds moved or one of them is gone (V3); the two-argument form restates with the world.
     */
    record Placed(Island island,long committed,boolean restate) {
        Placed(Island island,long committed){this(island,committed,true);}
    }
    /** What a rebuild made: the islands, the world ledger, and what it restated. */
    record Rebuilt(FluidCheckpointCodec.Checkpoint checkpoint,WorldTopologyLedger.Snapshot world,int vessels,int restated) {}

    /**
     * Rebuilds a world from its facts alone: the registry and ledger of {@code world}, the vessels' contents and the
     * filters' cakes of {@code islands}, compiled into islands as a topology change compiles them (their junctions
     * minted, decision D37), awake at {@code epoch} with no solved interval. Generators and voids are initialised from
     * their specs, as the registry holds them.
     *
     * <p>The world rebuilds on the current basis of {@code catalog}: a saved basis names its compounds by id, and its
     * package id is a label (batch 2026-11-04-refinery-compounds, W4). With {@code restate} the property data or the
     * basis changed (AGENTS.md, "Saves and data formats"): every amount is mapped
     * onto the current axis by component id (through the package's aliases); a vessel keeps its moles, its volume, its
     * solids and its temperature, and the new data gives its energy, pressure and phase split (a TP flash at its saved
     * temperature and pressure). The energy difference and every component and solid the data no longer has are booked
     * in the ledger's {@link WorldTopologyLedger.Restated}, and the islands' status names them.</p>
     *
     * <p>Restatement is per island (V3): a vessel of an island that does not restate ({@link Placed#restate}) keeps its saved
     * contents bit for bit, read on its own compound list as the state path reads it, whatever else changed (a compound
     * added to the package restates no island). Each rebuilt island runs on its own list: nitrogen, the compounds its
     * stock holds and those its column outlets' accounts hold (V2's registry compile; a list shrinks here to what is held).</p>
     */
    static Rebuilt rebuild(World world,List<Placed> islands,long epoch,Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> models,
                           MaterialCatalog catalog,boolean restate,String reason) {
        // The world rebuilds on the current basis. Without a restatement the saved one holds the same compounds and identity
        // (the load compares them, whatever else stops the state), and the world then names the current network package.
        var basis=WorldTopologyLedger.FluidBasis.capture(catalog);
        if(!restate&&!world.basis.sameAs(basis))throw new IllegalArgumentException("The saved fluid basis "+world.basis.components()+" is not the current "+basis.components()+"; its facts must be restated");
        var key=new FluidCheckpointCodec.PackageKey(basis.packageId());var model=Objects.requireNonNull(models.apply(key));
        if(!model.components().equals(basis.components()))throw new IllegalStateException("The network model's components "+model.components()+" are not the basis "+basis.components());
        var removed=new Removed();
        var axis=new Axis(world.basis.components(),basis.components(),restate?catalog.requirePackage(basis.packageId()):null);
        Function<Solid,SolidMaterial> solid=s->current(s,model,removed);
        // The registry, its settings on the current axis.
        var registrations=new HashMap<Long,WorldTopologyLedger.Registration>();
        for(var r:world.registrations) {
            var spec=r.spec();var composition=axis.map(spec.composition(),null);
            if(Arrays.stream(composition).sum()<=0){composition=FluidDeviceSpec.nitrogen(catalog).composition();warn("device "+r.device().id()+": its spec holds only components the data no longer has; it now holds nitrogen");}
            if(restate)spec=spec.withCharge(spec.temperature(),spec.pressure(),composition);
            // A tank of a world whose tanks were vessels is a unit from here on; its layout's refresh gives it the new nozzles.
            if(world.tank(r))spec=spec.withStorage(true);
            // An applied registration names no charge ({@link StartingCharge}), and what a load rebuilds takes none.
            registrations.put(r.device().id(),new WorldTopologyLedger.Registration(r.device(),spec,r.revision()));
        }
        // The column units, their accounts on the current axis, and their queued Starts and Stops, which do not survive this
        // path, settled on what stands. A component the data no longer has leaves, booked as removed, with its molar share of
        // the account's energy: an account has no temperature to restate at (owner 2026-11-02, merge review finding 5, option A).
        double energy=0;
        var columns=new HashMap<Long,ColumnUnit>();
        for(var saved:world.columns) {
            var u=restate?saved.withStations(saved.running(),saved.stations().stream().map(s->s.withSolids(inventory(Solid.of(s.solids()),solid))).toList()):saved;
            if(!axis.identity()) {
                var stations=new ArrayList<ColumnUnit.Station>();
                for(var s:u.stations()) {
                    var held=s.account();var kept=axis.map(held.moles(),removed);
                    double left=held.total()>0?held.energy()*Arrays.stream(kept).sum()/held.total():held.energy();
                    energy+=left-held.energy();
                    // WP7a: the account's tags move by the same compound map, in the same place: an amount on a compound the
                    // current list lacks is booked as removed under its tag id.
                    // What it owes of a compound the current list lacks goes with the compound.
                    var owed=s.owed()==null?null:new ColumnUnit.Owed(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(axis.map(s.owed().account().moles(),null),s.owed().account().energy()),axis.tagsById(s.owed().tags(),new Removed()));
                    stations.add(s.withAccount(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(kept,left)).withTags(axis.tagsById(s.tags(),removed)).withOwed(owed));
                }
                var totals=new ColumnUnit.Totals(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(axis.map(u.totals().taken().moles(),null),u.totals().taken().energy()),
                        new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(axis.map(u.totals().produced().moles(),null),u.totals().produced().energy()),u.totals().reboiler(),u.totals().condenser(),u.totals().pumparounds());
                u=new ColumnUnit(u.id(),u.master(),u.running(),u.setpoints(),stations,totals,u.condensers(),null,u.leaving(),u.airSurface(),u.utilities(),u.members(),u.trayFouling(),u.wallLoss(),u.material(),u.vessel());
            }
            columns.put(u.id(),settled(u,registrations));
        }
        // The batch stills (schema 16), their head's accounts on the current axis as a column's are: a component the data
        // no longer has leaves, booked as removed, with its molar share of the account's energy.
        var stills=new HashMap<Long,StillUnit>();
        for(var saved:world.stills) {
            var u=saved;
            if(!axis.identity()) {
                var kept=new ArrayList<com.wormzjl.icheme.science.plant.column.ColumnCycle.Account>();
                for(var held:List.of(u.head(),u.venting())) {
                    var moles=axis.map(held.moles(),removed);
                    double left=held.total()>0?held.energy()*Arrays.stream(moles).sum()/held.total():held.energy();
                    energy+=left-held.energy();kept.add(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(moles,left));
                }
                // WP7b: the accounts' tags by the same map, an amount on a dropped compound to the removed tags.
                u=u.withAccounts(kept.get(0),kept.get(1),axis.tagsById(u.headTags(),removed),axis.tagsById(u.ventingTags(),removed));
            }
            stills.put(u.id(),u);
        }
        // The cut desalters' accounts (batch 2026-11-24-test-world-desalter), on the current axis as a column's are.
        var desalters=new HashMap<Long,DesalterUnit>();
        for(var saved:world.desalters) {
            var u=saved;
            if(!axis.identity()) {
                // The accounts and the contents (batch 2026-11-26-desalter-unit) alike; the unit's state is the engine's (dropped).
                var kept=new ArrayList<DesalterUnit.Held>();
                for(var h:u.holdings()) {
                    var held=h.account();var moles=axis.map(held.moles(),removed);
                    double left=held.total()>0?held.energy()*Arrays.stream(moles).sum()/held.total():held.energy();
                    energy+=left-held.energy();
                    kept.add(new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(moles,left),restate?inventory(Solid.of(h.solids()),solid):h.solids(),axis.tagsById(h.tags(),removed)));
                }
                u=new DesalterUnit(u.id(),kept.subList(0,DesalterCut.Nozzle.values().length),kept.getLast(),null);
            }
            desalters.put(u.id(),u);
        }
        // The boiler units (steam generation batch, WP3), on the current axis as a desalter's; the scale and the heat left kept.
        var boilers=new HashMap<Long,BoilerUnit>();
        for(var saved:world.boilers) {
            var u=saved;
            if(!axis.identity()) {
                var kept=new ArrayList<DesalterUnit.Held>();
                for(var h:u.holdings()) {
                    var held=h.account();var moles=axis.map(held.moles(),removed);
                    double left=held.total()>0?held.energy()*Arrays.stream(moles).sum()/held.total():held.energy();
                    energy+=left-held.energy();
                    kept.add(new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(moles,left),restate?inventory(Solid.of(h.solids()),solid):h.solids(),axis.tagsById(h.tags(),removed)));
                }
                u=new BoilerUnit(u.id(),kept.subList(0,BoilerCut.Nozzle.values().length),kept.getLast(),u.scaleKg(),u.heatLeft(),u.slots(),null);
            }
            boilers.put(u.id(),u);
        }
        // The cooling towers' makeup and blowdown units (steam generation batch, WP7), on the current axis as a boiler's.
        var towers=new HashMap<Long,TowerUnit>();
        for(var saved:world.towers) {
            var u=saved;
            if(!axis.identity()) {
                var kept=new ArrayList<DesalterUnit.Held>();
                for(var h:u.holdings()) {
                    var held=h.account();var moles=axis.map(held.moles(),removed);
                    double left=held.total()>0?held.energy()*Arrays.stream(moles).sum()/held.total():held.energy();
                    energy+=left-held.energy();
                    kept.add(new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(moles,left),restate?inventory(Solid.of(h.solids()),solid):h.solids(),axis.tagsById(h.tags(),removed)));
                }
                u=new TowerUnit(u.id(),u.makeupIn(),u.makeupGive(),u.blowdownTake(),u.blowdownOut(),kept);
            }
            towers.put(u.id(),u);
        }
        // The trickle-bed reactor units, on the current axis as a boiler's; the catalyst kept.
        var reactors=new HashMap<Long,ReactorUnit>();
        for(var saved:world.reactors) {
            var u=saved;
            if(!axis.identity()) {
                var kept=new ArrayList<DesalterUnit.Held>();
                for(var h:u.holdings()) {
                    var held=h.account();var moles=axis.map(held.moles(),removed);
                    double left=held.total()>0?held.energy()*Arrays.stream(moles).sum()/held.total():held.energy();
                    energy+=left-held.energy();
                    kept.add(new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(moles,left),restate?inventory(Solid.of(h.solids()),solid):h.solids(),axis.tagsById(h.tags(),removed)));
                }
                u=new ReactorUnit(u.id(),kept,u.zones(),null);
            }
            reactors.put(u.id(),u);
        }
        // The gas purifier units, on the current axis as a boiler's.
        var purifiers=new HashMap<Long,PurifierUnit>();
        for(var saved:world.purifiers) {
            var u=saved;
            if(!axis.identity()) {
                var kept=new ArrayList<DesalterUnit.Held>();
                for(var h:u.accounts()) {
                    var held=h.account();var moles=axis.map(held.moles(),removed);
                    double left=held.total()>0?held.energy()*Arrays.stream(moles).sum()/held.total():held.energy();
                    energy+=left-held.energy();
                    kept.add(new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(moles,left),restate?inventory(Solid.of(h.solids()),solid):h.solids(),axis.tagsById(h.tags(),removed)));
                }
                // Its beds' holdup as an account; its charge, an adsorbent and a mass, is on no axis.
                var holdup=u.holdup();
                if(holdup.moles().length>0) {
                    var moles=axis.map(holdup.moles(),removed);double total=Arrays.stream(holdup.moles()).sum();
                    double left=total>0?holdup.energy()*Arrays.stream(moles).sum()/total:holdup.energy();
                    energy+=left-holdup.energy();holdup=new PurifierUnit.Holdup(moles,left);
                }
                u=new PurifierUnit(u.id(),kept,u.charge(),holdup,null);
            }
            purifiers.put(u.id(),u);
        }
        // The storage tanks' units, on the current axis as a desalter's contents.
        var storages=new HashMap<Long,StorageUnit>();
        if(world.storages!=null)for(var saved:world.storages) {
            var u=saved;
            if(!axis.identity()) {
                var h=u.contents();
                var held=h.account();var moles=axis.map(held.moles(),removed);
                double left=held.total()>0?held.energy()*Arrays.stream(moles).sum()/held.total():held.energy();
                energy+=left-held.energy();
                u=new StorageUnit(u.id(),new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(moles,left),restate?inventory(Solid.of(h.solids()),solid):h.solids(),axis.tagsById(h.tags(),removed)),null);
            }
            storages.put(u.id(),u);
        }
        // What stands in the check valves likewise.
        var checks=new HashMap<Long,CheckUnit>();
        for(var saved:world.checks) {
            var u=saved;
            if(!axis.identity()) {
                var h=u.stock();
                var held=h.account();var moles=axis.map(held.moles(),removed);
                double left=held.total()>0?held.energy()*Arrays.stream(moles).sum()/held.total():held.energy();
                energy+=left-held.energy();
                u=new CheckUnit(u.id(),new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(moles,left),restate?inventory(Solid.of(h.solids()),solid):h.solids(),axis.tagsById(h.tags(),removed)),null);
            }
            checks.put(u.id(),u);
        }
        var ports=new HashSet<Long>();
        // A tower's four hidden ports stay with it while it is a tower (WP7); a gone tower's ports leave with it.
        for(var u:towers.values())if(TowerCut.tower(registrations.get(u.id())))ports.addAll(u.ports());
        for(var u:columns.values()){for(var s:u.stations())if(s.device()!=0)ports.add(s.device());if(u.vessel()!=0)ports.add(u.vessel());}
        // A fluid converter's ports stay with it (schema 24).
        var converters=new HashMap<Long,ConverterUnit>();for(var u:world.converters){converters.put(u.id(),u);if(u.drain()!=0)ports.add(u.drain());if(u.fill()!=0)ports.add(u.fill());}
        registrations.values().removeIf(r->r.device().port()&&!ports.contains(r.device().id()));
        // Vessel contents and filter cakes, by device identity.
        var stock=new HashMap<Long,PassiveNetwork.Reservoir>();var cakes=new HashMap<Long,InlineFilter>();int restated=0,vessels=0;
        var origins=new HashMap<Long,IslandSets.Origin>();
        for(var placed:islands) {
            var island=placed.island;var from=new Axis(island.components,basis.components(),restate?catalog.requirePackage(basis.packageId()):null);
            // The model the island's facts lie on, when it keeps its contents: its own compounds, all still in the package.
            var held=restate&&placed.restate?null:own(island,basis,models);
            // The island's own axis, for a vessel that keeps its contents: its tags move only by tag id.
            var ownAxis=new Axis(island.components,island.components,null);
            for(var v:island.at(placed.committed)) {
                var r=registrations.get(v.id);
                if(r==null||r.device().kind()!=TopologyCompiler.Kind.RESERVOIR){warn("vessel "+v.id+" is not a registered reservoir; its contents are dropped");removed.add(v,from);continue;}
                // A desalter unit's vessel saved in an island (before batch 2026-11-26-desalter-unit, option O-f (f-a)): its
                // contents become the unit's where the unit holds none, never discarded (a fact). A storage tank's likewise, of a
                // world whose tanks were vessels (batch 2026-12-25-amine-absorption, ruling 7).
                if(DesalterCut.cut(r)||StorageCut.cut(r)) {
                    var u=desalters.get(v.id);var tank=storages.get(v.id);boolean stores=StorageCut.cut(r);
                    if(stores?tank==null||tank.contents().empty():u==null||u.contents().empty()) {
                        var moles=from.map(v.moles,removed);double left=Arrays.stream(v.moles).sum()>0?v.energy*Arrays.stream(moles).sum()/Arrays.stream(v.moles).sum():v.energy;energy+=left-v.energy;
                        var tags=from.tags(v.tags,model.tagModel(),removed);var inert=inventory(v.solids,solid);
                        // The unit holds inert solids only: a crystal melts into its compound, its stored energy made true (as an account's arrival).
                        double[] weights=model.molecularWeights();
                        for(var c:inert.crystals()){var crystal=c.material().crystal();int i=basis.components().indexOf(crystal.component());if(i<0)continue;moles[i]+=c.massKg()/weights[i];left+=c.massKg()*crystal.energyOffset();}
                        var contents=new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(moles,left),inert.withoutCrystals(),tags==null?null:AccountTags.of(tags,null,model.tagModel()));
                        if(stores)storages.put(v.id,new StorageUnit(v.id,contents,null));
                        else desalters.put(v.id,(u==null?DesalterUnit.empty(v.id,basis.components().size()):u).withContents(contents));
                    } else {warn("vessel "+v.id+" is a unit that holds its contents; its saved vessel row is dropped");removed.add(v,from);}
                    continue;
                }
                // A boiler's drum is no node (WP3): a saved vessel row of one is dropped, its fluid booked as removed.
                if(BoilerCut.cut(r)){warn("vessel "+v.id+" is a boiler unit; its saved vessel row is dropped");removed.add(v,from);continue;}
                // A trickle-bed reactor holds no fluid: a saved vessel row of one is dropped, its fluid booked as removed.
                if(ReactorCut.cut(r)){warn("vessel "+v.id+" is a reactor unit; its saved vessel row is dropped");removed.add(v,from);continue;}
                // Nor does a gas purifier.
                if(PurifierCut.cut(r)){warn("vessel "+v.id+" is a purifier unit; its saved vessel row is dropped");removed.add(v,from);continue;}
                double y=r.device().position().y();var solids=inventory(v.solids,solid);
                PassiveNetwork.Reservoir node;
                if(held!=null) {
                    var state=Arrays.stream(v.moles).sum()==0&&!solids.empty()?held.solidState(v.temperature,v.pressure,solids):v.state(held).withSolids(solids);
                    // A breached vessel's row is open (schema 26): it carries no gas blanket while it is.
                    var kept=new PassiveNetwork.Reservoir(v.id,y,state,PassiveNetwork.NodeKind.RESERVOIR,new PassiveNetwork.Inventory(v.volume,v.moles,v.energy,solids,v.levelHeight,v.open,r.spec().geometry(),null,r.spec().tower(),v.rigid&&!v.open).withBlanket(v.open?0:r.spec().blanket())
                            .withTags(ownAxis.tags(v.tags,held.tagModel(),removed)));
                    // An empty vessel's state is only the pressure outside its wall: a row saved before an empty open vessel
                    // showed its surface's (C1 B) is restated, as every state the engine can compute again.
                    if(kept.empty()&&state.pressure()!=kept.inventory().ambient())
                        kept=new PassiveNetwork.Reservoir(v.id,y,NetworkReduction.ambient(held,kept.inventory().ambient()),kept.kind(),kept.inventory());
                    origins.put(v.id,new IslandSets.Origin(kept,held));node=IslandSets.node(kept,held,model);
                } else {
                    var moles=from.map(v.moles,removed);restated++;
                    // A rigid vessel stays rigid empty (batch 2026-11-10-rigid-reservoir, R1 A).
                    var tags=from.tags(v.tags,model.tagModel(),removed);
                    if(Arrays.stream(moles).sum()==0&&solids.empty()){node=r.spec().initialize(r.device(),model,()->{});node=new PassiveNetwork.Reservoir(node.id(),node.elevation(),node.state(),node.kind(),node.inventory().withRigid(v.rigid).withTags(tags));}
                    else {
                        var state=Arrays.stream(moles).sum()==0?model.solidState(v.temperature,v.pressure,solids):model.flashTP(v.temperature,v.pressure,moles,()->{}).withSolids(solids);
                        node=new PassiveNetwork.Reservoir(v.id,y,state,PassiveNetwork.NodeKind.RESERVOIR,new PassiveNetwork.Inventory(v.volume,moles,state.internalEnergy(),solids,v.levelHeight,v.open,r.spec().geometry(),null,r.spec().tower(),v.rigid&&!v.open).withBlanket(v.open?0:r.spec().blanket()).withTags(tags));
                    }
                    energy+=node.inventory().internalEnergy()-v.energy;
                }
                if(stock.put(v.id,node)!=null)throw new IllegalArgumentException("Vessel "+v.id+" is saved in two islands");
                vessels++;
            }
            for(var c:island.filters)cakes.put(c.device,FluidCheckpointCodec.currentFilter(c.capacity,inventory(c.captured,solid),c.energy,c.stopped,model));
        }
        var devices=new ArrayList<PhysicalFluidTopology.Device>();
        for(var r:registrations.values()) {
            var d=r.device();devices.add(d);
            if(d.filter())cakes.putIfAbsent(d.id(),FluidCheckpointCodec.currentFilter(model.solidSettings.filterCapacity(),SolidInventory.EMPTY,0,false,model));
            // A desalter unit's vessel is no node: its contents are the unit's (batch 2026-11-26-desalter-unit).
            if(!d.boundary()||stock.containsKey(d.id())||Placement.cutUnit(r))continue;
            if(d.kind()==TopologyCompiler.Kind.RESERVOIR)warn("vessel "+d.id()+" has no saved contents; it starts empty");
            stock.put(d.id(),initialised(r,model,catalog));
        }
        // What each column outlet may deliver, on the current axis: its account's compounds join its island's list.
        var delivers=new HashMap<Long,Set<String>>();
        for(var u:columns.values())for(var st:u.stations()) {
            if(st.device()==0||st.port().inlet())continue;var n=st.account().moles();
            // W3b option A: a column outlet can deliver water whatever its account holds now, so its island is wet.
            var outlet=delivers.computeIfAbsent(st.device(),ignored->new HashSet<>());outlet.add("Water");
            for(int i=0;i<n.length;i++)if(n[i]>0)outlet.add(basis.components().get(i));
        }
        // A desalter unit's outlet generators deliver what the unit holds anywhere, and water (DesalterCut.compounds).
        for(var u:desalters.values())for(var n:DesalterCut.Nozzle.values()) {
            var p=DesalterCut.port(u.id(),n);if(!p.generator())continue;
            var outlet=delivers.computeIfAbsent(p.id(),ignored->new HashSet<>());outlet.add("Water");
            for(var h:u.holdings()){var held=h.account().moles();for(int i=0;i<held.length;i++)if(held[i]>0)outlet.add(basis.components().get(i));}
        }
        // A boiler unit's steam and blowdown generators deliver what the unit holds anywhere, and water (BoilerCut.compounds).
        for(var u:boilers.values())for(var n:BoilerCut.Nozzle.values()) {
            var p=BoilerCut.port(u.id(),n);if(!p.generator())continue;
            var outlet=delivers.computeIfAbsent(p.id(),ignored->new HashSet<>());outlet.add("Water");
            for(var h:u.holdings()){var held=h.account().moles();for(int i=0;i<held.length;i++)if(held[i]>0)outlet.add(basis.components().get(i));}
        }
        // A tower's two generators (its makeup into the basin, its blowdown out) deliver what their account holds, and water (WP7).
        for(var u:towers.values())for(long port:List.of(u.makeupGive(),u.blowdownOut())) {
            var outlet=delivers.computeIfAbsent(port,ignored->new HashSet<>());outlet.add("Water");
            var held=u.held(u.account(port)).account().moles();for(int i=0;i<held.length;i++)if(held[i]>0)outlet.add(basis.components().get(i));
        }
        // A reactor's effluent generator delivers what the unit holds and the compounds a bed makes (ReactorCut.compounds).
        for(var u:reactors.values()){var p=ReactorCut.port(u.id(),ReactorCut.Nozzle.EFFLUENT);delivers.computeIfAbsent(p.id(),ignored->new HashSet<>()).addAll(ReactorCut.delivers(u,basis.components()));}
        // A purifier's two generators deliver what the unit holds.
        for(var u:purifiers.values())for(var nozzle:PurifierCut.Nozzle.values())
            if(!nozzle.inlet())delivers.computeIfAbsent(PurifierCut.identity(u.id(),nozzle,true),ignored->new HashSet<>()).addAll(PurifierCut.delivers(List.of(),u.holdings(),basis.components()));
        // A storage tank's outlets deliver what it holds, and water.
        for(var u:storages.values())for(var nozzle:StorageCut.Nozzle.values()) {
            if(nozzle.inlet())continue;
            var outlet=delivers.computeIfAbsent(StorageCut.identity(u.id(),nozzle,true),ignored->new HashSet<>());outlet.add("Water");
            var held=u.contents().account().moles();for(int i=0;i<held.length;i++)if(held[i]>0)outlet.add(basis.components().get(i));
        }
        // A check valve's downstream line carries what stands in the valve; what comes through it later grows the list (UnitCut.grow).
        for(var u:checks.values()) {
            var held=u.stock().account().moles();
            for(int i=0;i<held.length;i++)if(held[i]>0)delivers.computeIfAbsent(CheckCut.port(u.id(),false),ignored->new HashSet<>()).add(basis.components().get(i));
        }
        PhysicalRegistry.addBurnerSinks(registrations.values(),stock,model);
        DesalterCut.boundaries(registrations.values(),stock,model);
        BoilerCut.boundaries(registrations.values(),stock,model);
        ReactorCut.boundaries(registrations.values(),stock,model);
        PurifierCut.boundaries(registrations.values(),stock,model);
        StorageCut.boundaries(registrations.values(),stock,model);
        CheckCut.boundaries(registrations.values(),checks,stock,model);
        var compiled=PhysicalFluidTopology.compile(devices,stock,cakes,NetworkReduction.ambient(model),Set.of(),PhysicalRegistry.reliefs(registrations.values()),Set.of(),Map.of(),PhysicalRegistry.outlets(registrations.values()));
        long next=world.nextIdentity;var entries=new ArrayList<FluidCheckpointCodec.IslandEntry>();
        String status="WAITING: rebuilt from saved facts ("+reason+")"+(removed.empty()?"":"; removed by the property data: "+removed.summary());
        for(var island:compiled.islands()) {
            var set=IslandSets.held(island.graph(),model,origins);for(long device:island.physicalIds())set.addAll(delivers.getOrDefault(device,Set.of()));
            for(var node:island.graph().reservoirs())if(UnitPorts.owner(node.id())!=0)set.addAll(delivers.getOrDefault(node.id(),Set.of()));
            IslandSets.boundGas(set,model);
            var own=model.island(set);
            var graph=PassiveNetwork.mintJunctions(IslandSets.onto(island.graph(),model,own,origins),own);long id=next++;
            var dimension=registrations.get(island.physicalIds().iterator().next()).device().position().dimension();
            entries.add(new FluidCheckpointCodec.IslandEntry(dimension,key.packageId(),own.compounds(),own.wet(),new IslandCoordinator.Snapshot(id,0,graph,new IslandClock.Snapshot(epoch,epoch,0,REBUILT_CADENCE),
                    Optional.empty(),status,Map.of(),Optional.empty(),0)));
        }
        var recoveries=new HashMap<UUID,WorldTopologyLedger.RecoveredSolid>();
        for(var r:world.recoveries) {
            var solids=inventory(r.solids,solid);
            if(solids.empty()){warn("recovery "+r.id+" holds only solids the data no longer has; it is dropped");continue;}
            recoveries.put(r.id,new WorldTopologyLedger.RecoveredSolid(r.position,r.player,solids,r.energy));
        }
        var restatedTotal=world.restated.plus(new WorldTopologyLedger.Restated(energy,removed.moles,removed.solids,removed.tags));
        // The build facts are kept whole: a paint of a device this rebuild left out goes with it.
        var shafts=new HashMap<Long,ShaftUnit>();for(var u:world.shafts)shafts.put(u.id(),u);
        var snapshot=new WorldTopologyLedger.Snapshot(epoch,next,registrations,List.of(),axis.total(world.constructed),axis.total(world.destroyed),basis,recoveries,restatedTotal,columns,shafts,world.stores(),world.health(),
                world.builds.keeping(registrations.keySet()),stills,converters,world.integrity(),desalters,World.units(world.buffers()),boilers,towers,reactors,purifiers,storages,checks);
        var ledger=new WorldTopologyLedger(snapshot);
        // A desalter this rebuild left out, or no longer cut, leaves with its accounts, booked as destroyed.
        for(long id:desalters.keySet())if(!DesalterCut.cut(registrations.get(id)))ledger.removeDesalter(id);
        // A boiler likewise, with its scale (WP3).
        for(long id:boilers.keySet())if(!BoilerCut.cut(registrations.get(id)))ledger.removeBoiler(id);
        // A tower likewise, or one missing a port this rebuild left out (WP7).
        for(var u:towers.values())if(!TowerCut.tower(registrations.get(u.id()))||!u.ports().stream().allMatch(registrations::containsKey))ledger.removeTower(u.id());
        // A reactor likewise.
        for(long id:reactors.keySet())if(!ReactorCut.cut(registrations.get(id)))ledger.removeReactor(id);
        // A purifier likewise.
        for(long id:purifiers.keySet())if(!PurifierCut.cut(registrations.get(id)))ledger.removePurifier(id);
        // A storage tank likewise.
        for(long id:storages.keySet())if(!StorageCut.cut(registrations.get(id)))ledger.removeStorage(id);
        // A check valve likewise; one that is no unit boundary any more keeps the trace it did not pass on.
        for(long id:checks.keySet())if(!CheckCut.fitted(registrations.get(id)))ledger.removeCheck(id);
        // A dismantled column whose release was still queued leaves now, its accounts booked as destroyed.
        for(var u:columns.values())if(u.leaving()){ledger.column(ColumnOperation.explicit(u,model.tagModel()));ledger.removeColumn(u.id());}
        snapshot=ledger.snapshot();
        if(restate)IChemE.LOGGER.warn("fluid_checkpoint status=RESTATED vessels={} energy_delta_J={} removed={}",restated,energy,removed.empty()?"none":removed.summary());
        return new Rebuilt(new FluidCheckpointCodec.Checkpoint(entries),snapshot,vessels,restated);
    }
    /** The model island facts {@code island} lie on now: the network package on its own compounds (water not named), or null when one of them is gone. */
    private static FluidThermodynamics own(Island island,WorldTopologyLedger.FluidBasis basis,Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> models) {
        var compounds=island.components.stream().filter(c->!c.equals("Water")).toList();
        try{var held=models.apply(new FluidCheckpointCodec.PackageKey(basis.packageId(),compounds));return held!=null&&held.components().equals(island.components)?held:null;}
        catch(IllegalArgumentException gone){return null;}
    }
    /**
     * Unit {@code u} as what stands in {@code registrations} leaves it, queued events gone: a unit that is stopped, leaves or
     * misses a port device releases what it holds and its ports leave, so no device stays held by a stopped unit and no
     * running unit misses a port. A running unit whose devices all stand keeps running.
     */
    private static ColumnUnit settled(ColumnUnit u,Map<Long,WorldTopologyLedger.Registration> registrations) {
        boolean unplaced=u.running()&&(u.stations().stream().anyMatch(s->s.device()!=0&&!registrations.containsKey(s.device()))||u.vessel()!=0&&!registrations.containsKey(u.vessel()));
        boolean runs=u.running()&&!unplaced&&!u.leaving();
        // Holding is no fact: the gas space of a stopped column is held, a running one's stands in its line. A vessel that never stood is none.
        var space=u.vessel()==0?null:registrations.get(u.vessel());
        if(space==null&&u.vessel()!=0)u=u.withVessel(0);
        if(space!=null&&space.device().held()==runs)registrations.put(space.device().id(),new WorldTopologyLedger.Registration(space.device().withHeld(!runs),space.spec(),Math.addExact(space.revision(),1)));
        if(runs)return u;
        long unit=u.id();
        for(var r:List.copyOf(registrations.values()))if(r.device().suspendedBy()==unit)
            registrations.put(r.device().id(),new WorldTopologyLedger.Registration(r.device().withSuspendedBy(0),r.spec(),Math.addExact(r.revision(),1)));
        for(var s:u.stations())if(s.device()!=0)registrations.remove(s.device());
        return u.withStations(false,u.stations().stream().map(s->s.withDevice(0)).toList());
    }
    /** A generator's or void's state from its spec; a spec outside the package's input box is clamped into it first (logged). */
    private static PassiveNetwork.Reservoir initialised(WorldTopologyLedger.Registration r,FluidThermodynamics model,MaterialCatalog catalog) {
        var spec=r.spec();var d=r.device();
        if(d.kind()!=TopologyCompiler.Kind.RESERVOIR) {
            var box=model.domain().envelope();
            double t=Math.min(box.maximumTemperature(),Math.max(box.minimumTemperature(),spec.temperature())),p=Math.min(box.maximumPressure(),Math.max(box.minimumPressure(),spec.pressure()));
            if(t!=spec.temperature()||p!=spec.pressure()) {
                warn("device "+d.id()+": its spec "+spec.temperature()+" K, "+spec.pressure()+" Pa lies outside the package's input box; it now reads "+t+" K, "+p+" Pa");
                spec=spec.withCharge(t,p,spec.composition());
            }
        }
        return spec.initialize(d,model,()->{});
    }
    /**
     * A saved solid as the model's current record of its id (solid data lies outside the property basis, so it can change
     * without a restatement; a changed record is logged). One the data no longer has is booked as removed and left out.
     */
    private static SolidMaterial current(Solid s,FluidThermodynamics model,Removed removed) {
        SolidMaterial record;
        try{record=model.solid(s.id);}catch(IllegalArgumentException unknown){removed.solid(s);return null;}
        if(!s.revision.equals(record.revision())||s.density!=record.density()||s.heatCapacity!=record.heatCapacity())warn("solid "+s.id+" is read as its current record "+record.revision());
        return record;
    }
    static void warn(String detail){IChemE.LOGGER.warn("fluid_checkpoint status=FACTS detail={}",detail);}
    /** What the new data no longer has, booked: component moles and solid masses by id. */
    private static final class Removed {
        final Map<String,Double> moles=new TreeMap<>(),solids=new TreeMap<>(),tags=new TreeMap<>();
        void component(String id,double amount){if(amount>0)moles.merge(id,amount,Double::sum);}
        void solid(Solid s){solids.merge(s.key(),s.mass,Double::sum);}
        // WP4d-1: a debt (an account below 0) removed is booked with its sign.
        void tag(String id,double kg){if(kg!=0)tags.merge(id,kg,Double::sum);}
        void add(Vessel v,Axis from){for(int c=0;c<v.moles.length;c++)component(from.saved.get(c),v.moles[c]);for(var s:v.solids)solid(s);if(v.tags!=null)v.tags.forEach((id,a)->{for(double x:a)tag(id,x);});}
        boolean empty(){return moles.isEmpty()&&solids.isEmpty()&&tags.isEmpty();}
        String summary(){var parts=new ArrayList<String>();moles.forEach((k,v)->parts.add(k+" "+v+" mol"));solids.forEach((k,v)->parts.add(k+" "+v+" kg"));tags.forEach((k,v)->parts.add("tag "+k+" "+v+" kg"));return String.join(", ",parts);}
    }
    /** A saved component axis mapped onto the current one by id, through the package's aliases. */
    private static final class Axis {
        final List<String> saved;final int[] to;final int size;
        Axis(List<String> saved,List<String> current,MaterialCatalog.Package aliases) {
            this.saved=saved;size=current.size();to=new int[saved.size()];
            for(int c=0;c<saved.size();c++){String id=aliases==null?saved.get(c):aliases.canonicalId(saved.get(c));to[c]=current.indexOf(id);}
        }
        boolean identity(){if(to.length!=size)return false;for(int c=0;c<to.length;c++)if(to[c]!=c)return false;return true;}
        /** {@code amounts} on the current axis; what has no place there goes to {@code removed} (dropped when null). */
        double[] map(double[] amounts,Removed removed) {
            if(amounts.length!=to.length)throw new IllegalArgumentException("Saved amounts of "+amounts.length+" components on an axis of "+to.length);
            var result=new double[size];
            for(int c=0;c<to.length;c++){if(to[c]>=0)result[to[c]]+=amounts[c];else if(removed!=null)removed.component(saved.get(c),amounts[c]);}
            return result;
        }
        /** An account's tags by id (a column station's, WP7a; a still's, WP7b) on the current axis: each array by this axis's map; an amount on a compound it lacks goes to {@code removed} under its id; every id is kept. */
        AccountTags tagsById(AccountTags saved,Removed removed) {
            if(saved==null)return null;
            var out=new TreeMap<String,double[]>();
            for(var e:saved.byId().entrySet()) {
                var a=e.getValue();if(a.length!=to.length)throw new IllegalArgumentException("Saved account tag "+e.getKey()+" of "+a.length+" components on an axis of "+to.length);
                var b=new double[size];for(int c=0;c<to.length;c++){if(to[c]>=0)b[to[c]]+=a[c];else removed.tag(e.getKey(),a[c]);}
                out.put(e.getKey(),b);
            }
            return new AccountTags(out);
        }
        WorldTopologyLedger.MaterialTotal total(WorldTopologyLedger.MaterialTotal t){return identity()?t:new WorldTopologyLedger.MaterialTotal(map(t.moles(),null),t.totalEnergy(),t.solidMasses(),t.tagMasses());}
        /**
         * Saved tags by id on {@code target}'s tag axis, each amount moved by this axis's compound map (WP2 decision D-p): a
         * tag id {@code target} lacks, or an amount on a compound the current axis lacks, goes to {@code removed}. Null stays
         * null (default contents).
         */
        com.wormzjl.icheme.science.solute.TagSet tags(Map<String,double[]> saved,com.wormzjl.icheme.science.solute.TagModel target,Removed removed) {
            if(saved==null)return null;
            if(target.carrierCount()!=size)throw new IllegalArgumentException("A tag axis of "+target.carrierCount()+" carriers on a component axis of "+size);
            var index=new HashMap<String,Integer>();for(int t=0;t<target.tagCount();t++)index.put(target.tags().get(t).id(),t);
            var kg=new double[target.tagCount()][size];
            for(var e:saved.entrySet()) {
                var a=e.getValue();if(a.length!=to.length)throw new IllegalArgumentException("Saved tag "+e.getKey()+" of "+a.length+" components on an axis of "+to.length);
                Integer t=index.get(e.getKey());
                for(int c=0;c<a.length;c++){if(t!=null&&to[c]>=0)kg[t][to[c]]+=a[c];else removed.tag(e.getKey(),a[c]);}
            }
            // WP4d-1: a negative amount is accepted on an account of the target axis only.
            return target.set(kg);
        }
    }
}
