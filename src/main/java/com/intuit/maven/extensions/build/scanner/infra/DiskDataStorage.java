package com.intuit.maven.extensions.build.scanner.infra;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.intuit.maven.extensions.build.scanner.model.Project;
import com.intuit.maven.extensions.build.scanner.model.ProjectSummary;
import com.intuit.maven.extensions.build.scanner.model.SessionProfile;
import com.intuit.maven.extensions.build.scanner.model.SessionSummary;
import java.io.File;
import java.io.IOException;
import java.util.LinkedList;
import java.util.List;
import java.util.function.BiPredicate;
import lombok.SneakyThrows;

public class DiskDataStorage {
  private static final String RESULTS =
      System.getProperty("user.home") + File.separator + ".mvn" + File.separator + "scans";
  private static final String SESSION_SUMMARIES = RESULTS + File.separator + "session-summaries";
  private static final String PROJECT_SUMMARIES = RESULTS + File.separator + "project-summaries";
  private static final String SESSION_PROFILES = RESULTS + File.separator + "session-profiles";
  private static final ObjectMapper MAPPER =
      new ObjectMapper().configure(SerializationFeature.FAIL_ON_EMPTY_BEANS, false);

  void open() {
    new File(SESSION_PROFILES).mkdirs();
    new File(PROJECT_SUMMARIES).mkdirs();
    new File(SESSION_SUMMARIES).mkdirs();
  }

  @SneakyThrows
  void updateProjectSummary(Project project, SessionProfile sessionProfile) {
    String path =
        PROJECT_SUMMARIES
            + File.separator
            + project.getGroupId()
            + "-"
            + project.getArtifactId()
            + ".json";
    MAPPER.writeValue(
        new File(path),
        new ProjectSummary(
            project.getGroupId(), project.getArtifactId(), getSessionSummary(sessionProfile)));
  }

  private SessionSummary getSessionSummary(SessionProfile sessionProfile) {
    return new SessionSummary(
        sessionProfile.getId(),
        sessionProfile.getProject(),
        sessionProfile.getStartTime(),
        sessionProfile.getDuration(),
        sessionProfile.getBranch(),
        sessionProfile.getUsername(),
        sessionProfile.getGoals(),
        sessionProfile.getHostname(),
        sessionProfile.getStatus());
  }

  @SneakyThrows
  void updateSessionSummary(SessionProfile sessionProfile) {
    String path = SESSION_SUMMARIES + File.separator + sessionProfile.getId() + ".json";
    MAPPER.writeValue(new File(path), getSessionSummary(sessionProfile));
  }

  @SneakyThrows
  void updateSessionProfile(SessionProfile sessionProfile) {
    String path = SESSION_PROFILES + File.separator + sessionProfile.getId() + ".json";
    MAPPER.writeValue(new File(path), sessionProfile);
  }

  public List<ProjectSummary> listProjectSummaries() {
    return readAll(new File(PROJECT_SUMMARIES), ProjectSummary.class);
  }

  public List<SessionSummary> listSessionSummaries(String groupId, String artifactId) {
    List<SessionSummary> items = new LinkedList<>();
    for (SessionSummary item : readAll(new File(SESSION_SUMMARIES), SessionSummary.class)) {
      if (item.getProject().getGroupId().equals(groupId)
          && item.getProject().getArtifactId().equals(artifactId)) {
        items.add(item);
      }
    }
    return items;
  }

  /**
   * Skips files that cannot be parsed, e.g. empty ones left behind by an interrupted build, so a
   * single broken file does not make the whole list fail.
   */
  static <T> List<T> readAll(final File directory, final Class<T> type) {
    final List<T> items = new LinkedList<>();
    final File[] files = directory.listFiles();
    if (files == null) {
      return items;
    }
    for (final File file : files) {
      try {
        items.add(MAPPER.readValue(file, type));
      } catch (IOException e) {
        System.err.println("Skipping unreadable scan file " + file + ": " + e.getMessage());
      }
    }
    return items;
  }

  public int deleteGroup(final String groupId) {
    return deleteGroup(new File(RESULTS), groupId);
  }

  public int deleteProject(final String groupId, final String artifactId) {
    return deleteProject(new File(RESULTS), groupId, artifactId);
  }

  static int deleteGroup(final File results, final String groupId) {
    return delete(results, (group, artifact) -> groupId.equals(group));
  }

  static int deleteProject(final File results, final String groupId, final String artifactId) {
    return delete(
        results, (group, artifact) -> groupId.equals(group) && artifactId.equals(artifact));
  }

  /**
   * Deletes summaries and profiles of all builds whose project matches, plus the matching project
   * summaries. File names come from the stored ids, never from the request.
   *
   * @return number of deleted builds
   */
  private static int delete(
      final File results, final BiPredicate<String, String> matchesGroupAndArtifact) {
    final File sessionSummaries = new File(results, "session-summaries");
    final File sessionProfiles = new File(results, "session-profiles");
    int deletedBuilds = 0;
    for (final File file : filesIn(sessionSummaries)) {
      final SessionSummary summary = readOrNull(file, SessionSummary.class);
      if (summary != null
          && matchesGroupAndArtifact.test(
              summary.getProject().getGroupId(), summary.getProject().getArtifactId())) {
        new File(sessionProfiles, summary.getId() + ".json").delete();
        file.delete();
        deletedBuilds++;
      }
    }
    for (final File file : filesIn(new File(results, "project-summaries"))) {
      final ProjectSummary summary = readOrNull(file, ProjectSummary.class);
      if (summary != null
          && matchesGroupAndArtifact.test(summary.getGroupId(), summary.getArtifactId())) {
        file.delete();
      }
    }
    return deletedBuilds;
  }

  private static File[] filesIn(final File directory) {
    final File[] files = directory.listFiles();
    return files == null ? new File[0] : files;
  }

  private static <T> T readOrNull(final File file, final Class<T> type) {
    try {
      return MAPPER.readValue(file, type);
    } catch (IOException e) {
      return null;
    }
  }

  @SneakyThrows
  public SessionProfile getSessionProfile(String id) {
    return MAPPER.readValue(
        new File(SESSION_PROFILES + File.separator + id + ".json"), SessionProfile.class);
  }
}
