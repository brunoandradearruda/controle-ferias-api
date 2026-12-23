package br.gov.pb.seplag.controleferias.repository;

import br.gov.pb.seplag.controleferias.domain.AuditoriaEvento;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AuditoriaEventoRepository extends JpaRepository<AuditoriaEvento, Long> {

    List<AuditoriaEvento> findAllByOrderByCriadoEmDesc(Pageable pageable);
}
