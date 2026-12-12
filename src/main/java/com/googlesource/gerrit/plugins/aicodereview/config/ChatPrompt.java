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

package com.googlesource.gerrit.plugins.aicodereview.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.jgit.lib.Config;

/**
 * A prompt that the Review Agent chat panel offers as a button, defined in a {@code [prompt "id"]}
 * subsection of an {@code ai-code-review.config} file.
 */
@Slf4j
public record ChatPrompt(String id, String title, String text) {
  public static final String SECTION = "prompt";

  private static final String KEY_TITLE = "title";
  private static final String KEY_TEXT = "text";

  /**
   * Reads the prompts of the configurations, in the order given: a prompt with the same id as an
   * earlier one replaces it. The prompts of one configuration are sorted by id; the ones without
   * {@code text} are ignored (with a warning).
   */
  public static List<ChatPrompt> loadAll(Config... configs) {
    Map<String, ChatPrompt> prompts = new LinkedHashMap<>();
    for (Config config : configs) {
      for (String id : new TreeSet<>(config.getSubsections(SECTION))) {
        String text = config.getString(SECTION, id, KEY_TEXT);
        if (text == null || text.isBlank()) {
          log.warn("Prompt '{}' ignored: it has no {}", id, KEY_TEXT);
          prompts.remove(id);
          continue;
        }
        String title = config.getString(SECTION, id, KEY_TITLE);
        prompts.put(
            id,
            new ChatPrompt(id, title == null || title.isBlank() ? id : title.trim(), text.trim()));
      }
    }
    return new ArrayList<>(prompts.values());
  }
}
