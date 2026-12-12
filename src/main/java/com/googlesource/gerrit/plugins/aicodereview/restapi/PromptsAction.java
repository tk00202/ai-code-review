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

package com.googlesource.gerrit.plugins.aicodereview.restapi;

import com.google.gerrit.extensions.restapi.Response;
import com.google.gerrit.extensions.restapi.RestReadView;
import com.google.gerrit.server.change.ChangeResource;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.googlesource.gerrit.plugins.aicodereview.config.ChatPrompt;
import com.googlesource.gerrit.plugins.aicodereview.config.ConfigCreator;
import java.util.List;

/**
 * {@code GET /changes/{id}/ai-code-review~prompts}: the prompts offered as buttons by the Review
 * Agent chat panel for this change (see {@link ChatPrompt}).
 */
@Singleton
public class PromptsAction implements RestReadView<ChangeResource> {
  public static class Output {
    public List<ChatPrompt> prompts;
  }

  private final ConfigCreator configCreator;

  @Inject
  PromptsAction(ConfigCreator configCreator) {
    this.configCreator = configCreator;
  }

  @Override
  public Response<Output> apply(ChangeResource rsrc) throws Exception {
    Output output = new Output();
    output.prompts = configCreator.getChatPrompts(rsrc.getProject());
    return Response.ok(output);
  }
}
