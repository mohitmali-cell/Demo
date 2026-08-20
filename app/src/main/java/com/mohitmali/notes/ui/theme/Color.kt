package com.mohitmali.notes.ui.theme

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.mohitmali.notes.R

val Amber40 = Color(0xFFB25E00)
val Amber80 = Color(0xFFFFB74D)
val AmberContainerLight = Color(0xFFFFE0B2)
val AmberContainerDark = Color(0xFF7A4A00)

val NeutralBackgroundLight = Color(0xFFFFFBF6)
val NeutralBackgroundDark = Color(0xFF1E1B16)
val NeutralSurfaceLight = Color(0xFFFFFFFF)
val NeutralSurfaceDark = Color(0xFF2A2621)

/** Palette offered for note colors (Settings/editor color picker). */
val NoteColorPalette = listOf(
    "#FFFFFF", // default / none
    "#FFCDD2", // red
    "#FFE0B2", // orange
    "#FFF9C4", // yellow
    "#C8E6C9", // green
    "#B3E5FC", // blue
    "#D1C4E9", // purple
    "#F8BBD0", // pink
)

/** Content-description labels for [NoteColorPalette], in the same order, for TalkBack. */
@StringRes
val NoteColorNameRes: List<Int> = listOf(
    R.string.color_none,
    R.string.color_red,
    R.string.color_orange,
    R.string.color_yellow,
    R.string.color_green,
    R.string.color_blue,
    R.string.color_purple,
    R.string.color_pink,
)
