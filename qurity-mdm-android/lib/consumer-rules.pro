# ─────────────────────────────────────────────────────────────────────────────
# Consumer ProGuard/R8-правила модуля :lib (Qurity MDM API для сторонних приложений).
#
# Назначение: этот файл НЕ минифицирует сам :lib (его release идёт без
# minifyEnabled). Он упаковывается ВНУТРЬ AAR (`consumerProguardFiles`) и
# применяется в сборке приложения-ПОТРЕБИТЕЛЯ, когда тот включает R8.
# Без этих правил минификация у потребителя сломает совместимость с уже
# развёрнутым на парке launcher. См. .clinerules/01-android-client.md §1.4.1 п.6.
#
# Почему это обязательно, а не «на всякий случай»:
#   * `IMdmApi` — AIDL-контракт Binder. В сгенерированном Stub/Proxy лежит
#     строковая константа DESCRIPTOR = "kz.qurity.mdm.IMdmApi", а
#     asInterface() выбирает реализацию по этому имени. Launcher уже
#     установлен на устройствах и написан независимо, поэтому переименование
#     интерфейса (или его методов) в приложении-потребителе разорвёт
#     Binder-протокол: `queryConfig()` вернёт null/failed, настройки MDM
#     перестанут приходить в приложение.
#   * `QurityMDM`/`MDMService`/`MDMPushHandler` — публичный API библиотеки,
#     который вызывает чужой код в другом процессе/APK: он должен остаться
#     вызываемым по своим именам.
#   * `MDMPushMessage`/`MDMError`/`MDMException` — DTO-подобные типы: их поля
#     читаются кодом потребителя напрямую (`mdmError`, `comment`, `code`),
#     поэтому имена полей значимы.
# ─────────────────────────────────────────────────────────────────────────────

# 1. AIDL-контракт (Binder — протокол с уже развёрнутым launcher).
-keep interface kz.qurity.mdm.IMdmApi { *; }
-keep class kz.qurity.mdm.IMdmApi$* { *; }

# 2. Публичный API библиотеки: вызывается чужим приложением по именам.
-keep public class kz.qurity.mdm.QurityMDM { *; }
-keep public class kz.qurity.mdm.QurityMDM$* { *; }
-keep public class kz.qurity.mdm.MDMService { *; }
-keep public class kz.qurity.mdm.MDMService$* { *; }
-keep public abstract class kz.qurity.mdm.MDMPushHandler { *; }

# 3. Типы данных контракта: поля читает код потребителя.
-keep class kz.qurity.mdm.MDMPushMessage { *; }
-keep class kz.qurity.mdm.MDMError { *; }
-keep class kz.qurity.mdm.MDMException { *; }

# 4. Строковые константы протокола (action'ы broadcast'ов и ключи Bundle).
#    Они передаются между процессами как строки; менять их нельзя, а R8 может
#    инлайнить значения — keep делает намерение явным и защищает от чистки
#    «недостижимых» констант.
-keep class kz.qurity.mdm.Const { *; }
