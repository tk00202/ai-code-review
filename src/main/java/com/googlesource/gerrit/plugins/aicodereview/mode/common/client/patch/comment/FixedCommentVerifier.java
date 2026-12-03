// Copyright (C) 2026 The Android Open Source Project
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

package com.googlesource.gerrit.plugins.aicodereview.mode.common.client.patch.comment;

import com.google.gerrit.extensions.common.DiffInfo;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.api.gerrit.GerritComment;
import java.util.regex.Pattern;

/** Builds the question that asks the AI whether a change fixes the issue of a review comment. */
public class FixedCommentVerifier {
  public static final String SYSTEM_PROMPT =
      "You are a code review assistant. You are given a review comment and the changes made to the"
          + " file after it was posted. Decide whether the changes fix the issue pointed out in the"
          + " comment. Answer with exactly one word: FIXED if the issue is fixed, NOT_FIXED"
          + " otherwise (also when the changes are unrelated to the issue or you are not sure).";

  public static final String REOPEN_SYSTEM_PROMPT =
      "You are a code review assistant. A review comment was resolved because the issue it points"
          + " out had been fixed. The file has been modified again since. Decide whether the new"
          + " changes bring the issue back. Answer with exactly one word: REOPEN if the issue is"
          + " present again, KEEP otherwise (also when the changes are unrelated to the issue or you"
          + " are not sure).";

  private static final int MAX_DIFF_CHARS = 30_000;
  private static final Pattern REOPEN_ANSWER =
      Pattern.compile("^\\W*REOPEN\\b", Pattern.CASE_INSENSITIVE);
  private static final Pattern FIXED_ANSWER =
      Pattern.compile("^\\W*FIXED\\b", Pattern.CASE_INSENSITIVE);

  private FixedCommentVerifier() {}

  public static String buildUserPrompt(
      GerritComment root, int startLine, int endLine, DiffInfo diff) {
    return "File: "
        + root.getFilename()
        + "\nThe review comment refers to the lines "
        + startLine
        + "-"
        + endLine
        + " of the old version of the file.\n\nReview comment:\n"
        + root.getMessage()
        + "\n\nChanges made after the comment (old line number, then the line; '-' removed, '+'"
        + " added):\n"
        + formatDiff(diff)
        + "\n\nAre the changes fixing the issue? Answer FIXED or NOT_FIXED.";
  }

  public static String buildUserPrompt(DiffInfo diff, FixedCommentsFinder.Thread thread) {
    return buildUserPrompt(thread.root(), thread.startLine(), thread.endLine(), diff);
  }

  public static String buildReopenUserPrompt(DiffInfo diff, FixedCommentsFinder.Thread thread) {
    GerritComment root = thread.root();
    return "File: "
        + root.getFilename()
        + "\n\nReview comment (resolved, it was on the lines "
        + thread.startLine()
        + "-"
        + thread.endLine()
        + " of an earlier version of the file):\n"
        + root.getMessage()
        + "\n\nChanges made after the comment was resolved (old line number, then the line; '-'"
        + " removed, '+' added):\n"
        + formatDiff(diff)
        + "\n\nDo the changes bring the issue back? Answer REOPEN or KEEP.";
  }

  /**
   * The answer must start with REOPEN: anything else is a doubt, and the comment stays resolved.
   */
  public static boolean isReopenAnswer(String answer) {
    return answer != null && REOPEN_ANSWER.matcher(answer.trim()).find();
  }

  /** The answer must start with FIXED: anything else (NOT_FIXED, doubts, other text) is not. */
  public static boolean isFixedAnswer(String answer) {
    return answer != null && FIXED_ANSWER.matcher(answer.trim()).find();
  }

  static String formatDiff(DiffInfo diff) {
    StringBuilder out = new StringBuilder();
    int line = 1;
    for (DiffInfo.ContentEntry entry : diff.content) {
      if (entry.ab != null) {
        for (String text : entry.ab) {
          out.append(String.format("%5d   %s%n", line++, text));
        }
      } else if (entry.skip != null) {
        out.append(String.format("[... %d unchanged lines ...]%n", entry.skip));
        line += entry.skip;
      } else {
        if (entry.a != null) {
          for (String text : entry.a) {
            out.append(String.format("%5d - %s%n", line++, text));
          }
        }
        if (entry.b != null) {
          for (String text : entry.b) {
            out.append(String.format("      + %s%n", text));
          }
        }
      }
      if (out.length() > MAX_DIFF_CHARS) {
        out.setLength(MAX_DIFF_CHARS);
        out.append("\n[... truncated ...]");
        break;
      }
    }
    return out.toString();
  }
}
