package com.notedown.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.notedown.R

internal enum class AppTab { Recordings, Scratchpad, Settings }

@Composable
internal fun DictationNavigationBar(destination: AppTab, navigate: (AppTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surface) {
        Column(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().selectableGroup().padding(vertical = 6.dp)) {
                AppTab.entries.forEach { tab ->
                    val selected = tab == destination
                    val color = if (selected) colors.onSurface else colors.onSurfaceVariant
                    Column(
                        Modifier.weight(1f).heightIn(min = 52.dp)
                            .selectable(selected, role = Role.Tab, onClick = { navigate(tab) })
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
                    ) {
                        Icon(painterResource(when (tab) {
                            AppTab.Recordings -> R.drawable.ic_nav_recordings
                            AppTab.Scratchpad -> R.drawable.ic_nav_scratchpad
                            AppTab.Settings -> R.drawable.ic_nav_settings
                        }), null, Modifier.size(22.dp), tint = color)
                        Text(tab.name, color = color, style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
    }
}
