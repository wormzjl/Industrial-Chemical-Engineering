package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.Nullable;

/**
 * The heat curves sampled for the streams of committed states, each kept as long as its state: both islands of an exchanger plan
 * their side on both streams, over one span, and each sampled both (batch 2026-12-23-test-world-hydroprocessing). A curve is a
 * function of the request alone and is never changed once built, so which island asked first says nothing about the answer. Any
 * thread may ask; two that ask at once may both sample.
 */
final class SharedCurves {
    private SharedCurves() {}

    private static final ReferenceQueue<FluidThermodynamics.State> GONE=new ReferenceQueue<>();
    private static final ConcurrentHashMap<Key,Kept> CURVES=new ConcurrentHashMap<>();

    /** A curve with the films it was built for. */
    private record Kept(HeatCurve curve,HeatCurve.Films films) {}

    /** The curve kept for the stream drawn through {@code port} (volume {@code volume}) from {@code state} on {@code on}, at {@code pressure} over
     * {@code [low, high]} with the particle vector {@code particles}, its films {@code films}; null where none is kept. */
    static @Nullable HeatCurve kept(FluidThermodynamics on,FluidThermodynamics.State state,PassiveNetwork.PhasePort port,double volume,double pressure,double low,double high,
                                    HeatCurve.Films films,double[] particles) {
        var kept=CURVES.get(new Key(on,state,port,volume,pressure,low,high,particles,null));
        return kept==null?null:kept.films().equals(films)?kept.curve():kept.curve().withFilms(films);
    }
    /** Keeps {@code curve} for that request. */
    static void keep(FluidThermodynamics on,FluidThermodynamics.State state,PassiveNetwork.PhasePort port,double volume,double pressure,double low,double high,HeatCurve.Films films,double[] particles,HeatCurve curve) {
        for(Object gone;(gone=GONE.poll())!=null;)CURVES.remove(gone);
        CURVES.putIfAbsent(new Key(on,state,port,volume,pressure,low,high,particles,GONE),new Kept(curve,films));
    }
    /** A request: the model and the state by identity, the rest by value, doubles by their bits. The state is held weakly. */
    private static final class Key extends WeakReference<FluidThermodynamics.State> {
        private final FluidThermodynamics on;private final PassiveNetwork.PhasePort port;private final double volume,pressure,low,high;private final double[] particles;private final int hash;
        Key(FluidThermodynamics on,FluidThermodynamics.State state,PassiveNetwork.PhasePort port,double volume,double pressure,double low,double high,double[] particles,
            @Nullable ReferenceQueue<FluidThermodynamics.State> queue) {
            super(state,queue);this.on=on;this.port=port;this.volume=volume;this.pressure=pressure;this.low=low;this.high=high;this.particles=particles;
            int h=System.identityHashCode(on);h=31*h+System.identityHashCode(state);h=31*h+java.util.Objects.hashCode(port);h=31*h+Double.hashCode(volume);h=31*h+Double.hashCode(pressure);
            h=31*h+Double.hashCode(low);h=31*h+Double.hashCode(high);hash=31*h+Arrays.hashCode(particles);
        }
        @Override public int hashCode(){return hash;}
        @Override public boolean equals(Object other) {
            if(this==other)return true;
            if(!(other instanceof Key k)||hash!=k.hash||on!=k.on||port!=k.port)return false;
            var state=get();
            return state!=null&&state==k.get()&&Double.compare(volume,k.volume)==0&&Double.compare(pressure,k.pressure)==0&&Double.compare(low,k.low)==0&&Double.compare(high,k.high)==0
                    &&Arrays.equals(particles,k.particles);
        }
    }
}
