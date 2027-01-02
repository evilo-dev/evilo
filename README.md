# evilo

Read manga and novels or watch anime and films with plugins on Android, iOS,
desktop and the web. Desktop inline video needs a compatible VLC installation.
Web playback depends on browser codec support and cannot attach custom headers.
Approved streams can also open in an external player.

## Get started

A fresh installation has no subscriptions or bundled content.

1. Ask a publisher you trust for a direct catalog or subscription URL.
2. Open **Browse → Sources → Add plugin source**. Paste the URL and select
   **Subscribe**. Prefer HTTPS. A repository page will not work.
3. Open the source, choose a compatible plugin and check its version and
   publisher fingerprint against an independent publisher channel before
   selecting **Install**.
4. In **Browse**, select a media type supported by the installed plugin.
   Open a title and choose a chapter or episode.

If Browse is empty, check that the source is enabled, a plugin is installed,
and the selected media type and filters match it. Sources can include NSFW
plugins, which are hidden by default. Subscribing alone does not install
plugins. External players cannot report playback progress.

## Reading tools

- Jump to the top or the end of the loaded list and return to the saved position.
  Hold a title or a detail value to see the full text, then choose **Copy**.
- Choose **Settings → Appearance → Chinese script** to display Simplified or
  Traditional Chinese without changing the original metadata. The same global
  choice is in the novel reader's typography settings.
- Open a novel chapter and choose **Translate** in the reading controls. Use an
  available on-device translator or your own compatible service. No chapter is
  sent to a custom provider automatically. See [language setup and privacy](docs/translation-platforms.md).

## Build and contribute

- [Build instructions](docs/building.md) cover JDK 21, public key configuration and platform commands.
- [Contributing](CONTRIBUTING.md) covers tests, benchmarks and pull requests.
- [Application architecture](docs/application-architecture.md) describes feature ownership and storage.
- [Plugin developer quickstart](docs/plugin-quickstart.md) covers local catalog checks and publication.
- [License](LICENSE)
