package com.lacoca.lacoquinha.Controller;

import com.lacoca.lacoquinha.DTO.ResponseDTO.AgendamentoResponseDTO;
import com.lacoca.lacoquinha.DTO.ResponseDTO.PagamentoHistoricoDTO;
import com.lacoca.lacoquinha.Model.AgendamentoModel;


import com.lacoca.lacoquinha.Service.AgendamentoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.web.PagedModel;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/agendamentos")

public class
AgendamentoController {

    @Autowired
    private AgendamentoService agendamentoService;

    @GetMapping("/historico")
    public PagedModel<PagamentoHistoricoDTO> listarHistorico(
            @RequestParam(required = false) UUID cicloId,
            @RequestParam(defaultValue = "") String busca,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(defaultValue = "0") int pagina) {
        if (pagina < 0 || (inicio != null && fim != null && inicio.isAfter(fim))) {
            throw new IllegalArgumentException("Página ou período inválido.");
        }
        return new PagedModel<>(agendamentoService.listarHistorico(cicloId, busca, inicio, fim, pagina));
    }

    @PostMapping("/gerar/{cicloId}")
    public ResponseEntity<List<AgendamentoResponseDTO>> gerar(
            @PathVariable UUID cicloId) {

        List<AgendamentoModel> agendamentos =
                agendamentoService.gerarAgendamentos(cicloId);

        List<AgendamentoResponseDTO> response =
                agendamentos.stream()
                        .map(AgendamentoResponseDTO::new)
                        .toList();

        return ResponseEntity.status(201).body(response);
    }

    @GetMapping("/ciclo/{cicloId}")
    public ResponseEntity<List<AgendamentoResponseDTO>> listarPorCiclo(
            @PathVariable UUID cicloId) {

        List<AgendamentoResponseDTO> agendamentos =
                agendamentoService.listarPorCiclo(cicloId)
                            .stream()
                            .map(AgendamentoResponseDTO::new)
                        .toList();

        return ResponseEntity.ok(agendamentos);
    }
    @PutMapping("/{agendamentoId}/pagar")
    public ResponseEntity<AgendamentoResponseDTO> marcarComoPago(
            @PathVariable UUID agendamentoId) {

        AgendamentoModel agendamento =
                agendamentoService.marcarComoPago(agendamentoId);

        return ResponseEntity.ok(
                new AgendamentoResponseDTO(agendamento)
        );
    }

    @PutMapping("/{agendamentoId}/adiar")
    public ResponseEntity<AgendamentoResponseDTO> adiar(
            @PathVariable UUID agendamentoId) {

        AgendamentoModel agendamento =
                agendamentoService.adiarAgendamento(agendamentoId);

        return ResponseEntity.ok(
                new AgendamentoResponseDTO(agendamento)
        );
    }
}
