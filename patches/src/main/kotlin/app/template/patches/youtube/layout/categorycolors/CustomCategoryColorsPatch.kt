package app.template.patches.youtube.layout.categorycolors

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.anyInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.colorOption
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resource.resourceId
import app.morphe.patcher.util.findInstructionIndicesReversed
import app.morphe.patcher.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val EXTENSION_CLASS = "Lapp/template/extension/youtube/patches/CustomCategoryColorsPatch;"
private val opaqueColor = Regex("#[0-9a-fA-F]{6}")

// YouTube metadata from morphe-patches youtube/shared/Constants.kt.
private val youtube = Compatibility(
    name = "YouTube",
    packageName = "com.google.android.youtube",
    apkFileType = ApkFileType.APK_REQUIRED,
    appIconColor = 0xFF0033,
    signatures = setOf(
        "5aad2bee6db95d17e05a08d7d1e64c10a1511879154483916b6ae6c7fd9cb0c6",
        "3d7a1223019aa39d9ea0e3436ab7c0896bfb4fb679f4de5fe7c23f326c8f994a"
    ),
    targets = listOf(AppTarget(version = "21.35.448", minSdk = 29, isExperimental = true))
)

@Suppress("unused")
val customCategoryColorsPatch = patch(
    name = "Custom category colors",
    description = "Changes the background colors of selected and unselected categories on the Home feed.",
    default = false
) {
    compatibleWith(youtube)
    extendWith("extensions/youtube.mpe")

    val unselected = colorOption(
        key = "unselectedColor",
        title = "Unselected categories",
        description = "Use #RRGGBB or leave empty for the original color.",
        validator = { it.isNullOrBlank() || opaqueColor.matches(it) }
    )
    val selected = colorOption(
        key = "selectedColor",
        title = "Selected category",
        description = "Use #RRGGBB or leave empty for the original color.",
        validator = { it.isNullOrBlank() || opaqueColor.matches(it) }
    )

    execute {
        addCategoryPreferences()
    }

    // Other bundles may merge their extensions after this patch executes.
    finalize {
        val normalColor = unselected.colorInt ?: 0
        val selectedColor = selected.colorInt ?: 0
        val hasSettings = classDefByOrNull(ADD_ON_MANAGER) != null &&
                classDefByOrNull(COLOR_PICKER) != null
        if (hasSettings) {
            registerCategorySettings(normalColor, selectedColor)
        } else if (normalColor == 0 && selectedColor == 0) {
            return@finalize
        }

        // Resolve the official PageAmbientColors anchor before patching. A missing
        // filter bar should fail validation rather than silently produce an inert APK.
        val filterBarId = resourceId(ResourceType.ID, "filter_bar").toInt()
        YouTubeActivityOnCreateFingerprint.method.addInstructions(
            0,
            """
                ${if (hasSettings) "invoke-static {}, $ADD_ON_MANAGER->ensureLoaded()V" else ""}
                const t0, $normalColor
                const t1, $selectedColor
                const t2, $filterBarId
                invoke-static { p0, t0, t1, t2 }, $EXTENSION_CLASS->install(Landroid/app/Activity;III)V
            """
        )

        // Follow NavigationBarHookPatch's browseIdHookPatch. A cached page can be shown
        // without a network request. Read its endpoint when the fragment receives it.
        val browse = BrowseFragmentOnCreateViewFingerprint
        val endpoint = browse.instructionMatches[1].fieldReference
        val extensionIndex = browse.method.findInstructionIndicesReversed(opcode(Opcode.SGET_OBJECT))
            .lastOrNull { it > browse.instructionMatches[1].index }
            ?: throw PatchException("Missing browse data extension")
        val browseData = browse.method.getInstruction(extensionIndex).getReference<FieldReference>()
            ?: throw PatchException("Missing browse data field")
        val readId = Fingerprint(
            accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
            returnType = "Ljava/lang/String;",
            parameters = listOf(endpoint.type),
            filters = listOf(
                fieldAccess(opcode = Opcode.SGET_OBJECT, reference = browseData),
                fieldAccess(opcode = Opcode.IGET_OBJECT, type = "Ljava/lang/String;"),
                anyInstruction(
                    opcode(Opcode.RETURN_OBJECT),
                    opcode(Opcode.GOTO),
                    location = MatchAfterImmediately()
                )
            )
        ).matchAll(1..2).first().method

        val setter = Fingerprint(
            definingClass = browse.method.definingClass,
            returnType = "V",
            parameters = listOf(endpoint.type),
            filters = listOf(fieldAccess(opcode = Opcode.IPUT_OBJECT, reference = endpoint))
        ).match()
        val index = setter.instructionMatches.first().index
        val value = setter.method.getInstruction<TwoRegisterInstruction>(index).registerA
        setter.method.addInstructions(
            index + 1,
            """
                if-eqz v$value, :empty
                invoke-static { v$value }, $readId
                move-result-object t0
                invoke-static { t0 }, $EXTENSION_CLASS->onBrowseId(Ljava/lang/String;)V
                goto :done
                :empty
                invoke-static {}, $EXTENSION_CLASS->onSearch()V
                :done
                nop
            """
        )
        SearchResultsFragmentOnCreateViewFingerprint.method.addInstruction(
            0, "invoke-static {}, $EXTENSION_CLASS->onSearch()V"
        )
    }
}
