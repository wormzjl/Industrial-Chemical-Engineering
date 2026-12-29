package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Connection;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.Nullable;

/**
 * A saved equipment shape read onto the current rules (AGENTS.md, "Saves and data formats"; batch
 * 2026-10-26-backward-compat, plan section 5.1). Names are read through aliases; a shape saved below shape fields 18 is
 * its caller's to retire (decision D1). A shape the current rules refuse is repaired a field at a time, in a fixed order: sizes clamped and
 * snapped to the kind's grid, the support into its range, side connections outside the shell dropped, the bottom outlet
 * to the front, the boot and the bank removed, and last the kind's default size. Each change is named, so the caller logs
 * it; a repaired shape's cells read as stale ({@link EquipmentRefresh#placedRevision}), so the vessel is then rebuilt by
 * the normal refresh. A kind this build
 * no longer has is {@link Read#retired}: its structure is removed whole (owner decision D6).
 */
public final class ShapeRepair {
    /** Renamed or removed constants, by their saved name: the current name. None at the baseline, shape fields 18. */
    static final Map<String, String> KIND_ALIASES = Map.of(), HEADING_ALIASES = Map.of(), ORIENTATION_ALIASES = Map.of(),
            FORM_ALIASES = Map.of(), ROLE_ALIASES = Map.of();
    /** A column a repair falls back to: twenty trays, fed in the middle (the constructor's new column). */
    private static final ColumnTrays DEFAULT_TRAYS = ColumnTrays.simple(20, 10);

    private ShapeRepair() {
    }

    /**
     * A shape as saved, before any rule reads it: names as written, numbers, and the arrays a shape was saved with (null
     * when absent); a column's component design (null when absent: a column built without one); a column's turned side
     * nozzles (empty when absent: a column whose nozzles all take their sides by themselves).
     */
    public record Saved(String kind, String front, @Nullable String orientation, double diameter, double length, int support, int @Nullable [] trays,
                        int @Nullable [] connections, boolean boot, int outlet, int @Nullable [] bank, @Nullable SavedComponents components,
                        List<SavedTurn> turns, @Nullable SavedOperating operating, @Nullable SavedDuty duty) {
        public Saved {
            turns = List.copyOf(turns);
        }
    }

    /**
     * A column's operating point as saved (batch 2026-10-28-column-operation, shape fields 4): its numbers, its ids and
     * the pumparound splits by name, as written. A missing number reads as NaN, which the point refuses.
     */
    public record SavedOperating(String packageId, String assayId, List<String> components, double[] feed, double feedTemperature, double topPressure,
                                 double stageDrop, double condenserTemperature, double refluxRatio, double reboilerDuty, double[] steamFlows,
                                 double[] steamTemperatures, double[] draws, double[] pumparoundDuties, List<String> pumparoundSplits,
                                 @Nullable SavedHydraulics hydraulics, @Nullable SavedSolvent solvent) {
        /** A point without a solvent: every column with a condenser. */
        public SavedOperating(String packageId, String assayId, List<String> components, double[] feed, double feedTemperature, double topPressure,
                              double stageDrop, double condenserTemperature, double refluxRatio, double reboilerDuty, double[] steamFlows,
                              double[] steamTemperatures, double[] draws, double[] pumparoundDuties, List<String> pumparoundSplits, @Nullable SavedHydraulics hydraulics) {
            this(packageId, assayId, components, feed, feedTemperature, topPressure, stageDrop, condenserTemperature, refluxRatio, reboilerDuty, steamFlows,
                    steamTemperatures, draws, pumparoundDuties, pumparoundSplits, hydraulics, null);
        }

        public SavedOperating {
            components = List.copyOf(components);
            pumparoundSplits = List.copyOf(pumparoundSplits);
        }

        /** @throws IllegalArgumentException for a split this build does not have, mismatched lists or an invalid value */
        public ColumnOperatingPoint resolve(int trayCount, Consumer<String> repairs) {
            if (feed.length != components.size() || steamFlows.length != steamTemperatures.length || pumparoundDuties.length != pumparoundSplits.size())
                throw new IllegalArgumentException("mismatched lists");
            var steam = new ArrayList<ColumnOperatingPoint.Steam>();
            for (int i = 0; i < steamFlows.length; i++) steam.add(new ColumnOperatingPoint.Steam(steamFlows[i], steamTemperatures[i]));
            var pas = new ArrayList<ColumnOperatingPoint.Pumparound>();
            for (int i = 0; i < pumparoundDuties.length; i++) {
                String name = pumparoundSplits.get(i);
                var split = constant(com.wormzjl.icheme.science.column.v3.V3PumparoundSpec.Split.class, name, SPLIT_ALIASES)
                        .orElseThrow(() -> new IllegalArgumentException("no pumparound split " + name));
                pas.add(new ColumnOperatingPoint.Pumparound(pumparoundDuties[i], split));
            }
            var point = new ColumnOperatingPoint(packageId, assayId, components, Arrays.stream(feed).boxed().toList(), feedTemperature, topPressure, stageDrop,
                    condenserTemperature, refluxRatio, reboilerDuty, steam, Arrays.stream(draws).boxed().toList(), pas, null,
                    solvent == null ? null : new ColumnOperatingPoint.Solvent(Arrays.stream(solvent.flows()).boxed().toList(), solvent.temperature()));
            if (hydraulics == null) return point;
            try {
                if (hydraulics.tray() > trayCount + 1) throw new IllegalArgumentException("limiting tray outside the tray stack");
                return point.withHydraulics(new ColumnOperatingPoint.DesignHydraulics(hydraulics.diameter(), hydraulics.drop(), hydraulics.flood(), hydraulics.tray()));
            } catch (IllegalArgumentException invalid) {
                repairs.accept("design hydraulics (" + invalid.getMessage() + ") -> unavailable");
                return point;
            }
        }
    }

    /** An absorber's solvent as saved (shape fields 22): its rates on the point's components and its temperature. */
    public record SavedSolvent(double[] flows, double temperature) {
    }

    /** A design's clean hydraulics as saved, with missing numbers represented as invalid values. */
    public record SavedHydraulics(double diameter, double drop, double flood, int tray) {
    }

    /**
     * A machine's design point as saved (shape fields 8, batch 2026-11-03-rotating-machinery): its numbers, its drive and
     * its steam class by name, as written (a missing number reads 0, a missing name null).
     */
    public record SavedDuty(double flow, double head, double polytropicHead, double power, int poles, @Nullable String drive, @Nullable String steam,
                            double exhaust,double baseSpeed) {
        public SavedDuty(double flow,double head,double polytropicHead,double power,int poles,String drive,String steam,double exhaust) { this(flow,head,polytropicHead,power,poles,drive,steam,exhaust,0); }
        /** @throws IllegalArgumentException for a drive or a steam class this build does not have, or an invalid value */
        public MachineDuty resolve() {
            var namedDrive = drive == null ? MachineDuty.Drive.FIXED
                    : constant(MachineDuty.Drive.class, drive, DRIVE_ALIASES).orElseThrow(() -> new IllegalArgumentException("no drive " + drive));
            var namedSteam = steam == null ? null
                    : constant(MachineDuty.Steam.class, steam, STEAM_ALIASES).orElseThrow(() -> new IllegalArgumentException("no steam class " + steam));
            return new MachineDuty(flow, head, polytropicHead, power, poles, namedDrive, namedSteam, exhaust,baseSpeed);
        }
    }

    /** Renamed or removed drives and steam classes, by their saved name: the current name. None yet. */
    static final Map<String, String> DRIVE_ALIASES = Map.of(), STEAM_ALIASES = Map.of();

    /** Renamed or removed pumparound splits, by their saved name: the current name. None yet. */
    static final Map<String, String> SPLIT_ALIASES = Map.of();

    /** Renamed or removed exchanger types, by their saved name: the current name. None yet. */
    static final Map<String, String> EXCHANGER_TYPE_ALIASES = Map.of();

    /**
     * The exchanger type a saved name names, through its aliases; a name this build does not have reads {@link ExchangerType#STANDARD}
     * (the type every exchanger had before the catalog), and the repair {@code <field> <name> -> STANDARD} goes to {@code repairs}.
     * {@code field} names what the type configures: "exchanger type" for a shell, "condenser exchanger type" for a column's condenser.
     */
    public static ExchangerType exchangerType(String field, @Nullable String saved, java.util.function.Consumer<String> repairs) {
        var type = constant(ExchangerType.class, saved, EXCHANGER_TYPE_ALIASES).orElse(null);
        if (type != null) return type;
        repairs.accept(field + " " + saved + " -> " + ExchangerType.STANDARD.name());
        return ExchangerType.STANDARD;
    }

    /**
     * The material of construction a saved name names (shape fields 13, batch 2026-11-16-fouling-corrosion), through
     * {@link Metallurgy#named}'s aliases. Absent or empty reads {@link Metallurgy#CARBON_STEEL}, the material of every
     * structure built before the field, with no repair (so an old structure is not stale); a name this build does not have
     * reads carbon steel too, and the repair {@code <field> <name> -> CARBON_STEEL} goes to {@code repairs}.
     */
    public static Metallurgy material(String field, @Nullable String saved, java.util.function.Consumer<String> repairs) {
        if (saved == null || saved.isEmpty()) return Metallurgy.CARBON_STEEL;
        var named = Metallurgy.named(saved);
        if (named != null) return named;
        repairs.accept(field + " " + saved + " -> " + Metallurgy.CARBON_STEEL.name());
        return Metallurgy.CARBON_STEEL;
    }

    /** A column's exchanger types as saved: the condenser's, the trim's and each pumparound cooler's, by name as written. */
    public record SavedExchangers(String condenser, String trim, List<String> coolers) {
        /** A design saved before its exchanger types: every exchanger standard. */
        public static final SavedExchangers STANDARD = new SavedExchangers(ExchangerType.STANDARD.name(), ExchangerType.STANDARD.name(), List.of());

        public SavedExchangers {
            Objects.requireNonNull(condenser, "condenser");
            Objects.requireNonNull(trim, "trim");
            coolers = List.copyOf(coolers);
        }

        /**
         * The types, each name this build does not have read as standard and named to {@code repairs}.
         *
         * @throws IllegalArgumentException for more coolers than a column has pumparounds
         */
        public ColumnComponents.Exchangers resolve(java.util.function.Consumer<String> repairs) {
            var condenserType = exchangerType("condenser exchanger type", condenser, repairs);
            var trimType = exchangerType("trim exchanger type", trim, repairs);
            var coolerTypes = new ArrayList<ExchangerType>();
            for (int i = 0; i < coolers.size(); i++) coolerTypes.add(exchangerType("pumparound cooler " + (i + 1) + " exchanger type", coolers.get(i), repairs));
            return new ColumnComponents.Exchangers(condenserType, trimType, coolerTypes);
        }
    }

    /** A turned side nozzle as saved (finding F3): its role by name, its number and the side it faces. */
    public record SavedTurn(String role, int index, int side) {
        /** @throws IllegalArgumentException naming a role this build does not have or does not turn, a number or a side out of range */
        public ColumnTrays.Turn resolve() {
            var named = constant(EquipmentShape.Role.class, role, ROLE_ALIASES).orElseThrow(() -> new IllegalArgumentException("no role " + role));
            return new ColumnTrays.Turn(named, index, side);
        }
    }

    /**
     * A column's component design as saved: its kinds by name and its two flags (batch 2026-10-26-multi-machine-framework);
     * its member counts (batch 2026-11-02-process-simulator, S3b; shape fields 6), as written: a design saved before them
     * reads 1 on every step, and a cooler count not saved reads 1; the water trim's count (shape fields 7, {@code COOLER_MODEL_PLAN.md}
     * section 6), 1 where a design was saved before it; its exchanger types by name, as written.
     */
    public record SavedComponents(String condenser, String refluxPump, List<String> pumparoundPumps, boolean ejector, boolean kettle,
                                  int condenserUnits, int kettleUnits, int[] coolerUnits, int trimUnits,SavedExchangers exchangers,
                                  String vacuum, List<String> coolerKinds, String condensate) {
        /** A design saved before its condensate (shape fields 22): parted by a reflux ratio. */
        public SavedComponents(String condenser,String refluxPump,List<String> pumparoundPumps,boolean ejector,boolean kettle,int condenserUnits,int kettleUnits,int[] coolerUnits,int trimUnits,SavedExchangers exchangers,String vacuum,List<String> coolerKinds) {
            this(condenser,refluxPump,pumparoundPumps,ejector,kettle,condenserUnits,kettleUnits,coolerUnits,trimUnits,exchangers,vacuum,coolerKinds,Condensate.PARTED.name());
        }
        /** A design saved before its cooler kinds (shape fields 20): every pumparound an exchanger. */
        public SavedComponents(String condenser,String refluxPump,List<String> pumparoundPumps,boolean ejector,boolean kettle,int condenserUnits,int kettleUnits,int[] coolerUnits,int trimUnits,SavedExchangers exchangers,String vacuum) {
            this(condenser,refluxPump,pumparoundPumps,ejector,kettle,condenserUnits,kettleUnits,coolerUnits,trimUnits,exchangers,vacuum,List.of());
        }
        /** A design saved before its vacuum (shape fields 12): a steam ejector. */
        public SavedComponents(String condenser,String refluxPump,List<String> pumparoundPumps,boolean ejector,boolean kettle,int condenserUnits,int kettleUnits,int[] coolerUnits,int trimUnits,SavedExchangers exchangers) {
            this(condenser,refluxPump,pumparoundPumps,ejector,kettle,condenserUnits,kettleUnits,coolerUnits,trimUnits,exchangers,ColumnComponents.Vacuum.EJECTOR.name());
        }
        public SavedComponents(String condenser,String refluxPump,List<String> pumparoundPumps,boolean ejector,boolean kettle,int condenserUnits,int kettleUnits,int[] coolerUnits,int trimUnits) {
            this(condenser,refluxPump,pumparoundPumps,ejector,kettle,condenserUnits,kettleUnits,coolerUnits,trimUnits,SavedExchangers.STANDARD);
        }
        public SavedComponents {
            pumparoundPumps = List.copyOf(pumparoundPumps);
            coolerUnits = coolerUnits.clone();
            Objects.requireNonNull(vacuum, "vacuum");
            coolerKinds = List.copyOf(coolerKinds);
            Objects.requireNonNull(condensate, "condensate");
        }

        /** A design saved before its member counts. */
        public SavedComponents(String condenser, String refluxPump, List<String> pumparoundPumps, boolean ejector, boolean kettle) {
            this(condenser, refluxPump, pumparoundPumps, ejector, kettle, 1, 1, new int[0], 1);
        }

        /** @throws IllegalArgumentException naming a kind this build does not have, too many pumps, or a count out of range */
        public ColumnComponents resolve() {
            return resolve(repair -> {
                throw new IllegalArgumentException(repair);
            });
        }

        /**
         * The design, a count out of range read as 1 and named to {@code repairs}: the kinds and the other counts stay.
         *
         * @throws IllegalArgumentException naming a kind this build does not have, or too many pumps
         */
        public ColumnComponents resolve(java.util.function.Consumer<String> repairs) {
            int condenserCount = count(condenserUnits, "condenser units", repairs), kettleCount = count(kettleUnits, "kettle units", repairs);
            var coolers = new ArrayList<Integer>();
            for (int i = 0; i < Math.min(coolerUnits.length, pumparoundPumps.size()); i++) coolers.add(count(coolerUnits[i], "pumparound cooler " + (i + 1) + " units", repairs));
            if (coolerUnits.length > pumparoundPumps.size()) repairs.accept("cooler units (" + coolerUnits.length + " for " + pumparoundPumps.size() + " pumparounds) -> " + pumparoundPumps.size());
            int trimCount = count(trimUnits, "trim units", repairs);
            return ColumnComponents.named(condenser, refluxPump, pumparoundPumps, ejector, kettle, new ColumnComponents.Units(condenserCount, kettleCount, coolers, trimCount)).withExchangers(exchangers.resolve(repairs)).withVacuum(constant(ColumnComponents.Vacuum.class, vacuum, Map.of()).orElseThrow(() -> new IllegalArgumentException("no vacuum " + vacuum)))
                    .withCoolerKinds(coolerKinds(repairs)).withCondensate(condensate(repairs));
        }

        /** Where the condensate goes, by name (shape fields 22): a name this build does not have reads as parted and is named to {@code repairs}. */
        private Condensate condensate(java.util.function.Consumer<String> repairs) {
            var known = constant(Condensate.class, condensate, Map.of());
            if (known.isEmpty()) repairs.accept("condensate " + condensate + " -> " + Condensate.PARTED);
            return known.orElse(Condensate.PARTED);
        }

        /**
         * The cooler kinds by name, one per pumparound (shape fields 20): a name this build does not have reads as an exchanger and
         * is named to {@code repairs}, as is a kind past the pumparounds (dropped).
         */
        private List<ColumnComponents.CoolerKind> coolerKinds(java.util.function.Consumer<String> repairs) {
            var out = new ArrayList<ColumnComponents.CoolerKind>();
            for (int i = 0; i < Math.min(coolerKinds.size(), pumparoundPumps.size()); i++) {
                var name = coolerKinds.get(i);
                var kind = constant(ColumnComponents.CoolerKind.class, name, Map.of());
                if (kind.isEmpty()) repairs.accept("pumparound " + (i + 1) + " cooler kind " + name + " -> " + ColumnComponents.CoolerKind.EXCHANGER);
                out.add(kind.orElse(ColumnComponents.CoolerKind.EXCHANGER));
            }
            if (coolerKinds.size() > pumparoundPumps.size()) repairs.accept("cooler kinds (" + coolerKinds.size() + " for " + pumparoundPumps.size() + " pumparounds) -> " + pumparoundPumps.size());
            return out;
        }

        private static int count(int saved, String field, java.util.function.Consumer<String> repairs) {
            if (saved >= 1 && saved <= ColumnComponents.MAX_UNITS) return saved;
            repairs.accept(field + " " + saved + " -> 1");
            return 1;
        }

        @Override public boolean equals(Object o) {
            return o instanceof SavedComponents s && condenser.equals(s.condenser) && refluxPump.equals(s.refluxPump) && pumparoundPumps.equals(s.pumparoundPumps)
                    && ejector == s.ejector && kettle == s.kettle && condenserUnits == s.condenserUnits && kettleUnits == s.kettleUnits && Arrays.equals(coolerUnits, s.coolerUnits)
                    && trimUnits == s.trimUnits && vacuum.equals(s.vacuum) && coolerKinds.equals(s.coolerKinds) && condensate.equals(s.condensate);
        }

        @Override public int hashCode() {
            return Objects.hash(condenser, refluxPump, pumparoundPumps, ejector, kettle, condenserUnits, kettleUnits, Arrays.hashCode(coolerUnits), trimUnits, vacuum, coolerKinds, condensate);
        }
    }

    /** The shape read, or the name of a {@link #retired} kind; and each change a repair made, as {@code field from -> to}. */
    public record Read(@Nullable EquipmentShape shape, @Nullable String retired, List<String> repairs) {
        public Read {
            repairs = List.copyOf(repairs);
            if ((shape == null) == (retired == null)) throw new IllegalArgumentException("A read gives a shape or a retired kind");
        }
    }

    /** The kind a saved name names, through its aliases, or empty for one this build no longer has. */
    public static Optional<Kind> kind(String saved) {
        return constant(Kind.class, saved, KIND_ALIASES);
    }

    /** The form a constructor's saved name names, through its aliases, or empty. */
    public static Optional<VesselPlacement.Form> form(String saved) {
        return constant(VesselPlacement.Form.class, saved, FORM_ALIASES);
    }

    private static <E extends Enum<E>> Optional<E> constant(Class<E> type, @Nullable String saved, Map<String, String> aliases) {
        if (saved == null) return Optional.empty();
        String name = saved.toUpperCase(Locale.ROOT);
        name = aliases.getOrDefault(name, name);
        try {
            return Optional.of(Enum.valueOf(type, name));
        } catch (IllegalArgumentException unknown) {
            return Optional.empty();
        }
    }

    /**
     * The turns of {@code saved} this build reads: a turn naming a role it does not have or a number or side out of range
     * is dropped, as is a second turn of one nozzle and any turn past {@link ColumnTrays#MAX_TURNS}; that nozzle then
     * takes its side by itself. Each drop goes to {@code repairs}.
     */
    public static List<ColumnTrays.Turn> turns(List<SavedTurn> saved, java.util.function.Consumer<String> repairs) {
        var turns = new ArrayList<ColumnTrays.Turn>();
        var seen = new HashSet<String>();
        for (var turn : saved) {
            try {
                var read = turn.resolve();
                if (!seen.add(read.role() + "#" + read.index())) throw new IllegalArgumentException("turned twice");
                if (turns.size() == ColumnTrays.MAX_TURNS) throw new IllegalArgumentException("too many turns");
                turns.add(read);
            } catch (IllegalArgumentException invalid) {
                repairs.accept("turn " + turn.role() + " " + turn.index() + " (" + invalid.getMessage() + ") -> automatic");
            }
        }
        return turns;
    }

    /** The fields one repair step works on; a machine's design point, or null for the one its sizes give ({@link UnitDesign#duty}). */
    private record Fields(Kind kind, Heading front, Orientation orientation, double diameter, double length, int support, @Nullable ColumnTrays trays,
                          List<Connection> connections, boolean boot, int outlet, ProcessUnit.Bank bank, @Nullable MachineDuty duty) {
        EquipmentShape build() {
            if (kind == Kind.COLUMN) return EquipmentShape.column(diameter, trays, front, support);
            if (kind.designed()) {
                var design = UnitDesign.of(kind);
                if (!design.hasDuty()) return EquipmentShape.designed(kind, diameter, length, front, support, bank, outlet);
                // A machine's sizes follow its design point: the saved one, or the one its saved sizes give.
                var point = duty != null ? duty : design.duty(diameter, (int) length);
                return EquipmentShape.designed(kind, design.size(point), design.length(point), front, support, bank, outlet).withDuty(point);
            }
            return EquipmentShape.drum(diameter, length, orientation, front, support, connections, boot, outlet);
        }
    }

    /**
     * Checks a trickle-bed reactor's stated zones, thermowells and quench mask (shape fields 21) against {@code shape}'s
     * diameter and beds on a skirt {@code support} m high, as the shape itself would; throws {@link IllegalArgumentException}
     * with the reason. The stated zones may allow a lower skirt than {@code shape}'s computed beds, so the skirt and the zones are
     * checked together. The shell's reader checks a saved field here before it makes the shape, so a refused one is dropped
     * with a repair line.
     */
    public static void checkReactor(EquipmentShape shape, int support, List<Double> zones, List<Double> wells, int mask) {
        TrickleBedReactorDesign.checkStated(shape.diameter(), (int) shape.tangentLength(), zones, wells, mask);
        // They need a skirt tall enough for the quench header under their lowest valve deck: a lower saved skirt refuses them.
        int least = ProcessUnit.minSupport(shape.kind(), shape.diameter(), shape.tangentLength(), zones, mask);
        if (support < least) throw new IllegalArgumentException("These zones need a skirt of " + least + " m at least, not " + support);
        // The zones move the platforms, and so the sides the effluent may take: a saved outlet they would put on a ladder refuses them.
        if ((TrickleBedReactorDesign.outlets(shape.diameter(), (int) shape.tangentLength(), support, zones, mask) >> shape.outlet() & 1) == 0)
            throw new IllegalArgumentException("The effluent's side " + shape.outlet() + " would meet a ladder with these zones");
    }

    /**
     * The skirt a saved trickle-bed reactor's zones and quench mask take (shape fields 21):
     * {@code support}, the skirt as saved, where they allow it, though their reactor's computed beds would need a taller
     * one; a skirt under their least support ({@link ProcessUnit#minSupport(Kind, double, double, List, int)}) is raised
     * to it, with a repair line, so the zones, wells and mask are kept. Zones {@link TrickleBedReactorDesign#checkStated}
     * refuses take {@code shape}'s skirt (they are dropped after), as does a mask it refuses (the zones' least with every
     * distributor injecting then); a least past the largest skirt too.
     */
    public static int reactorSupport(EquipmentShape shape, int support, List<Double> zones, int mask, List<String> repairs) {
        if (shape.kind() != Kind.TRICKLE_BED_REACTOR || zones.isEmpty()) return shape.support();
        int beds = (int) shape.tangentLength();
        if (!checks(shape.diameter(), beds, zones, mask)) mask = EquipmentShape.ALL_QUENCH;
        if (!checks(shape.diameter(), beds, zones, mask)) return shape.support();
        int least = ProcessUnit.minSupport(shape.kind(), shape.diameter(), shape.tangentLength(), zones, mask);
        if (least > UnitDesign.of(shape.kind()).maxSupport()) return shape.support();
        if (support >= least) return support;
        repairs.add("support " + support + " -> " + least + " (its zones' least)");
        return least;
    }

    /**
     * {@code saved} with its skirt at least its kind's computed least ({@link ProcessUnit#minSupport(Kind, double, double)}),
     * with no repair line: a trickle-bed reactor's stated zones may allow a lower skirt than its computed beds, so its shape
     * is read on the computed least and the zones then set the skirt ({@link #reactorSupport}). Unchanged where the sizes
     * have no least.
     */
    public static Saved computedSkirt(Saved saved) {
        var kind = kind(saved.kind()).orElse(null);
        if (kind == null) return saved;
        int least;
        try {
            least = ProcessUnit.minSupport(kind, saved.diameter(), saved.length());
        } catch (IllegalArgumentException invalid) {
            return saved;
        }
        if (saved.support() >= least) return saved;
        return new Saved(saved.kind(), saved.front(), saved.orientation(), saved.diameter(), saved.length(), least, saved.trays(), saved.connections(),
                saved.boot(), saved.outlet(), saved.bank(), saved.components(), saved.turns(), saved.operating(), saved.duty());
    }

    private static boolean checks(double d, int beds, List<Double> zones, int mask) {
        try {
            TrickleBedReactorDesign.checkStated(d, beds, zones, List.of(), mask);
            return true;
        } catch (IllegalArgumentException refused) {
            return false;
        }
    }

    /** Reads {@code saved} (see the class comment); never throws for any saved value. */
    public static Read read(Saved saved) {
        var kind = kind(saved.kind()).orElse(null);
        if (kind == null) return new Read(null, String.valueOf(saved.kind()), List.of());
        var repairs = new ArrayList<String>();
        var front = constant(Heading.class, saved.front(), HEADING_ALIASES).orElse(null);
        if (front == null) {
            front = Heading.NORTH;
            repairs.add("front " + saved.front() + " -> north");
        }
        Orientation orientation;
        if (kind == Kind.DRUM) {
            orientation = constant(Orientation.class, saved.orientation(), ORIENTATION_ALIASES).orElse(null);
            if (orientation == null) {
                orientation = Orientation.VERTICAL;
                repairs.add("orientation " + saved.orientation() + " -> vertical");
            }
        } else orientation = kind == Kind.COLUMN ? Orientation.VERTICAL : UnitDesign.of(kind).orientation();
        ColumnTrays trays = null;
        if (kind == Kind.COLUMN) {
            try {
                trays = ColumnTrays.decode(Objects.requireNonNull(saved.trays(), "no trays"));
            } catch (IllegalArgumentException | NullPointerException invalid) {
                trays = DEFAULT_TRAYS;
                repairs.add("trays (" + invalid.getMessage() + ") -> " + DEFAULT_TRAYS.trays() + " trays");
            }
            if (saved.components() != null)
                try {
                    trays = trays.withComponents(saved.components().resolve(repairs::add));
                } catch (IllegalArgumentException invalid) {
                    repairs.add("components (" + invalid.getMessage() + ") -> none");
                }
            if (!saved.turns().isEmpty()) trays = trays.withTurns(turns(saved.turns(), repairs::add));
            if (saved.operating() != null)
                try {
                    trays = trays.withOperating(saved.operating().resolve(trays.trays(), repairs::add));
                } catch (IllegalArgumentException invalid) {
                    repairs.add("operating point (" + invalid.getMessage() + ") -> none");
                }
        }
        List<Connection> connections = List.of();
        if (kind == Kind.DRUM) {
            try {
                connections = Connection.decode(Objects.requireNonNull(saved.connections(), "no connections"));
            } catch (IllegalArgumentException | NullPointerException invalid) {
                repairs.add("connections (" + invalid.getMessage() + ") -> none");
            }
        }
        var bank = ProcessUnit.Bank.ONE;
        if (kind == Kind.AIR_COOLER && saved.bank() != null) {
            try {
                bank = ProcessUnit.Bank.decode(saved.bank());
            } catch (IllegalArgumentException invalid) {
                repairs.add("bank (" + invalid.getMessage() + ") -> one bay");
            }
        }
        MachineDuty duty = null;
        if (saved.duty() != null && UnitDesign.of(kind).hasDuty())
            try {
                duty = saved.duty().resolve();
            } catch (IllegalArgumentException invalid) {
                repairs.add("duty (" + invalid.getMessage() + ") -> its size's");
            }
        var fields = new Fields(kind, front, orientation, saved.diameter(), saved.length(), saved.support(), trays, connections, saved.boot(), saved.outlet(), bank, duty);
        for (var step : LADDER) {
            try {
                var shape = fields.build();
                // A machine's sizes follow its design point: where that gives other sizes than the saved ones (a pump of
                // 21.2 to 54.3 m³/h saved at 0.1 m before the 65 and 80 mm discharges, batch 2026-12-04-test-world-pump-control),
                // the shape is not the one that placed the cells, so they are stale (EquipmentRefresh.placedRevision).
                if (fields.duty != null && (Math.abs(shape.diameter() - fields.diameter) > 1e-9 || shape.tangentLength() != fields.length))
                    repairs.add("sizes " + fields.diameter + " x " + fields.length + " -> " + shape.diameter() + " x " + shape.tangentLength() + " (its design point's)");
                return new Read(shape, null, repairs);
            } catch (IllegalArgumentException | NullPointerException invalid) {
                var next = step.apply(fields);
                describe(fields, next, repairs);
                fields = next;
            }
        }
        // The kind's default shape is valid by construction; a refusal here is a defect of the rules, not of the save.
        return new Read(fields.build(), null, repairs);
    }

    /** The repairs, in order; the last gives the kind's default size. */
    private static final List<UnaryOperator<Fields>> LADDER = List.of(ShapeRepair::sizes, ShapeRepair::support, ShapeRepair::connections,
            f -> new Fields(f.kind, f.front, f.orientation, f.diameter, f.length, f.support, f.trays, f.connections, f.boot, 0, f.bank, f.duty),
            f -> new Fields(f.kind, f.front, f.orientation, f.diameter, f.length, f.support, f.trays, f.connections, false, f.outlet, f.bank, f.duty),
            f -> new Fields(f.kind, f.front, f.orientation, f.diameter, f.length, f.support, f.trays, f.connections, f.boot, f.outlet, ProcessUnit.Bank.ONE, f.duty),
            f -> new Fields(f.kind, f.front, f.orientation, f.diameter, f.length, f.support, f.trays, f.connections, f.boot, f.outlet, f.bank, null),
            ShapeRepair::defaults);

    /** The diameter on the kind's grid and inside its range, the length a whole number inside its range. */
    private static Fields sizes(Fields f) {
        double diameter, length;
        if (f.kind.designed()) {
            diameter = Double.isFinite(f.diameter) ? UnitDesign.of(f.kind).snap(f.diameter) : UnitDesign.of(f.kind).minSize();
            length = Double.isFinite(f.length) ? clamp(Math.rint(f.length), UnitDesign.of(f.kind).minLength(diameter), UnitDesign.of(f.kind).maxLength(diameter))
                    : UnitDesign.of(f.kind).defaultLength(diameter);
        } else {
            double maximum = f.kind == Kind.COLUMN ? EquipmentShape.MAX_COLUMN_DIAMETER : EquipmentShape.MAX_DIAMETER;
            diameter = Double.isFinite(f.diameter) ? clamp(Math.rint(f.diameter * 2) / 2, EquipmentShape.minDiameter(f.kind, f.orientation), maximum) : 2;
            length = Double.isFinite(f.length) ? clamp(Math.rint(f.length), 1, EquipmentShape.MAX_TANGENT_LENGTH) : 4;
        }
        return new Fields(f.kind, f.front, f.orientation, diameter, length, f.support, f.trays, f.connections, f.boot, f.outlet, f.bank, f.duty);
    }

    /** The support inside the range the kind, its orientation and its sizes allow. */
    private static Fields support(Fields f) {
        int support;
        if (f.kind.designed())
            support = (int) clamp(f.support, ProcessUnit.minSupport(f.kind, f.diameter, f.length), UnitDesign.of(f.kind).maxSupport());
        else if (f.kind == Kind.COLUMN || !f.orientation.horizontal() && f.support != 0)
            support = (int) clamp(f.support, EquipmentShape.minimumSkirt(f.diameter), EquipmentShape.MAX_SUPPORT);
        else support = f.orientation.horizontal() ? (int) clamp(f.support, 1, EquipmentShape.MAX_SUPPORT) : 0;
        if (f.boot && f.kind == Kind.DRUM && EquipmentShape.bootFor(f.diameter, f.length) != null)
            support = Math.max(support, Math.min(EquipmentShape.MAX_SUPPORT, EquipmentShape.minimumBootSupport(f.diameter, f.length)));
        return new Fields(f.kind, f.front, f.orientation, f.diameter, f.length, support, f.trays, f.connections, f.boot, f.outlet, f.bank, f.duty);
    }

    /** The side connections that still lie on the shell, at most {@link EquipmentShape#MAX_CONNECTIONS}. */
    private static Fields connections(Fields f) {
        if (f.kind != Kind.DRUM) return f;
        int[] range = EquipmentShape.stations(f.diameter, f.length, f.orientation, f.support);
        int across = EquipmentShape.maximumOffset(f.diameter);
        var kept = f.connections.stream().filter(c -> c.station() >= range[0] && c.station() <= range[1] && Math.abs(c.offset()) <= across)
                .limit(EquipmentShape.MAX_CONNECTIONS).toList();
        return new Fields(f.kind, f.front, f.orientation, f.diameter, f.length, f.support, f.trays, kept, f.boot, f.outlet, f.bank, f.duty);
    }

    /** The kind's default size, as a new constructor proposes it, with the saved front. */
    private static Fields defaults(Fields f) {
        if (f.kind.designed()) {
            double diameter = UnitDesign.of(f.kind).minSize();int length = UnitDesign.of(f.kind).defaultLength(diameter);
            return new Fields(f.kind, f.front, f.orientation, diameter, length, ProcessUnit.defaultSupport(f.kind, diameter, length), null, List.of(), false, 0, ProcessUnit.Bank.ONE, null);
        }
        if (f.kind == Kind.COLUMN) return new Fields(f.kind, f.front, f.orientation, 2, 1, EquipmentShape.minimumSkirt(2), DEFAULT_TRAYS, List.of(), false, 0, ProcessUnit.Bank.ONE, null);
        int support = EquipmentShape.defaultSupport(2, f.orientation);
        return new Fields(f.kind, f.front, f.orientation, 2, 4, support, null, EquipmentShape.defaultConnections(2, 4, f.orientation, support, false), false, 0, ProcessUnit.Bank.ONE, null);
    }

    private static double clamp(double value, double low, double high) {
        return Math.max(low, Math.min(high, value));
    }

    /** Names each field a step changed. */
    private static void describe(Fields from, Fields to, List<String> repairs) {
        if (from.diameter != to.diameter) repairs.add("diameter " + from.diameter + " -> " + to.diameter);
        if (from.length != to.length) repairs.add("length " + from.length + " -> " + to.length);
        if (from.support != to.support) repairs.add("support " + from.support + " -> " + to.support);
        if (!Objects.equals(from.trays, to.trays)) repairs.add("trays -> " + (to.trays == null ? "none" : to.trays.trays() + " trays"));
        if (!from.connections.equals(to.connections)) repairs.add("connections " + from.connections.size() + " -> " + to.connections.size());
        if (from.outlet != to.outlet) repairs.add("outlet " + from.outlet + " -> " + to.outlet);
        if (from.boot != to.boot) repairs.add("boot -> none");
        if (!from.bank.equals(to.bank)) repairs.add("bank -> one bay");
        if (from.duty != null && to.duty == null) repairs.add("duty -> its size's");
    }
}
