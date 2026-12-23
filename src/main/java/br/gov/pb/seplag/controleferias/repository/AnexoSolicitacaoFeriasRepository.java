package br.gov.pb.seplag.controleferias.repository;

import br.gov.pb.seplag.controleferias.domain.AnexoSolicitacaoFerias;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface AnexoSolicitacaoFeriasRepository extends JpaRepository<AnexoSolicitacaoFerias, Long> {

    Optional<AnexoSolicitacaoFerias> findBySolicitacaoFeriasId(Long solicitacaoFeriasId);
}
