package hudson.plugins.ansicolor;

import hudson.ExtensionList;
import hudson.MarkupText;
import hudson.console.ConsoleAnnotator;
import hudson.console.ConsoleAnnotatorFactory;
import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.Issue;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.TestExtension;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

import java.io.StringWriter;

import static org.junit.jupiter.api.Assertions.assertTrue;

@WithJenkins
class AnnotatorOrderTest {

    @Issue("251")
    @Test
    void hiddenEscapeSequenceAtEndOfLineDoesNotHideMarkupOfOtherAnnotators(JenkinsRule jenkinsRule) throws Exception {
        final WorkflowJob job = jenkinsRule.jenkins.createProject(WorkflowJob.class, "p");
        job.setDefinition(new CpsFlowDefinition("ansiColor('xterm') { echo 'text \\u001B[32mgreen\\u001B[0m' }", true));
        final WorkflowRun run = jenkinsRule.assertBuildStatusSuccess(job.scheduleBuild2(0));
        final StringWriter writer = new StringWriter();
        run.getLogText().writeHtmlTo(0L, writer);
        final String html = writer.toString();
        // Everything inside HTML comments is invisible, so the end of the line element must be outside of them.
        assertTrue(html.replaceAll("(?s)<!--.*?-->", "").matches("(?s).*green</span>\\s*</p>.*"), "The end of the line was hidden by a comment:\n" + html);
    }

    @Issue("251")
    @Test
    void runsAfterAnnotatorsWithDefaultOrdinal(JenkinsRule jenkinsRule) {
        // Annotators running later add their closing tags in front of those of the earlier ones, so we must be the last to keep our
        // comment hiding an escape sequence at the end of the line from enclosing them.
        final double ordinal = ExtensionList.lookup(ConsoleAnnotatorFactory.class).getComponents().stream()
            .filter(c -> c.getInstance() instanceof ColorConsoleAnnotator.Factory)
            .findFirst().orElseThrow().ordinal();
        assertTrue(ordinal < 0, "Expected a negative ordinal but was " + ordinal);
    }

    /**
     * Wraps every line like the Line Numbers plugin does.
     */
    @TestExtension
    public static final class LineWrapper extends ConsoleAnnotatorFactory<Object> {
        @Override
        public ConsoleAnnotator<Object> newInstance(Object context) {
            return new Wrapper();
        }
    }

    private static final class Wrapper extends ConsoleAnnotator<Object> {
        private static final long serialVersionUID = 1;

        @Override
        public ConsoleAnnotator<Object> annotate(Object context, MarkupText text) {
            text.addMarkup(0, text.length(), "<p class=\"line\">", "</p>");
            return this;
        }
    }
}
