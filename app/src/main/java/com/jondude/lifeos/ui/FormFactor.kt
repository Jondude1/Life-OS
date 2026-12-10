package com.jondude.lifeos.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

/**
 * Phone or tablet, worked out from the screen itself (its smallest width), so the app shapes itself
 * for the device it's on without a setting. Wide means there's room for two columns side by side.
 */
enum class Form { PHONE, TABLET }

object FormFactor {
    /** Android's own line between phones and tablets: 600dp on the shortest side. */
    const val TABLET_MIN_DP = 600
    const val WIDE_MIN_DP = 840

    fun of(c: Configuration): Form = if (c.smallestScreenWidthDp >= TABLET_MIN_DP) Form.TABLET else Form.PHONE
    fun wide(c: Configuration): Boolean = c.screenWidthDp >= WIDE_MIN_DP

    /** Set by MainActivity so Atlas knows which screen it's building faces for. */
    @Volatile var current: Form = Form.PHONE
    @Volatile var currentWide: Boolean = false

    fun describe(): String = when {
        current == Form.TABLET && currentWide -> "Jon is on his tablet, held wide: there's room for two columns, so a face can hold more blocks side by side."
        current == Form.TABLET -> "Jon is on his tablet: a roomy screen, so a face can hold a few more blocks."
        else -> "Jon is on his phone: keep faces tight, the most useful block first."
    }
}

@Composable
fun form(): Form = FormFactor.of(LocalConfiguration.current)

@Composable
fun wide(): Boolean = FormFactor.wide(LocalConfiguration.current)
