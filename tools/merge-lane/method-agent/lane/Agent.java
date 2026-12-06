package lane;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;

/**
 * The lane's method recorder (tools/merge-lane/README.md, "Method-level selection"):
 * {@code -javaagent:lane-method-agent.jar=<log prefix>}. Every method of the mod's classes (com/wormzjl/icheme/, main
 * and test sources) gets a probe at its entry; {@link Hits} writes the methods each test class ran.
 */
public final class Agent {
    private static final String PREFIX = "com/wormzjl/icheme/";

    private Agent() {
    }

    public static void premain(String prefix, Instrumentation instrumentation) throws Exception {
        Hits.open(prefix);
        instrumentation.addTransformer(new ClassFileTransformer() {
            @Override
            public byte[] transform(ClassLoader loader, String name, Class<?> redefined, ProtectionDomain domain, byte[] bytes) {
                if (loader == null || name == null || redefined != null || !name.startsWith(PREFIX) || name.contains("$$")) return null;
                Hits.loaded(name);
                try {
                    return Probe.instrument(bytes, name);
                } catch (Throwable t) {
                    Hits.unprobed(name, t);
                    return null;
                }
            }
        });
    }
}
