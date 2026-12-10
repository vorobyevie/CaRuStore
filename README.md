<img src="docs/images/icon.png" width="88" height="88" alt="Иконка CaRuStore">

# CaRuStore

Каталог Android-приложений для автомобилей Li Auto (Lixiang). Откройте магазин на экране автомобиля, выберите приложение и нажмите **Скачать**. CaRuStore проверит загруженный пакет и предложит открыть системный установщик.

**[Скачать CaRuStore для Android](https://github.com/vorobyevie/CaRuStore/releases/latest/download/CaRuStore.apk)** · [Все выпуски](https://github.com/vorobyevie/CaRuStore/releases) · [Приложения каталога](downloads/)

## Установка на автомобиль

1. Скачайте и установите `CaRuStore.apk` способом, доступным на вашей прошивке. Откройте **CaRuStore** в меню приложений.
2. Выберите приложение и нажмите **Скачать**, затем **Установить**. Если Android запросит разрешение на установку из этого источника, подтвердите его в системных настройках и вернитесь в каталог.
3. Подтвердите установку в системном диалоге. Кнопка **Обновить** в верхней части экрана загружает свежий список приложений.

Магазину нужен Android 9 или новее и доступ к GitHub. При сбое сети он показывает последний загруженный список. На Android 12 проверена установка через системный диалог. В эмуляторе CarMedia для Lixiang прошивка блокирует установку из внешнего источника. В этом случае кнопка **Сохранить APK** или **Сохранить APKS** сохраняет файл в `Download/CaRuStore/` на Android 10 и новее. Возможность установки на реальном автомобиле зависит от прошивки.

<details>
<summary>CaRuStore в меню эмулятора Lixiang</summary>

![Значок CaRuStore в меню приложений CarMedia](docs/images/launcher.png)

</details>

## Как пополнять каталог

Добавьте подписанный APK или архив компонентов APKS, например `Radio-1.0.0.apk` или `ChatGPT-1.2026.335.apks`, в папку [downloads/](downloads/) ветки `main`. После нажатия **Обновить** он появится в магазине. Отдельная веб-страница, файл описания и новый выпуск CaRuStore для этого не нужны. [Правила именования и обновления APK](downloads/README.md).

## Структура репозитория

| Где | Что находится |
| --- | --- |
| [app/](app/) | Исходники магазина, ресурсы Android и модульные тесты |
| [downloads/](downloads/) | APK приложений, которые видит пользователь в каталоге |
| [docs/images/](docs/images/) | Иконка и снимок меню автомобиля |
| [gradle/wrapper/](gradle/wrapper/) | Версия Gradle для воспроизводимой сборки |
| [GitHub Releases](https://github.com/vorobyevie/CaRuStore/releases) | Подписанный установщик самого магазина и его контрольная сумма SHA-256 |

## Сборка из исходников

Установите JDK 17 и Android SDK Platform 35. Укажите расположение SDK в `ANDROID_HOME` или `local.properties`. Из корневой папки проекта выполните

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintRelease
```

Тестовый APK появится в `app/build/outputs/apk/debug/app-debug.apk`. Чтобы обновить уже установленную версию магазина с сохранением данных, скачайте подписанный APK из [Releases](https://github.com/vorobyevie/CaRuStore/releases).
