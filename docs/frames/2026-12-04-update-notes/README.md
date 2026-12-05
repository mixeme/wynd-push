# Wynd Push — заметки выпуска на экране обновления, 04.12.2026

Настоящие снимки приложения, не эскизы.

## Что исправлено

Владелец 04.12: «Текст про Что нового не надо выравнивать по центру».

Причина — не выравнивание в разметке, а тело релиза на GitHub: длинные
строки перенесены с отступом в два пробела. `TextView` рисует отступ как
есть, поэтому строки шли лесенкой и заметки выглядели выровненными по
центру.

Исправление — `ReleaseNotes.plain`: отступы снимаются у каждой строки
(`paragraph.lines().joinToString("\n") { it.trim() }`), порядок строк и
пустые строки между абзацами сохраняются. Сама разметка экрана не менялась.

## Кадры

- Сборка: `standardDebug` 0.1.4-debug из ветки `redesign-screens`.
- Устройство: эмулятор Android 10 (API 29), 720 × 1600, плотность 320,
  язык ru-RU, AVD `wynd-push-720`.
- Рендер: debug-only `DesignPreviewActivity`, экран `update-notes` —
  настоящий `activity_update.xml` с настоящим телом релиза 0.1.4
  (`STUB_UPDATE_NOTES`). Абзац про `wynd-push-unsigned.apk` отброшен
  прежним правилом, как и на живом экране.

| Кадр | Что показывает |
| --- | --- |
| `update-notes-light.png` | «Обновление Wynd Push», версия 0.1.4, заметки по левому краю; светлая тема |
| `update-notes-dark.png` | То же в тёмной теме |

## Проверки

- `ReleaseNotesTest.stripsWrappedLineIndentation` — строки с отступом
  в два пробела выходят без отступа.
- `:app:testStandardDebugUnitTest` — зелёные; `:app:assembleStandardDebug`
  собрался.

## Суммы

```
58513c74594d3d7506ec450b8b1f40f4828fb4bf8a9782fe585203524a25525d  update-notes-dark.png
9809b0fe7e0943f764a66e63c3ca32491b1bed441cc392eadac938a5b8b709d5  update-notes-light.png
```
