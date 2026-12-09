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

package com.googlesource.gerrit.plugins.aicodereview.config;

import static com.googlesource.gerrit.plugins.aicodereview.config.Configuration.AUTH_HEADER_API_KEY;
import static com.googlesource.gerrit.plugins.aicodereview.config.Configuration.NOT_CONFIGURED_ERROR_MSG;
import static com.googlesource.gerrit.plugins.aicodereview.config.Configuration.OPENAI_DOMAIN;

import com.google.common.base.Strings;
import com.google.common.net.HttpHeaders;
import com.googlesource.gerrit.plugins.aicodereview.mode.stateless.client.api.UriResourceLocatorStateless;
import com.googlesource.gerrit.plugins.aicodereview.settings.Settings.AIType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.http.NameValuePair;
import org.apache.http.message.BasicNameValuePair;
import org.eclipse.jgit.lib.Config;

/**
 * Connection settings of one AI backend.
 *
 * <p>Providers are defined in {@code $site/etc/ai-code-review.config}, one {@code [provider
 * "name"]} subsection each. When that file defines none, the flat {@code aiType}, {@code aiDomain},
 * {@code aiToken}... keys of the plugin configuration are used as an implicit provider named {@link
 * #LEGACY_NAME}.
 */
@Slf4j
public class AIProvider {
  public static final String SECTION = "provider";
  public static final String LEGACY_NAME = "default";

  private static final String KEY_TYPE = "type";
  private static final String KEY_DOMAIN = "domain";
  private static final String KEY_TOKEN = "token";
  private static final String KEY_CHAT_ENDPOINT = "chatEndpoint";
  private static final String KEY_AUTH_HEADER_NAME = "authHeaderName";
  private static final String KEY_MODELS = "models";
  private static final String KEY_MODEL_EFFORTS = "modelEfforts";
  private static final Set<String> EFFORTS =
      Set.of("none", "minimal", "low", "medium", "high", "xhigh");

  @Getter private final String name;
  @Getter private final AIType type;
  @Getter private final List<String> models;
  private final Map<String, String> modelEfforts;

  private final String domain;
  private final String token;
  private final String chatEndpoint;
  private final String authHeaderName;
  private final boolean legacy;

  public AIProvider(
      String name,
      AIType type,
      String domain,
      String token,
      String chatEndpoint,
      String authHeaderName,
      List<String> models,
      Map<String, String> modelEfforts,
      boolean legacy) {
    this.name = name;
    this.type = type;
    this.domain = domain;
    this.token = token;
    this.chatEndpoint = Strings.nullToEmpty(chatEndpoint);
    this.authHeaderName = Strings.nullToEmpty(authHeaderName);
    this.models = List.copyOf(models);
    this.modelEfforts = Map.copyOf(modelEfforts);
    this.legacy = legacy;
  }

  /** Reads all the {@code [provider "name"]} subsections, sorted by name. */
  public static Map<String, AIProvider> loadAll(Config config) {
    Map<String, AIProvider> providers = new TreeMap<>();
    for (String name : config.getSubsections(SECTION)) {
      providers.put(name, fromConfig(config, name));
    }
    return providers;
  }

  private static AIProvider fromConfig(Config config, String name) {
    String typeValue = config.getString(SECTION, name, KEY_TYPE);
    AIType type;
    try {
      type = typeValue == null ? AIType.CHATGPT : AIType.valueOf(typeValue.trim().toUpperCase());
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException(
          String.format("Illegal %s '%s' for provider '%s'", KEY_TYPE, typeValue, name), e);
    }
    List<String> models = new ArrayList<>();
    for (String value : config.getStringList(SECTION, name, KEY_MODELS)) {
      for (String model : value.split(",")) {
        if (!model.isBlank()) {
          models.add(model.trim());
        }
      }
    }
    Map<String, String> modelEfforts =
        parseModelEfforts(
            name, models, List.of(config.getStringList(SECTION, name, KEY_MODEL_EFFORTS)));
    return new AIProvider(
        name,
        type,
        config.getString(SECTION, name, KEY_DOMAIN),
        config.getString(SECTION, name, KEY_TOKEN),
        config.getString(SECTION, name, KEY_CHAT_ENDPOINT),
        config.getString(SECTION, name, KEY_AUTH_HEADER_NAME),
        models,
        modelEfforts,
        false);
  }

  /**
   * Parses the {@code modelEfforts} values: comma-separated {@code model=effort} items. Invalid
   * items are ignored with a warning; when a model is repeated the last item wins.
   */
  public static Map<String, String> parseModelEfforts(
      String providerName, List<String> models, List<String> values) {
    Map<String, String> efforts = new LinkedHashMap<>();
    for (String value : values) {
      for (String item : value.split(",")) {
        if (item.isBlank()) {
          continue;
        }
        int separator = item.lastIndexOf('=');
        String model = separator < 0 ? "" : item.substring(0, separator).trim();
        String effort = separator < 0 ? "" : item.substring(separator + 1).trim().toLowerCase();
        if (model.isEmpty() || !EFFORTS.contains(effort)) {
          log.warn(
              "Provider '{}': ignored {} item '{}' (expected <model>=<{}>)",
              providerName,
              KEY_MODEL_EFFORTS,
              item.trim(),
              String.join("|", EFFORTS));
        } else if (!models.isEmpty() && !models.contains(model)) {
          log.warn(
              "Provider '{}': ignored {} item '{}': the model is not in {}",
              providerName,
              KEY_MODEL_EFFORTS,
              item.trim(),
              KEY_MODELS);
        } else {
          efforts.put(model, effort);
        }
      }
    }
    return efforts;
  }

  /** The reasoning effort configured for the model, or {@code null} when there is none. */
  public String getEffort(String model) {
    return modelEfforts.get(model);
  }

  public static String getDefaultModel(AIType type) {
    return type == AIType.OLLAMA
        ? Configuration.DEFAULT_OPENAI_MODEL
        : Configuration.DEFAULT_CHATGPT_MODEL;
  }

  /** The model used when none is selected: the first listed one, else the default of the type. */
  public String getDefaultModel() {
    return models.isEmpty() ? getDefaultModel(type) : models.get(0);
  }

  public String getDomain() {
    // The domain is only mandatory for OLLAMA, which is a local / private instance by its nature.
    String value = domain;
    if (Strings.isNullOrEmpty(value)) {
      if (type == AIType.OLLAMA) {
        throw new RuntimeException(String.format(NOT_CONFIGURED_ERROR_MSG, describe(KEY_DOMAIN)));
      }
      value = OPENAI_DOMAIN;
    }
    // trim end slash, so putting endpoint urls together is easier.
    return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
  }

  public String getToken() {
    if (token == null) {
      throw new RuntimeException(String.format(NOT_CONFIGURED_ERROR_MSG, describe(KEY_TOKEN)));
    }
    return token;
  }

  public String getChatEndpoint() {
    return chatEndpoint;
  }

  public String getAuthHeaderName() {
    return authHeaderName;
  }

  public String getChatResourceUri() {
    return UriResourceLocatorStateless.getChatResourceUri(type, chatEndpoint);
  }

  public NameValuePair getAuthorizationHeaderInfo() {
    return buildAuthorizationHeader(type, authHeaderName, this::getToken);
  }

  /** The token is only read when the type needs it. */
  static NameValuePair buildAuthorizationHeader(
      AIType type, String authHeaderName, Supplier<String> token) {
    switch (type) {
      case AZUREOPENAI:
        return new BasicNameValuePair(AUTH_HEADER_API_KEY, token.get());
      case OLLAMA:
      case GENERIC:
        // by default no auth header is required for ollama so return null for no auth.
        // But if they wish to add some auth requirements, maybe for hosted setup,
        // then allow the header to be generically specified, same as the GENERIC configuration.
        return !Strings.isNullOrEmpty(authHeaderName)
            ? new BasicNameValuePair(authHeaderName, token.get())
            : null;
      case CHATGPT:
      default:
        return new BasicNameValuePair(HttpHeaders.AUTHORIZATION, "Bearer " + token.get());
    }
  }

  private String describe(String key) {
    // Legacy settings keep their historical names in the error messages.
    return legacy
        ? "ai" + key.substring(0, 1).toUpperCase(Locale.ROOT) + key.substring(1)
        : String.format("%s of provider '%s'", key, name);
  }
}
