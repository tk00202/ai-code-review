package com.googlesource.gerrit.plugins.aicodereview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.api.openai.AIChatResponseContent;
import com.googlesource.gerrit.plugins.aicodereview.utils.GsonUtils;
import org.junit.Test;

/** Models do not always return an integer `score`: decimals and missing values must not fail. */
public class AIChatReplyScoreTest {
  private static Double score(String json) {
    String content = "{\"replies\":[{\"reply\":\"x\"" + json + "}]}";
    return GsonUtils.getGson()
        .fromJson(content, AIChatResponseContent.class)
        .getReplies()
        .get(0)
        .getScore();
  }

  @Test
  public void integersAndDecimalsAreAccepted() {
    assertEquals(-1.0, score(",\"score\":-1"), 0);
    assertEquals(1.0, score(",\"score\":1.0"), 0);
    assertEquals(0.1, score(",\"score\":0.1"), 0);
    assertEquals(-0.2, score(",\"score\":-0.2"), 0);
    assertEquals(-0.5, score(",\"score\":\"-0.5\""), 0);
  }

  @Test
  public void missingScoreIsNull() {
    assertNull(score(""));
    assertNull(score(",\"score\":null"));
  }
}
