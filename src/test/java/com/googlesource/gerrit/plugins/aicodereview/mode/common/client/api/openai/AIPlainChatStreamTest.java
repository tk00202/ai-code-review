package com.googlesource.gerrit.plugins.aicodereview.mode.common.client.api.openai;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AIPlainChatStreamTest {
  @Test
  public void textOfTheDeltaIsExtracted() throws Exception {
    assertEquals(
        "Hel",
        AIPlainChat.extractStreamedText("{\"choices\":[{\"delta\":{\"content\":\"Hel\"}}]}"));
  }

  @Test
  public void eventsWithoutTextGiveAnEmptyString() throws Exception {
    assertEquals(
        "",
        AIPlainChat.extractStreamedText("{\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}"));
    assertEquals(
        "", AIPlainChat.extractStreamedText("{\"choices\":[{\"delta\":{\"content\":null}}]}"));
    assertEquals("", AIPlainChat.extractStreamedText("{\"choices\":[]}"));
    assertEquals("", AIPlainChat.extractStreamedText("{\"usage\":{}}"));
  }
}
