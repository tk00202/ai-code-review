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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ProjectEnabledTest {
  @Test
  public void disabledByDefault() {
    assertFalse(Configuration.isEnabledForProject(false, "", "p", false));
  }

  @Test
  public void enabledGlobally() {
    assertTrue(Configuration.isEnabledForProject(true, "", "p", false));
  }

  @Test
  public void enabledByTheListOfProjects() {
    assertTrue(Configuration.isEnabledForProject(false, "a, p ,b", "p", false));
    assertFalse(Configuration.isEnabledForProject(false, "a,b", "p", false));
  }

  @Test
  public void enabledByTheProject() {
    assertTrue(Configuration.isEnabledForProject(false, "", "p", true));
  }
}
