package com.intuit.maven.extensions.build.scanner.infra;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class IgnoredGoalsTest {
  private static final IgnoredGoals FORMATTING_AND_HELP =
      IgnoredGoals.parse(" spotless:apply , help:* ");

  @Rule public final TemporaryFolder folder = new TemporaryFolder();

  @Test
  public void ignoresBuildWhoseOnlyGoalIsListed() {
    assertTrue(FORMATTING_AND_HELP.ignores(List.of("spotless:apply")));
  }

  @Test
  public void wildcardMatchesAnyGoalOfPlugin() {
    assertTrue(FORMATTING_AND_HELP.ignores(List.of("help:effective-pom")));
  }

  @Test
  public void keepsBuildWithAnyUnlistedGoal() {
    assertFalse(FORMATTING_AND_HELP.ignores(List.of("spotless:apply", "verify")));
  }

  @Test
  public void keepsEverythingWithoutConfiguration() {
    assertFalse(IgnoredGoals.parse(null).ignores(List.of("spotless:apply")));
    assertFalse(IgnoredGoals.parse("").ignores(List.of("spotless:apply")));
  }

  @Test
  public void loadReadsGoalsFromPropertiesFile() throws IOException {
    final File config = folder.newFile("build-scanner.properties");
    Files.writeString(config.toPath(), "# formatting runs\nignoredGoals=spotless:apply\n");

    assertTrue(IgnoredGoals.load(config.toPath()).ignores(List.of("spotless:apply")));
  }

  @Test
  public void loadWithoutFileIgnoresNothing() {
    final File missing = new File(folder.getRoot(), "missing.properties");

    assertFalse(IgnoredGoals.load(missing.toPath()).ignores(List.of("spotless:apply")));
  }

  @Test
  public void keepsBuildWithoutGoals() {
    assertFalse(FORMATTING_AND_HELP.ignores(List.of()));
  }
}
