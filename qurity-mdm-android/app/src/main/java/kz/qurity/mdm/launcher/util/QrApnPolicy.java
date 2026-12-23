package kz.qurity.mdm.launcher.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

import kz.qurity.mdm.launcher.json.ApnSettings;

/**
 * Разбор APN, пришедшего в QR-коде развёртывания ({@code kz.qurity.mdm.APN}).
 *
 * <p><b>Зачем.</b> На закрытой точке доступа мобильные данные нужны, чтобы устройство дошло до
 * сервера, а APN из конфигурации приезжает только по связи (замкнутый круг —
 * {@code memory-bank/plan-qr-apn.md} §1). Поэтому APN передаётся в extras провижининга и
 * применяется клиентом до первой синхронизации.
 *
 * <p><b>Разбор терпимый.</b> Значение приходит из QR: пустая строка, битый JSON или записи без
 * имени/APN — это «APN нет», а не сбой провижининга: устройство обязано развернуться даже с
 * испорченным extra-полем (правило «деградация, а не падение»).
 *
 * <p><b>Секреты.</b> Пароль APN разбирается и передаётся системе, но в лог не попадает: для логов
 * есть {@link #describe(List)} — только имена точек ({@code 04-security-mdm.md} §1.2).
 */
public final class QrApnPolicy {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private QrApnPolicy() {
    }

    /**
     * Разбирает JSON провижининга: массив точек либо один объект.
     *
     * @return пригодные записи (может быть пустым — тогда APN не применяется)
     */
    public static List<ApnSettings> parse(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new ArrayList<>();
        }
        List<ApnSettings> parsed = new ArrayList<>();
        try {
            JsonNode root = MAPPER.readTree(json);
            if (root == null) {
                return parsed;
            }
            if (root.isArray()) {
                for (JsonNode node : root) {
                    parsed.add(MAPPER.treeToValue(node, ApnSettings.class));
                }
            } else if (root.isObject()) {
                parsed.add(MAPPER.treeToValue(root, ApnSettings.class));
            }
        } catch (Exception e) {
            // Терпимо: не разобрали — значит APN из QR не применяем (в лог пишет вызывающий).
            return new ArrayList<>();
        }
        return applicable(parsed);
    }

    /**
     * Оставляет только пригодные записи: нужны <b>и</b> имя точки, <b>и</b> APN — без них
     * {@code ApnSetting.Builder} не соберёт рабочую запись. Строки нормализуются (trim).
     */
    public static List<ApnSettings> applicable(List<ApnSettings> apns) {
        List<ApnSettings> result = new ArrayList<>();
        if (apns == null) {
            return result;
        }
        for (ApnSettings apn : apns) {
            if (apn == null) {
                continue;
            }
            String entryName = trimToNull(apn.getEntryName());
            String apnName = trimToNull(apn.getApn());
            if (entryName == null || apnName == null) {
                continue;
            }
            apn.setEntryName(entryName);
            apn.setApn(apnName);
            result.add(apn);
        }
        return result;
    }

    /** Имена точек для лога: значений записи (и тем более пароля) здесь нет. */
    public static String describe(List<ApnSettings> apns) {
        StringBuilder sb = new StringBuilder();
        if (apns == null) {
            return "";
        }
        for (ApnSettings apn : apns) {
            if (apn == null) {
                continue;
            }
            String name = trimToNull(apn.getEntryName());
            if (name == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(name);
        }
        return sb.toString();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
