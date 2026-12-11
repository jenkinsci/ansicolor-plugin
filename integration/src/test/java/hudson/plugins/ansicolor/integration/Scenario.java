package hudson.plugins.ansicolor.integration;

import java.util.List;

/**
 * A job to run in a Jenkins with some plugins, and what a browser has to show in its console.
 *
 * @param name     the name, which is also what the workflow lists
 * @param issue    the issue that the scenario covers, or null
 * @param plugins  plugin ids to install next to workflow-aggregator
 * @param setup    Groovy that runs when Jenkins starts, with {@code j} as the Jenkins instance
 * @param pipeline the Pipeline script of the job, or null for a freestyle job
 * @param freestyle the shell script of a freestyle job, or null
 * @param live     whether the console is opened while the build runs
 * @param result   the result that the build has to end with, such as SUCCESS or FAILURE
 * @param checks   what the console has to show
 * @param xfail    why the scenario is expected to fail until it is fixed, or null
 */
record Scenario(String name, String issue, List<String> plugins, String setup, String pipeline, String freestyle, boolean live, String result, List<Check> checks, String xfail) {

    static Builder named(String name) {
        return new Builder(name);
    }

    static class Builder {
        private final String name;
        private String issue;
        private List<String> plugins = List.of();
        private String setup = "";
        private String pipeline;
        private String freestyle;
        private boolean live;
        private String result = "SUCCESS";
        private String xfail;

        private Builder(String name) {
            this.name = name;
        }

        Builder issue(String issue) {
            this.issue = issue;
            return this;
        }

        Builder plugins(String... plugins) {
            this.plugins = List.of(plugins);
            return this;
        }

        Builder setup(String setup) {
            this.setup = setup;
            return this;
        }

        Builder pipeline(String pipeline) {
            this.pipeline = pipeline;
            return this;
        }

        Builder freestyle(String freestyle) {
            this.freestyle = freestyle;
            return this;
        }

        Builder live() {
            this.live = true;
            return this;
        }

        Builder result(String result) {
            this.result = result;
            return this;
        }

        Builder xfail(String reason) {
            this.xfail = reason;
            return this;
        }

        Scenario checks(Check... checks) {
            return new Scenario(name, issue, plugins, setup, pipeline, freestyle, live, result, List.of(checks), xfail);
        }
    }

    @Override
    public String toString() {
        return name;
    }
}
