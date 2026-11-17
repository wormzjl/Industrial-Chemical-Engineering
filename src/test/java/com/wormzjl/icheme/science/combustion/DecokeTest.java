package com.wormzjl.icheme.science.combustion;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.combustion.Cases.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The decoking term (CK-2a, brief section 1): per kg passed, 200 m² of coke, 3 bar, 1 s, 1 kg/s; the prototype's numbers
 * (tmp/laws-audit/decoke-term.mjs of the main thread).
 */
class DecokeTest {
    /** The accounts' molar masses, kg/mol, the species' order: the catalog's account tags. */
    static final double[] MOLAR = new double[MECHANISM.species().size()];
    static {
        for (int i = 0; i < MOLAR.length; i++) {
            String tag = switch (MECHANISM.species().get(i)) {
                case "CarbonDioxide" -> "carbon_dioxide_account"; case "CarbonMonoxide" -> "carbon_monoxide_account"; case "Hydrogen" -> "hydrogen_account";
                case "Methane" -> "methane_account"; case "Oxygen" -> "oxygen_account"; case "Water" -> "water_account"; default -> throw new AssertionError();
            };
            MOLAR[i] = CATALOG.tags().stream().filter(k -> k.id().equals(tag)).findFirst().orElseThrow().molarMass();
        }
    }
    /** The table's columns, in its order, and per case: °C, kg of air per kg (0 for none), steam kg per kg, then mg per kg O2, CO, H2, H2O, CO2, CH4, coke; J/kg; evaluations. */
    static final String[] COLUMNS = {"Oxygen", "CarbonMonoxide", "Hydrogen", "Water", "CarbonDioxide", "Methane"};
    static final double[][] TABLE = {
            {600, .03, .97, -760.26, 0.426, 0.043, -0.388, 1045.76, 0, 285.58, 9347, 387},
            {700, .03, .97, -5691.84, 2.024, 32.56, -291.01, 8182.13, 0, 2233.87, 69262, 810},
            {800, .03, .97, -6938.35, 316.34, 1838.54, -16430.53, 29363.19, 0.042, 8149.23, 43256, 1125},
            {500, 1, 0, -2457.67, 1319.91, 0, 0, 2343.23, 0, 1205.47, 26160, 729},
            {600, 1, 0, -231403.1, 405110.8, 0, 0, 4.63, 0, 173712.3, 1598640, 20052},
            {370, 0, 1, 0, 0.0008, 0.0029, -0.0258, 0.0309, 0, 0.0088, -0.07, 162},
            {650, 0, 1, 0, 0.321, 60.19, -537.88, 656.75, 0.0007, 179.38, -1346, 243}};

    /** A passage of 1 kg/s: {@code air} kg of air and {@code steam} kg of steam per second at {@code celsius}, 3 bar, 1 s; {@code seconds} of it passed. */
    static Decoke.Passage passage(double celsius, double air, double steam, double seconds) {
        double n = air / .02897;
        var feed = feed(Map.of("Water", steam / .018015, "Oxygen", .2095 * n), List.of(nitrogen(.7905 * n)), celsius + 273.15);
        return new Decoke.Passage(feed, 3e5, seconds, 1, 1);
    }

    @Test void theTermPerKgIsThePrototypes() {
        for (var row : TABLE) {
            var t = Decoke.term(MECHANISM, passage(row[0], row[1], row[2], 1), 200, MOLAR, 1e9);
            String at = (row[1] == 1 ? "dry air " : row[1] > 0 ? "steam with 3 % air " : "steam ") + row[0] + " C";
            assertNotNull(t, at);
            var kg = t.kgPerKg();
            var mg = new StringBuilder();
            for (int k = 0; k < COLUMNS.length; k++) mg.append(String.format(java.util.Locale.ROOT, " %s %.4f", COLUMNS[k], 1e6 * kg[i(COLUMNS[k])]));
            print("CK2_TERM %s: coke %.4f mg/kg, heat %.2f J/kg, capped %s, below fit %s, complete %s, %d evaluations; mg/kg:%s", at, 1e6 * t.cokePerKg(), t.joulePerKg(), t.capped(), t.belowFit(), t.complete(), t.evaluations(), mg);
            double sum = 0;
            for (double v : kg) sum += v;
            assertEquals(sum, t.cokePerKg(), 0, at + ": the coke is the accounts' sum, exactly");
            assertFalse(t.capped(), at);
            assertEquals(row[9], 1e6 * t.cokePerKg(), Math.max(.005 * row[9], 5e-5), at + ": coke");
            assertEquals(row[10], t.joulePerKg(), Math.max(.005 * Math.abs(row[10]), .005), at + ": heat");
            for (int k = 0; k < COLUMNS.length; k++) if (Math.abs(row[3 + k]) > 1) assertEquals(row[3 + k], 1e6 * kg[i(COLUMNS[k])], .005 * Math.abs(row[3 + k]), at + ": " + COLUMNS[k]);
            assertTrue(t.evaluations() <= 2 * row[11], at + ": " + t.evaluations() + " evaluations, the prototype " + row[11]);
        }
    }

    @Test void theCapScalesAllThreeAlike() {
        var free = Decoke.term(MECHANISM, passage(700, .03, .97, 5), 200, MOLAR, 1e9);
        var capped = Decoke.term(MECHANISM, passage(700, .03, .97, 5), 200, MOLAR, 1e-3);
        double f = Decoke.CAP * 1e-3 / (free.cokePerKg() * 5);
        print("CK2_CAP a wall of 1 g against 5 kg passed at 700 C: f %.6f, coke %.6e kg/kg against %.6e", f, capped.cokePerKg(), free.cokePerKg());
        assertTrue(f < 1); assertTrue(capped.capped());
        assertEquals(f * free.cokePerKg(), capped.cokePerKg(), 1e-12 * free.cokePerKg(), "coke");
        assertEquals(f * free.joulePerKg(), capped.joulePerKg(), 1e-12 * Math.abs(free.joulePerKg()), "heat");
        for (int k = 0; k < MOLAR.length; k++) assertEquals(f * free.kgPerKg()[k], capped.kgPerKg()[k], 1e-12 * free.cokePerKg(), MECHANISM.species().get(k));
        assertEquals(.5e-3, capped.cokePerKg() * 5, 1e-15, "half the wall's coke over what passed");
    }

    @Test void theLastSliceTakesAllThatIsLeft() {
        var free = Decoke.term(MECHANISM, passage(700, .03, .97, 5), 200, MOLAR, 1e9);
        // A wall of 0.3 g on 200 m2: half of it would leave 0.15 g, below the floor's 0.24 g (K13).
        double wall = 3e-4;
        var last = Decoke.term(MECHANISM, passage(700, .03, .97, 5), 200, MOLAR, wall);
        double sum = 0;
        for (double v : last.kgPerKg()) sum += v;
        print("CK2_CLEAN a wall of %.3e kg, the floor %.3e kg: the slice takes %.15e kg, left %.3e kg", wall, Decoke.CLEAN * 200, last.cokePerKg() * 5, wall - last.cokePerKg() * 5);
        assertTrue(last.capped(), "below the free term");
        assertEquals(wall, last.cokePerKg() * 5, 1e-12 * wall, "the wall ends at 0");
        assertEquals(sum, last.cokePerKg(), 1e-12 * last.cokePerKg(), "the accounts take the coke");
        double f = wall / (free.cokePerKg() * 5);
        assertEquals(f * free.joulePerKg(), last.joulePerKg(), 1e-12 * Math.abs(free.joulePerKg()), "the heat scales alike");
        // Just above: a wall whose half stays above the floor keeps the cap.
        var capped = Decoke.term(MECHANISM, passage(700, .03, .97, 5), 200, MOLAR, 5e-4);
        assertEquals(2.5e-4, capped.cokePerKg() * 5, 1e-15, "half of a 0.5 g wall");
    }

    @Test void theFluxAtTheInletState() {
        // kg/(m² s): steam 370, 450, 550 C; steam with 3 % air 400, 500, 700 C.
        double[][] cases = {{370, 0, 1, 4.4e-11}, {450, 0, 1, 1.6e-9}, {550, 0, 1, 5.7e-8}, {400, .03, .97, 2.8e-9}, {500, .03, .97, 9.3e-8}, {700, .03, .97, 1.26e-5}};
        for (var c : cases) {
            var p = passage(c[0], c[1], c[2], 1);
            double flux = Decoke.flux(MECHANISM, p.feed(), p.pascal(), 200);
            print("CK2_FLUX %s %.0f C: %.4e kg/(m2 s), negligible %s", c[1] > 0 ? "steam with 3 % air" : "steam", c[0], flux, flux < Decoke.NEGLIGIBLE);
            // The table prints two or three digits: within 1 %, or half its last digit.
            double half = c[3] == 1.26e-5 ? .005e-5 : .05 * Math.pow(10, Math.floor(Math.log10(c[3])));
            assertEquals(c[3], flux, Math.max(.01 * c[3], half), c[1] + " " + c[0] + " C");
        }
        assertTrue(Decoke.flux(MECHANISM, passage(370, 0, 1, 1).feed(), 3e5, 200) < Decoke.NEGLIGIBLE, "steam at 370 C is left out (K10)");
        assertTrue(Decoke.flux(MECHANISM, passage(450, 0, 1, 1).feed(), 3e5, 200) >= Decoke.NEGLIGIBLE, "steam at 450 C is in");
    }

    @Test void aDiluentCountsInTheGasTotal() {
        var p = passage(700, .03, .97, 1); var f = p.feed();
        var diluted = new Feed(f.amounts(), f.inerts(), f.heatCapacityFlow(), f.kelvin(), f.totalMoles());
        assertEquals(2 * f.totalMoles(), diluted.totalMoles(), 1e-12 * f.totalMoles());
        double plain = Decoke.flux(MECHANISM, f, 3e5, 200), half = Decoke.flux(MECHANISM, diluted, 3e5, 200);
        print("CK2_DILUENT the flux %.6e plain, %.6e with as much diluent as gas", plain, half);
        assertTrue(half < .6 * plain, "the partial pressures halve");
    }
}
