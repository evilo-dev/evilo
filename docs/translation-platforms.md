# Novel translation and Chinese script

## Using the reader

- **Settings → Appearance → Chinese script** chooses Original, Simplified or Traditional. The same global choice is in a novel's Typography sheet. It changes the display of Chinese characters, not the interface locale or the underlying plugin data. It cannot translate other languages or change words in an image.
- For a text chapter, reveal the reading controls and choose **Translate** (language icon on wider screens). Check the source and target, then select **Translate chapter**. An AO3 language label is a hint, not a restriction. Other novel providers use the same controls. For a language not listed, choose **Other language code** and enter a code the selected provider accepts.
- **Stop translation** discards the incomplete result. **Show original** and **Show translation** switch the current chapter without another request. **Translate again** explicitly starts a new request. The old result survives a failure. Search, pagination and speech use the displayed version. Progress is saved in original-text coordinates: exact at paragraph boundaries, approximate within a translated paragraph. The reader retains the original anchor when toggling in place.

## Providers in this build

| Choice | Requirements and limits |
| --- | --- |
| On this device · Android | Android 12 / API 31+ and a system [TranslationManager](https://developer.android.com/reference/android/view/translation/TranslationManager) reporting installed text models. The selected directional language pair must be on device; install language packs in the system first. Devices without the service still offer the custom form. |
| On this device · Web JS and Wasm | Secure context with the browser's [Translator API](https://developer.chrome.com/docs/ai/translator-api). Creating the model starts in the user's click handler. The browser may download a model; not every browser, device or pair supports it. There is no web-page scraping or automatic cloud fallback. |
| Custom service · shared reader | Supply a trusted [LibreTranslate](https://github.com/LibreTranslate/LibreTranslate)-compatible **full endpoint** ending in a path such as `/translate`. Use HTTPS. The optional API key is never accepted over HTTP. The only HTTP exception is a keyless service on this device, e.g. `http://127.0.0.1:5000/translate`. Localhost refers to the reader's own device, not another computer. Browser CORS, local-network permissions and platform transport rules still apply. |

Desktop (Linux, Windows and macOS) uses the custom provider, including a separately installed local model service. The shared form is available to the iOS source set; native Apple Translation is not wired in. Evilo does not bundle a model, start a server or supply a public translation endpoint. A local server is only as private as its configuration.

## Data boundary

Only explicit translation with **Custom service** posts chapter text to the chosen endpoint. `q` is one plain string or an array of strings, `source` is a language code or `auto`, `target` is a code, `format` is `text` and `api_key` is optional. The service must return `translatedText` with the same cardinality. Requests contain no work ID, plugin cookies, login headers or media URLs added by the host. The provider can see the text and may retain it. Cancelling stops further batches; it cannot recall an already submitted request.

Options and the key live only in the current work's reader session. Changing the endpoint clears the key. Results are held for one chapter, not exported or written to the plugin, database or backup. Requests bypass HTTP debug sampling, reject redirects and do not display server error bodies. An unavailable local model never silently sends data to a custom service.

## Other approaches considered (not bundled)

These are feasibility notes based on documentation, not runtime tests. **A supported language pair is not necessarily ready offline.**

### Google ML Kit — Android and iOS

The [Android SDK](https://developers.google.com/ml-kit/language/translation/android) requires API 23, below the [configured minimum of 24](../gradle/libs.versions.toml). Google also ships a [64-bit iOS CocoaPod](https://developers.google.com/ml-kit/language/translation/ios). Both SDKs can list, download and delete language models (about 30 MB each). Google recommends Wi-Fi and waiting for downloads to finish before translating.

English is built in on [Android](https://developers.google.com/android/reference/com/google/mlkit/nl/translate/TranslateRemoteModel) and [iOS](https://developers.google.com/ml-kit/reference/swift/mlkittranslate/api/reference/Classes/TranslateRemoteModel). [ML Kit translates non-English pairs through English](https://developers.google.com/ml-kit/language/translation), which can reduce quality. [Text and results stay on device](https://developers.google.com/ml-kit/terms), but the SDK sends usage and performance metrics. [Google attribution requirements apply](https://developers.google.com/ml-kit/language/translation/translation-terms).

### Apple Translation — iOS

[TranslationSession](https://developer.apple.com/documentation/translation/translationsession) supports iOS 18+, including the [18.2 deployment target](../project.properties). It uses [on-device models shared across apps](https://developer.apple.com/videos/play/wwdc2024/10117/?time=498). Of the three [pair statuses](https://developer.apple.com/documentation/translation/languageavailability/status), only `installed` means ready; `supported` still needs installation and `unsupported` cannot translate.

At the deployment minimum, the Swift host needs a [SwiftUI-bound session](https://developer.apple.com/documentation/swiftui/view/translationtask(_:action:)). [Preparing a translation](https://developer.apple.com/documentation/translation/translationsession/preparetranslation()) asks permission to download missing languages. The [standalone initializer](https://developer.apple.com/documentation/translation/translationsession/init(installedsource:target:)) requires iOS 26+ and cannot request downloads.

### Local model host — JVM desktop

One feasible host is a [local subprocess](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/ProcessBuilder.html) running the [Argos Translate CLI](https://argos-translate.readthedocs.io/en/latest/source/cli.html) over standard input and output. It needs Python, [platform-specific CTranslate2 binaries](https://opennmt.net/CTranslate2/installation.html) and [directional model packages](https://argos-translate.readthedocs.io/en/latest/). Installing English-to-Spanish does not install Spanish-to-English.

[Offline preparation](https://argos-translate.readthedocs.io/en/latest/source/troubleshooting.html) also covers sentence-splitting resources, which may download on first use. A model file alone does not establish offline readiness.
