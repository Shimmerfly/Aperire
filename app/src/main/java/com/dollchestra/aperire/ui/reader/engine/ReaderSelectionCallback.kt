package com.dollchestra.aperire.ui.reader.engine

import android.graphics.Rect
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import com.dollchestra.aperire.R

enum class ReaderSelectionAction(val label: Int) {
    Footnote(R.string.reader_selection_add_footnote),
    ReadAloud(R.string.reader_selection_read_aloud),
    Search(R.string.reader_selection_search)
}

internal class ReaderSelectionCallback(
    private val delegate: ActionMode.Callback,
    private val onAction: (ReaderSelectionAction) -> Unit
) : ActionMode.Callback2() {
    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
        if (!delegate.onCreateActionMode(mode, menu)) return false
        addReaderActions(menu)
        return true
    }

    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
        val changed = delegate.onPrepareActionMode(mode, menu)
        return addReaderActions(menu) || changed
    }

    private fun addReaderActions(menu: Menu): Boolean {
        var added = false
        for (action in ReaderSelectionAction.entries) {
            if (menu.findItem(action.label) != null) continue
            menu.add(Menu.NONE, action.label, Menu.CATEGORY_SECONDARY, action.label)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
            added = true
        }
        return added
    }

    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
        val action = ReaderSelectionAction.entries.firstOrNull { it.label == item.itemId }
            ?: return delegate.onActionItemClicked(mode, item)
        onAction(action)
        mode.finish()
        return true
    }

    override fun onDestroyActionMode(mode: ActionMode) = delegate.onDestroyActionMode(mode)

    override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
        if (delegate is ActionMode.Callback2) {
            delegate.onGetContentRect(mode, view, outRect)
        } else {
            super.onGetContentRect(mode, view, outRect)
        }
    }
}
