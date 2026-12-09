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
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.apache.http.NameValuePair;

/**
 * A single chat turn (no tools) against the OpenAI-compatible endpoint of a provider, answered
 * either at once or as a stream.
 */
@Slf4j
public class AIPlainChat {
  private static final HttpClient HTTP_CLIENT =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build();
  private static final String STREAM_DATA_PREFIX = "data:";
  private static final String STREAM_END = "[DONE]";

  private AIPlainChat() {}

  public static String ask(
      AIProvider provider, String model, String systemPrompt, String userPrompt)
      throws IOException, InterruptedException {
    HttpResponse<String> response =
        HTTP_CLIENT.send(
            buildRequest(provider, model, systemPrompt, userPrompt, false),
            HttpResponse.BodyHandlers.ofString());
    if (response.statusCode() != 200) {
      log.error("AI chat request failed: HTTP {}: {}", response.statusCode(), response.body());
      throw new IOException("AI backend returned HTTP " + response.statusCode());
    }
    return extractText(response.body());
  }

  /**
   * Like {@link #ask}, but the answer is requested as a stream (server-sent events): each piece of
   * text is passed to {@code onText} as soon as it is received.
   */
  public static void askStreaming(
      AIProvider provider,
      String model,
      String systemPrompt,
      String userPrompt,
      Consumer<String> onText)
      throws IOException, InterruptedException {
    HttpResponse<Stream<String>> response =
        HTTP_CLIENT.send(
            buildRequest(provider, model, systemPrompt, userPrompt, true),
            HttpResponse.BodyHandlers.ofLines());
    try (Stream<String> lines = response.body()) {
      if (response.statusCode() != 200) {
        log.error(
            "AI chat request failed: HTTP {}: {}",
            response.statusCode(),
            lines.collect(Collectors.joining("\n")));
        throw new IOException("AI backend returned HTTP " + response.statusCode());
      }
      for (Iterator<String> it = lines.iterator(); it.hasNext(); ) {
        String line = it.next().trim();
        if (!line.startsWith(STREAM_DATA_PREFIX)) {
          continue;
        }
        String data = line.substring(STREAM_DATA_PREFIX.length()).trim();
        if (data.equals(STREAM_END)) {
          break;
        }
        String text = extractStreamedText(data);
        if (!text.isEmpty()) {
          onText.accept(text);
        }
      }
    } catch (UncheckedIOException e) {
      throw e.getCause();
    }
  }

  private static HttpRequest buildRequest(
      AIProvider provider, String model, String systemPrompt, String userPrompt, boolean stream) {
    Map<String, Object> request = new LinkedHashMap<>();
    request.put("model", model);
    request.put("stream", stream);
    request.put(
        "messages",
        List.of(
            Map.of("role", "system", "content", systemPrompt),
            Map.of("role", "user", "content", userPrompt)));
    String effort = provider.getEffort(model);
    if (effort != null) {
      request.put("reasoning_effort", effort);
    }
    String body = getNoEscapedGson().toJson(request);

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
    return builder.build();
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

  /**
   * @return the text of one event of the stream (the "delta" of the first choice), or an empty
   *     string if the event carries none (role, usage, finish reason...)
   */
  static String extractStreamedText(String data) throws IOException {
    try {
      JsonArray choices = JsonParser.parseString(data).getAsJsonObject().getAsJsonArray("choices");
      if (choices == null || choices.isEmpty()) {
        return "";
      }
      JsonElement delta = choices.get(0).getAsJsonObject().get("delta");
      if (delta == null || !delta.isJsonObject()) {
        return "";
      }
      JsonElement content = delta.getAsJsonObject().get("content");
      return content == null || content.isJsonNull() ? "" : content.getAsString();
    } catch (RuntimeException e) {
      throw new IOException("Unexpected AI response format", e);
    }
  }
}
