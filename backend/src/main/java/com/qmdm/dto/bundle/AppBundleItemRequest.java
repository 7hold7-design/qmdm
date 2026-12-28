package com.qmdm.dto.bundle;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Элемент пакета в запросе на создание/изменение.
 *
 * <p>Значения считаются недоверенными: {@code applicationId} обязан существовать в каталоге
 * (проверяет сервис), {@code versionId} — принадлежать этому приложению. Строки обрезаются.
 */
@Data
public class AppBundleItemRequest {

    @NotBlank(message = "Не указано приложение")
    @Size(max = 255, message = "Идентификатор приложения: не более 255 символов")
    private String applicationId;

    /** Версия: {@code null} — «авто». */
    private Long versionId;

    private Boolean remove;
    private Boolean showIcon;
    private Integer sortOrder;
    private Integer keycode;
    private Boolean bottom;
    private Boolean longtap;
    private Boolean hidden;

    @Size(max = 255, message = "Название ярлыка: не более 255 символов")
    private String iconText;

    @Size(max = 1024, message = "URL иконки: не более 1024 символов")
    private String iconUrl;
}
