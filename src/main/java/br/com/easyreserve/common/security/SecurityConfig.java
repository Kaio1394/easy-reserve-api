package br.com.easyreserve.common.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    private final JwtFilter jwtFilter;

    public SecurityConfig(JwtFilter jwtFilter) {
        this.jwtFilter = jwtFilter;
    }

    @Bean
    public PasswordEncoder passwordEncoder(){
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> {})
                // desabilita csrf para API REST
                .csrf(csrf -> csrf.disable())

                // não usa sessão (JWT é stateless)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )

                // configura autorização por Role:
                // - OWNER: pode tudo (inclusive gerenciar usuários e workspaces)
                // - ADMIN: pode adicionar/editar/excluir Ambientes, Recursos de Ambiente e Chaves, mas NÃO Usuários
                // - COMMON: apenas visualização (GET)
                .authorizeHttpRequests(auth -> auth
                        // rotas públicas
                        .requestMatchers(
                                "/api/v1/auth/**",
                                "/api/v1/version",
                                "/version",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**",
                                "/v1/public/**",
                                "/api/v1/public/**"
                        ).permitAll()

                        // Visualização pública dos módulos disponíveis (necessário na tela de cadastro do Workspace)
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/modules",
                                "/api/v1/modules/**",
                                "/api/v1/workspace-modules",
                                "/api/v1/workspace-modules/**"
                        ).permitAll()

                        // Edição do próprio perfil: permitido para COMMON, PORTARIA, ADMIN e OWNER
                        .requestMatchers(HttpMethod.PUT,
                                "/api/v1/users/profile"
                        ).hasAnyRole("COMMON", "PORTARIA", "ADMIN", "OWNER")

                        // Painel Global de Administração da Plataforma (exclusivo SUPER_ADMIN)
                        .requestMatchers("/api/v1/admin/**")
                        .hasRole("SUPER_ADMIN")

                        // Reporte de Bugs: qualquer usuário autenticado pode enviar (POST)
                        .requestMatchers(HttpMethod.POST, "/api/v1/bug-reports", "/api/v1/bug-reports/**")
                        .hasAnyRole("COMMON", "PORTARIA", "ADMIN", "OWNER", "SUPER_ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/bug-reports/mine")
                        .hasAnyRole("COMMON", "PORTARIA", "ADMIN", "OWNER", "SUPER_ADMIN")
                        .requestMatchers("/api/v1/bug-reports", "/api/v1/bug-reports/**")
                        .hasRole("SUPER_ADMIN")

                        // Gerenciamento de Usuários: ADMIN (somente COMMON) e OWNER (COMMON e ADMIN) — regras detalhadas no UserServiceImpl
                        .requestMatchers(HttpMethod.POST, "/api/v1/users", "/api/v1/users/**")
                        .hasAnyRole("ADMIN", "OWNER")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/users", "/api/v1/users/**")
                        .hasAnyRole("ADMIN", "OWNER")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/users", "/api/v1/users/**")
                        .hasAnyRole("ADMIN", "OWNER")

                        // Gerenciamento de Workspaces e Módulos (POST, PUT, DELETE): exclusivo OWNER
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/workspaces/**",
                                "/api/v1/modules/**",
                                "/api/v1/workspace-modules/**"
                        ).hasRole("OWNER")
                        .requestMatchers(HttpMethod.PUT,
                                "/api/v1/workspaces/**",
                                "/api/v1/modules/**",
                                "/api/v1/workspace-modules/**"
                        ).hasRole("OWNER")
                        .requestMatchers(HttpMethod.DELETE,
                                "/api/v1/workspaces/**",
                                "/api/v1/modules/**",
                                "/api/v1/workspace-modules/**"
                        ).hasRole("OWNER")

                        // Recomendação de Ambientes por Pesos: permitido para COMMON, ADMIN e OWNER
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/environments/recommend"
                        ).hasAnyRole("COMMON", "ADMIN", "OWNER")

                        // Gerenciamento de Ambientes, Recursos de Ambientes e Chaves (POST, PUT, DELETE): ADMIN ou OWNER
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/environments/**",
                                "/api/v1/environment-resources/**",
                                "/api/v1/keys/**"
                        ).hasAnyRole("ADMIN", "OWNER")
                        .requestMatchers(HttpMethod.PUT,
                                "/api/v1/environments/**",
                                "/api/v1/environment-resources/**",
                                "/api/v1/keys/**"
                        ).hasAnyRole("ADMIN", "OWNER")
                        .requestMatchers(HttpMethod.DELETE,
                                "/api/v1/environments/**",
                                "/api/v1/environment-resources/**",
                                "/api/v1/keys/**"
                        ).hasAnyRole("ADMIN", "OWNER")

                        // Balcão de Portaria e Retirada via QR Code da Chave:
                        // - Retirada (/pickup): COMMON (própria reserva no horário), PORTARIA, ADMIN e OWNER
                        // - Devolução (/return): exclusivo PORTARIA, ADMIN e OWNER (garante conferência física)
                        .requestMatchers(HttpMethod.POST, "/api/v1/reservations/*/pickup")
                        .hasAnyRole("COMMON", "PORTARIA", "ADMIN", "OWNER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/reservations/*/return")
                        .hasAnyRole("PORTARIA", "ADMIN", "OWNER")
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/keys/*/scan",
                                "/api/v1/reservations",
                                "/api/v1/reservations/**",
                                "/api/v1/reservation-histories",
                                "/api/v1/reservation-histories/**"
                        ).hasAnyRole("COMMON", "PORTARIA", "ADMIN", "OWNER")

                        // Reservas de Ambientes (POST/PUT/DELETE) e Assistente Virtual (Chatbot): COMMON, ADMIN e OWNER
                        .requestMatchers(
                                "/api/v1/reservations",
                                "/api/v1/reservations/**",
                                "/api/v1/chatbot",
                                "/api/v1/chatbot/**"
                        )
                        .hasAnyRole("COMMON", "ADMIN", "OWNER")

                        // Consultas (GET) e demais rotas autenticadas: COMMON, ADMIN e OWNER
                        .anyRequest().authenticated()
                )

                // adiciona filtro JWT antes do filtro padrão
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.setStatus(jakarta.servlet.http.HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write("{\"httpCode\":401,\"message\":\"Sessão expirada ou não autenticada. Faça login novamente.\"}");
                        })
                )
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration config
    ) throws Exception {
        return config.getAuthenticationManager();
    }
}
