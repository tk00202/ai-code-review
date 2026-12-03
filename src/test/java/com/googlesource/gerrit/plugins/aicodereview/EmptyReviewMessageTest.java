package com.googlesource.gerrit.plugins.aicodereview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.googlesource.gerrit.plugins.aicodereview.config.Configuration;
import com.googlesource.gerrit.plugins.aicodereview.localization.Localizer;
import java.util.Locale;
import org.junit.Test;

public class EmptyReviewMessageTest {
  private static final String DEFAULT = "No comments for this Change Set";
  private static final String FORMER = "No update to show for this Change Set";

  private static Localizer localizer(String configured) {
    Configuration config = mock(Configuration.class);
    when(config.getLocaleDefault()).thenReturn(Locale.ENGLISH);
    when(config.getString(Configuration.KEY_EMPTY_REVIEW_MESSAGE, null)).thenReturn(configured);
    return new Localizer(config);
  }

  @Test
  public void defaultMessageWhenNotConfigured() {
    assertEquals(DEFAULT, localizer(null).getEmptyReviewMessage());
    assertEquals(DEFAULT, localizer("   ").getEmptyReviewMessage());
  }

  @Test
  public void configuredMessageIsUsed() {
    assertEquals("新しい指摘はありません", localizer(" 新しい指摘はありません ").getEmptyReviewMessage());
  }

  @Test
  public void bothMessagesAreExcludedFromTheHistory() {
    var excluded = localizer("新しい指摘はありません").getEmptyReviewMessages();
    assertTrue(excluded.contains(DEFAULT));
    assertTrue(excluded.contains(FORMER));
    assertTrue(excluded.contains("新しい指摘はありません"));
  }
}
