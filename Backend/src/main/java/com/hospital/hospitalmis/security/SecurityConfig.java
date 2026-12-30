package com.hospital.hospitalmis.security;

import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

        @org.springframework.beans.factory.annotation.Value("${hospital.cors.origins}")
        private List<String> allowedOrigins;

        private final JwtAuthenticationFilter jwtAuthFilter;
        private final UserDetailsService userDetailsService;

        public SecurityConfig(JwtAuthenticationFilter jwtAuthFilter, UserDetailsService userDetailsService) {
                this.jwtAuthFilter = jwtAuthFilter;
                this.userDetailsService = userDetailsService;
        }

        @Bean
        public SecurityFilterChain filterChain(HttpSecurity http, com.fasterxml.jackson.databind.ObjectMapper json) throws Exception {
                http
                                // 1. Cấu hình CORS
                                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                                // 2. Tắt CSRF
                                .csrf(csrf -> csrf.disable())

                                // 3. Phân quyền truy cập
                                .exceptionHandling(ex -> ex
                                                .authenticationEntryPoint((req, res, cause) ->
                                                        writeError(json, res, 401, "Bạn cần đăng nhập."))
                                                .accessDeniedHandler((req, res, cause) ->
                                                        writeError(json, res, 403, "Bạn không có quyền truy cập.")))
                                .authorizeHttpRequests(auth -> auth
                                                // API public (Login, Register)
                                                .requestMatchers(
                                                                HttpMethod.POST,
                                                                "/api/auth/login",
                                                                "/api/auth/register/patient",
                                                                "/api/auth/activate")
                                                .permitAll()

                                                // Swagger UI
                                                .requestMatchers(
                                                                "/v3/api-docs/**",
                                                                "/swagger-ui/**",
                                                                "/swagger-ui.html")
                                                .permitAll()

                                                // Chỉ admin mới tạo tk nhân viên
                                                .requestMatchers(
                                                                HttpMethod.POST,
                                                                "/api/auth/admin/register/staff")
                                                .hasRole("ADMIN")

                                                .requestMatchers(
                                                                HttpMethod.GET,
                                                                "/api/auth/me")
                                                .authenticated()

                                                // Xem danh sách bác sĩ
                                                .requestMatchers(
                                                                HttpMethod.GET,
                                                                "/api/staffs/doctors")
                                                .hasAnyRole("ADMIN", "DOCTOR", "RECEPTIONIST", "PATIENT")

                                                // QUản lý nhân viên
                                                .requestMatchers(
                                                                "/api/staffs/**")
                                                .hasRole("ADMIN")

                                                // Xem danh sách khoa cho người admin
                                                .requestMatchers(
                                                                HttpMethod.GET,
                                                                "/api/departments/admin")
                                                .hasRole("ADMIN")

                                                // Xem danh sách khoa chưa xóa
                                                .requestMatchers(
                                                                HttpMethod.GET,
                                                                "/api/departments",
                                                                "/api/departments/{id}")
                                                .authenticated()

                                                // Thêm sửa xóa phòng ban
                                                .requestMatchers(
                                                                "/api/departments/**")
                                                .hasRole("ADMIN")

                                                // Xem danh mục
                                                .requestMatchers(
                                                                HttpMethod.GET,
                                                                "/api/service-items",
                                                                "/api/service-items/{id}")
                                                .hasAnyRole("ADMIN", "DOCTOR")
                                                // Quản lý danh mục dịch vụ, xét nghiệm và CĐHA
                                                .requestMatchers(
                                                                "/api/service-items/**",
                                                                "/api/lab-tests/**",
                                                                "/api/imaging-procedures/**")
                                                .hasRole("ADMIN")
                                                // Các API khác yêu cầu đăng nhập
                                                .anyRequest().authenticated())

                                // 4. Session Stateless
                                .sessionManagement(sess -> sess.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                                // 5. Provider & Filter
                                .authenticationProvider(authenticationProvider())
                                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

                return http.build();
        }

        @Bean
        public UrlBasedCorsConfigurationSource corsConfigurationSource() {
                CorsConfiguration config = new CorsConfiguration();

                config.setAllowedOrigins(allowedOrigins);

                // Cho phép các method
                config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));

                // Cho phép mọi header (Authorization, Content-Type...)
                config.setAllowedHeaders(List.of("*"));

                // Cho phép gửi credentials (token, cookies)
                config.setAllowCredentials(true);

                UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
                source.registerCorsConfiguration("/**", config);
                return source;
        }

        @Bean
        public AuthenticationProvider authenticationProvider() {
                DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider();
                authProvider.setUserDetailsService(userDetailsService);
                authProvider.setPasswordEncoder(passwordEncoder());
                return authProvider;
        }

        @Bean
        public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
                return config.getAuthenticationManager();
        }

        @Bean
        public PasswordEncoder passwordEncoder() {
                return new BCryptPasswordEncoder();
        }

    private static void writeError(com.fasterxml.jackson.databind.ObjectMapper json,
                                   jakarta.servlet.http.HttpServletResponse response,
                                   int status, String message) throws java.io.IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        json.writeValue(response.getOutputStream(),
                new com.hospital.hospitalmis.dto.exception.ErrorResponse(status, message));
    }
}
