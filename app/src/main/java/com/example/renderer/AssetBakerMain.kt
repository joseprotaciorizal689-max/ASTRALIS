package com.example.renderer

import java.io.File

/**
 * JVM entry point used at build/asset-generation time to bake mipmapped ETC2 KTX textures
 * and binary scientific LUTs into `app/src/main/assets/`.
 */
object AssetBakerMain {
    @JvmStatic
    fun main(args: Array<String>) {
        val outDir = File(args.firstOrNull() ?: "src/main/assets")
        outDir.mkdirs()
        ProceduralTextureBaker.writeAllAssetsToDir(outDir)
        println("Generated Astralis GPU texture & LUT assets in: ${outDir.absolutePath}")
    }
}
