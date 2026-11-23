package com.notedown.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.notedown.R
import com.notedown.data.CleanupProfileIcon

internal val CleanupProfileIcon.label: String get() = when (this) {
    CleanupProfileIcon.CLEANUP -> "Cleanup"
    CleanupProfileIcon.LIST -> "List"
    CleanupProfileIcon.CHECKLIST -> "Checklist"
    CleanupProfileIcon.NOTE -> "Note"
    CleanupProfileIcon.EMAIL -> "Email"
    CleanupProfileIcon.CHAT -> "Chat"
    CleanupProfileIcon.CODE -> "Code"
    CleanupProfileIcon.TRANSLATE -> "Translate"
}

@get:DrawableRes
internal val CleanupProfileIcon.drawableResource: Int get() = when (this) {
    CleanupProfileIcon.CLEANUP -> R.drawable.ic_profile_cleanup
    CleanupProfileIcon.LIST -> R.drawable.ic_profile_list
    CleanupProfileIcon.CHECKLIST -> R.drawable.ic_profile_checklist
    CleanupProfileIcon.NOTE -> R.drawable.ic_profile_note
    CleanupProfileIcon.EMAIL -> R.drawable.ic_profile_email
    CleanupProfileIcon.CHAT -> R.drawable.ic_profile_chat
    CleanupProfileIcon.CODE -> R.drawable.ic_profile_code
    CleanupProfileIcon.TRANSLATE -> R.drawable.ic_profile_translate
}

@Composable
internal fun CleanupProfileIconPicker(selected: CleanupProfileIcon, change: (CleanupProfileIcon) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Profile icon", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        FlowRow(Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CleanupProfileIcon.entries.forEach { icon ->
                val active = icon == selected
                Surface(
                    selected = active, onClick = { change(icon) },
                    modifier = Modifier.size(48.dp).semantics { contentDescription = icon.label },
                    shape = MaterialTheme.shapes.small,
                    color = if (active) colors.inverseSurface else colors.surface,
                    contentColor = if (active) colors.inverseOnSurface else colors.onSurface,
                    border = BorderStroke(1.dp, if (active) colors.inverseSurface else colors.outlineVariant)
                ) {
                    Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                        Icon(painterResource(icon.drawableResource), null, Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}
