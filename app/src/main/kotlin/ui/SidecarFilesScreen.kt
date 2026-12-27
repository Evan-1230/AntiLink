package com.antigravity.remote.shell.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Base64
import android.util.Log
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.remote.shell.ui.theme.LiquidGlassLevel
import com.antigravity.remote.shell.ui.theme.LiquidGlassSurface
import com.antigravity.remote.shell.ui.theme.LocalLiquidGlassConfig
import com.antigravity.remote.shell.ui.theme.liquidGlassChrome
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.data.SidecarFilesUiState
import com.antigravity.remote.shell.data.SidecarFsEntry
import com.antigravity.remote.shell.data.SidecarGitDiffResult
import com.antigravity.remote.shell.data.SidecarGitStatusEntry
import com.antigravity.remote.shell.data.SidecarReadResult
import com.antigravity.remote.shell.data.SidecarRootInfo
import com.antigravity.remote.shell.data.SidecarTab
import com.antigravity.remote.shell.i18n.LocalAppResources
import com.antigravity.remote.shell.i18n.appString
import com.antigravity.remote.shell.plugin.BuiltInPlugins
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SidecarFilesScreen(
  uiState: ShellUiState,
  onClose: () -> Unit,
  onNavigateBack: () -> Unit,
  onNavigateForward: () -> Unit,
  onNavigateUp: () -> Unit,
  onSystemBack: () -> Unit,
  onRefresh: () -> Unit,
  onSelectRoot: (String) -> Unit,
  onSelectTab: (SidecarTab) -> Unit,
  onOpenDir: (String, String) -> Unit,
  onOpenFile: (String, String, String) -> Unit,
  onLoadMoreLines: () -> Unit,
  onSearch: (String) -> Unit,
  onOpenGitDiff: (String, String, String) -> Unit,
  onToggleIncludeIgnored: () -> Unit,
  onDownloadCurrentFile: (Context) -> Unit,
  onInsertReference: (String) -> Unit,
  onCopyRelativePath: (Context, String) -> Unit,
  onClearToast: () -> Unit,
) {
  val context = LocalContext.current
  val appContext = remember(context) { context.applicationContext }
  val isZhUi = isZhUiResources(LocalAppResources.current)
  val sf = uiState.sidecarFiles
  val pluginSettings = uiState.plugins
    .firstOrNull { it.manifest.id == BuiltInPlugins.ID_SIDECAR_FILES }
    ?.effectiveSettings()
    .orEmpty()
  val defaultWrap = pluginSettings["codeWordWrap"]?.let { it.equals("true", true) || it == "1" } ?: false
  val defaultFontSp = (pluginSettings["codeFontSizeSp"]?.toFloatOrNull() ?: 12f).coerceIn(10f, 18f)

  var showFindInFile by remember { mutableStateOf(false) }
  var searchDraft by remember(sf.activeRootId, sf.searchQuery) { mutableStateOf(sf.searchQuery) }

  BackHandler(enabled = true) {
    if (showFindInFile) {
      showFindInFile = false
    } else if (sf.searchResults != null) {
      searchDraft = ""
      onSearch("")
    } else {
      onSystemBack()
    }
  }

  LaunchedEffect(sf.previewFile?.relPath, sf.previewDiff?.relPath) {
    showFindInFile = false
  }

  LaunchedEffect(sf.toastMessage) {
    if (!sf.toastMessage.isNullOrBlank()) {
      delay(2400L)
      onClearToast()
    }
  }

  val activeRoot = sf.activeRoot
  val headerTitle = when {
    sf.previewFile != null -> sf.previewFile.name.ifBlank { sf.previewFile.relPath.substringAfterLast('/') }
    sf.previewDiff != null -> sf.previewDiff.relPath.substringAfterLast('/')
    sf.currentDirRelPath.isNotBlank() -> sf.currentDirRelPath.substringAfterLast('/')
    activeRoot != null -> activeRoot.label
    else -> appString(R.string.sidecar_title)
  }
  val headerSubtitle = activeRoot?.displayPath?.ifBlank { activeRoot.label }
    ?: appString(R.string.sidecar_readonly_badge)
  val canNavigateUp = sf.isViewingDetail || sf.currentDirRelPath.isNotBlank() || sf.searchResults != null

  val lgConfig = LocalLiquidGlassConfig.current
  val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    containerColor = if (lgConfig.isNativeActive) Color.Transparent else MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        modifier = Modifier
          .liquidGlassChrome(
            topStart = 0.dp,
            topEnd = 0.dp,
            bottomEnd = 0.dp,
            bottomStart = 0.dp,
            level = LiquidGlassLevel.BAR,
            isDark = isDarkSurface,
            config = lgConfig,
          )
          .statusBarsPadding(),
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = if (lgConfig.isNativeActive) {
            Color.Transparent
          } else {
            MaterialTheme.colorScheme.surface
          },
        ),
        navigationIcon = {
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = onNavigateBack,
              enabled = sf.navHistory.canGoBack,
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = if (isZhUi) "上一頁" else "Back",
              )
            }
            IconButton(
              onClick = onNavigateForward,
              enabled = sf.navHistory.canGoForward,
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = if (isZhUi) "下一頁" else "Forward",
              )
            }
            IconButton(
              onClick = {
                showFindInFile = false
                if (sf.searchResults != null) {
                  searchDraft = ""
                  onSearch("")
                } else {
                  onNavigateUp()
                }
              },
              enabled = canNavigateUp,
            ) {
              Icon(
                imageVector = Icons.Rounded.ArrowUpward,
                contentDescription = if (isZhUi) "上一層" else "Up",
              )
            }
          }
        },
        title = {
          Column {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = headerTitle,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
              )
              Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
              ) {
                Text(
                  text = appString(R.string.sidecar_readonly_badge),
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                )
              }
            }
            Text(
              text = headerSubtitle,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        actions = {
          IconButton(onClick = onRefresh) {
            Icon(Icons.Rounded.Refresh, contentDescription = appString(R.string.sidecar_retry))
          }
          IconButton(onClick = onClose) {
            Icon(Icons.Rounded.Close, contentDescription = appString(R.string.action_close))
          }
        },
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .navigationBarsPadding(),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        if (sf.isLoading) {
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (uiState.isLegacyBridgeMode) {
          SidecarStatusNoticeCard(
            icon = Icons.Rounded.Lock,
            title = appString(R.string.sidecar_legacy_unsupported_title),
            body = appString(R.string.sidecar_legacy_unsupported_body),
            accentColor = MaterialTheme.colorScheme.outline,
            actionLabel = appString(R.string.action_close),
            onAction = onClose,
          )
        } else if (sf.errorCode == "file_view_disabled") {
          SidecarStatusNoticeCard(
            icon = Icons.Rounded.Lock,
            title = appString(R.string.sidecar_disabled_title),
            body = appString(R.string.sidecar_disabled_body),
            accentColor = MaterialTheme.colorScheme.error,
            actionLabel = appString(R.string.sidecar_retry),
            onAction = onRefresh,
          )
        } else if (sf.roots.isEmpty() && sf.isLoading && sf.errorCode.isBlank()) {
          Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              CircularProgressIndicator()
              Text(
                text = appString(R.string.sidecar_loading_workspace),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        } else if (sf.roots.isEmpty()) {
          SidecarStatusNoticeCard(
            icon = Icons.Rounded.Visibility,
            title = appString(R.string.sidecar_offline_title),
            body = sf.errorMessage?.takeIf { it.isNotBlank() } ?: appString(R.string.sidecar_offline_body),
            accentColor = MaterialTheme.colorScheme.primary,
            actionLabel = appString(R.string.sidecar_retry),
            onAction = onRefresh,
          )
        } else {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState())
              .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            sf.roots.forEach { root ->
              val selected = root.id == (activeRoot?.id ?: "")
              val rootLabel = when (root.kind) {
                "artifacts" -> appString(R.string.sidecar_root_artifacts)
                "scratch" -> appString(R.string.sidecar_root_scratch)
                else -> root.label.ifBlank { root.displayPath }
              }
              FilterChip(
                selected = selected,
                onClick = { onSelectRoot(root.id) },
                leadingIcon = {
                  Icon(
                    imageVector = if (root.kind == "artifacts") Icons.Rounded.AutoAwesome else Icons.Rounded.FolderSpecial,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                },
                label = { Text(rootLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
              )
            }
          }

          if (!sf.errorMessage.isNullOrBlank() && sf.errorCode.isNotBlank()) {
            Surface(
              color = MaterialTheme.colorScheme.errorContainer,
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = sf.errorMessage,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                  modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRefresh) {
                  Text(appString(R.string.sidecar_retry))
                }
              }
            }
          }

          when {
            sf.previewDiff != null -> {
              SidecarGitDiffView(
                rootId = activeRoot?.id.orEmpty(),
                diff = sf.previewDiff,
                gitStatus = sf.previewDiffStatus,
                defaultWrap = defaultWrap,
                fontSizeSp = defaultFontSp,
                onOpenFullFile = {
                  val rootId = activeRoot?.id ?: return@SidecarGitDiffView
                  onOpenFile(rootId, sf.previewDiff.relPath, sf.previewDiff.relPath.substringAfterLast('/'))
                },
                onCopyPath = { rel -> onCopyRelativePath(appContext, rel) },
                onInsertCitation = onInsertReference,
              )
            }

            sf.previewFile != null -> {
              SidecarFilePreviewPane(
                context = appContext,
                rootId = activeRoot?.id.orEmpty(),
                file = sf.previewFile,
                uiState = sf,
                defaultWrap = defaultWrap,
                fontSizeSp = defaultFontSp,
                showFindBar = showFindInFile,
                onToggleFindBar = { showFindInFile = !showFindInFile },
                onLoadMoreLines = onLoadMoreLines,
                onDownload = { onDownloadCurrentFile(appContext) },
                onCopyPath = { rel -> onCopyRelativePath(appContext, rel) },
                onInsertCitation = onInsertReference,
              )
            }

            else -> {
              val showGitTab = activeRoot == null || activeRoot.kind != "artifacts"
              if (showGitTab) {
                val selectedIdx = if (sf.activeTab == SidecarTab.GIT) 1 else 0
                val gitCount = sf.gitStatus?.entries?.size ?: 0
                SecondaryTabRow(selectedTabIndex = selectedIdx) {
                  Tab(
                    selected = selectedIdx == 0,
                    onClick = { onSelectTab(SidecarTab.FILES) },
                    text = { Text(appString(R.string.sidecar_tab_files)) },
                  )
                  Tab(
                    selected = selectedIdx == 1,
                    onClick = { onSelectTab(SidecarTab.GIT) },
                    text = {
                      val base = appString(R.string.sidecar_tab_git)
                      Text(if (gitCount > 0) "$base ($gitCount)" else base)
                    },
                  )
                }
              }

              if (sf.activeTab == SidecarTab.GIT && showGitTab) {
                SidecarGitChangesPane(
                  uiState = sf,
                  onSelectEntry = { entry ->
                    val rootId = activeRoot?.id ?: return@SidecarGitChangesPane
                    onOpenGitDiff(rootId, entry.relPath, entry.status)
                  },
                )
              } else {
                SidecarDirectoryBrowserPane(
                  uiState = sf,
                  activeRoot = activeRoot,
                  searchDraft = searchDraft,
                  onSearchDraftChange = { searchDraft = it },
                  onSubmitSearch = onSearch,
                  onClearSearch = {
                    searchDraft = ""
                    onSearch("")
                  },
                  onToggleIncludeIgnored = onToggleIncludeIgnored,
                  onOpenDir = { rel ->
                    val rootId = activeRoot?.id ?: return@SidecarDirectoryBrowserPane
                    onOpenDir(rootId, rel)
                  },
                  onOpenFile = { entry ->
                    val rootId = activeRoot?.id ?: return@SidecarDirectoryBrowserPane
                    onOpenFile(rootId, entry.relPath, entry.name)
                  },
                )
              }
            }
          }
        }
      }

      if (!sf.toastMessage.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = MaterialTheme.colorScheme.inverseSurface,
          tonalElevation = 6.dp,
          shadowElevation = 6.dp,
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
          Text(
            text = sf.toastMessage,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.inverseOnSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun SidecarStatusNoticeCard(
  icon: ImageVector,
  title: String,
  body: String,
  accentColor: Color,
  actionLabel: String,
  onAction: () -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    LiquidGlassSurface(
      cornerRadius = 20.dp,
      level = LiquidGlassLevel.CARD,
      fallbackColor = MaterialTheme.colorScheme.surface,
      fallbackBorder = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
      fallbackTonalElevation = 2.dp,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = accentColor,
          modifier = Modifier.size(38.dp),
        )
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          textAlign = TextAlign.Center,
        )
        Text(
          text = body,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
        Button(onClick = onAction) {
          Text(actionLabel)
        }
      }
    }
  }
}

@Composable
private fun SidecarDirectoryBrowserPane(
  uiState: SidecarFilesUiState,
  activeRoot: SidecarRootInfo?,
  searchDraft: String,
  onSearchDraftChange: (String) -> Unit,
  onSubmitSearch: (String) -> Unit,
  onClearSearch: () -> Unit,
  onToggleIncludeIgnored: () -> Unit,
  onOpenDir: (String) -> Unit,
  onOpenFile: (SidecarFsEntry) -> Unit,
) {
  val isZhUi = isZhUiResources(LocalAppResources.current)
  val rootDisplay = activeRoot?.displayPath?.ifBlank { activeRoot.label }
    ?: if (isZhUi) "工作區" else "Workspace"
  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedTextField(
        value = searchDraft,
        onValueChange = onSearchDraftChange,
        singleLine = true,
        placeholder = {
          Text(
            text = appString(R.string.sidecar_search_placeholder, rootDisplay),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
          )
        },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
        trailingIcon = {
          if (searchDraft.isNotEmpty() || uiState.searchResults != null) {
            IconButton(onClick = onClearSearch) {
              Icon(
                Icons.Rounded.Close,
                contentDescription = if (isZhUi) "清除搜尋" else "Clear search",
                modifier = Modifier.size(18.dp),
              )
            }
          }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmitSearch(searchDraft.trim()) }),
        textStyle = MaterialTheme.typography.bodySmall,
        modifier = Modifier.weight(1f),
      )
      FilterChip(
        selected = uiState.includeIgnored,
        onClick = onToggleIncludeIgnored,
        label = { Text(appString(R.string.sidecar_show_ignored), fontSize = 11.sp) },
      )
    }

    if (uiState.searchResults == null) {
      val segments = uiState.currentDirRelPath.split('/').filter { it.isNotBlank() }
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = activeRoot?.label ?: if (isZhUi) "根目錄" else "Root",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          color = if (segments.isEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
          modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable { onOpenDir("") }
            .padding(horizontal = 6.dp, vertical = 3.dp),
        )
        segments.forEachIndexed { idx, seg ->
          Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
          val segRel = segments.take(idx + 1).joinToString("/")
          val isLast = idx == segments.lastIndex
          Text(
            text = seg,
            style = MaterialTheme.typography.labelMedium.copy(
              fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (isLast) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
            modifier = Modifier
              .clip(RoundedCornerShape(6.dp))
              .clickable(enabled = !isLast) { onOpenDir(segRel) }
              .padding(horizontal = 6.dp, vertical = 3.dp),
          )
        }
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    }

    val listItems = uiState.searchResults ?: uiState.entries
    if (!uiState.isLoading && listItems.isEmpty()) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = if (uiState.searchResults != null) {
            appString(R.string.sidecar_empty_search, uiState.searchQuery)
          } else {
            appString(R.string.sidecar_empty_dir)
          },
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 4.dp),
      ) {
        itemsIndexed(listItems, key = { idx, it -> "$idx:${it.isDir}:${it.relPath}" }) { _, entry ->
          val icon = when {
            entry.isDir -> Icons.Rounded.Folder
            entry.previewKind == "pdf" -> Icons.Rounded.PictureAsPdf
            entry.previewKind == "image" -> Icons.Rounded.Image
            entry.previewKind == "markdown" -> Icons.Rounded.Description
            entry.previewKind == "binary" -> Icons.AutoMirrored.Rounded.InsertDriveFile
            else -> Icons.Rounded.Code
          }
          val iconTint = when {
            entry.isDir -> MaterialTheme.colorScheme.primary
            entry.previewKind == "pdf" -> Color(0xFFEF4444)
            entry.previewKind == "image" -> Color(0xFF10B981)
            entry.previewKind == "markdown" -> Color(0xFF3B82F6)
            else -> MaterialTheme.colorScheme.onSurfaceVariant
          }
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable {
                if (entry.isDir) onOpenDir(entry.relPath) else onOpenFile(entry)
              }
              .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = icon,
              contentDescription = null,
              tint = iconTint,
              modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyMedium.copy(
                  fontWeight = if (entry.isDir) FontWeight.Medium else FontWeight.Normal,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (uiState.searchResults != null && entry.relPath != entry.name) {
                Text(
                  text = entry.relPath,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            if (!entry.isDir) {
              Text(
                text = formatBytesCompact(entry.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
            }
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
        }
      }
    }
  }
}

@Composable
private fun SidecarGitChangesPane(
  uiState: SidecarFilesUiState,
  onSelectEntry: (SidecarGitStatusEntry) -> Unit,
) {
  val gs = uiState.gitStatus
  if (gs == null || !gs.isGitRepo) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(24.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = appString(R.string.sidecar_git_not_repo),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
    }
    return
  }

  Column(modifier = Modifier.fillMaxSize()) {
    if (gs.branch.isNotBlank()) {
      LiquidGlassSurface(
        cornerRadius = 0.dp,
        level = LiquidGlassLevel.BAR,
        fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = appString(R.string.sidecar_git_branch, gs.branch),
          style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
      }
    }
    if (gs.entries.isEmpty()) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = appString(R.string.sidecar_git_clean),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }
    } else {
      LazyColumn(modifier = Modifier.fillMaxSize()) {
        itemsIndexed(gs.entries, key = { idx, it -> "$idx:${it.status}:${it.relPath}" }) { _, item ->
          val (badgeBg, badgeFg) = when {
            item.status.contains('D') -> Color(0x28EF4444) to Color(0xFFEF4444)
            item.status.contains('A') || item.status == "??" -> Color(0x2810B981) to Color(0xFF10B981)
            else -> Color(0x28F59E0B) to Color(0xFFF59E0B)
          }
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { onSelectEntry(item) }
              .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = badgeBg,
            ) {
              Text(
                text = item.status.ifBlank { "M" },
                style = MaterialTheme.typography.labelSmall.copy(
                  fontFamily = FontFamily.Monospace,
                  fontWeight = FontWeight.Bold,
                ),
                color = badgeFg,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
            Spacer(Modifier.width(10.dp))
            Text(
              text = item.relPath,
              style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            Icon(
              imageVector = Icons.Rounded.ChevronRight,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp),
            )
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
        }
      }
    }
  }
}

private fun formatMarkdownCitation(relPath: String, lineRange: Pair<Int, Int>? = null): String {
  val sanitizedPath = relPath.replace("\r", " ").replace("\n", " ").trim()
  val target = when {
    lineRange == null -> sanitizedPath
    lineRange.first == lineRange.second -> "$sanitizedPath#L${lineRange.first}"
    else -> "$sanitizedPath#L${lineRange.first}-L${lineRange.second}"
  }
  var maxRun = 0
  var curRun = 0
  for (ch in target) {
    if (ch == '`') {
      curRun++
      if (curRun > maxRun) maxRun = curRun
    } else {
      curRun = 0
    }
  }
  val fence = "`".repeat(maxRun + 1)
  return if (target.startsWith('`') || target.endsWith('`')) {
    "$fence $target $fence"
  } else {
    "$fence$target$fence"
  }
}

private fun computeCodeContentWidthDp(
  lines: List<String>,
  fontSizeSp: Float,
  fontScale: Float,
  minWidthDp: Dp,
  horizontalExtraDp: Float,
): Dp {
  val maxWeightedCols = lines.maxOfOrNull { ln ->
    var w = 0f
    for (ch in ln) {
      w += if (ch.code > 0x7F) 1.15f else 0.62f
    }
    w
  } ?: 48f
  val estimatedDp = (maxWeightedCols * fontSizeSp * fontScale.coerceAtLeast(1f) + horizontalExtraDp)
    .dp
    .coerceAtMost(20_000.dp)
  return maxOf(minWidthDp, estimatedDp)
}

@Composable
private fun SidecarGitDiffView(
  rootId: String,
  diff: SidecarGitDiffResult,
  gitStatus: String,
  defaultWrap: Boolean,
  fontSizeSp: Float,
  onOpenFullFile: () -> Unit,
  onCopyPath: (String) -> Unit,
  onInsertCitation: (String) -> Unit,
) {
  var wordWrap by remember(rootId, diff.relPath, defaultWrap) { mutableStateOf(defaultWrap) }
  val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val fontScale = LocalDensity.current.fontScale
  val lines = remember(diff.diff) { diff.diff.lineSequence().toList() }

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 12.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (gitStatus.isNotBlank()) {
        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
          Text(
            text = gitStatus,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
          )
        }
      }
      OutlinedButton(onClick = onOpenFullFile, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
        Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(4.dp))
        Text(appString(R.string.sidecar_git_open_full), fontSize = 11.sp)
      }
      FilterChip(
        selected = wordWrap,
        onClick = { wordWrap = !wordWrap },
        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.WrapText, contentDescription = null, modifier = Modifier.size(15.dp)) },
        label = { Text(appString(R.string.sidecar_action_wrap), fontSize = 11.sp) },
      )
      OutlinedButton(onClick = { onCopyPath(diff.relPath) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(4.dp))
        Text(appString(R.string.sidecar_action_copy_path), fontSize = 11.sp)
      }
      OutlinedButton(
        onClick = { onInsertCitation(formatMarkdownCitation(diff.relPath)) },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
      ) {
        Text(appString(R.string.sidecar_action_cite_chat), fontSize = 11.sp)
      }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

    val hScroll = rememberScrollState()
    val contentWidthDpBase = remember(lines, fontSizeSp, fontScale) {
      computeCodeContentWidthDp(lines, fontSizeSp, fontScale, 0.dp, 64f)
    }
    BoxWithConstraints(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
    ) {
      val contentWidthDp = maxOf(maxWidth, contentWidthDpBase)
      val bodyModifier = if (wordWrap) {
        Modifier.fillMaxSize()
      } else {
        Modifier
          .fillMaxSize()
          .horizontalScroll(hScroll)
      }
      val listModifier = if (wordWrap) {
        Modifier.fillMaxSize()
      } else {
        Modifier
          .width(contentWidthDp)
          .fillMaxHeight()
      }
      Box(modifier = bodyModifier) {
        LazyColumn(modifier = listModifier) {
          itemsIndexed(lines) { _, ln ->
            val bg = when {
              ln.startsWith("+") && !ln.startsWith("+++") ->
                if (isDark) Color(0x3316A34A) else Color(0x2816A34A)
              ln.startsWith("-") && !ln.startsWith("---") ->
                if (isDark) Color(0x33DC2626) else Color(0x28DC2626)
              ln.startsWith("@@") ->
                if (isDark) Color(0x302563EB) else Color(0x1E2563EB)
              else -> Color.Transparent
            }
            val fg = when {
              ln.startsWith("+") && !ln.startsWith("+++") ->
                if (isDark) Color(0xFF86EFAC) else Color(0xFF166534)
              ln.startsWith("-") && !ln.startsWith("---") ->
                if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B)
              ln.startsWith("@@") ->
                if (isDark) Color(0xFF93C5FD) else Color(0xFF1D4ED8)
              else -> MaterialTheme.colorScheme.onSurface
            }
            Text(
              text = ln.ifEmpty { " " },
              style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = fontSizeSp.sp,
              ),
              color = fg,
              softWrap = wordWrap,
              modifier = Modifier
                .fillMaxWidth()
                .background(bg)
                .padding(horizontal = 10.dp, vertical = 2.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SidecarFilePreviewPane(
  context: Context,
  rootId: String,
  file: SidecarReadResult,
  uiState: SidecarFilesUiState,
  defaultWrap: Boolean,
  fontSizeSp: Float,
  showFindBar: Boolean,
  onToggleFindBar: () -> Unit,
  onLoadMoreLines: () -> Unit,
  onDownload: () -> Unit,
  onCopyPath: (String) -> Unit,
  onInsertCitation: (String) -> Unit,
) {
  var mdRendered by remember(rootId, file.relPath) { mutableStateOf(file.previewKind == "markdown") }
  var wordWrap by remember(rootId, file.relPath, defaultWrap) { mutableStateOf(defaultWrap) }
  var selStartLine by remember(rootId, file.relPath) { mutableStateOf<Int?>(null) }
  var selEndLine by remember(rootId, file.relPath) { mutableStateOf<Int?>(null) }

  val selRange = selStartLine?.let { start ->
    val end = selEndLine ?: start
    minOf(start, end) to maxOf(start, end)
  }
  val citeLabel = if (selRange != null) {
    appString(R.string.sidecar_action_cite_lines, selRange.first, selRange.second)
  } else {
    appString(R.string.sidecar_action_cite_chat)
  }
  val citePayload = formatMarkdownCitation(file.relPath, selRange)

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 12.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (file.previewKind == "markdown") {
        FilterChip(
          selected = mdRendered,
          onClick = { mdRendered = true },
          label = { Text(appString(R.string.sidecar_action_md_rendered), fontSize = 11.sp) },
        )
        FilterChip(
          selected = !mdRendered,
          onClick = { mdRendered = false },
          label = { Text(appString(R.string.sidecar_action_md_raw), fontSize = 11.sp) },
        )
      }
      if (file.mode == "text" && (!mdRendered || file.previewKind != "markdown")) {
        FilterChip(
          selected = wordWrap,
          onClick = { wordWrap = !wordWrap },
          leadingIcon = { Icon(Icons.AutoMirrored.Rounded.WrapText, contentDescription = null, modifier = Modifier.size(15.dp)) },
          label = { Text(appString(R.string.sidecar_action_wrap), fontSize = 11.sp) },
        )
        FilterChip(
          selected = showFindBar,
          onClick = onToggleFindBar,
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(15.dp)) },
          label = { Text(appString(R.string.sidecar_action_find), fontSize = 11.sp) },
        )
      }
      OutlinedButton(
        onClick = { onCopyPath(file.relPath) },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
      ) {
        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(4.dp))
        Text(appString(R.string.sidecar_action_copy_path), fontSize = 11.sp)
      }
      OutlinedButton(
        onClick = { onInsertCitation(citePayload) },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
      ) {
        Text(citeLabel, fontSize = 11.sp)
      }
      OutlinedButton(
        onClick = onDownload,
        enabled = !uiState.isDownloading,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
      ) {
        if (uiState.isDownloading) {
          CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
        } else {
          Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(4.dp))
        Text(appString(R.string.sidecar_action_download), fontSize = 11.sp)
      }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

    when {
      file.previewKind == "image" && file.base64.isNotEmpty() -> {
        SidecarImageViewer(rootId = rootId, file = file)
      }
      file.previewKind == "pdf" && file.base64.isNotEmpty() -> {
        SidecarPdfViewer(context = context, rootId = rootId, file = file)
      }
      file.mode == "binary" -> {
        SidecarBinaryCard(file = file, isDownloading = uiState.isDownloading, onDownload = onDownload)
      }
      file.previewKind == "markdown" && mdRendered -> {
        SidecarMarkdownViewer(
          content = file.content,
          hasMore = file.hasMore,
          endLine = file.endLine,
          totalLines = file.totalLines,
          isLoadingMore = uiState.isLoadingMoreLines,
          onLoadMore = onLoadMoreLines,
        )
      }
      else -> {
        SidecarCodeViewer(
          rootId = rootId,
          file = file,
          wordWrap = wordWrap,
          fontSizeSp = fontSizeSp,
          showFindBar = showFindBar,
          isLoadingMore = uiState.isLoadingMoreLines,
          selStartLine = selStartLine,
          selEndLine = selEndLine,
          onTapLineNumber = { lineNo ->
            val currentStart = selStartLine
            when {
              currentStart == null -> {
                selStartLine = lineNo
                selEndLine = lineNo
              }
              currentStart == lineNo && selEndLine == lineNo -> {
                selStartLine = null
                selEndLine = null
              }
              else -> {
                selEndLine = lineNo
              }
            }
          },
          onLoadMore = onLoadMoreLines,
        )
      }
    }
  }
}

private const val MAX_HIGHLIGHT_CHARS = 2_000
private const val MAX_IMAGE_DECODE_BYTES = 20 * 1024 * 1024
private const val MAX_IMAGE_BASE64_CHARS = 28_000_000
private const val MAX_PDF_DECODE_BYTES = 24 * 1024 * 1024
private const val MAX_PDF_BASE64_CHARS = 33_000_000
private const val STALE_PDF_AGE_MS = 30L * 60L * 1000L

private data class SidecarContentKey(
  val rootId: String,
  val relPath: String,
  val sizeBytes: Long,
  val mtimeEpochSec: Long,
  val payloadLength: Int,
  val sampleHead: String,
  val sampleTail: String,
)

private fun buildSidecarContentKey(rootId: String, file: SidecarReadResult): SidecarContentKey {
  val b64 = file.base64
  return SidecarContentKey(
    rootId = rootId,
    relPath = file.relPath,
    sizeBytes = file.sizeBytes,
    mtimeEpochSec = file.mtimeEpochSec,
    payloadLength = b64.length,
    sampleHead = b64.take(32),
    sampleTail = b64.takeLast(32),
  )
}

@Composable
private fun SidecarCodeViewer(
  rootId: String,
  file: SidecarReadResult,
  wordWrap: Boolean,
  fontSizeSp: Float,
  showFindBar: Boolean,
  isLoadingMore: Boolean,
  selStartLine: Int?,
  selEndLine: Int?,
  onTapLineNumber: (Int) -> Unit,
  onLoadMore: () -> Unit,
) {
  val isZhUi = isZhUiResources(LocalAppResources.current)
  val lines = remember(file.content) { file.content.lineSequence().toList() }
  val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val fontScale = LocalDensity.current.fontScale
  val ext = remember(file.name) { file.name.substringAfterLast('.', "").lowercase(Locale.ROOT) }
  var findQuery by remember(rootId, file.relPath) { mutableStateOf("") }
  var activeMatchIdx by remember(rootId, file.relPath) { mutableIntStateOf(0) }
  var matchingLineIndices by remember(rootId, file.relPath) { mutableStateOf<List<Int>>(emptyList()) }
  var matchingLineSet by remember(rootId, file.relPath) { mutableStateOf<Set<Int>>(emptySet()) }
  val highlightCache = remember(rootId, file.relPath, ext, isDark) { LruCache<String, AnnotatedString>(256) }
  val listState = rememberLazyListState()
  val coroutineScope = rememberCoroutineScope()

  LaunchedEffect(lines, findQuery) {
    if (findQuery.isBlank()) {
      matchingLineIndices = emptyList()
      matchingLineSet = emptySet()
      activeMatchIdx = 0
      return@LaunchedEffect
    }
    delay(150L)
    val q = findQuery
    val matches = try {
      withContext(Dispatchers.Default) {
        lines.mapIndexedNotNull { idx, ln ->
          if (ln.contains(q, ignoreCase = true)) idx else null
        }
      }
    } catch (e: CancellationException) {
      throw e
    }
    matchingLineIndices = matches
    matchingLineSet = matches.toHashSet()
    activeMatchIdx = 0
    if (matches.isNotEmpty()) {
      listState.animateScrollToItem(matches[0])
    }
  }

  val safeMatchIdx = if (matchingLineIndices.isEmpty()) 0 else activeMatchIdx.coerceIn(0, matchingLineIndices.lastIndex)

  Column(modifier = Modifier.fillMaxSize()) {
    if (showFindBar) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        OutlinedTextField(
          value = findQuery,
          onValueChange = { findQuery = it },
          singleLine = true,
          placeholder = { Text(appString(R.string.sidecar_find_placeholder), fontSize = 12.sp) },
          textStyle = MaterialTheme.typography.bodySmall,
          modifier = Modifier.weight(1f),
        )
        Text(
          text = if (findQuery.isBlank() || matchingLineIndices.isEmpty()) "0/0" else "${safeMatchIdx + 1}/${matchingLineIndices.size}",
          style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
        )
        IconButton(
          onClick = {
            if (matchingLineIndices.isNotEmpty()) {
              val next = (safeMatchIdx - 1 + matchingLineIndices.size) % matchingLineIndices.size
              activeMatchIdx = next
              coroutineScope.launch { listState.animateScrollToItem(matchingLineIndices[next]) }
            }
          },
          enabled = matchingLineIndices.isNotEmpty(),
          modifier = Modifier.size(32.dp),
        ) {
          Icon(
            Icons.Rounded.KeyboardArrowUp,
            contentDescription = if (isZhUi) "上一個符合項" else "Previous match",
          )
        }
        IconButton(
          onClick = {
            if (matchingLineIndices.isNotEmpty()) {
              val next = (safeMatchIdx + 1) % matchingLineIndices.size
              activeMatchIdx = next
              coroutineScope.launch { listState.animateScrollToItem(matchingLineIndices[next]) }
            }
          },
          enabled = matchingLineIndices.isNotEmpty(),
          modifier = Modifier.size(32.dp),
        ) {
          Icon(
            Icons.Rounded.KeyboardArrowDown,
            contentDescription = if (isZhUi) "下一個符合項" else "Next match",
          )
        }
      }
    }

    Text(
      text = appString(R.string.sidecar_line_tap_hint),
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp),
    )

    val hScroll = rememberScrollState()
    val contentWidthDpBase = remember(lines, fontSizeSp, fontScale) {
      computeCodeContentWidthDp(lines, fontSizeSp, fontScale, 0.dp, 96f)
    }
    val selLo = if (selStartLine != null) minOf(selStartLine, selEndLine ?: selStartLine) else -1
    val selHi = if (selStartLine != null) maxOf(selStartLine, selEndLine ?: selStartLine) else -1
    val activeLineIdx = matchingLineIndices.getOrNull(safeMatchIdx) ?: -1

    BoxWithConstraints(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
    ) {
      val contentWidthDp = maxOf(maxWidth, contentWidthDpBase)
      val containerModifier = if (wordWrap) {
        Modifier.fillMaxSize()
      } else {
        Modifier
          .fillMaxSize()
          .horizontalScroll(hScroll)
      }
      val listModifier = if (wordWrap) {
        Modifier.fillMaxSize()
      } else {
        Modifier
          .width(contentWidthDp)
          .fillMaxHeight()
      }
      Box(modifier = containerModifier) {
        LazyColumn(
          state = listState,
          modifier = listModifier,
        ) {
          itemsIndexed(lines, key = { idx, _ -> idx }) { idx, line ->
            val lineNum = file.startLine + idx
            val isSelected = selLo > 0 && lineNum in selLo..selHi
            val isActiveFind = idx == activeLineIdx
            val isFindMatch = idx in matchingLineSet
            val rowBg = when {
              isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
              isActiveFind -> Color(0x44F59E0B)
              isFindMatch -> Color(0x22F59E0B)
              else -> Color.Transparent
            }
            val highlighted = if (line.length > MAX_HIGHLIGHT_CHARS) {
              AnnotatedString(line)
            } else {
              highlightCache.get(line) ?: highlightCodeLine(line, ext, isDark).also {
                highlightCache.put(line, it)
              }
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .background(rowBg)
                .padding(vertical = 1.dp),
              verticalAlignment = Alignment.Top,
            ) {
              Text(
                text = lineNum.toString().padStart(4, ' '),
                style = TextStyle(
                  fontFamily = FontFamily.Monospace,
                  fontSize = (fontSizeSp - 1f).coerceAtLeast(9f).sp,
                  color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                ),
                modifier = Modifier
                  .clickable { onTapLineNumber(lineNum) }
                  .padding(start = 8.dp, end = 10.dp),
              )
              Text(
                text = highlighted,
                style = TextStyle(
                  fontFamily = FontFamily.Monospace,
                  fontSize = fontSizeSp.sp,
                  lineHeight = (fontSizeSp * 1.38f).sp,
                ),
                softWrap = wordWrap,
                modifier = Modifier.padding(end = 12.dp),
              )
            }
          }
          if (file.hasMore) {
            item {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                contentAlignment = Alignment.Center,
              ) {
                OutlinedButton(
                  onClick = onLoadMore,
                  enabled = !isLoadingMore,
                ) {
                  if (isLoadingMore) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                  }
                  Text(appString(R.string.sidecar_load_more, file.endLine, file.totalLines))
                }
              }
            }
          }
        }
      }
    }
  }
}

private sealed interface MdBlock {
  data class Code(val text: String) : MdBlock
  data class Heading(val level: Int, val text: String) : MdBlock
  data object Divider : MdBlock
  data class Quote(val text: String) : MdBlock
  data class Bullet(val text: String) : MdBlock
  data class Paragraph(val text: String) : MdBlock
  data object Blank : MdBlock
}

private fun parseMarkdownBlocks(content: String): List<MdBlock> {
  val blocks = mutableListOf<MdBlock>()
  var inCodeBlock = false
  val codeBuf = StringBuilder()

  content.lineSequence().forEach { ln ->
    val trimmed = ln.trimStart()
    if (trimmed.startsWith("```")) {
      if (!inCodeBlock) {
        inCodeBlock = true
        codeBuf.setLength(0)
      } else {
        inCodeBlock = false
        blocks.add(MdBlock.Code(codeBuf.toString().trimEnd('\n')))
        codeBuf.setLength(0)
      }
      return@forEach
    }
    if (inCodeBlock) {
      codeBuf.append(ln).append('\n')
      return@forEach
    }
    when {
      trimmed.startsWith("### ") -> blocks.add(MdBlock.Heading(3, trimmed.substring(4)))
      trimmed.startsWith("## ") -> blocks.add(MdBlock.Heading(2, trimmed.substring(3)))
      trimmed.startsWith("# ") -> blocks.add(MdBlock.Heading(1, trimmed.substring(2)))
      trimmed == "---" || trimmed == "***" -> blocks.add(MdBlock.Divider)
      trimmed.startsWith("> ") -> blocks.add(MdBlock.Quote(trimmed.substring(2)))
      trimmed.startsWith("- ") || trimmed.startsWith("* ") -> blocks.add(MdBlock.Bullet(trimmed.substring(2)))
      trimmed.isNotEmpty() -> blocks.add(MdBlock.Paragraph(ln))
      else -> blocks.add(MdBlock.Blank)
    }
  }
  if (inCodeBlock && codeBuf.isNotEmpty()) {
    blocks.add(MdBlock.Code(codeBuf.toString().trimEnd('\n')))
  }
  return blocks
}

@Composable
private fun SidecarMarkdownViewer(
  content: String,
  hasMore: Boolean,
  endLine: Int,
  totalLines: Int,
  isLoadingMore: Boolean = false,
  onLoadMore: () -> Unit,
) {
  val blocks = remember(content) { parseMarkdownBlocks(content) }
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    itemsIndexed(blocks, key = { idx, _ -> idx }) { _, block ->
      when (block) {
        is MdBlock.Code -> Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        ) {
          Text(
            text = block.text,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.padding(12.dp),
          )
        }
        is MdBlock.Heading -> when (block.level) {
          1 -> Text(
            text = parseInlineMarkdown(block.text),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(top = 8.dp),
          )
          2 -> Text(
            text = parseInlineMarkdown(block.text),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(top = 8.dp),
          )
          else -> Text(
            text = parseInlineMarkdown(block.text),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(top = 6.dp),
          )
        }
        MdBlock.Divider -> HorizontalDivider(
          modifier = Modifier.padding(vertical = 4.dp),
          color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
        )
        is MdBlock.Quote -> Surface(
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
          shape = RoundedCornerShape(6.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = parseInlineMarkdown(block.text),
            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          )
        }
        is MdBlock.Bullet -> Text(
          text = buildAnnotatedString {
            append("•  ")
            append(parseInlineMarkdown(block.text))
          },
          style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.padding(start = 8.dp),
        )
        is MdBlock.Paragraph -> Text(
          text = parseInlineMarkdown(block.text),
          style = MaterialTheme.typography.bodyMedium,
        )
        MdBlock.Blank -> Spacer(Modifier.height(4.dp))
      }
    }

    if (hasMore) {
      item(key = "md_load_more") {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
          contentAlignment = Alignment.Center,
        ) {
          OutlinedButton(
            onClick = onLoadMore,
            enabled = !isLoadingMore,
          ) {
            if (isLoadingMore) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
              Spacer(Modifier.width(8.dp))
            }
            Text(appString(R.string.sidecar_load_more, endLine, totalLines))
          }
        }
      }
    }
  }
}

private fun parseInlineMarkdown(text: String): AnnotatedString = buildAnnotatedString {
  var i = 0
  while (i < text.length) {
    if (text[i] == '`') {
      val end = text.indexOf('`', i + 1)
      if (end > i) {
        withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)) {
          append(text.substring(i + 1, end))
        }
        i = end + 1
        continue
      }
    }
    if (i + 1 < text.length && text[i] == '*' && text[i + 1] == '*') {
      val end = text.indexOf("**", i + 2)
      if (end > i + 1) {
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
          append(text.substring(i + 2, end))
        }
        i = end + 2
        continue
      }
    }
    append(text[i])
    i++
  }
}

private fun decodeSampledBitmap(
  bytes: ByteArray,
  maxDim: Int = 2048,
  config: Bitmap.Config = Bitmap.Config.ARGB_8888,
): Bitmap? {
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
  if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
  var sample = 1
  while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
    sample *= 2
  }
  val opts = BitmapFactory.Options().apply {
    inSampleSize = sample
    inPreferredConfig = config
  }
  return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}

private fun clampPanOffset(value: Float, containerDimPx: Int, scale: Float): Float {
  if (scale <= 1f || containerDimPx <= 0) return 0f
  val maxPan = ((containerDimPx * (scale - 1f)) / 2f).coerceAtLeast(0f)
  return value.coerceIn(-maxPan, maxPan)
}

@Composable
private fun SidecarImageViewer(rootId: String, file: SidecarReadResult) {
  val isZhUi = isZhUiResources(LocalAppResources.current)
  val contentKey = buildSidecarContentKey(rootId, file)
  val base64Ref = rememberUpdatedState(file.base64)
  var bitmap by remember(contentKey) { mutableStateOf<Bitmap?>(null) }
  var decodeError by remember(contentKey) { mutableStateOf<String?>(null) }
  var decodeFinished by remember(contentKey) { mutableStateOf(false) }

  LaunchedEffect(contentKey) {
    decodeFinished = false
    decodeError = null
    bitmap = null
    val rawBase64 = base64Ref.value
    val result = try {
      withContext(Dispatchers.IO) {
        if (rawBase64.length > MAX_IMAGE_BASE64_CHARS) {
          return@withContext null to "too_large"
        }
        try {
          val bytes = Base64.decode(rawBase64, Base64.DEFAULT)
          if (bytes.size > MAX_IMAGE_DECODE_BYTES) {
            return@withContext null to "too_large"
          }
          val decoded = try {
            decodeSampledBitmap(bytes, 2048, Bitmap.Config.ARGB_8888)
          } catch (_: OutOfMemoryError) {
            Log.w("SidecarFiles", "Image decode OOM at 2048px, retrying RGB_565")
            decodeSampledBitmap(bytes, 1024, Bitmap.Config.RGB_565)
          }
          if (decoded != null) decoded to null else null to "decode_error"
        } catch (e: IllegalArgumentException) {
          Log.w("SidecarFiles", "Image base64 decode failed: ${e.javaClass.simpleName}")
          null to "decode_error"
        } catch (_: OutOfMemoryError) {
          Log.w("SidecarFiles", "Image decode failed: OutOfMemoryError")
          null to "too_large"
        }
      }
    } catch (e: CancellationException) {
      throw e
    }
    bitmap = result.first
    decodeError = result.second
    decodeFinished = true
  }

  var containerSize by remember(rootId, file.relPath) { mutableStateOf(IntSize.Zero) }
  var scale by remember(rootId, file.relPath) { mutableFloatStateOf(1f) }
  var offsetX by remember(rootId, file.relPath) { mutableFloatStateOf(0f) }
  var offsetY by remember(rootId, file.relPath) { mutableFloatStateOf(0f) }

  Column(modifier = Modifier.fillMaxSize()) {
    val activeBitmap = bitmap
    if (activeBitmap != null) {
      Text(
        text = "${activeBitmap.width}×${activeBitmap.height} · ${formatBytesCompact(file.sizeBytes)}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
      )
      Box(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .background(Color(0xFF0E131F))
          .onSizeChanged { containerSize = it }
          .pointerInput(rootId, file.relPath) {
            detectTapGestures(
              onDoubleTap = {
                scale = if (scale > 1.2f) 1f else 2.2f
                offsetX = 0f
                offsetY = 0f
              },
            )
          }
          .pointerInput(rootId, file.relPath) {
            detectTransformGestures { _, pan, zoom, _ ->
              val nextScale = (scale * zoom).coerceIn(1f, 5f)
              scale = nextScale
              if (nextScale > 1f) {
                offsetX = clampPanOffset(offsetX + pan.x, containerSize.width, nextScale)
                offsetY = clampPanOffset(offsetY + pan.y, containerSize.height, nextScale)
              } else {
                offsetX = 0f
                offsetY = 0f
              }
            }
          },
        contentAlignment = Alignment.Center,
      ) {
        Image(
          bitmap = activeBitmap.asImageBitmap(),
          contentDescription = file.name,
          contentScale = ContentScale.Fit,
          modifier = Modifier
            .fillMaxSize()
            .graphicsLayer(
              scaleX = scale,
              scaleY = scale,
              translationX = offsetX,
              translationY = offsetY,
            ),
        )
      }
    } else if (decodeFinished) {
      val errText = when (decodeError) {
        "too_large" -> if (isZhUi) "圖片檔案過大，無法在裝置記憶體內預覽。" else "Image is too large to preview in memory."
        else -> if (isZhUi) "無法解碼圖片檔案。" else "Unable to decode image."
      }
      Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(errText, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
      }
    } else {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
      }
    }
  }
}

private class PdfPreviewSession {
  private val executor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "sidecar-pdf-worker").apply { isDaemon = true }
  }
  private val closed = AtomicBoolean(false)
  private var tmpFile: File? = null
  private var pfd: ParcelFileDescriptor? = null
  private var renderer: PdfRenderer? = null

  fun isClosed(): Boolean = closed.get()

  suspend fun open(appContext: Context, base64: String): Result<Int> = withContext(Dispatchers.IO) {
    if (closed.get()) return@withContext Result.failure(IllegalStateException("session_closed"))
    val future = executor.submit<Result<Int>> {
      if (closed.get()) return@submit Result.failure(IllegalStateException("session_closed"))
      if (base64.length > MAX_PDF_BASE64_CHARS) {
        return@submit Result.failure(IOException("pdf_too_large"))
      }
      val pdfDir = File(appContext.cacheDir, "sidecar_pdf")
      if (!pdfDir.exists() && !pdfDir.mkdirs()) {
        return@submit Result.failure(IOException("cache_dir_unavailable"))
      }
      sweepStalePdfFiles(pdfDir)
      var localTmp: File? = null
      var localPfd: ParcelFileDescriptor? = null
      var localRenderer: PdfRenderer? = null
      try {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        if (bytes.size > MAX_PDF_DECODE_BYTES) {
          return@submit Result.failure(IOException("pdf_too_large"))
        }
        localTmp = File.createTempFile("preview_", ".pdf", pdfDir)
        FileOutputStream(localTmp).use { it.write(bytes) }
        localPfd = ParcelFileDescriptor.open(localTmp, ParcelFileDescriptor.MODE_READ_ONLY)
        localRenderer = PdfRenderer(localPfd)
        val count = localRenderer.pageCount
        if (closed.get()) {
          closeQuietly(localRenderer, localPfd, localTmp)
          return@submit Result.failure(IllegalStateException("session_closed"))
        }
        tmpFile = localTmp
        pfd = localPfd
        renderer = localRenderer
        Result.success(count)
      } catch (e: IOException) {
        Log.w("SidecarFiles", "PDF open IO failed: ${e.javaClass.simpleName}")
        closeQuietly(localRenderer, localPfd, localTmp)
        Result.failure(e)
      } catch (e: SecurityException) {
        Log.w("SidecarFiles", "PDF open denied: ${e.javaClass.simpleName}")
        closeQuietly(localRenderer, localPfd, localTmp)
        Result.failure(e)
      } catch (e: IllegalArgumentException) {
        Log.w("SidecarFiles", "PDF open invalid data: ${e.javaClass.simpleName}")
        closeQuietly(localRenderer, localPfd, localTmp)
        Result.failure(e)
      } catch (e: IllegalStateException) {
        Log.w("SidecarFiles", "PDF open state error: ${e.javaClass.simpleName}")
        closeQuietly(localRenderer, localPfd, localTmp)
        Result.failure(e)
      }
    }
    try {
      future.get()
    } catch (_: InterruptedException) {
      Thread.currentThread().interrupt()
      throw CancellationException("pdf_open_interrupted")
    } catch (e: ExecutionException) {
      val cause = e.cause
      if (cause is OutOfMemoryError) throw cause
      Result.failure(cause ?: IOException("pdf_open_failed"))
    }
  }

  suspend fun renderPage(pageIndex: Int): Bitmap? = withContext(Dispatchers.IO) {
    if (closed.get()) return@withContext null
    val future = executor.submit<Bitmap?> {
      if (closed.get()) return@submit null
      val r = renderer ?: return@submit null
      if (pageIndex !in 0 until r.pageCount) return@submit null
      try {
        r.openPage(pageIndex).use { page ->
          val targetW = (page.width * 2).coerceIn(720, 1800)
          val ratio = targetW.toFloat() / page.width.coerceAtLeast(1)
          val targetH = (page.height * ratio).toInt().coerceIn(200, 2600)
          val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
          val canvas = Canvas(bmp)
          canvas.drawColor(android.graphics.Color.WHITE)
          page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
          bmp
        }
      } catch (e: IOException) {
        Log.w("SidecarFiles", "PDF render IO error: ${e.javaClass.simpleName}")
        null
      } catch (e: IllegalStateException) {
        Log.w("SidecarFiles", "PDF render state error: ${e.javaClass.simpleName}")
        null
      } catch (e: IllegalArgumentException) {
        Log.w("SidecarFiles", "PDF render arg error: ${e.javaClass.simpleName}")
        null
      } catch (e: SecurityException) {
        Log.w("SidecarFiles", "PDF render security error: ${e.javaClass.simpleName}")
        null
      }
    }
    try {
      future.get()
    } catch (_: InterruptedException) {
      Thread.currentThread().interrupt()
      throw CancellationException("pdf_render_interrupted")
    } catch (e: ExecutionException) {
      if (e.cause is OutOfMemoryError) {
        Log.w("SidecarFiles", "PDF page render OOM")
      }
      null
    }
  }

  fun closeAsync() {
    if (!closed.compareAndSet(false, true)) return
    try {
      executor.execute {
        closeQuietly(renderer, pfd, tmpFile)
        renderer = null
        pfd = null
        tmpFile = null
      }
    } finally {
      executor.shutdown()
    }
  }

  private fun sweepStalePdfFiles(pdfDir: File) {
    val cutoffMs = System.currentTimeMillis() - STALE_PDF_AGE_MS
    try {
      pdfDir.listFiles()?.forEach { f ->
        if (f.isFile && f.name.startsWith("preview_") && f.name.endsWith(".pdf") && f.lastModified() < cutoffMs) {
          f.delete()
        }
      }
    } catch (_: SecurityException) {
    }
  }

  private fun closeQuietly(r: PdfRenderer?, fd: ParcelFileDescriptor?, tmp: File?) {
    try {
      r?.close()
    } catch (_: IllegalStateException) {
    }
    try {
      fd?.close()
    } catch (_: IOException) {
    }
    try {
      tmp?.delete()
    } catch (_: SecurityException) {
    }
  }
}

@Composable
private fun SidecarPdfViewer(
  context: Context,
  rootId: String,
  file: SidecarReadResult,
) {
  val isZhUi = isZhUiResources(LocalAppResources.current)
  val appContext = remember(context) { context.applicationContext }
  val contentKey = buildSidecarContentKey(rootId, file)
  val base64Ref = rememberUpdatedState(file.base64)
  val session = remember(contentKey) { PdfPreviewSession() }
  var pageCount by remember(contentKey) { mutableIntStateOf(0) }
  var currentPage by remember(contentKey) { mutableIntStateOf(0) }
  var pageBitmap by remember(contentKey) { mutableStateOf<Bitmap?>(null) }
  var openFailedReason by remember(contentKey) { mutableStateOf<String?>(null) }
  var pageRenderFailed by remember(contentKey) { mutableStateOf(false) }
  var pageRetryNonce by remember(contentKey) { mutableIntStateOf(0) }
  var isReady by remember(contentKey) { mutableStateOf(false) }

  var containerSize by remember(rootId, file.relPath) { mutableStateOf(IntSize.Zero) }
  var scale by remember(rootId, file.relPath) { mutableFloatStateOf(1f) }
  var offsetX by remember(rootId, file.relPath) { mutableFloatStateOf(0f) }
  var offsetY by remember(rootId, file.relPath) { mutableFloatStateOf(0f) }

  DisposableEffect(contentKey) {
    onDispose {
      pageBitmap = null
      session.closeAsync()
    }
  }

  LaunchedEffect(contentKey) {
    isReady = false
    openFailedReason = null
    pageRenderFailed = false
    pageBitmap = null
    val res = try {
      session.open(appContext, base64Ref.value)
    } catch (e: CancellationException) {
      throw e
    } catch (_: OutOfMemoryError) {
      Log.w("SidecarFiles", "PDF open OOM")
      Result.failure(IOException("pdf_too_large"))
    }
    if (session.isClosed()) return@LaunchedEffect
    res.onSuccess { count ->
      pageCount = count
      currentPage = 0
      isReady = true
    }.onFailure { err ->
      openFailedReason = if (err.message == "pdf_too_large") "too_large" else "open_error"
    }
  }

  LaunchedEffect(contentKey, isReady, currentPage, pageCount, pageRetryNonce) {
    if (!isReady || session.isClosed() || pageCount <= 0 || currentPage !in 0 until pageCount) return@LaunchedEffect
    scale = 1f
    offsetX = 0f
    offsetY = 0f
    pageRenderFailed = false
    val rendered = try {
      session.renderPage(currentPage)
    } catch (e: CancellationException) {
      throw e
    }
    if (!session.isClosed()) {
      if (rendered != null) {
        pageBitmap = rendered
      } else {
        pageBitmap = null
        pageRenderFailed = true
      }
    }
  }

  Column(modifier = Modifier.fillMaxSize()) {
    if (openFailedReason != null) {
      val msg = if (openFailedReason == "too_large") {
        if (isZhUi) "PDF 檔案過大，無法在裝置記憶體內預覽。" else "PDF is too large to preview in memory."
      } else {
        appString(R.string.sidecar_pdf_error)
      }
      Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(msg, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
      }
    } else {
      Box(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .background(Color(0xFF1E2430))
          .onSizeChanged { containerSize = it }
          .pointerInput(rootId, file.relPath) {
            detectTapGestures(
              onDoubleTap = {
                scale = if (scale > 1.2f) 1f else 2.0f
                offsetX = 0f
                offsetY = 0f
              },
            )
          }
          .pointerInput(rootId, file.relPath) {
            detectTransformGestures { _, pan, zoom, _ ->
              val nextScale = (scale * zoom).coerceIn(1f, 4f)
              scale = nextScale
              if (nextScale > 1f) {
                offsetX = clampPanOffset(offsetX + pan.x, containerSize.width, nextScale)
                offsetY = clampPanOffset(offsetY + pan.y, containerSize.height, nextScale)
              } else {
                offsetX = 0f
                offsetY = 0f
              }
            }
          },
        contentAlignment = Alignment.Center,
      ) {
        val bmp = pageBitmap
        when {
          pageRenderFailed -> Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(24.dp),
          ) {
            Text(
              text = appString(R.string.sidecar_pdf_error),
              color = MaterialTheme.colorScheme.error,
              textAlign = TextAlign.Center,
            )
            OutlinedButton(onClick = { pageRetryNonce++ }) {
              Text(appString(R.string.sidecar_retry))
            }
          }
          bmp == null -> CircularProgressIndicator()
          else -> Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = file.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
              .fillMaxSize()
              .padding(8.dp)
              .graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = offsetX,
                translationY = offsetY,
              ),
          )
        }
      }

      LiquidGlassSurface(
        cornerRadius = 0.dp,
        level = LiquidGlassLevel.BAR,
        fallbackColor = MaterialTheme.colorScheme.surface,
        fallbackTonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          OutlinedButton(
            onClick = { if (currentPage > 0) currentPage-- },
            enabled = currentPage > 0,
          ) {
            Text(appString(R.string.sidecar_pdf_prev))
          }
          Text(
            text = appString(R.string.sidecar_pdf_page_fmt, currentPage + 1, pageCount.coerceAtLeast(1)),
            style = MaterialTheme.typography.labelLarge,
          )
          OutlinedButton(
            onClick = { if (currentPage + 1 < pageCount) currentPage++ },
            enabled = currentPage + 1 < pageCount,
          ) {
            Text(appString(R.string.sidecar_pdf_next))
          }
        }
      }
    }
  }
}

@Composable
private fun SidecarBinaryCard(
  file: SidecarReadResult,
  isDownloading: Boolean,
  onDownload: () -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    LiquidGlassSurface(
      cornerRadius = 18.dp,
      level = LiquidGlassLevel.CARD,
      fallbackColor = MaterialTheme.colorScheme.surface,
      fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.InsertDriveFile,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(40.dp),
        )
        Text(
          text = appString(R.string.sidecar_binary_title, formatBytesCompact(file.sizeBytes)),
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        Text(
          text = appString(R.string.sidecar_binary_desc),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
        Button(onClick = onDownload, enabled = !isDownloading) {
          Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(appString(R.string.sidecar_action_download))
        }
      }
    }
  }
}

private val CODE_KEYWORDS = setOf(
  "fun", "val", "var", "class", "object", "interface", "enum", "sealed", "data",
  "override", "private", "public", "internal", "protected", "suspend", "return",
  "if", "else", "when", "for", "while", "try", "catch", "finally", "throw",
  "import", "package", "using", "namespace", "static", "readonly", "const",
  "async", "await", "function", "export", "default", "switch", "case", "break",
  "continue", "def", "from", "with", "as", "true", "false", "null", "nil", "none",
  "select", "where", "insert", "update", "delete", "create", "table", "into",
)

private fun highlightCodeLine(line: String, ext: String, dark: Boolean): AnnotatedString {
  if (line.isEmpty()) return AnnotatedString("")
  val commentColor = if (dark) Color(0xFF6B7280) else Color(0xFF64748B)
  val stringColor = if (dark) Color(0xFF86EFAC) else Color(0xFF15803D)
  val kwColor = if (dark) Color(0xFF93C5FD) else Color(0xFF1D4ED8)
  val numColor = if (dark) Color(0xFFFCD34D) else Color(0xFFB45309)

  return buildAnnotatedString {
    var i = 0
    while (i < line.length) {
      val c = line[i]
      if ((c == '/' && i + 1 < line.length && line[i + 1] == '/') ||
        (c == '#' && (ext == "py" || ext == "sh" || ext == "yaml" || ext == "yml" || ext == "ps1" || ext == "toml"))
      ) {
        withStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic)) {
          append(line.substring(i))
        }
        break
      }
      if (c == '"' || c == '\'') {
        val quote = c
        var j = i + 1
        while (j < line.length) {
          if (line[j] == '\\' && j + 1 < line.length) {
            j += 2
          } else if (line[j] == quote) {
            j++
            break
          } else {
            j++
          }
        }
        withStyle(SpanStyle(color = stringColor)) {
          append(line.substring(i, j.coerceAtMost(line.length)))
        }
        i = j
        continue
      }
      if (c.isDigit() && (i == 0 || (!line[i - 1].isLetterOrDigit() && line[i - 1] != '_'))) {
        var j = i + 1
        while (j < line.length && (line[j].isDigit() || line[j] == '.' || line[j] == '_' || line[j] == 'x' || line[j] in 'a'..'f' || line[j] in 'A'..'F')) {
          j++
        }
        withStyle(SpanStyle(color = numColor)) {
          append(line.substring(i, j))
        }
        i = j
        continue
      }
      if (c.isLetter() || c == '_') {
        var j = i + 1
        while (j < line.length && (line[j].isLetterOrDigit() || line[j] == '_')) {
          j++
        }
        val word = line.substring(i, j)
        if (word.lowercase(Locale.ROOT) in CODE_KEYWORDS) {
          withStyle(SpanStyle(color = kwColor, fontWeight = FontWeight.Medium)) {
            append(word)
          }
        } else {
          append(word)
        }
        i = j
        continue
      }
      append(c)
      i++
    }
  }
}

private fun formatBytesCompact(bytes: Long): String {
  val b = bytes.coerceAtLeast(0L)
  return when {
    b < 1024L -> "${b} B"
    b < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", b / 1024.0)
    else -> String.format(Locale.US, "%.2f MB", b / (1024.0 * 1024.0))
  }
}
