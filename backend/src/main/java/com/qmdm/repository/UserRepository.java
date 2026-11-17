package com.qmdm.repository;

import com.qmdm.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, String> {
    Optional<User> findByUsername(String username);
    Optional<User> findByEmail(String email);
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);

    /** Email занят другим пользователем (проверка при изменении учётной записи). */
    boolean existsByEmailAndIdNot(String email, String id);

    /**
     * Сколько пользователей имеют указанную роль ({@code ROLE_ADMIN}, ...).
     * Нужно для защиты от потери последнего администратора.
     */
    long countByRoles_Name(String roleName);
}
