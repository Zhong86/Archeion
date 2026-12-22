package com.archeion.reader.ui.main

import androidx.fragment.app.Fragment

/** Implemented by activities that show a screen fragment under their action bar. */
interface ScreenHost {
    /** A screen reports the line under its title, such as "3 books". */
    fun onScreenSubtitle(screen: Fragment, subtitle: CharSequence?)
}
