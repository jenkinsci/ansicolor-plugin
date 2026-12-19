# Contributing

Thanks for helping. Open an issue to discuss larger changes before sending a pull request.

## Setup and Validation

Install a JDK and Maven. The default JDK on a machine may be too old, so point `JAVA_HOME` at a current one; CI builds with JDK 25 on Linux and JDK 21 on Windows, as the [Jenkinsfile](Jenkinsfile) shows.

```sh
mvn verify
```

- `mvn verify` compiles, runs the tests, and runs SpotBugs and the other checks of the Jenkins plugin parent POM. It needs network access to resolve dependencies.
- `mvn test -Dtest=AnsiColorStepTest` runs one test class, and `-Dspotbugs.skip=true` skips SpotBugs while iterating.
- `mvn package -DskipTests` builds `target/ansicolor.hpi`, which you can install in a running Jenkins.
- Tests use `JenkinsRule` through `@WithJenkins` and `@TestExtension`, and need no running Jenkins. [`JenkinsTestSupport`](src/test/java/hudson/plugins/ansicolor/JenkinsTestSupport.java) holds shared helpers.
- Markdown is checked with [markdownlint-cli2](https://github.com/DavidAnson/markdownlint-cli2) by the `Lint` workflow. Run `npx markdownlint-cli2 '**/*.md'` to check locally.

## Running Jenkins in a Container

Fixes to what the console shows need a real Jenkins to verify, since the console annotators, the trimmed console view and the live console stream do not run the same way in unit tests. Build the plugin, then start a container with it.

```sh
mvn package -DskipTests
mkdir -p /tmp/ansicolor-jenkins/init
cp target/ansicolor.hpi /tmp/ansicolor-jenkins/ansicolor.hpi
```

Write `/tmp/ansicolor-jenkins/Dockerfile`. Add the plugins that the change interacts with to the `--plugins` list, such as `timestamper` or `linenumbers`. The plugin id of Line Numbers is `linenumbers`.

```dockerfile
FROM jenkins/jenkins:lts-jdk21
ENV JAVA_OPTS="-Djenkins.install.runSetupWizard=false"
RUN jenkins-plugin-cli --plugins workflow-aggregator timestamper
COPY ansicolor.hpi /usr/share/jenkins/ref/plugins/ansicolor.jpi
COPY init/job.groovy /usr/share/jenkins/ref/init.groovy.d/job.groovy
```

Write `/tmp/ansicolor-jenkins/init/job.groovy`, which creates a job that prints colors when Jenkins starts, so there is nothing to click through.

```groovy
import jenkins.model.Jenkins
import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition
import org.jenkinsci.plugins.workflow.job.WorkflowJob

def job = Jenkins.get().createProject(WorkflowJob, 'colors')
job.definition = new CpsFlowDefinition('''
pipeline {
  agent any
  options { ansiColor('xterm') }
  stages { stage('Test') { steps {
    echo 'test_reader \\u001B[32mPASSED\\u001B[0m'
    echo 'test_writer \\u001B[31mFAILED\\u001B[0m'
  } } }
}''', true)
```

Build and start it, then open `http://localhost:8080/job/colors/`. The setup wizard is off and security is not configured, so use this only on your own machine.

```sh
docker build -t ansicolor-jenkins /tmp/ansicolor-jenkins
docker run --rm --detach --name ansicolor-jenkins --publish 8080:8080 ansicolor-jenkins
docker logs --follow ansicolor-jenkins
docker rm --force ansicolor-jenkins
```

Tips:

- Rebuild the image after every change to the plugin, since the `hpi` is copied in. To compare behavior, build a second image from `master` under another name and port.
- Pin `jenkins/jenkins` to the version that the report names, such as `2.594-jdk21`, to reproduce a bug against it.
- To start a build from a script, fetch a crumb from `/crumbIssuer/api/json` and `POST` to `/job/colors/build` with it. With the setup wizard off, anonymous access has full control.
- The trimmed view at `/job/colors/1/console` and the full view at `/job/colors/1/consoleFull` render differently, so check both for console changes.
- Without Docker, use `mvn hpi:run`, as [Running Jenkins Without Docker](#running-jenkins-without-docker) describes.

## Running Jenkins Without Docker

`mvn hpi:run` starts Jenkins with the plugin built from the checkout, and with the plugins that `pom.xml` lists as test dependencies. Jenkins runs at `http://localhost:<port>/jenkins`, with `/jenkins` in every URL, and keeps its home in `work`, which Git ignores. Use Docker instead when the change involves a plugin that is not a test dependency, such as Line Numbers or logstash.

Write `work/init.groovy.d/job.groovy`, which creates the job and starts a build each time Jenkins starts. Declarative Pipeline is not a test dependency, so the job is a scripted pipeline.

```groovy
import jenkins.model.Jenkins
import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition
import org.jenkinsci.plugins.workflow.job.WorkflowJob

def job = Jenkins.get().getItem('colors') ?: Jenkins.get().createProject(WorkflowJob, 'colors')
job.definition = new CpsFlowDefinition('''
ansiColor('xterm') {
  echo 'test_reader \\u001B[32mPASSED\\u001B[0m'
  echo 'test_writer \\u001B[31mFAILED\\u001B[0m'
}''', true)
job.scheduleBuild2(0)
```

To compare the branch with `master`, copy the script into a checkout of each, and run Jenkins in both on different ports. Stop each with Ctrl+C when you are done.

```sh
mvn hpi:run -Dport=8081   # in the checkout of master
mvn hpi:run -Dport=8082   # in the checkout of your branch
```

Open `http://localhost:8081/jenkins/job/colors/1/console` and `http://localhost:8082/jenkins/job/colors/1/console`.

## Integration Tests

The tests in `src/test` run in one JVM with fake or minimal plugins. [`integration`](integration) holds scenarios that run a real Jenkins in a container, with the real plugins that the colors have to work with, and check what a browser shows in the console. They catch problems that the other tests cannot, such as a decorating plugin that buffers lines, or an annotator of another plugin that closes tags in the wrong place.

```sh
mvn package -DskipTests
mvn --file integration/pom.xml verify -Dhpi=$PWD/target/ansicolor.hpi
```

- `integration` is a separate Maven project, so the plugin build does not need Docker or a browser. It uses JUnit, Testcontainers and Playwright for Java, runs on Java 21 and runs four scenarios at a time.
- `-Dscenario=<name>` runs one scenario, and a comma-separated list runs several, four at a time. Scenarios with the same plugins share one Jenkins image, which is built once per run. `-Djenkins=<lts|weekly|version>` picks the Jenkins, such as `weekly` or `2.594` (the plugins are the latest ones, so the version has to be recent; the unit tests cover the minimum supported version), and `-Djava=<version>` picks the Java version of the image, such as `25`. They default to `lts` and `21`. The first run downloads a browser; on Linux, install its libraries with `mvn --file integration/pom.xml test-compile org.codehaus.mojo:exec-maven-plugin:3.8.0:java -Dexec.classpathScope=test -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install-deps chromium"`.
- `-Dbrowser=chrome` uses the Chrome that is installed instead of the Chromium that Playwright downloads, which the `Integration` workflow does on the GitHub runners with `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1`, so that no job downloads a browser.
- Each scenario writes `integration/target/results/<name>/` with `screenshot.png`, `console.txt`, `console.html`, `jenkins.log` and `result.txt`. The `Integration` workflow runs the scenarios in parallel jobs, with a few scenarios that have the same plugins in one job, and uploads these files as artifacts, so a failing run shows what the console looked like. Its matrix lists explicit combinations of a name, scenarios, Jenkins and Java rather than every combination, so add an entry for another version only for the scenarios that depend on it.
- Add a scenario to [`Scenarios.java`](integration/src/test/java/hudson/plugins/ansicolor/integration/Scenarios.java) with the plugins, the job and the checks, and add it to the `scenarios` of an entry of `.github/workflows/integration.yml` whose scenarios have the same plugins, or add an entry for it; a test checks that the two lists match. Mark a scenario with `xfail` and the reason when it covers a known problem that is fixed elsewhere; it is skipped with that reason until it passes.
- Every fix for something that only shows in a real Jenkins needs a scenario that fails without it.

## Benchmarks

`ConsoleRenderBenchmarkTest` measures how long it takes to render the console of a finished Pipeline build, for five shapes of pipeline: no `ansiColor`, one block around all lines, one block per line, ten nested blocks, and twenty parallel branches. It starts a Jenkins in a separate process, builds the pipelines, restarts Jenkins and renders each console several times. The first rendering is cold, because the flow nodes are read from disk, and the others are warm. It is skipped unless you ask for it.

```sh
mvn test -Dtest=ConsoleRenderBenchmarkTest -Dbenchmark=true -Dbenchmark.steps=1000 -Dbenchmark.runs=5
```

- The results go to the standard output and are appended to `target/benchmark.txt`, with the number of lines and the minimum, median and maximum milliseconds per rendering.
- To compare two revisions, copy the test class into a checkout of the other revision and run both on the same machine, one after the other. Compare the warm medians; a difference of a few milliseconds is noise.
- Run it for every change to what the annotator does for each line, and put the numbers in the pull request description.

## Screenshots

A change to what a person sees needs before and after screenshots in the pull request description, such as the console, help text, configuration forms and the snippet generator. Take both of the same job and page, with the same viewport: the before screenshot from Jenkins with a plugin built from `master`, and the after screenshot from Jenkins with one built from your branch. Run them in containers, as [Running Jenkins in a Container](#running-jenkins-in-a-container) describes, or without Docker, as [Running Jenkins Without Docker](#running-jenkins-without-docker) describes. The scenarios of the integration tests already save screenshots. For anything else, a browser automation tool such as Playwright works: open the page, wait for it to load, and clip the screenshot to what changed. Capture `/job/<name>/1/console` and `/job/<name>/1/consoleFull` for the console, `/job/<name>/pipeline-syntax/` with the step selected and its help open for the `ansiColor` step, `/job/<name>/configure` of a freestyle job for the build wrapper, and `/manage/configure` for the global color maps.

Show the colored lines and the lines around them, use synthetic text such as test names, and leave out hostnames, user names and secrets. Upload the images from the command line, or drag them into the description, and put them under a `### Screenshots` heading with a one-line caption each, so a reviewer can see what changed without running it. The `github-images` skill in the agent instructions does this for coding agents. Changes with no visible effect need no screenshots.

## Tests

Add behavioral tests for new behavior and its errors. Tests that render console output run a pipeline in `JenkinsRule`, read the log as HTML with `writeHtmlTo`, and strip the `<!--...-->` console notes before asserting. A console annotator cannot be given an ordinal in a `@TestExtension`, so test ordering by reading the extension's ordinal. A test that fails without your fix is better than one that passes either way, so check that it does.

## Pull Requests

- Work on a topic branch named `<username>/<topic>`. Split larger changes into small pull requests stacked on each other, each based on the one below it, with one coherent commit each.
- Run `mvn verify` before every push.
- Describe what the change does and how you validated it, and add screenshots for visible changes. Use `Fixes #<issue>.` so that merging closes the issue. Add a label such as `bugfix` or `enhancement`, which the release notes use for their sections.
- Releases are continuous: each merge to `master` is released by the `cd` workflow, with notes drafted from pull request titles and labels, so write the title as the release note and keep a changelog out of the repository.
- Pull requests merge by rebase only, and the repository deletes merged branches.
