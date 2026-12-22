package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;

import java.util.List;
import java.util.Locale;

/**
 * An electric motor, or its mirror the generator (batch 2026-11-03-rotating-machinery, W4; plan section 6): its design
 * point is its rated power from the IEC list (0.75 kW to 20 MW, the main size), its explicit VFD base speed (legacy poles retain their
 * old meaning). New motors all use a variable-speed drive. Up to {@link #LOW_VOLTAGE} a
 * low-voltage TEFC motor ({@link ProcessUnit#motor}: fins, cowl and turning fan, feet, terminal box), its body
 * {@link ProcessUnit#motorDiameter} across; above it a large motor ({@link ProcessUnit#largeMotor}: octagonal stator,
 * top-hat cooler, terminal box on its side), 1.15 of that across. Its drive end is at its back (every machine's shaft end
 * is), a half coupling under its guard; a shaft block joins it to the machine it drives (a generator: the machine that
 * drives it). Its terminal box is its RF port ({@link ProcessUnit#terminal}): a motor draws FE there, a generator gives
 * it (W5). It stands on a steel baseplate on a chamfered plinth at grade, or on a concrete table {@code support} metres
 * up so its shaft lines up with a machine on a deck. Process depth: the frame only sizes the drawing.
 */
final class MotorDesign extends UnitDesign {
    /** The largest low-voltage TEFC motor, kW; above it a large motor. */
    static final double LOW_VOLTAGE = ProcessUnit.MOTOR_LOW_VOLTAGE;
    /** A new motor's poles: the common 4-pole, 1,500 rpm. */
    static final int DEFAULT_POLES = 4;
    /** The plinth at grade and the baseplate, m. */
    static final double PLINTH = ProcessUnit.DRIVER_PLINTH, BASEPLATE = ProcessUnit.DRIVER_BASEPLATE;

    /** Whether this is the generator: shaft power in, FE out. */
    final boolean generator;

    MotorDesign(boolean generator) {
        // sizeStep: A notional step; the sizes are the IEC list ({@link #sizes()}).
        // maxSupport: At grade, or on a concrete table up to 8 m.
        // moves: The fan and the coupling's hub turn.
        // Computed in its overrides: minSize, maxSize, sizeRow.
        // Layout 2: the standard service case (K-A, batch 2026-12-01-equipment-visual-refinements).
        // Layout 4: the service case at the shaft end, on the machine (batch 2026-12-01-equipment-visual-refinements, case placement).
        // Generator, also in layout 4: its terminal box on its -x side (ROTATING_TEXTURES_REVIEW.md, R3).
        // Layout 5: a large machine's base stepped one cell wide on its case's side where the machine fills the column beside it, the case on the step (batch 2026-12-03-performance-mod-compat).
        // Layout 6: a large machine's lifting eyes drawn in finer segments, a torus whose segments sag at most half its bar's radius (batch 2026-12-11-heater-ring-header).
        // Layout 7: repairs of its walkways, signs, feet and service lines reach other cells (batch 2026-12-22-model-texture-review); no nozzle moved.
        super(new Sizes(Sizes.COMPUTED, Sizes.COMPUTED, .05,
                1, 1,
                0, 8,
                Orientation.HORIZONTAL, null, null, "machine_table", true,
                7));
        this.generator = generator;
    }

    /** The rated powers, kW: the IEC list to 20 MW. */
    static final List<Double> POWERS = MachineDuty.MOTOR_POWERS;
    /** A generator's rated powers, kW: the list to 400 MW (batch 2026-11-10-prime-movers, owner P9 A). */
    static final List<Double> GENERATOR_POWERS = MachineDuty.GENERATOR_POWERS;
    /** A two-pole generator above this, kW, is drawn as a turbo-generator (owner P9 A). */
    /** The room a generator's case column keeps beside its terminal box, m: the case's lid, depth and hood from the frame's -x edge and the FE lead's half-width (EquipmentServices). */
    static final double CASE_COLUMN = .3;

    /** Whether this machine is an air-cooled generator with its terminal box on its -x flank (ProcessUnit#alternator). */
    private boolean sideBox(double kw) {
        return generator && kw > LOW_VOLTAGE && kw >= ProcessUnit.COOLER_FROM && kw <= ProcessUnit.AIR_COOLED_MAX;
    }
    static final double TURBO = ProcessUnit.TURBO_GENERATOR;

    /** This kind's ratings. */
    List<Double> powers() {
        return generator ? GENERATOR_POWERS : POWERS;
    }

    @Override
    public double minSize() {
        return powers().getFirst();
    }

    @Override
    public double maxSize() {
        return powers().getLast();
    }

    @Override
    public List<Double> sizes() {
        return powers();
    }

    @Override
    public double snap(double size) {
        return Double.isFinite(size) ? MachineDuty.nearest(powers(), size) : minSize();
    }

    @Override
    public double step(double size, int steps) {
        return MachineDuty.step(powers(), size, steps);
    }

    @Override
    public String sizeUnit() {
        return "kW";
    }

    @Override
    public String sizeText(double size) {
        return size < 10 ? UnitDesign.size(size) : whole(size);
    }

    @Override
    public boolean hasDuty() {
        return true;
    }

    @Override
    public MachineDuty duty(double size, int length) {
        return generator ? MachineDuty.generator(size, DEFAULT_POLES) : MachineDuty.motor(size,3000.0);
    }

    @Override
    public double size(MachineDuty duty) {
        return duty.power();
    }

    @Override
    void checkDuty(MachineDuty duty) {
        if (!powers().contains(duty.power())) throw new IllegalArgumentException("A " + name() + "'s rated power is one of the IEC list, 0.75 to " + whole(powers().getLast()) + " kW, not " + duty.power());
        if (!generator && duty.baseSpeed()!=0 && (duty.baseSpeed()<300||duty.baseSpeed()>12000))throw new IllegalArgumentException("Motor base speed is 300 to 12000 rpm");
        if (generator && duty.poles() == 0) throw new IllegalArgumentException("A " + name() + " has 2, 4, 6, 8 or 12 poles");
        if (generator && duty.drive() != MachineDuty.Drive.FIXED) throw new IllegalArgumentException("A generator has no drive");
        if (duty.flow() != 0 || duty.head() != 0 || duty.polytropicHead() != 0 || duty.steam() != null || duty.exhaust() != 0)
            throw new IllegalArgumentException("A " + name() + "'s design point is its power, poles" + (generator ? "" : " and drive"));
    }

    /** Power steps along the IEC list ({@link #POWERS}). */
    @Override
    public MachineDuty step(MachineDuty duty, String setting, int steps) {
        // A generator turns at a synchronous speed (batch 2026-11-10-prime-movers): its speed steps through its pole counts, 3000 to 500 rpm.
        if (setting.equals("base_speed") && generator) {
            var poles = MachineDuty.POLES;
            int at = Math.max(0, poles.indexOf(duty.poles()));
            return duty.withBaseSpeed(0).withPoles(poles.get(Math.clamp(at - steps, 0, poles.size() - 1)));
        }
        if (setting.equals("base_speed")) return duty.withBaseSpeed(Math.clamp(UnitDesign.designSpeed(generator?EquipmentShape.Kind.GENERATOR:EquipmentShape.Kind.MOTOR,duty)+steps*100,300,com.wormzjl.icheme.science.machine.Motor.MAXIMUM_RPM));
        if (!setting.equals("power")) return duty;
        double power = MachineDuty.step(powers(), duty.power(), steps);
        return new MachineDuty(0,0,0,power,duty.poles(),duty.drive(),null,0,duty.baseSpeed());
    }

    private String name() {
        return generator ? "generator" : "motor";
    }

    @Override
    public String sizeRow() {
        return name() + ".power";
    }

    @Override
    public Line held(EquipmentShape shape) {
        var duty = shape.duty();
        // The middle display's line fits 180 px (UnitTextTest): a generator's frame stays on the datasheet.
        if (generator) return new Line(name() + ".rating", sizeText(duty.power()), whole(duty.speed()));
        return new Line(name() + ".rating", sizeText(duty.power()), whole(duty.speed()), size(frame(duty.power())));
    }

    @Override
    public String variant(EquipmentShape shape) {
        return generator && shape.duty().poles() == 2 && shape.duty().power() > TURBO ? ".turbo" : shape.duty().power() > LOW_VOLTAGE ? ".large" : "";
    }

    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        var duty = shape.duty();
        var rating = new Line(name() + ".rating", sizeText(duty.power()), whole(duty.speed()), size(frame(duty.power())));
        if (generator) return List.of(rating);
        return List.of(rating, new Line("motor.drive." + "variable"));
    }

    /** The body's diameter, m: a TEFC motor's {@link ProcessUnit#motorDiameter}, a large motor's frame 1.15 of it across. */
    static double frame(double kw) {
        return ProcessUnit.motorFrame(kw);
    }

    /** The highest base under a shaft at {@code y} of radius {@code rs} that still leaves its coupling guard room ({@link ProcessUnit#coupling}). */
    static double guarded(double y, double rs) {
        return y - Math.max(rs + .04, 2.2 * rs) - .06;
    }

    @Override
    void build(ProcessUnit u) {
        build(u, stepped(u.shape));
    }

    /**
     * Whether a large machine's base takes a step one cell wide on its service case's side (owner, 2026-12-03: "Base one
     * cell wider"): where the machine (its body, terminal box or a plinth over the case's bottom) fills the cell column
     * beside it at the case's height from its shaft end back past the cable's reach, so that the FE gland's cable lead
     * (DataPorts) would meet no free cell within it. The case then stands on the step, beyond the machine. At grade only.
     */
    private boolean stepped(EquipmentShape shape) {
        if (shape.duty().power() <= LOW_VOLTAGE || shape.support() != 0) return false;
        var probe = ProcessUnit.of(shape, p -> build(p, false));
        double[] end = null;
        for (var e : probe.shaftEnds()) if (e.axis() == 2 && e.sign() > 0) end = e.face();
        if (end == null) return false;
        var mesh = probe.mesh();
        int col = (int) Math.floor(end[0]) + (generator ? -1 : 1), y = (int) Math.floor(EquipmentServices.CASE_CENTRE);
        // The case as near the coupling face as its shaft-end search puts it (EquipmentServices.shaftEnd); its FE gland faces
        // back along the machine.
        double reach = EquipmentServices.CASE_WIDTH / 2 + EquipmentServices.SOCKET_OUT;
        double gland = Math.floor(end[2] + 1e-9) - reach - EquipmentServices.GLAND_TIP - .01 - reach;
        int first = (int) Math.floor(gland + .075) - 1;
        for (int k = 0; k < EquipmentServices.LEAD_STEPS; k++) {
            int row = first - k;
            if (!mesh.cell(col, y, row).isEmpty()) continue;
            double dy = y + .5 - EquipmentServices.CASE_CENTRE, dz = row + .5 - gland;
            return dy * dy + dz * dz > EquipmentServices.LEAD_REACH * EquipmentServices.LEAD_REACH;
        }
        return true;
    }

    /** A stepped base's step stands no higher than this, m: under the cell row the case and its glands' leads stand in. */
    static final double STEP_TOP = EquipmentServices.CASE_CENTRE - EquipmentServices.CASE_HEIGHT / 2 - .2;

    private void build(ProcessUnit u, boolean stepped) {
        var duty = u.shape.duty();
        double kw = duty.power(), rpm = duty.speed(), rs = ProcessUnit.shaftRadius(kw, rpm);
        int h = u.shape.support();
        double floor = h == 0 ? PLINTH : h, deck = floor + BASEPLATE, front = .2;
        var role = generator ? EquipmentShape.ShaftEnd.Role.DRIVEN_INPUT : EquipmentShape.ShaftEnd.Role.DRIVER_OUTPUT;
        double a, y, drive, half, plinth = PLINTH;
        boolean caseColumn = false;
        if (kw <= LOW_VOLTAGE) {
            // A TEFC motor: its fan cowl to the front, its drive end at the back, its shaft on the lowest cell centre
            // whose feet stand on the baseplate. At grade the concrete block rises to bring the baseplate up under its
            // feet, as a pump's does (its shaft's height is the cell centre's).
            double r = ProcessUnit.motorDiameter(kw) / 2, fin = .025 + .06 * r, length = 3.2 * r + .1;
            half = r + fin + .08;
            a = ProcessUnit.centre(half + .12);
            y = Math.ceil(deck + r + .04 - .5) + .5;
            if (h == 0) {
                plinth = Math.max(PLINTH, Math.min(y - r - .02, guarded(y, rs)) - BASEPLATE);
                floor = plinth;
                deck = floor + BASEPLATE;
            }
            drive = front + length;
            if(generator)u.generator(Frame.of(new double[]{a,y,drive},2,-1),r,0,length,deck,kw);
            else u.motor(Frame.of(new double[]{a, y, drive}, 2, -1), r, 0, length, 0, deck, ProcessUnit.MotorDetail.FULL, Material.MOTOR_TERMINAL_COVER);
        } else {
            // A two-pole generator above {@link #TURBO} is a turbo-generator (owner P9 A): a slimmer, longer stator, its exciter on the far end.
            boolean turbo = generator && duty.poles() == 2 && kw > TURBO;
            double across = (turbo ? .85 : 1) * frame(kw), r = across / 2, length = turbo ? 2.6 * across + .4 : 1.7 * across + .2, terminal = Math.min(1.2, .3 + .2 * across);
            double exciter = turbo ? .5 * across : 0;
            half = r + .4 * terminal + .05;
            y = Math.ceil(deck + r + .1 - .5) + .5;
            // An air-cooled generator's terminal box stands on its -x flank (r + .3 terminal out), and where it reaches down
            // beside the case at the shaft end (its bottom under the case's top), the frame keeps the case's column clear of it,
            // so the FE gland's cable lead back along the machine meets nothing (EquipmentServicesTest; the 7.1 and 8 MW frames
            // had the box on the lead).
            caseColumn = sideBox(kw) && y - .4 * r - .06 < EquipmentServices.CASE_CENTRE + EquipmentServices.CASE_HEIGHT / 2;
            a = ProcessUnit.centre(caseColumn ? Math.max(half + .12, r + .3 * terminal + CASE_COLUMN) : half + .12) + (stepped && generator ? 1 : 0);
            if (h == 0) {
                // At grade the block rises to the base frame's beams under the feet, no posts.
                plinth = Math.max(PLINTH, Math.min(y - r - ProcessUnit.BEAM, guarded(y, rs)) - BASEPLATE);
                floor = plinth;
                deck = floor + BASEPLATE;
            }
            front = .35 + exciter;
            drive = front + length;
            if (turbo) u.turboGenerator(a, y, front, across, length, exciter, deck, kw);
            else if (generator) u.largeGenerator(a, y, front, across, length, deck, kw);
            else u.largeMotor(a, y, front, across, length, deck);
        }
        double face = Math.ceil(drive + .2 + rs - 1e-9);
        // The frame keeps the width K-A gave it for the case beside the machine's +x side (no shaft block moves), its points
        // at the drive end: the standard service case now stands at the shaft end (EquipmentServices.atShaftEnd, batch
        // 2026-12-01-equipment-visual-refinements), its place found from the shaft end, not from the terminal box.
        double post = a + half + .1 + (stepped && !generator ? 1 : 0) + EquipmentServices.PLATE + .01,
                x = post + EquipmentServices.POST_BACK + EquipmentServices.CASE_DEPTH / 2, zc = face - .5;
        u.serviceAnchor = new double[]{x, EquipmentServices.CASE_CENTRE, zc};
        double reach = EquipmentServices.CASE_WIDTH / 2 + EquipmentServices.SOCKET_OUT + EquipmentServices.GLAND_TIP,
                top = EquipmentServices.CASE_CENTRE + EquipmentServices.CASE_HEIGHT / 2 + EquipmentServices.HOOD;
        for (int s : new int[]{-1, 1})
            u.framePoints.add(new double[]{x + EquipmentServices.CASE_DEPTH / 2 + EquipmentServices.HOOD_OVER, top, zc + s * reach});
        // A large generator's case column beside its terminal box at the shaft end: the frame holds it.
        if (caseColumn) {
            double across = frame(kw), terminal = Math.min(1.2, .3 + .2 * across);
            u.framePoints.add(new double[]{a - across / 2 - .3 * terminal - CASE_COLUMN, EquipmentServices.CASE_CENTRE, face - .5});
        }
        u.coupling(a, y, drive, face, 1, rs, deck, ProcessUnit.shown(rpm), role);
        // The baseplate and the plinth or table under it.
        double z0 = front - .2, z1 = face - .2;
        u.baseplate(a - half, a + half, floor, deck, z0, z1);
        double x0 = a - half - .1, x1 = a + half + .1;
        u.driverBase(x0, x1, z0 - .05, z1 + .1, plinth, h);
        // The step one cell wide on the case's side, its far cell whole: the plinth widened where it is low, else a lower step.
        if (stepped) {
            double stepTop = Math.min(plinth, STEP_TOP);
            if (generator) u.driverBase(Math.ceil(x0) - 2, x0, z0 - .05, z1 + .1, stepTop, 0);
            else u.driverBase(x1, Math.floor(x1) + 2, z0 - .05, z1 + .1, stepTop, 0);
        }
    }
}
