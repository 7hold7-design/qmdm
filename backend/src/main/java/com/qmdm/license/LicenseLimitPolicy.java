package com.qmdm.license;

/**
 * Чистая логика лимита абонентов («абонент» = управляемое устройство).
 *
 * <p>Счёт ведётся по устройствам в состояниях {@code PENDING} и {@code ACTIVE}
 * (число даёт {@link LicenseService#countSubscribers()}). Устройства {@code RETIRED} и
 * {@code SUSPENDED} в лимит не входят: выведенное из эксплуатации или приостановленное
 * устройство не должно занимать оплаченный слот.
 *
 * <p>Вынесено в чистые функции, чтобы границы проверялись тестами без БД.
 */
public final class LicenseLimitPolicy {

    private LicenseLimitPolicy() {
    }

    /**
     * Можно ли добавить нового абонента (создать/импортировать устройство).
     *
     * @param used  текущее число абонентов
     * @param limit лимит из лицензии ({@code null} = без ограничения)
     */
    public static boolean canAddSubscriber(long used, Integer limit) {
        return limit == null || limit <= 0 || used < limit;
    }

    /** Превышен ли лимит (для отображения в панели). */
    public static boolean isOverLimit(long used, Integer limit) {
        return limit != null && limit > 0 && used > limit;
    }
}
