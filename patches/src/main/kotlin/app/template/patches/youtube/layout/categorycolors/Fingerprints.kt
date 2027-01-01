package app.template.patches.youtube.layout.categorycolors

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchBeforeAnywhere
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.Opcode

// Anchors from morphe-patches youtube/shared/Fingerprints.kt and misc/navigation/Fingerprints.kt.
internal object YouTubeActivityOnCreateFingerprint : Fingerprint(
    definingClass = "Lcom/google/android/apps/youtube/app/watchwhile/MainActivity;",
    name = "onCreate",
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;")
)

private val fragmentParameters = listOf(
    "Landroid/view/LayoutInflater;",
    "Landroid/view/ViewGroup;",
    "Landroid/os/Bundle;"
)

internal object BrowseFragmentOnCreateViewFingerprint : Fingerprint(
    returnType = "Landroid/view/View;",
    parameters = fragmentParameters,
    filters = listOf(
        string("Browse Fragment was given a navigation endpoint without browse data."),
        fieldAccess(
            opcode = Opcode.IGET_OBJECT,
            definingClass = "this",
            location = MatchBeforeAnywhere()
        )
    )
)

// Search results can be restored without another browse endpoint.
internal object SearchResultsFragmentOnCreateViewFingerprint : Fingerprint(
    returnType = "Landroid/view/View;",
    parameters = fragmentParameters,
    filters = listOf(string("search_cache_key"))
)
