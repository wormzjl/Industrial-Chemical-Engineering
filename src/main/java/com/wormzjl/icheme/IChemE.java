package com.wormzjl.icheme;

import com.wormzjl.icheme.science.fluid.diagnostics.SolveWork;
import com.mojang.logging.LogUtils;
import com.wormzjl.icheme.network.ProcessSimulatorNetwork;
import com.wormzjl.icheme.registry.ModBlockEntities;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.registry.ModMenus;
import com.wormzjl.icheme.runtime.ProcessSolveCoordinator;
import com.wormzjl.icheme.runtime.ProcessSolveServices;
import com.wormzjl.icheme.runtime.WorkerAllocation;
import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.column.v3.V3NeuralRegistry;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.time.Duration;

@Mod(IChemE.MOD_ID)
public final class IChemE {
    public static final String MOD_ID = "icheme";
    public static final Logger LOGGER = LogUtils.getLogger();
    private static final ModConfigSpec CONFIG_SPEC;
    private static final ModConfigSpec.BooleanValue CALCULATION_LOGGING;
    private static final ModConfigSpec.IntValue SOLVER_WORKERS;
    private static final ModConfigSpec.IntValue SOLVER_AUTOMATIC_WORKER_LIMIT;
    private static final ModConfigSpec.IntValue SOLVER_READY_CAPACITY;
    private static final ModConfigSpec.IntValue SOLVER_DEADLINE_MILLISECONDS;
    private static final ModConfigSpec.LongValue SOLVER_WORK_LIMIT;
    private static final ModConfigSpec.IntValue SOLVER_STALL_MILLISECONDS;
    private static final ModConfigSpec.IntValue SOLVER_GRACEFUL_SHUTDOWN_MILLISECONDS;
    private static final ModConfigSpec.IntValue SOLVER_FORCED_SHUTDOWN_MILLISECONDS;
    private static final ModConfigSpec.IntValue FLUID_INITIAL_INTERVAL_SECONDS,FLUID_WALL_BUDGET_MILLISECONDS,FLUID_TIME_SCALE;
    private static final ModConfigSpec.DoubleValue SOLID_IMMOBILE_VISCOSITY,SOLID_TRACE_FRACTION,SOLID_SUSPENSION_MULTIPLIER,FILTER_CAPACITY,FILTER_RESISTANCE;
    private static final ModConfigSpec.DoubleValue FLUID_INITIAL_VOLUME,FLUID_MAXIMUM_VELOCITY,FLUID_TRACE_CUTOFF;
    private static final ModConfigSpec.BooleanValue FLUID_DEBUG_CHAT,FLUID_ADAPTIVE_CADENCE;
    private static final ModConfigSpec.BooleanValue FLUID_REST_DETECTION;
    private static final ModConfigSpec.DoubleValue FLUID_CERTIFICATE_TOLERANCE,FLUID_CERTIFICATE_BUDGET,FLUID_CERTIFICATE_STATE_BUDGET,FLUID_CERTIFICATE_FLOW_BUDGET;
    private static final ModConfigSpec.IntValue FLUID_CERTIFICATE_MAXIMUM_INTERVALS,FLUID_REST_CONFIRM_INTERVALS,FLUID_REST_RECHECK_SECONDS;
    private static final ModConfigSpec.DoubleValue COLUMN_V3_LIQUID_SUPPLY_SCREEN_RATIO;
    private static final ModConfigSpec.ConfigValue<String> EQUIPMENT_PRIMARY_COLOUR, EQUIPMENT_SECONDARY_COLOUR;
    private static final ModConfigSpec.DoubleValue EQUIPMENT_SHEEN;
    private static final ModConfigSpec.DoubleValue ENERGY_JOULES_PER_FE;
    private static final ModConfigSpec.BooleanValue ENERGY_MACHINES_NEED_POWER;
    private static final ModConfigSpec.DoubleValue ENERGY_JOULES_PER_BURN_TICK;
    private static final ModConfigSpec.DoubleValue CREATE_STRESS_PER_FE;
    private static final ModConfigSpec.BooleanValue WEAR_ENABLED;
    private static final ModConfigSpec.DoubleValue WEAR_CAVITATION_HOURS, WEAR_DRY_MINUTES;
    private static final ModConfigSpec.BooleanValue CORROSION_ENABLED, CORROSION_EXTERNAL, EROSION_ENABLED, FOULING_ENABLED;
    private static final ModConfigSpec.DoubleValue CORROSION_YEAR_HOURS, FOULING_TIME_HOURS, CATALYST_YEAR_HOURS;
    private static final ModConfigSpec.BooleanValue POLLUTION_ENABLED, POLLUTION_EFFECTS;
    private static final ModConfigSpec.BooleanValue POLLUTION_GROUND_GROWTH, POLLUTION_GROUND_WATER, POLLUTION_GROUND_BLOCKS;
    private static final ModConfigSpec.DoubleValue POLLUTION_HALF_LIFE_OPEN_MINUTES, POLLUTION_HALF_LIFE_ENCLOSED_MINUTES, POLLUTION_CUTOFF, POLLUTION_RISE_SHARE;
    private static final ModConfigSpec.IntValue POLLUTION_MAX_ACTIVE_CUBES;
    private static final ModConfigSpec.BooleanValue POLLUTION_EXPLOSIONS, POLLUTION_BLOCK_DAMAGE, POLLUTION_EQUIPMENT_BREACH;
    private static final ModConfigSpec.DoubleValue POLLUTION_EXPLOSION_POWER_CAP;
    private static final ModConfigSpec.ConfigValue<String> POLLUTION_MAP_OVERLAY;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        CALCULATION_LOGGING = builder
                .comment("Log process-equipment calculation inputs, results, diagnostics, timing, and outputs.")
                .define("enableCalculationLogging", true);
        builder.push("solver");
        SOLVER_WORKERS = builder
                .comment("Shared CPU solve workers. 0 allocates by demand within automaticWorkerLimit and available processors - 2; 1-32 sets a fixed limit.",
                        "Applied when the server starts. Performance qualification uses an explicit value of 2.")
                .defineInRange("workers", 0, 0, WorkerAllocation.MAXIMUM_WORKERS);
        SOLVER_AUTOMATIC_WORKER_LIMIT=builder.comment("Maximum shared CPU workers in automatic mode; idle capacity scales down with demand.")
                .defineInRange("automaticWorkerLimit",WorkerAllocation.DEFAULT_AUTOMATIC_LIMIT,1,WorkerAllocation.MAXIMUM_WORKERS);
        SOLVER_READY_CAPACITY = builder
                .comment("Maximum admitted process solves waiting for a worker.")
                .defineInRange("readyQueueCapacity", 8, 1, 32);
        SOLVER_DEADLINE_MILLISECONDS = builder
                .comment("Cooperative wall-clock deadline for one plant job of the shared solve service, in milliseconds: a column, still, desalter, purifier, storage tank or pollution solve; iterative kernels poll it. It does not end island solves: workLimit and stallMilliseconds do.")
                .defineInRange("deadlineMilliseconds", 45_000, 100, 60_000);
        SOLVER_WORK_LIMIT = builder
                .comment("The work one island solve may do before it is cut off and tried again over a shorter interval, in counted units: the same solve ends at the same place on every computer.",
                        "The default is about 45 seconds of a fast desktop processor. Applied on server start.")
                .defineInRange("workLimit", SolveWork.DEFAULT_JOB_WORK_LIMIT, SolveWork.DEFAULT_JOB_WORK_LIMIT / 10, SolveWork.DEFAULT_JOB_WORK_LIMIT * 10);
        SOLVER_STALL_MILLISECONDS = builder
                .comment("Stall guard of one island solve, in real milliseconds, against a worker that no longer counts its work: a solve that has not ended by then is given up. An island solve is ended by workLimit; raise this only where a slow computer reaches it first. Applied on server start.")
                .defineInRange("stallMilliseconds", (int) (com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Settings.DEFAULT_JOB_LIMIT_NANOS / 1_000_000L), 1_000, 600_000);
        SOLVER_GRACEFUL_SHUTDOWN_MILLISECONDS = builder
                .comment("Server-stop grace period before interrupting solver workers, in milliseconds.")
                .defineInRange("gracefulShutdownMilliseconds", 1_000, 0, 10_000);
        SOLVER_FORCED_SHUTDOWN_MILLISECONDS = builder
                .comment("Bounded wait after solver-worker interruption, in milliseconds.")
                .defineInRange("forcedShutdownMilliseconds", 1_000, 0, 10_000);
        builder.pop();
        builder.push("fluid");
        var solidDefaults=com.wormzjl.icheme.science.fluid.transport.SlurryTransport.Settings.defaults();
        SOLID_IMMOBILE_VISCOSITY=builder.comment("Liquid phases above this dynamic viscosity (Pa.s) cannot be transported. Applied at server start.").defineInRange("solidViscosityPascalSeconds",solidDefaults.immobileViscosity(),1e-6,1e12);
        SOLID_TRACE_FRACTION=builder.comment("Ignore smaller particle volume fractions for blockage only; all mass and size records remain conserved. 0 disables masking.").defineInRange("solidTraceVolumeFraction",solidDefaults.traceVolumeFraction(),0,0.01);
        SOLID_SUSPENSION_MULTIPLIER=builder.comment("Gameplay multiplier applied to particle settling speed for minimum liquid transport velocity.").defineInRange("solidSuspensionMultiplier",solidDefaults.suspensionMultiplier(),.01,10000.0);
        FILTER_CAPACITY=builder.comment("Retained solid volume capacity of an in-line filter (m3). Existing captured material is preserved when this changes.").defineInRange("filterSolidCapacityCubicMetres",solidDefaults.filterCapacity(),1e-9,1000.0);
        FILTER_RESISTANCE=builder.comment("Clean in-line filter resistance at 1 mPa.s, in Pa.s/m3.").defineInRange("filterCleanResistance",solidDefaults.filterResistance(),1.0,1e15);
        FLUID_TIME_SCALE=builder.comment("Process seconds per play second: simulated process time runs this many times faster than online time (one tick is timeScale / 20 s of process).",
                        "The engine's schedule stays in play time: the cadence, the wall budget and every setting below stated in seconds are play seconds unless they say otherwise.",
                        "Flows and rates on screen stay per process hour; a 1000 m3 tank on a 100 m3/h line fills in 10 h of process time, 2.5 h of play at 4. 72 makes a Minecraft day 24 h of process time.",
                        "A change keeps every world's contents, ledger and online tick and rebuilds the islands' solved state once. Captured on server start.")
                .defineInRange("timeScale",com.wormzjl.icheme.science.fluid.SimulationTime.DEFAULT_FACTOR,com.wormzjl.icheme.science.fluid.SimulationTime.MINIMUM_FACTOR,com.wormzjl.icheme.science.fluid.SimulationTime.MAXIMUM_FACTOR);
        FLUID_INITIAL_INTERVAL_SECONDS=builder.comment("Hydraulic cadence of an island, in play seconds: how often it is solved. New islands start on it and, with adaptiveCadence, a slow computer lengthens it up to 20 s and nothing shortens it below; a saved clock below it is raised when the world loads. The engine publishes each 5 s.").defineInRange("initialIntervalSeconds",5,1,20);
        FLUID_ADAPTIVE_CADENCE=builder.comment("Lengthen an island's cadence while its solves take most of the wall budget, and shorten it again, never below initialIntervalSeconds. Disable for reproducible fixed-cadence qualification; saved simulation debt is retained.").define("adaptiveCadence",true);
        FLUID_WALL_BUDGET_MILLISECONDS=builder.comment("How long a round of island solves waits, in real milliseconds: the islands solved by then commit, and a solve still running goes on to solver.workLimit and commits alone. The adaptive cadence reads 75% of it as its slow-solve threshold. Applied on server start.").defineInRange("wallBudgetMilliseconds",(int)(com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Settings.DEFAULT_HARD_BUDGET_NANOS/1_000_000L),100,60000);
        FLUID_MAXIMUM_VELOCITY=builder.comment("Maximum bulk pipe velocity in m/s, also limited by the current fluid's acoustic bound. Caps mass transfer inside the coupled equations; does not set temperature. Captured on server start.").defineInRange("maximumVelocityMetresPerSecond",100.0,.01,100000.0);
        FLUID_INITIAL_VOLUME=builder.comment("Volume of newly placed reservoirs in cubic metres. Applied on server start.").defineInRange("reservoirVolumeCubicMetres",1.0,.001,1000.0);
        FLUID_TRACE_CUTOFF=builder
                .comment("Trace cutoff as a mole fraction for the hydraulic network's Newton unknowns, not a feed filter.",
                        "A component whose seed mole fraction is below this in one hydrocarbon phase and at or above it",
                        "in the other keeps a single unknown - its component total, in the phase it is actually in - and",
                        "loses its equilibrium row; the omitted phase is held at exactly zero, so every component total,",
                        "transport split and conservation audit stays exact. The converged fugacity coefficients put a",
                        "component back into both phases as soon as its equilibrium fraction reaches ten times this value.",
                        "0 is the exact off switch: the identical numerical path, not a very small cutoff.",
                        "Applied on server start.")
                .defineInRange("fluidTraceCutoffMoleFraction",FluidThermodynamics.DEFAULT_TRACE_CUTOFF_MOLE_FRACTION,
                        0,FluidThermodynamics.MAX_TRACE_CUTOFF_MOLE_FRACTION);
        FLUID_DEBUG_CHAT=builder.comment("Report held fluid intervals in chat, at most once per second; full details remain in the server log.").define("debugChat",false);
        FLUID_REST_DETECTION=builder.comment("Certify islands whose interval map is stationary and advance them without solving, by replaying the last solved interval",
                "(the identity when nothing moved). Off disables certificates; islands solve every interval. Captured on server start.")
                .define("restDetection",true);
        FLUID_CERTIFICATE_TOLERANCE=builder.comment("Largest change between two consecutive intervals that still counts as stationary: per node and component,",
                "relative to that inventory, and per node energy, relative to its thermal scale. Also the share of its inventory a pipe may move",
                "per interval and still count as quiet (its flow change then limits no certificate). A steady drift of temperature, pressure or",
                "flow is not refused here: it shortens the horizon through the state and flow budgets. 0 admits only intervals that repeat exactly. Captured on server start.")
                .defineInRange("certificateStationaryTolerance",1e-7,0,1e-6);
        FLUID_CERTIFICATE_BUDGET=builder.comment("Largest relative inventory change a certificate may extrapolate before one interval is solved again. Captured on server start.")
                .defineInRange("certificateInventoryBudget",1e-6,1e-12,1e-3);
        FLUID_CERTIFICATE_STATE_BUDGET=builder.comment("Largest relative temperature or pressure change of a vessel or junction a certificate may hold stale before one interval",
                "is solved again: 1e-4 is 2.5 kPa at 250 bar, 10 Pa at 1 atm, 0.03 K at 300 K. Captured on server start.")
                .defineInRange("certificateStateBudget",1e-4,1e-12,1e-3);
        FLUID_CERTIFICATE_FLOW_BUDGET=builder.comment("Largest relative change of a pipe's flow (over pipes that move more than the stationary tolerance of the inventory",
                "they draw on) a certificate may hold fixed before one interval is solved again. Captured on server start.")
                .defineInRange("certificateFlowBudget",1e-4,1e-12,1e-3);
        FLUID_CERTIFICATE_MAXIMUM_INTERVALS=builder.comment("Most intervals one certificate of an island on which something moves may replay; 17280 is 24 h of play at a 5 s cadence. Captured on server start.")
                .defineInRange("certificateMaximumIntervals",17_280,1,1_000_000);
        FLUID_REST_CONFIRM_INTERVALS=builder.comment("Consecutive stationary solved intervals before an island certifies, and again after a property hold. Captured on server start.")
                .defineInRange("restConfirmIntervals",2,1,10);
        FLUID_REST_RECHECK_SECONDS=builder.comment("Solve a certified island on which nothing moves (the identity map) again after this many play seconds; 0 means never. Captured on server start.")
                .defineInRange("restRecheckSeconds",0,0,86_400);
        builder.pop();
        builder.push("columnV3");
        COLUMN_V3_LIQUID_SUPPLY_SCREEN_RATIO = builder
                .comment("Request-only liquid-supply screen: reject a specification whose authored side draws withdraw",
                        "at least this fraction of the liquid that reflux, feed and authored pumparound condensation",
                        "can deliver to their trays. No flash and no thermodynamics; a rejected request fails in",
                        "microseconds with INFEASIBLE_SPECIFICATION instead of seconds of Newton work.",
                        "0.30 is calibrated, not proved: over 474 independently generated solvable requests the worst",
                        "reached 0.2176, and 0.30 typed 16 of 405 and 11 of 252 never-solved requests with no false",
                        "positive. Do not lower it below 0.2176 without re-measuring. A ratio at or above 1 is",
                        "physically necessary and is always rejected, whatever this value is.",
                        "0 disables the calibrated tier and leaves only that necessary rejection, which is what a",
                        "research probe on the draw-wall specifications wants.",
                        "Captured at admission; config reloads do not change in-flight solves.")
                .defineInRange("columnV3LiquidSupplyScreenRatio",
                        V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, 0.0, 1.0);
        builder.pop();
        builder.push("equipment");
        EQUIPMENT_PRIMARY_COLOUR = builder
                .comment("Primary colour of new equipment designs as #RRGGBB: shell, heads, cladding and unit casings.",
                        "Built-in (#A1A1A0, RAL 9006 white aluminium): pumps, compressors, motors and gearboxes start in blue,",
                        "generators in green, tanks and spheres in white, everything else in white aluminium.",
                        "Any other colour here is every design's. The constructor's Paint page changes it per design.")
                .define("primaryColour", Paint.hex(Paint.CONSTRUCTION_DEFAULT.body()), Paint::isHex);
        EQUIPMENT_SECONDARY_COLOUR = builder
                .comment("Secondary colour of new equipment designs as #RRGGBB: skirts, saddles and steelwork.",
                        "Built-in: light steel grey (" + Paint.hex(Paint.CONSTRUCTION_DEFAULT.structure()) + ").")
                .define("secondaryColour", Paint.hex(Paint.CONSTRUCTION_DEFAULT.structure()), Paint::isHex);
        EQUIPMENT_SHEEN = builder
                .comment("Metallic sheen of round equipment bodies, 0 to 0.4: a fixed highlight baked over their shade (0: none).",
                        "It is a vertex colour, so it costs nothing per frame and shows under Sodium and Iris shader packs too.",
                        "A round body seen from the north or south shows a bright band, from the east or west bright rims.",
                        "Read when the models are baked: restart the client or reload resources (F3+T) after a change.")
                .defineInRange("metallicSheen", 0.2, 0.0, 0.4);
        builder.pop();
        // Electricity (batch 2026-11-03-rotating-machinery W5, reading A66).
        builder.push("energy");
        ENERGY_JOULES_PER_FE = builder.comment("Joules per forge energy unit (FE) at play time. Motors, fans and generators convert their watts at this rate; stores keep joules, so a change keeps the energy they hold. Default 2.5, Mekanism's joule.",
                        "At a fluid.timeScale above 1 an FE carries joulesPerFE x timeScale of process energy, so a machine draws the same FE per tick at any factor (a 1 MW motor 20000 FE/t at the defaults).")
                .defineInRange("joulesPerFE", 2.5, 0.01, 1e6);
        ENERGY_MACHINES_NEED_POWER = builder.comment("Whether motors, air cooler fans and cooling tower fans need FE at their terminal box. False: nothing is drawn, nothing stops for want of power, and the ports still accept FE (a pack without energy mods).")
                .define("machinesNeedPower", true);
        // Solid fuel without a fuel record (batch 2026-11-09-batch-distiller, owner B1 B).
        ENERGY_JOULES_PER_BURN_TICK = builder.comment("Joules of heat per burn tick for a firebox item without a fuel record (materials/fuels): its furnace burn time times this. Default 1.45e6, the coal anchor: a coal item of 92.6 kg at 25 MJ/kg over its 1600 ticks. Items with a record burn at their mass times their heating value.",
                        "An item's heat is conserved: it burns over process time, so a still takes fluid.timeScale times the items per play minute.")
                .defineInRange("joulesPerBurnTick", com.wormzjl.icheme.science.plant.still.BatchStill.JOULES_PER_BURN_TICK, 1.0, 1e12);
        builder.pop();
        // The Create coupling (batch 2026-11-03-rotating-machinery W6b, decision D7): read only with Create installed.
        builder.push("create");
        CREATE_STRESS_PER_FE = builder.comment("Create stress units that one FE per tick trades for: a stress unit is worth 20 x joulesPerFE / stressPerFE watts (1.465 W at the defaults). Default 34.13, the rate of Create Crafts & Additions and Create: New Age. A pack that changes their rate sets this to match, so no round trip FE -> shaft -> Create -> FE gains energy.")
                .defineInRange("stressPerFE", 34.13, 0.01, 1e6);
        builder.pop();
        // Pump wear (batch 2026-11-03-rotating-machinery W10b, owner decision D34).
        builder.push("machines");
        builder.push("wear");
        WEAR_ENABLED = builder.comment("Whether machines wear and fail at 0 % health until a repair kit restores them: a pump from cavitation, low flow and running dry, a dry screw from liquid, a centrifugal compressor from wet gas, a steam turbine from a wet exhaust. False: nothing wears and no machine stands failed.")
                .define("enabled", true);
        // In process time (batch 2026-11-11-minecraft-time-delta, owner T3): new keys, so a stored online life does not carry over as a shorter one.
        WEAR_CAVITATION_HOURS = builder.comment("A pump's life in process hours at the worst cavitation (its NPSH available about twice its NPSH3). Longer elsewhere: 20.4 h at NPSH3, 75.6 h at 3.5 times it, none from 4 times it up.",
                        "Low flow, wet gas and a wet exhaust spend the same life: each lasts this long at its full intensity.",
                        "Process time runs fluid.timeScale times faster than play: the default 8 h is 2 h of play at the default factor 4.")
                .defineInRange("cavitationProcessHours", com.wormzjl.icheme.science.machine.Wear.CAVITATION_PROCESS_HOURS, 0.001, 1e6);
        WEAR_DRY_MINUTES = builder.comment("A pump's life in process minutes running dry: its driver on while it is gas- or vapour-locked or its suction holds no liquid.",
                        "A dry screw taking liquid spends the same life. The default 40 min is 10 min of play at the default factor 4.")
                .defineInRange("dryProcessMinutes", com.wormzjl.icheme.science.machine.Wear.DRY_PROCESS_MINUTES, 0.01, 1e6);
        builder.pop();
        builder.pop();
        // The walls of constructed equipment (batch 2026-11-16-fouling-corrosion, WP2; plan section 17).
        builder.push("corrosion");
        CORROSION_ENABLED = builder.comment("Whether the walls of constructed equipment corrode and a wall that is through fails: a vessel stands open, a heat side's passage closes, a machine fails. False: no wall corrodes and none fails from it.")
                .define("enabled", true);
        CORROSION_YEAR_HOURS = builder.comment("Process hours in one corrosion year: a wall losing 1 mm/y loses 1 mm in this many process hours. The default 500 h is 125 h of play at the default fluid.timeScale 4.")
                .defineInRange("yearProcessHours", com.wormzjl.icheme.runtime.fluid.Integrity.Settings.DEFAULT.yearProcessHours(), 0.01, 1e6);
        CORROSION_EXTERNAL = builder.comment("Whether corrosive air around a structure adds to its walls' corrosion (needs pollution.enabled).")
                .define("external", true);
        builder.pop();
        // A reactor's catalyst (batch 2026-12-11-catalyst-trickle-bed, W3.4; plan T6).
        builder.push("catalyst");
        CATALYST_YEAR_HOURS = builder.comment("Process hours in one catalyst year, the pace of a reactor's catalyst: metals and coke laid, coke hardening, sintering, sulfiding and a burn all run a real year in this many process hours on stream.",
                        "The default 500 h is 125 h of play at the default fluid.timeScale 4, as in corrosion and fouling. A diesel catalyst then lasts 2 to 4 catalyst years, a residue catalyst about one. A larger number makes catalysts last longer.")
                .defineInRange("yearProcessHours", com.wormzjl.icheme.runtime.fluid.ReactorOperation.YEAR_PROCESS_HOURS, 0.01, 1e6);
        builder.pop();
        builder.push("erosion");
        EROSION_ENABLED = builder.comment("Whether particles in a stream erode heat-side walls, control valve trims and pumps, and whether cavitation and flashing wear control valve trims.")
                .define("enabled", true);
        builder.pop();
        builder.push("fouling");
        FOULING_ENABLED = builder.comment("Whether heat sides foul while they flow, towards the deposit their fluid sets.")
                .define("enabled", true);
        FOULING_TIME_HOURS = builder.comment("Process hours of the deposit's time constant: a clean side reaches 63 % of its asymptotic deposit in this many process hours of flow. The default 500 h is 125 h of play at the default fluid.timeScale 4.")
                .defineInRange("asymptoteProcessHours", com.wormzjl.icheme.runtime.fluid.Integrity.Settings.DEFAULT.asymptoteProcessHours(), 0.01, 1e6);
        builder.pop();
        // Pollution (batch 2026-11-15-pollution-system, WP3): the field of released gases and particulate, per dimension.
        builder.push("pollution");
        POLLUTION_ENABLED = builder.comment("Whether released gases and particulate spread, decay and act on the world. False: the saved field is kept as it is, nothing moves, and every reading is 0. Captured on server start.")
                .define("enabled", true);
        POLLUTION_HALF_LIFE_OPEN_MINUTES = builder.comment("Half-life of pollution in a cube at or above the surface, in process minutes (5 min is 75 s of play at the default fluid.timeScale 4). Rain shortens it 4 times for corrosive gas and particulate. Captured on server start.")
                .defineInRange("halfLifeOpenMinutes", 5.0, 0.1, 1000.0);
        POLLUTION_HALF_LIFE_ENCLOSED_MINUTES = builder.comment("Half-life of pollution in an enclosed cube (indoors, underground), in process minutes. Captured on server start.")
                .defineInRange("halfLifeEnclosedMinutes", 60.0, 0.1, 10000.0);
        POLLUTION_CUTOFF = builder.comment("The smallest index a cube keeps (1 is the reference: the IDLH of a toxic or corrosive gas, the LFL of a combustible one). Below it a channel is dropped, so a release reaches at most its total index over this many cubes. Captured on server start.")
                .defineInRange("cutoff", 1e-3, 1e-6, 0.05);
        POLLUTION_MAX_ACTIVE_CUBES = builder.comment("The most 16 m cubes a dimension's field holds; above it the faintest are dropped first. Captured on server start.")
                .defineInRange("maxActiveCubes", 8192, 64, 262_144);
        POLLUTION_RISE_SHARE = builder.comment("Share of a cube's pollution carried to the cube above every 20 process seconds, on top of the spread to its six faces: polluted air tends to rise. 0 spreads it the same way in every direction. Captured on server start.")
                .defineInRange("riseShare", 0.12, 0.0, 0.5);
        // WP5: what the field does to living things.
        POLLUTION_EFFECTS = builder.comment("Whether pollution gives status effects and damage to players and mobs. Captured on server start.")
                .define("effects", true);
        // WP6a: a flammable cube (combustible index at least 1, the LFL) explodes at a flame, with a chain into flammable neighbours.
        POLLUTION_EXPLOSIONS = builder.comment("Whether a cube whose combustible gas reaches its lower flammability limit explodes at an ignition source (fire, a torch, a lit furnace, a burning mob, an explosion, a flare, a firing burner or engine), and its flammable neighbours after it. False: flammable cubes never ignite. Captured on server start.")
                .define("explosions", true);
        POLLUTION_BLOCK_DAMAGE = builder.comment("Whether those explosions break blocks (pipes and one-block devices among them, which then release what they held). Constructed equipment is never broken (see equipmentBreach). Captured on server start.")
                .define("blockDamage", true);
        // WP6b: a blast breaches constructed equipment instead of destroying it.
        POLLUTION_EQUIPMENT_BREACH = builder.comment("Whether an explosion (any: TNT, a creeper, a burning cloud) of strength 2 or more at constructed equipment breaches it: a closed vessel then stands open to the air, venting its gas and spilling what overflows, and a pump, compressor or turbine fails, until a player repairs it with a repair kit. Its blocks stay. False: constructed equipment ignores blasts. Read at each explosion.")
                .define("equipmentBreach", true);
        POLLUTION_EXPLOSION_POWER_CAP = builder.comment("The highest explosion power of a burning cube (TNT is 4; an open cube at its flammability limit is about 4, a 200 m3 room about 1.4). Captured on server start.")
                .defineInRange("explosionPowerCap", 8.0, 1.0, 32.0);
        // WP9: the pollution overlay on the FTB Chunks map (a client with FTB Chunks asks while its map is open).
        POLLUTION_MAP_OVERLAY = builder.comment("Who sees pollution on the FTB Chunks map (one square per polluted chunk): METER, only a player who carries a pollution meter anywhere in the inventory; ALL, every player; OFF, no one. Read at each answer.")
                .defineInList("mapOverlay", "METER", java.util.Arrays.asList("METER", "ALL", "OFF"));
        // Batch 2026-11-18-ground-pollution, G4: what polluted ground does; G4b: the blocks it changes.
        POLLUTION_GROUND_GROWTH = builder.comment("Whether polluted ground stops growth: where a chunk's ground index is at least 0.3, crops, saplings and bonemeal do not grow. Read at each event.")
                .define("groundGrowth", true);
        POLLUTION_GROUND_WATER = builder.comment("Whether water over polluted ground harms what swims in it: its toxic and corrosive ground indices act as the air's do (effects and damage). Read at each world pass.")
                .define("groundWater", true);
        POLLUTION_GROUND_BLOCKS = builder.comment("Whether polluted ground changes blocks: where a chunk's ground index is at least 0.3, random picks remove vegetation (tag icheme:pollution_kills, no drops) and turn soil (tag icheme:pollution_spoils) into polluted soil, which turns back to dirt below 0.1. Read at each world pass.")
                .define("groundBlocks", true);
        builder.pop();
        CONFIG_SPEC = builder.build();
    }

    public IChemE(IEventBus modEventBus, ModContainer modContainer) {
        ModBlocks.register(modEventBus);
        ModItems.register(modEventBus);
        // The placeholder crude oil (batch 2026-11-15-fluid-interfaces, W3): its own fluid, block and bucket registers.
        com.wormzjl.icheme.registry.ModFluids.register(modEventBus);
        com.wormzjl.icheme.registry.ModCreativeTabs.register(modEventBus);
        // The Create coupling (W6b, D40): its only entry point, guarded; no class outside compat/create names a Create type.
        if (net.neoforged.fml.ModList.get().isLoaded("create")) com.wormzjl.icheme.compat.create.CreateCompat.register(modEventBus);
        ModBlockEntities.register(modEventBus);
        ModMenus.register(modEventBus);
        com.wormzjl.icheme.runtime.tutorial.TutorialTriggers.register(modEventBus);
        modEventBus.addListener(com.wormzjl.icheme.network.TutorialNetwork::register);
        modEventBus.addListener(ProcessSimulatorNetwork::register);
        modEventBus.addListener(com.wormzjl.icheme.network.FluidNetwork::register);
        modEventBus.addListener(com.wormzjl.icheme.network.EquipmentNetwork::register);
        modEventBus.addListener(com.wormzjl.icheme.network.AssemblyNetwork::register);
        modEventBus.addListener(com.wormzjl.icheme.network.MachineNetwork::register);
        modEventBus.addListener(com.wormzjl.icheme.network.ControlNetwork::register);
        modEventBus.addListener(com.wormzjl.icheme.network.LineNetwork::register);
        modEventBus.addListener(com.wormzjl.icheme.network.PollutionMapNetwork::register);
        modEventBus.addListener(com.wormzjl.icheme.network.CatalystShopNetwork::register);
        modEventBus.addListener(IChemE::registerCapabilities);
        modContainer.registerConfig(ModConfig.Type.COMMON, CONFIG_SPEC, "icheme-common.toml");
        // The client's own settings (the process screens' panel theme); a dedicated server never loads them.
        modContainer.registerConfig(ModConfig.Type.CLIENT, com.wormzjl.icheme.client.ClientConfig.SPEC, "icheme-client.toml");
        // A dedicated server never draws equipment: its geometries keep no facets once laid out.
        if (FMLEnvironment.dist.isDedicatedServer()) com.wormzjl.icheme.science.equipment.ShapeRasterizer.serverOnly();

        // ProcessSolveServices is thread-confined to the logical server. Pin every lifecycle edge to the GAME bus.
        IEventBus gameEventBus = NeoForge.EVENT_BUS;
        gameEventBus.addListener(com.wormzjl.icheme.material.MaterialReloadListener::register);
        // After the materials: the conversion rules resolve their compounds on the catalog that reload publishes.
        gameEventBus.addListener(com.wormzjl.icheme.material.ConversionReloadListener::register);
        // The rules reach the client's JEI page at login and after each reload (batch 2026-11-15-fluid-interfaces, W5).
        gameEventBus.addListener(com.wormzjl.icheme.network.FluidNetwork::syncConversionRules);
        gameEventBus.addListener(IChemE::onServerStarting);
        com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.listen(com.wormzjl.icheme.runtime.assembly.AssemblyService::edited);
        gameEventBus.addListener(IChemE::onServerTickPost);
        gameEventBus.addListener(IChemE::onServerStopping);
        gameEventBus.addListener(IChemE::onServerStopped);
        gameEventBus.addListener(IChemE::onFluidChunkLoaded);
        gameEventBus.addListener(IChemE::onPlantChunkTicket);
        gameEventBus.addListener(IChemE::onPlayerLoggedIn);
        gameEventBus.addListener(IChemE::onPlayerLoggedOut);
        // The world type "IChemE column test": builds and starts the crude unit test plant in a fresh world of its preset.
        com.wormzjl.icheme.testworld.ColumnTestWorld.register(gameEventBus);
        // The world type "IChemE reaction test": builds the three hydroprocessing units in a fresh world of its preset and starts them in turn.
        com.wormzjl.icheme.testworld.ReactionTestWorld.register(gameEventBus);
        gameEventBus.addListener(com.wormzjl.icheme.network.TutorialNetwork::earned);
        gameEventBus.addListener(IChemE::onLevelTickPost);
        // An explosion inside a flammable cube ignites it at the next ignition pass (pollution WP6a); the handler only queues.
        gameEventBus.addListener(com.wormzjl.icheme.runtime.pollution.Ignition::detonated);
        // And breaches the constructed equipment it reaches (WP6b); the handler only collects, the pollution tick applies.
        gameEventBus.addListener(com.wormzjl.icheme.runtime.pollution.Breaches::detonated);
    }
    /**
     * An operator who joins while parts are held (fluid devices, shaft parts, cables, controllers) is told how many, once
     * (registry first, batch 2026-11-03-save-corruption, REGISTRY_FIRST_PLAN.md 4.5, W5c C5); {@code /icheme devices held}
     * lists them.
     */
    private static void onPlayerLoggedIn(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if(!(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)||!player.server.isSameThread())return;
        // A player who may report a hold makes the next unsolvable hold announce again (batch 2026-12-01-hold-report).
        if(com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.mayReport(player))com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.find(player.server).ifPresent(com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority::holdNoticeReset);
        if(!player.hasPermissions(2))return;
        com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.find(player.server).ifPresent(world->{
            int held=world.heldCount();
            if(held>0)player.sendSystemMessage(held==1?net.minecraft.network.chat.Component.translatable("message.icheme.device_held")
                    :net.minecraft.network.chat.Component.translatable("message.icheme.devices_held",held));
        });
    }
    /** The FE port of a structure's terminal box (W5): the shell block entity's energy capability, on its terminal cell only. */
    private static void registerCapabilities(net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,ModBlockEntities.DATA_CABLE.get(),(cable,side)->cable.energy());
        event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,ModBlockEntities.CREATIVE_POWER.get(),(source,side)->source);
        event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,ModBlockEntities.FLUID_DEVICE.get(),(pipe,side)->pipe.energy());
        event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK, ModBlockEntities.EQUIPMENT_SHELL.get(), (shell, side) -> shell.energy());
        // A solid fire's item ports (batch 2026-12-09-boiler-revision D7): the feeder inlet's face inserts fuel, the ash outlet's face gives ash; no other face.
        event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, ModBlockEntities.EQUIPMENT_SHELL.get(), (shell, side) -> shell.items(side));
        // A fluid converter's Forge tank on its port cell's port face (batch 2026-11-12-fluid-conversion, W3): passive, whole mB.
        event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK, ModBlockEntities.EQUIPMENT_SHELL.get(), (shell, side) -> shell.forgeTank(side));
        // A liquid hopper's Forge tank (batch 2026-11-15-fluid-interfaces, W4).
        event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK, ModBlockEntities.FLUID_DEVICE.get(), (device, side) -> device.hopperTank(side));
    }
    /**
     * The floating roofs that rise this tick lift what stands on them (a read of each tank's glide; nothing solves), and the
     * re-alignment checks a few registrations of the chunks that loaded (registry first; it never solves either).
     */
    private static void onLevelTickPost(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if(event.getLevel().isClientSide())return;
        com.wormzjl.icheme.world.level.block.FloatingRoofs.carry(event.getLevel());
        if(event.getLevel() instanceof net.minecraft.server.level.ServerLevel level)com.wormzjl.icheme.world.level.block.RegistryRealignment.serve(level);
    }
    /** A player who leaves watches no tank any more, and no pollution map. */
    private static void onPlayerLoggedOut(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player&&player.server.isSameThread()) {
            com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.find(player.server).ifPresent(world->world.forgetWatcher(player.getUUID()));
            com.wormzjl.icheme.runtime.pollution.PollutionMaps.forget(player);
        }
    }
    private static void onPlantChunkTicket(net.neoforged.neoforge.event.level.ChunkTicketLevelUpdatedEvent event) {
        int full=net.minecraft.server.level.ChunkLevel.byStatus(net.minecraft.server.level.FullChunkStatus.FULL);
        boolean nowFull=event.getNewTicketLevel()<=full;
        if(nowFull==(event.getOldTicketLevel()<=full))return;
        var level=event.getLevel();
        com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.find(level.getServer()).ifPresent(
                world->world.ruptureChunkTicket(level.dimension().location().toString(),event.getChunkPos(),nowFull));
    }

    private static void onFluidChunkLoaded(net.neoforged.neoforge.event.level.ChunkEvent.Load event) {
        if(event.getLevel() instanceof net.minecraft.server.level.ServerLevel level) {
            var server=level.getServer();var dimension=level.dimension();long chunk=event.getChunk().getPos().toLong();
            // Always queue: a load event may fire before the chunk is visible to getChunkNow, even on this thread.
            server.tell(new net.minecraft.server.TickTask(server.getTickCount(),()->{
                com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.loadedChunk(server,dimension,chunk);
                var loaded=server.getLevel(dimension);if(loaded!=null)com.wormzjl.icheme.runtime.assembly.AssemblyService.chunkLoaded(loaded,new net.minecraft.world.level.ChunkPos(chunk));
            }));
        }
    }

    /** Joules per FE (W5; default 2.5 before the config loads). */
    public static double joulesPerFE() {
        return CONFIG_SPEC.isLoaded() ? ENERGY_JOULES_PER_FE.get() : 2.5;
    }

    /** Joules per burn tick of a firebox item without a fuel record (batch 2026-11-09-batch-distiller; default before the config loads). */
    public static double joulesPerBurnTick() {
        return CONFIG_SPEC.isLoaded() ? ENERGY_JOULES_PER_BURN_TICK.get() : com.wormzjl.icheme.science.plant.still.BatchStill.JOULES_PER_BURN_TICK;
    }

    /** The pumps' wear settings (W10b; the defaults before the config loads). */
    public static com.wormzjl.icheme.science.machine.Wear.Settings wearSettings() {
        if (!CONFIG_SPEC.isLoaded()) return com.wormzjl.icheme.science.machine.Wear.Settings.DEFAULT;
        return new com.wormzjl.icheme.science.machine.Wear.Settings(WEAR_ENABLED.get(), WEAR_CAVITATION_HOURS.get(), WEAR_DRY_MINUTES.get());
    }

    /** The walls' settings (batch 2026-11-16-fouling-corrosion, WP2; the defaults before the config loads). */
    public static com.wormzjl.icheme.runtime.fluid.Integrity.Settings integritySettings() {
        if (!CONFIG_SPEC.isLoaded()) return com.wormzjl.icheme.runtime.fluid.Integrity.Settings.DEFAULT;
        return new com.wormzjl.icheme.runtime.fluid.Integrity.Settings(CORROSION_ENABLED.get(), CORROSION_YEAR_HOURS.get(), CORROSION_EXTERNAL.get(),
                EROSION_ENABLED.get(), FOULING_ENABLED.get(), FOULING_TIME_HOURS.get());
    }

    /** Process hours in one catalyst year (W3.4; {@code ReactorOperation.YEAR_PROCESS_HOURS} before the config loads). */
    public static double catalystYearHours() {
        return CONFIG_SPEC.isLoaded() ? CATALYST_YEAR_HOURS.get() : com.wormzjl.icheme.runtime.fluid.ReactorOperation.YEAR_PROCESS_HOURS;
    }

    /** Whether pollution runs (batch 2026-11-15-pollution-system, WP3; true before the config loads). */
    public static boolean pollutionEnabled() {
        return !CONFIG_SPEC.isLoaded() || POLLUTION_ENABLED.get();
    }

    /** Whether pollution gives status effects and damage (WP5; true before the config loads). */
    public static boolean pollutionEffects() {
        return !CONFIG_SPEC.isLoaded() || POLLUTION_EFFECTS.get();
    }

    /** Whether flammable cubes ignite and explode (WP6a; true before the config loads). */
    public static boolean pollutionExplosions() {
        return !CONFIG_SPEC.isLoaded() || POLLUTION_EXPLOSIONS.get();
    }

    /** Whether those explosions break blocks (WP6a; true before the config loads). */
    public static boolean pollutionBlockDamage() {
        return !CONFIG_SPEC.isLoaded() || POLLUTION_BLOCK_DAMAGE.get();
    }

    /** Whether a blast breaches constructed equipment (WP6b; true before the config loads). */
    public static boolean pollutionEquipmentBreach() {
        return !CONFIG_SPEC.isLoaded() || POLLUTION_EQUIPMENT_BREACH.get();
    }

    /** The highest power of a burning cube's explosion (WP6a; 8 before the config loads). */
    public static double pollutionExplosionPowerCap() {
        return CONFIG_SPEC.isLoaded() ? POLLUTION_EXPLOSION_POWER_CAP.get() : 8.0;
    }

    /** Who sees pollution on the FTB Chunks map: METER, ALL or OFF (WP9; METER before the config loads). */
    public static String pollutionMapOverlay() {
        return CONFIG_SPEC.isLoaded() ? POLLUTION_MAP_OVERLAY.get() : "METER";
    }

    /** Whether polluted ground stops growth (batch 2026-11-18-ground-pollution, G4; true before the config loads). */
    public static boolean pollutionGroundGrowth() {
        return !CONFIG_SPEC.isLoaded() || POLLUTION_GROUND_GROWTH.get();
    }

    /** Whether polluted ground changes blocks (G4b; true before the config loads). */
    public static boolean pollutionGroundBlocks() {
        return !CONFIG_SPEC.isLoaded() || POLLUTION_GROUND_BLOCKS.get();
    }

    /** Whether water over polluted ground harms swimmers (G4; true before the config loads). */
    public static boolean pollutionGroundWater() {
        return !CONFIG_SPEC.isLoaded() || POLLUTION_GROUND_WATER.get();
    }

    /** The pollution field's settings: the defaults with the config's half-lives (process minutes), cutoff and cube cap; the defaults before the config loads. */
    public static com.wormzjl.icheme.science.pollution.PollutionSettings pollutionSettings() {
        var d = com.wormzjl.icheme.science.pollution.PollutionSettings.DEFAULT;
        if (!CONFIG_SPEC.isLoaded()) return d;
        return new com.wormzjl.icheme.science.pollution.PollutionSettings(d.faceShare(), d.nominalSeconds(), 60.0 * POLLUTION_HALF_LIFE_OPEN_MINUTES.get(),
                60.0 * POLLUTION_HALF_LIFE_ENCLOSED_MINUTES.get(), d.washout(), d.settlingShare(), POLLUTION_CUTOFF.get(), POLLUTION_MAX_ACTIVE_CUBES.get(), d.closedAirShare(),
                POLLUTION_RISE_SHARE.get());
    }

    /** Create stress units per FE per tick (W6b; default 34.13 before the config loads). */
    public static double stressPerFE() {
        return CONFIG_SPEC.isLoaded() ? CREATE_STRESS_PER_FE.get() : com.wormzjl.icheme.science.machine.CreateCoupling.STRESS_PER_FE;
    }

    /** Whether machines need FE (W5; default true before the config loads). */
    public static boolean machinesNeedPower() {
        return !CONFIG_SPEC.isLoaded() || ENERGY_MACHINES_NEED_POWER.get();
    }

    /** The equipment's metallic sheen, 0 to 0.4 (0: none; default 0.2). */
    public static float equipmentSheen() {
        return EQUIPMENT_SHEEN.get().floatValue();
    }

    /**
     * The paint of a new design of {@code kind}: the config's primary and secondary colours, its family's own body colour
     * ({@link Paint#construction}) while the primary is the built-in one.
     */
    public static Paint defaultPaint(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind kind) {
        int primary = Paint.parseHex(EQUIPMENT_PRIMARY_COLOUR.get());
        return new Paint(primary == Paint.CONSTRUCTION_DEFAULT.body() ? Paint.construction(kind).body() : primary, Paint.parseHex(EQUIPMENT_SECONDARY_COLOUR.get()));
    }

    public static boolean calculationLoggingEnabled() {
        return CALCULATION_LOGGING.getAsBoolean();
    }
    /** {@code time} is {@code fluid.timeScale}: process seconds per play second (batch 2026-11-11-minecraft-time-delta); {@code jobLimitNanos} is {@code solver.stallMilliseconds} and {@code jobWorkLimit} {@code solver.workLimit}, an island job's stall guard and work limit. */
    public record FluidOptions(int initialCadenceTicks,long wallBudgetNanos,double volume,boolean debugChat,boolean adaptiveCadence,double maximumVelocity,double traceCutoffMoleFraction,com.wormzjl.icheme.science.fluid.transport.SlurryTransport.Settings solids,com.wormzjl.icheme.runtime.fluid.CertificatePolicy certificates,com.wormzjl.icheme.science.fluid.SimulationTime time,long jobLimitNanos,long jobWorkLimit) {
        public FluidOptions {java.util.Objects.requireNonNull(solids);java.util.Objects.requireNonNull(certificates);java.util.Objects.requireNonNull(time);}
    }
    public static FluidOptions fluidOptions() {
        return new FluidOptions(20*FLUID_INITIAL_INTERVAL_SECONDS.getAsInt(),1_000_000L*FLUID_WALL_BUDGET_MILLISECONDS.getAsInt(),FLUID_INITIAL_VOLUME.get(),FLUID_DEBUG_CHAT.getAsBoolean(),FLUID_ADAPTIVE_CADENCE.getAsBoolean(),FLUID_MAXIMUM_VELOCITY.get(),FLUID_TRACE_CUTOFF.get(),new com.wormzjl.icheme.science.fluid.transport.SlurryTransport.Settings(SOLID_IMMOBILE_VISCOSITY.get(),SOLID_TRACE_FRACTION.get(),SOLID_SUSPENSION_MULTIPLIER.get(),FILTER_CAPACITY.get(),FILTER_RESISTANCE.get()),
                new com.wormzjl.icheme.runtime.fluid.CertificatePolicy(FLUID_REST_DETECTION.getAsBoolean(),FLUID_CERTIFICATE_TOLERANCE.get(),FLUID_CERTIFICATE_BUDGET.get(),FLUID_CERTIFICATE_MAXIMUM_INTERVALS.getAsInt(),FLUID_REST_CONFIRM_INTERVALS.getAsInt(),FLUID_REST_RECHECK_SECONDS.getAsInt(),FLUID_CERTIFICATE_STATE_BUDGET.get(),FLUID_CERTIFICATE_FLOW_BUDGET.get()),
                com.wormzjl.icheme.science.fluid.SimulationTime.of(FLUID_TIME_SCALE.getAsInt()),1_000_000L*SOLVER_STALL_MILLISECONDS.getAsInt(),SOLVER_WORK_LIMIT.getAsLong());
    }

    /** Read on the server thread when admitting a V3 request, never from its worker. */
    public static double columnV3LiquidSupplyScreenRatio() {
        return COLUMN_V3_LIQUID_SUPPLY_SCREEN_RATIO.get();
    }

    private static void onServerStarting(ServerStartingEvent event) {
        MinecraftServer server = event.getServer();
        try {
            // Parse the bundled model before admitting work, as the default config did: the simulator's column starts from it (ColumnSolve.ColdStart.LEARNED).
            V3NeuralRegistry.bundled();
            ProcessSolveServices.ServerStarted started =
                    ProcessSolveServices.startServer(server, solveServiceConfig());
            com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.start(server);
            if (calculationLoggingEnabled()) {
                LOGGER.info(
                        "process_solver lifecycle=STARTED epoch={} workers={} ready_capacity={} "
                                + "deadline_ms={} graceful_shutdown_ms={} forced_shutdown_ms={}",
                        started.serverEpoch(),
                        started.workerCount(),
                        started.readyCapacity(),
                        started.solveDeadlineMilliseconds(),
                        started.gracefulShutdownMilliseconds(),
                        started.forcedShutdownMilliseconds());
            }
        } catch (RuntimeException exception) {
            LOGGER.error("process_solver lifecycle=START_FAILED", exception);
            throw exception;
        }
        // Pollution never refuses a world (owner, 2026-11-15): its own guard, after the fluid authority, never rethrown.
        try {
            com.wormzjl.icheme.runtime.pollution.PollutionService.start(server);
        } catch (RuntimeException exception) {
            LOGGER.error("pollution status=START_FAILED detail={}", String.valueOf(exception));
        }
    }

    private static void onServerTickPost(ServerTickEvent.Post event) {
        com.wormzjl.icheme.runtime.fluid.FluidRuntimeDiagnostics.Meter.enter(event.getServer());
        try {
            ProcessSolveCoordinator.drainCompletedCalculations(event.getServer());
            com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.tick(event.getServer());
            com.wormzjl.icheme.world.level.block.LinePieces.flush(event.getServer());
            com.wormzjl.icheme.runtime.power.PowerNetwork.of(event.getServer()).tick();
            com.wormzjl.icheme.runtime.assembly.AssemblyService.tick(event.getServer());
        } catch (RuntimeException exception) {
            LOGGER.error("process_solver lifecycle=DRAIN_FAILED", exception);
            throw exception;
        } finally {
            com.wormzjl.icheme.runtime.fluid.FluidRuntimeDiagnostics.Meter.exit(event.getServer());
        }
        // The pollution pass deadline: its own guard, outside the one above, so nothing of it reaches the rethrow.
        try {
            com.wormzjl.icheme.runtime.pollution.PollutionService.tick(event.getServer());
        } catch (RuntimeException exception) {
            LOGGER.error("pollution status=TICK_FAILED detail={}", String.valueOf(exception));
        }
    }

    private static void onServerStopping(ServerStoppingEvent event) {
        // Before the pool stops: a pollution pass it abandons then gives its releases back without counting a failure.
        try {
            com.wormzjl.icheme.runtime.pollution.PollutionService.stop(event.getServer());
        } catch (RuntimeException exception) {
            LOGGER.error("pollution status=STOP_FAILED detail={}", String.valueOf(exception));
        }
        try {
            com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.stop(event.getServer());
            ProcessSolveCoordinator.stopCalculations(event.getServer());
        } catch (RuntimeException exception) {
            LOGGER.error("process_solver lifecycle=STOP_FAILED", exception);
            throw exception;
        }
    }


    private static void onServerStopped(ServerStoppedEvent event) {
        try {
            com.wormzjl.icheme.runtime.pollution.PollutionService.forget(event.getServer());
        } catch (RuntimeException exception) {
            LOGGER.error("pollution status=FORGET_FAILED detail={}", String.valueOf(exception));
        }
        try {
            // ServerStopped can still fire after an abnormal lifecycle path that skipped ServerStopping.
            com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.forget(event.getServer());
            com.wormzjl.icheme.runtime.power.PowerNetwork.forget(event.getServer());
            com.wormzjl.icheme.testworld.ForcedChunks.forget(event.getServer());
            com.wormzjl.icheme.runtime.assembly.AssemblyService.forget(event.getServer());
            com.wormzjl.icheme.runtime.fluid.FluidRuntimeDiagnostics.Meter.forget(event.getServer());
            ProcessSolveCoordinator.stopCalculations(event.getServer());
            int remainingContexts = ProcessSolveServices.removeStoppedServer(event.getServer());
            com.wormzjl.icheme.science.material.MaterialRuntime.reset();
            if (remainingContexts != 0) {
                LOGGER.error(
                        "process_solver lifecycle=STOPPED unexpected_remaining_contexts={}",
                        remainingContexts);
            } else if (calculationLoggingEnabled()) {
                LOGGER.info("process_solver lifecycle=STOPPED");
            }
        } catch (RuntimeException exception) {
            LOGGER.error("process_solver lifecycle=REMOVE_FAILED", exception);
            throw exception;
        }
    }

    private static ProcessSolveServices.Config solveServiceConfig() {
        return new ProcessSolveServices.Config(
                WorkerAllocation.resolve(
                        SOLVER_WORKERS.getAsInt(), Runtime.getRuntime().availableProcessors(),SOLVER_AUTOMATIC_WORKER_LIMIT.getAsInt()),
                SOLVER_READY_CAPACITY.getAsInt(),
                Duration.ofMillis(SOLVER_DEADLINE_MILLISECONDS.getAsInt()),
                Duration.ofMillis(SOLVER_GRACEFUL_SHUTDOWN_MILLISECONDS.getAsInt()),
                Duration.ofMillis(SOLVER_FORCED_SHUTDOWN_MILLISECONDS.getAsInt()),SOLVER_WORKERS.getAsInt()==0);
    }

}
