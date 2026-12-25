# Правила R8/ProGuard для модуля :app (Qurity MDM launcher).
#
# Назначение: минификация release-сборки (shrink + obfuscate) — client-side
# защита кода и уменьшение размера APK (.clinerules/01-android-client.md §1.4).
#
# ВАЖНО: release использует proguard-android-optimize.txt (с 2026-11-18, техдолг №31
# закрыт). Ранее применялся proguard-android.txt, который несёт -dontoptimize:
# работали только shrink+obfuscate. Теперь включены и оптимизации R8
# (-optimizations !code/simplification/arithmetic,!code/simplification/cast,
# !field/*,!class/merging/*  -optimizationpasses 5  -allowaccessmodification).
#
# Почему это безопасно в нашем коде: вся рефлексия в проекте направлена на КЛАССЫ
# FRAMEWORK, которые R8 не минифицирует и не переименовывает —
#   * DeviceInfoProvider: Class.forName("android.os.SystemProperties"),
#     Class.forName("android.telephony.TelephonyManager").getMethod("getSubscriberId", ...)
#   * SystemUtils: AppOpsManager.class.getDeclaredMethod("setMode", ...)
#   * Utils.isMobileDataEnabled: Class.forName(cm.getClass().getName()) — имя класса
#     берётся в рантайме у framework-объекта, а не из строковой константы, которая
#     могла бы «протухнуть» после переименования;
#   * Paho/Jackson/Retrofit — закрыты keep-правилами ниже и их consumer-правилами.
# Оптимизация опасна там, где переименование строковой константы расходится с кодом:
# этот класс дефектов мы уже поймали на R8-пилоте (Paho logging, см. §4) и он
# остаётся под keep. Полный прогон на устройстве обязателен (см. §1.4.2).
#
# ─────────────────────────────────────────────────────────────────────────────
# История: до 2026-11-18 minifyEnabled был false, а в этом файле стояло правило
#   -keep class !kz.qurity.mdm.legacy.**{ *; }
# Оно ошибочно дважды:
#   1) негатор `!` означает ИСКЛЮЧЕНИЕ имени из выборки, а не «всё кроме»: при
#      единственном элементе с `!` не матчится НИ ОДИН класс (пустышка);
#   2) даже в задуманном виде «keep всего, кроме legacy» — запрет обфускации
#      почти всего приложения, то есть R8 ничего бы не сжал и не защитил.
# Правило `-keep class kz.qurity.mdm.legacy.sdk.UpdateError` было мёртвым:
# пакета kz.qurity.mdm.legacy.** в проекте нет (есть только класс
# launcher/util/LegacyUtils.java — другой пакет). Оба правила удалены.
#
# Glide-правила пересмотрены скиллом r8-analyzer: Glide поставляет собственные
# consumer-правила (proguard.txt внутри glide-4.16.0.aar), которые уже покрывают
# GlideModule / AppGlideModule{<init>} / GeneratedAppGlideModuleImpl. Дублировать
# их не нужно — иначе R8 не сможет оптимизировать наш QmdmGlideModule.
# ─────────────────────────────────────────────────────────────────────────────

# ─── 1. Разбор инцидентов на парке (обязательно) ─────────────────────────────
# APK приезжает на киоски по MDM — отладить «на месте» нельзя. Без этих
# атрибутов стектрейсы (RemoteLogger, ANRError, Log.getStackTraceString,
# e.printStackTrace()) не читаются, а mapping.txt не сопоставляет строки.
#   retrace app/build/outputs/mapping/masterRelease/mapping.txt obfuscated.txt
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ─── 2. JSON-контракты контура /rest/** (Jackson) ────────────────────────────
# DTO в launcher/json/** (де)сериализуются Jackson ПО ИМЕНАМ полей и геттеров.
# Аннотаций @JsonProperty в проекте нет (только @JsonIgnoreProperties), поэтому
# имена обязаны сохраниться: иначе обфускация переименует геттеры, и устройство
# молча получит пустую конфигурацию, а сервер — пустые поля телеметрии.
-keep class kz.qurity.mdm.launcher.json.** { *; }
# LocationTable.Location уходит телом запроса sendLocations (@Body, Jackson),
# сервер принимает поле `ts` через @JsonAlias — имена полей критичны.
-keep class kz.qurity.mdm.launcher.db.LocationTable$Location { *; }

# ─── 3. AIDL — публичный API для сторонних приложений ────────────────────────
# PluginApiService отдаёт IMdmApi.Stub наружу (android:exported="true").
# В сгенерированном коде DESCRIPTOR = "kz.qurity.mdm.IMdmApi" и asInterface():
# переименование сломает Binder-транзакции чужих процессов.
-keep interface kz.qurity.mdm.IMdmApi { *; }
-keep class kz.qurity.mdm.IMdmApi$* { *; }

# ─── 4. Paho MQTT ────────────────────────────────────────────────────────────
# MqttService объявлен в манифесте и создаётся системой по имени класса;
# MqttAndroidClient — точка входа Paho, используемая кодом лаунчера.
-keep class org.eclipse.paho.android.service.MqttService { *; }
-keep class org.eclipse.paho.android.service.MqttAndroidClient { *; }
#
# logging.** — НЕ «на всякий случай», а причина падения, найденного на пилоте
# (2026-11-18, устройство RF8N90KMN9J). Разбор:
#   * LoggerFactory.getLogger() создаёт логгер рефлексией:
#       Class.forName(jsr47LoggerClassName)  — javap: invokestatic Class.forName
#       getMethod("initialise", ...).invoke(...)
#     где имя класса берётся из JSR47Logger.class.getName();
#   * у Paho НЕТ consumer-правил (proguard.txt в AAR отсутствует — проверено),
#     поэтому R8 увидел в JSR47Logger и Logger только рефлексию, то есть
#     «недостижимо»: в mapping.txt у обоих классов НЕТ ни одного члена
#     (JSR47Logger -> s7.a, Logger -> s7.b), классы вычищены и переименованы;
#   * на устройстве это дало каскад:
#       ClassNotFoundException -> MissingResourceException
#       ("Error locating the logging class") -> ExceptionInInitializerError
#       в MqttAsyncClient.<clinit> -> падение MqttConnection, MQTT не поднимается.
# Рефлексию R8 не анализирует, «keepnames» здесь НЕДОСТАТОЧНО: классы должны
# сохраниться целиком (имя + члены), иначе newInstance()/invoke() не найдут
# ни класс, ни метод. Поэтому — keep всего пакета логирования.
-keep class org.eclipse.paho.client.mqttv3.logging.** { *; }
#
# SPI-провайдеры транспорта (Paho 1.2.5, апгрейд 2026-12-25, техдолг №34).
# Paho 1.2.5 загружает реализацию транспорта (TCP/SSL/WebSocket) через ServiceLoader:
#   META-INF/services/org.eclipse.paho.client.mqttv3.spi.NetworkModuleFactory
#     -> TCPNetworkModuleFactory, SSLNetworkModuleFactory,
#        websocket.WebSocketNetworkModuleFactory, WebSocketSecureNetworkModuleFactory
# Имена классов берутся из текстового файла-сервиса, то есть рефлексией — R8 их «не видит».
# Без keep провайдер вырезается/переименовывается и MQTT не поднимается (тот же класс
# дефектов, что LoggerFactory, найденный на пилоте RF8N90KMN9J 2026-11-18).
# Реализовано App/AGP: service-файл сохраняется, но реализации обязаны быть сохранены
# ПО ИМЕНИ (интерфейс + все реализации + сами модули). Разбор — adr-029-mqtt-tls.md.
-keep interface org.eclipse.paho.client.mqttv3.spi.** { *; }
-keep class * implements org.eclipse.paho.client.mqttv3.spi.NetworkModuleFactory { *; }
-keep class org.eclipse.paho.client.mqttv3.internal.TCPNetworkModuleFactory { *; }
-keep class org.eclipse.paho.client.mqttv3.internal.SSLNetworkModuleFactory { *; }
-keep class org.eclipse.paho.client.mqttv3.internal.NetworkModule { *; }
-keep class org.eclipse.paho.client.mqttv3.internal.SSLNetworkModule { *; }
-keep class org.eclipse.paho.client.mqttv3.internal.TCPNetworkModule { *; }

# ─── 5. Glide 4.16 ───────────────────────────────────────────────────────────
# Consumer-правила Glide покрывают поиск модулей (по интерфейсу GlideModule),
# конструктор AppGlideModule и сгенерированный GeneratedAppGlideModuleImpl
# (проверено javap: AppGlideModule extends LibraryGlideModule implements
# AppliesOptions). Поэтому здесь остаётся только то, что НЕ покрыто:
# okhttp3-integration (у этого AAR нет proguard.txt) — его фабрики
# инстанцируются Glide и не должны быть переименованы.
-keep class com.bumptech.glide.integration.okhttp3.** { *; }
-dontwarn com.bumptech.glide.**
-dontwarn okhttp3.**

# ─── 6. Jackson databind ─────────────────────────────────────────────────────
# jackson-databind НЕ поставляет consumer-правил (в отличие от OkHttp и
# Retrofit) — их объявляем здесь. Optional-модули и типы java.beans/org.joda
# отсутствуют на Android, но на них ссылается код библиотеки: без -dontwarn
# R8 валит сборку на «missing class» в удаляемых ветках.
# Актуальная версия — Jackson 2.17.2 (выровнено с backend; правила не зависят от версии).
# (Ранее потолок 2.14.x задавал Jetifier — он отключён 2026-12-05.)
-dontwarn com.fasterxml.jackson.databind.ext.**
-dontwarn com.fasterxml.jackson.databind.**
-dontwarn com.fasterxml.jackson.core.**

# ─── 7. Retrofit / OkHttp ────────────────────────────────────────────────────
# Библиотеки поставляют правила в jar (META-INF/proguard/*.pro), AGP подключает
# их автоматически — дублировать не нужно:
#   * retrofit2.pro — keep сервисных интерфейсов, @retrofit2.http.* и атрибуты
#                     (Signature, InnerClasses, EnclosingMethod,
#                     RuntimeVisibleAnnotations/ParameterAnnotations);
#   * okhttp3.pro   — -dontwarn для Conscrypt/BouncyCastle/OpenJSSE,
#                     keepnames PublicSuffixDatabase.
#
# ── НО: правила Retrofit 2.9.0 сами по себе НЕ спасли (найдено на пилоте 2026-11-18) ──
# Симптом на устройстве (RF8N90KMN9J), после включения R8:
#   Unable to create call adapter for interface x7.b   ← x7.b = retrofit2.Call
#       for method a.g                                  ← a.g = ServerService.getServerConfig
# Причина — у сервисного интерфейса ПОТЕРЯН атрибут `Signature`: Retrofit
# получает возвращаемый тип через method.getGenericReturnType() и вместо
# Call<ServerConfigResponse> видит «сырой» retrofit2.Call, для которого
# call adapter не предусмотрен (DefaultCallAdapterFactory принимает только
# ParameterizedType). Замер по dex (см. ниже): до R8 в каждом dex есть
# `retrofit2/Call<`, после R8 — ни одного `Call<...>` во всём dex, а в
# mapping.txt у методов появляется `com.android.tools.r8.residualsignature`
# с типом без generic: `(...)Lx7/b;`.
#
# Почему -keepattributes Signature в одиночку не работает: `proguard-android.txt`
# его УЖЕ содержит (строка «Signature» в списке у L24-31), и моё правило ниже
# тоже. Причина в другом — у нас AGP 8.1.2, где **R8 full mode включён по
# умолчанию** (android.enableR8.fullMode не задан ⇒ true, см.
# developer.android.com/topic/performance/app-optimization/enable-app-optimization:
# «8.0 Full mode by default»). Full mode вырезает generic-подписи у НЕ
# сохранённых классов возвращаемых типов.
#
# Фикс — это НЕ наша выдумка, а правила, которые Retrofit добавил в свои
# consumer-правила ПОСЛЕ 2.9.0 (в 2.9.0 их ещё нет). Дословно из
# retrofit2.pro (trunk, META-INF/proguard/retrofit2.pro):
#   # With R8 full mode generic signatures are stripped for classes that are
#   # not kept. Suspend functions are wrapped in continuations where the type
#   # argument is used.
#   -keep,allowoptimization,allowshrinking,allowobfuscation class kotlin.coroutines.Continuation
#   # R8 full mode strips generic signatures from return types if not kept.
#   -if interface * { @retrofit2.http.* public *** *(...); }
#   -keep,allowoptimization,allowshrinking,allowobfuscation class <3>
#   # With R8 full mode generic signatures are stripped for classes that are not kept.
#   -keep,allowoptimization,allowshrinking,allowobfuscation class retrofit2.Response
#
# Наш сервисный интерфейс дополнительно фиксируем ЯВНО и БЕЗ allowobfuscation:
# для R8 это означает «класс сохранён», и тогда `-keepattributes Signature`
# сохраняет generic-подписи методов (имя интерфейса нигде не читается по
# строке, поэтому цена — только имя в dex, а не поведение).
-keep interface kz.qurity.mdm.launcher.server.ServerService { *; }
# Явно (не только через consumer-правило retrofit): атрибут Signature обязан
# дойти до dex, иначе generic-типы Call<T> теряются.
-keepattributes Signature
# Правила R8 full mode из актуального retrofit2.pro (в 2.9.0 их нет).
-if interface * { @retrofit2.http.* public *** *(...); }
-keep,allowoptimization,allowshrinking,allowobfuscation class <3>
-keep,allowoptimization,allowshrinking,allowobfuscation class retrofit2.Response
-keep,allowoptimization,allowshrinking,allowobfuscation class kotlin.coroutines.Continuation

# ─── 8. JAXB (объявлен в build.gradle, в коде не используется) ───────────────
# jakarta.xml.bind-api / jaxb-runtime ссылаются на отсутствующие на Android
# классы (javax.xml.bind.*, java.beans.*). R8 их выбросит как недостижимые;
# -dontwarn гасит предупреждения разбора, а не «прячет» рабочий код.
-dontwarn jakarta.xml.bind.**
-dontwarn org.glassfish.jaxb.**
-dontwarn javax.xml.bind.**
-dontwarn java.beans.**
-dontwarn com.sun.xml.bind.**
-dontwarn org.apache.commons.io.**
