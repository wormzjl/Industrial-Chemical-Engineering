package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Purifier;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.item.AdsorbentItem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static net.minecraft.core.Direction.*;

/**
 * U-800, the hydrogen unit of the reaction test world, as a plant (batch 2026-12-25-amine-absorption, package T): {@link HydrogenUnit#SIZED}'s equipment laid west to east, north up.
 *
 * <pre>
 *  loop purges                            hydrogen header, import
 *       |        A-801     A-802     A-803          |  |
 *       |         ##        ##        ##
 *     X-801       ##        ##        ##
 *      ##         ##        ##        ##
 *      ##       K-801     K-802     K-803
 *    raw gas
 * </pre>
 * The adsorber set gives hydrogen at its set pressure and takes the feed that makes it, so the header's pressure sets the raw gas's flow by itself: each stage's drive holds its volume at suction, and what the
 * header does not take at {@link HydrogenUnit#HEADER_PRESSURE} goes back to the first stage. The raw gas's valve holds only the most it may take. A hydrogen import stands behind a check valve four bar under
 * the header: it fills the empty loops, which would take the unit alone over 7 minutes of play, and gives nothing once they are full.
 */
public final class HydrogenRig extends HydroUnitRig {
    /** The box. */
    public static final BlockPos BELOW = new BlockPos(-14, 0, -31), ABOVE = new BlockPos(96, 44, 44);
    /** The hydrogen's two ends on the north edge, from the base: where the header leaves and where the loops' purges come in. */
    static final BlockPos HEADER_END = new BlockPos(88, 0, -27), PURGES_END = new BlockPos(12, 0, -27);
    /** The first stage's spillback; the raw gas's supply over its valve, and what takes the tail gas, under the pressure the beds are let down to, Pa. */
    static final String SPILL = "HEADER SPILLBACK";
    static final double RAW_SUPPLY = 25e5, TAIL_MAIN = 1.3e5, SPILL_BORE = .15;
    /** The spare the unit carries over the make-ups on fresh catalyst: the raw gas's valve and the frames' volumes. */
    static final double SPARE = 1.2;
    /**
     * What each stage's drive holds at suction, m³/s: {@link #SPARE} times the make-ups, 792 mol/s, at 22 bar and 320 K, and at 41.2 and 81.1 bar and 313 K. The motors' rating, kW, a fifth over the 2,090 kW a
     * stage takes there, and their base speeds, rpm: the speed each frame gives that volume at.
     */
    static final List<Double> VOLUMES = List.of(.970, .511, .2657), SPEEDS = List.of(590., 620., 500.);
    static final double KILOWATTS = 2500;
    /** The blocks between two stages, and the first's place, from the base. */
    private static final int STAGES_APART = 24, FIRST_STAGE = 24;

    private HydrogenRig(PlantBuilder plant) {
        super(plant, new CrudeUnitPlant.Rig(plant), HydrogenUnit.SIZED);
    }

    /** The unit at {@code base}; nothing is placed yet. */
    public static HydrogenRig of(ServerLevel level, BlockPos base) {
        var plant = ColumnTestWorld.refineryBuilder(level, base, BELOW, ABOVE);
        plant.services = Service::hydrogen;
        return new HydrogenRig(plant);
    }

    /** The units, the lines and the valves' bodies. */
    public void build() {
        plant.hold();
        purifier(HydrogenUnit.ADSORBERS, Heading.NORTH, 0, 0);
        for (int k = 0; k < STAGES; k++) {
            int x = FIRST_STAGE + STAGES_APART * k;
            compressor(HydrogenUnit.COMPRESSORS.get(k), Heading.NORTH, KILOWATTS, SPEEDS.get(k), x, 22);
            cooler(HydrogenUnit.COOLERS.get(k), Heading.NORTH, x - 2, -16);
        }
        lines();
        install();
        powered(HydrogenUnit.COOLERS.toArray(String[]::new));
        for (int k = 0; k < STAGES; k++) holds(HydrogenUnit.COMPRESSORS.get(k), VOLUMES.get(k));
    }

    private static final int STAGES = HydrogenUnit.STAGES.size();

    private void lines() {
        // Every run out of a nozzle and off the edge first, so no line takes another's.
        var raw = edge(HydrogenUnit.RAW, generator(), -10, 0, 40, NORTH, 4);
        var tail = edge(HydrogenUnit.TAIL, sink(), 0, 0, 40, NORTH, 4);
        var purges = openEdge(HydrogenUnit.PURGES, generator(), PURGES_END, SOUTH, 4);
        var header = openEdge(HydrogenUnit.HEADER, sink(), HEADER_END, SOUTH, 4);
        var imported = edge(HydrogenUnit.IMPORT, generator(), 93, 0, -27, SOUTH, 4);
        var feed = lead(HydrogenUnit.ADSORBERS, Role.FEED);
        var product = lead(HydrogenUnit.ADSORBERS, Role.PRODUCT);
        var regeneration = lead(HydrogenUnit.ADSORBERS, Role.REGENERATION_OUTLET);
        var stages = new ArrayList<Lead[]>();
        for (int k = 0; k < STAGES; k++) {
            String frame = HydrogenUnit.COMPRESSORS.get(k), cooler = HydrogenUnit.COOLERS.get(k);
            stages.add(new Lead[]{lead(frame, Role.SUCTION), lead(frame, Role.DISCHARGE), lead(cooler, Role.PROCESS_INLET), lead(cooler, Role.PROCESS_OUTLET)});
        }

        line(HydrogenUnit.RAW, raw, feed, sized.bore(HydrogenUnit.FEED));
        tee(HydrogenUnit.PURGES, purges, HydrogenUnit.RAW, false, PURGES_BORE);
        line(HydrogenUnit.TAIL, regeneration, tail, sized.bore(HydrogenUnit.TAIL));
        var from = product;
        for (int k = 0; k < STAGES; k++) {
            var stage = stages.get(k);
            String in = "hydrogen " + (2 * k + 1), out = "hydrogen " + (2 * k + 2);
            line(in, from, stage[0], sized.bore(in));
            line(out, stage[1], stage[2], sized.bore(out));
            from = stage[3];
        }
        line(HydrogenUnit.HEADER, from, header, HydrogenUnit.HEADER_BORE);
        tee(HydrogenUnit.IMPORT, imported, HydrogenUnit.HEADER, true, HydrogenUnit.HEADER_BORE);
        check(HydrogenUnit.IMPORT_VALVE, HydrogenUnit.IMPORT);

        valve(HydrogenUnit.RAW, HydrogenUnit.RAW, true, Duty.FLOW, SPARE * rawKilograms());
        spillback(SPILL, HydrogenUnit.HEADER, HydrogenUnit.PRODUCT, SPILL_BORE, HydrogenUnit.HEADER_PRESSURE);
        gauge(HydrogenUnit.PRODUCT);
        gauge(HydrogenUnit.HEADER);
        // Joined, each loop's own valves let its make-up in and its purge out.
        if (joined) return;
        valve(HydrogenUnit.PURGES, HydrogenUnit.PURGES, true, Duty.FLOW, kilograms(purges()));
        valve(HydrogenUnit.HEADER + " flow", HydrogenUnit.HEADER, false, Duty.FLOW, takes());
    }

    /** The three purges' line, m: 23 mol/s at 23 bar, some 12 m/s. */
    private static final double PURGES_BORE = .05;

    /** The loops' purges as one, mol/s; what the loops take, kg/s; the raw gas at the sheet's rate, kg/s. */
    private static Map<String, Double> purges() {
        var out = new LinkedHashMap<String, Double>();
        for (var loop : HydrogenUnit.LOOPS) loop.purge().forEach((id, n) -> out.merge(id, n, Double::sum));
        return out;
    }

    static double takes() {
        return HydrogenUnit.LOOPS.stream().mapToDouble(loop -> kilograms(HydrogenUnit.makeup(loop.takes()).amounts())).sum();
    }

    static double rawKilograms() {
        var out = new LinkedHashMap<String, Double>();
        HydrogenUnit.RAW_GAS.forEach((id, share) -> out.put(id, share * HydrogenUnit.RAW_FLOW));
        return kilograms(out);
    }

    private static double kilograms(Map<String, Double> amounts) {
        var catalog = MaterialRuntime.active();
        var model = com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.forNetwork(catalog, com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(catalog));
        double sum = 0;
        for (var e : amounts.entrySet()) sum += e.getValue() * model.molecularWeights()[model.components().indexOf(e.getKey())];
        return sum;
    }

    /** {@code amounts} by component as shares on the network's axis. */
    private double[] fractions(Map<String, Double> amounts) {
        var axis = plant.world.model().components();
        double[] out = new double[axis.size()];
        double total = amounts.values().stream().mapToDouble(Double::doubleValue).sum();
        amounts.forEach((id, n) -> out[axis.indexOf(id)] = n / total);
        return out;
    }

    /** The items of adsorbent that fill the set. */
    static final int CHARGE = 1190;

    @Override
    protected void settings() {
        long set = tools.fluidId(unit(HydrogenUnit.ADSORBERS));
        var r = plant.world.registrations().get(set);
        var slots = plant.world.adsorberCharge(set);
        if (r == null || r.spec().purifier() == null || slots == null) throw new IllegalStateException(HydrogenUnit.ADSORBERS + " is not registered");
        for (int left = CHARGE; left > 0; ) {
            int n = Math.min(64, left);
            int refused = slots.insertItem(0, AdsorbentItem.stack(HydrogenUnit.ADSORBENT, n), false).getCount();
            if (refused == n) throw new IllegalStateException(HydrogenUnit.ADSORBERS + " holds " + plant.world.adsorberChargeItems(set) + " items");
            left -= n - refused;
        }
        plant.world.edit(set, r.revision(), r.device(), r.spec().withPurifier(new Purifier(HydrogenUnit.PRODUCT_PRESSURE, HydrogenUnit.TAIL_PRESSURE, Purifier.StepMode.FEED_VOLUME, 60, HydrogenUnit.STEP_VOLUMES,
                HydrogenUnit.PURGE_RATIO, HydrogenUnit.EQUALIZATIONS, true)));
        for (var cooler : HydrogenUnit.COOLERS) cools(cooler, HydrogenUnit.COOLED);
        supply(HydrogenUnit.RAW, new FluidDeviceSpec(1, HydrogenUnit.RAW_TEMPERATURE, RAW_SUPPLY, fractions(HydrogenUnit.RAW_GAS)), sized.bore(HydrogenUnit.FEED), true);
        sink(HydrogenUnit.TAIL, sized.bore(HydrogenUnit.TAIL), TAIL_MAIN, fractions(HydrogenUnit.RAW_GAS));
        supply(HydrogenUnit.IMPORT, new FluidDeviceSpec(1, HydrogenUnit.COOLED, HydrogenUnit.IMPORT_PRESSURE, fractions(HydrogenUnit.HYDROGEN)), HydrogenUnit.HEADER_BORE, true);
        if (joined) return;
        supply(HydrogenUnit.PURGES, new FluidDeviceSpec(1, TreatingUnit.LEAN_TEMPERATURE, HydroUnit.ABSORBER.pressure(), fractions(purges())), PURGES_BORE, true);
        sink(HydrogenUnit.HEADER, HydrogenUnit.HEADER_BORE, HydroCrackerUnit.CRACKER_LOOP_PRESSURE, fractions(HydrogenUnit.HYDROGEN));
    }

    @Override
    protected Map<String, Double> oils() {
        return Map.of();
    }

    @Override
    protected double charge() {
        return takes();
    }

    @Override
    protected List<String> products() {
        return List.of(HydrogenUnit.TAIL, HydrogenUnit.HEADER);
    }

    // ---- the readings ------------------------------------------------------------------------------------------------------

    /** The set's page. */
    public FluidView.@Nullable Purifier adsorbers() {
        var view = plant.world.view(tools.fluidId(unit(HydrogenUnit.ADSORBERS)));
        return view == null ? null : view.purifier();
    }

    /** What the adsorbers give, kg/s; 0 before their first cycle. */
    private double product() {
        var view = adsorbers();
        return view == null || view.product() == null ? 0 : view.product();
    }

    /** The set's product counts as full at this share of what the loops take. */
    private static final double FULL_PRODUCT = .95;

    /** What the unit reaches on its way up: the set's first and full product, and the header over the import's pressure, so the unit carries the loops alone. */
    @Override
    public Map<String, java.util.function.BooleanSupplier> marks() {
        var out = new LinkedHashMap<String, java.util.function.BooleanSupplier>();
        out.put("first product", () -> product() > 0);
        out.put("full product", () -> product() >= FULL_PRODUCT * takes());
        out.put("the import shut", () -> product() > 0 && imports() <= 0);
        out.putAll(super.marks());
        return out;
    }

    /** What the import gives, kg/s, and what it has given, kg. */
    public double imports() {
        return crossing(HydrogenUnit.IMPORT);
    }

    public double imported() {
        return booked(HydrogenUnit.IMPORT);
    }

    /** The header's pressure at the last cooler, Pa; 0 before its first reading. */
    public double header() {
        var reading = plant.world.instrumentPipeReading(tools.id(lines.get(HydrogenUnit.HEADER).get(1)));
        return reading == null ? 0 : reading.pressure();
    }

    /** What a report finds away from the unit's sets: the header, the import, the set's product by its purity and its recovery. */
    public List<String> misses() {
        var out = new ArrayList<String>();
        double header = header() / HydrogenUnit.HEADER_PRESSURE;
        if (!(header > HydrogenUnit.IMPORT_PRESSURE / HydrogenUnit.HEADER_PRESSURE && header < 1.02)) out.add("the header at " + header + " of its pressure");
        if (imports() > 0) out.add("the import gives " + imports() + " kg/s");
        var bed = adsorbers() == null ? null : adsorbers().bed();
        if (bed == null || bed.purity() == null || !(bed.purity() >= PURITY)) out.add("the hydrogen's purity " + (bed == null ? null : bed.purity()));
        if (bed == null || bed.recovery() == null || !(bed.recovery() >= RECOVERY)) out.add("the hydrogen's recovery " + (bed == null ? null : bed.recovery()));
        return out;
    }

    /** The least the set gives at rest: the design's 99.89 % and 75.5 % less a tenth of a point and two points. */
    static final double PURITY = .998, RECOVERY = .735;

    /** The unit in one line, from the published readings: bar, degrees C, kg/s, percent. */
    public String status() {
        var out = new StringBuilder();
        var page = adsorbers();
        var view = plant.world.view(tools.fluidId(unit(HydrogenUnit.ADSORBERS)));
        out.append(String.format(Locale.ROOT, "X-801 %s", view == null ? "stands" : view.status()));
        if (page != null) {
            out.append(String.format(Locale.ROOT, " feed %.3f product %.3f tail %.3f kg/s charge %s %s", page.feed(), page.product(), page.offGas(), page.charge(), page.alarms()));
            var bed = page.bed();
            if (bed != null) out.append(String.format(Locale.ROOT, " purity %s recovery %s cycle %.0f s speed %s of %s m/s", bed.purity(), bed.recovery(), bed.seconds(), bed.speed(), bed.lift()));
        }
        for (var tag : HydrogenUnit.COMPRESSORS) out.append(String.format(Locale.ROOT, "; %s %.3f m3/s %s", tag, driven(tag), duty(tag)));
        out.append(String.format(Locale.ROOT, "; header %.2f bar, import %.4f kg/s %.0f kg, spill %.3f kg/s, %.0f C; kg/s", header() / 1e5, imports(), imported(), through(SPILL), temperature(HydrogenUnit.HEADER) - 273.15));
        for (var stream : List.of(HydrogenUnit.RAW, HydrogenUnit.PURGES, HydrogenUnit.IMPORT, HydrogenUnit.TAIL, HydrogenUnit.HEADER)) out.append(String.format(Locale.ROOT, " %s %.3f", stream, crossing(stream)));
        return out.toString();
    }

    /** What the unit took in less what it gave since its first tick, kg. */
    public double imbalance() {
        double sum = 0;
        for (var stream : List.of(HydrogenUnit.RAW, HydrogenUnit.PURGES, HydrogenUnit.IMPORT, HydrogenUnit.TAIL, HydrogenUnit.HEADER)) sum += booked(stream);
        return sum;
    }
}
