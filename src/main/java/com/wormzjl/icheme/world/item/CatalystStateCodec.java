package com.wormzjl.icheme.world.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The saved form of a catalyst item's wear, the data component {@code icheme:catalyst_state} (batch
 * 2026-12-12-catalyst-item-shop, C1.1; CATALYST_REACTOR_PLAN.md T9): kilograms per kilogram of fresh catalyst, as
 * {@link CatalystState} holds them. An item's state is {@link #rounded}: the sintered and sulfided shares to twentieths and
 * the coke, nickel and vanadium to 0.5 g per 100 g, so items of equal wear compare equal and stack. The pore mouth's share and
 * its metal are kept exact, as are the process hours (interim, the question is with the main thread: rounding the mouth's
 * share moves the spent test). The codec rounds on both ways, so a stack read back equals the stack written. A saved format
 * from its first day: fields append-only with defaults. No Minecraft registry, so a plain test reads it.
 */
public final class CatalystStateCodec {
    private CatalystStateCodec() {
    }

    /** A share's step on an item. */
    public static final double SHARE_STEP = 1.0 / 20;
    /** A deposit's step on an item, kg per kg: 0.5 g per 100 g. */
    public static final double DEPOSIT_STEP = .005;

    /** The codec's field names, in {@link CatalystState}'s order. */
    public static final String COKE = "coke", NICKEL = "nickel", VANADIUM = "vanadium", MOUTH_METAL = "mouth_metal", MOUTH_SHARE = "mouth_share",
            SINTERED = "sintered", SULFIDED = "sulfided", PROCESS_HOURS = "process_hours";

    private record Encoded(double coke, double nickel, double vanadium, double mouthMetal, double mouthShare, double sintered, double sulfided,
                           double processHours) {
    }

    private static final Codec<Encoded> ENCODED = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.fieldOf(COKE).forGetter(Encoded::coke),
            Codec.DOUBLE.fieldOf(NICKEL).forGetter(Encoded::nickel),
            Codec.DOUBLE.fieldOf(VANADIUM).forGetter(Encoded::vanadium),
            Codec.DOUBLE.fieldOf(MOUTH_METAL).forGetter(Encoded::mouthMetal),
            Codec.DOUBLE.fieldOf(MOUTH_SHARE).forGetter(Encoded::mouthShare),
            Codec.DOUBLE.fieldOf(SINTERED).forGetter(Encoded::sintered),
            Codec.DOUBLE.fieldOf(SULFIDED).forGetter(Encoded::sulfided),
            Codec.DOUBLE.fieldOf(PROCESS_HOURS).forGetter(Encoded::processHours)).apply(i, Encoded::new));

    /** The component's codec: rounds what it reads and what it writes. */
    public static final Codec<CatalystState> CODEC = ENCODED.comapFlatMap(CatalystStateCodec::read,
            s -> {
                var r = rounded(s);
                return new Encoded(r.coke(), r.nickel(), r.vanadium(), r.mouthMetal(), r.mouthShare(), r.sintered(), r.sulfided(), r.processHours());
            });
    /** The component on the wire: eight doubles, rounded on both ways. */
    public static final StreamCodec<ByteBuf, CatalystState> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public CatalystState decode(ByteBuf b) {
            double[] v = new double[8];
            for (int k = 0; k < v.length; k++) v[k] = b.readDouble();
            try {
                return rounded(new CatalystState(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7]));
            } catch (IllegalArgumentException invalid) {
                throw new io.netty.handler.codec.DecoderException(invalid.getMessage(), invalid);
            }
        }

        @Override
        public void encode(ByteBuf b, CatalystState s) {
            var r = rounded(s);
            for (double v : new double[]{r.coke(), r.nickel(), r.vanadium(), r.mouthMetal(), r.mouthShare(), r.sintered(), r.sulfided(), r.processHours()})
                b.writeDouble(v);
        }
    };

    private static DataResult<CatalystState> read(Encoded e) {
        try {
            return DataResult.success(rounded(new CatalystState(e.coke, e.nickel, e.vanadium, e.mouthMetal, e.mouthShare, e.sintered, e.sulfided, e.processHours)));
        } catch (IllegalArgumentException invalid) {
            return DataResult.error(() -> "Invalid catalyst state: " + invalid.getMessage());
        }
    }

    /** {@code state} as an item carries it: every value an item rounds, rounded; the rest as it is. Rounding twice changes nothing. */
    public static CatalystState rounded(CatalystState state) {
        return new CatalystState(step(state.coke(), DEPOSIT_STEP), step(state.nickel(), DEPOSIT_STEP), step(state.vanadium(), DEPOSIT_STEP),
                state.mouthMetal(), state.mouthShare(), step(state.sintered(), SHARE_STEP), step(state.sulfided(), SHARE_STEP), state.processHours());
    }

    /** {@code value} to the nearest whole number of {@code step}s, as the number of steps over their count (exact for a whole count). */
    static double step(double value, double step) {
        double per = Math.rint(1 / step);
        return Math.round(value * per) / per;
    }
}
