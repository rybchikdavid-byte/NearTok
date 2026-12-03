# NearTok

Нативный клиент TikTok для Android на Kotlin, Jetpack Compose и Material 3 (Material You).
Отдельный проект, не форк TikTok и не копия MargyT: своя архитектура, движок `.bip`-плагинов,
фигуры для ИИ, загрузки и расширенная кастомизация ленты.

> Готовый debug APK: [NearTok 1.0.1](https://github.com/rybchikdavid-byte/NearTok/releases/tag/v1.0.1)
> (прямая ссылка: `NearTok-1.0.1-debug.apk`). Исходники — в `NearTok-source.zip`.
> Собрать самому: Android Studio Ladybug+ или `./gradlew assembleDebug`
> (Android SDK 35, JDK 17). В репозитории также включена автосборка GitHub Actions.

---

## Что умеет

### Лента и плеер
- **Настоящая лента TikTok.** Скрытый WebView открывает `tiktok.com/foryou`,
  перехватывает ответы `/api/recommend/item_list/` и превращает их в нативные
  карточки: видео, автор, звук, статистика, лайки и комментарии.
- Запасной путь — полноэкранная веб-лента TikTok внутри приложения (вход, лайки,
  комментарии работают как в браузере).
- Вертикальный `VerticalPager` с предзагрузкой 1–3 роликов.
- Media3 ExoPlayer, дисковый кэш `SimpleCache` с LRU-эвиктором, пул до 4 плееров.
- Скорость 0.5x–2.5x, повтор ролика, перемотка свайпом, яркость/громкость свайпом.
- Двойной тап: лайк, пауза или ничего. Долгое нажатие: 2x, пауза или ничего.
- PiP 9:16, нижний прогресс, кликабельные таймкоды `0:42` в описании.
- Копирование описания и комментариев долгим нажатием.
- Полноэкранный режим: контент рисуется под вырезом камеры и системными
  панелями (`LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES`), как в TikTok.

### Material You и кастомизация
- Dynamic Color на Android 12+, ручной акцент, AMOLED-чёрный, палитра плагина.
- Настройка прозрачности оверлея, размеров кнопок/иконок/отступов.
- Скрытие лайка, комментариев, репоста, загрузки, ИИ, подписки, музыки, инсайтов.
- Чистый экран: тап скрывает интерфейс, тап возвращает.
- Скругления, размытие подложек (RenderEffect, Android 12+), плотность стекла.
- Размер шрифта описаний и комментариев, тактильная отдача.

### Аккаунты
- Вход через встроенный WebView: куки собираются со всех доменов TikTok,
  кнопка **«Готово»** сохраняет сессию вручную, прогресс и ошибки видны на экране.
- Ручной импорт кук из браузера (заголовок `Cookie:`) — если WebView не поймал
  `sessionid`.
- Несколько сессий, переключение, удаление.
- Куки только в `EncryptedSharedPreferences` (AES-256-GCM, ключ в Keystore).
- Экспорт/импорт токеном `NTK1:` — PBKDF2-HMAC-SHA256 (120 000 итераций) + AES-256-GCM.
- Без пароля экспортированный токен бесполезен.

### Лента, фильтры и приватность
- Ghost Mode: просмотры, прочтения и часть статистики не отправляются.
- Подмена региона без VPN: `region`, `app_region`, `carrier_region`, `sys_region`, `mcc_mnc`.
- Фильтры: стоп-слова, минимум лайков, скрытие LIVE, рекламы и слайд-шоу.
- Инсайты ролика: точные просмотры, лайки, битрейт, разрешение, размер, субтитры.
- Архив личных сообщений: ответы `/im/` сохраняются до события удаления, удалённые помечаются.

### Загрузки (WorkManager)
- Видео MP4 с максимальным битрейтом без водяного знака.
- Аудио M4A через `MediaExtractor`/`MediaMuxer`, без перекодирования.
- Обложка JPEG, субтитры SRT (WEBVTT конвертируется).
- MediaStore на Android 10+, foreground-уведомление с прогрессом.
- Файлы: `Movies/NearTok`, `Music/NearTok`, `Pictures/NearTok`, `Download/NearTok`.

### `.bip`-плагины
- ZIP: `manifest.json` + `main.js` или `classes.dex` + `assets/`.
- JS на QuickJS, DEX через отдельный `DexClassLoader` на плагин.
- Хуки: сеть, лента, комментарии, меню, настройки, палитра, подпись, сообщения, загрузки.
- Проверка manifest, защита от path traversal, лимиты размера, таймаут хука 3 с.
- Экран плагинов: импорт через OpenDocument, включение/выключение, логи, удаление.
- Готовая палитра из `assets/theme.json` применяется к теме Material 3; хук
  `color_scheme` может переопределить её на лету.
- Пункты `menu` и `settings` из manifest появляются в меню видео и в карточке плагина.

### Фигуры для ИИ
- ZIP-пакеты: `figure.json`, превью, 3D-модель, голосовой профиль, конфиг, `refs/`.
- Каталог с превью, тегами и описанием, импорт/экспорт, удаление.
- Отправка на REST-endpoint: multipart `figure`, `video`, `audio`, `preview`, `model`, `voice`, `reference`.
- API-ключ уходит в `Authorization: Bearer`.

### Сеть
Цепочка OkHttp-интерсепторов:

```
BipPluginNetwork → RegionSpoof → GhostMode → MessageArchive → Session → Signature
```

Закрытые подписи TikTok (`X-Gorgon`, `X-Argus`, `X-Ladon`, `X-Bogus`) **не
переизобретаются**. Вместо них настоящая лента идёт через WebView, который
подписывает запросы своим `webmssdk`, а NearTok перехватывает уже готовые ответы.
Для мобильного API остаётся интерфейс `SignatureProvider` и хук `sign_request`
для `.bip`-плагина с разрешением `signature`.

---

## Сборка

Требования:
- Android Studio Ladybug или новее;
- JDK 17;
- Android SDK 35 (compileSdk 35, minSdk 26, targetSdk 35).

```bash
cd NearTok
./gradlew assembleDebug
```

APK появится в `app/build/outputs/apk/debug/`.

Если Gradle wrapper не подхватился, откройте папку `NearTok` в Android Studio:
она сама скачает Gradle 8.9 и зависимости.

### Настоящая лента

Демо-ленты больше нет. Порядок работы:

1. Войдите в TikTok на вкладке **Аккаунты** (WebView или ручные куки).
2. Вернитесь в **Ленту**. Скрытый WebView загрузит `tiktok.com/foryou` с вашей
   сессией, перехватит ответы API и отдаст ролики нативному плееру.
3. Если сайт не отдал данные (WAF, смена разметки), нажмите **«Открыть
   веб-ленту»** — откроется полноэкранный TikTok Web, где всё работает как в
   браузере.

Такой путь не требует закрытых подписей: запросы подписывает сам сайт TikTok.

---

## Структура

```
NearTok/
├─ app/src/main/java/com/neartok/app/
│  ├─ core/
│  │  ├─ di/            Hilt-модули
│  │  ├─ model/         доменные модели
│  │  ├─ network/       интерсепторы и SignatureProvider
│  │  ├─ plugin/        публичный API DEX-плагинов
│  │  └─ util/          форматирование, безопасный ZIP
│  ├─ data/
│  │  ├─ download/      WorkManager, MediaStore, MediaTools
│  │  ├─ feed/          TikTokApi и репозиторий ленты
│  │  ├─ figures/       пакеты фигур и REST-отправка
│  │  ├─ messages/      архив сообщений
│  │  ├─ player/        пул ExoPlayer и кэш
│  │  ├─ plugin/        движок .bip, QuickJS, DEX
│  │  ├─ prefs/         DataStore настроек
│  │  └─ session/       зашифрованные сессии и NTK1
│  ├─ domain/           интерфейсы репозиториев
│  └─ presentation/     Compose UI, ViewModel, тема
├─ samples/
│  ├─ hello-near/       исходник примера плагина
│  └─ hello-near.bip    готовый архив для импорта
├─ gradle/              wrapper 8.9
└─ README.md
```

---

## Формат `.bip`

`.bip` — обычный ZIP, файлы лежат в корне архива.

```json
{
  "id": "hello.near",
  "name": "Hello Near",
  "version": "1.1.0",
  "author": "NearTok",
  "description": "Пример плагина",
  "permissions": ["feed", "ui"],
  "entry_point": "main.js",
  "min_app_version": "1.0.0",
  "type": "js",
  "hooks": ["feed_item", "startup", "video_menu", "settings_entry", "color_scheme"],
  "menu": [],
  "settings": []
}
```

- `id` — `a-z`, `0-9`, точка, дефис, `_`, 3–64 символа.
- `type` — `js` или `dex`.
- Для DEX: `entry_point` оканчивается на `.dex`, обязателен `main_class`.
- `permissions`: `network`, `feed`, `ui`, `storage`, `signature`, `messages`.
- `hooks`: `network_request`, `network_response`, `feed_item`, `comment_item`,
  `video_menu`, `settings_entry`, `color_scheme`, `download_url`,
  `sign_request`, `startup`, `message_received`, `message_deleted`.
- `assets/theme.json` — палитра:

```json
{
  "name": "Neon Garden",
  "colors": {
    "primary": "#7B04DC",
    "secondary": "#00C853",
    "tertiary": "#00BFA5",
    "background": "#0B0714",
    "surface": "#120A1F"
  }
}
```

### JS ABI

Строковый, без Java-мостов:

```js
near.registerHook('feed_item', function (payloadJson) {
  var item = JSON.parse(payloadJson);
  item.description += ' #NearTok';
  return JSON.stringify(item);
});
```

Доступно: `near.log`, `near.storage.get/set/remove`, `near.registerHook`, `near.on`.
Вернуть `null` — не менять данные. Ошибка в хуке пишется в лог плагина.

Что плагин возвращает в каждом хуке:

- `feed_item`, `comment_item` — изменённый объект ролика/комментария.
- `video_menu` — `{"items":[{"id","title","icon","hook"}]}` или массив таких
  пунктов. При нажатии приходит `{"action":"id","video":{...}}`, можно вернуть
  `{"message":"..."}` — текст покажется поверх ленты.
- `settings_entry` — приходит `{"action":"id"}`, ответ `{"message":"..."}`.
- `color_scheme` — JSON палитры (`name`, `primary`, `onPrimary`, `secondary`,
  `tertiary`, `background`, `surface`, `surfaceVariant`, `error`). Цвета — целые
  ARGB, как `Color.toArgb()` (например, `0xFF00C853 | 0`).
- `download_url` — приходит `{"videoId","kind","url"}`, ответ `{"url":"https://..."}`.
- `message_received`, `message_deleted` — копия сохранённого сообщения.

### DEX ABI

Плагин компилируется против:

```kotlin
interface NearTokPlugin {
    fun onLoad(host: PluginHost)
    fun onHook(hook: String, payloadJson: String): String?
    fun onUnload()
}
```

`PluginHost` даёт только `pluginId`, `log`, `appVersion` и изолированное key-value
хранилище. Доступа к файлам и сессиям нет.

### Установка примера

1. Откройте вкладку **Плагины**.
2. Нажмите **Импорт .bip** и выберите `samples/hello-near.bip`.
3. Включите плагин и откройте **Логи** — там появятся сообщения хуков.
4. В ленте появится кнопка **Плагины** с пунктами `video_menu`, а в карточке
   плагина — кнопка **Проверка плагина** (`settings_entry`).
5. В **Настройки → Оформление → Палитра .bip-плагина** выберите **Hello Near**:
   `color_scheme` подменит фиолетовый акцент на зелёный.

---

## Формат пакета фигуры

ZIP с файлами в корне:

```
figure.json        { "name": "...", "description": "...", "tags": ["..."] }
preview.png|jpg    превью
model.glb|gltf|vrm|obj|fbx|stl
voice.wav|mp3|m4a|ogg|flac
config.json        параметры фигуры
refs/*             референсы
```

Импорт: **Фигуры → Импорт пакета**. Экспорт собирает ZIP заново и отдаёт через
FileProvider в системное «Поделиться».

---

## Ограничения

- Официального доступа к API TikTok нет. Настоящая лента работает через WebView
  и зависит от текущей разметки сайта TikTok; при её смене потребуется обновить
  `WebFeedParser`/`WebFeedHost`.
- `X-Gorgon`, `X-Argus`, `X-Ladon`, `X-Bogus` — закрытые алгоритмы. NearTok не
  содержит их копий и не обходит серверную проверку.
- Скрытый WebView может не отдать ленту при агрессивном WAF: тогда используйте
  полноэкранную веб-ленту или ручной импорт кук.
- Скачивание видео идёт по прямым ссылкам из ответа API; при смене схемы TikTok
  потребуется обновить `TikTokApi`.
- Уведомления о загрузках требуют разрешения `POST_NOTIFICATIONS` на Android 13+.

---

## Лицензия и правовой статус

Проект учебный. TikTok — товарный знак ByteDance. Используйте только с аккаунтами,
которые вам принадлежат, и соблюдайте правила сервиса и законы вашей страны.
