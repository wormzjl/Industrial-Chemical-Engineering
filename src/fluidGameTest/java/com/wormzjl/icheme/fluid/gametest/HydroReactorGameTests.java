package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.ReactorOperation;
import com.wormzjl.icheme.runtime.control.ValveSignal;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ReactorLayout;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.reactor.BedCycle;
import com.wormzjl.icheme.science.reactor.BedLife;
import com.wormzjl.icheme.science.reactor.BedSolve;
import com.wormzjl.icheme.science.reactor.BedStream;
import com.wormzjl.icheme.science.reactor.BedTable;
import com.wormzjl.icheme.science.reactor.EngineBedThermo;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.testworld.HydroCatalysts;
import com.wormzjl.icheme.testworld.HydroCrackerUnit;
import com.wormzjl.icheme.testworld.HydroResidueUnit;
import com.wormzjl.icheme.testworld.HydroUnit;
import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.world.item.CatalystItem;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The reaction test world's reactors in the game at full size and rate, each alone (batch
 * 2026-12-23-test-world-hydroprocessing, P3): placed with its design, loaded with catalyst items before a supply opens, its oil and
 * hydrogen metered from generators of the settled sheet's own streams, its effluent to a void, all at the unit's bores. After its
 * table applies it must read what the sheet reads, with the game's time factor.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class HydroReactorGameTests {
    /** The rounds a column's bottoms take to their rest: the resins, of which a bed turns the least, go round some 70 % at a time. */
    private static final int ROUNDS = 25;
    /**
     * Online ticks a wait may take before the test fails and cleans up; the cycles in a row the steady reactor reads the sheet's rises, with no table on its way.
     * The test server ticks as fast as it can and a table is solved on a worker, so a table can take some thousand ticks here, and the reactor runs on the one before it.
     */
    private static final int PATIENCE = 20000, CYCLES = 30;

    private HydroReactorGameTests() {}

    /** A supply at a nozzle: the sheet's stream there, the bore of its line, m, and whether a valve meters it (the quench's port takes its set by itself). */
    record Supply(FlowStream stream, double bore, boolean metered) {}

    /**
     * A reactor and what is piped to it, and what the sheet reads of it.
     *
     * @param design     its design, 0 kg of catalyst a zone
     * @param states     each zone's catalyst as loaded
     * @param rises      each zone's rise on the sheet, K
     * @param removed    the share of the sulfur the sheet's bed removes
     * @param sulfurIn   the feed's sulfur, kg/kg
     * @param limit      the most its oil may leave with, kg/kg
     */
    record Bench(String name, ReactorDesign design, List<CatalystState> states, Map<Role, Supply> supplies, double effluentBore, double voidPressure, double[] rises, double removed,
                 double sulfurIn, double limit) {
        /** The bore of each nozzle's line, m. */
        Map<Role, Double> bores() {
            var out = new EnumMap<Role, Double>(Role.class);
            supplies.forEach((role, supply) -> out.put(role, supply.bore()));
            out.put(Role.EFFLUENT, effluentBore);
            return out;
        }

        /** The nozzles a valve meters. */
        List<Role> metered() {
            return supplies.keySet().stream().filter(role -> supplies.get(role).metered()).toList();
        }
    }

    /**
     * Reactor {@code name} on the stored run of its unit's sheet, on fresh catalyst.
     *
     * @param lines  the sheet's feed, hydrogen, quench and effluent
     * @param limit  the most sulfur its oil may leave with, kg/kg
     * @param before the reactor whose oil joins this one's in the column it is fed from, null where it takes the unit's own feed: a stored sheet keeps no contents, so each cut carries what
     *               that reactor's bed leaves on it
     */
    private static Bench bench(String name, ReactorDesign design, byte[] simulatorCase, HydroUnit.Sized sized, List<String> lines, double limit, Bench before) throws Exception {
        var catalog = MaterialRuntime.current();
        var model = FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog));
        var body = SheetBody.unpack(simulatorCase);
        var run = SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), model).run();
        var read = run.reports().get(name).readings();
        var charge = run.streams().get(lines.get(0));
        charge = charge.withTags(model.tagModel().defaults(charge.amounts()));
        var supplies = new EnumMap<Role, Supply>(Role.class);
        supplies.put(Role.FEED, new Supply(charge, sized.bore(lines.get(0)), true));
        // The cuts a recycle's gas carries came through the reactors: they carry nothing, not a raw oil's sulfur.
        var none = TagSet.of(new double[model.tagModel().tagCount()][charge.amounts().length], charge.amounts().length, null);
        supplies.put(Role.HYDROGEN, new Supply(run.streams().get(lines.get(1)).withTags(none), sized.bore(lines.get(1)), true));
        supplies.put(Role.QUENCH, new Supply(run.streams().get(lines.get(2)).withTags(none), sized.bore(lines.get(2)), false));
        var rises = new double[design.zones().size()];
        for (int z = 0; z < rises.length; z++) rises[z] = read.get(TrickleBedUnit.zone(z, TrickleBedUnit.RISE));
        var states = java.util.Collections.nCopies(rises.length, HydroCatalysts.LOADED);
        if (before != null) {
            // The column's bottoms are the two beds' oils together, each compound with what it holds on both.
            var fed = left(before.design(), before.states(), before.supplies(), catalog, model);
            var both = fed;
            for (int round = 0; round < ROUNDS; round++) {
                if (round > 0) both = fed.plus(left(design, states, supplies, catalog, model));
                charge = charge.withTags(carried(charge, both));
                supplies.put(Role.FEED, new Supply(charge, sized.bore(lines.get(0)), true));
            }
        }
        return new Bench(name, design, states, supplies, sized.bore(lines.get(3)), design.sets().outletPascal() - 1e5, rises,
                read.get(TrickleBedUnit.SULFUR_REMOVED), charge.tags().total(model.tagModel().indexOf("sulfur")) / charge.mass(), limit);
    }

    /** What {@code oil}'s compounds carry where each holds what it holds in {@code made}. */
    private static TagSet carried(FlowStream oil, BedStream made) {
        var moles = oil.amounts();
        var kg = new double[made.tags().length][moles.length];
        for (int g = 0; g < kg.length; g++) for (int c = 0; c < moles.length; c++) if (made.moles()[c] > 0) kg[g][c] = made.tags()[g][c] / made.moles()[c] * moles[c];
        return TagSet.of(kg, moles.length, null);
    }

    /** What a reactor of {@code empty}'s design leaves of its supplies on {@code states}. */
    private static BedStream left(ReactorDesign empty, List<CatalystState> states, Map<Role, Supply> supplies, MaterialCatalog catalog, FluidThermodynamics model) {
        var design = TrickleBedUnit.filled(empty, catalog.catalysts());
        var thermo = new EngineBedThermo(model);
        var axis = thermo.axis(model.tagModel().tags());
        var quench = bed(supplies.get(Role.QUENCH).stream());
        double held = quench.mass(axis.molarMass()), set = 0;
        var takes = new java.util.ArrayList<BedStream>();
        for (double q : design.sets().quenchKilogramsPerSecond()) {
            takes.add(quench.times(q / held));
            set += q;
        }
        BedStream feed = bed(supplies.get(Role.FEED).stream()), hydrogen = bed(supplies.get(Role.HYDROGEN).stream());
        var solved = (BedSolve.Solved) BedSolve.solve(new BedSolve.Inputs(design, BedSolve.Catalysts.of(design, catalog.catalysts()), catalog.bedReactions(), axis,
                BedSolve.Cuts.of(catalog, catalog.presets().network().packageId(), axis), states, feed, hydrogen, takes, BedLife.AGE_STEP_HOURS), thermo, () -> {});
        return BedCycle.step(solved.table(), new BedCycle.Taken(feed, hydrogen, quench.times(set / held), 1), Double.POSITIVE_INFINITY, design).effluent();
    }

    private static BedStream bed(FlowStream s) {
        return new BedStream(s.amounts(), s.tags().kg(), s.state() == null ? s.enthalpy() : s.state().fluidEnthalpy());
    }

    @GameTest(template = "empty", timeoutTicks = 60000, batch = "hydro-reactor")
    public static void theDieselReactorMakesItsProduct(GameTestHelper helper) throws Exception {
        proven(helper, bench(HydroUnit.REACTOR, HydroUnit.reactor(), HydroUnit.simulatorCase(), HydroUnit.SIZED,
                List.of(HydroUnit.CHARGE, HydroUnit.HYDROGEN, HydroUnit.QUENCH, HydroUnit.EFFLUENT), 10e-6, null));
    }

    @GameTest(template = "empty", timeoutTicks = 60000, batch = "hydro-reactor-residue")
    public static void theResidueReactorMakesItsProduct(GameTestHelper helper) throws Exception {
        proven(helper, bench(HydroResidueUnit.REACTOR, HydroResidueUnit.reactor(), HydroResidueUnit.simulatorCase(), HydroResidueUnit.SIZED,
                List.of(HydroResidueUnit.CHARGE, HydroResidueUnit.HYDROGEN, HydroResidueUnit.QUENCH, HydroResidueUnit.BETWEEN), 19000e-6, null));
    }

    private static Bench treater() throws Exception {
        return bench(HydroCrackerUnit.TREATER, HydroCrackerUnit.treater(), HydroCrackerUnit.simulatorCase(), HydroCrackerUnit.SIZED,
                List.of(HydroCrackerUnit.CHARGE, HydroCrackerUnit.TREATER_HYDROGEN, HydroCrackerUnit.TREATER_QUENCH, HydroCrackerUnit.TREATED), 50e-6, null);
    }

    @GameTest(template = "empty", timeoutTicks = 60000, batch = "hydro-reactor-treater")
    public static void theCrackersTreaterMakesItsProduct(GameTestHelper helper) throws Exception {
        proven(helper, treater());
    }

    @GameTest(template = "empty", timeoutTicks = 60000, batch = "hydro-reactor-cracker")
    public static void theCrackerMakesItsProduct(GameTestHelper helper) throws Exception {
        proven(helper, bench(HydroCrackerUnit.CRACKER, HydroCrackerUnit.cracker(), HydroCrackerUnit.simulatorCase(), HydroCrackerUnit.SIZED,
                List.of(HydroCrackerUnit.RECYCLE_CHARGE, HydroCrackerUnit.CRACKER_HYDROGEN, HydroCrackerUnit.CRACKER_QUENCH, HydroCrackerUnit.CRACKED), 50e-6, treater()));
    }

    /** A nozzle's line: its pipes from the nozzle, its end, the way out of the nozzle. */
    record Line(List<BlockPos> pipes, BlockPos end, Direction out) {
        BlockPos valve() {
            return pipes.get(1);
        }
    }

    /** A unit in the world with a line of its bore at each of its nozzles, and the waits that watch it. */
    static final class Rig {
        final GameTestHelper helper;
        final PlantBuilder plant;
        final FluidWorldAuthority world;
        final Map<Role, Double> bores;
        final Map<Role, Line> lines = new EnumMap<>(Role.class);
        Vessel vessel;
        long id;
        String failure;
        private long since = -1;

        Rig(GameTestHelper helper, Map<Role, Double> bores) {
            this.helper = helper;
            this.bores = bores;
            plant = AssemblyGameTests.plant(helper, helper.absolutePos(new BlockPos(16, 4, 16)), new BlockPos(-14, -3, -14), new BlockPos(24, 40, 24));
            world = plant.world;
        }

        /** One wait: true from {@code ready}; past the patience the test fails, and its cleanup still runs. */
        void until(BooleanSupplier ready, Supplier<String> what) {
            if (failure != null) return;
            long now = helper.getLevel().getGameTime();
            if (since < 0) since = now;
            boolean done;
            try {
                done = ready.getAsBoolean();
            } catch (RuntimeException e) {
                failure = e.toString();
                return;
            }
            if (done) {
                since = -1;
                return;
            }
            if (now - since > PATIENCE) {
                failure = "still waiting for " + what.get();
                return;
            }
            helper.fail("Waiting for " + what.get());
        }

        void step(Runnable work) {
            if (failure != null) return;
            try {
                work.run();
            } catch (RuntimeException e) {
                failure = e.toString();
                IChemE.LOGGER.error("hydro reactor step failed", e);
            }
        }

        void line(Role role, net.minecraft.world.level.block.state.BlockState end) {
            var front = PlantBuilder.front(vessel, role);
            var at = KettleSteamGameTests.line(plant, vessel, role, end);
            var way = Arrays.stream(Direction.values()).filter(d -> front.relative(d, 3).equals(at)).findFirst().orElseThrow();
            lines.put(role, new Line(List.of(front, front.relative(way), front.relative(way, 2)), at, way));
        }

        /** Every line at its bore, and a valve on each of {@code metered}. */
        void size(List<Role> metered) {
            lines.forEach((role, line) -> {
                int pipes = world.resizeLine(device(line.pipes().getFirst()), bores.get(role),
                        d -> EquipmentShellBlockEntity.largestBoreBeside(plant.level, new BlockPos(d.position().x(), d.position().y(), d.position().z()), 0x3F));
                if (pipes < 0) throw new IllegalStateException(role + "'s line does not take " + bores.get(role) + " m: " + pipes);
                if (metered.contains(role)) plant.install(line.valve(), line.out().getOpposite());
            });
        }

        /** Whether the valve of each of {@code metered} is in the engine. */
        boolean valves(List<Role> metered) {
            return metered.stream().allMatch(role -> world.committedDevice(device(lines.get(role).valve())).map(d -> d.control() instanceof FlowControl.ControlValve).orElse(false));
        }

        /** {@code role}'s valve on a flow of {@code mass} kg/s, read by a flowmeter on the valve. */
        void meter(Role role, double mass) {
            long valve = device(lines.get(role).valve());
            world.instruments().legacyInstalled(valve, Instrument.Type.PRESSURE_VALVE);
            if (plant.level.getBlockEntity(lines.get(role).valve()) instanceof FluidDeviceBlockEntity pipe) pipe.refreshGeometry(pipe.bore(), true);
            var meter = world.instruments().installLocalFlowmeter(valve);
            var r = world.registrations().get(valve);
            var law = (FlowControl.ControlValve) r.device().control();
            world.edit(valve, r.revision(), r.device().withControl(ValveSignal.select(law, meter, Sensor.Kind.FLOW, FlowControl.ValveSource.MASS_FLOW, law.targetPressure(), mass, law.volumeTarget())), r.spec());
        }

        /** Throws where a pipe is not at its line's bore, or a line's end holds its island. */
        void sound() {
            lines.forEach((role, line) -> {
                for (var at : line.pipes()) {
                    double bore = world.registrations().get(device(at)).device().geometry().diameter();
                    if (bore != bores.get(role)) throw new IllegalStateException("A pipe of " + role + "'s line is " + bore + " m, not " + bores.get(role));
                }
                var status = world.view(device(line.end())).status();
                if (status != null && status.startsWith("HELD")) throw new IllegalStateException(role + "'s line holds: " + status);
            });
        }

        long device(BlockPos at) {
            return KettleSteamGameTests.id(plant, at);
        }

        /** The boundary at {@code at} set to {@code spec} at {@code bore}, on. */
        void boundary(BlockPos at, double bore, FluidDeviceSpec spec, boolean generator) {
            long end = device(at);
            var r = world.registrations().get(end);
            var g = r.device().geometry();
            var device = r.device().withGeometry(new PipeResistance.Geometry(g.length(), bore, g.roughness(), g.minorLoss(), g.channels()));
            world.edit(end, r.revision(), generator ? device.withGeneratorEnabled(true) : device, spec);
        }

        ReactorOperation.Shown shown() {
            return world.reactors().operation().shown(id);
        }

        /** Whether the reactor has asked a table that is not in force yet: from the state a save would carry, which its last cycle wrote. */
        boolean tableOnItsWay() {
            var state = world.capture().world().reactors().get(id).state();
            return state != null && !state.pending().isEmpty();
        }
    }

    /** {@code stream} as a generator's charge, each tag it states by carrier; one that states none holds its cuts' own contents. */
    static FluidDeviceSpec source(FlowStream stream) {
        var catalog = MaterialRuntime.current();
        var model = FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog));
        var ids = model.components();
        var mass = model.molecularWeights();
        var moles = stream.amounts();
        double total = stream.total();
        var contents = new LinkedHashMap<String, Map<String, Double>>();
        if (stream.tags() != null) {
            var kg = stream.tags().kg();
            // A compound that holds less than its default says so: a tag left out would stand at the default.
            var defaults = model.tagModel().defaults(moles).kg();
            for (int g = 0; g < kg.length; g++) {
                var by = new LinkedHashMap<String, Double>();
                for (int c = 0; c < moles.length; c++) if ((kg[g][c] > 0 || defaults[g][c] > 0) && moles[c] > 0) by.put(ids.get(c), kg[g][c] / (moles[c] * mass[c]));
                if (!by.isEmpty()) contents.put(model.tagModel().tags().get(g).id(), by);
            }
        }
        return new FluidDeviceSpec(1, stream.temperature(), stream.pressure(), Arrays.stream(moles).map(n -> n / total).toArray()).withContents(contents);
    }

    /** Builds {@code bench}, runs it and checks it against the sheet; whatever happens, what it placed leaves again. */
    static void proven(GameTestHelper helper, Bench bench) {
        var rig = new Rig(helper, bench.bores());
        var world = rig.world;
        var plant = rig.plant;
        double clampedBefore = world.reactors().clamped();
        var conditions = new TreeSet<String>();
        int[] cycles = {0};
        long[] last = {-1}, from = {0};
        double[] seen = {Double.POSITIVE_INFINITY, 0};
        rig.step(() -> {
            plant.hold();
            var design = bench.design();
            var shape = ReactorLayout.shape(design, EquipmentShape.Heading.NORTH, ReactorLayout.leastSupport(design), 0).withMaterial(Metallurgy.STAINLESS_STEEL);
            rig.vessel = plant.place(shape, design, 0, 0, 0);
            for (var role : bench.supplies().keySet()) rig.line(role, ModBlocks.FLUID_GENERATOR.get().defaultBlockState());
            rig.line(Role.EFFLUENT, ModBlocks.FLUID_VOID.get().defaultBlockState());
        });
        helper.startSequence()
                .thenWaitUntil(() -> rig.until(() -> {
                    var cell = ShapeRasterizer.fluidCell(rig.vessel.shape());
                    var held = world.at(plant.position(rig.vessel.origin().offset(cell.x(), cell.y(), cell.z()))).orElse(null);
                    if (held == null || held.spec().reactor() == null || world.reactorZones(held.device().id()) != bench.states().size()) return false;
                    rig.id = held.device().id();
                    return true;
                }, () -> "the reactor's registration"))
                .thenExecute(() -> rig.step(() -> {
                    var facts = world.registrations().get(rig.id).spec();
                    if (!facts.reactor().designed() || facts.reactor().outletSet() != bench.design().sets().outletPascal() || facts.metallurgy() != Metallurgy.STAINLESS_STEEL)
                        throw new IllegalStateException("The reactor did not take its design: " + facts.reactor() + " in " + facts.metallurgy());
                    // The catalyst first: a zone takes 64 items a call, and nothing while the reactor runs.
                    for (int z = 0; z < bench.states().size(); z++) {
                        var stack = CatalystItem.stack(bench.design().zones().get(z).catalyst().orElseThrow(), bench.states().get(z), 64);
                        for (int left = 0; left == 0; ) left = world.reactorCatalyst(rig.id, z).insertItem(0, stack.copy(), false).getCount();
                        int items = world.reactorCatalystItems(rig.id, z), room = world.reactorCatalystCapacity(rig.id, z);
                        IChemE.LOGGER.info("hydro_reactor {} zone {} items={} capacity={}", bench.name(), z + 1, items, room);
                        if (items != room || items == 0) throw new IllegalStateException("Zone " + (z + 1) + " holds " + items + " of " + room + " items");
                    }
                    rig.size(bench.metered());
                }))
                .thenWaitUntil(() -> rig.until(() -> rig.valves(bench.metered()), () -> "the metering valves"))
                .thenExecute(() -> rig.step(() -> {
                    var unjoined = plant.unjoined();
                    if (unjoined != null) throw new IllegalStateException(unjoined);
                    for (var role : bench.metered()) rig.meter(role, bench.supplies().get(role).stream().mass());
                    rig.boundary(rig.lines.get(Role.EFFLUENT).end(), bench.effluentBore(), new FluidDeviceSpec(1, 298.15, bench.voidPressure(), bench.supplies().get(Role.HYDROGEN).stream().amounts()), false);
                    bench.supplies().forEach((role, supply) -> rig.boundary(rig.lines.get(role).end(), supply.bore(), source(supply.stream()), true));
                    rig.sound();
                    from[0] = plant.level.getGameTime();
                }))
                .thenWaitUntil(() -> rig.until(() -> {
                    var shown = rig.shown();
                    return shown != null && shown.converting() && near(shown.feedKilogramsPerSecond(), bench.supplies().get(Role.FEED).stream().mass(), .01)
                            && near(shown.hydrogenKilogramsPerSecond(), bench.supplies().get(Role.HYDROGEN).stream().mass(), .01) && !shown.conditions().contains(BedCycle.Condition.TABLE_WAITING);
                }, () -> "the bed at its rate: " + rig.shown()))
                .thenWaitUntil(() -> rig.until(() -> {
                    var shown = rig.shown();
                    if (cycles[0] == 0 && last[0] < 0) IChemE.LOGGER.info("hydro_reactor {} converts after {} ticks: {}", bench.name(), plant.level.getGameTime() - from[0], shown);
                    if (shown.tick() == last[0]) return false;
                    last[0] = shown.tick();
                    shown.conditions().forEach(c -> conditions.add(c.name()));
                    shown.table().forEach(c -> conditions.add(c.name()));
                    if (!rises(bench, shown) || rig.tableOnItsWay()) {
                        // the table of its start is still in force, or none is; or the next one is asked, and this reading is not the steady one
                        cycles[0] = 0;
                        seen[0] = Double.POSITIVE_INFINITY;
                        seen[1] = 0;
                    } else {
                        seen[0] = Math.min(seen[0], shown.readings().zoneRise()[0]);
                        seen[1] = Math.max(seen[1], shown.readings().zoneRise()[0]);
                        cycles[0]++;
                    }
                    rig.sound();
                    return cycles[0] >= CYCLES;
                }, () -> CYCLES + " cycles in a row at the sheet's rises " + Arrays.toString(bench.rises()) + ", " + cycles[0] + " seen; a table on its way: " + rig.tableOnItsWay() + "; now " + (rig.shown().readings() == null ? "none" : Arrays.toString(rig.shown().readings().zoneRise()))))
                .thenExecute(() -> rig.step(() -> {
                    var shown = rig.shown();
                    double sulfur = bench.sulfurIn() * (1 - shown.readings().sulfurRemoved());
                    IChemE.LOGGER.info("hydro_reactor {} sheet rise={} removed={}", bench.name(), Arrays.toString(bench.rises()), bench.removed());
                    IChemE.LOGGER.info("hydro_reactor {} game rise={} (zone 1 from {} to {}) removed={} sulfur_ppm={} mean={} drop={} feed={} hydrogen={} quench={} cycles={} conditions={} notices={}", bench.name(),
                            Arrays.toString(shown.readings().zoneRise()), seen[0], seen[1], shown.readings().sulfurRemoved(), sulfur * 1e6, shown.readings().averageKelvin(), shown.readings().pressureDrop(),
                            shown.feedKilogramsPerSecond(), shown.hydrogenKilogramsPerSecond(), Arrays.toString(shown.quenchKilogramsPerSecond()), cycles[0], conditions, shown.notices());
                    rig.lines.forEach((role, line) -> IChemE.LOGGER.info("hydro_reactor {} line {} {}", bench.name(), role, world.view(rig.device(line.end())).status()));
                    if (!shown.converting()) throw new IllegalStateException("The bed does not convert: " + shown);
                    for (var bad : List.of(BedTable.Notice.DRY_ZONE.name(), BedCycle.Condition.TABLE_REFUSED.name(), BedCycle.Condition.EFFLUENT_FULL.name()))
                        if (conditions.contains(bad)) throw new IllegalStateException(bad + " in " + conditions);
                    // A clamp within an account's rounding is no overdraft; the counter is the world's, every test's before this one in it.
                    double through = bench.supplies().values().stream().mapToDouble(supply -> supply.stream().total()).sum(), clamped = world.reactors().clamped() - clampedBefore;
                    if (world.reactors().overdrawn() != 0 || clamped > 1e-12 * through || world.reactors().ahead() != 0)
                        throw new IllegalStateException("overdrawn " + world.reactors().overdrawn() + ", clamped " + clamped + " mol, ahead " + world.reactors().ahead());
                    if (Math.abs(shown.readings().sulfurRemoved() - bench.removed()) > .03 || sulfur > bench.limit()) throw new IllegalStateException("The oil leaves with " + sulfur * 1e6 + " ppm sulfur");
                }))
                .thenExecute(plant::remove)
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the reactor and its lines to leave"))
                .thenExecute(() -> {
                    // A removed reactor drops its catalyst.
                    for (var item : plant.level.getEntitiesOfClass(ItemEntity.class, AABB.encapsulatingFullBlocks(plant.low, plant.high))) item.discard();
                    plant.release();
                    if (rig.failure != null) helper.fail(rig.failure);
                })
                .thenSucceed();
    }

    /** Whether every zone rises within 2 K of the sheet's. */
    private static boolean rises(Bench bench, ReactorOperation.Shown shown) {
        if (shown.readings() == null) return false;
        for (int z = 0; z < bench.rises().length; z++) if (Math.abs(shown.readings().zoneRise()[z] - bench.rises()[z]) > 2) return false;
        return true;
    }

    static boolean near(double is, double wanted, double share) {
        return Math.abs(is - wanted) <= share * wanted;
    }
}
