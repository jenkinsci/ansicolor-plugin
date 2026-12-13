package hudson.plugins.ansicolor.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Keeps the Integration workflow, which runs each scenario as a job, in step with the scenarios. */
class WorkflowTest {
    private static final Path WORKFLOW = Path.of("../.github/workflows/integration.yml");

    @Test
    void workflowListsEveryScenarioAndNoOtherOne() throws IOException {
        Set<String> listed = new TreeSet<>();
        Matcher matcher = Pattern.compile("scenarios:\\s*'([^']+)'").matcher(Files.readString(WORKFLOW));
        while (matcher.find()) {
            for (String name : matcher.group(1).split(",")) {
                listed.add(name.trim());
            }
        }
        Set<String> scenarios = new TreeSet<>();
        Scenarios.ALL.forEach(s -> scenarios.add(s.name()));
        assertEquals(scenarios, listed, "The scenarios of the workflow and of Scenarios.java differ.");
    }

    @Test
    void scenarioNamesAreUnique() {
        assertEquals(Scenarios.ALL.size(), Scenarios.ALL.stream().map(Scenario::name).distinct().count());
    }

    @Test
    void imageTagsFollowTheJenkinsImages() {
        assertEquals("lts-jdk21", ScenarioIT.imageTag("lts", "21"));
        assertEquals("jdk25", ScenarioIT.imageTag("weekly", "25"));
        assertEquals("2.594-jdk21", ScenarioIT.imageTag("2.594", "21"));
    }

    @Test
    void everyScenarioChecksSomething() {
        Scenarios.ALL.forEach(s -> assertTrue(!s.checks().isEmpty(), s.name() + " has no checks."));
    }
}
