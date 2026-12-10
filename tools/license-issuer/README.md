# Инструмент выпуска лицензий QMDM (сторона вендора)

Офлайн-инструмент подписывает лицензии **приватным ключом вендора**. Продукт умеет лицензии
**только проверять** (публичным ключом), поэтому подделать/выпустить лицензию без приватного
ключа невозможно (см. `.clinerules/04-security-mdm.md` §5).

> ⚠️ Этот каталог **не входит** в боевой образ backend. Приватный ключ и инструмент держите
> в защищённом окружении вендора, в репозиторий их не коммитьте (`*.pem`, `*.key` — в `.gitignore`).

## 1. Генерация ключевой пары (один раз)

```powershell
# Приватный ключ (PKCS#8, Ed25519) — ХРАНИТЬ ОФЛАЙН, НИКОГДА не коммитить:
openssl genpkey -algorithm ed25519 -out private.pem

# Публичный ключ (X.509 SubjectPublicKeyInfo, PEM):
openssl pkey -in private.pem -pubout -out public.pem
```

Публичный ключ (`public.pem`) передаётся в продукт (переменная `QMDM_LICENSE_PUBLIC_KEY`,
значение — содержимое файла целиком, включая строки `-----BEGIN/END-----`).

## 2. Выпуск лицензии

Требуется **Java 21** (single-file запуск). `instanceId` возьмите в панели QMDM
(раздел «Настройки → Лицензия»).

```powershell
java tools\license-issuer\LicenseIssuer.java `
  --key private.pem `
  --license-id LIC-2026-0001 `
  --customer "ТОО Ромашка" `
  --valid-from 2026-01-01 `
  --valid-until 2027-01-01 `
  --max-subscribers 100 `
  --fingerprint "<instanceId из панели>" `
  --features remote_control,geofence `
  --out license.json
```

`license.json` — подписанный файл лицензии. `features` — задел под тарифы (в v1 не гейтится).

## 3. Развёртывание лицензии у клиента

**Способ 1 (рекомендуемый, 2026-12-07): загрузка через панель.**

- Выпустить `license.json` (раздел 2).
- В панели QMDM: «Настройки → Лицензия → **Загрузить лицензию**» → выбрать файл.
  Содержимое проверяется (подпись/отпечаток) **до** сохранения и хранится в `app_settings`;
  путь на сборке задавать **не нужно**. Кнопка «Удалить из панели» возвращает к источнику из окружения.

**Способ 2 (опциональный): файл + переменные окружения.**

- Файл `license.json` положить на volume (напр. `/app/license/license.json`).
- Задать переменные окружения backend:
  - `QMDM_LICENSE_FILE=/app/license/license.json` (необязателен, если лицензия загружена в панели)
  - `QMDM_LICENSE_PUBLIC_KEY=<содержимое public.pem>`
  - (опц.) `QMDM_LICENSE_INSTANCE_FILE=/app/license/instance.id`
  - `QMDM_LICENSE_ENFORCEMENT=hard` (по умолчанию)
  - (опц.) `QMDM_LICENSE_MAX_UPLOAD_BYTES=262144` — лимит размера загрузки через панель.
- В панели: «Настройки → Лицензия» → «Перечитать файл».

> **Приоритет источников:** загрузка через панель (БД `license.content`) → `QMDM_LICENSE` (inline) → `QMDM_LICENSE_FILE` (файл).

## 4. Локальная разработка без лицензии

Режим `hard` при отсутствии лицензии блокирует управление. Для разработки задайте
`QMDM_LICENSE_ENFORCEMENT=soft` (или выпустите dev-лицензию своим ключом и укажите его
публичную часть локально).

## 5. Формат лицензии

```json
{
  "v": 1,
  "claims": {
    "licenseId": "...", "customer": "...", "issuedAt": "2026-01-01",
    "validFrom": "2026-01-01", "validUntil": "2027-01-01",
    "maxSubscribers": 100, "features": ["geofence","remote_control"],
    "instanceFingerprint": "..."
  },
  "sig": "<base64 Ed25519(canonicalString(claims))>"
}
```

Каноническая строка подписи (обязана совпадать с `com.qmdm.license.LicenseCanonicalizer`):

```
QMDM-LIC-v1
<licenseId>
<customer>
<issuedAt>
<validFrom>
<validUntil>
<maxSubscribers>
<features, отсортированные, через запятую>
<instanceFingerprint>
```
