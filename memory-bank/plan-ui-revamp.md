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

---

## 18. Бренд-лок-ап «щит + URITY» и фон экрана блокировки (2026-12-17)

**Задача владельца:** «`@drawable/logoqrity` заменить на `ic_qrity_shield.xml` + текст "URITY";
`@drawable/ic_shield` заменить на `Щит с молниями.jpg` — уменьшить размер файла без потери качества, поместить
на задний фон на весь экран; карточку "Блокировка SIM (ICCID)" сделать схлопывающей».

### 18.1. Бренд-лок-ап

| Было | Стало |
|---|---|
| `@drawable/logoqrity` — растр 1985×853 (415 КБ): щит-«Q» + «URITY» + «Mobile Telecom» | вектор `@drawable/ic_qrity_shield` (щит-«Q») + `TextView` «URITY» (`@string/brand_wordmark`) |

- **Цвет (решение владельца):** щит — `@color/brand_orange` (#FF4500, бренд-цвет, одинаков в обеих темах);
  текст «URITY» — **белый** (`@color/lock_message_text`) на тёмных экранах (`LockActivity`/`MainActivity`-loading)
  и `@color/brand_wordmark_on_light` (#1F2937) на светлом мастере (`SetupWizardTheme` — `InitialSetupActivity`,
  `MdmChoiceSetupActivity`), иначе белый текст был бы невидим на светлом фоне.
- **Токены:** `dimens` `brand_shield_size` (60dp), `brand_wordmark_text_size` (44sp); мёртвый `lock_shield_height` удалён.
- **Макеты:** лок-ап встроен в `activity_lock` (`@+id/logo` — цель тайного жеста, сохранён), `activity_main`
  (состояние loading, `bind:boolToVisible` — обёрнут в `LinearLayout`), `activity_initial_setup`, `activity_mdm_choice`.
  «Mobile Telecom» из старого логотипа **не переносится**.
- `logoqrity.png` удалён; записи `IconLocation` из `app/lint-baseline.xml` убраны (baseline уменьшается, не растёт).

### 18.2. Фон экрана блокировки

- `Щит с молниями.jpg` (864×1152) → `res/drawable-nodpi/lock_background.jpg`. **Сжатие без видимой потери:**
  .NET `System.Drawing` (GDI+ JPEG q88, метаданные вырезаны): **601 581 → 133 944 байт (−78 %)** (сравнены q82…q95).
  `nodpi` — чтобы фон не масштабировался по плотности.
- `activity_lock.xml` переструктурирован: корень отдаёт `@color/lock_screen_background` как **фолбэк**, добавлен
  полноэкранный `ImageView` (`0dp`×`0dp`, `scaleType=centerCrop`, edge-to-edge), контент — во вложенном
  `ConstraintLayout` (`paddingTop/Bottom=@dimen/lock_padding`, `paddingStart/End=@dimen/lock_horizontal_padding`).
  Декоративный `@+id/ic_shield` удалён; ID-контракт (`logo`, `txtMessage`, `*Supervisor`, `btnUnlock`) сохранён;
  `LockActivity.java` **не менялась**.
- `ic_shield.png` удалён.

### 18.3. Проверки

`:app:assembleMasterRelease` ✅ (R8; APK **3.06 МБ** — меньше прежнего: удалён растр 415 КБ, добавлен фон 134 КБ);
`:app:lintMasterRelease` ✅ **0 ошибок**; `:app:testMasterReleaseUnitTest` ✅ **305 / 0 / 0**. В APK
(`aapt2 dump resources`): `drawable/ic_qrity_shield`, `drawable/lock_background`; **нет** `logoqrity`/`ic_shield`.
R8: `LockActivity`/`MainActivity` → имена сохранены. **Прогон на `RF8N90KMN9J`** (adb `install -r` → Success):
DO сохранён; снимок экрана блокировки — на весь экран «Щит с молниями», сверху «щит + URITY».

> **Панель:** карточка «Блокировка SIM (ICCID)» — на `Collapsible` (всегда свёрнута); выкачена на прод
> и проверена (`marker_hits=1`, `root=200`, `/api/devices=401`).

### 18.4. Отступы сообщения («текст прилегал к краям») — фикс 2026-12-17

**Симптом (владелец):** текст сообщения экрана блокировки прилегает к краям экрана.

**Причина (найдена дампом `uiautomator`):** `txtMessage` имел bounds `[0,375][1080,657]` — боковой отступ **0**.
На `lockContent` стоял `android:fitsSystemWindows="true"` вместе с `android:padding`; `fitsSystemWindows`
применяет системные insets как padding и **затирает** XML-`padding` (в immersive-режиме insets = 0 → отступ 0).

**Решение:** с `lockContent` снят `fitsSystemWindows`, отступы заданы явно —
`paddingStart/End = @dimen/lock_horizontal_padding` (**32 dp**, новый токен), `paddingTop/Bottom = @dimen/lock_padding`.

**Проверка на `RF8N90KMN9J`** (APK пересобран, `install -r` → Success): `txtMessage`
`[0,375][1080,657]` → **`[84,438][996,652]`** (= **32 dp** с каждой стороны), блок supervisor тоже смещён;
подтверждено скриншотом. Временные эффекты отладки сняты: `mLockTaskModeState=NONE`,
`DISALLOW_CREATE_WINDOWS` отсутствует, устройство на лаунчере.



## 19. Экран обновления/загрузки клиента (2026-12-18)

**Задача владельца (спека):** фон `#060B14`; логотип в верхней части с `marginTop=56dp`;
спиннер загрузки по центру `72dp`, `indeterminateTint=#FF4500`; основной заголовок статуса
`shadowColor=#99FF6D00`, `textColor=#FFA040`, `textSize=20sp`; поясняющий текст под заголовком
`textColor=#B0BEC5`, `textSize=14sp`; номер текущей/новой версии внизу экрана `textColor=#607D8B`,
`textSize=12sp`.

### 19.1. Что это за экран (факт по коду)

Отдельной Activity у обновления нет: это состояние `loading` в `activity_main.xml`
(`MainActivity`), которое показывается во время получения конфигурации и установки приложений.
Раньше это был один центрированный `LinearLayout` (лого-лок-ап + спиннер + сообщение + прогресс),
все тексты — одного уровня, цвет из `@color/lock_message_text` (белый). Теперь это
**композиция из трёх уровней**: шапка (лого сверху), центр (спиннер + заголовок + пояснение +
прогресс), низ (версия).

### 19.2. Токены (добавлены; фиксированные, НЕ из темы)

| Токен | Значение | Смысл |
|---|---|---|
| `update_screen_background` | `#060B14` | фон экрана (всегда тёмный) |
| `update_spinner_tint` | `#FF4500` | спиннер; им же тонирован прогресс загрузки |
| `update_status_text` | `#FFA040` | заголовок статуса (9.7:1 на фоне) |
| `update_status_shadow` | `#99FF6D00` | свечение заголовка (`shadowRadius=8`, dx/dy=0) |
| `update_detail_text` | `#B0BEC5` | пояснение + счётчики байт (10.3:1) |
| `update_version_text` | `#607D8B` | версия внизу (4.5:1) |
| `update_spinner_size` | `72dp` | размер спиннера |
| `update_spinner_margin_bottom` | `24dp` | логотип → спиннер, спиннер → заголовок (и заголовок → прогресс) |
| `update_status_text_size` / `update_detail_text_size` / `update_version_text_size` | `20sp` / `14sp` / `12sp` | размеры текстов |
| `update_detail_margin_top` | `8dp` | заголовок → пояснение |
| `update_version_margin_bottom` | `72dp` | версия от низа экрана (выше системной навигации ≈48dp) |
| ~~`update_logo_margin_top`~~ | — | **удалён** (2026-12-18, вечер): логотип переехал вплотную над спиннером |

**Почему новые токены, а не правка существующих:** `@color/lock_screen_background`,
`@color/loader_tint` и `@dimen/loader_size` используются ещё и на **светлом** мастере настройки
(`activity_initial_setup.xml`). Менять их «за компанию» = перекрасить чужой экран, поэтому у экрана
обновления свои токены. Цвета текстов заданы **явно** (не из темы): экран всегда тёмный, а в светлой
теме тема дала бы тёмный текст на тёмном фоне.

### 19.3. Данные экрана (data binding)

| Переменная | Что несёт | Откуда |
|---|---|---|
| `message` | **основной заголовок статуса** | существующие строки (`main_start_preparations`, `main_activity_update_config`, `main_activity_applications_update`, `main_app_downloading`/`installing`/`removing`, `main_file_downloading`) |
| `detail` | **пояснение под заголовком** | объект операции: имя приложения / путь файла (было склеено в одну строку с заголовком) |
| `versionText` | **версия внизу** | `Qurity MDM <BuildConfig.VERSION_NAME>`; при обновлении **самого лаунчера** — `<текущая> → <новая>` (`application.getVersion()` для нашего packageId) |

Единая точка заполнения — `MainActivity.showUpdateStatus(statusRes, detail)`; «текущая → новая»
показывает `showUpdateVersionIfSelf(application)`. Пояснение скрывается адаптером
`textToVisible` (`databinding/ViewBindingUtils`), когда пояснять нечего (пустая строка/GONE —
иначе пустой `TextView` занимал бы строку).

### 19.4. Проверки

`:app:assembleMasterRelease` ✅ (R8), `:app:testMasterReleaseUnitTest` ✅, `:app:lintMasterRelease` ✅ 0 ошибок;
XML разметки валиден. Значения токенов в собранном APK подтверждены `aapt2 dump resources`;
замеры на устройстве (запуск, установка, геометрия) — §19.5.

### 19.5. Дополнение владельца (2026-12-18, вечер): логотип — к спиннеру, версия — выше системной навигации

**Задача:** «логотип опусти ниже к спиннеру»; «надпись версии подними выше над нижней панелью
(где home, recent, back)».

| Что | Было | Стало |
|---|---|---|
| Логотип | отдельный блок, прибит к верху: `layout_alignParentTop` + `marginTop=56dp` (на устройстве `y=147…317`) | **первый элемент центрального блока**, сразу над спиннером: `marginBottom=@dimen/update_spinner_margin_bottom` (24dp) |
| Версия | `marginBottom=24dp` от низа → строка попадала под панель навигации | `update_version_margin_bottom = **72dp**` (панель навигации 48dp + 24dp воздуха) |

**Почему логотип перенесён в блок, а не «опущен отступом»:** отступ сверху — это привязка к верху
экрана, и на другом разрешении логотип снова окажется далеко от спиннера. Внутри центрального блока
он **всегда** на 24dp выше индикатора. При этом спиннер остался почти в центре: высота логотипа
(60dp + 24dp) сверху ≈ высота заголовка с пояснением снизу.

**Замеры на `RF8N90KMN9J`** (adb `install -r` → Success; геометрия из `uiautomator dump`, 420 dpi ⇒ 1dp = 2.625px):

| Элемент | Bounds (px) | Смысл |
|---|---|---|
| `main_update_logo` | `[278,918][801,1088]` | логотип в центре, над спиннером |
| спиннер (`ProgressBar`) | `[445,1151][634,1340]` | 189px = **72dp**, центр y≈1245 ≈ центр экрана (1200) |
| `main_update_status` | `[208,1403][871,1481]` | заголовок под спиннером |
| `main_update_version` | `[408,2164][672,2195]` | строка версии |
| `NavigationBar0` | `h=126` (=48dp) | низ панели навигации начинается с y≈2274 |

Итог: зазор логотип→спиннер = **63px = 24dp**; зазор версия→панель навигации = 2400−126−2195 =
**79px = 30dp** (до правки строка стояла на 63px от низа, т.е. **под** панелью).

**Значения ресурсов в собранном APK** (`aapt2 dump resources`): `#ff060b14`, `#ffff4500`,
`#ffffa040`, `#ffb0bec5`, `#ff607d8b`, `72.000000dp`, `20/14/12sp`, `update_version_margin_bottom=72dp`.

> **Ограничение проверки (честно).** Пиксельный кадр **видимого** экрана обновления снять не удалось:
> на «тёплом» старте состояние `loading` живёт ≈3 с (конфигурация берётся с локального сервера),
> а `uiautomator dump` на этой прошивке перечисляет и скрытые (`GONE`) вьюхи с их **последними**
> разложенными границами — поэтому дамп не доказывает, что экран виден прямо сейчас (симптом:
> дамп показывает `main_update_*`, а скриншот — уже контент). Удержать экран можно было только
> паузой бэкенда, но этот приём на боевом контуре **больше не применять** (см. инцидент в
> `activeContext.md`: пауза + обрыв VPN дали недоступность API). Цвета подтверждены значениями
> ресурсов в APK и предыдущим пиксельным замером диалога сообщения (те же токены `#FF4500`/`#FFA040`).



