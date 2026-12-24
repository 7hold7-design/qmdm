/**
 * Курированный список предустановленного ПО Samsung для пресета конфигурации (бэклог §11.1).
 *
 * <p><b>Источник.</b> `memory-bank/plan-samsung-debloat.md`: §5 «Безопасные» — пакеты, которые
 * **уже отключены на живом устройстве** (One UI и киоск работают), §6 «Рекомендуемые» — bloatware,
 * рекомендуется скрывать, §7 «Рискованные» — условно/опасное (влияет на функции устройства:
 * камера, поиск, лицо, обновления, доступность). Плюс группа «телеметрия и диагностика» —
 * пакеты, которые **измеренно** работали в фоне на стенде (§12 плана) и не входили в §5–§7.
 *
 * <p><b>Рискованные группы в пресете есть, но никогда не отмечены по умолчанию</b> и снабжены
 * оговоркой в каждой строке: это решение администратора, а не «рекомендация продукта» (каталог §7
 * требует прогона на устройстве после применения).
 *
 * <p><b>Механизм.</b> Скрытие под Device Owner (`DevicePolicyManager.setApplicationHidden`,
 * V57): системное приложение нельзя удалить, но можно убрать из киоска. Политика **обратима** —
 * снятие галочки «Скрыть» в таблице приложений возвращает приложение.
 *
 * <p><b>Почему список живёт в панели, а не на сервере.</b> Это данные о конкретной оболочке
 * (One UI), а не политика контура: панель уже владеет каталогом приложений и списком
 * `applications` конфигурации, поэтому пресет не требует ни нового маршрута, ни миграции.
 *
 * <p>Критичные пакеты (SystemUI, GSF, «Настройки», установщик, клавиатура, HOME) в списке
 * отсутствуют, а на устройстве их дополнительно защищает `AppHidePolicy` (клиент) — скрытие
 * «управляющего минимума» невозможно даже при ошибке в списке.
 */

export type SamsungPresetTier = 1 | 2 | 3;

export interface SamsungPresetApp {
  /** Имя пакета — оно же `packageName` в каталоге панели. */
  pkg: string;
  /** Человекочитаемое название: попадёт в каталог, если пакета там ещё нет. */
  name: string;
  /**
   * Для чего нужен пакет — «что это за приложение» на человеческом языке. Показывается
   * в подсказке-тогглтипе рядом с галочкой (гайд `tooltip`: назначение — это контент,
   * который «можно и хочется узнать», поэтому нужен явный affordance, а не только hover).
   * Поле **обязательное**: так компилятор доказывает, что подсказка есть у каждого пункта.
   */
  purpose: string;
  /** Короткая оговорка для админа (показывается рядом с галочкой). */
  note?: string;
}

export interface SamsungPresetGroup {
  id: string;
  title: string;
  /**
   * Уровень группы по риску: 1 — «безопасные, уже отключены на живом устройстве»
   * (отмечены по умолчанию), 2 — «рекомендуемые, проверяйте One UI» (по умолчанию не отмечены),
   * 3 — «рискованные, влияют на функции устройства» (по умолчанию не отмечены).
   */
  tier: SamsungPresetTier;
  apps: SamsungPresetApp[];
}

export const SAMSUNG_BLOATWARE_GROUPS: SamsungPresetGroup[] = [
  {
    id: 'tier1',
    title: 'Безопасные — уже отключены на живом устройстве',
    tier: 1,
    apps: [
      { pkg: 'com.samsung.android.themestore', name: 'Galaxy Themes (магазин тем)', purpose: 'Магазин тем Galaxy: покупка и установка тем, шрифтов, иконок.' },
      { pkg: 'com.samsung.android.game.gamehome', name: 'Game Launcher', purpose: 'Игровой режим One UI: библиотека игр, отключение уведомлений, запись.' },
      { pkg: 'com.samsung.android.arzone', name: 'AR Zone', purpose: 'AR-развлечения камеры: AR Emoji, «Мой питомец», AR-рисование.' },
      { pkg: 'com.sec.android.app.fm', name: 'FM-радио', purpose: 'Приём эфирного FM-радио через аппаратный тюнер телефона.' },
      { pkg: 'com.sec.android.emergencylauncher', name: 'Лаунчер аварийного режима', purpose: 'Упрощённый «экстренный» экран: SOS, вызов помощи, минимум приложений.' },
      { pkg: 'com.samsung.android.cmfa.framework', name: 'Samsung CMFA (фреймворк)', purpose: 'Библиотека Samsung CMFA (FIDO): основа биометрического входа в Samsung-сервисы.' },
      { pkg: 'com.samsung.cmfa.AuthTouch', name: 'Samsung CMFA (аутентификация)', purpose: 'Компонент биометрической аутентификации (отпечаток) для Samsung Pass и Bixby.' },
      { pkg: 'com.google.android.youtube', name: 'YouTube', purpose: 'Приложение YouTube: просмотр видео.' },
      { pkg: 'com.google.android.apps.maps', name: 'Google Maps', purpose: 'Карты Google: навигация, поиск мест, общественный транспорт.' },
      { pkg: 'com.google.android.documentsui', name: 'Files (системный, Google)', purpose: 'Файловый менеджер Google: диалоги «Открыть файл» / «Сохранить в…» в других приложениях.' },
    ],
  },
  {
    id: 'store',
    title: 'Магазин, обновления, оформление',
    tier: 2,
    apps: [
      {
        pkg: 'com.sec.android.app.samsungapps',
        name: 'Galaxy Store',
        purpose: 'Магазин приложений Samsung: установка и обновление приложений Galaxy.',
        note: 'через него Samsung обновляет свои приложения',
      },
      { pkg: 'com.samsung.android.app.updatecenter', name: 'Samsung-обновления ПО', purpose: 'Центр обновлений Samsung: обновление системного ПО и приложений Samsung.' },
      { pkg: 'com.samsung.android.themecenter', name: 'Galaxy Themes (подсистема)', purpose: 'Подсистема тем One UI: применение темы и шрифтов к системе.' },
      { pkg: 'com.samsung.android.app.dressroom', name: 'Обои и темы (Dressroom)', purpose: 'Раздел «Обои и стиль»: подбор обоев, смена по расписанию, виджеты блокировки.' },
      { pkg: 'com.samsung.android.wallpaper.res', name: 'Ресурсы обоев', purpose: 'Встроенные в прошивку Samsung обои и живые обои.' },
      { pkg: 'com.samsung.android.app.aodservice', name: 'Always On Display', purpose: 'Экран Always On: часы и уведомления на погашенном дисплее.' },
    ],
  },
  {
    id: 'bixby',
    title: 'Bixby / AI',
    tier: 2,
    apps: [
      { pkg: 'com.samsung.android.bixbyvision.framework', name: 'Bixby Vision (фреймворк)', purpose: 'Bixby Vision: распознавание объектов и текста камерой (перевод, товары, QR).' },
      { pkg: 'com.samsung.android.app.settings.bixby', name: 'Настройки Bixby', purpose: 'Экран настроек голосового ассистента Bixby.' },
      { pkg: 'com.samsung.android.rubin.app', name: 'Bixby Routines', purpose: 'Автоматизации «если …, то …»: по месту, времени, Wi-Fi, зарядке.' },
      { pkg: 'com.samsung.android.app.reminder', name: 'Samsung Reminder', purpose: 'Напоминания по времени и месту, синхронизация с календарём.' },
      {
        pkg: 'com.samsung.android.bbc.bbcagent',
        name: 'Агент Bixby/BBC',
        purpose: 'Связующий агент сервисов Bixby: обновление и запуск компонентов ассистента.',
        note: 'проверять вместе с группой Bixby',
      },
    ],
  },
  {
    id: 'games',
    title: 'Игры',
    tier: 2,
    apps: [
      { pkg: 'com.samsung.android.game.gametools', name: 'Game Booster (оверлей)', purpose: 'Игровой оверлей: блокировка уведомлений, приоритет производительности, блокировка касаний.' },
    ],
  },
  {
    id: 'ar',
    title: 'AR / эмодзи / динамическая блокировка',
    tier: 2,
    apps: [
      { pkg: 'com.samsung.android.aremoji', name: 'AR Emoji', purpose: 'Аватары-эмодзи: создание своего AR-персонажа и его использование в чатах.' },
      { pkg: 'com.samsung.android.ardrawing', name: 'AR Doodle', purpose: 'Рисование поверх видео прямо в приложении «Камера».' },
      { pkg: 'com.samsung.android.app.dofviewer', name: 'AR-контент (Depth of Field)', purpose: 'Просмотр «живых фото» и AR-контента с эффектом глубины.' },
      { pkg: 'com.samsung.android.visualars', name: 'AR-сервисы', purpose: 'Служебные AR-сервисы One UI: распознавание сцены для AR-функций камеры.' },
      { pkg: 'com.samsung.android.livestickers', name: 'Живые стикеры камеры', purpose: 'Наклейки и маски поверх лица в режиме камеры.' },
      { pkg: 'com.samsung.android.dynamiclock', name: 'Dynamic Lock Screen', purpose: 'Смена обоев экрана блокировки по тематическим коллекциям.' },
      {
        pkg: 'com.samsung.android.appseparation',
        name: 'Разделение приложений (Samsung)',
        purpose: 'Вторая копия приложения (два аккаунта одновременно) в One UI.',
        note: 'проверять отдельно',
      },
    ],
  },
  {
    id: 'edge',
    title: 'Edge-панели (нужны все четыре — иначе панель останется)',
    tier: 2,
    apps: [
      { pkg: 'com.samsung.android.app.cocktailbarservice', name: 'Edge-панели: служба', purpose: 'Служба выдвижных Edge-панелей у края экрана — без неё остальные панели не работают.' },
      { pkg: 'com.samsung.android.app.appsedge', name: 'Edge-панели: приложения', purpose: 'Edge-панель «Приложения»: быстрый доступ к избранным приложениям.' },
      { pkg: 'com.samsung.android.app.taskedge', name: 'Edge-панели: задачи', purpose: 'Edge-панель «Задачи»: недавние приложения и разделённый экран.' },
      { pkg: 'com.samsung.android.app.clipboardedge', name: 'Edge-панели: буфер обмена', purpose: 'Edge-панель «Буфер обмена»: история скопированного текста и картинок.' },
    ],
  },
  {
    id: 'cloud',
    title: 'Облако, аккаунт, Continuity (DeX/Smart View/часы)',
    tier: 2,
    apps: [
      { pkg: 'com.samsung.android.scloud', name: 'Samsung Cloud', purpose: 'Облако Samsung: синхронизация и резервные копии данных телефона.' },
      { pkg: 'com.samsung.android.mobileservice', name: 'Samsung account / cloud-мост', purpose: 'Связь приложений Samsung с учётной записью Samsung (единый вход).' },
      { pkg: 'com.samsung.android.mdx', name: 'Continuity (MDX)', purpose: 'Continuity: «продолжить на другом устройстве», связка телефон ↔ планшет/ТВ/часы.' },
      { pkg: 'com.samsung.android.mdx.kit', name: 'Continuity (MDX Kit)', purpose: 'Библиотека Continuity, которую используют приложения Samsung.' },
      { pkg: 'com.samsung.android.mdx.quickboard', name: 'Continuity (Quickboard)', purpose: 'Continuity: общий буфер обмена и быстрые действия между устройствами.' },
      { pkg: 'com.samsung.android.mcfserver', name: 'Multi-Control (сервер)', purpose: 'Multi Control: управление планшетом или ТВ с телефона (курсор, клавиатура).' },
      { pkg: 'com.samsung.android.mcfds', name: 'Multi-Control (сервис)', purpose: 'Служба связи между устройствами Samsung для Multi Control.' },
      { pkg: 'com.samsung.android.allshare.service.mediashare', name: 'DLNA/AllShare (медиа)', purpose: 'DLNA: трансляция фото/видео с телефона на телевизор.' },
      { pkg: 'com.samsung.android.allshare.service.fileshare', name: 'DLNA/AllShare (файлы)', purpose: 'DLNA: передача файлов между телефоном и домашними устройствами.' },
      { pkg: 'com.samsung.android.smartmirroring', name: 'Smart View (трансляция)', purpose: 'Smart View: беспроводная трансляция экрана на ТВ (Miracast).' },
      { pkg: 'com.samsung.android.easysetup', name: 'Easy Setup (настройка устройств)', purpose: 'Easy Setup: быстрая настройка нового устройства Samsung и перенос учётной записи.' },
      { pkg: 'com.samsung.android.beaconmanager', name: 'BLE-маяки (Proximity)', purpose: 'BLE-маяки Samsung: сценарии «рядом с устройством» (Proximity).' },
      { pkg: 'com.samsung.android.app.watchmanagerstub', name: 'Заглушка Galaxy Wearable', purpose: 'Заглушка, которая предложит установить Galaxy Wearable при подключении часов.' },
    ],
  },
  {
    id: 'payments',
    title: 'Платежи и Samsung Pass',
    tier: 2,
    apps: [
      { pkg: 'com.samsung.android.samsungpass', name: 'Samsung Pass', purpose: 'Менеджер паролей Samsung: хранение и входы по биометрии.' },
      { pkg: 'com.samsung.android.samsungpassautofill', name: 'Автозаполнение Pass', purpose: 'Подстановка паролей из Samsung Pass в браузере и приложениях.' },
      { pkg: 'com.samsung.android.spayfw', name: 'Samsung Pay (фреймворк)', purpose: 'Фреймворк Samsung Pay: бесконтактная оплата (NFC/MST) и карты.' },
    ],
  },
  {
    id: 'misc',
    title: 'Прочее (маркетинговый и сервисный bloatware)',
    tier: 2,
    apps: [
      { pkg: 'com.samsung.android.app.spage', name: 'Samsung Free / Daily (левая панель)', purpose: '«Левая панель» One UI: новостная лента и подборки Samsung.' },
      { pkg: 'com.samsung.android.smartswitchassistant', name: 'Smart Switch', purpose: 'Перенос данных со старого телефона (контакты, фото, приложения).' },
      { pkg: 'com.sec.android.easyMover.Agent', name: 'Smart Switch (агент)', purpose: 'Агент Smart Switch на принимающем устройстве.' },
      { pkg: 'com.samsung.android.app.simplesharing', name: 'Quick Share (простое)', purpose: 'Quick Share: быстрая передача файлов на соседние устройства.' },
      { pkg: 'com.samsung.android.app.sharelive', name: 'Quick Share (live)', purpose: 'Quick Share Live: обмен файлами в реальном времени по ссылке/QR.' },
      { pkg: 'com.samsung.android.stickercenter', name: 'Стикеры клавиатуры', purpose: 'Библиотека стикеров Samsung для клавиатуры.' },
      { pkg: 'com.samsung.android.tadownloader', name: 'Загрузки TAC', purpose: 'Загрузчик TAC: доставка сертификатов и профилей операторских сервисов Samsung.' },
      { pkg: 'com.samsung.android.tapack.authfw', name: 'TAC (аутентификация)', purpose: 'Проверка подлинности TAC-пакетов Samsung (операторские настройки).' },
      { pkg: 'com.samsung.android.forest', name: 'Digital Wellbeing (Samsung)', purpose: 'Учёт времени перед экраном, лимиты приложений, режим сна.' },
      {
        pkg: 'com.samsung.android.app.smartcapture',
        name: '«Умный снимок» Samsung',
        purpose: 'Панель после скриншота: обрезка, прокрутка, запись, рисование; связана с системной функцией скриншотов Samsung.',
        note: 'используется функцией скриншотов Samsung',
      },
      { pkg: 'com.samsung.android.kidsinstaller', name: 'Kids Mode (установщик)', purpose: 'Установщик детского режима Kids Mode.' },
      { pkg: 'com.samsung.android.video', name: 'Samsung Video (проигрыватель)', purpose: 'Видеопроигрыватель Samsung; открывает видеофайлы по умолчанию.' },
      { pkg: 'com.samsung.android.dqagent', name: 'Device Quality Agent (телеметрия)', purpose: 'Телеметрия качества Samsung: сбор отчётов о стабильности устройства.' },
    ],
  },
  {
    id: 'telemetry',
    title: 'Телеметрия и диагностика Samsung (по замеру на стенде)',
    tier: 2,
    apps: [
      {
        pkg: 'com.sec.android.diagmonagent',
        name: 'Диагностика Samsung (телеметрия)',
        purpose: 'Диагностика устройства (DMA): сбор и отправка отчётов о работе и ошибках в Samsung.',
        note: 'отправляет отчёты о работе устройства в Samsung',
      },
      {
        pkg: 'com.sec.android.sdhms',
        name: 'Device Health Manager (статистика питания)',
        purpose: 'Samsung Device Health Manager: статистика энергопотребления и функция «защита батареи» (заряд до 85 %).',
        note: 'также отвечает за «защиту батареи» и статистику энергопотребления — проверяйте политику питания',
      },
      {
        pkg: 'com.samsung.android.lool',
        name: 'Device Care (обслуживание устройства)',
        purpose: '«Обслуживание устройства»: автооптимизация, усыпление фоновых приложений, очистка памяти.',
        note: 'сам усыпляет фоновые приложения: после отключения автооптимизация перестаёт работать',
      },
      { pkg: 'com.samsung.android.networkdiagnostic', name: 'Диагностика сети', purpose: 'Проверка сети в «Обслуживании устройства»: тест соединения и скорости.' },
      { pkg: 'com.samsung.android.smartsuggestions', name: 'Smart Suggestions (подсказки)', purpose: 'Умные подсказки One UI: предлагает приложения и действия по привычкам использования.' },
      { pkg: 'com.samsung.android.privacydashboard', name: 'Privacy Dashboard', purpose: 'Экран приватности: какие приложения и когда обращались к разрешениям.' },
    ],
  },
  {
    id: 'tier3-services',
    title: 'Рискованные — системные сервисы Samsung (влияют на функции устройства)',
    tier: 3,
    apps: [
      {
        pkg: 'com.samsung.android.game.gos',
        name: 'Game Optimizing Service',
        purpose: 'Игровой оптимизатор: управляет частотой процессора и температурой во время игры (троттлинг).',
        note: 'троттлинг производительности и тепла — отключение меняет нагрев и поведение под нагрузкой',
      },
      {
        pkg: 'com.samsung.android.visionintelligence',
        name: 'Samsung Vision («зрение»)',
        purpose: 'Samsung Vision: «понимание» изображения для камеры и галереи — оптимизация сцены, OCR, перевод.',
        note: 'камера: оптимизация сцены, перевод, OCR',
      },
      {
        pkg: 'com.samsung.android.fmm',
        name: 'Find My Mobile',
        purpose: 'Find My Mobile: поиск, удалённая блокировка и стирание телефона через аккаунт Samsung (анти-воровство).',
        note: 'анти-воровство: отключение — устройство не найти и не заблокировать через аккаунт Samsung',
      },
      {
        pkg: 'com.samsung.android.app.galaxyfinder',
        name: 'Finder (поиск в One UI Home)',
        purpose: 'Поиск в лаунчере One UI: находит приложения, настройки и контакты по строке поиска.',
        note: 'в One UI Home пропадёт поиск приложений',
      },
      {
        pkg: 'com.samsung.android.mapsagent',
        name: 'Агент карт/поиска устройства',
        purpose: 'Служебный агент карт и геопоиска: геокодирование и поиск мест для сервисов Samsung.',
        note: 'используется сервисными функциями Samsung',
      },
      {
        pkg: 'com.samsung.android.secsoundpicker',
        name: 'Выбор звуков/рингтонов',
        purpose: 'Системный диалог выбора звука: рингтон, уведомления, будильник из библиотеки Samsung.',
        note: 'ломает выбор звука в настройках Samsung (проверять парой с Sound Picker)',
      },
      { pkg: 'com.samsung.android.app.soundpicker', name: 'Sound Picker', purpose: 'Подбор и установка звуков Samsung (мелодии, уведомления).' },
      {
        pkg: 'com.samsung.android.smartface',
        name: 'Распознавание лица',
        purpose: 'Разблокировка по лицу в One UI: распознавание и проверка живости.',
        note: 'влияет на разблокировку по лицу',
      },
      { pkg: 'com.samsung.faceservice', name: 'Сервис распознавания лица', purpose: 'Служба биометрии лица: хранит и сравнивает шаблон лица.' },
      {
        pkg: 'com.sec.android.soagent',
        name: 'Агент обновлений ПО Samsung',
        purpose: 'Агент обновлений прошивки Samsung: скачивание и установка системных обновлений.',
        note: 'обновления у нас управляются политикой сервера — отключать осознанно',
      },
      {
        pkg: 'com.sec.android.daemonapp',
        name: 'Демон погоды',
        purpose: 'Погодный сервис One UI: данные для виджета погоды и строки на экране блокировки.',
        note: 'погода в One UI (виджет/локскрин)',
      },
    ],
  },
  {
    id: 'tier3-apps',
    title: 'Рискованные — пользовательские приложения Samsung (скрывать, если не нужны)',
    tier: 3,
    apps: [
      {
        pkg: 'com.sec.android.app.camera',
        name: 'Камера',
        purpose: 'Штатное приложение «Камера» Samsung: фото и видео, режимы съёмки, сканирование документов.',
        note: 'камера станет недоступна — только если она не нужна на парке',
      },
      {
        pkg: 'com.sec.factory.camera',
        name: 'Заводская камера (тест)',
        purpose: 'Диагностическое приложение камеры из заводского режима Samsung.',
        note: 'проверять вместе с камерой',
      },
      {
        pkg: 'com.sec.android.gallery3d',
        name: 'Галерея',
        purpose: '«Галерея» Samsung: просмотр фото и видео; к ней обращаются камера и обмен файлами.',
        note: 'её могут ждать другие пакеты (камера, шаринг) — проверяйте после сохранения',
      },
      { pkg: 'com.sec.android.app.myfiles', name: 'Мои файлы', purpose: 'Файловый менеджер Samsung: файлы, SD-карта, USB, установка APK вручную.' },
      { pkg: 'com.samsung.android.calendar', name: 'Календарь', purpose: 'Календарь Samsung: события, напоминания, виджеты расписания.' },
      { pkg: 'com.samsung.android.app.contacts', name: 'Контакты', purpose: 'Телефонная книга Samsung: контакты, связи с звонками и сообщениями.' },
      {
        pkg: 'com.samsung.android.accessibility.talkback',
        name: 'TalkBack (средство доступности)',
        purpose: 'TalkBack: экранный диктор, озвучивающий интерфейс для незрячих и слабовидящих.',
        note: 'экранный диктор для незрячих — убирайте только по решению парка',
      },
      {
        pkg: 'com.samsung.accessibility',
        name: 'Специальные возможности (меню настроек)',
        purpose: 'Меню «Специальные возможности» в настройках Samsung: включение сервисов доступности.',
        note: 'наш a11y-сервис (снимки экрана/жесты) пишет настройки напрямую, но штатное меню исчезнет',
      },
    ],
  },
];

/** Плоский список приложений пресета: подсчёты, поиск в каталоге, проверка «создать». */
export const SAMSUNG_PRESET_APPS: SamsungPresetApp[] = SAMSUNG_BLOATWARE_GROUPS.flatMap(
  (group) => group.apps,
);

/**
 * Отмечено по умолчанию — **только безопасная группа** (пакеты, которые уже отключены на живом
 * устройстве). Рекомендуемые группы в панели перечислены, но не отмечены: план §6 требует
 * скрывать их по частям с проверкой One UI, поэтому решение остаётся за администратором.
 */
export const SAMSUNG_PRESET_DEFAULT_SELECTED: string[] = SAMSUNG_BLOATWARE_GROUPS.filter(
  (group) => group.tier === 1,
).flatMap((group) => group.apps.map((app) => app.pkg));
