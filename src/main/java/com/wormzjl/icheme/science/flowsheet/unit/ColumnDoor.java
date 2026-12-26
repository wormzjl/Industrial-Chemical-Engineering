package com.wormzjl.icheme.science.flowsheet.unit;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3FeedSpec;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.column.v3.V3SideDrawSpec;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3ColumnTemplate;
import com.wormzjl.icheme.science.column.v3.V3PumparoundSpec;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnService;
import com.wormzjl.icheme.science.plant.column.SolventService;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.Overhead;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFailure;
import com.wormzjl.icheme.science.flowsheet.Members;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * A column's door as a sheet holds it (batch 2026-11-02-process-simulator, plan sections 3.3 and 3.11): the calculator's Column
 * page, less the feed, which comes down the Feed line, with each row under its own id. A port names a row by that id, so removing
 * one row moves no other row's wires. Pressures, temperatures and flows are SI, and a duty keeps the column's sign: positive adds
 * heat to it, so a pumparound's is negative.
 *
 * @param condenser      what condenses the overhead; an exchanger has a cooling pair, an air cooler none, air then water a pair on its
 *                       water trim
 * @param condenserDrop  the drop across the condenser's cold side (Pa)
 * @param reboilerDrop   the drop across the kettle's tube side (Pa)
 * @param units          how many identical units stand in parallel on the condenser, the kettle and each pumparound's cooler
 *                       (S3b): {@code condenser_units}, {@code kettle_units}, {@code trim_units} (C2) and a pumparound row's
 *                       {@code units}, 1 where absent
 * @param ejector        the ejector on the vapour line where the top is under ambient pressure (W10): {@code ejector_discharge} and
 *                       {@code ejector_motive}, the tile's defaults where absent; or, by {@code vacuum} (batch 2026-11-10-vacuum-pump),
 *                       a vacuum pump on the receiver's vapour outlet, which takes only the vent and no steam
 * @param service        what the column runs on (batch 2026-12-25-amine-absorption), {@code service} by name, hydrocarbon where
 *                       absent. In amine service all of the condensate goes back, and {@code reflux} is not read
 *
 * <p>A column without a condenser ({@code NONE}) is an absorber: a solvent comes down its own line onto the top tray and the feed, a
 * gas, enters under the last one. The door then has no condenser temperature, reflux, reboiler, draw, steam or pumparound: the change to
 * no condenser removes them from the sheet.</p>
 */
public record ColumnDoor(String assayId, int stages, int feedStage, double topPressure, double stageDrop, double diameter,
                         double condenserTemperature, double reflux, double reboilerDuty, ColumnComponents.Condenser condenser, double condenserDrop, double reboilerDrop,
                         List<Draw> draws, List<Steam> steam, List<Pumparound> pumparounds, ColumnComponents.Units units, Ejector ejector, ColumnComponents.Exchangers exchangers, ColumnService service) {
    public ColumnDoor(String assayId, int stages, int feedStage, double topPressure, double stageDrop, double diameter,
                         double condenserTemperature, double reflux, double reboilerDuty, ColumnComponents.Condenser condenser, double condenserDrop, double reboilerDrop,
                         List<Draw> draws, List<Steam> steam, List<Pumparound> pumparounds, ColumnComponents.Units units, Ejector ejector) {
        this(assayId,stages,feedStage,topPressure,stageDrop,diameter,condenserTemperature,reflux,reboilerDuty,condenser,condenserDrop,reboilerDrop,draws,steam,pumparounds,units,ejector,ColumnComponents.Exchangers.STANDARD,ColumnService.HYDROCARBON);
    }

    /** A side draw on {@code tray} (mol/s). */
    public record Draw(String id, int tray, double flow) {
    }

    /** A steam feed into {@code stage} (mol/s, K), which a wired Steam port replaces. */
    public record Steam(String id, int stage, double flow, double temperature) {
    }

    /**
     * The ejector's discharge pressure and its motive steam's (Pa), as the ejector tile's door sets them; and what holds the
     * vacuum: the ejector, or a vacuum pump on the receiver's vapour outlet, which leaves the two pressures unused.
     */
    public record Ejector(double discharge, double motive, ColumnComponents.Vacuum vacuum) {
        public Ejector(double discharge, double motive) {
            this(discharge, motive, ColumnComponents.Vacuum.EJECTOR);
        }

        public Ejector {
            java.util.Objects.requireNonNull(vacuum, "vacuum");
        }
    }

    /** The setting of what the column runs on, a {@link ColumnService} by name; hydrocarbon where absent. */
    public static final String SERVICE = "service";

    /** What the column with settings {@code p} runs on: the one reader of {@link #SERVICE}, a name in any case; null for a name that is no service. */
    public static @Nullable ColumnService serviceOf(Params p) {
        String name = p.text(SERVICE, ColumnService.HYDROCARBON.name());
        for (var service : ColumnService.values()) if (service.name().equalsIgnoreCase(name)) return service;
        return null;
    }

    private static ColumnService service(Params p) {
        var service = serviceOf(p);
        if (service == null) throw new FlowsheetFailure("unit.setting", SERVICE);
        return service;
    }

    /** The setting of what holds the vacuum, a {@link ColumnComponents.Vacuum} by name; the ejector where absent. */
    public static final String VACUUM = "vacuum";

    private static ColumnComponents.Vacuum vacuum(Params p) {
        try {
            return ColumnComponents.Vacuum.valueOf(p.text(VACUUM, ColumnComponents.Vacuum.EJECTOR.name()).toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new FlowsheetFailure("unit.setting", VACUUM);
        }
    }

    /** The settings of the ejector's two pressures. */
    public static final String EJECTOR_DISCHARGE = "ejector_discharge", EJECTOR_MOTIVE = "ejector_motive";

    /**
     * A pumparound; {@code drop} is its cooler's cold side (Pa). {@code cooler} is what cools it (steam generation batch, plan
     * section 3.5): an exchanger, or a kettle in steam service whose drum stands at {@code steamPressure}, Pa absolute (the row's
     * {@code cooler} by name and {@code steam_pressure}; an exchanger and {@link #STEAM_PRESSURE} where absent).
     */
    public record Pumparound(String id, int returnTray, int drawTray, double duty, V3PumparoundSpec.Split split, double drop, ColumnComponents.CoolerKind cooler, double steamPressure) {
        public Pumparound {
            java.util.Objects.requireNonNull(cooler, "cooler");
        }
        /** A pumparound cooled by an exchanger. */
        public Pumparound(String id, int returnTray, int drawTray, double duty, V3PumparoundSpec.Split split, double drop) {
            this(id, returnTray, drawTray, duty, split, drop, ColumnComponents.CoolerKind.EXCHANGER, STEAM_PRESSURE);
        }
        /** Whether a kettle in steam service cools it. */
        public boolean kettle() {
            return cooler == ColumnComponents.CoolerKind.KETTLE;
        }
    }

    /** A pumparound kettle's drum pressure where its row states none, Pa absolute: the 10 bar class (plan section 3.5). */
    public static final double STEAM_PRESSURE = 10e5;
    /** A pumparound row's settings: what cools it, and a kettle's drum pressure. */
    public static final String COOLER = "cooler", STEAM = "steam_pressure";

    /** This column on a feed: {@code flows} on {@code pack}'s components, mol/s. A column's steam stands as its rows set it. */
    public V3ColumnInput input(MaterialCatalog.Package pack, double[] flows, double temperature) {
        return input(pack, flows, temperature, steam.stream().map(s -> new V3SteamFeedSpec(s.stage(), s.flow(), s.temperature())).toList());
    }

    /** This column on a feed, with the steam a wired port brings joined to {@code steam}. */
    public V3ColumnInput input(MaterialCatalog.Package pack, double[] flows, double temperature, List<V3SteamFeedSpec> steam) {
        return new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, pack.id(), assayId.isEmpty() ? pack.id() : assayId, new V3ComponentBasis(pack.components()), flows, temperature, stages, feedStage, topPressure, stageDrop,
                specifications(), draws.stream().map(d -> new V3SideDrawSpec(d.tray(), d.flow())).toList(), steam, coolers(), diameter);
    }

    /** {@link #solvent(String, List, double[], double, List)} with a sour water's live steam as its rows set it. */
    public V3ColumnInput solvent(String packageId, List<String> axis, double[] flows, double temperature) {
        return solvent(packageId, axis, flows, temperature, steam.stream().map(s -> new V3SteamFeedSpec(s.stage(), s.flow(), s.temperature())).toList());
    }

    /**
     * This column on a feed of {@code flows}, mol/s on {@code axis}, water among them, as its service solves it: on the apparent
     * compounds of an amine solvent, or of a sour water whose ions the flows count as gases, with its chemistry.
     *
     * @param steam a sour water's live steam as its port brings it
     * @throws IllegalArgumentException the refusal a player reads: a feed that does not fit the service, a draw, a steam row or a steam ejector it does not take
     */
    public V3ColumnInput solvent(String packageId, List<String> axis, double[] flows, double temperature, List<V3SteamFeedSpec> steam) {
        if (service == ColumnService.HYDROCARBON) throw new IllegalStateException("A column in " + service + " service");
        String refused = service.refuses(!draws.isEmpty(), this.steam.stream().anyMatch(s -> s.stage() <= stages), this.steam.stream().anyMatch(s -> s.stage() > stages), true, topPressure, ejector.vacuum());
        if (refused != null) throw new IllegalArgumentException(refused);
        var request = service == ColumnService.AMINE ? SolventService.request(axis, flows) : com.wormzjl.icheme.science.plant.column.SourWaterService.request(axis, flows);
        return new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, packageId, assayId.isEmpty() ? packageId : assayId, request.basis(), request.flows(), temperature, stages, feedStage, topPressure, stageDrop,
                specifications(), List.of(), steam, coolers(), diameter).withChemistry(request.chemistry());
    }

    /**
     * This absorber on a gas and a solvent, mol/s on {@code axis}, water among them: in amine service on the apparent compounds of
     * both with the solvent's chemistry, else on the package's compounds, whose water its trays do not dissolve.
     *
     * @throws IllegalArgumentException the refusal a player reads: a solvent that holds no amine, or more than one
     */
    public V3ColumnInput absorber(String packageId, List<String> axis, double[] gas, double gasKelvin, double[] solvent, double solventKelvin) {
        if (!absorber()) throw new IllegalStateException("A column with a condenser");
        V3Chemistry chemistry = null;
        double[] up = gas, down = solvent;
        boolean[] others = new boolean[axis.size()];
        if (service == ColumnService.AMINE) {
            var held = new SolventService(SolventService.amineOf(axis, solvent, "solvent"), axis);
            chemistry = new V3Chemistry(held.amineId(), 0);
            up = held.apparent(gas);
            down = held.apparent(solvent);
            others = held.others(axis);
        }
        double least = com.wormzjl.icheme.science.plant.column.DriftBands.NEW_COMPONENT, rate = java.util.Arrays.stream(gas).sum() * least, lean = java.util.Arrays.stream(solvent).sum() * least;
        var ids = new ArrayList<String>();
        var rising = new ArrayList<Double>();
        var falling = new ArrayList<Double>();
        for (int i = 0; i < axis.size(); i++) {
            if (others[i] || !(up[i] > rate || down[i] > lean) || chemistry == null && axis.get(i).equals(com.wormzjl.icheme.science.plant.column.ColumnWater.WATER)) continue;
            ids.add(axis.get(i));
            rising.add(up[i]);
            falling.add(down[i]);
        }
        return new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, packageId, assayId.isEmpty() ? packageId : assayId, new V3ComponentBasis(ids), falling.stream().mapToDouble(Double::doubleValue).toArray(), solventKelvin,
                stages, 1, topPressure, stageDrop, specifications(), List.of(), List.of(), List.of(), diameter, 0, chemistry, List.of(new V3FeedSpec(stages + 1, gasKelvin, rising)));
    }

    private List<V3PumparoundSpec> coolers() {
        return pumparounds.stream().map(p -> new V3PumparoundSpec(p.returnTray(), p.drawTray(), p.duty(), p.split())).toList();
    }

    /** What stands on the column's top. */
    public Overhead overhead() {
        return Overhead.of(condenser, service);
    }

    /** Whether the column is an absorber. */
    public boolean absorber() {
        return condenser == ColumnComponents.Condenser.NONE;
    }

    /** The number a player reads for node {@code node}: the condenser is tray 1, and an absorber, which has none, counts from its top tray. */
    public int number(int node) {
        return absorber() ? node : node + 1;
    }

    /** The node a player means by tray {@code number}. */
    public int node(int number) {
        return absorber() ? number : number - 1;
    }

    /** The first node that is a tray to a player, and the last: the condenser's and the sump's count, an absorber's ends do not. */
    public int first() {
        return absorber() ? 1 : 0;
    }

    public int last() {
        return absorber() ? stages : stages + 1;
    }

    private static ColumnDoor absorber(Params p) {
        if (!service(p).absorbs()) throw new FlowsheetFailure("unit.setting", SERVICE);
        int stages = (int) p.number("stages");
        return new ColumnDoor(p.text("assay", ""), stages, stages + 1, p.number("top_pressure"), p.number("stage_drop"), p.number("diameter", 0), 0, 0, 0, ColumnComponents.Condenser.NONE, 0, 0,
                List.of(), List.of(), List.of(), ColumnComponents.Units.ONE, new Ejector(EjectorUnit.DISCHARGE_PRESSURE, EjectorUnit.MOTIVE_PRESSURE), ColumnComponents.Exchangers.STANDARD, service(p));
    }

    public static ColumnDoor of(Params p) {
        if (condenser(p) == ColumnComponents.Condenser.NONE) return absorber(p);
        var ids = new HashSet<String>();
        var draws = new ArrayList<Draw>();
        for (var row : p.rows("draws")) draws.add(new Draw(id(row, "draw", ids), (int) row.number("tray"), row.number("flow")));
        var steam = new ArrayList<Steam>();
        for (var row : p.rows("steam")) steam.add(new Steam(id(row, "steam", ids), (int) row.number("stage"), row.number("flow"), row.number("temperature")));
        var pumparounds = new ArrayList<Pumparound>();
        var coolers = new ArrayList<Integer>();
        for (var row : p.rows("pumparounds")) {
            pumparounds.add(new Pumparound(id(row, "pa", ids), (int) row.number("return_tray"), (int) row.number("draw_tray"), row.number("duty"), split(row), row.number("drop", 0),
                    cooler(row), steamPressure(row)));
            coolers.add(units(row, UNITS));
        }
        var service = service(p);
        return new ColumnDoor(p.text("assay", ""), (int) p.number("stages"), (int) p.number("feed_stage"), p.number("top_pressure"), p.number("stage_drop"), p.number("diameter", 0),
                p.number("condenser_temperature"), Overhead.of(condenser(p), service).parts() ? p.number("reflux") : p.number("reflux", 0), p.number("reboiler_duty"), condenser(p), p.number("condenser_drop", 0), p.number("reboiler_drop", 0), draws, steam, pumparounds,
                new ColumnComponents.Units(units(p, CONDENSER_UNITS), units(p, KETTLE_UNITS), coolers, units(p, TRIM_UNITS)),
                new Ejector(p.number(EJECTOR_DISCHARGE, EjectorUnit.DISCHARGE_PRESSURE), p.number(EJECTOR_MOTIVE, EjectorUnit.MOTIVE_PRESSURE), vacuum(p)),readExchangers(p.json()),service);
    }

    /**
     * The settings that hold the member counts: the door's three and a pumparound row's own. {@code trim_units} is an air-then-water
     * condenser's water trim shells (C2), 1 where absent; with that condenser {@code condenser_units} counts its air cooler's banks.
     */
    public static final String CONDENSER_UNITS = "condenser_units", KETTLE_UNITS = "kettle_units", TRIM_UNITS = "trim_units", UNITS = "units";

    /** A member count: 1 where absent, a whole number from 1 to {@link ColumnComponents#MAX_UNITS}, else refused by name. */
    private static int units(Params p, String key) {
        double n = p.number(key, 1);
        if (n != Math.rint(n) || n < 1 || n > ColumnComponents.MAX_UNITS) throw new FlowsheetFailure("unit.setting", key);
        return (int) n;
    }

    /**
     * The components a Save design names: the condenser and the counts. The design names no pump kind (batch
     * 2026-11-03-rotating-machinery, D42): every pump is standard, and the assembly takes either kind in its slot.
     */
    public ColumnComponents.Choices choices() {
        return new ColumnComponents.Choices(condenser, ColumnComponents.Pump.STANDARD, List.of(), units,exchangers,ejector.vacuum(),
                pumparounds.stream().map(Pumparound::cooler).toList()).fit(pumparounds.size()).withService(service);
    }

    private static ColumnComponents.Exchangers readExchangers(JsonObject json) {
        if(!json.has("exchangers"))return ColumnComponents.Exchangers.STANDARD;
        var p=new Params(json.getAsJsonObject("exchangers"));var coolers=new ArrayList<com.wormzjl.icheme.science.equipment.ExchangerType>();
        if(p.json().has("coolers"))for(var value:p.json().getAsJsonArray("coolers"))coolers.add(com.wormzjl.icheme.science.equipment.ExchangerType.valueOf(value.getAsString()));
        return new ColumnComponents.Exchangers(com.wormzjl.icheme.science.equipment.ExchangerType.valueOf(p.text("condenser","STANDARD")),com.wormzjl.icheme.science.equipment.ExchangerType.valueOf(p.text("trim","STANDARD")),coolers);
    }
    public static void writeExchangers(JsonObject json,ColumnComponents.Exchangers types) {
        var fields=new JsonObject();fields.addProperty("condenser",types.condenser().name());fields.addProperty("trim",types.trim().name());
        var coolers=new JsonArray();for(var type:types.coolers())coolers.add(type.name());fields.add("coolers",coolers);json.add("exchangers",fields);
    }
    /** Keeps one member's selected configuration in the column design that its constructor will import. */
    public static void exchanger(JsonObject json,String member,com.wormzjl.icheme.science.equipment.ExchangerType type) {
        var door=of(new Params(json));var previous=door.exchangers().fit(door.pumparounds().size());var types=previous;
        if(member.equals("condenser"))types=types.withCondenser(type);
        else if(member.equals(Members.TRIM))types=types.withTrim(type);
        else {
            var pa=Members.Pumparound.of(member);
            if(pa==null||!pa.part().equals(Members.COOLER))return;
            for(int i=0;i<door.pumparounds().size();i++)if(door.pumparounds().get(i).id().equals(pa.pumparound()))types=types.withCooler(i,type);
        }
        if(!types.equals(previous))writeExchangers(json,types);
    }

    /** A pumparound row's cooler by name: an exchanger where absent; another name is refused by its setting. */
    private static ColumnComponents.CoolerKind cooler(Params row) {
        try {
            return ColumnComponents.CoolerKind.valueOf(row.text(COOLER, ColumnComponents.CoolerKind.EXCHANGER.name()).toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new FlowsheetFailure("unit.setting", COOLER);
        }
    }

    /** A pumparound kettle's drum pressure, Pa absolute: {@link #STEAM_PRESSURE} where absent; above 0 and at most the drum's top set, else refused. */
    private static double steamPressure(Params row) {
        double p = row.number(STEAM, STEAM_PRESSURE);
        if (!(p > 0) || p > com.wormzjl.icheme.science.fluid.network.BoilerLaws.MAX_SET) throw new FlowsheetFailure("unit.setting", STEAM);
        return p;
    }

    private static String id(Params row, String kind, HashSet<String> ids) {
        String id = row.text("id", "");
        if (id.isEmpty() || !ids.add(kind + "/" + id)) throw new FlowsheetFailure("column.row_id", kind, id);
        return id;
    }

    private static V3PumparoundSpec.Split split(Params row) {
        try {
            return V3PumparoundSpec.Split.valueOf(row.text("split", V3PumparoundSpec.Split.RETURN_TRAY.name()));
        } catch (IllegalArgumentException unknown) {
            throw new FlowsheetFailure("unit.setting", "split");
        }
    }

    private static ColumnComponents.Condenser condenser(Params p) {
        try {
            return ColumnComponents.Condenser.valueOf(p.text("condenser", ColumnComponents.Choices.DEFAULT.condenser().name()));
        } catch (IllegalArgumentException unknown) {
            throw new FlowsheetFailure("unit.setting", "condenser");
        }
    }

    /** The door a calculator's input fills in, its rows numbered from 1 in the input's order: the feed stays behind. */
    public static Params from(V3ColumnInput input, ColumnComponents.Condenser condenser) {
        String beyond = ColumnService.beyond(input);
        if (beyond != null) throw new IllegalArgumentException("The column's door has no " + beyond);
        var door = new JsonObject();
        door.addProperty("assay", input.assayId());
        door.addProperty("stages", input.stageCount());
        door.addProperty("feed_stage", input.absorber() ? Math.max(1, input.stageCount() / 2) : input.feedStageNumber());
        door.addProperty("top_pressure", input.topPressurePascal());
        door.addProperty("stage_drop", input.stagePressureDropPascal());
        door.addProperty("diameter", input.columnDiameterMetres());
        door.addProperty("condenser", (input.absorber() ? ColumnComponents.Condenser.NONE : condenser).name());
        if (ColumnService.of(input) != ColumnService.HYDROCARBON) door.addProperty(SERVICE, ColumnService.of(input).name());
        for (var specification : input.specifications()) {
            switch (specification) {
                case V3ColumnSpecification.CondenserOutletTemperature c -> door.addProperty("condenser_temperature", c.kelvin());
                case V3ColumnSpecification.OrganicRefluxRatio r -> door.addProperty("reflux", r.ratio());
                case V3ColumnSpecification.TotalReflux total -> {
                    // The service's own: the door sets no ratio.
                }
                case V3ColumnSpecification.Absorber absorber -> {
                    // No quantity is set; these stand for the day the column has a condenser again.
                    door.addProperty("condenser_temperature", 318.15);
                    door.addProperty("reflux", 1);
                    door.addProperty("reboiler_duty", 0);
                }
                case V3ColumnSpecification.ReboilerDuty d -> door.addProperty("reboiler_duty", d.watts());
            }
        }
        var draws = new JsonArray();
        for (var draw : input.sideDraws()) {
            var row = row(draws);
            row.addProperty("tray", draw.trayNumber());
            row.addProperty("flow", draw.molarFlowMolPerSecond());
        }
        door.add("draws", draws);
        var steam = new JsonArray();
        for (var feed : input.steamFeeds()) {
            var row = row(steam);
            row.addProperty("stage", feed.stageNumber());
            row.addProperty("flow", feed.molarFlowMolPerSecond());
            row.addProperty("temperature", feed.temperatureKelvin());
        }
        door.add("steam", steam);
        var pumparounds = new JsonArray();
        for (var pumparound : input.pumparounds()) {
            var row = row(pumparounds);
            row.addProperty("return_tray", pumparound.returnTray());
            row.addProperty("draw_tray", pumparound.drawTray());
            row.addProperty("duty", pumparound.dutyWatts());
            row.addProperty("split", pumparound.split().name());
        }
        door.add("pumparounds", pumparounds);
        return new Params(door);
    }

    /**
     * {@code door} with {@code template}'s column in it: what the door's own Equipment and Basis settings say stays. The template
     * names no feed; it names its service, whose door keeps its reflux ratio where the service has none. Rows take the old rows' places in order, so a stream on a row's port stays on it and what a row held but a
     * template does not name, a cooler's drop or a pump, stands; rows past the template's go, and their streams wait as open pills.
     */
    public static Params template(Params door, V3ColumnTemplate template) {
        var json = door.json().deepCopy();
        if (template.service().isEmpty()) json.remove(SERVICE);
        else json.addProperty(SERVICE, template.service());
        json.addProperty("stages", template.trays() - 2);
        json.addProperty("feed_stage", template.feedTray() - 1);
        json.addProperty("top_pressure", template.topPressure() * 1e5);
        json.addProperty("diameter", template.diameter());
        json.addProperty("condenser_temperature", template.topTemperature());
        // A template is a column with an overhead.
        if (condenser(new Params(json)) == ColumnComponents.Condenser.NONE) json.addProperty("condenser", ColumnComponents.Choices.DEFAULT.condenser().name());
        if (Overhead.of(condenser(new Params(json)), service(new Params(json))).parts()) json.addProperty("reflux", template.refluxRatio());
        json.addProperty("reboiler_duty", template.reboilerDuty() * 1e6);
        var draws = new JsonArray();
        for (var draw : template.draws()) {
            var row = next(draws, door.rows("draws"));
            row.addProperty("tray", draw.tray() - 1);
            row.addProperty("flow", draw.flow() / 3.6);
        }
        json.add("draws", draws);
        var steam = new JsonArray();
        for (var feed : template.steam()) {
            var row = next(steam, door.rows("steam"));
            row.addProperty("stage", feed.tray() - 1);
            row.addProperty("flow", feed.flow() / 3.6);
            row.addProperty("temperature", feed.temperature());
        }
        json.add("steam", steam);
        var pumparounds = new JsonArray();
        for (var pumparound : template.pumparounds()) {
            var row = next(pumparounds, door.rows("pumparounds"));
            row.addProperty("return_tray", pumparound.returnTray() - 1);
            row.addProperty("draw_tray", pumparound.drawTray() - 1);
            row.addProperty("duty", -pumparound.cooling() * 1e6);
            row.addProperty("split", pumparound.split().name());
        }
        json.add("pumparounds", pumparounds);
        return new Params(json);
    }

    /** The next row of {@code rows}: a copy of the old row in its place, or a new one with an id none of the old rows has. */
    private static JsonObject next(JsonArray rows, List<Params> old) {
        if (rows.size() < old.size()) {
            var row = old.get(rows.size()).json().deepCopy();
            rows.add(row);
            return row;
        }
        int id = rows.size() + 1;
        for (var row : old) {
            try {
                id = Math.max(id, Integer.parseInt(row.text("id", "")) + 1 + rows.size() - old.size());
            } catch (NumberFormatException named) {
                // An id that is no number is no clash.
            }
        }
        var row = new JsonObject();
        row.addProperty("id", String.valueOf(id));
        rows.add(row);
        return row;
    }

    private static JsonObject row(JsonArray rows) {
        var row = new JsonObject();
        row.addProperty("id", String.valueOf(rows.size() + 1));
        rows.add(row);
        return row;
    }

    /** What the calculator's column specifications are for this door. */
    public List<V3ColumnSpecification> specifications() {
        if (absorber()) return List.of(new V3ColumnSpecification.Absorber());
        return List.of(new V3ColumnSpecification.CondenserOutletTemperature(condenserTemperature), service.reflux(reflux), new V3ColumnSpecification.ReboilerDuty(reboilerDuty));
    }

    /** The authored pressure of {@code stage} (Pa), which tray hydraulics then march from the column's traffic. */
    double pressure(int stage) {
        return topPressure + (stage - 1) * stageDrop;
    }

    /**
     * The sheet's column door that draws as {@code trays}: its trays, feed, draws, steam stages and pumparounds by the same numbers
     * (ColumnTrays.of reads them so from a calculator), its condenser, member counts and pumps. A kettle stands for a positive
     * reboiler duty, a vacuum for a top under ambient pressure, held by what its design says; the door's other numbers do not change the drawing. The assembly
     * screen draws it, and a DCS's Flowsheet page reads a built column's ports from it (moved from {@code AssemblyBlock} in batch
     * 2026-12-01-control-system, brief 13).
     */
    public static Params drawn(ColumnTrays trays) {
        var c = Objects.requireNonNull(trays.components(), "A column without a component design has no assembly");
        var door = new JsonObject();
        door.addProperty("stages", trays.trays());
        door.addProperty("feed_stage", trays.feed());
        door.addProperty("top_pressure", c.ejector() ? PhaseLayout.AMBIENT_PRESSURE / 3 : PhaseLayout.AMBIENT_PRESSURE * 1.5);
        if (c.ejector()) door.addProperty(ColumnDoor.VACUUM, c.vacuum().name());
        door.addProperty("stage_drop", 700);
        door.addProperty("condenser_temperature", 320);
        door.addProperty("reflux", 2);
        if (c.service() != ColumnService.HYDROCARBON) door.addProperty(SERVICE, c.service().name());
        door.addProperty("reboiler_duty", c.kettle() ? 1e6 : 0);
        door.addProperty("condenser", c.condenser().name());
        door.addProperty(ColumnDoor.CONDENSER_UNITS, c.units().condenser());
        door.addProperty(ColumnDoor.KETTLE_UNITS, c.units().kettle());
        door.addProperty(ColumnDoor.TRIM_UNITS, c.units().trim());
        door.addProperty("reflux_pump", c.refluxPump().name());
        var draws = new JsonArray();
        for (int i = 0; i < trays.draws().size(); i++) {
            var row = row(draws, i);
            row.addProperty("tray", trays.draws().get(i));
            row.addProperty("flow", 1);
        }
        door.add("draws", draws);
        var steam = new JsonArray();
        for (int i = 0; i < trays.steam().size(); i++) {
            var row = row(steam, i);
            row.addProperty("stage", trays.steam().get(i));
            row.addProperty("flow", 1);
            row.addProperty("temperature", 450);
        }
        door.add("steam", steam);
        var pumparounds = new JsonArray();
        for (int i = 0; i < trays.pumparounds().size(); i++) {
            var p = trays.pumparounds().get(i);
            var row = row(pumparounds, i);
            row.addProperty("return_tray", p.ret());
            row.addProperty("draw_tray", p.draw());
            row.addProperty("duty", -1e6);
            row.addProperty(ColumnDoor.UNITS, i < c.units().coolers().size() ? c.units().coolers().get(i) : 1);
            row.addProperty("pump", (i < c.pumparoundPumps().size() ? c.pumparoundPumps().get(i) : ColumnComponents.Pump.STANDARD).name());
        }
        door.add("pumparounds", pumparounds);
        return new Params(door);
    }

    private static JsonObject row(JsonArray rows, int i) {
        var row = new JsonObject();
        row.addProperty("id", Integer.toString(i + 1));
        rows.add(row);
        return row;
    }

}
