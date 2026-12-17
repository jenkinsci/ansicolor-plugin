package hudson.plugins.ansicolor;

import org.apache.commons.io.FileUtils;
import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.jvnet.hudson.test.junit.jupiter.JenkinsSessionExtension;

import java.io.File;

/**
 * Captures a fixture for {@link UpgradeCompatibilityTest}: a pipeline that this code started and that was paused
 * inside an {@code ansiColor} block when Jenkins stopped.
 * <p>
 * Run it from a checkout of the release to capture, with the folder to write the fixture to, for example
 * {@code mvn test -Dtest=CaptureUpgradeFixtureTest -Dansicolor.captureFixture=/tmp/resumesPipelineStartedBy551}, and
 * copy that folder under {@code src/test/resources/hudson/plugins/ansicolor/UpgradeCompatibilityTest}. The secrets it
 * copies sign the console notes of the log and belong to a throwaway test instance.
 */
@EnabledIfSystemProperty(named = "ansicolor.captureFixture", matches = ".+")
class CaptureUpgradeFixtureTest {

    @RegisterExtension
    private final JenkinsSessionExtension sessions = new JenkinsSessionExtension();

    @Test
    void capture() throws Throwable {
        sessions.then(r -> {
            WorkflowJob p = r.jenkins.createProject(WorkflowJob.class, "p");
            p.setDefinition(new CpsFlowDefinition(
                "ansiColor('xterm') {\n"
                    + "  echo 'before \\u001B[31mred\\u001B[0m'\n"
                    + "  sleep 30\n"
                    + "  echo 'after \\u001B[32mgreen\\u001B[0m'\n"
                    + "}\n", true));
            WorkflowRun b = p.scheduleBuild2(0).waitForStart();
            r.waitForMessage("Sleeping for 30 sec", b);
        });
        File home = sessions.getHome();
        File out = new File(System.getProperty("ansicolor.captureFixture"));
        FileUtils.deleteDirectory(out);
        FileUtils.copyDirectory(new File(home, "jobs"), new File(out, "jobs"));
        FileUtils.copyFileToDirectory(new File(home, "org.jenkinsci.plugins.workflow.flow.FlowExecutionList.xml"), out);
        for (String secret : new String[] {"master.key", "hudson.console.ConsoleNote.MAC"}) {
            FileUtils.copyFileToDirectory(new File(home, "secrets/" + secret), new File(out, "secrets"));
        }
    }
}
