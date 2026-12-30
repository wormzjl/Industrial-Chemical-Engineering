package com.wormzjl.icheme.runtime.fluid;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.wormzjl.icheme.IChemE;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.IOUtilities;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * {@code /icheme report} (batch 2026-12-01-hold-report, HOLD_REPORT_PLAN.md 4.3): for permission level 2 and the owner of a
 * single-player world. With an unsolvable hold standing ({@link IslandCoordinator#unsolvable}) it prepares a
 * {@link HoldReport} on the server thread, answers at once, writes the zip in one task on the IO pool and answers with
 * its path and the link to a new GitHub issue; with none it writes nothing and says so. It never waits for the engine.
 * Player text, translatable.
 */
public final class HoldReportCommand {
    private static final DateTimeFormatter STAMP=DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss",Locale.ROOT);
    /** The server tick and file name of each server's last report, for the {@link HoldReport#REPORT_TICKS} wait. */
    private static final Map<MinecraftServer,Last> LAST=new WeakHashMap<>();
    private record Last(int tick,String name) {}

    private HoldReportCommand() {}

    /** The {@code report} node, under the {@code /icheme} root. */
    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("report").requires(HoldReportCommand::allowed).executes(HoldReportCommand::run);
    }

    /** Level 2, or the owner of a single-player world (no cheats needed). */
    static boolean allowed(CommandSourceStack source) {
        if(source.hasPermission(2))return true;
        var player=source.getPlayer();
        return player!=null&&source.getServer().isSingleplayerOwner(player.getGameProfile());
    }

    private static int run(CommandContext<CommandSourceStack> context) {
        var source=context.getSource();var server=source.getServer();
        var world=FluidWorldAuthority.find(server).orElse(null);
        if(world==null){source.sendFailure(Component.translatable("message.icheme.hold.report.failed","the fluid world is not running"));return 0;}
        int now=server.getTickCount();
        Last last;synchronized(LAST){last=LAST.get(server);}
        if(last!=null&&now-last.tick<HoldReport.REPORT_TICKS) {
            source.sendFailure(Component.translatable("message.icheme.hold.report.wait",last.name+".zip",(HoldReport.REPORT_TICKS-(now-last.tick)+19)/20));
            return 0;
        }
        String name=HoldReport.PREFIX+LocalDateTime.now().format(STAMP);
        var folder=FMLPaths.GAMEDIR.get().resolve(HoldReport.FOLDER);
        java.util.Optional<HoldReport.Prepared> prepared;
        try {
            prepared=world.report(folder,name,environment(server));
        } catch(RuntimeException failure) {
            IChemE.LOGGER.error("hold_report status=FAILED name={}",name,failure);
            source.sendFailure(Component.translatable("message.icheme.hold.report.failed",String.valueOf(failure.getMessage())));
            return 0;
        }
        if(prepared.isEmpty()){source.sendSuccess(()->Component.translatable("message.icheme.hold.report.none"),false);return 0;}
        synchronized(LAST){LAST.put(server,new Last(now,name));}
        var report=prepared.get();
        source.sendSuccess(()->Component.translatable("message.icheme.hold.report.writing"),false);
        // Commit, zip and prune in one task: the IO pool is not sequential.
        IOUtilities.withIOWorker(()->{
            try {
                var written=report.write(processor());
                IChemE.LOGGER.info("hold_report status=WRITTEN path={} bytes={}",written.zip().toAbsolutePath(),written.bytes());
                server.execute(()->answer(source,written));
            } catch(Throwable failure) {
                IChemE.LOGGER.error("hold_report status=FAILED name={}",name,failure);
                server.execute(()->source.sendFailure(Component.translatable("message.icheme.hold.report.failed",String.valueOf(failure.getMessage()))));
            }
        });
        return 1;
    }

    private static void answer(CommandSourceStack source,HoldReport.Written written) {
        String path=written.zip().toAbsolutePath().toString();
        var file=Component.literal(path).withStyle(style->style.withUnderlined(true).withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD,path)));
        source.sendSuccess(()->Component.translatable("message.icheme.hold.report.written",file,String.format(Locale.ROOT,"%.0f",Math.ceil(written.bytes()/1024.0))),false);
        var link=Component.literal(HoldReport.NEW_ISSUE).withStyle(style->style.withUnderlined(true).withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL,HoldReport.NEW_ISSUE)));
        source.sendSuccess(()->Component.translatable("message.icheme.hold.report.issue",link),false);
    }

    /** The environment lines of {@code report.txt}: versions, machine, mods, data packs and fluid options. */
    static List<String> environment(MinecraftServer server) {
        var lines=new ArrayList<String>();var mods=ModList.get();
        lines.add("mod="+IChemE.MOD_ID+" version="+version(mods,IChemE.MOD_ID));
        lines.add("minecraft="+SharedConstants.getCurrentVersion().getName()+" neoforge="+version(mods,"neoforge"));
        lines.add("java="+System.getProperty("java.version")+" vendor="+System.getProperty("java.vendor"));
        lines.add("os="+System.getProperty("os.name")+" "+System.getProperty("os.version")+" "+System.getProperty("os.arch")+" dedicated_server="+server.isDedicatedServer());
        var runtime=Runtime.getRuntime();
        lines.add("processors="+runtime.availableProcessors()+" heap_max_mb="+(runtime.maxMemory()>>20)+" heap_total_mb="+(runtime.totalMemory()>>20)+" heap_free_mb="+(runtime.freeMemory()>>20));
        var o=IChemE.fluidOptions();
        lines.add(String.format(Locale.ROOT,"fluid cadence_ticks=%d wall_budget_ms=%d time_factor=%d adaptive_cadence=%s velocity_limit=%s trace_cutoff=%s work_limit=%d stall_guard_ms=%d",
                o.initialCadenceTicks(),o.wallBudgetNanos()/1_000_000,o.time().factor(),o.adaptiveCadence(),o.maximumVelocity(),o.traceCutoffMoleFraction(),o.jobWorkLimit(),o.jobLimitNanos()/1_000_000));
        lines.add("fluid certificates="+o.certificates());
        lines.add("data_packs="+String.join(",",server.getPackRepository().getSelectedIds()));
        var list=mods.getMods().stream().map(m->m.getModId()+" "+m.getVersion()).sorted().toList();
        lines.add("mods="+list.size());
        for(var mod:list)lines.add("  "+mod);
        return lines;
    }
    /** The processor line, read once and kept: never on the server thread (oshi can take long the first time). */
    private static volatile String processor;
    /**
     * {@code processor: <name>, <physical> physical and <logical> logical cores, <GHz> GHz}, read with the bundled oshi as
     * Minecraft's crash report reads it ({@code net.minecraft.SystemReport.putProcessor}); {@code processor: unknown} on
     * any failure, which never fails the report. Called on the IO pool.
     */
    static String processor() {
        var known=processor;if(known!=null)return known;
        String line;
        try {
            var cpu=new oshi.SystemInfo().getHardware().getProcessor();var id=cpu.getProcessorIdentifier();
            line=String.format(Locale.ROOT,"processor: %s, %d physical and %d logical cores, %.2f GHz",id.getName().trim(),cpu.getPhysicalProcessorCount(),cpu.getLogicalProcessorCount(),id.getVendorFreq()/1e9);
        } catch(Throwable failure) {
            IChemE.LOGGER.warn("hold_report status=PROCESSOR_UNKNOWN detail={}",String.valueOf(failure));
            line="processor: unknown";
        }
        processor=line;return line;
    }
    private static String version(ModList mods,String id) {
        return mods.getModContainerById(id).map(c->c.getModInfo().getVersion().toString()).orElse("unknown");
    }
}
