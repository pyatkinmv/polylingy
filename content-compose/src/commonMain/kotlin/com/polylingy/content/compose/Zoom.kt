package com.polylingy.content.compose

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.polylingy.content.Image as ContentImage

/** A picture that opens on a click: a hand over it, a little larger and an outline in the accent while pointed at. [onOpen] shows it whole. */
internal fun Modifier.zoomable(alt: String, onOpen: () -> Unit): Modifier = composed {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (hovered) 1.03f else 1f)
    val shape = RoundedCornerShape(12.dp)
    Modifier
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .hoverable(hover)
        .pointerHoverIcon(PointerIcon.Hand)
        .border(2.dp, if (hovered) colors.accent else Color.Transparent, shape)
        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "Open the picture: $alt", onClick = onOpen)
}

/** The picture whole, centred over the window on a dark veil; its caption under it. A click anywhere, Esc or the cross closes it. */
@Composable
internal fun ImageViewer(bitmap: ImageBitmap, image: ContentImage, onClose: () -> Unit) {
    Popup(alignment = Alignment.Center, onDismissRequest = onClose, properties = PopupProperties(focusable = true, dismissOnBackPress = true, dismissOnClickOutside = false)) {
      // The popup is a layer of its own: its texts must not register with the selection of the page below.
      DisableSelection {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.88f)).semantics { contentDescription = "Picture, full size" }
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        ) {
            Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(bitmap, contentDescription = image.alt, modifier = Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Fit)
                image.caption?.let {
                    InlineText(it, style = MaterialTheme.typography.bodyMedium.copy(color = Color.White))
                }
            }
            Text(
                "✕", Modifier.align(Alignment.TopEnd).padding(16.dp).clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "Close", onClick = onClose).padding(8.dp)
                    .semantics { contentDescription = "Close" },
                color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge,
            )
        }
      }
    }
}
