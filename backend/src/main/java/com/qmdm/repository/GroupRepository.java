package com.qmdm.repository;

import com.qmdm.model.Group;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Группы (компании и проекты) — узлы дерева.
 *
 * <p><b>Уникальность имени — в пределах родителя.</b> Это отражено в БД индексом
 * {@code ux_device_groups_parent_name (COALESCE(parent_id,''), lower(name))}, поэтому проверки
 * уникальности здесь парные: отдельно для корня ({@code parent_id is null}) и для потомков
 * ({@code parent_id = :parentId}). Писать «одну проверку с null-параметром» не будем: поведение
 * зависело бы от трактовки null в derived-запросах, а цена ошибки — дубликаты имён в дереве.
 */
@Repository
public interface GroupRepository extends JpaRepository<Group, String> {

    Optional<Group> findByName(String name);

    List<Group> findByParentId(String parentId);

    List<Group> findByParentIdIsNull();

    List<Group> findByNameContainingIgnoreCaseOrDescriptionContainingIgnoreCase(String name, String description);

    @Query("select count(g) > 0 from Group g where g.parentId is null and lower(g.name) = lower(:name)")
    boolean existsRootByNameIgnoreCase(@Param("name") String name);

    @Query("select count(g) > 0 from Group g where g.parentId = :parentId and lower(g.name) = lower(:name)")
    boolean existsChildByNameIgnoreCase(@Param("parentId") String parentId, @Param("name") String name);

    @Query("select count(g) > 0 from Group g where g.parentId is null and lower(g.name) = lower(:name) "
            + "and g.id <> :id")
    boolean existsRootByNameIgnoreCaseAndIdNot(@Param("name") String name, @Param("id") String id);

    @Query("select count(g) > 0 from Group g where g.parentId = :parentId and lower(g.name) = lower(:name) "
            + "and g.id <> :id")
    boolean existsChildByNameIgnoreCaseAndIdNot(@Param("parentId") String parentId,
                                                @Param("name") String name,
                                                @Param("id") String id);

    /** Сколько узлов ссылаются на конфигурацию как на «по умолчанию» (предупреждение при удалении). */
    long countByDefaultConfigurationId(String configurationId);
}
