package com.wormzjl.icheme.world.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * The saved form of a catalyst item's wear, the data component {@code icheme:catalyst_state} (batch
 * 2026-12-12-catalyst-item-shop, C1.1; CATALYST_REACTOR_PLAN.md T9): kilograms per kilogram of fresh catalyst, as
 * {@link CatalystState} holds them, every field exact. Nothing is rounded (the main thread, 2026-12-12: a step would erase
 * small deposits at an unload and move the pore mouth's fill, and buys no stacking, since the items of one slice carry one
 * state bit for bit and two slices differ in the mouth's share). One normalisation only, {@link #normal}: a {@code -0.0}
 * becomes {@code 0.0}, so two equal states compare equal and stack. A saved format from its first day: fields append-only
 * with defaults. No Minecraft registry, so a plain test reads it.
 */
public final class CatalystStateCodec {
    private CatalystStateCodec() {
    }

    /** The codec's field names, in {@link CatalystState}'s order. */
    public static final String COKE = "coke", NICKEL = "nickel", VANADIUM = "vanadium", MOUTH_METAL = "mouth_metal", MOUTH_SHARE = "mouth_share",
            SINTERED = "sintered", SULFIDED = "sulfided", PROCESS_HOURS = "process_hours", REDUCED = "reduced", HARDENED = "hardened";

    private record Encoded(double coke, double nickel, double vanadium, double mouthMetal, double mouthShare, double sintered, double sulfided,
                           double processHours, double reduced, double hardened) {
    }

    private static final Codec<Encoded> ENCODED = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.fieldOf(COKE).forGetter(Encoded::coke),
            Codec.DOUBLE.fieldOf(NICKEL).forGetter(Encoded::nickel),
            Codec.DOUBLE.fieldOf(VANADIUM).forGetter(Encoded::vanadium),
            Codec.DOUBLE.fieldOf(MOUTH_METAL).forGetter(Encoded::mouthMetal),
            Codec.DOUBLE.fieldOf(MOUTH_SHARE).forGetter(Encoded::mouthShare),
            Codec.DOUBLE.fieldOf(SINTERED).forGetter(Encoded::sintered),
            Codec.DOUBLE.fieldOf(SULFIDED).forGetter(Encoded::sulfided),
            Codec.DOUBLE.fieldOf(PROCESS_HOURS).forGetter(Encoded::processHours),
            // Appended (final review FR-15): absent on an item made before it, and left out at 0.
            Codec.DOUBLE.optionalFieldOf(REDUCED, 0.0).forGetter(Encoded::reduced),
            // Appended (batch 2026-12-25-catalyst-life): absent on an item made before it, and left out at 0.
            Codec.DOUBLE.optionalFieldOf(HARDENED, 0.0).forGetter(Encoded::hardened)).apply(i, Encoded::new));

    /** The component's codec: exact, normalised on both ways. */
    public static final Codec<CatalystState> CODEC = ENCODED.comapFlatMap(CatalystStateCodec::read,
            s -> {
                var r = normal(s);
                return new Encoded(r.coke(), r.nickel(), r.vanadium(), r.mouthMetal(), r.mouthShare(), r.sintered(), r.sulfided(), r.processHours(), r.reduced(), r.hardened());
            });
    /** The component on the wire: ten doubles, exact, normalised on both ways. */
    public static final StreamCodec<ByteBuf, CatalystState> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public CatalystState decode(ByteBuf b) {
            double[] v = new double[10];
            for (int k = 0; k < v.length; k++) v[k] = b.readDouble();
            try {
                return normal(new CatalystState(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9]));
            } catch (IllegalArgumentException invalid) {
                throw new io.netty.handler.codec.DecoderException(invalid.getMessage(), invalid);
            }
        }

        @Override
        public void encode(ByteBuf b, CatalystState s) {
            var r = normal(s);
            for (double v : new double[]{r.coke(), r.nickel(), r.vanadium(), r.mouthMetal(), r.mouthShare(), r.sintered(), r.sulfided(), r.processHours(), r.reduced(), r.hardened()})
                b.writeDouble(v);
        }
    };

    private static DataResult<CatalystState> read(Encoded e) {
        try {
            return DataResult.success(normal(new CatalystState(e.coke, e.nickel, e.vanadium, e.mouthMetal, e.mouthShare, e.sintered, e.sulfided, e.processHours, e.reduced, e.hardened)));
        } catch (IllegalArgumentException invalid) {
            return DataResult.error(() -> "Invalid catalyst state: " + invalid.getMessage());
        }
    }

    /** {@code state} as an item carries it: every value exact, a {@code -0.0} as {@code 0.0} ({@code v + 0.0}). Twice changes nothing. */
    public static CatalystState normal(CatalystState state) {
        return new CatalystState(state.coke() + 0.0, state.nickel() + 0.0, state.vanadium() + 0.0, state.mouthMetal() + 0.0, state.mouthShare() + 0.0,
                state.sintered() + 0.0, state.sulfided() + 0.0, state.processHours() + 0.0, state.reduced() + 0.0, state.hardened() + 0.0);
    }
}
