// Copyright (C) 2024 The Android Open Source Project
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

package com.googlesource.gerrit.plugins.aicodereview.localization;

import com.google.inject.Inject;
import com.googlesource.gerrit.plugins.aicodereview.config.Configuration;
import java.util.HashSet;
import java.util.List;
import java.util.ResourceBundle;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class Localizer {
  private static final String EMPTY_REVIEW_KEY = "message.empty.review";
  // Default message of the previous versions: the comments already posted must still be ignored
  private static final String FORMER_EMPTY_REVIEW_MESSAGE = "No update to show for this Change Set";

  private final Configuration config;
  private final ResourceBundle resourceBundle;

  @Inject
  public Localizer(Configuration config) {
    this.config = config;
    this.resourceBundle =
        ResourceBundle.getBundle("localization.localTexts", config.getLocaleDefault());
  }

  public String getText(String key) {
    return resourceBundle.getString(key);
  }

  /** Message posted when there is nothing to show: {@code aiEmptyReviewMessage} or the default. */
  public String getEmptyReviewMessage() {
    String message = config.getString(Configuration.KEY_EMPTY_REVIEW_MESSAGE, null);
    return message == null || message.isBlank() ? getText(EMPTY_REVIEW_KEY) : message.trim();
  }

  /**
   * The messages that are never part of the history: the default, the former and the configured.
   */
  public Set<String> getEmptyReviewMessages() {
    return new HashSet<>(
        List.of(getText(EMPTY_REVIEW_KEY), FORMER_EMPTY_REVIEW_MESSAGE, getEmptyReviewMessage()));
  }
}
