package lane;

import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The methods each test class of this JVM ran. Alone in lane-method-hits.jar on the bootstrap class path, so a probe in a
 * class of any loader reaches it; its entry points are public, since the agent's other classes are another loader's. A probe calls {@link #hit(int)} at every method entry; the first call of a
 * method in a window adds it to the window. {@link Windows} closes a window when a test class finishes: the window's
 * methods go to the log as one line and the window starts empty again. Methods that run between two test classes count
 * in the next one's window.
 * <p>
 * The log, {@code <prefix>-<pid>-<time>.hits}, has these lines, in order:
 * {@code M <id> <class>.<name><descriptor>} a method with a probe; {@code U <id> <key>} a method with no room for one,
 * which counts in every window from then on; {@code X <class>} a class that could not be instrumented, all of whose
 * methods count in every window from then on; {@code C <id> <class>} a class of the mod; {@code W <test class>
 * <method id>... / <class id>...} a window: the methods first run in it, then the classes first loaded in it.
 */
public final class Hits {
    private static final Object LOCK = new Object();
    private static boolean[] seen = new boolean[1 << 18];
    private static int[] list = new int[1 << 12];
    private static int size;
    private static int count;
    private static int[] always = new int[16];
    private static int alwaysSize;
    private static final List<String> pending = new ArrayList<>();
    private static int classes;
    private static int[] loaded = new int[1 << 10];
    private static int loadedSize;
    private static Writer out;

    private Hits() {
    }

    public static void hit(int id) {
        boolean[] s = seen;
        if (id < s.length && s[id]) return;
        first(id);
    }

    private static void first(int id) {
        synchronized (LOCK) {
            if (id >= seen.length) seen = Arrays.copyOf(seen, Math.max(seen.length * 2, id + 1));
            if (seen[id]) return;
            seen[id] = true;
            if (size == list.length) list = Arrays.copyOf(list, size * 2);
            list[size++] = id;
        }
    }

    public static int register(String key, boolean probed) {
        synchronized (LOCK) {
            int id = count++;
            pending.add((probed ? "M " : "U ") + id + " " + key);
            if (!probed) {
                if (alwaysSize == always.length) always = Arrays.copyOf(always, alwaysSize * 2);
                always[alwaysSize++] = id;
            }
            return id;
        }
    }

    /** A class of the mod was loaded: it joins the current window's classes. */
    public static void loaded(String className) {
        synchronized (LOCK) {
            int id = classes++;
            pending.add("C " + id + " " + className);
            if (loadedSize == loaded.length) loaded = Arrays.copyOf(loaded, loadedSize * 2);
            loaded[loadedSize++] = id;
        }
    }

    public static void unprobed(String className, Throwable why) {
        synchronized (LOCK) {
            pending.add("X " + className + " " + String.valueOf(why).replace('\n', ' '));
        }
    }

    public static void open(String prefix) throws IOException {
        String file = prefix + "-" + ProcessHandle.current().pid() + "-" + System.nanoTime() + ".hits";
        out = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8));
        Runtime.getRuntime().addShutdownHook(new Thread(() -> window("-"), "lane-hits"));
    }

    /** Closes the window of a test class: its methods go to the log, and the next window starts empty. */
    public static void window(String testClass) {
        synchronized (LOCK) {
            if (out == null) return;
            try {
                for (String line : pending) out.write(line + "\n");
                pending.clear();
                StringBuilder line = new StringBuilder(16 + 7 * (size + alwaysSize)).append("W ").append(testClass);
                for (int i = 0; i < size; i++) {
                    line.append(' ').append(list[i]);
                    seen[list[i]] = false;
                }
                for (int i = 0; i < alwaysSize; i++) line.append(' ').append(always[i]);
                line.append(" /");
                for (int i = 0; i < loadedSize; i++) line.append(' ').append(loaded[i]);
                size = 0;
                loadedSize = 0;
                out.write(line.append('\n').toString());
                out.flush();
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
    }
}
