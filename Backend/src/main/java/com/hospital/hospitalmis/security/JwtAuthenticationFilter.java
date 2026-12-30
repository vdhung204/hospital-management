package com.hospital.hospitalmis.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import io.jsonwebtoken.JwtException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;


import java.io.IOException;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final UserAccountDetailsService userDetailsService;

    public JwtAuthenticationFilter(JwtUtil jwtUtil, UserAccountDetailsService userDetailsService) {
        this.jwtUtil = jwtUtil;
        this.userDetailsService = userDetailsService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (StringUtils.hasText(header) && header.startsWith("Bearer ")
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            try {
                var claims = jwtUtil.validateToken(header.substring(7)).getBody();
                String username = claims.getSubject();
                Long id = claims.get("userId", Long.class);
                Long version = claims.get("tokenVersion", Long.class);
                if (StringUtils.hasText(username) && id != null && version != null
                        && userDetailsService.loadUserByUsername(username) instanceof CustomUserDetails user
                        && id.equals(user.getUserId())
                        && version.longValue() == user.getTokenVersion()
                        && user.isAccountNonExpired() && user.isAccountNonLocked()
                        && user.isEnabled() && user.isCredentialsNonExpired()) {
                    var auth = new UsernamePasswordAuthenticationToken(
                            user, null, user.getAuthorities());
                    auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(auth);
                }
            } catch (JwtException | IllegalArgumentException | UsernameNotFoundException ex) {
                // Giữ request ở trạng thái chưa xác thực.
            }
        }

        filterChain.doFilter(request, response);
    }
}
