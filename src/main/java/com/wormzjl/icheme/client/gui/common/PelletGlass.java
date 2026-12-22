package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.reactor.BedLife;
import com.wormzjl.icheme.science.reactor.CatalystTrial;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * The catalyst shop's glass (batch 2026-12-12-catalyst-item-shop, C2.2 and C2.3; CATALYST_SCREENS_PLAN.md 3.2, option A, and
 * 3.4): on the Design page the pellet's cross-section with the shell the free metals reach, one pore in section to scale with
 * three molecules beside its width, and under them a table on bands, the properties then the sites by function as bars; on
 * the Test page one entry a feed, stacked (each cell under its name). Minecraft-free: the screen and the render tool draw the
 * same thing. Every fill loop draws inside the caller's {@code Canvas.batch}.
 */
public final class PelletGlass {
    private PelletGlass() {
    }

    /** The molecules drawn to the pore's scale, m: a sulfur compound and an asphaltene cluster; the free metal is {@link #freeMetal}. */
    public static final double SULFUR_COMPOUND = .8e-9, ASPHALTENE = 5e-9;

    /** The free metal carriers' diameter, m: the demetallation records' ({@link com.wormzjl.icheme.science.catalyst.Regeneration#freeCarrier}), as the plug rule reads it. */
    public static double freeMetal() {
        return com.wormzjl.icheme.science.catalyst.Regeneration.freeCarrier(com.wormzjl.icheme.science.material.MaterialRuntime.active().reactions());
    }
    /** The drawings' band at the glass's top, px. */
    public static final int DRAWINGS = 51, PELLET = 62;
    /** The pellet's colours: its body, and the shell the free metals reach. */
    public static final int BODY = 0xFF8FA3AE, SHELL = 0xFF3E6F68, SHELL_TEXT = 0xFF6FC2B4;
    private static final int WALL = 0xFF5E6E78, WALL_GRAIN = 0xFF66777F, CHANNEL = 0xFF14202A, ASPHALTENE_COLOUR = 0xFF9C7B5C;

    /** A property's name and value. */
    public record Property(String name, String value) {
    }

    /** A function's name, its bar's share (0 to 1) and its value in words. */
    public record Site(String name, double share, String value) {
    }

    /**
     * What the Design page's glass shows: the form; the size in words; the pore's diameter, m, and in words; the depth the free
     * metals reach as a share of a lobe's radius (NaN: no test yet) and the shell's label (empty before a test); the molecules'
     * labels; the properties (the reach among them, in words); the sites' heading and bars.
     */
    public record Design(CatalystDesign.Form form, String size, double poreMetres, String pore, double reach, String reachLabel, String sulfurLabel,
                         String metalLabel, String asphalteneLabel, List<Property> properties, String sitesTitle, List<Site> sites) {
        public Design {
            properties = List.copyOf(properties);
            sites = List.copyOf(sites);
        }
    }

    /**
     * The Design glass of {@code pellet}: its sites against {@code reference}'s (a bar's full length is twice the reference;
     * a tick marks the reference), the reach of the free metals {@code reach} (the free metal's effectiveness in the
     * atmospheric residue's test; NaN before a test).
     */
    public static Design of(Pellet pellet, @Nullable Pellet reference, double reach, HeatControlColumn.Texts t) {
        String k = CatalystShopColumn.KEY + "glass.";
        var properties = List.of(
                new Property(t.get(k + "surface"), String.format(Locale.ROOT, "%.0f m²/g", pellet.surface() / 1000)),
                new Property(t.get(k + "pore_volume"), String.format(Locale.ROOT, "%.2f cm³/g", pellet.poreVolume() * 1000)),
                new Property(t.get(k + "pellet_density"), String.format(Locale.ROOT, "%.0f kg/m³", pellet.pelletDensity())),
                new Property(t.get(k + "bulk_density"), String.format(Locale.ROOT, "%.0f kg/m³", pellet.bulkDensity())),
                new Property(t.get(k + "porosity"), String.format(Locale.ROOT, "%.2f", pellet.porosity())),
                new Property(t.get(k + "crush"), String.format(Locale.ROOT, "%.1f MPa", pellet.crushStrength() / 1e6)),
                new Property(t.get(k + "cover"), String.format(Locale.ROOT, "%.2f", pellet.cover())),
                new Property(t.get(k + "reach"), Double.isNaN(reach) ? t.get(k + "reach.untested")
                        : t.get(k + "reach.value", String.format(Locale.ROOT, "%.0f", 100 * Math.min(1, reach)))));
        var sites = new ArrayList<Site>();
        double[] own = functions(pellet), ref = reference == null ? null : functions(reference);
        String[] names = {"direct", "hydrogenation", "demetallation", "acid"};
        for (int i = 0; i < names.length; i++) {
            double ratio = ref == null || !(ref[i] > 0) ? Double.NaN : own[i] / ref[i];
            sites.add(new Site(t.get(k + "site." + names[i]), Double.isNaN(ratio) ? 0 : Math.min(1, ratio / 2),
                    Double.isNaN(ratio) ? "-" : String.format(Locale.ROOT, "%.2f", ratio)));
        }
        var d = pellet.design();
        return new Design(d.form(), String.format(Locale.ROOT, "%.1f mm", d.sizeMetres() * 1000), pellet.poreDiameter(),
                String.format(Locale.ROOT, "%.1f nm", pellet.poreDiameter() * 1e9), reach, Double.isNaN(reach) ? "" : t.get(k + "reach"),
                t.get(k + "molecule.sulfur", nm(SULFUR_COMPOUND)), t.get(k + "molecule.metal", nm(freeMetal())), t.get(k + "molecule.asphaltene", nm(ASPHALTENE)),
                properties, t.get(k + "sites"), sites);
    }

    private static String nm(double metres) {
        double v = metres * 1e9;
        return v == Math.rint(v) ? String.format(Locale.ROOT, "%.0f", v) : String.format(Locale.ROOT, "%.1f", v);
    }

    /** A pellet's four functions: the direct route's and the hydrogenation's sites, the demetallation sites and the acid sites. */
    static double[] functions(Pellet p) {
        return new double[]{p.sites() * p.direct(), p.sites() * p.hydrogenation(), p.demetallation(), p.acidSites()};
    }

    /** The drawings' band of {@code box} (the glass's inside): the pellet at the left, the pore at its right. */
    public static Rect drawings(Rect box) {
        return new Rect(box.x() + 1, box.y() + 1, box.w() - 2, DRAWINGS - 1);
    }

    /** The table's area of {@code box}, under the drawings. */
    public static Rect table(Rect box) {
        return new Rect(box.x() + 1, box.y() + DRAWINGS + 4, box.w() - 2, box.h() - DRAWINGS - 5);
    }

    /** The drawings of {@code in} in {@code band}: the pellet's cross-section and the pore, a line under them. */
    public static void drawings(Canvas c, Rect band, Design in) {
        pellet(c, new Rect(band.x() + 1, band.y() + 1, PELLET, band.h() - 1), in);
        pore(c, new Rect(band.x() + PELLET + 5, band.y(), band.w() - PELLET - 6, band.h()), in);
        c.fill(band.x() + 1, band.bottom() + 1, band.right() - 1, band.bottom() + 2, alpha(Palette.LINE, 0x90));
    }

    static int alpha(int argb, int a) {
        return (argb & 0x00FFFFFF) | (a << 24);
    }

    /**
     * Whether ({@code x}, {@code y}) lies in a pellet of {@code form} whose lobe (or disc) radius is {@code r}, centred on
     * ({@code cx}, {@code cy}), grown by {@code grow} (negative: shrunk). A sphere and a cylinder are a disc in section, a
     * trilobe and a quadrilobe their lobes round a core, a ring a disc with a hole of half its radius.
     */
    static boolean inside(CatalystDesign.Form form, double x, double y, double cx, double cy, double r, double grow) {
        return switch (form) {
            case SPHERE, CYLINDER -> Math.hypot(x - cx, y - cy) <= r + grow;
            case RING -> {
                double d = Math.hypot(x - cx, y - cy);
                yield d <= r + grow && d >= r / 2 - grow;
            }
            case TRILOBE, QUADRILOBE -> {
                int lobes = form == CatalystDesign.Form.TRILOBE ? 3 : 4;
                double a = lobes == 3 ? r : r * .9;
                boolean in = Math.hypot(x - cx, y - cy) <= a * .9 + grow;
                for (int k = 0; k < lobes && !in; k++) {
                    double angle = -Math.PI / 2 + k * 2 * Math.PI / lobes + (lobes == 4 ? Math.PI / 4 : 0);
                    in = Math.hypot(x - (cx + a * Math.cos(angle)), y - (cy + a * Math.sin(angle))) <= r + grow;
                }
                yield in;
            }
        };
    }

    /** The radius a pellet of {@code form} draws at in {@code area} (its section fits with room for the scale bar and label). */
    static double radius(CatalystDesign.Form form, Rect area) {
        double across = switch (form) {
            case SPHERE, CYLINDER, RING -> 2;
            case TRILOBE -> 3.8;
            case QUADRILOBE -> 3.6;
        };
        double down = switch (form) {
            case SPHERE, CYLINDER, RING -> 2;
            case TRILOBE -> 3.5;
            case QUADRILOBE -> 3.6;
        };
        return Math.max(2, Math.min(area.w() / across, (area.h() - 27) / down));
    }

    /** The pellet's section in {@code area}: its body, the reached shell a darker rim, the scale bar and the shell's label. */
    static void pellet(Canvas c, Rect area, Design in) {
        var m = c.measure();
        var form = in.form();
        double r = radius(form, area);
        double up = form == CatalystDesign.Form.TRILOBE ? 2 : form == CatalystDesign.Form.QUADRILOBE ? 1.8 : 1;
        double down = form == CatalystDesign.Form.TRILOBE ? 1.5 : form == CatalystDesign.Form.QUADRILOBE ? 1.8 : 1;
        double cx = area.x() + area.w() / 2.0, cy = area.y() + 1 + up * r;
        double shell = Double.isNaN(in.reach()) ? 0 : Math.max(.5, Math.min(1, in.reach()) * r);
        int minY = (int) Math.floor(cy - up * r - 1), maxY = (int) Math.ceil(cy + down * r);
        int minX = (int) Math.floor(cx - 2 * r) - 1, maxX = (int) Math.ceil(cx + 2 * r) + 1;
        for (int y = minY; y <= maxY; y++) {
            int runStart = -1, runColour = 0;
            for (int x = minX; x <= maxX + 1; x++) {
                double px = x + .5, py = y + .5;
                int colour = x > maxX || !inside(form, px, py, cx, cy, r, 0) ? 0 : shell > 0 && !inside(form, px, py, cx, cy, r, -shell) ? SHELL : BODY;
                if (colour != runColour) {
                    if (runColour != 0) c.fill(runStart, y, x, y + 1, runColour);
                    runStart = x;
                    runColour = colour;
                }
            }
        }
        // The size across: a sphere's, a cylinder's and a ring's diameter; a lobed form's width across its lobes.
        double half = switch (form) {
            case TRILOBE -> r * (1 + Math.cos(Math.PI / 6));
            case QUADRILOBE -> r * (1 + .9 * Math.cos(Math.PI / 4));
            default -> r;
        };
        int x0 = (int) Math.round(cx - half), x1 = (int) Math.round(cx + half), y = maxY + 3;
        scaleBar(c, x0, x1, y, in.size());
        // The shell's name under the scale bar, once a test has given its depth: centred on the pellet, within the band.
        String label = in.reachLabel();
        if (!label.isEmpty()) c.text(label, (int) Math.max(area.x() - 1, cx - m.width(label) / 2.0), y + 13, SHELL_TEXT);
    }

    static void scaleBar(Canvas c, int x0, int x1, int y, String label) {
        var m = c.measure();
        c.fill(x0, y, x1, y + 1, Palette.TEXT);
        c.fill(x0, y - 2, x0 + 1, y + 3, Palette.TEXT);
        c.fill(x1 - 1, y - 2, x1, y + 3, Palette.TEXT);
        c.text(label, (x0 + x1 - m.width(label)) / 2, y + 4, Palette.TEXT);
    }

    /**
     * One pore in section across {@code area}: two walls and the channel, 13 px for the pore's diameter, the three molecules
     * to that scale (a molecule wider than the channel overlaps its walls: it does not fit), each labelled by a leader.
     */
    static void pore(Canvas c, Rect area, Design in) {
        var m = c.measure();
        int channel = 13;
        double px = channel / (in.poreMetres() * 1e9); // px per nm
        int wall = 2, tall = 11 + 2 * wall + channel + 22;
        int top = area.y() + Math.max(0, (area.h() - tall) / 2) + 11 + wall, bottom = top + channel, cy = (top + bottom) / 2;
        int x0 = area.x() + 2, x1 = area.right() - 2;
        for (int y = top - wall; y < top; y++) c.fill(x0, y, x1, y + 1, (y & 1) == 0 ? WALL : WALL_GRAIN);
        for (int y = bottom; y < bottom + wall; y++) c.fill(x0, y, x1, y + 1, (y & 1) == 0 ? WALL : WALL_GRAIN);
        c.fill(x0, top, x1, bottom, CHANNEL);
        c.fill(x0 + 4, top, x0 + 5, bottom, Palette.TEXT);
        c.fill(x0 + 2, top, x0 + 7, top + 1, Palette.TEXT);
        c.fill(x0 + 2, bottom - 1, x0 + 7, bottom, Palette.TEXT);
        c.text(in.pore(), x0 + 9, cy - 4, Palette.TEXT);
        int from = x0 + 9 + m.width(in.pore()) + 4, span = Math.max(8, x1 - from);
        double sr = Math.max(1.2, SULFUR_COMPOUND * 1e9 / 2 * px), mr = Math.max(1.2, freeMetal() * 1e9 / 2 * px), ar = Math.min(area.h() / 2.0 - 1, ASPHALTENE * 1e9 / 2 * px);
        double sx = from + sr + 6, mx = from + span * .32, ax = x1 - ar - 4;
        double sy = cy - channel * .2, my = cy + channel * .12;
        disc(c, sx, sy, sr, Palette.WARN);
        disc(c, mx, my, mr, Palette.ACCENT);
        disc(c, ax, cy, ar, ASPHALTENE_COLOUR);
        int above = top - wall - 10, under = bottom + wall + 2;
        label(c, (int) sx, (int) (sy - sr), above, in.sulfurLabel(), Math.max(area.x(), Math.min((int) sx - 4, area.right() - m.width(in.sulfurLabel()))));
        label(c, (int) mx, (int) (my + mr), under, in.metalLabel(), Math.max(area.x(), (int) mx + 4 - m.width(in.metalLabel())));
        label(c, (int) ax, (int) (cy + ar), under + 10, in.asphalteneLabel(), Math.max(area.x(), Math.min((int) ax - 4, area.right() - m.width(in.asphalteneLabel()))));
    }

    /** A filled disc of radius {@code r} centred on ({@code cx}, {@code cy}), row by row. */
    static void disc(Canvas c, double cx, double cy, double r, int colour) {
        for (int y = (int) Math.floor(cy - r); y <= (int) Math.ceil(cy + r); y++) {
            double dy = y + .5 - cy;
            if (Math.abs(dy) > r) continue;
            double half = Math.sqrt(r * r - dy * dy);
            int x0 = (int) Math.round(cx - half), x1 = (int) Math.round(cx + half);
            if (x1 > x0) c.fill(x0, y, x1, y + 1, colour);
        }
    }

    /** A label at ({@code lx}, {@code ty}) joined to its molecule at ({@code x}, {@code y}) by a leader. */
    static void label(Canvas c, int x, int y, int ty, String text, int lx) {
        if (ty < y) c.fill(x, ty + 9, x + 1, y, Palette.MUTED);
        else c.fill(x, y, x + 1, ty, Palette.MUTED);
        c.text(text, lx, ty, Palette.TEXT);
    }

    /** {@code text} broken at its spaces into lines no wider than {@code width}, words whole. */
    static List<String> wrap(Measure m, String text, int width) {
        var lines = new ArrayList<String>();
        String line = "";
        for (var word : text.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && m.width(next) > width) {
                lines.add(line);
                line = word;
            } else line = next;
        }
        lines.add(line);
        return lines;
    }

    /**
     * The table of {@code in} in {@code box}, {@code dy} px scrolled: the properties on bands (a name too long for its value's
     * line wraps, its value under it), then the sites' heading and a bar a function with its value, a tick at the reference.
     * Draws only where {@code draw}; returns its height.
     */
    public static int table(Canvas c, Rect box, Design in, int dy, boolean draw) {
        var m = c.measure();
        int y = box.y() + 2 - dy, band = 0, room = box.w() - 6;
        for (var p : in.properties()) {
            boolean under = m.width(p.name()) + 6 + m.width(p.value()) > room;
            var lines = under ? wrap(m, p.name(), room) : List.of(p.name());
            int h = 10 * (lines.size() + (under ? 1 : 0));
            if (draw) {
                if (band % 2 == 1) c.fill(box.x(), y - 1, box.right(), y + h - 1, DialogColumns.BAND);
                for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), box.x() + 3, y + 10 * i, Palette.TEXT);
                c.text(p.value(), box.right() - 3 - m.width(p.value()), under ? y + 10 * lines.size() : y, Palette.ACCENT);
            }
            y += h;
            band++;
        }
        y += 3;
        var heading = wrap(m, in.sitesTitle(), room);
        if (draw) for (int i = 0; i < heading.size(); i++) c.text(heading.get(i), box.x() + 3, y + 10 * i, Palette.MUTED);
        y += 10 * heading.size() + 1;
        int names = 0, values = 0;
        for (var s : in.sites()) {
            names = Math.max(names, m.width(s.name()));
            values = Math.max(values, m.width(s.value()));
        }
        boolean under = names + 6 + 30 + 4 + values > room;
        for (var s : in.sites()) {
            var lines = under ? wrap(m, s.name(), room) : List.of(s.name());
            int h = 10 * lines.size() + (under ? 10 : 0);
            if (draw) {
                if (band % 2 == 1) c.fill(box.x(), y - 1, box.right(), y + h - 1, DialogColumns.BAND);
                for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), box.x() + 3, y + 10 * i, Palette.TEXT);
                int bx0 = under ? box.x() + 3 : box.x() + 3 + names + 6, by = under ? y + 10 * lines.size() + 1 : y + 1;
                int bx1 = box.right() - 4 - values - 4;
                bar(c, bx0, by, bx1, s.share());
                c.text(s.value(), box.right() - 3 - m.width(s.value()), under ? y + 10 * lines.size() : y, Palette.ACCENT);
            }
            y += h;
            band++;
        }
        return y + dy - box.y();
    }

    /** A bar from {@code x0} to {@code x1} at {@code y}, {@code share} of it filled, a tick at its middle (the reference). */
    static void bar(Canvas c, int x0, int y, int x1, double share) {
        if (x1 - x0 < 4) return;
        c.fill(x0, y, x1, y + 7, Palette.LINE);
        c.fill(x0 + 1, y + 1, x1 - 1, y + 6, CHANNEL);
        c.fill(x0 + 1, y + 1, x0 + 1 + (int) Math.round((x1 - x0 - 2) * Math.max(0, Math.min(1, share))), y + 6, Palette.ACCENT);
        int mid = (x0 + x1) / 2;
        c.fill(mid, y - 1, mid + 1, y + 8, Palette.TEXT);
    }

    // ---- The Test page ----

    /** A feed's entry on the Test glass: its name, its cells (a name and a value each), and a note under them (empty: none). */
    public record Entry(String feed, List<Property> cells, String note, int noteColour) {
        public Entry {
            cells = List.copyOf(cells);
        }
    }

    /**
     * The Test glass's entries from a run's {@code outcomes} (in {@link CatalystTrial.Feed} order; a null outcome waits, or
     * runs where {@code running} and it is the first null), or a line asking for a run where there is none.
     */
    public static List<Entry> entries(@Nullable List<CatalystTrial.@Nullable Outcome> outcomes, boolean running, String broken, HeatControlColumn.Texts t) {
        String k = CatalystShopColumn.KEY + "result.";
        var out = new ArrayList<Entry>();
        boolean seenWaiting = false;
        for (var feed : CatalystTrial.Feed.values()) {
            String name = t.get(CatalystShopColumn.KEY + "feed." + feed.key);
            var o = outcomes == null ? null : outcomes.get(feed.ordinal());
            if (o == null) {
                String note = outcomes == null ? t.get(k + "none") : running && !seenWaiting ? t.get(k + "running") : running ? t.get(k + "waits") : broken.isEmpty() ? t.get(k + "none") : t.get(k + "broken", broken);
                if (running) seenWaiting = true;
                out.add(new Entry(name, List.of(), note, running ? Palette.WARN : Palette.MUTED));
            } else if (o instanceof CatalystTrial.Refused r) out.add(new Entry(name, List.of(), t.get(k + "refused", r.reason()), Palette.WARN));
            else {
                var d = (CatalystTrial.Tested) o;
                var cells = new ArrayList<Property>();
                cells.add(new Property(t.get(k + "sulfur"), percent(d.sulfur())));
                cells.add(new Property(t.get(k + "nitrogen"), percent(d.nitrogen())));
                cells.add(new Property(t.get(k + "metals"), Double.isNaN(d.metals()) ? t.get(k + "no_metals") : percent(d.metals())));
                cells.add(new Property(t.get(k + "effectiveness"), Double.isNaN(d.effectiveness()) ? "-" : String.format(Locale.ROOT, "%.2f", d.effectiveness())));
                cells.add(new Property(t.get(k + "sulfur_after", String.format(Locale.ROOT, "%.0f", CatalystTrial.READ_HOURS)),
                        Double.isNaN(d.sulfurAfter()) ? "-" : percent(d.sulfurAfter())));
                String plug = !Double.isNaN(d.pluggedHours()) ? t.get(k + "plugged_at", String.format(Locale.ROOT, "%.0f", d.pluggedHours()))
                        : !Double.isNaN(d.stoppedHours()) ? t.get(k + "stopped_at", String.format(Locale.ROOT, "%.0f", d.stoppedHours()))
                        : t.get(k + "not_plugged", String.format(Locale.ROOT, "%.0f", BedLife.SPAN_HOURS));
                cells.add(new Property(t.get(k + "plugged"), plug));
                out.add(new Entry(name, cells, d.stoppedWhy().isEmpty() ? "" : t.get(k + "stopped_why", d.stoppedWhy()), Palette.WARN));
            }
        }
        return out;
    }

    /** A share in percent with its sign: one place, two above 99.9, and "> 99.99 %" above that. */
    public static String percent(double share) {
        double p = share * 100;
        if (p > 99.995) return "> 99.99 %";
        return String.format(Locale.ROOT, p > 99.9 ? "%.2f %%" : "%.1f %%", p);
    }

    /**
     * The Test table in {@code box}, {@code dy} px scrolled: one entry a feed on its band, its name across the glass, each cell
     * under it (a value too long for its name's line on the line under it, right-aligned), a note wrapped under them. Draws
     * only where {@code draw}; returns its height.
     */
    public static int test(Canvas c, Rect box, List<Entry> entries, int dy, boolean draw) {
        var m = c.measure();
        int y = box.y() + 2 - dy;
        for (int r = 0; r < entries.size(); r++) {
            var e = entries.get(r);
            var note = e.note().isEmpty() ? List.<String>of() : wrap(m, e.note(), box.w() - 12);
            int lines = 1 + note.size();
            for (var cell : e.cells()) lines += box.x() + 9 + m.width(cell.name()) + 6 + m.width(cell.value()) > box.right() - 3 ? 2 : 1;
            int h = 10 * lines + 2;
            if (draw) {
                if (r % 2 == 1) c.fill(box.x(), y - 1, box.right(), y + h - 1, DialogColumns.BAND);
                c.text(e.feed(), box.x() + 3, y, Palette.TEXT);
                int yy = y + 10;
                for (var cell : e.cells()) {
                    boolean under = box.x() + 9 + m.width(cell.name()) + 6 + m.width(cell.value()) > box.right() - 3;
                    c.text(cell.name(), box.x() + 9, yy, Palette.MUTED);
                    if (under) yy += 10;
                    c.text(cell.value(), box.right() - 3 - m.width(cell.value()), yy, Palette.ACCENT);
                    yy += 10;
                }
                for (var line : note) {
                    c.text(line, box.x() + 9, yy, e.noteColour());
                    yy += 10;
                }
            }
            y += h;
        }
        return y + dy - box.y();
    }
}
