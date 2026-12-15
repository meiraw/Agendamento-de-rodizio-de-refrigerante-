package com.lacoca.lacoquinha.Config;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.*;
import org.springframework.security.web.*;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
public class WebConfig {
    @Bean PasswordEncoder encoder() {
        return Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean @Order(0) ApplicationRunner setup(DataSource source, JdbcTemplate db, PasswordEncoder encoder, GoogleAdmin google,
                                  @Value("${ADMIN_EMAIL:}") String email,
                                  @Value("${ADMIN_PASSWORD:}") String password,
                                  @Value("${app.db.migrate-on-start:true}") boolean migrateOnStart) {
        return args -> {
            if (migrateOnStart) {
                new ResourceDatabasePopulator(new ClassPathResource("db/migration/V2__acesso.sql"),
                    new ClassPathResource("db/migration/V3__google.sql")).execute(source);
            } else {
                Boolean schemaReady = db.queryForObject("""
                    select to_regclass('conta') is not null
                       and to_regclass('convite') is not null
                       and exists (select 1 from information_schema.columns
                                   where table_schema=current_schema() and table_name='conta' and column_name='google_sub')
                       and exists (select 1 from information_schema.columns
                                   where table_schema=current_schema() and table_name='agendamento_model' and column_name='confirmado_em')
                    """, Boolean.class);
                if (Boolean.TRUE.equals(schemaReady)) {
                    Boolean versionTableExists = db.queryForObject(
                        "select to_regclass('la_coca_schema_version') is not null", Boolean.class);
                    schemaReady = Boolean.TRUE.equals(versionTableExists)
                        && Boolean.TRUE.equals(db.queryForObject("""
                            select count(*)=3 from la_coca_schema_version
                            where version in ('V1__confirmacao_pagamento','V2__acesso','V3__google')
                            """, Boolean.class));
                }
                if (!Boolean.TRUE.equals(schemaReady))
                    throw new IllegalStateException("Esquema pendente. Execute db/migrate-production.sql em uma janela controlada antes de iniciar a aplicação.");
            }
            if (!email.isBlank() && (google.required() || !password.isBlank())) {
                String initial = google.required() ? UUID.randomUUID().toString() : password;
                if (!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+") || initial.length()<12)
                    throw new IllegalStateException("Verifique ADMIN_EMAIL e ADMIN_PASSWORD (mínimo 12 caracteres)");
                db.update("""
                    insert into conta(id,email,senha,perfil)
                    select ?,?,?,'ADMIN' where not exists(select 1 from conta where perfil='ADMIN')
                    on conflict do nothing
                    """, UUID.randomUUID(), email.toLowerCase(Locale.ROOT), encoder.encode(initial));
            }
        };
    }

    @Bean SecurityFilterChain chain(HttpSecurity http, JdbcTemplate db, GoogleAdmin google) throws Exception {
        google.configure(http);
        return http.requestCache(c -> c.disable()).logout(c -> c.disable())
            .headers(h -> h.contentSecurityPolicy(p -> p.policyDirectives(
                "default-src 'self'; style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; font-src 'self' https://fonts.gstatic.com; frame-ancestors 'none'; base-uri 'none'; form-action 'self'")))
            .addFilterBefore(new OncePerRequestFilter() {
                protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                        throws ServletException, IOException {
                    res.setHeader("Referrer-Policy","no-referrer");
                    var session = req.getSession(false);
                    if (session != null && session.getAttribute("id") instanceof UUID id) {
                        var roles = db.queryForList("select perfil from conta where ativa and id=? and versao=?",
                                String.class,id,session.getAttribute("version"));
                        if (roles.isEmpty() || (google.required() && roles.contains("ADMIN")
                                && !Boolean.TRUE.equals(session.getAttribute("google")))) session.invalidate();
                        else SecurityContextHolder.getContext().setAuthentication(
                            UsernamePasswordAuthenticationToken.authenticated(id,null,
                                List.of(new SimpleGrantedAuthority("ROLE_"+roles.getFirst()))));
                    }
                    chain.doFilter(req,res);
                }
            }, AnonymousAuthenticationFilter.class)
            .authorizeHttpRequests(a -> a
                .requestMatchers("/", "/index.html","/assets/**","/login","/convite/*","/recuperar-senha",
                        "/redefinir-senha/*","/auth/**").permitAll()
                .requestMatchers("/users","/users/**","/portal/**").hasRole("USER")
                .anyRequest().hasRole("ADMIN"))
            .exceptionHandling(e -> e.authenticationEntryPoint((req,res,ex) -> {
                if (req.getRequestURI().endsWith("/session") || req.getRequestURI().endsWith("/logout")) res.setStatus(401);
                else if (google.enabled() && req.getRequestURI().matches("/admin(/.*)?"))
                    res.sendRedirect("/oauth2/authorization/google");
                else if (req.getRequestURI().matches("/(admin|users)(/.*)?")) res.sendRedirect("/login");
                else res.setStatus(401);
            }).accessDeniedHandler((req,res,ex) -> res.setStatus(403))).build();
    }
}
