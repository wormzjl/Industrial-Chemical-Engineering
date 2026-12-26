package com.wormzjl.icheme.testworld;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.flowsheet.unit.PurifierUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;

import java.util.List;
import java.util.Map;

/**
 * The amine absorber in the gas loop of one hydroprocessing unit (batch 2026-12-25-amine-absorption, T1.5): it takes the hydrogen sulfide out of the
 * separator's gas ahead of the purifier, behind the purge's branch. Its gas has no set; its solvent is what the unit's lean pump is laid out for.
 *
 * @param tag      its tag
 * @param unit     the unit it stands in, as {@link TreatingUnit#LEAN_PUMPS} names it
 * @param diameter m, by Size all
 * @param pressure its top's on the sheet, Pa: under the separator by its trays and its lines, over what the purifier takes gas from
 */
public record LoopAbsorber(String tag, String unit, double diameter, double pressure) {
    /** The streams at its four nozzles; the treated gas goes on as the purifier's feed. */
    public static final String GAS = "sour gas", LEAN = "LEAN SOLVENT", RICH = "RICH SOLVENT";
    /** Its trays, each an equilibrium stage. */
    public static final int TRAYS = 15;

    /** The pump that feeds it. It is read here and not held: {@link TreatingUnit} reads {@link HydroUnit}'s constants while it is made. */
    public TreatingUnit.LeanPump pump() {
        for (var pump : TreatingUnit.LEAN_PUMPS) if (pump.unit().equals(unit)) return pump;
        throw new IllegalStateException("No lean pump for " + unit);
    }

    /** Its settings on the sheet, its top at {@code top} Pa. */
    private String settings(double top) {
        return "{\"assay\":\"\",\"service\":\"AMINE\",\"stages\":" + TRAYS + ",\"top_pressure\":" + top + ",\"stage_drop\":" + HydroUnit.TRAY_DROP + ",\"diameter\":" + diameter + ",\"condenser\":\"NONE\"}";
    }

    /** It on {@code sheet} at ({@code x}, {@code y}): {@code splitter}'s purifier outlet through it to {@code purifier}. The loop may be torn behind it, so its gas has a first estimate: {@code hydrogen} mol/s. */
    void on(HydroUnitSheets.Sheet sheet, MaterialCatalog catalog, String splitter, String treated, String purifier, double hydrogen, int x, int y) {
        sheet.unit(tag, "column", x, y, settings(pressure));
        sheet.stream(GAS, splitter, "out/purifier", tag, ColumnUnit.FEED);
        sheet.feed(LEAN, tag, ColumnUnit.SOLVENT, TreatingUnitSheets.lean(catalog, pump()));
        sheet.guess(treated, tag, ColumnUnit.OVERHEAD, purifier, PurifierUnit.IN, new Flowsheet.Feed(TreatingUnit.LEAN_TEMPERATURE, pressure, Map.of("Hydrogen", hydrogen), List.of()));
        sheet.stream(RICH, tag, ColumnUnit.BOTTOMS, null, null);
    }

    /**
     * The facts of a unit's sheet: two lines stay at their sizes of {@code sized}. The purifier's off gas {@code line} carries the loop's whole hydrogen sulfide while no solvent runs, of which
     * the sheet has under a part in 100,000 there. The rich solvent leaves the column slowly enough to part from its gas, one size over what its flow alone asks.
     */
    static SizingFacts kept(HydroUnit.Sized sized, String line) {
        return kept(SizingFacts.NONE, sized, List.of(line, RICH));
    }

    /** {@code facts}, and the lines {@code names} at their sizes of {@code sized}. */
    static SizingFacts kept(SizingFacts facts, HydroUnit.Sized sized, List<String> names) {
        var out = facts;
        for (String name : names) out = out.with(name, new SizingFacts.LineFacts(SizingFacts.Mode.FIXED, null, null, sized.lines().get(name), new JsonObject(), new JsonObject()));
        return out;
    }

    /** The door of its design, its top at {@code top} Pa: a plant holds it at the least its purifier takes, where a sheet has the separator's pressure less the lines'. */
    ColumnDoor door(double top) {
        return ColumnDoor.of(CrudeUnitPlant.json(settings(top)));
    }

    /** The column of design {@code input}, its nozzles to {@code front}. */
    EquipmentShape shape(V3ColumnInput input, EquipmentShape.Heading front) {
        var shape = EquipmentShape.column(diameter, ColumnDesign.of(input, door(input.topPressurePascal()).choices()).trays(), front, EquipmentShape.minimumSkirt(diameter));
        ColumnDesign.misfit(shape).ifPresent(reason -> {
            throw new IllegalStateException(tag + ": " + reason);
        });
        return shape;
    }

    /**
     * The pressure of the gas it takes with its top at {@code top} Pa, its trays' drop over it. No valve stands ahead of it that throttles, so the separator before it
     * stands there too, and a loop's make-up can hold no other pressure.
     */
    static double takesFrom(double top) {
        return top + TRAYS * HydroUnit.TRAY_DROP;
    }

    /** Its design at {@code top} Pa on the gas and the solvent of the settled sheet's {@code streams}: the loop's own flow, which it takes as it comes. */
    V3ColumnInput design(MaterialCatalog catalog, Map<String, FlowStream> streams, double top) {
        String network = FluidMaterialCatalog.networkPackage(catalog);
        var axis = FluidThermodynamics.forNetwork(catalog, network).components();
        FlowStream gas = streams.get(GAS), lean = streams.get(LEAN);
        if (gas == null || lean == null) throw new IllegalStateException("The stored sheet of " + unit + " has no " + tag);
        return door(top).absorber(network, axis, gas.amounts(), gas.temperature(), lean.amounts(), lean.temperature());
    }
}
