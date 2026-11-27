package com.intuit.maven.extensions.build.scanner;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Reads the current branch from .git/HEAD, also inside worktrees where .git is a file. */
final class GitBranch {
  static final String NOT_FOUND = "&lt;git not found&gt;";
  private static final String BRANCH_REF = "ref: refs/heads/";
  private static final String GITDIR = "gitdir:";
  private static final int SHORT_SHA_LENGTH = 7;

  private GitBranch() {}

  static String of(final File directory) {
    for (File candidate = directory.getAbsoluteFile();
        candidate != null;
        candidate = candidate.getParentFile()) {
      final File dotGit = new File(candidate, ".git");
      if (dotGit.isDirectory()) {
        return fromHead(new File(dotGit, "HEAD"));
      }
      if (dotGit.isFile()) {
        return fromHead(new File(worktreeGitDir(dotGit, candidate), "HEAD"));
      }
    }
    return NOT_FOUND;
  }

  private static File worktreeGitDir(final File dotGitFile, final File worktree) {
    final File gitDir = new File(firstLine(dotGitFile).substring(GITDIR.length()).trim());
    return gitDir.isAbsolute() ? gitDir : new File(worktree, gitDir.getPath());
  }

  private static String fromHead(final File head) {
    final String line = firstLine(head);
    if (line.startsWith(BRANCH_REF)) {
      return line.substring(BRANCH_REF.length());
    }
    return line.substring(0, Math.min(SHORT_SHA_LENGTH, line.length()));
  }

  private static String firstLine(final File file) {
    try {
      return Files.readAllLines(file.toPath(), StandardCharsets.UTF_8).get(0).trim();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
