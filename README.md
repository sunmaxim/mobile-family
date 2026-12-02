# Семья — семейный органайзер для Android

Приложение для семьи: активности и календарь, задачи на взрослых, общий список покупок,
документы и синхронизация между телефонами через собственный сервер.

## Установка (Obtainium)

1. Установите [Obtainium](https://github.com/ImranR98/Obtainium).
2. Добавьте репозиторий: `https://github.com/sunmaxim/mobile-family`.
3. Obtainium будет предлагать обновления из GitHub Releases (APK).

## Сборка из исходников

Нужны JDK 17 и Android SDK (platform 34). SDK прописывается в `local.properties`
(`sdk.dir=…`, файл в git не попадает).

```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Что внутри

- Kotlin, Jetpack Compose, Material 3; minSdk 26, targetSdk 34.
- Room, оффлайн-first; синхронизация через собственный сервер (FastAPI + PostgreSQL).
- Релизы — теги `vX.Y.Z`; APK прикладывается к GitHub Release.

Серверная часть и внутренние заметки в этот репозиторий не входят.
