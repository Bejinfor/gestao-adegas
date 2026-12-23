package pt.acv.adega.web;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import pt.acv.adega.fichas.Vinho;
import pt.acv.adega.fichas.VinhoRepository;
import pt.acv.adega.planeamento.TipoVinho;
import pt.acv.adega.web.ExistenciasVinhoService.Linha;
import pt.acv.adega.web.ExistenciasVinhoService.Produto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * Listagens → Vinhos existentes: escolhe-se a data (hoje ou anterior), o
 * produto, a certificacao (granel e engarrafado), e o tipo, nome e ano do
 * vinho; mostra os recipientes onde o vinho esta (ou estava nessa data).
 */
@Controller
@RequestMapping("/listagens/vinhos")
public class VinhosExistentesController {

    private final ExistenciasVinhoService service;
    private final VinhoRepository vinhoRepo;

    public VinhosExistentesController(ExistenciasVinhoService service, VinhoRepository vinhoRepo) {
        this.service = service;
        this.vinhoRepo = vinhoRepo;
    }

    @GetMapping
    public String listar(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data,
                         @RequestParam(defaultValue = "GRANEL") Produto produto,
                         @RequestParam(defaultValue = "TODOS") String certificacao,
                         @RequestParam(required = false) TipoVinho tipo,
                         @RequestParam(required = false) String nome,
                         @RequestParam(required = false) Integer ano,
                         Model model) {
        LocalDate hoje = LocalDate.now();
        boolean passado = data != null && data.isBefore(hoje);
        boolean temCertificacao = produto == Produto.GRANEL || produto == Produto.ENGARRAFADO;

        List<Vinho> tabela = vinhoRepo.findAllByOrderByNomeAscAnoDesc();
        Map<String, Vinho> porDesignacao = new HashMap<>();
        tabela.forEach(v -> porDesignacao.put(v.getDesignacao(), v));

        String nomeFiltro = nome != null && !nome.isBlank() ? nome.trim() : null;
        List<Linha> linhas = new ArrayList<>();
        for (Linha l : service.listar(produto, passado ? data : null)) {
            if (temCertificacao && "SIM".equals(certificacao) && !l.certificado()) continue;
            if (temCertificacao && "NAO".equals(certificacao) && l.certificado()) continue;
            Vinho v = porDesignacao.get(l.vinho());
            if (tipo != null && (v == null || v.getTipo() != tipo)) continue;
            if (nomeFiltro != null && (v == null || !v.getNome().equalsIgnoreCase(nomeFiltro))) continue;
            if (ano != null && (v == null || !ano.equals(v.getAno()))) continue;
            linhas.add(l);
        }

        // Totais por vinho (e por unidade: no engarrafado ha garrafas e bag-in-box).
        Map<String, Map<String, BigDecimal>> porVinho = new LinkedHashMap<>();
        Map<String, BigDecimal> geral = new LinkedHashMap<>();
        for (Linha l : linhas) {
            porVinho.computeIfAbsent(l.vinho(), k -> new LinkedHashMap<>()).merge(l.unidade(), l.quantidade(), BigDecimal::add);
            geral.merge(l.unidade(), l.quantidade(), BigDecimal::add);
        }
        Map<String, String> totaisPorVinho = new LinkedHashMap<>();
        porVinho.forEach((v, t) -> totaisPorVinho.put(v, texto(t)));

        model.addAttribute("linhas", linhas);
        model.addAttribute("totaisPorVinho", totaisPorVinho);
        model.addAttribute("totalGeral", texto(geral));
        model.addAttribute("rotulos", rotulos(tabela));
        model.addAttribute("produtos", Produto.values());
        model.addAttribute("tipos", TipoVinho.values());
        model.addAttribute("nomes", tabela.stream().map(Vinho::getNome).distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList());
        model.addAttribute("anos", tabela.stream().map(Vinho::getAno).filter(Objects::nonNull).distinct()
                .sorted(Comparator.reverseOrder()).toList());
        model.addAttribute("fData", passado ? data : null);
        model.addAttribute("fProduto", produto);
        model.addAttribute("fCertificacao", certificacao);
        model.addAttribute("fTipo", tipo);
        model.addAttribute("fNome", nomeFiltro);
        model.addAttribute("fAno", ano);
        model.addAttribute("passado", passado);
        model.addAttribute("temCertificacao", temCertificacao);
        model.addAttribute("hoje", hoje);
        return "listagens/vinhos";
    }

    private static Map<String, String> rotulos(List<Vinho> tabela) {
        Map<String, String> out = new HashMap<>();
        tabela.forEach(v -> out.put(v.getDesignacao(), v.getRotulo()));
        return out;
    }

    private static String texto(Map<String, BigDecimal> porUnidade) {
        StringJoiner j = new StringJoiner(" + ");
        porUnidade.forEach((u, q) -> j.add(q.stripTrailingZeros().toPlainString() + " " + u));
        return j.length() == 0 ? "—" : j.toString();
    }
}
