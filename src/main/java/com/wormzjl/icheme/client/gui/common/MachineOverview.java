package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.runtime.fluid.MachineView;
import com.wormzjl.icheme.science.machine.ShaftNetwork;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Layout and drawing for the shaft machine's schematic and supporting glass. */
public final class MachineOverview {
    private static final int GLASS_TOP = 72;
    private static final int GLASS_FOOT = 50;
    private static final int INSET = 6;
    private static final int GAP = 10;
    private static final int DIAGRAM_HEIGHT = 72;
    private static final int DETAILS_HEIGHT = 100;
    private static final int DETAILS_MIN_WIDTH = 130;
    private static final int FIGURE_MIN_WIDTH = 90;

    private MachineOverview() {}

    /** The diagram and details use glass content coordinates. The view clips them when they stack. */
    public record Layout(Rect door, Rect glass, Rect viewport, Rect diagram, Rect details, int contentHeight) {
        public int barX() {
            return viewport.right() - ScrollView.BAR;
        }
    }

    public static Layout layout(int width, int height) {
        int side = FluidGuiLayout.side(width);
        int doorHeight = height - FluidGuiLayout.DOOR_TOP - FluidGuiLayout.DOOR_FOOT;
        var door = new Rect(10, FluidGuiLayout.DOOR_TOP, side - 10, doorHeight);
        var glass = new Rect(side + 15, GLASS_TOP, width - side - 20, height - GLASS_FOOT - GLASS_TOP);
        var viewport = new Rect(glass.x() + INSET, glass.y() + INSET, glass.w() - 2 * INSET, glass.h() - 2 * INSET - 1);
        if (viewport.w() >= FIGURE_MIN_WIDTH + GAP + DETAILS_MIN_WIDTH) {
            int contentHeight = Math.max(viewport.h(), DETAILS_HEIGHT);
            int barWidth = contentHeight > viewport.h() ? ScrollView.BAR + 2 : 0;
            int figureWidth = Math.clamp(viewport.w() / 3, FIGURE_MIN_WIDTH, 130);
            var diagram = new Rect(viewport.x(), viewport.y(), figureWidth, contentHeight);
            int detailsX = diagram.right() + GAP;
            if (viewport.right() - detailsX - barWidth >= DETAILS_MIN_WIDTH) {
                var details = new Rect(detailsX, viewport.y(), viewport.right() - detailsX - barWidth, contentHeight);
                return new Layout(door, glass, viewport, diagram, details, contentHeight);
            }
        }
        int stackHeight = DIAGRAM_HEIGHT + GAP + DETAILS_HEIGHT;
        int contentHeight = Math.max(viewport.h(), stackHeight);
        int barWidth = contentHeight > viewport.h() ? ScrollView.BAR + 2 : 0;
        int top = viewport.y() + (contentHeight - stackHeight) / 2;
        var diagram = new Rect(viewport.x(), top, viewport.w() - barWidth, DIAGRAM_HEIGHT);
        var details = new Rect(viewport.x(), diagram.bottom() + GAP, viewport.w() - barWidth, DETAILS_HEIGHT);
        return new Layout(door, glass, viewport, diagram, details, contentHeight);
    }

    /** Draw the viewed machine and its own shaft ends. Motion colour comes from the accepted view. */
    public static void draw(Canvas canvas, Layout layout, int offset, ShaftNetwork.Kind kind, @Nullable MachineView view,
                            HeatControlColumn.Texts texts) {
        if (view == null) {
            canvas.batch(() -> drawMachine(canvas, layout.viewport(), kind, false, false));
            return;
        }
        boolean hasCurve = kind == ShaftNetwork.Kind.MOTOR && view.ratedPower() > 0 && view.designSpeed() > 0;
        var diagram = layout.diagram().moved(0, -offset);
        var details = layout.details().moved(0, -offset);
        canvas.clip(layout.viewport());
        canvas.batch(() -> {
            if (diagram.y() == details.y()) {
                int divider = diagram.right() + GAP / 2;
                canvas.vLine(divider, diagram.y(), diagram.bottom(), Palette.LINE);
            } else {
                int divider = diagram.bottom() + GAP / 2;
                canvas.hLine(diagram.x(), diagram.right() - 1, divider, Palette.LINE);
            }
            double rpm = view.speed();
            var coupling = view.coupling();
            drawMachine(canvas, diagram, kind, coupling == null ? rpm > 0 : coupling.createSpeed() > 0,
                    coupling == null ? rpm > 0 : coupling.trainSpeed() > 0);
            if (hasCurve) {
                int curveHeight = Math.min(details.h(), 180);
                var curve = new Rect(details.x(), details.y() + (details.h() - curveHeight) / 2, details.w(), curveHeight);
                MotorCurve.draw(canvas, curve, view.ratedPower(), view.designSpeed(), rpm, view.shaftPower(), texts);
            } else {
                drawNameplate(canvas, details, MachineColumn.nameplate(view, texts), texts.get(MachineColumn.KEY + "nameplate"));
            }
        });
        canvas.unclip();
    }

    private static void drawMachine(Canvas canvas, Rect box, ShaftNetwork.Kind kind, boolean inputTurning, boolean outputTurning) {
        int x = box.x() + box.w() / 2;
        int y = box.y() + box.h() / 2;
        int input = inputTurning ? Palette.ACCENT : Palette.LINE;
        int output = outputTurning ? Palette.ACCENT : Palette.LINE;
        switch (kind) {
            case MOTOR, CREATIVE_MOTOR -> {
                shaft(canvas, x + 21, x + 40, y, output);
                motor(canvas, x, y);
            }
            case GENERATOR -> {
                shaft(canvas, x - 40, x - 21, y, input);
                motor(canvas, x, y);
            }
            case GEARBOX -> {
                shaft(canvas, x - 40, x - 21, y + 6, input);
                shaft(canvas, x + 21, x + 40, y - 6, output);
                housing(canvas, x - 23, y - 16, 46, 32);
                housing(canvas, x - 17, y - 2, 17, 17);
                housing(canvas, x, y - 14, 20, 20);
                canvas.hLine(x - 12, x - 6, y + 6, input);
                canvas.hLine(x + 6, x + 14, y - 6, output);
            }
            case CREATE_COUPLING -> {
                shaft(canvas, x - 40, x - 4, y, input);
                shaft(canvas, x + 4, x + 40, y, output);
                housing(canvas, x - 12, y - 11, 9, 22);
                housing(canvas, x + 4, y - 11, 9, 22);
                canvas.hLine(x - 3, x + 4, y - 6, Palette.MUTED);
                canvas.hLine(x - 3, x + 4, y + 6, Palette.MUTED);
            }
            case STEAM_TURBINE, GAS_TURBINE -> {
                shaft(canvas, x + 19, x + 40, y, output);
                housing(canvas, x - 25, y - 9, 15, 18);
                housing(canvas, x - 10, y - 13, 14, 26);
                housing(canvas, x + 4, y - 16, 17, 32);
                if (kind == ShaftNetwork.Kind.STEAM_TURBINE) {
                    housing(canvas, x - 22, y - 24, 8, 15);
                    housing(canvas, x + 8, y + 15, 12, 13);
                } else {
                    housing(canvas, x + 5, y - 26, 13, 11);
                    canvas.hLine(x - 32, x - 26, y, Palette.MUTED);
                }
            }
            case COMBUSTION_ENGINE -> {
                shaft(canvas, x + 22, x + 40, y, output);
                housing(canvas, x - 22, y - 10, 46, 23);
                for (int cylinder = 0; cylinder < 3; cylinder++) {
                    housing(canvas, x - 18 + 13 * cylinder, y - 19, 10, 11);
                }
                housing(canvas, x - 31, y - 16, 9, 27);
            }
            case SHAFT, CASING -> throw new IllegalArgumentException("No standalone page for " + kind);
        }
        if (kind != ShaftNetwork.Kind.CREATE_COUPLING) {
            canvas.fill(x - 29, y + 31, x + 30, y + 34, Palette.LINE);
        }
    }

    private static void motor(Canvas canvas, int x, int y) {
        housing(canvas, x - 24, y - 14, 48, 28);
        housing(canvas, x - 7, y - 22, 16, 9);
        for (int rib = -12; rib <= 12; rib += 6) {
            canvas.vLine(x + rib, y - 10, y + 11, Palette.LINE);
        }
    }

    private static void shaft(Canvas canvas, int left, int right, int y, int colour) {
        canvas.fill(left, y - 1, right, y + 2, colour);
    }

    private static void housing(Canvas canvas, int x, int y, int width, int height) {
        canvas.fill(x, y, x + width, y + height, Palette.PANEL);
        canvas.outline(x, y, width, height, Palette.MUTED);
    }

    /** A nameplate's lines under its heading, centred in {@code box}; the substation's page draws its own with it. */
    static void drawNameplate(Canvas canvas, Rect box, List<String[]> rows, String title) {
        if (rows.isEmpty()) return;
        Measure measure = canvas.measure();
        int left = box.x() + 6;
        int right = box.right() - 6;
        int width = right - left;
        int valueWidth = rows.stream().mapToInt(row -> measure.width(row[1])).max().orElse(0);
        boolean stacked = valueWidth * 2 + 12 > width;
        int labelWidth = stacked ? width : width - valueWidth - 8;
        var heading = measure.wrap(title, width);
        int height = heading.size() * Measure.LINE + 6;
        for (var row : rows) {
            height += (measure.wrap(row[0], labelWidth).size()
                    + (stacked ? measure.wrap(row[1], width).size() : 0)) * Measure.LINE + 3;
        }
        int y = box.y() + Math.max(4, (box.h() - height) / 2);
        for (String line : heading) {
            canvas.text(line, left, y, Palette.MUTED);
            y += Measure.LINE;
        }
        canvas.hLine(left, right - 1, y, Palette.LINE);
        y += 6;
        for (int index = 0; index < rows.size(); index++) {
            var row = rows.get(index);
            var labels = measure.wrap(row[0], labelWidth);
            var values = stacked ? measure.wrap(row[1], width) : List.<String>of();
            if (index % 2 != 0)
                canvas.fill(left - 2, y - 1, right + 2, y + (labels.size() + values.size()) * Measure.LINE + 1, DialogColumns.BAND);
            if (!stacked) canvas.text(row[1], right - measure.width(row[1]), y, Palette.ACCENT);
            for (String line : labels) {
                canvas.text(line, left, y, Palette.TEXT);
                y += Measure.LINE;
            }
            for (String line : values) {
                canvas.text(line, left, y, Palette.ACCENT);
                y += Measure.LINE;
            }
            y += 3;
        }
    }
}
