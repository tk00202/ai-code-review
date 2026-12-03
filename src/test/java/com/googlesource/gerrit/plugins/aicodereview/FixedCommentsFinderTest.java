package com.googlesource.gerrit.plugins.aicodereview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gerrit.extensions.common.DiffInfo;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.patch.comment.FixedCommentsFinder;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.api.gerrit.GerritCodeRange;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.api.gerrit.GerritComment;
import com.googlesource.gerrit.plugins.aicodereview.settings.Settings;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class FixedCommentsFinderTest {
  private static final int BOT = 10;
  private static final int USER = 20;

  private static GerritComment comment(
      String id,
      int accountId,
      int patchSet,
      Integer line,
      String inReplyTo,
      boolean unresolved,
      String updated) {
    GerritComment c = new GerritComment();
    GerritComment.Author author = new GerritComment.Author();
    author.setAccountId(accountId);
    c.setAuthor(author);
    c.setId(id);
    c.setPatchSet(patchSet);
    c.setLine(line);
    c.setInReplyTo(inReplyTo);
    c.setUnresolved(unresolved);
    c.setUpdated(updated);
    c.setFilename("a.py");
    return c;
  }

  @Test
  public void unresolvedBotThreadsOfOlderPatchSetsAreFound() {
    List<GerritComment> comments =
        List.of(
            comment("bot-old", BOT, 1, 5, null, true, "2026-01-01 10:00:00"),
            comment("bot-current", BOT, 3, 5, null, true, "2026-01-03 10:00:00"),
            comment("user-root", USER, 1, 7, null, true, "2026-01-01 10:00:00"));

    List<FixedCommentsFinder.Thread> threads =
        FixedCommentsFinder.findUnresolvedBotThreads(comments, BOT, 3);

    assertEquals(1, threads.size());
    assertEquals("bot-old", threads.get(0).root().getId());
  }

  @Test
  public void threadIsResolvedWhenItsLastCommentIs() {
    List<GerritComment> resolved =
        List.of(
            comment("bot", BOT, 1, 5, null, true, "2026-01-01 10:00:00"),
            comment("reply", USER, 1, 5, "bot", false, "2026-01-02 10:00:00"));
    assertTrue(FixedCommentsFinder.findUnresolvedBotThreads(resolved, BOT, 2).isEmpty());

    List<GerritComment> reopened =
        List.of(
            comment("bot", BOT, 1, 5, null, true, "2026-01-01 10:00:00"),
            comment("reply", USER, 1, 5, "bot", false, "2026-01-02 10:00:00"),
            comment("again", USER, 1, 5, "reply", true, "2026-01-03 10:00:00"));
    List<FixedCommentsFinder.Thread> threads =
        FixedCommentsFinder.findUnresolvedBotThreads(reopened, BOT, 2);
    assertEquals(1, threads.size());
    assertEquals("again", threads.get(0).last().getId());
  }

  @Test
  public void patchSetLevelAndFileLevelCommentsAreIgnored() {
    GerritComment patchSetLevel = comment("ps", BOT, 1, null, null, true, "2026-01-01 10:00:00");
    patchSetLevel.setFilename("/PATCHSET_LEVEL");
    GerritComment fileLevel = comment("file", BOT, 1, null, null, true, "2026-01-01 10:00:00");
    assertTrue(
        FixedCommentsFinder.findUnresolvedBotThreads(List.of(patchSetLevel, fileLevel), BOT, 2)
            .isEmpty());
  }

  @Test
  public void rangeIsUsedWhenPresent() {
    GerritComment c = comment("bot", BOT, 1, 9, null, true, "2026-01-01 10:00:00");
    c.setRange(GerritCodeRange.builder().startLine(4).endLine(9).build());
    FixedCommentsFinder.Thread thread =
        FixedCommentsFinder.findUnresolvedBotThreads(List.of(c), BOT, 2).get(0);
    assertEquals(4, thread.startLine());
    assertEquals(9, thread.endLine());
  }

  private static DiffInfo diff(Object... entries) {
    DiffInfo diff = new DiffInfo();
    diff.content = new ArrayList<>();
    for (Object entry : entries) {
      DiffInfo.ContentEntry e = new DiffInfo.ContentEntry();
      if (entry instanceof Integer) {
        e.skip = (Integer) entry;
      } else {
        String[] kinds = ((String) entry).split(":");
        for (String kind : kinds) {
          String[] p = kind.split("=");
          List<String> lines = new ArrayList<>();
          for (int i = 0; i < Integer.parseInt(p[1]); i++) {
            lines.add("x");
          }
          switch (p[0]) {
            case "ab" -> e.ab = lines;
            case "a" -> e.a = lines;
            case "b" -> e.b = lines;
          }
        }
      }
      diff.content.add(e);
    }
    return diff;
  }

  @Test
  public void modifiedOrRemovedLinesAreDetected() {
    // lines 1-4 unchanged, 5-6 replaced by 3 lines, then 3 unchanged lines (7-9)
    DiffInfo diff = diff("ab=4", "a=2:b=3", "ab=3");
    assertTrue(FixedCommentsFinder.isCodeChanged(diff, 5, 5));
    assertTrue(FixedCommentsFinder.isCodeChanged(diff, 6, 6));
    assertTrue(FixedCommentsFinder.isCodeChanged(diff, 3, 5));
    assertFalse(FixedCommentsFinder.isCodeChanged(diff, 4, 4));
    assertFalse(FixedCommentsFinder.isCodeChanged(diff, 7, 9));
  }

  @Test
  public void skippedAndUnchangedCodeIsNotChanged() {
    DiffInfo diff = diff(100, "a=1", "ab=2");
    assertFalse(FixedCommentsFinder.isCodeChanged(diff, 10, 20));
    assertTrue(FixedCommentsFinder.isCodeChanged(diff, 101, 101));
    assertFalse(FixedCommentsFinder.isCodeChanged(null, 1, 1));
  }

  @Test
  public void insertionInsideTheRangeIsAChange() {
    DiffInfo diff = diff("ab=5", "b=2", "ab=5");
    assertTrue(FixedCommentsFinder.isCodeChanged(diff, 3, 8));
    assertFalse(FixedCommentsFinder.isCodeChanged(diff, 1, 5));
    assertFalse(FixedCommentsFinder.isCodeChanged(diff, 6, 9));
  }

  @Test
  public void threadsResolvedByTheBotAreFound() {
    GerritComment root = comment("bot", BOT, 1, 5, null, true, "2026-01-01 10:00:00");
    GerritComment done = comment("done", BOT, 2, 5, "bot", false, "2026-01-02 10:00:00");
    done.setMessage("Done");
    done.setTag(Settings.GERRIT_TAG_FIXED);

    List<FixedCommentsFinder.Thread> threads =
        FixedCommentsFinder.findAutoResolvedThreads(List.of(root, done), BOT, 3);
    assertEquals(1, threads.size());
    assertEquals("done", threads.get(0).last().getId());

    // Not yet reviewed after the Patch Set of the resolution
    assertTrue(FixedCommentsFinder.findAutoResolvedThreads(List.of(root, done), BOT, 2).isEmpty());
  }

  @Test
  public void threadsResolvedByAPersonAreNotReopened() {
    GerritComment root = comment("bot", BOT, 1, 5, null, true, "2026-01-01 10:00:00");
    GerritComment done = comment("done", USER, 2, 5, "bot", false, "2026-01-02 10:00:00");
    done.setMessage("Done");
    assertTrue(FixedCommentsFinder.findAutoResolvedThreads(List.of(root, done), BOT, 3).isEmpty());

    // Resolved at posting time, without any reply
    GerritComment resolvedRoot = comment("r", BOT, 1, 5, null, false, "2026-01-01 10:00:00");
    assertTrue(
        FixedCommentsFinder.findAutoResolvedThreads(List.of(resolvedRoot), BOT, 3).isEmpty());
  }

  @Test
  public void aReopenedThreadIsNotAutoResolved() {
    GerritComment root = comment("bot", BOT, 1, 5, null, true, "2026-01-01 10:00:00");
    GerritComment done = comment("done", BOT, 2, 5, "bot", false, "2026-01-02 10:00:00");
    done.setMessage("Done");
    done.setTag(Settings.GERRIT_TAG_FIXED);
    GerritComment reopened = comment("re", BOT, 3, 5, "done", true, "2026-01-03 10:00:00");
    reopened.setMessage(Settings.GERRIT_MESSAGE_REOPENED);

    assertTrue(
        FixedCommentsFinder.findAutoResolvedThreads(List.of(root, done, reopened), BOT, 4)
            .isEmpty());
    assertEquals(
        1,
        FixedCommentsFinder.findUnresolvedBotThreads(List.of(root, done, reopened), BOT, 4).size());
  }

  @Test
  public void modifiedFileIsDetected() {
    assertTrue(FixedCommentsFinder.isFileChanged(diff("ab=3", "a=1:b=1")));
    assertTrue(FixedCommentsFinder.isFileChanged(diff("b=2")));
    assertFalse(FixedCommentsFinder.isFileChanged(diff("ab=3", 50)));
    assertFalse(FixedCommentsFinder.isFileChanged(null));
  }
}
