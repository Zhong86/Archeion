package com.archeion.reader.ui.reader

import android.content.Context
import android.view.LayoutInflater
import android.widget.Toast
import com.archeion.reader.R
import com.archeion.reader.data.prefs.ReaderSettingsStore
import com.archeion.reader.databinding.DialogReaderSettingsBinding
import com.archeion.reader.domain.Bookmark
import com.archeion.reader.domain.Highlight
import com.archeion.reader.domain.ReaderMargin
import com.archeion.reader.domain.ReaderSettings
import com.archeion.reader.domain.ReaderTheme
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Dialogs shared by the PDF and web readers. */
object ReaderDialogs {

    fun bookmarks(
        context: Context,
        bookmarks: List<Bookmark>,
        onOpen: (Bookmark) -> Unit,
        onDelete: (Bookmark) -> Unit,
    ) {
        if (bookmarks.isEmpty()) {
            Toast.makeText(context, R.string.no_bookmarks, Toast.LENGTH_SHORT).show()
            return
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.action_bookmarks)
            .setItems(bookmarks.map { it.label }.toTypedArray()) { _, which ->
                val bookmark = bookmarks[which]
                MaterialAlertDialogBuilder(context)
                    .setTitle(bookmark.label)
                    .setPositiveButton(R.string.go_to) { _, _ -> onOpen(bookmark) }
                    .setNegativeButton(R.string.delete) { _, _ -> onDelete(bookmark) }
                    .setNeutralButton(R.string.cancel, null)
                    .show()
            }
            .show()
    }

    fun highlights(context: Context, highlights: List<Highlight>, onOpen: (Highlight) -> Unit) {
        if (highlights.isEmpty()) {
            Toast.makeText(context, R.string.no_highlights, Toast.LENGTH_SHORT).show()
            return
        }
        val labels = highlights.map { snippet(it.text) }.toTypedArray()
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.action_highlights)
            .setItems(labels) { _, which -> onOpen(highlights[which]) }
            .show()
    }

    fun confirmRemoveHighlight(context: Context, highlight: Highlight, onRemove: () -> Unit) {
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.remove_highlight)
            .setMessage(snippet(highlight.text))
            .setPositiveButton(R.string.delete_confirm) { _, _ -> onRemove() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** A bottom sheet over the page: settings apply as they change, so you see the result live. */
    fun settings(context: Context, store: ReaderSettingsStore) {
        val binding = DialogReaderSettingsBinding.inflate(LayoutInflater.from(context))
        val themeIds = mapOf(
            ReaderTheme.ORIGINAL to R.id.themeOriginal,
            ReaderTheme.LIGHT to R.id.themeLight,
            ReaderTheme.SEPIA to R.id.themeSepia,
            ReaderTheme.DARK to R.id.themeDark,
        )
        val marginIds = mapOf(
            ReaderMargin.NARROW to R.id.marginNarrow,
            ReaderMargin.NORMAL to R.id.marginNormal,
            ReaderMargin.WIDE to R.id.marginWide,
        )

        fun render(settings: ReaderSettings) {
            binding.fontValue.text = context.getString(R.string.percent, settings.fontScale)
        }
        val initial = store.settings.value
        render(initial)
        binding.themeGroup.check(themeIds.getValue(initial.theme))
        binding.marginGroup.check(marginIds.getValue(initial.margin))

        binding.fontSmaller.setOnClickListener {
            store.update { it.copy(fontScale = it.fontScale - ReaderSettings.FONT_SCALE_STEP) }
            render(store.settings.value)
        }
        binding.fontLarger.setOnClickListener {
            store.update { it.copy(fontScale = it.fontScale + ReaderSettings.FONT_SCALE_STEP) }
            render(store.settings.value)
        }
        binding.themeGroup.setOnCheckedStateChangeListener { _, ids ->
            val theme = themeIds.entries.firstOrNull { it.value in ids }?.key ?: return@setOnCheckedStateChangeListener
            store.update { it.copy(theme = theme) }
        }
        binding.marginGroup.setOnCheckedStateChangeListener { _, ids ->
            val margin = marginIds.entries.firstOrNull { it.value in ids }?.key ?: return@setOnCheckedStateChangeListener
            store.update { it.copy(margin = margin) }
        }

        BottomSheetDialog(context).apply {
            setContentView(binding.root)
            show()
        }
    }

    private fun snippet(text: String): String {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        return if (clean.length > 140) clean.take(140) + "…" else clean
    }
}
