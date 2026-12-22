package com.archeion.reader.ui.notes

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.archeion.reader.ArcheionApp
import com.archeion.reader.R
import com.archeion.reader.domain.Highlight
import com.archeion.reader.ui.main.ScreenHost
import com.archeion.reader.ui.reader.web.WebReaderActivity
import kotlinx.coroutines.launch

/**
 * One book's notes, opened from its reader. "Show in book" hands the note back so the
 * reader that opened this jumps to it.
 */
class NotesActivity : AppCompatActivity(), ScreenHost, NotesFragment.Host {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(FrameLayout(this).apply { id = R.id.screenContainer })
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val bookId = intent.getLongExtra(EXTRA_BOOK_ID, -1)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.screenContainer, NotesFragment.newInstance(bookId))
                .commit()
        }
        setTitle(R.string.action_notes)
        lifecycleScope.launch {
            (application as ArcheionApp).container.books.get(bookId)?.let {
                title = getString(R.string.notes_title_book, it.title)
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    override fun onScreenSubtitle(screen: Fragment, subtitle: CharSequence?) {
        supportActionBar?.subtitle = subtitle
    }

    override fun onShowNote(highlight: Highlight) {
        setResult(Activity.RESULT_OK, Intent().putExtra(WebReaderActivity.EXTRA_HIGHLIGHT_ID, highlight.id))
        finish()
    }

    companion object {
        private const val EXTRA_BOOK_ID = "notes_book_id"

        fun intent(context: Context, bookId: Long): Intent =
            Intent(context, NotesActivity::class.java).putExtra(EXTRA_BOOK_ID, bookId)
    }
}
