package com.qmdm.dto.auth;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * Ответ на перевыпуск кодов восстановления: <b>одноразовый</b> показ новых кодов
 * (старые становятся недействительными).
 */
@Data
@Builder
public class TotpRecoveryReissueResponse {

    /** {@value com.qmdm.util.TotpPolicy#RECOVERY_CODES} новых кодов в формате {@code XXXX-XXXX}. */
    private List<String> recoveryCodes;
}
