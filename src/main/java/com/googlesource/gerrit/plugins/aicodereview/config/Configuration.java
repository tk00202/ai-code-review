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

package com.googlesource.gerrit.plugins.aicodereview.config;

import com.google.gerrit.entities.Account;
import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.server.config.PluginConfig;
import com.google.gerrit.server.util.ManualRequestContext;
import com.google.gerrit.server.util.OneOffRequestContext;
import com.googlesource.gerrit.plugins.aicodereview.settings.Settings.AIType;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.http.NameValuePair;
import org.eclipse.jgit.annotations.NonNull;

@Slf4j
public class Configuration {
  // Config Constants
  public static final String ENABLED_USERS_ALL = "ALL";
  public static final String ENABLED_GROUPS_ALL = "ALL";
  public static final String ENABLED_TOPICS_ALL = "ALL";
  public static final String NOT_CONFIGURED_ERROR_MSG = "%s is not configured";

  // Default Config values
  public static final String OPENAI_DOMAIN = "https://api.openai.com";
  public static final String DEFAULT_CHATGPT_MODEL = "gpt-4o";
  public static final String DEFAULT_OPENAI_MODEL = "qwen2.5-coder";
  public static final String DEFAULT_AI_CHAT_PANEL_SYSTEM_PROMPT =
      "You are a helpful code review assistant inside Gerrit. Answer the user's question about"
          + " the change below. Be concise and concrete.";

  public static final double DEFAULT_AI_CHAT_REVIEW_TEMPERATURE = 0.2;
  public static final double DEFAULT_AI_CHAT_COMMENT_TEMPERATURE = 1.0;

  private static final String STATEFUL_MODE = "stateful";
  private static final boolean DEFAULT_REVIEW_PATCH_SET = true;
  private static final boolean DEFAULT_REVIEW_COMMIT_MESSAGES = true;
  private static final boolean DEFAULT_FULL_FILE_REVIEW = true;
  private static final boolean DEFAULT_STREAM_OUTPUT = false;
  private static final boolean DEFAULT_GLOBAL_ENABLE = false;
  private static final String DEFAULT_DISABLED_USERS = "";
  private static final String DEFAULT_ENABLED_USERS = ENABLED_USERS_ALL;
  private static final String DEFAULT_DISABLED_GROUPS = "";
  private static final String DEFAULT_ENABLED_GROUPS = ENABLED_GROUPS_ALL;
  private static final String DEFAULT_DISABLED_TOPIC_FILTER = "";
  private static final String DEFAULT_ENABLED_TOPIC_FILTER = ENABLED_TOPICS_ALL;
  private static final String DEFAULT_ENABLED_PROJECTS = "";
  private static final String DEFAULT_ENABLED_FILE_EXTENSIONS =
      String.join(
          ",",
          new String[] {
            ".py", ".java", ".js", ".ts", ".html", ".css", ".cs", ".cpp", ".c", ".h", ".php", ".rb",
            ".swift", ".kt", ".r", ".jl", ".go", ".scala", ".pl", ".pm", ".rs", ".dart", ".lua",
            ".sh", ".vb", ".bat"
          });
  private static final boolean DEFAULT_PROJECT_ENABLE = false;
  private static final int DEFAULT_MAX_REVIEW_LINES = 1000;
  private static final int DEFAULT_MAX_REVIEW_FILE_SIZE = 10000;
  private static final boolean DEFAULT_ENABLED_VOTING = false;
  private static final boolean DEFAULT_FILTER_NEGATIVE_COMMENTS = true;
  private static final double DEFAULT_FILTER_COMMENTS_BELOW_SCORE = 0;
  private static final boolean DEFAULT_FILTER_RELEVANT_COMMENTS = true;
  private static final double DEFAULT_FILTER_COMMENTS_RELEVANCE_THRESHOLD = 0.6;
  private static final int DEFAULT_VOTING_MIN_SCORE = -1;
  private static final int DEFAULT_VOTING_MAX_SCORE = 1;
  private static final int DEFAULT_VOTING_NO_SCORE_VOTE = 0;
  private static final boolean DEFAULT_INLINE_COMMENTS_AS_RESOLVED = false;
  private static final boolean DEFAULT_PATCH_SET_COMMENTS_AS_RESOLVED = false;
  private static final boolean DEFAULT_AUTO_RESOLVE_FIXED_COMMENTS = false;
  private static final boolean DEFAULT_IGNORE_OUTDATED_INLINE_COMMENTS = false;
  private static final boolean DEFAULT_IGNORE_RESOLVED_AI_CHAT_COMMENTS = true;
  private static final boolean DEFAULT_ENABLE_MESSAGE_DEBUGGING = false;

  public static final String AUTH_HEADER_API_KEY = "api-key";

  // Config setting keys
  public static final String KEY_AI_SYSTEM_PROMPT = "aiSystemPrompt";
  public static final String KEY_AI_RELEVANCE_RULES = "aiRelevanceRules";
  public static final String KEY_AI_REVIEW_TEMPERATURE = "aiReviewTemperature";
  public static final String KEY_AI_COMMENT_TEMPERATURE = "aiCommentTemperature";
  public static final String KEY_AI_POSITIVE_SEED_ONLY = "aiUsePositiveSeed";
  public static final String KEY_VOTING_MIN_SCORE = "votingMinScore";
  public static final String KEY_VOTING_MAX_SCORE = "votingMaxScore";
  public static final String KEY_VOTING_NO_SCORE_VOTE = "votingNoScoreVote";
  public static final String KEY_GERRIT_USERNAME = "gerritUserName";

  public static final String KEY_AI_TYPE = "aiType";
  public static final String KEY_AI_TOKEN = "aiToken";
  public static final String KEY_AI_DOMAIN = "aiDomain";
  public static final String KEY_AI_CHAT_ENDPOINT = "aiChatEndpoint";
  public static final String KEY_AI_AUTH_HEADER_NAME = "aiAuthHeaderName";
  private static final String KEY_AI_MODEL = "aiModel";
  private static final String KEY_AI_REASONING_EFFORT = "aiReasoningEffort";
  public static final String KEY_AI_MODELS = "aiModels";
  public static final String KEY_AI_CHAT_SYSTEM_PROMPT = "aiChatSystemPrompt";
  public static final String KEY_AI_PROVIDER = "aiProvider";
  public static final String KEY_AI_PROVIDERS = "aiProviders";
  public static final String KEY_EMPTY_REVIEW_MESSAGE = "aiEmptyReviewMessage";
  public static final String KEY_STREAM_OUTPUT = "aiStreamOutput";
  private static final String KEY_AI_MODE = "aiMode";
  private static final String KEY_REVIEW_COMMIT_MESSAGES = "aiReviewCommitMessages";
  private static final String KEY_REVIEW_PATCH_SET = "aiReviewPatchSet";
  private static final String KEY_FULL_FILE_REVIEW = "gptFullFileReview";
  private static final String KEY_PROJECT_ENABLE = "isEnabled";
  private static final String KEY_GLOBAL_ENABLE = "globalEnable";
  private static final String KEY_DISABLED_USERS = "disabledUsers";
  private static final String KEY_ENABLED_USERS = "enabledUsers";
  private static final String KEY_DISABLED_GROUPS = "disabledGroups";
  private static final String KEY_ENABLED_GROUPS = "enabledGroups";
  private static final String KEY_DISABLED_TOPIC_FILTER = "disabledTopicFilter";
  private static final String KEY_ENABLED_TOPIC_FILTER = "enabledTopicFilter";
  private static final String KEY_ENABLED_PROJECTS = "enabledProjects";
  private static final String KEY_MAX_REVIEW_LINES = "maxReviewLines";
  private static final String KEY_MAX_REVIEW_FILE_SIZE = "maxReviewFileSize";
  private static final String KEY_ENABLED_FILE_EXTENSIONS = "enabledFileExtensions";
  private static final String KEY_ENABLED_VOTING = "enabledVoting";
  private static final String KEY_FILTER_NEGATIVE_COMMENTS = "filterNegativeComments";
  private static final String KEY_FILTER_COMMENTS_BELOW_SCORE = "filterCommentsBelowScore";
  private static final String KEY_FILTER_RELEVANT_COMMENTS = "filterRelevantComments";
  private static final String KEY_FILTER_COMMENTS_RELEVANCE_THRESHOLD =
      "filterCommentsRelevanceThreshold";
  private static final String KEY_INLINE_COMMENTS_AS_RESOLVED = "inlineCommentsAsResolved";
  private static final String KEY_PATCH_SET_COMMENTS_AS_RESOLVED = "patchSetCommentsAsResolved";
  private static final String KEY_AUTO_RESOLVE_FIXED_COMMENTS = "autoResolveFixedComments";
  private static final String KEY_IGNORE_OUTDATED_INLINE_COMMENTS = "ignoreOutdatedInlineComments";
  private static final String KEY_IGNORE_RESOLVED_AI_CHAT_COMMENTS =
      "ignoreResolvedChatGptComments";
  private static final String KEY_FORCE_CREATE_ASSISTANT = "forceCreateAssistant";
  private static final String KEY_ENABLE_MESSAGE_DEBUGGING = "enableMessageDebugging";

  private final OneOffRequestContext context;
  @Getter private final Account.Id userId;
  @Getter private final PluginConfig globalConfig;
  @Getter private final PluginConfig projectConfig;
  @Getter private final String gerritUserEmail;
  @Getter private final GerritApi gerritApi;

  /** Providers of ai-code-review.config, by name. Empty: the flat legacy keys are used. */
  private final Map<String, AIProvider> providers;

  /** Model requested for the current review only, see {@link #useReviewModel}. */
  private ChatModel reviewModel;

  /** A model selectable in the chat panel, together with the provider that serves it. */
  public record ChatModel(AIProvider provider, String model) {}

  public Configuration(
      OneOffRequestContext context,
      GerritApi gerritApi,
      PluginConfig globalConfig,
      PluginConfig projectConfig,
      String gerritUserEmail,
      Account.Id userId) {
    this(context, gerritApi, globalConfig, projectConfig, gerritUserEmail, userId, Map.of());
  }

  public Configuration(
      OneOffRequestContext context,
      GerritApi gerritApi,
      PluginConfig globalConfig,
      PluginConfig projectConfig,
      String gerritUserEmail,
      Account.Id userId,
      Map<String, AIProvider> providers) {
    this.providers = providers;
    this.context = context;
    this.gerritApi = gerritApi;
    this.globalConfig = globalConfig;
    this.projectConfig = projectConfig;
    this.gerritUserEmail = gerritUserEmail;
    this.userId = userId;
  }

  public ManualRequestContext openRequestContext() {
    return context.openAs(userId);
  }

  public String getAIToken() {
    // The Aitoken isn't required for all aiTypes.
    AIProvider provider = getActiveProvider();
    return provider != null ? provider.getToken() : getValidatedOrThrow(KEY_AI_TOKEN);
  }

  public String getGerritUserName() {
    return getValidatedOrThrow(KEY_GERRIT_USERNAME);
  }

  public String getAIDomain() {
    AIProvider provider = getActiveProvider();
    if (provider != null) {
      return provider.getDomain();
    }
    // AiDomain is not a required field UNLESS we are using OLLAMA which is a local / private based
    // instance by its very nature. it makes more sense to enforce that it is a required field for
    // when
    // aiType==ollama.
    String aiDomain =
        getAIType() == AIType.OLLAMA
            ? getValidatedOrThrow(KEY_AI_DOMAIN)
            : getString(KEY_AI_DOMAIN, OPENAI_DOMAIN);

    // trim end slash, so putting endpoint urls together is easier.
    return aiDomain.endsWith("/") ? aiDomain.substring(0, aiDomain.length() - 1) : aiDomain;
  }

  /**
   * Uses the given model (and its provider) instead of the configured ones. Applies to this
   * Configuration only, which is created for each event: it is how `/review --model=...` works.
   */
  public void useReviewModel(ChatModel model) {
    reviewModel = model;
  }

  /** The reasoning effort configured for the model of the review, {@code null} when none. */
  public String getAIEffort() {
    AIProvider provider = getActiveProvider();
    return (provider != null ? provider : getLegacyProvider()).getEffort(getAIModel());
  }

  /** With the legacy keys, {@code aiReasoningEffort} applies to {@code aiModel}. */
  private Map<String, String> getLegacyEfforts() {
    String effort = getString(KEY_AI_REASONING_EFFORT, "");
    if (effort.isBlank()) {
      return Map.of();
    }
    String model = getString(KEY_AI_MODEL, AIProvider.getDefaultModel(getLegacyAIType()));
    return AIProvider.parseModelEfforts(
        AIProvider.LEGACY_NAME, List.of(), List.of(model + "=" + effort));
  }

  public String getAIModel() {
    if (reviewModel != null) {
      return reviewModel.model();
    }
    // default to the chatGPT model if nothing is specified, excecpt if we are using
    // an openAI compliant service like OLLAMA, then we use its appropriate default.
    AIProvider provider = getActiveProvider();
    return getString(
        KEY_AI_MODEL,
        provider != null ? provider.getDefaultModel() : AIProvider.getDefaultModel(getAIType()));
  }

  /**
   * The provider used by the automatic reviews: the one named by {@code aiProvider}, or the first
   * one (by name) when not set. {@code null} when no provider is defined in ai-code-review.config,
   * in which case the flat legacy keys apply.
   */
  public AIProvider getActiveProvider() {
    if (providers.isEmpty()) {
      return null;
    }
    if (reviewModel != null) {
      return reviewModel.provider();
    }
    String name = getString(KEY_AI_PROVIDER, "").trim();
    if (name.isEmpty()) {
      return providers.values().iterator().next();
    }
    AIProvider provider = providers.get(name);
    if (provider == null) {
      throw new RuntimeException(
          String.format(
              "%s '%s' is not defined in ai-code-review.config (defined: %s)",
              KEY_AI_PROVIDER, name, providers.keySet()));
    }
    return provider;
  }

  /** Providers offered by the chat panel: all, or the ones listed in {@code aiProviders}. */
  private List<AIProvider> getChatProviders() {
    Set<String> allowed = new LinkedHashSet<>();
    for (String name : splitConfig(getString(KEY_AI_PROVIDERS, ""))) {
      if (!name.isBlank()) {
        allowed.add(name.trim());
      }
    }
    return providers.values().stream()
        .filter(p -> allowed.isEmpty() || allowed.contains(p.getName()))
        .toList();
  }

  /** The legacy flat keys ({@code aiType}, {@code aiDomain}...) viewed as a provider. */
  private AIProvider getLegacyProvider() {
    return new AIProvider(
        AIProvider.LEGACY_NAME,
        getLegacyAIType(),
        getString(KEY_AI_DOMAIN, null),
        getString(KEY_AI_TOKEN, null),
        getString(KEY_AI_CHAT_ENDPOINT, ""),
        getString(KEY_AI_AUTH_HEADER_NAME, ""),
        List.of(),
        getLegacyEfforts(),
        true);
  }

  /**
   * Ids of the models selectable in the chat panel, the default one first. With providers they are
   * {@code providerName/model}; with the legacy keys they are the plain model names.
   */
  public List<String> getChatModelIds() {
    if (providers.isEmpty()) {
      return getAIModels();
    }
    Set<String> ids = new LinkedHashSet<>();
    ids.add(getDefaultChatModelId());
    for (AIProvider provider : getChatProviders()) {
      List<String> models =
          provider.getModels().isEmpty()
              ? List.of(AIProvider.getDefaultModel(provider.getType()))
              : provider.getModels();
      for (String model : models) {
        ids.add(provider.getName() + "/" + model);
      }
    }
    return List.copyOf(ids);
  }

  public String getDefaultChatModelId() {
    AIProvider provider = getActiveProvider();
    return provider == null ? getAIModel() : provider.getName() + "/" + getAIModel();
  }

  /** Resolves a chat model id; {@code null} when it is not one of {@link #getChatModelIds()}. */
  public ChatModel resolveChatModel(String id) {
    if (id == null || !getChatModelIds().contains(id)) {
      return null;
    }
    if (providers.isEmpty()) {
      return new ChatModel(getLegacyProvider(), id);
    }
    int slash = id.indexOf('/');
    AIProvider provider = providers.get(id.substring(0, slash));
    return provider == null ? null : new ChatModel(provider, id.substring(slash + 1));
  }

  /**
   * System prompt of the Review Agent chat panel. Independent of {@code aiSystemPrompt}, which is
   * only used for the automatic reviews and the replies to comments.
   */
  public String getAIChatSystemPrompt() {
    return getString(KEY_AI_CHAT_SYSTEM_PROMPT, DEFAULT_AI_CHAT_PANEL_SYSTEM_PROMPT);
  }

  /**
   * Models selectable in the Review Agent chat panel: the default model first, followed by the
   * comma-separated models of the optional {@code aiModels} setting (duplicates removed).
   */
  public List<String> getAIModels() {
    Set<String> models = new LinkedHashSet<>();
    models.add(getAIModel());
    for (String model : splitConfig(getString(KEY_AI_MODELS, ""))) {
      if (!model.isBlank()) {
        models.add(model.trim());
      }
    }
    return List.copyOf(models);
  }

  public boolean getAIReviewPatchSet() {
    return getBoolean(KEY_REVIEW_PATCH_SET, DEFAULT_REVIEW_PATCH_SET);
  }

  /** Logs a warning for settings that were removed together with the Stateful mode. */
  public void warnAboutRemovedSettings() {
    if (STATEFUL_MODE.equalsIgnoreCase(getString(KEY_AI_MODE, ""))) {
      log.warn(
          "'{}={}' is no longer supported (the OpenAI Assistants API is deprecated): "
              + "falling back to the stateless mode.",
          KEY_AI_MODE,
          STATEFUL_MODE);
    }
    if (getString(KEY_FORCE_CREATE_ASSISTANT, null) != null) {
      log.warn("'{}' has been removed and is ignored.", KEY_FORCE_CREATE_ASSISTANT);
    }
  }

  public AIType getAIType() {
    AIProvider provider = getActiveProvider();
    return provider != null ? provider.getType() : getLegacyAIType();
  }

  private AIType getLegacyAIType() {
    // return default type of CHATGPT if no value has been specified.
    // Leaving the default behaviour of this plugin as it was historically.
    String aiType = getString(KEY_AI_TYPE, "CHATGPT");
    // for ease of use with enum, use toUpper, so we can always be case-sensitive on compares.
    return getValueAsEnum(AIType.class, aiType.toUpperCase());
  }

  public String getChatEndpoint() {
    // optional, and only used when combined with the "GENERIC" aiType, for testing
    // of new or not yet supported ai frameworks.
    AIProvider provider = getActiveProvider();
    return provider != null ? provider.getChatEndpoint() : getString(KEY_AI_CHAT_ENDPOINT, "");
  }

  public String getAuthHeaderName() {
    // optional, and only used when combined with the "GENERIC" aiType, for testing
    // of new or not yet supported ai frameworks.
    AIProvider provider = getActiveProvider();
    return provider != null ? provider.getAuthHeaderName() : getString(KEY_AI_AUTH_HEADER_NAME, "");
  }

  public boolean getAIReviewCommitMessages() {
    return getBoolean(KEY_REVIEW_COMMIT_MESSAGES, DEFAULT_REVIEW_COMMIT_MESSAGES);
  }

  public boolean getGptFullFileReview() {
    return getBoolean(KEY_FULL_FILE_REVIEW, DEFAULT_FULL_FILE_REVIEW);
  }

  public boolean getAIStreamOutput() {
    return getBoolean(KEY_STREAM_OUTPUT, DEFAULT_STREAM_OUTPUT);
  }

  public boolean isProjectEnable() {
    return projectConfig.getBoolean(KEY_PROJECT_ENABLE, DEFAULT_PROJECT_ENABLE);
  }

  /**
   * Whether the reviews are enabled for a project: globally ({@code globalEnable}), by the list
   * {@code enabledProjects} of the global configuration, or by {@code isEnabled} of the project.
   */
  public boolean isEnabledForProject(String projectName) {
    return isEnabledForProject(
        isGlobalEnable(), getEnabledProjects(), projectName, isProjectEnable());
  }

  static boolean isEnabledForProject(
      boolean globalEnable, String enabledProjects, String projectName, boolean projectEnable) {
    return globalEnable || projectEnable || splitConfig(enabledProjects).contains(projectName);
  }

  public boolean isGlobalEnable() {
    return globalConfig.getBoolean(KEY_GLOBAL_ENABLE, DEFAULT_GLOBAL_ENABLE);
  }

  public List<String> getDisabledUsers() {
    return splitConfig(globalConfig.getString(KEY_DISABLED_USERS, DEFAULT_DISABLED_USERS));
  }

  public List<String> getEnabledUsers() {
    return splitConfig(globalConfig.getString(KEY_ENABLED_USERS, DEFAULT_ENABLED_USERS));
  }

  public List<String> getDisabledGroups() {
    return splitConfig(globalConfig.getString(KEY_DISABLED_GROUPS, DEFAULT_DISABLED_GROUPS));
  }

  public List<String> getEnabledGroups() {
    return splitConfig(globalConfig.getString(KEY_ENABLED_GROUPS, DEFAULT_ENABLED_GROUPS));
  }

  public List<String> getDisabledTopicFilter() {
    return splitConfig(
        globalConfig.getString(KEY_DISABLED_TOPIC_FILTER, DEFAULT_DISABLED_TOPIC_FILTER));
  }

  public List<String> getEnabledTopicFilter() {
    return splitConfig(
        globalConfig.getString(KEY_ENABLED_TOPIC_FILTER, DEFAULT_ENABLED_TOPIC_FILTER));
  }

  public String getEnabledProjects() {
    return globalConfig.getString(KEY_ENABLED_PROJECTS, DEFAULT_ENABLED_PROJECTS);
  }

  public int getMaxReviewLines() {
    return getInt(KEY_MAX_REVIEW_LINES, DEFAULT_MAX_REVIEW_LINES);
  }

  public int getMaxReviewFileSize() {
    return getInt(KEY_MAX_REVIEW_FILE_SIZE, DEFAULT_MAX_REVIEW_FILE_SIZE);
  }

  public List<String> getEnabledFileExtensions() {
    return splitConfig(
        globalConfig.getString(KEY_ENABLED_FILE_EXTENSIONS, DEFAULT_ENABLED_FILE_EXTENSIONS));
  }

  public boolean isVotingEnabled() {
    return getBoolean(KEY_ENABLED_VOTING, DEFAULT_ENABLED_VOTING);
  }

  public boolean getFilterNegativeComments() {
    return getBoolean(KEY_FILTER_NEGATIVE_COMMENTS, DEFAULT_FILTER_NEGATIVE_COMMENTS);
  }

  public double getFilterCommentsBelowScore() {
    return getDouble(KEY_FILTER_COMMENTS_BELOW_SCORE, DEFAULT_FILTER_COMMENTS_BELOW_SCORE);
  }

  public boolean getFilterRelevantComments() {
    return getBoolean(KEY_FILTER_RELEVANT_COMMENTS, DEFAULT_FILTER_RELEVANT_COMMENTS);
  }

  public double getFilterCommentsRelevanceThreshold() {
    return getDouble(
        KEY_FILTER_COMMENTS_RELEVANCE_THRESHOLD, DEFAULT_FILTER_COMMENTS_RELEVANCE_THRESHOLD);
  }

  public Locale getLocaleDefault() {
    return Locale.getDefault();
  }

  public int getVotingMinScore() {
    return getInt(KEY_VOTING_MIN_SCORE, DEFAULT_VOTING_MIN_SCORE);
  }

  /** Vote cast when no score is left to evaluate the Patch Set (e.g. no relevant comment). */
  public int getVotingNoScoreVote() {
    return getInt(KEY_VOTING_NO_SCORE_VOTE, DEFAULT_VOTING_NO_SCORE_VOTE);
  }

  public int getVotingMaxScore() {
    return getInt(KEY_VOTING_MAX_SCORE, DEFAULT_VOTING_MAX_SCORE);
  }

  /** Resolve the inline comments of the bot whose code has been modified in a later Patch Set. */
  public boolean getAutoResolveFixedComments() {
    return getBoolean(KEY_AUTO_RESOLVE_FIXED_COMMENTS, DEFAULT_AUTO_RESOLVE_FIXED_COMMENTS);
  }

  public boolean getInlineCommentsAsResolved() {
    return getBoolean(KEY_INLINE_COMMENTS_AS_RESOLVED, DEFAULT_INLINE_COMMENTS_AS_RESOLVED);
  }

  public boolean getPatchSetCommentsAsResolved() {
    return getBoolean(KEY_PATCH_SET_COMMENTS_AS_RESOLVED, DEFAULT_PATCH_SET_COMMENTS_AS_RESOLVED);
  }

  public boolean getIgnoreResolvedAIChatComments() {
    return getBoolean(
        KEY_IGNORE_RESOLVED_AI_CHAT_COMMENTS, DEFAULT_IGNORE_RESOLVED_AI_CHAT_COMMENTS);
  }

  public boolean getEnableMessageDebugging() {
    return getBoolean(KEY_ENABLE_MESSAGE_DEBUGGING, DEFAULT_ENABLE_MESSAGE_DEBUGGING);
  }

  public boolean getIgnoreOutdatedInlineComments() {
    return getBoolean(KEY_IGNORE_OUTDATED_INLINE_COMMENTS, DEFAULT_IGNORE_OUTDATED_INLINE_COMMENTS);
  }

  public NameValuePair getAuthorizationHeaderInfo() {
    AIProvider provider = getActiveProvider();
    return provider != null
        ? provider.getAuthorizationHeaderInfo()
        : AIProvider.buildAuthorizationHeader(
            getLegacyAIType(), getAuthHeaderName(), this::getAIToken);
  }

  public String getString(String key, String defaultValue) {
    String value = projectConfig.getString(key);
    if (value != null) {
      return value;
    }
    return globalConfig.getString(key, defaultValue);
  }

  private String getValidatedOrThrow(String key) {
    String value = projectConfig.getString(key);
    if (value == null) {
      value = globalConfig.getString(key);
    }
    if (value == null) {
      throw new RuntimeException(String.format(NOT_CONFIGURED_ERROR_MSG, key));
    }
    return value;
  }

  private int getInt(String key, int defaultValue) {
    int valueForProject = projectConfig.getInt(key, defaultValue);
    // To avoid misinterpreting an undefined value as zero, a secondary check is performed by
    // retrieving the value
    // as a String.
    if (valueForProject != defaultValue
        && valueForProject != 0
        && projectConfig.getString(key, "") != null) {
      return valueForProject;
    }
    return globalConfig.getInt(key, defaultValue);
  }

  private boolean getBoolean(String key, boolean defaultValue) {
    boolean valueForProject = projectConfig.getBoolean(key, defaultValue);
    if (projectConfig.getString(key) != null) {
      return valueForProject;
    }
    return globalConfig.getBoolean(key, defaultValue);
  }

  private Double getDouble(String key, Double defaultValue) {
    return Double.parseDouble(getString(key, String.valueOf(defaultValue)));
  }

  @NonNull
  private static <T extends Enum<T>> T getValueAsEnum(Class<T> enumClass, String value) {
    try {
      return Enum.valueOf(enumClass, value);
    } catch (IllegalArgumentException e) {
      throw new RuntimeException(
          String.format("Illegal value: %s for enum class: %s", value, enumClass), e);
    }
  }

  /** Splits a comma-separated value; an empty value (or an empty item) gives no item at all. */
  public static List<String> splitConfig(String value) {
    Pattern separator = Pattern.compile("\\s*,\\s*");
    return Arrays.stream(separator.split(value.trim())).filter(item -> !item.isEmpty()).toList();
  }
}
