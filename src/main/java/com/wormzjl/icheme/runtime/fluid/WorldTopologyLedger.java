package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialAxis;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.TagModel;
import java.util.*;

/** Persistent physical identities and timestamped edits, separate from loaded block-entity bindings. Owned by the server thread. */
public final class WorldTopologyLedger {
    public static final int MAXIMUM_EVENTS=4096;
    /** {@code charge}: what the vessel this registration places is placed holding ({@link StartingCharge}), until it is applied; null for every other. */
    public record Registration(PhysicalFluidTopology.Device device,FluidDeviceSpec spec,long revision,@org.jetbrains.annotations.Nullable StartingCharge charge) {
        public Registration(PhysicalFluidTopology.Device device,FluidDeviceSpec spec,long revision){this(device,spec,revision,null);}
        /** This registration as the registry holds it: a placing's charge is the vessel's from its application on, and never given again. */
        Registration placed(){return charge==null?this:new Registration(device,spec,revision);}
        public Registration {Objects.requireNonNull(device);Objects.requireNonNull(spec);if(revision<0)throw new IllegalArgumentException("Negative device revision");}
    }
    /** A null replacement removes that identity. Movement uses removal plus a new identity. */
    public record Edit(long id,Registration replacement,boolean rupture) {
        public Edit(long id,Registration replacement){this(id,replacement,false);}
        public Edit {if(id<=0||replacement!=null&&(replacement.device.id()!=id||rupture))throw new IllegalArgumentException("Invalid physical edit");}
    }
    public record Recovery(long filterId,UUID player) {public Recovery{if(filterId<=0)throw new IllegalArgumentException("Invalid recovery identity");}}
    public record Event(UUID id,long tick,List<Edit> edits,Set<Long> touched,Recovery recovery) {
        public Event(UUID id,long tick,List<Edit> edits,Set<Long> touched){this(id,tick,edits,touched,null);}
        public Event {Objects.requireNonNull(id);edits=List.copyOf(edits);touched=Set.copyOf(touched);if(tick<0||edits.isEmpty())throw new IllegalArgumentException("Invalid topology event");}
    }
    /**
     * Cumulative explicit construction/destruction, in the common network basis; these are not live stock. {@code tagMasses}
     * (batch 2026-11-16-solute-reaction-system, WP2b): kg of each tag by tag id, a stock without tags at its default
     * contents; a tag with a zero total is not in the map. Not saved yet (WP2c): a loaded total has none. A total may be
     * below 0 (WP4d-1): an account's debt, booked with its sign.
     */
    public record MaterialTotal(double[] moles,double totalEnergy,Map<String,Double> solidMasses,Map<String,Double> tagMasses) {
        public MaterialTotal(double[] moles,double totalEnergy){this(moles,totalEnergy,Map.of());}
        public MaterialTotal(double[] moles,double totalEnergy,Map<String,Double> solidMasses){this(moles,totalEnergy,solidMasses,Map.of());}
        public MaterialTotal {
            solidMasses=Map.copyOf(solidMasses);for(var entry:solidMasses.entrySet())if(entry.getKey().isBlank()||entry.getKey().length()>256||!Double.isFinite(entry.getValue())||entry.getValue()<0)throw new IllegalArgumentException("Invalid external solid total");
            tagMasses=Map.copyOf(tagMasses);for(var entry:tagMasses.entrySet())if(entry.getKey().isBlank()||entry.getKey().length()>256||!Double.isFinite(entry.getValue()))throw new IllegalArgumentException("Invalid external tag total");
            moles=moles.clone();if((moles.length<1||moles.length>com.wormzjl.icheme.science.material.MaterialAxis.MAX_CONSERVED_COMPONENTS)||!Double.isFinite(totalEnergy))throw new IllegalArgumentException("Invalid external material total");
            for(double n:moles)if(!Double.isFinite(n)||n<0)throw new IllegalArgumentException("Invalid external component total");
        }
        @Override public double[] moles(){return moles.clone();}
        public static MaterialTotal empty(){return empty(com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.conservedCount());}
        public static MaterialTotal empty(int count){if(count<1||count>com.wormzjl.icheme.science.material.MaterialAxis.MAX_CONSERVED_COMPONENTS)throw new IllegalArgumentException("Invalid external material axis size");return new MaterialTotal(new double[count],0);}
        /**
         * These totals plus what {@code reservoirs} hold, on the network basis {@code components} with their molar masses
         * {@code weights} (kg/mol): component moles, total (internal) energy and custom solid masses by
         * material and size. A crystal (owner decision D23) is its component in another phase, so it is booked as that
         * component's moles with its true energy, its stored sensible part plus its energy offset times its mass: the
         * totals do not depend on the phase the material was in when it was placed or removed.
         */
        public MaterialTotal plus(Collection<PassiveNetwork.Reservoir> reservoirs,List<String> components,double[] weights){return plus(reservoirs,components,weights,null);}
        /**
         * {@link #plus(Collection,List,double[])} with the tags {@code reservoirs} hold on the world model's tag axis
         * {@code tags} (WP2b), by tag id, summed over the carriers in index order; a stock without tags at its default
         * contents ({@link TagModel#defaults}, WP2 decision D-k). Without {@code tags} no tag is booked, and a stock that holds
         * tags is refused rather than dropped.
         */
        public MaterialTotal plus(Collection<PassiveNetwork.Reservoir> reservoirs,List<String> components,double[] weights,TagModel tags) {
            var total=moles.clone();double energy=totalEnergy;var solids=new TreeMap<>(solidMasses);var tagged=new TreeMap<>(tagMasses);
            if(components.size()!=total.length||weights.length!=total.length)throw new IllegalArgumentException("External ledger basis mismatch");
            for(var node:reservoirs) {
                var n=node.inventory().moles();if(n.length!=total.length)throw new IllegalArgumentException("External ledger basis mismatch");
                double internal=node.inventory().internalEnergy();
                for(var p:node.inventory().solids().populations()) {
                    var crystal=p.material().crystal();
                    if(crystal==null){solids.merge(p.material().id()+"@"+p.size().metres(),p.massKg(),Double::sum);continue;}
                    int c=components.indexOf(crystal.component());
                    if(c<0)throw new IllegalArgumentException("Crystal "+p.material().id()+" is made of "+crystal.component()+", which the ledger basis does not carry");
                    total[c]+=p.massKg()/weights[c];internal+=p.massKg()*crystal.energyOffset();
                }
                for(int c=0;c<n.length;c++)total[c]+=n[c];
                energy+=internal;
                var held=node.inventory().tags();
                if(tags==null){if(held!=null)throw new IllegalArgumentException("A stock with tags booked without a tag axis");continue;}
                var amounts=held!=null?held:tags.defaults(n);
                if(amounts.tags()!=tags.tagCount())throw new IllegalArgumentException("External ledger tag axis mismatch");
                for(int t=0;t<amounts.tags();t++){double kg=amounts.total(t);if(kg!=0)tagged.merge(tags.tags().get(t).id(),kg,Double::sum);}
            }
            return new MaterialTotal(total,energy,solids,tagged);
        }
    }
    /**
     * What property data changes did to the world's contents (AGENTS.md, "Saves and data formats"), cumulative: the
     * energy (J) the vessels gained by being restated at their temperature under the new data (negative for a loss),
     * and the moles of each component and the kilograms of each solid (by id, a custom solid by id and size) that the
     * new data no longer has and so left the world. Not live stock.
     */
    public record Restated(double energy,Map<String,Double> removedMoles,Map<String,Double> removedSolids,Map<String,Double> removedTags) {
        public static final Restated NONE=new Restated(0,Map.of(),Map.of());
        /** No tag removed. */
        public Restated(double energy,Map<String,Double> removedMoles,Map<String,Double> removedSolids){this(energy,removedMoles,removedSolids,Map.of());}
        public Restated {
            if(!Double.isFinite(energy))throw new IllegalArgumentException("Invalid restated energy");
            removedMoles=Map.copyOf(removedMoles);removedSolids=Map.copyOf(removedSolids);removedTags=Map.copyOf(removedTags);
            // A removed tag may be below 0 (WP4d-1): an account's debt, with its sign.
            for(var amounts:List.of(removedMoles,removedSolids,removedTags))for(var e:amounts.entrySet())
                if(e.getKey().isBlank()||e.getKey().length()>256||!Double.isFinite(e.getValue())||e.getValue()<0&&amounts!=removedTags)throw new IllegalArgumentException("Invalid removed amount "+e.getKey());
        }
        public Restated plus(Restated other) {
            var moles=new HashMap<>(removedMoles);other.removedMoles.forEach((k,v)->moles.merge(k,v,Double::sum));
            var solids=new HashMap<>(removedSolids);other.removedSolids.forEach((k,v)->solids.merge(k,v,Double::sum));
            var tags=new HashMap<>(removedTags);other.removedTags.forEach((k,v)->tags.merge(k,v,Double::sum));
            return new Restated(energy+other.energy,moles,solids,tags);
        }
    }
    /**
     * What the registry holds of a build beyond its physics, so that it can place the blocks again (batch
     * 2026-11-03-save-corruption, REGISTRY_FIRST_PLAN.md 3.1). It holds each painted line's paint by device identity
     * (a pipe, a one-block device or a rack lane), each one-block device's name by its identity (N1), and each equipment
     * structure's shape, paint and name by its origin. These
     * are facts, and none changes a flow. A structure's cells, nozzles and registrations follow from its shape at its
     * origin. Its nozzle sizes follow from the bores of the pipes it meets.
     *
     * <p>The ledger keeps these facts as live maps. An edit costs O(1), and a snapshot copies them only after they
     * changed. While they are unchanged, every snapshot shares one instance, so a save compares them by reference
     * ({@link FluidCheckpointCodec#sameWorldBody}).</p>
     */
    public record Builds(Map<Long,LinePaint> paints,Map<PhysicalFluidTopology.Position,Structure> structures,Map<Long,RackFrame> racks,Map<Long,String> names,
                         Map<PhysicalFluidTopology.Position,Set<Long>> ruptures) {
        public Builds(Map<Long,LinePaint> paints,Map<PhysicalFluidTopology.Position,Structure> structures,Map<Long,RackFrame> racks,Map<Long,String> names) {
            this(paints,structures,racks,names,Map.of());
        }
        public static final Builds NONE=new Builds(Map.of(),Map.of(),Map.of(),Map.of());
        /** Facts with no device names. */
        public Builds(Map<Long,LinePaint> paints,Map<PhysicalFluidTopology.Position,Structure> structures,Map<Long,RackFrame> racks){this(paints,structures,racks,Map.of());}
        public Builds {
            paints=Map.copyOf(paints);structures=Map.copyOf(structures);racks=Map.copyOf(racks);names=Map.copyOf(names);
            var copies=new HashMap<PhysicalFluidTopology.Position,Set<Long>>();ruptures.forEach((p,ids)->copies.put(p,Set.copyOf(ids)));ruptures=Map.copyOf(copies);
            var removedIds=new HashSet<Long>();
            for(var e:ruptures.entrySet()) {
                if(e.getKey().lane()!=0||e.getValue().isEmpty())throw new IllegalArgumentException("Invalid ruptured cell "+e);
                for(long id:e.getValue())if(id<=0||!removedIds.add(id))throw new IllegalArgumentException("Invalid destroyed identity "+id);
            }
            for(var e:names.entrySet())if(e.getKey()<=0||!named(e.getValue()))throw new IllegalArgumentException("Invalid device name of "+e.getKey());
            for(var e:paints.entrySet())if(e.getKey()<=0||e.getValue().bare())throw new IllegalArgumentException("Invalid line paint of "+e.getKey());
            for(var origin:structures.keySet())if(origin.lane()!=0)throw new IllegalArgumentException("A structure's origin is a block, not a rack lane");
            for(long id:racks.keySet())if(id<=0)throw new IllegalArgumentException("Invalid rack frame of "+id);
        }
        public boolean empty(){return paints.isEmpty()&&structures.isEmpty()&&racks.isEmpty()&&names.isEmpty()&&ruptures.isEmpty();}
        /** These facts with the paints, rack frames and names of only the identities in {@code ids}. Unchanged: this. */
        Builds keeping(Set<Long> ids) {
            if(ids.containsAll(paints.keySet())&&ids.containsAll(racks.keySet())&&ids.containsAll(names.keySet()))return this;
            var nextPaints=new HashMap<>(paints);nextPaints.keySet().retainAll(ids);var nextRacks=new HashMap<>(racks);nextRacks.keySet().retainAll(ids);
            var nextNames=new HashMap<>(names);nextNames.keySet().retainAll(ids);
            return new Builds(nextPaints,structures,nextRacks,nextNames,ruptures);
        }
    }
    /** Whether {@code name} is a device's name as its rule writes it ({@link com.wormzjl.icheme.science.equipment.DeviceName#clean}), and not empty. */
    static boolean named(String name){return name!=null&&!name.isEmpty()&&com.wormzjl.icheme.science.equipment.DeviceName.clean(name).equals(name);}
    /**
     * A rack cell's shape (schema 9), in {@code RackGeometry}'s corner order, by {@code PipeRackBlock.Shape}'s names. Saved by
     * name: new shapes go last. {@code GRID} represents a direction-neutral support.
     */
    public enum RackShape { STRAIGHT, BACK_LEFT, BACK_RIGHT, FRONT_LEFT, FRONT_RIGHT, TEE, VERTICAL, GRID }
    /**
     * The frame of the rack cell a lane lies in: its horizontal basis and shape. Grid supports use the north basis
     * irrespective of the line's travel direction. The registry uses this frame to put a lost support back.
     */
    public record RackFrame(PhysicalFluidTopology.Direction facing,RackShape shape) {
        public RackFrame {
            Objects.requireNonNull(facing);Objects.requireNonNull(shape);
            if(facing==PhysicalFluidTopology.Direction.UP||facing==PhysicalFluidTopology.Direction.DOWN)throw new IllegalArgumentException("A rack faces a horizontal direction");
            if (shape == RackShape.GRID && facing != PhysicalFluidTopology.Direction.NORTH)
                throw new IllegalArgumentException("A grid rack uses the north basis");
        }
    }
    /** A line's two paints, each 0xRRGGBB or {@link com.wormzjl.icheme.science.equipment.Paint#BARE}. */
    public record LinePaint(int primary,int secondary) {
        public LinePaint {
            if(!com.wormzjl.icheme.science.equipment.Paint.line(primary)||!com.wormzjl.icheme.science.equipment.Paint.line(secondary))throw new IllegalArgumentException("A line's paint is 0xRRGGBB or bare");
        }
        /** A bare line on both sides: what a line with no entry has. */
        public boolean bare(){return primary==com.wormzjl.icheme.science.equipment.Paint.BARE&&secondary==com.wormzjl.icheme.science.equipment.Paint.BARE;}
    }
    /**
     * A placed equipment structure: its shape, its paint, the shape as its shell writes it (SNBT, keys sorted), and its
     * name (N1; empty for none). The text is made once per edit ({@link #of}), so a save writes it as it stands and encodes
     * nothing.
     */
    /**
     * A constructed device's wall facts (facts schema 29, batch 2026-11-16-fouling-corrosion, WP2): its corrosion and erosion
     * loss, mm (0 or more, finite), its fouling deposit, m²K/W (0 to {@code FoulingLaw.CAP}), and whether a blast wrecked it
     * (owner: final, deconstruct and rebuild). {@link #NEW} for a device without an entry; only one away from it is saved.
     */
    /**
     * A wall's facts: its loss (mm), its fouling deposit (m²K/W, at most the cap), whether a blast wrecked it, and (WP4d-2 of
     * batch 2026-11-16-solute-reaction-system, appended) {@code saltLoad}: kg of the salt of record {@code ammonium_chloride}
     * per m² of the side's wetted wall, finite and not negative, 0 before the field existed. A later salt gets its own field.
     * Appended after it (WPK-1): {@code cokeLoad}, kg of coke per m² of the side's clean wall, 0 to {@link #MAX_COKE}
     * (2.4), 0 before the field existed; {@code fouling} is then the scale alone.
     */
    public record IntegrityFacts(double wallLoss,double fouling,boolean wrecked,double saltLoad,double cokeLoad) {
        public static final IntegrityFacts NEW=new IntegrityFacts(0,0,false);
        /** The largest wall loss read, mm: far above any allowance, keeps every number finite. */
        public static final double MAX_LOSS=1e3;
        public IntegrityFacts{
            if(!(wallLoss>=0&&wallLoss<=MAX_LOSS)||!(fouling>=0&&fouling<=com.wormzjl.icheme.science.integrity.FoulingLaw.CAP))throw new IllegalArgumentException("Invalid wall facts "+wallLoss+" mm, "+fouling+" m2K/W");
            if(!(saltLoad>=0)||Double.isInfinite(saltLoad))throw new IllegalArgumentException("Invalid wall salt "+saltLoad+" kg/m2");
            if(!(cokeLoad>=0&&cokeLoad<=MAX_COKE))throw new IllegalArgumentException("Invalid wall coke "+cokeLoad+" kg/m2");
        }
        /** The largest coke load, kg/m² of the clean wall: the cap's resistance (WPK-1). */
        public static final double MAX_COKE=com.wormzjl.icheme.science.integrity.FoulingLaw.cokeLoad(com.wormzjl.icheme.science.integrity.FoulingLaw.CAP);
        /** Facts without coke on the wall (before WPK-1). */
        public IntegrityFacts(double wallLoss,double fouling,boolean wrecked,double saltLoad){this(wallLoss,fouling,wrecked,saltLoad,0);}
        /** Facts without salt on the wall. */
        public IntegrityFacts(double wallLoss,double fouling,boolean wrecked){this(wallLoss,fouling,wrecked,0,0);}
        public boolean isNew(){return wallLoss==0&&fouling==0&&!wrecked&&saltLoad==0&&cokeLoad==0;}
    }
    public record Structure(com.wormzjl.icheme.science.equipment.EquipmentShape shape,com.wormzjl.icheme.science.equipment.Paint paint,String text,String name,
                            List<Long> bypassPipes, UUID bypassMeter, List<Long> bypassSupports) {
        public Structure(com.wormzjl.icheme.science.equipment.EquipmentShape shape,
                         com.wormzjl.icheme.science.equipment.Paint paint, String text, String name) {
            this(shape, paint, text, name, List.of(), null, List.of());
        }

        public Structure{
            Objects.requireNonNull(shape);Objects.requireNonNull(paint);Objects.requireNonNull(text);Objects.requireNonNull(name);
            if(!name.isEmpty()&&!named(name))throw new IllegalArgumentException("Invalid structure name");
            bypassPipes = List.copyOf(bypassPipes);
            bypassSupports = List.copyOf(bypassSupports);
            if (bypassPipes.isEmpty() != (bypassMeter == null)
                    || bypassPipes.isEmpty() && !bypassSupports.isEmpty()
                    || !bypassPipes.isEmpty() && (!shape.exchangerBypass().fitted()
                    || bypassPipes.stream().anyMatch(id -> id <= 0)
                    || Set.copyOf(bypassPipes).size() != bypassPipes.size()
                    || Set.copyOf(bypassSupports).size() != bypassSupports.size()))
                throw new IllegalArgumentException("Invalid exchanger bypass ownership");
        }
        public static Structure of(com.wormzjl.icheme.science.equipment.EquipmentShape shape,com.wormzjl.icheme.science.equipment.Paint paint) {
            return of(shape,paint,com.wormzjl.icheme.science.equipment.DeviceName.NONE);
        }
        public static Structure of(com.wormzjl.icheme.science.equipment.EquipmentShape shape,com.wormzjl.icheme.science.equipment.Paint paint,String name) {
            return of(shape, paint, name, List.of(), null, List.of());
        }
        public static Structure of(com.wormzjl.icheme.science.equipment.EquipmentShape shape,
                                   com.wormzjl.icheme.science.equipment.Paint paint, String name,
                                   List<Long> bypassPipes, UUID bypassMeter, List<Long> bypassSupports) {
            var tag=new net.minecraft.nbt.CompoundTag();com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity.writeShape(tag,shape);
            if (!bypassPipes.isEmpty() && bypassMeter != null) {
                tag.putLongArray("BypassPipes", bypassPipes.stream().mapToLong(Long::longValue).toArray());
                tag.putUUID("BypassMeter", bypassMeter);
                tag.putLongArray("BypassSupports", bypassSupports.stream().mapToLong(Long::longValue).toArray());
            }
            return new Structure(shape,paint,tag.toString(),name,bypassPipes,bypassMeter,bypassSupports);
        }
        /** This record named {@code next}; its text is kept. */
        public Structure withName(String next){return next.equals(name)?this:new Structure(shape,paint,text,next,bypassPipes,bypassMeter,bypassSupports);}
        public Structure withPaint(com.wormzjl.icheme.science.equipment.Paint next){return next.equals(paint)?this:new Structure(shape,next,text,name,bypassPipes,bypassMeter,bypassSupports);}
    }
    public record Snapshot(long onlineTick,long nextIdentity,Map<Long,Registration> active,List<Event> events,
                           MaterialTotal constructed,MaterialTotal destroyed,FluidBasis basis,Map<UUID,RecoveredSolid> recoveries,Restated restated,
                           Map<Long,ColumnUnit> columns,Map<Long,ShaftUnit> shafts,Map<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts> stores,Map<Long,Double> health,Builds builds,Map<Long,StillUnit> stills,Map<Long,ConverterUnit> converters,
                           Map<Long,IntegrityFacts> integrity,Map<Long,DesalterUnit> desalters,Map<Long,BufferUnit> buffers,Map<Long,BoilerUnit> boilers,Map<Long,TowerUnit> towers,
                           Map<Long,ReactorUnit> reactors,Map<Long,PurifierUnit> purifiers,Map<Long,StorageUnit> storages,Map<Long,CheckUnit> checks) {
        /** These facts with nothing standing in a check valve (batch 2026-12-25-amine-absorption). */
        public Snapshot(long onlineTick,long nextIdentity,Map<Long,Registration> active,List<Event> events,
                        MaterialTotal constructed,MaterialTotal destroyed,FluidBasis basis,Map<UUID,RecoveredSolid> recoveries,Restated restated,
                        Map<Long,ColumnUnit> columns,Map<Long,ShaftUnit> shafts,Map<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts> stores,Map<Long,Double> health,Builds builds,Map<Long,StillUnit> stills,Map<Long,ConverterUnit> converters,
                        Map<Long,IntegrityFacts> integrity,Map<Long,DesalterUnit> desalters,Map<Long,BufferUnit> buffers,Map<Long,BoilerUnit> boilers,Map<Long,TowerUnit> towers,
                        Map<Long,ReactorUnit> reactors,Map<Long,PurifierUnit> purifiers,Map<Long,StorageUnit> storages) {
            this(onlineTick,nextIdentity,active,events,constructed,destroyed,basis,recoveries,restated,columns,shafts,stores,health,builds,stills,converters,integrity,desalters,buffers,boilers,towers,reactors,purifiers,storages,Map.of());
        }
        /** These facts with no storage tank unit (batch 2026-12-25-amine-absorption). */
        public Snapshot(long onlineTick,long nextIdentity,Map<Long,Registration> active,List<Event> events,
                        MaterialTotal constructed,MaterialTotal destroyed,FluidBasis basis,Map<UUID,RecoveredSolid> recoveries,Restated restated,
                        Map<Long,ColumnUnit> columns,Map<Long,ShaftUnit> shafts,Map<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts> stores,Map<Long,Double> health,Builds builds,Map<Long,StillUnit> stills,Map<Long,ConverterUnit> converters,
                        Map<Long,IntegrityFacts> integrity,Map<Long,DesalterUnit> desalters,Map<Long,BufferUnit> buffers,Map<Long,BoilerUnit> boilers,Map<Long,TowerUnit> towers,
                        Map<Long,ReactorUnit> reactors,Map<Long,PurifierUnit> purifiers) {
            this(onlineTick,nextIdentity,active,events,constructed,destroyed,basis,recoveries,restated,columns,shafts,stores,health,builds,stills,converters,integrity,desalters,buffers,boilers,towers,reactors,purifiers,Map.of());
        }
        /** These facts with no reactor and no purifier unit (batch 2026-12-11-catalyst-trickle-bed, W2.8). */
        public Snapshot(long onlineTick,long nextIdentity,Map<Long,Registration> active,List<Event> events,
                        MaterialTotal constructed,MaterialTotal destroyed,FluidBasis basis,Map<UUID,RecoveredSolid> recoveries,Restated restated,
                        Map<Long,ColumnUnit> columns,Map<Long,ShaftUnit> shafts,Map<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts> stores,Map<Long,Double> health,Builds builds,Map<Long,StillUnit> stills,Map<Long,ConverterUnit> converters,
                        Map<Long,IntegrityFacts> integrity,Map<Long,DesalterUnit> desalters,Map<Long,BufferUnit> buffers,Map<Long,BoilerUnit> boilers,Map<Long,TowerUnit> towers) {
            this(onlineTick,nextIdentity,active,events,constructed,destroyed,basis,recoveries,restated,columns,shafts,stores,health,builds,stills,converters,integrity,desalters,buffers,boilers,towers,Map.of(),Map.of());
        }
        /** These facts with no tower unit (steam generation batch, WP7). */
        public Snapshot(long onlineTick,long nextIdentity,Map<Long,Registration> active,List<Event> events,
                        MaterialTotal constructed,MaterialTotal destroyed,FluidBasis basis,Map<UUID,RecoveredSolid> recoveries,Restated restated,
                        Map<Long,ColumnUnit> columns,Map<Long,ShaftUnit> shafts,Map<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts> stores,Map<Long,Double> health,Builds builds,Map<Long,StillUnit> stills,Map<Long,ConverterUnit> converters,
                        Map<Long,IntegrityFacts> integrity,Map<Long,DesalterUnit> desalters,Map<Long,BufferUnit> buffers,Map<Long,BoilerUnit> boilers) {
            this(onlineTick,nextIdentity,active,events,constructed,destroyed,basis,recoveries,restated,columns,shafts,stores,health,builds,stills,converters,integrity,desalters,buffers,boilers,Map.of());
        }
        /** These facts with no boiler unit (steam generation batch, WP3). */
        public Snapshot(long onlineTick,long nextIdentity,Map<Long,Registration> active,List<Event> events,
                        MaterialTotal constructed,MaterialTotal destroyed,FluidBasis basis,Map<UUID,RecoveredSolid> recoveries,Restated restated,
                        Map<Long,ColumnUnit> columns,Map<Long,ShaftUnit> shafts,Map<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts> stores,Map<Long,Double> health,Builds builds,Map<Long,StillUnit> stills,Map<Long,ConverterUnit> converters,
                        Map<Long,IntegrityFacts> integrity,Map<Long,DesalterUnit> desalters,Map<Long,BufferUnit> buffers) {
            this(onlineTick,nextIdentity,active,events,constructed,destroyed,basis,recoveries,restated,columns,shafts,stores,health,builds,stills,converters,integrity,desalters,buffers,Map.of());
        }
        public Snapshot(long onlineTick,long nextIdentity,Map<Long,Registration> active,List<Event> events,MaterialTotal constructed,MaterialTotal destroyed,FluidBasis basis){this(onlineTick,nextIdentity,active,events,constructed,destroyed,basis,Map.of(),Restated.NONE,Map.of(),Map.of(),Map.of(),Map.of(),Builds.NONE,Map.of(),Map.of(),Map.of());}
        /** These facts with no substation's buffer unit (batch 2026-12-01-control-system, brief 18). */
        public Snapshot(long onlineTick,long nextIdentity,Map<Long,Registration> active,List<Event> events,
                        MaterialTotal constructed,MaterialTotal destroyed,FluidBasis basis,Map<UUID,RecoveredSolid> recoveries,Restated restated,
                        Map<Long,ColumnUnit> columns,Map<Long,ShaftUnit> shafts,Map<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts> stores,Map<Long,Double> health,Builds builds,Map<Long,StillUnit> stills,Map<Long,ConverterUnit> converters,
                        Map<Long,IntegrityFacts> integrity,Map<Long,DesalterUnit> desalters) {
            this(onlineTick,nextIdentity,active,events,constructed,destroyed,basis,recoveries,restated,columns,shafts,stores,health,builds,stills,converters,integrity,desalters,Map.of());
        }
        /** These facts with no cut desalter's accounts (batch 2026-11-24-test-world-desalter, the island cut). */
        public Snapshot(long onlineTick,long nextIdentity,Map<Long,Registration> active,List<Event> events,
                        MaterialTotal constructed,MaterialTotal destroyed,FluidBasis basis,Map<UUID,RecoveredSolid> recoveries,Restated restated,
                        Map<Long,ColumnUnit> columns,Map<Long,ShaftUnit> shafts,Map<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts> stores,Map<Long,Double> health,Builds builds,Map<Long,StillUnit> stills,Map<Long,ConverterUnit> converters,
                        Map<Long,IntegrityFacts> integrity) {
            this(onlineTick,nextIdentity,active,events,constructed,destroyed,basis,recoveries,restated,columns,shafts,stores,health,builds,stills,converters,integrity,Map.of());
        }
        /** Each exchanger's heat in transit as its sides' facts carry it (plan section 5.2), J, by pair key: the connection id of
         * its side with the lower identity ({@link PhysicalFluidTopology#sideIdentity}). The two sides' values sum. */
        public Map<Long,Double> heatTransits() {
            var transits=new HashMap<Long,Double>();
            for(var r:active.values()){var heat=r.device().heat();if(heat!=null&&heat.partner()!=0&&heat.transitJoule()!=0)transits.merge(PhysicalFluidTopology.sideIdentity(Math.min(r.device().id(),heat.partner())),heat.transitJoule(),Double::sum);}
            return transits;
        }
        /** These facts with each exchanger's heat in transit ({@code transits}, by pair key) in its sides: the side with the
         * lower identity holds it, the other 0 (plan section 5.2). */
        public Snapshot withHeatTransits(Map<Long,Double> transits) {
            Map<Long,Registration> changed=null;
            for(var r:active.values()) {
                var heat=r.device().heat();if(heat==null||heat.partner()==0)continue;
                double joule=r.device().id()<heat.partner()?transits.getOrDefault(PhysicalFluidTopology.sideIdentity(r.device().id()),0.):0;
                if(joule==heat.transitJoule())continue;
                if(changed==null)changed=new HashMap<>(active);
                changed.put(r.device().id(),new Registration(r.device().withHeat(heat.withTransit(joule)),r.spec(),r.revision()));
            }
            return changed==null?this:new Snapshot(onlineTick,nextIdentity,changed,events,constructed,destroyed,basis,recoveries,restated,columns,shafts,stores,health,builds,stills,converters,integrity,desalters,buffers,boilers,towers,reactors,purifiers,storages,checks);
        }
        /** These facts on {@code basis}, which holds the same compounds ({@link FluidBasis#sameAs}): a load names the current package. */
        public Snapshot withBasis(FluidBasis basis){
            if(!this.basis.sameAs(basis))throw new IllegalArgumentException("Another basis needs a restatement, not a new name");
            // Every unit and store goes along (batch 2026-11-09-batch-distiller: the shaft units, stores and pump health were left behind).
            return new Snapshot(onlineTick,nextIdentity,active,events,constructed,destroyed,basis,recoveries,restated,columns,shafts,stores,health,builds,stills,converters,integrity,desalters,buffers,boilers,towers,reactors,purifiers,storages,checks);
        }
        public Snapshot {
            FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.topologySnapshots);
            recoveries=Map.copyOf(recoveries);columns=Map.copyOf(columns);shafts=Map.copyOf(shafts);stores=Map.copyOf(stores);health=Map.copyOf(health);stills=Map.copyOf(stills);converters=Map.copyOf(converters);integrity=Map.copyOf(integrity);desalters=Map.copyOf(desalters);buffers=Map.copyOf(buffers);boilers=Map.copyOf(boilers);towers=Map.copyOf(towers);reactors=Map.copyOf(reactors);purifiers=Map.copyOf(purifiers);storages=Map.copyOf(storages);checks=Map.copyOf(checks);if(recoveries.size()>MAXIMUM_EVENTS)throw new IllegalArgumentException("Recovery queue is full");
            if(onlineTick<0||nextIdentity<1||events.size()>MAXIMUM_EVENTS)throw new IllegalArgumentException("Invalid world topology snapshot");
            active=Map.copyOf(active);events=List.copyOf(events);Objects.requireNonNull(constructed);Objects.requireNonNull(destroyed);Objects.requireNonNull(restated);
            Objects.requireNonNull(basis);int count=basis.components().size();
            if(constructed.moles().length!=count||destroyed.moles().length!=count)throw new IllegalArgumentException("Topology accounting axis mismatch");
            for(var registration:active.values())if(registration.spec().components()!=count)throw new IllegalArgumentException("Topology device axis mismatch");
            for(var event:events)for(var edit:event.edits())if(edit.replacement()!=null&&edit.replacement().spec().components()!=count)throw new IllegalArgumentException("Topology event axis mismatch");
            for(var retired:builds.ruptures().values())for(long id:retired)if(id>=nextIdentity)throw new IllegalArgumentException("Unallocated rupture identity "+id);
            var positions=new HashSet<PhysicalFluidTopology.Position>();
            for(var entry:active.entrySet()){if(entry.getKey()!=entry.getValue().device.id()||entry.getKey()>=nextIdentity)throw new IllegalArgumentException("Invalid active physical identity/position");for(var cell:entry.getValue().device.cells())if(!positions.add(cell))throw new IllegalArgumentException("Invalid active physical identity/position");}
            long last=-1;var ids=new HashSet<UUID>();
            for(var event:events){if(event.tick<last||event.tick>onlineTick||!ids.add(event.id))throw new IllegalArgumentException("Invalid topology event ordering");last=event.tick;}
            // A column unit (batch 2026-10-28-column-operation): an identity of its own, its accounts on the basis; every device
            // a column holds names a column unit.
            for(var entry:columns.entrySet()) {
                var unit=entry.getValue();
                if(entry.getKey()!=unit.id()||unit.id()>=nextIdentity||active.containsKey(unit.id())||unit.totals().taken().moles().length!=count)throw new IllegalArgumentException("Invalid column unit identity");
                for(var s:unit.stations())if(s.account().moles().length!=count||s.tags()!=null&&!s.tags().on(count)||s.owed()!=null&&s.owed().account().moles().length!=count)throw new IllegalArgumentException("Column account axis mismatch");
            }
            for(var r:active.values())if(r.device.suspended()&&!columns.containsKey(r.device.suspendedBy()))throw new IllegalArgumentException("Device "+r.device.id()+" is held by no column");
            // A shaft unit (W3): an identity of its own, beside the devices and the column units; one part per cell.
            var shaftCells=new HashSet<PhysicalFluidTopology.Position>();
            for(var entry:shafts.entrySet()) {
                var unit=entry.getValue();
                if(entry.getKey()!=unit.id()||unit.id()>=nextIdentity||active.containsKey(unit.id())||columns.containsKey(unit.id()))throw new IllegalArgumentException("Invalid shaft unit identity "+unit.id());
                if(!shaftCells.add(unit.position()))throw new IllegalArgumentException("Two shaft units at "+unit.position());
            }
            // An electric store (W5): keyed by its unit's identity, a device's or a shaft unit's.
            for(long id:stores.keySet())if(id<=0||id>=nextIdentity)throw new IllegalArgumentException("Invalid electric store identity "+id);
            // A pump's health (W10b): keyed by its device's identity, 0 to 1; a pump without an entry is new.
            for(var e:health.entrySet())if(e.getKey()<=0||e.getKey()>=nextIdentity||!(e.getValue()>=0&&e.getValue()<=1))throw new IllegalArgumentException("Invalid pump health "+e.getKey()+"="+e.getValue());
            // A wall's facts (schema 29, batch 2026-11-16-fouling-corrosion): keyed by its device's identity; a device without an entry is new and clean.
            for(var e:integrity.entrySet())if(e.getKey()<=0||e.getKey()>=nextIdentity||e.getValue()==null)throw new IllegalArgumentException("Invalid wall facts "+e.getKey()+"="+e.getValue());
            // A batch still (batch 2026-11-09-batch-distiller): keyed by its pot (registered, or queued to be); its accounts on the basis.
            for(var e:stills.entrySet()){var u=e.getValue();if(e.getKey()!=u.id()||u.id()>=nextIdentity||u.head().moles().length!=count||u.venting().moles().length!=count)throw new IllegalArgumentException("Invalid batch still "+e.getKey());}
            // A fluid converter (batch 2026-11-12-fluid-conversion): keyed by its vessel's identity, its ports' identities given.
            for(var e:converters.entrySet()){var u=e.getValue();if(e.getKey()!=u.id()||u.id()>=nextIdentity||u.drain()>=nextIdentity||u.drainValve()>=nextIdentity||u.fill()>=nextIdentity||u.fillValve()>=nextIdentity)throw new IllegalArgumentException("Invalid fluid converter "+e.getKey());}
            // A cut desalter's accounts (batch 2026-11-24-test-world-desalter): keyed by its vessel's identity, on the basis.
            for(var e:desalters.entrySet()){var u=e.getValue();if(e.getKey()!=u.id()||u.id()>=nextIdentity||u.accounts().getFirst().account().moles().length!=count)throw new IllegalArgumentException("Invalid desalter accounts "+e.getKey());}
            // A boiler unit (steam generation batch, WP3): keyed by its vessel's identity, on the basis, as a desalter's.
            for(var e:boilers.entrySet()){var u=e.getValue();if(e.getKey()!=u.id()||u.id()>=nextIdentity||desalters.containsKey(u.id())||u.accounts().getFirst().account().moles().length!=count)throw new IllegalArgumentException("Invalid boiler unit "+e.getKey());}
            // A tower unit (steam generation batch, WP7): keyed by its basin's identity, its ports' identities given, on the basis.
            for(var e:towers.entrySet()){var u=e.getValue();if(e.getKey()!=u.id()||u.id()>=nextIdentity||u.makeupIn()>=nextIdentity||u.makeupGive()>=nextIdentity||u.blowdownTake()>=nextIdentity||u.blowdownOut()>=nextIdentity||u.accounts().getFirst().account().moles().length!=count)throw new IllegalArgumentException("Invalid tower unit "+e.getKey());}
            // A reactor unit (W2.8): keyed by its vessel's identity, on the basis, no desalter's or boiler's.
            for(var e:reactors.entrySet()){var u=e.getValue();if(e.getKey()!=u.id()||u.id()>=nextIdentity||desalters.containsKey(u.id())||boilers.containsKey(u.id())||u.accounts().getFirst().account().moles().length!=count)throw new IllegalArgumentException("Invalid reactor unit "+e.getKey());}
            // A gas purifier unit (batch 2026-12-23-test-world-hydroprocessing, PG): keyed by its vessel's identity, on the basis, no other unit's.
            for(var e:purifiers.entrySet()){var u=e.getValue();if(e.getKey()!=u.id()||u.id()>=nextIdentity||desalters.containsKey(u.id())||boilers.containsKey(u.id())||reactors.containsKey(u.id())||u.accounts().getFirst().account().moles().length!=count)throw new IllegalArgumentException("Invalid purifier unit "+e.getKey());}
            // A storage tank's unit (batch 2026-12-25-amine-absorption): keyed by its vessel's identity, on the basis, no other unit's.
            for(var e:storages.entrySet()){var u=e.getValue();if(e.getKey()!=u.id()||u.id()>=nextIdentity||desalters.containsKey(u.id())||boilers.containsKey(u.id())||reactors.containsKey(u.id())||purifiers.containsKey(u.id())||u.contents().account().moles().length!=count)throw new IllegalArgumentException("Invalid storage unit "+e.getKey());}
            // A check valve's stock: keyed by its pipe's identity, on the basis.
            for(var e:checks.entrySet()){var u=e.getValue();if(e.getKey()!=u.id()||u.id()>=nextIdentity||u.stock().account().moles().length!=count)throw new IllegalArgumentException("Invalid check valve "+e.getKey());}
            // A substation's buffer unit (batch 2026-12-01-control-system, brief 18): an identity of its own, beside the devices,
            // the column and shaft units; one unit per origin.
            var bufferCells=new HashSet<PhysicalFluidTopology.Position>();
            for(var e:buffers.entrySet()) {
                var u=e.getValue();
                if(e.getKey()!=u.id()||u.id()>=nextIdentity||active.containsKey(u.id())||columns.containsKey(u.id())||shafts.containsKey(u.id()))throw new IllegalArgumentException("Invalid buffer unit identity "+u.id());
                if(!bufferCells.add(u.position()))throw new IllegalArgumentException("Two buffer units at "+u.position());
            }
            Objects.requireNonNull(builds);for(long id:builds.paints().keySet())if(id>=nextIdentity)throw new IllegalArgumentException("Paint of an identity never given: "+id);
            for(long id:builds.racks().keySet())if(id>=nextIdentity)throw new IllegalArgumentException("Rack frame of an identity never given: "+id);
        }
        public static Snapshot empty(){return empty(com.wormzjl.icheme.science.material.MaterialRuntime.current());}
        public static Snapshot empty(com.wormzjl.icheme.science.material.MaterialCatalog catalog) {
            var basis=FluidBasis.capture(catalog);int count=basis.components().size();
            return new Snapshot(0,1,Map.of(),List.of(),MaterialTotal.empty(count),MaterialTotal.empty(count),basis);
        }
    }
    /**
     * A staged change: one queued event, or a batch of queued events applied together with their accounting. Nothing
     * changes until {@link #commit}, which refuses a preparation made against another state of the ledger or at
     * another online tick.
     */
    public static final class Prepared {
        private final long version,preparedTick,nextIdentity;
        private final Event event;
        private final List<Event> applied;
        private final MaterialTotal constructed,destroyed;
        private final Map<UUID,RecoveredSolid> recoveries;
        private Prepared(long version,long preparedTick,long nextIdentity,Event event,List<Event> applied,MaterialTotal constructed,MaterialTotal destroyed,Map<UUID,RecoveredSolid> recoveries) {
            this.version=version;this.preparedTick=preparedTick;this.nextIdentity=nextIdentity;this.event=event;this.applied=List.copyOf(applied);
            this.constructed=constructed;this.destroyed=destroyed;this.recoveries=Map.copyOf(recoveries);
        }
        /** The queued event, or the first applied one. */
        public Event event(){return event;}
    }
    /** What an event reads and writes, for ordering: the identities it touches and edits, and their positions. */
    public record Footprint(Event event,Set<Long> ids,Set<PhysicalFluidTopology.Position> positions) {
        public boolean meets(Set<Long> otherIds,Set<PhysicalFluidTopology.Position> otherPositions){return !Collections.disjoint(ids,otherIds)||!Collections.disjoint(positions,otherPositions);}
    }
    // The ledger is kept as live, indexed collections, so queuing an event and applying a batch of them cost time in
    // the edits they carry, not in the size of the registry. A Snapshot - what a checkpoint saves - is built from them
    // on demand, validated as a restored one is, and shared (the same immutable parts) until the ledger changes.
    private final Thread owner=Thread.currentThread();
    private long onlineTick,nextIdentity,version;
    /** Moves only when {@link #active} does: with every applied event. */
    private long appliedVersion;
    private final FluidBasis basis;
    private MaterialTotal constructed,destroyed;
    private final Restated restated;
    private final Map<Long,Registration> active=new HashMap<>(),latest=new HashMap<>();
    private final Map<PhysicalFluidTopology.Position,Long> activeAt=new HashMap<>(),latestAt=new HashMap<>();
    private final ArrayList<Event> events=new ArrayList<>();
    private final LinkedHashMap<UUID,RecoveredSolid> recoveries=new LinkedHashMap<>();
    // The column units (batch 2026-10-28-column-operation), by identity, in the order they were made.
    private final LinkedHashMap<Long,ColumnUnit> columns=new LinkedHashMap<>();
    // The shaft units (batch 2026-11-03-rotating-machinery W3), by identity, in the order they were made.
    private final LinkedHashMap<Long,ShaftUnit> shafts=new LinkedHashMap<>();
    // Their read-only live view, and each unit's cell to its identity (M-09: the engine reads them every step, no copy).
    private final Map<Long,ShaftUnit> shaftsView=Collections.unmodifiableMap(shafts);
    private final HashMap<PhysicalFluidTopology.Position,Long> shaftAt=new HashMap<>();
    // The electric stores (W5) as last handed over: the engine keeps them live ({@link ElectricStores}) and sets them here.
    private Map<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts> stores=Map.of();
    // The machines' health (W10b, M-12) as last handed over: the engine keeps it live ({@link MachineHealth}) and sets it here.
    private Map<Long,Double> health=Map.of();
    // The walls' facts (batch 2026-11-16-fouling-corrosion, WP2) as last handed over: the engine keeps them live ({@link Integrity}) and sets them here.
    private Map<Long,IntegrityFacts> integrity=Map.of();
    // The batch stills (batch 2026-11-09-batch-distiller), by their pots' identities.
    private final LinkedHashMap<Long,StillUnit> stills=new LinkedHashMap<>();
    // The fluid converters (batch 2026-11-12-fluid-conversion), by their vessels' identities.
    private final LinkedHashMap<Long,ConverterUnit> converters=new LinkedHashMap<>();
    // The cut desalters' accounts (batch 2026-11-24-test-world-desalter), by their vessels' identities.
    private final LinkedHashMap<Long,DesalterUnit> desalters=new LinkedHashMap<>();
    // The boiler units (steam generation batch, WP3), by their vessels' identities.
    private final LinkedHashMap<Long,BoilerUnit> boilers=new LinkedHashMap<>();
    // The cooling towers' makeup and blowdown units (steam generation batch, WP7), by their basins' identities.
    private final LinkedHashMap<Long,TowerUnit> towers=new LinkedHashMap<>();
    // The trickle-bed reactor units (batch 2026-12-11-catalyst-trickle-bed, W2.8), by their vessels' identities.
    private final LinkedHashMap<Long,ReactorUnit> reactors=new LinkedHashMap<>();
    // The gas purifier units (batch 2026-12-23-test-world-hydroprocessing, PG), by their vessels' identities.
    private final LinkedHashMap<Long,PurifierUnit> purifiers=new LinkedHashMap<>();
    // The storage tanks' units (batch 2026-12-25-amine-absorption), by their vessels' identities.
    private final LinkedHashMap<Long,StorageUnit> storages=new LinkedHashMap<>();
    // The check valves with what stands in them (batch 2026-12-25-amine-absorption), by their pipes' identities.
    private final LinkedHashMap<Long,CheckUnit> checks=new LinkedHashMap<>();
    // The substations' buffer units (batch 2026-12-01-control-system, brief 18), by identity, and each origin to its identity.
    private final LinkedHashMap<Long,BufferUnit> buffers=new LinkedHashMap<>();
    // The units' read-only live views (batch 2026-12-23-codebase-optimization: read at every decision point, no copy). A
    // reader that takes units out of the ledger while it goes through one goes through a copy.
    private final Map<Long,ColumnUnit> columnsView=Collections.unmodifiableMap(columns);
    private final Map<Long,StillUnit> stillsView=Collections.unmodifiableMap(stills);
    private final Map<Long,DesalterUnit> desaltersView=Collections.unmodifiableMap(desalters);
    private final Map<Long,BoilerUnit> boilersView=Collections.unmodifiableMap(boilers);
    private final Map<Long,ReactorUnit> reactorsView=Collections.unmodifiableMap(reactors);
    private final Map<Long,PurifierUnit> purifiersView=Collections.unmodifiableMap(purifiers);
    private final Map<Long,StorageUnit> storagesView=Collections.unmodifiableMap(storages);
    private final Map<Long,CheckUnit> checksView=Collections.unmodifiableMap(checks);
    private final HashMap<PhysicalFluidTopology.Position,Long> bufferAt=new HashMap<>();
    private final Map<Long,Registration> activeView=Collections.unmodifiableMap(active),latestView=Collections.unmodifiableMap(latest);
    private final List<Event> eventsView=Collections.unmodifiableList(events);
    private final Map<UUID,RecoveredSolid> recoveriesView=Collections.unmodifiableMap(recoveries);
    // The build facts (batch 2026-11-03-save-corruption), live: an edit costs O(1). builds is their shared immutable copy,
    // null after an edit until the next snapshot makes it. A build edit leaves version alone, so it neither stales a
    // topology preparation nor makes the next snapshot copy the registry.
    private final HashMap<Long,LinePaint> paints=new HashMap<>();
    private final HashMap<PhysicalFluidTopology.Position,Structure> structures=new HashMap<>();
    private final HashMap<Long,RackFrame> racks=new HashMap<>();
    private final HashMap<Long,String> names=new HashMap<>();
    private final Map<PhysicalFluidTopology.Position,Set<Long>> ruptures=new HashMap<>();
    private Builds builds;
    private Snapshot shared;private long sharedVersion;
    public WorldTopologyLedger(Snapshot restored) {
        Objects.requireNonNull(restored);onlineTick=restored.onlineTick;nextIdentity=restored.nextIdentity;basis=restored.basis;constructed=restored.constructed;destroyed=restored.destroyed;restated=restored.restated;
        for(var r:restored.active.values()){active.put(r.device.id(),r);for(var cell:r.device.cells())activeAt.put(cell,r.device.id());}
        latest.putAll(active);latestAt.putAll(activeAt);
        // Every queued event must apply to the registry before it, in order, as when it was queued.
        for(var event:restored.events){check(latest,latestAt,event.edits);apply(latest,latestAt,event.edits);events.add(event);}
        recoveries.putAll(restored.recoveries);columns.putAll(restored.columns);shafts.putAll(restored.shafts);for(var u:shafts.values())shaftAt.put(u.position(),u.id());stores=restored.stores;health=restored.health;integrity=restored.integrity;stills.putAll(restored.stills);converters.putAll(restored.converters);desalters.putAll(restored.desalters);boilers.putAll(restored.boilers);towers.putAll(restored.towers);reactors.putAll(restored.reactors);purifiers.putAll(restored.purifiers);storages.putAll(restored.storages);checks.putAll(restored.checks);
        buffers.putAll(restored.buffers);for(var u:buffers.values())bufferAt.put(u.position(),u.id());
        paints.putAll(restored.builds.paints());structures.putAll(restored.builds.structures());racks.putAll(restored.builds.racks());names.putAll(restored.builds.names());ruptures.putAll(restored.builds.ruptures());builds=restored.builds;
        shared=restored;sharedVersion=version;
    }
    private void owned(){if(Thread.currentThread()!=owner)throw new IllegalStateException("World topology belongs to the server thread");}
    /** The ledger as a checkpoint saves it. While the ledger is unchanged every snapshot shares the same immutable parts. */
    public Snapshot snapshot() {
        owned();
        if(builds==null)builds=new Builds(paints,structures,racks,names,ruptures);
        if(sharedVersion!=version){shared=new Snapshot(onlineTick,nextIdentity,Map.copyOf(active),List.copyOf(events),constructed,destroyed,basis,Map.copyOf(recoveries),restated,Map.copyOf(columns),Map.copyOf(shafts),stores,health,builds,Map.copyOf(stills),Map.copyOf(converters),integrity,Map.copyOf(desalters),Map.copyOf(buffers),Map.copyOf(boilers),Map.copyOf(towers),Map.copyOf(reactors),Map.copyOf(purifiers),Map.copyOf(storages),Map.copyOf(checks));sharedVersion=version;}
        else if(shared.onlineTick!=onlineTick||shared.builds!=builds)shared=new Snapshot(onlineTick,shared.nextIdentity,shared.active,shared.events,shared.constructed,shared.destroyed,shared.basis,shared.recoveries,shared.restated,shared.columns,shared.shafts,shared.stores,shared.health,builds,shared.stills,shared.converters,shared.integrity,shared.desalters,shared.buffers,shared.boilers,shared.towers,shared.reactors,shared.purifiers,shared.storages,shared.checks);
        return shared;
    }
    Set<Long> rupturesAt(PhysicalFluidTopology.Position pos){owned();return ruptures.getOrDefault(pos,Set.of());}
    void rupture(PhysicalFluidTopology.Position pos,long destroyedId) {
        owned();
        if (destroyedId<=0) throw new IllegalArgumentException("Invalid destroyed device");
        var missing=new HashSet<>(rupturesAt(pos));
        missing.add(destroyedId);
        ruptures.put(pos,Set.copyOf(missing));
        builds=null;
    }
    void forgetRupture(PhysicalFluidTopology.Position pos){owned();if(ruptures.remove(pos)!=null)builds=null;}
    /** The build facts as the next snapshot holds them. */
    public Builds builds(){owned();if(builds==null)builds=new Builds(paints,structures,racks,names,ruptures);return builds;}
    /** A count that moves with every change of {@link #active()} (an applied event), so a reader can tell when what it derived
     * from the registrations is stale. A unit's booking, an identity, a queued event and the build facts leave it alone. */
    public long version(){owned();return appliedVersion;}
    /** The paint of line {@code id}, or null for a bare line: a live read, no copy. */
    public LinePaint paint(long id){owned();return paints.get(id);}
    /** The structure whose origin is {@code origin}, or null: a live read, no copy. */
    public Structure structure(PhysicalFluidTopology.Position origin){owned();return structures.get(origin);}
    /**
     * Paints the line {@code id}, a registered or queued identity; null or a bare line removes its entry. A build fact:
     * no flow changes, nothing is queued. The paint leaves with its identity, when the edit that removes it applies.
     */
    public void paint(long id,LinePaint paint) {
        owned();if(!latest.containsKey(id))throw new IllegalArgumentException("Paint of an unregistered identity "+id);
        if(paint!=null&&paint.bare())paint=null;
        if(Objects.equals(paints.get(id),paint))return;
        if(paint==null)paints.remove(id);else paints.put(id,paint);builds=null;
    }
    /** The name of one-block device {@code id} (N1), empty for none: a live read, no copy. */
    public String name(long id){owned();return names.getOrDefault(id,com.wormzjl.icheme.science.equipment.DeviceName.NONE);}
    /**
     * Names one-block device {@code id}, a registered or queued identity; an empty name removes its entry. A build fact: no
     * flow changes, nothing is queued. The name leaves with its identity, as a line's paint does.
     */
    public void name(long id,String name) {
        owned();if(!latest.containsKey(id))throw new IllegalArgumentException("Name of an unregistered identity "+id);
        if(name==null||name.isEmpty()){if(names.remove(id)!=null)builds=null;return;}
        if(!named(name))throw new IllegalArgumentException("Invalid device name of "+id);
        if(!name.equals(names.put(id,name)))builds=null;
    }
    /** The frame of the rack cell lane {@code id} lies in, or null where none is held: a live read, no copy. */
    public RackFrame rack(long id){owned();return racks.get(id);}
    /**
     * Records the frame of the rack cell rack lane {@code id} lies in, a registered or queued identity; null removes it. A
     * build fact: no flow changes, nothing is queued. The frame leaves with its identity, as a line's paint does.
     */
    public void rack(long id,RackFrame frame) {
        owned();var lane=latest.get(id);
        if(lane==null||lane.device.position().lane()<=0||lane.device.port())throw new IllegalArgumentException("Rack frame of an identity that is no rack lane: "+id);
        if(Objects.equals(racks.get(id),frame))return;
        if(frame==null)racks.remove(id);else racks.put(id,frame);builds=null;
    }
    /** Records the structure whose origin is {@code origin}; null removes it. A build fact: no flow changes, nothing is queued. */
    public void structure(PhysicalFluidTopology.Position origin,Structure structure) {
        owned();Objects.requireNonNull(origin);if(origin.lane()!=0)throw new IllegalArgumentException("A structure's origin is a block, not a rack lane");
        if(Objects.equals(structures.get(origin),structure))return;
        if(structure==null)structures.remove(origin);else structures.put(origin,structure);builds=null;
    }
    public long onlineTick(){owned();return onlineTick;}
    public long nextIdentity(){owned();return nextIdentity;}
    public boolean hasPendingEvents(){owned();return !events.isEmpty();}
    /** Queued events in timestamp order: a live, unmodifiable view. */
    public List<Event> events(){owned();return eventsView;}
    /** Undelivered solid recoveries: a live, unmodifiable view. */
    public Map<UUID,RecoveredSolid> recoveries(){owned();return recoveriesView;}
    public boolean hasRecoveries(){owned();return !recoveries.isEmpty();}
    /** The applied registry: a live, unmodifiable view. */
    public Map<Long,Registration> active(){owned();return activeView;}
    /** The registry with every queued event applied: a live, unmodifiable view. */
    public Map<Long,Registration> latest(){owned();return latestView;}
    /** The device at a position in the applied registry, or null. */
    public Registration activeAt(PhysicalFluidTopology.Position position){owned();Long id=activeAt.get(position);return id==null?null:active.get(id);}
    /** The device at a position once every queued event applies, or null. */
    public Registration latestAt(PhysicalFluidTopology.Position position){owned();Long id=latestAt.get(position);return id==null?null:latest.get(id);}
    /** Whether a queued event places, edits or removes this identity. */
    public boolean pending(long id){owned();var last=latest.get(id);var applied=active.get(id);return last!=applied&&(last==null||applied==null||last.revision!=applied.revision);}
    /** Whether a queued event names this identity: unlike {@link #pending}, also one placed and removed again, which leaves the two registries alike. The queue is walked. */
    public boolean queued(long id) {
        owned();for(var event:events)for(var edit:event.edits)if(edit.id==id)return true;
        return false;
    }
    public void tick(){owned();onlineTick=Math.addExact(onlineTick,1);}
    /** The caller allocates from nextIdentity, then installs event fences before publishing this preparation. */
    public Prepared queue(List<Edit> edits,Set<Long> touched,long nextIdentity){return queue(edits,touched,nextIdentity,null);}
    public Prepared queue(List<Edit> edits,Set<Long> touched,long nextIdentity,Recovery recovery) {
        owned();if(events.size()>=MAXIMUM_EVENTS)throw new IllegalStateException("Topology history capacity exhausted");
        if(nextIdentity<this.nextIdentity)throw new IllegalArgumentException("Identity sequence moved backwards");
        for(var edit:edits)if(edit.replacement!=null&&!latest.containsKey(edit.id)&&edit.id<this.nextIdentity)throw new IllegalStateException("Retired physical identity cannot be reused");
        check(latest,latestAt,edits);
        int count=basis.components().size();
        for(var edit:edits)if(edit.replacement!=null) {
            if(edit.id>=nextIdentity)throw new IllegalArgumentException("New identity was not reserved");
            if(edit.replacement.spec().components()!=count)throw new IllegalArgumentException("Topology event axis mismatch");
        }
        var event=new Event(UUID.randomUUID(),onlineTick,edits,touched,recovery);
        return new Prepared(version,onlineTick,nextIdentity,event,List.of(),null,null,Map.of());
    }
    /** What every queued event reads and writes, in queue order. A position is the one the last queued edit gives an
     * identity, else its applied one; only the identities the queued events name are looked up, so the cost follows the
     * queue, not the size of the world. */
    public List<Footprint> footprints() {
        owned();var edited=new HashMap<Long,Set<PhysicalFluidTopology.Position>>();
        for(var event:events)for(var edit:event.edits)if(edit.replacement!=null)edited.put(edit.id,edit.replacement.device.cells());
        var result=new ArrayList<Footprint>(events.size());
        for(var event:events) {
            var ids=new HashSet<>(event.touched);for(var edit:event.edits)ids.add(edit.id);
            var locations=new HashSet<PhysicalFluidTopology.Position>();
            for(long id:ids){var cells=edited.get(id);if(cells==null){var record=active.get(id);if(record!=null)cells=record.device.cells();}if(cells!=null)locations.addAll(cells);}
            result.add(new Footprint(event,ids,locations));
        }
        return result;
    }
    /**
     * Stage a batch of queued events applied together, in queue order, with the batch's construction and destruction
     * accounting. Every event of the batch must meet no earlier queued event outside the batch (identities and
     * positions, as {@link Footprint#meets} decides); events of the batch may depend on earlier ones in it. The caller
     * aligns their owners and applies them at one tick.
     */
    public Prepared applyBatch(List<UUID> eventIds,Collection<PassiveNetwork.Reservoir> additions,Collection<PassiveNetwork.Reservoir> removals,double[] weights,long nextIdentity) {
        return applyBatch(eventIds,additions,removals,weights,null,nextIdentity);
    }
    /** {@link #applyBatch(List,Collection,Collection,double[],long)}, booking the placed and removed stocks' tags on the world
     * model's tag axis {@code tags} ({@link MaterialTotal#plus(Collection,List,double[],TagModel)}). */
    public Prepared applyBatch(List<UUID> eventIds,Collection<PassiveNetwork.Reservoir> additions,Collection<PassiveNetwork.Reservoir> removals,double[] weights,TagModel tags,long nextIdentity) {
        owned();if(nextIdentity<this.nextIdentity)throw new IllegalStateException("Identity sequence moved backwards");
        var wanted=new HashSet<>(eventIds);if(wanted.isEmpty()||wanted.size()!=eventIds.size())throw new IllegalArgumentException("Empty or repeated topology batch");
        var batch=new ArrayList<Event>();var blockedIds=new HashSet<Long>();var blockedPositions=new HashSet<PhysicalFluidTopology.Position>();
        for(var footprint:footprints()) {
            if(!wanted.contains(footprint.event.id)){blockedIds.addAll(footprint.ids);blockedPositions.addAll(footprint.positions);continue;}
            if(footprint.meets(blockedIds,blockedPositions))throw new IllegalStateException("Topology event has unresolved earlier dependencies");
            batch.add(footprint.event);
        }
        if(batch.size()!=wanted.size())throw new IllegalStateException("Topology event has unresolved earlier dependencies");
        // The batch is validated against the applied registry, each event after the ones before it.
        var overlay=new Overlay(active,activeAt);for(var event:batch)overlay.check(event.edits);
        return new Prepared(version,onlineTick,nextIdentity,batch.getFirst(),batch,constructed.plus(additions,basis.components(),weights,tags),destroyed.plus(removals,basis.components(),weights,tags),Map.of());
    }
    public Prepared withRecovery(Prepared prepared,RecoveredSolid recovery){
        validate(prepared);if(prepared.applied.isEmpty())throw new IllegalArgumentException("Only an application can queue a recovery");
        var pending=new LinkedHashMap<>(prepared.recoveries);if(recoveries.containsKey(prepared.event.id)||pending.putIfAbsent(prepared.event.id,recovery)!=null)throw new IllegalStateException("Duplicate recovery");
        if(recoveries.size()+pending.size()>MAXIMUM_EVENTS)throw new IllegalArgumentException("Recovery queue is full");
        return new Prepared(prepared.version,prepared.preparedTick,prepared.nextIdentity,prepared.event,prepared.applied,prepared.constructed,prepared.destroyed,pending);
    }
    public void deliveredRecovery(UUID identity){owned();if(recoveries.remove(identity)==null)throw new IllegalStateException("Recovery is no longer owned");version++;}
    /** A removed heat-exchanging unit takes the heat it held in transit along (plan section 5.2, J): booked as destroyed
     * energy, as a removed vessel's contents are. */
    public void removedHeat(double joule) {
        owned();if(!Double.isFinite(joule))throw new IllegalArgumentException("Invalid removed heat");if(joule==0)return;
        destroyed=new MaterialTotal(destroyed.moles(),destroyed.totalEnergy()+joule,destroyed.solidMasses(),destroyed.tagMasses());version++;
    }
    /**
     * A unit's conversion between a tag and a compound (WP7c: a column's receiver turns an ion tag into its gas or back):
     * {@code made} the compound made per world component, mol, signed; {@code joule} the energy it brought, signed; and
     * {@code consumed} the tag consumed, kg by id, signed. Positive moles add to the constructed totals, negative ones to the
     * destroyed (a total holds no negative moles); the energy is signed on the constructed side and the tag kilograms on the
     * destroyed side, so a closure of stock, accounts and destroyed less constructed holds for moles, energy and each tag.
     */
    public void converted(double[] made,double joule,Map<String,Double> consumed){converted(made,joule,consumed,com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY);}
    /** {@link #converted(double[], double, Map)} with inert solids made ({@code gained}, constructed) and taken up ({@code lost}, destroyed): a storage tank's salts. */
    public void converted(double[] made,double joule,Map<String,Double> consumed,com.wormzjl.icheme.science.fluid.state.SolidInventory gained,com.wormzjl.icheme.science.fluid.state.SolidInventory lost) {
        owned();if(made.length!=constructed.moles().length||!Double.isFinite(joule))throw new IllegalArgumentException("Invalid conversion");
        var plus=constructed.moles();var minus=destroyed.moles();boolean any=joule!=0;
        for(int c=0;c<made.length;c++){double n=made[c];if(!Double.isFinite(n))throw new IllegalArgumentException("Invalid conversion");if(n>0)plus[c]+=n;else if(n<0)minus[c]-=n;any|=n!=0;}
        var tags=new TreeMap<>(destroyed.tagMasses());
        for(var e:consumed.entrySet()){if(!Double.isFinite(e.getValue()))throw new IllegalArgumentException("Invalid conversion");if(e.getValue()!=0){tags.merge(e.getKey(),e.getValue(),Double::sum);any=true;}}
        if(!any&&gained.empty()&&lost.empty())return;
        constructed=new MaterialTotal(plus,constructed.totalEnergy()+joule,solidsPlus(constructed.solidMasses(),gained),constructed.tagMasses());
        destroyed=new MaterialTotal(minus,destroyed.totalEnergy(),solidsPlus(destroyed.solidMasses(),lost),tags);version++;
    }
    private static Map<String,Double> solidsPlus(Map<String,Double> masses,com.wormzjl.icheme.science.fluid.state.SolidInventory solids) {
        if(solids.empty())return masses;
        var out=new TreeMap<>(masses);for(var p:solids.populations())out.merge(p.material().id()+"@"+p.size().metres(),p.massKg(),Double::sum);return out;
    }
    /** The column units (batch 2026-10-28-column-operation): a copy, by identity. */
    public Map<Long,ColumnUnit> columns(){owned();return columnsView;}
    /** The column unit {@code id}, or null. */
    public ColumnUnit column(long id){owned();return columns.get(id);}
    /** Installs or replaces a column unit's facts. A new one takes an identity reserved below {@link #nextIdentity()}. */
    public void column(ColumnUnit unit) {
        owned();if(unit.id()>=nextIdentity||active.containsKey(unit.id())||latest.containsKey(unit.id()))throw new IllegalArgumentException("Invalid column unit identity");
        int count=basis.components().size();
        for(var s:unit.stations())if(s.account().moles().length!=count||s.tags()!=null&&!s.tags().on(count)||s.owed()!=null&&s.owed().account().moles().length!=count)throw new IllegalArgumentException("Column account axis mismatch");
        columns.put(unit.id(),unit);version++;
    }
    /**
     * A column unit dismantled with its column: its accounts leave the world, booked as destroyed material (plan section 12),
     * as a removed vessel's contents are, their tags by tag id (WP7a; an account's debt with its sign). Its totals go with it.
     * A station that holds moles with no tags stated is refused: its owner states them first ({@code ColumnOperation.explicit}),
     * so no default profile is dropped. What a station owes leaves with it: less destroyed, or made where the column held too little.
     */
    public void removeColumn(long id) {
        owned();var unit=columns.get(id);if(unit==null)return;
        for(var s:unit.stations())if(s.implicitTags())throw new IllegalStateException("Column unit "+id+" leaves with a station of no tags stated on moles held");
        columns.remove(id);
        var moles=destroyed.moles();double energy=destroyed.totalEnergy();var solids=new TreeMap<>(destroyed.solidMasses());var tags=new TreeMap<>(destroyed.tagMasses());
        for(var s:unit.stations()) {
            var n=s.account().moles();for(int c=0;c<n.length;c++)moles[c]+=n[c];energy+=s.account().energy();
            for(var p:s.solids().populations())solids.merge(p.material().id()+"@"+p.size().metres(),p.massKg(),Double::sum);
            bookTags(tags,s.tags(),1);
            if(s.owed()!=null){var o=s.owed().account().moles();for(int c=0;c<o.length;c++)moles[c]-=o[c];energy-=s.owed().account().energy();bookTags(tags,s.owed().tags(),-1);}
        }
        var made=new double[moles.length];boolean any=false;for(int c=0;c<moles.length;c++)if(moles[c]<0){made[c]=-moles[c];moles[c]=0;any=true;}
        if(any){var n=constructed.moles();for(int c=0;c<n.length;c++)n[c]+=made[c];constructed=new MaterialTotal(n,constructed.totalEnergy(),constructed.solidMasses(),constructed.tagMasses());}
        destroyed=new MaterialTotal(moles,energy,solids,tags);version++;
    }
    /** The cut desalters' accounts (batch 2026-11-24-test-world-desalter): a copy, by their vessels' identities. */
    public Map<Long,DesalterUnit> desalters(){owned();return desaltersView;}
    /** Desalter {@code id}'s accounts, or null (none booked yet). */
    public DesalterUnit desalter(long id){owned();return desalters.get(id);}
    /** Installs or replaces a desalter's accounts, keyed by its vessel's identity, on the basis. */
    public void desalter(DesalterUnit unit) {
        owned();if(unit.id()>=nextIdentity)throw new IllegalArgumentException("Invalid desalter identity "+unit.id());
        if(unit.accounts().getFirst().account().moles().length!=basis.components().size())throw new IllegalArgumentException("Desalter account axis mismatch");
        desalters.put(unit.id(),unit);version++;
    }
    /** A desalter gone from the registry: its accounts and its contents leave the world, booked as destroyed, as a dismantled column's are. */
    public void removeDesalter(long id) {
        owned();var unit=desalters.remove(id);if(unit==null)return;
        destroyed=destroyedPlus(unit.holdings(),Map.of());version++;
    }
    /** The boiler units (steam generation batch, WP3): a copy, by their vessels' identities. */
    public Map<Long,BoilerUnit> boilers(){owned();return boilersView;}
    /** Boiler {@code id}'s unit, or null (none booked yet). */
    public BoilerUnit boiler(long id){owned();return boilers.get(id);}
    /** Installs or replaces a boiler's unit, keyed by its vessel's identity, on the basis. */
    public void boiler(BoilerUnit unit) {
        owned();if(unit.id()>=nextIdentity)throw new IllegalArgumentException("Invalid boiler identity "+unit.id());
        if(unit.accounts().getFirst().account().moles().length!=basis.components().size())throw new IllegalArgumentException("Boiler account axis mismatch");
        boilers.put(unit.id(),unit);version++;
    }
    /**
     * A boiler gone from the registry: its accounts, its contents and its scale leave the world, booked as destroyed, as a
     * desalter's are; the scale as {@code hardness}.
     */
    public void removeBoiler(long id) {
        owned();var unit=boilers.remove(id);if(unit==null)return;
        destroyed=destroyedPlus(unit.holdings(),unit.scaleKg()>0?Map.of(BoilerCut.SCALE_TAG,unit.scaleKg()):Map.of());version++;
    }
    /**
     * A unit's holding that leaves the world whole (steam generation batch, WP4: a boiler's fuel account, burnt at its cycle):
     * its moles, energy, inert solids and tags booked as destroyed, as a removed unit's holdings are.
     */
    public void destroyed(DesalterUnit.Held held) {
        owned();if(held.account().moles().length!=basis.components().size())throw new IllegalArgumentException("Destroyed holding axis mismatch");
        destroyed=destroyedPlus(List.of(held),Map.of());version++;
    }
    /**
     * A unit port's MINT record (batch review F5): moles its island booked that no account gave (a generator's take past its
     * account, a void's booking back into its island), on the world list, booked as constructed, so the world's closure of
     * stock, accounts and destroyed less constructed stays exact. Nothing for an empty record.
     */
    public void minted(double[] moles) {
        owned();if(moles.length!=constructed.moles().length)throw new IllegalArgumentException("Minted axis mismatch");
        var plus=constructed.moles();boolean any=false;
        for(int c=0;c<moles.length;c++){double n=moles[c];if(!Double.isFinite(n)||n<0)throw new IllegalArgumentException("Invalid minted moles "+n);if(n>0){plus[c]+=n;any=true;}}
        if(!any)return;
        constructed=new MaterialTotal(plus,constructed.totalEnergy(),constructed.solidMasses(),constructed.tagMasses());version++;
    }
    /** The destroyed totals with {@code holdings} and {@code moreTags} (kg by tag id) added. */
    private MaterialTotal destroyedPlus(List<DesalterUnit.Held> holdings,Map<String,Double> moreTags){return plus(destroyed,holdings,moreTags);}
    /** {@code total} with {@code holdings} and {@code moreTags} (kg by tag id) added. */
    private MaterialTotal plus(MaterialTotal total,List<DesalterUnit.Held> holdings,Map<String,Double> moreTags) {
        var moles=total.moles();double energy=total.totalEnergy();var solids=new TreeMap<>(total.solidMasses());var tags=new TreeMap<>(total.tagMasses());
        for(var h:holdings) {
            var n=h.account().moles();for(int c=0;c<n.length;c++)moles[c]+=n[c];energy+=h.account().energy();
            for(var p:h.solids().populations())solids.merge(p.material().id()+"@"+p.size().metres(),p.massKg(),Double::sum);
            bookTags(tags,h.tags());
        }
        for(var e:moreTags.entrySet())tags.merge(e.getKey(),e.getValue(),Double::sum);
        return new MaterialTotal(moles,energy,solids,tags);
    }
    /** The cooling towers' makeup and blowdown units (steam generation batch, WP7): a copy, by their basins' identities. */
    public Map<Long,TowerUnit> towers(){owned();return Map.copyOf(towers);}
    /** Tower {@code id}'s unit, or null. */
    public TowerUnit tower(long id){owned();return towers.get(id);}
    /** The tower unit port {@code port} is one of, or null (a scan: a world holds few towers). */
    public TowerUnit towerOf(long port){owned();for(var u:towers.values())if(u.makeupIn()==port||u.makeupGive()==port||u.blowdownTake()==port||u.blowdownOut()==port)return u;return null;}
    /** Installs or replaces a tower's unit, keyed by its basin's identity, on the basis. */
    public void tower(TowerUnit unit) {
        owned();if(unit.id()>=nextIdentity)throw new IllegalArgumentException("Invalid tower identity "+unit.id());
        if(unit.accounts().getFirst().account().moles().length!=basis.components().size())throw new IllegalArgumentException("Tower account axis mismatch");
        towers.put(unit.id(),unit);version++;
    }
    /** The trickle-bed reactor units (W2.8): a copy, by their vessels' identities. */
    public Map<Long,ReactorUnit> reactors(){owned();return reactorsView;}
    /** Reactor {@code id}'s unit, or null (none booked yet). */
    public ReactorUnit reactor(long id){owned();return reactors.get(id);}
    /** Installs or replaces a reactor's unit, keyed by its vessel's identity, on the basis. */
    public void reactor(ReactorUnit unit) {
        owned();if(unit.id()>=nextIdentity)throw new IllegalArgumentException("Invalid reactor identity "+unit.id());
        if(unit.accounts().getFirst().account().moles().length!=basis.components().size())throw new IllegalArgumentException("Reactor account axis mismatch");
        reactors.put(unit.id(),unit);version++;
    }
    /**
     * A reactor gone from the registry, or no longer a reactor: its accounts leave the world, booked as destroyed, as a
     * desalter's are. Its catalyst is its facts' (the structure drops it as items, W3), outside the fluid books.
     */
    public void removeReactor(long id) {
        owned();var unit=reactors.remove(id);if(unit==null)return;
        destroyed=destroyedPlus(unit.holdings(),Map.of());version++;
    }
    /** The gas purifier units (batch 2026-12-23-test-world-hydroprocessing, PG): a view, by their vessels' identities. */
    public Map<Long,PurifierUnit> purifiers(){owned();return purifiersView;}
    /** Purifier {@code id}'s unit, or null (none booked yet). */
    public PurifierUnit purifier(long id){owned();return purifiers.get(id);}
    /** Installs or replaces a purifier's unit, keyed by its vessel's identity, on the basis. */
    public void purifier(PurifierUnit unit) {
        owned();if(unit.id()>=nextIdentity)throw new IllegalArgumentException("Invalid purifier identity "+unit.id());
        if(unit.accounts().getFirst().account().moles().length!=basis.components().size())throw new IllegalArgumentException("Purifier account axis mismatch");
        purifiers.put(unit.id(),unit);version++;
    }
    /** A purifier gone from the registry: its accounts leave the world, booked as destroyed, as a desalter's are. */
    public void removePurifier(long id) {
        owned();var unit=purifiers.remove(id);if(unit==null)return;
        destroyed=destroyedPlus(unit.holdings(),Map.of());version++;
    }
    /** The storage tanks' units (batch 2026-12-25-amine-absorption): a view, by their vessels' identities. */
    public Map<Long,StorageUnit> storages(){owned();return storagesView;}
    /** Tank {@code id}'s unit, or null (nothing booked yet). */
    public StorageUnit storage(long id){owned();return storages.get(id);}
    /** Installs or replaces a tank's unit, keyed by its vessel's identity, on the basis. */
    public void storage(StorageUnit unit) {
        owned();if(unit.id()>=nextIdentity)throw new IllegalArgumentException("Invalid storage identity "+unit.id());
        if(unit.contents().account().moles().length!=basis.components().size())throw new IllegalArgumentException("Storage contents axis mismatch");
        storages.put(unit.id(),unit);version++;
    }
    /** A tank gone from the registry: its contents leave the world, booked as destroyed, as a desalter's are. */
    public void removeStorage(long id) {
        owned();var unit=storages.remove(id);if(unit==null)return;
        destroyed=destroyedPlus(unit.holdings(),Map.of());version++;
    }
    /** The check valves with their stock (batch 2026-12-25-amine-absorption): a view, by their pipes' identities. */
    public Map<Long,CheckUnit> checks(){owned();return checksView;}
    /** Valve {@code id} with its stock, or null (nothing booked yet). */
    public CheckUnit check(long id){owned();return checks.get(id);}
    /** Installs or replaces a check valve's stock, keyed by its pipe's identity, on the basis. */
    public void check(CheckUnit unit) {
        owned();if(unit.id()>=nextIdentity)throw new IllegalArgumentException("Invalid check valve identity "+unit.id());
        if(unit.stock().account().moles().length!=basis.components().size())throw new IllegalArgumentException("Check valve stock axis mismatch");
        checks.put(unit.id(),unit);version++;
    }
    /** A check valve taken off or broken: its stock leaves the world, booked as destroyed, as a removed unit's is. */
    public void removeCheck(long id) {
        owned();var unit=checks.remove(id);if(unit==null)return;
        destroyed=destroyedPlus(unit.holdings(),Map.of());version++;
    }
    /** What a tank is placed holding ({@link StartingCharge}): its contents, whole, booked as constructed. */
    public void minted(DesalterUnit.Held held) {
        owned();if(held.account().moles().length!=basis.components().size())throw new IllegalArgumentException("Placed holding axis mismatch");
        constructed=plus(constructed,List.of(held),Map.of());version++;
    }
    /** A tower gone from the registry, or no longer a tower: its accounts leave the world, booked as destroyed, as a desalter's are. */
    public void removeTower(long id) {
        owned();var unit=towers.remove(id);if(unit==null)return;
        var moles=destroyed.moles();double energy=destroyed.totalEnergy();var solids=new TreeMap<>(destroyed.solidMasses());var tags=new TreeMap<>(destroyed.tagMasses());
        for(var h:unit.holdings()) {
            var n=h.account().moles();for(int c=0;c<n.length;c++)moles[c]+=n[c];energy+=h.account().energy();
            for(var p:h.solids().populations())solids.merge(p.material().id()+"@"+p.size().metres(),p.massKg(),Double::sum);
            bookTags(tags,h.tags());
        }
        destroyed=new MaterialTotal(moles,energy,solids,tags);version++;
    }
    /**
     * The live total of the units' account tags by tag id, kg, for the world's closure: the column stations' (WP7a), the
     * desalter units' accounts and contents (batch 2026-11-26-desalter-unit) and the batch stills' head and vent accounts (WP7b); an account of none stated counts its moles' default profile on {@code axis}.
     */
    public Map<String,Double> accountTags(com.wormzjl.icheme.science.solute.TagModel axis) {
        owned();var out=new TreeMap<String,Double>();
        for(var u:columns.values())for(var s:u.stations()){account(out,s.tags(),s.account(),axis);if(s.owed()!=null)bookTags(out,s.owed().tags(),-1);}
        for(var u:desalters.values())for(var h:u.holdings())account(out,h.tags(),h.account(),axis);
        // The boiler units' accounts and contents, and each one's scale as hardness (steam generation batch, WP3).
        for(var u:boilers.values()){for(var h:u.holdings())account(out,h.tags(),h.account(),axis);if(u.scaleKg()>0)out.merge(BoilerCut.SCALE_TAG,u.scaleKg(),Double::sum);}
        // The cooling towers' makeup and blowdown accounts (steam generation batch, WP7).
        for(var u:towers.values())for(var h:u.holdings())account(out,h.tags(),h.account(),axis);
        // The trickle-bed reactors' accounts (W2.8).
        for(var u:reactors.values())for(var h:u.holdings())account(out,h.tags(),h.account(),axis);
        // The gas purifiers' accounts.
        for(var u:purifiers.values())for(var h:u.holdings())account(out,h.tags(),h.account(),axis);
        // The storage tanks' contents.
        for(var u:storages.values())for(var h:u.holdings())account(out,h.tags(),h.account(),axis);
        // What stands in the check valves.
        for(var u:checks.values())for(var h:u.holdings())account(out,h.tags(),h.account(),axis);
        for(var u:stills.values()){account(out,u.headTags(),u.head(),axis);account(out,u.ventingTags(),u.venting(),axis);}
        return out;
    }
    private static void account(Map<String,Double> into,AccountTags tags,com.wormzjl.icheme.science.plant.column.ColumnCycle.Account account,com.wormzjl.icheme.science.solute.TagModel axis) {
        if(tags!=null){bookTags(into,tags);return;}
        if(axis.tagCount()==0)return;
        var kg=axis.defaults(account.moles()).kg();
        for(int q=0;q<kg.length;q++){double sum=0;for(double x:kg[q])sum+=x;if(sum!=0)into.merge(axis.tags().get(q).id(),sum,Double::sum);}
    }
    private static void bookTags(Map<String,Double> into,AccountTags tags){bookTags(into,tags,1);}
    private static void bookTags(Map<String,Double> into,AccountTags tags,int sign) {
        if(tags==null)return;
        for(var e:tags.byId().entrySet()){double kg=0;for(double x:e.getValue())kg+=sign*x;if(kg!=0)into.merge(e.getKey(),kg,Double::sum);}
    }
    /**
     * The shaft units (W3), by identity: a read-only live view (M-09), so a caller that keeps it sees later writes, and a
     * caller must not iterate it while it removes a unit. Its order is not part of the contract: no use may depend on it.
     */
    public Map<Long,ShaftUnit> shafts(){owned();return shaftsView;}
    /** The shaft unit whose cell is {@code position}, or null (M-09: an index, not a scan). */
    public ShaftUnit shaftAt(PhysicalFluidTopology.Position position){owned();Long id=shaftAt.get(position);return id==null?null:shafts.get(id);}
    /** The shaft unit {@code id}, or null. */
    public ShaftUnit shaft(long id){owned();return shafts.get(id);}
    /** The shaft units whose cell is in chunk {@code chunk} of {@code dimension}, by identity order of placement (registry first, W5c C1; a scan, as {@link #shaft(ShaftUnit)} makes). */
    public List<Long> shaftsIn(String dimension,long chunk) {
        owned();var out=new ArrayList<Long>();
        for(var u:shafts.values())if(u.position().dimension().equals(dimension)&&PhysicalRegistry.chunkOf(u.position())==chunk)out.add(u.id());
        return out;
    }
    /** Installs or replaces a shaft unit. A new one takes an identity reserved below {@link #nextIdentity()}. */
    public void shaft(ShaftUnit unit) {
        owned();if(unit.id()>=nextIdentity||active.containsKey(unit.id())||latest.containsKey(unit.id())||columns.containsKey(unit.id()))throw new IllegalArgumentException("Invalid shaft unit identity");
        Long there=shaftAt.get(unit.position());if(there!=null&&there!=unit.id())throw new IllegalArgumentException("Two shaft units at "+unit.position());
        var old=shafts.put(unit.id(),unit);if(old!=null&&!old.position().equals(unit.position()))shaftAt.remove(old.position());shaftAt.put(unit.position(),unit.id());if(!unit.equals(old))version++;
    }
    /** The electric stores (W5) as last set, by unit identity. */
    public Map<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts> stores(){owned();return stores;}
    /** Sets the electric stores (W5): the engine's live stores, handed over at its cadence and before a save. */
    public void stores(Map<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts> value){owned();var copy=Map.copyOf(value);if(!copy.equals(stores)){stores=copy;version++;}}
    /** The pumps' health (W10b) as last set, by device identity: only pumps below 1. */
    public Map<Long,Double> health(){owned();return health;}
    /** Sets the pumps' health (W10b): the engine's live values, handed over at its cadence and before a save. */
    public void health(Map<Long,Double> value){owned();var copy=Map.copyOf(value);if(!copy.equals(health)){health=copy;version++;}}
    /** The walls' facts (WP2 of batch 2026-11-16-fouling-corrosion) as last set, by device identity: only walls away from new and clean. */
    public Map<Long,IntegrityFacts> integrity(){owned();return integrity;}
    /** Sets the walls' facts: the engine's live values ({@link Integrity}), handed over at its cadence, after an event and before a save. */
    public void integrity(Map<Long,IntegrityFacts> value){owned();var copy=Map.copyOf(value);if(!copy.equals(integrity)){integrity=copy;version++;}}
    /** The substations' buffer units (batch 2026-12-01-control-system, brief 18): a copy, by identity. */
    public Map<Long,BufferUnit> buffers(){owned();return Map.copyOf(buffers);}
    /** The buffer unit {@code id}, or null. */
    public BufferUnit buffer(long id){owned();return buffers.get(id);}
    /** The buffer unit whose structure's origin is {@code position}, or null. */
    public BufferUnit bufferAt(PhysicalFluidTopology.Position position){owned();Long id=bufferAt.get(position);return id==null?null:buffers.get(id);}
    /** Installs or replaces a buffer unit. A new one takes an identity reserved below {@link #nextIdentity()}. */
    public void buffer(BufferUnit unit) {
        owned();if(unit.id()>=nextIdentity||active.containsKey(unit.id())||latest.containsKey(unit.id())||columns.containsKey(unit.id())||shafts.containsKey(unit.id()))throw new IllegalArgumentException("Invalid buffer unit identity "+unit.id());
        Long there=bufferAt.get(unit.position());if(there!=null&&there!=unit.id())throw new IllegalArgumentException("Two buffer units at "+unit.position());
        var old=buffers.put(unit.id(),unit);if(old!=null&&!old.position().equals(unit.position()))bufferAt.remove(old.position());bufferAt.put(unit.position(),unit.id());if(!unit.equals(old))version++;
    }
    /**
     * Forgets buffer unit {@code id} and its electric store's fact: the energy it held is lost with the broken structure, as a
     * broken motor's is (brief 18). Nothing else is booked: a store holds energy, no matter.
     */
    public void forgetBuffer(long id) {
        owned();var old=buffers.remove(id);if(old==null)return;
        bufferAt.remove(old.position());
        if(stores.containsKey(id)){var kept=new HashMap<>(stores);kept.remove(id);stores=Map.copyOf(kept);}
        version++;
    }
    /** Removes shaft unit {@code id}; a part holds no stock, so nothing is booked. */
    public void removeShaft(long id){owned();var old=shafts.remove(id);if(old!=null){shaftAt.remove(old.position());version++;}}
    /** The batch stills (batch 2026-11-09-batch-distiller): a copy, by their pots' identities. */
    public Map<Long,StillUnit> stills(){owned();return stillsView;}
    /** Drops batch still {@code id}'s facts without booking them (they moved to its new pot). */
    public void forgetStill(long id){owned();if(stills.remove(id)!=null)version++;}
    /** The batch still whose pot is {@code id}, or null. */
    public StillUnit still(long id){owned();return stills.get(id);}
    /** Installs or replaces a batch still's facts; its pot is a registered device. */
    public void still(StillUnit unit) {
        owned();if(!latest.containsKey(unit.id())&&!active.containsKey(unit.id()))throw new IllegalArgumentException("A batch still's pot is a registered device");
        int count=basis.components().size();
        if(unit.head().moles().length!=count||unit.venting().moles().length!=count
                ||unit.headTags()!=null&&!unit.headTags().on(count)||unit.ventingTags()!=null&&!unit.ventingTags().on(count))throw new IllegalArgumentException("Batch still account axis mismatch");
        var old=stills.put(unit.id(),unit);if(!unit.equals(old))version++;
    }
    /**
     * A batch still dismantled: what its head held leaves the world, booked as destroyed material, as a removed vessel's
     * contents are, the accounts' tags by tag id (WP7b); the heat left in its burning item goes with it, booked nowhere (it
     * never entered the fluid world). {@code leaving} is the stored still with every account's tags stated
     * ({@code Stills.explicit}); it is booked, and the stored unit is only removed. Its pot has already left the registry,
     * so no registration is asked for. A {@code leaving} that is null, of another id, or of other head or vent moles or
     * energy than the stored unit's is refused (IllegalArgumentException); one with an account that holds moles with no
     * tags stated is refused too (IllegalStateException), so no default profile is dropped. Returns the booked unit, or
     * null when no still is stored at {@code id}.
     */
    public StillUnit removeStill(long id,StillUnit leaving) {
        owned();var stored=stills.get(id);if(stored==null)return null;
        if(leaving==null||leaving.id()!=id||!sameAccount(stored.head(),leaving.head())||!sameAccount(stored.venting(),leaving.venting()))
            throw new IllegalArgumentException("Batch still "+id+" leaves with other facts than its stored ones");
        if(leaving.implicitTags())throw new IllegalStateException("Batch still "+id+" leaves with an account of no tags stated on moles held");
        stills.remove(id);var unit=leaving;
        var moles=destroyed.moles();double energy=destroyed.totalEnergy();var tags=new TreeMap<>(destroyed.tagMasses());
        for(var a:new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account[]{unit.head(),unit.venting()}){var n=a.moles();for(int c=0;c<n.length;c++)moles[c]+=n[c];energy+=a.energy();}
        bookTags(tags,unit.headTags());bookTags(tags,unit.ventingTags());
        destroyed=new MaterialTotal(moles,energy,destroyed.solidMasses(),tags);version++;return unit;
    }
    /** The same moles, bit for bit, and the same energy: an account's tags may differ, its material may not. */
    private static boolean sameAccount(com.wormzjl.icheme.science.plant.column.ColumnCycle.Account a,com.wormzjl.icheme.science.plant.column.ColumnCycle.Account b) {
        return Arrays.equals(a.moles(),b.moles())&&Double.compare(a.energy(),b.energy())==0;
    }
    /** The fluid converters (batch 2026-11-12-fluid-conversion): a copy, by their vessels' identities. */
    public Map<Long,ConverterUnit> converters(){owned();return Map.copyOf(converters);}
    /** The converter whose vessel is {@code id}, or null. */
    public ConverterUnit converter(long id){owned();return converters.get(id);}
    /** Installs or replaces a converter's facts; its vessel is a registered device. */
    public void converter(ConverterUnit unit) {
        owned();if(!latest.containsKey(unit.id())&&!active.containsKey(unit.id()))throw new IllegalArgumentException("A fluid converter's vessel is a registered device");
        var old=converters.put(unit.id(),unit);if(!unit.equals(old))version++;
    }
    /** Removes converter {@code id}. Its Forge tank and account were never in the fluid world, so nothing is booked. */
    public ConverterUnit removeConverter(long id){owned();var unit=converters.remove(id);if(unit!=null)version++;return unit;}
    /** Reserves {@code count} identities and returns the first. */
    public long reserve(int count){owned();if(count<1)throw new IllegalArgumentException("Reserve at least one identity");long first=nextIdentity;nextIdentity=Math.addExact(nextIdentity,count);version++;return first;}
    public void validate(Prepared prepared){owned();if(prepared.version!=version||prepared.preparedTick!=onlineTick)throw new IllegalStateException("Stale topology preparation");}
    public void commit(Prepared prepared) {
        validate(prepared);
        if(prepared.applied.isEmpty()){events.add(prepared.event);apply(latest,latestAt,prepared.event.edits);}
        else {
            var applied=Collections.newSetFromMap(new IdentityHashMap<Event,Boolean>());applied.addAll(prepared.applied);events.removeIf(applied::contains);
            for(var event:prepared.applied)apply(active,activeAt,event.edits);
            appliedVersion++;
            // A removed identity is never given again, so its line paint and its rack frame leave with it: one place for every removal path.
            for(var event:prepared.applied)for(var edit:event.edits)if(edit.replacement==null&&(paints.remove(edit.id)!=null|racks.remove(edit.id)!=null|names.remove(edit.id)!=null))builds=null;
            constructed=prepared.constructed;destroyed=prepared.destroyed;recoveries.putAll(prepared.recoveries);
        }
        nextIdentity=prepared.nextIdentity;version++;
    }
    /** Applies one event's edits, already checked against this registry, in order. */
    private static void apply(Map<Long,Registration> records,Map<PhysicalFluidTopology.Position,Long> at,List<Edit> edits) {
        for(var edit:edits) {
            var previous=records.get(edit.id);if(previous!=null)for(var cell:previous.device.cells())if(Objects.equals(at.get(cell),edit.id))at.remove(cell);
            if(edit.replacement==null)records.remove(edit.id);else{records.put(edit.id,edit.replacement.placed());for(var cell:edit.replacement.device.cells())at.put(cell,edit.id);}
        }
    }
    private static void check(Map<Long,Registration> records,Map<PhysicalFluidTopology.Position,Long> at,List<Edit> edits){new Overlay(records,at).check(edits);}
    /**
     * A registry with checked, not yet applied edits on top of it, so a whole event (or a batch) is validated without
     * touching the registry: every edit names a live identity or a new one at revision 0, keeps its kind and dimension,
     * advances its revision by one and never re-initialises a finite reservoir (a vessel's edit changes at most its
     * geometry, {@link FluidDeviceSpec#sameCharge}); after each event no two devices share a position. A device may move:
     * a layout refresh rebuilds a vessel or a machine where it now stands, and it keeps its identity and contents (batch
     * 2026-10-26-backward-compat, decision D7). Only the positions an event changes are examined; the rest of the
     * registry is valid already.
     */
    private static final class Overlay {
        private final Map<Long,Registration> base;private final Map<PhysicalFluidTopology.Position,Long> baseAt;
        private final Map<Long,Optional<Registration>> changed=new HashMap<>();
        private final Map<PhysicalFluidTopology.Position,Set<Long>> occupants=new HashMap<>();
        private Overlay(Map<Long,Registration> base,Map<PhysicalFluidTopology.Position,Long> baseAt){this.base=base;this.baseAt=baseAt;}
        private Registration get(long id){var c=changed.get(id);return c!=null?c.orElse(null):base.get(id);}
        private Set<Long> at(PhysicalFluidTopology.Position p){return occupants.computeIfAbsent(p,ignored->{var s=new HashSet<Long>();Long id=baseAt.get(p);if(id!=null)s.add(id);return s;});}
        void check(List<Edit> edits) {
            var seen=new HashSet<Long>();var placed=new ArrayList<PhysicalFluidTopology.Position>();
            for(var edit:edits) {
                if(!seen.add(edit.id))throw new IllegalArgumentException("Duplicate identity in topology event");
                var previous=get(edit.id);var replacement=edit.replacement;
                if(replacement==null) {if(previous==null)throw new IllegalStateException("Missing removed device");for(var cell:previous.device.cells())at(cell).remove(edit.id);changed.put(edit.id,Optional.empty());continue;}
                if(previous!=null&&(!previous.device.position().dimension().equals(replacement.device.position().dimension())
                        ||previous.device.kind()!=replacement.device.kind()
                        ||replacement.revision!=Math.addExact(previous.revision,1)))throw new IllegalStateException("Stale device edit or a changed kind or dimension");
                if(previous==null&&replacement.revision!=0)throw new IllegalStateException("New device has a stale revision");
                if(previous!=null&&previous.device.kind()==com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.RESERVOIR&&!previous.spec.sameCharge(replacement.spec))throw new IllegalStateException("Finite-reservoir initialization cannot be reapplied");
                if(previous!=null)for(var cell:previous.device.cells())at(cell).remove(edit.id);
                changed.put(edit.id,Optional.of(replacement));for(var cell:replacement.device.cells()){at(cell).add(edit.id);placed.add(cell);}
            }
            for(var position:placed)if(at(position).size()>1)throw new IllegalStateException("Two devices occupy one position");
        }

    }
    /** Owned recovery awaiting delivery to a player or a loaded world chunk. */
    public record RecoveredSolid(PhysicalFluidTopology.Position position,UUID player,SolidInventory solids,double energyJoule) {
        public RecoveredSolid {
            Objects.requireNonNull(position);Objects.requireNonNull(solids);
            if(solids.empty()||!Double.isFinite(energyJoule))throw new IllegalArgumentException("Empty/invalid solid recovery");
        }
    }
    /**
     * Persisted identity for topology/accounting even when a world has no active hydraulic islands. {@code revision} is
     * the network package's data identity, the declared revision of every record it reads
     * ({@link MaterialCatalog#fluidRevision}); a world saved on another revision restates once at its load.
     * {@code packageId} names the package the world was saved on; it is a label only: a basis is the same as another when
     * it holds the same compound ids in the same order and the same fluid identity ({@link #sameAs}), so a renamed
     * network package keeps a world's state (batch 2026-11-04-refinery-compounds, W4).
     */
    public record FluidBasis(String packageId,List<String> components,String revision) {
        public FluidBasis {
            Objects.requireNonNull(packageId);Objects.requireNonNull(revision);
            components=new MaterialAxis(components).ids();
            if(!packageId.matches("[a-z][a-z0-9_.:-]{0,127}")||revision.length()>MaterialCatalog.MAX_IDENTITY||revision.chars().anyMatch(Character::isISOControl)
                    ||!components.getLast().equals("Water")||!components.contains("Nitrogen"))throw new IllegalArgumentException("Invalid fluid basis contract");
        }
        public static FluidBasis capture(MaterialCatalog catalog) {
            String id=FluidMaterialCatalog.networkPackage(catalog);var ids=new ArrayList<>(catalog.conservedComponents(id));
            return new FluidBasis(id,ids,catalog.fluidRevision(id));
        }
        /** The same compound ids in the same order and the same fluid identity, whatever package id each names. */
        public boolean sameAs(FluidBasis other){return components.equals(other.components)&&revision.equals(other.revision);}
        /** A world runs only on the current basis: a load restates one saved on another ({@code FluidCheckpointStore.load}). */
        public void requireCurrent(MaterialCatalog catalog) {
            var current=capture(catalog);
            if(!sameAs(current))throw new IllegalArgumentException("The fluid topology basis "+components+" ("+revision+") is not the network's "+current.components+" ("+current.revision+"); only a load restates a world onto other data");
        }
    }
}
