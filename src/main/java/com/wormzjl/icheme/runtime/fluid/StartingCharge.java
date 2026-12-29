package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.StorageTable;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * What a closed vessel or a storage tank is placed holding (owner, 2026-12-28): its amounts, mol by compound id ({@code Water} for the water), and its temperature, K. A
 * vessel's pressure follows from its volume by the flash; a tank's is the atmosphere's over it, and its charge is its unit's ({@link StorageUnit}). A vessel whose placing names none is placed empty (decision D54). It is read once, when the placing applies: the applied
 * registration no longer names it, so neither a load nor a rebuild gives it again. What it puts in is booked as one {@code MINT} record at the vessel
 * ({@link LineCarry}), as a line's first fill is at its fitting, and not as constructed stock. No player's action names one.
 */
public record StartingCharge(Map<String, Double> moles, double temperature) {
    /** How far the charge's volume may stand from the vessel's, a share of it. */
    private static final double CLOSURE = 1e-9;
    private static final int MOST_TRIALS = 100;

    public StartingCharge {
        var held = new TreeMap<String, Double>();
        double total = 0;
        for (var entry : moles.entrySet()) {
            double n = Objects.requireNonNull(entry.getValue());
            if (entry.getKey().isBlank() || entry.getKey().length() > 256) throw new IllegalArgumentException("Invalid compound of a starting charge");
            if (!Double.isFinite(n) || n < 0) throw new IllegalArgumentException("A starting charge of " + n + " mol of " + entry.getKey());
            total += n;
            held.put(entry.getKey(), n);
        }
        if (!(total > 0) || !Double.isFinite(total)) throw new IllegalArgumentException("A starting charge of nothing");
        if (!Double.isFinite(temperature) || !(temperature > 0)) throw new IllegalArgumentException("A starting charge at " + temperature + " K");
        moles = Collections.unmodifiableMap(held);
    }

    /** {@code empty}, the node {@code record}'s placing makes, holding this charge. A charge the vessel or the property data cannot hold is refused, as a device's setting is, never held. */
    PassiveNetwork.Reservoir in(PassiveNetwork.Reservoir empty, WorldTopologyLedger.Registration record, FluidThermodynamics model) {
        var spec = record.spec();
        if (record.device().kind() != TopologyCompiler.Kind.RESERVOIR) throw new IllegalArgumentException("Only a vessel is placed with a starting charge");
        boolean tank = StorageCut.cut(record);
        if (!tank && Placement.cutUnit(record)) throw new IllegalArgumentException("A unit holds its accounts: it is placed with no starting charge");
        if (!tank && spec.vented()) throw new IllegalArgumentException("An open vessel is placed with no starting charge");
        var ids = model.components();
        var amounts = new double[ids.size()];
        for (var entry : moles.entrySet()) {
            int c = ids.indexOf(entry.getKey());
            if (c < 0) throw new IllegalArgumentException("A starting charge of " + entry.getKey() + ", which the property data has not");
            amounts[c] = entry.getValue();
        }
        if (tank) {
            var open = model.flashTP(temperature, StorageTable.surface(record.device().position().y(), spec.levelHeight()), amounts, () -> { });
            if (!(open.volume() <= spec.volume())) throw new IllegalArgumentException("A starting charge of " + open.volume() + " m³ in a tank of " + spec.volume());
            return new PassiveNetwork.Reservoir(empty.id(), empty.elevation(), open, empty.kind(), empty.inventory().with(amounts, open.internalEnergy(), SolidInventory.EMPTY));
        }
        var state = state(model, amounts, spec.volume());
        // The charge fills the vessel to its wall, which holds it from now on.
        return new PassiveNetwork.Reservoir(empty.id(), empty.elevation(), state, empty.kind(),
                empty.inventory().with(amounts, state.internalEnergy(), SolidInventory.EMPTY).withRigid(true));
    }

    /** {@code amounts} in {@code volume} m³ at this temperature: the pressure, within the property data's range, at which they fill it. A gas's volume falls with its pressure along a line in the logarithms. */
    private FluidThermodynamics.State state(FluidThermodynamics model, double[] amounts, double volume) {
        model.domain().requireInputTemperature(temperature);
        var box = model.domain().envelope();
        double low = DeterministicMath.log(box.minimumPressure()), high = DeterministicMath.log(box.maximumPressure());
        double over = DeterministicMath.log(flash(model, amounts, low).volume() / volume), under = DeterministicMath.log(flash(model, amounts, high).volume() / volume);
        if (!(over >= 0)) throw new IllegalArgumentException("A starting charge that leaves the vessel under " + box.minimumPressure() + " Pa, the property data's least pressure");
        if (!(under <= 0)) throw new IllegalArgumentException("A starting charge over " + box.maximumPressure() + " Pa in its vessel, the property data's highest pressure");
        int side = 0;
        for (int k = 0; k < MOST_TRIALS; k++) {
            double at = over == under ? low : (low * under - high * over) / (under - over);
            if (!(at > low && at < high)) at = .5 * (low + high);
            var state = flash(model, amounts, at);
            double off = DeterministicMath.log(state.volume() / volume);
            if (Math.abs(off) <= CLOSURE) return state;
            // The end that stays has its distance halved, so the next trial moves it.
            if (off > 0) {
                low = at;
                over = off;
                if (side > 0) under /= 2;
                side = 1;
            } else {
                high = at;
                under = off;
                if (side < 0) over /= 2;
                side = -1;
            }
        }
        throw new IllegalArgumentException("A starting charge that boils in its vessel at one pressure: its temperature and amounts do not state it");
    }

    private FluidThermodynamics.State flash(FluidThermodynamics model, double[] amounts, double logarithm) {
        return model.flashTP(temperature, DeterministicMath.exp(logarithm), amounts, () -> { });
    }
}
