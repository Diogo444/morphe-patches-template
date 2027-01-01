package app.template.patches

import app.morphe.patcher.patch.loadPatchesFromDex
import java.io.File

/** Entry point for dalvikvm. Only the Android loader can see the bundle. */
object AndroidDiscovery {
    @JvmStatic
    fun main(args: Array<String>) {
        val patches = loadPatchesFromDex(setOf(File(args.single())))
        val category = patches.single { it.name == "Custom category colors" }
        check(category.options.keys == setOf("selectedColor", "unselectedColor")) {
            "Unexpected options: ${category.options.keys}"
        }
        val isolate = patches.single { it.name == "Isolate package" }
        check(isolate.options.keys == setOf("packageName")) {
            "Unexpected isolate options: ${isolate.options.keys}"
        }
        println("ART: ${patches.size} patches, ${category.name} ${category.options.keys}, ${isolate.name} ${isolate.options.keys}")
    }
}
