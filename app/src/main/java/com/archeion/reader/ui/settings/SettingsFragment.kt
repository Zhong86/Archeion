package com.archeion.reader.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import com.archeion.reader.ArcheionApp
import com.archeion.reader.R
import com.archeion.reader.databinding.FragmentSettingsBinding
import com.archeion.reader.ui.reader.ReaderDialogs

/** The Settings tab: app theme, reading defaults and about. */
class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private val container by lazy { (requireActivity().application as ArcheionApp).container }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val modes = mapOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM to R.id.appThemeSystem,
            AppCompatDelegate.MODE_NIGHT_NO to R.id.appThemeLight,
            AppCompatDelegate.MODE_NIGHT_YES to R.id.appThemeDark,
        )
        binding.appThemeGroup.check(modes[container.appTheme.mode] ?: R.id.appThemeSystem)
        binding.appThemeGroup.setOnCheckedStateChangeListener { _, ids ->
            val mode = modes.entries.firstOrNull { it.value in ids }?.key ?: return@setOnCheckedStateChangeListener
            container.appTheme.setMode(mode)
        }

        // The section heading already names this card, so the sheet's own title isn't needed.
        binding.readingSettings.sheetTitle.visibility = View.GONE
        ReaderDialogs.bindSettings(binding.readingSettings, container.readerSettings)

        val version = runCatching {
            requireContext().packageManager.getPackageInfo(requireContext().packageName, 0).versionName
        }.getOrNull()
        binding.version.text = getString(R.string.settings_version, version ?: "?")
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
