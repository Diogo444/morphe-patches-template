package app.template.patches.youtube.layout.categorycolors

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.resourceFile
import app.morphe.patcher.patch.resourceXml
import com.android.tools.smali.dexlib2.AccessFlags

// Public add-on contract from YouTube's AddOnManager and shared SettingsPatch.
internal const val ADD_ON_MANAGER = "Lapp/morphe/extension/youtube/addon/AddOnManager;"
private const val PREFERENCE_PACKAGE = "app.morphe.extension.shared.settings.preference"
internal const val COLOR_PICKER = "Lapp/morphe/extension/shared/settings/preference/ColorPickerPreference;"
private const val PREFERENCES = "morphe_addon_prefs.xml"

internal fun registerCategorySettings(normalColor: Int, selectedColor: Int) {
    Fingerprint(
        definingClass = ADD_ON_MANAGER,
        name = "registerAddOns",
        accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
        returnType = "V",
        parameters = listOf()
    ).method.addInstructions(
        0,
        """
            const t0, $normalColor
            const t1, $selectedColor
            invoke-static { t0, t1 }, Lapp/template/extension/youtube/patches/CategorySettings;->register(II)V
        """
    )
}

internal fun addCategoryPreferences() {
    val titles = mapOf(
        "morphe_template_category_unselected_enabled" to "Customize unselected categories",
        "morphe_template_category_unselected_color" to "Unselected category color",
        "morphe_template_category_selected_enabled" to "Customize selected category",
        "morphe_template_category_selected_color" to "Selected category color"
    )
    resourceXml("res/values/strings.xml", copy = false).use { strings ->
        titles.forEach { (key, title) ->
            strings.root.appendChild("string") {
                setAttribute("name", "${key}_title")
                text = title
            }
        }
    }

    // The official settings patch merges the declarations and deletes this file.
    val file = resourceFile(PREFERENCES, copy = false)
    if (!file.exists()) {
        file.writeText(
            """<morphe-add-on-preferences xmlns:android="http://schemas.android.com/apk/res/android"/>"""
        )
    }
    document(PREFERENCES).use { xml ->
        val screen = xml.createElement("screen").apply {
            setAttribute("key", "morphe_feed_screen")
        }
        xml.documentElement.appendChild(screen)
        titles.keys.forEach { key ->
            val type = if (key.endsWith("_enabled")) "BooleanSettingPreference" else "ColorPickerPreference"
            val preference = xml.createElement("$PREFERENCE_PACKAGE.$type").apply {
                setAttribute("android:key", key)
                setAttribute("android:title", "@string/${key}_title")
            }
            screen.appendChild(preference)
        }
    }
}
