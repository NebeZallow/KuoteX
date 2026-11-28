# KuoteX E2E Protocol — сквозное шифрование

Документ описывает протокол сквозного (end-to-end, E2E) шифрования мессенджера KuoteX:
что защищено, как устроены сессии, форматы сообщений на «проводе» (wire format) и
границы модели безопасности.

Реализация: `app/src/main/java/com/example/crypto/`
(`SignalProtocolManager`, `GroupSessionManager`, `E2EKeyExchangeRepository`,
`PersistentSignalProtocolStore`) на базе `org.signal:libsignal-android` **v0.86.10**.

---

## 1. Обзор

| Тип чата | Транспорт | Шифрование |
| --- | --- | --- |
| Личные чаты (`direct_*`) | Firestore `chats/{chatId}/messages` | Signal Protocol: X3DH + PQXDH (Kyber-1024) + Double Ratchet |
| Групповые чаты (`group_*`, `isGroup = true`) | Firestore `chats/{chatId}/messages` | Signal Sender Keys (групповой ratchet) |
| Каналы, боты, публичные группы | Серверная синхронизация | Без E2E (по дизайну, см. §8) |

Принцип **fail-closed**: если сессию установить не удалось (бандл недоступен, ключ
собеседника изменился, распределение Sender Keys не опубликовано), сообщение **не**
отправляется открытым текстом — оно уходит в локальную очередь `QueuedMessage`
со статусом `WAITING_E2E_KEY` / `QUEUED` и повторяет попытку при фоновой синхронизации.

---

## 2. Личные чаты: X3DH + PQXDH + Double Ratchet

### 2.1 Публикация PreKeyBundle

При входе (`MainActivity` → `publishLocalKeyBundle`) устройство публикует в Firestore
документ `/e2e_key_bundles/{userId}`:

- `registrationId`, `deviceId`;
- `identityKey` — публичный Identity Key (подпись EC, Ed25519-подобный формат libsignal);
- `signedPreKeyId/Public/Signature` — Signed PreKey, подписанный Identity Key;
- `kyberPreKeyId/Public/Signature` — пост-квантовый KEM-ключ Kyber-1024 (PQXDH),
  подписанный Identity Key;
- поддокументы `one_time_prekeys/{keyId}` — пул одноразовых EC PreKeys (цель — 20 штук,
  пополнение при остатке < 5: `replenishOneTimePreKeysIfNeeded`).

**Приватные ключи никогда не покидают устройство.** Они хранятся в
`EncryptedSharedPreferences` (Android Keystore, AES-256-GCM) —
`PersistentSignalProtocolStore`. Локальная БД дополнительно шифруется SQLCipher.

### 2.2 Установление сессии

1. Отправитель вызывает `ensureSessionWithPeer(peerId)`:
   - если сессия уже есть — `ESTABLISHED`;
   - если локальный Identity Key собеседника изменился — `IDENTITY_KEY_CHANGED`
     (сообщение отклоняется, пользователь должен подтвердить новый ключ через
     Safety Number);
   - иначе отправитель забирает бандл собеседника **с claim'ом** одноразового PreKey
     (документ удаляется из Firestore) и устанавливает сессию через
     `SessionBuilder.process(bundle)` — гибридное соглашение ключей X3DH + PQXDH.
2. Все сообщения шифруются `SessionCipher` (Double Ratchet): forward secrecy,
   разрыв сессии при смене ключей, защита от повторов (`DuplicateMessageException`).

### 2.3 Формат конверта (wire format)

```
e2e:signal:<ciphertextType>:<base64 SignalMessage | PreKeySignalMessage>
```

- `ciphertextType = 3` — PreKey-сообщение (первое в новой сессии);
  его получение триггерит пополнение пула OTP у получателя.
- `ciphertextType = 2` — обычное ratchet-сообщение.

### 2.4 Медиа и вложения

Зашифровываются **все** поля сообщения, а не только текст:

- `text` — конверт `e2e:signal:*`;
- `audioPath`, `mediaPath`, `documentData`, `locationData` — тот же pairwise-конверт
  поверх исходного значения (ссылка на Storage, JSON документа, GPS-строка).

При приёме (в реальном времени `observeMessagesRealtime` и в фоне
`FirestoreBackgroundSyncWorker`) каждое поле, начинающееся с `e2e:`, расшифровывается;
для вложений используется `tryDecryptFromPeer`, который возвращает `null` вместо
заглушки `[Decryption Failed]`, чтобы не искажать семантику поля.

> Ограничение: сами бинарные файлы в Firebase Storage шифруются правилами доступа,
> но не E2E на уровне байтов (контент-шифрование вложений — в roadmap, §8).

### 2.5 Safety Number

`getSafetyNumber(local, remote)` строит 60-значный отпечаток
(`NumericFingerprintGenerator(5200)`) из Identity Key обеих сторон. Сверка в UI
(`E2ESafetyNumberDialog`) защищает от MITM. Смена Identity Key блокирует отправку
до явного подтверждения (`trustUpdatedIdentity`).

### 2.6 Ротация ключей

- Signed PreKey и Kyber PreKey ротируются раз в **7 дней**
  (`DEFAULT_PREKEY_ROTATION_INTERVAL_MS`), с сохранением предыдущих записей в течение
  **21 дня** (`DEFAULT_PREKEY_RETENTION_WINDOW_MS`) для расшифровки «в полёте» сообщений;
  по истечении окна записи удаляются.
- Одноразовые PreKeys расходуются по одному на новую сессию и пополняются автоматически.

---

## 3. Групповые чаты: Sender Keys

Групповая схема повторяет Sender Keys из Signal: у каждого участника **одна**
отправляющая сессия на группу — сообщения шифруются один раз и доставляются всем,
в отличие от pairwise-схемы, где N участников = N-1 сессий на сообщение.

### 3.1 Распределение ключей

Публичное распределение (`SenderKeyDistributionMessage`) публикуется отправителем в
`chats/{chatId}/sender_keys/{userId}`:

```json
{
  "distributionId": "<UUID сессии>",
  "distribution": "<base64 SenderKeyDistributionMessage>",
  "updatedAt": "<serverTimestamp>"
}
```

Правила Firestore (`isValidSenderKeyDistribution`) разрешают запись только владельцу
документа, чтение — только участникам чата. Документ содержит только публичный
материал; приватный Sender Key state живёт в локальном `SenderKeyStore`
(`PersistentSignalProtocolStore`).

### 3.2 Отправка

`GroupSessionManager.encryptGroupMessage(chatId, senderId, payload)`:

1. Локально выбирается `distributionId` сессии (UUID; при отсутствии/потере состояния
   генерируется новый).
2. При первом использовании сессии `GroupSessionBuilder.create()` создаёт
   отправляющее состояние и distribution message, который публикуется в Firestore
   (fail-closed: ошибка публикации → сообщение в очередь `WAITING_E2E_KEY`).
3. `GroupCipher.encrypt(distributionId, bytes)` возвращает `SenderKeyMessage`
   (AES-CBC + HMAC-SHA2 цепочка с ratchet'ом; `distributionId` встроен в сообщение).

### 3.3 Приём

`GroupSessionManager.decryptGroupMessage(chatId, senderId, envelope)`:

1. Получатель, если ещё не обрабатывал этот `distributionId`, скачивает документ
   распределения и применяет `GroupSessionBuilder.process()`.
2. `GroupCipher.decrypt()` расшифровывает и детектирует дубликаты
   (`DuplicateMessageException`).
3. Собственные сообщения расшифровываются через локальное отправляющее состояние
   (fetch не требуется); при сбое локальная оптимистичная копия в Room не
   перезаписывается.

### 3.4 Формат конверта

```
e2e:gsk:<distributionId-UUID>:<base64 SenderKeyMessage>
```

`distributionId` в конверте позволяет получателю скачать **именно нужное**
распределение до расшифровки. Вложения (`audioPath`, `mediaPath`, `documentData`,
`locationData`) шифруются тем же групповым конвертом.

### 3.5 Ре-инсталл и смена состава группы

- Потеря локального состояния отправителя (переустановка приложения) порождает
  **новый** `distributionId` и перезаписывает документ распределения: получатели
  с прежним состоянием получат сообщение под новым ID, скачают новое распределение
  и продолжат расшифровку.
- `resetGroupSession(groupId, selfUserId)` сбрасывает локальную сессию.
- При изменении состава группы Signal рекомендует ротацию Sender Keys —
  пере-публикация распределения выполняется автоматически после очистки состояния
  (`clearAllSessions` / выход из группы). Membership-верификация на сервере — в §8.

---

## 4. Хранение и очередь

- **Room (SQLCipher)** — локальный кэш уже расшифрованных сообщений; поля повторно
  шифруются `CryptoManager` (ключ в Keystore).
- **Очередь `QueuedMessage`** — оффлайн-сообщения в открытом виде (локально,
  защищено SQLCipher); при отправке шифруются E2E. Статусы:
  `QUEUED` → `WAITING_E2E_KEY` (нет бандла/распределения) → отправка, `FAILED`.
- **LRU-кэш расшифровок** (`PersistentSignalProtocolStore`, только память, 200
  записей) — защищает от двойной расшифровки одного конверта (idempotency);
  сбрасывается при `rotateSessionKey` / `clearSession` (cache epoch).

---

## 5. Правила Firestore (безопасность транспорта)

- `chats/{chatId}/messages/*` — доступ только участникам; `text` до 16000 байт,
  поля вложений допускают e2e-конверты (caps: `audioPath/mediaPath/locationData`
  ≤ 2000, `documentData` ≤ 6000).
- `chats/{chatId}/sender_keys/{senderId}` — запись только владельцем, чтение
  только участникам, формат проверяется `isValidSenderKeyDistribution`.
- `e2e_key_bundles/{userId}` — публичные ключи, запись только владельцем,
  `list` запрещён.
- Глобальный catch-all `match /{document=**} { allow read, write: if false; }`.

---

## 6. Строгий режим

В release-сборке `E2E_STRICT_MODE = true` (buildConfigField). В этом режиме
`decryptFromPeer` **отклоняет** незашифрованные payload'ы в E2E-контексте, возвращая
`[Unencrypted Message Rejected]` вместо отображения плейнтекста. В debug-сборке
режим выключен для удобства разработки.

---

## 7. Тесты

- `GroupSessionManagerTest` — полный round trip publish → fetch → process → decrypt
  между двумя членами группы, ответ, вложения, fail-closed без распределения,
  расшифровка собственных сообщений, ротация distributionId после ре-инсталла.
- `SignalProtocolManagerPreKeyRotationTest` — ротация Signed/Kyber PreKey по
  инъектированным «часам», очистка по retention-окну, `tryDecryptFromPeer`,
  pairwise round trip вложения.
- `SignalProtocolManagerTest`, `E2EKeyExchangeIntegrationTest` — базовые сессии
  и Safety Number.

Запуск: `./gradlew :app:testDebugUnitTest --tests "com.example.crypto.*"`

---

## 8. Осознанные ограничения (roadmap)

1. **Контент вложений**: байты файлов в Firebase Storage защищены правилами доступа,
   но не E2E-шифрованием на уровне контента. Следующий шаг — клиентское AES-GCM
   шифрование перед загрузкой с передачей ключа внутри E2E-конверта.
2. **Multi-device**: `deviceId` фиксирован (1). Полноценная поддержка нескольких
   устройств требует рассылки сообщений каждому устройству участника.
3. **Membership-верификация групп**: при ротации Sender Keys после смены состава
   группы сервер не заверяет список участников (нужна подпись состояния группы).
4. **Бэкфорилл-защита Sender Keys**: групповые chain keys не прогоняются через
   pairwise-ratchet с каждым получателем (в отличие от полного Sender Keys Signal);
   компрометация отправляющего состояния затрагивает группу до следующей ротации.
5. **Звонки**: WebRTC signaling идёт через Firestore (DTLS/SRTP шифрует медиа),
   signaling-метаданные не E2E.

---

## 9. Кратко: формат сообщения в Firestore

```json
{
  "id": "<uuid>",
  "chatId": "direct_<uidA>_<uidB> | group_<id>",
  "senderId": "<uid>",
  "text": "e2e:signal:3:<b64> | e2e:gsk:<uuid>:<b64>",
  "audioPath": "e2e:signal:2:<b64> | e2e:gsk:<uuid>:<b64> | null",
  "mediaPath": "… | null",
  "documentData": "… | null",
  "locationData": "… | null",
  "replyToMessageId": "<uuid | null>",
  "replyToMessageText": "🔒 Ответ на сообщение",
  "timestamp": 1730000000000,
  "expiresAt": "… | null",
  "isDelivered": true,
  "isRead": false
}
```

`lastMessage` в документе чата никогда не содержит plaintext — только метку
`🔒 Зашифрованное сообщение`.
