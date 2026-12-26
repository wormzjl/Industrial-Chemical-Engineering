package com.wormzjl.icheme.science.adsorption;

import com.wormzjl.icheme.science.math.DeterministicMath;
import java.util.Arrays;

import static com.wormzjl.icheme.science.adsorption.SwingSolid.ATMOSPHERE;
import static com.wormzjl.icheme.science.adsorption.SwingSolid.GAS_CONSTANT;

/**
 * One adsorber bed in time (the law check's {@code Bed}): cells from the feed end to the product end, one pressure, and per
 * cell the gas (mol by compound), the loading (mol/kg by compound) and one temperature for gas and solid. The gas is ideal and
 * the bed loses no heat.
 *
 * <p>A bed also holds the working arrays of its step, so one thread uses it at a time and {@link #step} allocates nothing. The
 * order of every sum and product is the law check's: the result depends on it in the last bits.
 */
public final class SwingBed {
    /** The most of a cell's gas a step may move out of it. */
    static final double COURANT = .5;
    /** The shortest step, s. */
    static final double SHORTEST = 1e-6;

    /** What is given at the two ends. A flow is mol/s into the bed, at the feed end {@code a} and at the product end {@code b}. */
    public enum Mode {
        /** Both flows are given; the pressure results. */
        BOTH_FLOWS,
        /** The feed end's flow and the pressure are given; the product end's flow results. */
        FEED_FLOW_AND_PRESSURE,
        /** The product end's flow and the pressure are given; the feed end's flow results and only leaves the bed. */
        PRODUCT_FLOW_AND_PRESSURE,
        /** The feed end's flow is given; the product end is a back-pressure valve, shut while the bed is under its pressure. */
        BACK_PRESSURE
    }

    /** The way the product end's flow may go in {@link Mode#FEED_FLOW_AND_PRESSURE}: a check valve. */
    public enum Only { EITHER, OUT, IN }

    /** The conditions at the two ends of the bed over a step (the law check's {@code bc}). The caller reuses one object. */
    public static final class End {
        public Mode mode = Mode.BOTH_FLOWS;
        /** The flows into the bed at the feed end and at the product end, mol/s; negative leaves. */
        public double a, b;
        /** The pressure asked, Pa, where there is no ramp. */
        public double pressure;
        public Only only = Only.EITHER;
        /** Set: the pressure moves from {@code rampFrom} to {@code rampTo} (Pa) in {@code rampSeconds}, {@code rampElapsed} of them before this step. */
        public boolean ramp;
        public double rampFrom, rampTo, rampElapsed, rampSeconds;
        /** The shares of the gas that enters at the feed end, and its temperature, K. */
        public double[] feedShares;
        public double feedKelvin;
        /** The shares of the gas that enters at the product end, and its temperature, K. */
        public double[] backShares;
        public double backKelvin;

        /** Clears every condition and sets the mode. */
        public End begin(Mode mode) {
            this.mode = mode;
            a = b = pressure = 0;
            only = Only.EITHER;
            ramp = false;
            rampFrom = rampTo = rampElapsed = rampSeconds = 0;
            feedShares = backShares = null;
            feedKelvin = backKelvin = 0;
            return this;
        }

        /** The pressure at the end of a step of {@code dt}: a halved step asks for less of the ramp. */
        double at(double dt) {
            return ramp ? rampFrom + (rampTo - rampFrom) * Math.min(1, (rampElapsed + dt) / rampSeconds) : pressure;
        }
    }

    /** The gas that left by an end: mol by compound and the heat it carries (the law check's {@code sink}). */
    public static final class Sink {
        /** Mol by compound. */
        public final double[] moles;
        /** The sum of heat capacity times temperature, J, and of heat capacity, J/K. */
        public double heat, capacity;

        public Sink(int compounds) {
            moles = new double[compounds];
        }

        /** All the gas, mol. */
        public double total() {
            return sum(moles);
        }

        /** The gas's mixed temperature, K; NaN where no gas left. */
        public double kelvin() {
            return capacity > 0 ? heat / capacity : Double.NaN;
        }

        public void clear() {
            Arrays.fill(moles, 0);
            heat = capacity = 0;
        }
    }

    /** A step that would have to be shorter than {@link #SHORTEST}: the ends ask for more gas than the bed can move. */
    public static final class StepRefused extends RuntimeException {
        private static final long serialVersionUID = 1;

        StepRefused() {
            super("step under 1e-6 s");
        }
    }

    final int compounds, cells;
    /** The bed's cross section, m2, and its height, m. */
    final double area, height;
    private final SwingSolid solid;
    private final double[] cp;
    /** Per cell: the adsorbent, kg; the volume the gas fills, m3; the adsorbent's heat capacity, J/K. */
    final double[] mass;
    private final double[] vg, solidCapacity;

    /** The state: gas, mol, and loading, mol/kg, at index {@code cell * compounds + i}; temperature, K; pressure, Pa. */
    final double[] g, q, kelvin;
    double pressure;
    /** The temperature the adsorbent's heat in {@link #stored} is counted from, K: the first fill's. */
    double reference = Double.NaN;
    /** The steps taken since the bed was made. */
    long steps;
    private double lastA, lastB;

    // working arrays of a step: the state after adsorption, the flow over each face, each cell's gas
    private final double[] g2, q2, t2, flow, tot;
    // per site and compound the isotherm's term and exponent, per site its denominator
    private final double[] term, exponent, denominator;
    // a face's shares; per cell and compound what enters and leaves; per cell the heat carried in
    private final double[] face, in, out, carried;
    // sums over the bed: volume / (R T) and gas
    private double room, gas;

    /**
     * A bed of {@code diameter} and {@code height} (m) in {@code cells} equal cells. {@code gasHeatCapacity} is by compound,
     * J/(mol K). The new bed is empty: {@link #fill} or {@link #restore} gives it a state.
     */
    public SwingBed(double diameter, double height, int cells, SwingSolid solid, double[] gasHeatCapacity) {
        if (!(diameter > 0) || !(height > 0) || cells < 1) throw new IllegalArgumentException("a bed of " + diameter + " m by " + height + " m in " + cells + " cells");
        if (gasHeatCapacity.length != solid.compounds) throw new IllegalArgumentException(gasHeatCapacity.length + " heat capacities for " + solid.compounds + " compounds");
        this.solid = solid;
        this.cells = cells;
        this.height = height;
        compounds = solid.compounds;
        area = Math.PI * diameter * diameter / 4;
        cp = gasHeatCapacity.clone();
        double dz = height / cells;
        mass = new double[cells];
        vg = new double[cells];
        solidCapacity = new double[cells];
        for (int j = 0; j < cells; j++) {
            mass[j] = solid.bulkDensity * area * dz;
            vg[j] = solid.totalVoid * area * dz;
            solidCapacity[j] = mass[j] * solid.heatCapacity;
        }
        int all = cells * compounds;
        g = new double[all];
        q = new double[all];
        kelvin = new double[cells];
        g2 = new double[all];
        q2 = new double[all];
        t2 = new double[cells];
        flow = new double[cells + 1];
        tot = new double[cells];
        term = new double[solid.sites * compounds];
        exponent = new double[solid.sites * compounds];
        denominator = new double[solid.sites];
        face = new double[compounds];
        in = new double[all];
        out = new double[all];
        carried = new double[cells];
    }

    static double sum(double[] x) {
        double s = 0;
        for (double v : x) s += v;
        return s;
    }

    /** Fills the bed with gas of shares {@code y} at a pressure (Pa) and temperature (K), the adsorbent clean. */
    public void fill(double[] y, double pascal, double kelvin) {
        pressure = pascal;
        reference = kelvin;
        for (int j = 0; j < cells; j++) {
            this.kelvin[j] = kelvin;
            double tot = pascal * vg[j] / (GAS_CONSTANT * kelvin);
            for (int i = 0; i < compounds; i++) {
                g[j * compounds + i] = tot * y[i];
                q[j * compounds + i] = 0;
            }
        }
    }

    /** What the bed holds, gas and adsorbed, mol by compound. */
    public void inventory(double[] out) {
        Arrays.fill(out, 0, compounds, 0);
        for (int j = 0; j < cells; j++) for (int i = 0; i < compounds; i++) out[i] += g[j * compounds + i] + mass[j] * q[j * compounds + i];
    }

    /**
     * What the bed stores besides its gas's own heat, J: the adsorbent's heat from the first fill's temperature, less the heat of
     * adsorption given off, less the pressure's work (flows carry enthalpy, the gas holds P V less). With the heat of all the gas it
     * holds, at the bed's gas heat capacities, it is the energy {@link #step} conserves.
     */
    double stored() {
        double s = 0;
        for (int j = 0; j < cells; j++) {
            s += solidCapacity[j] * (kelvin[j] - reference) - pressure * vg[j];
            for (int i = 0; i < compounds; i++) s -= solid.heat[i] * mass[j] * q[j * compounds + i];
        }
        return s;
    }

    /** The heat that brings {@code moles}, by compound, up by one kelvin as gas, J/K. */
    double capacity(double[] moles) {
        double s = 0;
        for (int i = 0; i < compounds; i++) s += moles[i] * cp[i];
        return s;
    }

    /** The volume of the bed, m3: a "bed volume" of feed. */
    public double volume() {
        return area * height;
    }

    /** The bed's pressure, Pa. */
    public double pressure() {
        return pressure;
    }

    /** The steps taken since the bed was made: the cost counter. */
    public long steps() {
        return steps;
    }

    /** The flow into the bed at the feed end that the last step found, mol/s. */
    public double lastA() {
        return lastA;
    }

    /** The flow into the bed at the product end that the last step found, mol/s. */
    public double lastB() {
        return lastB;
    }

    /** Copies the state out: gas (mol) and loading (mol/kg) by cell then compound, temperature (K) by cell. */
    public void state(double[] g, double[] q, double[] kelvin) {
        System.arraycopy(this.g, 0, g, 0, this.g.length);
        System.arraycopy(this.q, 0, q, 0, this.q.length);
        System.arraycopy(this.kelvin, 0, kelvin, 0, cells);
    }

    /** Copies a state of {@link #state} and its pressure (Pa) in. */
    public void restore(double pressure, double[] g, double[] q, double[] kelvin) {
        this.pressure = pressure;
        System.arraycopy(g, 0, this.g, 0, this.g.length);
        System.arraycopy(q, 0, this.q, 0, this.q.length);
        System.arraycopy(kelvin, 0, this.kelvin, 0, cells);
    }

    /**
     * One time step of at most {@code dt} seconds: adsorption, the pressure and the ends' flows, then the gas from cell to
     * cell. The step is halved until no cell gives more than half its gas. What leaves goes to the two sinks, which may be one
     * object. Returns the time advanced, s. A refused step leaves the bed as it was.
     */
    public double step(double dt, End end, Sink feedEnd, Sink productEnd) {
        for (; ; ) {
            adsorb(dt);
            double p = end.at(dt), a = end.a, b = end.b;
            switch (end.mode) {
                case BOTH_FLOWS -> p = (gas + (a + b) * dt) / room;
                case FEED_FLOW_AND_PRESSURE -> {
                    b = (p * room - gas) / dt - a;
                    if (end.only == Only.OUT && b > 0 || end.only == Only.IN && b < 0) {
                        b = 0;
                        p = (gas + a * dt) / room;
                    }
                }
                case PRODUCT_FLOW_AND_PRESSURE -> {
                    a = (p * room - gas) / dt - b;
                    if (a > 0) {
                        a = 0;
                        p = (gas + b * dt) / room;
                    }
                }
                case BACK_PRESSURE -> {
                    double shut = (gas + a * dt) / room;
                    if (shut <= p) {
                        p = shut;
                        b = 0;
                    } else b = (p * room - gas) / dt - a;
                }
            }
            if (!faces(dt, p, a)) {
                dt /= 2;
                if (dt < SHORTEST) throw new StepRefused();
                continue;
            }
            flow[cells] = -b; // the sum's rounding stays in the last cell, not at a closed end
            carry(dt, p - pressure, end, feedEnd, productEnd);
            pressure = p;
            steps++;
            lastA = a;
            lastB = b;
            return dt;
        }
    }

    /**
     * Adsorption over {@code dt} at each cell's own partial pressures, by a linear driving force toward the isotherm. Each
     * compound is implicit in its own partial pressure, so a fast gas on a nearly empty cell does not overshoot.
     */
    private void adsorb(double dt) {
        int c = compounds, sites = solid.sites;
        double[] k = solid.k;
        double s0 = 0, n0 = 0;
        for (int j = 0; j < cells; j++) {
            double tj = kelvin[j], m = mass[j], rtv = GAS_CONSTANT * tj / vg[j] / ATMOSPHERE; // atm per mol
            int o = j * c;
            double cell = solidCapacity[j];
            for (int i = 0; i < c; i++) cell += (g[o + i] + m * q[o + i]) * cp[i];
            for (int s = 0; s < sites; s++) {
                int k3 = (s * 6 + 2) * c, k4 = k3 + c, k5 = k4 + c, k6 = k5 + c, at = s * c;
                double den = 1;
                for (int i = 0; i < c; i++) {
                    if (!solid.held[i] || !(k[k3 + i] > 0)) {
                        term[at + i] = 0;
                        continue;
                    }
                    double p = g[o + i] * rtv, nn = k[k5 + i] + k[k6 + i] / tj;
                    double a = p > 0 ? k[k3 + i] * DeterministicMath.exp(k[k4 + i] / tj) * (nn == 1 ? p : DeterministicMath.pow(p, nn)) : 0;
                    term[at + i] = a;
                    exponent[at + i] = nn;
                    den += a;
                }
                denominator[s] = den;
            }
            double heat = 0, total = 0;
            for (int i = 0; i < c; i++) {
                double dq = 0;
                if (solid.held[i] && solid.rate[i] > 0) {
                    // the loading at equilibrium and its own slope in p, mol/(kg atm), summed over the sites; a clean cell with
                    // none of the gas has no slope to take
                    double p = g[o + i] * rtv, qe = 0, slope = 0;
                    for (int s = 0; s < sites; s++) {
                        int k1 = s * 6 * c;
                        double qm = Math.max(0, k[k1 + i] + k[k1 + c + i] * tj), a = term[s * c + i], den = denominator[s];
                        qe += qm * a / den;
                        if (p > 0) slope += qm * exponent[s * c + i] * a / p * (den - a) / (den * den);
                    }
                    double kappa = 1 - DeterministicMath.exp(-solid.rate[i] * dt);
                    dq = kappa * (qe - q[o + i]) / (1 + kappa * m * slope * rtv);
                    double most = .95 * g[o + i] / m;
                    if (dq > most) dq = most;
                    if (dq < -q[o + i]) dq = -q[o + i];
                }
                q2[o + i] = q[o + i] + dq;
                g2[o + i] = g[o + i] - m * dq;
                total += g2[o + i];
                heat += solid.heat[i] * m * dq;
            }
            t2[j] = tj + heat / cell;
            tot[j] = total;
            n0 += total;
            s0 += vg[j] / (GAS_CONSTANT * t2[j]);
        }
        room = s0;
        gas = n0;
    }

    /** The flow over each face at the pressure {@code p}, positive toward the product end. False: a cell would give more than half its gas. */
    private boolean faces(double dt, double p, double a) {
        flow[0] = a;
        for (int j = 0; j < cells; j++) {
            flow[j + 1] = flow[j] + (tot[j] - p * vg[j] / (GAS_CONSTANT * t2[j])) / dt;
            double leaves = (Math.max(flow[j + 1], 0) + Math.max(-flow[j], 0)) * dt;
            if (leaves > COURANT * tot[j]) return false;
        }
        return true;
    }

    /**
     * Moves the gas over the faces and the heat with it, and writes the new state. Each face passes its upwind cell's gas, its
     * shares drawn toward the next cell's by van Leer's limiter where the cell behind the upwind one is in the bed too.
     * {@code rise} is the pressure's change, Pa: its work warms the gas.
     */
    private void carry(double dt, double rise, End end, Sink feedEnd, Sink productEnd) {
        int c = compounds, n = cells;
        Arrays.fill(carried, 0);
        for (int f = 0; f <= n; f++) {
            double moles = Math.abs(flow[f]) * dt;
            if (moles == 0) continue;
            boolean forward = flow[f] > 0;
            int up = forward ? f - 1 : f, down = forward ? f : f - 1, far = forward ? f - 2 : f + 1;
            if (up < 0 || up >= n) { // in from outside
                double[] shares = up < 0 ? end.feedShares : end.backShares;
                double from = up < 0 ? end.feedKelvin : end.backKelvin, heat = 0;
                int o = down * c;
                for (int i = 0; i < c; i++) {
                    double x = shares[i] * moles;
                    in[o + i] += x;
                    heat += x * cp[i];
                }
                carried[down] += heat * (from - t2[down]);
                continue;
            }
            int ou = up * c;
            boolean inside = down >= 0 && down < n, limited = inside && far >= 0 && far < n;
            double courant = moles / tot[up], norm = 0;
            for (int i = 0; i < c; i++) {
                double yu = g2[ou + i] / tot[up], y = yu;
                if (limited) {
                    double yd = g2[down * c + i] / tot[down], yf = g2[far * c + i] / tot[far], d = yd - yu;
                    if (d != 0) {
                        double r = (yu - yf) / d;
                        if (r > 0) y = yu + .5 * (2 * r / (1 + r)) * (1 - courant) * d;
                    }
                }
                face[i] = y;
                norm += y;
            }
            Sink sink = down < 0 ? feedEnd : down >= n ? productEnd : null;
            double heat = 0;
            for (int i = 0; i < c; i++) {
                double x = Math.min(face[i] / norm * moles, g2[ou + i] - out[ou + i]);
                out[ou + i] += x;
                heat += x * cp[i];
                if (sink != null) sink.moles[i] += x;
                else in[down * c + i] += x;
            }
            if (sink != null) {
                sink.heat += heat * t2[up];
                sink.capacity += heat;
            } else carried[down] += heat * (t2[up] - t2[down]);
        }
        for (int j = 0; j < n; j++) {
            int o = j * c;
            double cell = solidCapacity[j];
            for (int i = 0; i < c; i++) {
                cell += (g2[o + i] + mass[j] * q2[o + i]) * cp[i];
                g[o + i] = g2[o + i] - out[o + i] + in[o + i];
                in[o + i] = 0;
                out[o + i] = 0;
                q[o + i] = q2[o + i];
            }
            kelvin[j] = t2[j] + (carried[j] + vg[j] * rise) / cell;
        }
    }
}
