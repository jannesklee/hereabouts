package de.jannesklee.hereabouts.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.annotation.RawRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.jannesklee.hereabouts.R

// Keep in sync with gradle/libs.versions.toml
private const val MAPLIBRE_VERSION = "13.8.0"

/** Library names are proper nouns; the versions match gradle/libs.versions.toml. */
private data class Library(val name: String, val holder: String)

private val apacheLibraries = listOf(
    Library("Jetpack Compose (androidx.compose)", "The Android Open Source Project"),
    Library("AndroidX Activity 1.13.0", "The Android Open Source Project"),
    Library("Kotlin standard library 2.4.21", "JetBrains s.r.o. and the Kotlin Foundation"),
    Library("kotlinx.coroutines 1.11.0", "JetBrains s.r.o. and the Kotlin Foundation"),
    Library("OkHttp and Okio (bundled by MapLibre)", "Square, Inc."),
    Library("Gson (bundled by MapLibre)", "Google LLC"),
    Library("Timber (bundled by MapLibre)", "Jake Wharton"),
)

/**
 * The open-source notices of the libraries in the APK. MapLibre's BSD-2-Clause
 * license requires its copyright notice and license text in the documentation
 * or other materials of a binary distribution, so they are shown here in the
 * app; the exact texts ship as res/raw files. Reachable from the header of
 * both home screens and from the setup screen, so it can be read before
 * logging in.
 */
@Composable
fun LegalNoticesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val maplibreLicense = remember { context.rawText(R.raw.maplibre_bsd_2_clause) }
    val apacheLicense = remember { context.rawText(R.raw.apache_2_0) }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            Surface(color = HeaderBlue, contentColor = Color.White) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .statusBarsPadding()
                        .fillMaxWidth()
                        .height(60.dp)
                        .padding(horizontal = 4.dp),
                ) {
                    IconButton(onClick = onBack) {
                        Icon(AppIcons.Back, contentDescription = stringResource(R.string.back))
                    }
                    Text(
                        stringResource(R.string.legal_notices),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Text(stringResource(R.string.legal_notices_intro), style = MaterialTheme.typography.bodyMedium)

            SectionLabel(stringResource(R.string.legal_notices_maplibre), Modifier.padding(top = 24.dp))
            Text(
                "Version $MAPLIBRE_VERSION · org.maplibre.gl:android-sdk-opengl · BSD 2-Clause License",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LicenseText(maplibreLicense)

            SectionLabel(stringResource(R.string.legal_notices_apache), Modifier.padding(top = 24.dp))
            apacheLibraries.forEach { library ->
                Text(
                    "• ${library.name} — ${library.holder}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            LicenseText(apacheLicense)

            SectionLabel(stringResource(R.string.legal_notices_map_data), Modifier.padding(top = 24.dp))
            Text(stringResource(R.string.legal_notices_osm), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun LicenseText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier.padding(top = 8.dp),
    )
}

private fun Context.rawText(@RawRes id: Int): String =
    resources.openRawResource(id).bufferedReader().use { it.readText() }
