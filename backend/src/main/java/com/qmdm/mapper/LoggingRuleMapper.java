package com.qmdm.mapper;

import com.qmdm.dto.LoggingRuleResponse;
import com.qmdm.model.LoggingRule;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link LoggingRule} → {@link LoggingRuleResponse}.
 *
 * <p>Все поля совпадают по имени ({@code id}, {@code name}, {@code active},
 * {@code logLevel}, {@code filter}, {@code packageId}).
 */
@Mapper(componentModel = "default", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface LoggingRuleMapper {

    LoggingRuleMapper INSTANCE = Mappers.getMapper(LoggingRuleMapper.class);

    LoggingRuleResponse toResponse(LoggingRule rule);
}
