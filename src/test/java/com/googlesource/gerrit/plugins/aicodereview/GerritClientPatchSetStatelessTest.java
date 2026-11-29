package com.googlesource.gerrit.plugins.aicodereview;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gerrit.entities.BranchNameKey;
import com.google.gerrit.entities.Change;
import com.google.gerrit.entities.Project;
import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
import com.google.gerrit.extensions.api.changes.Changes;
import com.google.gerrit.extensions.api.changes.FileApi;
import com.google.gerrit.extensions.api.changes.RevisionApi;
import com.google.gerrit.extensions.client.ListChangesOption;
import com.google.gerrit.extensions.common.ChangeInfo;
import com.google.gerrit.extensions.common.DiffInfo;
import com.google.gerrit.extensions.common.FileInfo;
import com.google.gerrit.server.account.AccountCache;
import com.google.gerrit.server.util.ManualRequestContext;
import com.google.gson.Gson;
import com.googlesource.gerrit.plugins.aicodereview.config.Configuration;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.client.api.gerrit.GerritChange;
import com.googlesource.gerrit.plugins.aicodereview.mode.common.model.data.ChangeSetData;
import com.googlesource.gerrit.plugins.aicodereview.mode.stateless.client.api.gerrit.GerritClientPatchSetStateless;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;

/**
 * Reviewing only the last Patch Set (`/review_last`) must diff against the previous Patch Set. The
 * Patch Set number used to be passed to `files(int)` / `diff(int)`, which take a parent number:
 * Gerrit rejected it ("invalid parent number") as soon as the change had 3 Patch Sets or more.
 */
public class GerritClientPatchSetStatelessTest {
  private static final int PATCH_SETS = 7;

  private final RevisionApi revisionApi = mock(RevisionApi.class);
  private final FileApi fileApi = mock(FileApi.class);
  private GerritClientPatchSetStateless client;
  private GerritChange change;

  @Before
  public void setUp() throws Exception {
    Configuration config = mock(Configuration.class);
    GerritApi gerritApi = mock(GerritApi.class);
    Changes changes = mock(Changes.class);
    ChangeApi changeApi = mock(ChangeApi.class);
    when(config.getGerritApi()).thenReturn(gerritApi);
    when(config.openRequestContext()).thenReturn(mock(ManualRequestContext.class));
    when(config.getEnabledFileExtensions()).thenReturn(List.of(".py"));
    when(config.getAIReviewCommitMessages()).thenReturn(true);
    when(config.getMaxReviewFileSize()).thenReturn(10000);

    change =
        new GerritChange(
            Project.nameKey("test"),
            BranchNameKey.create(Project.nameKey("test"), "master"),
            Change.key("I5048bd0854edce06618a2e3650cd0a130ddb85af"));
    when(gerritApi.changes()).thenReturn(changes);
    when(changes.id("test", "master", change.getChangeKey().get())).thenReturn(changeApi);
    when(changeApi.current()).thenReturn(revisionApi);

    ChangeInfo changeInfo = new ChangeInfo();
    changeInfo.revisions = new LinkedHashMap<>();
    for (int i = 1; i <= PATCH_SETS; i++) {
      changeInfo.revisions.put("sha" + i, null);
    }
    when(changeApi.get(ListChangesOption.ALL_REVISIONS)).thenReturn(changeInfo);

    FileInfo fileInfo = new FileInfo();
    fileInfo.size = 10L;
    when(revisionApi.file("test_file.py")).thenReturn(fileApi);
    try (Reader reader =
        new InputStreamReader(
            getClass().getResourceAsStream("/__files/stateless/gerritPatchSetDiffTestFile.json"),
            StandardCharsets.UTF_8)) {
      DiffInfo diff = new Gson().fromJson(reader, DiffInfo.class);
      when(fileApi.diff("6")).thenReturn(diff);
      when(fileApi.diff(0)).thenReturn(diff);
    }
    Map<String, FileInfo> files = Map.of("test_file.py", fileInfo);
    when(revisionApi.files("6")).thenReturn(files);
    when(revisionApi.files(0)).thenReturn(files);

    client = new GerritClientPatchSetStateless(config, mock(AccountCache.class));
  }

  private static ChangeSetData changeSetData(boolean lastPatchSetOnly) {
    ChangeSetData data = new ChangeSetData(1, -1, 1);
    data.setForcedReviewLastPatchSet(lastPatchSetOnly);
    return data;
  }

  @Test
  public void lastPatchSetIsComparedWithThePreviousPatchSet() throws Exception {
    client.retrieveRevisionBase(change);
    assertEquals(Integer.valueOf(PATCH_SETS - 1), client.getRevisionBase());

    client.getPatchSet(changeSetData(true), change);

    verify(revisionApi).files("6");
    verify(fileApi).diff("6");
    verify(revisionApi, never()).files(anyInt());
    verify(fileApi, never()).diff(anyInt());
  }

  @Test
  public void changeSetIsComparedWithItsBase() throws Exception {
    client.retrieveRevisionBase(change);

    client.getPatchSet(changeSetData(false), change);

    verify(revisionApi).files(0);
    verify(fileApi).diff(0);
    verify(revisionApi, never()).files("6");
    verify(fileApi, never()).diff("6");
  }
}
