package kz.qurity.mdm.launcher.helper;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Тесты хеширования пароля киоск-режима ({@link CryptoHelper}).
 *
 * <p>Пароль конфигурации — общий контракт клиента и сервера: панель пишет SHA-256 (64 hex),
 * а в уже сохранённых конфигурациях лежит MD5 (32 hex). Проверка обязана принимать оба
 * формата, иначе после обновления сервера вход в админ-панель на устройстве сломается.
 */
public class CryptoHelperTest {

    @Test
    public void sha256IsUppercase64Hex() {
        String hash = CryptoHelper.getSha256String("admin");
        assertEquals(64, hash.length());
        assertEquals(hash.toUpperCase(), hash);
    }

    @Test
    public void md5IsUppercase32Hex() {
        String hash = CryptoHelper.getMD5String("admin");
        assertEquals(32, hash.length());
        assertEquals(hash.toUpperCase(), hash);
    }

    @Test
    public void passwordMatchesBothFormats() {
        assertTrue("новый формат — SHA-256",
                CryptoHelper.matchesPasswordHash("s3cret", CryptoHelper.getSha256String("s3cret")));
        assertTrue("старые конфигурации — MD5",
                CryptoHelper.matchesPasswordHash("s3cret", CryptoHelper.getMD5String("s3cret")));
    }

    @Test
    public void wrongPasswordAndNullHashRejected() {
        assertFalse(CryptoHelper.matchesPasswordHash("wrong", CryptoHelper.getSha256String("s3cret")));
        assertFalse(CryptoHelper.matchesPasswordHash("wrong", CryptoHelper.getMD5String("s3cret")));
        assertFalse(CryptoHelper.matchesPasswordHash("s3cret", null));
    }
}
