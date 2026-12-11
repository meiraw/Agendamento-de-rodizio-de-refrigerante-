package com.lacoca.lacoquinha.Repository;

import com.lacoca.lacoquinha.Enum.TipoAgendamento;
import com.lacoca.lacoquinha.Model.AgendamentoModel;
import com.lacoca.lacoquinha.DTO.ResponseDTO.PagamentoHistoricoDTO;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgendamentoRepository extends JpaRepository<AgendamentoModel, UUID> {
    @Query("select a.ciclo.id from AgendamentoModel a where a.id = :id")
    Optional<UUID> buscarCicloId(@Param("id") UUID id);

    List<AgendamentoModel> findByCicloIdAndTipoOrderByDataAscIdAsc(UUID cicloId, TipoAgendamento tipo);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AgendamentoModel a where a.id = :id")
    Optional<AgendamentoModel> buscarParaAtualizar(@Param("id") UUID id);

    @Query("""
            select new com.lacoca.lacoquinha.DTO.ResponseDTO.PagamentoHistoricoDTO(
                a.id, p.nome, p.apelido, a.confirmadoEm, c.nome)
            from AgendamentoModel a join a.ciclo c
            left join a.participante participante left join participante.pessoa p
            where a.tipo = PAGAMENTO and a.status = PAGO
                and c.id = coalesce(:cicloId, c.id)
                and (:busca = '' or locate(lower(:busca), lower(p.nome)) > 0
                    or locate(lower(:busca), lower(p.apelido)) > 0)
                and (:semPeriodo = true or (a.confirmadoEm >= :inicio and a.confirmadoEm < :fim))
            order by a.confirmadoEm desc nulls last, a.id desc
            """)
    Page<PagamentoHistoricoDTO> listarHistorico(
            @Param("cicloId") UUID cicloId, @Param("busca") String busca,
            @Param("semPeriodo") boolean semPeriodo, @Param("inicio") Instant inicio,
            @Param("fim") Instant fim, Pageable pagina
    );

    List<AgendamentoModel> findByCicloIdOrderByDataAsc(UUID cicloId);
    List<AgendamentoModel> findByCicloIdAndDataBetweenOrderByDataAsc(
            UUID cicloId,
            LocalDate inicio,
            LocalDate fim
    );
    boolean existsByCicloId(UUID cicloId);

    List<AgendamentoModel> findByCicloIdAndTipoAndDataGreaterThanEqualOrderByDataDesc(
            UUID cicloId,
            TipoAgendamento tipo,
            LocalDate data
    );

}
