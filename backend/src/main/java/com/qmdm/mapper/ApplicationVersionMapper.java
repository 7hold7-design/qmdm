package com.qmdm.mapper;

import com.qmdm.dto.ApplicationVersionResponse;
import com.qmdm.model.ApplicationVersion;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link ApplicationVersion} → {@link ApplicationVersionResponse}.
 *
 * <p>{@code applicationId} берётся из вложенной связи {@code application.id}. Доступ к
 * ленивой связи {@code @ManyToOne(LAZY)} должен происходить внутри транзакции сервиса
 * (в проекте {@code open-in-view: false}); это сохраняет поведение прежнего ручного кода.
 */
@Mapper(componentModel = "default")
public interface ApplicationVersionMapper {

    ApplicationVersionMapper INSTANCE = Mappers.getMapper(ApplicationVersionMapper.class);

    @Mapping(target = "applicationId", source = "application.id")
    ApplicationVersionResponse toResponse(ApplicationVersion version);
}
