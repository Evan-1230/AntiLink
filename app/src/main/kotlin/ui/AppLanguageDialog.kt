package com.antigravity.remote.shell.ui

import android.content.res.Resources
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.i18n.AppLanguageRegistry
import com.antigravity.remote.shell.i18n.BuiltInPluginL10n
import com.antigravity.remote.shell.i18n.appString
import com.antigravity.remote.shell.ui.theme.LiquidGlassLevel
import com.antigravity.remote.shell.ui.theme.LiquidGlassSurface
import java.util.Locale

@Composable
fun AppLanguageSelectionContent(
  selectedTag: String,
  onSelectLanguage: (String) -> Unit,
  modifier: Modifier = Modifier,
  showHeader: Boolean = true,
) {
  val context = androidx.compose.ui.platform.LocalContext.current
  val sysLocale = com.antigravity.remote.shell.i18n.AppLanguageRepository.readTrueSystemLocale(context)
  val resolvedSystemTag = AppLanguageRegistry.resolveEffectiveTag(AppLanguageRegistry.TAG_SYSTEM, sysLocale)
  val resolvedSystemName = BuiltInPluginL10n.languageShortLabel(
    resolvedSystemTag,
    com.antigravity.remote.shell.i18n.LocalAppResources.current,
    sysLocale,
  )

  Column(modifier = modifier.fillMaxWidth()) {
    if (showHeader) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Rounded.Language,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
          text = appString(R.string.lang_dialog_title),
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )
      }
      Spacer(Modifier.height(4.dp))
    }
    Text(
      text = appString(R.string.lang_dialog_subtitle),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(14.dp))

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      AppLanguageRegistry.ACTIVE_BETA_OPTIONS.forEach { option ->
        val isSelected = selectedTag.equals(option.tag, ignoreCase = true)
        val title = when (option.tag) {
          AppLanguageRegistry.TAG_SYSTEM -> appString(R.string.lang_option_system_title)
          else -> option.nativeName
        }
        val subtitle = when (option.tag) {
          AppLanguageRegistry.TAG_SYSTEM -> appString(R.string.lang_option_system_desc, resolvedSystemName)
          else -> option.englishName
        }

        val itemModifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(14.dp))
          .clickable { onSelectLanguage(option.tag) }
        if (!isSelected) {
          LiquidGlassSurface(
            cornerRadius = 14.dp,
            level = LiquidGlassLevel.CARD,
            fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f),
            fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
            modifier = itemModifier,
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = title,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = subtitle,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        } else {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
            modifier = itemModifier,
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = title,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = subtitle,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }
    }
  }
}
