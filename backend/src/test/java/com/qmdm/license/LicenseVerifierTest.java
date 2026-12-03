package com.qmdm.license;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты проверки лицензии: подпись Ed25519, устойчивость к подделке, привязка к установке.
 *
 * <p>Ключевая гарантия (решение владельца — «невозможность подделать»): продукт умеет
 * <b>только проверять</b> подпись. Изменение любого поля лицензии делает подпись недействительной.
 */
class LicenseVerifierTest {

    private LicenseVerifier verifier;
    private KeyPair keyPair;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("Ed25519");
        keyPair = gen.generateKeyPair();

        LicenseProperties props = new LicenseProperties();
        props.setPublicKey(Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded()));
        LicenseCrypto crypto = new LicenseCrypto(props);
        verifier = new LicenseVerifier(crypto);
    }

    private LicenseClaims baseClaims() {
        LicenseClaims c = new LicenseClaims();
        c.setLicenseId("LIC-1");
        c.setCustomer("ТОО Ромашка");
        c.setIssuedAt("2026-01-01");
        c.setValidFrom("2026-01-01");
        c.setValidUntil("2027-01-01");
        c.setMaxSubscribers(100);
        c.setFeatures(List.of("remote_control"));
        c.setInstanceFingerprint("inst-1");
        return c;
    }

    private LicenseEnvelope signed(LicenseClaims claims) throws Exception {
        String canonical = LicenseCanonicalizer.canonicalString(claims);
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(keyPair.getPrivate());
        signer.update(canonical.getBytes(StandardCharsets.UTF_8));
        LicenseEnvelope env = new LicenseEnvelope();
        env.setClaims(claims);
        env.setSig(Base64.getEncoder().encodeToString(signer.sign()));
        return env;
    }

    @Test
    @DisplayName("Корректно подписанная лицензия принимается (и привязка совпала)")
    void validLicenseAccepted() throws Exception {
        LicenseVerification result = verifier.verify(signed(baseClaims()), "inst-1");
        assertEquals(LicenseOutcome.OK, result.outcome());
        assertTrue(result.isCryptographicallyValid());
        assertEquals(java.time.LocalDate.of(2027, 1, 1), result.validUntil());
    }

    @Test
    @DisplayName("Подделка поля ломает подпись (невозможность подделки)")
    void tamperedClaimsRejected() throws Exception {
        LicenseEnvelope env = signed(baseClaims());
        // Злоумышленник «дописывает» устройств, не имея приватного ключа.
        env.getClaims().setMaxSubscribers(100_000);
        LicenseVerification result = verifier.verify(env, "inst-1");
        assertEquals(LicenseOutcome.INVALID_SIGNATURE, result.outcome());
    }

    @Test
    @DisplayName("Подпись чужим ключом отклоняется")
    void foreignKeyRejected() throws Exception {
        KeyPair other = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        LicenseClaims claims = baseClaims();
        String canonical = LicenseCanonicalizer.canonicalString(claims);
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(other.getPrivate());
        signer.update(canonical.getBytes(StandardCharsets.UTF_8));
        LicenseEnvelope env = new LicenseEnvelope();
        env.setClaims(claims);
        env.setSig(Base64.getEncoder().encodeToString(signer.sign()));

        assertEquals(LicenseOutcome.INVALID_SIGNATURE, verifier.verify(env, "inst-1").outcome());
    }

    @Test
    @DisplayName("Лицензия для другого инстанса отклоняется (привязка)")
    void fingerprintMismatchRejected() throws Exception {
        LicenseVerification result = verifier.verify(signed(baseClaims()), "another-instance");
        assertEquals(LicenseOutcome.FINGERPRINT_MISMATCH, result.outcome());
    }

    @Test
    @DisplayName("Отсутствующая подпись/пустой конверт отклоняются")
    void missingSignatureRejected() throws Exception {
        LicenseEnvelope noSig = signed(baseClaims());
        noSig.setSig(null);
        assertEquals(LicenseOutcome.INVALID_SIGNATURE, verifier.verify(noSig, "inst-1").outcome());
        assertEquals(LicenseOutcome.MALFORMED, verifier.verify(null, "inst-1").outcome());
    }

    @Test
    @DisplayName("Некорректный лимит/даты отклоняются как повреждённая лицензия")
    void malformedFieldsRejected() throws Exception {
        LicenseClaims badLimit = baseClaims();
        badLimit.setMaxSubscribers(0);
        assertEquals(LicenseOutcome.MALFORMED, verifier.verify(signed(badLimit), "inst-1").outcome());

        LicenseClaims badDates = baseClaims();
        badDates.setValidUntil("не-дата");
        assertEquals(LicenseOutcome.MALFORMED, verifier.verify(signed(badDates), "inst-1").outcome());
    }

    @Test
    @DisplayName("Неизвестная версия формата отклоняется")
    void unsupportedFormatRejected() throws Exception {
        LicenseEnvelope env = signed(baseClaims());
        env.setV(99);
        assertEquals(LicenseOutcome.UNSUPPORTED_FORMAT, verifier.verify(env, "inst-1").outcome());
    }

    @Test
    @DisplayName("Без настроенного публичного ключа лицензия не проходит")
    void noPublicKeyRejected() throws Exception {
        LicenseVerifier noKey = new LicenseVerifier(new LicenseCrypto(new LicenseProperties()));
        LicenseVerification result = noKey.verify(signed(baseClaims()), "inst-1");
        assertFalse(result.isCryptographicallyValid());
    }
}
