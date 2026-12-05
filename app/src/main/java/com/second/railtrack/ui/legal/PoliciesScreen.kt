@file:OptIn(ExperimentalMaterial3Api::class)

package com.second.railtrack.ui.legal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

import com.second.railtrack.R
import com.second.railtrack.ui.common.PnrBackButton
import com.second.railtrack.ui.theme.RailTrackAccentSurface
import com.second.railtrack.ui.theme.ThemeText as Text

@Composable
fun PoliciesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current

    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = scheme.onBackground,

        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Policies & Legal",
                        color = scheme.onBackground,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    PnrBackButton(onClick = onBack)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                    titleContentColor = scheme.onBackground,
                    navigationIconContentColor =
                        scheme.onBackground
                )
            )
        }
    ) { padding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),

            verticalArrangement =
                Arrangement.spacedBy(14.dp)
        ) {

            RailTrackAccentSurface(
                modifier = Modifier.fillMaxWidth(),
                backgroundColor = scheme.primaryContainer,
                foregroundColor = scheme.onPrimaryContainer,
                shape = RoundedCornerShape(22.dp),
                strength = 1.10f
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement =
                        Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style =
                            MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onPrimaryContainer
                    )

                    Text(
                        text = "Privacy, transparency and " +
                                "responsible railway information",
                        style =
                            MaterialTheme.typography.bodyMedium,
                        color = scheme.onPrimaryContainer
                    )

                    Text(
                        text = "Last updated 5 December 2026",
                        style =
                            MaterialTheme.typography.labelSmall,
                        color = scheme.onPrimaryContainer
                    )
                }
            }

            LegalSectionCard(
                title = "Privacy",
                paragraphs = listOf(
                    "RailTrack uses its bundled directory to suggest station names, station codes, train names and train numbers.",
                    "Train searches and refreshes can send train numbers, station codes and journey dates over HTTPS to the configured Cloudflare Worker. The Worker may serve cached results or request railway data from RailKit. These services can receive request metadata such as IP addresses.",
                    "RailTrack keeps recent searches, appearance preferences and cached railway results on the device. Clearing RailTrack's app data removes these local records. Android may include eligible app data in backups or device transfers."
                )
            )

            LegalSectionCard(
                title = "Railway information",
                paragraphs = listOf(
                    "RailTrack is an independent app. Check official Indian Railways information before making travel decisions. Schedules, platform information and live positions can change."
                )
            )

            LegalActionCard(
                title = "Report a bug",
                description = "GitHub issues are public. Keep personal or journey details out of reports.",
                onClick = { uriHandler.openUri("https://github.com/ridamranjan/RailTrack/issues") }
            )

            LegalActionCard(
                title = "License and data attribution",
                description = "View the app license and railway data sources on GitHub.",
                onClick = { uriHandler.openUri("https://github.com/ridamranjan/RailTrack#data-and-license") }
            )

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun LegalSectionCard(
    title: String,
    paragraphs: List<String>
) {
    val scheme = MaterialTheme.colorScheme

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),

        colors = CardDefaults.cardColors(
            containerColor = scheme.surfaceContainerLow,
            contentColor = scheme.onSurface
        ),

        border = BorderStroke(
            1.dp,
            scheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement =
                Arrangement.spacedBy(11.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface
            )

            paragraphs.forEach { paragraph ->
                Text(
                    text = paragraph,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LegalActionCard(
    title: String,
    description: String,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),

        colors = CardDefaults.cardColors(
            containerColor = scheme.secondaryContainer,
            contentColor = scheme.onSecondaryContainer
        )
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement =
                    Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSecondaryContainer
                )

                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSecondaryContainer
                )
            }

            Text(
                text = "↗",
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSecondaryContainer
            )
        }
    }
}