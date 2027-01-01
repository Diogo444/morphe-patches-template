package app.template.patches.youtube.misc.packagename

import app.morphe.patcher.Patcher
import app.morphe.patcher.PatcherConfig
import app.morphe.patcher.patch.OptionException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.smali.Smali
import com.android.tools.smali.smali.SmaliOptions
import com.reandroid.apk.AndroidFrameworks
import com.reandroid.apk.ApkModule
import com.reandroid.archive.FileInputSource
import com.reandroid.arsc.chunk.TableBlock
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock
import com.reandroid.xml.XMLFactory
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class IsolatePackageTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun rejectsOriginalAndInvalidPackageNames() {
        val options = isolatePackagePatch.options
        try {
            options["packageName"] = "org.diogoandrade.youtube"
            options["packageName"] = "app.morphe.org.diogoandrade.youtube"
            for (invalid in listOf("", " ", "com.google.android.youtube", "youtube", "1bad.pkg", "bad-pkg.name")) {
                assertThrows(OptionException.ValueValidationException::class.java) {
                    options["packageName"] = invalid
                }
            }
        } finally {
            options["packageName"].reset()
        }
    }

    @Test
    fun isolatesManifestComponentsPermissionsProvidersAndInternalStrings() {
        val apk = buildFixtureApk()
        val patch = isolatePackagePatch
        patch.options["packageName"] = "org.diogoandrade.youtube"
        try {
            Patcher(PatcherConfig(apk, temp.newFolder(), validate = true)).use { patcher ->
                patcher += setOf(patch)
                runBlocking { patcher().toList() }.forEach { result ->
                    result.exception?.let { throw it }
                }
                val result = patcher.get()
                val resourcesApk = requireNotNull(result.resources.resourcesApk)

                ApkModule.loadApkFile(resourcesApk).use { module ->
                    val table = module.tableBlock
                    table.addFramework(AndroidFrameworks.getLatest().tableBlock)
                    val pkg = table.listPackages().single { !it.name.equals("android") }
                    assertEquals("org.diogoandrade.youtube", pkg.name)

                    val manifest = module.androidManifest
                    manifest.packageBlock = pkg
                    assertEquals("org.diogoandrade.youtube", manifest.packageName)

                    val xmlText = manifest.serializeToXml()
                    assertTrue(xmlText.contains("android:name=\"com.google.android.youtube.YouTubeApp\""))
                    assertTrue(xmlText.contains("android:name=\"com.google.android.youtube.MainActivity\""))
                    assertTrue(xmlText.contains("android:targetActivity=\"com.google.android.youtube.MainActivity\""))
                    assertTrue(xmlText.contains("org.diogoandrade.youtube.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"))
                    assertTrue(xmlText.contains("org.diogoandrade.youtube.permission.C2D_MESSAGE"))
                    assertFalse(xmlText.contains("com.google.android.youtube.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"))
                    assertFalse(xmlText.contains("com.google.android.youtube.permission.C2D_MESSAGE"))
                    assertTrue(xmlText.contains("org.diogoandrade.youtube.fileprovider"))
                    assertFalse(xmlText.contains("com.google.android.youtube.fileprovider"))

                    val stringEntry = pkg.getEntry("", "string", "provider_auth")!!
                    assertEquals("org.diogoandrade.youtube.SuggestionProvider", stringEntry.resValue.dataAsString)
                }

                val stringsByMethod = result.dexFiles.flatMap { dex ->
                    val classes = dex.stream.use { DexBackedDexFile.fromInputStream(Opcodes.forApi(29), it.buffered()) }
                    classes.classes.flatMap { type ->
                        type.methods.map { method ->
                            val strings = (method.implementation?.instructions ?: emptyList())
                                .mapNotNull { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string }
                            method.name to strings
                        }
                    }
                }.toMap()

                val providerStrings = stringsByMethod.getValue("useProviders")
                assertTrue("org.diogoandrade.youtube.SuggestionProvider" in providerStrings)
                assertTrue("org.diogoandrade.youtube.fileprovider" in providerStrings)
                assertFalse("com.google.android.youtube.SuggestionProvider" in providerStrings)
                assertFalse("com.google.android.youtube.fileprovider" in providerStrings)

                val primeStrings = stringsByMethod.getValue("readPrime")
                assertTrue("org.diogoandrade.youtube" in primeStrings)
                assertFalse("com.google.android.youtube" in primeStrings)
            }
        } finally {
            patch.options["packageName"].reset()
        }
    }

    @Test
    fun defersWhenAnotherPatchAlreadyRenamedThePackage() {
        val apk = buildFixtureApk()
        val fakeOfficialRename = patch(name = "Fake Official Rename") {
            execute {
                resourceXml("AndroidManifest.xml").use { manifest ->
                    manifest.root.setAttribute("package", "app.morphe.android.youtube")
                }
            }
        }
        val patch = isolatePackagePatch
        patch.options["packageName"] = "org.diogoandrade.youtube"
        try {
            Patcher(PatcherConfig(apk, temp.newFolder(), validate = true)).use { patcher ->
                patcher += setOf(fakeOfficialRename, patch)
                runBlocking { patcher().toList() }.forEach { result ->
                    result.exception?.let { throw it }
                }
                val result = patcher.get()
                val resourcesApk = requireNotNull(result.resources.resourcesApk)

                ApkModule.loadApkFile(resourcesApk).use { module ->
                    assertEquals("app.morphe.android.youtube", module.androidManifest.packageName)
                }
            }
        } finally {
            patch.options["packageName"].reset()
        }
    }

    private fun buildFixtureApk(): File {
        val smaliFile = temp.newFile("PlayServicesFixture.smali")
        smaliFile.writeText(
            """
            .class public final Lapp/test/PlayServicesFixture;
            .super Ljava/lang/Object;

            .method public static useProviders()Ljava/lang/String;
                .registers 2
                const-string v0, "com.google.android.youtube.SuggestionProvider"
                const-string v1, "com.google.android.youtube.fileprovider"
                return-object v0
            .end method

            .method public static readPrime()Ljava/lang/String;
                .registers 3
                const-string v0, "com.android.vending"
                const-string v1, "com.google.android.GoogleCamera"
                const-string v2, "com.google.android.youtube"
                return-object v2
            .end method

            .method public static checkAvailability(Landroid/content/Context;I)I
                .registers 4
                const-string v0, "MetadataValueReader"
                const-string v0, "This should never happen."
                const-string v0, "com.google.android.gms"
                const/4 v0, 0x2
                return v0
            .end method

            .method public static verifyService(Landroid/content/Context;I)V
                .registers 3
                const-string v0, "Google Play Services not available"
                new-instance v1, Ljava/lang/IllegalStateException;
                invoke-direct {v1, v0}, Ljava/lang/IllegalStateException;-><init>(Ljava/lang/String;)V
                throw v1
            .end method
            """.trimIndent()
        )
        val dex = temp.newFile("classes.dex")
        val options = SmaliOptions().apply {
            apiLevel = 29
            outputDexFile = dex.absolutePath
        }
        assertTrue(Smali.assemble(options, listOf(smaliFile.absolutePath)))

        val apk = temp.newFile("youtube-fixture.apk")
        ApkModule().use { module ->
            val table = TableBlock()
            table.addFramework(AndroidFrameworks.getLatest().tableBlock)
            val pkg = table.newPackage(0x7f, "com.google.android.youtube")
            pkg.getOrCreate("", "string", "provider_auth")
                .setDataAsString("com.google.android.youtube.SuggestionProvider")
            table.refresh()

            val manifest = AndroidManifestBlock().apply {
                packageBlock = pkg
                parse(
                    XMLFactory.newPullParser(
                        """
                        <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                            package="com.google.android.youtube"
                            android:versionCode="1"
                            android:versionName="21.35.448">
                            <uses-sdk android:minSdkVersion="29" android:targetSdkVersion="34" />
                            <permission android:name="com.google.android.youtube.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" />
                            <permission android:name="com.google.android.youtube.permission.C2D_MESSAGE" />
                            <uses-permission android:name="com.google.android.youtube.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" />
                            <uses-permission android:name="com.google.android.youtube.permission.C2D_MESSAGE" />
                            <application android:name=".YouTubeApp">
                                <activity android:name=".MainActivity" />
                                <activity-alias android:name=".Alias" android:targetActivity=".MainActivity" />
                                <provider
                                    android:name="androidx.core.content.FileProvider"
                                    android:authorities="com.google.android.youtube.fileprovider;@string/provider_auth"
                                    android:permission="com.google.android.youtube.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" />
                            </application>
                        </manifest>
                        """.trimIndent()
                    )
                )
                refreshFull()
            }
            table.clearFrameworks()
            table.refresh()

            module.setManifest(manifest)
            module.setTableBlock(table)
            module.add(FileInputSource(dex, "classes.dex"))
            module.writeApk(apk)
        }
        return apk
    }
}
