package com.embel.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.embel.android.data.AttachedPicture
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type

/** The pictures waiting in a prompt or reply box, each with a button to take it out again. */
@Composable
fun AttachmentChips(pictures: List<AttachedPicture>, enabled: Boolean = true, onRemove: (AttachedPicture) -> Unit) {
    if (pictures.isEmpty()) return
    Row(
        Modifier
            .horizontalScroll(rememberScrollState())
            .padding(start = Space.s2, end = Space.s2, top = Space.s2)
            .semantics { contentDescription = "Attached files" },
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        pictures.forEach { picture ->
            Row(
                Modifier.background(Palette.bgSunken, EmbelShapes.control).padding(start = Space.s2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s1),
            ) {
                Icon(Icons.Outlined.Image, contentDescription = null, tint = Palette.textMuted, modifier = Modifier.size(14.dp))
                Text(
                    picture.name,
                    style = Type.small,
                    color = Palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp),
                )
                Box(
                    Modifier
                        .size(36.dp)
                        .clickable(enabled = enabled, role = Role.Button) { onRemove(picture) }
                        .semantics { contentDescription = "Remove ${picture.name}" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = null, tint = Palette.textMuted, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}
