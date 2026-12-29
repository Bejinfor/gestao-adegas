package pt.acv.adega.fichas;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FormatoGarrafaRepository extends JpaRepository<FormatoGarrafa, Long> {
    List<FormatoGarrafa> findAllByOrderByNomeAsc();
    Optional<FormatoGarrafa> findFirstByNomeIgnoreCase(String nome);
}
