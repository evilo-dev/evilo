# Plugin developer quickstart

## Try a local catalog

Use JDK 21 and the Gradle wrapper at the repository root. The example has
zero plugins so you can check your environment before exporting a release.

```sh
./gradlew :evilo-core:checkPluginCatalog "-PcatalogFile=docs/example-catalog.json"
```

The task reads one local UTF-8 catalog up to 10 MiB using the application
parser with HTTP disabled. Relative paths resolve from the repository root.
Gradle may need to download build dependencies. The checker itself never
subscribes, downloads packages or executes plugins. It checks catalog structure
and release metadata. It cannot establish publisher trust or verify the
actual artifacts. Use a catalog file here, not a subscription pointer.

## Export and test a plugin

1. Start in a separate provider project using `evilo-plugin-template`. Match
   `evilo-plugin-sdk` in [the version catalog](../gradle/libs.versions.toml).
   See [plugin architecture](plugin-architecture.md) for the host contract.
2. Run `./gradlew :exportPluginRelease` in the provider project. Keep private
   signing material outside both repositories. Use the generated release
   metadata, manifest, artifacts and source archive together.
3. Run the local check above with the exported catalog path. If validation
   fails, inspect the first parser error and compare the field with the
   [catalog format](plugin-catalog.md). Regenerate incorrect hashes or
   release data in the provider project.
4. Publish the files over HTTPS. The catalog URL must return JSON directly.
   In a test installation, subscribe, inspect the publisher identity, install
   and open the plugin. Test an update and a failed refresh before sharing
   the source. Users need the URL and an independent way to check the
   publisher fingerprint.

An empty catalog validates the subscription format but cannot test loading
a plugin. The app verification key and the third-party publisher key have
different roles. See [signing keys](plugin-key-setup.md).
