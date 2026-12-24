# KuoteX

KuoteX — мессенджер для Android (Kotlin, Jetpack Compose) с личными и групповыми чатами, каналами, ботами, звонками и сквозным шифрованием для секретных чатов. Бэкенд построен на Firebase и на собственных сервисах Node.js и Python.

Подробное описание криптографии: **[E2E_PROTOCOL.md](E2E_PROTOCOL.md)**.

> **Важно про шифрование.** Сквозное шифрование (E2E) сейчас применяется **только в секретных чатах** (`secret_chats`). Обычные личные переписки, группы и каналы передаются и хранятся на стороне сервера в виде открытого текста, защищённого правилами доступа Firestore и TLS. Подробности — в [E2E_PROTOCOL.md](E2E_PROTOCOL.md).

---

## Возможности

- **Чаты:** личные переписки, группы, каналы, ответы и пересылка, запланированные сообщения, папки чатов, поиск.
- **Медиа:** фото, видео, видеозаметки, голосовые и аудиофайлы, документы, геопозиция, опросы, встроенный редактор изображений и видео (кадрирование, фильтры, надписи).
- **Истории и стримы:** истории (stories), живые трансляции с режимом «картинка в картинке».
- **Звонки:** аудио- и видеозвонки через WebRTC (`stream-webrtc-android`).
- **Боты:** каталог ботов, BotFather для создания ботов, Bot API, кнопки и веб-приложения (Mini Apps), платежи через Stars и VIP-подписку.
- **Подарки:** маркетплейс подарков и коллекционных предметов.
- **Несколько аккаунтов:** переключение между аккаунтами без повторного входа.
- **Настройки приватности:** правила видимости, контакты, сессии на других устройствах, список авторизованных сайтов.
- **Уведомления:** Firebase Cloud Messaging (FCM) и уведомления внутри приложения.
- **Оформление:** темы, обои, неоновое оформление.

---

## Безопасность

| Область | Что реализовано | Где в коде |
|---|---|---|
| Секретные чаты (E2E) | ECDH на P-256, HKDF-SHA256, AES-256-GCM по отдельному ключу на каждое направление, отпечаток для ручной сверки | `data/secret/SecretChatKeys.kt`, `data/secret/SecretChatRepository.kt` |
| Приватные ключи секретных чатов | Обёрнуты AES-GCM ключом из Android Keystore, исключены из резервных копий | `SecretChatKeys.kt` |
| Обычные чаты | Текст передаётся в Firestore без клиентского E2E-шифрования; доступ ограничен `firestore.rules` | `data/repository/FirestoreChatRepository.kt`, `firestore.rules` |
| Локальная база | SQLCipher (AES-256), пароль БД хранится в зашифрованном виде через Tink и Android Keystore | `data/SecureDatabaseHelper.kt`, `data/CryptoManager.kt` |
| Кэш сообщений | Текст и пути к вложениям шифруются Tink AES-256-GCM перед записью в Room | `data/CryptoManager.kt`, `FirestoreChatRepository.kt` |
| Ключи авторизации MTProto | `EncryptedSharedPreferences` (AES256-SIV/GCM), мастер-ключ в Android Keystore | `data/EncryptedAuthKeyStore.kt` |
| Вход | Firebase Authentication (Google Sign-In через Credential Manager) | `auth/FirebaseAuthManager.kt` |
| Проверка приложения | Firebase App Check (Play Integrity, в отладке — debug-провайдер) | `config/AppCheckInitializer.kt` |

Ограничения и известные проблемы перечислены в разделе [«Известные ограничения»](#известные-ограничения).

---

## Технический стек

### Клиент (Android)

| Компонент | Версия / примечание |
|---|---|
| Язык | Kotlin 2.2.10 |
| Сборка | Android Gradle Plugin 9.1.1, Gradle Kotlin DSL, KSP |
| UI | Jetpack Compose (BOM 2024.09.00), Material 3, Navigation Compose, Lottie |
| Платформа | `minSdk 24`, `targetSdk 36`, `compileSdk 36.1` |
| Локальная БД | Room 2.7.0 поверх SQLCipher 4.21.0 |
| Криптография | Google Tink 1.8.0, AndroidX Security Crypto, Android Keystore |
| Сеть | OkHttp 4.10.0, Retrofit 2.12.0, Moshi |
| Firebase | BOM 34.12.0: Auth, Firestore, Storage, Messaging (FCM), App Check, Remote Config, Analytics, AI (Gemini) |
| Медиа | Media3 1.5.1 (ExoPlayer, Transformer, Effect), CameraX, Coil 2.7.0, WebRTC |
| Фон | WorkManager 2.9.0 |
| Прочее | Koin (DI), Accompanist Permissions, ZXing (QR), Play Services Location |

Полный список версий — в `gradle/libs.versions.toml` и `app/build.gradle.kts`.

### Серверная часть

| Сервис | Стек | Каталог |
|---|---|---|
| Основной API (платежи, телефон, VIP, фото, Gemini, push) | Node.js 22, Express 5, firebase-admin, multer, AWS S3 SDK | `functions/`, `Dockerfile`, `railway.toml` |
| Bot API | Python, FastAPI, SQLAlchemy | `backend/` (`bot_api.py`, `models.py`, `payments.py`) |
| MTProto-транспорт, служебные скрипты | Python, `cryptography`, `google-cloud-firestore`, `firebase-admin` | `server/`, `notify_service.py` |

Основной контейнер собирается из `Dockerfile` (образ `node:22-bookworm-slim`), запускается командой `node railway.js` и деплоится на Railway. Подробнее — [docs/railway.md](docs/railway.md).

Правила безопасности Firebase находятся в `firestore.rules`, конфигурация — в `firebase.json` и `firestore.indexes.json`.

---

## Структура репозитория

```
app/                  Android-приложение (Kotlin, Compose)
  src/main/java/com/example/
    auth/             вход, аккаунты
    crypto/           AES-IGE (для MTProto)
    data/             репозитории, Room, Firestore, шифрование
    data/secret/      секретные чаты (E2E)
    mtproto/          реализация MTProto-клиента (отдельный слой)
    ui/               экраны и компоненты Compose
functions/            Node.js-сервисы (Railway / Firebase)
backend/              Python Bot API
server/               Python MTProto-транспорт и служебные скрипты
docs/                 документация по отдельным функциям
firestore.rules       правила доступа Firestore
E2E_PROTOCOL.md       описание криптографии
```

---

## Быстрый старт

### Требования

- Android Studio с поддержкой AGP 9.x, JDK 17
- Android SDK для `compileSdk 36`
- Файл `google-services.json` для `app/` (Firebase)
- Node.js 22 для `functions/`, Python 3 для `server/` и `backend/`

### Сборка приложения

```bash
./gradlew :app:assembleDebug
```

Публичные настройки читаются из переменных окружения или файла `.env` в корне:
`GIPHY_API_KEY`, `TENOR_API_KEY`, `KUOTEX_API_BASE_URL`, `KUOTEX_AI_BASE_URL`. Секреты в клиент не попадают — `BuildConfig` содержит только публичные значения.

Тесты:

```bash
./gradlew :app:testDebugUnitTest
```

Тесты секретных чатов — `com.example.data.secret.SecretChatKeysTest` (JVM) и `DeviceKeyExchangeTest` (на устройстве, нужен Android Keystore). Правила Firestore проверяются через эмулятор, см. [docs/contacts-secret-chats.md](docs/contacts-secret-chats.md).

### Запуск серверной части

```bash
cd functions
npm ci
npm run start:local     # читает ../.env.railway и ../.env.gemini
```

Шаблоны переменных окружения: `.env.example`, `.env.railway.example`, `.env.gemini.example`. Файлы `.env*` с секретами не коммитятся.

### Тесты серверной части

```bash
cd functions && npm test
cd server && pytest
```

---

## Документация

| Документ | Содержание |
|---|---|
| [E2E_PROTOCOL.md](E2E_PROTOCOL.md) | Криптография: секретные чаты, хранение ключей, границы защиты |
| [docs/contacts-secret-chats.md](docs/contacts-secret-chats.md) | Контакты и пошаговая инструкция по секретным чатам |
| [docs/chat-attachments.md](docs/chat-attachments.md) | Вложения в чатах |
| [docs/PHONE_CHANGE.md](docs/PHONE_CHANGE.md) | Смена номера телефона |
| [docs/GOOGLE_SERVICES.md](docs/GOOGLE_SERVICES.md) | Настройка Firebase и `google-services.json` |
| [docs/railway.md](docs/railway.md) | Деплой API на Railway |
| [docs/railway-photos.md](docs/railway-photos.md) | Фото профиля и хранение на Railway |
| [docs/kuotex-vip.md](docs/kuotex-vip.md) | VIP-подписка |
| [docs/kuotex-stars.md](docs/kuotex-stars.md) | Внутренняя валюта Stars |
| [BOT_API_README.md](BOT_API_README.md) | Bot API |

---

## Известные ограничения

- **E2E только для секретных чатов.** Обычные чаты, группы и каналы не шифруются на клиенте. Сервер (Firebase) видит их содержимое. Это следует учитывать, прежде чем обещать пользователям приватность переписки.
- **Собственный протокол секретных чатов не аудировался.** Это не Signal Protocol: нет X3DH, PQXDH, Double Ratchet и Sender Keys. Ключи не меняются на каждое сообщение, поэтому компрометация ключа сеанса раскрывает его историю.
- **Секретные чаты — только текст до 4096 символов**, без вложений и пересылки, и только при наличии сети. Push-уведомления для них не реализованы.
- **Сервер видит метаданные:** участников, время, отправителя и длину сообщений.
- **Разрешён открытый HTTP.** В `res/xml/network_security_config.xml` задано `cleartextTrafficPermitted="true"`, а в `AndroidManifest.xml` — `usesCleartextTraffic="true"`. Перед релизом это нужно ограничить доменами, которые работают только по HTTPS.
- **Резервный пароль БД хранится открыто.** В `CryptoManager.getDatabasePassphrase` сырой пароль записывается в `SharedPreferences` (ключ `db_passphrase_raw`) наряду с зашифрованным вариантом. Это ослабляет SQLCipher, если злоумышленник получит доступ к файлам приложения.
- **Слой MTProto не подключён к основному потоку.** Модуль `mtproto/` и класс `TDLib` есть в репозитории, но `MTProtoManager` в приложении нигде не создаётся, а `TDLib.sendRequest` содержит заглушку («симуляция»). Основной обмен данными идёт через Firebase (Firestore, Storage, FCM).
- **Заглушка WebSocket.** `data/WebSocketManager.kt` ссылается на тестовый адрес `wss://echo.websocket.org` и требует замены на реальный сервер.
- **Звонки и стримы.** Медиа передаётся через WebRTC. Сквозное шифрование звонков отдельно не реализовано поверх WebRTC.

---

## Лицензия и контакты

Укажите лицензию проекта и контакты для сообщений о уязвимостях.
