package com.lacoca.lacoquinha;

import java.net.*;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named="PORTAL_TEST_DATABASE",matches="jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/lacoca_test")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "spring.datasource.url=${PORTAL_TEST_DATABASE}", "app.from=test@example.org",
    "ADMIN_EMAIL=admin@example.org","ADMIN_PASSWORD=test-only-local-password"})
class PortalTests {
    @Value("${local.server.port}") int port;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @MockitoBean JavaMailSender mail;

    class Browser {
        HttpClient client=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
        String csrf="";
        HttpResponse<String> sendRequest(String method,String path,Object data) throws Exception {
            var req=HttpRequest.newBuilder(URI.create("http://localhost:"+port+path))
                .header("Content-Type","application/json").header("X-CSRF-TOKEN",csrf)
                .method(method,data==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(data))).build();
            return client.send(req,HttpResponse.BodyHandlers.ofString());
        }
        JsonNode call(String method,String path,Object data,int expected) throws Exception {
            var response=sendRequest(method,path,data);
            assertEquals(expected,response.statusCode(),path);
            if(response.body().isEmpty() || !response.body().startsWith("{") && !response.body().startsWith("[")) return null;
            return json.readTree(response.body());
        }
        JsonNode get(String path) throws Exception { return call("GET",path,null,200); }
        JsonNode post(String path,Object body) throws Exception { return call("POST",path,body,200); }
        JsonNode session() throws Exception {
            return session("auth");
        }
        JsonNode session(String area) throws Exception {
            var info=get("/"+area+"/session");
            csrf=info.get("csrf").asString();
            return info;
        }
        void login(String email,String role) throws Exception {
            session();
            post("/auth/login",Map.of("email",email,"senha","test-only-local-password","lembrar",true));
            assertEquals(role,session(role.equals("ADMIN")?"admin":"users").get("perfil").asString());
        }
    }

    @Test void portal() throws Exception {
        var messages=new LinkedBlockingQueue<String>();
        doAnswer(inv->{
            SimpleMailMessage msg=inv.getArgument(0);
            messages.add(msg.getText());
            return null;
        })
            .when(mail).send(any(SimpleMailMessage.class));
        var admin=new Browser();
        var user=new Browser();
        user.call("GET","/admin",null,302);
        user.call("POST","/auth/login",Map.of(),403);
        user.session();
        user.call("POST","/auth/login",Map.of("email","admin@example.org","senha","wrong"),400);
        admin.login("admin@example.org","ADMIN");
        admin.get("/admin");
        var id=admin.call("POST","/pessoas",Map.of("nome","Pessoa Teste","apelido","Teste"),201).get("id").asString();
        var other=admin.call("POST","/pessoas",Map.of("nome","Sem Conta","apelido","Outro"),201).get("id").asString();
        var size=admin.get("/pessoas").size();
        var cycles=new ArrayList<String>();
        for(int i=0;i<3;i++) {
            String c=admin.call("POST","/ciclos",Map.of("nome","Teste "+i,"dataInicio",LocalDate.now(),
                "primeiraSexta",LocalDate.now().with(java.time.temporal.TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)),
                "primeiroResponsavelId",i==0?id:other),201).get("id").asString();
            cycles.add(c);
            if(i==0) admin.call("POST","/ciclos/"+c+"/participantes",Map.of("pessoaId",id),201);
            admin.call("POST","/ciclos/"+c+"/participantes",Map.of("pessoaId",other),201);
        }
        String url="/acessos/"+id;
        var email=Map.of("email",id+"@example.org");
        for(String mode:List.of("cancel","expire","replace","ok")) {
            var link=admin.post(url+"/convite",email).get("link").asString();
            assertTrue(messages.isEmpty());
            var token=Map.of("token",link.substring(link.lastIndexOf('/')+1));
            switch(mode) {
                case "cancel" -> admin.post(url+"/cancelar",Map.of());
                case "expire" -> db.update("update convite set expira=now() where pessoa=? and cancelado is null",UUID.fromString(id));
                case "replace" -> admin.post(url+"/convite",email);
                default -> {
                    user.post("/auth/convite",token);
                    user.post("/auth/codigo",token);
                    String code=messages.remove().split(": ")[1];
                    var body=Map.of("token",token.get("token"),"codigo",code,"senha","test-only-local-password","perfil","ADMIN","pessoa",other);
                    try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
                        var results=new ArrayList<Integer>();
                        var jobs=new ArrayList<Future<Integer>>();
                        for(int i=0;i<2;i++) jobs.add(pool.submit(()->
                            user.sendRequest("POST","/auth/aceitar",body).statusCode()));
                        for(var job:jobs) results.add(job.get());
                        assertEquals(Set.of(200,400),new HashSet<>(results));
                    }
                    user.call("POST","/auth/aceitar",body,400);
                }
            }
            user.call("POST","/auth/convite",token,400);
        }
        assertEquals(size,admin.get("/pessoas").size());
        admin.call("POST",url+"/convite",email,400);
        admin.get("/acessos");
        user.login(email.get("email"),"USER");
        user.get("/users");
        user.call("GET","/admin",null,302);
        user.call("GET","/pessoas",null,401);
        user.call("POST",url+"/convite",email,403);
        var profile=user.get("/portal");
        assertEquals(id,profile.at("/pessoa/id").asString());
        assertEquals(1,profile.get("ciclos").size());
        user.call("GET","/portal/ciclos/"+cycles.get(2),null,404);
        admin.call("POST","/ciclos/"+cycles.get(1)+"/participantes",Map.of("pessoaId",id),201);
        assertEquals(2,user.get("/portal").get("ciclos").size());
        user.get("/portal/ciclos/"+cycles.get(1));
        String c=cycles.getFirst();
        admin.call("POST","/agendamentos/gerar/"+c,Map.of(),201);
        String portal="/portal/ciclos/"+c;
        var list=user.get(portal).get("agendamentos");
        var payments=list.valueStream().filter(a->a.get("tipo").asString().equals("PAGAMENTO")).toList();
        assertTrue(payments.size()>=52);
        String item="/agendamentos/"+payments.getFirst().get("id").asString();
        for(var action:List.of("/pagar","/adiar")) user.call("PUT",item+action,null,403);
        var paid=admin.call("PUT",item+"/pagar",null,200);
        assertFalse(paid.get("confirmadoEm").isNull());
        assertTrue(user.get(portal).get("agendamentos").valueStream().anyMatch(a->a.equals(paid)));
        assertTrue(admin.get("/agendamentos/historico?cicloId="+c).toString().contains(paid.get("confirmadoEm").asString()));
        user.call("GET","/agendamentos/historico",null,401);
        user.call("GET","/ciclos/"+cycles.get(2),null,401);
        admin.call("PUT","/agendamentos/"+payments.get(1).get("id").asString()+"/adiar",null,200);
        assertTrue(user.get(portal).toString().contains("ADIADO"));
        // Mesmo navegador: abas com os mesmos cookies e CSRF independente por área.
        var participantTab=new Browser();
        participantTab.client=admin.client;
        String panelToken=admin.csrf;
        participantTab.login(email.get("email"),"USER");
        assertNotEquals(panelToken,participantTab.csrf);
        admin.get("/pessoas");
        assertEquals("ADMIN",admin.session("admin").get("perfil").asString());
        // O Spring mascara o CSRF a cada leitura. Teste o token da aba que já estava aberta.
        admin.csrf=panelToken;
        admin.post(url+"/cancelar",Map.of());
        var open=admin.get("/auth/session");
        assertTrue(open.get("adminOpen").asBoolean());
        assertTrue(open.get("userOpen").asBoolean());
        participantTab.get("/portal");
        participantTab.call("POST",url+"/ativo?ativo=false",Map.of(),403);
        participantTab.post("/users/logout",Map.of());
        participantTab.call("GET","/portal",null,401);
        admin.get("/pessoas");
        participantTab.login(email.get("email"),"USER");
        admin.post("/admin/logout",Map.of());
        admin.call("GET","/pessoas",null,401);
        participantTab.get("/portal");
        admin.login("admin@example.org","ADMIN");
        participantTab.get("/portal");
        admin.post(url+"/ativo?ativo=false",Map.of());
        user.call("GET","/portal",null,401);
        admin.post(url+"/ativo?ativo=true",Map.of());
        user.login(email.get("email"),"USER");
        user.session();
        user.post("/auth/recuperar",email);
        var reset=Map.of("senha","test-new-password","token",messages.poll(5,TimeUnit.SECONDS).split("/redefinir-senha/")[1]);
        admin.session();
        admin.post("/auth/redefinir",reset);
        admin.call("POST","/auth/redefinir",reset,400);
        user.call("GET","/portal",null,401);
        user.session();
        user.post("/auth/login",Map.of("email",email.get("email"),"senha","test-new-password"));
        user.session("users");
        user.post("/portal/senha",Map.of("atual","test-new-password","senha","test-new-password-2"));
        user.call("GET","/portal",null,401);
        admin.session("admin");
        admin.post("/admin/logout",Map.of());
        admin.call("GET","/pessoas",null,401);
    }
}