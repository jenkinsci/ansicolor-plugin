# Working on ansicolor-plugin

Read [CONTRIBUTING](CONTRIBUTING.md) for commands, running Jenkins in a container, screenshots and pull request rules before changing behavior.

## Purpose

A Jenkins plugin that turns ANSI escape sequences in the console output into HTML, for freestyle jobs through a build wrapper and for pipelines through the `ansiColor` step and option.

## Layout

- `ColorConsoleAnnotator` is a stateful `ConsoleAnnotator` that colors lines as Jenkins renders them, and its `Factory` extension creates one per console view, using the color map of the enclosing `ansiColor` block. `AnsiHtmlOutputStream` and `AnsiAttributeElement` turn the escape sequences into HTML.
- `AnsiColorStep` is the pipeline step and option. It prints `ColorizedAction` notes around the block, and prints an extra newline for plugins that decorate the log when Timestamper, logstash, the Kubernetes secrets masker or the Pipeline Maven plugin is installed.
- `action/ShortlogActionCreator` supports the trimmed console view, which reads a 16 KB buffer; keep it from splitting lines and from failing near the buffer boundary.
- `src/test` holds JUnit 5 tests that run `JenkinsRule`, with `JenkinsTestSupport` helpers. `integration` holds the scenarios that run a real Jenkins in a container with other plugins and a browser.

## Invariants

- Our annotator must run after the annotators of other plugins, so its factory has a negative ordinal; a test checks it. Do not raise it.
- An escape sequence at the end of a line is hidden in an HTML comment. Do not let another annotator's closing tag end up inside that comment.
- Annotator state is serialized between polls of the live console, so annotators are serializable and must not keep non-serializable fields.
- Pipelines in progress keep step executions and body callbacks in `program.dat`, build logs keep console notes, and build records keep actions. Never remove, rename or change the serialVersionUID of a class that a release has persisted: keep it, deprecated, so that builds resume after an upgrade. `PersistedFormsTest` checks the classes listed in `persisted-forms.txt`, and `UpgradeCompatibilityTest` resumes builds started by earlier releases.
- Messages are full sentences ending with a period.
- Release versions are continuous (`<number>.v<hash>`); do not bump a version or add a changelog.

## Validation

Run `mvn verify` with a current JDK before every commit; set `JAVA_HOME` if the default is too old. Add behavioral tests for new behavior and errors, and check that a regression test fails without the fix. Run [Markdown lint](CONTRIBUTING.md#setup-and-validation) after editing documentation.

## Verifying in a Real Jenkins

Add or extend a scenario in `integration/src/test/java/hudson/plugins/ansicolor/integration/Scenarios.java` for every fix that depends on another plugin or on how a browser shows the console, and run it with `mvn --file integration/pom.xml verify -Dscenario=<name>` as [CONTRIBUTING](CONTRIBUTING.md#integration-tests) describes; keep its entry in `.github/workflows/integration.yml`.

Run `ConsoleRenderBenchmarkTest` as [CONTRIBUTING](CONTRIBUTING.md#benchmarks) describes for a change to the work that the annotator does for each line, and report the numbers before and after in the pull request.

Console changes must be checked in a running Jenkins, as [CONTRIBUTING](CONTRIBUTING.md#running-jenkins-in-a-container) describes: build the `hpi`, start a container with the plugins the change interacts with, or run `mvn hpi:run` without Docker as [CONTRIBUTING](CONTRIBUTING.md#running-jenkins-without-docker) describes, and look at both `console` and `consoleFull`. Do not leave containers running when you finish; remove them with `docker rm --force`.

## Screenshots

A pull request that changes what a person sees includes before and after screenshots, such as of the console, help text, configuration forms and the snippet generator. Take them as [CONTRIBUTING](CONTRIBUTING.md#screenshots) describes, from Jenkins with a plugin built from `master` and from Jenkins with one built from the branch. Without Docker, run both with `mvn hpi:run` on different ports, as [CONTRIBUTING](CONTRIBUTING.md#running-jenkins-without-docker) describes. Upload them with the `github-images` skill and put them under `### Screenshots` in the description with a caption each. Use synthetic text, and check that the images load without credentials before you report the pull request.

Not having Docker is no reason to leave them out. If you cannot take them, say so in the pull request.

## Pull Requests

Follow [CONTRIBUTING](CONTRIBUTING.md#pull-requests): topic branches, small stacked pull requests, one commit each, rebase merges only, a `bugfix` or `enhancement` label, and `Fixes #<issue>.` in the description. Disclose AI authorship in pull request descriptions and comments. Never push to `master` or merge unless the maintainer asks.
