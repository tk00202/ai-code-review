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

package com.googlesource.gerrit.plugins.aicodereview;

import com.google.gerrit.extensions.restapi.RestApiModule;
import com.google.gerrit.server.change.ChangeResource;
import com.google.gerrit.server.events.EventListener;
import com.google.inject.AbstractModule;
import com.google.inject.multibindings.Multibinder;
import com.googlesource.gerrit.plugins.aicodereview.listener.GerritListener;
import com.googlesource.gerrit.plugins.aicodereview.restapi.ChatAction;
import com.googlesource.gerrit.plugins.aicodereview.restapi.CommandAction;
import com.googlesource.gerrit.plugins.aicodereview.restapi.ModelsAction;
import com.googlesource.gerrit.plugins.aicodereview.restapi.PromptsAction;

public class Module extends AbstractModule {
  @Override
  protected void configure() {
    Multibinder<EventListener> eventListenerBinder =
        Multibinder.newSetBinder(binder(), EventListener.class);
    eventListenerBinder.addBinding().to(GerritListener.class);

    // Backend for the Review Agent chat panel (see static/ai-code-review.js).
    install(
        new RestApiModule() {
          @Override
          protected void configure() {
            post(ChangeResource.CHANGE_KIND, "chat").to(ChatAction.class);
            get(ChangeResource.CHANGE_KIND, "models").to(ModelsAction.class);
            post(ChangeResource.CHANGE_KIND, "command").to(CommandAction.class);
            get(ChangeResource.CHANGE_KIND, "prompts").to(PromptsAction.class);
          }
        });
  }
}
