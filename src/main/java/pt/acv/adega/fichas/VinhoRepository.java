package pt.acv.adega.fichas;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface VinhoRepository extends JpaRepository<Vinho, Long> {
    List<Vinho> findAllByOrderByNomeAscAnoDesc();
    Optional<Vinho> findFirstByDesignacaoIgnoreCase(String designacao);
}
