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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.google.gerrit.server.config.PluginConfig;
import java.util.Optional;
import org.eclipse.jgit.errors.ConfigInvalidException;
import org.eclipse.jgit.lib.Config;
import org.junit.Test;

public class ProjectFileSettingsTest {
  private static final String PLUGIN = "ai-code-review";

  private static Config parse(String text) throws ConfigInvalidException {
    Config config = new Config();
    config.fromText(text);
    return config;
  }

  private static PluginConfig projectConfig(String text) throws ConfigInvalidException {
    return new PluginConfig.Update(PLUGIN, parse(text), Optional.empty()).asPluginConfig();
  }

  @Test
  public void withoutSectionTheProjectConfigIsUsedAsIs() throws Exception {
    PluginConfig base = projectConfig("[plugin \"ai-code-review\"]\n\taiModel = a\n");
    Config file = parse("[prompt \"x\"]\n\ttext = hello\n");
    assertSame(base, ConfigCreator.mergeProjectFile(base, file, PLUGIN));
  }

  @Test
  public void theFileTakesPrecedenceAndCompletesTheProjectConfig() throws Exception {
    PluginConfig base =
        projectConfig("[plugin \"ai-code-review\"]\n\taiModel = a\n\taiTemperature = 0.2\n");
    Config file = parse("[plugin \"ai-code-review\"]\n\taiModel = b\n\taiStreamOutput = true\n");
    PluginConfig merged = ConfigCreator.mergeProjectFile(base, file, PLUGIN);
    assertEquals("b", merged.getString("aiModel"));
    assertEquals("0.2", merged.getString("aiTemperature"));
    assertEquals("true", merged.getString("aiStreamOutput"));
  }

  @Test
  public void repeatedKeysAreKept() throws Exception {
    PluginConfig base = projectConfig("");
    Config file = parse("[plugin \"ai-code-review\"]\n\taiModels = a\n\taiModels = b\n");
    PluginConfig merged = ConfigCreator.mergeProjectFile(base, file, PLUGIN);
    assertArrayEquals(new String[] {"a", "b"}, merged.getStringList("aiModels"));
  }

  @Test
  public void unsetKeysStayUnset() throws Exception {
    PluginConfig merged =
        ConfigCreator.mergeProjectFile(
            projectConfig(""), parse("[plugin \"ai-code-review\"]\n\taiModel = b\n"), PLUGIN);
    assertNull(merged.getString("aiTemperature"));
  }
}
