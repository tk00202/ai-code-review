package com.googlesource.gerrit.plugins.aicodereview;

import static org.junit.Assert.assertEquals;

import com.google.gerrit.server.config.PluginConfig;
import com.googlesource.gerrit.plugins.aicodereview.config.Configuration;
import java.util.List;
import java.util.Optional;
import org.eclipse.jgit.lib.Config;
import org.junit.Test;

public class AIModelsConfigTest {
  private static Configuration config(String aiModel, String aiModels) {
    return config(aiModel, aiModels, null, null);
  }

  private static Configuration config(
      String aiModel, String aiModels, String aiSystemPrompt, String aiChatSystemPrompt) {
    PluginConfig.Update update =
        new PluginConfig.Update("ai-code-review", new Config(), Optional.empty());
    if (aiSystemPrompt != null) {
      update.setString("aiSystemPrompt", aiSystemPrompt);
    }
    if (aiChatSystemPrompt != null) {
      update.setString("aiChatSystemPrompt", aiChatSystemPrompt);
    }
    if (aiModel != null) {
      update.setString("aiModel", aiModel);
    }
    if (aiModels != null) {
      update.setString("aiModels", aiModels);
    }
    PluginConfig global = update.asPluginConfig();
    PluginConfig project =
        new PluginConfig.Update("ai-code-review", new Config(), Optional.empty()).asPluginConfig();
    return new Configuration(null, null, global, project, "", null);
  }

  @Test
  public void defaultModelIsAlwaysFirst() {
    assertEquals(List.of("gpt-4o"), config(null, null).getAIModels());
    assertEquals(List.of("m1", "m2", "m3"), config("m1", "m2, m3").getAIModels());
  }

  @Test
  public void duplicatesAndBlanksAreIgnored() {
    assertEquals(List.of("m1", "m2"), config("m1", "m1,,m2, m2").getAIModels());
  }

  @Test
  public void chatSystemPromptIsIndependentOfAiSystemPrompt() {
    assertEquals(
        Configuration.DEFAULT_AI_CHAT_PANEL_SYSTEM_PROMPT,
        config(null, null, "Review in Japanese", null).getAIChatSystemPrompt());
    assertEquals(
        "Answer in Japanese",
        config(null, null, "Review in English", "Answer in Japanese").getAIChatSystemPrompt());
  }
}
