package pt.acv.adega.fichas;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pt.acv.adega.planeamento.TipoVinho;

import java.util.List;

/**
 * Fichas → Vinhos. Ver e escolher e' para todos; criar, alterar e eliminar so'
 * o administrador (SecurityConfig), como nas castas.
 */
@Controller
@RequestMapping("/fichas/vinhos")
public class VinhoController {

    private final VinhoRepository repo;
    private final VinhoService service;

    public VinhoController(VinhoRepository repo, VinhoService service) {
        this.repo = repo;
        this.service = service;
    }

    @GetMapping
    public String listar(@RequestParam(required = false) Boolean porCompletar,
                         @RequestParam(required = false) TipoVinho tipo,
                         @RequestParam(required = false) Integer ano,
                         @RequestParam(required = false) String classificacao,
                         Model model) {
        List<Vinho> todos = repo.findAllByOrderByNomeAscAnoDesc();
        long nPorCompletar = todos.stream().filter(Vinho::isPorCompletar).count();
        List<Vinho> lista = todos.stream()
                .filter(v -> !Boolean.TRUE.equals(porCompletar) || v.isPorCompletar())
                .filter(v -> tipo == null || tipo == v.getTipo())
                .filter(v -> ano == null || ano.equals(v.getAno()))
                .filter(v -> classificacao == null || classificacao.isBlank()
                        || ("NENHUMA".equals(classificacao) ? v.getClassificacoes().isEmpty()
                            : v.getClassificacoes().stream().anyMatch(c -> c.name().equals(classificacao))))
                .toList();
        model.addAttribute("classificacoes", ClassificacaoVinho.values());
        model.addAttribute("fClassificacao", classificacao);
        model.addAttribute("nSemClassificacao", todos.stream().filter(v -> v.getClassificacoes().isEmpty()).count());
        model.addAttribute("vinhos", lista);
        model.addAttribute("nPorCompletar", nPorCompletar);
        model.addAttribute("fPorCompletar", Boolean.TRUE.equals(porCompletar));
        // Opcoes dos filtros: sempre da lista completa, para nao desaparecerem ao filtrar.
        model.addAttribute("tipos", TipoVinho.values());
        model.addAttribute("anos", todos.stream().map(Vinho::getAno).filter(java.util.Objects::nonNull)
                .distinct().sorted(java.util.Comparator.reverseOrder()).toList());
        model.addAttribute("fTipo", tipo);
        model.addAttribute("fAno", ano);
        model.addAttribute("totalGeral", todos.size());
        model.addAttribute("usos", service.usosPorVinho());
        return "fichas/vinhos/lista";
    }

    @GetMapping("/novo")
    public String novo(Model model) {
        model.addAttribute("vinho", new Vinho());
        model.addAttribute("tipos", TipoVinho.values());
        return "fichas/vinhos/form";
    }

    @GetMapping("/{id}/editar")
    public String editar(@PathVariable Long id, Model model, RedirectAttributes ra) {
        Vinho v = repo.findById(id).orElse(null);
        if (v == null) { ra.addFlashAttribute("erro", "Vinho não encontrado."); return "redirect:/fichas/vinhos"; }
        model.addAttribute("vinho", v);
        model.addAttribute("tipos", TipoVinho.values());
        model.addAttribute("usosDeste", service.usos(v.getDesignacao()));
        return "fichas/vinhos/form";
    }

    @PostMapping
    public String guardar(@Valid @ModelAttribute("vinho") Vinho v, BindingResult result,
                          Model model, RedirectAttributes ra) {
        if (v.getTipo() == null) result.rejectValue("tipo", "obrigatorio", "Escolha o tipo.");
        if (v.getErroClassificacao() != null) result.reject("classificacao", v.getErroClassificacao());
        if (v.getAno() == null) result.rejectValue("ano", "obrigatorio", "Indique o ano de produção.");
        else if (v.getAno() < 1900 || v.getAno() > 2100) result.rejectValue("ano", "invalido", "Ano inválido.");
        if (!result.hasErrors()) {
            try {
                int acertados = service.guardar(v);
                ra.addFlashAttribute("sucesso", "Vinho guardado: " + v.getCodigo() + " · " + v.getDesignacao()
                        + (acertados > 0 ? " · nome atualizado em " + acertados + " registos" : ""));
                return "redirect:/fichas/vinhos";
            } catch (IllegalArgumentException e) {
                result.reject("duplicado", e.getMessage());
            }
        }
        model.addAttribute("tipos", TipoVinho.values());
        if (v.getId() != null) {
            repo.findById(v.getId()).ifPresent(antigo -> model.addAttribute("usosDeste", service.usos(antigo.getDesignacao())));
        }
        return "fichas/vinhos/form";
    }

    // ----- Classificar varios vinhos de uma vez (so' o administrador) -----

    @GetMapping("/classificar")
    public String classificar(Model model) {
        List<Vinho> vinhos = repo.findAllByOrderByNomeAscAnoDesc();
        java.util.Map<Long, java.util.Set<String>> escolhas = new java.util.HashMap<>();
        for (Vinho v : vinhos) {
            java.util.Set<String> s = new java.util.HashSet<>();
            v.getClassificacoes().forEach(c -> s.add(c.name()));
            escolhas.put(v.getId(), s);
        }
        model.addAttribute("vinhos", vinhos);
        model.addAttribute("classificacoes", ClassificacaoVinho.values());
        model.addAttribute("escolhas", escolhas);
        model.addAttribute("erros", java.util.Map.of());
        return "fichas/vinhos/classificar";
    }

    /**
     * Grava a classificacao de todos os vinhos da tabela. Se alguma combinacao
     * nao for permitida, nao grava nada e mostra onde esta o problema.
     */
    @PostMapping("/classificar")
    @org.springframework.transaction.annotation.Transactional
    public String gravarClassificacao(@RequestParam java.util.Map<String, String> params, Model model,
                                      RedirectAttributes ra) {
        List<Vinho> vinhos = repo.findAllByOrderByNomeAscAnoDesc();
        java.util.Map<Long, java.util.Set<String>> escolhas = new java.util.HashMap<>();
        java.util.Map<Long, String> erros = new java.util.LinkedHashMap<>();
        for (Vinho v : vinhos) {
            java.util.EnumSet<ClassificacaoVinho> sel = java.util.EnumSet.noneOf(ClassificacaoVinho.class);
            java.util.Set<String> nomes = new java.util.HashSet<>();
            for (ClassificacaoVinho c : ClassificacaoVinho.values()) {
                if (params.containsKey("c_" + v.getId() + "_" + c.name())) { sel.add(c); nomes.add(c.name()); }
            }
            escolhas.put(v.getId(), nomes);
            String erro = ClassificacaoVinho.erro(sel);
            if (erro != null) erros.put(v.getId(), erro);
        }
        if (!erros.isEmpty()) {
            model.addAttribute("vinhos", vinhos);
            model.addAttribute("classificacoes", ClassificacaoVinho.values());
            model.addAttribute("escolhas", escolhas);
            model.addAttribute("erros", erros);
            return "fichas/vinhos/classificar";
        }
        int mudados = 0;
        for (Vinho v : vinhos) {
            java.util.Set<String> nomes = escolhas.get(v.getId());
            boolean mudou = false;
            for (ClassificacaoVinho c : ClassificacaoVinho.values()) {
                boolean novo = nomes.contains(c.name());
                if (v.tem(c) != novo) { v.definir(c, novo); mudou = true; }
            }
            if (mudou) { repo.save(v); mudados++; }
        }
        ra.addFlashAttribute("sucesso", "Classificação guardada (" + mudados + " vinho(s) alterado(s)).");
        return "redirect:/fichas/vinhos";
    }

    @PostMapping("/{id}/eliminar")
    public String eliminar(@PathVariable Long id, RedirectAttributes ra) {
        try {
            service.eliminar(id);
            ra.addFlashAttribute("sucesso", "Vinho eliminado.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("erro", e.getMessage());
        }
        return "redirect:/fichas/vinhos";
    }
}
