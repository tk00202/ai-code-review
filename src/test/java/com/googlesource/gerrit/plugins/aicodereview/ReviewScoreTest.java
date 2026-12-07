package com.googlesource.gerrit.plugins.aicodereview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class ReviewScoreTest {
  @Test
  public void voteIsTheLowestScoreRounded() {
    assertEquals(
        -1, (int) PatchSetReviewer.computeReviewScore(List.of(1.0, -0.6), false, 0, -1, 1));
    assertEquals(0, (int) PatchSetReviewer.computeReviewScore(List.of(0.4, -0.2), false, 1, -1, 1));
  }

  @Test
  public void noScoreVoteIsUsedWhenNothingIsLeft() {
    assertEquals(0, (int) PatchSetReviewer.computeReviewScore(List.of(), false, 0, -1, 1));
    assertEquals(1, (int) PatchSetReviewer.computeReviewScore(List.of(), false, 1, -1, 1));
  }

  @Test
  public void noScoreVoteStaysInThePermittedRange() {
    assertEquals(1, (int) PatchSetReviewer.computeReviewScore(List.of(), false, 2, -1, 1));
    assertEquals(-1, (int) PatchSetReviewer.computeReviewScore(List.of(), false, -5, -1, 1));
  }

  @Test
  public void replyToCommentsDoesNotVoteWithoutScores() {
    assertNull(PatchSetReviewer.computeReviewScore(List.of(), true, 1, -1, 1));
  }

  @Test
  public void lastPatchSetReviewDoesNotVote() {
    assertTrue(PatchSetReviewer.isVoteCast(true, false));
    assertFalse(PatchSetReviewer.isVoteCast(true, true));
    assertFalse(PatchSetReviewer.isVoteCast(false, false));
  }

  @Test
  public void timeoutsAreToldApartFromOtherFailures() {
    assertEquals(
        "message.ai.request.timeout",
        PatchSetReviewer.getFailureMessageKey(new java.net.http.HttpTimeoutException("x")));
    assertEquals(
        "message.ai.request.timeout",
        PatchSetReviewer.getFailureMessageKey(
            new RuntimeException(new java.net.http.HttpConnectTimeoutException("x"))));
    assertEquals(
        "message.ai.request.timeout",
        PatchSetReviewer.getFailureMessageKey(
            new java.util.concurrent.ExecutionException(new java.net.ConnectException("x"))));
    assertEquals(
        "message.ai.request.failed",
        PatchSetReviewer.getFailureMessageKey(new java.io.IOException("HTTP 401")));
    assertEquals(
        "message.ai.request.failed", PatchSetReviewer.getFailureMessageKey(new RuntimeException()));
  }
}
