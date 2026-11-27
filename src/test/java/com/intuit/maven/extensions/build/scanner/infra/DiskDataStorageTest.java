package com.intuit.maven.extensions.build.scanner.infra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.intuit.maven.extensions.build.scanner.model.Project;
import com.intuit.maven.extensions.build.scanner.model.ProjectSummary;
import com.intuit.maven.extensions.build.scanner.model.SessionSummary;
import com.intuit.maven.extensions.build.scanner.model.Status;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class DiskDataStorageTest {
  private static final Project PROJECT = new Project("com.example", "example", "1.0");
  private static final String DELETED_GROUP = "com.deleted";
  private static final String KEPT_GROUP = "com.kept";
  private static final String ARTIFACT = "app";
  private static final String DELETED_ARTIFACT = "formatted-module";

  @Rule public final TemporaryFolder folder = new TemporaryFolder();

  @Test
  public void readAllSkipsEmptyFileLeftByInterruptedBuild() throws IOException {
    writeJson("valid.json", PROJECT);
    folder.newFile("empty.json");

    final List<Project> projects = DiskDataStorage.readAll(folder.getRoot(), Project.class);

    assertEquals(Collections.singletonList(PROJECT), projects);
  }

  @Test
  public void readAllReturnsEmptyListForMissingDirectory() {
    final File missingDirectory = new File(folder.getRoot(), "missing");

    final List<Project> projects = DiskDataStorage.readAll(missingDirectory, Project.class);

    assertTrue(projects.isEmpty());
  }

  @Test
  public void deleteGroupRemovesAllFilesOfThatGroupOnly() throws IOException {
    writeBuild("deleted-build", DELETED_GROUP);
    writeBuild("kept-build", KEPT_GROUP);

    final int deletedBuilds = DiskDataStorage.deleteGroup(folder.getRoot(), DELETED_GROUP);

    assertEquals(1, deletedBuilds);
    assertEquals(List.of("kept-build.json"), fileNames("session-summaries"));
    assertEquals(List.of("kept-build.json"), fileNames("session-profiles"));
    assertEquals(List.of(KEPT_GROUP + "-" + ARTIFACT + ".json"), fileNames("project-summaries"));
  }

  @Test
  public void deleteProjectRemovesOnlyThatProjectOfTheGroup() throws IOException {
    writeBuild("deleted-build", KEPT_GROUP, DELETED_ARTIFACT);
    writeBuild("kept-build", KEPT_GROUP, ARTIFACT);

    final int deletedBuilds =
        DiskDataStorage.deleteProject(folder.getRoot(), KEPT_GROUP, DELETED_ARTIFACT);

    assertEquals(1, deletedBuilds);
    assertEquals(List.of("kept-build.json"), fileNames("session-summaries"));
    assertEquals(List.of("kept-build.json"), fileNames("session-profiles"));
    assertEquals(List.of(KEPT_GROUP + "-" + ARTIFACT + ".json"), fileNames("project-summaries"));
  }

  private void writeBuild(final String sessionId, final String groupId) throws IOException {
    writeBuild(sessionId, groupId, ARTIFACT);
  }

  private void writeBuild(final String sessionId, final String groupId, final String artifactId)
      throws IOException {
    final SessionSummary summary =
        new SessionSummary(
            sessionId,
            new Project(groupId, artifactId, "1"),
            0,
            0,
            "main",
            "dev",
            List.of("install"),
            "host",
            Status.SUCCEEDED);
    writeJson("session-summaries/" + sessionId + ".json", summary);
    writeJson("session-profiles/" + sessionId + ".json", summary);
    writeJson(
        "project-summaries/" + groupId + "-" + artifactId + ".json",
        new ProjectSummary(groupId, artifactId, summary));
  }

  private List<String> fileNames(final String directory) {
    return Arrays.stream(new File(folder.getRoot(), directory).list()).sorted().toList();
  }

  private void writeJson(final String fileName, final Object value) throws IOException {
    final File file = new File(folder.getRoot(), fileName);
    file.getParentFile().mkdirs();
    new ObjectMapper().writeValue(file, value);
  }
}
