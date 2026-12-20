# Задача: доработка личного форка `DevEmperor/DictateKeyboard` (v6.5.1) — screen-off запись из клавиатуры и локскрина, Quick Settings Tile и сохранение в `.md` (Obsidian `raw/`)

## 1. Контекст и цель
Форк на базе upstream `https://github.com/DevEmperor/DictateKeyboard` (v6.5.1, Apache 2.0, основа FlorisBoard, пакет `dev.patrickgold.florisboard.dictate.*`).
Целевое устройство: **Google Pixel 9 (Android 16/17)**, диктовка **RU + EN** через существующий **OpenRouter BYOK** (`openai/gpt-4o-mini-transcribe`).
Локальный Obsidian vault (`dimamorar/big-brain`, папка `raw/`) синхронизируется на телефоне через **GitSync**.

**Цель:** добавить три надёжные возможности, не ломая существующий функционал:
1. Непрерывная запись аудио в фоне и при выключенном экране (`screen-off`) — **в том числе при старте из самой клавиатуры без необходимости включать Floating Button**.
2. Мгновенный запуск/остановка записи с экрана блокировки и из любого приложения через Quick Settings Tile (плюс опционально AppWidget).
3. Прямое сохранение транскрипций в новые уникальные `.md` файлы выбранной через Android SAF папки (`raw/`), с персистентной офлайн-очередью ретраев без потери аудио.

## 2. Инварианты и ограничения (Non-goals)
- **Не ломать upstream-функционал:** Classic dictation layout (кнопка Record, ряд промптов, панель редактирования), OpenRouter BYOK, обычная вставка текста в активное поле ввода.
- **Плавающая кнопка не требуется для фоновой/screen-off записи:** если запись стартовала из клавиатуры, она должна продолжаться при скрытии клавиатуры и выключении экрана сама по себе (через `VoiceNoteCaptureService`), без включения Floating Button и `DictateAccessibilityService`. При повторном открытии клавиатуры UI подхватывает текущее состояние активной записи.
- **Кнопки громкости не трогать:** не перехватывать аппаратные качельки громкости (Volume Up/Down).
- **Файлы в `raw/` иммутабельны:** создавать только новые уникальные `.md` файлы, никогда не перезаписывать и не редактировать существующие.
- **Сборка upstream:** в `app/build.gradle.kts` есть `preBuild`-проверки нативных библиотек `verifySherpaOnnxLibs` (`tools/fetch-sherpa-onnx.sh`) и `verifyBergamotLib` (`tools/bergamot/build-android.sh`). Перед началом кодинга убедись, что проект собирается (`./gradlew :app:assembleDebug` и unit-тесты).
- **Минимальный diff:** изолируй новый код в отдельном пакете (например `dev.patrickgold.florisboard.dictate.capture.*`), минимально трогая ядро FlorisBoard. Никаких захардкоженных API-ключей или путей.

## 3. Архитектура и требования по модулям

### Модуль A: Фоновая и screen-off запись (`VoiceNoteCaptureService`)
- **Почему отдельный сервис:** сейчас `FlorisImeService` обрывает запись при скрытии клавиатуры, а `DictateAccessibilityService` требует включения плавающей кнопки и всё равно останавливается при выключении экрана (нет `WAKE_LOCK`). Вынос записи в выделенный foreground service решает обе проблемы сразу — и для клавиатуры, и для Quick Settings Tile.
- **Manifest:**
  - Добавить `<uses-permission android:name="android.permission.WAKE_LOCK"/>`.
  - Объявить `<service android:name="...VoiceNoteCaptureService" android:foregroundServiceType="microphone" android:exported="false"/>`.
- **Поведение сервиса:**
  - При старте вызывает `startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)`.
  - Берёт `PowerManager.PARTIAL_WAKE_LOCK` с явным предохранительным таймаутом (например, 60 мин) и гарантированным `release()` в `finally` / `onDestroy()`.
  - Запись переживает скрытие/сворачивание клавиатуры, смену приложения, блокировку и `ACTION_SCREEN_OFF` **без Floating Button**.
  - **Интеграция с `FlorisImeService`:** при включённой настройке фоновой записи клавиатура убирает принудительный `stashRecordingOnHide(this)` в `onWindowHidden()` (`FlorisImeService.kt:553`), запускает `VoiceNoteCaptureService` через ту же минимальную прозрачную `CaptureTrampolineActivity` (гарантирует прохождение Android 14–17 `while-in-use` проверки `RECORD_AUDIO` для `FOREGROUND_SERVICE_TYPE_MICROPHONE` без `SecurityException`) и подписывается на его `StateFlow`. Когда клавиатура сворачивается — запись не прерывается; когда клавиатура открывается снова — она сразу показывает активный статус/таймер записи и позволяет остановить или отменить её. Если при остановке есть активный `InputConnection` — текст вставляется в поле (как обычно); если поля нет или запись шла в режиме «в файл» — сохраняется в `.md`.
  - Единый state/mutex координатор записи: второй старт не открывает параллельный `AudioRecord`/`MediaRecorder` — тап по Tile/уведомлению/кнопке Record корректно останавливает текущую запись.
  - Постоянное уведомление с `Ongoing=true`, таймером записи и action-кнопками на локскрине: **«Стоп и сохранить»** (`ACTION_STOP_SAVE`) и **«Отмена»** (`ACTION_CANCEL`).
  - Референс реализации `FOREGROUND_SERVICE_MICROPHONE` + `PARTIAL_WAKE_LOCK`: `https://github.com/trevornk/ramblr`.

### Модуль B: Запуск с экрана блокировки и из любого места
- **Обязательно — Quick Settings Tile (`DictateCaptureTileService : TileService`):**
  - Manifest: `android:permission="android.permission.BIND_QUICK_SETTINGS_TILE"`, `android:exported="true"`, `<action android:name="android.service.quicksettings.action.QS_TILE"/>`, `META_DATA_TOGGLEABLE_TILE=true`.
  - **Критичное ограничение Android 14–16/17 (Google Issue #377528724):** прямой вызов `startForegroundService()` с `FOREGROUND_SERVICE_TYPE_MICROPHONE` из `TileService.onClick()` блокируется ОС.
  - **Обязательный паттерн запуска:** из `TileService.onClick()` вызывать `startActivityAndCollapse(PendingIntent)` (API 34+, fallback для более старых API), открывая минимальную прозрачную `CaptureTrampolineActivity` с атрибутами:
    - `android:showWhenLocked="true"`
    - `android:turnScreenOn="true"`
    - `android:excludeFromRecents="true"`
    - `android:noHistory="true"`
    - `android:theme="@android:style/Theme.Translucent.NoTitleBar"`
  - В `CaptureTrampolineActivity`:
    - Если запись не идёт → проверить `RECORD_AUDIO` и наличие сохранённого SAF URI. Если не хватает прав/папки — запросить разблокировку (`KeyguardManager.requestDismissKeyguard`) и открыть экран настройки; если всё ок → запустить `VoiceNoteCaptureService` (`ACTION_START_TO_FILE`) и сразу `finish()`.
    - Если запись уже идёт → отправить `ACTION_STOP_SAVE` в `VoiceNoteCaptureService` и сразу `finish()`.
  - Синхронизировать состояние плитки (`Tile.STATE_ACTIVE` / `Tile.STATE_INACTIVE`, subtitle «Запись…» / «Готово») через `TileService.requestListeningState(...)`.
  - Референс TileService в этой же кодовой базе: `https://github.com/pshaddad89/DictateKeyboard`.
- **Опционально (отдельный слайс, выключаемо в настройках):**
  - **AppWidget (`AppWidgetProvider`)**: компактная кнопка Start/Stop, запускающая тот же `PendingIntent` на `CaptureTrampolineActivity` (работает на домашнем экране и на swipe-left панели локскрина Pixel в Android 16/17 QPR2; референс только идеи виджета: `https://github.com/Luxx1993/unisono-diktat`).

### Модуль C: Сохранение в `.md` (SAF) + персистентная офлайн-очередь
- **Настройка папки (SAF):**
  - В настройках Dictate добавить секцию **«Голосовые заметки в файл (Markdown)»**: выбор папки через `ActivityResultContracts.OpenDocumentTree()`, сохранение персистентных прав `contentResolver.takePersistableUriPermission(uri, FLAG_GRANT_READ_URI_PERMISSION or FLAG_GRANT_WRITE_URI_PERMISSION)`, отображение читаемого пути и статуса доступа (`DocumentFile.fromTreeUri(ctx, uri)?.canWrite() == true`), плюс кнопка «Проверить запись» / «Сбросить папку».
- **Маршрутизация результата транскрипции:**
  - Запуск через Tile / виджет / остановка записи без активного `InputConnection` (или при явно включённом режиме «Сохранять в файл») → запись в `.md` через SAF.
  - Обычная диктовка через клавиатуру при наличии активного поля ввода → вставка в поле (как в upstream).
- **Формат `.md` файла:**
  - Имя файла: `YYYY-MM-DD-HHmmss.md` по локальному времени устройства. При коллизии имени (файл уже существует в `DocumentFile`) — добавлять суффикс `-2`, `-3` (или 4-символьный hex). Никогда не перезаписывать существующий файл.
  - Содержимое (UTF-8, LF):
    ```markdown
    ---
    origin: voice
    captured: YYYY-MM-DD
    created_at: YYYY-MM-DDTHH:mm:ss+HH:MM
    ---

    <текст транскрипции>
    ```
  - Переиспользовать существующий OpenRouter BYOK клиент (`openai/gpt-4o-mini-transcribe`) и настройки языка/промпта (опциональный постобрабатывающий промпт для заметок — выключен по умолчанию или выбирается в настройках).
- **Надёжность и офлайн-очередь:**
  - Записанное аудио сразу сохраняется в `filesDir/voice_queue/<uuid>.<ext>` и регистрируется в персистентном состоянии очереди (Room или атомарно перезаписываемый `queue.json` через `.tmp` + rename) со статусами: `PENDING_TRANSCRIPTION` → `TRANSCRIBING` → `PENDING_WRITE` → `DONE` / `FAILED`.
  - Если API вернул ошибку / нет сети / таймаут — аудио остаётся в очереди, запускается `WorkManager` (`OneTimeWorkRequest` с `Constraints(requiredNetworkType = NetworkType.CONNECTED)` и `BackoffPolicy.EXPONENTIAL`).
  - Если транскрипция уже получена, но SAF-папка временно недоступна — сохраняется готовый текст в очереди (`PENDING_WRITE`), чтобы не тратить повторный API-вызов при ретрае записи.
  - Локальный аудио-файл удаляется **только** после успешной записи, `flush()` и закрытия выходного потока `.md` файла.
  - Минимальный экран/блок в настройках: счётчик элементов в очереди, последняя ошибка, кнопка **«Повторить сейчас»** и **«Поделиться/экспортировать»** на случай битого SAF URI.

## 4. Edge cases, которые нужно обработать явно
1. **Входящий звонок / потеря `AudioFocus`:** корректно завершить и сохранить уже записанный фрагмент в очередь, не потерять аудио и освободить `WAKE_LOCK`.
2. **Повторный тап по плитке / уведомлению / кнопке Record во время записи:** останавливает запись и запускает пайплайн транскрибации → вставка или `.md` (не стартует вторую запись).
3. **Короткая случайная запись (< 1 с) или пустая транскрипция:** не создавать пустой `.md`, показать короткое уведомление/тост, очистить временный файл.
4. **Длинная запись (лимит размера OpenRouter audio API):** проверить текущий лимит/формат аудио в upstream; при приближении к лимиту (или по порогу длительности) либо аккуратно резать на чанки и склеивать текст, либо ограничить максимальную длительность сегмента с авто-сохранением и явной нотификацией (выбери простейшее надёжное решение, задокументируй в коде).
5. **Отозванные права SAF / удалённая папка:** транскрипция не теряется, запись остаётся в `PENDING_WRITE`, уведомление ведёт в настройки перевыбрать папку.
6. **Оптимизация батареи (Doze):** в настройках секции добавить индикатор `PowerManager.isIgnoringBatteryOptimizations(packageName)` и кнопку перехода в системные настройки батареи для приложения.
7. **Блокировка экрана при `showWhenLocked`:** проверить, что `CaptureTrampolineActivity` не оставляет пустое окно в Recents и не перехватывает фокус после старта сервиса.

## 5. Инкрементальный план реализации (маленькими проверяемыми слайсами)
1. **Slice 0 (Baseline):** изучи существующий пайплайн записи/транскрибации в `dev.patrickgold.florisboard.dictate.*` (аудио-рекордер, OpenRouter провайдер, `FlorisImeService`, preferences). Проверь сборку и существующие тесты.
2. **Slice 1 (SAF + Markdown Writer + Queue State Machine):** реализуй генератор имён с защитой от коллизий, рендер YAML frontmatter, SAF writer и персистентную очередь с `WorkManager`. Покрой чистую логику (имена, коллизии, frontmatter, переходы состояний очереди, retry при `PENDING_WRITE` без повторного API-вызова) unit-тестами.
3. **Slice 2 (`VoiceNoteCaptureService` + `WAKE_LOCK` + интеграция с клавиатурой):** реализуй экран-независимый microphone FGS с `PARTIAL_WAKE_LOCK`, единым mutex записи, notification actions (`Stop & Save`, `Cancel`) и привязкой `FlorisImeService` к `StateFlow` сервиса (чтобы запись из клавиатуры переживала скрытие и `screen-off` без Floating Button).
4. **Slice 3 (Quick Settings Tile + `CaptureTrampolineActivity`):** реализуй `DictateCaptureTileService` + `CaptureTrampolineActivity` с `showWhenLocked`/`turnScreenOn` и синхронизацией состояния плитки + UI настроек (SAF-папка, очередь, статус батареи).
5. **Slice 4 (Опционально — отдельным коммитом):** `AppWidgetProvider` за переключателем в настройках (по умолчанию выключен).

## 6. Критерии приёмки (Definition of Done)
- [ ] `./gradlew :app:assembleDebug` и unit-тесты проходят без ошибок и предупреждений по новым файлам.
- [ ] Unit-тесты покрывают: формат имени и разрешение коллизий, YAML frontmatter, переходы состояний очереди (offline retry + сохранение текста при ошибке SAF без повторного запроса к OpenRouter).
- [ ] **Сценарий 1 (Клавиатура + Screen-off без Floating Button):** старт записи из Classic layout клавиатуры → скрытие клавиатуры и выключение экрана на 2+ минуты → разблокировка / открытие клавиатуры или кнопка в уведомлении → запись не прерывалась, результат вставляется в поле (если открыто) или сохраняется в `.md` в `raw/`.
- [ ] **Сценарий 2 (Локскрин + Tile):** экран заблокирован → шторка → тап по плитке Dictate → запись стартует без `SecurityException` и без необходимости открывать приложение; повторный тап или кнопка в уведомлении останавливает и сохраняет `.md`.
- [ ] **Сценарий 3 (Офлайн):** режим полёта → запись → остановка → аудио в очереди, `.md` ещё нет → включение сети → `WorkManager` автоматически транскрибирует и создаёт `.md`, затем удаляет временное аудио.
- [ ] **Сценарий 4 (Регрессия):** обычная диктовка в текстовое поле через Classic layout работает как в upstream v6.5.1, кнопки громкости не перехватываются.
- [ ] В отчёте после реализации укажи: список изменённых файлов, результаты Gradle-сборки и тестов, и что требует ручной проверки на физическом Pixel 9.
