# Jenkins ANSI Color Plugin

[![Jenkins Build Status](https://ci.jenkins.io/buildStatus/icon?job=Plugins%2Fansicolor-plugin%2Fmaster)](https://ci.jenkins.io/job/Plugins/job/ansicolor-plugin/job/master/)
[![Jenkins Plugins](https://img.shields.io/jenkins/plugin/v/ansicolor)](https://plugins.jenkins.io/ansicolor/)
[![Jenkins Plugin installs](https://img.shields.io/jenkins/plugin/i/ansicolor)](https://plugins.jenkins.io/ansicolor/)

This plugin adds support for standard ANSI escape sequences, including color, to the console output. It is listed on the [Jenkins plugins site](https://plugins.jenkins.io/ansicolor/).

## Installation

Install _AnsiColor_ from the plugin manager.

![install](images/ansicolor-install.png "Install AnsiColor")

Or use the Jenkins CLI client.

```sh
java -jar jenkins-cli.jar install-plugin ansicolor
```

## Usage

### Build Wrapper in a Pipeline

Use the build wrapper to colorize the whole output of a pipeline build. This is the cleanest option.

```groovy
pipeline {
    agent any
    options {
        ansiColor('xterm')
    }
    stages {
        stage('Build') {
            steps {
                echo '\033[34mHello\033[0m \033[33mcolorful\033[0m \033[35mworld!\033[0m'
            }
        }
    }
}
```

### Pipeline Step

Use the step to colorize only part of the output. It needs no node and no build wrapper.

```groovy
ansiColor('css') {
  sh "ls -al"
}

echo 'this will be rendered as-is'
// multiple ansiColor steps within one pipeline are also supported

ansiColor('vga') {
  echo '\033[42m\033[97mWhite letters, green background\033[0m'
}
```

The `TERM` environment variable is set to `xterm` inside the block, whatever the color map, so that programs find a terminal they know and print colors. Set another value with `withEnv` inside the block, such as `xterm-256color` for programs that print 256 colors. The build wrapper does not set `TERM`.

```groovy
ansiColor('xterm') {
  echo "TERM=${env.TERM}"
  // prints out TERM=xterm
}
```

### Traditional Job

Jobs that you define in the Jenkins user interface enable `ansicolor` under _Build Environment_.

![enable](images/ansicolor-enable.png "Enable AnsiColor")

Example output:

![color](images/ansicolor.png "Color with AnsiColor")

### Trying It

Create a job that runs the following shell script, with _Color the ANSI Console Output_ checked.

```sh
printf "\e[31mHello World\e[0m\n"
printf "Normal \e[1mBold\e[0m\n"
printf "Normal \e[4mUnderlined\e[0m\n"
```

![color](images/ansicolor-works.png "It works!")

See [this guide](http://misc.flogisoft.com/bash/tip_colors_and_formatting) for more examples.

## Configuration

![color](images/ansicolor-config.png "Customize colors used by AnsiColor")

### Color Maps

The argument to `ansiColor` is one of `xterm`, `vga`, `gnome-terminal` or `css`. It defines which colors Jenkins shows for the escape codes. The color values of each map are in [AnsiColorMap.java](src/main/java/hudson/plugins/ansicolor/AnsiColorMap.java#L79).

### Global Color Map

To enable `ansicolor` for all jobs at once, set _Global color map for all builds_ under _Manage Jenkins_, _Configure System_.

## Supported ANSI Codes

Most of the attributes and color modes in [ANSI escape code](https://en.wikipedia.org/wiki/ANSI_escape_code) are supported, including:

- attributes bold, italic, underline, negative, conceal, crossed-out, framed and overlined
- standard text colors 30-37 and background colors 40-47
- high intensity text colors 90-97 and background colors 100-107 (aixterm)
- xterm 256 colors and ISO-8613-3 24 bit colors (38 and 48)

These are not supported: faint, blink, font switching, encircled and the ideogram attributes 60-65.

## Troubleshooting

### Shells

The `echo` builtin of **Zsh** expands escape characters, and the one of **Bash** does not. A script that works in Zsh can show raw escape codes in a Jenkins job, which runs Bash by default. Use `printf`, which works in every POSIX shell and accepts `\e`, `\033` or `\x1b` as the escape character.

```sh
printf "\e[31mHello\e[0m\n"
printf "\033[31mHello\033[0m\n"
printf "\x1b[31mHello\x1b[0m\n"
```

### RSpec

RSpec formatters detect whether they run in a terminal and suppress colors under Jenkins. Pass `--colour --tty` to `rspec`, or add it to your `.rspec` file.

### Garbled Output

The `ansiColor` step sets `TERM` to `xterm`, so programs print colors. Some programs then also print cursor movement or other sequences that the console can't show. Set `TERM` to `dumb` for those, and turn colors back on with the program's own option, such as `--color=always` or `ANSIBLE_FORCE_COLOR=1`.

```groovy
ansiColor('xterm') {
  withEnv(['TERM=dumb']) {
    sh 'make test'
  }
}
```

### Performance

In a Pipeline, the plugin colors the console when it is shown, so it adds no cost to the build. Rendering the console of a finished build takes about as long with the plugin as without it, except for a build with a very large number of `ansiColor` blocks, such as one around every line, where it can take about 10 percent longer. See [Benchmarks](CONTRIBUTING.md#benchmarks) to measure it on your own pipelines.

## Release Notes

Releases are published continuously, and each one has a version such as `542.v03d235fee02d`. Release notes are generated from pull request titles and labels, and are on the [GitHub releases](https://github.com/jenkinsci/ansicolor-plugin/releases) page. Notes for versions up to 1.0.2 are in the history of `CHANGELOG.md` in Git.

## Contributing

See [CONTRIBUTING](CONTRIBUTING.md) to build and test the plugin, run it in a container and open a pull request. Coding agents also read [AGENTS](AGENTS.md).

## License

The ANSI Color Plugin is licensed under the [MIT License](LICENSE). It uses [JANSI](https://github.com/fusesource/jansi/) (Apache 2.0 License).
