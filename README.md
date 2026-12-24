# KuoteX

KuoteX — мессенджер для Android (Kotlin, Jetpack Compose) с личными и групповыми чатами, каналами, ботами, звонками и сквозным шифрованием для секретных чатов.

Стек построен так: клиент на Android работает напрямую с **Firebase** (Auth, Firestore, Storage, FCM), а серверные обработчики (платежи, смена номера, VIP и Stars, Gemini, фото, webhooks) работают на **Railway** как HTTP-сервис Node.js 22.

- Подробное описание криптографии: **[E2E_PROTOCOL.md](E2E_PROTOCOL.md)**.
- Развёртывание на Railway: **[docs/railway.md](docs/railway.md)**.

> **Важно про шифрование.** Сквозное шифрование (E2E) применяется **только в секретных чатах** (`secret_chats`). Личные переписки, группы и каналы хранятся на стороне сервера в открытом виде и защищены правилами доступа Firestore и TLS. Подробности — в [E2E_PROTOCOL.md](E2E_PROTOCOL.md).

---

## Возможности

- **Чаты:** личные переписки, группы, каналы, ответы и пересылка, запланированные сообщения, папки чатов, поиск.
- **Медиа:** фото, видео, видеозаметки, голосовые и аудиофайлы, документы, геопозиция, опросы, встроенный редактор изображений и видео.
- **Истории и стримы:** истории (stories), живые трансляции с режимом «картинка в картинке».
- **Звонки:** аудио- и видеозвонки через WebRTC (`stream-webrtc-android`).
- **Боты:** каталог ботов, BotFather, Bot API, кнопки и веб-приложения (Mini Apps), платежи через Stars и VIP-подписку.
- **Подарки:** маркетплейс подарков и коллекционных предметов.
- **Несколько аккаунтов:** переключение между аккаунтами без повторного входа.
- **Приватность:** правила видимости, контакты, сессии на других устройствах, список авторизованных сайтов.
- **Уведомления:** Firebase Cloud Messaging (FCM) и уведомления внутри приложения.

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
| Сеть | OkHttp 4.10.0, Retrofit 2.12.0, Moshi. Открытый HTTP запрещён, `cleartextTrafficPermitted="false"` |
| Firebase | BOM 34.12.0: Auth, Firestore, Storage, Messaging (FCM), App Check, Remote Config, Analytics, AI (Gemini) |
| Медиа | Media3 1.5.1 (ExoPlayer, Transformer, Effect), CameraX, Coil 2.7.0, WebRTC |
| Фон | WorkManager 2.9.0 |
| Прочее | Koin (DI), Accompanist Permissions, ZXing (QR), Play Services Location |

Полный список версий — в `gradle/libs.versions.toml` и `app/build.gradle.kts`.

### Серверная часть

| Что | Где работает | Стек | Каталог / файлы |
|---|---|---|---|
| Основной API: смена номера, VIP и Stars, webhooks платежей, Gemini, фото, push-обработчики | **Railway** (Dockerfile, один сервис `KuoteX`, регион `iad`) | Node.js 22, Express 5, firebase-admin, multer, AWS S3 SDK | `functions/`, `Dockerfile`, `railway.toml`, `.railway/railway.ts` |
| Данные, вход, синхронизация чатов, файлы, push | **Firebase** | Auth, Firestore (именованная база), Storage, FCM | `firestore.rules`, `storage.rules`, `firebase.json` |
| Триггер создания сообщения `sendMessagePush` | **Firebase Functions** | Node.js 22 | `functions/` (см. [docs/railway.md](docs/railway.md)) |
| Bot API | VPS за Nginx и Certbot | Python, FastAPI, SQLAlchemy | `backend/` (`deploy_bot_gateway.sh`) |
| MTProto-транспорт, служебные скрипты | Вне веб-сервиса Railway | Python, `cryptography`, `google-cloud-firestore`, `firebase-admin` | `server/`, `notify_service.py` |

#### Railway

- Railway собирает образ из корневого `Dockerfile` (`node:22-bookworm-slim`) и запускает `node railway.js`. Образ копирует только нужные файлы из `functions/`.
- Проект Railway описан кодом в `.railway/railway.ts` (`railway/iac`). Сервис `KuoteX` берёт ветку `main` репозитория, сборка по Dockerfile, проверка работоспособности `GET /healthz` (ожидается `{"ok":true}`), таймаут проверки 90 секунд.
- Изменения в `functions/` и файлах сборки запускают автосборку; изменения только в Android — нет.
- Приложение слушает `0.0.0.0` и порт из переменной `PORT`, которую задаёт Railway.
- Секреты задаются только в Railway Variables: `FIREBASE_SERVICE_ACCOUNT_JSON`, `FIRESTORE_DATABASE_ID`, `KUOTEX_PHONE`, `KUOTEX_VIP`, `GEMINI_API_KEY`, `GEMINI_MODEL`. В Android и в Git их не добавляют.
- Файл `railway.toml` сохранён для совместимости. Railway CLI предупреждает об окончании поддержки этого формата 1 января 2027 года; переход описан в [docs/railway.md](docs/railway.md).

Подробная инструкция по переменным, первому запуску и проверкам — в [docs/railway.md](docs/railway.md).

---

## Безопасность

| Область | Что реализовано | Где в коде |
|---|---|---|
| Секретные чаты (E2E) | ECDH на P-256, HKDF-SHA256, AES-256-GCM по отдельному ключу на каждое направление, отпечаток для ручной сверки, закрепление ключей | `data/secret/SecretChatKeys.kt`, `data/secret/SecretChatRepository.kt` |
| Приватные ключи секретных чатов | Обёрнуты AES-GCM ключом из Android Keystore, исключены из резервных копий | `SecretChatKeys.kt` |
| Обычные чаты | Текст передаётся в Firestore без клиентского E2E-шифрования; доступ ограничен `firestore.rules` | `data/repository/FirestoreChatRepository.kt`, `firestore.rules` |
| Файлы чатов | Правила Storage: только для авторизованных пользователей, без изменения и удаления клиентом, запрет HTML и SVG | `storage.rules` |
| Локальная база | SQLCipher (AES-256). Пароль БД шифруется Tink и Android Keystore, открытой копии после шифрования не остаётся | `data/SecureDatabaseHelper.kt`, `data/CryptoManager.kt` |
| Кэш сообщений | Текст и пути к вложениям шифруются Tink AES-256-GCM перед записью в Room | `data/CryptoManager.kt`, `FirestoreChatRepository.kt` |
| Ключи авторизации MTProto | `EncryptedSharedPreferences` (AES256-SIV/GCM), мастер-ключ в Android Keystore | `data/EncryptedAuthKeyStore.kt` |
| Транспорт | Открытый HTTP запрещён в конфигурации сети и в манифесте | `res/xml/network_security_config.xml`, `AndroidManifest.xml` |
| Вход | Firebase Authentication (Google Sign-In через Credential Manager) | `auth/FirebaseAuthManager.kt` |
| Проверка приложения | Firebase App Check (Play Integrity, в отладке — debug-провайдер) | `config/AppCheckInitializer.kt` |

Ограничения и нерешённые вопросы — в разделе [«Известные ограничения»](#известные-ограничения).

---

## Структура репозитория

```
app/                  Android-приложение (Kotlin, Compose)
  src/main/java/com/example/
    auth/             вход, аккаунты
    crypto/           AES-IGE (для MTProto)
    data/             репозитории, Room, Firestore, шифрование
    data/secret/      секретные чаты (E2E)
    mtproto/          реализация MTProto-клиента. Не подключена к приложению, есть только тесты
    ui/               экраны и компоненты Compose
functions/            Node.js-сервисы для Railway (и Firebase для push-триггера)
backend/              Python Bot API
server/               Python MTProto-транспорт и служебные скрипты
docs/                 документация по отдельным функциям и Railway
.railway/             описание сервиса Railway как кода
firestore.rules       правила доступа Firestore
storage.rules         правила доступа Firebase Storage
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

Публичные настройки читаются из переменных окружения или файла `.env` в корне: `GIPHY_API_KEY`, `TENOR_API_KEY`, `KUOTEX_API_BASE_URL`, `KUOTEX_AI_BASE_URL`. Адреса API должны быть HTTPS. Секреты в клиент не попадают.

Тесты:

```bash
./gradlew :app:testDebugUnitTest
```

Тесты секретных чатов — `com.example.data.secret.SecretChatKeysTest` (JVM) и `DeviceKeyExchangeTest` (на устройстве, нужен Android Keystore). Правила Firestore и Storage проверяются через эмуляторы, см. [docs/contacts-secret-chats.md](docs/contacts-secret-chats.md).

### Запуск серверной части

```bash
cd functions
npm ci
npm run start:local     # читает ../.env.railway и ../.env.gemini
```

Шаблоны переменных окружения: `.env.example`, `.env.railway.example`, `.env.gemini.example`. Файлы `.env*` с секретами не коммитятся.

### Тесты

```bash
cd functions && npm test
cd server && pytest
```

---

## Документация

| Документ | Содержание |
|---|---|
| [E2E_PROTOCOL.md](E2E_PROTOCOL.md) | Криптография: секретные чаты, хранение ключей, границы защиты |
| [docs/railway.md](docs/railway.md) | Развёртывание API на Railway, переменные, проверки |
| [docs/railway-photos.md](docs/railway-photos.md) | Фото профиля и хранение на Railway |
| [docs/contacts-secret-chats.md](docs/contacts-secret-chats.md) | Контакты и пошаговая инструкция по секретным чатам |
| [docs/chat-attachments.md](docs/chat-attachments.md) | Вложения в чатах |
| [docs/PHONE_CHANGE.md](docs/PHONE_CHANGE.md) | Смена номера телефона |
| [docs/GOOGLE_SERVICES.md](docs/GOOGLE_SERVICES.md) | Настройка Firebase и `google-services.json` |
| [docs/kuotex-vip.md](docs/kuotex-vip.md) | VIP-подписка |
| [docs/kuotex-stars.md](docs/kuotex-stars.md) | Внутренняя валюта Stars |
| [BOT_API_README.md](BOT_API_README.md) | Bot API |

---

## Известные ограничения

- **E2E только для секретных чатов.** Личные переписки, группы и каналы не шифруются на клиенте, и сервер видит их содержимое.
- **Собственный протокол секретных чатов не аудировался.** Это не Signal Protocol: нет X3DH, PQXDH, Double Ratchet и Sender Keys. Ключи не меняются на каждое сообщение.
- **Секретные чаты — только текст до 4096 символов**, без вложений и пересылки, только при наличии сети. Push-уведомлений для них нет.
- **Сервер видит метаданные:** участников, время, отправителя и длину сообщений.
- **Файлы чатов доступны любому авторизованному пользователю, знающему путь.** Правила Storage не проверяют участие в чате. Ссылки `getDownloadUrl` содержат токен и работают в обход правил, поэтому считайте их публичными для тех, кто их получил.
- **Без Android Keystore локальная база защищена слабее.** Если Tink или Keystore недоступны, пароль БД хранится открыто, как запасной вариант. После переустановки или потери ключа Keystore локальная БД не открывается и создаётся заново.
- **Слой MTProto не подключён к приложению.** Пакет `mtproto/` есть и покрыт тестами, но в работе приложения не используется.
- **Звонки и стримы.** Медиа передаётся через WebRTC. Сквозного слоя KuoteX поверх WebRTC нет.

---

## Лицензия и контакты

Для связи и сообщений о уязвимостях:

- Почта: saratoshi60@gmail.com
- Telegram: [@typerone](https://t.me/typerone)

Лицензия проекта пока не указана.
