package com.intuit.maven.extensions.build.scanner.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Memory state at one point in time; sizes in bytes, -1 where the platform cannot tell. */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class MemorySample {
  private long time;

  /** Heap used by the Maven JVM (with mvnd: the daemon). */
  private long heapUsed;

  /** Processes forked by the build, e.g. surefire/failsafe JVMs. */
  private int childProcesses;

  private long childRss;
  private long memAvailable;
  private long swapUsed;
  private double load;
}
