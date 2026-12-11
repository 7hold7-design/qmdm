package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

@Entity
@Table(name = "users")
@Data
@NoArgsConstructor
public class User implements UserDetails {
    
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    
    @Column(unique = true, nullable = false)
    private String username;
    
    @Column(unique = true, nullable = false)
    private String email;
    
    @Column(nullable = false)
    private String password;
    
    private String fullName;
    
    private boolean enabled = true;
    
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "user_roles",
        joinColumns = @JoinColumn(name = "user_id"),
        inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    private Set<Role> roles = new HashSet<>();
    
    /** Секрет TOTP: шифротекст `v1:<base64(iv)>:<base64(ct+tag)>` (AES-256-GCM). Открытый секрет не хранится. */
    @Column(name = "totp_secret_enc")
    private String totpSecretEnc;

    /** Второй фактор включён и подтверждён (V47). Для ROLE_ADMIN обязателен — ADR-016 §6. */
    @Column(name = "totp_enabled", nullable = false)
    private boolean totpEnabled = false;

    /** Момент подтверждения привязки аутентификатора (первый верный код). */
    @Column(name = "totp_confirmed_at")
    private LocalDateTime totpConfirmedAt;

    /** Хеши SHA-256 одноразовых кодов восстановления (по одному в строке); использованный удаляется. */
    @Column(name = "totp_recovery_hashes")
    private String totpRecoveryHashes;

    /** Шаг времени последнего принятого кода — replay-guard (RFC 6238). */
    @Column(name = "totp_last_step")
    private Long totpLastStep;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
    
    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
    
//    @Override
//    public Collection<? extends GrantedAuthority> getAuthorities() {
//        return roles.stream()
//            .flatMap(role -> role.getPermissions().stream())
//            .map(permission -> new SimpleGrantedAuthority(permission.getName()))
//            .collect(Collectors.toSet());
//    }
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
    Set<GrantedAuthority> authorities = new HashSet<>();
    // добавляем права (permissions)
    roles.stream()
        .flatMap(role -> role.getPermissions().stream())
        .map(permission -> new SimpleGrantedAuthority(permission.getName()))
        .forEach(authorities::add);
    // добавляем роли (с префиксом ROLE_)
    roles.stream()
        .map(role -> new SimpleGrantedAuthority(role.getName()))
        .forEach(authorities::add);
    return authorities;
}
    
    @Override
    public boolean isAccountNonExpired() {
        return true;
    }
    
    @Override
    public boolean isAccountNonLocked() {
        return true;
    }
    
    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }
    
    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
