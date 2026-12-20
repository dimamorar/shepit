# Shepit — Исследование, аудит форков и рекомендуемая архитектура

**Репозиторий:** `dimamorar/shepit` (форк upstream `DevEmperor/DictateKeyboard` v6.5.1, Apache 2.0, основа FlorisBoard)  
**Целевое устройство:** Google Pixel 9 (Android 16/17)  
**Стек диктовки:** RU + EN через OpenRouter BYOK (`openai/gpt-4o-mini-transcribe`, ~$0.18/ч, лучшее сохранение латиницы и терминов в двуязычной речи)  
**Хранилище заметок:** Obsidian vault `dimamorar/big-brain` (ветка `main`, папка `raw/`), локально синхронизируемый на телефоне через **GitSync**.

---

## 1. Находки по upstream `DevEmperor/DictateKeyboard` (v6.5.1)

- **Что уже отлично и сохраняем:**
  - Classic dictation layout (крупная кнопка `Record`, ряд промптов, панель редактирования `Select All / Undo / Copy / Clipboard / Emoji / # / Delete`, `Space` + `Enter`).
  - OpenRouter BYOK клиент и гибкие промпты постобработки.
  - В `AndroidManifest.xml` уже объявлены `RECORD_AUDIO`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`.
  - В `app/build.gradle.kts` есть `preBuild`-проверки нативных библиотек: `verifySherpaOnnxLibs` (`tools/fetch-sherpa-onnx.sh`) и `verifyBergamotLib` (`tools/bergamot/build-android.sh`).
- **Почему текущая запись обрывается при сворачивании клавиатуры:**
  - Это **не ограничение Android**, а явное решение в коде upstream: в `app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt` (строки 547–553) метод `onWindowHidden()` вызывает `DictateController.stashRecordingOnHide(this)`, принудительно останавливая запись при скрытии окна клавиатуры.
  - Запись из Floating Button (`DictateAccessibilityService`) переживает скрытие клавиатуры и скроллинг, но **останавливается при выключении экрана**, так как в upstream нет `WAKE_LOCK`.

---

## 2. Аудит форков `DevEmperor/DictateKeyboard` (149 форков на 20.12.2026)

Готового форка, объединяющего **screen-off запись + старт с локскрина + запись в `.md` файлы**, нет (`showWhenLocked` не используется ни в одном активном форке).

Полезные референсы из существующих форков (смотреть реализацию, но форкать чистый upstream):

| Репозиторий | Что полезного | Применимость для Shepit |
|---|---|---|
| [`pshaddad89/DictateKeyboard`](https://github.com/pshaddad89/DictateKeyboard) (+45 коммитов, 15.12.2026) | Реализован `TileService` (`BIND_QUICK_SETTINGS_TILE`) в кодовой базе `DictateKeyboard` v6.5.0 | **Главный референс** для интеграции плитки Quick Settings |
| [`Luxx1993/unisono-diktat`](https://github.com/Luxx1993/unisono-diktat) (★3, +105/-115, 19.12.2026) | Реализован `APPWIDGET` (виджет для главного экрана) | Референс только для виджета; как базу не брать (сильно разошёлся с upstream) |
| [`Ivan-Malinovski/slim-dictate`](https://github.com/Ivan-Malinovski/slim-dictate) (★13, v6.5.0-slim.4) | Облегчённый форк с упором на плавающую пилюлю и контекст экрана | Справочно |
| [`DovieW/android-dictation`](https://github.com/DovieW/android-dictation) (+9 коммитов, v0.2.0) | Старт удержанием Volume Down | На данном этапе **не используем** (качельки громкости не трогаем) |
| [`trevornk/ramblr`](https://github.com/trevornk/ramblr) (отдельный проект) | `FOREGROUND_SERVICE_MICROPHONE` + `PARTIAL_WAKE_LOCK` для непрерывной screen-off записи | **Главный референс** для screen-off foreground service |

---

## 3. Ограничения Android 14–17 на Pixel 9 (проверено по официальной документации)

1. **Экран блокировки Pixel 9:**
   - На главном экране блокировки рядом с часами (как слот виджетов на iOS) сторонних виджетов нет; две нижние кнопки ограничены фиксированным списком Google.
   - На Pixel 9 (Android 16/17 QPR2) есть **виджеты на локскрине свайпом влево** (`Settings → Display & touch → Lock screen → Widgets on lock screen`), но самый быстрый нативный путь — **шторка → плитка Quick Settings (`TileService`)**.
2. **Запуск `FOREGROUND_SERVICE_TYPE_MICROPHONE` из `TileService` (Google Issue #377528724):**
   - Прямой вызов `startForegroundService()` с типом `microphone` из `TileService.onClick()` блокируется на Android 14–17 (`SecurityException` / `ForegroundServiceStartNotAllowedException`).
   - Рабочий паттерн: `TileService.onClick()` вызывает `startActivityAndCollapse(PendingIntent)` → открывает минимальную прозрачную `CaptureTrampolineActivity` (`showWhenLocked="true"`, `turnScreenOn="true"`, `excludeFromRecents="true"`, `noHistory="true"`), которая мгновенно запускает `VoiceNoteCaptureService` и вызывает `finish()`.
3. **Запуск `FOREGROUND_SERVICE_TYPE_MICROPHONE` из клавиатуры (`InputMethodService`):**
   - По [официальной документации Android](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start), активный IME освобождён от `ForegroundServiceStartNotAllowedException`, **но** для `while-in-use` разрешений (`RECORD_AUDIO`) на Android 14+ действует более строгая проверка: прямой старт microphone FGS без видимой Activity может бросить `SecurityException`.
   - **Единое решение:** запускать `VoiceNoteCaptureService` через ту же минимальную прозрачную `CaptureTrampolineActivity` и из клавиатуры, и из Quick Settings Tile, и из виджета. Это даёт 100% надёжность на Android 15–17 и полностью избавляет от необходимости включать Floating Button / Accessibility Service.

---

## 4. Рекомендуемая архитектура

```
Триггеры старта:
  1. Клавиатура (FlorisImeService, Classic layout)  ──┐
  2. Quick Settings Tile (DictateCaptureTileService) ──┼──► CaptureTrampolineActivity
  3. [Опционально] AppWidget (AppWidgetProvider)     ──┘    (transparent, showWhenLocked,
                                                             turnScreenOn, noHistory)
                                                                       │
                                                                       ▼
                                                            VoiceNoteCaptureService
                                                        (FOREGROUND_SERVICE_MICROPHONE
                                                         + PARTIAL_WAKE_LOCK + Ongoing Notif)
                                                                       │
                                                    [StateFlow + единый Mutex координатор]
                                                    ◄── FlorisImeService подписывается на UI-статус
                                                                       │
                                                            Остановка записи
                                                       (кнопка в IME / Tile / Notif)
                                                                       │
                                                                       ▼
                                                    Персистентная очередь (filesDir/voice_queue/)
                                                    PENDING_TRANSCRIPTION ─► OpenRouter BYOK
                                                                                   │
                                                    ┌──────────────────────────────┴───────────────────────────┐
                                                    ▼                                                          ▼
                                       Есть активный InputConnection                              Запуск с локскрина / нет поля /
                                       (обычная диктовка из клавиатуры)                           режим «Сохранять в файл»
                                                    │                                                          │
                                                    ▼                                                          ▼
                                          Вставка текста в поле                                     SAF Markdown Writer (`raw/`)
                                                                                                 `YYYY-MM-DD-HHmmss.md` + frontmatter
                                                                                                    (PENDING_WRITE при сбое SAF,
                                                                                                     WorkManager retry, без потерь)
```

### Ключевые архитектурные принципы
- **Изоляция от ядра FlorisBoard:** весь новый код в отдельном пакете `dev.patrickgold.florisboard.dictate.capture.*`, чтобы сохранять лёгкий `git merge upstream/main`.
- **Без Floating Button / Accessibility Service:** фоновая и screen-off запись из клавиатуры работает нативно через `VoiceNoteCaptureService`, без оверлеев и лишних разрешений.
- **Zero data loss:** аудио сохраняется локально до транскрибации; текст сохраняется в очереди (`PENDING_WRITE`) при временной недоступности SAF-папки; временный аудиофайл удаляется только после `flush()` и закрытия `.md` файла.
- **Иммутабельность `raw/`:** создаются только новые уникальные `.md` файлы (`YYYY-MM-DD-HHmmss.md`, суффикс `-2`/`-3` при коллизии). GitSync автоматически подхватывает и пушит их в `dimamorar/big-brain`.
