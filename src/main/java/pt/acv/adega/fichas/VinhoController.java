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
    public String listar(@RequestParam(required = false) Boolean porCompletar, Model model) {
        List<Vinho> todos = repo.findAllByOrderByNomeAscAnoDesc();
        long nPorCompletar = todos.stream().filter(Vinho::isPorCompletar).count();
        model.addAttribute("vinhos", Boolean.TRUE.equals(porCompletar)
                ? todos.stream().filter(Vinho::isPorCompletar).toList() : todos);
        model.addAttribute("nPorCompletar", nPorCompletar);
        model.addAttribute("fPorCompletar", Boolean.TRUE.equals(porCompletar));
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
