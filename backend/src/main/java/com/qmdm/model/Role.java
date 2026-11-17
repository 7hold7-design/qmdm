package com.qmdm.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "roles")
@Data
@NoArgsConstructor
public class Role {
    
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    
    @Column(unique = true, nullable = false)
    private String name;
    
    private String description;
    
    /**
     * Права роли. Помечено {@link JsonIgnore}: {@code Role} попадает в граф сущности
     * {@code User} (MANY_TO_MANY), и при любой случайной сериализации наружу это
     * вытянуло бы внутреннюю модель прав в REST-ответ. Наружу роли отдаются
     * DTO ({@code UserDto.roles} — список имён).
     */
    @JsonIgnore
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "role_permissions",
        joinColumns = @JoinColumn(name = "role_id"),
        inverseJoinColumns = @JoinColumn(name = "permission_id")
    )
    private Set<Permission> permissions = new HashSet<>();
}
