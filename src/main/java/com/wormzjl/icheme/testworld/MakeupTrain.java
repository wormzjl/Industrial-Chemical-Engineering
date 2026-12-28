package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.machine.Motor;
import com.wormzjl.icheme.science.material.MaterialRuntime;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * A hydroprocessing unit's make-up compression (batch 2026-12-25-amine-absorption, package T; owner, 2026-12-28: a refinery's hydrogen header stands at low pressure, and each unit has its own make-up compressor):
 * stages with a cooler behind each, from U-800's header to the make-up valve of the unit's gas loop. Its stages follow from the two pressures: as few as leave no frame over {@link #HOTTEST}, each as hot as the
 * others. The sheet draws it ({@link HydroUnitSheets.Sheet#train}), the plant builds it ({@link HydroUnitRig#train}).
 *
 * @param frames  the frames' tags, from the header
 * @param coolers the cooler's behind each
 * @param stages  the pressure behind each cooler, Pa; the last is what the spillback holds ahead of the make-up valve
 */
public record MakeupTrain(List<String> frames, List<String> coolers, List<Double> stages) {
    /** The hottest a hydrogen compressor may leave its gas, K (135 °C, API 618). */
    static final double HOTTEST = 408.15;
    /** What each cooler brings the gas to, K, and may lose, Pa: as built it loses next to nothing, so the sheet stands that much over {@link #stages}. */
    static final double COOLED = 313.15, COOLER_DROP = .5e5;
    /** The discharge over the loop's pressure where the make-up enters: the make-up valve passes its most on far less than this 5 %. */
    static final double MARGIN = 1.05;
    /** The least base speed a motor has, rpm ({@code MotorDesign}). */
    private static final double LEAST_BASE = 300;
    /** (n - 1) / n of hydrogen's compression as the sheets' frames have it. */
    private static final double EXPONENT = .367;

    public MakeupTrain {
        frames = List.copyOf(frames);
        coolers = List.copyOf(coolers);
        stages = List.copyOf(stages);
    }

    /** The train into a loop that stands at {@code loop}, Pa, where the make-up enters; its frames and its coolers numbered on from {@code frame} and {@code cooler}. */
    static MakeupTrain of(String frame, String cooler, double loop) {
        double to = MARGIN * loop;
        for (int n = 1; ; n++) {
            double low = COOLED, high = 2 * HOTTEST;
            for (int k = 0; k < 50; k++) {
                double hot = (low + high) / 2;
                if (reached(hot, n) < to) low = hot;
                else high = hot;
            }
            if (high > HOTTEST) continue;
            double hot = high;
            // To a tenth of a bar, as a set point is given.
            return new MakeupTrain(tags(frame, n), tags(cooler, n), IntStream.rangeClosed(1, n).mapToObj(k -> 1e4 * Math.rint(reached(hot, k) / 1e4)).toList());
        }
    }

    /** The pressure behind {@code n} stages that each leave the gas at {@code hot}, K. */
    private static double reached(double hot, int n) {
        double pressure = HydrogenUnit.HEADER_PRESSURE;
        for (int k = 0; k < n; k++) pressure = pressure * Math.pow(hot / (k == 0 ? HydrogenUnit.HEADER_TEMPERATURE : COOLED), 1 / EXPONENT) - COOLER_DROP;
        return pressure;
    }

    private static List<String> tags(String first, int n) {
        int dash = first.indexOf('-') + 1, number = Integer.parseInt(first.substring(dash));
        return IntStream.range(0, n).mapToObj(k -> first.substring(0, dash) + (number + k)).toList();
    }

    /** The line into frame {@code k}, the first the unit's make-up from the header; the one between frame {@code k} and its cooler; the one behind the last cooler, to the loop. */
    static String into(int k) {
        return k == 0 ? HydroUnit.MAKEUP : "make-up " + 2 * k;
    }

    static String outOf(int k) {
        return "make-up " + (2 * k + 1);
    }

    String last() {
        return into(frames.size());
    }

    /** What the last cooler gives at and the spillback holds, Pa. */
    double discharge() {
        return stages.getLast();
    }

    /**
     * A frame's drive.
     *
     * @param volume    what it holds at suction, m³/s: the unit's make-up on the sheet with {@link HydroUnitRig#SPARE}
     * @param power     what that takes, W
     * @param speed     the frame's speed at that volume, rpm
     * @param base      the motor's base speed, rpm: the frame's, as a frame's torque goes with its pressures and a motor gives its full torque up to its base speed; a small frame turns under the least a motor has
     * @param kilowatts the motor's rating, which gives that power at the frame's speed
     */
    record Drive(double volume, double power, double speed, double base, double kilowatts) {
    }

    /** Frame {@code k}'s drive on the settled sheet's {@code streams}, its frame {@code shape}. */
    static Drive drive(int k, Map<String, FlowStream> streams, EquipmentShape shape) {
        FlowStream in = streams.get(into(k)), out = streams.get(outOf(k));
        var catalog = MaterialRuntime.active();
        double sheet = FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog)).flashTP(in.temperature(), in.pressure(), in.amounts(), () -> {
        }).volume();
        double volume = HydroUnitRig.SPARE * sheet, power = HydroUnitRig.SPARE * (out.enthalpy() - in.enthalpy());
        double speed = UnitRatings.compressorSpeed(shape.diameter()) * volume / UnitDesign.displacement(shape), base = Math.max(LEAST_BASE, speed);
        return new Drive(volume, power, speed, base, Motor.ratingFor(power * base / speed) / 1000);
    }
}
