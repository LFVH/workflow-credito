package br.com.luiz.workflow.adapters.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ContratoJpaRepository extends JpaRepository<ContratoEntity, UUID> {

    Optional<ContratoEntity> findByPropostaId(UUID propostaId);

    List<ContratoEntity> findByPropostaIdIn(Collection<UUID> propostaIds);
}
