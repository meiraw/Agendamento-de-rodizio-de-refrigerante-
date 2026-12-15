package com.lacoca.lacoquinha.Service;

import com.lacoca.lacoquinha.DTO.ResponseDTO.PagamentoHistoricoDTO;
import com.lacoca.lacoquinha.Enum.StatusAgendamento;
import com.lacoca.lacoquinha.Enum.TipoAgendamento;
import com.lacoca.lacoquinha.Exception.ResourceNotFoundException;
import com.lacoca.lacoquinha.Model.AgendamentoModel;
import com.lacoca.lacoquinha.Model.CicloModel;
import com.lacoca.lacoquinha.Model.ParticipanteModel;
import com.lacoca.lacoquinha.Repository.AgendamentoRepository;
import com.lacoca.lacoquinha.Repository.CicloRepository;
import com.lacoca.lacoquinha.Repository.ParticipanteRepository;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AgendamentoService {

    private static final ZoneId FUSO_PAGAMENTO = ZoneId.of("America/Cuiaba");

    @Autowired
    private AgendamentoRepository agendamentoRepository;

    @Autowired
    private CicloRepository cicloRepository;

    @Autowired
    private ParticipanteRepository participanteRepository;


    @Transactional
    public List<AgendamentoModel> gerarAgendamentos(UUID cicloId) {

        CicloModel ciclo = cicloRepository.buscarParaAtualizar(cicloId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Ciclo não encontrado!"));

        if (agendamentoRepository.existsByCicloId(cicloId)) {
            throw new IllegalStateException(
                    "Os agendamentos deste ciclo já foram gerados!"
            );
        }

        List<ParticipanteModel> participantes =
                participanteRepository.findByCicloIdOrderByOrdemAsc(cicloId);

        if (participantes.isEmpty()) {
            throw new ResourceNotFoundException(
                    "O ciclo não possui participantes!"
            );
        }

        List<AgendamentoModel> agendamentos = new ArrayList<>();

        LocalDate data = ciclo.getDataInicio();
        LocalDate dataFim = ciclo.getDataFim();

        /*
         * Encontra a posição do primeiro responsável
         * dentro da lista de participantes.
         */
        int indiceParticipante = 0;

        for (int i = 0; i < participantes.size(); i++) {

            if (participantes.get(i)
                    .getPessoa()
                    .getId()
                    .equals(ciclo.getPrimeiroResponsavel().getId())) {

                indiceParticipante = i;
                break;
            }
        }

        while (!data.isAfter(dataFim)) {

            // Segunda-feira = COTA
            if (data.getDayOfWeek() == DayOfWeek.MONDAY) {

                AgendamentoModel agendamento = new AgendamentoModel();

                agendamento.setData(data);
                agendamento.setTipo(TipoAgendamento.COTA);
                agendamento.setStatus(StatusAgendamento.PENDENTE);
                agendamento.setCiclo(ciclo);
                agendamento.setParticipante(null);

                agendamentos.add(agendamento);
            }

            // Sexta-feira = PAGAMENTO
            if (data.getDayOfWeek() == DayOfWeek.FRIDAY) {

                AgendamentoModel agendamento = new AgendamentoModel();

                agendamento.setData(data);
                agendamento.setTipo(TipoAgendamento.PAGAMENTO);
                agendamento.setStatus(StatusAgendamento.PENDENTE);
                agendamento.setCiclo(ciclo);

                ParticipanteModel participante =
                        participantes.get(indiceParticipante);

                agendamento.setParticipante(participante);

                agendamentos.add(agendamento);

                indiceParticipante++;

                // Volta para o primeiro participante
                if (indiceParticipante >= participantes.size()) {
                    indiceParticipante = 0;
                }
            }

            data = data.plusDays(1);
        }

        return agendamentoRepository.saveAll(agendamentos);
    }


    public List<AgendamentoModel> listarPorCiclo(UUID cicloId) {

        cicloRepository.findById(cicloId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Ciclo não encontrado!"));

        return agendamentoRepository
                .findByCicloIdOrderByDataAsc(cicloId);
    }


    public Page<PagamentoHistoricoDTO> listarHistorico(UUID cicloId, String busca,
                                                       LocalDate inicio, LocalDate fim, int pagina) {
        Instant de = (inicio == null ? LocalDate.of(1, 1, 1) : inicio)
                .atStartOfDay(FUSO_PAGAMENTO).toInstant();
        Instant ate = (fim == null ? LocalDate.of(9999, 12, 31) : fim)
                .plusDays(1).atStartOfDay(FUSO_PAGAMENTO).toInstant();
        return agendamentoRepository.listarHistorico(
                cicloId, busca.strip(), inicio == null && fim == null, de, ate, PageRequest.of(pagina, 10));
    }

    @Transactional
    public AgendamentoModel marcarComoPago(UUID agendamentoId) {
        AgendamentoModel agendamento = bloquearAgendamento(agendamentoId);

        if (agendamento.getTipo() != TipoAgendamento.PAGAMENTO) {
            throw new IllegalStateException(
                    "Somente agendamentos de pagamento podem ser marcados como pagos!"
            );
        }

        if (agendamento.getStatus() == StatusAgendamento.PAGO) {
            return agendamento;
        }

        agendamento.setStatus(StatusAgendamento.PAGO);
        agendamento.setConfirmadoEm(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS));

        return agendamentoRepository.save(agendamento);
    }


    @Transactional
    public AgendamentoModel adiarAgendamento(UUID agendamentoId) {
        AgendamentoModel agendamento = bloquearAgendamento(agendamentoId);

        // Só pagamento pode ser adiado
        if (agendamento.getTipo() != TipoAgendamento.PAGAMENTO) {
            throw new IllegalStateException(
                    "Somente agendamentos de pagamento podem ser adiados!"
            );
        }

        // Só pagamento pendente pode ser adiado
        if (agendamento.getStatus() != StatusAgendamento.PENDENTE) {
            throw new IllegalStateException(
                    "Somente pagamentos pendentes podem ser adiados!"
            );
        }

        CicloModel ciclo = agendamento.getCiclo();

        LocalDate dataOriginal = agendamento.getData();

        /*
         * Próxima sexta-feira.
         */
        LocalDate novaData = dataOriginal.plusDays(1);

        while (novaData.getDayOfWeek() != DayOfWeek.FRIDAY) {
            novaData = novaData.plusDays(1);
        }

        /*
         * Busca todos os pagamentos a partir da próxima sexta,
         * do mais distante para o mais próximo.
         */
        List<AgendamentoModel> pagamentos =
                agendamentoRepository
                        .findByCicloIdAndTipoAndDataGreaterThanEqualOrderByDataDesc(
                                ciclo.getId(),
                                TipoAgendamento.PAGAMENTO,
                                novaData
                        );

        /*
         * Desloca cada pagamento uma sexta-feira para frente.
         */
        for (AgendamentoModel pagamento : pagamentos) {

            LocalDate novaDataPagamento =
                    pagamento.getData().plusDays(7);

            pagamento.setData(novaDataPagamento);
        }

        agendamentoRepository.saveAll(pagamentos);

        /*
         * Mantém o agendamento original como histórico.
         */
        agendamento.setStatus(StatusAgendamento.ADIADO);

        agendamentoRepository.save(agendamento);

        /*
         * Cria o novo pagamento para o mesmo participante
         * na próxima sexta-feira.
         */
        AgendamentoModel novoAgendamento = new AgendamentoModel();

        novoAgendamento.setData(novaData);
        novoAgendamento.setTipo(TipoAgendamento.PAGAMENTO);
        novoAgendamento.setStatus(StatusAgendamento.PENDENTE);
        novoAgendamento.setCiclo(ciclo);
        novoAgendamento.setParticipante(agendamento.getParticipante());

        return agendamentoRepository.save(novoAgendamento);
    }

    private AgendamentoModel bloquearAgendamento(UUID agendamentoId) {
        UUID cicloId = agendamentoRepository.buscarCicloId(agendamentoId)
                .orElseThrow(() -> new ResourceNotFoundException("Agendamento não encontrado!"));
        cicloRepository.buscarParaAtualizar(cicloId)
                .orElseThrow(() -> new ResourceNotFoundException("Ciclo não encontrado!"));
        return agendamentoRepository.buscarParaAtualizar(agendamentoId)
                .orElseThrow(() -> new ResourceNotFoundException("Agendamento não encontrado!"));
    }

    @Transactional(Transactional.TxType.MANDATORY)
    public void atualizarOrdemDosPagamentos(UUID cicloId, List<ParticipanteModel> participantes) {
        LocalDate hoje = LocalDate.now(FUSO_PAGAMENTO);
        Map<UUID, Integer> posicoes = new HashMap<>();
        for (int i = 0; i < participantes.size(); i++) {
            posicoes.put(participantes.get(i).getId(), i);
        }

        int proximo = 0;
        boolean remarcado = false;
        for (AgendamentoModel pagamento : agendamentoRepository
                .findByCicloIdAndTipoOrderByDataAscIdAsc(cicloId, TipoAgendamento.PAGAMENTO)) {
            if (pagamento.getStatus() == StatusAgendamento.ADIADO) {
                // O adiamento insere o mesmo responsável no próximo horário do rodízio.
                remarcado = true;
                continue;
            }

            if (remarcado || pagamento.getStatus() == StatusAgendamento.PAGO || pagamento.getData().isBefore(hoje)) {
                ParticipanteModel responsavel = pagamento.getParticipante();
                if (responsavel != null && posicoes.containsKey(responsavel.getId())) {
                    proximo = (posicoes.get(responsavel.getId()) + 1) % participantes.size();
                }
            } else {
                pagamento.setParticipante(participantes.get(proximo));
                proximo = (proximo + 1) % participantes.size();
            }
            remarcado = false;
        }
    }
}


