package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A sour water stripper running in a plant ({@code SOUR_WATER_SERVICE_PLAN.md}), with the column's own solves: 10 kg/s of water with 0.30 mol/kg
 * of ammonia and 0.20 of hydrogen sulfide at 95 °C, ten trays at 1.6 bar, 3 MW. Built at once with everything on; nothing here starts it.
 * With 0.10 mol/kg of hydrogen chloride, a third of the ammonia comes as ammonium, which has no moles in the network.
 */
class SourWaterColumnRunTest {
    private static final double BORE = .15, NITROGEN = .014007, SULFUR = .032065, CHLORIDE = .035453;

    /** The column's own solves, answered at once, and what was asked. */
    private static final class Solves implements ColumnOperation.Solves {
        final V3ColumnInput design;
        final List<String> log = new ArrayList<>();
        EventPathWorld world;
        long feed;
        int asked;
        /** Answers every solve with a refusal while set. */
        boolean refuse;

        Solves(V3ColumnInput design) {
            this.design = design;
        }

        public V3ColumnInput design(ColumnUnit unit) {
            return design;
        }

        public boolean submit(long unit, ColumnSolve.Job job, java.util.function.Consumer<ColumnSolve.Outcome> done) {
            asked++;
            var outcome = refuse ? new ColumnSolve.Failed("NONCONVERGENCE: told to by the test") : ColumnSolve.run(job, world.coordinator.model(world.registry.owner(feed)), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
            String said = outcome instanceof ColumnSolve.Solved s ? String.format(Locale.ROOT, "solved, feed %.2f °C", s.table().reference().feedTemperature() - 273.15) : String.valueOf(outcome);
            log.add("tick " + world.ledger.onlineTick() + " " + job.trigger() + ": " + said.substring(0, Math.min(260, said.length())));
            done.accept(outcome);
            return true;
        }
    }

    private record Rig(EventPathWorld world, ColumnOperation ops, ColumnTagsTest.Tally tally, Solves solves, long unit, long feed, long gas, long bottoms, long steam) {
        List<String> axis() {
            return world.model.components();
        }

        ColumnUnit column() {
            return world.ledger.column(unit);
        }

        int tag(String id) {
            return world.model.tagModel().indexOf(id);
        }

        /** Mol of {@code compound} and of its ion {@code tag} that station {@code port} holds and has given (or, an inlet, taken in: below 0). */
        double all(Port port, String compound, String tag, double molarMass, boolean moved) {
            var s = column().station(port, 0);
            int c = axis().indexOf(compound), t = tag == null ? -1 : tag(tag);
            double n = s.account().moles()[c];
            if (t >= 0) n += tags(port).total(t) / molarMass;
            return n + (moved ? moved(s.device(), compound, tag, molarMass) : 0);
        }

        /** What station {@code port} holds in its tags; none where it has none stated. */
        TagSet tags(Port port) {
            var held = AccountTags.onAxis(column().station(port, 0).tags(), world.model.tagModel());
            return held == null ? world.model.tagModel().set(new double[world.model.tagModel().tagCount()][axis().size()]) : held;
        }

        double moved(long device, String compound, String tag, double molarMass) {
            double n = tally.movedMoles.getOrDefault(device, new double[axis().size()])[axis().indexOf(compound)];
            return tag == null || tag(tag) < 0 ? n : n + tally.at(device)[tag(tag)] / molarMass;
        }

        /** Mg of ammonia in all its forms per kg of the water of the last cycle's bottoms. */
        double ammonia() {
            var run = ops.run(unit);
            double[] n = run.last.products().get(run.lastTable.product(Port.BOTTOMS, 0)).moles();
            int w = axis().size() - 1;
            return 1e6 * n[axis().indexOf("Ammonia")] * .0170305 / (n[w] * world.model.molecularWeight(w));
        }
    }

    private static PhysicalFluidTopology.Device port(long id, int x, int z, Kind kind, Direction toward, PipeResistance.Geometry g) {
        var at = new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, z, PhysicalFluidTopology.PORT_LANE);
        return PhysicalFluidTopology.Device.builder(id, at, kind, toward, g, new FlowControl.Passive()).ports(List.of(new PhysicalFluidTopology.Port(at, toward, PassiveNetwork.PhasePort.BULK))).build();
    }

    /** The stripper at {@code megawatts} on water with {@code chloride} mol/kg of a strong acid's anion, of whose 0.30 mol/kg of ammonia {@code ammonium} come as ions. */
    private static Rig rig(double megawatts, double chloride, double ammonium) {
        return rig(megawatts, chloride, ammonium, 0);
    }

    private static Rig rig(double megawatts, double chloride, double ammonium, double steam) {
        return rig(megawatts, chloride, ammonium, 0, steam);
    }

    /** The same with {@code bisulfide} mol/kg of the hydrogen sulfide as ions, and {@code steam} mol/s of live steam into the sump, from a header at 3 bar and 420 K. */
    private static Rig rig(double megawatts, double chloride, double ammonium, double bisulfide, double steam) {
        return rig(megawatts, chloride, ammonium, bisulfide, steam, false);
    }

    /** The same, on {@code clean} water without a gas or an ion in its line and its source. */
    private static Rig rig(double megawatts, double chloride, double ammonium, double bisulfide, double steam, boolean clean) {
        var world = new EventPathWorld();
        var model = world.model;
        int m = model.componentCount();
        List<String> axis = model.components();
        var d = V3SourWaterTestInputs.reference(megawatts);
        var design = steam > 0 ? new V3ColumnInput(d.schemaVersion(), d.packageId(), d.assayId(), d.componentBasis(), d.feedComponentMolarFlowsMolPerSecond(), d.feedTemperatureKelvin(), d.stageCount(), d.feedStageNumber(),
                d.topPressurePascal(), d.stagePressureDropPascal(), d.specifications(), List.of(), List.of(new V3SteamFeedSpec(d.stageCount() + 1, steam, 406.7)), List.of(), d.columnDiameterMetres()).withChemistry(d.chemistry()) : d;
        double[] water = new double[m], flows = design.feedComponentMolarFlowsMolPerSecond();
        for (int c = 0; c < flows.length; c++) water[axis.indexOf(design.componentBasis().componentId(c))] = flows[c];
        double rate = Arrays.stream(water).sum();
        water[axis.indexOf("Ammonia")] -= 10 * ammonium;
        water[axis.indexOf("HydrogenSulfide")] -= 10 * bisulfide;
        if (clean) water[axis.indexOf("Ammonia")] = water[axis.indexOf("HydrogenSulfide")] = 0;
        var contents = new HashMap<String, Map<String, Double>>();
        if (ammonium > 0) contents.put("ammonium", Map.of("Water", ammonium * NITROGEN));
        if (bisulfide > 0) contents.put("bisulfide", Map.of("Water", bisulfide * SULFUR));
        if (chloride > 0) contents.put("acid_chloride", Map.of("Water", chloride * CHLORIDE));
        var line = new FluidDeviceSpec(1, 330, 150000, water);
        var source = new FluidDeviceSpec(1, 368.15, 6e5, water).withContents(contents);
        world.place(0, 64, 0, Kind.GENERATOR, Direction.EAST, source, BORE);
        for (int x = 1; x < 6; x++) world.place(x, 64, 0, Kind.PIPE, Direction.EAST, line, BORE);
        long feedValve = world.place(6, 64, 0, Kind.VALVE, Direction.EAST, line, BORE);
        var empty = FluidDeviceSpec.nitrogen(world.catalog);
        long gasValve = world.place(11, 64, 8, Kind.VALVE, Direction.EAST, empty, BORE);
        world.place(12, 64, 8, Kind.PIPE, Direction.EAST, empty, BORE);
        world.place(13, 64, 8, Kind.VOID, Direction.EAST, new FluidDeviceSpec(1, 330, 120000, water), BORE);
        long bottomsValve = world.place(12, 64, 12, Kind.VALVE, Direction.EAST, line, BORE);
        for (int x = 13; x < 18; x++) world.place(x, 64, 12, Kind.PIPE, Direction.EAST, line, BORE);
        world.place(18, 64, 12, Kind.VOID, Direction.EAST, new FluidDeviceSpec(1, 330, 110000, water), BORE);
        long steamValve = 0;
        double[] alone = new double[m];
        alone[m - 1] = 1;
        if (steam > 0) {
            var vapour = new FluidDeviceSpec(1, 420, 3e5, alone);
            world.place(0, 64, 20, Kind.GENERATOR, Direction.EAST, vapour, BORE);
            for (int x = 1; x < 6; x++) world.place(x, 64, 20, Kind.PIPE, Direction.EAST, vapour, BORE);
            steamValve = world.place(6, 64, 20, Kind.VALVE, Direction.EAST, vapour, BORE);
        }
        var ops = new ColumnOperation(world.ledger, world.registry, world.coordinator, model);
        var tally = new ColumnTagsTest.Tally(ops, model.tagModel().tagCount());
        tally.coordinator = world.coordinator;
        tally.worldList = axis;
        world.coordinator.ports(tally);
        world.runTo(40);
        long unit = world.ledger.reserve(1), feed = world.ledger.nextIdentity(), gas = feed + 1, bottoms = feed + 2, live = steam > 0 ? feed + 3 : 0;
        var g = world.registry.registrations().get(feedValve).device().geometry();
        var setpoints = new Setpoints(rate, rate, 358.15, 0, megawatts * 1e6 / rate, steam > 0 ? new double[] {steam / rate} : new double[0], new double[0], new double[0]);
        var stations = new ArrayList<>(List.of(new ColumnUnit.Station(Port.FEED, 0, feed, feedValve, Account.empty(m)), new ColumnUnit.Station(Port.OFF_GAS, 0, gas, gasValve, Account.empty(m)),
                new ColumnUnit.Station(Port.BOTTOMS, 0, bottoms, bottomsValve, Account.empty(m))));
        var edits = new ArrayList<>(List.of(
                new WorldTopologyLedger.Edit(feed, new WorldTopologyLedger.Registration(port(feed, 7, 0, Kind.VOID, Direction.WEST, g), new FluidDeviceSpec(1, 330, 160700, water), 0)),
                new WorldTopologyLedger.Edit(gas, new WorldTopologyLedger.Registration(port(gas, 10, 8, Kind.GENERATOR, Direction.EAST, g), new FluidDeviceSpec(1, 330, 160000, empty.composition()), 0)),
                new WorldTopologyLedger.Edit(bottoms, new WorldTopologyLedger.Registration(port(bottoms, 11, 12, Kind.GENERATOR, Direction.EAST, g), new FluidDeviceSpec(1, 330, 167700, water), 0))));
        if (steam > 0) {
            stations.add(new ColumnUnit.Station(Port.STEAM, 0, live, steamValve, Account.empty(m)));
            edits.add(new WorldTopologyLedger.Edit(live, new WorldTopologyLedger.Registration(port(live, 7, 20, Kind.VOID, Direction.WEST, g), new FluidDeviceSpec(1, 400, 167700, alone), 0)));
        }
        world.ledger.column(new ColumnUnit(unit, new PhysicalFluidTopology.Position(EventPathWorld.DIM, 8, 70, 0), true, setpoints, stations, ColumnUnit.Totals.empty(m)));
        world.registry.submit(edits, Math.max(bottoms, live) + 1, null);
        var solves = new Solves(design);
        solves.world = world;
        solves.feed = feed;
        ops.solves(solves);
        ops.refresh();
        world.columns = ops;
        world.beforeSolves = () -> {
            ops.grow(e -> world.registry.submit(e, world.ledger.nextIdentity(), null));
            ops.move(e -> world.registry.submit(e, world.ledger.nextIdentity(), null));
        };
        return new Rig(world, ops, tally, solves, unit, feed, gas, bottoms, live);
    }

    /** The feed's source (at z = 0) or the steam's (20) with {@code contents}, mol of tag per kg of water, and at {@code pascal}; a hundredth of a degree with it, for an edit of what is dissolved alone does not reach the running line. */
    private static void source(Rig r, int z, double pascal, Map<String, Double> contents) {
        var at = r.world.registry.registrations().values().stream().filter(x -> x.device().kind() == Kind.GENERATOR && x.device().position().x() == 0 && x.device().position().z() == z).findFirst().orElseThrow();
        var stated = new HashMap<String, Map<String, Double>>();
        contents.forEach((tag, moles) -> stated.put(tag, Map.of("Water", moles * r.world.model.tagModel().tags().get(r.tag(tag)).molarMass())));
        r.world.registry.submit(List.of(new WorldTopologyLedger.Edit(at.device().id(), new WorldTopologyLedger.Registration(at.device(),
                new FluidDeviceSpec(1, at.spec().temperature() + .01, pascal, at.spec().composition()).withContents(stated), at.revision() + 1))), r.world.ledger.nextIdentity(), null);
    }

    private static void run(Rig r, long tick, String label) {
        r.world.runTo(tick);
        System.out.println(label + " " + r.ops.status(r.unit) + " " + r.solves.log);
        var last = r.ops.run(r.unit).last;
        if (last != null && last.feedMoles() > 0) System.out.printf(Locale.ROOT, "%s %s, ammonia %.1f mg/kg in all its forms, %d solves%n", label, last.passing() ? "passing" : "stripping", r.ammonia(), r.solves.asked);
    }

    /** What came in of each gas, molecule and ion, stands in the inlet or left at the top or the bottoms; so do the strong ion and the energy with the duties and the ledger's conversions. */
    private static void closes(Rig r) {
        String[][] kinds = {{"Water", null}, {"Ammonia", "ammonium"}, {"HydrogenSulfide", "bisulfide"}, {"HydrogenChloride", "acid_chloride"}};
        double[] molar = {1, NITROGEN, SULFUR, CHLORIDE};
        for (int i = 0; i < kinds.length; i++) {
            if (r.axis().indexOf(kinds[i][0]) < 0) continue;
            double in = -r.moved(r.feed, kinds[i][0], kinds[i][1], molar[i]), held = r.all(Port.FEED, kinds[i][0], kinds[i][1], molar[i], false);
            if (r.steam != 0) {
                in -= r.moved(r.steam, kinds[i][0], kinds[i][1], molar[i]);
                held += r.all(Port.STEAM, kinds[i][0], kinds[i][1], molar[i], false);
            }
            double out = r.all(Port.OFF_GAS, kinds[i][0], kinds[i][1], molar[i], true) + r.all(Port.BOTTOMS, kinds[i][0], kinds[i][1], molar[i], true);
            System.out.printf(Locale.ROOT, "SOUR_WATER_BOOKS %s: in %.6e mol, off by %.2e of it%n", kinds[i][0], in, in > 0 ? (in - held - out) / in : 0);
            assertEquals(in, held + out, 1e-9 * Math.max(1, in), kinds[i][0]);
        }
        var totals = r.column().totals();
        double given = r.column().station(Port.FEED, 0).account().energy() + r.tally.movedEnergy.getOrDefault(r.feed, 0.);
        if (r.steam != 0) given += r.column().station(Port.STEAM, 0).account().energy() + r.tally.movedEnergy.getOrDefault(r.steam, 0.);
        for (var p : List.of(Port.OFF_GAS, Port.BOTTOMS)) given += r.column().station(p, 0).account().energy() + r.tally.movedEnergy.getOrDefault(r.column().station(p, 0).device(), 0.);
        var books = r.world.ledger.snapshot();
        double off = totals.reboiler() + totals.condenser() + books.constructed().totalEnergy() - books.destroyed().totalEnergy() - given;
        System.out.printf(Locale.ROOT, "SOUR_WATER_BOOKS energy off by %.2e of the reboiler's %.3e J%n", off / totals.reboiler(), totals.reboiler());
        assertEquals(0, off, 1e-9 * Math.abs(totals.produced().energy()), "the energy closes");
        mass(r, books);
        // What a debit may round away of a stream (PortPlan.DUST); the ledger books it as the port's. The bottoms' molecular sulfide is a trace of a trace.
        double left = Arrays.stream(r.tally.movedMoles.getOrDefault(r.bottoms, new double[0])).sum();
        assertTrue(r.ops.clamped() <= com.wormzjl.icheme.science.fluid.network.PortPlan.DUST * left, () -> "no account's clamp made moles: " + r.ops.clamped);
        assertTrue(r.world.held.isEmpty(), "no island held: " + r.world.held);
    }

    /** Kg of {@code moles} on the world list. */
    private static double weigh(Rig r, double[] moles) {
        double kg = 0;
        for (int c = 0; c < moles.length; c++) kg += moles[c] * r.world.model.molecularWeight(c);
        return kg;
    }

    /** Kg of the compounds {@code tags} (kg per tag, of the atom) stand for, strong ions or weak: a proton stands with the acid that gave it, so ammonium weighs as ammonia and chloride as hydrogen chloride. */
    private static double ions(Rig r, java.util.function.IntToDoubleFunction tags, boolean strong) {
        double kg = 0;
        var plan = r.world.model.tagModel().aqueous();
        for (int m : plan.tagged()) if (plan.strong(m) == strong) kg += tags.applyAsDouble(plan.tag(m)) / plan.molarMass(m) * r.world.model.molecularWeight(plan.compound(m));
        return kg;
    }

    /** The mass, per station and over the ledger: what a station's port moved is what it holds and what the cycles took of it or gave it, ions at their compounds' weight. */
    private static void mass(Rig r, WorldTopologyLedger.Snapshot books) {
        var model = r.world.model;
        var none = new double[r.axis().size()];
        double inlets = 0, outlets = 0, in = 0, taken = weigh(r, r.column().totals().taken().moles()), made = weigh(r, r.column().totals().produced().moles());
        for (var s : r.column().stations()) {
            var held = r.tags(s.port());
            double[] through = r.tally.at(s.device());
            java.util.function.IntToDoubleFunction all = t -> held.total(t) + through[t];
            double kg = weigh(r, s.account().moles()) + weigh(r, r.tally.movedMoles.getOrDefault(s.device(), none)) + ions(r, all, false);
            // The strong acid's ion passes the cycles as a tag; the weak ones pass as their gas.
            if (s.port().inlet()) {
                inlets -= kg + ions(r, all, true);
                taken += ions(r, all, true) * -1;
                in -= weigh(r, r.tally.movedMoles.getOrDefault(s.device(), none)) + ions(r, t -> through[t], false) + ions(r, t -> through[t], true);
            } else {
                outlets += kg + ions(r, all, true);
                made += ions(r, all, false) + ions(r, all, true);
            }
        }
        System.out.printf(Locale.ROOT, "SOUR_WATER_MASS inlets gave %.6e kg, off by %.2e of it; products by %.2e; the two by %.2e%n", inlets, (inlets - taken) / in, (outlets - made) / in, (inlets - outlets) / in);
        assertEquals(taken, inlets, 1e-9 * in, "kg taken from the inlets");
        assertEquals(made, outlets, 1e-9 * in, "kg given to the products");
        assertEquals(inlets, outlets, 1e-9 * in, "kg in and out");
        // The ledger: the compounds its conversions made weigh what the ions they consumed stood for.
        double compounds = weigh(r, books.constructed().moles()) - weigh(r, books.destroyed().moles());
        double consumed = ions(r, t -> {
            String id = model.tagModel().tags().get(t).id();
            return books.destroyed().tagMasses().getOrDefault(id, 0.) - books.constructed().tagMasses().getOrDefault(id, 0.);
        }, false);
        assertEquals(consumed, compounds, 1e-9 * in, "kg over the ledger");
    }

    /** Free sour water: up by itself, the column model's bottoms, no solve at a steady feed. */
    @Test
    void aStripperComesUpByItselfAndHoldsTheModelsBottoms() {
        var r = rig(3, 0, 0);
        run(r, 6_000, "SOUR_WATER");
        var run = r.ops.run(r.unit);
        assertFalse(run.last.passing(), () -> r.ops.status(r.unit));
        assertEquals(135, r.ammonia(), 5);
        closes(r);
        // Water trays: the feed and the bottoms read as free water, the feed's ammonia as it came and the bottoms' as stripped.
        var shown = r.ops.contents(r.unit, FluidWorldAuthority.contentsAxis(r.world.catalog, r.world.model));
        var feedWater = shown.stream().filter(x -> x.kind() == com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind.FEED).findFirst().orElseThrow().reading();
        var stripped = shown.stream().filter(x -> x.kind() == com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind.BOTTOMS).findFirst().orElseThrow().reading();
        System.out.printf(Locale.ROOT, "SOUR_WATER_CONTENTS ammonia in %.1f mg/kg, out %.1f mg/kg%n", feedWater.waterBase(), stripped.waterBase());
        assertEquals(r.ammonia(), stripped.waterBase(), .05 * r.ammonia());
        assertTrue(feedWater.waterBase() > 20 * stripped.waterBase());
        int asked = r.solves.asked;
        run(r, 12_000, "SOUR_WATER");
        assertEquals(asked, r.solves.asked, () -> "no solve at a steady feed: " + r.solves.log);
        closes(r);
        // A lower duty strips less.
        r.world.ledger.column(r.column().withSetpoints(r.column().setpoints().withReboilerPerFeed(r.column().setpoints().reboilerPerFeed() * 2.5 / 3)));
        double before = r.ammonia();
        run(r, 15_000, "SOUR_WATER_LESS");
        assertTrue(r.ammonia() > 2 * before, () -> "573 mg/kg at 2.5 MW: " + r.ammonia());
        closes(r);
    }

    /**
     * A plant's start: clean water comes first. The column passes it, warmed, with no failure said and one solve of it; the sour water that follows is
     * stripped as if it had been there from the start; and clean water again goes through again.
     */
    @Test
    void cleanWaterGoesThroughUntilTheSourWaterComes() {
        var r = rig(3, 0, 0, 0, 0, true);
        double[] sour = rig(3, 0, 0).world.registry.registrations().values().stream().filter(x -> x.device().kind() == Kind.GENERATOR && x.device().position().x() == 0 && x.device().position().z() == 0).findFirst().orElseThrow().spec().composition();
        run(r, 3_000, "CLEAN_WATER");
        var state = r.ops.run(r.unit);
        assertTrue(state.last.passing() && state.last.feedMoles() > 0, () -> r.ops.status(r.unit));
        assertEquals(2, r.solves.asked, () -> "the design's feed at the start, then the clean water once: " + r.solves.log);
        assertTrue(r.ops.status(r.unit).contains("no gas to strip"), () -> r.ops.status(r.unit));
        assertFalse(r.ops.status(r.unit).contains("failed") || r.ops.status(r.unit).contains("SOLVE_REFUSED"), () -> r.ops.status(r.unit));
        closes(r);
        double[] clean = composition(r, sour);
        run(r, 12_000, "SOUR_AFTER_CLEAN");
        assertFalse(r.ops.run(r.unit).last.passing(), () -> r.ops.status(r.unit));
        assertEquals(135, r.ammonia(), 5);
        assertFalse(r.ops.status(r.unit).contains("no gas to strip"), () -> r.ops.status(r.unit));
        closes(r);
        composition(r, clean);
        run(r, 24_000, "CLEAN_AGAIN");
        assertTrue(r.ops.run(r.unit).last.passing(), () -> r.ops.status(r.unit));
        assertEquals(0, r.ammonia(), .1);
        closes(r);
    }

    /** Gives the feed's source {@code moles}; what it held before. */
    private static double[] composition(Rig r, double[] moles) {
        var at = r.world.registry.registrations().values().stream().filter(x -> x.device().kind() == Kind.GENERATOR && x.device().position().x() == 0 && x.device().position().z() == 0).findFirst().orElseThrow();
        double[] before = at.spec().composition();
        r.world.registry.submit(List.of(new WorldTopologyLedger.Edit(at.device().id(), new WorldTopologyLedger.Registration(at.device(), new FluidDeviceSpec(1, at.spec().temperature(), at.spec().pressure(), moles), at.revision() + 1))),
                r.world.ledger.nextIdentity(), null);
        return before;
    }

    /** A third of the ammonia arrives as ammonium beside chloride: the column strips it as if all came as molecules, and the chloride leaves with its ammonium. */
    @Test
    void whatArrivesAsIonsIsStrippedAsItsGas() {
        var ions = rig(3, .1, .1);
        var molecules = rig(3, .1, 0);
        run(ions, 6_000, "SOUR_WATER_IONS");
        run(molecules, 6_000, "SOUR_WATER_MOLECULES");
        for (var r : List.of(ions, molecules)) {
            assertFalse(r.ops.run(r.unit).last.passing(), () -> r.ops.status(r.unit));
            closes(r);
        }
        int bottoms = ions.ops.run(ions.unit).lastTable.product(Port.BOTTOMS, 0), ammonia = ions.axis().indexOf("Ammonia");
        double[] a = ions.ops.run(ions.unit).lastTable.products().get(bottoms).recovery(), b = molecules.ops.run(molecules.unit).lastTable.products().get(bottoms).recovery();
        assertEquals(b[ammonia], a[ammonia], .01 * b[ammonia], "the same share of the ammonia stays");
        assertEquals(ions.ops.run(ions.unit).lastTable.reference().feedTemperature(), molecules.ops.run(molecules.unit).lastTable.reference().feedTemperature(), .1, "an ion that becomes its gas keeps the water's temperature");
        // The bottoms' ammonium holds the chloride: 0.1 mol per kg of the feed's water, 1 mol/s. Before its first solve with chloride in the feed the column split none.
        double[] before = charge(ions);
        run(ions, 8_000, "SOUR_WATER_IONS");
        double[] after = charge(ions);
        assertEquals(1, (after[0] - before[0]) / (after[1] - before[1]), .03, "ammonium per chloride");
    }

    /**
     * Sour water as a drum gives it: 0.19 of its 0.20 mol/kg of hydrogen sulfide is bisulfide beside as much ammonium. The column strips it as it does the
     * molecules, where counted by its molecules alone it would see a twentieth of the sulfide; what the bottoms keep of the sulfide is bisulfide again.
     */
    @Test
    void bisulfideIsStrippedAsHydrogenSulfide() {
        var ions = rig(3, 0, .19, .19, 0);
        var molecules = rig(3, 0, 0);
        run(ions, 6_000, "SOUR_WATER_BISULFIDE");
        run(molecules, 6_000, "SOUR_WATER_MOLECULES");
        assertFalse(ions.ops.run(ions.unit).last.passing(), () -> ions.ops.status(ions.unit));
        closes(ions);
        int sulfide = ions.axis().indexOf("HydrogenSulfide"), w = ions.axis().size() - 1;
        double[] n = ions.ops.run(ions.unit).last.products().get(ions.ops.run(ions.unit).lastTable.product(Port.BOTTOMS, 0)).moles(), plain = molecules.ops.run(molecules.unit).last.products().get(molecules.ops.run(molecules.unit).lastTable.product(Port.BOTTOMS, 0)).moles();
        double left = 1e6 * n[sulfide] * .0340809 / (n[w] * .0180153), whole = 1e6 * plain[sulfide] * .0340809 / (plain[w] * .0180153), share = ions.ops.run(ions.unit).lastTable.solvent().ionised(ions.ops.run(ions.unit).lastTable.product(Port.BOTTOMS, 0), sulfide);
        System.out.printf(Locale.ROOT, "SOUR_WATER_BISULFIDE hydrogen sulfide %.2f mg/kg against %.2f of the molecules, %.4f of it bisulfide; ammonia %.1f against %.1f%n", left, whole, share, ions.ammonia(), molecules.ammonia());
        assertEquals(whole, left, .02 * whole);
        assertEquals(molecules.ammonia(), ions.ammonia(), .02 * molecules.ammonia());
        assertTrue(share > .9, "the little that is left stands as bisulfide beside the ammonia: " + share);
        assertTrue(ions.tags(Port.BOTTOMS).total(ions.tag("bisulfide")) + ions.tally.at(ions.bottoms)[ions.tag("bisulfide")] > 0);
    }

    /** Live steam in place of the reboiler: up by itself, the column model's 96 mg/kg, the steam's water in the bottoms; no steam line, no strip. */
    @Test
    void liveSteamRunsTheColumnWithoutAReboiler() {
        var r = rig(0, .1, .1, 77);
        run(r, 8_000, "SOUR_WATER_STEAM");
        var run = r.ops.run(r.unit);
        assertFalse(run.last.passing(), () -> r.ops.status(r.unit) + r.solves.log);
        assertEquals(77, run.last.steam().getFirst().total() / r.world.model.time().seconds(ColumnOperation.CYCLE_TICKS), 2);
        assertEquals(0, run.last.reboiler(), 0);
        // The steam thins the chloride: 0.1 mol per kg of the feed's water is 0.088 in the bottoms, whose ammonium it holds.
        double molality = r.ammonia() / 17_030.5;
        assertTrue(molality > .088 && molality < .098, "ammonia " + molality + " mol/kg");
        closes(r);
        int asked = r.solves.asked;
        run(r, 14_000, "SOUR_WATER_STEAM");
        assertEquals(asked, r.solves.asked, () -> "no solve at a steady feed: " + r.solves.log);
        closes(r);
    }

    /** The same without chloride: the column model's 96 mg/kg, a little under it on the header's hotter steam. */
    @Test
    void liveSteamAloneStripsFreeSourWater() {
        var r = rig(0, 0, 0, 77);
        run(r, 8_000, "SOUR_WATER_STEAM_FREE");
        assertFalse(r.ops.run(r.unit).last.passing(), () -> r.ops.status(r.unit));
        assertEquals(84.8, r.ammonia(), 4);
        closes(r);
    }

    /**
     * The steam line loses its pressure while the column runs: the water passes, the status names the steam that does not come and no reboiler
     * or solvent, for there is none. The steam back, the column strips again.
     */
    @Test
    void anEmptySteamLineIsNamed() {
        var r = rig(0, 0, 0, 77);
        run(r, 6_000, "SOUR_WATER_STEAM_LOST");
        assertFalse(r.ops.run(r.unit).last.passing(), () -> r.ops.status(r.unit));
        source(r, 20, 1.2e5, Map.of());
        run(r, 9_000, "SOUR_WATER_STEAM_LOST");
        var last = r.ops.run(r.unit).last;
        assertTrue(last.passing(), () -> r.ops.status(r.unit));
        assertEquals(0, com.wormzjl.icheme.science.plant.column.Condition.find(last.conditions(), com.wormzjl.icheme.science.plant.column.Condition.STEAM_SHORT).index());
        String said = r.ops.status(r.unit);
        assertTrue(said.contains("steam") && !said.contains("reboiler") && !said.contains("solvent"), said);
        source(r, 20, 3e5, Map.of());
        run(r, 13_000, "SOUR_WATER_STEAM_BACK");
        assertFalse(r.ops.run(r.unit).last.passing(), () -> r.ops.status(r.unit) + r.solves.log);
        assertEquals(84.8, r.ammonia(), 4);
        closes(r);
    }

    /**
     * F1 of the package's review: chloride stands in the water while every solve is refused, and settles at half of it. The refused state is
     * asked again as its chloride moves, though its moles stay inside every band, and no more once it stands still; the solve of what it settles
     * at is asked and holds.
     */
    @Test
    void aRefusedSolveIsAskedAgainWhenTheChlorideMoves() {
        var r = rig(3, 0, 0);
        run(r, 6_000, "SOUR_WATER_REFUSED");
        assertEquals(135, r.ammonia(), 5);
        r.solves.refuse = true;
        source(r, 0, 6e5, Map.of("acid_chloride", .2));
        run(r, 12_000, "SOUR_WATER_REFUSED");
        assertEquals(.2, r.ops.run(r.unit).strong.strongAnion(), .002);
        assertEquals(0, r.ops.run(r.unit).table.solvent().strong().strongAnion(), 0);
        int refused = r.solves.asked;
        run(r, 15_000, "SOUR_WATER_REFUSED");
        assertEquals(refused, r.solves.asked, () -> "a state that stands still is refused once: " + r.solves.log);
        r.solves.refuse = false;
        source(r, 0, 6e5, Map.of("acid_chloride", .1));
        run(r, 21_000, "SOUR_WATER_SETTLED");
        assertTrue(r.solves.asked > refused);
        assertEquals(.1, r.ops.run(r.unit).table.solvent().strong().strongAnion(), .002);
        assertTrue(r.ammonia() > 1700, () -> "the chloride holds its ammonium: " + r.ammonia());
        closes(r);
    }

    /**
     * Caustic beside the chloride sets its ammonia free: a new solve is asked, and the bottoms are the column model's of water that holds as much of
     * both, 176 mg/kg, where water without either has 135: the salt's own ions leave a little more of the ammonia as ammonium.
     */
    @Test
    void causticFreesTheAmmoniaOfTheChloride() {
        var r = rig(3, .1, 0);
        run(r, 6_000, "SOUR_WATER_CAUSTIC");
        assertTrue(r.ammonia() > 1700, () -> "ammonia " + r.ammonia());
        source(r, 0, 6e5, Map.of("acid_chloride", .1, "caustic", .1));
        run(r, 12_000, "SOUR_WATER_CAUSTIC");
        var solvent = r.ops.run(r.unit).table.solvent();
        assertEquals(.1, solvent.strong().strongCation(), .003);
        // The last solve still had a little more chloride than caustic, within the band of the two: 193 mg/kg.
        assertEquals(0, solvent.strong().strongAnion() - solvent.strong().strongCation(), .002);
        assertEquals(176, r.ammonia(), 8);
        closes(r);
    }

    /**
     * One water, with 0.29 of its 0.30 mol/kg of ammonia and 0.19 of its 0.20 of hydrogen sulfide as ions beside chloride, on the sheet and in the
     * running column: the same bottoms at the same temperature, the same ions in them, and the same rate at the feed nozzle.
     */
    @Test
    void theSheetAndTheRunningColumnGiveOneAnswer() {
        var r = rig(3, .1, .29, .19, 0);
        var catalog = r.world.catalog;
        String network = catalog.presets().network().packageId();
        r.ops.wear(() -> Integrity.Settings.DEFAULT, com.wormzjl.icheme.science.integrity.CorrosionStandards.of(catalog, network, r.axis(), r.world.model.molecularWeights()));
        run(r, 6_000, "SOUR_WATER_ONE_ANSWER");
        closes(r);
        // At the feed port's own pressure, for the nozzle's rate.
        var drawn = com.wormzjl.icheme.science.flowsheet.FlowsheetSourWaterTest.sheet(V3SourWaterTestInputs.reference(3), .1, .29, .19, 160_700);
        var sheet = com.wormzjl.icheme.science.flowsheet.FlowsheetSourWaterTest.run(drawn);
        var thermo = new com.wormzjl.icheme.science.flowsheet.FlowThermo(r.world.model, catalog, network, () -> {});
        var standard = com.wormzjl.icheme.science.integrity.CorrosionStandards.of(catalog, network, r.axis(), r.world.model.molecularWeights()).apply(r.axis());
        var bottoms = sheet.streams().get("bottoms");
        var last = r.ops.run(r.unit).last;
        double sheets = 1e6 * sheet.reports().get("T").readings().get("stripped/Ammonia");
        double[] made = r.column().station(Port.BOTTOMS, 0).account().moles();
        double kelvin = thermo.atEnthalpy(1.677e5, r.column().station(Port.BOTTOMS, 0).account().energy(), made, 380, com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY).temperature();
        double ionised = r.tags(Port.BOTTOMS).total(r.tag("ammonium")) / made[r.axis().size() - 1], drawnIons = bottoms.tags().total(r.tag("ammonium")) / bottoms.amounts()[r.axis().size() - 1];
        double nozzle = feedRate(r.ops.run(r.unit).spots), stream = feedRate(com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy.spots(drawn, sheet, drawn.units().getFirst(), thermo, standard));
        System.out.printf(Locale.ROOT, "SOUR_WATER_ONE_ANSWER ammonia %.1f against the sheet's %.1f mg/kg, bottoms %.3f against %.3f °C, ammonium %.5e against %.5e kg per mol of water, feed nozzle %.4f against %.4f mm/year, passing %s%n",
                r.ammonia(), sheets, kelvin - 273.15, bottoms.temperature() - 273.15, ionised, drawnIons, nozzle, stream, last.passing());
        assertEquals(sheets, r.ammonia(), .01 * sheets);
        assertEquals(bottoms.temperature(), kelvin, .1);
        assertEquals(drawnIons, ionised, .02 * drawnIons);
        assertEquals(stream, nozzle, .05 * stream);
    }

    /** Mm a year of carbon steel at the feed nozzle. */
    private static double feedRate(List<com.wormzjl.icheme.science.integrity.ColumnParts.Read> spots) {
        var feed = spots.stream().filter(s -> s.part().kind() == com.wormzjl.icheme.science.integrity.ColumnParts.Kind.FEED).toList();
        assertEquals(1, feed.size());
        return com.wormzjl.icheme.science.integrity.ColumnParts.rating(feed, com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL).rate();
    }

    /** A sixteenth of the steam does not boil the water: it condenses in the sump, warms the water and leaves with it. */
    @Test
    void steamThatDoesNotBoilTheWaterLeavesWithIt() {
        var r = rig(0, 0, 0, 5);
        run(r, 4_000, "SOUR_WATER_WARMED");
        var last = r.ops.run(r.unit).last;
        assertTrue(last.passing(), () -> r.ops.status(r.unit));
        assertTrue(last.steam().getFirst().total() > 0, "the sump takes the steam");
        closes(r);
    }

    /** Mol of ammonium and of chloride the bottoms have given and hold. */
    private static double[] charge(Rig r) {
        double[] moved = r.tally.at(r.bottoms);
        int a = r.tag("ammonium"), c = r.tag("acid_chloride");
        return new double[] {(r.tags(Port.BOTTOMS).total(a) + moved[a]) / NITROGEN, (r.tags(Port.BOTTOMS).total(c) + moved[c]) / CHLORIDE};
    }

    /** A reboiler that does not boil the water passes it, and gives back the ions it took. */
    @Test
    void aColumnThatPassesGivesBackTheIonsItTook() {
        var r = rig(.2, 0, .1, .1, 0);
        run(r, 3_000, "SOUR_WATER_PASSES");
        assertTrue(r.ops.run(r.unit).last.passing(), () -> r.ops.status(r.unit));
        closes(r);
        double in = -r.tally.at(r.feed)[r.tag("ammonium")], held = r.tags(Port.FEED).total(r.tag("ammonium"));
        double out = r.tags(Port.BOTTOMS).total(r.tag("ammonium")) + r.tally.at(r.bottoms)[r.tag("ammonium")];
        assertEquals(in - held, out, 1e-9 * in, "kg of ammonium");
    }

    /** The saved table holds the ions' part, to the bit. */
    @Test
    void aSaveHoldsTheIonsOfItsTable() {
        var r = rig(3, .1, .1);
        run(r, 3_000, "SOUR_WATER_SAVED");
        var saved = FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(r.world.ledger.snapshot()), r.world.ledger.onlineTick(), k -> r.world.model);
        var again = new EventPathWorld(1, saved, r.world.entries());
        var a = r.ops.run(r.unit).table.solvent();
        var b = again.ledger.column(r.unit).state().table().solvent();
        assertFalse(a.trays().names().isEmpty());
        assertEquals(a.trays().names(), b.trays().names());
        assertTrue(java.util.Arrays.stream(a.ionised()).flatMapToDouble(java.util.Arrays::stream).anyMatch(share -> share > 0));
        assertArrayEquals(a.ionised(), b.ionised());
        assertArrayEquals(a.arriving(), b.arriving());
        assertArrayEquals(a.leaving(), b.leaving());
        assertEquals(a.strong(), b.strong());
    }
}
