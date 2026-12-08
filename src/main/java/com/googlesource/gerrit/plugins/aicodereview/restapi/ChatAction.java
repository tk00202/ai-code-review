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

import com.google.common.base.Strings;
import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.BinaryResult;
import com.google.gerrit.extensions.restapi.Response;
import com.google.gerrit.extensions.restapi.RestModifyView;
import com.google.gerrit.server.change.ChangeResource;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.googlesource.gerrit.plugins.aicodereview.config.AIProvider;
import com.googlesource.gerrit.plugins.aicodereview.config.ConfigCreator;
import com.googlesource.gerrit.plugins.aicodereview.config.Configuration;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.api.openai.AIPlainChat;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import lombok.extern.slf4j.Slf4j;

/**
 * Backend of the Gerrit "Review Agent" chat panel: {@code POST /changes/{id}/ai-code-review~chat}.
 *
 * <p>Minimal implementation: a single chat turn against the configured OpenAI-compatible endpoint
 * (streamed as plain text when {@code aiStreamOutput} is enabled, JSON otherwise), with the
 * change's commit message and patch as context. Runs as the calling user, so Gerrit's own read
 * permissions apply to the change content.
 */
@Slf4j
@Singleton
public class ChatAction implements RestModifyView<ChangeResource, ChatAction.Input> {
  private static final int MAX_PATCH_CHARS = 100_000;

  public static class Input {
    public String prompt;

    /** Optional; must be one of {@link Configuration#getChatModelIds()}. */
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
  ChatAction(ConfigCreator configCreator, GerritApi gerritApi) {
    this.configCreator = configCreator;
    this.gerritApi = gerritApi;
  }

  @Override
  public Response<?> apply(ChangeResource rsrc, Input input) throws Exception {
    if (input == null || Strings.isNullOrEmpty(input.prompt)) {
      throw new BadRequestException("prompt is required");
    }
    Configuration config = configCreator.createConfig(rsrc.getProject(), rsrc.getChange().getKey());

    String modelId =
        Strings.isNullOrEmpty(input.model) ? config.getDefaultChatModelId() : input.model;
    Configuration.ChatModel target = config.resolveChatModel(modelId);
    if (target == null) {
      throw new BadRequestException("model is not allowed: " + modelId);
    }
    AIProvider provider = target.provider();

    String changeId = rsrc.getProject().get() + "~" + rsrc.getChange().getId().get();
    String patch = gerritApi.changes().id(changeId).current().patch().asString();
    if (patch.length() > MAX_PATCH_CHARS) {
      patch = patch.substring(0, MAX_PATCH_CHARS) + "\n[... patch truncated ...]";
    }

    String systemPrompt = config.getAIChatSystemPrompt();
    String userPrompt = "Change patch:\n" + patch + "\n\nQuestion:\n" + input.prompt;
    if (config.getAIStreamOutput()) {
      return Response.ok(streamAnswer(provider, target.model(), systemPrompt, userPrompt));
    }
    String text = AIPlainChat.ask(provider, target.model(), systemPrompt, userPrompt);
    return Response.ok(new Output(text));
  }

  /** The answer as plain text, sent to the client piece by piece while the AI produces it. */
  private static BinaryResult streamAnswer(
      AIProvider provider, String model, String systemPrompt, String userPrompt) {
    return new BinaryResult() {
      @Override
      public void writeTo(OutputStream out) throws IOException {
        try {
          AIPlainChat.askStreaming(
              provider,
              model,
              systemPrompt,
              userPrompt,
              text -> {
                try {
                  out.write(text.getBytes(StandardCharsets.UTF_8));
                  out.flush();
                } catch (IOException e) {
                  throw new UncheckedIOException(e);
                }
              });
        } catch (UncheckedIOException e) {
          throw e.getCause();
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new IOException("Interrupted while waiting for the AI server", e);
        }
      }
    }.setContentType("text/plain; charset=UTF-8").disableGzip();
  }
}
