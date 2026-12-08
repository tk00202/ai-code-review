package com.googlesource.gerrit.plugins.aicodereview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.googlesource.gerrit.plugins.aicodereview.config.Configuration;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.api.gerrit.GerritClientAccount;
import java.util.List;
import org.junit.Test;

public class TopicFilterTest {
  private static GerritClientAccount account(String enabledFilter, String disabledFilter) {
    Configuration config = mock(Configuration.class);
    when(config.getEnabledTopicFilter()).thenReturn(Configuration.splitConfig(enabledFilter));
    when(config.getDisabledTopicFilter()).thenReturn(Configuration.splitConfig(disabledFilter));
    return new GerritClientAccount(config, null);
  }

  @Test
  public void emptyValueGivesNoItems() {
    assertEquals(List.of(), Configuration.splitConfig(""));
    assertEquals(List.of(), Configuration.splitConfig("  "));
    assertEquals(List.of("a", "b"), Configuration.splitConfig(" a , b,, "));
  }

  @Test
  public void topicIsNotFilteredWhenNoFilterIsConfigured() {
    GerritClientAccount account = account("ALL", "");
    assertFalse(account.isDisabledTopic("my-topic"));
    assertFalse(account.isDisabledTopic(""));
  }

  @Test
  public void disabledTopicFilterMatchesPartOfTheTopic() {
    GerritClientAccount account = account("ALL", "wip, draft");
    assertTrue(account.isDisabledTopic("feature-wip"));
    assertFalse(account.isDisabledTopic("feature"));
    assertFalse(account.isDisabledTopic(""));
  }

  @Test
  public void enabledTopicFilterLimitsTheTopics() {
    GerritClientAccount account = account("review", "");
    assertFalse(account.isDisabledTopic("review-1"));
    assertTrue(account.isDisabledTopic("other"));
  }
}
