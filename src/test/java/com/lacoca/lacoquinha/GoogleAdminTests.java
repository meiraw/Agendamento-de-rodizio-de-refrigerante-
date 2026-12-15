package com.lacoca.lacoquinha.Config;

import java.net.URI;
import java.net.http.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named="PORTAL_TEST_DATABASE",matches="jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/lacoca_test")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "spring.datasource.url=${PORTAL_TEST_DATABASE}", "app.origin=http://localhost:5173",
    "GOOGLE_CLIENT_ID=test.apps.googleusercontent.com","GOOGLE_CLIENT_SECRET=local-test"})
class GoogleAdminTests {
    @Autowired GoogleAdmin google;
    @Autowired AreaSessions areas;
    private jakarta.servlet.http.Cookie panelCookie;
    private UUID panelId;
    @Autowired JdbcTemplate db;
    @Value("${local.server.port}") int port;

    @Test void redirect() throws Exception {
        var client=HttpClient.newHttpClient();
        var admin=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/admin")).build();
        assertTrue(client.send(admin,HttpResponse.BodyHandlers.discarding()).headers()
            .firstValue("Location").orElseThrow().endsWith("/oauth2/authorization/google"));
        var request=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/oauth2/authorization/google")).build();
        var response=client.send(request,HttpResponse.BodyHandlers.discarding());
        assertEquals(302,response.statusCode());
        var location=URI.create(response.headers().firstValue("Location").orElseThrow());
        assertEquals("accounts.google.com",location.getHost());
        assertTrue(location.getQuery().contains("redirect_uri=http://localhost:5173/login/oauth2/code/google"));
        assertTrue(location.getQuery().contains("prompt=select_account"));
        assertTrue(location.getQuery().contains("nonce="));
        assertTrue(location.getQuery().contains("state="));
    }

    @Test @Transactional void binding() throws Exception {
        UUID id=UUID.randomUUID();
        String email=id+"@gmail.com";
        db.update("insert into conta(id,email,senha,perfil) values(?,?,?,'ADMIN')",id,email,"unused");
        assertNull(authenticate(email,false,"A"));
        assertNull(authenticate("other"+email,true,"A"));
        assertEquals(id,authenticate(email,true,"A"));
        assertNull(authenticate(email,true,"B"));
        assertEquals(id,authenticate(email,true,"A"));
        db.update("update conta set ativa=false where id=?",id);
        assertNull(authenticate(email,true,"A"));
    }

    @Test @Transactional void inviteGoogle() throws Exception {
        UUID admin=UUID.randomUUID();
        UUID person=UUID.randomUUID();
        String email=person+"@gmail.com";
        String digest=UUID.randomUUID().toString();
        db.update("insert into conta(id,email,senha,perfil) values(?,?,?,'ADMIN')",admin,admin+"@gmail.com","unused");
        db.update("insert into pessoas_model(id,nome,apelido) values(?,?,?)",person,"Participante","Teste");
        db.update("insert into convite(id,pessoa,email,administrador,token_hash,expira) values(?,?,?,?,?,now()+interval '1 hour')",
            UUID.randomUUID(),person,email,admin,digest);
        panelId=admin;
        assertEquals(admin,authenticate(admin+"@gmail.com",true,"google-admin"));
        assertNotNull(panelCookie);
        assertNull(authenticate(email,true,"participant"));
        assertNull(inviteAttempt(digest,admin+"@gmail.com","other"));
        Object id=inviteAttempt(digest,email,"participant");
        assertNotNull(id);
        assertEquals(person,db.queryForObject("select pessoa from conta where perfil='USER' and id=?",UUID.class,id));
        assertNull(inviteAttempt(digest,email,"participant"));
        assertEquals(id,authenticate(email,true,"participant"));
        db.update("update conta set ativa=false where id=?",id);
        assertNull(authenticate(email,true,"participant"));
    }

    private Object inviteAttempt(String digest,String email,String subject) throws Exception {
        var request=new MockHttpServletRequest("POST","/auth/convite/google");
        var response=new MockHttpServletResponse();
        request.setCookies(panelCookie);
        String url=google.beginInvite(request,response,digest);
        assertFalse(url.contains(digest));
        String state=(String)request.getSession().getAttribute("inviteState");
        assertNotNull(state);
        request.setParameter("state",state);
        var auth=mock(Authentication.class);
        var principal=mock(OidcUser.class);
        when(auth.getPrincipal()).thenReturn(principal);
        when(principal.getIdToken()).thenReturn(OidcIdToken.withTokenValue("test").subject(subject)
            .claim("email",email).claim("email_verified",true).build());
        google.finish(request,response,auth);
        boolean admin="/admin".equals(response.getRedirectedUrl());
        var cookie=response.getCookie(admin?"LACOCA_ADMIN":"LACOCA_USER");
        assertNull(response.getCookie("LACOCA_ADMIN"));
        if(cookie!=null) request.setCookies(panelCookie,cookie);
        assertEquals(panelId,areas.accountId(request,true));
        Object id=areas.accountId(request,admin);
        assertEquals(id==null?"/login?google=convite":"/users",response.getRedirectedUrl());
        return id;
    }

    private Object authenticate(String email,boolean verified,String subject) throws Exception {
        var auth=mock(Authentication.class);
        var principal=mock(OidcUser.class);
        when(auth.getPrincipal()).thenReturn(principal);
        when(principal.getIdToken()).thenReturn(OidcIdToken.withTokenValue("test").subject(subject)
            .claim("email",email).claim("email_verified",verified).build());
        var request=new MockHttpServletRequest();
        var response=new MockHttpServletResponse();
        google.finish(request,response,auth);
        boolean admin="/admin".equals(response.getRedirectedUrl());
        var cookie=response.getCookie(admin?"LACOCA_ADMIN":"LACOCA_USER");
        if(admin) panelCookie=cookie;
        if(cookie!=null) request.setCookies(cookie);
        Object id=areas.accountId(request,admin);
        assertEquals(id==null?"/login?google="+(verified?"conta":"identidade"):subject.equals("participant")?"/users":"/admin",response.getRedirectedUrl());
        assertEquals(verified && id==null ? email : null, request.getSession().getAttribute("googleAttempt"));
        return id;
    }
}