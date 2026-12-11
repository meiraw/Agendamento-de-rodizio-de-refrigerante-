package com.lacoca.lacoquinha.Service;

import com.lacoca.lacoquinha.DTO.RequestDTO.ParticipanteRequestDTO;
import com.lacoca.lacoquinha.Exception.ResourceNotFoundException;
import com.lacoca.lacoquinha.Model.CicloModel;
import com.lacoca.lacoquinha.Model.ParticipanteModel;
import com.lacoca.lacoquinha.Model.PessoasModel;
import com.lacoca.lacoquinha.Repository.CicloRepository;
import com.lacoca.lacoquinha.Repository.ParticipanteRepository;
import com.lacoca.lacoquinha.Repository.PessoasRepository;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.UUID;

@Service

public class ParticipanteService {

    @Autowired
    private ParticipanteRepository cicloParticipanteRepository;

    @Autowired
    private CicloRepository cicloRepository;

    @Autowired
    private PessoasRepository pessoasRepository;

    @Autowired
    private AgendamentoService agendamentoService;


    @Transactional
    public ParticipanteModel adicionar(
            UUID cicloId,
            ParticipanteRequestDTO dto) {

        CicloModel ciclo = bloquearCiclo(cicloId);

        PessoasModel pessoa = pessoasRepository.findById(dto.getPessoaId()).orElseThrow(() ->  new ResourceNotFoundException("Pessoa não encontrada!"));

        List<  ParticipanteModel> participantes =
                cicloParticipanteRepository
                        .findByCicloIdOrderByOrdemAsc(cicloId);

        ParticipanteModel participante =
                new ParticipanteModel();

        participante.setCiclo(ciclo);
        participante.setPessoa(pessoa);

        participante.setOrdem(participantes.size() + 1);

        return cicloParticipanteRepository.save(participante);
    }


    @Transactional
    public List<ParticipanteModel> mover(UUID cicloId, UUID participanteId, int direcao) {
        if (direcao != -1 && direcao != 1) {
            throw new IllegalArgumentException("Escolha subir ou descer uma posição.");
        }
        bloquearCiclo(cicloId);
        List<ParticipanteModel> participantes = new ArrayList<>(listar(cicloId));
        ParticipanteModel participante = participantes.stream()
                .filter(item -> item.getId().equals(participanteId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Participante não encontrado neste ciclo."));
        int origem = participantes.indexOf(participante);
        int destino = origem + direcao;
        if (destino < 0 || destino >= participantes.size()) {
            return participantes;
        }
        Collections.swap(participantes, origem, destino);
        for (int i = 0; i < participantes.size(); i++) {
            participantes.get(i).setOrdem(i + 1);
        }
        agendamentoService.atualizarOrdemDosPagamentos(cicloId, participantes);
        return participantes;
    }

    private CicloModel bloquearCiclo(UUID cicloId) {
        return cicloRepository.buscarParaAtualizar(cicloId)
                .orElseThrow(() -> new ResourceNotFoundException("Ciclo não encontrado!"));
    }

    public List<ParticipanteModel> listar(UUID cicloId) {

        return cicloParticipanteRepository
                .findByCicloIdOrderByOrdemAsc(cicloId);
    }
    
}
