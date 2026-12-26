package com.wormzjl.icheme.science.flowsheet.unit;

import com.wormzjl.icheme.science.flowsheet.Calculation;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFailure;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.Port;
import com.wormzjl.icheme.science.flowsheet.SheetTags;
import com.wormzjl.icheme.science.flowsheet.UnitModel;
import com.wormzjl.icheme.science.flowsheet.WiredUnit;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.purifier.GasPurifier;
import com.wormzjl.icheme.science.purifier.PurifierTable;

import java.util.List;

/**
 * The adsorber set as a gas purifier on a sheet (batch 2026-12-23-test-world-hydroprocessing, PG), by {@link GasPurifier}: gas in, purified
 * gas and off gas out at the one temperature that keeps the energy. The product leaves at the feed's pressure less
 * {@link GasPurifier#PRESSURE_DROP}, or at the door's set pressure; the off gas as the built set gives it
 * ({@link PurifierTable#offGasPressure}), or at the feed's pressure where that is lower.
 *
 * <p>The placeholder the test world's three hydroprocessing sheets still run, off the palette: package T of batch
 * 2026-12-25-pressure-swing-adsorption moves them to {@link AdsorberUnit} and removes it.
 */
public final class PurifierUnit implements UnitModel {
    public static final String TYPE = "adsorber", IN = "in", PRODUCT = "product", OFF_GAS = "off_gas";
    /** The hydrogen sulfide in the feed and in the product, mole shares; the hydrogen in the product and in the off gas, mol/s; the temperature both leave at, K; the off gas's pressure, Pa. */
    public static final String TEMPERATURE = "temperature", SULFIDE_IN = "sulfide_in", SULFIDE_OUT = "sulfide_out", HYDROGEN = "hydrogen_out", HYDROGEN_LOST = "hydrogen_lost", OFF_GAS_PRESSURE = "off_gas_pressure";
    private static final String H2 = "Hydrogen", H2S = "HydrogenSulfide";

    @Override public List<Port> ports(Params params) {
        return List.of(Port.in(IN), Port.out(PRODUCT), Port.out(OFF_GAS));
    }

    /** The product's pressure, Pa: the feed's less the drop, or the door's set. */
    public static double pressure(Params params, double feed) {
        return params.text("pressure_mode", "inlet").equals("set") ? params.number("pressure") : feed - GasPurifier.PRESSURE_DROP;
    }

    @Override public List<Calculation> calculations(WiredUnit u) {
        return List.of(u.calculation(List.of(u.wire(IN)), List.of(u.out(PRODUCT), u.out(OFF_GAS)), (board, report) -> {
            var in = board.stream(u.wire(IN));
            if (in.empty()) {
                u.write(board, report, PRODUCT, in);
                u.write(board, report, OFF_GAS, in);
                return;
            }
            var thermo = u.thermo();
            double pressure = pressure(u.params(), in.pressure());
            if (!(pressure > 0)) throw new FlowsheetFailure("unit.pressure");
            if (in.pressure() < pressure + GasPurifier.PRESSURE_DROP * (1 - 1e-9)) report.note(Note.warning(u.id(), "purifier.pressure"));
            double vent = Math.min(PurifierTable.offGasPressure(pressure), in.pressure());
            var split = GasPurifier.split(in.amountsView(), in.enthalpy(), thermo.axis().indexOf(H2), in.temperature(),
                    (moles, kelvin) -> thermo.atTemperature(kelvin, pressure, moles, SolidInventory.EMPTY).enthalpy(), (moles, kelvin) -> thermo.atTemperature(kelvin, vent, moles, in.solids()).enthalpy());
            var product = thermo.atTemperature(split.temperature(), pressure, split.product(), SolidInventory.EMPTY, SheetTags.share(thermo, in.tags(), 0));
            var offGas = thermo.atEnthalpy(vent, split.offGasEnergy(), split.offGas(), split.temperature(), in.solids(), in.tags());
            int sulfide = thermo.axis().indexOf(H2S), hydrogen = thermo.axis().indexOf(H2);
            report.reading(TEMPERATURE, split.temperature());
            report.reading(OFF_GAS_PRESSURE, vent);
            report.reading(SULFIDE_IN, share(in, sulfide));
            report.reading(SULFIDE_OUT, share(product, sulfide));
            report.reading(HYDROGEN, hydrogen < 0 ? 0 : split.product()[hydrogen]);
            report.reading(HYDROGEN_LOST, hydrogen < 0 ? 0 : split.offGas()[hydrogen]);
            u.write(board, report, PRODUCT, product);
            u.write(board, report, OFF_GAS, offGas);
        }));
    }

    private static double share(FlowStream stream, int component) {
        double total = stream.total();
        return component < 0 || !(total > 0) ? 0 : stream.amountsView()[component] / total;
    }
}
