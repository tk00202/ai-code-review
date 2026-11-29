package com.googlesource.gerrit.plugins.aicodereview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import com.google.gerrit.server.config.PluginConfig;
import com.googlesource.gerrit.plugins.aicodereview.config.AIProvider;
import com.googlesource.gerrit.plugins.aicodereview.config.Configuration;
import com.googlesource.gerrit.plugins.aicodereview.settings.Settings.AIType;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.http.NameValuePair;
import org.eclipse.jgit.errors.ConfigInvalidException;
import org.eclipse.jgit.lib.Config;
import org.junit.Test;

public class AIProvidersConfigTest {
  private static final String PROVIDERS_FILE =
      """
      [provider "openai"]
          type = CHATGPT
          token = sk-test
          models = gpt-4o, gpt-4o-mini
      [provider "local"]
          type = ollama
          domain = http://ollama:11434/
          models = qwen2.5-coder
          models = llama3
      [provider "azure"]
          type = AZUREOPENAI
          domain = https://azure.example.com
          token = az-key
      """;

  private static Map<String, AIProvider> providers(String text) throws ConfigInvalidException {
    Config config = new Config();
    config.fromText(text);
    return AIProvider.loadAll(config);
  }

  /**
   * @param flat the plugin keys of gerrit.config as key, value, key, value...
   */
  private static Configuration config(Map<String, AIProvider> providers, String... flat) {
    PluginConfig.Update update =
        new PluginConfig.Update("ai-code-review", new Config(), Optional.empty());
    for (int i = 0; i < flat.length; i += 2) {
      update.setString(flat[i], flat[i + 1]);
    }
    PluginConfig project =
        new PluginConfig.Update("ai-code-review", new Config(), Optional.empty()).asPluginConfig();
    return new Configuration(null, null, update.asPluginConfig(), project, "", null, providers);
  }

  @Test
  public void providersAreParsedAndSortedByName() throws Exception {
    Map<String, AIProvider> providers = providers(PROVIDERS_FILE);

    assertEquals(List.of("azure", "local", "openai"), List.copyOf(providers.keySet()));
    assertEquals(AIType.OLLAMA, providers.get("local").getType());
    assertEquals(List.of("qwen2.5-coder", "llama3"), providers.get("local").getModels());
    assertEquals(List.of("gpt-4o", "gpt-4o-mini"), providers.get("openai").getModels());
    // trailing slash of the domain is trimmed
    assertEquals("http://ollama:11434", providers.get("local").getDomain());
    assertEquals("https://api.openai.com", providers.get("openai").getDomain());
  }

  @Test
  public void authorizationHeaderDependsOnTheProviderType() throws Exception {
    Map<String, AIProvider> providers = providers(PROVIDERS_FILE);

    NameValuePair bearer = providers.get("openai").getAuthorizationHeaderInfo();
    assertEquals("Authorization", bearer.getName());
    assertEquals("Bearer sk-test", bearer.getValue());
    assertNull(providers.get("local").getAuthorizationHeaderInfo());
    assertEquals("api-key", providers.get("azure").getAuthorizationHeaderInfo().getName());
  }

  @Test
  public void missingTokenIsReportedOnUseOnly() throws Exception {
    Map<String, AIProvider> providers = providers("[provider \"broken\"]\n    type = CHATGPT\n");

    RuntimeException e =
        assertThrows(
            RuntimeException.class, () -> providers.get("broken").getAuthorizationHeaderInfo());
    assertEquals("token of provider 'broken' is not configured", e.getMessage());
  }

  @Test
  public void invalidTypeIsRejected() {
    assertThrows(
        IllegalArgumentException.class, () -> providers("[provider \"x\"]\n    type = nope\n"));
  }

  @Test
  public void withoutProvidersTheLegacyKeysAreUsed() {
    Configuration config = config(Map.of(), "aiModel", "m1", "aiModels", "m2");

    assertEquals(List.of("m1", "m2"), config.getChatModelIds());
    assertEquals("m1", config.getDefaultChatModelId());
    Configuration.ChatModel model = config.resolveChatModel("m2");
    assertEquals("m2", model.model());
    assertEquals(AIProvider.LEGACY_NAME, model.provider().getName());
    assertNull(config.resolveChatModel("other"));
  }

  @Test
  public void chatModelIdsContainTheProviderName() throws Exception {
    Configuration config = config(providers(PROVIDERS_FILE), "aiProvider", "openai");

    // the default (aiProvider + its first model) first, then every provider sorted by name
    assertEquals(
        List.of(
            "openai/gpt-4o",
            "azure/gpt-4o",
            "local/qwen2.5-coder",
            "local/llama3",
            "openai/gpt-4o-mini"),
        config.getChatModelIds());
    assertEquals("openai/gpt-4o", config.getDefaultChatModelId());
  }

  @Test
  public void aiProvidersLimitsTheChatPanel() throws Exception {
    Configuration config =
        config(providers(PROVIDERS_FILE), "aiProvider", "local", "aiProviders", "local, openai");

    assertEquals(
        List.of("local/qwen2.5-coder", "local/llama3", "openai/gpt-4o", "openai/gpt-4o-mini"),
        config.getChatModelIds());
    assertNull(config.resolveChatModel("azure/gpt-4o"));
  }

  @Test
  public void resolveChatModelFindsTheProvider() throws Exception {
    Configuration config = config(providers(PROVIDERS_FILE), "aiProvider", "openai");

    Configuration.ChatModel model = config.resolveChatModel("local/llama3");
    assertEquals("local", model.provider().getName());
    assertEquals("llama3", model.model());
    // not listed, or provider unknown
    assertNull(config.resolveChatModel("local/unknown"));
    assertNull(config.resolveChatModel("nobody/llama3"));
    assertNull(config.resolveChatModel("llama3"));
    assertNull(config.resolveChatModel(null));
  }

  @Test
  public void activeProviderDrivesTheReviewSettings() throws Exception {
    Map<String, AIProvider> providers = providers(PROVIDERS_FILE);

    Configuration local = config(providers, "aiProvider", "local");
    assertEquals(AIType.OLLAMA, local.getAIType());
    assertEquals("http://ollama:11434", local.getAIDomain());
    assertEquals("qwen2.5-coder", local.getAIModel());

    // without aiProvider the first provider by name is used
    assertEquals(AIType.AZUREOPENAI, config(providers).getAIType());

    // an explicit aiModel wins over the first model of the provider
    assertEquals(
        "llama3", config(providers, "aiProvider", "local", "aiModel", "llama3").getAIModel());
    assertThrows(
        RuntimeException.class, () -> config(providers, "aiProvider", "nobody").getAIType());
  }
}
