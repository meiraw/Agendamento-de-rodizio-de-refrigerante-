package com.lacoca.lacoquinha.Repository;

import com.lacoca.lacoquinha.Model.CicloModel;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface CicloRepository extends JpaRepository<CicloModel, UUID >{
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CicloModel c where c.id = :id")
    Optional<CicloModel> buscarParaAtualizar(@Param("id") UUID id);
}
