package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.state.EnergyReference;
import com.wormzjl.icheme.science.fluid.state.ParticleSize;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial;
import net.minecraft.nbt.*;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Function;

/**
 * The fluid checkpoint's envelope and its state, format {@link #VERSION} (AGENTS.md, "Saves and data formats"). A
 * checkpoint is a core record (one NBT compound, the world's saved data) and units in packs ({@link FluidCheckpointStore}
 * says where). The envelope is frozen ({@link #ENVELOPE}): the core record's frame and every unit's header, then the
 * unit's two sections, each with its own schema or format and its length. The facts section ({@link FluidFacts}) holds
 * what the player built and put in, in an encoding every later build reads; the state section holds what the engine can
 * compute again, in this build's state format only. A build that cannot use a checkpoint's state rebuilds its islands
 * from the facts; nothing it holds is migrated. Rebuilds properties through the immutable model; it never deserializes
 * implementation caches or creates a nitrogen charge.
 *
 * <p>Core record: {@code Envelope = 1}, {@code StateFormat} and {@code FactsSchema}; the world {@code Epoch};
 * {@code Strings}, an append-only table of the long texts state sections refer to; {@code Packages}, one entry per
 * property package with the thermodynamic revision and energy reference the units were written under; the pack files and
 * their sizes; the topology unit's reference; and {@code Islands}, the island index in columns: identity, revision and
 * unit generation, the clock ({@code Online}, {@code Committed}, {@code Retry}, {@code Cadence}), the certificate summary
 * ({@code Base} or {@link #AWAKE}, {@code Since}, {@code Start}, {@code Horizon}) and where the island's unit lies with
 * its SHA-256. {@code SHA256} covers every field. A core record of state format 19 or older has no envelope: it is
 * below the baseline and its world is refused whole ({@link FluidSavedData#open}).</p>
 *
 * <p>Unit: magic, {@link #UNIT_ENVELOPE}, kind, identity, revision and generation (all four must match the index), then
 * the facts section (its schema and length) and the state section (its format and length). The topology unit's facts are
 * the registry, totals, recoveries and identity counter ({@link FluidFacts#world}); its state is the queued events. An
 * island unit's facts are its vessels' contents and filters' cakes, and a certified island's drift ({@link FluidFacts#island});
 * its state is its dimension and package, status and fences, the graph's topology once (node identities, elevations,
 * kinds, volumes, level heights and open flags, pipe ends, sections, controls as tag 0 passive, 1 pump, 2 valve,
 * 3 compressor, 4 control valve, 5 machine on its curve, the two ends' phase ports and the forbidden-direction mask) and its state; the last solved interval with
 * its end flows, which the island's next job starts from; and, for a certified island, its certificate signature and the
 * graph its certified interval started from; then, appended in format 57, an awake island's certification streak and every
 * island's port reads and pending port wake (tagged records, absent for none). A certified island's unit records its
 * certificate base, so while it stays certified its unit never changes. Solids (every stock, stream, cake and pending recovery): each population as its
 * material's id, revision, density and heat capacity, then its size and mass; the id names a crystal the package admits
 * or a custom solid (owner decision D23), and the state reader refuses an id that names no record of the package or
 * saved constants that are not the record's (the facts path then reads the current record). An exact load reads both
 * sections and checks that they agree ({@link FluidFacts#disagreement}).</p>
 *
 * <p>State formats: 40 (batch 2026-11-04-refinery-compounds, V3; written as 31 on its branch and numbered after main's 39 at
 * the merge) keys the package table by package and compound list and names each island's list in its unit, so each island
 * runs on its own compounds; an older world rebuilds from its facts.
 * 23 (batch 2026-10-27-heat-exchanger-design) gives each pipe section its channel count. 20 (batch 2026-10-26-backward-compat) put the envelope and the facts around state format 19's
 * units; the registry and the topology unit's totals left its state for its facts. Format 19, unit format 12, added
 * validated pipe-filter registrations (active and pending), batch 2026-10-25-accessory-refinements; 18, unit 11, CHECK
 * cutoff registrations and permanent per-connection direction masks, batch 2026-10-24-pipeline-check-valve; 17, unit 10,
 * the pipe-cutoff code, batch 2026-10-23-pipeline-shutoff-valve; 16, unit 9, the generator-enabled flag, batch
 * 2026-10-23-fluid-device-controls-display; 15, unit 8, requested mover flow and the enabled flag, batch
 * 2026-10-23-pump-compressor-switch-sound; 14, unit 7, directed multi-cell mover ports, batch
 * 2026-10-23-functional-pumps-compressors; 13, unit 6, the open vessels of batch 2026-10-21-floating-roof-tanks; 12,
 * unit 5, vessel ports and level heights with the drums of batch 2026-10-15-custom-equipment-rendering; 11 dropped the
 * velocity-limit modes among the endpoint modes, 2026-10-18, and unit format 4 states their eight ordinals, 2026-10-19;
 * 10, unit 3, dropped the movers' efficiency, the approximate fallback and the saved interval's acceptance.</p>
 *
 * <p>24 (batch 2026-10-27-heat-exchanger-design, W5): a pipe's heat side (its surface, films, wall, bypass and give-back)
 * after its actuator area.</p>
 *
 * <p>25 (batch 2026-10-27-heat-exchanger-design, W6): the heat law is tagged (0 none, 1 heat side, 2 fired coil: its set
 * temperature, reach, duty and firing).</p>
 *
 * <p>26 (batch 2026-10-27-heat-exchanger-design, W3): a heat side also carries its partner's connection id and its active
 * share (the sit-out), after its give-back.</p>
 *
 * <p>27 (batch 2026-10-27-heat-exchanger-design, W4): a heat side also carries its controller (a presence flag, then its
 * target by ordinal, value, low limit and manual effort) and its planned limit by ordinal; tag 3 is an air cooler's side
 * (its area, its air's temperature, bare tube, film, capacity and natural draught, its fans, controller and limit).</p>
 *
 * <p>28 (batch 2026-10-27-heat-exchanger-design, W7): a node also carries its kettle's pool after its geometry (a presence
 * flag, then its key, partner, bundle surface, its bundle's bottom and diameter, wall cells, give-back and active share).</p>
 *
 * <p>29 (batch 2026-10-27-heat-exchanger-design, the owner's test of 2026-10-28): tag 2 is a fired heater's radiant coil (its
 * set temperature, duty, firing and partner's connection id; the reach is gone), tag 4 its convection coil (its conductance,
 * its radiant coil's connection id and its flue gas), and an air cooler's actuator is its draught (louvers and fans).</p>
 *
 * <p>31 (batch 2026-11-03-rotating-machinery, W2): control tag 5 is a machine on its curve (its law's liquid flag, rated
 * flow, head and efficiency, its speed and enabled flag).</p>
 *
 * <p>32 (the same batch, form F2b): the endpoint modes lose {@code PUMP_TARGET} and {@code PUMP_HEAD_LIMIT}, every mover
 * running on its law, so the mode ordinals move.</p>
 *
 * <p>33 (the same batch, W10a): a machine on its curve that is a pump carries its rated speed after its efficiency (its
 * NPSH3 design point, owner decision D20 Q11 A).</p>
 *
 * <p>34 (the same batch, plan section 3.4): control tag 6 is a steam turbine (its rated power and isentropic efficiency),
 * and a boundary transfer may be of kind {@code SHAFT}, a turbine's work out of the island.</p>
 * <p>37: a turbine's computed admission target follows its design in state; its saved facts still carry the design only.</p>
 * <p>41 (batch 2026-11-09-furnace-fuel-power): a fired coil carries its fuel and air limit after its partner.</p>
 * <p>42 (batch 2026-11-09-batch-distiller, W3): a pool may be a still's fired pot (partner 0) and carries its column's head
 * (recoveries and return enthalpy) after its active share.</p>
 * <p>44 (batch 2026-11-10-chimney, C1 B): no field changed; sinks open to the air and open vessels stand at the atmosphere
 * of their height, so a state written under the constant atmosphere is dropped and rebuilt from the facts.</p>
 * <p>45 (batch 2026-11-10-vacuum-pump; 44 on its own branch, renumbered at the merge after the chimney's 44): control tag 8 is a vacuum pump casing on its curve.</p>
 * <p>46 (batch 2026-11-10-prime-movers): heat law tag 5, a gas turbine's exhaust coil (its gas inlet and capacity rate); control valve source ENGINE, a prime mover's fuel valve.</p>
 * <p>47 (batch 2026-11-11-gas-blanketing): a node's gas blanket set pressure after its cooling tower; control valve source BLANKET, a vessel's gas blanketing valve.</p>
 * <p>48 (batch 2026-11-11-aqueous-solvents, W3B_NETWORK_PLAN.md section 20; 47 on its own branch, renumbered at the merge of main 0.27.1): a tower fill's result carries one loss per component and its leaving air's temperature and humidity.</p>
 * <p>49 (the same batch, W3B_NETWORK_PLAN.md N9; 48 on its own branch): a node's state is its three slots (gas, liquid, aqueous; sparse, on the
 * island's basis with water last) in place of the pre-W3b record (the compounds' liquid and vapour, liquid water, steam,
 * the compounds' gas pressure). That record cannot say which liquid a dissolved compound is in: water under nitrogen came
 * back as a liquid of nitrogen alone beside the water, which has no liquid root.</p>
 * <p>50 (the same batch, FINAL_LANE_REVIEW.md): an island's model key says whether its model carries water (one byte after
 * the island's compound list; a package record's {@code Dry}). An island that holds no water runs on its list without
 * water; reloaded on the list with water, its model's revision differed and its certificate was discarded.</p>
 * <p>51 (batch 2026-11-15-supercritical-fluids, S8): control tag 9 is a plunger pump casing on its law (its displacement,
 * relief rise and rated speed); without it a plunger pump was written as tag 5 and read back as a centrifugal pump.</p>
 * <p>52 (batch 2026-11-16-fouling-corrosion, WP5): an air cooler's side
 * (heat law tag 3) carries its tubes' process films after its air's natural draught, which a fouling deposit lowers. D16 of
 * the same batch: a heat side's films (tag 1) and an air cooler's process films (tag 3) are followed by the deposit they
 * hold, and each law ends with the unit's UA as last planned (a flag, then the UA and the clean UA, W/K), so a certified
 * island's heat page still reads it after a load.</p>
 * <p>53 (batch 2026-11-17-three-phase-separator): a node's vessel geometry carries its {@code demister} after its boot
 * length.</p>
 * <p>54 (batch 2026-11-16-solute-reaction-system, WP2c): every graph node's state (vessels, junctions, fixed nodes; the
 * awake graph, a certificate's base and its interval's starting graph) ends with its optional tags: a flag, then the tag
 * count and per tag its sparse amounts on the island's basis; a count other than the island model's tag axis fails the
 * state. The last solved interval ends with its tag bookings: per booking its node, its boundary kind's ordinal, its
 * direction (+1 or -1, as {@code u8} plus one) and its amounts as a node's tags. WPK-3, under the same number: a
 * connection's filter flag byte carries two bits, bit 0 a filter follows (as before), bit 1 its reaction heat follows (J/kg,
 * f64, a slice input, after the filter's fields; written only for a heat other than 0); a flag above 3 is refused, and a
 * byte written before (0 or 1) reads as it did, with no reaction heat. A boundary may be of kind {@code REACTION} (its
 * ordinal, appended). T3 stage 2, the same number: heat law tag 6, a fired coil with a reaction heat (its five fields as
 * tag 2, then its reaction heat, J/kg, f64, a slice input), written only for a heat other than 0; a coil without one is
 * tag 2 as before.</p>
 * <p>55 (batch 2026-11-27-port-lines-and-desalter-unit, WP2, option (z4) of batch 2026-11-24-test-world-desalter): a
 * node's tag flag byte carries bit 1, a junction's placeholder mark (its buffer still the mint's guess on an empty
 * vessel's ambient, {@code PassiveNetwork.Inventory#placeholder}); bit 0 still says tags follow, and a byte above 3 is
 * refused.</p>
 * <p>56 (batch 2026-11-27-port-lines-and-desalter-unit, WP5, the unit of batch 2026-11-26-desalter-unit): the topology's
 * state ends with each desalter unit's cycle state ({@code DesalterUnit.State}: its next cycle, the jobs of its tables in
 * force and in flight, its interface sample and its accounts' logs); a unit's vessel is no island node, so no island state
 * holds it. The node layout is 55's.</p>
 * <p>57 (batch 2026-12-04-steam-generation, WP1, the owner's word of 2026-12-08: tags by name, no backward compatibility):
 * an island's state names its tags. After its {@code wet} flag it lists the island model's tag ids (a count, then each id
 * as a string reference); every tag set in it (a node's tags, an interval's tag bookings) writes its rows that hold any
 * amount, a count then per row its index on that list and its sparse amounts. A reader maps the list by id onto its
 * model's tag axis: a tag the list lacks reads 0, and an id the model lacks refuses the state (the island is rebuilt from
 * its facts), so a tag record added or removed no longer depends on the axis's positions. A state below 57 is refused
 * whole, as every state below the format.</p>
 * <p>58 (batch 2026-12-11-catalyst-trickle-bed, W2.9): the topology's state ends, after the tower units', with each
 * trickle-bed reactor unit's cycle state ({@code ReactorUnit.State}: its next cycle, the jobs of its tables in force and in
 * flight, its last non-urgent request's tick and its accounts' mass logs); a reactor's vessel is no island node, so no island
 * state holds it. A state below 58 is refused whole. Batch 2026-12-23-tower-rest appends to each tower unit's state the last
 * credit to its two give accounts, absent for none known, with no new number.</p>
 * <p>59 was reserved by batch 2026-12-25-amine-absorption and reached no release: the batch took 61 when it merged 60.</p>
 * <p>60 (batch 2026-12-25-pressure-swing-adsorption, W2): each adsorber set's cycle state ({@code PurifierUnit.State}) holds
 * the bed cycle in force in place of its table's job: what it was computed for, the sequencer, the model bed's profile and the
 * readings. What the beds hold is a fact.</p>
 * <p>61 (batch 2026-12-25-amine-absorption, C6): a column unit's table ends, after its sump, with what the solve of water trays says
 * beside the rows ({@code SplitTable.Solvent}: the compounds its shares are of, the bound and the ionised shares per product, the enthalpy of an ion's gas,
 * the feed's strong ions and oil, the idle flag, the boiling enthalpy, whether the water boils, and what foams it), none for a column on oil trays. A state below 61 is refused whole.</p>
 * <p>62 (batch 2026-12-25-amine-absorption, the storage tank as a unit): the topology's state ends, after the gas purifier units', with each storage tank's
 * cycle state ({@code StorageUnit.State}: its next cycle, the jobs of its tables in force and in flight, the head over its foot, what each nozzle may still
 * give, and its nozzles' mass logs); a tank is no island node, so no island state holds it. A state below 62 is refused whole.</p>
 * <p>63 (batch 2026-12-25-amine-absorption, the check valve as a cut): the topology's state ends, after the storage tanks', with each check valve's cycle
 * state ({@code CheckUnit.State}: its next cycle, the way it faced, its law, what it took and gave since its last cycle, and what its two lines last told).
 * A check valve parts two networks, so an island of an older state that ran through one is no island of this build. A state below 63 is refused whole.</p>
 */
public final class FluidCheckpointCodec {
    /** The state format: the core record's {@code StateFormat} and every unit's state section. */
    public static final int VERSION=63;
    /** The most wall cells a saved heat side holds (crossflow 64, Standard 8, an air cooler's flat wall 1). */
    private static final int MAXIMUM_WALL_CELLS=64;
    /** The envelope: the core record's frame, the unit header and the section layout. Frozen. */
    public static final int ENVELOPE=1;
    /** The {@code Base} of an awake island: it carries no certificate. */
    public static final long AWAKE=-1;
    /** The unit header's envelope byte, frozen; a unit of state format 19 or older held its unit format (12 at most) here. */
    static final int UNIT_MAGIC=0x43434655,UNIT_ENVELOPE=13;
    static final byte ISLAND=1,TOPOLOGY=2;
    /** Magic, envelope, kind, identity, revision, generation. */
    static final int UNIT_HEADER=4+1+1+8+8+8;
    private static final int MAXIMUM_NODES=10000,MAXIMUM_PIPES=100000,MAXIMUM_SECTIONS=100000,MAXIMUM_ARRAY=4096,MAXIMUM_TEXT=1<<20,
            MAXIMUM_FENCES=1<<16,MAXIMUM_BOUNDARIES=1<<20,MAXIMUM_REASONS=1<<16,MAXIMUM_STRINGS=1<<20;
    /** Tests and GameTests (the scheduler's self-verification switch) also re-encode every reused unit and fail if
     * the stored one differs, and fail a load whose facts and state disagree. */
    private static final boolean VERIFY=Boolean.getBoolean("icheme.fluid.scheduler.verify");
    private static final FlowControl.Mode[] MODES=FlowControl.Mode.values();
    private static final PassiveNetwork.NodeKind[] NODE_KINDS=PassiveNetwork.NodeKind.values();
    private static final ConservativeTransport.BoundaryTransfer.Kind[] BOUNDARY_KINDS=ConservativeTransport.BoundaryTransfer.Kind.values();
    private static final PassiveNetwork.PhasePort[] PHASE_PORTS=PassiveNetwork.PhasePort.values();
    private FluidCheckpointCodec() {}

    /**
     * One island as a save holds it: its dimension, the package it runs on and its own compound list (batch
     * 2026-11-04-refinery-compounds, V3: the island's model is the package on that list; null for the package's whole list,
     * which a world never writes), and its snapshot.
     */
    public record IslandEntry(String dimension,String packageId,List<String> compounds,boolean wet,IslandCoordinator.Snapshot snapshot) {
        public IslandEntry(String dimension,String packageId,IslandCoordinator.Snapshot snapshot){this(dimension,packageId,null,true,snapshot);}
        /** An island whose model carries water (the reading before {@code wet} existed). */
        public IslandEntry(String dimension,String packageId,List<String> compounds,IslandCoordinator.Snapshot snapshot){this(dimension,packageId,compounds,true,snapshot);}
        public IslandEntry {Objects.requireNonNull(dimension);Objects.requireNonNull(packageId);Objects.requireNonNull(snapshot);if(dimension.isBlank()||packageId.isBlank())throw new IllegalArgumentException("Invalid saved package");compounds=PackageKey.list(compounds);wet=wet||compounds==null;}
        /** The model key this island's package, compound list and water choice resolve to. */
        public PackageKey key(){return new PackageKey(packageId,compounds,wet);}
    }
    /** The islands a save captures, each owning its reservoirs' inventory in its dimension. */
    public record Checkpoint(List<IslandEntry> islands) {
        public Checkpoint {
            islands=List.copyOf(islands);
            var ids=new HashSet<Long>();var stock=new HashSet<String>();
            for(var entry:islands) {
                if(!ids.add(entry.snapshot.id()))throw new IllegalArgumentException("Duplicate saved island identity");
                for(var node:entry.snapshot.graph().reservoirs())if(node.kind()==PassiveNetwork.NodeKind.RESERVOIR&&!stock.add(entry.dimension+":"+node.id()))throw new IllegalArgumentException("Duplicate saved inventory owner");
            }
        }
    }
    /**
     * A model's key: a package and a compound list on it (state format 40, batch 2026-11-04-refinery-compounds, V3), water not
     * named; a null list is the package's whole list. {@code wet} is whether the model carries water in its cubic (state
     * format 50, batch 2026-11-11-aqueous-solvents): an island that holds no water runs on the list without it
     * ({@link FluidThermodynamics#island}), a different model with its own revision, so the key names which of the two it is.
     * The whole list is always wet.
     */
    public record PackageKey(String packageId,List<String> compounds,boolean wet) {
        /** The most compounds a saved list names. */
        static final int MAXIMUM_COMPOUNDS=4096;
        public PackageKey(String packageId){this(packageId,null,true);}
        /** The list with water (the reading before {@code wet} existed). */
        public PackageKey(String packageId,List<String> compounds){this(packageId,compounds,true);}
        public PackageKey {Objects.requireNonNull(packageId);if(packageId.isBlank())throw new IllegalArgumentException("Invalid saved package");compounds=list(compounds);wet=wet||compounds==null;}
        static List<String> list(List<String> compounds) {
            if(compounds==null)return null;
            var copy=List.copyOf(compounds);
            if(copy.isEmpty()||copy.size()>MAXIMUM_COMPOUNDS||new HashSet<>(copy).size()!=copy.size()||copy.contains("Water")||copy.stream().anyMatch(String::isBlank))
                throw new IllegalArgumentException("Invalid saved compound list "+copy);
            return copy;
        }
        /** The model this key names on {@code network}, its package's whole model: that model, or its view on the key's compounds with or without water. */
        public FluidThermodynamics on(FluidThermodynamics network){return compounds==null?network:network.on(compounds,wet);}
    }


    // ---------------- units: the envelope's sections ----------------

    /** Where a unit's two sections lie: the facts with their schema, the state with its format. */
    record Sections(int factsSchema,int factsOffset,int factsLength,int stateFormat,int stateOffset,int stateLength) {}
    /** A unit's sections: the facts with this build's schema, the state with this build's format. */
    private static byte[] sections(byte[] facts,byte[] state) {
        var w=new Writer();w.varint(FluidFacts.SCHEMA);w.varint(facts.length);w.raw(facts);w.varint(VERSION);w.varint(state.length);w.raw(state);return w.toByteArray();
    }
    /**
     * Why facts of {@code schema} cannot be read: below the baseline {@link FluidFacts#SCHEMA} a development build wrote them
     * and they are refused whole (AGENTS.md, "Saves and data formats"); above it a newer build wrote them.
     */
    static String schemaRefusal(int schema) {
        return schema<FluidFacts.SCHEMA
                ?"facts schema "+schema+" cannot be read: this build reads schema "+FluidFacts.SCHEMA+" only, and a save below it is refused whole (start a new world)"
                :"facts schema "+schema+" cannot be read: this build reads schema "+FluidFacts.SCHEMA+" only, so a newer build wrote it";
    }
    /** Reads the section layout that follows a unit's header, to the unit's end. Facts of another schema than the baseline refuse the unit. */
    private static Sections sections(Reader r,String what) {
        try {
            int schema=r.varint(Integer.MAX_VALUE);
            if(!FluidFacts.readsSchema(schema))throw r.invalid(schemaRefusal(schema));
            int factsLength=r.varint(Integer.MAX_VALUE);int factsOffset=r.position();r.skip(factsLength);
            int format=r.varint(Integer.MAX_VALUE);int stateLength=r.varint(Integer.MAX_VALUE);int stateOffset=r.position();r.skip(stateLength);r.end();
            return new Sections(schema,factsOffset,factsLength,format,stateOffset,stateLength);
        } catch(Unreadable unreadable){throw unreadable;}
        catch(IllegalArgumentException invalid){throw new Unreadable("The unit of "+what+" cannot be read: "+invalid.getMessage(),invalid);}
    }

    // ---------------- the world topology ledger (its own unit) ----------------

    /**
     * The world topology ledger without its online tick, which a checkpoint keeps as its epoch: its facts (the registry,
     * totals, recoveries and identity counter) and its state (the queued events, the running columns' engine state), as a unit's two sections. It changes
     * only when the ledger commits, so a save keeps the unit of an unchanged ledger.
     */
    public static byte[] encodeTopology(WorldTopologyLedger.Snapshot world){return sections(FluidFacts.world(world),FluidFacts.topologyState(world.events(),world.columns(),world.shafts(),world.active(),world.desalters(),world.boilers(),world.towers(),world.reactors(),world.purifiers(),world.storages(),world.checks()));}
    /**
     * A topology {@link #encodeTopology} wrote, at {@code onlineTick}, validated as the ledger itself validates it. Its
     * pending recoveries' solids are read as records of its basis package, whose model {@code models} gives (asked only
     * when a recovery is pending), with their saved constants.
     */
    public static WorldTopologyLedger.Snapshot decodeTopology(byte[] bytes,long onlineTick,Function<PackageKey,FluidThermodynamics> models) {
        var r=new Reader(bytes,0,bytes.length,"topology unit");return topology(bytes,sections(r,"the topology"),onlineTick,models);
    }
    static WorldTopologyLedger.Snapshot topology(byte[] data,Sections s,long onlineTick,Function<PackageKey,FluidThermodynamics> models) {
        var world=worldFacts(data,s);
        if(s.stateFormat()!=VERSION)throw new IllegalArgumentException("The topology's state is of format "+s.stateFormat()+"; this build reads "+VERSION);
        var state=FluidFacts.topologyState(data,s.stateOffset(),s.stateLength());
        var model=new FluidThermodynamics[1];
        var snapshot=world.snapshot(onlineTick,state.events(),saved->{
            if(model[0]==null)model[0]=Objects.requireNonNull(models.apply(new PackageKey(world.basis().packageId())));
            return record(new SolidMaterial(saved.id(),saved.revision(),saved.density(),saved.heatCapacity()),model[0]);
        });
        // A running unit takes its engine state back; a state for a unit that is gone or stopped is dropped. A driver takes its
        // speed back (W3); one for a unit that is gone is dropped.
        if(state.columns().isEmpty()&&state.shafts().isEmpty()&&state.held().isEmpty()&&state.desalters().isEmpty()&&state.boilers().isEmpty()&&state.towers().isEmpty()&&state.reactors().isEmpty()&&state.purifiers().isEmpty()&&state.storages().isEmpty()&&state.checks().isEmpty())return snapshot;
        var columns=new HashMap<>(snapshot.columns());
        state.columns().forEach((id,saved)->{var u=columns.get(id);if(u!=null&&u.running())columns.put(id,u.withState(saved));});
        var shafts=new HashMap<>(snapshot.shafts());
        state.shafts().forEach((id,saved)->{var u=shafts.get(id);if(u!=null)shafts.put(id,u.withState(saved));});
        // A desalter unit takes its cycle state back (state format 56); one for a unit that is gone is dropped.
        var desalters=new HashMap<>(snapshot.desalters());
        state.desalters().forEach((id,saved)->{var u=desalters.get(id);if(u!=null)desalters.put(id,u.withState(saved));});
        // A boiler unit takes its cycle state back (state format 57, WP3); one for a unit that is gone is dropped.
        var boilers=new HashMap<>(snapshot.boilers());
        state.boilers().forEach((id,saved)->{var u=boilers.get(id);if(u!=null)boilers.put(id,u.withState(saved));});
        // A tower unit takes its cycle state back (state format 57, WP7); one for a unit that is gone is dropped.
        var towers=new HashMap<>(snapshot.towers());
        state.towers().forEach((id,saved)->{var u=towers.get(id);if(u!=null)towers.put(id,u.withState(saved));});
        // A reactor unit takes its cycle state back (state format 58, W2.9); one for a unit that is gone is dropped.
        var reactors=new HashMap<>(snapshot.reactors());
        state.reactors().forEach((id,saved)->{var u=reactors.get(id);if(u!=null)reactors.put(id,u.withState(saved));});
        // A gas purifier unit likewise.
        var purifiers=new HashMap<>(snapshot.purifiers());
        state.purifiers().forEach((id,saved)->{var u=purifiers.get(id);if(u!=null)purifiers.put(id,u.withState(saved));});
        // A storage tank likewise (state format 62).
        var storages=new HashMap<>(snapshot.storages());
        state.storages().forEach((id,saved)->{var u=storages.get(id);if(u!=null)storages.put(id,u.withState(saved));});
        // A check valve likewise (state format 63); one nothing stands in has no fact, only its state.
        var checks=new HashMap<>(snapshot.checks());
        state.checks().forEach((id,saved)->{
            if(CheckCut.valve(snapshot.active().get(id)))checks.put(id,checks.getOrDefault(id,CheckUnit.empty(id,snapshot.basis().components().size())).withState(saved));
        });
        // A held device or shaft part is held again (decision S11, W5c C1): the islands and trains were compiled with it apart.
        var active=snapshot.active();
        if(!state.held().isEmpty()) {
            var holding=new HashMap<>(active);
            for(long id:state.held()) {
                var r=holding.get(id);
                if(r==null){var u=shafts.get(id);if(u==null)throw new IllegalArgumentException("The topology's state holds device "+id+", which is not registered");shafts.put(id,u.withHeld(true));continue;}
                holding.put(id,new WorldTopologyLedger.Registration(r.device().withHeld(true),r.spec(),r.revision()));
            }
            active=Map.copyOf(holding);
        }
        return new WorldTopologyLedger.Snapshot(snapshot.onlineTick(),snapshot.nextIdentity(),active,snapshot.events(),snapshot.constructed(),snapshot.destroyed(),snapshot.basis(),
                snapshot.recoveries(),snapshot.restated(),Map.copyOf(columns),Map.copyOf(shafts),snapshot.stores(),snapshot.health(),snapshot.builds(),snapshot.stills(),snapshot.converters(),snapshot.integrity(),Map.copyOf(desalters),snapshot.buffers(),Map.copyOf(boilers),Map.copyOf(towers),Map.copyOf(reactors),Map.copyOf(purifiers),Map.copyOf(storages),Map.copyOf(checks));
    }
    /** The facts of a topology unit; facts this build cannot read refuse the world. */
    static FluidFacts.World worldFacts(byte[] data,Sections s) {
        try{return FluidFacts.world(data,s.factsOffset(),s.factsLength());}
        catch(IllegalArgumentException invalid){throw new Unreadable("The topology's facts cannot be read: "+invalid.getMessage(),invalid);}
    }
    /** Whether two ledger snapshots hold the same ledger, whatever their online ticks: a snapshot shares the ledger's
     * immutable parts with the state it was taken from, so an unchanged ledger is the same objects. */
    public static boolean sameWorldBody(WorldTopologyLedger.Snapshot a,WorldTopologyLedger.Snapshot b) {
        return a.nextIdentity()==b.nextIdentity()&&a.active()==b.active()&&a.events()==b.events()&&a.constructed()==b.constructed()
                &&a.destroyed()==b.destroyed()&&a.basis()==b.basis()&&a.recoveries()==b.recoveries()&&a.restated()==b.restated()&&a.columns()==b.columns()&&a.builds()==b.builds()&&a.stills()==b.stills()&&a.converters()==b.converters()&&a.buffers()==b.buffers();
    }
    static byte[] topologyUnit(WorldTopologyLedger.Snapshot world,long generation) {
        var w=new Writer();header(w,TOPOLOGY,0,0,generation);w.raw(encodeTopology(world));return w.toByteArray();
    }
    /** The topology unit at {@code unit}: its header checked against the index, its sections located. */
    static Sections topologySections(byte[] data,int offset,int length,long generation) {
        var r=new Reader(data,offset,length,"topology unit");requireHeader(r,TOPOLOGY,0,0,generation,"the topology");return sections(r,"the topology");
    }
    static boolean verifying(){return VERIFY;}

    // ---------------- the string table ----------------

    /**
     * The core record's append-only table of the long texts units refer to by index. An index, once given, names the
     * same text for as long as any unit refers to it, so a unit written at one save still reads at a later one; only a
     * save that writes every unit afresh starts a new table.
     */
    static final class Strings {
        private final List<String> values=new ArrayList<>();private final Map<String,Integer> index=new HashMap<>();
        int ref(String value) {
            Objects.requireNonNull(value);Integer known=index.get(value);if(known!=null)return known;
            if(values.size()>=MAXIMUM_STRINGS)throw new IllegalStateException("Checkpoint string table is full");
            index.put(value,values.size());values.add(value);return values.size()-1;
        }
        String get(int i,String what){if(i<0||i>=values.size())throw new IllegalArgumentException("Invalid saved "+what+": string "+i+" is not in the table of "+values.size());return values.get(i);}
        ListTag tag(){var list=new ListTag();for(var value:values)list.add(StringTag.valueOf(value));return list;}
        static Strings read(ListTag list) {
            var strings=new Strings();
            for(int i=0;i<list.size();i++) {
                var value=list.getString(i);
                if(value.length()>MAXIMUM_TEXT||strings.index.putIfAbsent(value,i)!=null)throw new IllegalArgumentException("Invalid saved string table entry "+i);
                strings.values.add(value);
            }
            return strings;
        }
    }

    // ---------------- island units ----------------

    private static void header(Writer w,byte kind,long id,long revision,long generation) {
        w.i32(UNIT_MAGIC);w.u8(UNIT_ENVELOPE);w.u8(kind);w.i64(id);w.i64(revision);w.i64(generation);
    }
    /** The frozen header: a unit that is not this envelope's, or not the one the index names, refuses the world. */
    private static void requireHeader(Reader r,byte kind,long id,long revision,long generation,String what) {
        try {
            if(r.i32()!=UNIT_MAGIC)throw new IllegalArgumentException("Invalid saved unit of "+what+": not a fluid storage unit");
            int envelope=r.u8();if(envelope!=UNIT_ENVELOPE)throw new IllegalArgumentException("The stored unit of "+what+" has envelope "+envelope+"; this build reads envelope "+UNIT_ENVELOPE);
            int k=r.u8();long i=r.i64(),v=r.i64(),g=r.i64();
            if(k!=kind||i!=id||v!=revision||g!=generation)throw new IllegalArgumentException("The stored unit of "+what+" holds "+(k==ISLAND?"island "+i:"kind "+k)+" revision "+v+" generation "+g
                    +" but the index expects "+(kind==ISLAND?"island "+id:"the topology")+" revision "+revision+" generation "+generation+": the world's fluid data is inconsistent");
        } catch(IllegalArgumentException invalid){throw new Unreadable(invalid.getMessage(),invalid);}
    }
    /** Where a graph's topology and state were written, so a second graph can be compared with the first. */
    private record Written(int topologyStart,int stateStart,int end) {}

    /**
     * One island's unit: its facts on the package's component axis {@code components} ({@link FluidFacts#island}), then
     * its state. A certified island records its certificate base (the solved interval's end state, with the interval
     * itself and the graph it started from), not its materialised state. The certificate's starting graph is written as
     * "the same graph" or as a state over the same topology whenever it is.
     */
    static byte[] islandUnit(IslandEntry entry,long generation,Strings strings,List<String> components){return islandUnit(entry,generation,strings,components,null);}
    /** {@link #islandUnit(IslandEntry,long,Strings,List)} with the tag ids of the island model's tag axis, which a vessel's tags are saved by (facts schema 37). */
    static byte[] islandUnit(IslandEntry entry,long generation,Strings strings,List<String> components,List<String> tagIds) {
        var s=entry.snapshot;var w=new Writer();header(w,ISLAND,s.id(),s.revision(),generation);
        w.raw(sections(FluidFacts.island(entry,components,tagIds),islandState(entry,strings,tagIds)));return w.toByteArray();
    }
    /** {@code tagIds}: the island model's tag axis, which the state names its tag rows by (format 57). */
    private static byte[] islandState(IslandEntry entry,Strings strings,List<String> tagIds) {
        if(tagIds==null)throw new IllegalArgumentException("An island's state is saved with its model's tag ids");
        var s=entry.snapshot;var persisted=s.certificate().flatMap(IslandCoordinator.Certified::saved);
        var graph=persisted.map(saved->saved.interval().result().graph()).orElse(s.graph());
        var result=persisted.isPresent()?Optional.of(persisted.orElseThrow().interval().result()):s.lastResult();
        if(!graph.scheduledTransfers().isEmpty())throw new IllegalArgumentException("Request-scoped transfers must be resolved into the committed ledger before saving");
        var w=new Writer();
        w.varint(strings.ref(entry.dimension));w.varint(strings.ref(entry.packageId));
        // Format 40: the island's compound list (0 for the package's whole list, else its count plus one, then each id).
        if(entry.compounds==null)w.varint(0);else{w.varint(entry.compounds.size()+1);for(var id:entry.compounds)w.varint(strings.ref(id));}
        w.bool(entry.wet);
        // Format 57: the island model's tag ids, which every tag set below names its rows by.
        w.varint(tagIds.size());for(var tag:tagIds)w.varint(strings.ref(tag));
        w.text(s.status());
        var fences=new TreeMap<>(s.fences());w.varint(fences.size());
        for(var fence:fences.entrySet()){w.i64(fence.getKey().getMostSignificantBits());w.i64(fence.getKey().getLeastSignificantBits());w.i64(fence.getValue());}
        int axis=tagIds.size();
        int topologyStart=w.size();topology(w,graph);int stateStart=w.size();state(w,graph,axis);
        var main=new Written(topologyStart,stateStart,w.size());
        if(result.isEmpty())w.u8(0);
        else {
            var r=result.orElseThrow();w.u8(1);
            w.f64(r.advancedSeconds());w.sparse(r.averageMassFlows());w.varint(r.acceptedSubsteps());w.varint(r.rejectedSubsteps());w.f64(r.pumpWorkJoule());
            w.varint(r.boundaries().size());
            for(var b:r.boundaries()){w.i64(b.nodeId());w.sparse(b.moles());w.f64(b.totalEnergyJoule());solids(w,b.solids());w.u8(b.solidDirection()+1);w.u8(b.kind().ordinal());}
            var reasons=new TreeMap<>(r.rejectionReasons());w.varint(reasons.size());for(var reason:reasons.entrySet()){w.text(reason.getKey());w.i32(reason.getValue());}
            modes(w,r.endpointModes());w.sparse(r.endpointHeads());w.sparse(r.endpointFlows());
            w.varint(r.pipeTransfers().size());
            for(var p:r.pipeTransfers()) {
                w.i64(p.pipeId());int count=p.forward().phaseMoles()[0].length;
                if(p.reverse().phaseMoles()[0].length!=count)throw new IllegalArgumentException("Pipe history streams of different component counts");
                w.varint(count);stream(w,p.forward());stream(w,p.reverse());
            }
            w.varint(r.towers().size());for(var towerEntry:new TreeMap<>(r.towers()).entrySet()){w.i64(towerEntry.getKey());towerRates(w,towerEntry.getValue());}
            // Format 53: the interval's tag bookings.
            w.varint(r.tagBoundaries().size());
            for(var b:r.tagBoundaries()){w.i64(b.nodeId());w.u8(b.kind().ordinal());w.u8(b.direction()+1);tags(w,b.kg(),axis);}
        }
        double[] startStates=result.map(PassiveIntervalSolver.Result::startStates).orElse(new double[0]);
        double flowDrift=persisted.map(IslandCertificate.Saved::flowDrift).orElse(0.);
        boolean appended=s.streak().isPresent()||s.portReads().isPresent()||startStates.length>0||flowDrift>0;
        if(persisted.isEmpty())w.u8(0);
        else {
            var saved=persisted.orElseThrow();var signature=saved.signature();w.u8(1);
            w.varint(strings.ref(signature.propertyRevision()));w.varint(strings.ref(signature.policy()));w.raw(replayField(signature.replay()));
            related(w,saved.interval().before(),graph,main,axis);
            // Appended in WP4r-2: the plan its span applies, absent for none (an older save reads as the empty plan).
            // WP4d-3: a wash is read from a wall at a dispatch and never saved.
            if(!saved.plan().steady().empty())plan(w,saved.plan().steady(),strings);
            // A plan's entry count is never 0: a 0 stands for no plan where appended records follow.
            else if(appended)w.varint(0);
        }
        // Appended in format 57 (unreleased, no new number), each a tag and its record, absent for none (an older format-57 save
        // reads as none). STREAK: an awake island's certification streak: its count, its last interval's start tick and
        // starting graph, and a flag with the plan that interval was solved with. PORT_READS: what the island's last plan read
        // of each unit's port account (port identity, value) and its pending port wake.
        if(s.streak().isPresent()) {
            var t=s.streak().orElseThrow();w.u8(APPENDED_STREAK);w.varint(t.count());w.i64(t.startTick());related(w,t.before(),graph,main,axis);
            if(t.plan().steady().empty())w.u8(0);else{w.u8(1);plan(w,t.plan().steady(),strings);}
        }
        if(s.portReads().isPresent()) {
            var p=s.portReads().orElseThrow();w.u8(APPENDED_PORT_READS);w.varint(p.reads().size());
            for(var e:p.reads().entrySet()){w.i64(e.getKey());w.f64(e.getValue());}
            w.i64(p.wake());
        }
        // Slow-drift plan T1, appended in format 57: START_STATES, the saved interval's start states (per node T then P, after its
        // start refresh), which a certificate's state drift is read against; FLOW_DRIFT, a certificate's d_flow, which its horizon
        // was set from. Absent: none recorded, and no flow drift.
        if(startStates.length>0){w.u8(APPENDED_START_STATES);w.varint(startStates.length);for(double v:startStates)w.f64(v);}
        if(flowDrift>0){w.u8(APPENDED_FLOW_DRIFT);w.f64(flowDrift);}
        return w.toByteArray();
    }
    /**
     * A saved plan's entry kinds: a node's first-order term, a pipe's, a node's at-once record, and (WP4s) a pipe's term
     * with a deposit part, written after its coefficient; a save of WP4r-2 has no entry of that kind, so its terms read 0.
     * WP4d-2: a heat side's salt term, its constant (bar²) and its pressure (bar) after its record (state format 54, the
     * batch's own: no older save holds one). T2: a node's cracking term, its coefficient (f64, 1/s) after its record and then
     * its carrier's index on the island's list (varint), in the same format (54, unreleased: no older save holds one). T3: a
     * passage's cracking term (kind 6), its share X (f64) after its record and then its carrier (varint), the same format.
     * WP6 P3b: a vessel's salt law at entry (kind 7), no record: its site id, its two shares (f64), a flag (u8: 1, its settling
     * number follows as f64; 0, the number is infinite) and its wash ratio (f64), the same format.
     */
    /** The tags of the island state's appended records (format 57). */
    private static final int APPENDED_STREAK=1,APPENDED_PORT_READS=2,APPENDED_START_STATES=3,APPENDED_FLOW_DRIFT=4;
    private static final int PLAN_NODE=0,PLAN_PIPE=1,PLAN_AT_ONCE=2,PLAN_PIPE_DEPOSIT=3,PLAN_SALT=4,PLAN_CRACK=5,PLAN_PASSAGE=6,PLAN_ENTRY=7;
    /**
     * A certificate's plan (WP4r-2): its entry count, then per entry its kind, its site (a node id or a heat side's
     * identity), its record's id and revision (never its index in the catalog) and, for a term, its coefficient.
     */
    private static void plan(Writer w,com.wormzjl.icheme.science.reaction.TagPlan plan,Strings strings) {
        var records=plan.reactions();int count=0;
        for(long id:plan.nodeIds())count+=plan.node(id).size();
        for(long id:plan.pipeIds())count+=plan.pipe(id).size();
        for(long id:plan.atOnceIds())count+=plan.atOnce(id).size();
        for(long id:plan.saltIds())count+=plan.salts(id).size();
        for(long id:plan.crackIds())count+=plan.cracks(id).size();
        for(long id:plan.passageIds())count+=plan.passages(id).size();
        count+=plan.entryIds().size();
        w.varint(count);
        for(int kind:new int[]{PLAN_NODE,PLAN_PIPE})for(long id:kind==PLAN_NODE?plan.nodeIds():plan.pipeIds())
            for(var term:kind==PLAN_NODE?plan.node(id):plan.pipe(id)){var record=records.get(term.reaction());boolean deposit=term.deposit()>0;w.u8(deposit?PLAN_PIPE_DEPOSIT:kind);w.i64(id);w.varint(strings.ref(record.id()));w.varint(strings.ref(record.revision()));w.f64(term.coefficient());if(deposit)w.f64(term.deposit());}
        for(long id:plan.atOnceIds())for(int r:plan.atOnce(id)){var record=records.get(r);w.u8(PLAN_AT_ONCE);w.i64(id);w.varint(strings.ref(record.id()));w.varint(strings.ref(record.revision()));}
        for(long id:plan.saltIds())for(var salt:plan.salts(id)){var record=records.get(salt.reaction());w.u8(PLAN_SALT);w.i64(id);w.varint(strings.ref(record.id()));w.varint(strings.ref(record.revision()));w.f64(salt.constant());w.f64(salt.pressureBar());}
        for(long id:plan.crackIds())for(var crack:plan.cracks(id)){var record=records.get(crack.reaction());w.u8(PLAN_CRACK);w.i64(id);w.varint(strings.ref(record.id()));w.varint(strings.ref(record.revision()));w.f64(crack.coefficient());w.varint(crack.carrier());}
        // T3: a passage's cracking term, as a node's (kind 6): its pipe id, its record, its share X and its carrier.
        for(long id:plan.passageIds())for(var crack:plan.passages(id)){var record=records.get(crack.reaction());w.u8(PLAN_PASSAGE);w.i64(id);w.varint(strings.ref(record.id()));w.varint(strings.ref(record.revision()));w.f64(crack.coefficient());w.varint(crack.carrier());}
        // WP6 P3b: a vessel's salt law at entry (kind 7): its id, its two shares, a flag (1: its settling number follows; 0: it is
        // infinite, no oil flow) and its wash ratio; no record.
        for(long id:plan.entryIds()){var e=plan.entry(id);w.u8(PLAN_ENTRY);w.i64(id);w.f64(e.salt());w.f64(e.hydrolysable());boolean finite=Double.isFinite(e.number());w.u8(finite?1:0);if(finite)w.f64(e.number());w.f64(e.wash());}
    }
    /** A saved plan read against {@code records}: the plan, or null with {@code dropped[0]} naming the record that no longer holds. */
    private static com.wormzjl.icheme.science.reaction.TagPlan plan(Reader r,Strings strings,List<com.wormzjl.icheme.science.reaction.Reaction> records,String[] dropped,long island) {
        int count=r.varint(MAXIMUM_BOUNDARIES);if(count==0)throw r.invalid("an empty saved plan");
        return plan(r,count,strings,records,dropped,island);
    }
    /** {@link #plan(Reader,Strings,List,String[],long)} after its entry count {@code count} (at least 1) was read. */
    private static com.wormzjl.icheme.science.reaction.TagPlan plan(Reader r,int count,Strings strings,List<com.wormzjl.icheme.science.reaction.Reaction> records,String[] dropped,long island) {
        var nodes=new TreeMap<Long,List<com.wormzjl.icheme.science.reaction.TagPlan.Term>>();var pipes=new TreeMap<Long,List<com.wormzjl.icheme.science.reaction.TagPlan.Term>>();var atOnce=new TreeMap<Long,List<Integer>>();
        var salts=new TreeMap<Long,List<com.wormzjl.icheme.science.reaction.TagPlan.Salt>>();
        var cracks=new TreeMap<Long,List<com.wormzjl.icheme.science.reaction.TagPlan.Crack>>();var passages=new TreeMap<Long,List<com.wormzjl.icheme.science.reaction.TagPlan.Crack>>();
        var entries=new TreeMap<Long,com.wormzjl.icheme.science.reaction.TagPlan.Entry>();
        for(int k=0;k<count;k++) {
            int kind=r.u8();if(kind>PLAN_ENTRY)throw r.invalid("unknown plan entry kind "+kind);
            if(kind==PLAN_ENTRY){long site=r.i64();try{double salt=r.f64(),hydrolysable=r.f64();int finite=r.u8();if(finite>1)throw r.invalid("salt entry number flag "+finite);double number=finite==1?r.f64():Double.POSITIVE_INFINITY;entries.put(site,new com.wormzjl.icheme.science.reaction.TagPlan.Entry(salt,hydrolysable,number,r.f64()));}catch(IllegalArgumentException invalid){throw r.invalid(invalid.getMessage());}continue;}
            long site=r.i64();String id=strings.get(r.varint(Integer.MAX_VALUE),"plan of island "+island),revision=strings.get(r.varint(Integer.MAX_VALUE),"plan of island "+island);
            double coefficient=kind==PLAN_AT_ONCE?0:r.f64(),deposit=kind==PLAN_PIPE_DEPOSIT||kind==PLAN_SALT?r.f64():0;
            int carrier=kind==PLAN_CRACK||kind==PLAN_PASSAGE?r.varint(Integer.MAX_VALUE):-1;
            if(kind==PLAN_PIPE_DEPOSIT)kind=PLAN_PIPE;
            int index=-1;for(int i=0;i<records.size();i++)if(records.get(i).id().equals(id)){index=i;break;}
            if(index<0){if(dropped[0]==null)dropped[0]="names "+id+", which the catalog no longer holds";continue;}
            if(!records.get(index).revision().equals(revision)){if(dropped[0]==null)dropped[0]="names "+id+" at revision "+revision+", now "+records.get(index).revision();continue;}
            if(kind==PLAN_PASSAGE)passages.computeIfAbsent(site,x->new ArrayList<>()).add(new com.wormzjl.icheme.science.reaction.TagPlan.Crack(index,carrier,coefficient));
            else if(kind==PLAN_CRACK)cracks.computeIfAbsent(site,x->new ArrayList<>()).add(new com.wormzjl.icheme.science.reaction.TagPlan.Crack(index,carrier,coefficient));
            else if(kind==PLAN_SALT)salts.computeIfAbsent(site,x->new ArrayList<>()).add(new com.wormzjl.icheme.science.reaction.TagPlan.Salt(index,coefficient,deposit));
            else if(kind==PLAN_AT_ONCE)atOnce.computeIfAbsent(site,x->new ArrayList<>()).add(index);
            else (kind==PLAN_NODE?nodes:pipes).computeIfAbsent(site,x->new ArrayList<>()).add(new com.wormzjl.icheme.science.reaction.TagPlan.Term(index,coefficient,deposit));
        }
        if(dropped[0]!=null)return null;
        try{return com.wormzjl.icheme.science.reaction.TagPlan.of(records,nodes,pipes,atOnce,salts,Map.of(),Map.of(),cracks,passages,Set.of(),Map.of(),entries);}catch(IllegalArgumentException invalid){throw r.invalid(invalid.getMessage());}
    }
    /** The length of a certificate's replay field (32 bytes). */
    static final int REPLAY_FIELD=32;
    /**
     * A certificate's replay revision ({@link IslandCertificate#REPLAY_REVISION}) as its field holds it: the token's
     * characters, zero-padded. Refuses a revision the field cannot hold or would read back as another one.
     */
    static byte[] replayField(String replay) {
        var bytes=replay.getBytes(StandardCharsets.US_ASCII);
        if(bytes.length>REPLAY_FIELD)throw new IllegalArgumentException("Certificate replay revision "+replay+" is longer than its "+REPLAY_FIELD+"-byte field");
        var field=Arrays.copyOf(bytes,REPLAY_FIELD);
        if(!replayRevision(field).equals(replay))throw new IllegalArgumentException("Certificate replay revision "+replay+" does not read back from its field");
        return field;
    }
    /** The replay revision a field holds: its token when it is one, zero-padded; otherwise its bytes in hexadecimal, a
     * token that is never a declared revision, so the certificate is discarded on load (state). */
    static String replayRevision(byte[] field) {
        int length=0;while(length<field.length&&replayCharacter(field[length]))length++;
        boolean padded=length>0;for(int i=length;i<field.length;i++)if(field[i]!=0)padded=false;
        return padded?new String(field,0,length,StandardCharsets.US_ASCII):HexFormat.of().formatHex(field);
    }
    private static boolean replayCharacter(byte b){return b>='a'&&b<='z'||b>='A'&&b<='Z'||b>='0'&&b<='9'||b=='_'||b=='.'||b=='-';}
    /** A graph beside the island's main one: 1 when it is the same graph (same topology and state bytes), 2 when it
     * shares the topology (then its state follows), 3 otherwise (its topology and state follow). */
    private static void related(Writer w,PassiveNetwork other,PassiveNetwork main,Written written,int axis) {
        if(other==main){w.u8(1);return;}
        int flag=w.size();w.u8(0);int topologyStart=w.size();topology(w,other);int stateStart=w.size();state(w,other,axis);int end=w.size();
        boolean sameTopology=w.sameBytes(topologyStart,stateStart,written.topologyStart,written.stateStart);
        if(sameTopology&&w.sameBytes(stateStart,end,written.stateStart,written.end)){w.truncate(flag);w.u8(1);return;}
        if(!sameTopology){w.truncate(flag);w.u8(3);topology(w,other);state(w,other,axis);return;}
        var state=new Writer();state.append(w,stateStart,end);w.truncate(flag);w.u8(2);w.append(state,0,state.size());
    }
    // An island node's geometry. A vessel with internals (batch 2026-12-09-boiler-revision, D3: a shell boiler's or a steam
    // kettle's drum) is a cut boiler unit, never an island node, so the state carries none; the facts do.
    private static void geometry(Writer w,com.wormzjl.icheme.science.fluid.network.VesselGeometry g){w.text(g.form().name());w.f64(g.capacity());w.f64(g.height());w.f64(g.diameter());w.f64(g.length());w.f64(g.bootDiameter());w.f64(g.bootLength());w.bool(g.demister());}
    /** A kettle's pool (format 28, W7): absent, or its facts and slice inputs. */
    private static void transfer(Writer w,com.wormzjl.icheme.science.fluid.network.TowerTransfer.Result t){
        w.f64(t.outletTemperature());w.sparse(t.losses());w.f64(t.dutyWatt());w.f64(t.energyWatt());w.f64(t.dryAirFlow());w.f64(t.fanPowerWatt());w.f64(t.speed());w.f64(t.airTemperature());w.f64(t.airHumidity());
    }
    private static com.wormzjl.icheme.science.fluid.network.TowerTransfer.Result transfer(Reader r){
        return new com.wormzjl.icheme.science.fluid.network.TowerTransfer.Result(r.f64(),r.sparse(MAXIMUM_ARRAY),r.f64(),r.f64(),r.f64(),r.f64(),r.f64(),r.f64(),r.f64());
    }
    private static void towerRates(Writer w,com.wormzjl.icheme.science.fluid.network.TowerExchange.Rates t){transfer(w,t.fill());w.f64(t.surfaceWatt());w.f64(t.inletTemperature());w.f64(t.inletFlow());w.text(t.status());}
    private static com.wormzjl.icheme.science.fluid.network.TowerExchange.Rates towerRates(Reader r){return new com.wormzjl.icheme.science.fluid.network.TowerExchange.Rates(transfer(r),r.f64(),r.f64(),r.f64(),r.text());}
    private static void tower(Writer w,com.wormzjl.icheme.science.fluid.network.CoolingTower t) {
        w.bool(t!=null);if(t==null)return;
        w.text(t.draft().name());w.f64(t.width());w.f64(t.fillDepth());w.f64(t.height());w.varint(t.columns());w.varint(t.rows());
        w.text(t.mode().name());w.f64(t.speed());w.f64(t.setPoint());
    }
    private static com.wormzjl.icheme.science.fluid.network.CoolingTower tower(Reader r) {
        if(!r.bool())return null;
        var draft=com.wormzjl.icheme.science.fluid.network.CoolingTower.Draft.valueOf(r.text());
        double width=r.f64(),fill=r.f64(),height=r.f64();int columns=r.varint(6),rows=r.varint(4);
        var mode=com.wormzjl.icheme.science.fluid.network.CoolingTower.Mode.valueOf(r.text());
        return new com.wormzjl.icheme.science.fluid.network.CoolingTower(draft,width,fill,height,columns,rows,mode,r.f64(),r.f64());
    }
    private static void pool(Writer w,com.wormzjl.icheme.science.fluid.network.Pool pool) {
        w.bool(pool!=null);if(pool==null)return;
        w.i64(pool.id());w.i64(pool.partner());w.f64(pool.area());w.f64(pool.bottom());w.f64(pool.bundle());w.varint(pool.cells());for(double t:pool.wall())w.f64(t);w.f64(pool.giveBack());w.f64(pool.active());
        // State format 42 (batch 2026-11-09-batch-distiller, W3): a still's pot carries its column's head.
        var head=pool.head();w.bool(head!=null);if(head!=null){w.sparse(head.recovery());w.f64(head.returnEnthalpy());}
    }
    private static com.wormzjl.icheme.science.fluid.network.Pool pool(Reader r) {
        if(!r.bool())return null;
        long id=r.i64(),partner=r.i64();double area=r.f64(),bottom=r.f64(),bundle=r.f64();int cells=r.varint(MAXIMUM_WALL_CELLS);if(cells<1)throw r.invalid("a pool without wall cells");
        double[] wall=new double[cells];for(int k=0;k<cells;k++)wall[k]=r.f64();double giveBack=r.f64(),active=r.f64();
        com.wormzjl.icheme.science.fluid.network.Pool.Head head=null;
        if(r.bool()){var recovery=r.sparse(MAXIMUM_ARRAY);double back=r.f64();try{head=new com.wormzjl.icheme.science.fluid.network.Pool.Head(recovery,back);}catch(IllegalArgumentException e){throw r.invalid("invalid still head: "+e.getMessage());}}
        try{return new com.wormzjl.icheme.science.fluid.network.Pool(id,partner,area,bottom,bundle,wall,giveBack,active,head);}
        catch(IllegalArgumentException e){throw r.invalid("invalid pool: "+e.getMessage());}
    }
    private static com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry(Reader r){return new com.wormzjl.icheme.science.fluid.network.VesselGeometry(com.wormzjl.icheme.science.fluid.network.VesselGeometry.Form.valueOf(r.text()),r.f64(),r.f64(),r.f64(),r.f64(),r.f64(),r.f64(),r.bool());}
    private static void topology(Writer w,PassiveNetwork graph) {
        w.varint(graph.reservoirs().size());
        for(var n:graph.reservoirs()){w.i64(n.id());w.f64(n.elevation());w.u8(n.kind().ordinal());w.f64(n.inventory().volume());w.f64(n.inventory().levelHeight());w.bool(n.inventory().open());geometry(w,n.inventory().geometry());pool(w,n.inventory().pool());tower(w,n.inventory().tower());w.f64(n.inventory().blanket());}
        w.varint(graph.pipes().size());
        for(var p:graph.pipes()) {
            w.i64(p.id());w.varint(p.first());w.varint(p.second());w.varint(p.sections().size());
            for(var g:p.sections()){w.f64(g.length());w.f64(g.diameter());w.f64(g.roughness());w.f64(g.minorLoss());w.varint(g.channels());}
            switch(p.control()) {
                case FlowControl.Passive ignored->w.u8(0);
                case FlowControl.Turbine turbine->{w.u8(6);w.f64(turbine.design().ratedPower());w.f64(turbine.design().efficiency());w.f64(turbine.massTarget());}
                case FlowControl.Pump pump->{w.u8(1);w.f64(pump.requestedVolumeFlow());w.f64(pump.maximumAddedPressure());w.bool(pump.enabled());}
                case FlowControl.PressureValve valve->{w.u8(2);w.f64(valve.targetPressure());}
                case FlowControl.ControlValve valve->{w.u8(4);w.text(valve.source().name());w.f64(valve.targetPressure());w.f64(valve.massTarget());w.f64(valve.volumeTarget());w.bool(valve.sensor()!=null);if(valve.sensor()!=null){w.i64(valve.sensor().getMostSignificantBits());w.i64(valve.sensor().getLeastSignificantBits());}w.i64(valve.revision());}
                case FlowControl.Compressor compressor->{w.u8(3);w.f64(compressor.requestedVolumeFlow());w.f64(compressor.maximumPressureRatio());w.bool(compressor.enabled());w.f64(compressor.setFlow());w.f64(compressor.setPressure());}
                case FlowControl.Ejector ejector->{w.u8(7);w.f64(ejector.design().suction());w.f64(ejector.motivePressure());w.f64(ejector.delivered());}
                // Format 44 (batch 2026-11-10-vacuum-pump): tag 8, a vacuum pump casing: its type by name, capacity and rated speed.
                case FlowControl.Machine machine when machine.law() instanceof com.wormzjl.icheme.science.machine.VacuumPump vacuum->{w.u8(8);w.text(vacuum.type().name());w.f64(vacuum.capacity());w.f64(vacuum.ratedSpeed());w.f64(machine.speed());w.bool(machine.enabled());w.f64(machine.setFlow());w.f64(machine.setPressure());}
                // Format 51 (batch 2026-11-15-supercritical-fluids, S8): tag 9, a plunger pump casing, before the generic tag 5.
                case FlowControl.Machine machine when machine.law() instanceof com.wormzjl.icheme.science.machine.PlungerPump plunger->{w.u8(9);w.f64(plunger.displacement());w.f64(plunger.reliefRise());w.f64(plunger.ratedSpeed());w.f64(machine.speed());w.bool(machine.enabled());w.f64(machine.setFlow());w.f64(machine.setPressure());}
                case FlowControl.Machine machine->{var law=machine.law();w.u8(5);w.bool(law.liquid());w.f64(law.ratedFlow());w.f64(law.ratedHead());w.f64(law.efficiency());if(law instanceof com.wormzjl.icheme.science.machine.CentrifugalPump pump)w.f64(pump.ratedSpeed());w.f64(machine.speed());w.bool(machine.enabled());w.f64(machine.setFlow());w.f64(machine.setPressure());}
            }
            // Format 6: the port of each end (PassiveNetwork.PhasePort ordinal), after the control.
            w.u8(p.firstPort().ordinal());w.u8(p.secondPort().ordinal());w.varint(p.forbiddenDirections());w.f64(p.actuatorArea());
            // Format 24: the heat side, facts and slice inputs alike, so a restored island moves the heat its graph did.
            // Format 25: a tag for the heat law (0 none, 1 heat side, 2 fired coil); format 27: 3 an air cooler's side.
            switch(p.heat()){
                case null->w.u8(0);
                case com.wormzjl.icheme.science.fluid.network.HeatSide heat->{var films=heat.films();var wall=heat.wall();w.u8(heat.bound()==0?1:7);
                    w.f64(heat.area());w.f64(films.liquid());w.f64(films.twoPhase());w.f64(films.gas());w.f64(films.deposit());
                    w.varint(wall.length);for(double t:wall)w.f64(t);w.f64(heat.bypass());w.f64(heat.giveBack());w.i64(heat.partner());w.f64(heat.active());
                    control(w,heat.control());w.u8(heat.limit().ordinal());w.text(heat.routing().name());conductance(w,heat.conductance());if(heat.bound()!=0)w.f64(heat.bound());}
                case com.wormzjl.icheme.science.fluid.network.AirCooled cooled->{var air=cooled.air();w.u8(3);w.f64(cooled.area());
                    w.f64(air.temperature());w.f64(air.barePerFace());w.f64(air.film());w.f64(air.capacity());w.f64(air.natural());
                    var process=air.process();w.f64(process.liquid());w.f64(process.twoPhase());w.f64(process.gas());w.f64(process.deposit());
                    w.f64(cooled.draught());control(w,cooled.control());w.u8(cooled.limit().ordinal());conductance(w,cooled.conductance());}
                case com.wormzjl.icheme.science.fluid.network.FiredCoil coil->{w.u8(coil.reaction()==0?2:6);w.f64(coil.setTemperature());w.f64(coil.duty());w.f64(coil.firing());w.i64(coil.partner());w.f64(coil.limit());if(coil.reaction()!=0)w.f64(coil.reaction());}
                case com.wormzjl.icheme.science.fluid.network.ConvectionCoil coil->{w.u8(4);w.f64(coil.conductance());w.i64(coil.radiant());w.f64(coil.flue());}
                case com.wormzjl.icheme.science.fluid.network.ExhaustCoil coil->{w.u8(5);w.f64(coil.directional()?0:coil.gasInlet());w.f64(coil.directional()?0:coil.flue());}
            }
        }
    }
    /** A heat law's planned UA (D16): a flag, then the UA and the clean UA, W/K. */
    private static void conductance(Writer w,com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Conductance value) {
        w.bool(value!=null);if(value!=null){w.f64(value.ua());w.f64(value.clean());}
    }
    private static com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Conductance conductance(Reader r) {
        return r.bool()?new com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Conductance(r.f64(),r.f64()):null;
    }
    private static void control(Writer w,com.wormzjl.icheme.science.fluid.network.HeatControl control) {
        w.bool(control!=null);if(control==null)return;
        w.u8(control.target().ordinal());w.f64(control.value());w.f64(control.lowLimit());w.f64(control.manual());
    }
    private static com.wormzjl.icheme.science.fluid.network.HeatControl control(Reader r) {
        if(!r.bool())return null;
        int target=r.u8();if(target>=HEAT_TARGETS.length)throw r.invalid("unknown heat control target "+target);
        return new com.wormzjl.icheme.science.fluid.network.HeatControl(HEAT_TARGETS[target],r.f64(),r.f64(),r.f64());
    }
    private static com.wormzjl.icheme.science.fluid.network.HeatControl.Limit limit(Reader r){int limit=r.u8();if(limit>=HEAT_LIMITS.length)throw r.invalid("unknown heat control limit "+limit);return HEAT_LIMITS[limit];}
    private static final com.wormzjl.icheme.science.fluid.network.HeatControl.Target[] HEAT_TARGETS=com.wormzjl.icheme.science.fluid.network.HeatControl.Target.values();
    private static final com.wormzjl.icheme.science.fluid.network.HeatControl.Limit[] HEAT_LIMITS=com.wormzjl.icheme.science.fluid.network.HeatControl.Limit.values();
    private static void state(Writer w,PassiveNetwork graph,int axis) {
        for(var n:graph.reservoirs()) {
            var inventory=n.inventory();var s=n.state();
            w.sparse(inventory.moles());w.f64(inventory.internalEnergy());solids(w,inventory.solids());w.bool(inventory.rigid());
            w.f64(s.temperature());w.f64(s.pressure());w.sparse(s.vaporAmountsView());w.sparse(s.liquidAmountsView());w.sparse(s.aqueousAmountsView());
            // Format 53: the node's tags, a flag for none (its default contents). Format 55, option (z4): the flag byte's
            // bit 1 marks a junction's placeholder (bit 0 still says tags follow).
            w.u8((inventory.tags()!=null?1:0)|(inventory.placeholder()?2:0));if(inventory.tags()!=null)tags(w,inventory.tags(),axis);
        }
        for(var p:graph.pipes()) {
            w.varint(p.blockedDirections());var filter=p.filter();
            // The clean resistance is the configured one at load (as in format 3), so it is not stored.
            // Format 53, WPK-3: the flag byte's bit 0 says a filter follows (as before), bit 1 that the connection's reaction heat
            // (J/kg, a slice input) follows after the filter's fields; written only for a heat other than 0, so every byte written
            // before it (0 or 1) reads as it did, with none.
            int flags=(filter==null?0:1)|(p.reactionHeat()!=0?2:0);w.u8(flags);
            if(filter!=null){w.f64(filter.capacity());solids(w,filter.captured());w.f64(filter.energyJoule());w.bool(filter.stoppedAtCapacity());}
            if(p.reactionHeat()!=0)w.f64(p.reactionHeat());
        }
    }
    /** A tag set (format 57): the count of its rows that hold any amount, then per row its index on the state's tag list and its sparse amounts. */
    private static void tags(Writer w,com.wormzjl.icheme.science.solute.TagSet tags,int axis) {
        var kg=tags.kg();if(kg.length!=axis)throw new IllegalArgumentException("A tag set of "+kg.length+" tags on a state that lists "+axis);int held=0;for(var row:kg)if(holds(row))held++;
        w.varint(held);for(int t=0;t<kg.length;t++)if(holds(kg[t])){w.varint(t);w.sparse(kg[t]);}
    }
    private static boolean holds(double[] row){for(double v:row)if(v!=0)return true;return false;}
    /**
     * The state's tag list read onto {@code model}'s tag axis (format 57): each saved index's row on the model's axis. An id
     * the model lacks fails the state; a model tag the list lacks reads 0 in every set.
     */
    private static int[] tagAxis(Reader r,Strings strings,FluidThermodynamics model,long island) {
        var ids=FluidFacts.tagIds(model);int count=r.varint(MAXIMUM_ARRAY);var axis=new int[count];var seen=new HashSet<String>();
        for(int i=0;i<count;i++) {
            String tag=strings.get(r.varint(Integer.MAX_VALUE),"state of island "+island);
            if(!seen.add(tag))throw r.invalid("tag "+tag+" listed twice");
            axis[i]=ids.indexOf(tag);
            if(axis[i]<0)throw new IllegalArgumentException("Island "+island+": its state holds tag "+tag+", which the island model lacks");
        }
        return axis;
    }
    /** A tag set on {@code model}'s tag axis and {@code carriers} carriers, its rows named by {@code axis} ({@link #tagAxis}). */
    private static com.wormzjl.icheme.science.solute.TagSet tags(Reader r,FluidThermodynamics model,int[] axis,int carriers) {
        int rows=r.varint(axis.length);var kg=new double[model.tagModel().tagCount()][];var read=new boolean[axis.length];
        for(int i=0;i<rows;i++) {
            int saved=r.varint(MAXIMUM_ARRAY);if(saved>=axis.length)throw r.invalid("tag row "+saved+" off the state's tag list");
            if(read[saved])throw r.invalid("tag row "+saved+" written twice");read[saved]=true;
            var row=r.sparse(MAXIMUM_ARRAY);if(row.length!=carriers)throw r.invalid("tag amounts off the island's basis");
            kg[axis[saved]]=row;
        }
        for(int t=0;t<kg.length;t++)if(kg[t]==null)kg[t]=new double[carriers];
        // WP4d-1: a negative amount is accepted on an account of the island model's axis only.
        try{return model.tagModel().set(kg);}catch(IllegalArgumentException e){throw r.invalid(e.getMessage());}
    }
    private static void solids(Writer w,SolidInventory solids) {
        w.varint(solids.populations().size());
        for(var p:solids.populations()){var m=p.material();w.text(m.id());w.text(m.revision());w.f64(m.density());w.f64(m.heatCapacity());w.text(p.size().metres());w.f64(p.massKg());}
    }
    private static void modes(Writer w,List<FlowControl.Mode> modes){w.varint(modes.size());for(var mode:modes)w.u8(mode.ordinal());}
    private static void stream(Writer w,PipeTransfer.Stream stream) {
        var phases=stream.phaseMoles();var volumes=stream.phaseVolumes();
        boolean zero=Double.doubleToRawLongBits(stream.massKg())==0&&stream.solids().empty();
        for(var phase:phases)for(double n:phase)zero&=Double.doubleToRawLongBits(n)==0;
        for(double v:volumes)zero&=Double.doubleToRawLongBits(v)==0;
        if(zero){w.u8(0);return;}
        w.u8(1);w.f64(stream.massKg());for(var phase:phases)w.sparse(phase);w.sparse(volumes);solids(w,stream.solids());
    }

    /** What the index says about one island: identity, revision and unit generation, clock, certificate summary. */
    record IndexRow(long id,long revision,long generation,long online,long committed,long retry,int cadence,long base,long since,long start,long horizon,UnitRef unit) {}
    /** Where a unit lies: its pack, offset, length and SHA-256. */
    record UnitRef(long pack,long offset,int length,byte[] sha256) {}
    private record Topology(long[] ids,double[] elevations,PassiveNetwork.NodeKind[] kinds,double[] volumes,double[] heights,boolean[] opens,com.wormzjl.icheme.science.fluid.network.VesselGeometry[] geometries,
                            com.wormzjl.icheme.science.fluid.network.Pool[] pools,com.wormzjl.icheme.science.fluid.network.CoolingTower[] towers,double[] blankets,long[] pipeIds,int[] first,int[] second,
                            List<List<PipeResistance.Geometry>> sections,List<FlowControl> controls,PassiveNetwork.PhasePort[] firstPorts,PassiveNetwork.PhasePort[] secondPorts,int[] forbiddenDirections,double[] actuatorAreas,
                            com.wormzjl.icheme.science.fluid.network.HeatLaw[] heats) {}
    private static com.wormzjl.icheme.science.fluid.network.HeatLaw heat(Reader r) {
        int tag=r.u8();
        if(tag==0)return null;
        if(tag==2)return new com.wormzjl.icheme.science.fluid.network.FiredCoil(r.f64(),r.f64(),r.f64(),r.i64(),r.f64());
        if(tag==6) {
            double set=r.f64(),duty=r.f64(),firing=r.f64();long partner=r.i64();double limit=r.f64(),reaction=r.f64();
            if(!Double.isFinite(reaction)||reaction==0)throw r.invalid("invalid reaction heat of a fired coil "+reaction);
            return new com.wormzjl.icheme.science.fluid.network.FiredCoil(set,duty,firing,partner,limit,reaction);
        }
        if(tag==4)return new com.wormzjl.icheme.science.fluid.network.ConvectionCoil(r.f64(),r.i64(),r.f64());
        if(tag==5)return new com.wormzjl.icheme.science.fluid.network.ExhaustCoil(r.f64(),r.f64());
        if(tag==3) {
            double area=r.f64(),temperature=r.f64(),bare=r.f64(),film=r.f64(),capacity=r.f64(),natural=r.f64();
            var process=new com.wormzjl.icheme.science.fluid.network.HeatCurve.Films(r.f64(),r.f64(),r.f64(),null,r.f64());
            var air=new com.wormzjl.icheme.science.fluid.network.AirCooled.Air(temperature,bare,film,capacity,natural,process);double draught=r.f64();
            var control=control(r);var why=limit(r);return new com.wormzjl.icheme.science.fluid.network.AirCooled(area,air,draught,control,why,1,conductance(r));
        }
        // Tag 7: tag 1 with the bound of its give-back last.
        if(tag!=1&&tag!=7)throw r.invalid("unknown heat law "+tag);
        double area=r.f64();var films=new com.wormzjl.icheme.science.fluid.network.HeatCurve.Films(r.f64(),r.f64(),r.f64(),null,r.f64());
        var wall=new double[r.varint(MAXIMUM_WALL_CELLS)];for(int k=0;k<wall.length;k++)wall[k]=r.f64();
        double bypass=r.f64(),giveBack=r.f64();long partner=r.i64();double active=r.f64();var control=control(r);
        var why=limit(r);var routing=com.wormzjl.icheme.science.fluid.network.HeatRouting.valueOf(r.text());
        return new com.wormzjl.icheme.science.fluid.network.HeatSide(area,films,wall,bypass,giveBack,partner,active,control,why,routing,conductance(r),tag==7?r.f64():0);
    }
    /** Tag 5: a machine on its curve, its law (liquid flag, rated flow, head and efficiency, a pump's rated speed), speed,
     * enabled flag and (format 35, W3) set flow and set discharge pressure. */
    private static FlowControl.Machine machine(Reader r) {
        boolean liquid=r.bool();double flow=r.f64(),head=r.f64(),efficiency=r.f64();
        com.wormzjl.icheme.science.machine.MachineLaw law=liquid?new com.wormzjl.icheme.science.machine.CentrifugalPump(flow,head,efficiency,r.f64())
                :new com.wormzjl.icheme.science.machine.CentrifugalCompressor(flow,head,efficiency);
        double speed=r.f64();boolean enabled=r.bool();double setFlow=r.f64(),setPressure=r.f64();
        return new FlowControl.Machine(law,speed,enabled,setFlow,setPressure);
    }
    private static PassiveNetwork.PhasePort port(Reader r){int port=r.u8();if(port>=PHASE_PORTS.length)throw r.invalid("unknown pipe port "+port);return PHASE_PORTS[port];}

    /** The sections of an island's unit, its header checked against its index row. */
    static Sections islandSections(byte[] data,IndexRow row) {
        var r=new Reader(data,(int)row.unit.offset,row.unit.length,"unit of island "+row.id);
        requireHeader(r,ISLAND,row.id,row.revision,row.generation,"island "+row.id);return sections(r,"island "+row.id);
    }
    /** The facts of an island's unit; facts this build cannot read refuse the world. */
    static FluidFacts.Island islandFacts(byte[] data,Sections s,long id) {
        try{return FluidFacts.island(data,s.factsOffset(),s.factsLength(),"island "+id);}
        catch(IllegalArgumentException invalid){throw new Unreadable("The facts of island "+id+" cannot be read: "+invalid.getMessage(),invalid);}
    }
    /**
     * Reads one island unit in full and validates it against its index row: its facts, then its state, then that the two
     * agree (a disagreement fails a verifying run and is logged otherwise, the state kept). The state must be this
     * build's format: a unit whose identity, revision or generation is not the index's refuses the world; a malformed
     * state field, a fence before the committed tick, an island ahead of the epoch or an invalid certificate field is an
     * {@link IllegalArgumentException} the store answers by rebuilding from facts. A certified island is materialised
     * from its base to its committed tick without a solve; whether its certificate still holds is decided when it is
     * registered.
     */
    static IslandEntry island(byte[] data,IndexRow row,long epoch,Strings strings,Map<PackageKey,FluidThermodynamics> models) {
        var s=islandSections(data,row);return island(data,row,s,islandFacts(data,s,row.id),epoch,strings,models);
    }
    /** {@link #island} with the unit's sections and facts already read. */
    static IslandEntry island(byte[] data,IndexRow row,Sections s,FluidFacts.Island facts,long epoch,Strings strings,Map<PackageKey,FluidThermodynamics> models) {
        if(s.stateFormat()!=VERSION)throw new IllegalArgumentException("The state of island "+row.id+" is of format "+s.stateFormat()+"; this build reads "+VERSION);
        var entry=islandState(data,s,row,epoch,strings,models);
        String difference=!facts.dimension().equals(entry.dimension)||!facts.packageId().equals(entry.packageId)?"its dimension or package"
                :!facts.components().equals(models.get(entry.key()).components())?"its component axis":FluidFacts.disagreement(facts,entry.snapshot.graph(),row.committed,FluidFacts.tagIds(models.get(entry.key())),reacted(entry,row));
        if(difference!=null) {
            if(VERIFY)throw new IllegalStateException("Island "+row.id+": its facts and its state disagree: "+difference);
            com.wormzjl.icheme.IChemE.LOGGER.error("fluid_checkpoint status=FACTS_DISAGREE island={} detail={}; the state is kept",row.id,difference);
        }
        return entry;
    }
    private static IslandEntry islandState(byte[] data,Sections s,IndexRow row,long epoch,Strings strings,Map<PackageKey,FluidThermodynamics> models) {
        long id=row.id;var r=new Reader(data,s.stateOffset(),s.stateLength(),"state of island "+id);
        String dimension=strings.get(r.varint(Integer.MAX_VALUE),"unit of island "+id),packageId=strings.get(r.varint(Integer.MAX_VALUE),"unit of island "+id);
        int listed=r.varint(PackageKey.MAXIMUM_COMPOUNDS+1);List<String> compounds=null;
        if(listed>0){var ids=new ArrayList<String>(listed-1);for(int i=1;i<listed;i++)ids.add(strings.get(r.varint(Integer.MAX_VALUE),"unit of island "+id));compounds=PackageKey.list(ids);}
        boolean wet=r.bool();if(!wet&&compounds==null)throw new IllegalArgumentException("Island "+id+": a package's whole list has no form without water");
        var model=models.get(new PackageKey(packageId,compounds,wet));
        if(model==null)throw new IllegalArgumentException("Island "+id+": its package "+packageId+(compounds==null?"":" on "+compounds)+(wet?"":" without water")+" is not in the checkpoint's package table");
        var axis=tagAxis(r,strings,model,id);
        String status=r.text();
        int fenceCount=r.varint(MAXIMUM_FENCES);var fences=new LinkedHashMap<UUID,Long>();
        for(int i=0;i<fenceCount;i++) {
            var event=new UUID(r.i64(),r.i64());long tick=r.i64();
            if(fences.put(event,tick)!=null)throw r.invalid("duplicate fence "+event);
            if(tick<row.committed)throw new IllegalArgumentException("Island "+id+": fence "+event+" at tick "+tick+" precedes the committed tick "+row.committed);
        }
        var topology=topology(r);var graph=state(r,topology,model,axis);
        Optional<PassiveIntervalSolver.Result> result=Optional.empty();
        if(r.bool()) {
            int pipes=graph.pipes().size();
            double seconds=r.f64();var flows=r.sparse(MAXIMUM_PIPES);int accepted=r.varint(Integer.MAX_VALUE),rejected=r.varint(Integer.MAX_VALUE);double pumpWork=r.f64();
            int boundaryCount=r.varint(MAXIMUM_BOUNDARIES);var boundaries=new ArrayList<ConservativeTransport.BoundaryTransfer>(boundaryCount);
            for(int i=0;i<boundaryCount;i++){long node=r.i64();var moles=r.sparse(MAXIMUM_ARRAY);double energy=r.f64();var solids=solids(r,model);int direction=r.u8()-1;int kind=r.u8();if(kind>=BOUNDARY_KINDS.length)throw r.invalid("unknown boundary kind "+kind);boundaries.add(new ConservativeTransport.BoundaryTransfer(node,moles,energy,solids,direction,BOUNDARY_KINDS[kind]));}
            int reasonCount=r.varint(MAXIMUM_REASONS);var reasons=new LinkedHashMap<String,Integer>();
            for(int i=0;i<reasonCount;i++)if(reasons.put(r.text(),r.i32())!=null)throw r.invalid("duplicate rejection reason");
            var endpointModes=modes(r,MAXIMUM_PIPES);var heads=r.sparse(MAXIMUM_PIPES);var endFlows=r.sparse(MAXIMUM_PIPES);
            int transferCount=r.varint(MAXIMUM_PIPES);var transfers=new ArrayList<PipeTransfer>(transferCount);
            for(int i=0;i<transferCount;i++){long pipe=r.i64();int count=r.varint(MAXIMUM_ARRAY);transfers.add(new PipeTransfer(pipe,stream(r,count,model),stream(r,count,model)));}
            if(seconds<=0||accepted<1||rejected<0||flows.length!=pipes||endpointModes.size()!=pipes||heads.length!=pipes||endFlows.length!=pipes||transfers.size()!=pipes)throw new IllegalArgumentException("Invalid saved interval history");
            // A closed or refused connection's end flow is exactly zero (the step solver records it so).
            for(int i=0;i<pipes;i++)if(endFlows[i]!=0&&(endpointModes.get(i)==FlowControl.Mode.CLOSED||endpointModes.get(i)==FlowControl.Mode.INLET_WRONG_PHASE))
                throw new IllegalArgumentException("Invalid saved interval history: a closed connection with an end flow");
            var towers=new TreeMap<Long,com.wormzjl.icheme.science.fluid.network.TowerExchange.Rates>();
            int towerCount=r.varint(MAXIMUM_NODES);for(int k=0;k<towerCount;k++){long towerId=r.i64();if(towers.put(towerId,towerRates(r))!=null)throw r.invalid("Duplicate tower reading");}
            int tagCount=r.varint(MAXIMUM_BOUNDARIES);var tagBoundaries=new ArrayList<TagTransport.Boundary>(tagCount);int carriers=model.componentCount();
            for(int i=0;i<tagCount;i++){long node=r.i64();int kind=r.u8();if(kind>=BOUNDARY_KINDS.length)throw r.invalid("unknown boundary kind "+kind);int direction=r.u8()-1;
                var kg=tags(r,model,axis,carriers);try{tagBoundaries.add(new TagTransport.Boundary(node,BOUNDARY_KINDS[kind],kg,direction));}catch(IllegalArgumentException e){throw r.invalid(e.getMessage());}}
            result=Optional.of(new PassiveIntervalSolver.Result(graph,seconds,flows,accepted,rejected,pumpWork,boundaries,reasons,endpointModes,heads,endFlows,transfers,List.of(),towers,tagBoundaries));
        }
        IslandCertificate.Signature signature=null;PassiveNetwork certifiedFrom=null;Optional<IslandCoordinator.Streak> streak=Optional.empty();
        var plan=com.wormzjl.icheme.science.reaction.TagPlan.EMPTY;String[] dropped={null};
        if(r.bool()) {
            String revision=strings.get(r.varint(Integer.MAX_VALUE),"certificate of island "+id),policy=strings.get(r.varint(Integer.MAX_VALUE),"certificate of island "+id);
            String replay=replayRevision(r.raw(REPLAY_FIELD));
            try{signature=new IslandCertificate.Signature(revision,policy,replay);}catch(IllegalArgumentException invalid){throw new IllegalArgumentException("Island "+id+": "+invalid.getMessage());}
            certifiedFrom=related(r,r.u8(),graph,topology,model,axis);
            // WP4r-2: the span's plan, read against the active catalog's records; a record gone or at another revision drops it whole.
            if(!r.atEnd()){int count=r.varint(MAXIMUM_BOUNDARIES);if(count>0){var read=plan(r,count,strings,com.wormzjl.icheme.science.material.MaterialRuntime.current().reactions(),dropped,id);if(read!=null)plan=read;}}
        }
        // Format 57's appended records (state).
        Optional<IslandCoordinator.PortReads> portReads=Optional.empty();int lastTag=0;double flowDrift=0;
        while(!r.atEnd()) {
            int tag=r.u8();if(tag<=lastTag||tag>APPENDED_FLOW_DRIFT)throw r.invalid("appended record "+tag+" after "+lastTag);lastTag=tag;
            if(tag==APPENDED_START_STATES) {
                int count=r.varint(2*MAXIMUM_NODES);var values=new double[count];for(int i=0;i<count;i++)values[i]=r.f64();
                if(result.isEmpty())throw r.invalid("start states without an interval");
                try{result=Optional.of(result.orElseThrow().withStartStates(values));}catch(IllegalArgumentException e){throw r.invalid(e.getMessage());}
                continue;
            }
            if(tag==APPENDED_FLOW_DRIFT) {
                flowDrift=r.f64();
                if(signature==null||!(flowDrift>0)||flowDrift==Double.POSITIVE_INFINITY)throw r.invalid("flow drift "+flowDrift);
                continue;
            }
            if(tag==APPENDED_STREAK) {
                // A plan whose record no longer holds drops the streak, and the island qualifies again.
                int count=r.varint(Integer.MAX_VALUE);long start=r.i64();var before=related(r,r.u8(),graph,topology,model,axis);
                var solved=com.wormzjl.icheme.science.reaction.TagPlan.EMPTY;boolean kept=true;
                int flag=r.u8();if(flag>1)throw r.invalid("streak plan flag "+flag);
                if(flag==1){String[] gone={null};var read=plan(r,strings,com.wormzjl.icheme.science.material.MaterialRuntime.current().reactions(),gone,id);if(read==null)kept=false;else solved=read;}
                if(signature!=null||count<1||start<0||start>=row.committed||result.isEmpty())throw new IllegalArgumentException("Island "+id+": invalid certification streak "+count+" from tick "+start);
                if(kept)streak=Optional.of(new IslandCoordinator.Streak(count,start,before,solved));
            } else {
                int count=r.varint(MAXIMUM_NODES);var reads=new TreeMap<Long,Double>();
                for(int i=0;i<count;i++){long port=r.i64();double value=r.f64();if(!Double.isFinite(value)||reads.put(port,value)!=null)throw r.invalid("port read "+port);}
                long wake=r.i64();if(wake<0)throw r.invalid("port wake "+wake);
                portReads=Optional.of(new IslandCoordinator.PortReads(reads,wake));
            }
        }
        r.end();
        if(row.online>epoch)throw new IllegalArgumentException("Island "+id+" at online tick "+row.online+" is ahead of the checkpoint's world epoch "+epoch);
        var clock=new IslandClock.Snapshot(row.online,row.committed,row.retry,row.cadence);
        long generation=IslandCoordinator.freshPayloadGeneration();
        if(row.base==AWAKE) {
            if(row.since!=0||row.start!=0||row.horizon!=0||signature!=null)throw new IllegalArgumentException("Awake island "+id+" carries a certificate");
            return new IslandEntry(dimension,packageId,compounds,wet,new IslandCoordinator.Snapshot(id,row.revision,graph,clock,result,status,fences,Optional.empty(),generation,streak,portReads));
        }
        if(row.base<0)throw new IllegalArgumentException("Island "+id+": invalid certificate base tick "+row.base);
        if(signature==null||result.isEmpty())throw new IllegalArgumentException("Certified island "+id+" lacks its certificate record");
        if(row.base>row.committed)throw new IllegalArgumentException("Certified island "+id+": base tick "+row.base+" is later than its committed tick "+row.committed);
        if(row.horizon<row.committed)throw new IllegalArgumentException("Certified island "+id+": horizon "+row.horizon+" is earlier than its committed tick "+row.committed);
        if(row.start<0||row.start>=row.base)throw new IllegalArgumentException("Certified island "+id+": interval ["+row.start+", "+row.base+"] is empty or negative");
        var persisted=new IslandCertificate.Saved(row.since,row.horizon,new IslandCertificate.Interval(row.start,row.base,certifiedFrom,result.orElseThrow()),signature,plan,dropped[0],flowDrift);
        // The island at its saved committed tick: its base inventory plus the replayed fraction, never a solve.
        // On the island's model, so a restored certificate replays its base's tags (WP2c).
        var rebuilt=IslandCertificate.rebuild(persisted,model);
        var certified=new IslandCoordinator.Certified(rebuilt.drift(),row.since,row.base,row.horizon,rebuilt.largestFlow(),Optional.of(persisted));
        return new IslandEntry(dimension,packageId,compounds,wet,new IslandCoordinator.Snapshot(id,row.revision,rebuilt.graphAt(row.committed),clock,result,status,fences,Optional.of(certified),generation,Optional.empty(),portReads));
    }
    /** Whether a certified island's state was materialised with a plan past its base (WP4r-2): its tags then moved since the facts' base. */
    private static boolean reacted(IslandEntry entry,IndexRow row) {
        return row.committed!=row.base&&entry.snapshot.certificate().flatMap(IslandCoordinator.Certified::saved).map(saved->!saved.plan().empty()).orElse(false);
    }
    private static PassiveNetwork related(Reader r,int flag,PassiveNetwork main,Topology topology,FluidThermodynamics model,int[] axis) {
        return switch(flag) {
            case 1->main;
            case 2->state(r,topology,model,axis);
            case 3->state(r,topology(r),model,axis);
            default->throw r.invalid("unknown graph reference "+flag);
        };
    }
    private static Topology topology(Reader r) {
        int nodes=r.varint(MAXIMUM_NODES);if(nodes==0)throw new IllegalArgumentException("Invalid saved graph size");
        var ids=new long[nodes];var elevations=new double[nodes];var kinds=new PassiveNetwork.NodeKind[nodes];var volumes=new double[nodes];var heights=new double[nodes];var opens=new boolean[nodes];var geometries=new com.wormzjl.icheme.science.fluid.network.VesselGeometry[nodes];
        var pools=new com.wormzjl.icheme.science.fluid.network.Pool[nodes];var towers=new com.wormzjl.icheme.science.fluid.network.CoolingTower[nodes];var blankets=new double[nodes];
        for(int n=0;n<nodes;n++) {
            ids[n]=r.i64();elevations[n]=r.f64();int kind=r.u8();if(kind>=NODE_KINDS.length)throw r.invalid("unknown node kind "+kind);
            kinds[n]=NODE_KINDS[kind];if(kinds[n]==PassiveNetwork.NodeKind.PORT)throw new IllegalArgumentException("Internal port cannot be persisted");volumes[n]=r.f64();heights[n]=r.f64();opens[n]=r.bool();geometries[n]=geometry(r);pools[n]=pool(r);towers[n]=tower(r);blankets[n]=r.f64();
        }
        int pipes=r.varint(MAXIMUM_PIPES);var pipeIds=new long[pipes];var first=new int[pipes];var second=new int[pipes];
        var sections=new ArrayList<List<PipeResistance.Geometry>>(pipes);var controls=new ArrayList<FlowControl>(pipes);
        var firstPorts=new PassiveNetwork.PhasePort[pipes];var secondPorts=new PassiveNetwork.PhasePort[pipes];
        var forbiddenDirections=new int[pipes];var actuatorAreas=new double[pipes];var heats=new com.wormzjl.icheme.science.fluid.network.HeatLaw[pipes];
        for(int p=0;p<pipes;p++) {
            pipeIds[p]=r.i64();first[p]=r.varint(nodes);second[p]=r.varint(nodes);int count=r.varint(MAXIMUM_SECTIONS);
            var list=new ArrayList<PipeResistance.Geometry>(count);for(int s=0;s<count;s++)list.add(new PipeResistance.Geometry(r.f64(),r.f64(),r.f64(),r.f64(),r.varint(1<<20)));
            sections.add(List.copyOf(list));
            controls.add(switch(r.u8()){case 0->new FlowControl.Passive();case 1->new FlowControl.Pump(r.f64(),r.f64(),r.bool());case 2->new FlowControl.PressureValve(r.f64());
                case 3->new FlowControl.Compressor(r.f64(),r.f64(),r.bool(),r.f64(),r.f64());case 5->machine(r);case 8->new FlowControl.Machine(new com.wormzjl.icheme.science.machine.VacuumPump(com.wormzjl.icheme.science.machine.VacuumPump.Type.valueOf(r.text()),r.f64(),r.f64()),r.f64(),r.bool(),r.f64(),r.f64());case 9->new FlowControl.Machine(new com.wormzjl.icheme.science.machine.PlungerPump(r.f64(),r.f64(),r.f64()),r.f64(),r.bool(),r.f64(),r.f64());case 7->new FlowControl.Ejector(new com.wormzjl.icheme.science.machine.SteamEjector(r.f64()),r.f64(),r.f64());case 6->new FlowControl.Turbine(new com.wormzjl.icheme.science.machine.SteamTurbine(r.f64(),r.f64()),r.f64());case 4->new FlowControl.ControlValve(FlowControl.ValveSource.valueOf(r.text()),r.f64(),r.f64(),r.f64(),r.bool()?new java.util.UUID(r.i64(),r.i64()):null,r.i64());default->throw new IllegalArgumentException("Unknown saved control");});
            firstPorts[p]=port(r);secondPorts[p]=port(r);forbiddenDirections[p]=r.varint(3);actuatorAreas[p]=r.f64();heats[p]=heat(r);
        }
        return new Topology(ids,elevations,kinds,volumes,heights,opens,geometries,pools,towers,blankets,pipeIds,first,second,sections,controls,firstPorts,secondPorts,forbiddenDirections,actuatorAreas,heats);
    }
    private static PassiveNetwork state(Reader r,Topology t,FluidThermodynamics model,int[] axis) {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>(t.ids.length);
        for(int n=0;n<t.ids.length;n++) {
            var moles=r.sparse(MAXIMUM_ARRAY);double energy=r.f64();var solids=solids(r,model);boolean rigid=r.bool();
            double temperature=r.f64(),pressure=r.f64();var vapor=r.sparse(MAXIMUM_ARRAY);var liquid=r.sparse(MAXIMUM_ARRAY);var aqueous=r.sparse(MAXIMUM_ARRAY);
            int flag=r.u8();if(flag>3)throw r.invalid("node flag "+flag);
            var tags=(flag&1)!=0?tags(r,model,axis,moles.length):null;
            var inventory=new PassiveNetwork.Inventory(t.volumes[n],moles,energy,solids,t.heights[n],t.opens[n],t.geometries[n],t.pools[n],t.towers[n],rigid).withBlanket(t.blankets[n]).withTags(tags).withPlaceholder((flag&2)!=0);
            var state=Arrays.stream(moles).sum()==0&&!solids.empty()?model.solidState(temperature,pressure,solids):model.state(temperature,pressure,vapor,liquid,aqueous).withSolids(solids);
            var node=new PassiveNetwork.Reservoir(t.ids[n],t.elevations[n],state,t.kinds[n],inventory);
            // An empty vessel's state is only the pressure outside its wall, which the engine computes again: a row saved
            // before an empty open vessel showed its surface's (C1 B) is restated here as the facts route restates it
            // ({@code FluidFacts}). Left at 101 325 Pa, a tank whose surface stands at 102 614.9 Pa was read as 102 Pa
            // below its drain line, reopened, and failed its first fill at eleven step sizes (batch 2026-11-23-drum-island-hold, T1).
            if(node.empty()&&state.pressure()!=node.inventory().ambient())
                node=new PassiveNetwork.Reservoir(node.id(),node.elevation(),com.wormzjl.icheme.science.fluid.network.NetworkReduction.ambient(model,node.inventory().ambient()),node.kind(),node.inventory());
            nodes.add(node);
        }
        var pipes=new ArrayList<PassiveNetwork.Pipe>(t.pipeIds.length);
        for(int p=0;p<t.pipeIds.length;p++) {
            int blocked=r.varint(3);InlineFilter filter=null;
            int flags=r.u8();if(flags>3)throw r.invalid("invalid connection flags "+flags);
            if((flags&1)!=0){double capacity=r.f64();var captured=solids(r,model);double energy=r.f64();boolean stopped=r.bool();filter=currentFilter(capacity,captured,energy,stopped,model);}
            double reaction=0;
            if((flags&2)!=0){reaction=r.f64();if(!Double.isFinite(reaction)||reaction==0)throw r.invalid("invalid reaction heat "+reaction);}
            pipes.add(new PassiveNetwork.Pipe(t.pipeIds[p],t.first[p],t.second[p],t.sections.get(p),t.controls.get(p),blocked,filter,t.firstPorts[p],t.secondPorts[p],t.forbiddenDirections[p]).withActuatorArea(t.actuatorAreas[p]).withHeat(t.heats[p]).withReactionHeat(reaction));
        }
        return new PassiveNetwork(nodes,pipes);
    }
    /** A saved filter under the current solid settings: capacity and clean resistance are the configured ones, and a
     * filter stopped at capacity stays stopped only if the capacity did not change (as in format 3). */
    static InlineFilter currentFilter(double capacity,SolidInventory captured,double energy,boolean stopped,FluidThermodynamics model) {
        var settings=model.solidSettings;return new InlineFilter(settings.filterCapacity(),settings.filterResistance(),captured,energy,stopped&&capacity==settings.filterCapacity());
    }
    private static SolidInventory solids(Reader r,FluidThermodynamics model) {
        int count=r.varint(SolidInventory.MAXIMUM_POPULATIONS);if(count==0)return SolidInventory.EMPTY;
        var populations=new ArrayList<SolidInventory.Population>(count);
        for(int i=0;i<count;i++) {
            var saved=new SolidMaterial(r.text(),r.text(),r.f64(),r.f64());
            populations.add(new SolidInventory.Population(record(saved,model),new ParticleSize(r.text()),r.f64()));
        }
        var solids=new SolidInventory(populations);
        if(solids.populations().size()!=count)throw r.invalid("solid populations not in canonical form");
        return solids;
    }
    /** The record a saved population's id names in the model's package ({@link FluidThermodynamics#solid}), whose
     * constants the saved ones must equal exactly: a population is read back as its record, crystal or custom solid. */
    static SolidMaterial record(SolidMaterial saved,FluidThermodynamics model) {
        SolidMaterial record;
        try{record=model.solid(saved.id());}
        catch(IllegalArgumentException unknown){throw new IllegalArgumentException(unknown.getMessage()+": the saved state names a solid this data does not have",unknown);}
        if(!saved.revision().equals(record.revision())||Double.compare(saved.density(),record.density())!=0||Double.compare(saved.heatCapacity(),record.heatCapacity())!=0)
            throw new IllegalArgumentException("Saved solid properties differ from the loaded data, so the saved state cannot be used: "+saved.id());
        return record;
    }
    private static List<FlowControl.Mode> modes(Reader r,int maximum) {
        int count=r.varint(maximum);var modes=new ArrayList<FlowControl.Mode>(count);
        for(int i=0;i<count;i++){int mode=r.u8();if(mode>=MODES.length)throw r.invalid("unknown mode "+mode);modes.add(MODES[mode]);}
        return modes;
    }
    private static PipeTransfer.Stream stream(Reader r,int count,FluidThermodynamics model) {
        if(!r.bool())return new PipeTransfer.Stream(0,new double[3][count],new double[3]);
        double mass=r.f64();var phases=new double[3][];for(int p=0;p<3;p++){phases[p]=r.sparse(MAXIMUM_ARRAY);if(phases[p].length!=count)throw r.invalid("pipe history phase of "+phases[p].length+" components, "+count+" expected");}
        var volumes=r.sparse(3);if(volumes.length!=3)throw r.invalid("pipe history needs three phase volumes");
        return new PipeTransfer.Stream(mass,phases,volumes,solids(r,model));
    }

    // ---------------- the core record ----------------

    /**
     * The property identity every unit of one package and compound list was written under (state format 40: the table is
     * keyed by both, batch 2026-11-04-refinery-compounds, V3): its thermodynamic revision and energy reference. A null list is
     * the package's whole list.
     */
    /** {@code timeFactor} is the time factor the units were solved under (batch 2026-11-11-minecraft-time-delta, {@code "TimeScale"},
     * written only when it is not 1, so a record without it is factor 1): a load on another factor reads the facts alone. */
    /** {@code wet} is the key's water choice ({@link PackageKey}; {@code "Dry"}, written only for a list without water, so a
     * record without it is the list with water). */
    record PackageRecord(String packageId,List<String> compounds,boolean wet,String propertyRevision,String energyRevision,List<String> energyComponents,int timeFactor) {
        PackageRecord(String packageId,List<String> compounds,String propertyRevision,String energyRevision,List<String> energyComponents){this(packageId,compounds,true,propertyRevision,energyRevision,energyComponents,1);}
        PackageRecord(String packageId,List<String> compounds,String propertyRevision,String energyRevision,List<String> energyComponents,int timeFactor){this(packageId,compounds,true,propertyRevision,energyRevision,energyComponents,timeFactor);}
        PackageRecord{compounds=PackageKey.list(compounds);wet=wet||compounds==null;}
        PackageKey key(){return new PackageKey(packageId,compounds,wet);}
        static PackageRecord of(PackageKey key,FluidThermodynamics model) {
            var reference=EnergyReference.sensible(model.components());
            return new PackageRecord(key.packageId(),key.compounds(),key.wet(),model.thermodynamicRevision(),reference.revision(),List.copyOf(reference.components()),model.time().factor());
        }
    }
    record CoreRecord(int stateFormat,int factsSchema,long epoch,Strings strings,List<PackageRecord> packages,long[] packs,long[] packBytes,long nextPack,long nextGeneration,
                      long topologyGeneration,UnitRef topology,List<IndexRow> islands) {}

    /** Builds and seals a core record. */
    static CompoundTag coreTag(CoreRecord core) {
        var tag=new CompoundTag();
        tag.putInt("Envelope",ENVELOPE);tag.putInt("StateFormat",VERSION);tag.putInt("FactsSchema",FluidFacts.SCHEMA);tag.putLong("Epoch",core.epoch);
        tag.put("Strings",core.strings.tag());
        var packages=new ListTag();
        for(var p:core.packages) {
            var entry=new CompoundTag();entry.putString("Package",p.packageId);entry.putString("PropertyRevision",p.propertyRevision);
            entry.putString("EnergyRevision",p.energyRevision);var components=new ListTag();for(var c:p.energyComponents)components.add(StringTag.valueOf(c));entry.put("EnergyComponents",components);
            if(p.compounds!=null){var compounds=new ListTag();for(var c:p.compounds)compounds.add(StringTag.valueOf(c));entry.put("Compounds",compounds);}
            if(p.timeFactor!=1)entry.putInt("TimeScale",p.timeFactor);
            if(!p.wet)entry.putBoolean("Dry",true);
            packages.add(entry);
        }
        tag.put("Packages",packages);
        tag.putLongArray("Packs",core.packs.clone());tag.putLongArray("PackBytes",core.packBytes.clone());tag.putLong("NextPack",core.nextPack);tag.putLong("NextGeneration",core.nextGeneration);
        if(core.topology!=null) {
            var topology=new CompoundTag();topology.putLong("Generation",core.topologyGeneration);topology.putLong("Pack",core.topology.pack);topology.putLong("Offset",core.topology.offset);
            topology.putInt("Length",core.topology.length);topology.putByteArray("SHA256",core.topology.sha256.clone());tag.put("Topology",topology);
        }
        int n=core.islands.size();
        long[] ids=new long[n],revisions=new long[n],generations=new long[n],online=new long[n],committed=new long[n],retry=new long[n],base=new long[n],since=new long[n],start=new long[n],horizon=new long[n],pack=new long[n],offset=new long[n];
        int[] cadence=new int[n],length=new int[n];byte[] digests=new byte[32*n];
        for(int i=0;i<n;i++) {
            var row=core.islands.get(i);ids[i]=row.id;revisions[i]=row.revision;generations[i]=row.generation;online[i]=row.online;committed[i]=row.committed;retry[i]=row.retry;cadence[i]=row.cadence;
            base[i]=row.base;since[i]=row.since;start[i]=row.start;horizon[i]=row.horizon;pack[i]=row.unit.pack;offset[i]=row.unit.offset;length[i]=row.unit.length;
            System.arraycopy(row.unit.sha256,0,digests,32*i,32);
        }
        var islands=new CompoundTag();
        islands.putLongArray("Id",ids);islands.putLongArray("Revision",revisions);islands.putLongArray("Generation",generations);
        islands.putLongArray("Online",online);islands.putLongArray("Committed",committed);islands.putLongArray("Retry",retry);islands.putIntArray("Cadence",cadence);
        islands.putLongArray("Base",base);islands.putLongArray("Since",since);islands.putLongArray("Start",start);islands.putLongArray("Horizon",horizon);
        islands.putLongArray("Pack",pack);islands.putLongArray("Offset",offset);islands.putIntArray("Length",length);islands.putByteArray("SHA256",digests);
        tag.put("Islands",islands);
        tag.putByteArray("SHA256",manifest(tag));
        return tag;
    }
    private static final List<String> LONG_COLUMNS=List.of("Id","Revision","Generation","Online","Committed","Retry","Base","Since","Start","Horizon","Pack","Offset");
    /**
     * Reads and validates a core record: the envelope, every field present and typed, the envelope digest, the string
     * and package tables, the pack list, and every index row's unit reference lying inside a listed pack. The units
     * themselves are read by {@link #island} and {@link #topology}. A core record without an envelope (state format 19 or
     * older), or with facts below the baseline schema, is {@link Unreadable}: refused whole; so is a later envelope or
     * facts schema, which a newer build wrote. Any state format reads: the store rebuilds what another format holds from
     * the facts.
     */
    static CoreRecord readCore(CompoundTag tag) {
        Objects.requireNonNull(tag);
        if(!tag.contains("Envelope",Tag.TAG_INT)) {
            if(tag.contains("FluidFormat",Tag.TAG_INT))throw new Unreadable("Fluid checkpoint format "+tag.getInt("FluidFormat")+" has no envelope: it was saved below the baseline,"
                    +" facts schema "+FluidFacts.SCHEMA+", and is refused whole (start a new world)");
            throw new IllegalArgumentException("Not a fluid checkpoint: no Envelope");
        }
        int envelope=tag.getInt("Envelope");
        if(envelope!=ENVELOPE)throw new Unreadable("Fluid checkpoint envelope "+envelope+" cannot be read: this build reads envelope "+ENVELOPE+", so a newer build wrote it");
        int stateFormat=requireInt(tag,"StateFormat","checkpoint"),factsSchema=requireInt(tag,"FactsSchema","checkpoint");
        if(stateFormat<20)throw new Unreadable("Fluid checkpoint state format "+stateFormat+" in an envelope: envelopes carry state formats from 20 on");
        if(!FluidFacts.readsSchema(factsSchema))throw new Unreadable("Fluid checkpoint "+schemaRefusal(factsSchema));
        long epoch=requireLong(tag,"Epoch","checkpoint");if(epoch<0)throw new IllegalArgumentException("Negative world epoch");
        if(!(tag.get("Strings") instanceof ListTag stringList)||!stringList.isEmpty()&&stringList.getElementType()!=Tag.TAG_STRING)throw new IllegalArgumentException("Missing or mistyped fluid checkpoint field Strings");
        if(!(tag.get("Packages") instanceof ListTag packageList)||!packageList.isEmpty()&&packageList.getElementType()!=Tag.TAG_COMPOUND)throw new IllegalArgumentException("Missing or mistyped fluid checkpoint field Packages");
        long[] packs=requireLongs(tag,"Packs","checkpoint"),packBytes=requireLongs(tag,"PackBytes","checkpoint");
        long nextPack=requireLong(tag,"NextPack","checkpoint"),nextGeneration=requireLong(tag,"NextGeneration","checkpoint");
        if(!(tag.get("Islands") instanceof CompoundTag islands))throw new IllegalArgumentException("Missing or mistyped fluid checkpoint field Islands");
        var columns=new HashMap<String,long[]>();for(var key:LONG_COLUMNS)columns.put(key,requireLongs(islands,key,"island"));
        int[] cadence=requireInts(islands,"Cadence","island"),length=requireInts(islands,"Length","island");byte[] digests=requireBytes(islands,"SHA256","island");
        int n=columns.get("Id").length;
        for(var column:columns.entrySet())if(column.getValue().length!=n)throw new IllegalArgumentException("Fluid island column "+column.getKey()+" holds "+column.getValue().length+" entries, "+n+" expected");
        if(cadence.length!=n||length.length!=n||digests.length!=32*n)throw new IllegalArgumentException("Fluid island columns disagree in length");
        CompoundTag topologyTag=null;
        if(tag.contains("Topology")){if(!(tag.get("Topology") instanceof CompoundTag t))throw new IllegalArgumentException("Missing or mistyped fluid checkpoint field Topology");topologyTag=t;}
        if(topologyTag!=null)for(var key:List.of("Generation","Pack","Offset"))requireLong(topologyTag,key,"topology");
        if(topologyTag!=null){requireInt(topologyTag,"Length","topology");requireBytes(topologyTag,"SHA256","topology");}
        if(!MessageDigest.isEqual(manifest(tag),requireBytes(tag,"SHA256","checkpoint")))throw new IllegalArgumentException("Fluid checkpoint checksum mismatch");
        var strings=Strings.read(stringList);
        var packages=new ArrayList<PackageRecord>();var keys=new HashSet<PackageKey>();
        for(int i=0;i<packageList.size();i++) {
            var p=packageList.getCompound(i);
            if(!(p.get("EnergyComponents") instanceof ListTag components)||!components.isEmpty()&&components.getElementType()!=Tag.TAG_STRING)throw new IllegalArgumentException("Missing or mistyped fluid package field EnergyComponents");
            List<String> compounds=null;
            if(p.contains("Compounds")){if(!(p.get("Compounds") instanceof ListTag list)||!list.isEmpty()&&list.getElementType()!=Tag.TAG_STRING)throw new IllegalArgumentException("Mistyped fluid package field Compounds");compounds=list.stream().map(Tag::getAsString).toList();}
            int time=p.contains("TimeScale")?requireInt(p,"TimeScale","package"):1;
            if(time<com.wormzjl.icheme.science.fluid.SimulationTime.MINIMUM_FACTOR||time>com.wormzjl.icheme.science.fluid.SimulationTime.MAXIMUM_FACTOR)throw new IllegalArgumentException("Invalid fluid package time factor "+time);
            if(p.contains("Dry")&&(!p.contains("Dry",Tag.TAG_BYTE)||!p.getBoolean("Dry")||compounds==null))throw new IllegalArgumentException("Mistyped fluid package field Dry");
            var record=new PackageRecord(requireString(p,"Package","package"),compounds,!p.contains("Dry"),requireString(p,"PropertyRevision","package"),requireString(p,"EnergyRevision","package"),
                    components.stream().map(Tag::getAsString).toList(),time);
            if(!keys.add(record.key()))throw new IllegalArgumentException("Duplicate saved package "+record.packageId+(compounds==null?"":" on "+compounds)+(record.wet?"":" without water"));
            packages.add(record);
        }
        if(packs.length!=packBytes.length)throw new IllegalArgumentException("Fluid pack list and pack sizes disagree");
        var sizes=new HashMap<Long,Long>();long previous=0;
        for(int i=0;i<packs.length;i++) {
            if(packs[i]<=previous)throw new IllegalArgumentException("Fluid pack list is not strictly increasing and positive");previous=packs[i];
            if(packBytes[i]<FluidCheckpointStore.PACK_HEADER)throw new IllegalArgumentException("Fluid pack "+packs[i]+" is shorter than its header");
            sizes.put(packs[i],packBytes[i]);
        }
        if(nextPack<=previous)throw new IllegalArgumentException("Fluid checkpoint's next pack "+nextPack+" is not after its last pack "+previous);
        var generations=new HashSet<Long>();var rows=new ArrayList<IndexRow>(n);
        UnitRef topology=null;long topologyGeneration=0;
        if(topologyTag!=null) {
            topologyGeneration=topologyTag.getLong("Generation");
            topology=unit(sizes,topologyTag.getLong("Pack"),topologyTag.getLong("Offset"),topologyTag.getInt("Length"),topologyTag.getByteArray("SHA256"),"the topology");
            generation(generations,topologyGeneration,nextGeneration,"the topology");
        }
        var ids=columns.get("Id");var digest=new byte[32];
        for(int i=0;i<n;i++) {
            System.arraycopy(digests,32*i,digest,0,32);
            var row=new IndexRow(ids[i],columns.get("Revision")[i],columns.get("Generation")[i],columns.get("Online")[i],columns.get("Committed")[i],columns.get("Retry")[i],cadence[i],
                    columns.get("Base")[i],columns.get("Since")[i],columns.get("Start")[i],columns.get("Horizon")[i],
                    unit(sizes,columns.get("Pack")[i],columns.get("Offset")[i],length[i],digest.clone(),"island "+ids[i]));
            if(row.id<=0||row.revision<0)throw new IllegalArgumentException("Invalid island identity "+row.id+" revision "+row.revision);
            generation(generations,row.generation,nextGeneration,"island "+row.id);
            rows.add(row);
        }
        return new CoreRecord(stateFormat,factsSchema,epoch,strings,packages,packs,packBytes,nextPack,nextGeneration,topologyGeneration,topology,rows);
    }
    private static UnitRef unit(Map<Long,Long> sizes,long pack,long offset,int length,byte[] sha256,String what) {
        Long size=sizes.get(pack);
        if(size==null)throw new IllegalArgumentException("The unit of "+what+" lies in pack "+pack+", which the checkpoint does not list");
        if(sha256.length!=32||length<UNIT_HEADER||offset<FluidCheckpointStore.PACK_HEADER||offset>size-length)
            throw new IllegalArgumentException("The unit of "+what+" at ["+offset+", +"+length+") does not lie inside pack "+pack+" of "+size+" bytes");
        return new UnitRef(pack,offset,length,sha256);
    }
    private static void generation(Set<Long> seen,long generation,long next,String what) {
        if(generation<1||generation>=next||!seen.add(generation))throw new IllegalArgumentException("Invalid or duplicate unit generation "+generation+" of "+what+" (next "+next+")");
    }
    /** The world epoch of a core record that {@link #readCore} accepted. */
    public static long epoch(CompoundTag tag){return requireLong(tag,"Epoch","checkpoint");}

    // ---------------- integrity ----------------

    /** The envelope digest: every field of the core record in a fixed order, every text with its length. */
    static byte[] manifest(CompoundTag tag) {
        var d=new Digest();d.text("icheme-fluid-checkpoint-envelope-1");
        d.number(requireInt(tag,"Envelope","checkpoint"));d.number(requireInt(tag,"StateFormat","checkpoint"));d.number(requireInt(tag,"FactsSchema","checkpoint"));d.number(requireLong(tag,"Epoch","checkpoint"));
        var strings=(ListTag)tag.get("Strings");d.number(strings.size());for(int i=0;i<strings.size();i++)d.text(strings.getString(i));
        var packages=(ListTag)tag.get("Packages");d.number(packages.size());
        for(int i=0;i<packages.size();i++) {
            var p=packages.getCompound(i);
            d.text(requireString(p,"Package","package"));d.text(requireString(p,"PropertyRevision","package"));d.text(requireString(p,"EnergyRevision","package"));
            if(!(p.get("EnergyComponents") instanceof ListTag components))throw new IllegalArgumentException("Missing or mistyped fluid package field EnergyComponents");
            d.number(components.size());for(int c=0;c<components.size();c++)d.text(components.getString(c));
            if(p.get("Compounds") instanceof ListTag compounds){d.text("compounds");d.number(compounds.size());for(int c=0;c<compounds.size();c++)d.text(compounds.getString(c));}
            else if(p.contains("Compounds"))throw new IllegalArgumentException("Mistyped fluid package field Compounds");
            if(p.contains("TimeScale")){d.text("time");d.number(requireInt(p,"TimeScale","package"));}
            if(p.contains("Dry"))d.text("dry");
        }
        d.longs(requireLongs(tag,"Packs","checkpoint"));d.longs(requireLongs(tag,"PackBytes","checkpoint"));d.number(requireLong(tag,"NextPack","checkpoint"));d.number(requireLong(tag,"NextGeneration","checkpoint"));
        if(tag.get("Topology") instanceof CompoundTag topology) {
            d.text("topology");for(var key:List.of("Generation","Pack","Offset"))d.number(requireLong(topology,key,"topology"));d.number(requireInt(topology,"Length","topology"));d.bytes(requireBytes(topology,"SHA256","topology"));
        } else if(tag.contains("Topology"))throw new IllegalArgumentException("Missing or mistyped fluid checkpoint field Topology");
        else d.text("no topology");
        var islands=(CompoundTag)tag.get("Islands");
        for(var key:LONG_COLUMNS){d.text(key);d.longs(requireLongs(islands,key,"island"));}
        d.text("Cadence");d.ints(requireInts(islands,"Cadence","island"));d.text("Length");d.ints(requireInts(islands,"Length","island"));
        d.text("SHA256");d.bytes(requireBytes(islands,"SHA256","island"));
        return d.digest();
    }
    private static final class Digest {
        private final MessageDigest sha;private final ByteBuffer buffer=ByteBuffer.allocate(8);
        Digest(){try{sha=MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}}
        void number(long value){buffer.clear();buffer.putLong(value);sha.update(buffer.array(),0,8);}
        void bytes(byte[] value){number(value.length);sha.update(value);}
        void text(String value){bytes(value.getBytes(StandardCharsets.UTF_8));}
        void longs(long[] values){number(values.length);var b=ByteBuffer.allocate(8*values.length);b.asLongBuffer().put(values);sha.update(b.array());}
        void ints(int[] values){number(values.length);var b=ByteBuffer.allocate(4*values.length);b.asIntBuffer().put(values);sha.update(b.array());}
        byte[] digest(){return sha.digest();}
    }
    static byte[] sha256(byte[] bytes){return sha256(bytes,0,bytes.length);}
    static byte[] sha256(byte[] bytes,int offset,int length) {
        try{var sha=MessageDigest.getInstance("SHA-256");sha.update(bytes,offset,length);return sha.digest();}catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    private static long requireLong(CompoundTag tag,String key,String where){if(!tag.contains(key,Tag.TAG_LONG))throw new IllegalArgumentException("Missing or mistyped fluid "+where+" field "+key);return tag.getLong(key);}
    private static int requireInt(CompoundTag tag,String key,String where){if(!tag.contains(key,Tag.TAG_INT))throw new IllegalArgumentException("Missing or mistyped fluid "+where+" field "+key);return tag.getInt(key);}
    private static String requireString(CompoundTag tag,String key,String where){if(!tag.contains(key,Tag.TAG_STRING))throw new IllegalArgumentException("Missing or mistyped fluid "+where+" field "+key);return tag.getString(key);}
    private static byte[] requireBytes(CompoundTag tag,String key,String where) {
        if(!(tag.get(key) instanceof ByteArrayTag bytes))throw new IllegalArgumentException("Missing or mistyped fluid "+where+" field "+key);return bytes.getAsByteArray();
    }
    private static long[] requireLongs(CompoundTag tag,String key,String where) {
        if(!(tag.get(key) instanceof LongArrayTag values))throw new IllegalArgumentException("Missing or mistyped fluid "+where+" field "+key);return values.getAsLongArray();
    }
    private static int[] requireInts(CompoundTag tag,String key,String where) {
        if(!(tag.get(key) instanceof IntArrayTag values))throw new IllegalArgumentException("Missing or mistyped fluid "+where+" field "+key);return values.getAsIntArray();
    }

    /** A checkpoint whose envelope or facts this build cannot read: the world is refused and its files stay as they are. */
    static final class Unreadable extends IllegalArgumentException {
        private static final long serialVersionUID=1L;
        Unreadable(String message){super(message);}
        Unreadable(String message,Throwable cause){super(message,cause);}
    }

    // ---------------- in-memory checkpoints, for tests and tools (edits: test CheckpointImages) ----------------

    /** A checkpoint as its core record and its packs, held in memory: what a world's storage holds, without files. */
    public record Image(CompoundTag core,Map<Long,byte[]> packs) {
        public Image {Objects.requireNonNull(core);packs=Map.copyOf(packs);}
    }
    /** A self-contained checkpoint of {@code checkpoint} alone, at the epoch of its most advanced island. */
    public static Image encode(Checkpoint checkpoint,Function<PackageKey,FluidThermodynamics> models) {
        return encode(checkpoint,checkpoint.islands.stream().mapToLong(i->i.snapshot.clock().onlineTick()).max().orElse(0),models);
    }
    public static Image encode(Checkpoint checkpoint,long epoch,Function<PackageKey,FluidThermodynamics> models) {
        var store=FluidCheckpointStore.memory();store.commit(store.prepare(checkpoint,Optional.empty(),epoch,models));return store.image();
    }
    /** Reads an in-memory checkpoint with every validation a world load makes. */
    public static Checkpoint decode(Image image,Function<PackageKey,FluidThermodynamics> models) {
        return FluidCheckpointStore.memory(image).load(image.core(),models).checkpoint();
    }
    // ---------------- unit binary primitives ----------------

    /**
     * The binary primitives of a checkpoint storage unit (format 4 onwards): big-endian fixed-width integers and doubles, unsigned
     * LEB128 variable-length integers, UTF-8 texts with their byte length, and sparse double arrays - a bit mask of the
     * entries whose raw bits are not zero, then those entries' raw bits. Every double is written and read with its exact
     * bits and must be finite, as every number of format 3 had to be; a sparse array never stores an entry whose raw bits
     * are zero, so one value has one encoding and a unit re-encodes to the same bytes. The reader refuses a truncated unit,
     * an overlong or out-of-range integer, malformed UTF-8, a non-canonical sparse entry and trailing bytes.
     */
    static final class Writer {
        private byte[] buffer=new byte[4096];private int size;
        int size(){return size;}
        byte[] toByteArray(){return Arrays.copyOf(buffer,size);}
        /** Whether the bytes written in [from, to) equal those in [otherFrom, otherTo). */
        boolean sameBytes(int from,int to,int otherFrom,int otherTo){return Arrays.equals(buffer,from,to,buffer,otherFrom,otherTo);}
        /** Copies bytes [from, to) of {@code other}'s buffer here. */
        void append(Writer other,int from,int to){ensure(to-from);System.arraycopy(other.buffer,from,buffer,size,to-from);size+=to-from;}
        void truncate(int length){if(length<0||length>size)throw new IllegalArgumentException();size=length;}
        private void ensure(int more){if(size+more>buffer.length)buffer=Arrays.copyOf(buffer,Math.max(buffer.length*2,size+more));}
        void u8(int value){ensure(1);buffer[size++]=(byte)value;}
        void bool(boolean value){u8(value?1:0);}
        void i32(int value){ensure(4);buffer[size++]=(byte)(value>>>24);buffer[size++]=(byte)(value>>>16);buffer[size++]=(byte)(value>>>8);buffer[size++]=(byte)value;}
        void i64(long value){ensure(8);for(int shift=56;shift>=0;shift-=8)buffer[size++]=(byte)(value>>>shift);}
        /** A finite double with its exact bits. */
        void f64(double value){if(!Double.isFinite(value))throw new IllegalArgumentException("Nonfinite checkpoint number");i64(Double.doubleToRawLongBits(value));}
        void varint(int value){if(value<0)throw new IllegalArgumentException("Negative checkpoint count");varlong(value);}
        void varlong(long value) {
            if(value<0)throw new IllegalArgumentException("Negative checkpoint count");
            ensure(10);while((value&~0x7FL)!=0){buffer[size++]=(byte)((value&0x7F)|0x80);value>>>=7;}buffer[size++]=(byte)value;
        }
        void text(String value){var bytes=value.getBytes(StandardCharsets.UTF_8);varint(bytes.length);raw(bytes);}
        void raw(byte[] bytes){ensure(bytes.length);System.arraycopy(bytes,0,buffer,size,bytes.length);size+=bytes.length;}
        /** A double array: its length, a mask of the entries whose raw bits are not zero, then those entries. */
        void sparse(double[] values) {
            varint(values.length);int mask=size;int maskBytes=(values.length+7)/8;ensure(maskBytes);Arrays.fill(buffer,size,size+maskBytes,(byte)0);size+=maskBytes;
            for(int i=0;i<values.length;i++) {
                long bits=Double.doubleToRawLongBits(values[i]);if(bits==0)continue;
                if(!Double.isFinite(values[i]))throw new IllegalArgumentException("Nonfinite checkpoint number");
                buffer[mask+i/8]|=(byte)(1<<(i%8));i64(bits);
            }
        }
    }

    static final class Reader {
        private final byte[] data;private final int end;private int position;private final String what;
        Reader(byte[] data,int offset,int length,String what) {
            if(offset<0||length<0||offset+length>data.length)throw new IllegalArgumentException("Invalid saved "+what+": out of bounds");
            this.data=data;this.position=offset;this.end=offset+length;this.what=what;
        }
        IllegalArgumentException invalid(String reason){return new IllegalArgumentException("Invalid saved "+what+": "+reason);}
        private void need(int bytes){if(end-position<bytes)throw invalid("truncated");}
        int u8(){need(1);return data[position++]&0xFF;}
        boolean bool(){int value=u8();if(value>1)throw invalid("invalid flag "+value);return value==1;}
        int i32(){need(4);int value=ByteBuffer.wrap(data,position,4).getInt();position+=4;return value;}
        long i64(){need(8);long value=ByteBuffer.wrap(data,position,8).getLong();position+=8;return value;}
        double f64(){double value=Double.longBitsToDouble(i64());if(!Double.isFinite(value))throw invalid("nonfinite checkpoint number");return value;}
        long varlong() {
            long value=0;
            for(int shift=0;;shift+=7) {
                int b=u8();if(shift==63&&(b&0x7E)!=0)throw invalid("integer overflow");
                value|=(long)(b&0x7F)<<shift;
                if((b&0x80)==0){if(b==0&&shift>0)throw invalid("overlong integer");return value;}
                if(shift>=63)throw invalid("integer overflow");
            }
        }
        /** A count at most {@code maximum}. */
        int varint(int maximum){long value=varlong();if(value>maximum)throw invalid("count "+value+" exceeds "+maximum);return (int)value;}
        String text() {
            int length=varint(MAXIMUM_TEXT);need(length);
            try{var text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data,position,length)).toString();position+=length;return text;}
            catch(CharacterCodingException malformed){throw invalid("malformed text");}
        }
        byte[] raw(int length){need(length);var bytes=Arrays.copyOfRange(data,position,position+length);position+=length;return bytes;}
        int position(){return position;}
        /** Passes over {@code length} bytes, which must lie inside the unit. */
        void skip(int length){need(length);position+=length;}
        double[] sparse(int maximumLength) {
            int length=varint(maximumLength);int maskBytes=(length+7)/8;need(maskBytes);int mask=position;position+=maskBytes;
            if(length%8!=0&&(data[mask+maskBytes-1]&0xFF)>>>(length%8)!=0)throw invalid("mask bits beyond the array");
            var values=new double[length];
            for(int i=0;i<length;i++) {
                if((data[mask+i/8]&(1<<(i%8)))==0)continue;
                long bits=i64();if(bits==0)throw invalid("zero entry stored in a sparse array");
                values[i]=Double.longBitsToDouble(bits);if(!Double.isFinite(values[i]))throw invalid("nonfinite checkpoint number");
            }
            return values;
        }
        /** Refuses anything left after the last field. */
        void end(){if(position!=end)throw invalid((end-position)+" trailing bytes");}
        /** Whether everything was read: an appended field a save written before it lacks. */
        boolean atEnd(){return position==end;}
    }
}
