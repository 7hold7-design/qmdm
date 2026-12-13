# Tech Spec — UI-ревамп Android-клиента (экран блокировки, меню, анимация загрузки)

**Версия:** 1.0 · **Дата:** 2026-12-13 · **Статус:** реализуется (Фаза 1 — экран блокировки)
**Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим В — ГОСТ не требуется)
**Основание:** запрос владельца 2026-12-13 («улучшить интерфейс клиентского приложения: лайоуты блокировки, меню, анимация загрузки»)
**Связано:** скилл `android-viewsystem-foundations`, `.clinerules/01-android-client.md`, `.clinerules/04-security-mdm.md`
**Макет:** `docs/ui-revamp/mockup.html` (HTML-прототип; Figma — см. §10)

---

## 1. Назначение и рамки

**Цель:** улучшить UX Android-клиента `kz.qurity.mdm.launcher` — экран блокировки (`LockActivity`),
меню админа (`AdminActivity`), индикацию загрузки (`MainActivity`) — **не меняя** стек (View-система +
DataBinding, без Compose/Kotlin, `.clinerules/01` §1.4.4) и **не ослабляя** защиту киоска.

**В рамках:** XML-лайоуты, `values/*` (цвета/размеры/стили), векторные/анимационные ресурсы, мелкие правки Java.
**Вне рамок:** логика блокировки/киоска (lock task, оверлеи, окна), сетевой контур, backend/панель; новые тяжёлые зависимости.

---

## 2. Требования (проверяемые)

| # | Требование | Критерий приёмки |
|---|---|---|
| R1 | Экран блокировки адаптивен | нет хардкода `dp`/`mm`; текст в `sp`; корректен на 4.7" и 10" при масштабе шрифта 130 % |
| R2 | RTL-безопасность | `*_toEndOf`/`*_marginStart` вместо `*_toRightOf`/`*_marginLeft` |
| R3 | Сохранены ID и поведение | `logo`(5 тапов→пароль), `txtMessage`, `imgLogoSupervisor`, `txtTitleSupervisor`, `txtNameSupervisor`, `btnUnlock` — те же `id`; `applyVisibility` работает как раньше |
| R4 | Киоск не сломан | lock task/статус-бар/оверлеи/`FLAG_SECURE` диалогов — без изменений; секретный жест работает |
| R5 | Единые токены | цвета/размеры берутся из `values/colors.xml`/`dimens.xml`/`styles.xml` |
| R6 | Анимация загрузки нативная | `AnimatedVectorDrawable` (без внешних зависимостей), уважает `ANIMATOR_DURATION_SCALE` |
| R7 | Меню консистентно | секции/иконки/радиусы из токенов; touch-target ≥ 48dp |
| R8 | Ничего не сломано сборкой | `:app:assembleMasterRelease` + `:app:lintMasterRelease` + unit-тесты зелёные; прогон на `RF8N90KMN9J` |

---

## 3. Текущее состояние (факты по коду)

| Артефакт | Факт | Проблема |
|---|---|---|
| `layout/activity_lock.xml` | `RelativeLayout`, хардкод `294dp/304dp/111dp`, `textSize="5mm"`, `layout_toRightOf`/`marginLeft` | не адаптивно, RTL-риск, `mm` ломается на плотностях |
| `LockActivity.java` | `findViewById` для `logo`, `txtMessage`, `*Supervisor`, `btnUnlock`; секретный жест 5 тапов; `applyVisibility` по extras | **контракт ID сохранить** |
| `layout/activity_admin.xml` | `ScrollView` из `Button` c `android:onClick` | нет секций/иконок, «простыня» кнопок |
| `layout/activity_main.xml` | DataBinding; два «голых» `ProgressBar` (`bind:boolToVisible`) | нет брендированной анимации |
| `values/` | `colors.xml`, `dimens.xml`, `styles.xml` (тема `AppCompat.NoActionBar`) | нет `values-night`, нет токенов блокировки/загрузки |
| Зависимости | нет ConstraintLayout/Material/Lottie, нет `anim/`/`animator/` | базис для нативных AVD |

---

## 4. Дизайн-токены (добавляются)

- **Цвета** (`values/colors.xml`): `lock_screen_background`, `lock_message_text`, `lock_title_text`,
  `lock_accent` (Qurity-акцент), `loader_tint`.
- **Размеры** (`values/dimens.xml`): `lock_padding`, `lock_logo_height`, `lock_message_text_size`,
  `supervisor_icon_size`, `lock_shield_height`, `lock_button_min_height`, `loader_size`.
- **Стили** (`values/styles.xml`): `LockMessageText`, `LockTitleText`, `LockButton`, `AdminButton`.
- **Ночная тема** (`values-night/colors.xml`, Фаза 2): тёмная палитра киоска.

---

## 5. Экран блокировки (Фаза 1 — в этой задаче)

- `RelativeLayout` заменён на **`ConstraintLayout`** (зависимость `androidx.constraintlayout:2.1.4`,
  добавлена 2026-12-13 отдельным шагом): `logo` (верх) → `txtMessage` (0dp + margins) → блок supervisor →
  `ic_shield` (между supervisor и кнопкой, `vertical_bias=0.5`) → `btnUnlock` (низ); без `layout_weight`-костылей.
- Хардкод → токены; `textSize` в `sp`; `*_toEndOf`/`marginStart`; `fitsSystemWindows="true"` (immersive сохраняется Java-кодом).
- **Не трогаем**: secret-tap (Java на `logo`), `applyVisibility`, lock task/оверлеи.
- ✅ ConstraintLayout внедрён отдельным шагом (см. §11 п.1): APK +93 КБ, R8/`lintVital` зелёные.

## 6. Меню админа (Фаза 2) — ✅ реализовано (2026-12-13)

- Секции «Устройство», «Сеть и сервер», «Безопасность», «Опасные действия»; кнопки — `@style/AdminButton`
  (56dp, ripple-фон `bg_admin_button`, тёмный текст), опасные — `AdminButton.Danger` (красный).
- `activity_admin.xml` переписан; **контракт сохранён**: `@+id/toolbar`/`@+id/deviceId` (DataBinding
  `ActivityAdminBinding`) и все `android:onClick`-хендлеры (часть — в `BaseActivity`); **Java не менялась**.
- Строки секций — `admin_section_*` (`translatable="false"` в базе + RU в `values-ru`).
- **Иконки кнопок (добавлено 2026-12-13).** 11 векторных `drawable/ic_admin_*` (без новых зависимостей;
  цвет внутри — `@color/admin_text`, опасные — `@color/red`), в `activity_admin.xml` у каждой кнопки
  `android:drawableStart` + `android:drawablePadding="12dp"`. Закрывает пропуск требования **R7**
  («секции/**иконки**/радиусы из токенов»): первичная реализация §6 была текстовой, иконок не было
  (подтверждено скриншотом меню на `RF8N90KMN9J`). Проверка упаковки: `aapt2 dump resources` →
  `drawable/ic_admin_*` присутствуют (напр. `0x7f080064 drawable/ic_admin_settings`).
- **Решение по `RecyclerView`:** список меню **статический** (11 пунктов, известны на сборке) →
  `RecyclerView`+`ListAdapter`/`DiffUtil` дали бы абстракцию без пользы (guardrail скилла
  `android-viewsystem-foundations`: «не добавлять абстракцию преждевременно»). Вводить **только если меню
  станет динамическим** (управление с сервера).

## 7. Анимация загрузки (Фаза 1) — ✅ реализовано (2026-12-13)

- `drawable/ic_qmdm_loader.xml` (вектор) + `ic_qmdm_loader_animated.xml` (`<animated-vector>`, вращение).
- Индикатор `loading` в `activity_main.xml` — `ProgressBar` с
  `android:indeterminateDrawable="@drawable/ic_qmdm_loader_animated"` (ProgressBar сам стартует AVD)
  и `android:indeterminateTint="@color/loader_tint"`.
- **Брендированный экран старта** (2026-12-13): фон `@color/lock_screen_background`
  (`View`, `bind:boolToVisible="@{loading}"`) + логотип бренда над лоадером → единый фирменный вид
  загрузки и блокировки.
- `util/MotionPolicy` **не требуется**: AVD/`ValueAnimator` уже уважают системный `ANIMATOR_DURATION_SCALE`
  (reduce-motion).

## 8. Доступность и качество (guardrail скилла)

Контраст ≥ 4.5:1; `contentDescription` на логотипе/шилде; touch-target ≥ 48dp; focus-order сверху вниз;
новые строки по политике `translatable="false"`; никаких `mm`.

## 9. Сборка, проверка, выкатка

```powershell
cd qurity-mdm-android
.\gradlew.bat :app:assembleMasterRelease      # R8: minify+shrink+optimize
.\gradlew.bat :app:testMasterReleaseUnitTest  # unit
.\gradlew.bat :app:lintMasterRelease          # UI-lint (обязателен)
```

Прогон на `RF8N90KMN9J` (adb): экран блокировки, секретный жест, киоск, анимация загрузки.
Выкатка — по `.clinerules/00` §3.8 (APK на устройство; backend/панель не меняются).

## 10. Макет

Владелец: макета в Figma **нет**. Официальный **Figma MCP — только чтение** (Dev Mode → код);
создавать дизайн он не умеет. Поэтому визуальный спек — **HTML-прототип** `docs/ui-revamp/mockup.html`
(три экрана в реальных размерах): открывается в браузере, согласуется и при желании за ~15 мин
переносится в Figma вручную либо подаётся на вход Figma MCP после создания файла.

## 11. Открытые вопросы

1. ✅ `androidx.constraintlayout:2.1.4` добавлен (2026-12-13, отдельным шагом); `MotionLayout` — только при
   необходимости сложных переходов (решение **открыто**).
2. ✅ Тёмная тема сделана: `values-night` + `AppTheme` → `Theme.AppCompat.DayNight` (см. §13).
3. Анимация: AVD (по умолчанию) или Lottie (дизайнерский JSON, +зависимость+лицензия)? — решить перед меню.

---

## 12. Мастер настройки и диалоги — начало (2026-12-13)

Единый набор стилей (внедряется **инкрементально**; ID, `android:onClick` и DataBinding **сохранены**):
- `DialogTitleText`, `QmdmPrimaryButton`, `QmdmSecondaryButton`; drawable `bg_button_primary`
  (переиспользует `bg_admin_button`/`admin_ripple`).

Оформлено в этой задаче:
- **Wizard-экраны:** `activity_initial_setup.xml`, `activity_mdm_choice.xml` — логотип бренда,
  AVD-лоадер (`ic_qmdm_loader_animated`), кнопка `QmdmPrimaryButton`.
- **Enrollment-диалоги:** `dialog_enter_server.xml`, `dialog_enter_device_id.xml` — заголовки
  `DialogTitleText`, кнопки Primary/Secondary.

**✅ Оформлены ВСЕ диалоги (2026-12-13):** `permissions`, `unknown_sources`, `overlay_settings`,
`miui_permissions`, `accessibility_service`, `system_settings`, `all_files_access`, `administrator_mode`,
`change_password`, `confirm_reset` (confirm — `AdminButton.Danger`), `enter_password`, `enter_totp`,
`totp_enroll`, `device_info`, `file_downloading_failed`, `history_settings`, `network_error`
и `activity_error_details`. Заголовки — `DialogTitleText`, действия — `QmdmPrimaryButton`/`QmdmSecondaryButton`;
**ID/`onClick`/DataBinding сохранены**. Сборка R8 ✅, установлено на `RF8N90KMN9J`, DO сохранён, крашей нет.

---

## 13. Тёмная тема (2026-12-13)

- **`values-night/colors.xml`** — ночные значения токенов «светлых» поверхностей:
  `admin_window_bg` `#121821`, `admin_button_bg` `#1E2530`, `admin_button_danger_bg` `#3A1A1A`,
  `admin_section_text` `#9AA6B2`, `admin_text` `#E6EAF0`.
- **`AppTheme` → `Theme.AppCompat.DayNight.NoActionBar`**; сам режим задаётся явно (см. §14) — **по умолчанию тёмный**.
  Токены и иконки меню (`@color/admin_text`) адаптируются автоматически.
- Экран блокировки/загрузки уже тёмные (`lock_*`, `qmdm_accent`) — общих значений достаточно.
- **Иконки меню** (сделал второй агент, 11 шт. `ic_admin_*`, `drawableStart`) используют `@color/admin_text`
  → автоматически контрастны в обеих темах (проверено: валидные vector, все подключены).
- **Проверка:** `adb shell cmd uimode night yes/no` — приложение переживает смену `uiMode` без сбоя (background re-create).
- Визуальная приёмка обоих режимов — за владельцем (AdminActivity/диалоги: вход по секретному жесту+паролю).

---

## 14. Переключатель темы + «принудительно тёмная» (2026-12-13)

- **`helper/ThemeHelper`**: несекретный флаг `theme_dark` в DE-хранилище (`qmdm_ui_prefs`, доступно и в Direct Boot);
  **по умолчанию — `true`** («принудительно тёмная»). `apply()` → `AppCompatDelegate.setDefaultNightMode(MODE_NIGHT_YES|NO)`.
- **`App.onCreate()`** применяет тему **до** создания активностей ⇒ приложение всегда тёмное, пока админ не снял тумблер
  (системный `uiMode` на режим не влияет).
- **Админ-меню**: секция «Интерфейс» + `SwitchCompat` (`@+id/themeSwitch`, метка «Тёмная тема»);
  `AdminActivity.setupThemeSwitch()` сохраняет выбор и переключает режим. Строки `admin_section_interface`/`admin_theme_dark` (+RU).
- **Проверка:** `adb shell cmd uimode night yes/no` — процесс жив, крашей нет; режим задаётся флагом QMDM, а не системой.

---

## 15. Цвета и темы: аудит и исправления (2026-12-13)

**Задача владельца:** «посмотри клиентскую часть Android и дай предложения по тёмной/светлой теме,
цветовым гаммам, best practices». Предложения выданы с посчитанным контрастом; решения приняты
исполнителем («на твой выбор») и реализованы **только в ресурсах** (логика/ID/`onClick`/DataBinding не тронуты).

### 15.1. Принятые решения

| # | Решение | Почему |
|---|---|---|
| 1 | **Бренд-акцент — cyan, разведён по темам:** день `#0E7490`, ночь `#87D3E1` | светлый `#87D3E1` на белом = **1.69:1** → акцентный текст (`dialog_enter_device_id`, `dialog_network_error`) и нативные контролы (Switch «Тёмная тема») были практически невидимы в светлой теме |
| 2 | **Primary-кнопка — на бренд-акценте** (`bg_button_primary` → `@color/colorAccent`), текст — `@color/accent_contrast` (день белый **5.36:1**, ночь тёмный **9.95:1**) | в приложении было четыре «акцента» (`colorAccent`/`qmdm_accent`/`wizardPrimary`/`colorPrimary`); интерактив сведён к бренд-cyan |
| 3 | **Мастер настройки остаётся светлым — осознанно** (`SetupWizardTheme` = Light) | он показывается до настройки устройства, его Layouts оформлены под светлый фон; после настройки работает `AppTheme` (DayNight + флаг QMDM) |
| 4 | `qmdm_accent` (`#87D3E1`) — акцент **всегда-тёмных** поверхностей (экран блокировки/загрузки) | там фон `#39424B` в обеих темах → значение совпадает с ночным акцентом |
| 5 | **Значки статус-бара — под тему** (bool-ресурс) | полоса прозрачная ⇒ её фон — поверхность экрана; в светлой теме белые значки не видны. Bool-ресурс вместо дублирования `AppTheme` в `values-night` (стиль в квалифицированной папке заменяет стиль ЦЕЛИКОМ, а не дополняет) |

### 15.2. Что изменено

- `values/colors.xml`: `colorAccent` `#87d3e1` → **`#0E7490`**; `lock_supervisor_title` `#FF5A67` → **`#FF8A93`**;
  `admin_section_text` `#6B7280` → **`#5B6472`**; удалён мёртвый `grayDark`; добавлены `accent_contrast`,
  `accent_ripple`, `admin_icon_knockout`, `danger_text`, `qmdm_error_text`, `lock_button_text`.
- `values-night/colors.xml`: `colorAccent` `#87D3E1`, `accent_contrast` `#0B2027`, `accent_ripple` `#330B2027`,
  `admin_icon_knockout` `#1E2530`, `danger_text` `#FF6B6B`, `qmdm_error_text` `#FF8080`, `lock_supervisor_title` `#FF8A93`.
- **Новые** `values/bools.xml` + `values-night/bools.xml`: `qmdm_light_system_bars` (день `true` = тёмные значки, ночь `false`).
- `styles.xml`: `AppTheme` + `android:windowLightStatusBar=@bool/qmdm_light_system_bars`; `AdminButton.Danger` → `@color/danger_text`;
  `LockButton.textColor` → `@color/lock_button_text`; `QmdmPrimaryButton.textColor` → `@color/accent_contrast`;
  удалены мёртвые `regularText`/`titleText` (0 использований в layout/Java).
- drawable: `bg_button_primary` (акцент + `accent_ripple`); `ic_admin_totp/permissions/server/device_id` — белый глиф →
  `@color/admin_icon_knockout` (белое на красном в `ic_admin_warning`/`reboot` оставлено — там корректно).
- layout: `dialog_enter_totp.xml`, `dialog_totp_enroll.xml` — хардкод `#CC0000` → `@color/qmdm_error_text`.
  **Хардкод-цветов в layout теперь 0** (проверено grep).
- `values/dimens.xml` + `values-w400dp/dimens.xml`: размеры **текста** `dp` → `sp` (масштабируется системным шрифтом).

### 15.3. Контраст (WCAG 2.x) — до → после

| Пара | Было | Стало |
|---|---|---|
| акцентный текст на белом | 1.69 FAIL | **5.36 OK** |
| `colorAccent` как tint контролов (Switch) на белом | 1.69 FAIL | **5.36 OK** |
| белый глиф внутри иконки (`admin_text` в тёмной теме) | ~1.16 FAIL | **9.13 OK** (глиф тёмный) |
| текст `AdminButton.Danger` | 3.89 / 3.52 FAIL | **5.02 / 5.64 OK** |
| `lock_supervisor_title` | 3.36 FAIL | **4.53 OK** |
| `admin_section_text` (день) | 4.46 FAIL | **5.52 OK** |
| текст ошибки в диалогах на тёмной поверхности | 1.71 FAIL | **6.35 OK** |

### 15.4. Проверки

`.\gradlew.bat :app:assembleMasterRelease` — **BUILD SUCCESSFUL** (R8 minify+shrink+optimize), `:app:testMasterReleaseUnitTest` —
**280 / 0 / 0**, `:app:lintMasterRelease` — **0** (`LINT_EXIT=0`). APK **3.10 МиБ**; `aapt2 dump resources` подтверждает
новые ресурсы и привязки в сборке (`color/accent_contrast`, `color/admin_icon_knockout`, `color/qmdm_error_text`,
`bool/qmdm_light_system_bars`). Установлен на `RF8N90KMN9J` (`adb install -r` → **Success**), **Device Owner сохранён**,
смена `cmd uimode night yes/no` — процесс жив, краш-буфер пуст.

### 15.5. Открытое

1. **Визуальная приёмка обеих тем владельцем** (AdminActivity/диалоги/экран блокировки) — вход по секретному жесту + пароль.
2. ✅ **ЗАКРЫТО 2026-12-13 (дело было не в сети устройства):** причина — на прод-хосте брокер публиковался на порту
   **11883** вместо **31000** (дефолт `${MQTT_HOST_PORT:-11883}` в `docker-compose.yml`, а прод-`.env` его не
   переопределял), поэтому TCP 31000 → `ECONNREFUSED`. Дефолт возвращён на `31000`, контейнер пересоздан —
   устройство подключилось (`New client connected … as test3`). Открытым остаётся только наблюдение про **плотный
   ретрай** клиента при `ECONNREFUSED` (`MqttConnection Connecting` ~35 срабатываний за короткое окно) — техдолг «backoff».
3. `windowLightNavigationBar` (API 27+) не добавлен: нужен полный `values-v27/styles.xml` (дублирование стиля) либо bool-ресурс
   + проверка на устройстве с 3-кнопочной навигацией.

---

## 16. Шапка панели, копирайт и цветные иконки (2026-12-13)

**Задача владельца:** «в светлой теме в админ-панели не видно копирайт 2026 qurity.kz»; «цвет фона сделай у всех
одинаковый»; «можно иконки сделать разноцветные?». Уточнение по фону выбрано владельцем: **шапка (Toolbar) — в цвет
тела панели** (убрать тёмную полосу сверху в светлой теме).

### 16.1. Причины и решения

| # | Что было | Причина | Решение |
|---|---|---|---|
| 1 | Копирайт `(c) 2026 qurity.kz` не виден в светлой теме | Это **подзаголовок Toolbar**: `AdminActivity:110` → `binding.toolbar.setSubtitle(ProUtils.getCopyright(this))`; в `activity_admin.xml` фон был `@color/lock_screen_background` (#39424B — тёмный в **обеих** темах), `app:titleTextColor="@color/white"`, а **`app:subtitleTextColor` не задан** → подзаголовок брал тёмный цвет темы и сливался с тёмной шапкой | добавлен `app:subtitleTextColor="@color/admin_section_text"` (#5B6472 день / #9AA6B2 ночь) |
| 2 | Фон шапки ≠ фон тела панели | Фон Toolbar — `lock_screen_background` (цвет экрана блокировки, всегда тёмный) | фон Toolbar → **`@color/admin_window_bg`** (день #F4F6F8 / ночь #121821), заголовок → `@color/admin_text`; стрелка «назад» → новый **`drawable/ic_admin_back`** (`admin_text`) вместо белой `ic_arrow_back_white_24dp` (она была невидима на светлой шапке и **использовалась только здесь** → удалена) |
| 3 | Иконки меню однотонные | Все 11 `ic_admin_*` красились в `@color/admin_text` (кроме `reboot`/`warning` — `@color/red`) | добавлены 5 токенов `admin_icon_{teal,green,blue,violet,amber}` (**день** — тёмные насыщенные, **ночь** — светлые) и распределены по иконкам; «опасные» (`reboot`, `warning`) **оставлены красными** — семантика угрозы + фон красной карточки (`admin_button_danger_bg`), где белый глиф корректен в обеих темах |
| 4 | Тумблер темы срабатывал не с первого нажатия | **Предсуществующий дефект:** система восстанавливает сохранённое состояние `SwitchCompat` при пересоздании активности (смена `uiMode`), слушатель вызывался повторно и **откатывал** выбор | слушатель идемпотентен: `if (isChecked == ThemeHelper.isDark(this)) return;` — реагируем только на реальное действие пользователя |

**Назначение цветов (разноцветные иконки):** `settings`/`network` — teal; `unlock`/`password` — green;
`device_id`/`server` — blue; `home`/`totp` — violet; `permissions` — amber; `reboot`/`warning` — red.
Двухцветные иконки сохраняют «выбивающий» глиф `@color/admin_icon_knockout` (белый днём / тёмный ночью): день —
тёмная фигура + белый глиф, ночь — светлая фигура + тёмный глиф.

### 16.2. Проверки

`.\gradlew.bat :app:assembleMasterRelease` — **BUILD SUCCESSFUL** (R8 minify+shrink+optimize, 2m56s);
`:app:testMasterReleaseUnitTest` — **280 / 0 / 0**; `:app:lintMasterRelease` — **0 ошибок** (81 warning / 2 info —
как в baseline). `aapt2 dump resources` подтверждает 12 `drawable/ic_admin_*` (включая новый `ic_admin_back`) и
**отсутствие** `ic_arrow_back_white_24dp`.

**Прогон на `RF8N90KMN9J` (снимки светлой и тёмной темы):** шапка в один цвет с телом панели в обеих темах;
копирайт `(c) 2026 qurity.kz` читается; иконки цветные; переключение темы — **одним нажатием**, выбор **сохраняется**
в DE-хранилище (`qmdm_ui_prefs.xml` → `theme_dark`) и переживает перезапуск процесса и `adb install -r`.
Устройство оставлено в тёмной теме (как было до прогона), Device Owner сохранён.

---

## 17. Текст под спиннером и скруглённые окна диалогов (2026-12-13)

**Задача владельца:** «под спиннером при запросе конфигурации в светлой теме не читаемые надписи»; «при вводе
пароля администратора можно закруглить края окна?».

### 17.1. Нечитаемые надписи (светлая тема)

| # | Что | Причина | Решение |
|---|---|---|---|
| 1 | Текст **`Подготовка к запуску`** под спиннером на экране загрузки (`activity_main.xml`, состояние `loading`) | Блок диалога лежит ПОВЕРХ фона `@color/lock_screen_background` (#39424B — **одинаков в обеих темах**), а у `TextView` не было `textColor` → цвет брался из темы: в светлой теме тёмный текст на тёмном фоне (найдено по дампу `uiautomator`: `text="Подготовка к запуску"` на `[335,1383][745,1437]`) | `android:textColor="@color/lock_message_text"` (#FFFFFF, контраст 9.53:1) |
| 2 | Счётчики `скачано/всего` и разделитель в том же блоке | То же (без `textColor`) | Тот же токен `lock_message_text` |
| 3 | Горизонтальный индикатор загрузки файла | `progressTint` не задан → краска из `colorAccent` (в светлой теме тёмный cyan на тёмном фоне) | `android:progressTint="@color/qmdm_accent"` |
| 4 | **Найдено попутно, тот же дефект:** оверлей «Приложение не разрешено» (`layout_application_not_allowed.xml`) | Фон — `@color/colorPrimaryDark` (#000000), у сообщения не было `textColor` → в светлой теме тёмный текст на чёрном | `android:textColor="@color/lock_message_text"` |

**Правило.** Для любой разметки, которая рисуется поверх **фиксированно-тёмной** поверхности
(`lock_screen_background`, `colorPrimaryDark`), цвет текста задаётся **явно** — неявный цвет темы в светлой теме
делает такой текст невидимым. Эталон — токен `lock_message_text` (белый, общий для обеих тем).

### 17.2. Скруглённые углы окон диалогов

**Причина.** `new Dialog(context)` берёт фон окна из темы: у AppCompat это 9-patch
`abc_dialog_material_background` — **квадратные углы**.

**Решение.** `helper/DialogStyleHelper.applyRoundedWindow(dialog)` подменяет фон **окна** на
`drawable/bg_dialog` (скруглённый прямоугольник; радиус `dialog_corner_radius` = 16 dp). Вызывается до `show()`
в 8 местах: `MainActivity` (пароль администратора), `LockActivity` (пароль + TOTP), `AdminActivity`
(подтверждение сброса, смена локального пароля, TOTP вкл/выкл), `MdmChoiceSetupActivity` (ID устройства).

**Два неочевидных момента (оба проверены на устройстве):**

1. **Панель надо оставить с внешним отступом.** Окно диалога на телефоне почти во всю ширину экрана
   (измерено: окно `[0,894][1079,1459]` при экране 1080 px), а видимая панель — это 9-patch с инсетами 16 dp
   (`[42,936][1037,1417]`). Если закрасить окно целиком, скруглённые углы уедут за край экрана и **не будут видны**.
   Поэтому `bg_dialog` — это `<inset 16dp>` + скруглённый `<shape>`.
2. **Внутренние поля окна нужно сохранить.** Окну нужны те же 16 dp внутренних полей, что давал 9-patch,
   иначе содержимое диалога сместится и расширится. `InsetDrawable` сообщает окну поля вложенного drawable
   **плюс** свои инсеты — но только если вложенный `ShapeDrawable` заявит padding, поэтому у `<shape>` стоят
   явные «нулевые» `<padding 0dp/>`. **Проверено:** геометрия диалога до/после совпала байт-в-байт
   (`[42,936][1037,1417]`, поле пароля `[84,1082][995,1207]`).

**Ограничения.** Тень окна при подмене 9-patch теряется: публичного API «тень окна диалога» на всех
поддерживаемых API нет (`WindowManager.LayoutParams.elevation` — **hidden**, сборка с ним падает; проверено).
Окно читается за счёт затемнения фона. `AlertDialog` (показ кода восстановления TOTP) не закруглён — он использует
свой фон AppCompat; при желании — отдельной правкой.

### 17.3. Проверки

Сборка `:app:assembleMasterRelease` — **BUILD SUCCESSFUL** (R8), unit-тесты **280 / 0 / 0**, `:app:lintMasterRelease` —
**0 ошибок**. В APK (`aapt2 dump resources`): `drawable/bg_dialog`, `color/dialog_surface_bg`,
`dimen/dialog_corner_radius`, `dimen/dialog_window_inset`.

**Прогон на `RF8N90KMN9J`:**

| Проверка | Результат |
|---|---|
| Скругление окна диалога | ✅ **визуально** — диалог «Сменить локальный пароль» (`AdminActivity`, **не** под `FLAG_SECURE`) снят `screencap`: карточка со скруглёнными углами, содержимое с полями |
| Диалоги под `FLAG_SECURE` (пароль админа, TOTP) | Скриншот **невозможен by design** (проверено: даже `su -c screencap` даёт чёрный кадр) — визуальная приёмка за владельцем; геометрия проверена через `uiautomator` (совпала с «до») |
| Экран загрузки (текст под спиннером) | Визуально **не воспроизводится** на этом устройстве — конфигурация берётся из кэша и блок `loading` не успевает показаться (экран ловится только splash → контент). Исправление проверено на уровне ресурсов (цвет задан явно, контраст 9.53:1); текст «Подготовка к запуску» подтверждён дампом `uiautomator` |
| Устройство | Оставлено в тёмной теме (как было), лаунчер на экране, **Device Owner сохранён** |

### 17.4. Единый стиль ВСЕХ окон (дополнено 2026-12-13)

**Репорт владельца (тёмная тема):** «изменить URL сервера», «изменить ID устройства», «сведения об устройстве»
имеют **серый фон и прямые углы**; «приведи все элементы к единому стилю как у ввода пароля».

**Причина (почему они остались прежними).** Первый проход применял хелпер только к створкам, найденным по
шаблону `new Dialog(this)` — **без пробелов** внутри скобок. В `BaseActivity` и `MainActivity` запись иная:
`new Dialog( this );` (с пробелами) → **14 окон выпали** из правки. Их разметка (`@style/DialogTitleText`,
`QmdmPrimaryButton`/`QmdmSecondaryButton`) уже совпадала со стилем диалога пароля — отличался только фон **окна**
(9-patch темы: серый + прямые углы).

**Сделано.** `DialogStyleHelper.applyRoundedWindow()` применён ко **всем** створкам `new Dialog(...)` в проекте.
Проверка полноты — сверкой счётчиков: **22 створки / 22 вызова** (AdminActivity 4, BaseActivity 4, LockActivity 2,
MainActivity 11, MdmChoiceSetupActivity 1).

| Файл | Окна |
|---|---|
| `BaseActivity` | «Изменить ID устройства», «Изменить URL сервера», «Сведения об устройстве», «Ошибка сети» |
| `MainActivity` | пароль администратора (было в §17), разрешения, accessibility-сервис, режим администратора, «файл не скачан», история, оверлей, all-files, неизвестные источники, MIUI-разрешения, системные настройки |

**Что осознанно НЕ покрыто** (другой конструктор, не `new Dialog`): `AlertDialog` (`ConfigUpdater:1266`,
`MainActivity:1838/3434`, `InitialSetupActivity:166`, показ кода восстановления TOTP в `AdminActivity`) и
`ProgressDialog` (`BaseActivity.exitToSystemLauncher` — спиннер «отключение блокировок»). У `AlertDialog` фон окна
одновременно служит контейнером содержимого (несёт инсеты alert-разметки), поэтому менять его «тем же
drawable» без отдельной проверки нельзя — вынесено за рамки.

**Проверка на `RF8N90KMN9J` (тёмная тема, снимки `screencap`):** «Изменить ID устройства», «Изменить URL сервера»,
«Сведения об устройстве» — скруглённые углы и поверхность `dialog_surface_bg` (#1E2530), совпадающая с карточками
панели (вместо серого 9-patch); заголовки и кнопки — те же стили, что у окна пароля. Сборка R8 ✅,
unit-тесты **280/0/0**, lint **0 ошибок**. Устройство оставлено в тёмной теме, лаунчер на экране, DO сохранён
(окна «ID»/«URL» не cancelable — закрывались штатными кнопками «Сохранить»/«OK» с теми же значениями).
