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
 *  loop purges      hydrogen header, import
 *       |                    |  |
 *     X-801 -----------------+--+
 *      ##
 *      ##
 *    raw gas, tail gas
 * </pre>
 * The adsorbers' product is the header (owner, 2026-12-28: a refinery's stands at low pressure): the set gives at its set pressure and takes the feed that makes it, so what the units' make-up compressors draw
 * sets the raw gas's flow by itself. The raw gas's valve holds only the most it may take. A hydrogen import stands behind a check valve half a bar under the product: it carries the units until the adsorbers
 * give, and whenever they draw more than those make.
 *
 * <p>The adsorbers take the feed that replaces what their product's line took, and no setting of theirs asks for more. So the loops' purges can bring more than they take while the units draw little hydrogen: a relief
 * on the purges' line gives the rest to the fuel gas, over the raw gas's own pressure, so it never lets that out.</p>
 */
public final class HydrogenRig extends HydroUnitRig {
    /** The box. */
    public static final BlockPos BELOW = new BlockPos(-14, 0, -31), ABOVE = new BlockPos(44, 44, 44);
    /** The hydrogen's two ends on the north edge, from the base: where the header leaves and where the loops' purges come in. */
    static final BlockPos HEADER_END = new BlockPos(32, 0, -27), PURGES_END = new BlockPos(12, 0, -27);
    /** The raw gas's supply over its valve, and what takes the tail gas, under the pressure the beds are let down to, Pa. */
    static final double RAW_SUPPLY = 25e5, TAIL_MAIN = 1.3e5;
    /** The purges' relief: the pressure it opens at, Pa, over what the raw gas's supply can bring the line to; its line's bore, m; the fuel gas main behind it, Pa. */
    static final String PURGE_RELIEF = "PURGE RELIEF";
    static final double RELIEF_PRESSURE = relief(RAW_SUPPLY), RELIEF_BORE = .1, FUEL_MAIN = 3e5;
    /** What takes the header's hydrogen where the unit stands alone, Pa: under the import, as a frame's suction draws from it too. */
    private static final double HEADER_SINK = HydrogenUnit.IMPORT_PRESSURE - 1e5;

    private HydrogenRig(PlantBuilder plant) {
        super(plant, new CrudeUnitPlant.Rig(plant), HydrogenUnit.SIZED);
    }

    /** The unit at {@code base}; nothing is placed yet. */
    public static HydrogenRig of(ServerLevel level, BlockPos base) {
        var plant = ColumnTestWorld.refineryBuilder(level, base, BELOW, ABOVE);
        plant.services = Service::hydrogen;
        return new HydrogenRig(plant);
    }

    /** The unit beside its rack, east of the main rack, its battery limit on the rack's centre line at {@code limit}; nothing is placed yet. The set's headers look to the rack. */
    public static HydrogenRig racked(ServerLevel level, BlockPos limit) {
        var side = RefineryPlot.Side.EAST;
        var plan = UnitPlans.hydrogen(UnitPlans.feet(HydrogenUnit.SIZED), RefineryPlot.NARROWEST);
        var plant = racked(level, plan, side, limit, null);
        plant.services = Service::hydrogen;
        var rig = new HydrogenRig(plant);
        rig.stands(plan, side, null);
        return rig;
    }

    /** The units, the lines and the valves' bodies. */
    public void build() {
        plant.hold();
        rack();
        if (racked()) byPlan(HydrogenUnit.ADSORBERS, (front, x, z) -> purifier(HydrogenUnit.ADSORBERS, front, x, z));
        else purifier(HydrogenUnit.ADSORBERS, Heading.NORTH, 0, 0);
        lines();
        install();
    }

    /** The import's: behind it stands another plant's network. */
    @Override
    Map<String, End> unitBoundaries() {
        return Map.of(HydrogenUnit.IMPORT_VALVE, checked(HydrogenUnit.IMPORT_VALVE));
    }

    private void lines() {
        // Every run out of a nozzle and off the edge first, so no line takes another's.
        // Beside the rack the raw gas comes from the far end, and the tail gas leaves straight out behind the set, the shortest way for the widest line; what goes to the other units and comes from them, and
        // the import, stand at the battery limit.
        var raw = racked() ? atFarEnd(HydrogenUnit.RAW, generator(), 0) : edge(HydrogenUnit.RAW, generator(), -10, 0, 40, NORTH, 4);
        var purges = racked() ? atLimit(HydrogenUnit.PURGES, generator(), -8, true) : openEdge(HydrogenUnit.PURGES, generator(), PURGES_END, SOUTH, 4);
        var header = racked() ? atLimit(HydrogenUnit.HEADER, sink(), -12, true) : openEdge(HydrogenUnit.HEADER, sink(), HEADER_END, SOUTH, 4);
        var imported = racked() ? atLimit(HydrogenUnit.IMPORT, generator(), -16, false) : edge(HydrogenUnit.IMPORT, generator(), 38, 0, -27, SOUTH, 4);
        var relief = racked() ? atLimit(PURGE_RELIEF, sink(), -20, false) : edge(PURGE_RELIEF, sink(), 22, 0, -27, SOUTH, 4);
        var feed = lead(HydrogenUnit.ADSORBERS, Role.FEED);
        var product = lead(HydrogenUnit.ADSORBERS, Role.PRODUCT);
        var regeneration = lead(HydrogenUnit.ADSORBERS, Role.REGENERATION_OUTLET);
        var tail = racked() ? ahead(HydrogenUnit.TAIL, sink(), regeneration) : edge(HydrogenUnit.TAIL, sink(), 0, 0, 40, NORTH, 4);

        line(HydrogenUnit.RAW, raw, feed, sized.bore(HydrogenUnit.FEED), GASES);
        tee(HydrogenUnit.PURGES, purges, HydrogenUnit.RAW, false, PURGES_BORE);
        branch(PURGE_RELIEF, HydrogenUnit.PURGES, relief, false, RELIEF_BORE);
        line(HydrogenUnit.TAIL, regeneration, tail, sized.bore(HydrogenUnit.TAIL));
        line(HydrogenUnit.HEADER, product, header, sized.bore(HydrogenUnit.HEADER));
        tee(HydrogenUnit.IMPORT, imported, HydrogenUnit.HEADER, true, sized.bore(HydrogenUnit.HEADER));
        check(HydrogenUnit.IMPORT_VALVE, HydrogenUnit.IMPORT);

        // The most it may take.
        valve(HydrogenUnit.RAW, HydrogenUnit.RAW, true, Duty.FLOW, SPARE * rawKilograms());
        valve(PURGE_RELIEF, PURGE_RELIEF, true, Duty.PRESSURE, RELIEF_PRESSURE);
        gauge(HydrogenUnit.HEADER);
        // Joined, each unit's own compressors draw its make-up and its own valve lets its purge out.
        if (joined) return;
        valve(HydrogenUnit.PURGES, HydrogenUnit.PURGES, true, Duty.FLOW, kilograms(purges()));
        valve(HydrogenUnit.HEADER + " flow", HydrogenUnit.HEADER, false, Duty.FLOW, takes());
    }

    /** The three purges' line, m: 23 mol/s at 23 bar, some 12 m/s. */
    static final double PURGES_BORE = .05;

    /** The loops' purges as one, mol/s; what the loops take, kg/s; the raw gas at the sheet's rate, kg/s. */
    static Map<String, Double> purges() {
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

    @Override
    UnitSheet sheet() {
        return UnitSheet.hydrogen();
    }

    @Override
    protected void settings() {
        long set = tools.fluidId(unit(HydrogenUnit.ADSORBERS));
        var r = plant.world.registrations().get(set);
        var slots = plant.world.adsorberCharge(set);
        if (r == null || r.spec().purifier() == null || slots == null) throw new IllegalStateException(HydrogenUnit.ADSORBERS + " is not registered");
        // Stack after stack until its beds, at the size the sheet gave them, take no more.
        while (slots.insertItem(0, AdsorbentItem.stack(HydrogenUnit.ADSORBENT, 64), false).isEmpty()) { }
        int items = plant.world.adsorberChargeItems(set);
        if (items == 0 || items < plant.world.adsorberChargeCapacity(set)) throw new IllegalStateException(HydrogenUnit.ADSORBERS + " holds " + items + " items of " + plant.world.adsorberChargeCapacity(set));
        plant.world.edit(set, r.revision(), r.device(), r.spec().withPurifier(new Purifier(HydrogenUnit.PRODUCT_PRESSURE, HydrogenUnit.TAIL_PRESSURE, Purifier.StepMode.FEED_VOLUME, 60, HydrogenUnit.STEP_VOLUMES,
                HydrogenUnit.PURGE_RATIO, HydrogenUnit.EQUALIZATIONS, true)));
        supply(HydrogenUnit.RAW, new FluidDeviceSpec(1, HydrogenUnit.RAW_TEMPERATURE, RAW_SUPPLY, fractions(HydrogenUnit.RAW_GAS)), sized.bore(HydrogenUnit.FEED), true);
        sink(HydrogenUnit.TAIL, sized.bore(HydrogenUnit.TAIL), TAIL_MAIN, fractions(HydrogenUnit.RAW_GAS));
        sink(PURGE_RELIEF, RELIEF_BORE, FUEL_MAIN, fractions(purges()));
        supply(HydrogenUnit.IMPORT, new FluidDeviceSpec(1, HydrogenUnit.IMPORT_TEMPERATURE, HydrogenUnit.IMPORT_PRESSURE, fractions(HydrogenUnit.HYDROGEN)), sized.bore(HydrogenUnit.HEADER), true);
        if (joined) return;
        supply(HydrogenUnit.PURGES, new FluidDeviceSpec(1, TreatingUnit.LEAN_TEMPERATURE, HydroUnit.ABSORBER.pressure(), fractions(purges())), PURGES_BORE, true);
        sink(HydrogenUnit.HEADER, sized.bore(HydrogenUnit.HEADER), HEADER_SINK, fractions(HydrogenUnit.HYDROGEN));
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

    /** The header's pressure beside the adsorbers, Pa; 0 before its first reading. */
    public double header() {
        var reading = plant.world.instrumentPipeReading(tools.id(lines.get(HydrogenUnit.HEADER).get(1)));
        return reading == null ? 0 : reading.pressure();
    }

    /** What a report finds away from the unit's sets: the header, the import, the set's product by its purity and its recovery. */
    public List<String> misses() {
        var out = new ArrayList<String>();
        double header = header() / HydrogenUnit.PRODUCT_PRESSURE;
        if (!(header > HydrogenUnit.IMPORT_PRESSURE / HydrogenUnit.PRODUCT_PRESSURE && header < 1.02)) out.add("the header at " + header + " of its pressure");
        if (imports() > 0) out.add("the import gives " + imports() + " kg/s");
        var bed = adsorbers() == null ? null : adsorbers().bed();
        if (bed == null || bed.purity() == null || !(bed.purity() >= PURITY)) out.add("the hydrogen's purity " + (bed == null ? null : bed.purity()));
        if (bed == null || bed.recovery() == null || !(bed.recovery() >= RECOVERY)) out.add("the hydrogen's recovery " + (bed == null ? null : bed.recovery()));
        return out;
    }

    /** What a report finds of the loops' purges as the set takes them. */
    @Override
    public List<String> purgeMisses() {
        return purged("the purges to " + HydrogenUnit.ADSORBERS, crossing(HydrogenUnit.PURGES), kilograms(purges()));
    }

    /**
     * The least a report asks of the set. The purity is the least new beds pass through: they warm as they take their first loads, and a warm bed holds less. Computed from a run's beds it falls to
     * 0.9978 some 16,000 ticks after the start, is 0.998 again 5,500 later and ends at the sheet's 0.9995 (batch 2026-12-25-amine-absorption, TEST_WORLD_HYDROGEN_PLAN.md); the sheet's own test
     * holds that end. The recovery is the design's 75.5 % less two points.
     */
    static final double PURITY = .9975, RECOVERY = .735;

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
        out.append(String.format(Locale.ROOT, "; header %.2f bar, import %.4f kg/s %.0f kg, %.0f C; kg/s", header() / 1e5, imports(), imported(), temperature(HydrogenUnit.HEADER) - 273.15));
        for (var stream : List.of(HydrogenUnit.RAW, HydrogenUnit.PURGES, PURGE_RELIEF, HydrogenUnit.IMPORT, HydrogenUnit.TAIL, HydrogenUnit.HEADER)) out.append(String.format(Locale.ROOT, " %s %.3f", stream, crossing(stream)));
        out.append(String.format(Locale.ROOT, "; H2S ppm purges %.1f tail %.1f", 1e6 * sulfide(HydrogenUnit.PURGES), 1e6 * sulfide(HydrogenUnit.TAIL)));
        return out.toString();
    }

    /** The share of hydrogen sulfide in what stands in the line {@code stream}, by moles; NaN before its first reading. */
    private double sulfide(String stream) {
        var view = plant.world.view(tools.id(lines.get(stream).get(1)));
        // A line's block shows its contents in its pipe's reading, a vessel's in its state.
        var phases = view == null ? null : view.pipeInfo() != null ? view.pipeInfo().contents().phaseMoles() : view.state() == null ? null : view.state().phaseMoles();
        if (phases == null) return Double.NaN;
        double all = 0, sulfide = 0;
        int at = model().components().indexOf("HydrogenSulfide");
        for (var phase : phases) for (int c = 0; c < phase.length; c++) {
            all += phase[c];
            if (c == at) sulfide += phase[c];
        }
        return all > 0 ? sulfide / all : Double.NaN;
    }

    /** What the unit took in less what it gave since its first tick, kg. */
    public double imbalance() {
        double sum = 0;
        for (var stream : List.of(HydrogenUnit.RAW, HydrogenUnit.PURGES, PURGE_RELIEF, HydrogenUnit.IMPORT, HydrogenUnit.TAIL, HydrogenUnit.HEADER)) sum += booked(stream);
        return sum;
    }
}
