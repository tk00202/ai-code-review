package com.googlesource.gerrit.plugins.aicodereview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.googlesource.gerrit.plugins.aicodereview.config.AIProvider;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.api.openai.AIChatCompletionRequest;
import com.googlesource.gerrit.plugins.aicodereview.utils.GsonUtils;
import java.util.List;
import java.util.Map;
import org.eclipse.jgit.lib.Config;
import org.junit.Test;

public class ModelEffortTest {
  private static final List<String> MODELS = List.of("gpt-5", "gpt-5-mini", "gpt-4o");

  @Test
  public void itemsAreParsed() {
    Map<String, String> efforts =
        AIProvider.parseModelEfforts("p", MODELS, List.of(" gpt-5 = HIGH , gpt-5-mini=low"));
    assertEquals(Map.of("gpt-5", "high", "gpt-5-mini", "low"), efforts);
  }

  @Test
  public void invalidItemsAreIgnoredAndTheLastValueWins() {
    Map<String, String> efforts =
        AIProvider.parseModelEfforts(
            "p",
            MODELS,
            List.of("gpt-5, gpt-4o=extreme, =low, other=low, gpt-5-mini=low", "gpt-5-mini=high"));
    assertEquals(Map.of("gpt-5-mini", "high"), efforts);
  }

  @Test
  public void modelsAreNotCheckedWhenTheProviderListsNone() {
    assertEquals(
        Map.of("any=model", "low"),
        AIProvider.parseModelEfforts("p", List.of(), List.of("any=model=low")));
  }

  @Test
  public void providerReadsTheEffortsFromTheConfig() throws Exception {
    Config config = new Config();
    config.fromText(
        "[provider \"openai\"]\n" + "\tmodels = gpt-5, gpt-4o\n" + "\tmodelEfforts = gpt-5=high\n");
    AIProvider provider = AIProvider.loadAll(config).get("openai");
    assertEquals("high", provider.getEffort("gpt-5"));
    assertNull(provider.getEffort("gpt-4o"));
  }

  @Test
  public void effortIsSentOnlyWhenSet() {
    var gson = GsonUtils.getNoEscapedGson();
    assertFalse(
        gson.toJson(AIChatCompletionRequest.builder().model("m").build())
            .contains("reasoning_effort"));
    assertTrue(
        gson.toJson(AIChatCompletionRequest.builder().model("m").reasoningEffort("low").build())
            .contains("\"reasoning_effort\":\"low\""));
  }
}
