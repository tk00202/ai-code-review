package com.googlesource.gerrit.plugins.aicodereview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.googlesource.gerrit.plugins.aicodereview.config.Configuration;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.patch.code.InlineCode;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.patch.diff.FileDiffProcessed;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.api.gerrit.GerritCodeRange;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.api.gerrit.GerritPatchSetFileDiff;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.api.openai.AIChatReplyItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import org.mockito.Mockito;

/**
 * The commit message can be commented inline: the AI reviews it without the header (Parent, Author
 * ...) and the empty lines, but the comment must be placed at the line it has in Gerrit.
 */
public class CommitMessageInlineTest {
  private static final List<String> COMMIT_MSG =
      List.of(
          "Parent:     621981a6 (Test Parent Commit Message)", // 1
          "Author:     Test <test@example.com>", // 2
          "AuthorDate: 2023-11-21 17:11:13 +0100", // 3
          "Commit:     Test <test@example.com>", // 4
          "CommitDate: 2023-11-21 17:11:13 +0100", // 5
          "", // 6
          "Test Commit Message", // 7
          "", // 8
          "A detailed description of the change", // 9
          "", // 10
          "Change-Id: I29db51c5afff6fec640b653ed974e9bd6b93b511", // 11
          "");

  private FileDiffProcessed process() {
    GerritPatchSetFileDiff.Content content = new GerritPatchSetFileDiff.Content();
    content.b = new ArrayList<>(COMMIT_MSG);
    GerritPatchSetFileDiff diff = new GerritPatchSetFileDiff();
    diff.setContent(List.of(content));
    return new FileDiffProcessed(Mockito.mock(Configuration.class), true, diff);
  }

  @Test
  public void aiDoesNotReceiveTheHeader() {
    String reviewed = process().getReviewDiffContent().get(0).getB();
    assertEquals("Test Commit Message\nA detailed description of the change", reviewed);
    assertFalse(reviewed.contains("Parent:"));
  }

  @Test
  public void commentIsPlacedAtTheLineOfTheCommitMessageFile() {
    AIChatReplyItem reply = new AIChatReplyItem();
    reply.setFilename("/COMMIT_MSG");
    reply.setCodeSnippet("A detailed description of the change");
    reply.setLineNumber(2);

    Optional<GerritCodeRange> range = new InlineCode(process()).findCommentRange(reply);

    assertTrue(range.isPresent());
    assertEquals(9, range.get().startLine);
    assertEquals(9, range.get().endLine);
  }
}
