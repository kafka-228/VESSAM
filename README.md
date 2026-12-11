# VESSAM

Локальный музыкальный плеер для Android 10+ (`com.vessam.music`). Первый этап включает экран медиатеки и фоновое воспроизведение. Дальнейшие этапы описаны в [SPEC.md](SPEC.md).

## Использование

Разрешите доступ к аудио. VESSAM читает индекс MediaStore и обновляет список при изменении файлов. Для выбора трека доступны поиск, сортировка и фильтр избранного. Нажатие на трек запускает очередь в порядке текущего списка. Нижняя панель управляет воспроизведением и позицией. При сворачивании приложения остаются доступны системное медиауведомление, экран блокировки и совместимые кнопки гарнитуры.

Плеер использует поддерживаемые устройством декодеры и экстракторы Media3 для локального аудио. Обложки загружаются по мере прокрутки. Избранное сохраняется в Room, сортировка в DataStore. Язык интерфейса определяется языком устройства.

## Сборка и проверка

JDK 17, Android SDK 35, Build Tools 35.0.0, Gradle Wrapper 8.11.1, AGP 8.10.1 и Kotlin 2.2.21. Compose BOM 2025.05.01 и Media3 1.7.1. В Android Studio укажите JDK 17 и путь к SDK. В Codex Cloud из каталога проекта выполните:

```bash
./scripts/setup-cloud-android.sh
source scripts/android-env.sh
```

Из корня проекта:

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
# С подключённым устройством или эмулятором API 29+
./gradlew :app:connectedDebugAndroidTest
```

APK создаётся в `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions при push, pull request или ручном запуске выполняет сборку, модульные тесты и lint, загружает APK в **Artifacts → vessam-debug-apk** и запускает инструментальный тест на Android 15. Тест создаёт и удаляет собственный WAV, выбирает его через UI и проверяет воспроизведение после ухода Activity в фон.

## Структура

- `library/` — запросы MediaStore, фильтрация, Room и DataStore.
- `playback/` — ExoPlayer и MediaSessionService для системного управления.
- `MusicViewModel.kt` — состояние медиатеки и связь с сервисом через MediaController.
- `ui/` — Compose-интерфейс, обложки и транспортные кнопки.
