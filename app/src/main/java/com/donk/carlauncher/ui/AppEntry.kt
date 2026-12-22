package com.donk.carlauncher.ui

import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable

/**
 * One entry in the all-apps grid: either a real app ([resolveInfo] set) or a
 * launcher shortcut such as the tile gallery ([resolveInfo] null).
 */
data class AppEntry(
    val key: String,
    val label: String,
    val icon: Drawable?,
    val resolveInfo: ResolveInfo? = null
)
