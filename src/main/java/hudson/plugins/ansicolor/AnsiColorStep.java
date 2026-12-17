package hudson.plugins.ansicolor;

import hudson.Extension;
import hudson.model.Run;
import hudson.plugins.ansicolor.AnsiColorBuildWrapper.DescriptorImpl;
import hudson.util.ListBoxModel;
import jenkins.model.Jenkins;
import org.jenkinsci.plugins.workflow.steps.*;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.DataBoundSetter;

import edu.umd.cs.findbugs.annotations.NonNull;
import java.util.*;

/**
 * Custom pipeline step that can be used without a node and build wrapper.
 */
public class AnsiColorStep extends Step {

    /** The terminal that programs in the block are told about with the TERM variable, unless it is set to empty. */
    static final String DEFAULT_TERMINAL = "xterm";

    private final String colorMapName;

    private String terminal = DEFAULT_TERMINAL;

    /**
     * Create a new {@link AnsiColorStep}.
     */
    @DataBoundConstructor
    public AnsiColorStep(final String colorMapName) {
        this.colorMapName = Optional.ofNullable(colorMapName).orElseGet(() ->
            Optional.ofNullable(Jenkins.get().getDescriptorByType(AnsiColorBuildWrapper.DescriptorImpl.class).getGlobalColorMapName()).orElse(AnsiColorMap.DefaultName));
    }

    public String getColorMapName() {
        return colorMapName;
    }

    /**
     * The value of the TERM variable inside the block. It names a terminal that the programs know, and has nothing to do with the
     * color map. Empty means that the variable is left as it is.
     */
    public String getTerminal() {
        return terminal;
    }

    @DataBoundSetter
    public void setTerminal(String terminal) {
        this.terminal = terminal == null ? DEFAULT_TERMINAL : terminal.trim();
    }

    private static DescriptorImpl getWrapperDescriptor() {
        return Jenkins.get().getDescriptorByType(DescriptorImpl.class);
    }

    @Override
    public StepExecution start(StepContext context) throws Exception {
        return new ExecutionImpl(context, terminal);
    }

    /**
     * Execution for {@link AnsiColorStep}.
     */
    private static class ExecutionImpl extends AbstractStepExecutionImpl {

        private static final long serialVersionUID = 1L;

        private final String terminal;

        ExecutionImpl(StepContext context, String terminal) {
            super(context);
            this.terminal = terminal;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean start() throws Exception {
            StepContext context = getContext();

            final BodyInvoker body = context.newBodyInvoker().withCallback(BodyExecutionCallback.wrap(context));
            if (terminal != null && !terminal.isEmpty()) {
                EnvironmentExpander currentEnvironment = context.get(EnvironmentExpander.class);
                EnvironmentExpander terminalEnvironment = EnvironmentExpander.constant(Collections.singletonMap("TERM", terminal));
                body.withContext(EnvironmentExpander.merge(currentEnvironment, terminalEnvironment));
            }
            body.start();
            return false;
        }
    }

    /**
     * Descriptor for {@link AnsiColorStep}.
     */
    @Extension(optional = true)
    public static class StepDescriptorImpl extends StepDescriptor {

        @NonNull
        @Override
        public String getDisplayName() {
            return Messages.DisplayName();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public String getFunctionName() {
            return "ansiColor";
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean takesImplicitBlockArgument() {
            return true;
        }

        public ListBoxModel doFillColorMapNameItems() {
            return getWrapperDescriptor().doFillColorMapNameItems();
        }

        @Override
        public Set<? extends Class<?>> getRequiredContext() {
            return Collections.singleton(Run.class);
        }
    }

    /**
     * The body callback of releases up to 551, which pipelines in progress during an upgrade still hold in
     * {@code program.dat}. It completes the step when they resume.
     *
     * @deprecated Kept so that builds started by an earlier release can resume. New builds do not use it.
     */
    @Deprecated
    private static class AnsiColorExecution extends BodyExecutionCallback {
        private static final long serialVersionUID = -1744915594946466534L;

        @Override
        public void onSuccess(StepContext context, Object result) {
            context.onSuccess(result);
        }

        @Override
        public void onFailure(StepContext context, Throwable t) {
            context.onFailure(t);
        }
    }
}
