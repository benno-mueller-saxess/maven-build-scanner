package com.intuit.maven.extensions.build.scanner;

import com.intuit.maven.extensions.build.scanner.model.MemorySample;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Samples memory of the build every second: Maven heap via JMX, forked processes and system memory
 * via /proc. Only the JMX part works outside Linux; the rest is reported as -1 there.
 */
class MemorySampler {
  private static final long INTERVAL_MILLIS = 1000;
  private static final long KIB = 1024;
  private static final Path MEMINFO = Paths.get("/proc/meminfo");
  private static final Path LOADAVG = Paths.get("/proc/loadavg");

  private ScheduledExecutorService executor;

  static String launcher(final String mvndHome) {
    return mvndHome != null ? "mvnd" : "mvn";
  }

  static String launcher() {
    return launcher(System.getProperty("mvnd.home"));
  }

  void start(final List<MemorySample> samples) {
    executor =
        Executors.newSingleThreadScheduledExecutor(runnable -> {
          final Thread thread = new Thread(runnable, "maven-build-scanner-memory-sampler");
          thread.setDaemon(true);
          return thread;
        });
    executor.scheduleAtFixedRate(
        () -> samples.add(sample()), 0, INTERVAL_MILLIS, TimeUnit.MILLISECONDS);
  }

  void stop() {
    if (executor != null) {
      executor.shutdownNow();
    }
  }

  MemorySample sample() {
    final String meminfo = read(MEMINFO);
    final long[] children = children();
    return new MemorySample(
        System.currentTimeMillis(),
        ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed(),
        (int) children[0],
        children[1],
        kiloBytes(meminfo, "MemAvailable"),
        swapUsed(meminfo),
        load());
  }

  /** Number of descendant processes and the sum of their resident memory. */
  private static long[] children() {
    final long[] countAndRss = {0, 0};
    ProcessHandle.current()
        .descendants()
        .forEach(process -> {
          countAndRss[0]++;
          final long rss =
              kiloBytes(read(Paths.get("/proc", process.pid() + "", "status")), "VmRSS");
          countAndRss[1] += Math.max(rss, 0);
        });
    return countAndRss;
  }

  private static double load() {
    final String loadavg = read(LOADAVG);
    return loadavg.isEmpty() ? -1 : Double.parseDouble(loadavg.split(" ")[0]);
  }

  static long kiloBytes(final String procText, final String key) {
    final Matcher matcher = Pattern.compile("(?m)^" + key + ":\\s+(\\d+) kB").matcher(procText);
    return matcher.find() ? Long.parseLong(matcher.group(1)) * KIB : -1;
  }

  static long swapUsed(final String meminfo) {
    final long total = kiloBytes(meminfo, "SwapTotal");
    final long free = kiloBytes(meminfo, "SwapFree");
    return total < 0 || free < 0 ? -1 : total - free;
  }

  private static String read(final Path path) {
    try {
      return new String(Files.readAllBytes(path));
    } catch (IOException | RuntimeException e) {
      // process already gone or no /proc on this platform
      return "";
    }
  }
}
