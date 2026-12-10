package com.jondude.lifeos.ui

import kotlinx.coroutines.flow.MutableStateFlow

/** Asks the app to switch tabs from anywhere (the guide, a face). MainActivity follows it and clears it. */
object Nav {
    val tab = MutableStateFlow<Int?>(null)
}
