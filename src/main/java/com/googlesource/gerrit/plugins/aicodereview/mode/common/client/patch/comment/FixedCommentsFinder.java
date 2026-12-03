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
import com.googlesource.gerrit.plugins.aicodereview.settings.Settings;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds the inline comments of the bot that can be resolved because the code they refer to has been
 * modified in a later Patch Set.
 */
public class FixedCommentsFinder {
  /** An unresolved thread started by the bot: its first comment and the last one. */
  public record Thread(GerritComment root, GerritComment last) {
    /** The first and the last line commented in the Patch Set of the root comment. */
    public int startLine() {
      return root.getRange() != null ? root.getRange().startLine : root.getLine();
    }

    public int endLine() {
      return root.getRange() != null ? root.getRange().endLine : root.getLine();
    }
  }

  private FixedCommentsFinder() {}

  /**
   * @return the unresolved threads started by the bot with an inline comment on a Patch Set older
   *     than {@code currentPatchSet}. A thread is unresolved when its latest comment is.
   */
  public static List<Thread> findUnresolvedBotThreads(
      Collection<GerritComment> comments, int botAccountId, int currentPatchSet) {
    return findBotThreads(comments, botAccountId, currentPatchSet, true);
  }

  /**
   * The threads started by the bot with an inline comment on a Patch Set older than {@code
   * currentPatchSet}, either only the unresolved ones or all of them.
   */
  private static List<Thread> findBotThreads(
      Collection<GerritComment> comments,
      int botAccountId,
      int currentPatchSet,
      boolean onlyUnresolved) {
    Map<String, GerritComment> byId = new HashMap<>();
    comments.forEach(comment -> byId.put(comment.getId(), comment));

    // The latest comment of each thread, by the id of its root
    Map<String, GerritComment> lastByRoot = new HashMap<>();
    for (GerritComment comment : comments) {
      GerritComment root = getRoot(comment, byId);
      lastByRoot.merge(
          root.getId(),
          comment,
          (a, b) ->
              Comparator.comparing(FixedCommentsFinder::getUpdated).compare(a, b) > 0 ? a : b);
    }

    List<Thread> threads = new ArrayList<>();
    for (Map.Entry<String, GerritComment> entry : lastByRoot.entrySet()) {
      GerritComment root = byId.get(entry.getKey());
      GerritComment last = entry.getValue();
      if (root.getAuthor() != null
          && root.getAuthor().getAccountId() == botAccountId
          && !root.isPatchSetComment()
          && root.getInReplyTo() == null
          && root.getOneBasedPatchSet() < currentPatchSet
          && (root.getLine() != null || root.getRange() != null)
          && (!onlyUnresolved || Boolean.TRUE.equals(last.getUnresolved()))) {
        threads.add(new Thread(root, last));
      }
    }
    return threads;
  }

  /**
   * @return the threads started by the bot with an inline comment, whose last comment is a reply of
   *     the bot that resolved it because the issue had been fixed (see {@link
   *     Settings#GERRIT_TAG_FIXED}), posted on a Patch Set older than {@code currentPatchSet}
   */
  public static List<Thread> findAutoResolvedThreads(
      Collection<GerritComment> comments, int botAccountId, int currentPatchSet) {
    List<Thread> threads = new ArrayList<>();
    for (Thread thread : findBotThreads(comments, botAccountId, currentPatchSet, false)) {
      GerritComment last = thread.last();
      if (last != thread.root()
          && last.getAuthor() != null
          && last.getAuthor().getAccountId() == botAccountId
          && last.isResolved()
          && last.getOneBasedPatchSet() < currentPatchSet
          && (Settings.GERRIT_TAG_FIXED.equals(last.getTag())
              || Settings.GERRIT_DEFAULT_MESSAGE_DONE.equals(last.getMessage()))) {
        threads.add(thread);
      }
    }
    return threads;
  }

  /**
   * @return true if the diff contains any modified, removed or added line
   */
  public static boolean isFileChanged(DiffInfo diff) {
    if (diff == null || diff.content == null) {
      return false;
    }
    return diff.content.stream()
        .anyMatch(
            entry ->
                (entry.a != null && !entry.a.isEmpty()) || (entry.b != null && !entry.b.isEmpty()));
  }

  /**
   * @param diff the difference between the Patch Set of the comment (side A) and the current one
   * @return true if any of the lines {@code startLine}..{@code endLine} of side A has been modified
   *     or removed, or if some code has been inserted among them
   */
  public static boolean isCodeChanged(DiffInfo diff, int startLine, int endLine) {
    if (diff == null || diff.content == null) {
      return false;
    }
    int line = 1; // Line of side A at the beginning of the entry
    for (DiffInfo.ContentEntry entry : diff.content) {
      if (entry.ab != null) {
        line += entry.ab.size();
      } else if (entry.skip != null) {
        line += entry.skip;
      } else {
        int removed = entry.a == null ? 0 : entry.a.size();
        boolean inserted = entry.b != null && !entry.b.isEmpty();
        if (removed > 0 && line <= endLine && line + removed - 1 >= startLine) {
          return true;
        }
        if (removed == 0 && inserted && line > startLine && line <= endLine) {
          return true;
        }
        line += removed;
      }
      if (line > endLine + 1) {
        break;
      }
    }
    return false;
  }

  private static GerritComment getRoot(GerritComment comment, Map<String, GerritComment> byId) {
    GerritComment root = comment;
    // Bounded by the number of comments, in case of inconsistent data
    for (int i = 0; i < byId.size() && root.getInReplyTo() != null; i++) {
      GerritComment parent = byId.get(root.getInReplyTo());
      if (parent == null) {
        break;
      }
      root = parent;
    }
    return root;
  }

  private static String getUpdated(GerritComment comment) {
    return comment.getUpdated() == null ? "" : comment.getUpdated();
  }
}
