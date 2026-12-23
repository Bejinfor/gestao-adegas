package pt.acv.adega.fichas;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pt.acv.adega.common.CodigoService;
import pt.acv.adega.produtos.EstadoMosto;
import pt.acv.adega.produtos.Mosto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/fichas/depositos")
public class DepositoController {

    private final DepositoRepository repo;
    private final AdegaRepository adegaRepo;
    private final ArmazemRepository armazemRepo;
    private final CodigoService codigoService;
    private final pt.acv.adega.produtos.MostoRepository mostoRepo;
    private final pt.acv.adega.movimentos.EtiquetaService etiquetas;
    private final FiltroVinhoService filtroVinho;

    public DepositoController(DepositoRepository repo, AdegaRepository adegaRepo, ArmazemRepository armazemRepo,
                              CodigoService codigoService, pt.acv.adega.produtos.MostoRepository mostoRepo,
                              pt.acv.adega.movimentos.EtiquetaService etiquetas, FiltroVinhoService filtroVinho) {
        this.repo = repo;
        this.adegaRepo = adegaRepo;
        this.armazemRepo = armazemRepo;
        this.codigoService = codigoService;
        this.mostoRepo = mostoRepo;
        this.etiquetas = etiquetas;
        this.filtroVinho = filtroVinho;
    }

    @GetMapping("/{id}/etiqueta")
    public String etiqueta(@PathVariable Long id, Model model, RedirectAttributes ra) {
        Deposito d = repo.findById(id).orElse(null);
        if (d == null) { ra.addFlashAttribute("erro", "Deposito nao encontrado."); return "redirect:/fichas/depositos"; }
        List<String[]> linhas = new ArrayList<>();
        linhas.add(new String[]{"Local", d.getLocalizacao()});
        if (d.getTipo() != null && !d.getTipo().isBlank()) linhas.add(new String[]{"Tipo", d.getTipo()});
        linhas.add(new String[]{"Capacidade", pt.acv.adega.movimentos.EtiquetaService.qtd(d.getCapacidadeLitros(), "L")});
        linhas.add(new String[]{"Volume atual", pt.acv.adega.movimentos.EtiquetaService.qtd(d.getVolumeAtualLitros(), "L")});
        linhas.add(new String[]{"Propriedade", d.getPropriedade().getDescricao()});
        model.addAttribute("tipo", "Depósito");
        model.addAttribute("codigo", d.getCodigo());
        model.addAttribute("identificacao", d.getIdentificacao());
        model.addAttribute("linhas", linhas);
        model.addAttribute("conteudo", pt.acv.adega.movimentos.EtiquetaService.conteudo(mostoRepo.findByDepositoId(id)));
        model.addAttribute("apto", false);
        // Depositos: o ano civil, de 1 de janeiro a 31 de dezembro.
        etiquetas.preencher(model, pt.acv.adega.movimentos.TipoAlvo.DEPOSITO, id, etiquetas.anoCivil());
        return "fichas/etiqueta";
    }

    @GetMapping
    public String listar(@RequestParam(required = false) pt.acv.adega.planeamento.TipoVinho tipoVinho,
                         @RequestParam(required = false) Integer anoVinho,
                         @RequestParam(required = false) String vinho,
                         Model model) {
        List<Deposito> todos = repo.findAllByOrderByIdentificacaoAsc();
        FiltroVinhoService.Filtro filtro = filtroVinho.preparar(tipoVinho, anoVinho, vinho, model);
        // O que está dentro de cada um, com o nome do vinho à frente.
        Map<Long, String> conteudoResumo = new LinkedHashMap<>();
        List<Deposito> depositos = new ArrayList<>();
        for (Deposito d : todos) {
            List<Mosto> dentro = mostoRepo.findByDepositoId(d.getId());
            List<String> vinhos = new ArrayList<>();
            for (Mosto m : dentro) if (m.getLitros() != null && m.getLitros().signum() > 0) vinhos.add(m.getVinhoNome());
            if (!filtro.aceita(vinhos)) continue;
            depositos.add(d);
            if (!dentro.isEmpty()) conteudoResumo.put(d.getId(), resumir(dentro));
        }
        model.addAttribute("depositos", depositos);
        model.addAttribute("totalGeral", todos.size());
        model.addAttribute("totalFiltrado", depositos.size());
        model.addAttribute("conteudoResumo", conteudoResumo);
        return "fichas/depositos/lista";
    }

    /** Texto curto do que esta dentro, com o NOME DO VINHO a' frente. */
    private String resumir(List<Mosto> dentro) {
        List<String> partes = new ArrayList<>();
        for (Mosto m : dentro) {
            String lit = m.getLitros() == null ? "0" : m.getLitros().toPlainString();
            String castas = m.getCastasDescricao();
            String nome = m.getVinhoNome() != null && !m.getVinhoNome().isBlank()
                    ? m.getVinhoNome() : "(vinho sem nome)";
            partes.add(nome + " — " + lit + " L · " + m.getEstado().getDescricao()
                    + (castas != null && !"—".equals(castas) ? " (" + castas + ")" : "")
                    + (m.getCertificacaoTexto() != null ? " · " + m.getCertificacaoTexto() : ""));
        }
        return String.join(" · ", partes);
    }

    @GetMapping("/novo")
    public String novo(Model model) {
        model.addAttribute("deposito", new Deposito());
        preencherOpcoes(model);
        return "fichas/depositos/form";
    }

    @GetMapping("/{id}/editar")
    public String editar(@PathVariable Long id, Model model, RedirectAttributes ra) {
        Deposito d = repo.findById(id).orElse(null);
        if (d == null) {
            ra.addFlashAttribute("erro", "Deposito nao encontrado.");
            return "redirect:/fichas/depositos";
        }
        model.addAttribute("deposito", d);
        preencherOpcoes(model);
        // O que já lá está — para o formulário não pedir o vinho outra vez.
        model.addAttribute("conteudo", mostoRepo.findByDepositoId(id));
        return "fichas/depositos/form";
    }

    @PostMapping
    public String guardar(@Valid @ModelAttribute("deposito") Deposito d, BindingResult result,
                          @RequestParam(value = "localTipo", required = false) String localTipo,
                          @RequestParam(value = "vinhoNome", required = false) String vinhoNome,
                          @RequestParam(value = "estadoConteudo", required = false) EstadoMosto estadoConteudo,
                          Model model, RedirectAttributes ra) {
        // O depósito fica numa adega OU num armazém — limpa o lado não escolhido.
        if ("ARMAZEM".equals(localTipo)) d.setAdega(null); else d.setArmazem(null);
        if (result.hasErrors()) {
            preencherOpcoes(model);
            return "fichas/depositos/form";
        }
        if (d.getId() == null) {
            d.setCodigo(codigoService.proximoCodigo(Deposito.PREFIXO));
        }
        repo.save(d);
        String extra = registarConteudoInicial(d, vinhoNome, estadoConteudo);
        ra.addFlashAttribute("sucesso", "Deposito guardado: " + d.getCodigo() + extra);
        return "redirect:/fichas/depositos";
    }

    /**
     * Stock inicial: se o deposito ja vem com litros e ainda nao tem nenhum
     * mosto/vinho registado, cria a ficha do produto que la esta. E o mesmo
     * que a talha faz ao "inserir conteudo" - sem isto os litros existiam mas
     * o vinho nao aparecia em lado nenhum.
     */
    private String registarConteudoInicial(Deposito d, String vinhoNome, EstadoMosto estado) {
        BigDecimal litros = d.getVolumeAtualLitros();
        if (litros == null || litros.signum() <= 0) return "";
        if (!mostoRepo.findByDepositoId(d.getId()).isEmpty()) return "";
        if (vinhoNome == null || vinhoNome.isBlank()) return "";

        Mosto m = new Mosto();
        m.setCodigo(codigoService.proximoCodigo(Mosto.PREFIXO));
        m.setLitros(litros);
        m.setEstado(estado != null ? estado : EstadoMosto.VINHO_GRANEL);
        m.setVinhoNome(vinhoNome.trim());
        m.setDeposito(d);
        m.setDataProducao(LocalDateTime.now());
        m.setOrigemDescricao("Stock inicial do depósito " + d.getIdentificacao());
        mostoRepo.save(m);
        return " · conteúdo registado: " + m.getCodigo() + " (" + vinhoNome.trim() + ", " + litros.toPlainString() + " L)";
    }

    @PostMapping("/{id}/eliminar")
    public String eliminar(@PathVariable Long id, RedirectAttributes ra) {
        repo.deleteById(id);
        ra.addFlashAttribute("sucesso", "Deposito eliminado.");
        return "redirect:/fichas/depositos";
    }

    private void preencherOpcoes(Model model) {
        model.addAttribute("adegas", adegaRepo.findAllByOrderByNomeAsc());
        model.addAttribute("armazens", armazemRepo.findAllByOrderByNomeAsc());
        model.addAttribute("propriedades", Propriedade.values());
        model.addAttribute("estados", EstadoMosto.values());
    }
}
