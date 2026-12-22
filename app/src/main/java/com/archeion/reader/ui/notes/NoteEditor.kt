package com.archeion.reader.ui.notes

import android.content.Context
import android.view.LayoutInflater
import android.view.WindowManager
import com.archeion.reader.R
import com.archeion.reader.databinding.SheetNoteEditorBinding
import com.archeion.reader.domain.Highlight
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * The note editor, shared by the reader and the Notes page: the highlighted passage, a note
 * field, and Save / Delete. Saving an empty note keeps the highlight but removes its note.
 */
object NoteEditor {

    fun show(
        context: Context,
        highlight: Highlight,
        location: String?,
        onSave: (String) -> Unit,
        onDelete: () -> Unit,
    ) {
        val binding = SheetNoteEditorBinding.inflate(LayoutInflater.from(context))
        binding.sheetTitle.setText(if (highlight.hasNote) R.string.note_edit_title else R.string.note_add_title)
        binding.location.text = location
        binding.location.visibility = if (location.isNullOrBlank()) android.view.View.GONE else android.view.View.VISIBLE
        binding.quote.text = highlight.text.replace(Regex("\\s+"), " ").trim()
        binding.noteInput.setText(highlight.note.orEmpty())
        binding.noteInput.setSelection(binding.noteInput.text?.length ?: 0)

        val dialog = BottomSheetDialog(context)
        dialog.setContentView(binding.root)
        // Keep the field above the keyboard, and open fully so nothing is hidden behind it.
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true

        binding.save.setOnClickListener {
            onSave(binding.noteInput.text?.toString().orEmpty())
            dialog.dismiss()
        }
        binding.cancel.setOnClickListener { dialog.dismiss() }
        binding.delete.setOnClickListener {
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.note_delete_title)
                .setMessage(R.string.note_delete_message)
                .setPositiveButton(R.string.delete) { _, _ ->
                    onDelete()
                    dialog.dismiss()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
        dialog.setOnShowListener {
            if (!highlight.hasNote) binding.noteInput.requestFocus()
        }
        dialog.show()
    }
}
