package kz.qurity.mdm.launcher.util;

import org.junit.Test;

import java.util.List;

import kz.qurity.mdm.launcher.json.ApnSettings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Тесты разбора APN из QR-кода развёртывания ({@link QrApnPolicy}).
 *
 * <p><b>Что защищают.</b> APN из QR — путь поднять мобильные данные <b>до</b> первой
 * синхронизации (иначе на закрытой точке доступа устройство не дойдёт до сервера). Разбор обязан
 * быть <b>терпимым</b>: битый JSON или пустое значение не должны ломать провижининг. Записи без
 * имени точки и APN отбрасываются — без них {@code ApnSetting.Builder} не соберёт рабочую запись.
 * Отдельная проверка безопасности: <b>пароль и APN не попадают в текст для лога</b>
 * ({@code 04-security-mdm.md} §1.2).
 */
public class QrApnPolicyTest {

    @Test
    public void parsesArrayOfEntries() {
        List<ApnSettings> apns = QrApnPolicy.parse(
                "[{\"entryName\":\"Qrity\",\"apn\":\"internet.qrity.kz\",\"mcc\":\"401\",\"mnc\":\"01\"}]");

        assertEquals(1, apns.size());
        assertEquals("Qrity", apns.get(0).getEntryName());
        assertEquals("internet.qrity.kz", apns.get(0).getApn());
        assertEquals("401", apns.get(0).getMcc());
    }

    @Test
    public void parsesSingleObject() {
        List<ApnSettings> apns = QrApnPolicy.parse("{\"entryName\":\"Solo\",\"apn\":\"apn.solo\"}");

        assertEquals(1, apns.size());
        assertEquals("Solo", apns.get(0).getEntryName());
    }

    @Test
    public void brokenJsonYieldsEmptyInsteadOfCrash() {
        assertTrue(QrApnPolicy.parse("{not a json").isEmpty());
        assertTrue(QrApnPolicy.parse("").isEmpty());
        assertTrue(QrApnPolicy.parse(null).isEmpty());
    }

    @Test
    public void entriesWithoutNameOrApnAreDropped() {
        List<ApnSettings> apns = QrApnPolicy.parse(
                "[{\"entryName\":\"ok\",\"apn\":\"apn.ok\"},{\"entryName\":\"only name\"},{\"apn\":\"only.apn\"}]");

        assertEquals(1, apns.size());
        assertEquals("ok", apns.get(0).getEntryName());
    }

    @Test
    public void valuesAreTrimmed() {
        List<ApnSettings> apns = QrApnPolicy.parse("[{\"entryName\":\"  Qrity \",\"apn\":\" apn \"}]");

        assertEquals("Qrity", apns.get(0).getEntryName());
        assertEquals("apn", apns.get(0).getApn());
    }

    @Test
    public void describeNeverLeaksPasswordOrApnName() {
        List<ApnSettings> apns = QrApnPolicy.parse(
                "[{\"entryName\":\"Qrity\",\"apn\":\"secret.apn.kz\",\"user\":\"u\",\"password\":\"TopSecret1\"}]");

        String described = QrApnPolicy.describe(apns);

        assertEquals("Qrity", described);
        assertFalse(described.contains("TopSecret1"));
        assertFalse(described.contains("secret.apn.kz"));
    }
}
