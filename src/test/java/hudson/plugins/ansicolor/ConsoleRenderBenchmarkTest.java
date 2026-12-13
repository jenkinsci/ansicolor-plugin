package hudson.plugins.ansicolor;

import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.RealJenkinsExtension;

import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Measures how long it takes to render the console of a finished Pipeline build, for pipelines of different shapes.
 * <p>
 * It only runs with <code>-Dbenchmark=true</code>. <code>-Dbenchmark.steps</code> sets the number of steps that write a line (1000 by default)
 * and <code>-Dbenchmark.runs</code> the number of timed renderings (5 by default). The results go to the standard output and are appended to
 * <code>target/benchmark.txt</code>. Jenkins restarts after the builds, so that the first rendering is cold and the others are warm. The same class runs on any revision of the plugin, so that revisions can be compared.
 */
class ConsoleRenderBenchmarkTest {
    private static final String ESC = "\\u001B";
    private static final int STEPS = Integer.getInteger("benchmark.steps", 1000);
    private static final int RUNS = Integer.getInteger("benchmark.runs", 5);

    /** The shapes of pipeline. Each one writes about the same number of lines, with and without blocks around them. */
    private static final String[][] SHAPES = {
        {"plain", "no ansiColor, lines in a loop"},
        {"one-block", "one ansiColor block around all lines"},
        {"many-blocks", "one ansiColor block per line"},
        {"nested-blocks", "all lines in 10 nested ansiColor blocks"},
        {"parallel", "20 parallel branches, each with an ansiColor block"},
    };

    private static String line(String text) {
        return "echo '" + ESC + "[32m" + text + ESC + "[0m'";
    }

    private static String loop(int count, IntFunction<String> body) {
        return "for (int i = 0; i < " + count + "; i++) {\n" + body.apply(0) + "\n}\n";
    }

    static String script(String shape, int steps) {
        switch (shape) {
            case "plain":
                return loop(steps, x -> "  echo \"" + ESC + "[32mline ${i}" + ESC + "[0m\"");
            case "one-block":
                return "ansiColor('xterm') {\n" + loop(steps, x -> "  echo \"" + ESC + "[32mline ${i}" + ESC + "[0m\"") + "}\n";
            case "many-blocks":
                return loop(steps, x -> "  ansiColor('xterm') { echo \"" + ESC + "[32mline ${i}" + ESC + "[0m\" }");
            case "nested-blocks":
                return "ansiColor('xterm') { ansiColor('vga') { ansiColor('xterm') { ansiColor('vga') { ansiColor('xterm') {\n"
                    + "ansiColor('vga') { ansiColor('xterm') { ansiColor('vga') { ansiColor('xterm') { ansiColor('vga') {\n"
                    + loop(steps, x -> "  echo \"" + ESC + "[32mline ${i}" + ESC + "[0m\"")
                    + "} } } } } } } } } }\n";
            case "parallel":
                final StringBuilder branches = new StringBuilder("def branches = [:]\nfor (int b = 0; b < 20; b++) {\n  def n = b\n  branches[\"b${n}\"] = {\n    ansiColor('xterm') {\n");
                branches.append("      for (int i = 0; i < ").append(Math.max(1, steps / 20)).append("; i++) { echo \"").append(ESC).append("[32mbranch ${n} line ${i}").append(ESC).append("[0m\" }\n");
                branches.append("    }\n  }\n}\nparallel branches\n");
                return branches.toString();
            default:
                throw new IllegalArgumentException(shape);
        }
    }

    @RegisterExtension
    private final RealJenkinsExtension extension = new RealJenkinsExtension();

    /** Builds a pipeline of every shape. */
    static class Build implements RealJenkinsExtension.Step {
        private final int steps;

        Build(int steps) {
            this.steps = steps;
        }

        @Override
        public void run(JenkinsRule jenkinsRule) throws Throwable {
            for (String[] shape : SHAPES) {
                final WorkflowJob job = jenkinsRule.jenkins.createProject(WorkflowJob.class, "benchmark-" + shape[0]);
                job.setDefinition(new CpsFlowDefinition(script(shape[0], steps), true));
                jenkinsRule.buildAndAssertSuccess(job);
            }
        }
    }

    /** Renders the console of every build and writes the timings to a file. */
    static class Render implements RealJenkinsExtension.Step {
        private final String file;
        private final int runs;

        Render(String file, int runs) {
            this.file = file;
            this.runs = runs;
        }

        @Override
        public void run(JenkinsRule jenkinsRule) throws Throwable {
            final List<String> report = new ArrayList<>();
            report.add(String.format("%-14s %7s %9s %9s %9s %9s %10s", "shape", "lines", "cold ms", "min ms", "median ms", "max ms", "us/line"));
            for (String[] shape : SHAPES) {
                final WorkflowJob job = jenkinsRule.jenkins.getItemByFullName("benchmark-" + shape[0], WorkflowJob.class);
                final List<Long> millis = new ArrayList<>();
                long cold = 0;
                String html = "";
                for (int i = 0; i < runs + 1; i++) {
                    final StringWriter writer = new StringWriter();
                    final long start = System.nanoTime();
                    job.getLastBuild().getLogText().writeHtmlTo(0, writer);
                    final long elapsed = (System.nanoTime() - start) / 1_000_000;
                    html = writer.toString();
                    if (i == 0) {
                        cold = elapsed;
                    } else {
                        millis.add(elapsed);
                    }
                }
                if (!shape[0].equals("plain")) {
                    assertTrue(html.contains("<span style=\"color: #00CD00;\">") || html.contains("<span style=\"color: #00AA00;\">"), "The console of " + shape[0] + " is not colored.");
                }
                Collections.sort(millis);
                final long median = millis.get(millis.size() / 2);
                final long lines = html.chars().filter(c -> c == '\n').count();
                report.add(String.format("%-14s %7d %9d %9d %9d %9d %10.0f", shape[0], lines, cold, millis.get(0), median, millis.get(millis.size() - 1), lines == 0 ? 0 : median * 1000.0 / lines));
            }
            Files.write(Paths.get(file), String.join("\n", report).getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void renderConsole() throws Throwable {
        assumeTrue(Boolean.getBoolean("benchmark"), "Set -Dbenchmark=true to run the benchmark.");
        final Path result = Files.createTempFile(Paths.get("target"), "benchmark-", ".txt");
        extension.then(new Build(STEPS));
        // Jenkins restarts before the next step, so that the flow nodes are read from disk, as when a build is opened a day later.
        extension.then(new Render(result.toAbsolutePath().toString(), RUNS));
        final String text = "steps=" + STEPS + " runs=" + RUNS + "\n" + new String(Files.readAllBytes(result), StandardCharsets.UTF_8) + "\n";
        System.out.println("\nConsole render benchmark\n" + text);
        final Path file = Paths.get("target", "benchmark.txt");
        Files.write(file, text.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        Files.delete(result);
    }
}
