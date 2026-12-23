# Правила R8 для микропомощника «Wi-Fi off».
#
# Минимизация включена, но широких -keep НЕ нужно: R8 сохраняет компоненты манифеста
# (WifiOffService) автоматически, а лишние правила лишь запрещали бы оптимизацию
# (.clinerules/01-android-client.md §1.4.1 п.8). Зависимостей у модуля нет.
#
# SourceFile/LineNumberTable обязательны: стектрейсы с устройства разбираются по этим
# атрибутам, «сходить на устройство» нельзя (§1.4.1 п.2).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
