package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ExchangerType;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy;
import com.wormzjl.icheme.science.flowsheet.unit.ExchangerRating;
import com.wormzjl.icheme.science.fluid.transport.MixtureViscosity;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * An exchanger or a kettle (batch 2026-11-02-process-simulator, {@code SIZING_PLAN.md} sections 3.4, 3.5 and 3.11). The surface a
 * duty needs comes from {@link ExchangerRating} on the world's two curves, and each side's drop from its {@link HeatSides} passage
 * at its inlet's flow, as the world's law prices it. Auto takes the fewest shells, then the least surface, within both drops.
 * Excess surface stays advisory: enlarge a shell before adding parallel shells. A kettle's shell is a pool, so it has no shell
 * drop and reads its flux.
 */
public final class ExchangerSizing {
    /** The most shells Auto tries: as many as a column member step takes in parallel (S3b). */
    private static final int MOST_SHELLS = ColumnComponents.MAX_UNITS;
    private static final List<Size> EXCHANGERS = sizes(EquipmentShape.Kind.EXCHANGER), KETTLES = sizes(EquipmentShape.Kind.KETTLE);
    /**
     * A kettle in steam service's sizes (batch 2026-12-09-boiler-revision, D1): one dimension, its shell, so each bundle with
     * the tubes its shell gives ({@code UnitDesign.defaultLength(size, STEAM_GENERATOR)}), as the constructor builds it, from
     * the least steam size up ({@code minSize(STEAM_GENERATOR)}: the 1.25 m shell).
     */
    private static final List<Size> STEAM_KETTLES = steamKettles();

    private ExchangerSizing() {
    }

    private static List<Size> sizes(EquipmentShape.Kind kind) {
        var design = UnitDesign.of(kind);
        var sizes = new ArrayList<Size>();
        for (int shells = 1; shells <= MOST_SHELLS; shells++)
            for (double shell : UnitSize.grid(kind))
                for (int tubes = design.minLength(shell); tubes <= design.maxLength(shell); tubes++)
                    for(var type:kind==EquipmentShape.Kind.KETTLE?List.of(ExchangerType.STANDARD):ExchangerType.CATALOG) sizes.add(new Size(kind == EquipmentShape.Kind.KETTLE, shells, shell, tubes,type));
        sizes.sort(Comparator.comparingInt(Size::shells).thenComparingDouble(Size::surface).thenComparing(Size::type));
        return List.copyOf(sizes);
    }

    private static List<Size> steamKettles() {
        var design = UnitDesign.of(EquipmentShape.Kind.KETTLE);
        var sizes = new ArrayList<Size>();
        for (int shells = 1; shells <= MOST_SHELLS; shells++)
            for (double shell : UnitSize.grid(EquipmentShape.Kind.KETTLE))
                if (shell >= design.minSize(EquipmentShape.Service.STEAM_GENERATOR) - 1e-9)
                    sizes.add(new Size(true, shells, shell, design.defaultLength(shell, EquipmentShape.Service.STEAM_GENERATOR)));
        sizes.sort(Comparator.comparingInt(Size::shells).thenComparingDouble(Size::surface));
        return List.copyOf(sizes);
    }

    /**
     * A size of exchanger.
     *
     * @param kettle what it is, by its tile
     * @param shells in parallel
     * @param shell  m, a kettle's bundle
     * @param tubes  m
     */
    public record Size(boolean kettle, int shells, double shell, int tubes, ExchangerType type) implements UnitSize {
        public Size(boolean kettle,int shells,double shell,int tubes){this(kettle,shells,shell,tubes,ExchangerType.STANDARD);}
        public Size {
            java.util.Objects.requireNonNull(type);
            if(kettle&&type!=ExchangerType.STANDARD)throw new IllegalArgumentException("A kettle has no crossflow shell");
            if (shells < 1 || !(shell > 0) || !Double.isFinite(shell) || tubes < 1) throw new IllegalArgumentException("Invalid exchanger size");
        }

        /** All its shells' tube surface, m². */
        public double surface() {
            return shells * UnitRatings.tubeSurface(shell, tubes);
        }

        @Override public EquipmentShape shape() {
            return UnitSize.unit(kettle ? EquipmentShape.Kind.KETTLE : EquipmentShape.Kind.EXCHANGER, shell, tubes, ProcessUnit.Bank.ONE).withExchangerType(type);
        }

        @Override public int count() {
            return shells;
        }

        public Size withShells(int next) {
            return new Size(kettle, next, shell, tubes,type);
        }
        public Size withType(ExchangerType next){return new Size(kettle,shells,shell,tubes,next);}
    }

    /**
     * An exchanger at design flow.
     *
     * @param tube      its tube side
     * @param shell     its shell side, null on a kettle
     * @param tubeDrop  the row its tube side's drop reads
     * @param shellDrop the row its shell side's reads, null on a kettle
     * @param needed    the surface the duty needs, m², infinite if the curves touch
     * @param duty      W
     * @param hotEnd    K
     * @param coldEnd   K
     * @param approach  the least difference along it, K
     * @param waterOut  cooling water's outlet, °C, null if its cold side is no water
     * @param tower     a free water side's tower water at design flow, null where both sides are the sheet's
     * @param tubeFouling  the tube side's design deposit, m²K/W (batch 2026-11-16-fouling-corrosion, WP5): its surface and its
     *                     drop are rated dirty ({@link SheetMetallurgy#designFouling})
     * @param shellFouling the shell side's, 0 on a kettle, whose shell is a pool and grows none
     */
    public record Load(boolean kettle, LineSizing.Carried tube, LineSizing.@Nullable Carried shell, Limit tubeDrop, @Nullable Limit shellDrop, double needed, double duty, double hotEnd, double coldEnd, double approach, @Nullable Double waterOut,
                       @Nullable Tower tower, @Nullable Curves curves, ExchangerType model, double tubeFouling, double shellFouling) {
        public Load(boolean kettle,LineSizing.Carried tube,LineSizing.@Nullable Carried shell,Limit tubeDrop,@Nullable Limit shellDrop,double needed,double duty,double hotEnd,double coldEnd,double approach,@Nullable Double waterOut,@Nullable Tower tower) {
            this(kettle,tube,shell,tubeDrop,shellDrop,needed,duty,hotEnd,coldEnd,approach,waterOut,tower,null,ExchangerType.STANDARD,0,0);
        }
        /** A load rated clean on its curves. */
        public Load(boolean kettle,LineSizing.Carried tube,LineSizing.@Nullable Carried shell,Limit tubeDrop,@Nullable Limit shellDrop,double needed,double duty,double hotEnd,double coldEnd,double approach,@Nullable Double waterOut,@Nullable Tower tower,@Nullable Curves curves,ExchangerType model) {
            this(kettle,tube,shell,tubeDrop,shellDrop,needed,duty,hotEnd,coldEnd,approach,waterOut,tower,curves,model,0,0);
        }
        Load forType(ExchangerType type) {
            if(type==model)return this;
            var rated=curves==null?new ExchangerRating.Result(Double.POSITIVE_INFINITY,approach):ExchangerRating.required(type,curves.tube,curves.shell,duty);
            return new Load(kettle,tube,shell,tubeDrop,shellDrop,rated.area(),duty,hotEnd,coldEnd,rated.approach(),waterOut,tower,curves,type,tubeFouling,shellFouling);
        }
        /**
         * A free cooling side's load (C2, {@code COOLER_MODEL_PLAN.md} section 3 item 3): {@code in} cooled to {@code out} against
         * tower water from 25 °C to its return ({@link CoolerSizing#waterReturn}), on the tubes, the process on the shell; null
         * where nothing is cooled.
         */
        public static @Nullable Load cooled(FlowStream in, FlowStream out, DesignBasis basis, FlowThermo thermo, MixtureViscosity.Workspace scratch) {
            return cooled(in, out, CoolerSizing.waterReturn(in.temperature()), basis, thermo, scratch);
        }

        /** As {@link #cooled(FlowStream, FlowStream, DesignBasis, FlowThermo, MixtureViscosity.Workspace)}, the water back at {@code back} K: a column's side (section 8). */
        public static @Nullable Load cooled(FlowStream in, FlowStream out, double back, DesignBasis basis, FlowThermo thermo, MixtureViscosity.Workspace scratch) {
            var water = CoolerSizing.water(in, out, back, thermo);
            if (water == null) return null;
            var load = of(false, water.supply(), water.back(), in, out, basis, thermo, scratch);
            if (load == null) return null;
            double flow = basis.designFlow();
            var tower = new Tower(water.supply().mass() * flow, LineSizing.Carried.of(water.supply(), flow, thermo, scratch).volume() * 3600);
            return new Load(load.kettle, load.tube, load.shell, load.tubeDrop, load.shellDrop, load.needed, load.duty, load.hotEnd, load.coldEnd, load.approach, load.waterOut, tower,load.curves,load.model,load.tubeFouling,load.shellFouling);
        }

        /**
         * The unit between these streams, null if it passes no heat. A free side's outlet leaves no surface to read, so an exchanger
         * with a utility on one side has no load either.
         *
         * @param shellOut on a kettle, what leaves it
         */
        public static @Nullable Load of(boolean kettle, FlowStream tubeIn, FlowStream tubeOut, FlowStream shellIn, FlowStream shellOut, DesignBasis basis, FlowThermo thermo, MixtureViscosity.Workspace scratch) {
            double heat = tubeOut.enthalpy() - tubeIn.enthalpy();
            if (tubeIn.empty() || shellIn.empty() || heat == 0) return null;
            boolean tubeHot = heat < 0;
            var hotIn = tubeHot ? tubeIn : shellIn;
            var hotOut = tubeHot ? tubeOut : shellOut;
            var coldIn = tubeHot ? shellIn : tubeIn;
            var coldOut = tubeHot ? shellOut : tubeOut;
            double flow = basis.designFlow(), duty = Math.abs(heat) * flow, hotEnd = hotIn.temperature() - coldOut.temperature(), coldEnd = hotOut.temperature() - coldIn.temperature();
            double needed = Double.POSITIVE_INFINITY, approach = Math.min(hotIn.temperature() - coldIn.temperature(), Math.min(hotEnd, coldEnd));
            Curves curves=null;
            // Each side rated dirty at its service's design deposit (WP5), so the unit sent to the block meets its duty fouled.
            var standard = SheetMetallurgy.standard(thermo);
            double tubeFouling = SheetMetallurgy.designFouling(standard, tubeIn, tubeOut, thermo, basis.waterHardness()), shellFouling = kettle ? 0 : SheetMetallurgy.designFouling(standard, shellIn, shellOut, thermo, basis.waterHardness());
            if (hotIn.temperature() > coldIn.temperature()) {
                var hot = ExchangerRating.side(thermo, hotIn, coldIn.temperature(), hotIn.temperature()).at(flow).fouled(tubeHot ? tubeFouling : shellFouling);
                var cold = ExchangerRating.side(thermo, coldIn, coldIn.temperature(), hotIn.temperature()).at(flow).fouled(tubeHot ? shellFouling : tubeFouling);
                curves=new Curves(tubeHot?hot:cold,tubeHot?cold:hot);
                var rated = ExchangerRating.rate(hot, cold, duty);
                needed = rated.area();
                approach = rated.approach();
            }
            var waterOut = Service.water(coldIn.state()) ? (Double) (coldOut.temperature() - 273.15) : null;
            var tube = LineSizing.Carried.of(tubeIn, flow, thermo, scratch);
            var shell = kettle ? null : LineSizing.Carried.of(shellIn, flow, thermo, scratch);
            return new Load(kettle, tube, shell, drop(tubeIn, tubeOut, !tubeHot, thermo), kettle ? null : drop(shellIn, shellOut, tubeHot, thermo), needed, duty, hotEnd, coldEnd, approach, waterOut, null,curves,ExchangerType.STANDARD,tubeFouling,shellFouling);
        }

        /**
         * A kettle in steam service (batch 2026-12-04-steam-generation WP9, plan 3.4): its tubes from {@code tubeIn} to
         * {@code tubeOut} against its drum as a bath, as the world's tube side reads it ({@code ExchangerRelay}'s bath): the drum
         * water at {@code temperature} (K, saturation at its set) whatever the heat, behind a film of {@code film} W/m²K (the
         * boiling film in series with the scale). Null where the tubes pass no heat into the drum.
         */
        public static @Nullable Load bath(FlowStream tubeIn, FlowStream tubeOut, double temperature, double film, DesignBasis basis, FlowThermo thermo, MixtureViscosity.Workspace scratch) {
            double heat = tubeIn.enthalpy() - tubeOut.enthalpy();
            if (tubeIn.empty() || !(heat > 0) || !(film > 0)) return null;
            double flow = basis.designFlow(), duty = heat * flow, hotEnd = tubeIn.temperature() - temperature, coldEnd = tubeOut.temperature() - temperature;
            double tubeFouling = SheetMetallurgy.designFouling(SheetMetallurgy.standard(thermo), tubeIn, tubeOut, thermo, basis.waterHardness());
            var hot = ExchangerRating.side(thermo, tubeIn, Math.min(temperature, tubeOut.temperature()), tubeIn.temperature()).at(flow).fouled(tubeFouling);
            var cold = ExchangerRating.Side.bath(temperature, film);
            double needed = Double.POSITIVE_INFINITY, approach = Math.min(hotEnd, coldEnd);
            if (approach > 0) {
                var rated = ExchangerRating.rate(hot, cold, duty);
                needed = rated.area();
                approach = rated.approach();
            }
            var tube = LineSizing.Carried.of(tubeIn, flow, thermo, scratch);
            return new Load(true, tube, null, drop(tubeIn, tubeOut, false, thermo), null, needed, duty, hotEnd, coldEnd, approach, null, null, new Curves(hot, cold), ExchangerType.STANDARD, tubeFouling, 0);
        }

        /** The row a side answers to, by the world's film along it: what boils, what comes in as a gas or to condense, or a liquid. */
        private static Limit drop(FlowStream in, FlowStream out, boolean heated, FlowThermo thermo) {
            double inlet = Service.vapourShare(in.state(), thermo.model()), outlet = Service.vapourShare(out.state(), thermo.model()), wet = Limit.EXCHANGER_SIDE.value();
            if (heated && outlet > wet && inlet <= Limit.SERVICE_VAPOUR.value()) return Limit.EXCHANGER_DROP_BOILING;
            return inlet > wet ? Limit.EXCHANGER_DROP_GAS : Limit.EXCHANGER_DROP_LIQUID;
        }
    }

    /** The smallest exchanger Auto knows, the size it gives a member with no need. */
    public static Size smallest() {
        return EXCHANGERS.getFirst();
    }

    /** A free side's tower water at design flow: kg/s, and m³/h. */
    public record Tower(double mass, double volume) {
    }
    public record Curves(ExchangerRating.Side tube,ExchangerRating.Side shell) {}

    /** Every limit of {@code load} read at {@code size}, any size, and a free side's water beside them. Null load, nothing to read. */
    public static Rating rate(@Nullable Load load, Size size) {
        if (load == null) return Rating.NONE;
        load=load.forType(size.type());
        double surface = size.surface();
        var readings = UnitSize.readings(UnitSize.built(size));
        readings.add(Limit.EXCHANGER_SURFACE.against(surface, load.needed()));
        readings.add(Limit.EXCHANGER_HOT_END.read(load.hotEnd()));
        readings.add(Limit.EXCHANGER_COLD_END.read(load.coldEnd()));
        readings.add(Limit.EXCHANGER_APPROACH.read(load.approach()));
        readings.add(Limit.EXCHANGER_OVER_NEED.read(100 * (surface / load.needed() - 1)));
        readings.add(load.tubeDrop().read(SizedPassages.tube(size, load.tube(), load.tubeFouling())));
        var row = load.shellDrop();
        if (load.shell() != null && row != null) readings.add(row.read(shellDrop(load, size)));
        if (load.kettle()) readings.add(Limit.KETTLE_FLUX.read(load.duty() / 1e3 / surface));
        var water = load.waterOut();
        if (water != null) readings.add(Limit.EXCHANGER_WATER_OUT.read(water));
        var rating = new Rating(readings);
        var tower = load.tower();
        return tower == null ? rating : rating.with(Rating.WATER, tower.mass()).with(Rating.WATER_VOLUME, tower.volume());
    }

    /** What {@code load}'s shell side loses at {@code size} at design flow, bar, fouled at its design deposit: 0 on a kettle, whose shell boils in a pool. */
    public static double shellDrop(Load load, Size size) {
        var shell = load.shell();
        return shell == null ? 0 : SizedPassages.shell(size, shell, load.shellFouling());
    }

    /**
     * The fewest shells, then the least surface, that meets every limit, first among those whose surface holds the need with
     * {@link Limit#AUTO_SPARE}: one more shell where fewer cannot hold the spare. No load, no size.
     */
    public static Selection.Choice<Size> auto(@Nullable Load load) {
        return auto(load, size -> List.of());
    }

    /** {@link #rate} with {@code more}'s readings of the size beside its own: a kettle in steam service's drum rows (WP9). */
    public static Rating rate(@Nullable Load load, Size size, java.util.function.Function<Size, List<Reading>> more) {
        var rating = rate(load, size);
        if (load == null) return rating;
        var extra = more.apply(size);
        if (extra.isEmpty()) return rating;
        var readings = new ArrayList<>(rating.readings());
        readings.addAll(extra);
        return new Rating(readings, rating.values());
    }

    /** {@link #auto(Load)} on {@link #rate(Load, Size, java.util.function.Function)}. */
    public static Selection.Choice<Size> auto(@Nullable Load load, java.util.function.Function<Size, List<Reading>> more) {
        return auto(load, more, false);
    }

    /** The same, a kettle in steam service drawing only its sizes, each bundle with its shell's tubes ({@link #STEAM_KETTLES}). */
    public static Selection.Choice<Size> steamAuto(@Nullable Load load, java.util.function.Function<Size, List<Reading>> more) {
        return auto(load, more, true);
    }

    private static Selection.Choice<Size> auto(@Nullable Load load, java.util.function.Function<Size, List<Reading>> more, boolean steam) {
        if (load == null) return Selection.Choice.none();
        var loads=new java.util.EnumMap<ExchangerType,Load>(ExchangerType.class);
        for(var type:load.kettle()?List.of(ExchangerType.STANDARD):ExchangerType.CATALOG)loads.put(type,load.forType(type));
        var spare=new ArrayList<Size>();var rest=new ArrayList<Size>();
        for(var size:steam&&load.kettle()?STEAM_KETTLES:load.kettle()?KETTLES:EXCHANGERS)(size.surface()>=Selection.spared(loads.get(size.type()).needed())?spare:rest).add(size);
        spare.addAll(rest);
        return Selection.smallest(spare,size->rate(loads.get(size.type()),size,more));
    }
}
