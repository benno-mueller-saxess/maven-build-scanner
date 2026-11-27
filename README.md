# Maven Build Scanner

*Know your build - so you can make it faster*

## What Is Maven Build Scanner?

Maven Build Scanner is a tool that hooks into Maven builds and produces reports and charts that breakdown the time Maven
spends doing different tasks and the memory the build uses while doing them. These reports provide insights into your
builds that can be used to tune it.

It's been designed to work with large and complex builds; ones with hundreds of modules and plugins.

At Intuit it helped take a 40m build run by hundreds of developers every day and reduce it to 4m - a 10x reduction.
[Read a blog post on the techniques that saved all this time](https://medium.com/@alex_collins/10x-faster-maven-builds-at-intuit-5b7bb60c65e6).

> (30m of engineering time) * (several hundred engineers) * (every working day for 5 years) * (some dollar amount) = (a
> LOT of money saved)

### Screenshot

![Screenshot](screenshot.png)

### Video

[![Video](video.png)](https://www.youtube.com/watch?v=2tB63Wer-4E)

## How Do I Use It?

Using the build scanner requires three steps: 

1. Integrating the build scanner as a [maven extension](https://maven.apache.org/guides/mini/guide-using-extensions.html)
2. Running your build
3. Running the server to browse the statistics

### Alternative 1: Install directly

Install the following:

* Java
* Maven

```bash
# Install the Maven extension:
output="$(mvn help:evaluate -Dexpression=maven.home -DforceStdout -q)/lib/ext/maven-build-scanner-jar-with-dependencies.jar"
curl -L https://github.com/intuit/maven-build-scanner/releases/download/v2.0.0/maven-build-scanner-jar-with-dependencies.jar -o $output

```

```bash
# Create your first scan:
mvn install
```

```bash
# Start the server to view your results:
output="$(mvn help:evaluate -Dexpression=maven.home -DforceStdout -q)/lib/ext/maven-build-scanner-jar-with-dependencies.jar"
java -jar $output
```

This will print out a URL to the report. The report will show:

* A timeline of the build, so you can see how effective concurrency is being used.
* A memory chart of the build (see [Memory sampling](#memory-sampling)).
* A pie chart showing the Maven plugins that took the longest.
* A module-by-module breakdown of tasks.
* Links to reports on previous builds.

The release `v2.0.0` above predates memory sampling; to get it, build the jar yourself (`mvn package`) and copy
`target/maven-build-scanner-jar-with-dependencies.jar` instead.

**mvnd** ships its own Maven and does not load extensions from Maven's `lib/ext`. Copy the jar into
`<mvnd-home>/mvn/lib/ext` as well and restart the daemons with `mvnd --stop`.

#### Uninstall

```bash
output="$(mvn help:evaluate -Dexpression=maven.home -DforceStdout -q)/lib/ext/maven-build-scanner-jar-with-dependencies.jar"
rm -f $output
```

### Alternative 2: Install using Extension mechanism and docker

Install the following:

* Java
* Maven
* Docker

Clone the github repository and run
```bash
mvn install
```

to build the project and install into your local ```.m2``` diretory.

Create a file ```.mvn/extensions.xml``` in the project you want to analyze:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<extensions>
    <extension>
        <groupId>com.intuit</groupId>
        <artifactId>maven-build-scanner</artifactId>
        <version>2.0.0-SNAPSHOT</version>
    </extension>
</extensions>
```

```bash
# Create your first scan:
mvn install
```

Use docker to launch the server:

```bash
# Create your first scan:
docker-compose up -d
```

This will print launch the server listening on port `3000. The report will show:

* A timeline of the build, so you can see how effective concurrency is being used.
* A memory chart of the build (see [Memory sampling](#memory-sampling)).
* A pie chart showing the Maven plugins that took the longest.
* A module-by-module breakdown of tasks.
* Links to reports on previous builds.

Note: Maven looks for `.mvn/extensions.xml` from the project directory upwards. A `~/.mvn/extensions.xml` therefore
applies to every project below your home directory that has no `.mvn` of its own.

#### Uninstall

- Remove the entry in the `extensions.xml`
- Remove the docker container:

```bash
docker compose stop && docker compose rm
```

## Deleting builds

Hovering over a group or a project in the sidebar shows a trash icon. After confirming the dialog, the server deletes
all builds of that group or project, including their files in `~/.mvn/scans`. This cannot be undone. The server
listens on `127.0.0.1` only (see `docker-compose.yml`), so nobody else on the network can delete your scans.

## Skipping builds by goal

Formatting or help runs (e.g. `spotless:apply` triggered by an IDE or a tool after each change) say nothing about build
performance, add a project to the sidebar for every module they touch, and are slowed down by the scanner. Builds whose
goals are **all** listed in `~/.mvn/scans/build-scanner.properties` are not recorded:

```properties
# comma-separated, * matches anything
ignoredGoals=spotless:apply,help:*,dependency:*
```

A build with `spotless:apply verify` is still recorded. The file is read at the start of every build, so changes apply to
the next build, also in a running mvnd daemon. A skipped build logs
`Maven build scanner: build not recorded, all goals [...] match ignoredGoals=...`. Skipped builds are never written, so
an overly broad pattern loses data; already recorded builds are not affected.

## Memory sampling

Parallel builds (`-T`, mvnd's default of cores − 1 threads, surefire/failsafe `forkCount`) can run out of memory and
start swapping, which makes a build *slower* than a sequential one. To make this visible, the extension samples once
per second while the build runs:

| Value | Source | Platforms |
|---|---|---|
| Heap used by the Maven JVM (with mvnd: the daemon) | JMX `MemoryMXBean` | all |
| Number and resident memory (RSS) of forked processes, e.g. test JVMs | `ProcessHandle.descendants()` + `/proc/<pid>/status` | Linux |
| Available memory (`MemAvailable`), swap used, load average | `/proc/meminfo`, `/proc/loadavg` | Linux |

Values that cannot be measured on a platform are stored as `-1` and shown as gaps in the chart. The samples are
stored in the session profile (`memorySamples`), together with the `launcher` (`mvn` or `mvnd`), shown as a badge
next to the build.

Requirements: the extension is compiled for **Java 21**, so Maven (or mvnd) has to run on Java 21 or newer.
