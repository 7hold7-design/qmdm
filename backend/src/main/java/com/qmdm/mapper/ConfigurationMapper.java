package com.qmdm.mapper;

import com.qmdm.dto.ConfigurationResponse;
import com.qmdm.model.Configuration;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link Configuration} → {@link ConfigurationResponse} (плоские поля).
 *
 * <p>Два расхождения имён (унаследованы от HMDM-схемы БД):
 * <ul>
 *   <li>{@code usedefaultdesign} (сущность) → {@code useDefaultDesign} (DTO);</li>
 *   <li>{@code blockstatusbar} (сущность) → {@code lockStatusBar} (DTO).</li>
 * </ul>
 *
 * <p>Коллекции ({@code applications}, {@code applicationSettings}, {@code files},
 * {@code actions}, {@code loggingRules}) заполняются сервисом из отдельных репозиториев
 * (в сущности это ленивые/вычислимые связи) — здесь они намеренно игнорируются.
 *
 * <p>{@code unmappedTargetPolicy = ERROR}: любое новое поле DTO без пары в сущности
 * <b>сломает сборку</b>, а не «молча останется null» (защита от тихой регрессии API).
 */
@Mapper(componentModel = "default", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ConfigurationMapper {

    ConfigurationMapper INSTANCE = Mappers.getMapper(ConfigurationMapper.class);

    @Mapping(target = "useDefaultDesign", source = "usedefaultdesign")
    @Mapping(target = "lockStatusBar", source = "blockstatusbar")
    @Mapping(target = "applications", ignore = true)
    @Mapping(target = "applicationSettings", ignore = true)
    @Mapping(target = "files", ignore = true)
    @Mapping(target = "actions", ignore = true)
    @Mapping(target = "loggingRules", ignore = true)
    // certificates заполняется сервисом из репозитория привязок (см. ConfigurationService.toResponse).
    @Mapping(target = "certificates", ignore = true)
    // apnSettings заполняется сервисом из ConfigurationApnRepository (дочерняя таблица).
    @Mapping(target = "apnSettings", ignore = true)
    ConfigurationResponse toResponse(Configuration config);
}
