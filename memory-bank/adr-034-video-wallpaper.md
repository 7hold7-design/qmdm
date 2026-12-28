# ADR-034. Видео-обои: собственный live-wallpaper + авто-активация через AccessibilityService

- **Статус:** предложено (спецификация; реализация отложена владельцем)
- **Дата:** 2026-12-28
- **Область:** Android-клиент (`qurity-mdm-android`), backend (схема `configurations`, DTO, `ServerConfig`),
  панель (форма конфигурации, типы). Контур `/rest/**` расширяется **аддитивно** (поля `ServerConfig`).
- **Связано:** `memory-bank/plan-video-wallpaper.md` (спецификация), §1.1.2/§2.14 `01-android-client.md`,
  ADR-004 (G10, инъекция жестов), §3 `04-security-mdm.md` (автоматизация UI — в аудит/лог только факт;
  секретов нет), §7.4 `03-api-contracts.md` (аддитивная эволюция контура устройства).

---

## 1. Контекст

Владелец просит заменить «видео-обои One UI» на свои: чтобы на устройстве (в т.ч. в киоске) крутилось
видео (MP4), управляемое из панели Qurity MDM.

Факты по коду (проверено):

| Факт | Где |
|---|---|
| Текущие обои — **статические картинки** | `MainActivity.applyWallpapers()` → `WallpaperManager.setBitmap(FLAG_SYSTEM\|FLAG_LOCK)`; поля `backgroundImageUrl`, `lockScreenImageUrl`, `wallpaperChangeMode` (`NONE/HOME/LOCK/BOTH`) |
| `WallpaperService` в проекте **нет** | grep по `app/src/main` пуст (нет `getWallpaperInfo`, `ACTION_CHANGE_LIVE_WALLPAPER`, `WallpaperService`) |
| ExoPlayer/Media3 **нет** | `app/build.gradle` — только Glide 4.16 (видео не грузит), Retrofit, OkHttp, Paho, WorkManager |
| Наш `AccessibilityService` **работает и умеет жесты** | `CheckForegroundAppAccessibilityService` (`canPerformGestures=true`, `canTakeScreenshot=true`, `packageNames` **не задан** → видит узлы/события всех пакетов); `AccessibilityInputSink`: `dispatchGesture` с проверкой по `GestureResultCallback`, `performAction(ACTION_CLICK)` |
| Разрешения | `SET_WALLPAPER`, `SET_WALLPAPER_HINTS`, `SYSTEM_ALERT_WINDOW` уже объявлены; `READ_MEDIA_VIDEO` нет (и не нужен — играем из кэша приложения) |
| Стек клиента | Java 8, `minSdk 24`, `targetSdk 36`/`compileSdk 36`, View-система, R8 включён (minify+shrink+optimize) |
| Стенд | одно устройство `RF8N90KMN9J` (Samsung SM-A315F, Android 12/API 31, Device Owner). Парка нет |

**Ограничение платформы (закон).** Android из соображений безопасности **не даёт** приложению программно
выбрать `WallpaperService`: активация выполняется **системным экраном предпросмотра**
(`WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER` + `EXTRA_LIVE_WALLPAPER_COMPONENT`), где пользователь

## 2. Решение

**Реализуем собственный live-wallpaper + авто-активацию его установки нашим AccessibilityService.**

1. **`QmdmVideoWallpaperService extends WallpaperService`** — рендерит видео на `Surface`
   (`MediaPlayer → holder.getSurface()`, `setLooping(true)`, mute по флагу, источник — **локальный
   кэш-файл**). Это **настоящие системные обои One UI** (рабочий стол + опц. локскрин), видны
   поверх всех приложений и на экране блокировки.
2. **Активация:** один раз на устройство — интент `ACTION_CHANGE_LIVE_WALLPAPER` → системный preview
   → **авто-нажатие «Установить»** через наш `AccessibilityService` (`performAction(ACTION_CLICK)` по
   найденному узлу; fallback — `dispatchGesture` по центру кнопки с проверкой callback).
3. **Фолбэк:** авто-нажатие не удалось → preview остаётся открытым для ручного подтверждения;
   в `RemoteLogger` пишется `WARN` (без содержимого UI).
4. **Идемпотентность:** `WallpaperManager.getWallpaperInfo().getComponent()` == наш компонент ⇒
   повторно не активируем; флаг хранится в SharedPreferences; проверка на старте и после ребута.

**Опциональный дополнительный слой (C).** Видео-фон нашей `LockActivity` (киоск) через
`setShowWhenLocked(true)` + видео-слой — если владелец захочет покрыть и киоск. Реализуется вторым этапом.

## 3. Альтернативы и причины отказа

| Альтернатива | Почему не выбрана сейчас |
|---|---|
| **A — live-wallpaper с активацией ВРУЧНУЮ** (без авто-нажатия) | Не «тихий» MDM: развёртывание требует ручного/ADB-шага на каждом устройстве. Авто-активация через уже работающий accessibility-сервис снимает это ограничение → выбран **A-exec**. |
| **A-plain — «активация только adb»** | Та же причина: не масштабируется, ручной шаг на устройство. |
| **C — только видео в полноэкранном окне поверх блокировки** | Даёт видео **только** на нашем окне (киоск/локскрин), а не на системном рабочем столе One UI. Не решает буквальную задачу «замена видео-обоев». Оставлен как **дополнительный** слой. |
| **B — видео-фон лаунчера** (`PlayerView` в `activity_main`) | Только фон нашего HOME, не системные обои. Может войти в слой C/лаунчера при необходимости. |
| **ExoPlayer/Media3 как обязательная зависимость** | Для `WallpaperService` достаточно `MediaPlayer` + `Surface` — не вводим новую библиотеку на этом этапе (меньше объём R8-анализа). ExoPlayer — только если понадобится в слое C (тогда — отдельным шагом). |
| **`setWallpaperComponent` / скрытые API / broadcast в `com.android.wallpaper`** | `SET_WALLPAPER_COMPONENT` — `signature\|privileged`; недоступно без privileged/root на `targetSdk 36`. Запрещено (`04 §3`). |

## 4. Последствия

**Положительные.** Настоящая замена системных видео-обоев; управление из панели; развёртывание
остаётся «тихим» (авто-активация); аддитивное расширение контракта (старые APK не ломаются).

**Риски и издержки.**

| Риск | Смягчение |
|---|---|
| Авто-нажатие «Установить» хрупко (зависит от версии One UI/локали) | Поиск кнопки по **нескольким** признакам (viewId, contentDescription, текст RU/EN); `performAction(ACTION_CLICK)`, fallback `dispatchGesture` по центру bounds с проверкой `GestureResultCallback`; ретрай; фолбэк — ручное подтверждение + `WARN` |
| Единичный ручной шаг, если авто не сработало | Явно в UI панели и в журнале; повтор активации при смене видео/после factory reset |
| `WallpaperService` — новый компонент; R8 может обрезать | Компонент манифеста обязан сохранить имя: сверка с `mapping.txt` (§1.4.2), прогон `r8-analyzer` |
| Батарея/CPU (видео постоянно) | Mute по умолчанию; `onVisibilityChanged(false)` → `pause()`; ограничение разрешения; короткий зацикленный ролик |
| Конфликт с `lockTaskMode="always"` (слой C) | Проверка на устройстве; при конфликте — оверлей-путь (`TYPE_APPLICATION_OVERLAY`) |

## 5. Триггеры пересмотра

1. Авто-нажатие **не поймало** кнопку на One UI стенда (спайк п.6 плана) → усиливаем эвристики либо
   переходим на фолбэк по умолчанию.
2. Появился публичный Device Owner API управления live-wallpaper (наблюдать при апгрейде Android) →
   автоматизацию UI можно убрать.
3. Требуется видео и в киоске (не только системные обои) → реализуем слой C.

