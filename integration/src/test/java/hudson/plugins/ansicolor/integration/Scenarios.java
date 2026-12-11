package hudson.plugins.ansicolor.integration;

import static hudson.plugins.ansicolor.integration.Check.colored;
import static hudson.plugins.ansicolor.integration.Check.hasTimestamps;
import static hudson.plugins.ansicolor.integration.Check.noEmptyLines;
import static hudson.plugins.ansicolor.integration.Check.noRawEscapes;
import static hudson.plugins.ansicolor.integration.Check.oneMarkerPerLine;
import static hudson.plugins.ansicolor.integration.Check.timestampOnTextLine;

import java.util.List;
import java.util.stream.IntStream;

/**
 * The scenarios of the suite. Add a scenario here and an entry for it in .github/workflows/integration.yml.
 */
final class Scenarios {
    /** How a Pipeline script spells the escape character. */
    static final String ESC = "\\" + "u001B";
    /** The xterm colors of the standard sequences, as a browser reports them. */
    static final String GREEN = "rgb(0, 205, 0)";
    static final String RED = "rgb(205, 0, 0)";

    private static final String TWO_LINES = "\n    echo 'test_reader " + ESC + "[32mPASSED" + ESC + "[0m'\n    echo 'test_writer " + ESC + "[31mFAILED" + ESC + "[0m'\n";
    private static final String ALL_PIPELINES = "j.getExtensionList(hudson.plugins.timestamper.TimestamperConfig).get(0).with { setAllPipelines(true); save() }";
    private static final String HIDDEN_BY_DEFAULT_COLORS = "The default colors hide the line after the Timestamper timestamp, fixed by pull request 431.";
    private static final String EXTRA_EMPTY_LINE = "The marker that ansiColor prints makes Timestamper show an empty line, fixed by pull request 433.";
    private static final String PLAIN_GREEN = "echo 'plain " + ESC + "[32mgreen" + ESC + "[0m'";

    private Scenarios() {
    }

    static String declarative(String body, String options) {
        return "pipeline { agent any\n options { " + options + " }\n stages { stage('Test') { steps { " + body + " } } } }";
    }

    static String step(String body) {
        return step(body, "xterm");
    }

    static String step(String body, String colorMap) {
        return "ansiColor('" + colorMap + "') { " + body + " }";
    }

    static final List<Scenario> ALL = List.of(
            Scenario.named("step").pipeline(step(TWO_LINES))
                    .checks(colored("PASSED", GREEN), colored("FAILED", RED), noRawEscapes(), noEmptyLines()),
            Scenario.named("options").pipeline(declarative(TWO_LINES, "ansiColor('xterm')"))
                    .checks(colored("PASSED", GREEN), colored("FAILED", RED), noRawEscapes()),
            Scenario.named("wrap-block").pipeline("node { wrap([$class: 'AnsiColorBuildWrapper', colorMapName: 'xterm']) { " + TWO_LINES + " } }")
                    .checks(colored("PASSED", GREEN), colored("FAILED", RED), noRawEscapes()),
            Scenario.named("freestyle").issue("216")
                    .freestyle("set +x; printf 'test_reader \\033[32mPASSED\\033[0m\\n'; printf 'test_writer \\033[31mFAILED\\033[0m\\n'")
                    .checks(colored("PASSED", GREEN), colored("FAILED", RED), noRawEscapes()),
            Scenario.named("timestamper-installed-not-used").issue("255").plugins("timestamper").pipeline(step(TWO_LINES)).xfail(EXTRA_EMPTY_LINE)
                    .checks(colored("PASSED", GREEN), noRawEscapes(), noEmptyLines()),
            Scenario.named("timestamper-all-pipelines").issue("193").plugins("timestamper").setup(ALL_PIPELINES).pipeline(step(TWO_LINES))
                    .checks(colored("PASSED", GREEN), colored("FAILED", RED), noRawEscapes(), hasTimestamps()),
            Scenario.named("timestamps-block").issue("193").plugins("timestamper")
                    .pipeline("timestamps { ansiColor('xterm') { " + TWO_LINES + " } }\nansiColor('xterm') { timestamps { " + TWO_LINES + " } }")
                    .checks(colored("PASSED", GREEN), noRawEscapes(), hasTimestamps()),
            Scenario.named("timestamper-default-colors").issue("275").plugins("timestamper").setup(ALL_PIPELINES)
                    .pipeline(step(PLAIN_GREEN, "vga")).xfail(HIDDEN_BY_DEFAULT_COLORS)
                    .checks(timestampOnTextLine("plain green"), noRawEscapes()),
            Scenario.named("timestamper-default-colors-declarative").issue("275").plugins("timestamper").setup(ALL_PIPELINES)
                    .pipeline(declarative(PLAIN_GREEN, "ansiColor('vga')")).xfail(HIDDEN_BY_DEFAULT_COLORS)
                    .checks(timestampOnTextLine("plain green"), noRawEscapes()),
            Scenario.named("timestamps-block-default-colors").issue("275").plugins("timestamper")
                    .pipeline("timestamps { ansiColor('vga') { " + PLAIN_GREEN + " } }").xfail(HIDDEN_BY_DEFAULT_COLORS)
                    .checks(timestampOnTextLine("plain green"), noRawEscapes()),
            Scenario.named("line-numbers").issue("251").plugins("linenumbers").pipeline(step(TWO_LINES + TWO_LINES))
                    .checks(colored("PASSED", GREEN), oneMarkerPerLine("test_"), noRawEscapes()),
            Scenario.named("logstash-installed").plugins("logstash").pipeline(step(TWO_LINES))
                    .checks(colored("PASSED", GREEN), noRawEscapes()),
            Scenario.named("pipeline-maven-installed").issue("223").plugins("pipeline-maven").pipeline(step(TWO_LINES))
                    .checks(colored("PASSED", GREEN), noRawEscapes()),
            Scenario.named("kubernetes-installed").plugins("kubernetes").pipeline(step(TWO_LINES))
                    .checks(colored("PASSED", GREEN), noRawEscapes()),
            // A color that is opened on one line and reset on a later one has to survive the polls of the live console.
            Scenario.named("live-console").issue("421").live()
                    .pipeline(step("echo '" + ESC + "[32mgreen starts here'\n"
                            + String.join("\n", IntStream.range(0, 8).mapToObj(i -> "    echo 'line_" + i + " stays green'\n    sleep 2").toList())
                            + "\n    echo 'green ends here" + ESC + "[0m'"))
                    .xfail("The live console restarts the annotator on each poll until workflow-api sets the annotator state (workflow-api-plugin PR 538).")
                    .checks(colored("line_", GREEN), noRawEscapes()));

    static Scenario named(String name) {
        return ALL.stream().filter(s -> s.name().equals(name)).findFirst().orElseThrow(() -> new IllegalArgumentException("Unknown scenario " + name + "."));
    }
}
