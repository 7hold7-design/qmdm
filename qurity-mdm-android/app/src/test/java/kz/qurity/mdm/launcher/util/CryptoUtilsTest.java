package kz.qurity.mdm.launcher.util;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Тесты контрольных сумм файлов ({@link CryptoUtils}).
 *
 * <p>Проверяется главное свойство перехода MD5 → SHA-256: <b>новые</b> суммы считаются
 * SHA-256 (64 hex), но <b>старые</b> значения из уже сохранённых конфигураций (MD5, 32 hex)
 * по-прежнему принимаются. Если это сломать, парк либо начнёт бесконечно перекачивать файлы,
 * либо (что хуже) станет принимать несовпадающий файл — то есть ослабнет проверка целостности.
 */
public class CryptoUtilsTest {

    private static ByteArrayInputStream abc() {
        return new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void checksumIsSha256() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                CryptoUtils.calculateChecksum(abc()));
    }

    @Test
    public void md5KeptForLegacyValues() {
        assertEquals("900150983cd24fb0d6963f7d28e17f72", CryptoUtils.calculateMd5(abc()));
    }

    @Test
    public void matchesNewSha256AndLegacyMd5() {
        assertTrue(CryptoUtils.matchesChecksum(abc(),
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"));
        assertTrue("старые конфигурации хранят MD5 (32 hex) — их надо принимать",
                CryptoUtils.matchesChecksum(abc(), "900150983cd24fb0d6963f7d28e17f72"));
        assertTrue("регистр значения не важен",
                CryptoUtils.matchesChecksum(abc(),
                        "BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD"));
    }

    @Test
    public void rejectsWrongAndEmptyChecksum() {
        assertFalse(CryptoUtils.matchesChecksum(abc(), "00000000000000000000000000000000"));
        assertFalse(CryptoUtils.matchesChecksum(abc(),
                "0000000000000000000000000000000000000000000000000000000000000000"));
        assertFalse("без эталона файл не принимается «на веру»",
                CryptoUtils.matchesChecksum(abc(), null));
        assertFalse(CryptoUtils.matchesChecksum(abc(), ""));
        assertFalse(CryptoUtils.matchesChecksum(abc(), "   "));
    }
}
