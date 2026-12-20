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
import com.googlesource.gerrit.plugins.aicodereview.config.ConfigCreator;
import com.googlesource.gerrit.plugins.aicodereview.config.Configuration;
import java.util.List;

/**
 * {@code GET /changes/{id}/ai-code-review~models}: the models selectable in the Review Agent chat
 * panel for this change (the configured {@code aiModel} plus {@code aiModels}).
 *
 * <p>Note: Gerrit serializes REST output with snake_case field names, so {@code defaultModel} is
 * returned as {@code default_model}.
 */
@Singleton
public class ModelsAction implements RestReadView<ChangeResource> {
  public static class Output {
    public List<String> models;
    public String defaultModel;
    public String gerritUserName;
    // false when the reviews are not enabled for the project: the panel hides the commands
    public boolean reviewEnabled;
  }

  private final ConfigCreator configCreator;

  @Inject
  ModelsAction(ConfigCreator configCreator) {
    this.configCreator = configCreator;
  }

  @Override
  public Response<Output> apply(ChangeResource rsrc) throws Exception {
    Configuration config = configCreator.createConfig(rsrc.getProject(), rsrc.getChange().getKey());
    Output output = new Output();
    output.models = config.getChatModelIds();
    output.defaultModel = config.getDefaultChatModelId();
    output.gerritUserName = config.getGerritUserName();
    output.reviewEnabled = config.isEnabledForProject(rsrc.getProject().get());
    return Response.ok(output);
  }
}
