package hudson.plugins.ansicolor;

import hudson.plugins.timestamper.TimestamperConfig;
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

    @Issue("255")
    @Test
    void printsNoAdditionalNlWhenTimestamperIsInstalledButNotUsed(JenkinsRule jenkinsRule) throws Exception {
        final String html = renderedLog(jenkinsRule, "ansiColor('xterm') { echo 'plain \u001B[32mgreen\u001B[0m' }");
        assertTrue(html.contains("<span style=\"color: #00CD00;\">green</span>"), "Colors are missing:\n" + html);
        final String nl = System.lineSeparator();
        final String text = html.replaceAll("</span>", "").replaceAll("<span.*?>", "");
        assertFalse(text.contains("[Pipeline] {" + nl + nl), "An empty line was printed:\n" + html);
    }

    @Issue("193")
    @Test
    void keepsColorsAndPrintsAdditionalNlWhenTimestamperIsEnabledForAllPipelines(JenkinsRule jenkinsRule) throws Exception {
        TimestamperConfig.get().setAllPipelines(true);
        final String html = renderedLog(jenkinsRule, "ansiColor('xterm') { echo 'plain \u001B[32mgreen\u001B[0m' }");
        assertTrue(html.contains("<span style=\"color: #00CD00;\">green</span>"), "Colors are missing:\n" + html);
        assertFalse(html.contains("\u001B[32m"), "Raw escape sequences are shown:\n" + html);
    }

    private String renderedLog(JenkinsRule jenkinsRule, String script) throws Exception {
        final WorkflowJob job = jenkinsRule.jenkins.createProject(WorkflowJob.class, "p");
        job.setDefinition(new CpsFlowDefinition(script, true));
        final WorkflowRun run = jenkinsRule.assertBuildStatusSuccess(job.scheduleBuild2(0));
        final StringWriter writer = new StringWriter();
        run.getLogText().writeHtmlTo(0L, writer);
        return writer.toString().replaceAll("<!--.+?-->", "").replaceAll("<div.+?/div>", "");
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
