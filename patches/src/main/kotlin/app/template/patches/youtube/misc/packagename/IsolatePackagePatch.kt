package app.template.patches.youtube.misc.packagename

import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.InstallerType
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.PatchAvailability
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.replaceStrings
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.patch.resourceXmlOrNull
import app.morphe.patcher.patch.stringOption
import app.morphe.patcher.string
import app.morphe.patcher.util.returnEarly
import app.morphe.patcher.xml.XmlElement
import app.morphe.util.indexOfFirstInstructionOrThrow
import app.template.patches.youtube.shared.YOUTUBE_COMPATIBILITY
import app.template.patches.youtube.shared.YOUTUBE_PACKAGE_NAME
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import java.util.logging.Logger

private const val DEFAULT_ISOLATED_PACKAGE = "org.diogoandrade.youtube"
private const val MICROG_SUPPORT_EXTENSION = "Lapp/morphe/extension/shared/patches/MicroGSupportPatch;"
private val VALID_PACKAGE_NAME = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
private val COMPONENT_TAGS = arrayOf("activity", "activity-alias", "service", "receiver", "provider")

private val logger = Logger.getLogger(Patch::class.java.name)

@Suppress("unused")
val isolatePackagePatch = patch(
    name = "Isolate package",
    description = "Renames the YouTube package for standalone installs without conflicting with the system app.",
    default = true
) {
    compatibleWith(YOUTUBE_COMPATIBILITY)

    availability { installer, _ ->
        when (installer) {
            InstallerType.MOUNT -> PatchAvailability.UNAVAILABLE
            InstallerType.STANDARD, InstallerType.SHIZUKU -> PatchAvailability.REQUIRED
        }
    }

    val packageNameOption = stringOption(
        key = "packageName",
        default = DEFAULT_ISOLATED_PACKAGE,
        values = mapOf(
            "Diogo YouTube (org.diogoandrade.youtube)" to DEFAULT_ISOLATED_PACKAGE
        ),
        title = "Package name",
        description = "Android package ID for standalone builds when official MicroG/Clone patches are not applied.",
        required = true
    ) { value ->
        !value.isNullOrBlank() &&
            value != YOUTUBE_PACKAGE_NAME &&
            VALID_PACKAGE_NAME.matches(value)
    }

    // Run in finalize so official MicroG support or Clone app (when combined) takes precedence.
    finalize {
        val originalPackage = packageMetadata.packageName
        val targetPackage = packageNameOption.value!!.trim()
        if (targetPackage == originalPackage) return@finalize

        if (classDefByOrNull(MICROG_SUPPORT_EXTENSION) != null) {
            logger.info("Official MicroG support is present; skipping standalone package isolation.")
            return@finalize
        }

        val providerStringResources = updateManifestIfNeeded(originalPackage, targetPackage) ?: return@finalize
        updateProviderAuthorityStrings(providerStringResources, originalPackage, targetPackage)
        updateInternalReferences(originalPackage, targetPackage)
    }
}

private fun updateManifestIfNeeded(originalPackage: String, targetPackage: String): Set<String>? {
    val providerStringResources = mutableSetOf<String>()
    var deferred = false

    resourceXml("AndroidManifest.xml").use { manifest ->
        val currentPackage = manifest.root.attribute("package").orEmpty()
        if (currentPackage.isNotEmpty() && currentPackage != originalPackage) {
            logger.info(
                "Package was already renamed to '$currentPackage'; skipping standalone package isolation."
            )
            deferred = true
            return@use
        }

        manifest.root.setAttribute("package", targetPackage)

        // Qualify relative class names before the manifest package changes so Android still resolves app classes.
        manifest.elements("application").firstOrNull()?.let { application ->
            qualifyAttribute(application, "android:name", originalPackage)
        }
        for (tag in COMPONENT_TAGS) {
            manifest.elements(tag).forEach { component ->
                qualifyAttribute(component, "android:name", originalPackage)
                if (tag == "activity-alias") {
                    qualifyAttribute(component, "android:targetActivity", originalPackage)
                }
            }
        }

        // Custom permissions declared by the system YouTube app collide across different signing keys.
        val renamedPermissions = mutableMapOf<String, String>()
        manifest.elements("permission").forEach { permission ->
            val oldName = permission.attribute("android:name").orEmpty()
            if (oldName.isEmpty()) return@forEach
            val newName = renameScopedIdentifier(oldName, originalPackage, targetPackage)
            if (newName != oldName) {
                permission.setAttribute("android:name", newName)
                renamedPermissions[oldName] = newName
            }
        }

        if (renamedPermissions.isNotEmpty()) {
            for (tag in arrayOf("uses-permission", "uses-permission-sdk-23")) {
                manifest.elements(tag).forEach { element ->
                    val oldName = element.attribute("android:name") ?: return@forEach
                    renamedPermissions[oldName]?.let { element.setAttribute("android:name", it) }
                }
            }
            manifest.elements("application").firstOrNull()?.let { application ->
                remapPermissionAttribute(application, renamedPermissions)
            }
            for (tag in COMPONENT_TAGS) {
                manifest.elements(tag).forEach { component ->
                    remapPermissionAttribute(component, renamedPermissions)
                }
            }
        }

        // Provider authorities must be unique per device.
        manifest.elements("provider").forEach { provider ->
            val raw = provider.attribute("android:authorities").orEmpty()
            if (raw.isEmpty()) return@forEach
            val newAuthorities = raw.split(';')
                .filter { it.isNotBlank() }
                .map { authority ->
                    if (authority.startsWith("@string/")) {
                        providerStringResources += authority.removePrefix("@string/")
                        authority
                    } else {
                        renameScopedIdentifier(authority, originalPackage, targetPackage)
                    }
                }
                .distinct()
            provider.setAttribute("android:authorities", newAuthorities.joinToString(";"))
        }
    }

    return if (deferred) null else providerStringResources
}

private fun updateProviderAuthorityStrings(
    names: Set<String>,
    originalPackage: String,
    targetPackage: String
) {
    if (names.isEmpty()) return
    resourceXmlOrNull("res/values/strings.xml")?.use { strings ->
        names.forEach { name ->
            val element = strings.resourceOrNull(name) ?: return@forEach
            val authority = element.text
            if (authority.isNotEmpty()) {
                element.text = renameScopedIdentifier(authority, originalPackage, targetPackage)
            }
        }
    }
}

private fun updateInternalReferences(originalPackage: String, targetPackage: String) {
    replaceStrings(
        string("$originalPackage.SuggestionProvider") to "$targetPackage.SuggestionProvider",
        string("$originalPackage.fileprovider") to "$targetPackage.fileprovider"
    )

    PrimeMethodFingerprint.methodOrNull?.apply {
        val index = indexOfFirstInstructionOrThrow(string(originalPackage))
        val register = getInstruction<OneRegisterInstruction>(index).registerA
        replaceInstruction(index, "const-string v$register, \"$targetPackage\"")
    }

    // Without MicroG or Google's signature, avoid blocking startup on Play Services checks.
    GooglePlayUtilityFingerprint.methodOrNull?.returnEarly(0)
    ServiceCheckFingerprint.methodOrNull?.returnEarly()
}

private fun qualifyAttribute(element: XmlElement, attributeName: String, originalPackage: String) {
    val value = element.attribute(attributeName)?.trim().orEmpty()
    if (value.isEmpty()) return
    val qualified = when {
        value.startsWith('.') -> "$originalPackage$value"
        '.' !in value -> "$originalPackage.$value"
        else -> return
    }
    element.setAttribute(attributeName, qualified)
}

private fun remapPermissionAttribute(element: XmlElement, renamedPermissions: Map<String, String>) {
    val permission = element.attribute("android:permission") ?: return
    renamedPermissions[permission]?.let { element.setAttribute("android:permission", it) }
}

private fun renameScopedIdentifier(
    value: String,
    originalPackage: String,
    targetPackage: String
): String = when {
    value == originalPackage -> targetPackage
    value.startsWith('.') -> "$targetPackage$value"
    value.startsWith("$originalPackage.") -> targetPackage + value.removePrefix(originalPackage)
    else -> "${targetPackage}_$value"
}
