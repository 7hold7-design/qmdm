package com.qmdm.service.message;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты отбора получателей рассылки сообщений (чистая логика, без Spring и БД).
 *
 * <p>Правила проверяются здесь, а не «на глаз» на парке: рассылка необратима по факту —
 * сообщение уже показано людям.
 */
class MessageTargetPolicyTest {

    private static MessageTargetPolicy.Candidate device(String id, String status) {
        return new MessageTargetPolicy.Candidate(id, status);
    }

    @Test
    void selectsActiveAndPendingDevices() {
        List<MessageTargetPolicy.Candidate> candidates = List.of(
                device("d1", "ACTIVE"),
                device("d2", "PENDING"));

        MessageTargetPolicy.Selection selection = MessageTargetPolicy.select(candidates, false);

        assertEquals(List.of("d1", "d2"), selection.deviceIds());
        assertFalse(selection.truncated());
    }

    @Test
    void skipsSuspendedAndRetiredByDefault() {
        List<MessageTargetPolicy.Candidate> candidates = List.of(
                device("d1", "ACTIVE"),
                device("d2", "SUSPENDED"),
                device("d3", "RETIRED"));

        MessageTargetPolicy.Selection selection = MessageTargetPolicy.select(candidates, false);

        assertEquals(List.of("d1"), selection.deviceIds());
    }

    @Test
    void includeInactiveKeepsSuspendedAndRetired() {
        List<MessageTargetPolicy.Candidate> candidates = List.of(
                device("d1", "ACTIVE"),
                device("d2", "SUSPENDED"),
                device("d3", "RETIRED"));

        MessageTargetPolicy.Selection selection = MessageTargetPolicy.select(candidates, true);

        assertEquals(List.of("d1", "d2", "d3"), selection.deviceIds());
    }

    @Test
    void dropsBlankIdsAndDuplicatesKeepingOrder() {
        List<MessageTargetPolicy.Candidate> candidates = List.of(
                device("d2", "ACTIVE"),
                device("  ", "ACTIVE"),
                device("d1", "ACTIVE"),
                device("d2", "ACTIVE"),
                device(null, "ACTIVE"));

        MessageTargetPolicy.Selection selection = MessageTargetPolicy.select(candidates, false);

        assertEquals(List.of("d2", "d1"), selection.deviceIds());
    }

    @Test
    void deviceWithoutStatusIsNotTreatedAsInactive() {
        // Старые записи могут не иметь статуса: «нет данных» ≠ «выведено».
        MessageTargetPolicy.Selection selection =
                MessageTargetPolicy.select(List.of(device("d1", null)), false);

        assertEquals(List.of("d1"), selection.deviceIds());
    }

    @Test
    void nullCandidateListGivesEmptySelection() {
        MessageTargetPolicy.Selection selection = MessageTargetPolicy.select(null, false);

        assertTrue(selection.deviceIds().isEmpty());
        assertFalse(selection.truncated());
    }

    @Test
    void truncatesAtLimitAndReportsIt() {
        List<MessageTargetPolicy.Candidate> candidates = new ArrayList<>();
        for (int i = 0; i < MessageTargetPolicy.MAX_RECIPIENTS + 5; i++) {
            candidates.add(device("d" + i, "ACTIVE"));
        }

        MessageTargetPolicy.Selection selection = MessageTargetPolicy.select(candidates, false);

        assertEquals(MessageTargetPolicy.MAX_RECIPIENTS, selection.deviceIds().size());
        assertTrue(selection.truncated());
    }

    @Test
    void exactlyLimitRecipientsIsNotTruncated() {
        List<MessageTargetPolicy.Candidate> candidates = new ArrayList<>();
        for (int i = 0; i < MessageTargetPolicy.MAX_RECIPIENTS; i++) {
            candidates.add(device("d" + i, "ACTIVE"));
        }

        MessageTargetPolicy.Selection selection = MessageTargetPolicy.select(candidates, false);

        assertEquals(MessageTargetPolicy.MAX_RECIPIENTS, selection.deviceIds().size());
        assertFalse(selection.truncated());
    }

    @Test
    void ttlIsClampedToAllowedRange() {
        assertEquals(MessageTargetPolicy.DEFAULT_TTL_MINUTES, MessageTargetPolicy.normalizeTtl(null));
        assertEquals(MessageTargetPolicy.DEFAULT_TTL_MINUTES, MessageTargetPolicy.normalizeTtl(1440));
        assertEquals(MessageTargetPolicy.MIN_TTL_MINUTES, MessageTargetPolicy.normalizeTtl(0));
        assertEquals(MessageTargetPolicy.MAX_TTL_MINUTES, MessageTargetPolicy.normalizeTtl(999_999));
    }

    @Test
    void unknownSeverityBecomesInfo() {
        assertEquals("INFO", MessageTargetPolicy.normalizeSeverity(null));
        assertEquals("INFO", MessageTargetPolicy.normalizeSeverity("bogus"));
        assertEquals("WARNING", MessageTargetPolicy.normalizeSeverity(" warning "));
        assertEquals("CRITICAL", MessageTargetPolicy.normalizeSeverity("CRITICAL"));
    }

    @Test
    void textIsTrimmedAndTruncated() {
        assertEquals("привет", MessageTargetPolicy.truncate("  привет  ", 100));
        assertEquals("прив", MessageTargetPolicy.truncate("привет", 4));
        assertNull(MessageTargetPolicy.truncate(null, 10));
    }
}
