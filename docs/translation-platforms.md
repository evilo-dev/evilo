# Offline text translation on native KMP targets

Android, iOS and JVM desktop can translate locally once the required models are installed. **A supported language pair is not necessarily ready offline.** This comparison is based on documentation, not runtime tests.

## Google ML Kit — Android and iOS

The [Android SDK](https://developers.google.com/ml-kit/language/translation/android) requires API 23, below the [configured minimum of 24](../gradle/libs.versions.toml). Google also ships a [64-bit iOS CocoaPod](https://developers.google.com/ml-kit/language/translation/ios). Both SDKs can list, download and delete language models (about 30 MB each). Google recommends Wi-Fi and waiting for downloads to finish before translating.

English is built in on [Android](https://developers.google.com/android/reference/com/google/mlkit/nl/translate/TranslateRemoteModel) and [iOS](https://developers.google.com/ml-kit/reference/swift/mlkittranslate/api/reference/Classes/TranslateRemoteModel). [ML Kit translates non-English pairs through English](https://developers.google.com/ml-kit/language/translation), which can reduce quality. [Text and results stay on device](https://developers.google.com/ml-kit/terms), but the SDK sends usage and performance metrics. [Google attribution requirements apply](https://developers.google.com/ml-kit/language/translation/translation-terms).

## Apple Translation — iOS

[TranslationSession](https://developer.apple.com/documentation/translation/translationsession) supports iOS 18+, including the [18.2 deployment target](../project.properties). It uses [on-device models shared across apps](https://developer.apple.com/videos/play/wwdc2024/10117/?time=498). Of the three [pair statuses](https://developer.apple.com/documentation/translation/languageavailability/status), only `installed` means ready; `supported` still needs installation and `unsupported` cannot translate.

At the deployment minimum, the Swift host needs a [SwiftUI-bound session](https://developer.apple.com/documentation/swiftui/view/translationtask(_:action:)). [Preparing a translation](https://developer.apple.com/documentation/translation/translationsession/preparetranslation()) asks permission to download missing languages. The [standalone initializer](https://developer.apple.com/documentation/translation/translationsession/init(installedsource:target:)) requires iOS 26+ and cannot request downloads.

## Local model host — JVM desktop

One feasible host is a [local subprocess](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/ProcessBuilder.html) running the [Argos Translate CLI](https://argos-translate.readthedocs.io/en/latest/source/cli.html) over standard input and output. It needs Python, [platform-specific CTranslate2 binaries](https://opennmt.net/CTranslate2/installation.html) and [directional model packages](https://argos-translate.readthedocs.io/en/latest/). Installing English-to-Spanish does not install Spanish-to-English.

[Offline preparation](https://argos-translate.readthedocs.io/en/latest/source/troubleshooting.html) also covers sentence-splitting resources, which may download on first use. A model file alone does not establish offline readiness.
