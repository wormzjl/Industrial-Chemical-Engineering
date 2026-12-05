package com.wormzjl.icheme.client.gui.flowsheet;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.PresetContents;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRuns;
import com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.integrity.ColumnParts;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.tutorial.cards.CrudeContentsData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The recording of the tutorial card {@code contents} (batch 2026-11-16-solute-reaction-system, WP9 P6),
 * {@code crude_contents.json}: the medium crude's Contents as a generator of its preset shows them
 * ({@link PresetContents}); the sample crude unit's column T-101 run with that crude's contents (the simulator's path,
 * {@link FlowsheetRuns#run}, rated by {@link SheetMetallurgy#rate}): its top's acid water pH and carbon steel rate and its
 * bottom's carbon steel rate; the thermal cracking record's lower temperature; the kg of sulfur dioxide a kg of the sulfur
 * tag burns to. Written by {@code tools/tutorial-recordings/CrudeContents}, held to the model by
 * {@code SampleMaterialsTest.theTutorialRecordingIsTheSample} (which reuses its own run of the sample).
 */
public final class CrudeContentsRecorder {
    public static final String CRUDE = "medium_crude", PRESET = "icheme:medium_crude", COLUMN = "T-101", CRACKING = "thermal_cracking";
    /** The medium crude's assay: 91 mg/kg of chloride, 0.1667 of it hydrolysable (kg per kg of oil). */
    public static final double HYDROLYSABLE = 91e-6 * .1667;

    private CrudeContentsRecorder() {
    }

    /** The sample crude unit with the medium crude of {@code factors} and its hydrolysable chloride on its feed, {@code extra} mol/s typed on it, and a drum on its sour water. */
    public static Flowsheet sample(Map<String, Double> factors, Map<String, Double> extra) {
        return sample(SheetFixture.sample(), factors, extra);
    }

    static Flowsheet sample(Flowsheet sheet, Map<String, Double> factors, Map<String, Double> extra) {
        var streams = new ArrayList<Flowsheet.Stream>();
        for (var s : sheet.streams()) {
            if (s.id().equals("CRUDE")) {
                var f = s.feed();
                var amounts = new LinkedHashMap<>(f.amounts());
                extra.forEach((k, v) -> amounts.merge(k, v, Double::sum));
                var crude = new Flowsheet.Crude(CRUDE, factors, new JsonObject(), Map.of("hydrolysable_chloride", HYDROLYSABLE));
                s = new Flowsheet.Stream(s.id(), s.name(), s.from(), s.to(), new Flowsheet.Feed(f.temperature(), f.pressure(), amounts, f.solids(), f.unknown(), crude), s.route(), s.unknown());
            } else if (s.id().equals("WATER")) {
                s = new Flowsheet.Stream(s.id(), s.name(), s.from(), new Flowsheet.End("D-201", "in"), s.feed());
            }
            streams.add(s);
        }
        var units = new ArrayList<>(sheet.units());
        units.add(new Flowsheet.Unit("D-201", "drum", "D-201", 0, 0, new com.wormzjl.icheme.science.flowsheet.Params(new JsonObject())));
        return new Flowsheet(sheet.basis(), units, streams, sheet.settings(), sheet.sizing(), sheet.unknown());
    }

    /**
     * The column's three readings, carbon steel (WP7g: the column is one wall): its row's rating, the governing spot's pH and
     * rate (the top, with the crude's acid water), and the bottom spot's own rate from its digest ({@link ColumnParts}, the
     * model's sulfidation at the sump). The one place the recording reads the column.
     *
     * @param spots the column's spots ({@link SheetMetallurgy#spots})
     */
    public static CrudeContentsData.Column column(SheetMetallurgy.Row row, java.util.List<ColumnParts.Read> spots) {
        var rated = row.rated(Metallurgy.CARBON_STEEL);
        var bottom = spots.stream().filter(s -> s.part().kind() == ColumnParts.Kind.BOTTOM).findFirst().orElseThrow(() -> new IllegalStateException("the column has no bottom spot"));
        if (!rated.wet()) throw new IllegalStateException("the column's governing spot is dry: " + rated);
        return new CrudeContentsData.Column(rated.ph(), rated.rate(), com.wormzjl.icheme.science.integrity.CorrosionLaw.inside(Metallurgy.CARBON_STEEL, bottom.digest()).rate());
    }

    /** The sample run cold and rated, its column's readings. */
    public static CrudeContentsData.Column column() {
        var sheet = sample(Map.of(), Map.of());
        FluidThermodynamics model = MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> FluidThermodynamics.forNetwork(SheetFixture.CATALOG, SheetFixture.NETWORK));
        var thermo = new FlowThermo(model, SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
        });
        var run = FlowsheetRuns.run(sheet, SheetFixture.CATALOG, () -> {
        });
        if (run.status() != FlowsheetRun.Status.STEADY) throw new IllegalStateException("the sample is " + run.status() + ": " + run.log());
        var unit = sheet.units().stream().filter(u -> u.id().equals(COLUMN)).findFirst().orElseThrow();
        return MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> column(SheetMetallurgy.rate(sheet, run, thermo, null).rows().get(COLUMN),
                SheetMetallurgy.spots(sheet, run, unit, thermo, SheetMetallurgy.standard(thermo))));
    }

    /** The whole recording, its column's readings {@code column}. */
    public static CrudeContentsData.Recording record(CrudeContentsData.Column column) {
        FluidView.Contents c = PresetContents.of(PRESET);
        var contents = new CrudeContentsData.Contents(nz(c.salt()), nz(c.hydrolysableChloride()), nz(c.sulfur()), nz(c.asphaltenes()), nz(c.resins()), nz(c.nickel()), nz(c.vanadium()));
        double cracking = SheetFixture.CATALOG.reaction(CRACKING).orElseThrow().window().minimumKelvin();
        var model = PresetContents.model();
        var tags = model.tagModel();
        var sulfur = tags.tags().get(tags.indexOf("sulfur"));
        var burns = sulfur.burnsTo().orElseThrow();
        double so2 = burns.molesPerMole() * tags.molarMassAt(model.components().indexOf(burns.compound())) / sulfur.molarMass();
        return new CrudeContentsData.Recording(CRUDE, contents, column, cracking, so2);
    }

    /** A row the page leaves out (none above 0) reads 0. */
    private static double nz(Double v) {
        return v == null ? 0 : v;
    }

    public static CrudeContentsData.Recording record() {
        return record(column());
    }

    public static String toJson(CrudeContentsData.Recording r) {
        var root = new JsonObject();
        root.addProperty("crude", r.crude());
        var c = new JsonObject();
        var k = r.contents();
        c.addProperty("salt_mg_per_kg", k.salt());
        c.addProperty("hydrolysable_chloride_mg_per_kg", k.hydrolysableChloride());
        c.addProperty("sulfur_wt_percent", k.sulfur());
        c.addProperty("asphaltenes_wt_percent", k.asphaltenes());
        c.addProperty("resins_wt_percent", k.resins());
        c.addProperty("nickel_mg_per_kg", k.nickel());
        c.addProperty("vanadium_mg_per_kg", k.vanadium());
        root.add("contents", c);
        var col = new JsonObject();
        col.addProperty("top_ph", r.column().topPh());
        col.addProperty("top_carbon_steel_mm_per_year", r.column().topRate());
        col.addProperty("bottom_carbon_steel_mm_per_year", r.column().bottomRate());
        root.add("column", col);
        root.addProperty("cracking_kelvin", r.crackingKelvin());
        root.addProperty("sulfur_dioxide_kg_per_kg_sulfur", r.so2PerKgSulfur());
        return new GsonBuilder().setPrettyPrinting().create().toJson(root) + "\n";
    }
}
