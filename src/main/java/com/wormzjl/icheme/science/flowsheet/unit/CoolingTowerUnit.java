package com.wormzjl.icheme.science.flowsheet.unit;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.flowsheet.Calculation;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFailure;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.Port;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.flowsheet.UnitModel;
import com.wormzjl.icheme.science.flowsheet.WiredUnit;
import com.wormzjl.icheme.science.fluid.network.CoolingTower;
import com.wormzjl.icheme.science.fluid.network.TowerExchange;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.solute.PhaseSplit;

import java.util.List;

/**
 * A water cooling tower as a steady spray throughflow. The world's air exchange supplies the retained liquid and the
 * atmospheric boundary. No basin inventory or hydraulic head is carried by the sheet.
 */
public final class CoolingTowerUnit implements UnitModel {
    public static final String INDUCED = "induced_draft_cooling_tower", NATURAL = "natural_draft_cooling_tower";
    public static final String CELL_WIDTH = "cell_width", FILL_DEPTH = "fill_depth", COLUMNS = "columns", ROWS = "rows",
            DIAMETER = "diameter", TEMPERATURE = "temperature";
    public static final String DUTY = "duty", EVAPORATION = "evaporation", FILL_TEMPERATURE = "fill_temperature",
            OUTLET_TEMPERATURE = "outlet_temperature", FAN_POWER = "fan_power", FAN_SPEED = "fan_speed";
    /**
     * The basin's water treatment (batch 2026-12-04-steam-generation WP9, plan 3.8): the door's blowdown target {@code tds} (kg of
     * dissolved solids per kg of water) and the readings of the makeup, the blowdown (kg/s) and the cycles of concentration.
     */
    public static final String TDS = "tds", MAKEUP = "makeup", BLOWDOWN = "blowdown", CYCLES = "cycles";
    /** The default blowdown target, kg per kg: 550 mg/kg, 2.5 cycles of the intake's water (S4). */
    public static final double TDS_DEFAULT = com.wormzjl.icheme.science.fluid.network.TowerLaws.TDS_DEFAULT;
    private static final double DEFAULT_CELL_WIDTH = 10, DEFAULT_FILL_DEPTH = 2, DEFAULT_DIAMETER = 60, DEFAULT_TEMPERATURE = 298.15;
    private static final int DEFAULT_COLUMNS = 1, DEFAULT_ROWS = 1;

    private final boolean induced;

    public CoolingTowerUnit(boolean induced) {
        this.induced = induced;
    }

    public static Params defaults(String type) {
        var json = new JsonObject();
        switch (type) {
            case INDUCED -> {
                json.addProperty(CELL_WIDTH, DEFAULT_CELL_WIDTH);
                json.addProperty(FILL_DEPTH, DEFAULT_FILL_DEPTH);
                json.addProperty(COLUMNS, DEFAULT_COLUMNS);
                json.addProperty(ROWS, DEFAULT_ROWS);
                json.addProperty(TEMPERATURE, DEFAULT_TEMPERATURE);
            }
            case NATURAL -> json.addProperty(DIAMETER, DEFAULT_DIAMETER);
            default -> throw new IllegalArgumentException("Unknown water cooling tower type: " + type);
        }
        return new Params(json);
    }

    @Override public List<Port> ports(Params params) {
        return List.of(Port.in("in"), Port.out("out"));
    }

    @Override public List<Calculation> calculations(WiredUnit unit) {
        var thermo = unit.thermo();
        var tower = specification(unit.params(), thermo);
        double target = unit.params().number(TDS, TDS_DEFAULT);
        if (!(target >= com.wormzjl.icheme.science.fluid.network.TowerLaws.TDS_MIN && target <= com.wormzjl.icheme.science.fluid.network.TowerLaws.TDS_MAX))
            throw new FlowsheetFailure("unit.setting", TDS);
        double makeup = makeupSolids(unit.utilities().waterHardness());
        return List.of(unit.through("in", "out", (board, report) -> {
            var feed = board.stream(unit.wire("in"));
            var out = cool(unit.id(), thermo, tower, feed, report);
            treat(unit.id(), report, out.empty() ? 0 : evaporation(report), makeup, target);
            unit.write(board, report, "out", out);
        }));
    }

    /**
     * The dissolved solids of the makeup, kg per kg, by the world's basin law ({@code TowerLaws.tds}): the sheet's water, its
     * hardness and the intake's dissolved salts. In a basin nothing boils, so the hardness stays dissolved and counts (plan 3.8:
     * 2.5 cycles at 550 mg/kg on the intake's 220).
     */
    public static double makeupSolids(double sheetHardness) {
        return com.wormzjl.icheme.science.fluid.network.TowerLaws.tds(sheetHardness, SteamDrum.INTAKE_SALTS, 0, 0);
    }

    /**
     * The basin's steady water balance (plan 3.8): with the evaporation {@code E} (kg/s) and the makeup's solids {@code f} against
     * the target {@code b}, the blowdown law holds the basin at {@code b} with {@code B = E/(N − 1)}, {@code N = b/f} the cycles
     * (the world's {@code TowerLaws.steadyBlowdown}, {@code E f/(b − f)}), and the makeup
     * {@code M = E + B}; the cycles of concentration are {@code b/f}. A makeup at or above the target cannot be held: a notice and
     * no blowdown rates. Drift is left out.
     */
    static void treat(String unit, Report report, double evaporation, double makeup, double target) {
        if (makeup > 0) report.reading(CYCLES, target / makeup);
        if (!(target > makeup)) {
            report.note(Note.warning(unit, "cooling_tower.tds_target"));
            return;
        }
        double blowdown = com.wormzjl.icheme.science.fluid.network.TowerLaws.steadyBlowdown(evaporation, target / makeup);
        report.reading(BLOWDOWN, blowdown);
        report.reading(MAKEUP, evaporation + blowdown);
    }

    private static double evaporation(Report report) {
        Double value = report.readings().get(EVAPORATION);
        return value == null ? 0 : value;
    }

    private CoolingTower specification(Params params, FlowThermo thermo) {
        var tower = geometry(induced, params);
        if (!induced) return tower;
        double target = params.number(TEMPERATURE, DEFAULT_TEMPERATURE);
        try {
            thermo.model().domain().requireInputTemperature(target);
            return tower.withSetPoint(target);
        } catch (IllegalArgumentException invalid) {
            throw new FlowsheetFailure("unit.setting", TEMPERATURE);
        }
    }

    /**
     * The tower the tile's parameters build: an induced-draft bank of cells (cell width, fill depth, columns, rows) or a
     * natural-draft shell (base diameter, its height 1.3 times that), at the world's default set point. The run cools on it, and
     * the sizing sends it to the constructor as it stands. Throws {@link FlowsheetFailure} for a geometry the world refuses.
     */
    public static CoolingTower geometry(boolean induced, Params params) {
        if (!induced) {
            double diameter = params.number(DIAMETER, DEFAULT_DIAMETER);
            try {
                return CoolingTower.natural(diameter);
            } catch (IllegalArgumentException invalid) {
                throw new FlowsheetFailure("cooling_tower.geometry");
            }
        }
        double width = params.number(CELL_WIDTH, DEFAULT_CELL_WIDTH), depth = params.number(FILL_DEPTH, DEFAULT_FILL_DEPTH);
        int columns = whole(params, COLUMNS, DEFAULT_COLUMNS), rows = whole(params, ROWS, DEFAULT_ROWS);
        try {
            return CoolingTower.induced(width, depth, columns, rows);
        } catch (IllegalArgumentException invalid) {
            throw new FlowsheetFailure("cooling_tower.geometry");
        }
    }

    private static int whole(Params params, String key, int fallback) {
        double number = params.number(key, fallback);
        if (number != Math.rint(number) || number < 1 || number > Integer.MAX_VALUE) throw new FlowsheetFailure("unit.setting", key);
        return (int) number;
    }

    private static FlowStream cool(String unit, FlowThermo thermo, CoolingTower tower, FlowStream feed, Report report) {
        if (feed.empty()) return feed;
        var state = feed.state();
        if (state == null) state = thermo.atEnthalpy(feed.pressure(), feed.enthalpy(), feed.amountsView(), feed.temperature(), feed.solids()).state();
        if (state == null) throw new FlowsheetFailure("thermo.no_state");
        var rates = TowerExchange.spray(thermo.model(), tower, state);
        var fill = rates.fill();
        var retained = feed.amounts();
        var emitted = new double[retained.length];
        double retainedTotal = 0;
        for (int c = 0; c < retained.length; c++) {
            double moles = rates.loss(c) / thermo.molarMass(c);
            double remainder = retained[c] - moles;
            double roundoff = 8 * Math.ulp(Math.max(retained[c], Math.abs(moles)));
            if (remainder < -roundoff) throw new FlowsheetFailure("cooling_tower.balance");
            retained[c] = moles > 0 && remainder <= roundoff ? 0 : remainder;
            retainedTotal += retained[c];
            emitted[c] = Math.max(0, moles);
        }
        report.reading(DUTY, -rates.coolingDutyWatt());
        report.reading(EVAPORATION, rates.waterLoss());
        if (rates.inletFlow() > 0) report.reading(FILL_TEMPERATURE, fill.outletTemperature());
        if (tower.draft() == CoolingTower.Draft.INDUCED) {
            report.reading(FAN_POWER, fill.fanPowerWatt());
            report.reading(FAN_SPEED, fill.speed());
        }
        if (rates.status().startsWith("TARGET_LIMIT")) report.note(Note.warning(unit, "cooling_tower.target_limit"));
        if (retainedTotal == 0) {
            if (!feed.solids().empty()) throw new FlowsheetFailure("cooling_tower.no_carrier");
            var empty = tags(thermo, feed, FlowStream.empty(retained.length), emitted);
            // The full feed leaves to the air when no condensed stream remains.
            report.leaves(feed.mass(), feed.enthalpy());
            report.note(Note.warning(unit, "cooling_tower.no_liquid"));
            return empty;
        }
        var out = thermo.atEnthalpy(CoolingTower.PRESSURE, feed.enthalpy() - rates.energyWatt(), retained,
                fill.outletTemperature(), feed.solids());
        // Book the accepted flash on the sheet's boundary, including the rounding of exhausted components.
        report.leaves(feed.mass() - out.mass(), feed.enthalpy() - out.enthalpy());
        report.reading(OUTLET_TEMPERATURE, out.temperature());
        return tags(thermo, feed, out, emitted);
    }

    /** The standard phase split scopes a tag to retained liquid or to the moles vented to the air. */
    private static FlowStream tags(FlowThermo thermo, FlowStream feed, FlowStream out, double[] emitted) {
        if (feed.tags() == null) return out;
        var model = thermo.tagModel();
        var state = out.state();
        boolean liquid = state != null && FluidThermodynamics.holdsLiquid(state);
        boolean aqueous = liquid && state.aqueousAmountsView()[thermo.water()] > 0;
        var split = PhaseSplit.split(model, feed.tags().kg(), new double[][]{out.amountsView(), emitted},
                new boolean[]{liquid, false}, new boolean[]{aqueous, false});
        var held = split.outlets()[0];
        var stranded = split.kept();
        for (int t = 0; t < held.length; t++) for (int c = 0; c < held[t].length; c++) {
            if (out.empty() && stranded[t][c] != 0) throw new FlowsheetFailure("cooling_tower.no_carrier");
            held[t][c] += stranded[t][c];
        }
        return out.empty() ? out : out.withTags(model.set(held));
    }
}
