package com.antigravity.remote.shell.ui

import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.i18n.BuiltInPluginL10n
import com.antigravity.remote.shell.i18n.LocalAppResources
import com.antigravity.remote.shell.i18n.appString
import com.antigravity.remote.shell.ui.theme.LiquidGlassAlertDialog
import com.antigravity.remote.shell.ui.theme.LiquidGlassLevel
import com.antigravity.remote.shell.ui.theme.LiquidGlassSurface
import com.antigravity.remote.shell.ui.theme.liquidGlassBackdropBlur

private val MIN_REF_CARD_HEIGHT = 176.dp
private const val LICENSE_KEY_PROJECT = "__project__"

internal fun computeSlidingPagerThumbOffsetFraction(
  currentPage: Int,
  pageOffsetFraction: Float,
  pageCount: Int,
): Float {
  if (pageCount <= 1) return 0f
  val raw = currentPage + pageOffsetFraction
  if (!raw.isFinite()) return 0f
  val exact = raw.coerceIn(0f, (pageCount - 1).toFloat())
  return exact / pageCount.toFloat()
}

enum class MoreSubPage {
  HUB,
  LANGUAGE,
  TUTORIAL,
}

enum class TutorialTopicId(
  val icon: ImageVector,
  val railLabelRes: Int,
  val titleRes: Int,
  val subtitleRes: Int,
  val captionRes: Int,
  val bodyRes: Int,
  val tipRes: Int,
  val iconDrawableRes: Int? = null,
) {
  QUICK_START(
    icon = Icons.Rounded.AutoAwesome,
    railLabelRes = R.string.tutorial_rail_quickstart,
    titleRes = R.string.tutorial_title_quickstart,
    subtitleRes = R.string.tutorial_sub_quickstart,
    captionRes = R.string.tutorial_caption_quickstart,
    bodyRes = R.string.tutorial_body_quickstart,
    tipRes = R.string.tutorial_tip_quickstart,
  ),
  PC_BRIDGE(
    icon = bridgeConnectionIcon(legacyMode = false),
    railLabelRes = R.string.tutorial_rail_bridge,
    titleRes = R.string.tutorial_title_bridge,
    subtitleRes = R.string.tutorial_sub_bridge,
    captionRes = R.string.tutorial_caption_bridge,
    bodyRes = R.string.tutorial_body_bridge,
    tipRes = R.string.tutorial_tip_bridge,
  ),
  ACCOUNTS(
    icon = Icons.Rounded.ManageAccounts,
    railLabelRes = R.string.tutorial_rail_accounts,
    titleRes = R.string.tutorial_title_accounts,
    subtitleRes = R.string.tutorial_sub_accounts,
    captionRes = R.string.tutorial_caption_accounts,
    bodyRes = R.string.tutorial_body_accounts,
    tipRes = R.string.tutorial_tip_accounts,
  ),
  PERMISSIONS(
    icon = Icons.Rounded.Shield,
    railLabelRes = R.string.tutorial_rail_perms,
    titleRes = R.string.tutorial_title_perms,
    subtitleRes = R.string.tutorial_sub_perms,
    captionRes = R.string.tutorial_caption_perms,
    bodyRes = R.string.tutorial_body_perms,
    tipRes = R.string.tutorial_tip_perms,
  ),
  SIDECAR_FILES(
    icon = Icons.Rounded.FolderOpen,
    railLabelRes = R.string.tutorial_rail_files,
    titleRes = R.string.tutorial_title_files,
    subtitleRes = R.string.tutorial_sub_files,
    captionRes = R.string.tutorial_caption_files,
    bodyRes = R.string.tutorial_body_files,
    tipRes = R.string.tutorial_tip_files,
  ),
  TOKEN_QUOTA(
    icon = Icons.Rounded.Analytics,
    railLabelRes = R.string.tutorial_rail_quota,
    titleRes = R.string.tutorial_title_quota,
    subtitleRes = R.string.tutorial_sub_quota,
    captionRes = R.string.tutorial_caption_quota,
    bodyRes = R.string.tutorial_body_quota,
    tipRes = R.string.tutorial_tip_quota,
  ),
  HUD_ALERTS(
    icon = Icons.Rounded.Layers,
    railLabelRes = R.string.tutorial_rail_hud,
    titleRes = R.string.tutorial_title_hud,
    subtitleRes = R.string.tutorial_sub_hud,
    captionRes = R.string.tutorial_caption_hud,
    bodyRes = R.string.tutorial_body_hud,
    tipRes = R.string.tutorial_tip_hud,
  ),
  PLUGINS_GLASS(
    icon = Icons.Rounded.WaterDrop,
    railLabelRes = R.string.tutorial_rail_plugins,
    titleRes = R.string.tutorial_title_plugins,
    subtitleRes = R.string.tutorial_sub_plugins,
    captionRes = R.string.tutorial_caption_plugins,
    bodyRes = R.string.tutorial_body_plugins,
    tipRes = R.string.tutorial_tip_plugins,
  ),
  LEGACY_PYTHON(
    icon = Icons.Rounded.Terminal,
    railLabelRes = R.string.tutorial_rail_python,
    titleRes = R.string.tutorial_title_python,
    subtitleRes = R.string.tutorial_sub_python,
    captionRes = R.string.tutorial_caption_python,
    bodyRes = R.string.tutorial_body_python,
    tipRes = R.string.tutorial_tip_python,
    iconDrawableRes = R.drawable.ic_python_logo,
  ),
}

data class ReferencedOpenSourceProject(
  val id: String,
  val displayName: String,
  val spdx: String,
  val copyrightHolder: String,
  val repoUrl: String,
  val licenseUrl: String,
  val englishDescription: String,
  val licenseText: String,
)

private data class AboutLicenseDialogModel(
  val title: String,
  val subtitle: String,
  val url: String,
  val licenseText: String,
)

object AboutOpenSourceCatalog {
  const val PROJECT_LICENSE_SPDX = "Apache-2.0"
  const val PROJECT_GITHUB_URL = "https://github.com/Evan-1230/AntiLink"
  const val APACHE_2_0_URL = "https://www.apache.org/licenses/LICENSE-2.0.txt"

  val PROJECT_APACHE_2_0_TEXT = """
    Apache License
    Version 2.0, January 2004
    http://www.apache.org/licenses/

    TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION

    1. Definitions.

    "License" shall mean the terms and conditions for use, reproduction, and distribution as defined by Sections 1 through 9 of this document.

    "Licensor" shall mean the copyright owner or entity authorized by the copyright owner that is granting the License.

    "Legal Entity" shall mean the union of the acting entity and all other entities that control, are controlled by, or are under common control with that entity. For the purposes of this definition, "control" means (i) the power, direct or indirect, to cause the direction or management of such entity, whether by contract or otherwise, or (ii) ownership of fifty percent (50%) or more of the outstanding shares, or (iii) beneficial ownership of such entity.

    "You" (or "Your") shall mean an individual or Legal Entity exercising permissions granted by this License.

    "Source" form shall mean the preferred form for making modifications, including but not limited to software source code, documentation source, and configuration files.

    "Object" form shall mean any form resulting from mechanical transformation or translation of a Source form, including but not limited to compiled object code, generated documentation, and conversions to other media types.

    "Work" shall mean the work of authorship, whether in Source or Object form, made available under the License, as indicated by a copyright notice that is included in or attached to the work (an example is provided in the Appendix below).

    "Derivative Works" shall mean any work, whether in Source or Object form, that is based on (or derived from) the Work and for which the editorial revisions, annotations, elaborations, or other modifications represent, as a whole, an original work of authorship. For the purposes of this License, Derivative Works shall not include works that remain separable from, or merely link (or bind by name) to the interfaces of, the Work and Derivative Works thereof.

    "Contribution" shall mean any work of authorship, including the original version of the Work and any modifications or additions to that Work or Derivative Works thereof, that is intentionally submitted to Licensor for inclusion in the Work by the copyright owner or by an individual or Legal Entity authorized to submit on behalf of the copyright owner. For the purposes of this definition, "submitted" means any form of electronic, verbal, or written communication sent to the Licensor or its representatives, including but not limited to communication on electronic mailing lists, source code control systems, and issue tracking systems that are managed by, or on behalf of, the Licensor for the purpose of discussing and improving the Work, but excluding communication that is conspicuously marked or otherwise designated in writing by the copyright owner as "Not a Contribution."

    "Contributor" shall mean Licensor and any individual or Legal Entity on behalf of whom a Contribution has been received by Licensor and subsequently incorporated within the Work.

    2. Grant of Copyright License. Subject to the terms and conditions of this License, each Contributor hereby grants to You a perpetual, worldwide, non-exclusive, no-charge, royalty-free, irrevocable copyright license to reproduce, prepare Derivative Works of, publicly display, publicly perform, sublicense, and distribute the Work and such Derivative Works in Source or Object form.

    3. Grant of Patent License. Subject to the terms and conditions of this License, each Contributor hereby grants to You a perpetual, worldwide, non-exclusive, no-charge, royalty-free, irrevocable (except as stated in this section) patent license to make, have made, use, offer to sell, sell, import, and otherwise transfer the Work, where such license applies only to those patent claims licensable by such Contributor that are necessarily infringed by their Contribution(s) alone or by combination of their Contribution(s) with the Work to which such Contribution(s) was submitted. If You institute patent litigation against any entity (including a cross-claim or counterclaim in a lawsuit) alleging that the Work or a Contribution incorporated within the Work constitutes direct or indirect patent infringement, then any patent licenses granted to You under this License for that Work shall terminate as of the date such litigation is filed.

    4. Redistribution. You may reproduce and distribute copies of the Work or Derivative Works thereof in any medium, with or without modifications, and in Source or Object form, provided that You meet the following conditions:

    (a) You must give any other recipients of the Work or Derivative Works a copy of this License; and

    (b) You must cause any modified files to carry prominent notices stating that You changed the files; and

    (c) You must retain, in the Source form of any Derivative Works that You distribute, all copyright, patent, trademark, and attribution notices from the Source form of the Work, excluding those notices that do not pertain to any part of the Derivative Works; and

    (d) If the Work includes a "NOTICE" text file as part of its distribution, then any Derivative Works that You distribute must include a readable copy of the attribution notices contained within such NOTICE file, excluding those notices that do not pertain to any part of the Derivative Works, in at least one of the following places: within a NOTICE text file distributed as part of the Derivative Works; within the Source form or documentation, if provided along with the Derivative Works; or, within a display generated by the Derivative Works, if and wherever such third-party notices normally appear. The contents of the NOTICE file are for informational purposes only and do not modify the License. You may add Your own attribution notices within Derivative Works that You distribute, alongside or as an addendum to the NOTICE text, provided that such additional notices cannot be construed as modifying the License.

    You may add Your own copyright statement to Your modifications and may provide additional or different license terms and conditions for use, reproduction, or distribution of Your modifications, or for any such Derivative Works as a whole, provided Your use, reproduction, and distribution of the Work otherwise complies with the conditions stated in this License.

    5. Submission of Contributions. Unless You explicitly state otherwise, any Contribution intentionally submitted for inclusion in the Work by You to the Licensor shall be under the terms and conditions of this License, without any additional terms or conditions. Notwithstanding the above, nothing herein shall supersede or modify the terms of any separate license agreement you may have executed with Licensor regarding such Contributions.

    6. Trademarks. This License does not grant permission to use the trade names, trademarks, service marks, or product names of the Licensor, except as required for reasonable and customary use in describing the origin of the Work and reproducing the content of the NOTICE file.

    7. Disclaimer of Warranty. Unless required by applicable law or agreed to in writing, Licensor provides the Work (and each Contributor provides its Contributions) on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied, including, without limitation, any warranties or conditions of TITLE, NON-INFRINGEMENT, MERCHANTABILITY, or FITNESS FOR A PARTICULAR PURPOSE. You are solely responsible for determining the appropriateness of using or redistributing the Work and assume any risks associated with Your exercise of permissions under this License.

    8. Limitation of Liability. In no event and under no legal theory, whether in tort (including negligence), contract, or otherwise, unless required by applicable law (such as deliberate and grossly negligent acts) or agreed to in writing, shall any Contributor be liable to You for damages, including any direct, indirect, special, incidental, or consequential damages of any kind arising out of this License or out of the use or inability to use the Work (including but not limited to damages for loss of goodwill, work stoppage, computer failure or malfunction, or any and all other commercial damages or losses), even if such Contributor has been advised of the possibility of such damages.

    9. Accepting Warranty or Additional Liability. While redistributing the Work or Derivative Works thereof, You may choose to offer, and charge a fee for, acceptance of support, warranty, or additional liability obligations and/or rights consistent with this License. However, in accepting such obligations, You may act only on Your own behalf and on Your sole responsibility, not on behalf of any other Contributor, and only if You agree to indemnify, defend, and hold each Contributor harmless for any liability incurred by such Contributor by reason of Your accepting any such warranty or additional liability.

    END OF TERMS AND CONDITIONS
  """.trimIndent()

  private fun mitLicenseBody(copyrightLine: String): String = """
    MIT License

    $copyrightLine

    Permission is hereby granted, free of charge, to any person obtaining a copy
    of this software and associated documentation files (the "Software"), to deal
    in the Software without restriction, including without limitation the rights
    to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
    copies of the Software, and to permit persons to whom the Software is
    furnished to do so, subject to the following conditions:

    The above copyright notice and this permission notice shall be included in all
    copies or substantial portions of the Software.

    THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
    IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
    FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
    AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
    LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
    OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
    SOFTWARE.
  """.trimIndent()

  val REFERENCED_MIT_PROJECTS: List<ReferencedOpenSourceProject> = listOf(
    ReferencedOpenSourceProject(
      id = "vscode-antigravity-cockpit",
      displayName = "jlcodes99/vscode-antigravity-cockpit",
      spdx = "MIT",
      copyrightHolder = "Copyright (c) 2025 Antigravity Community",
      repoUrl = "https://github.com/jlcodes99/vscode-antigravity-cockpit",
      licenseUrl = "https://github.com/jlcodes99/vscode-antigravity-cockpit/blob/main/LICENSE",
      englishDescription = "Local Language Server Connect-RPC (GetUnleashData / GetUserStatus) quota detection protocol and read-only desktop quota cache fallback.",
      licenseText = mitLicenseBody("Copyright (c) 2025 Antigravity Community"),
    ),
    ReferencedOpenSourceProject(
      id = "liquid-glass-skill",
      displayName = "xenitV1/liquid-glass-skill",
      spdx = "MIT",
      copyrightHolder = "Copyright (c) 2026 Xenit (Mehmet)",
      repoUrl = "https://github.com/xenitV1/liquid-glass-skill",
      licenseUrl = "https://github.com/xenitV1/liquid-glass-skill/blob/main/LICENSE",
      englishDescription = "Primary Liquid Glass UI specification: two-layer separation, 135-degree specular bevel rims, and Chromium SVG edge refraction.",
      licenseText = mitLicenseBody("Copyright (c) 2026 Xenit (Mehmet)"),
    ),
    ReferencedOpenSourceProject(
      id = "liquid-glass-design-skill",
      displayName = "Ghoscro/liquid-glass-design-skill",
      spdx = "MIT",
      copyrightHolder = "Copyright (c) 2026 麦克 & 阮梅 (Codex)",
      repoUrl = "https://github.com/Ghoscro/liquid-glass-design-skill",
      licenseUrl = "https://github.com/Ghoscro/liquid-glass-design-skill/blob/main/LICENSE",
      englishDescription = "Secondary Liquid Glass depth hierarchy, dark/light optical contrast rules, and reduced-transparency accessibility mode.",
      licenseText = mitLicenseBody("Copyright (c) 2026 麦克 & 阮梅 (Codex)"),
    ),
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreHubScreen(
  appLanguageTag: String,
  onSelectAppLanguage: (String) -> Unit,
  onBack: () -> Unit,
) {
  val context = LocalContext.current
  val res = LocalAppResources.current
  var subPage by rememberSaveable { mutableStateOf(MoreSubPage.HUB) }
  var selectedTopic by rememberSaveable { mutableStateOf(TutorialTopicId.QUICK_START) }
  var viewingLicenseKey by rememberSaveable { mutableStateOf<String?>(null) }

  val viewingLicense = remember(viewingLicenseKey, res) {
    when (val key = viewingLicenseKey) {
      null -> null
      LICENSE_KEY_PROJECT -> AboutLicenseDialogModel(
        title = res.getString(R.string.more_about_project_license_title),
        subtitle = res.getString(R.string.more_about_author_value),
        url = AboutOpenSourceCatalog.APACHE_2_0_URL,
        licenseText = AboutOpenSourceCatalog.PROJECT_APACHE_2_0_TEXT,
      )
      else -> AboutOpenSourceCatalog.REFERENCED_MIT_PROJECTS
        .firstOrNull { it.id == key }
        ?.let { proj ->
          AboutLicenseDialogModel(
            title = "${proj.displayName} (${proj.spdx})",
            subtitle = proj.copyrightHolder,
            url = proj.licenseUrl,
            licenseText = proj.licenseText,
          )
        }
    }
  }

  val versionName = remember(context) {
    try {
      context.packageManager
        .getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0L))
        .versionName
        ?.takeIf { it.isNotBlank() }
        ?: "—"
    } catch (_: PackageManager.NameNotFoundException) {
      "—"
    }
  }

  BackHandler(enabled = subPage != MoreSubPage.HUB) {
    subPage = MoreSubPage.HUB
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .liquidGlassBackdropBlur(active = viewingLicense != null),
  ) {
    when (subPage) {
      MoreSubPage.HUB -> {
        val currentLangShort = remember(context, appLanguageTag, res) {
          BuiltInPluginL10n.languageShortLabel(
            appLanguageTag,
            res,
            com.antigravity.remote.shell.i18n.AppLanguageRepository.readTrueSystemLocale(context),
          )
        }
        Scaffold(
          containerColor = Color.Transparent,
          topBar = {
            TopAppBar(
              colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
              navigationIcon = {
                IconButton(onClick = onBack) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = appString(R.string.action_close),
                  )
                }
              },
              title = {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                  )
                  Text(
                    text = appString(R.string.more_hub_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                  )
                }
              },
            )
          },
        ) { padding ->
          val projects = AboutOpenSourceCatalog.REFERENCED_MIT_PROJECTS

          Column(
            modifier = Modifier
              .fillMaxSize()
              .padding(padding)
              .navigationBarsPadding()
              .padding(horizontal = 16.dp, vertical = 8.dp),
          ) {
            // Row 1: Language button (opens full page)
            MoreNavigationRowCard(
              icon = Icons.Rounded.Language,
              title = appString(R.string.more_row_language_title),
              subtitle = currentLangShort,
              onClick = { subPage = MoreSubPage.LANGUAGE },
            )
            Spacer(Modifier.height(6.dp))

            // Row 2: Tutorial button (opens full page)
            MoreNavigationRowCard(
              icon = Icons.Rounded.Description,
              title = appString(R.string.more_row_tutorial_title),
              subtitle = appString(R.string.more_row_tutorial_sub),
              onClick = { subPage = MoreSubPage.TUTORIAL },
            )
            Spacer(Modifier.height(8.dp))

            // Row 3: Scrollable About card so short screens, split-screen, and large font scales never clip buttons.
            LiquidGlassSurface(
              cornerRadius = 18.dp,
              level = LiquidGlassLevel.CARD,
              fallbackColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f),
              fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxSize()
                  .verticalScroll(rememberScrollState())
                  .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                // 1. App Info & Author Summary (wraps naturally without truncation)
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Info,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(18.dp),
                    )
                    Text(
                      text = appString(R.string.more_about_section_title),
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                  }
                  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AboutBadgePill(
                      text = "v$versionName",
                      tint = MaterialTheme.colorScheme.primary,
                    )
                    AboutBadgePill(
                      text = "Android 13+",
                      tint = MaterialTheme.colorScheme.secondary,
                    )
                  }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text = appString(R.string.app_name),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                  )
                  Text(
                    text = "${appString(R.string.more_about_author_label)}: ${appString(R.string.more_about_author_value)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = appString(R.string.more_about_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }

                // 2. My Project License (Apache License 2.0) + My GitHub Button
                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Text(
                        text = appString(R.string.more_about_project_license_title),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.weight(1f),
                      )
                      Spacer(Modifier.width(6.dp))
                      AboutBadgePill(
                        text = AboutOpenSourceCatalog.PROJECT_LICENSE_SPDX,
                        tint = MaterialTheme.colorScheme.primary,
                      )
                    }
                    Text(
                      text = appString(R.string.more_about_project_license_desc),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      AboutActionPillButton(
                        icon = Icons.Rounded.Balance,
                        label = appString(R.string.more_about_view_license),
                        highlighted = true,
                        onClick = { viewingLicenseKey = LICENSE_KEY_PROJECT },
                      )
                      AboutActionPillButton(
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        label = appString(R.string.more_about_open_github),
                        highlighted = false,
                        onClick = {
                          val repoUrl = AboutOpenSourceCatalog.PROJECT_GITHUB_URL
                          if (repoUrl.isNotBlank()) {
                            openChromeCustomTab(context, repoUrl)
                          } else {
                            Toast.makeText(
                              context,
                              res.getString(R.string.more_about_github_coming_soon),
                              Toast.LENGTH_SHORT,
                            ).show()
                          }
                        },
                      )
                    }
                  }
                }

                // 3. Referenced Open-Source Projects (Fixed English, Compact Card Height, Sliding Progress Bar)
                if (projects.isNotEmpty()) {
                  val pagerState = rememberPagerState(initialPage = 0, pageCount = { projects.size })
                  Text(
                    text = appString(R.string.more_about_mit_list_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                  )

                  val density = LocalDensity.current
                  val minCardHeightPx = with(density) { MIN_REF_CARD_HEIGHT.roundToPx() }
                  SubcomposeLayout(modifier = Modifier.fillMaxWidth()) { constraints ->
                    val measureConstraints = if (constraints.hasBoundedWidth) {
                      constraints.copy(
                        minWidth = constraints.maxWidth,
                        maxWidth = constraints.maxWidth,
                        minHeight = 0,
                        maxHeight = Constraints.Infinity,
                      )
                    } else {
                      constraints.copy(
                        minWidth = 0,
                        minHeight = 0,
                        maxHeight = Constraints.Infinity,
                      )
                    }
                    val samplePlaceables = subcompose("measureCards") {
                      projects.forEach { proj ->
                        key(proj.id) {
                          ReferencedProjectCard(
                            proj = proj,
                            onViewLicense = {},
                            onOpenGitHub = {},
                            modifier = Modifier.fillMaxWidth(),
                          )
                        }
                      }
                    }.map { it.measure(measureConstraints) }

                    val rawUniformHeightPx = maxOf(
                      minCardHeightPx,
                      samplePlaceables.maxOfOrNull { it.height } ?: 0,
                    )
                    val layoutHeightPx = if (constraints.hasBoundedHeight) {
                      constraints.constrainHeight(rawUniformHeightPx)
                    } else {
                      rawUniformHeightPx
                    }
                    val uniformHeightDp = with(density) { layoutHeightPx.toDp() }
                    val pagerPlaceables = subcompose("pager") {
                      HorizontalPager(
                        state = pagerState,
                        key = { idx -> projects.getOrNull(idx)?.id ?: "ref_empty_$idx" },
                        pageSpacing = 12.dp,
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier
                          .fillMaxWidth()
                          .height(uniformHeightDp),
                      ) { pageIdx ->
                        val proj = projects.getOrNull(pageIdx) ?: return@HorizontalPager
                        ReferencedProjectCard(
                          proj = proj,
                          onViewLicense = { viewingLicenseKey = proj.id },
                          onOpenGitHub = { openChromeCustomTab(context, proj.repoUrl) },
                          modifier = Modifier.fillMaxSize(),
                        )
                      }
                    }.map {
                      it.measure(
                        constraints.copy(
                          minHeight = layoutHeightPx,
                          maxHeight = layoutHeightPx,
                        ),
                      )
                    }
                    val layoutWidthPx = if (constraints.hasBoundedWidth) {
                      constraints.maxWidth
                    } else {
                      pagerPlaceables.maxOfOrNull { it.width } ?: constraints.minWidth
                    }
                    layout(layoutWidthPx, layoutHeightPx) {
                      pagerPlaceables.forEach { it.placeRelative(0, 0) }
                    }
                  }

                  // Draw-phase sliding horizontal progress bar to avoid recomposing About card on every drag frame.
                  val totalPages = projects.size
                  val trackColor = MaterialTheme.colorScheme.surfaceVariant
                  val thumbColor = MaterialTheme.colorScheme.primary
                  Box(
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(5.dp)
                      .clip(RoundedCornerShape(999.dp))
                      .drawBehind {
                        val corner = CornerRadius(size.height / 2f, size.height / 2f)
                        drawRoundRect(
                          color = trackColor,
                          size = size,
                          cornerRadius = corner,
                        )
                        val offsetFraction = computeSlidingPagerThumbOffsetFraction(
                          currentPage = pagerState.currentPage,
                          pageOffsetFraction = pagerState.currentPageOffsetFraction,
                          pageCount = totalPages,
                        )
                        val thumbW = size.width / totalPages.toFloat()
                        drawRoundRect(
                          color = thumbColor,
                          topLeft = Offset(x = size.width * offsetFraction, y = 0f),
                          size = Size(width = thumbW, height = size.height),
                          cornerRadius = corner,
                        )
                      },
                  )
                }
              }
            }
          }
        }
      }

      MoreSubPage.LANGUAGE -> {
        Scaffold(
          containerColor = Color.Transparent,
          topBar = {
            TopAppBar(
              colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
              navigationIcon = {
                IconButton(onClick = { subPage = MoreSubPage.HUB }) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = appString(R.string.action_close),
                  )
                }
              },
              title = {
                Text(
                  text = appString(R.string.lang_dialog_title),
                  style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                )
              },
            )
          },
        ) { padding ->
          Column(
            modifier = Modifier
              .fillMaxSize()
              .padding(padding)
              .navigationBarsPadding()
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 16.dp, vertical = 12.dp),
          ) {
            AppLanguageSelectionContent(
              selectedTag = appLanguageTag,
              onSelectLanguage = onSelectAppLanguage,
              showHeader = false,
            )
          }
        }
      }

      MoreSubPage.TUTORIAL -> {
        val detailScroll = rememberScrollState()
        LaunchedEffect(selectedTopic) {
          detailScroll.scrollTo(0)
        }
        Scaffold(
          containerColor = Color.Transparent,
          topBar = {
            TopAppBar(
              colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
              navigationIcon = {
                IconButton(onClick = { subPage = MoreSubPage.HUB }) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = appString(R.string.action_close),
                  )
                }
              },
              title = {
                Text(
                  text = appString(R.string.tutorial_screen_title),
                  style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                )
              },
            )
          },
        ) { padding ->
          val railWidthDp = (102f * LocalDensity.current.fontScale.coerceIn(1f, 1.3f)).dp
          Row(
            modifier = Modifier
              .fillMaxSize()
              .padding(padding)
              .navigationBarsPadding()
              .padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 12.dp),
          ) {
            // Left scrollable feature rail
            LiquidGlassSurface(
              cornerRadius = 16.dp,
              level = LiquidGlassLevel.CARD,
              fallbackColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.82f),
              fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
              modifier = Modifier
                .width(railWidthDp)
                .fillMaxHeight(),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxSize()
                  .selectableGroup()
                  .verticalScroll(rememberScrollState())
                  .padding(vertical = 8.dp, horizontal = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                TutorialTopicId.entries.forEach { topic ->
                  val selected = topic == selectedTopic
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) {
                      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    } else {
                      Color.Transparent
                    },
                    border = if (selected) {
                      BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.75f))
                    } else {
                      null
                    },
                    modifier = Modifier
                      .fillMaxWidth()
                      .clip(RoundedCornerShape(12.dp))
                      .selectable(
                        selected = selected,
                        role = Role.Tab,
                        onClick = { selectedTopic = topic },
                      ),
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 9.dp),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Box(
                        modifier = Modifier
                          .width(3.dp)
                          .height(22.dp)
                          .clip(RoundedCornerShape(999.dp))
                          .background(
                            if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                          ),
                      )
                      Spacer(Modifier.width(5.dp))
                      Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                      ) {
                        TutorialTopicIcon(
                          topic = topic,
                          tint = if (selected) {
                            MaterialTheme.colorScheme.primary
                          } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                          },
                          modifier = Modifier.size(18.dp),
                        )
                        Text(
                          text = appString(topic.railLabelRes),
                          style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                          ),
                          color = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                          } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                          },
                          textAlign = TextAlign.Center,
                          maxLines = 2,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                  }
                }
              }
            }

            Spacer(Modifier.width(10.dp))

            // Right detail pane: mini preview window + caption underneath + plain-text instructions
            LiquidGlassSurface(
              cornerRadius = 18.dp,
              level = LiquidGlassLevel.CARD,
              fallbackColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f),
              fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
              modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxSize()
                  .verticalScroll(detailScroll)
                  .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier.size(36.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      TutorialTopicIcon(
                        topic = selectedTopic,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                      )
                    }
                  }
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = appString(selectedTopic.titleRes),
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                      text = appString(selectedTopic.subtitleRes),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }

                // Mini visual preview window + caption directly below
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text(
                    text = appString(R.string.tutorial_preview_label),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                  )
                  TutorialMiniPreviewWindow(topic = selectedTopic)
                  Text(
                    text = appString(selectedTopic.captionRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                // Detailed plain-text instructions
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text(
                    text = appString(R.string.tutorial_steps_label),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                  )
                  Text(
                    text = appString(selectedTopic.bodyRes),
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                }

                Surface(
                  shape = RoundedCornerShape(12.dp),
                  color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f),
                  border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Bolt,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.secondary,
                      modifier = Modifier.padding(top = 1.dp).size(16.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                      Text(
                        text = appString(R.string.tutorial_tip_label),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.secondary,
                      )
                      Text(
                        text = appString(selectedTopic.tipRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  viewingLicense?.let { lic ->
    LiquidGlassAlertDialog(
      onDismissRequest = { viewingLicenseKey = null },
      title = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Balance,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = lic.title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
        }
      },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (lic.subtitle.isNotBlank()) {
            Text(
              text = lic.subtitle,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          OutlinedButton(
            onClick = { openChromeCustomTab(context, lic.url) },
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
            colors = ButtonDefaults.outlinedButtonColors(
              containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
              contentColor = MaterialTheme.colorScheme.primary,
            ),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(appString(R.string.more_about_open_github))
          }
          LiquidGlassSurface(
            cornerRadius = 12.dp,
            level = LiquidGlassLevel.CARD,
            fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
            fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = lic.licenseText,
              style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
              modifier = Modifier.padding(12.dp),
            )
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            copyToClipboard(context, "antilink_license", lic.licenseText)
            Toast.makeText(context, res.getString(R.string.more_about_license_copied), Toast.LENGTH_SHORT).show()
          },
        ) {
          Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text(appString(R.string.plugins_license_copy_btn))
        }
      },
      dismissButton = {
        TextButton(onClick = { viewingLicenseKey = null }) {
          Text(appString(R.string.action_close))
        }
      },
    )
  }
}

@Composable
private fun MoreNavigationRowCard(
  icon: ImageVector,
  title: String,
  subtitle: String,
  onClick: () -> Unit,
) {
  LiquidGlassSurface(
    cornerRadius = 16.dp,
    level = LiquidGlassLevel.CARD,
    fallbackColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.88f),
    fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(16.dp))
      .clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
        modifier = Modifier.size(38.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(21.dp),
          )
        }
      }
      Spacer(Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Icon(
        imageVector = Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun AboutBadgePill(
  text: String,
  tint: Color,
) {
  Surface(
    shape = RoundedCornerShape(999.dp),
    color = tint.copy(alpha = 0.14f),
    border = BorderStroke(0.8.dp, tint.copy(alpha = 0.5f)),
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = tint,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
    )
  }
}

@Composable
private fun AboutActionPillButton(
  icon: ImageVector,
  label: String,
  highlighted: Boolean,
  onClick: () -> Unit,
) {
  val contentTint = if (highlighted) {
    MaterialTheme.colorScheme.primary
  } else {
    MaterialTheme.colorScheme.onSurface
  }
  val container = if (highlighted) {
    MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
  } else {
    Color.Transparent
  }
  val stroke = if (highlighted) {
    BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.78f))
  } else {
    BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
  }
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(999.dp),
    color = container,
    border = stroke,
    modifier = Modifier.heightIn(min = 32.dp),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = contentTint,
        modifier = Modifier.size(14.dp),
      )
      Spacer(Modifier.width(4.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
        color = contentTint,
        maxLines = 1,
        softWrap = false,
      )
    }
  }
}

@Composable
private fun TutorialTopicIcon(
  topic: TutorialTopicId,
  tint: Color,
  modifier: Modifier = Modifier,
) {
  val drawableRes = topic.iconDrawableRes
  if (drawableRes != null) {
    Icon(
      painter = painterResource(drawableRes),
      contentDescription = null,
      tint = Color.Unspecified,
      modifier = modifier,
    )
  } else {
    Icon(
      imageVector = topic.icon,
      contentDescription = null,
      tint = tint,
      modifier = modifier,
    )
  }
}

@Composable
private fun TutorialMiniPreviewWindow(topic: TutorialTopicId) {
  val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val stageBg = if (isDark) Color(0xFF0E131D) else Color(0xFFF3F6FC)
  val stageBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFCBD5E1)
  val cardBg = if (isDark) Color(0xFF171E2C) else Color.White
  val cardBorder = if (isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE2E8F0)
  val inkMain = if (isDark) Color(0xFFE5ECF8) else Color(0xFF0F172A)
  val inkMuted = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
  val primary = MaterialTheme.colorScheme.primary

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(16.dp))
      .background(stageBg)
      .border(
        width = 1.dp,
        brush = Brush.verticalGradient(
          colors = listOf(
            if (isDark) Color(0x66A8CCFF) else Color.White,
            stageBorder,
          ),
        ),
        shape = RoundedCornerShape(16.dp),
      )
      .padding(10.dp),
  ) {
    when (topic) {
      TutorialTopicId.QUICK_START -> {
        Column(
          modifier = Modifier.fillMaxWidth(),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          // Miniature replica of TopPullDownMenuOverlay drawer
          Surface(
            shape = RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp, topStart = 6.dp, topEnd = 6.dp),
            color = cardBg,
            border = BorderStroke(0.8.dp, cardBorder),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
              verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              // Account header row
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF3DDB85)),
                )
                Text(
                  text = "Main Account",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                  color = inkMain,
                  maxLines = 1,
                  modifier = Modifier.weight(1f),
                )
                Box(
                  modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF5C3410).copy(alpha = 0.65f)),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(Icons.Rounded.Shield, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(10.dp))
                }
                Surface(
                  shape = RoundedCornerShape(999.dp),
                  color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                  ) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(9.dp))
                    Text(
                      text = appString(R.string.drawer_switch_account_btn),
                      style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.SemiBold),
                      color = MaterialTheme.colorScheme.onPrimaryContainer,
                      maxLines = 1,
                    )
                  }
                }
              }

              // 2x2 quick tile grid
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PreviewMiniGridTile(Icons.Rounded.Extension, appString(R.string.drawer_tile_plugins_title), primary, cardBorder, inkMain, Modifier.weight(1f))
                PreviewMiniGridTile(bridgeConnectionIcon(legacyMode = false), appString(R.string.drawer_tile_bridge_title), Color(0xFF3DDB85), cardBorder, inkMain, Modifier.weight(1f))
              }
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PreviewMiniGridTile(Icons.Rounded.Refresh, appString(R.string.drawer_tile_reload_title), inkMuted, cardBorder, inkMain, Modifier.weight(1f))
                PreviewMiniGridTile(Icons.Rounded.ManageAccounts, appString(R.string.drawer_tile_accounts_title), inkMuted, cardBorder, inkMain, Modifier.weight(1f))
              }

              HorizontalDivider(color = cardBorder)

              // Two centered chip rows mirroring the real pull-down drawer
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
              ) {
                PreviewTinyPill(appString(R.string.tutorial_preview_alerts), cardBorder, inkMain)
                PreviewTinyPill(appString(R.string.tutorial_preview_safe), cardBorder, inkMain)
                PreviewTinyPill(appString(R.string.tutorial_preview_more), cardBorder, inkMain)
              }
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
              ) {
                PreviewTinyPill(appString(R.string.tutorial_preview_custom_tab), cardBorder, inkMain)
                PreviewTinyPill(appString(R.string.tutorial_preview_top_bar), primary.copy(alpha = 0.55f), primary)
              }
            }
          }
          // Attached centered 'V' handle
          Surface(
            shape = RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp),
            color = if (isDark) Color(0xFF20293B) else Color(0xFFE2E8F0),
            border = BorderStroke(0.8.dp, cardBorder),
          ) {
            Icon(
              imageVector = Icons.Rounded.KeyboardArrowDown,
              contentDescription = null,
              tint = inkMain,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 1.dp).size(12.dp),
            )
          }
        }
      }

      TutorialTopicId.PC_BRIDGE -> {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = cardBg,
          border = BorderStroke(0.8.dp, cardBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            // Stylized 5x5 QR matrix with scan corner brackets
            Box(
              modifier = Modifier
                .size(62.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (isDark) Color(0xFF0B1018) else Color(0xFFF8FAFC))
                .border(1.dp, primary.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                .padding(7.dp),
            ) {
              val qrColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF0F172A)
              val bracketColor = primary
              Canvas(modifier = Modifier.fillMaxSize()) {
                val cell = size.width / 7f
                val pattern = arrayOf(
                  intArrayOf(1, 1, 1, 0, 1, 1, 1),
                  intArrayOf(1, 0, 1, 0, 1, 0, 1),
                  intArrayOf(1, 1, 1, 1, 1, 1, 1),
                  intArrayOf(0, 1, 0, 1, 0, 1, 0),
                  intArrayOf(1, 1, 1, 0, 1, 0, 1),
                  intArrayOf(1, 0, 1, 1, 0, 1, 0),
                  intArrayOf(1, 1, 1, 0, 1, 1, 1),
                )
                for (r in 0..6) {
                  for (c in 0..6) {
                    if (pattern[r][c] == 1) {
                      drawRoundRect(
                        color = qrColor,
                        topLeft = Offset(c * cell + 0.5f, r * cell + 0.5f),
                        size = Size(cell - 1f, cell - 1f),
                        cornerRadius = CornerRadius(1.5f, 1.5f),
                      )
                    }
                  }
                }
                val b = cell * 1.4f
                val sw = 2.5f
                drawLine(bracketColor, Offset(0f, 0f), Offset(b, 0f), sw)
                drawLine(bracketColor, Offset(0f, 0f), Offset(0f, b), sw)
                drawLine(bracketColor, Offset(size.width, 0f), Offset(size.width - b, 0f), sw)
                drawLine(bracketColor, Offset(size.width, 0f), Offset(size.width, b), sw)
                drawLine(bracketColor, Offset(0f, size.height), Offset(b, size.height), sw)
                drawLine(bracketColor, Offset(0f, size.height), Offset(0f, size.height - b), sw)
                drawLine(bracketColor, Offset(size.width, size.height), Offset(size.width - b, size.height), sw)
                drawLine(bracketColor, Offset(size.width, size.height), Offset(size.width, size.height - b), sw)
              }
            }

            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                PreviewStatusBadge(Color(0xFF3DDB85), appString(R.string.tutorial_preview_lan_port))
                PreviewStatusBadge(Color(0xFF4C8DF6), appString(R.string.tutorial_preview_cf_relay))
              }
              Text(
                text = "antilink.workers.dev",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 9.5.sp),
                color = inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PreviewMiniActionChip(Icons.Rounded.QrCodeScanner, appString(R.string.tutorial_preview_qr_uri), primary)
                PreviewMiniActionChip(Icons.Rounded.Bolt, appString(R.string.tutorial_preview_wake_ide), Color(0xFFF59E0B))
              }
            }
          }
        }
      }

      TutorialTopicId.ACCOUNTS -> {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
          // Active account card
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = primary.copy(alpha = if (isDark) 0.16f else 0.10f),
            border = BorderStroke(1.dp, primary.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
              Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(primary))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = appString(R.string.tutorial_preview_work),
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                  color = inkMain,
                )
                Text(
                  text = "antigravity.google",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontFamily = FontFamily.Monospace),
                  color = inkMuted,
                )
              }
              Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = primary, modifier = Modifier.size(14.dp))
            }
          }
          // Secondary account card
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = cardBg,
            border = BorderStroke(0.8.dp, cardBorder),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
              Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(Color(0xFF3DDB85)))
              Text(
                text = appString(R.string.tutorial_preview_personal),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                color = inkMain,
                modifier = Modifier.weight(1f),
              )
              Text(
                text = "Cookie #2",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontFamily = FontFamily.Monospace),
                color = inkMuted,
              )
            }
          }
          // PC Google Profile switcher footer bar
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (isDark) Color(0xFF1F293B) else Color(0xFFEFF6FF),
            border = BorderStroke(0.8.dp, primary.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Icon(Icons.Rounded.ManageAccounts, contentDescription = null, tint = primary, modifier = Modifier.size(13.dp))
              Text(
                text = appString(R.string.tutorial_preview_pc_profile),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = inkMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      TutorialTopicId.PERMISSIONS -> {
        // Authentic replica of bottom chat composer with top-right floating eye + Turbo capsule
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
          // Dimmed chat message line + biometric hint
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = cardBg,
              border = BorderStroke(0.7.dp, cardBorder),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = inkMuted, modifier = Modifier.size(10.dp))
                Text(
                  text = appString(R.string.tutorial_preview_perm_normal),
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                  color = inkMuted,
                )
              }
            }
            Text(
              text = appString(R.string.tutorial_preview_perm_turbo_bio),
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Medium),
              color = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706),
            )
          }

          // Top-right floating capsule row positioned directly above composer box
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            // Eye button
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = if (isDark) Color(0x472563EB) else Color(0xB8DBEAFE),
              border = BorderStroke(1.dp, if (isDark) Color(0x8F8CB8FF) else Color(0x6B2563EB)),
              modifier = Modifier.size(width = 28.dp, height = 22.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Rounded.Visibility,
                  contentDescription = null,
                  tint = if (isDark) Color(0xFF93C5FD) else Color(0xFF1D4ED8),
                  modifier = Modifier.size(12.dp),
                )
              }
            }
            // Turbo capsule
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = if (isDark) Color(0xE05C3410) else Color(0xF0FEF3C7),
              border = BorderStroke(1.dp, if (isDark) Color(0x7AFBBF24) else Color(0x70D97706)),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Shield,
                  contentDescription = null,
                  tint = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706),
                  modifier = Modifier.size(11.dp),
                )
                Text(
                  text = "Turbo ⌄",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
                  color = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706),
                )
              }
            }
          }

          // Miniature chat composer box
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = cardBg,
            border = BorderStroke(0.9.dp, if (isDark) Color(0x66A8CCFF) else cardBorder),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = appString(R.string.tutorial_preview_perm_policy),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontFamily = FontFamily.Monospace),
                color = inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Rounded.Add, contentDescription = null, tint = inkMuted, modifier = Modifier.size(12.dp))
                  Text(
                    text = "Orchestrator ⌄",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                    color = inkMain.copy(alpha = 0.78f),
                  )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Rounded.Mic, contentDescription = null, tint = inkMuted, modifier = Modifier.size(11.dp))
                  Box(
                    modifier = Modifier.size(18.dp).clip(CircleShape).background(primary.copy(alpha = 0.85f)),
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                  }
                }
              }
            }
          }
        }
      }

      TutorialTopicId.SIDECAR_FILES -> {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = cardBg,
          border = BorderStroke(0.8.dp, cardBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Tab strip
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = primary, modifier = Modifier.size(12.dp))
                Text(
                  text = appString(R.string.tutorial_preview_files_roots),
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                  color = inkMain,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Text(
                text = "RO",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                color = Color(0xFF3DDB85),
              )
            }
            // Highlighted code lines
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(if (isDark) Color(0xFF0A0F18) else Color(0xFFF1F5F9))
                .padding(vertical = 4.dp),
            ) {
              PreviewCodeLine("42", "fun renderPreview() {", false, primary, inkMuted, inkMain)
              PreviewCodeLine("43", "  val path = \"@MoreHub.kt\"", true, primary, inkMuted, inkMain)
              PreviewCodeLine("44", "  insertToChat(path)", true, primary, inkMuted, inkMain)
            }
            // Footer bar with @citation + insert button
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "@MoreHub.kt:43-44",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontFamily = FontFamily.Monospace),
                color = primary,
              )
              Surface(
                shape = RoundedCornerShape(999.dp),
                color = primary,
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                  Icon(Icons.Rounded.Visibility, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                  Text(
                    text = appString(R.string.tutorial_preview_files_eye),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                  )
                }
              }
            }
          }
        }
      }

      TutorialTopicId.TOKEN_QUOTA -> {
        // Authentic replica of PullMenuApiValueQuotaCard with diagonal Claude & GPT + blue Gemini water pools
        val claudeLeftColor = if (isDark) Color(0xFFF9DBC2) else Color(0xFFFDE6D4)
        val claudeRightColor = Color.White
        val geminiBg = if (isDark) Color(0xFFE5EEFF) else Color(0xFFEBF3FF)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
              Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF3DDB85)))
              Text(
                text = appString(R.string.api_quota_session_value_label),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                color = inkMuted,
              )
            }
            Text(
              text = "$1.84 ›",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace),
              color = inkMain,
            )
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Claude & GPT diagonal water-pool mini card
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = Color.Transparent,
              border = BorderStroke(0.9.dp, Color(0xFFE7A97C)),
              modifier = Modifier.weight(1f).height(58.dp),
            ) {
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .drawBehind {
                    val w = size.width
                    val h = size.height
                    val topX = w * 0.57f
                    val botX = w * 0.43f
                    val leftP = Path().apply {
                      moveTo(0f, 0f); lineTo(topX, 0f); lineTo(botX, h); lineTo(0f, h); close()
                    }
                    val rightP = Path().apply {
                      moveTo(topX, 0f); lineTo(w, 0f); lineTo(w, h); lineTo(botX, h); close()
                    }
                    drawPath(leftP, claudeLeftColor)
                    drawPath(rightP, claudeRightColor)
                    val waterY = h * 0.46f
                    clipPath(leftP) {
                      drawRect(Color(0xFFF97316).copy(alpha = 0.40f), topLeft = Offset(0f, waterY), size = Size(w, h - waterY))
                    }
                    clipPath(rightP) {
                      drawRect(Color(0xFF94A3B8).copy(alpha = 0.30f), topLeft = Offset(0f, waterY), size = Size(w, h - waterY))
                    }
                    drawLine(Color(0xFFD98B52).copy(alpha = 0.68f), Offset(topX, 0f), Offset(botX, h), strokeWidth = 1.dp.toPx())
                  }
                  .padding(horizontal = 6.dp, vertical = 5.dp),
              ) {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                      Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = Color(0xFFEA580C), modifier = Modifier.size(10.dp))
                      Text(appString(R.string.api_quota_claude_gpt), fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color(0xFF9A3412), maxLines = 1)
                    }
                    Text("72%", fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF9A3412))
                  }
                  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                    Text("1.4M", fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color(0xFF9A3412))
                    Text(appString(R.string.tutorial_preview_quota_5h), fontSize = 7.sp, color = Color(0xFF7C2D12), maxLines = 1, overflow = TextOverflow.Ellipsis)
                  }
                }
              }
            }

            // Gemini blue water-pool mini card
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = geminiBg,
              border = BorderStroke(0.9.dp, Color(0xFFBDD6FE)),
              modifier = Modifier.weight(1f).height(58.dp),
            ) {
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .drawBehind {
                    val waterY = size.height * 0.56f
                    drawRect(
                      color = Color(0xFF3B82F6).copy(alpha = 0.28f),
                      topLeft = Offset(0f, waterY),
                      size = Size(size.width, size.height - waterY),
                    )
                  }
                  .padding(horizontal = 6.dp, vertical = 5.dp),
              ) {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                      Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color(0xFF2563EB), modifier = Modifier.size(10.dp))
                      Text("Gemini", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E3A8A), maxLines = 1)
                    }
                    Text("58%", fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1D4ED8))
                  }
                  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                    Text("680K", fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color(0xFF1E3A8A))
                    Text(appString(R.string.tutorial_preview_quota_wk), fontSize = 7.sp, color = Color(0xFF1E40AF), maxLines = 1, overflow = TextOverflow.Ellipsis)
                  }
                }
              }
            }
          }

          Text(
            text = appString(R.string.tutorial_preview_quota_footer),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 8.5.sp),
            color = inkMuted,
          )
        }
      }

      TutorialTopicId.HUD_ALERTS -> {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
          // Notification banner mock
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = cardBg,
            border = BorderStroke(0.8.dp, cardBorder),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
              Surface(
                shape = CircleShape,
                color = primary.copy(alpha = 0.16f),
                modifier = Modifier.size(22.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = primary, modifier = Modifier.size(12.dp))
                }
              }
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "AntiLink · ${appString(R.string.tutorial_preview_hud_alerts)}",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                  color = inkMain,
                )
                Text(
                  text = appString(R.string.tutorial_preview_hud_footer),
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                  color = inkMuted,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }

          // Edge-docked right-side floating HUD capsule mock
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(34.dp),
            contentAlignment = Alignment.CenterEnd,
          ) {
            Surface(
              shape = RoundedCornerShape(topStart = 999.dp, bottomStart = 999.dp, topEnd = 4.dp, bottomEnd = 4.dp),
              color = if (isDark) Color(0xFF1A2232) else Color.White,
              border = BorderStroke(1.dp, if (isDark) Color(0x668CB8FF) else primary.copy(alpha = 0.45f)),
            ) {
              Row(
                modifier = Modifier.padding(start = 9.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF3DDB85)))
                Text(
                  text = appString(R.string.tutorial_preview_hud_chip),
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace),
                  color = inkMain,
                )
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(12.dp))
              }
            }
          }
        }
      }

      TutorialTopicId.PLUGINS_GLASS -> {
        Box(modifier = Modifier.fillMaxWidth()) {
          Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            PreviewPluginToggleRow(Icons.Rounded.WaterDrop, appString(R.string.tutorial_preview_plugins_lg), "License", true, primary, cardBg, cardBorder, inkMain, inkMuted)
            PreviewPluginToggleRow(Icons.Rounded.Translate, appString(R.string.tutorial_preview_plugins_tr), null, true, primary, cardBg, cardBorder, inkMain, inkMuted)
            // Specular Liquid Glass banner + space for mini FAB on bottom-right
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Box(
                modifier = Modifier
                  .weight(1f)
                  .height(22.dp)
                  .clip(RoundedCornerShape(8.dp))
                  .background(
                    Brush.horizontalGradient(
                      listOf(
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f),
                        primary.copy(alpha = 0.35f),
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f),
                      ),
                    ),
                  )
                  .border(0.8.dp, if (isDark) Color(0x66A8CCFF) else Color.White, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = appString(R.string.tutorial_preview_plugins_banner),
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                  color = inkMain,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.padding(horizontal = 6.dp),
                )
              }
              Surface(
                shape = CircleShape,
                color = primary,
                modifier = Modifier.size(24.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
              }
            }
          }
        }
      }

      TutorialTopicId.LEGACY_PYTHON -> {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = cardBg,
          border = BorderStroke(0.8.dp, cardBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_python_logo),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(22.dp),
              )
              Text(
                text = appString(R.string.tutorial_preview_py_footer),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 8.5.sp),
                color = inkMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              PreviewTinyPill("PIN / QR", primary.copy(alpha = 0.55f), primary)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFF3DDB85).copy(alpha = 0.12f),
                border = BorderStroke(0.8.dp, Color(0xFF3DDB85).copy(alpha = 0.45f)),
                modifier = Modifier.weight(1f),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF3DDB85), modifier = Modifier.size(12.dp))
                  Text(
                    text = appString(R.string.tutorial_preview_py_ok),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                    color = inkMain,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFFF59E0B).copy(alpha = 0.10f),
                border = BorderStroke(0.8.dp, Color(0xFFF59E0B).copy(alpha = 0.45f)),
                modifier = Modifier.weight(1f),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(Icons.Rounded.Close, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(12.dp))
                  Text(
                    text = appString(R.string.tutorial_preview_py_no),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                    color = inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PreviewMiniGridTile(
  icon: ImageVector,
  label: String,
  tint: Color,
  border: Color,
  inkMain: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = tint.copy(alpha = 0.08f),
    border = BorderStroke(0.7.dp, border),
    modifier = modifier,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(11.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Medium),
        color = inkMain,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun PreviewTinyPill(
  text: String,
  border: Color,
  textColor: Color,
) {
  Surface(
    shape = RoundedCornerShape(999.dp),
    color = Color.Transparent,
    border = BorderStroke(0.7.dp, border),
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
      color = textColor,
      maxLines = 1,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
    )
  }
}

@Composable
private fun PreviewStatusBadge(
  dotColor: Color,
  text: String,
) {
  Surface(
    shape = RoundedCornerShape(999.dp),
    color = dotColor.copy(alpha = 0.14f),
    border = BorderStroke(0.7.dp, dotColor.copy(alpha = 0.50f)),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(dotColor))
      Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.SemiBold),
        color = dotColor,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun PreviewMiniActionChip(
  icon: ImageVector,
  text: String,
  tint: Color,
) {
  Surface(
    shape = RoundedCornerShape(6.dp),
    color = tint.copy(alpha = 0.12f),
    border = BorderStroke(0.7.dp, tint.copy(alpha = 0.45f)),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(10.dp))
      Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Medium),
        color = tint,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun PreviewCodeLine(
  lineNo: String,
  code: String,
  selected: Boolean,
  primary: Color,
  inkMuted: Color,
  inkMain: Color,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .background(if (selected) primary.copy(alpha = 0.22f) else Color.Transparent)
      .padding(horizontal = 6.dp, vertical = 1.5.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Text(
      text = lineNo,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontFamily = FontFamily.Monospace),
      color = if (selected) primary else inkMuted.copy(alpha = 0.7f),
    )
    Text(
      text = code,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontFamily = FontFamily.Monospace),
      color = inkMain,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun PreviewPluginToggleRow(
  icon: ImageVector,
  title: String,
  badge: String?,
  enabled: Boolean,
  primary: Color,
  cardBg: Color,
  cardBorder: Color,
  inkMain: Color,
  inkMuted: Color,
) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = cardBg,
    border = BorderStroke(0.8.dp, cardBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(icon, contentDescription = null, tint = primary, modifier = Modifier.size(13.dp))
      Text(
        text = title,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
        color = inkMain,
        modifier = Modifier.weight(1f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (badge != null) {
        PreviewTinyPill(badge, cardBorder, inkMuted)
      }
      Box(
        modifier = Modifier
          .size(width = 24.dp, height = 13.dp)
          .clip(RoundedCornerShape(999.dp))
          .background(if (enabled) primary else inkMuted.copy(alpha = 0.3f))
          .padding(2.dp),
        contentAlignment = if (enabled) Alignment.CenterEnd else Alignment.CenterStart,
      ) {
        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(Color.White))
      }
    }
  }
}

@Composable
private fun ReferencedProjectCard(
  proj: ReferencedOpenSourceProject,
  onViewLicense: () -> Unit,
  onOpenGitHub: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
    border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)),
    modifier = modifier.heightIn(min = MIN_REF_CARD_HEIGHT),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 12.dp, vertical = 11.dp),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.Top,
        ) {
          Text(
            text = proj.displayName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
              .weight(1f)
              .padding(end = 8.dp),
          )
          AboutBadgePill(
            text = proj.spdx,
            tint = MaterialTheme.colorScheme.primary,
          )
        }
        Text(
          text = proj.copyrightHolder,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = proj.englishDescription,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(8.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AboutActionPillButton(
            icon = Icons.Rounded.Balance,
            label = "License",
            highlighted = false,
            onClick = onViewLicense,
          )
          AboutActionPillButton(
            icon = Icons.AutoMirrored.Rounded.OpenInNew,
            label = "GitHub",
            highlighted = true,
            onClick = onOpenGitHub,
          )
        }
      }
    }
  }
}
