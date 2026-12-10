<img src="docs/images/icon.png" width="88" height="88" alt="Иконка CaRuStore">

# CaRuStore

Каталог Android-приложений для автомобилей Li Auto (Lixiang). Откройте магазин на экране автомобиля, выберите приложение и нажмите **Скачать**. CaRuStore проверит загруженный APK и предложит открыть системный установщик.

**[Скачать CaRuStore для Android](https://github.com/vorobyevie/CaRuStore/releases/latest/download/CaRuStore.apk)** · [Помощник для Mac](https://github.com/vorobyevie/CaRuStore/releases/download/v1.0.3/CaRuStore-L7-macOS.zip) · [Все выпуски](https://github.com/vorobyevie/CaRuStore/releases) · [Приложения каталога](downloads/)

## Установка на автомобиль

1. Скачайте и установите `CaRuStore.apk` способом, доступным на вашей прошивке. Откройте **CaRuStore** в меню приложений.
2. Выберите приложение и нажмите **Скачать**, затем **Установить**. Если Android запросит разрешение на установку из этого источника, подтвердите его в системных настройках и вернитесь в каталог.
3. Подтвердите установку в системном диалоге. Кнопка **Обновить** в верхней части экрана загружает свежий список приложений.

Магазину нужен Android 9 или новее и доступ к GitHub. При сбое сети он показывает последний загруженный список. На Android 12 проверена установка через системный диалог. При отказе системного установщика кнопка **Сохранить APK** сохраняет файл в `Download/CaRuStore/` на Android 10 и новее. Возможность установки на автомобиле зависит от прошивки.

## Установка DiPlay из каталога в эмуляторе L7

1. Запустите CarMedia на Mac и откройте CaRuStore **1.0.3 или новее** в нужном профиле L7.
2. Скачайте [помощник для Mac](https://github.com/vorobyevie/CaRuStore/releases/download/v1.0.3/CaRuStore-L7-macOS.zip), распакуйте ZIP и откройте `CaRuStore-L7.command` из распакованной папки. Дождитесь сообщения **CaRuStore подключён**. Для запуска нужны Python 3, Android SDK Platform-Tools и Build-Tools с `apksigner`. Для SDK вне `~/Library/Android/sdk` укажите `ANDROID_HOME`.
3. В карточке **DiPlay L7** нажмите **Скачать → Установить** и подтвердите установку на экране L7. Когда появится **Открыть**, приложение готово к запуску.

Штатный установщик CarMedia на Android 11 закрывает окно подтверждения внешней установки даже при разрешении источника. В режиме для эмулятора CaRuStore передаёт скачанный APK по локальному каналу на Mac. Помощник сверяет SHA-256 с опубликованной сборкой DiPlay L7 0.2.22 и устанавливает её через ADB в выбранный профиль. Этот режим рассчитан на CarMedia на Mac. Для нового сеанса эмулятора или другого профиля откройте помощник снова. Завершить его можно сочетанием Ctrl+C.

<details>
<summary>CaRuStore в меню эмулятора Lixiang</summary>

![Значок CaRuStore в меню приложений CarMedia](docs/images/launcher.png)

</details>

## Как пополнять каталог

Добавьте подписанный APK, например `Radio-1.0.0.apk`, в папку [downloads/](downloads/) ветки `main`. После нажатия **Обновить** он появится в магазине. Отдельная веб-страница, файл описания и новый выпуск CaRuStore для этого не нужны. [Правила именования и обновления APK](downloads/README.md).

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
