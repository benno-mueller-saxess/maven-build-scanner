package com.intuit.maven.extensions.build.scanner;

import static org.junit.Assert.assertEquals;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class GitBranchTest {
  private static final String BRANCH_WITH_SLASHES = "review/benno_mueller/25986/1";
  private static final String SHA = "eed2376aae0123456789abcdef0123456789abcd";

  @Rule public final TemporaryFolder folder = new TemporaryFolder();

  @Test
  public void keepsFullBranchNameIncludingSlashes() throws IOException {
    final File repository = repositoryWithHead("ref: refs/heads/" + BRANCH_WITH_SLASHES);

    assertEquals(BRANCH_WITH_SLASHES, GitBranch.of(repository));
  }

  @Test
  public void findsRepositoryFromModuleSubdirectory() throws IOException {
    final File repository = repositoryWithHead("ref: refs/heads/main");
    final File module = new File(repository, "parent/module");
    module.mkdirs();

    assertEquals("main", GitBranch.of(module));
  }

  @Test
  public void showsShortShaForDetachedHead() throws IOException {
    final File repository = repositoryWithHead(SHA);

    assertEquals("eed2376", GitBranch.of(repository));
  }

  @Test
  public void followsGitFileOfWorktree() throws IOException {
    final File gitDir = folder.newFolder("main-repo", ".git", "worktrees", "perf");
    write(new File(gitDir, "HEAD"), "ref: refs/heads/BMS-7351");
    final File worktree = folder.newFolder("perf");
    write(new File(worktree, ".git"), "gitdir: " + gitDir.getAbsolutePath());

    assertEquals("BMS-7351", GitBranch.of(worktree));
  }

  @Test
  public void reportsMissingRepository() throws IOException {
    assertEquals(GitBranch.NOT_FOUND, GitBranch.of(folder.newFolder("no-git")));
  }

  private File repositoryWithHead(final String head) throws IOException {
    final File repository = folder.newFolder("repo");
    new File(repository, ".git").mkdir();
    write(new File(repository, ".git/HEAD"), head);
    return repository;
  }

  private static void write(final File file, final String content) throws IOException {
    Files.write(file.toPath(), (content + "\n").getBytes(StandardCharsets.UTF_8));
  }
}
