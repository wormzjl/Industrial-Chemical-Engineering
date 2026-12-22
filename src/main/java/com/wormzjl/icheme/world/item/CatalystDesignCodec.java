package com.wormzjl.icheme.world.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystJson;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The saved form of a catalyst item's design, the data component {@code icheme:catalyst_design} (batch
 * 2026-12-12-catalyst-item-shop, C1.1): the design by value, with the field names {@link CatalystJson#write} writes and its
 * enums by name in lower case, the loaded phases as a list of at most {@link #MOST_PHASES}. A saved format from its first
 * day: fields append-only with defaults ({@code additives} absent: none; {@code texture} absent: {@code support}). A value
 * {@link CatalystDesign#checked} refuses fails the component, so Minecraft drops it, as a gauge's settings are dropped. The
 * catalog (support and phase ids) is not checked here: a design travels by value between worlds and datapacks, and the shop
 * and the reactor check it against their own records. No Minecraft registry, so a plain test reads it.
 */
public final class CatalystDesignCodec {
    private CatalystDesignCodec() {
    }

    /** The most loaded phases a design carries. */
    public static final int MOST_PHASES = 8;

    private record Loading(String phase, double massShare) {
    }

    private record Additives(double phosphorusPentoxide, double boron, double fluorine) {
    }

    private record Zeolite(double share, double siliconAluminiumRatio) {
    }

    /** The plain values of a design, read before any range is checked. */
    private record Encoded(String name, String form, double size, double lengthRatio, Optional<String> support, double poreVolume, double poreDiameter,
                           double macroporeShare, List<Loading> phases, Additives additives, String preparation, Optional<Zeolite> zeolite, String delivery,
                           String texture) {
    }

    private static final Codec<Loading> LOADING = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("phase").forGetter(Loading::phase),
            Codec.DOUBLE.fieldOf("mass_share").forGetter(Loading::massShare)).apply(i, Loading::new));
    private static final Codec<Additives> ADDITIVES = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.optionalFieldOf("phosphorus_pentoxide", 0.0).forGetter(Additives::phosphorusPentoxide),
            Codec.DOUBLE.optionalFieldOf("boron", 0.0).forGetter(Additives::boron),
            Codec.DOUBLE.optionalFieldOf("fluorine", 0.0).forGetter(Additives::fluorine)).apply(i, Additives::new));
    private static final Codec<Zeolite> ZEOLITE = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.fieldOf("share").forGetter(Zeolite::share),
            Codec.DOUBLE.fieldOf("silicon_aluminium_ratio").forGetter(Zeolite::siliconAluminiumRatio)).apply(i, Zeolite::new));
    private static final Codec<List<Loading>> PHASES = LOADING.listOf().validate(list -> list.size() <= MOST_PHASES
            ? DataResult.success(list) : DataResult.error(() -> "phases: at most " + MOST_PHASES + ", got " + list.size()));
    private static final Additives NO_ADDITIVES = new Additives(0, 0, 0);

    private static final Codec<Encoded> ENCODED = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(Encoded::name),
            Codec.STRING.fieldOf("form").forGetter(Encoded::form),
            Codec.DOUBLE.fieldOf("size_metres").forGetter(Encoded::size),
            Codec.DOUBLE.fieldOf("length_ratio").forGetter(Encoded::lengthRatio),
            Codec.STRING.optionalFieldOf("support").forGetter(Encoded::support),
            Codec.DOUBLE.fieldOf("pore_volume_m3_per_kg").forGetter(Encoded::poreVolume),
            Codec.DOUBLE.fieldOf("pore_diameter_metres").forGetter(Encoded::poreDiameter),
            Codec.DOUBLE.fieldOf("macropore_share").forGetter(Encoded::macroporeShare),
            PHASES.fieldOf("phases").forGetter(Encoded::phases),
            ADDITIVES.optionalFieldOf("additives", NO_ADDITIVES).forGetter(Encoded::additives),
            Codec.STRING.fieldOf("preparation").forGetter(Encoded::preparation),
            ZEOLITE.optionalFieldOf("zeolite").forGetter(Encoded::zeolite),
            Codec.STRING.fieldOf("delivery").forGetter(Encoded::delivery),
            Codec.STRING.optionalFieldOf("texture", CatalystJson.name(CatalystDesign.Texture.SUPPORT)).forGetter(Encoded::texture)).apply(i, Encoded::new));

    /** The component's codec. */
    public static final Codec<CatalystDesign> CODEC = ENCODED.comapFlatMap(CatalystDesignCodec::read, CatalystDesignCodec::write);
    /** The component on the wire: the same fields through {@link #CODEC}, bounded by the game's tag quota. */
    public static final StreamCodec<ByteBuf, CatalystDesign> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    private static DataResult<CatalystDesign> read(Encoded e) {
        try {
            var loadings = new ArrayList<CatalystDesign.Loading>();
            for (var l : e.phases) loadings.add(new CatalystDesign.Loading(l.phase, l.massShare));
            var a = e.additives;
            return DataResult.success(CatalystDesign.checked(new CatalystDesign(e.name, parse(CatalystDesign.Form.class, "form", e.form), e.size, e.lengthRatio,
                    e.support, e.poreVolume, e.poreDiameter, e.macroporeShare, loadings,
                    new CatalystDesign.Additives(a.phosphorusPentoxide, a.boron, a.fluorine), parse(CatalystDesign.Preparation.class, "preparation", e.preparation),
                    e.zeolite.map(z -> new CatalystDesign.Zeolite(z.share, z.siliconAluminiumRatio)), parse(CatalystDesign.Delivery.class, "delivery", e.delivery),
                    parse(CatalystDesign.Texture.class, "texture", e.texture))));
        } catch (IllegalArgumentException | NullPointerException invalid) {
            return DataResult.error(() -> "Invalid catalyst design: " + invalid.getMessage());
        }
    }

    private static Encoded write(CatalystDesign d) {
        var phases = new ArrayList<Loading>();
        for (var l : d.loadings()) phases.add(new Loading(l.phase(), l.massShare()));
        var a = d.additives();
        return new Encoded(d.name(), CatalystJson.name(d.form()), d.sizeMetres(), d.lengthRatio(), d.support(), d.poreVolume(), d.poreDiameterMetres(),
                d.macroporeShare(), phases, new Additives(a.phosphorusPentoxide(), a.boron(), a.fluorine()), CatalystJson.name(d.preparation()),
                d.zeolite().map(z -> new Zeolite(z.share(), z.siliconAluminiumRatio())), CatalystJson.name(d.delivery()), CatalystJson.name(d.texture()));
    }

    /** The constant of {@code type} whose name in lower case is {@code name}; a refusal names the field. */
    static <E extends Enum<E>> E parse(Class<E> type, String field, String name) {
        for (E constant : type.getEnumConstants()) if (CatalystJson.name(constant).equals(name)) return constant;
        throw new IllegalArgumentException(field + ": no " + type.getSimpleName() + " named " + name);
    }
}
