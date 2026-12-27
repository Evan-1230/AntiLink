package com.antigravity.remote.shell.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.data.AccountRepository
import com.antigravity.remote.shell.data.RemoteAccount
import com.antigravity.remote.shell.data.TokenCipherException
import com.antigravity.remote.shell.i18n.AppLanguageRegistry
import com.antigravity.remote.shell.i18n.AppLanguageRepository
import com.antigravity.remote.shell.i18n.LocalAppResources
import com.antigravity.remote.shell.i18n.appString
import com.antigravity.remote.shell.ui.theme.AntigravityRemoteTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException

class QuotaWidgetConfigActivity : ComponentActivity() {

  private companion object {
    const val TAG = "QuotaWidgetConfig"
  }

  private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
  private var isLoading by mutableStateOf(true)
  private var loadError by mutableStateOf<String?>(null)
  private var accounts by mutableStateOf<List<RemoteAccount>>(emptyList())
  private var activeAccountId by mutableStateOf("")
  private var initialConfig by mutableStateOf(QuotaWidgetConfig())
  private var isSaving by mutableStateOf(false)
  private var saveError by mutableStateOf<String?>(null)

  override fun attachBaseContext(newBase: Context) {
    val savedTag = try {
      AppLanguageRepository(newBase).loadSelectedTag()
    } catch (e: IOException) {
      Log.w(TAG, "Failed to read language tag: ${e.javaClass.simpleName}")
      AppLanguageRegistry.TAG_SYSTEM
    } catch (e: JSONException) {
      Log.w(TAG, "Failed to parse language tag: ${e.javaClass.simpleName}")
      AppLanguageRegistry.TAG_SYSTEM
    } catch (e: SecurityException) {
      Log.w(TAG, "Access denied reading language tag: ${e.javaClass.simpleName}")
      AppLanguageRegistry.TAG_SYSTEM
    } catch (e: IllegalStateException) {
      Log.w(TAG, "Invalid state reading language tag: ${e.javaClass.simpleName}")
      AppLanguageRegistry.TAG_SYSTEM
    } catch (e: IllegalArgumentException) {
      Log.w(TAG, "Invalid language tag: ${e.javaClass.simpleName}")
      AppLanguageRegistry.TAG_SYSTEM
    }
    val localized = try {
      AppLanguageRepository.createLocalizedContext(newBase, savedTag)
    } catch (e: SecurityException) {
      Log.w(TAG, "Failed to localize widget config context: ${e.javaClass.simpleName}")
      newBase
    } catch (e: IllegalStateException) {
      Log.w(TAG, "Failed to localize widget config context: ${e.javaClass.simpleName}")
      newBase
    } catch (e: IllegalArgumentException) {
      Log.w(TAG, "Failed to localize widget config context: ${e.javaClass.simpleName}")
      newBase
    }
    super.attachBaseContext(localized)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setResult(Activity.RESULT_CANCELED)

    val resolvedWidgetId = intent?.getIntExtra(
      AppWidgetManager.EXTRA_APPWIDGET_ID,
      AppWidgetManager.INVALID_APPWIDGET_ID,
    ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
    if (resolvedWidgetId <= AppWidgetManager.INVALID_APPWIDGET_ID) {
      finish()
      return
    }
    appWidgetId = resolvedWidgetId

    val localizedResources = resources
    val layoutDirection = if (localizedResources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
      LayoutDirection.Rtl
    } else {
      LayoutDirection.Ltr
    }

    loadConfigAndAccounts()

    enableEdgeToEdge()
    setContent {
      AntigravityRemoteTheme {
        CompositionLocalProvider(
          LocalAppResources provides localizedResources,
          LocalLayoutDirection provides layoutDirection,
        ) {
          Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
          ) {
            QuotaWidgetConfigScreen(
              accounts = accounts,
              activeAccountId = activeAccountId,
              initialAccountId = initialConfig.accountId,
              initialWindowMode = initialConfig.windowMode,
              isLoading = isLoading,
              loadError = loadError,
              isSaving = isSaving,
              saveError = saveError,
              onRetryLoad = { loadConfigAndAccounts() },
              onCancel = { finish() },
              onApplyAndScan = { chosenAccountId, chosenWindow ->
                applyConfigAndScan(chosenAccountId, chosenWindow)
              },
            )
          }
        }
      }
    }
  }

  private fun loadConfigAndAccounts() {
    if (isSaving) return
    val appCtx = applicationContext
    val targetWidgetId = appWidgetId
    isLoading = true
    loadError = null
    lifecycleScope.launch {
      val loadedCfg = withContext(Dispatchers.IO) {
        QuotaWidgetCache.loadConfig(appCtx, targetWidgetId)
      }
      val storeResult = withContext(Dispatchers.IO) {
        try {
          Result.success(AccountRepository(appCtx).loadOrSeed())
        } catch (e: IOException) {
          Log.w(TAG, "Failed to read accounts store: ${e.javaClass.simpleName}")
          Result.failure(e)
        } catch (e: JSONException) {
          Log.w(TAG, "Failed to parse accounts store: ${e.javaClass.simpleName}")
          Result.failure(e)
        } catch (e: TokenCipherException) {
          Log.w(TAG, "Failed to decrypt accounts store: ${e.javaClass.simpleName}")
          Result.failure(e)
        } catch (e: SecurityException) {
          Log.w(TAG, "Access denied reading accounts store: ${e.javaClass.simpleName}")
          Result.failure(e)
        } catch (e: CancellationException) {
          throw e
        } catch (e: IllegalStateException) {
          Log.w(TAG, "Invalid state reading accounts store: ${e.javaClass.simpleName}")
          Result.failure(e)
        } catch (e: IllegalArgumentException) {
          Log.w(TAG, "Invalid accounts store data: ${e.javaClass.simpleName}")
          Result.failure(e)
        }
      }
      initialConfig = loadedCfg
      val store = storeResult.getOrNull()
      if (store != null) {
        accounts = store.accounts
        activeAccountId = store.selectedAccountId
        loadError = null
      } else {
        accounts = emptyList()
        activeAccountId = ""
        loadError = storeResult.exceptionOrNull()?.javaClass?.simpleName ?: "read error"
      }
      isLoading = false
    }
  }

  private fun applyConfigAndScan(
    chosenAccountId: String,
    chosenWindow: QuotaWidgetWindowMode,
  ) {
    if (isSaving || isLoading) return
    val appCtx = applicationContext
    val targetWidgetId = appWidgetId
    isSaving = true
    saveError = null
    lifecycleScope.launch {
      try {
        withContext(Dispatchers.IO) {
          QuotaWidgetCache.saveConfig(
            appCtx,
            targetWidgetId,
            QuotaWidgetConfig(
              accountId = chosenAccountId,
              windowMode = chosenWindow,
            ),
          )
          QuotaAppWidgetProvider.updateAllWidgets(appCtx)
        }
        QuotaAppWidgetProvider.refreshWidgetAccountAsync(appCtx, targetWidgetId)
        val resultValue = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, targetWidgetId)
        setResult(Activity.RESULT_OK, resultValue)
        finish()
      } catch (e: CancellationException) {
        throw e
      } catch (e: IOException) {
        Log.w(TAG, "Failed to persist widget config: ${e.javaClass.simpleName}")
        isSaving = false
        saveError = e.javaClass.simpleName
      } catch (e: SecurityException) {
        Log.w(TAG, "Access denied saving widget config: ${e.javaClass.simpleName}")
        isSaving = false
        saveError = e.javaClass.simpleName
      } catch (e: IllegalStateException) {
        Log.w(TAG, "Invalid state saving widget config: ${e.javaClass.simpleName}")
        isSaving = false
        saveError = e.javaClass.simpleName
      } catch (e: IllegalArgumentException) {
        Log.w(TAG, "Invalid widget config: ${e.javaClass.simpleName}")
        isSaving = false
        saveError = e.javaClass.simpleName
      }
    }
  }
}

@Composable
private fun QuotaWidgetConfigScreen(
  accounts: List<RemoteAccount>,
  activeAccountId: String,
  initialAccountId: String,
  initialWindowMode: QuotaWidgetWindowMode,
  isLoading: Boolean,
  loadError: String?,
  isSaving: Boolean,
  saveError: String?,
  onRetryLoad: () -> Unit,
  onCancel: () -> Unit,
  onApplyAndScan: (String, QuotaWidgetWindowMode) -> Unit,
) {
  var selectedAccountId by rememberSaveable { mutableStateOf<String?>(null) }
  var selectedWindowModeName by rememberSaveable { mutableStateOf<String?>(null) }

  LaunchedEffect(isLoading, loadError, initialAccountId, initialWindowMode, accounts) {
    if (!isLoading) {
      if (selectedWindowModeName == null) {
        selectedWindowModeName = initialWindowMode.wireValue
      }
      if (loadError == null && selectedAccountId == null) {
        selectedAccountId = if (
          initialAccountId.isNotBlank() &&
          accounts.any { it.id == initialAccountId }
        ) {
          initialAccountId
        } else {
          ""
        }
      }
    }
  }

  val effectiveSelectedAccountId = selectedAccountId.orEmpty()
  val effectiveWindowMode = QuotaWidgetWindowMode.fromWire(
    selectedWindowModeName ?: initialWindowMode.wireValue,
  )
  val controlsEnabled = !isLoading && !isSaving

  Column(
    modifier = Modifier
      .fillMaxSize()
      .statusBarsPadding()
      .navigationBarsPadding(),
  ) {
    Text(
      text = appString(R.string.widget_cfg_title),
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onBackground,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp, vertical = 16.dp),
    )

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

    // Fixed Window Mode selector pinned above the scrollable account list
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = appString(R.string.widget_cfg_window_section),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CompactWindowOptionButton(
          selected = effectiveWindowMode == QuotaWidgetWindowMode.FIVE_HOUR,
          enabled = controlsEnabled,
          label = appString(R.string.widget_cfg_window_5h_title),
          onClick = { selectedWindowModeName = QuotaWidgetWindowMode.FIVE_HOUR.wireValue },
          modifier = Modifier.weight(1f),
        )

        CompactWindowOptionButton(
          selected = effectiveWindowMode == QuotaWidgetWindowMode.WEEKLY,
          enabled = controlsEnabled,
          label = appString(R.string.widget_cfg_window_wk_title),
          onClick = { selectedWindowModeName = QuotaWidgetWindowMode.WEEKLY.wireValue },
          modifier = Modifier.weight(1f),
        )
      }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

    Column(
      modifier = Modifier
        .weight(1f)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = appString(R.string.widget_cfg_account_section),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp),
      )

      if (isLoading) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        ) {
          CircularProgressIndicator(modifier = Modifier.size(28.dp))
        }
      } else {
        if (loadError != null) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = appString(R.string.plugins_file_read_error, loadError),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
              )
              TextButton(
                enabled = !isSaving,
                onClick = onRetryLoad,
              ) {
                Text(text = appString(R.string.sidecar_retry))
              }
            }
          }
        }

        SelectableConfigOptionCard(
          selected = effectiveSelectedAccountId.isBlank(),
          enabled = controlsEnabled,
          onClick = { selectedAccountId = "" },
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = appString(R.string.widget_cfg_account_follow_active),
              style = MaterialTheme.typography.bodyLarge,
              fontWeight = FontWeight.Medium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = appString(R.string.widget_cfg_account_follow_desc),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        accounts.forEach { acc ->
          val isAppActive = acc.id == activeAccountId
          val accentColor = remember(acc.accentColorHex) { parseAccountAccentColor(acc.accentColorHex) }
          SelectableConfigOptionCard(
            selected = effectiveSelectedAccountId == acc.id,
            enabled = controlsEnabled,
            onClick = { selectedAccountId = acc.id },
          ) {
            Box(
              modifier = Modifier
                .size(11.dp)
                .clip(CircleShape)
                .background(accentColor),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = acc.displayName.ifBlank { acc.id },
                  style = MaterialTheme.typography.bodyLarge,
                  fontWeight = FontWeight.Medium,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f, fill = false),
                )
                if (isAppActive) {
                  Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                  ) {
                    Text(
                      text = appString(R.string.accounts_active_badge),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onPrimaryContainer,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                  }
                }
              }
              if (acc.emailHint.isNotBlank()) {
                Text(
                  text = acc.emailHint,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }
    }

    if (saveError != null) {
      Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(10.dp),
      ) {
        Text(
          text = appString(R.string.plugins_file_read_error, saveError),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onErrorContainer,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
      }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 12.dp),
      horizontalArrangement = Arrangement.End,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TextButton(
        enabled = !isSaving,
        onClick = onCancel,
      ) {
        Text(
          text = appString(R.string.action_cancel),
          maxLines = 1,
          softWrap = false,
        )
      }
      Spacer(Modifier.width(8.dp))
      Button(
        enabled = controlsEnabled,
        onClick = { onApplyAndScan(effectiveSelectedAccountId, effectiveWindowMode) },
      ) {
        if (isSaving) {
          CircularProgressIndicator(
            strokeWidth = 2.dp,
            modifier = Modifier.size(16.dp),
            color = MaterialTheme.colorScheme.onPrimary,
          )
          Spacer(Modifier.width(8.dp))
        }
        Text(
          text = appString(R.string.widget_cfg_save_btn),
          maxLines = 1,
          softWrap = false,
        )
      }
    }
  }
}

@Composable
private fun CompactWindowOptionButton(
  selected: Boolean,
  enabled: Boolean,
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (selected) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
    } else {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
    },
    border = BorderStroke(
      width = if (selected) 1.5.dp else 1.dp,
      color = if (selected) {
        MaterialTheme.colorScheme.primary
      } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
      },
    ),
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .selectable(
        selected = selected,
        enabled = enabled,
        role = Role.RadioButton,
        onClick = onClick,
      ),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      Surface(
        shape = CircleShape,
        color = Color.Transparent,
        border = BorderStroke(
          width = 1.5.dp,
          color = if (selected) {
            MaterialTheme.colorScheme.primary
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
          },
        ),
        modifier = Modifier.size(14.dp),
      ) {
        if (selected) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize(),
          ) {
            Box(
              modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            )
          }
        }
      }
      Spacer(Modifier.width(6.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        color = if (selected) {
          MaterialTheme.colorScheme.onPrimaryContainer
        } else {
          MaterialTheme.colorScheme.onSurface
        },
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun SelectableConfigOptionCard(
  selected: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = if (selected) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
    },
    border = BorderStroke(
      width = if (selected) 1.5.dp else 1.dp,
      color = if (selected) {
        MaterialTheme.colorScheme.primary
      } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
      },
    ),
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .selectable(
        selected = selected,
        enabled = enabled,
        role = Role.RadioButton,
        onClick = onClick,
      ),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      content()
      Spacer(Modifier.width(8.dp))
      RadioButton(
        selected = selected,
        onClick = null,
        enabled = enabled,
      )
    }
  }
}

private fun parseAccountAccentColor(hex: String): Color =
  try {
    Color(android.graphics.Color.parseColor(hex.trim()))
  } catch (_: IllegalArgumentException) {
    Color(0xFF4C8DF6)
  }
