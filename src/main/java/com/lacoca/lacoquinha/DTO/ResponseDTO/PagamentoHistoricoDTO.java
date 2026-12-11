package com.lacoca.lacoquinha.DTO.ResponseDTO;

import java.time.Instant;
import java.util.UUID;

public record PagamentoHistoricoDTO(
        UUID id, String nome, String apelido, Instant confirmadoEm, String ciclo
) {}
