package hudson.plugins.ansicolor;

import hudson.Extension;
import hudson.model.Run;
import hudson.plugins.ansicolor.AnsiColorBuildWrapper.DescriptorImpl;
import hudson.util.ListBoxModel;
import jenkins.model.Jenkins;
import org.jenkinsci.plugins.workflow.steps.*;
import org.kohsuke.stapler.DataBoundConstructor;

import edu.umd.cs.findbugs.annotations.NonNull;
import java.util.*;

/**
 * Custom pipeline step that can be used without a node and build wrapper.
 */
public class AnsiColorStep extends Step {

    /**
     * The value of {@code TERM} inside the block, whatever the color map: a terminal that programs know and that has colors.
     */
    static final String TERMINAL = "xterm";

    private final String colorMapName;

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

    private static DescriptorImpl getWrapperDescriptor() {
        return Jenkins.get().getDescriptorByType(DescriptorImpl.class);
    }

    @Override
    public StepExecution start(StepContext context) throws Exception {
        return new ExecutionImpl(context, colorMapName);
    }

    /**
     * Execution for {@link AnsiColorStep}.
     */
    private static class ExecutionImpl extends AbstractStepExecutionImpl {

        private static final long serialVersionUID = 1L;

        // No longer read, since TERM no longer depends on the color map; kept so that the serialized form stays the same.
        private final String colorMapName;

        ExecutionImpl(StepContext context, String colorMapName) {
            super(context);
            this.colorMapName = colorMapName;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean start() throws Exception {
            StepContext context = getContext();

            EnvironmentExpander currentEnvironment = context.get(EnvironmentExpander.class);
            EnvironmentExpander terminalEnvironment = EnvironmentExpander.constant(Collections.singletonMap("TERM", TERMINAL));
            context.newBodyInvoker()
                .withContext(EnvironmentExpander.merge(currentEnvironment, terminalEnvironment))
                .withCallback(BodyExecutionCallback.wrap(context))
                .start();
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
