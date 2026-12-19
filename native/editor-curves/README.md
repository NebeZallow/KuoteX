# Таблицы RGB для редактора KuoteX

По умолчанию приложение собирается с реализацией на Kotlin. Для эксперимента
можно добавить библиотеку Rust. Обе реализации используют пять узлов общей
кривой и по пять узлов каждого канала. Вначале применяется общая кривая,
затем кривая выбранного канала. Округление выполняется один раз в конце.
За границами диапазона наклон продолжается линейно, поэтому нейтральная
кривая не меняет значения в тенях и светах.

JNI получает 20 чисел и возвращает 256 цветов ARGB. Буфер фотографии или
видеокадра остаётся в Android. Одна таблица используется для всех пикселей
снимка или загружается в текстуру Media3 при изменении кривых.

## Сборка на Windows x64

Нужны Rust stable, Android NDK и обычное окружение Gradle проекта.
Выполните из корня репозитория KuoteX в PowerShell.

```powershell
rustup target add aarch64-linux-android armv7-linux-androideabi i686-linux-android x86_64-linux-android
cargo test --locked --manifest-path native/editor-curves/Cargo.toml
cargo clippy --manifest-path native/editor-curves/Cargo.toml --all-targets -- -D warnings
.\native\editor-curves\build-android.ps1 -Ndk "$env:LOCALAPPDATA\Android\Sdk\ndk\27.3.13750724"
.\gradlew.bat :app:assembleDebug -PrustCurves=true
```

Скрипт помещает библиотеки для четырёх ABI в `.gradle/editor-jni`.
Повторите его после изменения Rust. Для обычной сборки без Rust опустите
`-PrustCurves=true`. На устройстве без подходящей библиотеки будет выбран Kotlin.

## Проверки

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests "com.example.ui.editor.*"
.\gradlew.bat :app:connectedDebugAndroidTest -PrustCurves=true "-Pandroid.testInstrumentationRunnerArguments.class=com.example.ui.editor.EditorExportDeviceTest" "-Pandroid.testInstrumentationRunnerArguments.rustCurves=true"
```

Тест на устройстве проверяет побитовое совпадение 256 таблиц с эталоном Kotlin,
а также создаёт короткий тестовый ролик и декодирует результат экспорта.
Для проверки резервного пути запустите тест без обоих параметров Rust.
