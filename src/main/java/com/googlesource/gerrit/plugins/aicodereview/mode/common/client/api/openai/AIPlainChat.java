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

package com.googlesource.gerrit.plugins.aicodereview.mode.common.client.api.openai;

import static com.googlesource.gerrit.plugins.aicodereview.utils.GsonUtils.getNoEscapedGson;

import com.google.common.net.HttpHeaders;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.googlesource.gerrit.plugins.aicodereview.config.AIProvider;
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
 * A single, non-streaming chat turn (no tools) against the OpenAI-compatible endpoint of a
 * provider.
 */
@Slf4j
public class AIPlainChat {
  private static final HttpClient HTTP_CLIENT =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build();

  private AIPlainChat() {}

  public static String ask(
      AIProvider provider, String model, String systemPrompt, String userPrompt)
      throws IOException, InterruptedException {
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
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userPrompt))));

    HttpRequest.Builder builder =
        HttpRequest.newBuilder()
            .header(HttpHeaders.CONTENT_TYPE, "application/json")
            .uri(URI.create(provider.getDomain() + provider.getChatResourceUri()))
            .timeout(Duration.ofMinutes(5))
            .POST(HttpRequest.BodyPublishers.ofString(body));
    NameValuePair authHeader = provider.getAuthorizationHeaderInfo();
    if (authHeader != null) {
      builder.header(authHeader.getName(), authHeader.getValue());
    }

    HttpResponse<String> response =
        HTTP_CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    if (response.statusCode() != 200) {
      log.error("AI chat request failed: HTTP {}: {}", response.statusCode(), response.body());
      throw new IOException("AI backend returned HTTP " + response.statusCode());
    }
    return extractText(response.body());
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
