package com.archeion.reader.ui.main

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.annotation.IdRes
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.archeion.reader.R
import com.archeion.reader.databinding.ActivityMainBinding
import com.archeion.reader.ui.library.LibraryFragment
import com.archeion.reader.ui.notes.NotesFragment
import com.archeion.reader.ui.settings.SettingsFragment

/** The app's home: Library, Notes and Settings tabs on the bookshelf bar. */
class MainActivity : AppCompatActivity(), ScreenHost {

    private class TabSpec(@IdRes val id: Int, val tag: String, val title: Int, val create: () -> Fragment)

    private val tabs = listOf(
        TabSpec(R.id.tab_library, "library", R.string.app_name) { LibraryFragment() },
        TabSpec(R.id.tab_notes, "notes", R.string.action_notes) { NotesFragment.newInstance() },
        TabSpec(R.id.tab_settings, "settings", R.string.settings_title) { SettingsFragment() },
    )

    private lateinit var binding: ActivityMainBinding
    private val subtitles = HashMap<String, CharSequence?>()
    private var current = R.id.tab_library

    /** Back from Notes or Settings returns to the Library before leaving the app. */
    private val backToLibrary = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = selectTab(R.id.tab_library)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        onBackPressedDispatcher.addCallback(this, backToLibrary)

        binding.navBar.setItems(
            listOf(
                ShelfNavBar.Item(R.id.tab_library, R.drawable.ic_library, R.string.tab_library),
                ShelfNavBar.Item(R.id.tab_notes, R.drawable.ic_note, R.string.action_notes),
                ShelfNavBar.Item(R.id.tab_settings, R.drawable.ic_settings, R.string.settings_title),
            ),
        )
        binding.navBar.setOnItemSelected(::showTab)

        // Restored after rotation or a theme switch, so the same tab stays open.
        val restored = savedInstanceState?.getInt(KEY_TAB, R.id.tab_library) ?: R.id.tab_library
        showTab(restored)
        binding.navBar.select(restored, animate = false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TAB, current)
    }

    private fun selectTab(@IdRes id: Int) {
        binding.navBar.select(id)
        showTab(id)
    }

    /** Tabs are kept alive and only shown or hidden, so each keeps its scroll position. */
    private fun showTab(@IdRes id: Int) {
        val spec = tabs.firstOrNull { it.id == id } ?: tabs.first()
        current = spec.id
        val fm = supportFragmentManager
        val transaction = fm.beginTransaction().setReorderingAllowed(true)
        for (tab in tabs) {
            val existing = fm.findFragmentByTag(tab.tag)
            when {
                tab === spec && existing == null -> transaction.add(R.id.tabContainer, tab.create(), tab.tag)
                tab === spec -> transaction.show(existing!!)
                existing != null -> transaction.hide(existing)
            }
        }
        transaction.commit()
        setTitle(spec.title)
        supportActionBar?.subtitle = subtitles[spec.tag]
        backToLibrary.isEnabled = spec.id != R.id.tab_library
    }

    override fun onScreenSubtitle(screen: Fragment, subtitle: CharSequence?) {
        val tag = screen.tag ?: return
        subtitles[tag] = subtitle
        if (tabs.firstOrNull { it.id == current }?.tag == tag) supportActionBar?.subtitle = subtitle
    }

    private companion object {
        const val KEY_TAB = "tab"
    }
}
