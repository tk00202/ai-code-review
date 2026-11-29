package com.googlesource.gerrit.plugins.aicodereview.restapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import com.google.gerrit.extensions.restapi.BadRequestException;
import org.junit.Test;

public class CommandActionTest {
  private static final String BOT = "ai_review";

  @Test
  public void reviewCommandsAddressTheBot() throws Exception {
    assertEquals("@ai_review /review", CommandAction.buildMessage(BOT, "/review"));
    assertEquals("@ai_review /review_last", CommandAction.buildMessage(BOT, "  /review_last  "));
    assertEquals(
        "@ai_review /review --filter=false --debug",
        CommandAction.buildMessage(BOT, "/review --filter=false --debug"));
  }

  @Test
  public void reviewCommandsCarryTheSelectedModel() throws Exception {
    assertEquals(
        "@ai_review /review --model=local/Qwen3.5-4B",
        CommandAction.buildMessage(BOT, "/review", "local/Qwen3.5-4B"));
    assertEquals(
        "@ai_review /review_last --debug --model=gpt-4o",
        CommandAction.buildMessage(BOT, "/review_last --debug", "gpt-4o"));
    assertEquals(
        "@ai_review /review --model=\"my model\"",
        CommandAction.buildMessage(BOT, "/review", "my model"));
    assertEquals("@ai_review /review", CommandAction.buildMessage(BOT, "/review", null));
    assertEquals(
        "@ai_review /directive Be brief",
        CommandAction.buildMessage(BOT, "/directive Be brief", "gpt-4o"));
    assertThrows(
        BadRequestException.class, () -> CommandAction.buildMessage(BOT, "/review", "a\"b"));
  }

  @Test
  public void directiveKeepsItsText() throws Exception {
    assertEquals(
        "@ai_review /directive Focus on security issues",
        CommandAction.buildMessage(BOT, "/directive   Focus on security issues "));
  }

  @Test
  public void unsupportedCommandsAreRejected() {
    for (String command :
        new String[] {
          "/configure --aiModel=x",
          "/unknown",
          "review",
          "/review --aiModel=x",
          "/review --filter=maybe",
          "/review extra",
          "/review\n/configure",
          "/directive",
          "/directive   "
        }) {
      assertThrows(
          command, BadRequestException.class, () -> CommandAction.buildMessage(BOT, command));
    }
  }

  @Test
  public void directiveCannotSmuggleOtherCommands() {
    assertThrows(
        BadRequestException.class,
        () -> CommandAction.buildMessage(BOT, "/directive be nice /configure --aiModel=x"));
    assertThrows(
        BadRequestException.class, () -> CommandAction.buildMessage(BOT, "/directive ok\n/review"));
    assertThrows(
        BadRequestException.class,
        () -> CommandAction.buildMessage(BOT, "/directive " + "a".repeat(2001)));
  }
}
