package com.antigravity.remote.shell.data

enum class SidecarTab {
  FILES,
  GIT,
}

data class SidecarRootInfo(
  val id: String,
  val kind: String,
  val label: String,
  val displayPath: String,
  val exists: Boolean,
  val isGitRepo: Boolean,
)

sealed interface SidecarRpcResult {
  val ok: Boolean
  val error: String
}

data class SidecarRootsResult(
  override val ok: Boolean,
  override val error: String = "",
  val message: String = "",
  val allowRemoteFileView: Boolean = false,
  val activeConversationId: String = "",
  val hasNamedProject: Boolean = false,
  val projectName: String = "",
  val roots: List<SidecarRootInfo> = emptyList(),
) : SidecarRpcResult

data class SidecarFsEntry(
  val name: String,
  val relPath: String,
  val isDir: Boolean,
  val sizeBytes: Long = 0L,
  val mtimeEpochSec: Long = 0L,
  val ext: String = "",
  val previewKind: String = "text",
)

data class SidecarListResult(
  override val ok: Boolean,
  override val error: String = "",
  val message: String = "",
  val rootId: String = "",
  val relPath: String = "",
  val entries: List<SidecarFsEntry> = emptyList(),
  val truncated: Boolean = false,
) : SidecarRpcResult

data class SidecarReadResult(
  override val ok: Boolean,
  override val error: String = "",
  val message: String = "",
  val mode: String = "text",
  val previewKind: String = "text",
  val mimeType: String = "text/plain",
  val name: String = "",
  val relPath: String = "",
  val sizeBytes: Long = 0L,
  val mtimeEpochSec: Long = 0L,
  val startLine: Int = 1,
  val endLine: Int = 0,
  val totalLines: Int = 0,
  val hasMore: Boolean = false,
  val truncatedByBytes: Boolean = false,
  val content: String = "",
  val base64: String = "",
) : SidecarRpcResult

data class SidecarSearchResult(
  override val ok: Boolean,
  override val error: String = "",
  val message: String = "",
  val rootId: String = "",
  val query: String = "",
  val entries: List<SidecarFsEntry> = emptyList(),
  val truncated: Boolean = false,
) : SidecarRpcResult

data class SidecarGitStatusEntry(
  val status: String,
  val relPath: String,
  val staged: Boolean,
  val unstaged: Boolean,
)

data class SidecarGitStatusResult(
  override val ok: Boolean,
  override val error: String = "",
  val message: String = "",
  val isGitRepo: Boolean = false,
  val gitAvailable: Boolean = true,
  val branch: String = "",
  val entries: List<SidecarGitStatusEntry> = emptyList(),
) : SidecarRpcResult

data class SidecarGitDiffResult(
  override val ok: Boolean,
  override val error: String = "",
  val message: String = "",
  val relPath: String = "",
  val diff: String = "",
  val truncated: Boolean = false,
  val isUntracked: Boolean = false,
) : SidecarRpcResult

sealed interface SidecarLocation {
  val rootId: String

  data class Directory(
    override val rootId: String,
    val relPath: String = "",
  ) : SidecarLocation

  data class FilePreview(
    override val rootId: String,
    val relPath: String,
    val fileName: String = "",
  ) : SidecarLocation

  data class GitChanges(
    override val rootId: String,
  ) : SidecarLocation

  data class GitDiff(
    override val rootId: String,
    val relPath: String,
    val gitStatus: String = "",
  ) : SidecarLocation

  data class Search(
    override val rootId: String,
    val query: String,
  ) : SidecarLocation
}

data class SidecarNavHistory(
  val entries: List<SidecarLocation> = emptyList(),
  val cursor: Int = -1,
) {
  val current: SidecarLocation?
    get() = if (cursor in entries.indices) entries[cursor] else null

  val canGoBack: Boolean
    get() = cursor > 0

  val canGoForward: Boolean
    get() = cursor in 0 until (entries.size - 1)

  fun navigateTo(loc: SidecarLocation): SidecarNavHistory {
    val cur = current
    if (cur == loc) return this
    val prefix = if (cursor >= 0 && cursor < entries.size) entries.subList(0, cursor + 1) else emptyList()
    val appended = (prefix + loc)
    val capped = if (appended.size > MAX_HISTORY_SIZE) appended.takeLast(MAX_HISTORY_SIZE) else appended
    return SidecarNavHistory(entries = capped, cursor = capped.lastIndex)
  }

  fun goBack(): SidecarNavHistory {
    if (!canGoBack) return this
    return copy(cursor = cursor - 1)
  }

  fun goForward(): SidecarNavHistory {
    if (!canGoForward) return this
    return copy(cursor = cursor + 1)
  }

  fun clear(): SidecarNavHistory = SidecarNavHistory()

  companion object {
    private const val MAX_HISTORY_SIZE = 100

    fun parentRelPath(relPath: String): String {
      val clean = relPath.replace('\\', '/').trim().trim('/')
      if (clean.isEmpty()) return ""
      val idx = clean.lastIndexOf('/')
      return if (idx <= 0) "" else clean.substring(0, idx)
    }
  }
}

data class SidecarRecentFile(
  val accountId: String = "",
  val rootId: String,
  val rootLabel: String = "",
  val relPath: String,
  val name: String,
  val previewKind: String = "text",
  val sizeBytes: Long = 0L,
  val openedAtEpochMs: Long = 0L,
)

data class SidecarFilesUiState(
  val isLoading: Boolean = false,
  val isLoadingMoreLines: Boolean = false,
  val isDownloading: Boolean = false,
  val errorCode: String = "",
  val errorMessage: String? = null,
  val toastMessage: String? = null,
  val allowRemoteFileView: Boolean = false,
  val activeConversationId: String = "",
  val hasNamedProject: Boolean = false,
  val projectName: String = "",
  val roots: List<SidecarRootInfo> = emptyList(),
  val activeRootId: String = "",
  val activeTab: SidecarTab = SidecarTab.FILES,
  val currentDirRelPath: String = "",
  val entries: List<SidecarFsEntry> = emptyList(),
  val listTruncated: Boolean = false,
  val includeIgnored: Boolean = false,
  val searchQuery: String = "",
  val searchResults: List<SidecarFsEntry>? = null,
  val searchTruncated: Boolean = false,
  val gitStatus: SidecarGitStatusResult? = null,
  val previewFile: SidecarReadResult? = null,
  val previewDiff: SidecarGitDiffResult? = null,
  val previewDiffStatus: String = "",
  val navHistory: SidecarNavHistory = SidecarNavHistory(),
  val recentFiles: List<SidecarRecentFile> = emptyList(),
) {
  val activeRoot: SidecarRootInfo?
    get() = roots.firstOrNull { it.id == activeRootId } ?: roots.firstOrNull()

  val isViewingDetail: Boolean
    get() = previewFile != null || previewDiff != null
}
