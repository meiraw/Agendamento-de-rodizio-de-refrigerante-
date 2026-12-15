package com.lacoca.lacoquinha.Config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.session.MapSession;
import org.springframework.session.MapSessionRepository;
import org.springframework.session.Session;
import org.springframework.session.web.http.CookieHttpSessionIdResolver;
import org.springframework.session.web.http.DefaultCookieSerializer;
import org.springframework.session.web.http.SessionRepositoryFilter;

@Configuration
@EnableScheduling
public class AreaSessions {
    private final Area admin;
    private final Area users;

    public AreaSessions(@Value("${server.servlet.session.cookie.secure}") boolean secure,
                        @Value("${server.servlet.session.timeout}") Duration timeout) {
        admin = new Area("LACOCA_ADMIN",secure,timeout);
        users = new Area("LACOCA_USER",secure,timeout);
    }

    // O login e o callback OAuth usam a sessão temporária do servlet.
    // Cada área autenticada tem seu próprio cookie, repositório e token CSRF.
    @Bean FilterRegistrationBean<SessionRepositoryFilter<MapSession>> adminSessions() {
        return admin.filter("/admin/*","/pessoas/*","/ciclos/*","/agendamentos/*","/acessos/*");
    }

    @Bean FilterRegistrationBean<SessionRepositoryFilter<MapSession>> userSessions() {
        return users.filter("/users/*","/portal/*");
    }

    public void open(HttpServletRequest req, HttpServletResponse res, Map<String,Object> account,
                     boolean google, boolean remember) {
        Area area = switch ((String)account.get("perfil")) {
            case "ADMIN" -> admin;
            case "USER" -> users;
            default -> throw new IllegalArgumentException("Perfil inválido.");
        };
        area.cookies.resolveSessionIds(req).forEach(area.repo::deleteById);
        var session = area.repo.createSession();
        session.setAttribute("id",account.get("id"));
        session.setAttribute("version",account.get("versao"));
        session.setAttribute("google",google);
        if (remember) session.setMaxInactiveInterval(Duration.ofDays(7));
        area.repo.save(session);
        (remember ? area.persistent : area.cookies).setSessionId(req,res,session.getId());
    }

    public Object accountId(HttpServletRequest req,boolean administrator) {
        Area area = administrator ? admin : users;
        for (String id : area.cookies.resolveSessionIds(req)) {
            var session = area.repo.findById(id);
            if (session != null) return session.getAttribute("id");
        }
        return null;
    }

    @Scheduled(fixedDelay=60000)
    void expire() {
        admin.data.values().removeIf(Session::isExpired);
        users.data.values().removeIf(Session::isExpired);
    }

    private static class Area {
        private final Map<String,Session> data = new ConcurrentHashMap<>();
        private final MapSessionRepository repo = new MapSessionRepository(data);
        private final CookieHttpSessionIdResolver cookies, persistent;

        Area(String name, boolean secure, Duration timeout) {
            repo.setDefaultMaxInactiveInterval(timeout);
            cookies = cookies(name,secure,-1);
            persistent = cookies(name,secure,7*86400);
        }

        private CookieHttpSessionIdResolver cookies(String name,boolean secure,int lifetime) {
            var serializer = new DefaultCookieSerializer();
            serializer.setCookieName(name);
            serializer.setCookiePath("/");
            serializer.setUseHttpOnlyCookie(true);
            serializer.setUseSecureCookie(secure);
            serializer.setSameSite("Lax");
            serializer.setCookieMaxAge(lifetime);
            var cookies = new CookieHttpSessionIdResolver();
            cookies.setCookieSerializer(serializer);
            return cookies;
        }

        FilterRegistrationBean<SessionRepositoryFilter<MapSession>> filter(String... paths) {
            var filter = new SessionRepositoryFilter<>(repo);
            filter.setHttpSessionIdResolver(cookies);
            var registration = new FilterRegistrationBean<>(filter);
            registration.setName(paths[0].contains("admin") ? "adminSessionFilter" : "userSessionFilter");
            registration.addUrlPatterns(paths);
            registration.setOrder(SessionRepositoryFilter.DEFAULT_ORDER);
            return registration;
        }
    }
}