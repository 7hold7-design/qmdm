package com.qmdm.dto.auth;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class LoginResponse {
    private String token;
    /**
     * Refresh-токен для продления сессии без повторного ввода пароля.
     * Аддитивное поле — старые клиенты, его не читающие, продолжают работать.
     */
    private String refreshToken;
    private String username;
    private String email;
    private List<String> roles;
}
