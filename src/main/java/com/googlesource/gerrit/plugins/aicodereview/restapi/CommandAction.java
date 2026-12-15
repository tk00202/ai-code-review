// Copyright (C) 2026 The Android Open Source Project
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

package com.googlesource.gerrit.plugins.aicodereview.restapi;

import static com.googlesource.gerrit.plugins.aicodereview.settings.Settings.GERRIT_PATCH_SET_FILENAME;

import com.google.common.base.Strings;
import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ReviewInput;
import com.google.gerrit.extensions.api.changes.ReviewInput.CommentInput;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.ResourceConflictException;
import com.google.gerrit.extensions.restapi.Response;
import com.google.gerrit.extensions.restapi.RestModifyView;
import com.google.gerrit.server.change.ChangeResource;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.googlesource.gerrit.plugins.aicodereview.config.ConfigCreator;
import com.googlesource.gerrit.plugins.aicodereview.config.Configuration;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;

/**
 * {@code POST /changes/{id}/ai-code-review~command}: runs a command (<code>/review</code>, <code>
 * /review_last</code> or <code>/directive</code>) from the Review Agent chat panel.
 *
 * <p>The command is posted as a Patch Set comment addressed to the bot, on behalf of the calling
 * user, exactly as if the user had typed it in the reply box: the plugin then handles it like any
 * other comment (see the Review Commands in the README). Only the commands below are accepted.
 */
@Slf4j
@Singleton
public class CommandAction implements RestModifyView<ChangeResource, CommandAction.Input> {
  private static final int MAX_DIRECTIVE_LENGTH = 2000;

  private static final Pattern REVIEW_COMMAND =
      Pattern.compile("/(review|review_last)((?:\\s+--(?:filter=(?:true|false)|debug))*)");
  private static final Pattern DIRECTIVE_COMMAND = Pattern.compile("/directive\\s+(\\S[^\\r\\n]*)");
  // A directive must not smuggle in other commands
  private static final Pattern ANY_COMMAND =
      Pattern.compile("/(review|review_last|directive|configure)\\b");

  public static class Input {
    public String command;
    // Model selected in the panel: used by /review and /review_last (optional)
    public String model;
  }

  public static class Output {
    public String text;

    Output(String text) {
      this.text = text;
    }
  }

  private final ConfigCreator configCreator;
  private final GerritApi gerritApi;

  @Inject
  CommandAction(ConfigCreator configCreator, GerritApi gerritApi) {
    this.configCreator = configCreator;
    this.gerritApi = gerritApi;
  }

  @Override
  public Response<Output> apply(ChangeResource rsrc, Input input) throws Exception {
    if (input == null || Strings.isNullOrEmpty(input.command)) {
      throw new BadRequestException("command is required");
    }
    Configuration config = configCreator.createConfig(rsrc.getProject(), rsrc.getChange().getKey());
    // The comment would be ignored by the plugin, with the panel announcing a review
    if (!config.isEnabledForProject(rsrc.getProject().get())) {
      throw new ResourceConflictException(
          "The reviews are not enabled for the project " + rsrc.getProject().get());
    }
    String modelId = Strings.emptyToNull(input.model);
    if (modelId != null && config.resolveChatModel(modelId) == null) {
      throw new BadRequestException("Unknown model: " + modelId);
    }
    String message = buildMessage(config.getGerritUserName(), input.command, modelId);

    CommentInput comment = new CommentInput();
    comment.message = message;
    comment.unresolved = false;
    ReviewInput review = ReviewInput.create();
    review.comments = Map.of(GERRIT_PATCH_SET_FILENAME, List.of(comment));

    String changeId = rsrc.getProject().get() + "~" + rsrc.getChange().getId().get();
    gerritApi.changes().id(changeId).current().review(review);
    log.info("Command from the chat panel posted on change {}: {}", changeId, message);
    return Response.ok(new Output(getConfirmation(input.command.trim())));
  }

  /**
   * Builds the comment that addresses the bot with the command.
   *
   * @throws BadRequestException if the command is not one of the supported ones
   */
  static String buildMessage(String botUserName, String command) throws BadRequestException {
    return buildMessage(botUserName, command, null);
  }

  /**
   * @param modelId model for this review only, added to /review and /review_last as {@code
   *     --model=}; ignored by /directive. May be null.
   */
  static String buildMessage(String botUserName, String command, String modelId)
      throws BadRequestException {
    String trimmed = command.trim();
    if (REVIEW_COMMAND.matcher(trimmed).matches()) {
      return "@" + botUserName + " " + trimmed + modelOption(modelId);
    }
    var directive = DIRECTIVE_COMMAND.matcher(trimmed);
    if (directive.matches()) {
      String text = directive.group(1).trim();
      if (text.length() > MAX_DIRECTIVE_LENGTH) {
        throw new BadRequestException("The directive is too long");
      }
      if (ANY_COMMAND.matcher(text).find()) {
        throw new BadRequestException("A directive cannot contain a command");
      }
      return "@" + botUserName + " /directive " + text;
    }
    throw new BadRequestException(
        "Unsupported command. Supported: /review, /review_last [--filter=true|false] [--debug],"
            + " /directive <text>");
  }

  private static String modelOption(String modelId) throws BadRequestException {
    if (modelId == null) {
      return "";
    }
    if (modelId.contains("\"") || modelId.contains("\\") || modelId.contains("\n")) {
      throw new BadRequestException("Unsupported model id: " + modelId);
    }
    // Option values containing blanks must be quoted
    return " --model=" + (modelId.matches("\\S+") ? modelId : "\"" + modelId + "\"");
  }

  private static String getConfirmation(String command) {
    if (command.startsWith("/directive")) {
      return "The directive has been registered. It will apply to the next reviews of this change.";
    }
    return "`"
        + command
        + "` has been sent to the review bot. The review runs in the background and its result will"
        + " be posted as comments on this change.";
  }
}
