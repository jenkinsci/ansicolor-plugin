package hudson.plugins.ansicolor;

import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.Issue;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

import java.io.StringWriter;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@WithJenkins
class TimestamperIntegrationTest extends JenkinsTestSupport {

    @Test
    void canTriggerFunctionalityTimestamperFirst(JenkinsRule jenkinsRule) throws Exception {
        final String script = "timestamps {" +
            "ansiColor('xterm') {" +
            "echo '\033[34mHello\033[0m \033[33mcolorful\033[0m \033[35mworld!\033[0m'" +
            "}" +
            "}";
        canTriggerFunctionality(jenkinsRule, script);
    }


    @Test
    void canTriggerFunctionalityTimestamperLast(JenkinsRule jenkinsRule) throws Exception {
        final String script = "ansiColor('xterm') {" +
            "timestamps {" +
            "echo '\033[34mHello\033[0m \033[33mcolorful\033[0m \033[35mworld!\033[0m'" +
            "}" +
            "}";
        canTriggerFunctionality(jenkinsRule, script);
    }

    @Issue("275")
    @Test
    void defaultColorsStartAfterTheHiddenTimestamp(JenkinsRule jenkinsRule) throws Exception {
        final WorkflowJob job = jenkinsRule.jenkins.createProject(WorkflowJob.class, "p");
        job.setDefinition(new CpsFlowDefinition("timestamps { ansiColor('vga') { echo 'plain \u001B[32mgreen\u001B[0m' } }", true));
        final WorkflowRun run = jenkinsRule.assertBuildStatusSuccess(job.scheduleBuild2(0));
        final StringWriter writer = new StringWriter();
        run.getLogText().writeHtmlTo(0L, writer);
        final String html = writer.toString();
        // The span that hides the plain-text timestamp must end before the span of the default colors starts, or the browser
        // pairs the closing tags the wrong way round and hides the rest of the line.
        assertTrue(html.matches("(?s).*<span style=\"display: none\">\\[[^\\]<]+\\]</span> <span style=\"background-color: #000000;color: #AAAAAA;\">plain .*"),
            "The default colors overlap the hidden timestamp:\n" + html);
    }

    @Issue("275")
    @Test
    void defaultColorsDoNotBreakLineAfterTimestamp(JenkinsRule jenkinsRule) throws Exception {
        final WorkflowJob job = jenkinsRule.jenkins.createProject(WorkflowJob.class, "p");
        job.setDefinition(new CpsFlowDefinition("timestamps { ansiColor('vga') { echo 'plain \u001B[32mgreen\u001B[0m' } }", true));
        final WorkflowRun run = jenkinsRule.assertBuildStatusSuccess(job.scheduleBuild2(0));
        final StringWriter writer = new StringWriter();
        run.getLogText().writeHtmlTo(0L, writer);
        final String html = writer.toString();
        assertTrue(html.contains("<span style=\"background-color: #000000;color: #AAAAAA;\">"), "Default colors are not applied:\n" + html);
        assertFalse(html.contains("<div style=\"background-color"), "A block element after the timestamp breaks the line:\n" + html);
    }

    @Test
    void concealedTextOnLaterLinesDoesNotHideTheRestOfTheLog(JenkinsRule jenkinsRule) throws Exception {
        final WorkflowJob job = jenkinsRule.jenkins.createProject(WorkflowJob.class, "p");
        job.setDefinition(new CpsFlowDefinition("timestamps { ansiColor('xterm') { " +
            "echo 'start \\u001B[8mhidden\\nstill hidden\\nend\\u001B[28m shown'\n" +
            "echo 'next line' } }", true));
        final WorkflowRun run = jenkinsRule.assertBuildStatusSuccess(job.scheduleBuild2(0));
        final StringWriter writer = new StringWriter();
        run.getLogText().writeHtmlTo(0L, writer);
        final String html = writer.toString();
        // A closing tag in a comment is ignored by the browser, so the span that hides the plain-text timestamp would hide all that follows.
        assertFalse(html.matches("(?s).*<!--((?!-->).)*</.*"), "A comment contains the closing tag of another annotator:\n" + html);
        final String visible = html.replaceAll("(?s)<!--.*?-->", "").replaceAll("<span style=\"display: none\">[^<]*</span>", "");
        assertFalse(visible.contains("hidden"), "Concealed text is visible:\n" + html);
        assertTrue(visible.matches("(?s).*<span class=\"timestamp\"></span>  shown\\R.*"), "The text after the concealed text is not visible:\n" + html);
        assertTrue(visible.contains("next line"), "The next line is not visible:\n" + html);
    }

    private void canTriggerFunctionality(JenkinsRule jenkinsRule, String script) throws Exception {
        assertOutputOnRunningPipeline(
            jenkinsRule,
            Arrays.asList(
                "<span style=\"color: #1E90FF;\">Hello</span>",
                "<span style=\"color: #CDCD00;\">colorful</span>",
                "<span style=\"color: #CD00CD;\">world!</span>"
            ),
            Arrays.asList(
                "\033[34mHello",
                "\033[33mcolorful",
                "\033[35mworld!"
            ),
            script,
            false
        );
    }
}
