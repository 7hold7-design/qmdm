package com.qmdm.repository;

import com.qmdm.model.AppBundle;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AppBundleRepository extends JpaRepository<AppBundle, String> {

    /** Все пакеты по имени (для списка панели). */
    List<AppBundle> findAllByOrderByNameAsc();

    /** Поиск по имени/описанию (LIKE, без учёта регистра). */
    @Query("""
        SELECT b FROM AppBundle b
        WHERE :search IS NULL OR :search = ''
           OR LOWER(b.name) LIKE LOWER(CONCAT('%', :search, '%'))
           OR LOWER(b.description) LIKE LOWER(CONCAT('%', :search, '%'))
        ORDER BY b.name ASC
        """)
    List<AppBundle> search(@Param("search") String search);

    /** Пакет по точному имени (регистр не важен) — для проверки уникальности. */
    @Query("SELECT b FROM AppBundle b WHERE LOWER(b.name) = LOWER(:name)")
    Optional<AppBundle> findByNameIgnoreCase(@Param("name") String name);
}
