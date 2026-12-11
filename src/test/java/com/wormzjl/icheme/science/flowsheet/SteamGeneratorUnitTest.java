package com.wormzjl.icheme.science.flowsheet;

import com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis;
import com.wormzjl.icheme.science.flowsheet.sizing.Limit;
import com.wormzjl.icheme.science.flowsheet.sizing.Rating;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.sizing.SteamGeneratorSizing;
import com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit;
import com.wormzjl.icheme.science.flowsheet.unit.SteamDrum;
import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The steam generators and the towers' water treatment on a sheet (batch 2026-12-04-steam-generation WP9, plan sections 3.3, 3.8
 * and 3.11). The reference boiler (plan 1.3, WP3's gates): 5 t/h of steam at a 10.2 bar drum delivering 10 bar, feed at 105 °C,
 * the sheet's water at 110 mg/kg of hardness and the intake's 110 mg/kg of dissolved salts, the blowdown target 3000 mg/kg. The
 * blowdown law gives {@code B/S = f/(b − f) = 110/2890 = 0.038062} (WP3's gate 0.038061 over 1000 cycles); the water absorbs
 * about 3.26 MW (plan 3.6, on the steam tables; the model's {@code h_g − h_f(105 °C)} is 0.4 % above them, WP3 correction (a)).
 * At steady state the drum water holds {@code c = F H/(B + κ S)} = 2152 mg/kg of hardness and the scale grows at {@code κ S c}
 * = 0.161 kg/h.
 */
final class SteamGeneratorUnitTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String NETWORK = CATALOG.presets().network().packageId();
    private static final FluidThermodynamics MODEL = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
    private static final List<String> AXIS = MODEL.components();
    private static final FlowThermo THERMO = new FlowThermo(MODEL, CATALOG, NETWORK, () -> {
    });
    private static final double STEAM = 5000 / 3600., FEED_TEMPERATURE = 378.15, FEED_PRESSURE = 12e5, CLOSE = 1e-9;
    private static final double SHARE = 110. / 2890;

    private static Flowsheet.Feed water(double kgPerSecond, double temperature, double pressure) {
        return new Flowsheet.Feed(temperature, pressure, Map.of("Water", kgPerSecond / THERMO.waterMass()), List.of());
    }

    private static Params params(String json) {
        return new Params(com.google.gson.JsonParser.parseString(json).getAsJsonObject());
    }

    private static Flowsheet sheet(List<Flowsheet.Unit> units, List<Flowsheet.Stream> streams, DesignBasis basis) {
        return new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), units, streams, FlowsheetSolver.Settings.DEFAULT).with(SizingFacts.NONE.with(basis));
    }

    private static FlowsheetRun run(Flowsheet sheet) {
        var run = FlowsheetRuns.run(sheet, CATALOG, () -> {
        });
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        return run;
    }

    /** A shell boiler fed from the sheet's edge, its feed set by the drum; {@code door} its settings. */
    private static Flowsheet boiler(String door, DesignBasis basis) {
        var units = List.of(new Flowsheet.Unit("B", "shell_boiler", "B-101", 0, 0, params(door)));
        var streams = new ArrayList<Flowsheet.Stream>();
        streams.add(new Flowsheet.Stream("feed", "feed", null, new Flowsheet.End("B", "feed"), water(1, FEED_TEMPERATURE, FEED_PRESSURE)));
        streams.add(new Flowsheet.Stream("steam", "steam", new Flowsheet.End("B", "steam"), null, null));
        streams.add(new Flowsheet.Stream("blowdown", "blowdown", new Flowsheet.End("B", "blowdown"), null, null));
        return sheet(units, streams, basis);
    }

    private static final String DOOR = "{\"steam\": " + STEAM + ", \"pressure\": 10.2e5, \"tds\": 3000e-6}";

    /** WP3's gate on a sheet: the feed the drum sets, the blowdown at the law's share, the drum at its target, mass and energy closed. */
    @Test void aShellBoilerSetsItsFeedAndBlowsDownAtTheLawsShare() {
        var run = run(boiler(DOOR, DesignBasis.DEFAULT));
        var r = run.reports().get("B");
        var steam = run.streams().get("steam");
        var blowdown = run.streams().get("blowdown");
        var feed = run.streams().get("feed");
        double mw = THERMO.waterMass();
        assertEquals(STEAM, steam.amountsView()[THERMO.water()] * mw, 1e-12, "the door's steam");
        assertEquals(STEAM, r.readings().get("steam"), 1e-12);
        assertEquals(SHARE, r.readings().get("blowdown_share"), 1e-12, "B/S = f/(b − f)");
        assertEquals(STEAM * 3000. / 2890, feed.mass(), 1e-12, "the feed: S b/(b − f)");
        assertEquals(3000e-6, r.readings().get("tds"), 1e-15, "the drum at its target");
        assertEquals(10e5, steam.pressure(), 0, "the steam at the drum's outlet, the 10.2 bar set less the outlet's 0.2 bar");
        assertEquals(10e5, blowdown.pressure(), 0, "the blowdown at the drum's outlet");
        assertEquals(10e5, r.readings().get("outlet_pressure"), 0, "the outlet's reading");
        // Energy: the heat the drum takes is what the outlets carry over the feed; a fired drum's steam at h_g of the outlet, its
        // release floor (Q1 B; D9 of batch 2026-12-10-test-world-utilities: h_g of the set, about 1 kJ/kg more, before).
        var drum = SteamDrum.saturation(MODEL, 10e5);
        assertEquals(steam.amountsView()[THERMO.water()] * drum.vapour(), steam.enthalpy(), 1e-9 * Math.abs(steam.enthalpy()), "the steam's enthalpy: h_g at the outlet");
        double heat = r.duty();
        assertEquals(feed.enthalpy() + heat, steam.enthalpy() + blowdown.enthalpy(), CLOSE * Math.abs(steam.enthalpy()), "energy");
        assertEquals(feed.mass(), steam.mass() + blowdown.mass(), 1e-12 * feed.mass(), "mass");
        assertEquals(3.26e6, heat, .01 * 3.26e6, "the plan's 3.26 MW (steam tables) within the model's 0.4 %");
        // The scale: c = F H/(B + κ S), its growth κ S c.
        double f = feed.mass(), b = blowdown.mass(), c = f * 110e-6 / (b + BoilerLaws.KAPPA * STEAM);
        assertEquals(c, r.readings().get("drum_hardness"), 1e-15);
        assertEquals(BoilerLaws.KAPPA * STEAM * c, r.readings().get("scale"), 1e-18);
        assertEquals(.161, r.readings().get("scale") * 3600, .001, "0.161 kg/h");
    }

    /** The sheet's water hardness (WP9): soft water lays no scale, twice the hardness twice the scale; the salts and so the blowdown stay. */
    @Test void theSheetsWaterHardnessSetsTheScale() {
        double base = run(boiler(DOOR, DesignBasis.DEFAULT)).reports().get("B").readings().get("scale");
        var soft = run(boiler(DOOR, DesignBasis.DEFAULT.withWaterHardness(0))).reports().get("B").readings();
        var hard = run(boiler(DOOR, DesignBasis.DEFAULT.withWaterHardness(220e-6))).reports().get("B").readings();
        assertEquals(0, soft.get("scale"), 0);
        assertEquals(0, soft.get("feed_hardness"), 0);
        assertEquals(2 * base, hard.get("scale"), 1e-15);
        assertEquals(SHARE, soft.get("blowdown_share"), 1e-12);
        assertEquals(SHARE, hard.get("blowdown_share"), 1e-12);
    }

    /** A feed that is not the sheet's edge (through a mixer) sets the steam: (b − f)/b of its water. */
    @Test void aFixedFeedSetsTheSteam() {
        var units = List.of(new Flowsheet.Unit("M", "mixer", "M-101", 0, 0, Params.none()), new Flowsheet.Unit("B", "shell_boiler", "B-101", 0, 0, params(DOOR)));
        var streams = new ArrayList<Flowsheet.Stream>();
        streams.add(new Flowsheet.Stream("w", "w", null, new Flowsheet.End("M", "in/1"), water(2, FEED_TEMPERATURE, FEED_PRESSURE)));
        streams.add(new Flowsheet.Stream("feed", "feed", new Flowsheet.End("M", "out"), new Flowsheet.End("B", "feed"), null));
        streams.add(new Flowsheet.Stream("steam", "steam", new Flowsheet.End("B", "steam"), null, null));
        streams.add(new Flowsheet.Stream("blowdown", "blowdown", new Flowsheet.End("B", "blowdown"), null, null));
        var run = run(sheet(units, streams, DesignBasis.DEFAULT));
        var r = run.reports().get("B");
        assertEquals(2 * 2890. / 3000, r.readings().get("steam"), 1e-12);
        assertEquals(2 * 110. / 3000, r.readings().get("blowdown"), 1e-12);
    }

    /** A feed whose salts reach the target cannot be held: the unit refuses. */
    @Test void aFeedAtTheTargetIsRefused() {
        assertThrows(FlowsheetFailure.class, () -> SteamDrum.steamShare(3000e-6, 3000e-6));
        assertEquals(2890. / 3000, SteamDrum.steamShare(110e-6, 3000e-6), 1e-15);
    }

    /** A tagged water's quality: its hardness and its salts, the chlorine counted as sodium chloride. */
    @Test void aTaggedWaterStatesItsOwnQuality() {
        var tags = THERMO.tagModel();
        int w = THERMO.water();
        double kgWater = 2;
        double[][] kg = new double[tags.tagCount()][tags.carrierCount()];
        kg[tags.indexOf("hardness")][w] = 3e-4;
        kg[tags.indexOf("dissolved_salts")][w] = 1e-4;
        kg[tags.indexOf("salt")][w] = 1e-4;
        var stream = THERMO.atTemperature(300, 2e5, THERMO.waterAlone(kgWater / THERMO.waterMass()), com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY, tags.set(kg));
        var quality = SteamDrum.water(THERMO, stream, 110e-6);
        assertEquals(1.5e-4, quality.hardness(), 1e-15);
        assertEquals((1e-4 + 1.648e-4) / 2, quality.salts(), 1e-15);
        var untagged = SteamDrum.water(THERMO, stream.withTags(null), 77e-6);
        assertEquals(77e-6, untagged.hardness(), 0, "the sheet's water");
        assertEquals(SteamDrum.INTAKE_SALTS, untagged.salts(), 0);
    }

    /**
     * A kettle in steam service: hot water at 100 bar cooled from 300 to 200 °C in its tubes raises steam at a 10.2 bar drum; the
     * feed from the sheet's edge is set to carry the heat at the law's blowdown; the tubes' heat is the drum's.
     */
    @Test void aKettleInSteamServiceRaisesSteamFromItsTubesHeat() {
        var door = params("{\"service\": \"steam\", \"target\": \"outlet\", \"side\": \"tube\", \"temperature\": 473.15, \"tube_drop\": 0, \"shell_drop\": 0,"
                + " \"pressure\": 10.2e5, \"tds\": 3000e-6}");
        var units = List.of(new Flowsheet.Unit("E", "kettle", "E-101", 0, 0, door));
        var streams = new ArrayList<Flowsheet.Stream>();
        streams.add(new Flowsheet.Stream("hot", "hot", null, new Flowsheet.End("E", "tube_a"), water(10, 573.15, 100e5)));
        streams.add(new Flowsheet.Stream("cooled", "cooled", new Flowsheet.End("E", "tube_b"), null, null));
        streams.add(new Flowsheet.Stream("feed", "feed", null, new Flowsheet.End("E", "feed"), water(1, FEED_TEMPERATURE, FEED_PRESSURE)));
        streams.add(new Flowsheet.Stream("steam", "steam", new Flowsheet.End("E", "gas"), null, null));
        streams.add(new Flowsheet.Stream("blowdown", "blowdown", new Flowsheet.End("E", "liquid"), null, null));
        var run = run(sheet(units, streams, DesignBasis.DEFAULT));
        var r = run.reports().get("E/shell");
        var s = run.streams();
        double tubeHeat = s.get("hot").enthalpy() - s.get("cooled").enthalpy();
        assertTrue(tubeHeat > 0);
        assertEquals(473.15, s.get("cooled").temperature(), 1e-6);
        assertEquals(SHARE, r.readings().get("blowdown_share"), 1e-9, "the feed set to the law's blowdown");
        assertEquals(3000e-6, r.readings().get("tds"), 1e-12);
        assertEquals(s.get("feed").enthalpy() + tubeHeat, s.get("steam").enthalpy() + s.get("blowdown").enthalpy(), 1e-9 * Math.abs(s.get("steam").enthalpy()), "energy: the tubes' heat is the drum's");
        assertEquals(s.get("feed").mass(), s.get("steam").mass() + s.get("blowdown").mass(), 1e-12, "mass");
        assertTrue(r.notes().stream().noneMatch(n -> n.key().startsWith("steam_generator.")), () -> "no notice: " + r.notes());
        // Its sizing: the exchanger's rows and the drum's, on its surface's rating (40 kW/m²) and its scale over that surface.
        var sheet = sheet(units, streams, DesignBasis.DEFAULT);
        var sized = MaterialRuntime.with(CATALOG, NETWORK, () -> SheetSizing.rate(sheet, run, THERMO)).units().get("E");
        var size = (com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing.Size) sized.size();
        assertNotNull(size);
        assertNotNull(sized.rating().reading(Limit.EXCHANGER_SURFACE));
        double steam = r.readings().get("steam") * 1.1, capacity = tubeHeat * 1.1 / SteamDrum.latentEnthalpy(MODEL, 10.2e5);
        assertEquals(steam * 3.6, sized.rating().reading(Limit.BOILER_CAPACITY).value(), 1e-9);
        assertEquals(capacity * 3.6, sized.rating().reading(Limit.BOILER_CAPACITY).high(), 1e-9 * capacity, "S_cap of the duty it takes over the latent heat at the set (choice C, option 1), t/h");
        assertNull(sized.rating().reading(Limit.BOILER_RATED), "its spare is its surface's");
        // The run's check reads the tubes against the drum's bath at T_sat, through the clean boiling film.
        double area = r.readings().containsKey("area_needed") ? r.readings().get("area_needed") : run.reports().get("E/rating").readings().get("area_needed");
        double drum = r.readings().get("drum_temperature");
        var bath = com.wormzjl.icheme.science.flowsheet.unit.ExchangerRating.rate(com.wormzjl.icheme.science.flowsheet.unit.ExchangerRating.side(THERMO, s.get("hot"), drum, s.get("hot").temperature()),
                com.wormzjl.icheme.science.flowsheet.unit.ExchangerRating.Side.bath(drum, BoilerLaws.BOILING_FILM), tubeHeat);
        assertEquals(bath.area(), area, 1e-9 * bath.area());
        assertEquals(SteamGeneratorSizing.scaleHours(r.readings().get("scale") * 1.1, size.surface()), sized.rating().reading(Limit.BOILER_SCALE_LIFE).value(), 1e-6);
        // Send to block (plan 3.10): the kettle arrives in steam service, so the constructor builds its shell as a boiler unit.
        var sent = MaterialRuntime.with(CATALOG, NETWORK, () -> SheetSizing.designs(sheet, SheetSizing.rate(sheet, run, THERMO)));
        assertEquals(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.KETTLE, sent.getFirst().shape().kind());
        assertEquals(com.wormzjl.icheme.science.equipment.EquipmentShape.Service.STEAM_GENERATOR, sent.getFirst().shape().service(), "a steam-service kettle is sent as one");
    }

    /** A drum fed short: heat beyond the feed's boiling superheats the steam; energy closes, with the boils-dry notice and no blowdown. */
    @Test void aDrumFedShortBoilsDryAndClosesEnergy() {
        var in = THERMO.atTemperature(FEED_TEMPERATURE, FEED_PRESSURE, THERMO.waterAlone(0.1 / THERMO.waterMass()), com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY, null);
        var report = new Report();
        double heat = 1e6;
        var state = SteamDrum.heated(THERMO, in, heat, 10.2e5, 3000e-6, 110e-6, "E", report);
        assertTrue(report.notes().stream().anyMatch(n -> n.key().equals("steam_generator.boils_dry")), () -> "notes " + report.notes());
        assertTrue(state.blowdown().empty(), "no blowdown");
        assertEquals(0.1, state.steamKg(), 1e-12);
        assertEquals(in.enthalpy() + heat, state.steam().enthalpy(), 1e-9 * heat, "energy");
        assertTrue(state.steam().temperature() > state.drum().temperature() + 1, "superheated");
    }

    /**
     * The towers' water treatment (plan 3.8): at the default 550 mg/kg on the intake's 220 mg/kg of dissolved solids, 2.5 cycles;
     * the blowdown is two thirds of the evaporation and the makeup five thirds.
     */
    @Test void aTowersBlowdownHoldsItsTarget() {
        var units = List.of(new Flowsheet.Unit("CT", CoolingTowerUnit.INDUCED, "CT-101", 0, 0, CoolingTowerUnit.defaults(CoolingTowerUnit.INDUCED)));
        var streams = new ArrayList<Flowsheet.Stream>();
        streams.add(new Flowsheet.Stream("in", "in", null, new Flowsheet.End("CT", "in"), water(100, 313.15, 1.5e5)));
        streams.add(new Flowsheet.Stream("out", "out", new Flowsheet.End("CT", "out"), null, null));
        var sheet = sheet(units, streams, DesignBasis.DEFAULT);
        var run = run(sheet);
        var r = run.reports().get("CT").readings();
        double evaporation = r.get(CoolingTowerUnit.EVAPORATION);
        assertTrue(evaporation > 0);
        assertEquals(2.5, r.get(CoolingTowerUnit.CYCLES), 1e-12);
        assertEquals(evaporation * 2 / 3, r.get(CoolingTowerUnit.BLOWDOWN), 1e-12);
        assertEquals(evaporation * 5 / 3, r.get(CoolingTowerUnit.MAKEUP), 1e-12);
        var sized = MaterialRuntime.with(CATALOG, NETWORK, () -> SheetSizing.rate(sheet, run, THERMO)).units().get("CT");
        assertEquals(2.5, sized.rating().reading(Limit.TOWER_CYCLES).value(), 1e-12);
    }

    /**
     * Plan 3.8's 10 MW tower on the sheet, by the world's tower law (WP7's {@code TowerLawsTest}: two 8 m cells, 2 m fill, 239 kg/s
     * from 308.15 to 298.15 K): Merkel with a Lewis number of one evaporates 3.64 kg/s (about 89 % of the duty latent, not the
     * plan's 4.1); at 2.5 cycles the blowdown is 2.43 kg/s and the makeup 6.07 kg/s.
     */
    @Test void planThreeEightsTowerAgreesWithTheWorld() {
        var door = params("{\"cell_width\": 8, \"fill_depth\": 2, \"columns\": 2, \"rows\": 1, \"temperature\": 298.15}");
        var units = List.of(new Flowsheet.Unit("CT", CoolingTowerUnit.INDUCED, "CT-101", 0, 0, door));
        var streams = new ArrayList<Flowsheet.Stream>();
        streams.add(new Flowsheet.Stream("in", "in", null, new Flowsheet.End("CT", "in"), water(239, 308.15, 101325)));
        streams.add(new Flowsheet.Stream("out", "out", new Flowsheet.End("CT", "out"), null, null));
        var r = run(sheet(units, streams, DesignBasis.DEFAULT)).reports().get("CT").readings();
        assertEquals(-10e6, r.get(CoolingTowerUnit.DUTY), 1e6, "about 10 MW removed");
        assertEquals(3.64, r.get(CoolingTowerUnit.EVAPORATION), 0.02);
        assertEquals(2.43, r.get(CoolingTowerUnit.BLOWDOWN), 0.02);
        assertEquals(6.07, r.get(CoolingTowerUnit.MAKEUP), 0.03);
    }

    /**
     * Sizing the reference boiler: at 110 % design flow the steam is 5.5 t/h; Auto takes the least rating whose rated load
     * {@code S_cap/1.2} holds it: {@code S_cap} ≥ 1.833 kg/s, about 4.3 MW at 2347 kJ/kg, so the 2.8 m by 7 m drum, 5.603 MW, on
     * the shell boiler's grid (WP4; 5.6 MW on WP9's provisional grid); 1.4 MW holds less than the steam, red.
     */
    @Test void aShellBoilerIsSizedOnItsCapacityAndRatedLoad() {
        var sheet = boiler(DOOR, DesignBasis.DEFAULT);
        var run = run(sheet);
        var sized = MaterialRuntime.with(CATALOG, NETWORK, () -> SheetSizing.rate(sheet, run, THERMO)).units().get("B");
        assertEquals(new SteamGeneratorSizing.Size(com.wormzjl.icheme.science.equipment.ShellBoilerDesign.rating(2.8, 7)), sized.size());
        assertEquals(5.603e6, ((SteamGeneratorSizing.Size) sized.size()).rating(), 1e3);
        var drum = ((SteamGeneratorSizing.Size) sized.size()).shape();
        assertEquals(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.SHELL_BOILER, drum.kind());
        assertEquals(2.8, drum.diameter(), 1e-9);
        assertEquals(7, drum.tangentLength(), 1e-9);
        // Send to block builds it with its door's heater (WP4): the grate by default, a fuel burner on "liquid".
        var sent = MaterialRuntime.with(CATALOG, NETWORK, () -> SheetSizing.designs(sheet, SheetSizing.rate(sheet, run, THERMO)));
        assertEquals(com.wormzjl.icheme.science.equipment.EquipmentShape.BoilerHeater.SOLID, sent.getFirst().shape().boilerHeater());
        var fuelled = boiler(DOOR.replace("}", ", \"heater\": \"liquid\"}"), DesignBasis.DEFAULT);
        var fuelledRun = run(fuelled);
        var fuelledSent = MaterialRuntime.with(CATALOG, NETWORK, () -> SheetSizing.designs(fuelled, SheetSizing.rate(fuelled, fuelledRun, THERMO)));
        assertEquals(com.wormzjl.icheme.science.equipment.EquipmentShape.BoilerHeater.FUEL, fuelledSent.getFirst().shape().boilerHeater());
        assertThrows(FlowsheetFailure.class, () -> com.wormzjl.icheme.science.flowsheet.unit.ShellBoilerUnit.heater(params("{\"heater\": \"coal\"}")));
        assertEquals(com.wormzjl.icheme.science.flowsheet.sizing.Lamp.GREEN, sized.rating().lamp());
        assertEquals(STEAM * 1.1 * 3.6, sized.rating().reading(Limit.BOILER_RATED).value(), 1e-9, "the design steam, t/h");
        double dh = SteamDrum.ratedEnthalpy(MODEL, 10.2e5);
        assertEquals(2346.9e3, dh, 3e3, "WP3's 2346.9 kJ/kg at 10 bar, a few kJ/kg more at 10.2 bar");
        var load = new SteamGeneratorSizing.Load(STEAM * 1.1, STEAM * 1.1 * SHARE, dh, 0);
        Rating small = SteamGeneratorSizing.rate(load, new SteamGeneratorSizing.Size(1.4e6));
        assertEquals(com.wormzjl.icheme.science.flowsheet.sizing.Lamp.RED, small.lamp());
        Rating between = SteamGeneratorSizing.rate(load, new SteamGeneratorSizing.Size(4.2e6));
        assertEquals(com.wormzjl.icheme.science.flowsheet.sizing.Lamp.YELLOW, between.lamp(), "within S_cap, over the rated load");
    }

    /** The scale life: FOULED's resistance over the scale's growth, an hour a m² at 0.18 kg/h (2000 kg/m³ × 1 W/mK × 5e-4 m²K/W = 1 kg/m²). */
    @Test void theScaleLifeIsFouledOverTheGrowth() {
        assertEquals(100, SteamGeneratorSizing.scaleHours(1. / 3600, 100), 1e-9);
        assertEquals(Double.POSITIVE_INFINITY, SteamGeneratorSizing.scaleHours(0, 100));
    }

    /** The sheet's water hardness and a shell boiler's rating cross a file. */
    @Test void theWaterHardnessAndARatingCrossAFile() {
        var facts = SizingFacts.NONE.with(DesignBasis.DEFAULT.withWaterHardness(42e-6)).with("B", SizingFacts.UnitFacts.AUTO.with(new SteamGeneratorSizing.Size(2.8e6)));
        var sheet = boiler(DOOR, DesignBasis.DEFAULT).with(facts);
        var back = FlowsheetFile.read(FlowsheetFile.write(sheet));
        assertEquals(42e-6, back.sizing().basis().waterHardness(), 0);
        assertEquals(new SteamGeneratorSizing.Size(2.8e6), back.sizing().unit("B").size());
        // A file written before the field reads the intake's hardness.
        String text = new String(FlowsheetFile.write(sheet), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(text.contains("\"water_hardness\""), text);
        String without = text.replaceAll(",\\s*\"water_hardness\"\\s*:\\s*[^,}\\s]+", "");
        var old = FlowsheetFile.read(without.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(DesignBasis.DEFAULT.waterHardness(), old.sizing().basis().waterHardness(), 0, "absent reads the intake's");
    }
}
