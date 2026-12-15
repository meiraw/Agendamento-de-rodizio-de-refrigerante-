package com.lacoca.lacoquinha.Controller;

import com.lacoca.lacoquinha.DTO.ResponseDTO.AgendamentoResponseDTO;
import com.lacoca.lacoquinha.Model.PessoasModel;
import com.lacoca.lacoquinha.Repository.ParticipanteRepository;
import com.lacoca.lacoquinha.Service.*;
import com.lacoca.lacoquinha.Exception.ResourceNotFoundException;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.ResponseEntity;
import lombok.RequiredArgsConstructor;
import jakarta.servlet.http.HttpSession;

@RestController
@RequestMapping("/portal")
@RequiredArgsConstructor
@Transactional(readOnly=true)
public class Portal {
    private final JdbcTemplate db;
    private final ParticipanteRepository participantes;
    private final PessoasService pessoas;
    private final AgendamentoService agenda;

    private UUID pessoa(HttpSession session) {
        return db.queryForObject("select pessoa from conta where id=? and ativa and perfil='USER'",
            UUID.class,session.getAttribute("id"));
    }

    record Pessoa(UUID id,String nome,String apelido,String fotoUrl) {
        Pessoa(PessoasModel p) {
            this(p.getId(),p.getNome(),p.getApelido(),p.getFotoNome()==null?null:"/portal/foto/"+p.getId());
        }
    }

    @GetMapping
    public Object perfil(HttpSession session) {
        UUID id=pessoa(session);
        var ciclos=participantes.findByPessoaIdOrderByCicloDataInicioDesc(id).stream()
            .map(p -> p.getCiclo()).map(c -> Map.of("id",c.getId(),"nome",c.getNome(),"ativo",c.isAtivo(),
                "dataInicio",c.getDataInicio(),"dataFim",c.getDataFim())).distinct().toList();
        return Map.of("pessoa",new Pessoa(pessoas.buscarPorId(id)),"ciclos",ciclos);
    }

    @GetMapping("/ciclos/{id}")
    public Object ciclo(@PathVariable UUID id,HttpSession session) {
        if (!participantes.existsByCicloIdAndPessoaId(id,pessoa(session)))
            throw new ResourceNotFoundException("Ciclo indisponível.");
        return Map.of("pessoas",participantes.findByCicloIdOrderByOrdemAsc(id).stream()
                .map(p -> new Pessoa(p.getPessoa())).distinct().toList(),
            "agendamentos",agenda.listarPorCiclo(id).stream()
                .filter(a -> a.getParticipante()==null || id.equals(a.getParticipante().getCiclo().getId()))
                .map(AgendamentoResponseDTO::new).toList());
    }

    @GetMapping("/foto/{id}")
    public ResponseEntity<?> foto(@PathVariable UUID id,HttpSession session) {
        UUID me=pessoa(session);
        if (!id.equals(me) && !Boolean.TRUE.equals(db.queryForObject("""
            select exists(select 1 from participante_model a join participante_model b on a.ciclo_id=b.ciclo_id
            where a.pessoa_id=? and b.pessoa_id=?)
            """,Boolean.class,me,id))) throw new ResourceNotFoundException("Foto indisponível.");
        var foto=pessoas.carregarFoto(id);
        return ResponseEntity.ok().contentType(foto.tipoConteudo()).body(foto.arquivo());
    }
}