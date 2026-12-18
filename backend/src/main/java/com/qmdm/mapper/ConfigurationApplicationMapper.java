package com.qmdm.mapper;

import com.qmdm.dto.ApplicationInfo;
import com.qmdm.model.Application;
import com.qmdm.model.ConfigurationApplication;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * Маппинг связи {@link ConfigurationApplication} → {@link ApplicationInfo} (карточка
 * приложения в конфигурации панели).
 *
 * <p>Поля берутся с трёх уровней:
 * <ul>
 *   <li>{@code application.*} — {@code id}, {@code name}, {@code pkg};</li>
 *   <li>сама связь — {@code remove}, {@code showIcon}, {@code hidden}, {@code sortOrder},
 *       {@code keycode}, {@code bottom}, {@code longtap} (нормализуются из {@code null}
 *       в дефолты, как в прежнем ручном коде);</li>
 *   <li>вложенная связь {@code applicationVersion.id} — {@code applicationVersionId}
 *       (доступ к LAZY-связи должен идти внутри транзакции сервиса).</li>
 * </ul>
 *
 * <p>{@code action} вычисляется: {@code remove == true → "remove"}, иначе {@code "install"}.
 *
 * <p>Поля {@code runAfterInstall}, {@code runAtBoot} — <b>эффективные</b> значения для панели:
 * значение связи (per-config) приоритетнее каталога приложений; {@code null} в связи означает
 * «не задано» и превращается в значение каталога — ровно то же уедет на устройство
 * ({@code memory-bank/adr-020-app-shortcut-per-config.md}). {@code iconText}/{@code iconUrl}
 * берутся из связи без подстановки: {@code null} — системное название/иконка.
 *
 * <p>Поля {@code packageName}, {@code version}, {@code versionCode}, {@code systemApp}
 * в этом контракте панели не заполнялись и намеренно игнорируются.
 */
@Mapper(componentModel = "default", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ConfigurationApplicationMapper {

    ConfigurationApplicationMapper INSTANCE =
            Mappers.getMapper(ConfigurationApplicationMapper.class);

    @Mapping(target = "id", source = "application.id")
    @Mapping(target = "name", source = "application.name")
    @Mapping(target = "pkg", source = "application.pkg")
    @Mapping(target = "remove", expression = "java(ca.getRemove() != null ? ca.getRemove() : false)")
    @Mapping(target = "showIcon", expression = "java(ca.getShowIcon() != null ? ca.getShowIcon() : true)")
    @Mapping(target = "hidden", expression = "java(ca.getHidden() != null ? ca.getHidden() : false)")
    @Mapping(target = "sortOrder", expression = "java(ca.getSortOrder() != null ? ca.getSortOrder() : 0)")
    @Mapping(target = "keycode", expression = "java(ca.getKeycode() != null ? ca.getKeycode() : 0)")
    @Mapping(target = "bottom", expression = "java(ca.getBottom() != null ? ca.getBottom() : false)")
    @Mapping(target = "longtap", expression = "java(ca.getLongtap() != null ? ca.getLongtap() : false)")
    @Mapping(target = "action", expression = "java(ca.getRemove() != null && ca.getRemove() ? \"remove\" : \"install\")")
    @Mapping(target = "applicationVersionId",
            expression = "java(ca.getApplicationVersion() != null ? ca.getApplicationVersion().getId() : null)")
    @Mapping(target = "packageName", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "versionCode", ignore = true)
    @Mapping(target = "systemApp", ignore = true)
    @Mapping(target = "runAfterInstall", expression = "java(effectiveRunAfterInstall(ca))")
    @Mapping(target = "runAtBoot", expression = "java(effectiveRunAtBoot(ca))")
    ApplicationInfo toResponse(ConfigurationApplication ca);

    /**
     * Эффективное «запускать после установки»: значение связи приоритетнее каталога.
     *
     * @param ca связь конфигурация ↔ приложение
     * @return значение для панели (то же уходит устройству); {@code false}, если не задано нигде
     */
    default Boolean effectiveRunAfterInstall(ConfigurationApplication ca) {
        Boolean perConfig = ca != null ? ca.getRunAfterInstall() : null;
        if (perConfig != null) {
            return perConfig;
        }
        Application app = ca != null ? ca.getApplication() : null;
        return app != null && app.getRunAfterInstall() != null ? app.getRunAfterInstall() : false;
    }

    /**
     * Эффективное «запускать при загрузке» — правило то же, что у
     * {@link #effectiveRunAfterInstall(ConfigurationApplication)}.
     *
     * @param ca связь конфигурация ↔ приложение
     * @return значение для панели
     */
    default Boolean effectiveRunAtBoot(ConfigurationApplication ca) {
        Boolean perConfig = ca != null ? ca.getRunAtBoot() : null;
        if (perConfig != null) {
            return perConfig;
        }
        Application app = ca != null ? ca.getApplication() : null;
        return app != null && app.getRunAtBoot() != null ? app.getRunAtBoot() : false;
    }
}
