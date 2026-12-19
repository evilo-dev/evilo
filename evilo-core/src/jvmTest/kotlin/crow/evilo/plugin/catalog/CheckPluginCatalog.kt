package crow.evilo.plugin.catalog

import java.io.File

/** Exercise the production catalog rules without subscribing, downloading or installing. */
internal fun readLocalCatalog(file: File): PluginCatalog {
    require(file.isFile) { "Expected a regular catalog file." }
    val bytes = file.inputStream().use { it.readNBytes(MAX_CATALOG_BYTES + 1) }
    require(bytes.size <= MAX_CATALOG_BYTES) { "Catalog exceeds $MAX_CATALOG_BYTES bytes." }
    return CatalogParser().parse(bytes.decodeToString(throwOnInvalidSequence = true), allowHttp = false)
}

fun main(args: Array<String>) {
    require(args.size == 1) { "Supply -PcatalogFile=path/to/catalog.json from the repository root." }
    val catalog = readLocalCatalog(File(args.single()))
    println("Catalog accepted with ${catalog.plugins.size} plugins. Artifacts and signatures were not checked.")
}
