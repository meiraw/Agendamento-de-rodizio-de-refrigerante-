package com.lacoca.lacoquinha.Config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import java.util.UUID;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizationRequestRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;

@Component
public class GoogleAdmin {
    private final JdbcTemplate db;
    private final AreaSessions sessions;
    private final HttpSessionOAuth2AuthorizationRequestRepository requests = new HttpSessionOAuth2AuthorizationRequestRepository();
    private DefaultOAuth2AuthorizationRequestResolver resolver;
    private final String origin;
    private final String clientId;
    private final String secret;
    @Value("${app.google-required:false}") private boolean required;

    public GoogleAdmin(JdbcTemplate db, AreaSessions sessions, @Value("${app.origin}") String origin,
                       @Value("${GOOGLE_CLIENT_ID:}") String clientId,
                       @Value("${GOOGLE_CLIENT_SECRET:}") String secret,
                       @Value("${app.production:false}") boolean production) {
        this.db = db;
        this.sessions = sessions;
        this.origin = origin.replaceFirst("/+$", "");
        this.clientId = clientId;
        this.secret = secret;
        if (clientId.isBlank() != secret.isBlank())
            throw new IllegalStateException("Configure GOOGLE_CLIENT_ID e GOOGLE_CLIENT_SECRET juntos.");
        if (production) {
            URI publicOrigin;
            try {
                publicOrigin = URI.create(this.origin);
            } catch (IllegalArgumentException ex) {
                throw new IllegalStateException("APP_ORIGIN deve ser uma origem HTTPS pública válida.");
            }
            String host = publicOrigin.getHost();
            if (!"https".equalsIgnoreCase(publicOrigin.getScheme()) || host == null
                    || host.equalsIgnoreCase("localhost") || host.equals("127.0.0.1") || host.equals("::1")
                    || !host.contains(".")
                    || (publicOrigin.getPath() != null && !publicOrigin.getPath().isEmpty()
                        && !"/".equals(publicOrigin.getPath()))
                    || publicOrigin.getUserInfo() != null || publicOrigin.getQuery() != null
                    || publicOrigin.getFragment() != null)
                throw new IllegalStateException("APP_ORIGIN deve conter somente a origem HTTPS pública, sem caminho.");
            if (!enabled()) throw new IllegalStateException("Configure GOOGLE_CLIENT_ID e GOOGLE_CLIENT_SECRET para produção.");
        }
    }

    public boolean enabled() { return !clientId.isBlank(); }

    public boolean required() { return required || enabled(); }

    void configure(HttpSecurity http) throws Exception {
        if (!enabled()) return;
        var google = CommonOAuth2Provider.GOOGLE.getBuilder("google")
            .clientId(clientId).clientSecret(secret)
            .scope("openid","email")
            .redirectUri(origin + "/login/oauth2/code/google").build();
        var registrations = new InMemoryClientRegistrationRepository(google);
        resolver = new DefaultOAuth2AuthorizationRequestResolver(registrations, "/oauth2/authorization");
        resolver.setAuthorizationRequestCustomizer(builder ->
            builder.additionalParameters(params -> params.put("prompt", "select_account")));
        // Só precisamos dos atributos do ID token validado pelo Spring.
        var users = new OidcUserService();
        users.setRetrieveUserInfo(request -> false);
        http.oauth2Login(login -> login.loginPage("/login")
            .clientRegistrationRepository(registrations)
            .authorizationEndpoint(endpoint -> endpoint.authorizationRequestResolver(resolver).authorizationRequestRepository(requests))
            .userInfoEndpoint(info -> info.oidcUserService(users))
            .authorizedClientRepository(new HttpSessionOAuth2AuthorizedClientRepository())
            .successHandler(this::finish)
            .failureHandler((req, res, error) -> {
                String reason = error instanceof OAuth2AuthenticationException oauth
                    ? oauth.getError().getErrorCode() : "unknown";
                String category = switch (reason) {
                    case "authorization_request_not_found", "invalid_state_parameter", "invalid_grant" -> "sessao";
                    case "access_denied" -> "cancelado";
                    case "invalid_client", "unauthorized_client" -> "cliente";
                    case "invalid_id_token", "invalid_nonce" -> "identidade";
                    case "invalid_token_response" -> "troca";
                    default -> "provedor";
                };
                reject(res, category);
            }));
    }

    public String beginInvite(HttpServletRequest req, HttpServletResponse res, String digest) {
        if (!enabled()) throw new IllegalArgumentException("Login Google indisponível.");
        var authorization = resolver.resolve(req, "google");
        requests.saveAuthorizationRequest(authorization, req, res);
        // Vincular o convite somente a este fluxo OAuth. O Google nunca recebe o token do convite.
        req.getSession().setAttribute("inviteState", authorization.getState());
        req.getSession().setAttribute("inviteDigest", digest);
        return authorization.getAuthorizationRequestUri();
    }

    private void reject(HttpServletResponse response, String category) throws IOException {
        org.slf4j.LoggerFactory.getLogger(GoogleAdmin.class).warn("Login Google recusado [{}]", category);
        response.sendRedirect("/login?google=" + category);
    }

    void finish(HttpServletRequest request, HttpServletResponse response, Authentication auth) throws IOException {
        // Descartar o contexto e os tokens OAuth após a validação OIDC pelo Spring.
        SecurityContextHolder.clearContext();
        var previous = request.getSession(false);
        String digest = previous != null && previous.getAttribute("inviteState") instanceof String state
                && state.equals(request.getParameter("state")) ? (String)previous.getAttribute("inviteDigest") : null;
        if (previous != null) previous.invalidate();
        if (auth.getPrincipal() instanceof OidcUser user) {
            var token = user.getIdToken();
            String email = token.getEmail();
            String subject = token.getSubject();
            if (Boolean.TRUE.equals(token.getEmailVerified()) && email != null && subject != null
                    && !subject.isBlank() && (email.toLowerCase(Locale.ROOT).endsWith("@gmail.com")
                    || token.hasClaim("hd"))) {
                String address = email.toLowerCase(Locale.ROOT);
                // Uma única instrução bloqueia o convite, cria o USER e só então registra o uso.
                var accounts = digest != null ? db.queryForList("""
                    with valido as (
                        select id,pessoa,email from convite where token_hash=? and email=?
                        and usado is null and cancelado is null and expira>clock_timestamp() for update
                    ), nova as (
                        insert into conta(id,pessoa,email,senha,perfil,google_sub)
                        select ?,pessoa,email,'!','USER',? from valido
                        on conflict do nothing returning id,versao,perfil
                    )
                    update convite i set usado=clock_timestamp(),codigo_hash=null
                    from nova,valido where i.id=valido.id
                    returning nova.id,nova.versao,nova.perfil
                    """, digest,address,UUID.randomUUID(),subject)
                    : db.queryForList("""
                    update conta set google_sub=?, versao=versao+case when google_sub is null then 1 else 0 end
                    where ativa and email=? and (google_sub=? or (perfil='ADMIN' and google_sub is null))
                    returning id,versao,perfil
                    """, subject,address,subject);
                if (accounts.size()==1) {
                    sessions.open(request,response,accounts.getFirst(),true,false);
                    response.sendRedirect("ADMIN".equals(accounts.getFirst().get("perfil")) ? "/admin" : "/users");
                    return;
                }
                request.getSession(true).setAttribute("googleAttempt", email);
                reject(response, digest == null ? "conta" : "convite");
                return;
            }
        }
        reject(response, "identidade");
    }
}
