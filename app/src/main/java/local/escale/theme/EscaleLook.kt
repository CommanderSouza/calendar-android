package local.escale.theme

import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.content.res.loader.ResourcesLoader
import android.content.res.loader.ResourcesProvider
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import ws.xsoh.etar.R
import org.json.JSONException
import org.json.JSONObject
import kotlin.concurrent.thread

/**
 * The launcher's palette and roundness (Escale's docs/theme-contract.md), put in place of the
 * `escale_*` colours and corners in the app's resources, so that layouts, drawables, themes and
 * Compose all follow without knowing about it. Without Escale the device's own colours stay.
 * The last known look is kept, so an app never waits for the launcher.
 */
object EscaleLook {
    data class Look(val corner: Int, val light: Map<String, Int>, val dark: Map<String, Int>)

    @Volatile
    var look: Look? = null
        private set

    @Volatile
    private var loaded = false
    private val refreshing = Any()
    private val loaders = HashMap<Boolean, Pair<Look, ResourcesLoader>>()

    /** Puts the kept look into [resources]. Call it before the first theme or view is made. */
    fun apply(context: Context, resources: Resources = context.resources) {
        load(context)
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        synchronized(loaders) {
            val current = look
            val wanted = current?.let { loaderFor(context, it, dark) }
            loaders.values.map { it.second }.filter { it !== wanted }.forEach(resources::removeLoaders)
            if (wanted != null) resources.addLoaders(wanted)
        }
    }

    private fun loaderFor(context: Context, look: Look, dark: Boolean): ResourcesLoader? {
        val known = loaders[dark]
        if (known?.first == look) return known.second
        return try {
            val table = ResourceTable.create(context.resources, context.packageName, values(look, dark))
            // One loader for each mode: a new table reaches every Resources that already holds it.
            val loader = known?.second ?: ResourcesLoader()
            table.use { loader.setProviders(listOf(ResourcesProvider.loadFromTable(it, null))) }
            loaders[dark] = look to loader
            loader
        } catch (e: Exception) {
            Log.w(TAG, "Could not use Escale's look", e)
            known?.second
        }
    }

    private fun values(look: Look, dark: Boolean): List<ResourceTable.Value> {
        val roles = if (dark) look.dark else look.light
        val colors = COLORS.mapNotNull { (role, id) -> roles[role]?.let { ResourceTable.color(id, it) } }
        val corners = CORNERS.map { (id, thirds) -> ResourceTable.dp(id, look.corner * thirds / 3) }
        return colors + corners
    }

    private fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            look = try {
                prefs(context).getString("look", null)?.let { fromJson(JSONObject(it)) }
            } catch (_: JSONException) {
                null
            }
            loaded = true
        }
    }

    /** Asks Escale for its look, then recreates [activity] if it was drawn with another one. */
    fun refresh(activity: Activity, drawnWith: Look?) {
        val app = activity.applicationContext
        thread {
            refresh(app)
            if (look != drawnWith) {
                activity.runOnUiThread { if (!activity.isFinishing && !activity.isDestroyed) activity.recreate() }
            }
        }
    }

    /** Not for the main thread: the launcher may have to start. */
    fun refresh(context: Context) {
        load(context)
        // A lock of its own: load() runs on the main thread and must never wait for the launcher.
        synchronized(refreshing) { ask(context) }
    }

    private fun ask(context: Context) {
        val debug = context.packageName.endsWith(".debug")
        val escale = if (debug) "local.escale.android.debug" else "local.escale.android"
        val provider = context.packageManager.resolveContentProvider("$escale.theme", 0)
        if (provider?.packageName != escale) {
            keep(context, null)
            return
        }
        try {
            val answer = context.contentResolver.call("$escale.theme", "theme", null, null) ?: return
            if (answer.getInt("version") != 1) return
            keep(context, Look(answer.getInt("corner", 12).coerceIn(0, 64), colors(answer, "light"), colors(answer, "dark")))
        } catch (e: Exception) {
            Log.w(TAG, "Escale did not answer, keeping the last look", e)
        }
    }

    private fun keep(context: Context, new: Look?) {
        if (new == look) return
        look = new
        prefs(context).edit().putString("look", new?.let { toJson(it).toString() }).apply()
        Handler(Looper.getMainLooper()).post { apply(context.applicationContext) }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("escale_look", Context.MODE_PRIVATE)

    private fun colors(answer: Bundle, key: String): Map<String, Int> {
        val bundle = answer.getBundle(key) ?: return emptyMap()
        return bundle.keySet().associateWith { bundle.getInt(it) }
    }

    private fun toJson(look: Look) = JSONObject()
        .put("corner", look.corner)
        .put("light", JSONObject(look.light))
        .put("dark", JSONObject(look.dark))

    private fun fromJson(json: JSONObject): Look {
        fun colors(key: String) = json.getJSONObject(key).let { roles ->
            roles.keys().asSequence().associateWith { roles.getInt(it) }
        }
        return Look(json.getInt("corner"), colors("light"), colors("dark"))
    }

    private const val TAG = "EscaleLook"

    private val COLORS = listOf(
        "primary" to R.color.escale_primary,
        "onPrimary" to R.color.escale_on_primary,
        "primaryContainer" to R.color.escale_primary_container,
        "onPrimaryContainer" to R.color.escale_on_primary_container,
        "secondary" to R.color.escale_secondary,
        "onSecondary" to R.color.escale_on_secondary,
        "secondaryContainer" to R.color.escale_secondary_container,
        "onSecondaryContainer" to R.color.escale_on_secondary_container,
        "tertiary" to R.color.escale_tertiary,
        "onTertiary" to R.color.escale_on_tertiary,
        "tertiaryContainer" to R.color.escale_tertiary_container,
        "onTertiaryContainer" to R.color.escale_on_tertiary_container,
        "error" to R.color.escale_error,
        "onError" to R.color.escale_on_error,
        "errorContainer" to R.color.escale_error_container,
        "onErrorContainer" to R.color.escale_on_error_container,
        "surface" to R.color.escale_surface,
        "onSurface" to R.color.escale_on_surface,
        "onSurfaceVariant" to R.color.escale_on_surface_variant,
        "outline" to R.color.escale_outline,
        "outlineVariant" to R.color.escale_outline_variant,
        "inverseSurface" to R.color.escale_inverse_surface,
        "inverseOnSurface" to R.color.escale_inverse_on_surface,
        "inversePrimary" to R.color.escale_inverse_primary,
        "surfaceDim" to R.color.escale_surface_dim,
        "surfaceBright" to R.color.escale_surface_bright,
        "surfaceContainerLowest" to R.color.escale_surface_container_lowest,
        "surfaceContainerLow" to R.color.escale_surface_container_low,
        "surfaceContainer" to R.color.escale_surface_container,
        "surfaceContainerHigh" to R.color.escale_surface_container_high,
        "surfaceContainerHighest" to R.color.escale_surface_container_highest,
        "surfaceVariant" to R.color.escale_surface_variant,
        "background" to R.color.escale_background,
        "onBackground" to R.color.escale_on_background,
    )

    /** Material's shape scale in thirds of Escale's corner, the way the launcher builds its own. */
    private val CORNERS = listOf(
        R.dimen.escale_corner_extra_small to 1,
        R.dimen.escale_corner_small to 2,
        R.dimen.escale_corner_medium to 3,
        R.dimen.escale_corner_large to 4,
        R.dimen.escale_corner_extra_large to 7,
    )
}

/** Escale's `local.escale.THEME_CHANGED`. The intent only prompts a fresh read, so its sender does not matter. */
class EscaleLookReceiver : BroadcastReceiver() {
    @SuppressLint("UnsafeProtectedBroadcastReceiver")
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        thread {
            try {
                EscaleLook.refresh(context.applicationContext)
                (context.applicationContext as? Listener)?.onEscaleLookChanged()
            } finally {
                pending.finish()
            }
        }
    }

    /** For an Application with something outside its own windows to redraw, such as a home-screen widget. */
    interface Listener {
        fun onEscaleLookChanged()
    }
}
