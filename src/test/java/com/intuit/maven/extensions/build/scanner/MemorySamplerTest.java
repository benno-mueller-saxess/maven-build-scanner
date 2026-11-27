package com.intuit.maven.extensions.build.scanner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import com.intuit.maven.extensions.build.scanner.model.MemorySample;
import java.io.File;
import java.io.IOException;
import org.junit.Test;

public class MemorySamplerTest {
  private static final String MEMINFO =
      "MemTotal:       28531200 kB\n"
          + "MemAvailable:    9437184 kB\n"
          + "SwapTotal:      11534336 kB\n"
          + "SwapFree:        5242880 kB\n";
  private static final long KIB = 1024;
  private static final boolean PROC_AVAILABLE = new File("/proc/self/status").exists();

  @Test
  public void kiloBytesReadsValueOfKeyAsBytes() {
    assertEquals(9437184 * KIB, MemorySampler.kiloBytes(MEMINFO, "MemAvailable"));
  }

  @Test
  public void kiloBytesIsMinusOneForMissingKey() {
    assertEquals(-1, MemorySampler.kiloBytes(MEMINFO, "VmRSS"));
  }

  @Test
  public void swapUsedIsTotalMinusFree() {
    assertEquals((11534336 - 5242880) * KIB, MemorySampler.swapUsed(MEMINFO));
  }

  @Test
  public void sampleMeasuresHeapOfOwnJvm() {
    final MemorySample sample = new MemorySampler().sample();

    assertTrue(sample.getHeapUsed() > 0);
    assertTrue(sample.getTime() > 0);
  }

  @Test
  public void sampleCountsForkedChildProcessWithItsMemory()
      throws IOException, InterruptedException {
    assumeTrue("needs /proc (Linux)", PROC_AVAILABLE);
    final Process child = new ProcessBuilder("sleep", "5").start();
    try {
      final MemorySample sample = new MemorySampler().sample();

      assertTrue(sample.getChildProcesses() >= 1);
      assertTrue(sample.getChildRss() > 0);
      assertTrue(sample.getMemAvailable() > 0);
    } finally {
      child.destroy();
      child.waitFor();
    }
  }

  @Test
  public void launcherIsMvndWhenDaemonPropertyIsSet() {
    assertEquals("mvnd", MemorySampler.launcher("/opt/mvnd"));
    assertEquals("mvn", MemorySampler.launcher(null));
  }
}
