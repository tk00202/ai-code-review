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

import static com.googlesource.gerrit.plugins.aicodereview.utils.GsonUtils.getNoEscapedGson;

import com.google.common.base.Strings;
import com.google.common.net.HttpHeaders;
import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.Response;
import com.google.gerrit.extensions.restapi.RestModifyView;
import com.google.gerrit.server.change.ChangeResource;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.googlesource.gerrit.plugins.aicodereview.config.ConfigCreator;
import com.googlesource.gerrit.plugins.aicodereview.config.Configuration;
import com.googlesource.gerrit.plugins.aicodereview.mode.stateless.client.api.UriResourceLocatorStateless;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.apache.http.NameValuePair;

/**
 * Backend of the Gerrit "Review Agent" chat panel: {@code POST /changes/{id}/ai-code-review~chat}.
 *
 * <p>Minimal implementation: a single, non-streaming chat turn against the configured
 * OpenAI-compatible endpoint, with the change's commit message and patch as context. Runs as the
 * calling user, so Gerrit's own read permissions apply to the change content.
 */
@Slf4j
@Singleton
public class ChatAction implements RestModifyView<ChangeResource, ChatAction.Input> {
  private static final int MAX_PATCH_CHARS = 100_000;
  private static final String SYSTEM_PROMPT =
      "You are a helpful code review assistant inside Gerrit. Answer the user's question about"
          + " the change below. Be concise and concrete.";

  public static class Input {
    public String prompt;

    /** Optional; must be one of {@link Configuration#getAIModels()}. */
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
  private final HttpClient httpClient =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build();

  @Inject
  ChatAction(ConfigCreator configCreator, GerritApi gerritApi) {
    this.configCreator = configCreator;
    this.gerritApi = gerritApi;
  }

  @Override
  public Response<Output> apply(ChangeResource rsrc, Input input) throws Exception {
    if (input == null || Strings.isNullOrEmpty(input.prompt)) {
      throw new BadRequestException("prompt is required");
    }
    Configuration config = configCreator.createConfig(rsrc.getProject(), rsrc.getChange().getKey());

    String model = Strings.isNullOrEmpty(input.model) ? config.getAIModel() : input.model;
    if (!config.getAIModels().contains(model)) {
      throw new BadRequestException("model is not allowed: " + model);
    }

    String changeId = rsrc.getProject().get() + "~" + rsrc.getChange().getId().get();
    String patch = gerritApi.changes().id(changeId).current().patch().asString();
    if (patch.length() > MAX_PATCH_CHARS) {
      patch = patch.substring(0, MAX_PATCH_CHARS) + "\n[... patch truncated ...]";
    }

    String body =
        getNoEscapedGson()
            .toJson(
                Map.of(
                    "model",
                    model,
                    "stream",
                    false,
                    "messages",
                    List.of(
                        Map.of("role", "system", "content", SYSTEM_PROMPT),
                        Map.of(
                            "role",
                            "user",
                            "content",
                            "Change patch:\n" + patch + "\n\nQuestion:\n" + input.prompt))));

    HttpRequest.Builder builder =
        HttpRequest.newBuilder()
            .header(HttpHeaders.CONTENT_TYPE, "application/json")
            .uri(
                URI.create(
                    config.getAIDomain() + UriResourceLocatorStateless.getChatResourceUri(config)))
            .timeout(Duration.ofMinutes(5))
            .POST(HttpRequest.BodyPublishers.ofString(body));
    NameValuePair authHeader = config.getAuthorizationHeaderInfo();
    if (authHeader != null) {
      builder.header(authHeader.getName(), authHeader.getValue());
    }

    HttpResponse<String> response =
        httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    if (response.statusCode() != 200) {
      log.error("AI chat request failed: HTTP {}: {}", response.statusCode(), response.body());
      throw new IOException("AI backend returned HTTP " + response.statusCode());
    }
    return Response.ok(new Output(extractText(response.body())));
  }

  private static String extractText(String body) throws IOException {
    try {
      JsonArray choices = JsonParser.parseString(body).getAsJsonObject().getAsJsonArray("choices");
      JsonElement content =
          ((JsonObject) choices.get(0).getAsJsonObject().get("message")).get("content");
      return content.getAsString();
    } catch (RuntimeException e) {
      throw new IOException("Unexpected AI response format", e);
    }
  }
}
