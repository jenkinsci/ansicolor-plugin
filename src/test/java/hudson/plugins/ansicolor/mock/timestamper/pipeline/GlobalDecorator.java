package hudson.plugins.ansicolor.mock.timestamper.pipeline;

import org.jenkinsci.plugins.workflow.flow.FlowExecutionOwner;
import org.jenkinsci.plugins.workflow.log.TaskListenerDecorator;

import edu.umd.cs.findbugs.annotations.CheckForNull;
import edu.umd.cs.findbugs.annotations.NonNull;
import java.io.OutputStream;

/**
 * Fake decorator pretending to be a timestamper-plugin component. Like the real one, it provides a decorator only when it is active.
 */
public class GlobalDecorator implements TaskListenerDecorator.Factory {
    private final boolean active;

    public GlobalDecorator() {
        this(true);
    }

    public GlobalDecorator(boolean active) {
        this.active = active;
    }

    @CheckForNull
    @Override
    public TaskListenerDecorator of(@NonNull FlowExecutionOwner owner) {
        return active ? new TaskListenerDecorator() {
            @NonNull
            @Override
            public OutputStream decorate(@NonNull OutputStream logger) {
                return logger;
            }
        } : null;
    }
}
