package dev.hyperqcy

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import dev.hyperqcy.designsystem.i18n.UiLanguage
import dev.hyperqcy.designsystem.i18n.translate
import dev.hyperqcy.monitor.HeadsetSurfaces

/**
 * Keeps the headset session for the whole process.
 *
 * The session used to belong to the activity, so closing the app from the recents list ended
 * it. The notification, the Quick Settings tile, the widget and the companion service all need
 * it without a screen, so its owner lives here and every one of them asks for the same one.
 */
class HyperQcyApplication : Application(), ViewModelStoreOwner {

    override val viewModelStore = ViewModelStore()

    private var created: MainViewModel? = null

    /**
     * The session owner, created on first use. Creating it also starts connecting to the
     * remembered headset, so code that only wants to show something uses [headsetOrNull].
     */
    val headset: MainViewModel
        get() = created ?: ViewModelProvider(
            this,
            ViewModelProvider.AndroidViewModelFactory.getInstance(this),
        )[MainViewModel::class.java].also {
            created = it
            HeadsetSurfaces.attach(this, it)
        }

    /** The session owner when something already needed it, without starting a connection. */
    val headsetOrNull: MainViewModel? get() = created
}

/** The process-wide session owner; call on the main thread. */
val Context.headset: MainViewModel get() = (applicationContext as HyperQcyApplication).headset

val Context.headsetOrNull: MainViewModel?
    get() = (applicationContext as? HyperQcyApplication)?.headsetOrNull

/**
 * [english] in the language chosen in the app, for text that is shown outside its screen:
 * notifications, the tile and the widget. The phone's language decides when none was chosen.
 */
fun Context.appText(english: String): String {
    val stored = getSharedPreferences(AppearanceStore.PREFERENCES, Context.MODE_PRIVATE)
        .getString(AppearanceStore.KEY_UI_LANGUAGE, null)
    val system = resources.configuration.locales[0]?.language.orEmpty()
    return translate(english, UiLanguage.fromStored(stored), system)
}
