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
