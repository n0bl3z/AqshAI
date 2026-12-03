<div align="center">

<img src="docs/banner.png" alt="AqshAI: сканер чеков и ИИ-учёт финансов" width="100%">

# AqshAI

**Сфотографируйте чек, а ИИ разложит покупки по категориям, посчитает бюджет и подскажет, где можно сэкономить.**
Работает офлайн, без регистрации и облака. Тянет на любом телефоне с Android 9.

[![Build](https://github.com/n0bl3z/AqshAI/actions/workflows/android.yml/badge.svg)](https://github.com/n0bl3z/AqshAI/actions/workflows/android.yml)
[![Release](https://img.shields.io/github/v/release/n0bl3z/AqshAI?label=APK&color=6750A4)](https://github.com/n0bl3z/AqshAI/releases/latest)
![Android 9+](https://img.shields.io/badge/Android-9%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)
![Material 3 Expressive](https://img.shields.io/badge/Material_3-Expressive-B69DF8)

### [⬇ Скачать APK](https://github.com/n0bl3z/AqshAI/releases/latest)

</div>

---

<img src="docs/screens-dark.png" alt="Главная, аналитика, категории и меню добавления" width="100%">

## Что умеет

### 🧾 Чек любым способом
- **Камера:** сканер документов Google с автообрезкой или встроенная камера.
- **Галерея и «Поделиться»:** скриншот из банковского приложения, фото из мессенджера.
- **Документы:** электронные чеки в PDF, TXT, HTML, плюс вставка из буфера.
- **Без чека:** быстрый расход или доход в два касания.

### 🔍 Распознавание на телефоне
- Tesseract OCR (русский и английский) работает без интернета.
- QR фискальных чеков: ОФД Казахстана и ФНС России.
- Чеки Kaspi, Halyk, Freedom и других банков: приложение находит банк и последние цифры карты и списывает расход с нужного счёта.
- Защита от двойного ввода: предупреждает, если такой чек уже есть.

### 🤖 ИИ, который учится у вас
- **Локальный режим:** правила, словарь и наивный Байес. Модели не скачиваются, и всё работает даже на очень старом телефоне.
- **Режим API:** любой OpenAI-совместимый сервис (OpenAI, OpenRouter, Ollama на домашнем ПК), можно отправлять и фото чека. Если API недоступен, приложение переключается на локальный ИИ.
- ИИ сам создаёт категории, но обобщает их: «кофе» и «обед» попадут в «Кафе и рестораны», а не в отдельные категории.
- Исправили категорию — модель запомнила.
- ИИ-чат: «где я больше всего трачу?», «сколько ушло на такси?».

### 📊 Деньги под контролем
- Несколько счетов (наличные, карты, депозит) и переводы между ними.
- Бюджеты по категориям, прогноз на конец месяца и сумма «можно тратить в день».
- Аналитика:
  - траты за месяц, 3 месяца и год с динамикой к прошлому периоду;
  - кольцевая диаграмма по категориям;
  - расходы по дням;
  - топ магазинов;
  - наблюдения ИИ.
- Регулярные платежи и подписки с автозаписью и напоминаниями.
- Цели накоплений: прогресс и сумма, которую нужно откладывать в месяц.
- Экспорт в CSV, резервная копия в JSON и восстановление из неё.

<img src="docs/screens-more.png" alt="Счета, цели и ИИ-чат" width="100%">

## Дизайн

Интерфейс сделан на **Material 3 Expressive** и следует цвету обоев (Material You). Иконка приложения тоже перекрашивается под тему.

- **Типографика:** переменный шрифт Roboto Flex, у каждой роли своя насыщенность и ширина. Крупные суммы набраны тяжёлым узким начертанием, знак валюты мельче и легче.
- **Формы:** кнопка «+» меняет форму с цветка на круг (`MaterialShapes` + `Morph`). Счета и категории отмечены фигурами Material.
- **Анимация:** движение по `MotionScheme.expressive()`. Если в системе анимации отключены, интерфейс это учитывает.
- Тёмная и светлая темы, Android 9–16.

<img src="docs/screens-light.png" alt="Светлая тема" width="66%">

## Технологии

| | |
|---|---|
| UI | Jetpack Compose, Material 3 1.5 (Expressive), Navigation Compose, Vico (графики), Coil |
| Данные | Room (миграции без потери данных), WorkManager, kotlinx.serialization |
| Распознавание | Tesseract4Android, ML Kit Document Scanner, ML Kit Barcode, CameraX |
| Сеть | OkHttp. Нужна только для режима API, ключ хранится на устройстве |
| Сборка | AGP 9, Kotlin 2.4, KSP, R8; CI на GitHub Actions |

## Сборка

Нужны JDK 17 и Android SDK с платформой `android-37.2`.

```shell
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

GitHub Actions на каждый push запускает тесты и lint и собирает подписанный release APK. На тег `v*` он создаёт [релиз](https://github.com/n0bl3z/AqshAI/releases) с APK.

<details>
<summary>Демо-данные для скриншотов</summary>

Только debug-сборка принимает демо-бэкап:

```shell
python3 tools/demo_backup.py demo.json 2026-11-28
adb push demo.json /data/local/tmp/demo.json
adb shell run-as app.receiptai sh -c 'mkdir -p files && cp /data/local/tmp/demo.json files/demo.json'
adb shell am broadcast -n app.receiptai/.debug.DemoSeedReceiver
python3 tools/readme_art.py <папка со скриншотами> docs
```
</details>

## Приватность

Чеки, суммы и история хранятся только на телефоне. В локальном режиме приложение не выходит в сеть. В режиме API данные чека уходят только на сервер, который вы указали сами.

## Сторонние ресурсы

Шрифты Roboto Flex и Manrope распространяются по SIL Open Font License 1.1, модели Tesseract `tessdata_fast` — по Apache 2.0. Тексты лицензий лежат в `app/src/main/assets/licenses/`.
