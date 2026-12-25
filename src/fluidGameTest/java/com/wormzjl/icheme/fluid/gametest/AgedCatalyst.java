package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.reactor.BedLife;
import com.wormzjl.icheme.science.reactor.BedSolve;
import com.wormzjl.icheme.science.reactor.BedStream;
import com.wormzjl.icheme.science.reactor.EngineBedThermo;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import com.wormzjl.icheme.testworld.HydroCatalysts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** A reactor's catalyst after hours of a unit's stored sheet, for the review worlds that start on aged catalyst (batch 2026-12-23-test-world-hydroprocessing). */
final class AgedCatalyst {
    private AgedCatalyst() {}

    /** The streams of the sheet {@code simulatorCase}, by name. */
    static Map<String, FlowStream> streams(byte[] simulatorCase, FluidThermodynamics model) {
        try {
            var body = SheetBody.unpack(simulatorCase);
            return SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), model).run().streams();
        } catch (SheetBody.Refused e) {
            throw new IllegalStateException("The stored sheet is refused", e);
        }
    }

    static FluidThermodynamics model() {
        var catalog = MaterialRuntime.active();
        return FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog));
    }

    /**
     * Each zone of {@code reactor} after {@code hours} on {@code oil} at {@code oilKelvin}, {@code gas} at {@code gasKelvin} (NaN: its own) and
     * {@code cold} as its quench: as the sheet's {@code age_hours} lays it ({@link BedLife#aged}).
     */
    static List<CatalystState> of(ReactorDesign reactor, FluidThermodynamics model, FlowStream oil, double oilKelvin, FlowStream gas, double gasKelvin, FlowStream cold, double hours) {
        var catalog = MaterialRuntime.active();
        var thermo = new EngineBedThermo(model);
        var axis = thermo.axis(model.tagModel().tags());
        var design = TrickleBedUnit.filled(reactor, catalog.catalysts());
        var feed = bed(model, oil, oilKelvin, false);
        var hydrogen = bed(model, gas, gasKelvin, true);
        var quench = bed(model, cold, Double.NaN, true);
        double drawn = quench.mass(axis.molarMass());
        var takes = new ArrayList<BedStream>();
        for (double set : design.sets().quenchKilogramsPerSecond()) takes.add(quench.times(set / drawn));
        var pellets = reactor.zones().stream().map(zone -> Pellet.of(zone.catalyst().orElseThrow(), catalog.catalysts())).toList();
        return BedLife.aged(pellets, Collections.nCopies(pellets.size(), HydroCatalysts.LOADED), hours, (span, worn) -> {
            var solved = (BedSolve.Solved) BedSolve.solve(new BedSolve.Inputs(design, BedSolve.Catalysts.of(design, catalog.catalysts()), catalog.catalyticReactions(), axis,
                    BedSolve.Cuts.of(catalog, catalog.presets().network().packageId(), axis), worn, feed, hydrogen, takes, span), thermo, () -> {
            });
            return new BedLife.Solved(solved.passes(), solved.conditions(), solved.classes(), solved.readings());
        });
    }

    /** {@code stream} as the bed takes it, at {@code kelvin} (NaN: its own); a gas carries nothing in its trace of cuts. */
    private static BedStream bed(FluidThermodynamics model, FlowStream stream, double kelvin, boolean gas) {
        var moles = stream.amounts();
        var kg = gas ? new double[model.tagModel().tagCount()][moles.length] : (stream.tags() == null ? model.tagModel().defaults(moles) : stream.tags()).kg();
        double enthalpy = Double.isNaN(kelvin) ? stream.state() == null ? stream.enthalpy() : stream.state().fluidEnthalpy() : model.equilibriumTP(kelvin, stream.pressure(), moles, () -> {
        }, null).fluidEnthalpy();
        return new BedStream(moles, kg, enthalpy);
    }
}
