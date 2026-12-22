import com.wormzjl.icheme.science.reactor.PoreLifeRecorder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The recording of the tutorial card "pore" (batch 2026-12-11-catalyst-trickle-bed, T3): the pores of the shipped NiMo
 * design over the shop's residue test (PoreLifeRecorder, test source; PoreLifeRecordingTest reruns it). Prints the
 * recording and how the run ended; "-write" writes assets/icheme/tutorial/recordings/pore_life.json.
 * Usage, from the worktree root: ./gradlew --offline --init-script tools/tutorial-recordings/record.init.gradle recordPoreLife [-Pwrite]
 */
public final class PoreLife {
    public static final String PATH = "src/main/resources/assets/icheme/tutorial/recordings/pore_life.json";

    public static void main(String[] args) throws Exception {
        var root = Path.of(args.length > 0 ? args[0] : ".");
        long from = System.nanoTime();
        var run = PoreLifeRecorder.record();
        var json = PoreLifeRecorder.toJson(run);
        System.out.print(json);
        System.out.println("ended: " + run.ended() + " after " + run.rows().size() + " rows, " + (System.nanoTime() - from) / 1_000_000 + " ms");
        if (args.length > 1 && args[1].equals("-write")) {
            var out = root.resolve(PATH);
            Files.createDirectories(out.getParent());
            Files.writeString(out, json, StandardCharsets.UTF_8);
            System.out.println("wrote " + out);
        }
    }
}
