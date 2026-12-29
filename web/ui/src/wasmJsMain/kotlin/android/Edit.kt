@file:Suppress("ktlint:standard:package-name")

package androidx.core.content

import android.content.SharedPreferences

fun SharedPreferences.edit(changes: SharedPreferences.() -> Unit) = changes()
