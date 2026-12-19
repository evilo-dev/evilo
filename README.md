# evilo

Read manga and novels or watch anime and films with plugins on Android, iOS,
desktop and the web. Android and iOS support inline video. Desktop and web
can hand off approved streams to an external player.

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
and the selected media type and filters match it. Subscribing alone does
not install plugins. External players cannot report playback progress.

## Build and contribute

- [Build instructions](docs/building.md) cover JDK 21, public key configuration and platform commands.
- [Contributing](CONTRIBUTING.md) covers tests, benchmarks and pull requests.
- [Application architecture](docs/application-architecture.md) describes feature ownership and storage.
- [Plugin developer quickstart](docs/plugin-quickstart.md) covers local catalog checks and publication.
- [License](LICENSE)
