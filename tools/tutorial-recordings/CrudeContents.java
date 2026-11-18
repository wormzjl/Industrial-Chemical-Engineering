import com.wormzjl.icheme.client.gui.flowsheet.CrudeContentsRecorder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The recording of the tutorial card "contents" (batch 2026-11-16-solute-reaction-system, WP9 P6): the medium crude's
 * Contents as a generator of its preset shows them, the sample crude unit's column with that crude (its top's pH and rate,
 * its bottom's rate), the cracking record's lower temperature and the sulfur tag's sulfur dioxide per kg
 * (CrudeContentsRecorder, test source; SampleMaterialsTest.theTutorialRecordingIsTheSample reruns it on its own sample run).
 * Prints the recording; "-write" writes assets/icheme/tutorial/recordings/crude_contents.json.
 * Usage, from the worktree root: ./gradlew --offline --init-script tools/tutorial-recordings/record.init.gradle recordCrudeContents [-Pwrite]
 */
public final class CrudeContents {
    public static final String PATH = "src/main/resources/assets/icheme/tutorial/recordings/crude_contents.json";

    public static void main(String[] args) throws Exception {
        var root = Path.of(args.length > 0 ? args[0] : ".");
        boolean write = args.length > 1 && args[1].equals("-write");
        var json = CrudeContentsRecorder.toJson(CrudeContentsRecorder.record());
        System.out.print(json);
        if (write) {
            var out = root.resolve(PATH);
            Files.createDirectories(out.getParent());
            Files.writeString(out, json, StandardCharsets.UTF_8);
            System.out.println("wrote " + out);
        }
    }
}
