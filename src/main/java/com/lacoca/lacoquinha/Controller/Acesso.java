package com.lacoca.lacoquinha.Controller;

import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import com.lacoca.lacoquinha.Config.AreaSessions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.*;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
public class Acesso {
    private final JdbcTemplate db;
    private final AreaSessions sessions;
    private final com.lacoca.lacoquinha.Config.GoogleAdmin google;
    private final PasswordEncoder encoder;
    private final ObjectProvider<JavaMailSender> sender;
    private final org.springframework.core.task.TaskExecutor applicationTaskExecutor;
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(Acesso.class);
    private final SecureRandom random = new SecureRandom();
    @Value("${app.origin}") String origin;
    @Value("${app.invite-hours}") int hours;
    @Value("${app.from}") String from;

    record EmailForm(@Email @NotBlank @Size(max=254) String email) {
        String normalized() { return email.strip().toLowerCase(Locale.ROOT); }
    }
    record Login(@Email @NotBlank @Size(max=254) String email, @NotBlank @Size(max=256) String senha, Boolean lembrar) {}
    record Token(@NotBlank @Size(max=128) String token) {}
    record Password(@NotBlank @Size(min=12,max=256) String senha, @Size(max=256) String atual,
                    @Size(max=128) String token, @Size(max=128) String codigo) {}

    private String token() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String value) {
        if (value == null || value.isBlank()) throw invalid();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private IllegalArgumentException invalid() {
        return new IllegalArgumentException("Link ou código inválido, expirado ou já utilizado.");
    }

    private final Map<String,Integer> attempts = new HashMap<>();
    private long window;
    private synchronized void limit(HttpServletRequest request, String action, int max) {
        long now = System.currentTimeMillis()/600000;
        if (window != now) { attempts.clear(); window = now; }
        if (attempts.size() > 50000 || attempts.merge(action+request.getRemoteAddr(),1,Integer::sum)>max)
            throw new IllegalArgumentException("Muitas tentativas. Aguarde dez minutos.");
    }

    @GetMapping({"/auth/session","/admin/session","/users/session"})
    public Map<String,Object> session(CsrfToken csrf, HttpServletRequest req) {
        var result = new HashMap<String,Object>();
        result.put("google",google.enabled());
        result.put("googlePending",google.required() && !google.enabled());
        result.put("csrf",csrf.getToken());
        var session = req.getSession(false);
        if (session != null && session.getAttribute("googleAttempt") instanceof String attempted) {
            session.removeAttribute("googleAttempt");
            if (req.getUserPrincipal() == null) result.put("googleAttempt", attempted);
        }
        if (req.getUserPrincipal()!=null)
            result.putAll(db.queryForMap("select email,perfil,pessoa,google_sub is not null as vinculado from conta where id=?",req.getSession().getAttribute("id")));
        if ("/auth/session".equals(req.getServletPath())) {
            result.put("adminOpen", sessions.accountId(req,true)!=null);
            result.put("userOpen", sessions.accountId(req,false)!=null);
        }
        return result;
    }

    @PostMapping("/auth/login")
    public Object login(@Valid @RequestBody Login body, HttpServletRequest req, HttpServletResponse res) {
        limit(req,"login",12);
        var rows=db.queryForList("select * from conta where email=?",body.email.toLowerCase(Locale.ROOT));
        var user=rows.isEmpty()?Map.<String,Object>of():rows.getFirst();
        boolean matches=user.get("google_sub")==null && encoder.matches(body.senha,(String)user.getOrDefault("senha","0".repeat(96)));
        if (!matches || !Boolean.TRUE.equals(user.get("ativa")) || ("ADMIN".equals(user.get("perfil"))
                && (google.required() || user.get("google_sub") != null)))
            throw new IllegalArgumentException("Credenciais inválidas ou conta indisponível.");
        req.getSession().invalidate();
        sessions.open(req,res,user,false,Boolean.TRUE.equals(body.lembrar));
        return Map.of("perfil",user.get("perfil"));
    }

    @PostMapping({"/auth/logout","/admin/logout","/users/logout"})
    public void logout(HttpSession session) { session.invalidate(); }

    @GetMapping("/acessos")
    public Object list() {
        return db.queryForList("""
            select p.id,coalesce(c.email,i.email) as email,i.expira,
            case when c.ativa then 'Conta ativa' when c.id is not null then 'Acesso desativado'
                 when i.expira>now() then 'Convite pendente' when i.id is not null then 'Convite expirado'
                 else 'Sem conta' end as situacao
            from pessoas_model p left join conta c on c.pessoa=p.id
            left join convite i on i.pessoa=p.id and i.cancelado is null and i.usado is null
            """);
    }

    @PostMapping("/acessos/{id}/convite")
    @Transactional
    public Object invite(@PathVariable UUID id,@Valid @RequestBody EmailForm body,HttpSession session) {
        db.queryForObject("select id from pessoas_model where id=? for update",UUID.class,id);
        if (!db.queryForList("select id from conta where pessoa=? or email=?",id,body.normalized()).isEmpty())
            throw new IllegalArgumentException("Pessoa ou e-mail já possui conta.");
        cancel(id);
        String secret=token();
        var expires=OffsetDateTime.now().plusHours(hours);
        db.update("insert into convite(id,pessoa,email,administrador,token_hash,expira) values(?,?,?,?,?,?)",
            UUID.randomUUID(),id,body.normalized(),session.getAttribute("id"),hash(secret),expires);
        String link=origin.replaceFirst("/+$","")+"/convite/"+secret;
        return Map.of("link",link,"expira",expires);
    }

    @PostMapping("/acessos/{id}/cancelar")
    public void cancel(@PathVariable UUID id) {
        db.update("update convite set cancelado=now() where pessoa=? and cancelado is null and usado is null",id);
    }

    @PostMapping("/acessos/{id}/ativo")
    public void enable(@PathVariable UUID id,@RequestParam boolean ativo) {
        db.update("update conta set ativa=?,versao=versao+1,reset_hash=null where pessoa=? and perfil='USER'",ativo,id);
    }

    private static final String VALID=" token_hash=? and usado is null and cancelado is null and expira>clock_timestamp()";

    @PostMapping("/auth/convite")
    public Object lookup(@Valid @RequestBody Token body,HttpServletRequest req) {
        limit(req,"lookup",40);
        return db.queryForList("select p.nome,p.apelido,i.email from convite i join pessoas_model p on p.id=i.pessoa where "+VALID,
                hash(body.token)).stream().findFirst().orElseThrow(this::invalid);
    }

    @PostMapping("/auth/convite/google")
    public Object inviteGoogle(@Valid @RequestBody Token body,HttpServletRequest req,HttpServletResponse res) {
        limit(req,"inviteGoogle",12);
        String digest=hash(body.token);
        if (db.queryForList("select id from convite where "+VALID,digest).isEmpty()) throw invalid();
        return Map.of("url",google.beginInvite(req,res,digest));
    }

    private JavaMailSender mailer() {
        JavaMailSender mail=sender.getIfAvailable();
        if (mail==null || from.isBlank()) throw new IllegalArgumentException("Serviço de e-mail não configurado.");
        return mail;
    }

    private void send(String email,String text) {

        SimpleMailMessage message=new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("La Coca • Acesso ao portal");
        message.setText(text);
        mailer().send(message);
    }

    @Transactional
    @PostMapping("/auth/codigo")
    public void verify(@Valid @RequestBody Token body,HttpServletRequest req) {
        limit(req,"code",5);
        String code=token().substring(0,16);
        var email=db.queryForList("update convite set codigo_hash=?,codigo_ate=now()+interval '15 minutes' where "+VALID+
            " returning email",String.class,hash(code),hash(body.token)).stream().findFirst().orElseThrow(this::invalid);
        send(email,"Código para aceitar seu convite (15 minutos): "+code);
    }

    @Transactional
    @PostMapping("/auth/aceitar")
    public void accept(@Valid @RequestBody Password body,HttpServletRequest req) {
        limit(req,"accept",10);
        var invitation=db.queryForList("update convite set usado=clock_timestamp(),codigo_hash=null where "+VALID+
            " and codigo_hash=? and codigo_ate>clock_timestamp() returning pessoa,email",hash(body.token),hash(body.codigo))
            .stream().findFirst().orElseThrow(this::invalid);
        if (db.update("insert into conta(id,pessoa,email,senha,perfil) values(?,?,?,?,'USER') on conflict do nothing",
                UUID.randomUUID(),invitation.get("pessoa"),invitation.get("email"),encoder.encode(body.senha))!=1)
            throw new IllegalArgumentException("Conta indisponível. Consulte o administrador.");
    }

    @PostMapping("/auth/recuperar")
    public void recover(@Valid @RequestBody EmailForm body,HttpServletRequest req) {
        limit(req,"recover",5);
        mailer();
        // O tempo de resposta e os erros do SMTP não devem revelar se o e-mail existe.
        applicationTaskExecutor.execute(() -> {
            String secret=token();
            String digest=hash(secret);
            try {
                if (db.update("update conta set reset_hash=?, reset_ate=now()+interval '30 minutes' where email=? and ativa and google_sub is null and (perfil='USER' or not ?)",
                        digest,body.normalized(),google.required())==1)
                    send(body.normalized(),"Redefina sua senha em até 30 minutos: "+origin+"/redefinir-senha/"+secret);
            } catch (RuntimeException e) {
                log.warn("Falha na recuperação de senha. Confira o banco e a configuração SMTP.");
                db.update("update conta set reset_hash=null where reset_hash=?",digest);
            }
        });
    }

    @PostMapping("/auth/redefinir")
    public void reset(@Valid @RequestBody Password body,HttpServletRequest req) {
        limit(req,"reset",10);
        if (db.update("update conta set senha=?,versao=versao+1,reset_hash=null where ativa and reset_hash=? and reset_ate>now()",
                encoder.encode(body.senha),hash(body.token))!=1) throw invalid();
    }

    @PostMapping("/portal/senha")
    public void change(@Valid @RequestBody Password body,HttpSession session,HttpServletRequest req) {
        limit(req,"change",10);
        Object id=session.getAttribute("id");
        String stored=db.queryForObject("select senha from conta where id=?",String.class,id);
        if (body.atual==null || "!".equals(stored) || !encoder.matches(body.atual,stored) ||
            db.update("update conta set senha=?,versao=versao+1,reset_hash=null where id=? and senha=?",
                encoder.encode(body.senha),id,stored)!=1) throw new IllegalArgumentException("Senha atual inválida.");
        session.invalidate();
    }
}