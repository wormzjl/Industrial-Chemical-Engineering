package com.wormzjl.icheme.science.aqueous;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.AqueousExchange;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The free water as the walls, the pages and a column's parts read it (batch 2026-12-25-amine-absorption, stage A4). */
final class WaterReaderTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidThermodynamics.forNetwork(CATALOG, CATALOG.presets().network().packageId());
    private static final List<String> AXIS = MODEL.components();
    private static final WaterReader READER = WaterReader.of(CATALOG.aqueous(), AXIS);
    private static final int WATER = AXIS.indexOf("Water");
    private static final double WATER_KG = MODEL.molecularWeight(WATER);

    private static double[] moles(Object... held) {
        var n = new double[AXIS.size()];
        for (int k = 0; k < held.length; k += 2) { int c = AXIS.indexOf((String) held[k]); assertTrue(c >= 0, () -> "a compound of the list"); n[c] = ((Number) held[k + 1]).doubleValue(); }
        return n;
    }

    private static double ph(double[] n, WaterReader.Ions ions, double kelvin) { return READER.pH(n, null, n, ions, n[WATER] * WATER_KG, kelvin, 1e5); }

    /** A vessel's own closure and the reader give its water one pH, whatever it holds: within what the two pressures of a gas differ by. */
    @Test void aVesselsWaterReadsThePhItWasSolvedAt() {
        var tags = MODEL.tagModel();
        var places = READER.tags(tags);
        double most = 0;
        for (var held : List.of(
                moles("Water", 55.5, "Ammonia", .4, "HydrogenSulfide", .3, "Nitrogen", 1),
                moles("Water", 55.5, "Ammonia", .02, "HydrogenSulfide", .01, "CarbonDioxide", .01, "Nitrogen", .5),
                moles("Water", 55.5, "Ammonia", .02, "HydrogenChloride", .01, "Nitrogen", .5),
                moles("Water", 55.5, "Ammonia", .01, "HydrogenChloride", .02, "HydrogenSulfide", .1, "Nitrogen", .5),
                moles("Water", 55.5, "Methyldiethanolamine", 4, "HydrogenSulfide", 1, "CarbonDioxide", .5, "Nitrogen", 1),
                moles("Water", 55.5, "Methyldiethanolamine", 2, "Ammonia", .3, "HydrogenSulfide", 1, "CarbonDioxide", .5, "HydrogenChloride", .1, "Nitrogen", 1),
                moles("Water", 55.5, "Monoethanolamine", 5, "CarbonDioxide", 2, "Nitrogen", 1)))
            for (double kelvin : new double[] {313.15, 353.15}) {
                double[] n = held;
                com.wormzjl.icheme.science.solute.TagSet kg = null;
                double solved = Double.NaN;
                // To its rest: each answer from the last.
                for (int k = 0; k < 40; k++) {
                    var answer = AqueousExchange.answer(MODEL, tags, n, kg, MODEL.flashTP(kelvin, 3e5, n, () -> {}), (t, a) -> MODEL.flashTP(kelvin, 3e5, a, () -> {}),
                            FluidThermodynamics.State::internalEnergy, null);
                    if (answer == null) break;
                    n = answer.amounts(); kg = answer.kg() == null ? null : tags.set(answer.kg());
                    if (!Double.isNaN(answer.pH())) solved = answer.pH();
                }
                var state = MODEL.flashTP(kelvin, 3e5, n, () -> {});
                var aqueous = state.aqueousAmountsView();
                double read = READER.pH(n, state.liquidAmountsView(), aqueous, places.ions(kg, 1), aqueous[WATER] * WATER_KG, kelvin, 3e5);
                System.out.printf(Locale.ROOT, "A4_VESSEL %.0f K: solved %.4f, read %.4f%n", kelvin, solved, read);
                assertEquals(solved, read, .03);
                most = Math.max(most, Math.abs(solved - read));
            }
        System.out.printf(Locale.ROOT, "A4_VESSEL most %.4f%n", most);
    }

    /** A stock whose water nobody solved yet reads as the vessel that solves it: the ammonia over the water takes up its acid. */
    @Test void theGasOverAWaterCounts() {
        var n = moles("Water", 60, "Ammonia", .02, "HydrogenChloride", .01, "Nitrogen", 40);
        var aqueous = moles("Water", 10);
        double over = READER.pH(n, null, aqueous, WaterReader.Ions.NONE, 10 * WATER_KG, 333.15, 2e5);
        assertTrue(READER.balance(n, null, aqueous, WaterReader.Ions.NONE, 2e5).strongAcid() < 0 && over > 5.5, "the ammonia is over the acid: " + over);
        var acid = moles("Water", 60, "HydrogenChloride", .01, "Nitrogen", 40);
        double alone = READER.pH(acid, null, aqueous, WaterReader.Ions.NONE, 10 * WATER_KG, 333.15, 2e5);
        assertTrue(alone < 1.5 && READER.balance(acid, null, aqueous, WaterReader.Ions.NONE, 2e5).strongAcid() == .01, "a strong acid goes whole to the water: " + alone);
        // No step where the last of the vapour goes.
        var liquid = moles("Water", 55.5, "Ammonia", .5, "HydrogenSulfide", .3);
        double still = ph(liquid, WaterReader.Ions.NONE, 333.15);
        var bubble = liquid.clone(); bubble[AXIS.indexOf("Nitrogen")] = 1e-6;
        assertEquals(still, READER.pH(bubble, null, liquid, WaterReader.Ions.NONE, 55.5 * WATER_KG, 333.15, 2e5), .02);
    }

    /** Acid past the most the law is asked of is read in one mass of water, its gases' places in it with it. */
    @Test void aConcentratedAcidIsReadInOneWater() {
        var n = moles("Water", 60, "HydrogenChloride", 24, "CarbonDioxide", 2, "Nitrogen", 40);
        var aqueous = moles("Water", 55.5);
        double two = READER.pH(n, null, aqueous, WaterReader.Ions.NONE, 2, 333.15, 2e5);
        assertEquals(two, READER.pH(n, null, aqueous, WaterReader.Ions.NONE, 1, 333.15, 2e5), 0, "24 mol of acid in 1 kg are read as in 2 kg");
        assertEquals(two, READER.pH(n, null, aqueous, WaterReader.Ions.NONE, .1, 333.15, 2e5), 0);
    }

    @Test void hardnessIsAClosedBicarbonate() {
        double[] n = moles("Water", 1 / WATER_KG);
        double hardness = 110e-6 / .10009;
        assertEquals(8.28, ph(n, Waters.ions(0, 0, 0, hardness), 298.15), .01);
        // A vapour over it draws none of its carbonate off.
        var under = n.clone(); under[AXIS.indexOf("Nitrogen")] = 100;
        assertEquals(ph(n, Waters.ions(0, 0, 0, hardness), 298.15), READER.pH(under, null, n, Waters.ions(0, 0, 0, hardness), 1, 298.15, 1e5), 1e-3);
        // The ions of a tag and the molecule they come from read alike.
        assertEquals(ph(moles("Water", 1 / WATER_KG, "Ammonia", .02, "HydrogenSulfide", .01), WaterReader.Ions.NONE, 313.15),
                ph(n, Waters.ions(Map.of("ammonia", .02, "hydrogen_sulfide", .01), 0, 0), 313.15), 1e-9);
    }

    /** Any water reads a finite pH, from a trace of water to concentrated acid and caustic, and no amount given is changed. */
    @Test void everyWaterReads() {
        double[] amounts = {0, 1e-9, 1e-3, 1, 1e3};
        var random = new java.util.Random(4);
        double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;
        var masters = List.of("Ammonia", "CarbonDioxide", "Diethanolamine", "HydrogenChloride", "HydrogenSulfide", "Methyldiethanolamine", "Monoethanolamine");
        for (int k = 0; k < 4000; k++) {
            var n = new double[AXIS.size()];
            for (var m : masters) if (random.nextBoolean()) n[AXIS.indexOf(m)] = amounts[random.nextInt(5)] * random.nextDouble();
            n[AXIS.indexOf("Nitrogen")] = random.nextBoolean() ? 10 * random.nextDouble() : 0;
            n[WATER] = Math.pow(10, 4 * random.nextDouble() - 2);
            var aqueous = new double[AXIS.size()];
            aqueous[WATER] = n[WATER] * random.nextDouble();
            for (var m : masters) aqueous[AXIS.indexOf(m)] = n[AXIS.indexOf(m)] * random.nextDouble();
            var ions = Waters.ions(Map.of("hydrogen_chloride", amounts[random.nextInt(5)] * (random.nextDouble() - .3), "ammonia", amounts[random.nextInt(5)] * (random.nextDouble() - .3),
                    "hydrogen_sulfide", amounts[random.nextInt(4)] * random.nextDouble()), amounts[random.nextInt(5)] * random.nextDouble(), 1e-3 * random.nextDouble());
            var before = n.clone();
            double kelvin = 273.15 + 250 * random.nextDouble();
            double ph = READER.pH(n, null, aqueous, ions, aqueous[WATER] * WATER_KG, kelvin, 1e5 * (1 + 30 * random.nextDouble()));
            assertTrue(Double.isFinite(ph) && ph > -12 && ph < 20, "a water " + k + " reads pH " + ph);
            assertArrayEquals(before, n, 0);
            low = Math.min(low, ph); high = Math.max(high, ph);
        }
        System.out.printf(Locale.ROOT, "A4_ANY pH %.3f to %.3f%n", low, high);
    }

    /** A list that names no acid and no base has a water all the same; one without water, or records, has none. */
    @Test void aListWithoutTheChemistryReadsItsWater() {
        var plain = READER.on(List.of("Nitrogen", "Water"));
        double[] n = {1, 55.5};
        assertEquals(7, plain.pH(n, null, new double[] {0, 55.5}, WaterReader.Ions.NONE, 1, 298.15, 1e5), .01);
        assertEquals(8.28, plain.pH(n, null, new double[] {0, 55.5}, Waters.ions(0, 0, 0, 110e-6 / .10009), 1, 298.15, 1e5), .01);
        assertTrue(Double.isNaN(WaterReader.of(AqueousRecords.NONE, List.of("Nitrogen", "Water")).pH(n, null, new double[] {0, 55.5}, WaterReader.Ions.NONE, 1, 298.15, 1e5)));
        assertFalse(plain.waters(new double[] {60, 55.5}));
        assertTrue(plain.waters(n));
    }

    /** The pH a wall and a screen read of a water with sulfur dioxide alone, 1 g in 100 g at 20 C: the law's own ({@link AqueousLawTest}). */
    @Test void sulfurDioxideMakesAnAcidWater() {
        assertEquals(1.40, ph(moles("Water", 1 / WATER_KG, "SulfurDioxide", .1561), WaterReader.Ions.NONE, 293.15), .05);
    }
}
