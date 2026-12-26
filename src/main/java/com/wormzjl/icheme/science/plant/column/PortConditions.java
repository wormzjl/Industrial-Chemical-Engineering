package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.machine.SteamEjector;

/**
 * A port's pressure and temperature before the column's first solve (batch 2026-10-28-column-operation, plan 4.2): the
 * design's stage pressure at the port's stage, V3's {@code P_top + (j - 1) * drop} for tray j, the sump at the bottom
 * tray's, and the design's own temperature there (the feed's, a steam's, the condenser's overhead). A solve's table
 * replaces the temperature; until then nothing flows through a port (its valve's target is 0). Minecraft-free.
 */
public final class PortConditions {
    /** The motive port's temperature before any steam came, K: steam at {@link SteamEjector#LEAST_MOTIVE} is saturated at 446 K. */
    private static final double MOTIVE_TEMPERATURE = 450;

    private PortConditions() {
    }

    /** A port's pressure, Pa, and temperature, K. */
    public record Conditions(double pressure, double temperature) {
    }

    /** The estimate for port {@code port} number {@code index} of a column built from {@code trays} and run at {@code point}. */
    public static Conditions estimate(ColumnOperatingPoint point, ColumnTrays trays, Port port, int index) {
        return switch (port) {
            case FEED -> new Conditions(stage(point, trays, trays.feed()), point.feedTemperature());
            case SOLVENT -> new Conditions(point.topPressure(), point.solvent().temperature());
            case STEAM -> new Conditions(stage(point, trays, trays.steam().get(index)), point.steam().get(index).temperature());
            // An absorber's gas leaves at its top tray, near the solvent's temperature.
            case OFF_GAS, SOUR_WATER, DISTILLATE -> new Conditions(point.topPressure(), point.solvent() != null ? point.solvent().temperature() : point.condenserTemperature());
            case DRAW -> new Conditions(stage(point, trays, trays.draws().get(index)), point.feedTemperature());
            case BOTTOMS -> new Conditions(stage(point, trays, trays.trays()), point.feedTemperature());
            case MOTIVE -> new Conditions(SteamEjector.LEAST_MOTIVE, MOTIVE_TEMPERATURE);
        };
    }

    /** The stage the {@link Port#FEED} port of a column solved on {@code design} enters: its feed's, an absorber's gas under the last tray. */
    public static int feedStage(V3ColumnInput design) {
        return design.absorber() ? design.furtherFeeds().getFirst().stageNumber() : design.feedStageNumber();
    }

    /** The pressure at stage {@code j}, Pa: stage {@code trays + 1} is the sump. */
    private static double stage(ColumnOperatingPoint point, ColumnTrays trays, int j) {
        return stage(point.topPressure(), point.stageDrop(), trays.trays(), j);
    }

    /**
     * The pressure at stage {@code j} of a column of {@code trays} trays, Pa, with {@code interval} Pa between trays (V3's
     * {@code V3ColumnProblemResolver.pressureProfile}): tray 1 at the top, stage {@code trays + 1} (the sump) at the bottom tray's.
     */
    public static double stage(double top, double interval, int trays, int j) {
        return top + (Math.min(Math.max(j, 1), trays) - 1) * interval;
    }

    /**
     * The pressure of port {@code port} number {@code index} of a column solved on {@code design} with {@code interval} Pa
     * between trays, Pa ({@link #stage}): the feed at its feed tray, a steam at its stage, a draw at its tray, the bottoms at
     * the bottom tray, the condenser's ports and an absorber's solvent at the top (WP8 of batch 2026-11-27-port-lines-and-desalter-unit); the ejector's
     * motive steam at the least pressure the ejector works on, whatever the stages. NaN for a draw or a steam the design does
     * not have.
     */
    public static double pressure(V3ColumnInput design, double interval, Port port, int index) {
        double top = design.topPressurePascal();
        int trays = design.stageCount();
        return switch (port) {
            case FEED -> stage(top, interval, trays, feedStage(design));
            case STEAM -> index >= 0 && index < design.steamFeeds().size() ? stage(top, interval, trays, design.steamFeeds().get(index).stageNumber()) : Double.NaN;
            case DRAW -> index >= 0 && index < design.sideDraws().size() ? stage(top, interval, trays, design.sideDraws().get(index).trayNumber()) : Double.NaN;
            case BOTTOMS -> stage(top, interval, trays, trays);
            case OFF_GAS, SOUR_WATER, DISTILLATE, SOLVENT -> top;
            case MOTIVE -> SteamEjector.LEAST_MOTIVE;
        };
    }
}
