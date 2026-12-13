package hudson.plugins.ansicolor.integration;

import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.abort;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.awaitility.Awaitility;
import org.testcontainers.containers.ContainerLaunchException;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.images.builder.Transferable;

/**
 * Runs scenarios against a real Jenkins in a container and checks what a browser shows in the console.
 *
 * <p>System properties: {@code hpi} is the plugin to test (default ../target/ansicolor.hpi), {@code scenario} is a scenario name or
 * all (default), {@code jenkins} is lts, weekly or a version such as 2.594 (default lts), {@code java} is the Java version of the
 * Jenkins image (default 21), and {@code results} is where each scenario writes screenshot.png, console.txt, console.html,
 * jenkins.log and result.txt (default target/results).
 */
class ScenarioIT {
    private static final String JENKINS = System.getProperty("jenkins", "lts");
    private static final String JAVA = System.getProperty("java", "21");
    private static final Path HPI = Path.of(System.getProperty("hpi", "../target/ansicolor.hpi")).toAbsolutePath();
    private static final Path RESULTS = Path.of(System.getProperty("results", "target/results")).toAbsolutePath();

    static Stream<Scenario> scenarios() {
        String wanted = System.getProperty("scenario", "all");
        return "all".equals(wanted) ? Scenarios.ALL.stream() : Arrays.stream(wanted.split(",")).map(String::trim).map(Scenarios::named);
    }

    /** Starts the Chromium that Playwright downloads, or the installed browser that -Dbrowser names, such as chrome. */
    private static BrowserType.LaunchOptions launchOptions() {
        final String channel = System.getProperty("browser", "");
        final BrowserType.LaunchOptions options = new BrowserType.LaunchOptions();
        return channel.isEmpty() ? options : options.setChannel(channel);
    }

    /** The jenkins/jenkins image tag: lts-jdk21, jdk21 for the weekly release, or 2.594-jdk21 for a version. */
    static String imageTag(String jenkins, String java) {
        return "weekly".equals(jenkins) ? "jdk" + java : jenkins + "-jdk" + java;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void scenario(Scenario scenario) throws Exception {
        Path out = RESULTS.resolve(scenario.name());
        if (Files.exists(out)) {
            try (Stream<Path> files = Files.walk(out)) {
                files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
        Files.createDirectories(out);

        List<String> failures = new ArrayList<>();
        GenericContainer<?> started = startJenkins(scenario);
        try (GenericContainer<?> jenkins = started) {
            try {
                failures = exercise(scenario, "http://" + jenkins.getHost() + ":" + jenkins.getMappedPort(8080), out);
            } finally {
                writeLog(jenkins, out);
            }
        }
        Files.writeString(out.resolve("result.txt"), (failures.isEmpty() ? "pass" : "fail") + "\n" + String.join("\n", failures) + "\n");
        if (scenario.xfail() != null) {
            if (failures.isEmpty()) {
                System.out.println("XPASS " + scenario.name() + ": expected to fail because: " + scenario.xfail());
            } else {
                abort("Expected to fail: " + scenario.xfail() + "\n" + String.join("\n", failures));
            }
        } else if (!failures.isEmpty()) {
            fail(String.join("\n", failures));
        }
    }

    /** Starts the container, and tries again when the image does not build or the container does not start, since the plugin downloads fail now and then. */
    private static GenericContainer<?> startJenkins(Scenario scenario) throws InterruptedException {
        for (int attempt = 1; ; attempt++) {
            GenericContainer<?> jenkins = new GenericContainer<>(imageName(scenario.plugins()))
                    .withCopyToContainer(Transferable.of(jobGroovy(scenario)), "/usr/share/jenkins/ref/init.groovy.d/job.groovy")
                    .withExposedPorts(8080)
                    .waitingFor(Wait.forHttp("/login").forStatusCode(200).withStartupTimeout(Duration.ofMinutes(5)));
            try {
                jenkins.start();
                return jenkins;
            } catch (RuntimeException e) {
                jenkins.close();
                if (attempt == 3) {
                    throw e;
                }
                Thread.sleep(Duration.ofSeconds(30L * attempt).toMillis());
            }
        }
    }

    /** The images that were built, by the plugins that they have, so that the scenarios with the same plugins share one image. */
    private static final Map<List<String>, String> IMAGES = new HashMap<>();

    /** Builds the image for a set of plugins once, however many scenarios of this run need it. A failed build is not remembered. */
    private static synchronized String imageName(List<String> plugins) {
        String name = IMAGES.get(plugins);
        if (name == null) {
            name = image(plugins).get();
            IMAGES.put(plugins, name);
        }
        return name;
    }

    /** Jenkins with the plugin and the plugins that a scenario needs. The job of the scenario is added when the container starts. */
    private static ImageFromDockerfile image(List<String> plugins) {
        String dockerfile = "FROM jenkins/jenkins:" + imageTag(JENKINS, JAVA) + "\n"
                + "ENV JAVA_OPTS=\"-Djenkins.install.runSetupWizard=false\"\n"
                + "RUN jenkins-plugin-cli --plugins workflow-aggregator " + String.join(" ", plugins) + "\n"
                + "COPY ansicolor.hpi /usr/share/jenkins/ref/plugins/ansicolor.jpi\n";
        return new ImageFromDockerfile()
                .withFileFromPath("ansicolor.hpi", HPI)
                .withFileFromString("Dockerfile", dockerfile);
    }

    /** The Groovy script that creates the job named colors when Jenkins starts. */
    static String jobGroovy(Scenario scenario) {
        String head = "import jenkins.model.Jenkins\nimport org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition\nimport org.jenkinsci.plugins.workflow.job.WorkflowJob\ndef j = Jenkins.get()\n";
        String job;
        if (scenario.freestyle() != null) {
            String shell = scenario.freestyle().replace("\\", "\\\\").replace("'", "\\'");
            job = "def p = j.createProject(hudson.model.FreeStyleProject, 'colors')\n"
                    + "p.buildersList.add(new hudson.tasks.Shell('" + shell + "'))\n"
                    + "p.buildWrappersList.add(new hudson.plugins.ansicolor.AnsiColorBuildWrapper('xterm'))\n";
        } else {
            String script = scenario.pipeline().replace("\\", "\\\\");
            job = "def p = j.createProject(WorkflowJob, 'colors')\np.definition = new CpsFlowDefinition('''" + script + "''', true)\n";
        }
        return head + scenario.setup() + "\n" + job;
    }

    /** Builds the job, looks at the console in a browser, saves what it shows, and returns the failed checks. */
    private static List<String> exercise(Scenario scenario, String base, Path out) throws Exception {
        HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        build(http, base);
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch(launchOptions())) {
            BrowserContext context = browser.newContext(new Browser.NewContextOptions().setViewportSize(1000, 700).setDeviceScaleFactor(2));
            Page page = context.newPage();
            String console = base + "/job/colors/1/consoleFull";
            if (scenario.live()) {
                Awaitility.await("The build did not start.").atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1))
                        .until(() -> get(http, base + "/job/colors/1/api/json").statusCode() == 200);
                page.navigate(console);
            }
            String result = Awaitility.await("The build did not finish.").atMost(Duration.ofMinutes(4)).pollInterval(Duration.ofSeconds(2))
                    .until(() -> resultOf(http, base), r -> r != null);
            if (scenario.live()) {
                page.waitForTimeout(5000);
            } else {
                page.navigate(console);
                page.waitForTimeout(2000);
            }
            if (!scenario.result().equals(result)) {
                throw new IllegalStateException("The build result is " + result + " and not " + scenario.result() + ".");
            }
            Console shown = new Console(page);
            Files.writeString(out.resolve("console.txt"), String.join("\n", shown.lines()));
            Files.writeString(out.resolve("console.html"), shown.html());
            ElementHandle element = page.querySelector(Console.SELECTOR);
            element.screenshot(new ElementHandle.ScreenshotOptions().setPath(out.resolve("screenshot.png")));
            List<String> failures = new ArrayList<>();
            for (Check check : scenario.checks()) {
                try {
                    check.run(shown);
                } catch (AssertionError e) {
                    failures.add(e.getMessage());
                }
            }
            return failures;
        }
    }

    private static void build(HttpClient http, String base) throws IOException, InterruptedException {
        String crumbJson = get(http, base + "/crumbIssuer/api/json").body();
        String field = group(crumbJson, "\"crumbRequestField\":\"([^\"]+)\"");
        String crumb = group(crumbJson, "\"crumb\":\"([^\"]+)\"");
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(base + "/job/colors/build")).header(field, crumb)
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            throw new IllegalStateException("The build did not start: " + response.statusCode() + ".");
        }
    }

    private static String resultOf(HttpClient http, String base) throws IOException, InterruptedException {
        HttpResponse<String> response = get(http, base + "/job/colors/1/api/json");
        if (response.statusCode() != 200) {
            return null;
        }
        Matcher matcher = Pattern.compile("\"result\":\"(\\w+)\"").matcher(response.body());
        return matcher.find() ? matcher.group(1) : null;
    }

    private static HttpResponse<String> get(HttpClient http, String url) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String group(String text, String regex) {
        Matcher matcher = Pattern.compile(regex).matcher(text);
        if (!matcher.find()) {
            throw new IllegalStateException("Not found: " + regex + " in " + text);
        }
        return matcher.group(1);
    }

    private static void writeLog(GenericContainer<?> jenkins, Path out) {
        try {
            Files.writeString(out.resolve("jenkins.log"), jenkins.getLogs());
        } catch (RuntimeException | IOException e) {
            // The container never started, so there is nothing to keep.
        }
    }
}
