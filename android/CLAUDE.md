# WarmUp Time — заметки для работы

Описание приложения и структура кода: см. README.md.

## Окружение (Ubuntu)

- Android Studio: snap `android-studio`. Её встроенная JBR — Java 25, Gradle 8.9 / AGP 8.7.3 на ней НЕ работают.
- Gradle запускать только с JDK 21: `export JAVA_HOME=$HOME/.jdks/jdk-21.0.13+9`
  (Studio берёт тот же JDK из `.gradle/config.properties`).
- Android SDK: `~/Android/Sdk` (прописан в `local.properties`), adb: `~/Android/Sdk/platform-tools/adb`.

## Команды

```bash
export JAVA_HOME=$HOME/.jdks/jdk-21.0.13+9
./gradlew testDebugUnitTest      # юнит-тесты ядра
./gradlew assembleDebug          # APK -> app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # поставить на подключённый по USB телефон
~/Android/Sdk/platform-tools/adb devices
~/Android/Sdk/platform-tools/adb logcat --pid=$(~/Android/Sdk/platform-tools/adb shell pidof com.warmuptime.cs)
```

Проверять детекцию позы имеет смысл только на реальном телефоне: в эмуляторе датчики «неживые».
