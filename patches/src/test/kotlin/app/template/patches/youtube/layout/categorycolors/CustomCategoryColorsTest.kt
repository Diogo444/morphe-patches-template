package app.template.patches.youtube.layout.categorycolors

import app.morphe.patcher.Patcher
import app.morphe.patcher.PatcherConfig
import app.morphe.patcher.patch.OptionException
import app.morphe.patcher.patch.PatchException
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.smali.Smali
import com.android.tools.smali.smali.SmaliOptions
import com.reandroid.apk.ApkModule
import com.reandroid.archive.FileInputSource
import com.reandroid.arsc.chunk.TableBlock
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class CustomCategoryColorsTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun acceptsOriginalOrOpaqueColors() {
        val options = customCategoryColorsPatch.options
        try {
            for (key in listOf("unselectedColor", "selectedColor")) {
                options[key] = ""
                options[key] = "#000000"
                for (value in listOf("#123", "#80FF0000", "#12345Z", "@android:color/black")) {
                    assertThrows(OptionException.ValueValidationException::class.java) {
                        options[key] = value
                    }
                }
            }
        } finally {
            options.values.forEach { it.reset() }
        }
    }

    @Test
    fun injectsBrowseAndSearchHooksWithoutOfficialBundle() {
        val calls = patch(withAddOn = false, color = "#123456")
        assertEquals(setOf("install", "onBrowseId", "onSearch"), calls)
    }

    @Test
    fun registersSettingsWhenOfficialContractIsPresent() {
        val calls = patch(withAddOn = true, color = null)
        assertEquals(setOf("install", "onBrowseId", "onSearch", "register"), calls)
    }

    @Test
    fun leavesOriginalBytecodeWhenNoColorsOrSettingsAreAvailable() {
        assertTrue(patch(withAddOn = false, color = null).isEmpty())
    }

    @Test
    fun rejectsMissingFilterBar() {
        val error = assertThrows(PatchException::class.java) {
            patch(withAddOn = false, color = "#123456", barName = "unrelated")
        }
        assertTrue(error.stackTraceToString().contains("filter_bar"))
    }

    private fun patch(withAddOn: Boolean, color: String?, barName: String = "filter_bar"): Set<String> {
        val input = buildFixture(withAddOn, barName)
        val patch = customCategoryColorsPatch
        patch.options["selectedColor"] = color
        try {
            Patcher(PatcherConfig(input, temp.newFolder(), validate = true)).use { patcher ->
                patcher += setOf(patch)
                runBlocking { patcher().toList() }.forEach { result ->
                    result.exception?.let { throw it }
                }
                val result = patcher.get()
                if (withAddOn) {
                    val file = result.resources.otherResources!!.resolve("morphe_addon_prefs.xml")
                    val preferences = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
                    val screen = preferences.getElementsByTagName("screen").item(0)
                    assertEquals("morphe_feed_screen", screen.attributes.getNamedItem("key").nodeValue)
                    assertEquals(2, preferences.getElementsByTagName(
                        "app.morphe.extension.shared.settings.preference.BooleanSettingPreference"
                    ).length)
                    assertEquals(2, preferences.getElementsByTagName(
                        "app.morphe.extension.shared.settings.preference.ColorPickerPreference"
                    ).length)
                }
                return result.dexFiles.flatMap { dex ->
                    val classes = dex.stream.use { DexBackedDexFile.fromInputStream(Opcodes.forApi(29), it.buffered()) }
                    classes.classes.filterNot { it.type.startsWith("Lapp/template/") }.flatMap { type ->
                        type.methods.flatMap { method ->
                            val instructions = method.implementation?.instructions ?: emptyList()
                            instructions.mapNotNull { instruction ->
                                val target = (instruction as? ReferenceInstruction)?.reference as? MethodReference
                                target?.takeIf { it.definingClass.startsWith("Lapp/template/") }?.name
                            }
                        }
                    }
                }.toSet()
            }
        } finally {
            patch.options.values.forEach { it.reset() }
        }
    }

    // Only the anchors used by the patch are represented. No YouTube APK is involved.
    private fun buildFixture(withAddOn: Boolean, barName: String): File {
        val names = mutableListOf("MainActivity", "Browse")
        if (withAddOn) names.addAll(listOf("AddOnManager", "ColorPickerPreference"))
        val files = names.map { name ->
            val file = temp.newFile("$name.smali")
            javaClass.getResourceAsStream("/categorycolors/$name.smali")!!.use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            file.absolutePath
        }
        val dex = temp.newFile("classes.dex")
        val options = SmaliOptions().apply {
            apiLevel = 29
            outputDexFile = dex.absolutePath
        }
        assertTrue(Smali.assemble(options, files))
        val apk = temp.newFile("fixture.apk")
        ApkModule().use { module ->
            val manifest = AndroidManifestBlock().apply {
                packageName = "com.google.android.youtube"
                versionName = "21.35.448"
                versionCode = 1
                setMinSdkVersion(29)
            }
            module.setManifest(manifest)
            module.setTableBlock(TableBlock().apply {
                newPackage(0x7f, manifest.packageName).getOrCreate("", "id", barName).setDataAsBoolean(false)
            })
            module.add(FileInputSource(dex, "classes.dex"))
            module.writeApk(apk)
        }
        return apk
    }
}
