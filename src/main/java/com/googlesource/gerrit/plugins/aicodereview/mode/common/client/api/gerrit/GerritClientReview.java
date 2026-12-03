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

package com.googlesource.gerrit.plugins.aicodereview.mode.common.client.api.gerrit;

import static com.googlesource.gerrit.plugins.aicodereview.mode.common.client.prompt.MessageSanitizer.sanitizeAIChatMessage;
import static com.googlesource.gerrit.plugins.aicodereview.utils.TextUtils.joinWithDoubleNewLine;

import com.google.common.annotations.VisibleForTesting;
import com.google.common.base.Strings;
import com.google.gerrit.entities.LabelId;
import com.google.gerrit.extensions.api.changes.NotifyHandling;
import com.google.gerrit.extensions.api.changes.ReviewInput;
import com.google.gerrit.extensions.api.changes.ReviewInput.CommentInput;
import com.google.gerrit.extensions.api.changes.ReviewResult;
import com.google.gerrit.extensions.client.Comment;
import com.google.gerrit.extensions.client.ListChangesOption;
import com.google.gerrit.extensions.common.ChangeInfo;
import com.google.gerrit.extensions.common.DiffInfo;
import com.google.gerrit.server.account.AccountCache;
import com.google.gerrit.server.util.ManualRequestContext;
import com.google.inject.Inject;
import com.googlesource.gerrit.plugins.aicodereview.config.Configuration;
import com.googlesource.gerrit.plugins.aicodereview.config.DynamicConfiguration;
import com.googlesource.gerrit.plugins.aicodereview.data.PluginDataHandlerProvider;
import com.googlesource.gerrit.plugins.aicodereview.localization.Localizer;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.api.openai.AIPlainChat;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.messages.DebugCodeBlocksDynamicSettings;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.patch.comment.FixedCommentVerifier;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.patch.comment.FixedCommentsFinder;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.api.gerrit.GerritComment;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.data.ChangeSetData;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.review.ReviewBatch;
import com.googlesource.gerrit.plugins.aicodereview.settings.Settings;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class GerritClientReview extends GerritClientAccount {
  private static final int MAX_FIX_VERIFICATIONS = 20;

  private final PluginDataHandlerProvider pluginDataHandlerProvider;
  private final Localizer localizer;
  private final DebugCodeBlocksDynamicSettings debugCodeBlocksDynamicSettings;

  @VisibleForTesting
  @Inject
  public GerritClientReview(
      Configuration config,
      AccountCache accountCache,
      PluginDataHandlerProvider pluginDataHandlerProvider,
      Localizer localizer) {
    super(config, accountCache);
    this.pluginDataHandlerProvider = pluginDataHandlerProvider;
    this.localizer = localizer;
    debugCodeBlocksDynamicSettings = new DebugCodeBlocksDynamicSettings(localizer);
  }

  public void setReview(
      GerritChange change,
      List<ReviewBatch> reviewBatches,
      ChangeSetData changeSetData,
      Integer reviewScore)
      throws Exception {
    ReviewInput reviewInput = buildReview(reviewBatches, changeSetData, reviewScore);
    if (reviewInput.comments == null && reviewInput.message == null) {
      return;
    }
    try (ManualRequestContext requestContext = config.openRequestContext()) {
      ReviewResult result =
          config
              .getGerritApi()
              .changes()
              .id(
                  change.getProjectName(),
                  change.getBranchNameKey().shortName(),
                  change.getChangeKey().get())
              .current()
              .review(reviewInput);

      if (!Strings.isNullOrEmpty(result.error)) {
        log.error("Review setting failed with status code: {}", result.error);
      }
    }
  }

  /**
   * Keeps the inline comments of the bot up to date with the code:
   *
   * <ul>
   *   <li>an unresolved comment whose code has been modified (or removed) since its Patch Set is
   *       submitted to the AI, which tells whether the issue is fixed: if so, it is resolved by
   *       replying "Done";
   *   <li>a comment that the bot resolved that way is submitted to the AI when its file has been
   *       modified again: if the issue is back, the comment is reopened.
   * </ul>
   *
   * @return the number of comments that have been resolved or reopened
   */
  public int updateFixedComments(
      GerritChange change, Collection<GerritComment> comments, int botAccountId) throws Exception {
    try (ManualRequestContext requestContext = config.openRequestContext()) {
      var changeApi =
          config
              .getGerritApi()
              .changes()
              .id(
                  change.getProjectName(),
                  change.getBranchNameKey().shortName(),
                  change.getChangeKey().get());
      ChangeInfo changeInfo = changeApi.get(ListChangesOption.CURRENT_REVISION);
      int currentPatchSet = changeInfo.revisions.get(changeInfo.currentRevision)._number;
      Configuration.ChatModel model = config.resolveChatModel(config.getDefaultChatModelId());
      if (model == null) {
        log.warn("No model available to verify the fixed comments");
        return 0;
      }
      int[] verifications = {0};

      Map<String, List<CommentInput>> resolutions = new HashMap<>();
      for (FixedCommentsFinder.Thread thread :
          FixedCommentsFinder.findUnresolvedBotThreads(comments, botAccountId, currentPatchSet)) {
        DiffInfo diff = getDiff(changeApi, thread.root(), thread.root().getOneBasedPatchSet());
        if (diff == null
            || !FixedCommentsFinder.isCodeChanged(diff, thread.startLine(), thread.endLine())) {
          continue;
        }
        if (!hasVerificationLeft(verifications)) {
          break;
        }
        if (isAnswer(model, thread, FixedCommentVerifier.buildUserPrompt(diff, thread), true)) {
          addReply(resolutions, thread, Settings.GERRIT_DEFAULT_MESSAGE_DONE, false);
        }
      }

      Map<String, List<CommentInput>> reopenings = new HashMap<>();
      for (FixedCommentsFinder.Thread thread :
          FixedCommentsFinder.findAutoResolvedThreads(comments, botAccountId, currentPatchSet)) {
        DiffInfo diff = getDiff(changeApi, thread.root(), thread.last().getOneBasedPatchSet());
        if (diff == null || !FixedCommentsFinder.isFileChanged(diff)) {
          continue;
        }
        if (!hasVerificationLeft(verifications)) {
          break;
        }
        if (isAnswer(
            model, thread, FixedCommentVerifier.buildReopenUserPrompt(diff, thread), false)) {
          addReply(reopenings, thread, Settings.GERRIT_MESSAGE_REOPENED, true);
        }
      }

      return postReplies(changeApi, resolutions, Settings.GERRIT_TAG_FIXED, "resolved")
          + postReplies(changeApi, reopenings, null, "reopened");
    }
  }

  private static DiffInfo getDiff(
      com.google.gerrit.extensions.api.changes.ChangeApi changeApi,
      GerritComment root,
      int basePatchSet) {
    try {
      return changeApi.current().file(root.getFilename()).diff(String.valueOf(basePatchSet));
    } catch (Exception e) {
      log.info("Could not compare the comment {} with the current Patch Set", root.getId(), e);
      return null;
    }
  }

  private static boolean hasVerificationLeft(int[] verifications) {
    if (verifications[0] >= MAX_FIX_VERIFICATIONS) {
      log.info("Too many comments to verify: the others are left as they are");
      return false;
    }
    verifications[0]++;
    return true;
  }

  private static void addReply(
      Map<String, List<CommentInput>> replies,
      FixedCommentsFinder.Thread thread,
      String message,
      boolean unresolved) {
    GerritComment root = thread.root();
    CommentInput reply = new CommentInput();
    reply.message = message;
    reply.unresolved = unresolved;
    reply.inReplyTo = thread.last().getId();
    reply.line = root.getLine();
    Optional.ofNullable(root.getRange())
        .ifPresent(
            r -> {
              Comment.Range range = new Comment.Range();
              range.startLine = r.startLine;
              range.startCharacter = r.startCharacter;
              range.endLine = r.endLine;
              range.endCharacter = r.endCharacter;
              reply.range = range;
            });
    replies.computeIfAbsent(root.getFilename(), k -> new ArrayList<>()).add(reply);
  }

  private int postReplies(
      com.google.gerrit.extensions.api.changes.ChangeApi changeApi,
      Map<String, List<CommentInput>> replies,
      String tag,
      String action)
      throws Exception {
    int count = replies.values().stream().mapToInt(List::size).sum();
    if (count == 0) {
      return 0;
    }
    ReviewInput reviewInput = ReviewInput.create();
    reviewInput.comments = replies;
    reviewInput.tag = tag;
    reviewInput.notify = NotifyHandling.NONE;
    ReviewResult result = changeApi.current().review(reviewInput);
    if (!Strings.isNullOrEmpty(result.error)) {
      log.error("Posting the comments to be {} failed: {}", action, result.error);
      return 0;
    }
    log.info("{} comment(s) {}", count, action);
    return count;
  }

  /**
   * Asks the AI about the comment of the thread. Any doubt or failure: no.
   *
   * @param fixed true to ask whether the issue is fixed, false to ask whether it is back
   */
  private boolean isAnswer(
      Configuration.ChatModel model,
      FixedCommentsFinder.Thread thread,
      String userPrompt,
      boolean fixed) {
    try {
      String answer =
          AIPlainChat.ask(
              model.provider(),
              model.model(),
              fixed
                  ? FixedCommentVerifier.SYSTEM_PROMPT
                  : FixedCommentVerifier.REOPEN_SYSTEM_PROMPT,
              userPrompt);
      log.debug("Verification of comment {}: {}", thread.root().getId(), answer);
      return fixed
          ? FixedCommentVerifier.isFixedAnswer(answer)
          : FixedCommentVerifier.isReopenAnswer(answer);
    } catch (Exception e) {
      log.warn("Could not verify the comment {}", thread.root().getId(), e);
      return false;
    }
  }

  public void setReview(
      GerritChange change, List<ReviewBatch> reviewBatches, ChangeSetData changeSetData)
      throws Exception {
    setReview(change, reviewBatches, changeSetData, null);
  }

  private ReviewInput buildReview(
      List<ReviewBatch> reviewBatches, ChangeSetData changeSetData, Integer reviewScore) {
    ReviewInput reviewInput = ReviewInput.create();
    Map<String, List<CommentInput>> comments = new HashMap<>();
    String systemMessage = localizer.getEmptyReviewMessage();
    if (changeSetData.getReviewSystemMessage() != null) {
      systemMessage = changeSetData.getReviewSystemMessage();
    } else if (!changeSetData.shouldHideAICodeReview()) {
      comments = getReviewComments(reviewBatches);
      if (reviewScore != null) {
        reviewInput.label(LabelId.CODE_REVIEW, reviewScore);
      }
    }
    updateSystemMessage(reviewInput, comments.isEmpty(), systemMessage);
    if (!comments.isEmpty()) {
      reviewInput.comments = comments;
    }
    return reviewInput;
  }

  private void updateSystemMessage(
      ReviewInput reviewInput, boolean emptyComments, String systemMessage) {
    List<String> messages = new ArrayList<>();
    Map<String, String> dynamicConfig =
        new DynamicConfiguration(pluginDataHandlerProvider).getDynamicConfig();
    if (dynamicConfig != null && !dynamicConfig.isEmpty()) {
      messages.add(debugCodeBlocksDynamicSettings.getDebugCodeBlock(dynamicConfig));
    }
    if (emptyComments) {
      messages.add(localizer.getText("system.message.prefix") + ' ' + systemMessage);
    }
    if (!messages.isEmpty()) {
      reviewInput.message(joinWithDoubleNewLine(messages));
    }
  }

  private Map<String, List<CommentInput>> getReviewComments(List<ReviewBatch> reviewBatches) {
    Map<String, List<CommentInput>> comments = new HashMap<>();
    for (ReviewBatch reviewBatch : reviewBatches) {
      String message = sanitizeAIChatMessage(reviewBatch.getContent());
      if (message.trim().isEmpty()) {
        log.info("Empty message from review not submitted.");
        continue;
      }
      boolean unresolved;
      String filename = reviewBatch.getFilename();
      List<CommentInput> filenameComments = comments.getOrDefault(filename, new ArrayList<>());
      CommentInput filenameComment = new CommentInput();
      filenameComment.message = message;
      if (reviewBatch.getLine() != null || reviewBatch.getRange() != null) {
        filenameComment.line = reviewBatch.getLine();
        Optional.ofNullable(reviewBatch.getRange())
            .ifPresent(
                r -> {
                  Comment.Range range = new Comment.Range();
                  range.startLine = r.startLine;
                  range.startCharacter = r.startCharacter;
                  range.endLine = r.endLine;
                  range.endCharacter = r.endCharacter;
                  filenameComment.range = range;
                });
        filenameComment.inReplyTo = reviewBatch.getId();
        unresolved = !config.getInlineCommentsAsResolved();
      } else {
        unresolved = !config.getPatchSetCommentsAsResolved();
      }
      filenameComment.unresolved = unresolved;
      filenameComments.add(filenameComment);
      comments.putIfAbsent(filename, filenameComments);
    }
    return comments;
  }
}
