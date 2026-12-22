package app.btchess.data

import android.content.Context
import android.os.Build

/** The player's saved choices. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("btchess", Context.MODE_PRIVATE)

    var name: String
        get() = prefs.getString("name", null) ?: Build.MODEL.orEmpty().take(18)
        set(v) = prefs.edit().putString("name", v).apply()

    var sound: Boolean
        get() = prefs.getBoolean("sound", true)
        set(v) = prefs.edit().putBoolean("sound", v).apply()

    var vibrate: Boolean
        get() = prefs.getBoolean("vibrate", true)
        set(v) = prefs.edit().putBoolean("vibrate", v).apply()

    /** 0 white, 1 black, 2 random. */
    var color: Int
        get() = prefs.getInt("color", 2)
        set(v) = prefs.edit().putInt("color", v).apply()

    var minutes: Int
        get() = prefs.getInt("minutes", 0)
        set(v) = prefs.edit().putInt("minutes", v).apply()

    var increment: Int
        get() = prefs.getInt("inc", 0)
        set(v) = prefs.edit().putInt("inc", v).apply()

    var autoFlip: Boolean
        get() = prefs.getBoolean("flip", true)
        set(v) = prefs.edit().putBoolean("flip", v).apply()
}
