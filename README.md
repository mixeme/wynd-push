# Wynd Push

Wynd Push — общий UnifiedPush-доставщик экосистемы Wynd. Форк
[ntfy-android](https://github.com/binwiederhier/ntfy-android) с закреплённого
тега `v1.25.2`; история upstream сохранена, лицензия Apache-2.0 (см.
[LICENSE](LICENSE) и [NOTICE](NOTICE)).

Отличия от upstream:

- приложение «Wynd Push», установочный пакет `mixeme.wynd.push`;
- интерфейс не называет приложение ntfy: строки бренда (версия в «О
  программе», описание UnifiedPush, будильники, переключение сервера)
  переведены на «Wynd Push» во всех языках; ссылки на документацию ntfy.sh и
  авторство nopaste.net оставлены как факт об upstream;
- визуальная тема Wynd: бумага и чернила, Golos Text, светлая и тёмная темы;
- нет запечённого адреса ntfy.sh: адрес push-сервера передаёт Wynd, либо
  пользователь добавляет сервер вручную;
- сборки `standard` (GitHub, без Firebase) и `play` (Google Play); F-Droid —
  позже вместе с основным Wynd;
- версия и код сборки — из `version.properties` (Gradle читает файл, схема
  кода как у основного Wynd: `X*1 000 000 + Y*1 000 + Z`); тег
  `push-vX.Y.Z` собирает в CI черновик выпуска с удостоверением сборки,
  подписывает и публикует его владелец в «Подписи»;
- контракт с Wynd: read-only ContentProvider `${applicationId}.servers` со
  списком известных адресов и активным; переключение сервера
  (`ServerSwitcher`) перерегистрирует все UnifiedPush-подписки; экран
  подтверждения смены — после утверждения кадров.

## Установка

Скачайте `wynd-push.apk` из
[последнего выпуска](https://github.com/mixeme/wynd-push/releases/latest) и
установите на телефон с Android. Файл `wynd-push-unsigned.apk` — тот же APK до
подписи, для проверки удостоверения сборки; устанавливать его нельзя.
Сборка `standard` обновляется из выпусков сама, без магазина.

## Экраны

Светлая и тёмная темы, настоящие снимки приложения (OPPO CPH1931, Android 10):

| Главный экран | Настройки |
| --- | --- |
| ![Главный экран, светлая тема](docs/frames/2026-11-29-theme/main-list-light.png) | ![Настройки, светлая тема](docs/frames/2026-11-29-theme/settings-light.png) |
| ![Главный экран, тёмная тема](docs/frames/2026-11-29-theme/main-dark.png) | ![Настройки, тёмная тема](docs/frames/2026-11-29-theme/settings-dark.png) |

Правила форка:

- бизнес-код upstream не переписывать; изменения темы и бренда держать
  в ресурсах и перечислять здесь;
- новые строки интерфейса добавлять с переводом на русский;
- при обновлении upstream сверять расхождения по списку выше и не терять
  NOTICE.

## Upstream ntfy-android

This is the Android app for [ntfy](https://github.com/binwiederhier/ntfy) ([ntfy.sh](https://ntfy.sh)). You can find the app in [F-Droid](https://f-droid.org/packages/io.heckel.ntfy/) or the [Play Store](https://play.google.com/store/apps/details?id=io.heckel.ntfy), 
or as .apk files on the [GitHub releases page](https://github.com/binwiederhier/ntfy-android/releases).

If you're downloading the APKs from GitHub, they are signed with a certificate with the following SHA-256 fingerprint: `6e145d7ae685eff75468e5067e03a6c3645453343e4e181dac8b6b17ff67489d`. You can also query the DNS TXT records for `ntfy.sh` to find this fingerprint.

## Build
For up-to-date building instructions, please see the [official docs](https://docs.ntfy.sh/develop/#android-app).

## Translations
We're using [Weblate](https://hosted.weblate.org/projects/ntfy/) to translate the ntfy Android app. We'd love your participation.

<a href="https://hosted.weblate.org/engage/ntfy/">
<img src="https://hosted.weblate.org/widgets/ntfy/-/multi-blue.svg" alt="Translation status" />
</a>

## License
Made with ❤️ by [Philipp C. Heckel](https://heckel.io), distributed under the [Apache License 2.0](LICENSE).

Thank you to these fantastic resources:
* [RecyclerViewKotlin](https://github.com/android/views-widgets-samples/tree/main/RecyclerViewKotlin) (Apache 2.0)
* [Just another Hacker News Android client](https://github.com/manoamaro/another-hacker-news-client) (MIT)
* [Android Room with a View](https://github.com/googlecodelabs/android-room-with-a-view/tree/kotlin) (Apache 2.0)
* [Firebase Messaging Example](https://github.com/firebase/quickstart-android/blob/7147f60451b3eeaaa05fc31208ffb67e2df73c3c/messaging/app/src/main/java/com/google/firebase/quickstart/fcm/kotlin/MyFirebaseMessagingService.kt) (Apache 2.0)
* [Designing a logo with Inkscape](https://www.youtube.com/watch?v=r2Kv61cd2P4)
* [Foreground service](https://robertohuertas.com/2019/06/29/android_foreground_services/)
* [github/gemoji](https://github.com/github/gemoji) (MIT) for as data source for an up-to-date [emoji.json](https://raw.githubusercontent.com/github/gemoji/master/db/emoji.json) file
* [emoji-java](https://github.com/vdurmont/emoji-java) (MIT) has been stripped and inlined to use the emoji.json file
