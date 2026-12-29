package com.wormzjl.icheme.runtime;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.ProcessSolveServices.ProcessSolveCompletion;
import com.wormzjl.icheme.runtime.ProcessSolveServices.ProcessSolveRequest;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Objects;

/**
 * The sole main-thread completion router for the shared process-solve service.
 *
 * <p>Nothing else may drain the shared completion queue.
 * This coordinator is called once per logical-server lifecycle edge by
 * {@link IChemE}.</p>
 */
public final class ProcessSolveCoordinator {
    private ProcessSolveCoordinator() {}

    /** Drains and routes at most the configured bounded number of terminal worker messages. */
    public static void drainCompletedCalculations(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        com.wormzjl.icheme.runtime.fluid.FluidRuntimeDiagnostics.Meter.enter(server);
        try {
        com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.refreshProperties(server);
        route(server, ProcessSolveServices.drainCompletions(
                server, ProcessSolveServices.MAXIMUM_COMPLETIONS_PER_TICK));
        ProcessSolveServices.pumpReady(server);
        } finally {com.wormzjl.icheme.runtime.fluid.FluidRuntimeDiagnostics.Meter.exit(server);}
    }

    /** Stops the one owned service and routes every terminal/abandoned job family before lifecycle teardown. */
    public static void stopCalculations(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        ProcessSolveServices.StopResult stop = ProcessSolveServices.stopServer(server);
        route(server, stop.completions());
        for (ProcessSolveRequest abandoned : stop.abandonedRequests()) {
            routeAbandoned(server, abandoned);
        }
        if (!stop.shutdownPerformed()) {
            return;
        }
        var report = stop.shutdownReport();
        if (!report.terminated() || report.callerInterrupted() || !stop.abandonedRequests().isEmpty()) {
            IChemE.LOGGER.error(
                    "process_solver lifecycle=STOPPED_WITH_FAULT terminated={} forced={} interrupted={} "
                            + "never_started={} completions={} abandoned={}",
                    report.terminated(),
                    report.forced(),
                    report.callerInterrupted(),
                    report.neverStartedExecutorTasks(),
                    stop.completions().size(),
                    stop.abandonedRequests().size());
        } else if (IChemE.calculationLoggingEnabled()) {
            IChemE.LOGGER.info(
                    "process_solver lifecycle=STOPPING terminated={} forced={} never_started={} "
                            + "terminal_completions={}",
                    report.terminated(),
                    report.forced(),
                    report.neverStartedExecutorTasks(),
                    stop.completions().size());
        }
    }

    private static void route(MinecraftServer server, List<ProcessSolveCompletion> completions) {
        for (ProcessSolveCompletion completion : completions) {
            switch (completion) {
                case ProcessSolveServices.FluidIslandCompletion fluid -> fluid.request().handler().completed(fluid);
                case ProcessSolveServices.ColumnUnitCompletion column -> column.request().handler().accept(column.outcome());
                case ProcessSolveServices.StillCompletion still -> still.request().handler().accept(still.outcome());
                case ProcessSolveServices.DesalterCompletion desalter -> desalter.request().handler().accept(desalter.outcome());
                case ProcessSolveServices.ReactorCompletion reactor -> reactor.request().handler().accept(reactor.outcome());
                case ProcessSolveServices.PurifierCompletion purifier -> purifier.request().handler().accept(purifier.outcome());
                case ProcessSolveServices.StorageCompletion storage -> storage.request().handler().accept(storage.outcome());
                case ProcessSolveServices.PollutionCompletion pollution -> pollution.request().handler().accept(pollution.result());
            }
        }
    }

    private static void routeAbandoned(MinecraftServer server, ProcessSolveRequest request) {
        switch (request) {
            case ProcessSolveServices.FluidIslandRequest fluid -> fluid.handler().abandoned(fluid);
            case ProcessSolveServices.ColumnUnitRequest column -> column.handler().accept(new com.wormzjl.icheme.science.plant.column.ColumnSolve.Failed("SERVER_SHUTDOWN",true));
            case ProcessSolveServices.StillRequest still -> still.handler().accept(new com.wormzjl.icheme.science.plant.still.StillHead.Failed("SERVER_SHUTDOWN"));
            case ProcessSolveServices.DesalterRequest desalter -> desalter.handler().accept(null);
            case ProcessSolveServices.ReactorRequest reactor -> reactor.handler().accept(null);
            case ProcessSolveServices.PurifierRequest purifier -> purifier.handler().accept(null);
            case ProcessSolveServices.StorageRequest storage -> storage.handler().accept(null);
            case ProcessSolveServices.PollutionRequest pollution -> pollution.handler().accept(new ProcessSolveJobs.PollutionSolveResult(java.util.Optional.empty(),"SERVER_SHUTDOWN"));
        }
    }
}
