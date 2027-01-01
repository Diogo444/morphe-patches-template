package app.template.patches

import app.morphe.patcher.patch.loadPatchesFromJar
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.jar.JarFile

class AndroidBundleTest {
    private val bundle = File(System.getProperty("morphe.bundle"))

    @Test
    fun indexedPatchDeclarationsArePresentInAndroidDex() {
        JarFile(bundle).use { archive ->
            assertEquals("Diogo's Patches", archive.manifest.mainAttributes.getValue("Name"))
            val index = archive.getJarEntry("META-INF/morphe/patch-classes")
            val names = archive.getInputStream(index).bufferedReader().useLines { lines ->
                lines.filter { it.isNotBlank() && '=' !in it }.toList()
            }
            assertTrue(names.isNotEmpty())
            // The Android loader reads root DEX entries. Extension DEX files are merged later.
            val dexEntries = archive.entries().asSequence().filter {
                it.name.matches(Regex("classes[0-9]*\\.dex"))
            }.toList()
            assertTrue("Missing root classes.dex", dexEntries.any { it.name == "classes.dex" })
            val dexFiles = dexEntries.map { entry ->
                archive.getInputStream(entry).buffered().use {
                    DexBackedDexFile.fromInputStream(Opcodes.forApi(26), it)
                }
            }
            val classes = dexFiles.flatMap { it.classes }.associateBy { it.type }
            val patchType = "Lapp/morphe/patcher/patch/Patch;"
            val publicStatic = AccessFlags.PUBLIC.value or AccessFlags.STATIC.value
            for (name in names) {
                val type = "L${name.replace('.', '/')};"
                val declaration = requireNotNull(classes[type]) { "Missing $name in DEX" }
                val field = declaration.fields.any {
                    it.type == patchType && it.accessFlags and publicStatic == publicStatic
                }
                val method = declaration.methods.any {
                    it.returnType == patchType && it.parameters.isEmpty() &&
                            it.accessFlags and publicStatic == publicStatic
                }
                assertTrue("No public static patch in $name", field || method)
            }
            val missing = dexFiles.flatMap { it.typeReferences }.map(TypeReference::getType)
                .filter { it.startsWith("Lapp/template/") || it.startsWith("Lapp/morphe/patches/") }
                .filterNot { it in classes }.distinct()
            assertTrue("Missing bundle dependencies: $missing", missing.isEmpty())
            assertFalse(classes.keys.any { it.startsWith("Lapp/morphe/patcher/") })
            assertTrue(archive.getJarEntry("extensions/youtube.mpe") != null)
        }
    }

    @Test
    fun desktopDiscoversThePackagedPatch() {
        val patches = loadPatchesFromJar(setOf(bundle))
        val category = patches.single { it.name == "Custom category colors" }
        assertEquals(setOf("selectedColor", "unselectedColor"), category.options.keys)
        val isolate = patches.single { it.name == "Isolate package" }
        assertEquals(setOf("packageName"), isolate.options.keys)
    }
}
