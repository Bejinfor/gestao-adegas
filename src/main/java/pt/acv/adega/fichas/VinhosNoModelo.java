package pt.acv.adega.fichas;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;

/**
 * Poe a tabela de vinhos em todas as paginas, para o seletor de vinho
 * (fragments/vinho.html) funcionar em qualquer formulario sem cada
 * controlador ter de a carregar. E' uma tabela pequena.
 */
@ControllerAdvice
public class VinhosNoModelo {

    private final VinhoRepository repo;

    public VinhosNoModelo(VinhoRepository repo) {
        this.repo = repo;
    }

    @ModelAttribute("vinhosTabela")
    public List<Vinho> vinhosTabela() {
        return repo.findAllByOrderByNomeAscAnoDesc();
    }
}
