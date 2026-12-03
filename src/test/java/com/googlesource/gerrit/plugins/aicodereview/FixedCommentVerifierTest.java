package com.googlesource.gerrit.plugins.aicodereview;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gerrit.extensions.common.DiffInfo;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.patch.comment.FixedCommentVerifier;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.api.gerrit.GerritComment;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class FixedCommentVerifierTest {
  @Test
  public void onlyAnAnswerStartingWithFixedCounts() {
    assertTrue(FixedCommentVerifier.isFixedAnswer("FIXED"));
    assertTrue(FixedCommentVerifier.isFixedAnswer("  fixed.\n"));
    assertTrue(FixedCommentVerifier.isFixedAnswer("**FIXED**"));
    assertFalse(FixedCommentVerifier.isFixedAnswer("NOT_FIXED"));
    assertFalse(FixedCommentVerifier.isFixedAnswer("Not fixed"));
    assertFalse(FixedCommentVerifier.isFixedAnswer("The issue is fixed"));
    assertFalse(FixedCommentVerifier.isFixedAnswer("FIXEDUP"));
    assertFalse(FixedCommentVerifier.isFixedAnswer(""));
    assertFalse(FixedCommentVerifier.isFixedAnswer(null));
  }

  @Test
  public void promptContainsTheCommentAndTheChanges() {
    DiffInfo.ContentEntry same = new DiffInfo.ContentEntry();
    same.ab = new ArrayList<>(List.of("def f(x):", "    return x.value"));
    DiffInfo.ContentEntry changed = new DiffInfo.ContentEntry();
    changed.a = new ArrayList<>(List.of("    return x.value"));
    changed.b = new ArrayList<>(List.of("    return x.value if x else None"));
    DiffInfo diff = new DiffInfo();
    diff.content = List.of(same, changed);
    GerritComment root = new GerritComment();
    root.setFilename("a.py");
    root.setMessage("x can be None here");

    String prompt = FixedCommentVerifier.buildUserPrompt(root, 2, 2, diff);

    assertTrue(prompt.contains("File: a.py"));
    assertTrue(prompt.contains("lines 2-2"));
    assertTrue(prompt.contains("x can be None here"));
    assertTrue(prompt.contains("    1   def f(x):"));
    assertTrue(prompt.contains("    3 -     return x.value"));
    assertTrue(prompt.contains("      +     return x.value if x else None"));
  }

  @Test
  public void onlyAnAnswerStartingWithReopenReopens() {
    assertTrue(FixedCommentVerifier.isReopenAnswer("REOPEN"));
    assertTrue(FixedCommentVerifier.isReopenAnswer(" reopen\n"));
    assertFalse(FixedCommentVerifier.isReopenAnswer("KEEP"));
    assertFalse(FixedCommentVerifier.isReopenAnswer("Do not reopen"));
    assertFalse(FixedCommentVerifier.isReopenAnswer("REOPENED?"));
    assertFalse(FixedCommentVerifier.isReopenAnswer(null));
  }
}
