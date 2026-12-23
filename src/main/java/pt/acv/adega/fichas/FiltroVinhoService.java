package pt.acv.adega.fichas;

import org.springframework.stereotype.Service;
import org.springframework.ui.Model;
import pt.acv.adega.planeamento.TipoVinho;

import java.util.*;

/**
 * Filtros por vinho (tipo, ano e vinho, da tabela de vinhos) nas listas das
 * fichas: talhas, depositos, contentores, paletes e consumiveis. Cada lista
 * diz que vinho(s) cada registo tem; este servico diz se passa no filtro e
 * poe na pagina as opcoes e os valores escolhidos (fragments/filtros :: vinho).
 */
@Service
public class FiltroVinhoService {

    /** O filtro escolhido, com a tabela de vinhos ja' carregada. */
    public static final class Filtro {
        private final TipoVinho tipo;
        private final Integer ano;
        private final String vinho;
        private final Map<String, Vinho> porDesignacao;

        private Filtro(TipoVinho tipo, Integer ano, String vinho, Map<String, Vinho> porDesignacao) {
            this.tipo = tipo;
            this.ano = ano;
            this.vinho = vinho != null && !vinho.isBlank() ? vinho : null;
            this.porDesignacao = porDesignacao;
        }

        public boolean isAtivo() { return tipo != null || ano != null || vinho != null; }

        /** Passa se algum dos vinhos do registo cumprir os tres filtros. */
        public boolean aceita(Collection<String> vinhos) {
            if (!isAtivo()) return true;
            for (String nome : vinhos) {
                if (nome == null) continue;
                if (vinho != null && !vinho.equals(nome)) continue;
                Vinho v = porDesignacao.get(nome);
                if (tipo != null && (v == null || v.getTipo() != tipo)) continue;
                if (ano != null && (v == null || !ano.equals(v.getAno()))) continue;
                return true;
            }
            return false;
        }

        public boolean aceita(String vinho) {
            return aceita(vinho == null ? List.of() : List.of(vinho));
        }
    }

    private final VinhoRepository repo;

    public FiltroVinhoService(VinhoRepository repo) {
        this.repo = repo;
    }

    /** Cria o filtro e poe na pagina as opcoes (tipos, anos) e o que esta escolhido. */
    public Filtro preparar(TipoVinho tipo, Integer ano, String vinho, Model model) {
        List<Vinho> tabela = repo.findAllByOrderByNomeAscAnoDesc();
        Map<String, Vinho> porDesignacao = new HashMap<>();
        tabela.forEach(v -> porDesignacao.put(v.getDesignacao(), v));
        Filtro f = new Filtro(tipo, ano, vinho, porDesignacao);
        model.addAttribute("tiposVinho", TipoVinho.values());
        model.addAttribute("anosVinho", tabela.stream().map(Vinho::getAno).filter(Objects::nonNull)
                .distinct().sorted(Comparator.reverseOrder()).toList());
        model.addAttribute("fTipoVinho", tipo);
        model.addAttribute("fAnoVinho", ano);
        model.addAttribute("fVinho", f.vinho);
        model.addAttribute("filtroVinhoAtivo", f.isAtivo());
        return f;
    }
}
