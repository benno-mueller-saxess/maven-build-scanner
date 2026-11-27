package com.intuit.maven.extensions.build.scanner.infra;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;

/**
 * Goals whose builds are not recorded, e.g. {@code spotless:apply,help:*}. A build is skipped only
 * when all of its goals are listed, so {@code spotless:apply verify} is still recorded.
 */
public final class IgnoredGoals {
  /** Read at the start of every build, so mvnd daemons pick up changes without a restart. */
  public static final Path CONFIG =
      Paths.get(System.getProperty("user.home"), ".mvn", "scans", "build-scanner.properties");

  private static final String KEY = "ignoredGoals";

  private final List<Pattern> patterns;
  private final String source;

  private IgnoredGoals(final List<Pattern> patterns, final String source) {
    this.patterns = patterns;
    this.source = source;
  }

  /** Reads {@code ignoredGoals} from a properties file; a missing file ignores nothing. */
  public static IgnoredGoals load(final Path propertiesFile) {
    final Properties properties = new Properties();
    try (Reader reader = Files.newBufferedReader(propertiesFile)) {
      properties.load(reader);
    } catch (NoSuchFileException e) {
      return parse(null);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return parse(properties.getProperty(KEY));
  }

  /** Comma-separated goals; {@code *} matches any characters. Null or blank ignores nothing. */
  public static IgnoredGoals parse(final String commaSeparated) {
    if (commaSeparated == null || commaSeparated.isBlank()) {
      return new IgnoredGoals(List.of(), "");
    }
    return new IgnoredGoals(
        Arrays.stream(commaSeparated.split(","))
            .map(String::trim)
            .filter(goal -> !goal.isEmpty())
            .map(goal -> Pattern.compile(Pattern.quote(goal).replace("*", "\\E.*\\Q")))
            .toList(),
        commaSeparated.trim());
  }

  public boolean ignores(final List<String> goals) {
    return !patterns.isEmpty() && !goals.isEmpty() && goals.stream().allMatch(this::isIgnored);
  }

  private boolean isIgnored(final String goal) {
    return patterns.stream().anyMatch(pattern -> pattern.matcher(goal).matches());
  }

  @Override
  public String toString() {
    return source;
  }
}
