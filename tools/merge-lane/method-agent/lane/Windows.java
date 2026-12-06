package lane;

import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;

/** Closes a window of {@link Hits} when a test class (or a nested one) finishes. Registered through META-INF/services. */
public final class Windows implements TestExecutionListener {
    @Override
    public void executionFinished(TestIdentifier test, TestExecutionResult result) {
        test.getSource().ifPresent(source -> {
            if (source instanceof ClassSource c) Hits.window(c.getClassName());
        });
    }
}
