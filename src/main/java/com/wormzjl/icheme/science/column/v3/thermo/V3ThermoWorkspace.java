package com.wormzjl.icheme.science.column.v3.thermo;

import java.util.Arrays;
import java.util.Objects;

/** Caller-owned mutable scratch storage for exactly one V3 thermodynamic model and solve. */
public final class V3ThermoWorkspace {
    private final V3PengRobinsonSession owner;
    final V3PengRobinsonSession.Session prSession;
    /** The scratch of a model of an aqueous solution, null in every other model's workspace. */
    final V3AqueousProperties.Scratch aqueous;
    final double[] normalizedOverall;
    final double[] wilsonK;
    final double[] logK;
    final double[] nextLogK;
    final double[] liquidComposition;
    final double[] vaporComposition;

    /** Creates generic caller-owned scratch for a non-PR test or alternate V3 thermodynamic model. */
    public V3ThermoWorkspace(int componentCount) {
        this(null, null, componentCount);
    }

    V3ThermoWorkspace(V3AqueousProperties.Scratch aqueous, int componentCount) {
        this(null, Objects.requireNonNull(aqueous, "aqueous"), componentCount);
    }

    V3ThermoWorkspace(V3PengRobinsonSession owner) {
        this(Objects.requireNonNull(owner, "owner"), null, owner.componentCount());
    }

    private V3ThermoWorkspace(V3PengRobinsonSession owner, V3AqueousProperties.Scratch aqueous, int componentCount) {
        if (componentCount < 1) throw new IllegalArgumentException("V3 thermodynamic workspace needs a positive component count");
        this.owner = owner;
        this.aqueous = aqueous;
        this.prSession = owner == null ? null : owner.newSession();
        this.normalizedOverall = new double[componentCount];
        this.wilsonK = new double[componentCount];
        this.logK = new double[componentCount];
        this.nextLogK = new double[componentCount];
        this.liquidComposition = new double[componentCount];
        this.vaporComposition = new double[componentCount];
    }

    public int componentCount() {
        return normalizedOverall.length;
    }

    /** Clears retained numerical values without releasing this workspace to another solve/model. */
    public void clear() {
        Arrays.fill(normalizedOverall, 0.0);
        Arrays.fill(wilsonK, 0.0);
        Arrays.fill(logK, 0.0);
        Arrays.fill(nextLogK, 0.0);
        Arrays.fill(liquidComposition, 0.0);
        Arrays.fill(vaporComposition, 0.0);
        if (prSession != null) prSession.clear();
        if (aqueous != null) aqueous.inner.clear();
    }

    void requireOwner(V3PengRobinsonSession candidate) {
        if (owner != candidate) throw new IllegalArgumentException("V3 thermodynamic workspace belongs to another model");
    }
}
