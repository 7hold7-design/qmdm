package com.qmdm.mapper;

import com.qmdm.dto.hmdm.CommandRequest;
import com.qmdm.model.Command;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг {@link Command} → {@link CommandRequest} (контур устройства {@code /rest/**}).
 *
 * <p>Два преобразования типов:
 * <ul>
 *   <li>{@code type} — enum {@code CommandType} → {@code String} (null-safe: при
 *       {@code type == null} отдаётся {@code null} вместо прежнего NPE);</li>
 *   <li>{@code expiresAt} — {@code LocalDateTime} → epoch seconds (UTC), либо {@code null}.</li>
 * </ul>
 * {@code status}, {@code result}, {@code sentAt}, {@code completedAt}, {@code createdAt}
 * в этом контракте не передаются — намеренно игнорируются.
 */
@Mapper(componentModel = "default", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface CommandRequestMapper {

    CommandRequestMapper INSTANCE = Mappers.getMapper(CommandRequestMapper.class);

    @Mapping(target = "type", expression = "java(command.getType() != null ? command.getType().toString() : null)")
    @Mapping(target = "expiresAt", expression = "java(com.qmdm.mapper.MapperSupport.toEpochSeconds(command.getExpiresAt()))")
    CommandRequest toRequest(Command command);
}
