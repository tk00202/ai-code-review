// Copyright (C) 2024 The Android Open Source Project
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
// http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.googlesource.gerrit.plugins.aicodereview;

import com.google.inject.Inject;
import com.google.inject.Provider;
import com.googlesource.gerrit.plugins.aicodereview.config.Configuration;
import com.googlesource.gerrit.plugins.aicodereview.data.ChangeSetDataHandler;
import com.googlesource.gerrit.plugins.aicodereview.interfaces.mode.common.client.api.openapi.ChatAIClient;
import com.googlesource.gerrit.plugins.aicodereview.localization.Localizer;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.api.gerrit.GerritChange;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.api.gerrit.GerritClient;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.api.gerrit.GerritClientReview;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.messages.DebugCodeBlocksReview;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.patch.comment.GerritCommentRange;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.api.gerrit.GerritCodeRange;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.api.gerrit.GerritComment;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.api.openai.AIChatReplyItem;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.api.openai.AIChatResponseContent;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.data.ChangeSetData;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.review.ReviewBatch;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class PatchSetReviewer {
  private static final String SPLIT_REVIEW_MSG =
      "Too many changes. Please consider splitting into patches smaller "
          + "than %s lines for review.";

  private final Configuration config;
  private final GerritClient gerritClient;
  private final ChangeSetData changeSetData;
  private final Provider<GerritClientReview> clientReviewProvider;
  @Getter private final ChatAIClient chatAIClient;
  private final Localizer localizer;
  private final DebugCodeBlocksReview debugCodeBlocksReview;

  private GerritCommentRange gerritCommentRange;
  private List<ReviewBatch> reviewBatches;
  private List<GerritComment> commentProperties;
  private List<Double> reviewScores;

  @Inject
  PatchSetReviewer(
      GerritClient gerritClient,
      Configuration config,
      ChangeSetData changeSetData,
      Provider<GerritClientReview> clientReviewProvider,
      ChatAIClient chatAIClient,
      Localizer localizer) {
    this.config = config;
    this.gerritClient = gerritClient;
    this.changeSetData = changeSetData;
    this.clientReviewProvider = clientReviewProvider;
    this.chatAIClient = chatAIClient;
    this.localizer = localizer;
    debugCodeBlocksReview = new DebugCodeBlocksReview(localizer);
  }

  public void review(GerritChange change) throws Exception {
    reviewBatches = new ArrayList<>();
    reviewScores = new ArrayList<>();
    commentProperties = gerritClient.getClientData(change).getCommentProperties();
    gerritCommentRange = new GerritCommentRange(gerritClient, change);
    String patchSet = gerritClient.getPatchSet(change);
    if (patchSet.isEmpty()) {
      log.info("No file to review has been found in the PatchSet");
      return;
    }
    ChangeSetDataHandler.update(config, change, gerritClient, changeSetData, localizer);

    if (changeSetData.shouldRequestAICodeReview()) {
      AIChatResponseContent reviewReply;
      try {
        reviewReply = getReviewReply(change, patchSet);
      } catch (Exception e) {
        reportRequestFailure(change, e);
        throw e;
      }
      log.debug("AIChat response: {}", reviewReply);

      retrieveReviewBatches(reviewReply, change);
    }
    GerritClientReview clientReview = clientReviewProvider.get();
    clientReview.setReview(change, reviewBatches, changeSetData, getReviewScore(change));
    if (config.getAutoResolveFixedComments()
        && !change.getIsCommentEvent()
        && changeSetData.shouldRequestAICodeReview()) {
      resolveFixedComments(clientReview, change);
    }
  }

  /**
   * When the review has been requested with a command, tells in the Change that the AI request has
   * failed: otherwise nothing would be posted at all.
   */
  private void reportRequestFailure(GerritChange change, Exception failure) {
    if (!changeSetData.getForcedReview()) {
      return;
    }
    try {
      changeSetData.setReviewSystemMessage(localizer.getText(getFailureMessageKey(failure)));
      clientReviewProvider.get().setReview(change, new ArrayList<>(), changeSetData, null);
    } catch (Exception e) {
      log.error(
          "Could not report the failure of the AI request on {}", change.getFullChangeId(), e);
    }
  }

  /** The message to post: a timeout (or no connection) is told apart from the other failures. */
  static String getFailureMessageKey(Throwable failure) {
    for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof HttpTimeoutException
          || cause instanceof SocketTimeoutException
          || cause instanceof ConnectException) {
        return "message.ai.request.timeout";
      }
      if (cause.getCause() == cause) {
        break;
      }
    }
    return "message.ai.request.failed";
  }

  private void resolveFixedComments(GerritClientReview clientReview, GerritChange change) {
    try {
      clientReview.updateFixedComments(
          change,
          gerritClient.getClientData(change).getCommentData().getCommentMap().values(),
          changeSetData.getGptAccountId());
    } catch (Exception e) {
      // The review has already been posted: a failure here must not make it fail
      log.error(
          "Error while resolving the fixed comments of change {}", change.getFullChangeId(), e);
    }
  }

  private void setCommentBatchMap(ReviewBatch batchMap, Integer batchID) {
    if (commentProperties != null && batchID < commentProperties.size()) {
      GerritComment commentProperty = commentProperties.get(batchID);
      if (commentProperty != null
          && (commentProperty.getLine() != null || commentProperty.getRange() != null)) {
        String id = commentProperty.getId();
        String filename = commentProperty.getFilename();
        Integer line = commentProperty.getLine();
        GerritCodeRange range = commentProperty.getRange();
        if (range != null) {
          batchMap.setId(id);
          batchMap.setFilename(filename);
          batchMap.setLine(line);
          batchMap.setRange(range);
        }
      }
    }
  }

  private void setPatchSetReviewBatchMap(ReviewBatch batchMap, AIChatReplyItem replyItem) {
    Optional<GerritCodeRange> optGerritCommentRange =
        gerritCommentRange.getGerritCommentRange(replyItem);
    if (optGerritCommentRange.isPresent()) {
      GerritCodeRange gerritCodeRange = optGerritCommentRange.get();
      batchMap.setFilename(replyItem.getFilename());
      batchMap.setLine(gerritCodeRange.getStartLine());
      batchMap.setRange(gerritCodeRange);
    }
  }

  private void retrieveReviewBatches(AIChatResponseContent reviewReply, GerritChange change) {
    if (reviewReply.getMessageContent() != null && !reviewReply.getMessageContent().isEmpty()) {
      reviewBatches.add(new ReviewBatch(reviewReply.getMessageContent()));
      return;
    }
    for (AIChatReplyItem replyItem : reviewReply.getReplies()) {
      String reply = replyItem.getReply();
      Double score = replyItem.getScore();
      boolean isNotNegative = isNotNegativeReply(score);
      boolean isIrrelevant = isIrrelevantReply(replyItem);
      boolean isHidden =
          replyItem.isRepeated() || replyItem.isConflicting() || isIrrelevant || isNotNegative;
      // The vote evaluates the comments that are posted, and the repeated ones even if they are
      // hidden (the issue is still there). The comments hidden by the other filters, as well as the
      // conflicting and irrelevant ones, are not taken into account.
      boolean hiddenByFilters = changeSetData.getReplyFilterEnabled() && isNotNegative;
      if (!replyItem.isConflicting() && !isIrrelevant && !hiddenByFilters && score != null) {
        log.debug("Score added: {}", score);
        reviewScores.add(score);
      }
      if (changeSetData.getReplyFilterEnabled() && isHidden) {
        continue;
      }
      if (changeSetData.getDebugReviewMode()) {
        reply += debugCodeBlocksReview.getDebugCodeBlock(replyItem, isHidden);
      }
      ReviewBatch batchMap = new ReviewBatch(reply);
      if (change.getIsCommentEvent() && replyItem.getId() != null) {
        setCommentBatchMap(batchMap, replyItem.getId());
      } else {
        setPatchSetReviewBatchMap(batchMap, replyItem);
      }
      reviewBatches.add(batchMap);
    }
  }

  private AIChatResponseContent getReviewReply(GerritChange change, String patchSet)
      throws Exception {
    List<String> patchLines = Arrays.asList(patchSet.split("\n"));
    if (patchLines.size() > config.getMaxReviewLines()) {
      log.warn("Patch set too large. Skipping review. changeId: {}", change.getFullChangeId());
      return new AIChatResponseContent(String.format(SPLIT_REVIEW_MSG, config.getMaxReviewLines()));
    }

    return chatAIClient.ask(changeSetData, change, patchSet);
  }

  private Integer getReviewScore(GerritChange change) {
    if (!isVoteCast(config.isVotingEnabled(), changeSetData.getForcedReviewLastPatchSet())) {
      return null;
    }
    return computeReviewScore(
        reviewScores,
        change.getIsCommentEvent(),
        config.getVotingNoScoreVote(),
        changeSetData.getVotingMinScore(),
        changeSetData.getVotingMaxScore());
  }

  /** The review of the last Patch Set only (`/review_last`) never casts a vote. */
  static boolean isVoteCast(boolean votingEnabled, boolean lastPatchSetOnly) {
    return votingEnabled && !lastPatchSetOnly;
  }

  /**
   * The vote is the lowest score, rounded to an integer. When there is no score to evaluate, the
   * vote is {@code noScoreVote} (kept within the permitted range), or none for a reply to comments.
   */
  static Integer computeReviewScore(
      List<Double> scores, boolean isCommentEvent, int noScoreVote, int min, int max) {
    if (scores.isEmpty()) {
      return isCommentEvent ? null : Math.max(min, Math.min(max, noScoreVote));
    }
    return Integer.valueOf((int) Math.round(Collections.min(scores)));
  }

  private boolean isNotNegativeReply(Double score) {
    return score != null
        && config.getFilterNegativeComments()
        && score >= config.getFilterCommentsBelowScore();
  }

  private boolean isIrrelevantReply(AIChatReplyItem replyItem) {
    return config.getFilterRelevantComments()
        && replyItem.getRelevance() != null
        && replyItem.getRelevance() < config.getFilterCommentsRelevanceThreshold();
  }
}
