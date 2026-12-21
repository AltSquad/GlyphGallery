# Glyph Gallery (MD3 Expressive)

Открытый Android-аналог Glyph Museum для Nothing Phone (3) (`25x25`, 489 LED) и Nothing Phone (4a) Pro (`13x13`, 137 LED) на Jetpack Compose и Material 3 Expressive — с децентрализованной библиотекой на GitHub, без закрытого бэкенда, рекламы и трекеров.

## Децентрализованная библиотека на GitHub
Каждый автор хранит дизайны в своём публичном репозитории с фиксированным именем и тегом:
- Имя репозитория: **`glyph-gallery-library`**
- Topic: **`glyph-gallery`**
- Структура:
  - `manifest.json` — метаданные библиотеки и список записей (до 50 файлов)
  - `glyphs/<slug>.json` — кадры в открытом формате (`v: 1` для `489 LED`, `v: 4` для `137 LED`, яркость `0..255`, до `60` кадров, до `2 МБ`)

### Безопасность
- **GitHub Device Flow** (`github.com/login/device`) — `client_secret` **не хранится** в APK.
- **Альтернативный вход по Fine-grained токену** — пользователь может выдать доступ строго к одному репозиторию `glyph-gallery-library` (`Contents: Read and write`).
- Токен шифруется через **Android Keystore (`AES/GCM/NoPadding`)**.
- Перед показом каждый внешний JSON проходит строгую валидацию схемы, размеров, диапазона `0..255` и защиту от path traversal (`../`).
- Запросы к GitHub кэшируются по **`ETag` (`If-None-Match` -> `304`)**, чтобы не тратить rate limit API.
- Поддерживается локальное скрытие авторов прямо из карточки дизайна.

### Настройка OAuth Client ID
1. Создайте GitHub OAuth App и включите **Device Flow**.
2. Передайте `-PGITHUB_CLIENT_ID=<ваш_id>` при сборке **или** введите Client ID прямо в приложении (`Профиль -> OAuth Client ID`).

## Подключение реального железа Nothing (`OpenGlyphClient`)
Проект собирается из коробки без проприетарных бинарников и AAR. Связь с системным сервисом `com.nothing.thirdparty/.GlyphService` реализована напрямую через открытый Binder-транспорт `OpenGlyphClient` (`app/src/main/java/app/altsquad/glyphgallery/openglyph/OpenGlyphClient.kt`).

## Сборка
Workflow `.github/workflows/android-debug-build.yml` (JDK 17, AGP 8.9.1, `compileSdk = 36`, Compose BOM `2025.09.00`, Material 3 `1.5.0-alpha11`) собирает подписанный APK при наличии секретов подписи и неподписанный release APK для F-Droid.

## Лицензия
Проект распространяется под лицензией [MIT](LICENSE).
