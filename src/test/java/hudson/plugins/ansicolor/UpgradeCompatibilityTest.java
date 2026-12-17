package hudson.plugins.ansicolor;

import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.Issue;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;
import org.jvnet.hudson.test.junit.jupiter.WithLocalData;

import java.io.StringWriter;
import java.time.Duration;

import static org.awaitility.Awaitility.await;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Resumes builds that an earlier release of the plugin started and that were in progress when Jenkins stopped.
 * <p>
 * {@link CaptureUpgradeFixtureTest} captures each fixture from a checkout of the release. Add a fixture when a release
 * changes what the step persists.
 */
@WithJenkins
class UpgradeCompatibilityTest {

    @Test
    @Issue("440")
    @WithLocalData
    void resumesPipelineStartedBy551(JenkinsRule r) throws Exception {
        WorkflowJob p = r.jenkins.getItemByFullName("p", WorkflowJob.class);
        assertNotNull(p);
        WorkflowRun b = p.getBuildByNumber(1);
        assertNotNull(b);
        await().atMost(Duration.ofMinutes(1)).until(() -> !b.isBuilding());
        r.assertBuildStatusSuccess(b);
        r.assertLogContains("Resuming build", b);
        StringWriter writer = new StringWriter();
        b.getLogText().writeHtmlTo(0L, writer);
        String html = writer.toString().replaceAll("<!--.+?-->", "");
        assertThat(html, containsString("<span style=\"color: #CD0000;\">red</span>"));
        assertThat(html, containsString("<span style=\"color: #00CD00;\">green</span>"));
    }
}
