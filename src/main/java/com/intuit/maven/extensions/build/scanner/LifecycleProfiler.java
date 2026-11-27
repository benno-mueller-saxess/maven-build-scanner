package com.intuit.maven.extensions.build.scanner;

import static java.lang.System.currentTimeMillis;

import com.intuit.maven.extensions.build.scanner.infra.DataWriter;
import com.intuit.maven.extensions.build.scanner.infra.DiskDataWriter;
import com.intuit.maven.extensions.build.scanner.infra.IgnoredGoals;
import com.intuit.maven.extensions.build.scanner.model.*;
import java.io.File;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.inject.Named;
import javax.inject.Singleton;
import org.apache.maven.eventspy.AbstractEventSpy;
import org.apache.maven.execution.ExecutionEvent;
import org.apache.maven.execution.MavenExecutionRequest;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.execution.ProjectDependencyGraph;
import org.apache.maven.plugin.MojoExecution;
import org.apache.maven.project.MavenProject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Named
@Singleton
public class LifecycleProfiler extends AbstractEventSpy {
  private static final Logger LOGGER = LoggerFactory.getLogger(LifecycleProfiler.class.getName());
  private final AtomicInteger threadIndexGenerator = new AtomicInteger();
  private final ThreadLocal<Integer> threadIndex =
      ThreadLocal.withInitial(threadIndexGenerator::incrementAndGet);
  private final Function<SessionProfile, DataWriter> dataStorageFactory;
  private DataWriter dataWriter;
  private SessionProfile sessionProfile;
  private long lastCheckPoint = currentTimeMillis();
  private final MemorySampler memorySampler = new MemorySampler();
  private final Supplier<IgnoredGoals> ignoredGoals;
  private boolean recording;

  public LifecycleProfiler() {
    this(DiskDataWriter::new, () -> IgnoredGoals.load(IgnoredGoals.CONFIG));
  }

  LifecycleProfiler(Function<SessionProfile, DataWriter> dataStorageFactory) {
    this(dataStorageFactory, () -> IgnoredGoals.parse(null));
  }

  LifecycleProfiler(
      Function<SessionProfile, DataWriter> dataStorageFactory,
      Supplier<IgnoredGoals> ignoredGoals) {
    this.dataStorageFactory = dataStorageFactory;
    this.ignoredGoals = ignoredGoals;
  }

  private boolean shouldRecord(List<String> goals) {
    IgnoredGoals ignored = ignoredGoals.get();
    if (ignored.ignores(goals)) {
      LOGGER.info(
          "Maven build scanner: build not recorded, all goals {} match ignoredGoals={} in {}",
          goals,
          ignored,
          IgnoredGoals.CONFIG);
      return false;
    }
    return true;
  }

  private static Project project(MavenProject mavenProject) {
    return new Project(
        mavenProject.getGroupId(), mavenProject.getArtifactId(), mavenProject.getVersion());
  }

  @Override
  public void init(Context context) {}

  private static String hostname() {
    try {
      return InetAddress.getLocalHost().getHostName();
    } catch (UnknownHostException e) {
      return "unknown";
    }
  }

  @Override
  public synchronized void onEvent(Object event) {

    if (event instanceof ExecutionEvent) {
      ExecutionEvent executionEvent = (ExecutionEvent) event;
      MavenProject mavenProject = executionEvent.getProject();

      if (executionEvent.getType() == ExecutionEvent.Type.SessionStarted) {
        recording = shouldRecord(executionEvent.getSession().getGoals());
      }
      if (!recording) {
        return;
      }

      switch (executionEvent.getType()) {
        case SessionStarted:
          {
            MavenSession session = executionEvent.getSession();
            // TODO its rather nice having the report based on the first project run, rather than
            // the top-level project
            // as that indicates quite a different build occurring
            Project project = project(mavenProject);
            String tag = GitBranch.of(mavenProject.getBasedir());

            sessionProfile =
                new SessionProfile(
                    UUID.randomUUID().toString(),
                    project,
                    command(session.getRequest()),
                    hostname(),
                    System.getProperty("user.name"),
                    session.getGoals(),
                    tag,
                    new LinkedList<>(),
                    0,
                    0,
                    0,
                    Status.PENDING,
                    MemorySampler.launcher(),
                    new CopyOnWriteArrayList<>());
            sessionProfile.setStartTime(currentTimeMillis());
            memorySampler.start(sessionProfile.getMemorySamples());

            LOGGER.info(
                "Creating Maven build scanner session profile "
                    + sessionProfile.getProject().getId()
                    + "#"
                    + sessionProfile.getId());

            ProjectDependencyGraph projectDependencyGraph = session.getProjectDependencyGraph();
            List<MavenProject> sortedProjects = projectDependencyGraph.getSortedProjects();
            sortedProjects.forEach(dependency -> {
              Project childProject =
                  new Project(
                      dependency.getGroupId(), dependency.getArtifactId(), dependency.getVersion());
              sessionProfile.addProjectProfile(
                  new ProjectProfile(childProject, new ArrayList<>(), Status.PENDING, 0, 0, 0));
            });

            dataWriter = dataStorageFactory.apply(sessionProfile);
            dataWriter.open();
            break;
          }
        case SessionEnded:
          {
            MavenSession session = executionEvent.getSession();
            sessionProfile.setEndTime(currentTimeMillis());
            memorySampler.stop();
            // a final sample guarantees at least one, even for builds shorter than the interval
            sessionProfile.getMemorySamples().add(memorySampler.sample());

            if (session.getResult().hasExceptions()) {
              sessionProfile.setStatus(Status.FAILED);
            } else {
              sessionProfile.setStatus(Status.SUCCEEDED);
            }

            dataWriter.close();

            String mavenHome = session.getSystemProperties().getProperty("maven.home");

            LOGGER.info("To view your build scan, start-up the server:");
            LOGGER.info(
                "java -jar {}",
                mavenHome
                    + File.separator
                    + "lib"
                    + File.separator
                    + "ext"
                    + File.separator
                    + "maven-build-scanner-jar-with-dependencies.jar");
            LOGGER.info(
                "Then open http://localhost:3000/?projectId={}&sessionId={}",
                sessionProfile.getProject().getId(),
                sessionProfile.getId());
            break;
          }
        case ProjectStarted:
          {
            sessionProfile
                .getProjectProfile(project(mavenProject))
                .setStartTime(currentTimeMillis());
            break;
          }
        case ProjectSucceeded:
        case ProjectFailed:
          {
            ProjectProfile projectProfile = sessionProfile.getProjectProfile(project(mavenProject));
            projectProfile.setStatus(
                Status.valueOf(executionEvent.getType().name().toUpperCase().substring(7)));
            projectProfile.setEndTime(currentTimeMillis());
            sessionProfile.setEndTime(currentTimeMillis());
            maybeCheckPoint();
            break;
          }
        case MojoStarted:
          {
            Project project = project(mavenProject);
            MojoExecution mojoExecution = executionEvent.getMojoExecution();

            ProjectProfile projectProfile = sessionProfile.getProjectProfile(project);
            MojoProfile mojoProfile =
                new MojoProfile(
                    mojo(mojoExecution),
                    mojoExecution.getExecutionId(),
                    mojoExecution.getGoal(),
                    Status.PENDING,
                    threadIndex.get(),
                    0,
                    0,
                    0);
            mojoProfile.setStartTime(currentTimeMillis());

            projectProfile.addMojoProfile(mojoProfile);
            break;
          }
        case MojoSucceeded:
        case MojoFailed:
          {
            Project project = project(mavenProject);
            MojoExecution mojoExecution = executionEvent.getMojoExecution();
            ProjectProfile projectProfile = sessionProfile.getProjectProfile(project);

            MojoProfile mojoProfile =
                projectProfile.getMojoProfile(
                    mojo(mojoExecution), mojoExecution.getExecutionId(), mojoExecution.getGoal());
            mojoProfile.setEndTime(currentTimeMillis());
            mojoProfile.setStatus(
                Status.valueOf(executionEvent.getType().name().toUpperCase().substring(4)));
          }
          break;
      }
    }
  }

  private void maybeCheckPoint() {
    if (currentTimeMillis() - lastCheckPoint > 30_0000) {
      LOGGER.info("Requesting check-point");
      dataWriter.checkPoint();
      lastCheckPoint = currentTimeMillis();
    }
  }

  private String command(MavenExecutionRequest request) {
    List<String> out = new ArrayList<>();

    out.add(MemorySampler.launcher());

    out.add("-s " + request.getUserSettingsFile());

    out.add("-T " + request.getDegreeOfConcurrency());

    request.getActiveProfiles().stream().map(profile -> "-P" + profile).forEach(out::add);

    request.getUserProperties().entrySet().stream()
        .map(entry -> "-D" + entry.getKey() + "=" + entry.getValue())
        .forEach(out::add);

    out.addAll(request.getGoals());

    return String.join(" ", out);
  }

  private Mojo mojo(MojoExecution mojoExecution) {
    return new Mojo(
        mojoExecution.getGroupId(), mojoExecution.getArtifactId(), mojoExecution.getVersion());
  }
}
