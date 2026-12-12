package com.googlesource.gerrit.plugins.aicodereview;

import static org.junit.Assert.assertEquals;

import com.googlesource.gerrit.plugins.aicodereview.config.ChatPrompt;
import java.util.List;
import org.eclipse.jgit.lib.Config;
import org.junit.Test;

public class ChatPromptTest {
  private static Config config(String text) throws Exception {
    Config config = new Config();
    config.fromText(text);
    return config;
  }

  @Test
  public void promptsAreReadSortedById() throws Exception {
    List<ChatPrompt> prompts =
        ChatPrompt.loadAll(
            config(
                "[prompt \"security\"]\n\ttitle = Security\n\ttext = Check the security\n"
                    + "[prompt \"perf\"]\n\ttext = Check the performance\n"));
    assertEquals(
        List.of(
            new ChatPrompt("perf", "perf", "Check the performance"),
            new ChatPrompt("security", "Security", "Check the security")),
        prompts);
  }

  @Test
  public void laterConfigurationReplacesThePromptsWithTheSameId() throws Exception {
    List<ChatPrompt> prompts =
        ChatPrompt.loadAll(
            config("[prompt \"a\"]\n\ttext = global a\n" + "[prompt \"b\"]\n\ttext = global b\n"),
            config("[prompt \"b\"]\n\ttext = project b\n[prompt \"c\"]\n\ttext = project c\n"));
    assertEquals(
        List.of(
            new ChatPrompt("a", "a", "global a"),
            new ChatPrompt("b", "b", "project b"),
            new ChatPrompt("c", "c", "project c")),
        prompts);
  }

  @Test
  public void promptWithoutTextIsIgnoredAndRemovesTheInheritedOne() throws Exception {
    List<ChatPrompt> prompts =
        ChatPrompt.loadAll(
            config("[prompt \"a\"]\n\ttext = global a\n[prompt \"b\"]\n\ttext = global b\n"),
            config("[prompt \"a\"]\n\ttitle = no text\n"));
    assertEquals(List.of(new ChatPrompt("b", "b", "global b")), prompts);
  }

  @Test
  public void multilineTextCanBeWrittenWithEscapes() throws Exception {
    List<ChatPrompt> prompts =
        ChatPrompt.loadAll(config("[prompt \"a\"]\n\ttext = line 1\\nline 2\n"));
    assertEquals("line 1\nline 2", prompts.get(0).text());
  }
}
