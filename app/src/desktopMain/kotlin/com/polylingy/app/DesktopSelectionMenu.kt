package com.polylingy.app

import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ContextMenuState
import androidx.compose.foundation.text.TextContextMenu
import androidx.compose.foundation.text.TextContextMenuArea
import androidx.compose.foundation.text.LocalTextContextMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.polylingy.app.ai.SelectionMenu
import com.polylingy.client.AiLimits

/**
 * The right-click menu of selected text with "Make a topic" under "Copy". Text fields keep the platform's own menu (cut, copy, paste, select all):
 * only a selection that cannot be edited gets the new item, and only when it is long enough to make a topic of. The menu holds plain text,
 * so the item is marked with a sparkle and "AI" in its words.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
object DesktopSelectionMenu : SelectionMenu {
    @Composable
    override fun Provide(onMake: ((String) -> Unit)?, content: @Composable () -> Unit) {
        if (onMake == null) return content()
        CompositionLocalProvider(LocalTextContextMenu provides TopicTextContextMenu(onMake)) { content() }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private class TopicTextContextMenu(private val onMake: (String) -> Unit) : TextContextMenu {
    @Composable
    override fun Area(textManager: TextContextMenu.TextManager, state: ContextMenuState, content: @Composable () -> Unit) {
        TextContextMenuArea(textManager, { items(textManager) }, state, content)
    }

    private fun item(label: String, action: TextContextMenu.Action?) = action?.let { ContextMenuItem(label, it.enabled, it.execute) }

    private fun items(t: TextContextMenu.TextManager): List<ContextMenuItem> {
        // Cut and paste exist only where the text can be edited: there the menu stays the platform's own.
        val editable = t.cut != null || t.paste != null
        if (editable) return listOfNotNull(item("Cut", t.cut), item("Copy", t.copy), item("Paste", t.paste), item("Select all", t.selectAll))
        val selected = t.selectedText.text.trim()
        return listOfNotNull(
            item("Copy", t.copy),
            if (selected.length >= AiLimits.MIN_SELECTION) ContextMenuItem("✦ Make a topic  · AI") { onMake(selected) } else null,
        )
    }
}
