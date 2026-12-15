package com.lacoca.lacoquinha.Controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class Paginas {
    @GetMapping({"/","/login","/convite/{token}","/recuperar-senha","/redefinir-senha/{token}",
        "/admin","/admin/{pagina}","/users","/users/{pagina}"})
    String pagina() { return "forward:/index.html"; }
}