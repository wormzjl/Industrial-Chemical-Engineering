package com.wormzjl.icheme.science.flowsheet.unit;

import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.ColumnWater;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnDisplayResult;
import com.wormzjl.icheme.science.column.v3.V3ColumnOutcome;
import com.wormzjl.icheme.science.column.v3.V3ColumnResult;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.column.v3.V3NeuralSeed;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.flowsheet.Board;
import com.wormzjl.icheme.science.flowsheet.Calculation;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFailure;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.flowsheet.WiredUnit;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit.*;

/**
 * The column block's own solve ({@link ColumnUnit}). It keeps the last state, so each pass starts from it, and leaves it on its
 * report, so a run that starts from a steady one starts the column where it ended there (owner 2026-11-04, P2).
 */
final class ColumnBlockSolve implements Calculation.Law {
    /**
     * The feed is flashed to its tray's pressure, which only a solve can say, so it starts at the stream's own and goes round
     * while that moves the feed by more than this (K), at most this often. A stream at its tray's pressure solves once.
     */
    private static final double FEED_TEMPERATURE = .01;
    private static final int FEED_ROUNDS = 3;
    /** Another unit's stripping steam may differ from its row's rate by this share of the larger, the world's steam band, before the column says so (U1b). */
    private static final double STEAM_BAND = .02;
    private static final String FREE_WATER = "free_water";

    /** The ejector's motive steam, the free water it joins, and the heat it gives the condenser (W). */
    private record Ejected(FlowStream steam, FlowStream water, double heat) {
    }

    private final WiredUnit u;
    private final ColumnDoor door;
    private final int components;
    private @Nullable V3NeuralSeed warm;
    /** Whether the trays held water on this run's last pass; null before one, so that a sheet's answer does not hang on the runs before it. */
    private @Nullable Boolean standing;
    /** Whether the last feed brought a solvent's worth of amine to trays that hold oil, which release none of its gas. */
    private boolean unserved;
    /** Whether the trays of the last solve held water, by its feed's flash. */
    private boolean wet;
    /** What the last solve took in, fluid alone: the feed, then the steam rows (WP8a: their tags pool into the products). */
    private List<FlowStream> inlets = List.of();
    /** The basis of the last input solved, on which its profile's fractions stand. */
    private @Nullable V3ComponentBasis basis;
    /** The ions of the feed of water trays as their gases, null for none; {@code joined} is the enthalpy they brought into the last solve (W): what a molecule has dissolved in that feed, for an ion carries none. */
    private com.wormzjl.icheme.science.plant.column.WaterTrays.@Nullable Freed ions;
    private double joined;
    /** With water on the trays, the last solve's answer: its products on the network's basis; null on oil and without a feed. */
    private com.wormzjl.icheme.science.plant.column.SolventColumn.@Nullable Answer answer;
    /** The feed tray's pressure the last solve left (Pa): tray hydraulics march it from the column's own traffic. */
    private double feedTray = Double.NaN;
    /** Each steam row's stage pressure the last solve left (Pa, by stage): its inlet valve throttles to it. */
    private final java.util.Map<Integer, Double> stages = new java.util.HashMap<>();

    ColumnBlockSolve(WiredUnit u, ColumnDoor door) {
        this.u = u;
        this.door = door;
        components = u.thermo().axis().size();
        // Where the column's solve ended in the steady run this one starts from, while its package stands at that revision.
        var left = u.last() == null ? null : u.last().warm();
        if (left != null && left.current(ColumnUnit.catalogFor(u.thermo(), left.seed().input().componentBasis()))) {
            warm = left.seed();
            feedTray = left.feedTray();
            stages.putAll(left.stages());
        }
    }

    /** Leaves where the column now stands on {@code report}, for a run that starts from this one. */
    private void leave(Report report) {
        if (warm != null) report.warm(new Report.Warm(warm, feedTray, stages));
    }

    String condenserHeat() {
        return u.part("condenser heat");
    }

    String drawTemperature(ColumnDoor.Pumparound pumparound) {
        return u.part("draw tray " + pumparound.id());
    }

    /** A wired steam row's stage pressure (Pa) the solve left, which its supply must reach (U1b); minus infinity with no solve. */
    String steamStage(ColumnDoor.Steam row) {
        return u.part("steam stage " + row.id());
    }

    /** The bottoms' temperature (K), which a kettle's steam must be hotter than; minus infinity with no bottoms. */
    String bottomsTemperature() {
        return u.part("bottoms temperature");
    }

    /**
     * The hottest point the kettle's liquid boils at (K): the bottom tray's liquid boiled by the reboiler's duty at its pressure, as
     * the sizing rates the kettle ({@code ColumnSizing.kettleBoiled}, D11 of batch 2026-12-10-test-world-utilities). Its steam must
     * condense above it. Minus infinity with no solve or no liquid on the bottom tray.
     */
    String kettleBoil() {
        return u.part("kettle boil");
    }

    Calculation calculation() {
        var reads = new ArrayList<String>();
        reads.add(u.wire(FEED));
        for (var steam : door.steam()) if (u.wire(steamPort(steam)) != null) reads.add(u.wire(steamPort(steam)));
        if (u.wire(MOTIVE) != null) reads.add(u.wire(MOTIVE));
        var writes = new ArrayList<String>();
        for (String port : ColumnUnit.products(door)) writes.add(u.out(port));
        for (var draw : door.draws()) writes.add(u.out(drawPort(draw)));
        var gives = new ArrayList<String>();
        if (u.wire(CONDENSER_IN) != null) gives.add(condenserHeat());
        for (var pumparound : door.pumparounds()) if (u.wire(pumparoundIn(pumparound)) != null) gives.add(drawTemperature(pumparound));
        if (u.wire(REBOILER_IN) != null) gives.add(reboilerHeat());
        if (u.utilities().feeds().containsKey(REBOILER_IN)) {
            gives.add(bottomsTemperature());
            gives.add(kettleBoil());
        }
        for (var row : door.steam()) if (u.wire(steamPort(row)) != null) gives.add(steamStage(row));
        return new Calculation(u.id(), u.id(), reads, writes, List.of(), gives, Calculation.Kind.BLOCK, this);
    }

    @Override public void solve(Board board, Report report) {
        var thermo = u.thermo();
        var feed = board.stream(u.wire(FEED));
        answer = null;
        if (feed.empty()) {
            inlets = List.of();
            write(board, report, new Products(null), null, 0, 0, SolidInventory.EMPTY, 0);
            leave(report);
            return;
        }
        // Inert particles ride the liquid to the bottoms and change no equilibrium; a crystal that arrives melts into the feed
        // (section 13 of the 2026-11-16 fouling and corrosion plan, owner D6). The solve takes the fluid alone.
        var inert = new Solids(thermo);
        feed = inert.fluid(feed, report);
        double heatIn = 0;
        var supplies = new ArrayList<FlowStream>();
        for (var row : door.steam()) {
            var stream = inert.fluid(steamOf(row, board, report), report);
            supplies.add(stream);
            heatIn += stream.enthalpy();
        }
        ions = null;
        joined = 0;
        var took = new ArrayList<FlowStream>();
        if (Double.isNaN(feedTray)) feedTray = feed.pressure();
        standing = wet = holdsWater(thermo.heated(feed, 0, feedTray));
        if (wet && feed.tags() != null) {
            var model = thermo.tagModel();
            var freed = com.wormzjl.icheme.science.plant.column.WaterTrays.freed(model.aqueous(), feed.tags(), components);
            // From here on they are gas: the feed's tags no longer count them.
            if (!freed.none()) {
                ions = freed;
                took.add(feed.withTags(model.adopt(model.less(feed.tags().kg(), freed.kg()))));
            }
        }
        if (took.isEmpty()) took.add(feed);
        took.addAll(supplies);
        inlets = List.copyOf(took);
        report.start(warm == null ? Report.Start.LEARNED : Report.Start.LAST);
        FlowStream flashed;
        V3ColumnOutcome.Success accepted;
        V3ColumnResult result;
        List<FlowStream> valved;
        int round = 0;
        double moved;
        do {
            flashed = thermo.heated(feed, 0, feedTray);
            valved = valves(supplies);
            var steam = new ArrayList<V3SteamFeedSpec>();
            for (int i = 0; i < valved.size(); i++) steam.add(new V3SteamFeedSpec(door.steam().get(i).stage(), valved.get(i).total(), valved.get(i).temperature()));
            accepted = !wet ? run(flashed, steam, report) : solvent(flashed, steam, valved, inert.held().massKg(), report);
            if (accepted == null) {
                steamChecks(supplies, valved, report);
                clean(board, report, flashed, heatIn, inert);
                return;
            }
            result = accepted.result();
            warm = result.warmSeed().orElse(warm);
            var solved = result.inspection().orElseThrow().nodes();
            feedTray = solved.get(door.feedStage()).pressurePascal();
            for (var row : door.steam()) stages.put(row.stage(), solved.get(row.stage()).pressurePascal());
            moved = Math.abs(thermo.heated(feed, 0, feedTray).temperature() - flashed.temperature());
        } while (moved > FEED_TEMPERATURE && ++round < FEED_ROUNDS);
        if (feed.pressure() < feedTray) report.note(Note.warning(u.id(), "column.inlet_pressure", FEED));
        steamChecks(supplies, valved, report);
        var products = new Products(result);
        frozen(result, products);
        var bottomsState = products.get("bottoms_liquid");
        if (!inert.held().empty() && bottomsState.empty()) throw new FlowsheetFailure("column.solids.no_bottoms");
        // The particles leave at the bottoms' state: the reboiler gives the heat that takes them there from their inlets'.
        double sensible = inert.held().empty() ? 0 : inert.held().moments().enthalpy(bottomsState.temperature(), bottomsState.pressure()) - inert.enthalpy();
        var ejected = ejector(board, report, result, products);
        var ledger = result.dutyLedger().orElseThrow();
        // The condenser's duty is the running column's closure (ColumnSolve.closure) on the block's own streams, which are the
        // world's flashes: what leaves less the feed and the steam, the ejector's motive steam with them (it condenses with the
        // overhead and joins the free water), the reboiler's and the pumparounds' duties. So the block's heat balance closes on
        // the duty it books, and V3's own condenser duty, on its package, stays on the display.
        heatIn += flashed.enthalpy() + joined;
        if (ions != null) {
            double mass = 0;
            for (int i = 0; i < components; i++) mass += ions.moles()[i] * thermo.molarMass(i);
            report.enters(mass, joined);
        }
        double heatOut = 0;
        for (var product : result.streams()) heatOut += products.get(product.streamId()).enthalpy();
        if (ejected != null) {
            heatIn += ejected.steam().enthalpy();
            heatOut += ejected.water().enthalpy() - products.get(condensed()).enthalpy();
        }
        double whole = ColumnSolve.closure(heatOut, heatIn, ledger.reboilerWatts(), ledger.stageHeatTotalWatts()), water = water(result, whole);
        write(board, report, products, ejected, whole, water, inert.held(), sensible);
        report.display(V3ColumnDisplayResult.fromAccepted(accepted));
        leave(report);
        report.reading("condenser", -whole);
        report.reading("condenser_air", water - whole);
        report.reading("condenser_water", -water);
        // A free condenser's coolant, air or tower water, comes in at 25 °C: a receiver there or below it cannot be held (C2).
        if (u.wire(CONDENSER_IN) == null && door.condenserTemperature() <= CoolerUnit.COOLANT) report.note(Note.warning(u.id(), "column.condenser_coolant"));
        report.reading("reboiler", ledger.reboilerWatts() + sensible);
        report.reading("feed_temperature", flashed.temperature());
    }

    /** The product an ejector's condensed steam joins: the free water, or on water trays the distillate, which is water ({@code SplitTable.motive}). */
    private String condensed() {
        return wet ? "distillate_liquid" : FREE_WATER;
    }

    /**
     * The ejector set, null where the top needs none or the condenser vents nothing: its load is the vent, V3's vapour product at the
     * condenser's temperature and pressure. Its steam joins the water the receiver holds ({@link #condensed}) at that product's temperature
     * and pressure, or the condenser's where V3 leaves none, and what it gives up there is the heat the condenser takes from it, so the block's energy
     * closes with it.
     */
    private @Nullable Ejected ejector(Board board, Report report, V3ColumnResult result, Products products) {
        if (!ColumnComponents.ejectorRequired(door.topPressure())) return null;
        var thermo = u.thermo();
        var inspection = result.inspection().orElseThrow();
        var condenser = inspection.nodes().get(0);
        var vent = products.get("overhead_vapor");
        if (vent.empty()) return null;
        var load = thermo.atTemperature(condenser.temperatureKelvin(), condenser.pressurePascal(), vent.amounts(), SolidInventory.EMPTY);
        if (door.ejector().vacuum().pump()) {
            vacuumPump(report, load);
            return null;
        }
        String wire = u.wire(MOTIVE);
        var steam = EjectorUnit.motive(u.id() + "/ejector", "ejector_", thermo, load, wire == null ? null : board.stream(wire), door.ejector().motive(), door.ejector().discharge(), report);
        var free = products.get(condensed());
        double[] amounts = free.amounts();
        for (int i = 0; i < components; i++) amounts[i] += steam.amountsView()[i];
        double kelvin = free.empty() ? condenser.temperatureKelvin() : free.temperature(), pascal = free.empty() ? condenser.pressurePascal() : free.pressure();
        // A distillate of water stands at its boiling point: the steam that condenses into it brings its own heat as water and no new flash of the gases.
        var water = !wet || free.empty() ? thermo.atTemperature(kelvin, pascal, amounts, steam.solids())
                : thermo.atEnthalpy(pascal, free.enthalpy() + thermo.atTemperature(kelvin, pascal, steam.amounts(), steam.solids()).enthalpy(), amounts, kelvin, steam.solids());
        double heat = steam.enthalpy() + free.enthalpy() - water.enthalpy();
        report.reading("ejector_heat", heat);
        return new Ejected(steam, water, heat);
    }

    /**
     * A vacuum pump on the receiver's vapour outlet (batch 2026-11-10-vacuum-pump, owner V5): it takes the vent as it leaves the
     * receiver, after the condenser, so no steam joins the free water and the condenser's duty is the column's own closure. Its model is
     * the smallest that holds the vent with its spare; its shaft power the world's curve's at that suction, to the atmosphere.
     */
    private void vacuumPump(Report report, FlowStream load) {
        double volume = load.state().volume(), pressure = load.pressure();
        var pick = VacuumPumpUnit.pick(door.ejector().vacuum(), pressure, volume);
        if (pick.model() == 0) report.note(Note.warning(u.id(), "vacuum_pump.capacity"));
        var law = pick.law();
        double density = load.mass() / volume, k = u.thermo().model().heatCapacityRatio(load.state());
        report.reading("vacuum_model", pick.model() == 0 ? VacuumPumpUnit.models(pick.type()) : pick.model());
        report.reading("vacuum_stages", pick.type() == com.wormzjl.icheme.science.machine.VacuumPump.Type.LIQUID_RING_TWO_STAGE ? 2 : 1);
        report.reading("vacuum_power", law.shaftPower(volume, 1, density, pressure, k));
        report.reading("vacuum_capacity", law.suction(pressure, 1));
    }

    /**
     * The share of the condenser's {@code whole} duty (W, column sign) its water takes: all of it on an exchanger, none on an air
     * cooler, and on air then water the trim's, the overhead from the split to the receiver, as the world's solve reads it
     * ({@link ColumnSolve#trim}).
     */
    private double water(@Nullable V3ColumnResult result, double whole) {
        var thermo = u.thermo();
        return switch (door.condenser()) {
            case EXCHANGER -> whole;
            case AIR_COOLER, NONE -> 0;
            // Steam over clean water condenses above the split, on the air.
            case AIR_THEN_WATER -> result == null ? 0 : ColumnSolve.trim(thermo.model(), result.inspection().orElseThrow(), java.util.Objects.requireNonNull(basis), thermo.axis(), door.condenserTemperature(), whole, thermo.checkpoint());
        };
    }

    /**
     * V3 on the stream as flashed, its water where the shared rule puts it ({@link ColumnWater#onAxis}, W5 D3 of batch
     * 2026-11-11-aqueous-solvents). On the axis (the feed carries a water-miscible organic): every amount is the feed, an
     * aqueous liquid included, on the list with water; a steam row with a flow is refused, since steam would model that water
     * a second time; a solved liquid that would settle into two is a notice ({@link ColumnWater#settling}). Off the axis: its
     * hydrocarbons are the feed on the list without water, its water a steam feed. A feed holding an aqueous liquid is
     * refused there; water dissolved in the oil joins the steam feed with the vapour's, since V3's free water is immiscible by
     * construction (this rule stays).
     */
    private V3ColumnOutcome.Success run(FlowStream flashed, List<V3SteamFeedSpec> rows, Report report) {
        var thermo = u.thermo();
        double[] amounts = flashed.amounts();
        answer = null;
        String refused = door.refused(false);
        if (refused != null) throw new FlowsheetFailure("column.failed", refused);
        unserved = com.wormzjl.icheme.science.plant.column.WaterTrays.holdsAmine(thermo.axis(), amounts);
        if (unserved) report.note(Note.warning(u.id(), "column.unserved"));
        if (ColumnWater.onAxis(thermo.catalog(), thermo.packageId(), thermo.axis(), amounts)) {
            for (int i = 0; i < rows.size(); i++)
                if (rows.get(i).molarFlowMolPerSecond() > 0) throw new FlowsheetFailure("column.steam_on_axis", door.steam().get(i).id());
            var catalog = ColumnUnit.catalogFor(thermo, true);
            var accepted = run(input(catalog, amounts, flashed.temperature(), List.of()), catalog);
            var settling = ColumnWater.settling(catalog, thermo.model(), accepted.result(), thermo.checkpoint());
            if (!settling.trays().isEmpty()) report.note(Note.warning(u.id(), "column.two_liquids", settling.trayList()));
            if (settling.distillate()) report.note(Note.warning(u.id(), "column.two_liquids_distillate"));
            return accepted;
        }
        var state = flashed.state();
        if (state.labelAmountsView(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.AQUEOUS)[components - 1] > TRACE * flashed.total()) throw new FlowsheetFailure("column.liquid_water");
        double water = amounts[components - 1];
        // What condenses of it has no outlet where all of the condensate goes back.
        if (!door.overhead().parts() && (water > TRACE * flashed.total() || rows.stream().anyMatch(s -> s.molarFlowMolPerSecond() > 0))) throw new FlowsheetFailure("column.failed", com.wormzjl.icheme.science.plant.column.WaterTrays.NO_OUTLET);
        amounts[components - 1] = 0;
        var steam = new ArrayList<>(rows);
        if (water > 0) join(steam, new V3SteamFeedSpec(door.feedStage(), water, flashed.temperature()));
        var catalog = ColumnUnit.catalogFor(thermo, false);
        return run(input(catalog, amounts, flashed.temperature(), steam), catalog);
    }

    /**
     * Water without a gas goes through to the bottoms, as in the running column (S52), at the enthalpy its answer gives; the reboiler and the pumparounds run
     * as set, and the condenser takes what goes round in the steam. {@code heatIn} W came with the live steam.
     */
    private void clean(Board board, Report report, FlowStream flashed, double heatIn, Solids inert) {
        var products = new Products(null);
        var bottoms = products.get("bottoms_liquid");
        double sensible = inert.held().empty() ? 0 : inert.held().moments().enthalpy(bottoms.temperature(), bottoms.pressure()) - inert.enthalpy(), mass = 0;
        for (int i = 0; ions != null && i < components; i++) mass += ions.moles()[i] * u.thermo().molarMass(i);
        if (ions != null) report.enters(mass, joined);
        double whole = ColumnSolve.closure(bottoms.enthalpy(), heatIn + flashed.enthalpy() + joined, door.reboilerDuty(), door.pumparounds().stream().mapToDouble(p -> p.duty()).sum()), water = water(null, whole);
        report.note(Note.warning(u.id(), "column.clean_water"));
        write(board, report, products, null, whole, water, inert.held(), sensible);
        leave(report);
        report.reading("condenser", -whole);
        report.reading("condenser_air", water - whole);
        report.reading("condenser_water", -water);
        report.reading("reboiler", door.reboilerDuty() + sensible);
        report.reading("feed_temperature", flashed.temperature());
    }

    /** Whether the trays hold water on {@code feed}, flashed at its tray's pressure: the choice of this run's last pass holds as a running column's does. */
    private boolean holdsWater(FlowStream feed) {
        var thermo = u.thermo();
        return com.wormzjl.icheme.science.plant.column.WaterTrays.hold(thermo.model(), thermo.packageId(), feed.amounts(), java.util.Objects.requireNonNull(feed.state()), door.condenserTemperature(), standing, thermo.checkpoint());
    }

    /**
     * The column with water on its trays on the feed as flashed ({@link com.wormzjl.icheme.science.plant.column.SolventColumn}), with
     * its ions as gases in it (null for water without a gas, which only {@link #answer} holds), the strong ions and the degraded amine read from the feed's tags, the {@code rows} of its live steam past their {@code valved} inlets, and {@code particles} kg/s of solids.
     */
    private V3ColumnOutcome.@Nullable Success solvent(FlowStream flashed, List<V3SteamFeedSpec> rows, List<FlowStream> valved, double particles, Report report) {
        var thermo = u.thermo();
        double[] amounts = flashed.amounts();
        try {
            if (ions != null) {
                joined = com.wormzjl.icheme.science.plant.column.WaterTrays.on(thermo.axis()).dissolved(thermo.model(), ions, amounts, flashed.temperature(), flashed.pressure());
                for (int i = 0; i < components; i++) amounts[i] += ions.moles()[i];
            }
            var asked = door.solvent(thermo.packageId(), thermo.axis(), amounts, flashed.temperature(), rows);
            double[] charge = com.wormzjl.icheme.science.plant.column.WaterTrays.charges(thermo.tagModel().aqueous(), flashed.tags());
            answer = com.wormzjl.icheme.science.plant.column.SolventColumn.solve(thermo.model(), ColumnUnit.catalogFor(thermo, true), asked, amounts, flashed.enthalpy() + joined, valved.stream().mapToDouble(FlowStream::enthalpy).sum(), charge[0], charge[1],
                    com.wormzjl.icheme.science.plant.column.SolventFoaming.Dirt.of(thermo.tagModel(), flashed.tags(), 1, particles), flashed.pressure(), flashed.temperature(), warm, ColumnUnit.SCREEN, thermo.checkpoint());
        } catch (IllegalArgumentException | com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException refused) {
            throw new FlowsheetFailure("column.failed", String.valueOf(refused.getMessage()));
        }
        if (answer.outcome() == null) return null;
        if (!(answer.outcome() instanceof V3ColumnOutcome.Success success)) throw new FlowsheetFailure("column.failed", ((V3ColumnOutcome.Failure) answer.outcome()).summary());
        basis = success.result().inspection().orElseThrow().input().componentBasis();
        for (var product : answer.products()) if (product.port() == com.wormzjl.icheme.science.plant.column.Port.BOTTOMS) {
            // A solvent is read by what its amine still holds, any other water by its ppm.
            double loading = com.wormzjl.icheme.science.plant.column.WaterTrays.loading(thermo.axis(), product.moles());
            if (!Double.isNaN(loading)) {
                report.reading("loading", loading);
                break;
            }
            // What the water keeps, in all its forms, per kg of it.
            double water = product.moles()[thermo.water()] * thermo.molarMass(thermo.water());
            com.wormzjl.icheme.science.plant.column.WaterTrays.ionising(thermo.axis(), product.moles()).forEach((gas, moles) ->
                    report.reading(ColumnUnit.STRIPPED + gas, moles * thermo.molarMass(thermo.axis().indexOf(gas)) / water));
        }
        var notice = answer.salting() != null ? Note.warning(u.id(), "column.salt", String.valueOf(answer.salting().kelvin()), String.valueOf(answer.salting().point())) : notice(u.id(), answer.notice());
        if (notice != null) report.note(notice);
        return success;
    }

    /** A steam row's stream: what its wire brings, or the door's entries, which enter the sheet as a utility. */
    private FlowStream steamOf(ColumnDoor.Steam row, Board board, Report report) {
        var thermo = u.thermo();
        double pressure = door.pressure(row.stage());
        String wire = u.wire(steamPort(row));
        var wired = wire == null ? null : board.stream(wire);
        if (wired == null || wired.empty()) {
            var entered = thermo.atTemperature(row.temperature(), pressure, thermo.waterAlone(row.flow()), SolidInventory.EMPTY);
            if (wired == null) report.enters(entered.mass(), entered.enthalpy());
            return entered;
        }
        if (wired.amountsView()[thermo.water()] != wired.total()) throw new FlowsheetFailure("column.steam_water", row.id());
        return wired;
    }

    /**
     * Each steam row's supply past its inlet valve (U1b, {@code COOLER_MODEL_PLAN.md} section 8): a wired one throttled at constant
     * enthalpy to its stage's pressure, the solved one once a solve has said, else the door's, so V3 takes it at the valve's outlet
     * temperature and the supply's superheat goes into the column. A supply under that pressure passes as it comes, and the
     * steam check reads it red once the sheet stands. The door's own entries stand at the door's pressure already. Steam wet past
     * the valve is refused.
     */
    private List<FlowStream> valves(List<FlowStream> supplies) {
        var thermo = u.thermo();
        var past = new ArrayList<FlowStream>();
        for (int i = 0; i < supplies.size(); i++) {
            var row = door.steam().get(i);
            var supply = supplies.get(i);
            if (u.wire(steamPort(row)) == null || supply.empty()) {
                past.add(supply);
                continue;
            }
            double stage = stages.getOrDefault(row.stage(), door.pressure(row.stage()));
            var valved = thermo.heated(supply, 0, Math.min(supply.pressure(), stage));
            if (valved.state().liquidWater() > TRACE * valved.total()) throw new FlowsheetFailure("column.steam_wet", row.id());
            past.add(valved);
        }
        return past;
    }

    /**
     * What the inlet valves leave to say (U1b): steam that comes to its valve cooler than its row's temperature enters with a warning,
     * judged at the supply, for the valve's own cooling is the slight change the solver takes up (the owner); steam from another unit
     * more than the world's band off its row's rate enters as it comes, with a warning. What V3 took past the valve is read out. A
     * supply under its stage's pressure is the steam check's, once the sheet stands.
     */
    private void steamChecks(List<FlowStream> supplies, List<FlowStream> valved, Report report) {
        double kilograms = u.thermo().waterMass();
        for (int i = 0; i < supplies.size(); i++) {
            var row = door.steam().get(i);
            var supply = supplies.get(i);
            String port = steamPort(row);
            if (u.wire(port) == null || supply.empty()) continue;
            report.reading("steam_temperature/" + row.id(), valved.get(i).temperature());
            report.reading("steam_pressure/" + row.id(), valved.get(i).pressure());
            if (supply.temperature() < row.temperature()) report.note(Note.warning(u.id(), "column.steam_cool", row.id(), String.valueOf(supply.temperature()), String.valueOf(row.temperature())));
            if (!u.utilities().feeds().containsKey(port) && Math.abs(supply.total() - row.flow()) > STEAM_BAND * Math.max(supply.total(), row.flow()))
                report.note(Note.warning(u.id(), "column.steam_rate", row.id(), String.valueOf(supply.total() * kilograms), String.valueOf(row.flow() * kilograms)));
        }
    }

    /** V3 takes one steam feed a stage, so two on one stage join at their mixed temperature. */
    private static void join(List<V3SteamFeedSpec> steam, V3SteamFeedSpec added) {
        for (int i = 0; i < steam.size(); i++) {
            var there = steam.get(i);
            if (there.stageNumber() != added.stageNumber()) continue;
            double flow = there.molarFlowMolPerSecond() + added.molarFlowMolPerSecond();
            steam.set(i, new V3SteamFeedSpec(there.stageNumber(), flow, (there.molarFlowMolPerSecond() * there.temperatureKelvin() + added.molarFlowMolPerSecond() * added.temperatureKelvin()) / flow));
            return;
        }
        steam.add(added);
    }

    /**
     * The column on {@code catalog}'s package, the network's view of the sheet's compounds ({@code SheetCompounds}), with water
     * or without it ({@link ColumnUnit#catalogFor}): the sheet's axis is its compounds, then water, the last amount, which the
     * caller has moved to the steam where the list has no water. The learned start binds by the feed's own compounds.
     */
    private V3ColumnInput input(com.wormzjl.icheme.science.material.MaterialCatalog catalog, double[] amounts, double temperature, List<V3SteamFeedSpec> steam) {
        var thermo = u.thermo();
        var pack = catalog.requirePackage(thermo.packageId());
        double[] feed = new double[pack.components().size()];
        for (int c = 0; c < feed.length; c++) feed[c] = amounts[thermo.axis().indexOf(pack.components().get(c))];
        try {
            return door.input(pack, feed, temperature, steam);
        } catch (IllegalArgumentException refused) {
            throw new FlowsheetFailure("column.failed", String.valueOf(refused.getMessage()));
        }
    }

    private V3ColumnOutcome.Success run(V3ColumnInput input, com.wormzjl.icheme.science.material.MaterialCatalog catalog) {
        // A warm state on the other list (the feed crossed the water rule's share) is state on another basis: dropped. The solve
        // is the running column's own (ColumnSolve.calculate), which drops a wet seed as well.
        if (warm != null && !warm.input().componentBasis().equals(input.componentBasis())) warm = null;
        basis = input.componentBasis();
        var outcome = ColumnSolve.calculate(input, warm, catalog, ColumnUnit.SCREEN, ColumnSolve.ColdStart.LEARNED, u.thermo().checkpoint());
        if (outcome instanceof V3ColumnOutcome.Success success) return success;
        // An amine on oil trays is the player's to mend before what the solve says of it.
        if (unserved) throw new FlowsheetFailure("column.unserved");
        throw new FlowsheetFailure("column.failed", ((V3ColumnOutcome.Failure) outcome).summary());
    }

    /** What a solve's own {@code said} is on the sheet of column {@code unit}, or null for nothing said. */
    static @Nullable Note notice(String unit, @Nullable String said) {
        return said == null ? null : Note.warning(unit, "column.unsettled");
    }

    /**
     * The outlets and links of {@code products}' solve, or of no flow. Free sides book their heat here, because only a solved column has any.
     * The condenser's duty is {@code condenser} (W, column sign, the closure); its water side takes {@code water} of it, and the air
     * the rest. The bottoms carry {@code solids}, the inert particles of the inlets, and the reboiler's duty holds {@code sensible}
     * (W), the heat that takes them from their inlets' state to the bottoms'.
     */
    private void write(Board board, Report report, Products products, @Nullable Ejected ejected, double condenser, double water,
                       SolidInventory solids, double sensible) {
        var result = products.result;
        var ports = new ArrayList<>(List.of(OVERHEAD, DISTILLATE, WATER, BOTTOMS));
        var streams = new ArrayList<>(List.of(products.get("overhead_vapor"), ejected != null && wet ? ejected.water() : products.get("distillate_liquid"),
                ejected != null && !wet ? ejected.water() : products.get(FREE_WATER), products.get("bottoms_liquid", solids)));
        for (var draw : door.draws()) {
            ports.add(drawPort(draw));
            streams.add(products.get(String.format(Locale.ROOT, "side_liquid_tray_%02d", draw.tray())));
        }
        // The tags: what the feed, the steam and an ejector's motive steam brought, in the world's order: the bottom's records
        // in the sump (WP8c, BottomSite), the acid and base gases split on the sour water at the top (WP8b, TopSplit), the
        // rest into the products by the running column's rule (TagSplit, WP8a), a dissolved tag to the bottoms.
        var took = new ArrayList<>(inlets);
        if (ejected != null && !wet) took.add(ejected.steam());
        var bottom = com.wormzjl.icheme.science.flowsheet.SheetReactions.bottom(u.thermo(), com.wormzjl.icheme.science.flowsheet.SheetTags.mix(u.thermo(), took), streams, 3, door.diameter(), report);
        if (bottom.bottoms() != streams.get(3)) {
            report.leaves(0, streams.get(3).enthalpy() - bottom.bottoms().enthalpy());
            streams.set(3, bottom.bottoms());
        }
        var table = result == null || answer == null ? null : answer.table();
        var tagged = !wet ? com.wormzjl.icheme.science.flowsheet.SheetTags.top(u.thermo(), bottom.pooled(), streams, report)
                : com.wormzjl.icheme.science.flowsheet.SheetTags.water(u.thermo(), bottom.pooled(), streams, report, table,
                table == null ? new int[0] : new int[] {-1, table.product(com.wormzjl.icheme.science.plant.column.Port.DISTILLATE, 0), -1, table.product(com.wormzjl.icheme.science.plant.column.Port.BOTTOMS, 0)}, 3);
        // What the ejector's steam carries goes with it: on water trays it meets none of what they hold.
        if (ejected != null && wet && ejected.steam().tags() != null) {
            var held = tagged.get(1).tags();
            tagged = new ArrayList<>(tagged);
            tagged.set(1, tagged.get(1).withTags(held == null ? ejected.steam().tags() : held.plus(ejected.steam().tags())));
        }
        var written = ColumnUnit.products(door);
        for (int k = 0; k < 4; k++) if (written.contains(ports.get(k))) u.write(board, report, ports.get(k), tagged.get(k));
        var bottoms = tagged.get(3);
        if (u.wire(REBOILER_IN) != null) board.link(reboilerHeat(), -(door.reboilerDuty() + sensible));
        if (u.utilities().feeds().containsKey(REBOILER_IN)) {
            board.link(bottomsTemperature(), bottoms.empty() ? Double.NEGATIVE_INFINITY : bottoms.temperature());
            board.link(kettleBoil(), boil(result, sensible));
        }
        for (var row : door.steam()) if (u.wire(steamPort(row)) != null) board.link(steamStage(row), result == null ? Double.NEGATIVE_INFINITY : stages.getOrDefault(row.stage(), Double.NEGATIVE_INFINITY));
        for (int k = 4; k < ports.size(); k++) u.write(board, report, ports.get(k), tagged.get(k));
        // Clean water passes with the duties set, no solve's.
        boolean ran = result != null || answer != null;
        double reboiler = result == null ? door.reboilerDuty() : result.dutyLedger().orElseThrow().reboilerWatts();
        if (u.wire(CONDENSER_IN) != null) {
            board.link(condenserHeat(), -water);
            if (ran && condenser != water) report.duty(condenser - water);
        } else if (ran) report.duty(condenser);
        if (ran && u.wire(REBOILER_IN) == null) report.duty(reboiler + sensible);
        for (var pumparound : door.pumparounds()) {
            if (u.wire(pumparoundIn(pumparound)) != null) board.link(drawTemperature(pumparound), result == null ? Double.POSITIVE_INFINITY : result.inspection().orElseThrow().nodes().get(pumparound.drawTray()).temperatureKelvin());
            else if (ran) report.duty(pumparound.duty());
        }
    }

    /**
     * One solve's published streams through the world's flash, on the sheet's axis: each flashed where it is first read, once
     * (batch 2026-12-23-codebase-optimization). A stream the column does not make, or any of no solve, carries no flow.
     */
    private final class Products {
        private final @Nullable V3ColumnResult result;
        private final java.util.Map<String, FlowStream> flashed = new java.util.HashMap<>();

        Products(@Nullable V3ColumnResult result) {
            this.result = result;
        }

        FlowStream get(String id) {
            var held = flashed.get(id);
            if (held == null) flashed.put(id, held = flash(id, SolidInventory.EMPTY));
            return held;
        }

        /** {@link #get(String)} carrying {@code solids} at its state. */
        FlowStream get(String id, SolidInventory solids) {
            if (solids.empty()) return get(id);
            // On water trays the product stands in the phase the column gave it, and the particles beside it.
            var held = answer != null ? get(id) : null;
            return held == null ? flash(id, solids) : held.empty() ? held : u.thermo().at(java.util.Objects.requireNonNull(held.state()).withSolids(solids));
        }

        private FlowStream flash(String id, SolidInventory solids) {
            if (answer != null) {
                for (var product : answer.products())
                    if (ColumnBlockSolve.this.port(id).equals(switch (product.port()) {
                        case OFF_GAS -> OVERHEAD;
                        case DISTILLATE -> DISTILLATE;
                        default -> BOTTOMS;
                    }))
                        return product.state() != null ? u.thermo().at(product.state()) : u.thermo().atEnthalpy(product.pressure(), product.enthalpy(), product.moles(), product.temperature(), solids);
                return FlowStream.empty(components);
            }
            if (result != null) for (var stream : result.streams())
                if (stream.streamId().equals(id)) return ColumnBlockSolve.flash(u.thermo(), stream, solids);
            return FlowStream.empty(components);
        }
    }

    /** A V3 product through the world's flash, on the sheet's axis, carrying {@code solids} at its state. */
    static FlowStream flash(com.wormzjl.icheme.science.flowsheet.FlowThermo thermo, com.wormzjl.icheme.science.column.v3.V3ColumnStreamProperties stream,
                            SolidInventory solids) {
        return thermo.atTemperature(stream.temperatureKelvin(), stream.pressurePascal(), amounts(thermo, stream), solids);
    }

    /** {@link #kettleBoil}'s temperature on {@code result}, its reboiler giving the ledger's duty and {@code sensible} W. */
    private double boil(@Nullable V3ColumnResult result, double sensible) {
        if (result == null) return Double.NEGATIVE_INFINITY;
        var inspection = result.inspection().orElseThrow();
        var feed = com.wormzjl.icheme.science.flowsheet.sizing.ColumnSizing.kettleFeed(u.thermo(), inspection.input(), inspection.nodes());
        if (feed.empty()) return Double.NEGATIVE_INFINITY;
        double duty = result.dutyLedger().orElseThrow().reboilerWatts() + sensible;
        return com.wormzjl.icheme.science.flowsheet.sizing.ColumnSizing.kettleBoiled(u.thermo(), inspection.input(), inspection.nodes(), feed, duty).temperature();
    }

    /** A V3 product's amounts on the sheet's axis. */
    static double[] amounts(com.wormzjl.icheme.science.flowsheet.FlowThermo thermo, com.wormzjl.icheme.science.column.v3.V3ColumnStreamProperties stream) {
        var axis = thermo.axis();
        double[] amounts = new double[axis.size()];
        for (var fraction : stream.moleFractions()) add(amounts, axis, fraction.componentId(), fraction.moleFraction(), stream.molarFlowMolPerSecond());
        return amounts;
    }

    /** The heat the wired reboiler's side gives the column, W (side sign): the door's duty and the particles' sensible heat. */
    String reboilerHeat() {
        return u.part("reboiler heat");
    }

    /**
     * Refuses a solve whose product or coldest tray holds a crystal at its solved state, on the sheet's thermo (owner D6): a
     * compound solidifies in the column ({@link ColumnSolve#frozen}, {@link ColumnSolve#coldestTray}).
     */
    private void frozen(V3ColumnResult result, Products products) {
        double tested = frozen(u.thermo(), result.streams(), stream -> products.get(stream.streamId()), this::port);
        var cold = result.inspection().map(i -> ColumnSolve.coldestTray(u.thermo().model(), i, tested, u.thermo().checkpoint())).orElse(null);
        if (cold != null) throw failure(cold.compound(), cold.node(), cold.temperature(), cold.solid().crystal());
    }

    /**
     * {@link #frozen(V3ColumnResult, Products)} on {@code streams}, each at the state {@code flashed} gives it ({@link #flash})
     * and named by the port {@code port} gives its V3 id: the coldest stream tested, K ({@code +infinity} for none).
     */
    static double frozen(com.wormzjl.icheme.science.flowsheet.FlowThermo thermo, List<com.wormzjl.icheme.science.column.v3.V3ColumnStreamProperties> streams,
                         java.util.function.Function<com.wormzjl.icheme.science.column.v3.V3ColumnStreamProperties, FlowStream> flashed,
                         java.util.function.UnaryOperator<String> port) {
        double tested = Double.POSITIVE_INFINITY;
        for (var stream : streams) {
            var state = flashed.apply(stream);
            if (state.empty()) continue;
            tested = Math.min(tested, state.temperature());
            var solid = ColumnSolve.frozen(thermo.model(), state.temperature(), state.pressure(), state.amountsView(), state.enthalpy(), thermo.checkpoint());
            if (solid != null) throw failure(solid.compound(), port.apply(stream.streamId()), state.temperature(), solid.crystal());
        }
        return tested;
    }

    /** {@code column.frozen}: the compound, where it solidifies (a port or "tray n"), the temperature there, K, and the crystal. */
    static FlowsheetFailure failure(String compound, String node, double temperature, String crystal) {
        return new FlowsheetFailure("column.frozen", compound, node, String.format(Locale.ROOT, "%.1f", temperature), crystal);
    }

    /** The sheet's port a V3 product leaves by. */
    private String port(String streamId) {
        return switch (streamId) {
            case "overhead_vapor" -> OVERHEAD;
            case "distillate_liquid" -> DISTILLATE;
            case FREE_WATER -> WATER;
            case "bottoms_liquid" -> BOTTOMS;
            default -> {
                for (var draw : door.draws()) if (streamId.equals(String.format(Locale.ROOT, "side_liquid_tray_%02d", draw.tray()))) yield drawPort(draw);
                yield streamId;
            }
        };
    }

    /**
     * The inert particles of the column's inlets and the crystals they melt (section 13 of the 2026-11-16 fouling and corrosion
     * plan): what a stream's solids hold leaves it, the particles held for the bottoms with the enthalpy they came in with, each
     * crystal's mass as its compound's moles. A crystal's true energy is its stored sensible enthalpy and its offset
     * ({@code SolidMaterialCatalog.Crystal#energyOffset}); a stream's enthalpy holds only the stored part, so the offset is booked
     * as it melts and the sheet's heat balance stands on the energy the solve takes.
     */
    static final class Solids {
        private final com.wormzjl.icheme.science.flowsheet.FlowThermo thermo;
        private SolidInventory held = SolidInventory.EMPTY;
        private double enthalpy;

        Solids(com.wormzjl.icheme.science.flowsheet.FlowThermo thermo) {
            this.thermo = thermo;
        }

        SolidInventory held() {
            return held;
        }

        /** The enthalpy the held particles came in with, J/s. */
        double enthalpy() {
            return enthalpy;
        }

        /** {@code stream} without its solids: its particles held, its crystals melted into it. */
        FlowStream fluid(FlowStream stream, Report report) {
            var solids = stream.solids();
            if (solids.empty()) return stream;
            double t = stream.temperature(), p = stream.pressure();
            var inert = solids.withoutCrystals();
            held = held.plus(inert);
            enthalpy += inert.moments().enthalpy(t, p);
            double[] amounts = stream.amounts();
            double energy = stream.enthalpy() - inert.moments().enthalpy(t, p), offset = 0;
            for (var population : solids.crystals()) {
                var crystal = population.material().crystal();
                int c = thermo.axis().indexOf(crystal.component());
                if (c < 0) c = thermo.place(crystal.component());
                if (c < 0) throw new FlowsheetFailure("column.failed", crystal.component());
                amounts[c] += population.massKg() / thermo.model().molecularWeight(c);
                offset += population.massKg() * crystal.energyOffset();
            }
            if (offset != 0) report.enters(0, offset);
            return thermo.atEnthalpy(p, energy + offset, amounts, t, SolidInventory.EMPTY, stream.tags());
        }
    }
}
