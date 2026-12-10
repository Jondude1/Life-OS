package com.jondude.lifeos.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.jondude.lifeos.make.FaceOps
import kotlinx.coroutines.flow.MutableStateFlow

/** Gets around the app from anywhere (the guide, a face, a shortcut). There are no tabs: everything opens as a face. */
object Nav {
    /** Opens one of the app's screens ("life", "career", "hub", "systems") as a face over the front door. */
    fun open(name: String) = FaceOps.openScreen(name)

    /** Which part of Hub to show when it next opens ("made" for the library of faces). Hub reads it and clears it. */
    val hubView = MutableStateFlow<String?>(null)
}

/**
 * Draws one of the app's screens by name, with a way to close it. MainActivity provides it, because the screens
 * need things only the activity has (permissions, the Google sign-in).
 */
val LocalScreens = staticCompositionLocalOf<@Composable (String, () -> Unit) -> Unit> {
    { name, _ -> Body("The $name screen isn't available here.", Holo.text2, 15) }
}
