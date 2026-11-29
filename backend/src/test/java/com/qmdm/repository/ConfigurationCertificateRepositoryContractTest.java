package com.qmdm.repository;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Контракт репозитория привязок CA-сертификатов: удаления обязаны быть bulk-запросами.
 *
 * <p><b>Дефект прод-контура (2026-11-29).</b> Derived-{@code deleteBy...} в Spring Data
 * выполняет SQL-DELETE только при flush, а Hibernate ставит INSERT раньше DELETE. У таблицы
 * есть уникальный ключ {@code ux_configuration_certificates (configuration_id, certificate_id)},
 * поэтому сохранение конфигурации с теми же сертификатами падало с
 * {@code duplicate key … constraint [ux_configuration_certificates]}.
 *
 * <p><b>Почему тест на аннотациях.</b> Юнит-тесты сервиса работают на моках и в БД не ходят —
 * порядок INSERT/DELETE они не видят. Этот тест — «замок» на принятое решение: вернуть
 * derived-метод снова нельзя, иначе удаление опять станет отложенным.
 */
class ConfigurationCertificateRepositoryContractTest {

    private static Method method(String name, Class<?>... types) throws NoSuchMethodException {
        return ConfigurationCertificateRepository.class.getMethod(name, types);
    }

    private static void assertBulkDelete(String name, Class<?>... types) throws NoSuchMethodException {
        Method m = method(name, types);
        assertTrue(m.isAnnotationPresent(Modifying.class),
                name + ": нужен @Modifying — иначе Spring Data сделает derived-delete "
                        + "(отложенный до flush) и INSERT обгонит DELETE на уникальном ключе");
        Query query = m.getAnnotation(Query.class);
        assertNotNull(query, name + ": нужен явный @Query с JPQL delete");
        assertTrue(query.value().toLowerCase().startsWith("delete"),
                name + ": запрос должен быть delete, а не выборкой");
    }

    @Test
    @DisplayName("deleteByConfigurationId — bulk-удаление (иначе INSERT обгонит DELETE)")
    void deletesByConfigurationAreBulk() throws Exception {
        assertBulkDelete("deleteByConfigurationId", String.class);
    }

    @Test
    @DisplayName("deleteByCertificateId — тоже bulk-удаление")
    void deletesByCertificateAreBulk() throws Exception {
        assertBulkDelete("deleteByCertificateId", Long.class);
    }

    @Test
    @DisplayName("Чтение и подсчёты остаются обычными методами")
    void readsStayDerived() throws Exception {
        assertEquals(0, method("findByConfigurationId", String.class).getAnnotations().length);
        assertEquals(0, method("countByConfigurationId", String.class).getAnnotations().length);
    }
}
