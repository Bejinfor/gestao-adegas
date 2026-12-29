package pt.acv.adega.fichas;

import jakarta.validation.Valid;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pt.acv.adega.common.CodigoService;

/**
 * Fichas → Formatos de garrafa. Ver e' para todos; criar, alterar e eliminar
 * so' o administrador (SecurityConfig). Ao arrancar, garante a Bordalesa e a
 * Borgonhesa (os dois formatos que existiam fixos) e liga-os aos contentores.
 */
@Controller
@RequestMapping("/fichas/formatos-garrafa")
public class FormatoGarrafaController implements CommandLineRunner {

    private final FormatoGarrafaRepository repo;
    private final ContentorGarrafasRepository contentorRepo;
    private final CodigoService codigoService;

    public FormatoGarrafaController(FormatoGarrafaRepository repo, ContentorGarrafasRepository contentorRepo,
                                    CodigoService codigoService) {
        this.repo = repo;
        this.contentorRepo = contentorRepo;
        this.codigoService = codigoService;
    }

    @GetMapping
    public String listar(Model model) {
        var formatos = repo.findAllByOrderByNomeAsc();
        java.util.Map<Long, Long> usos = new java.util.HashMap<>();
        for (ContentorGarrafas c : contentorRepo.findAll()) {
            if (c.getFormato() != null) usos.merge(c.getFormato().getId(), 1L, Long::sum);
        }
        model.addAttribute("formatos", formatos);
        model.addAttribute("usos", usos);
        return "fichas/formatos/lista";
    }

    @GetMapping("/novo")
    public String novo(Model model) {
        FormatoGarrafa f = new FormatoGarrafa();
        f.setCapacidadeMl(750);
        model.addAttribute("formato", f);
        return "fichas/formatos/form";
    }

    @GetMapping("/{id}/editar")
    public String editar(@PathVariable Long id, Model model, RedirectAttributes ra) {
        FormatoGarrafa f = repo.findById(id).orElse(null);
        if (f == null) { ra.addFlashAttribute("erro", "Formato não encontrado."); return "redirect:/fichas/formatos-garrafa"; }
        model.addAttribute("formato", f);
        return "fichas/formatos/form";
    }

    @PostMapping
    public String guardar(@Valid @ModelAttribute("formato") FormatoGarrafa f, BindingResult result, RedirectAttributes ra) {
        if (f.getNome() != null) {
            f.setNome(f.getNome().trim());
            repo.findFirstByNomeIgnoreCase(f.getNome()).ifPresent(outro -> {
                if (!outro.getId().equals(f.getId())) result.rejectValue("nome", "duplicado", "Já existe um formato com este nome.");
            });
        }
        if (result.hasErrors()) return "fichas/formatos/form";
        if (f.getId() == null) f.setCodigo(codigoService.proximoCodigo(FormatoGarrafa.PREFIXO));
        repo.save(f);
        ra.addFlashAttribute("sucesso", "Formato guardado: " + f.getCodigo() + " · " + f.getNome());
        return "redirect:/fichas/formatos-garrafa";
    }

    @PostMapping("/{id}/eliminar")
    public String eliminar(@PathVariable Long id, RedirectAttributes ra) {
        long emUso = contentorRepo.findAll().stream()
                .filter(c -> c.getFormato() != null && c.getFormato().getId().equals(id)).count();
        if (emUso > 0) {
            ra.addFlashAttribute("erro", "Este formato está a ser usado em " + emUso + " contentor(es) e não pode ser eliminado.");
        } else {
            repo.deleteById(id);
            ra.addFlashAttribute("sucesso", "Formato eliminado.");
        }
        return "redirect:/fichas/formatos-garrafa";
    }

    /** Os dois formatos que existiam fixos passam a fichas; os contentores ficam ligados a eles. */
    @Override
    @Transactional
    public void run(String... args) {
        for (TipoGarrafa t : TipoGarrafa.values()) {
            if (repo.findFirstByNomeIgnoreCase(t.getDescricao()).isEmpty()) {
                FormatoGarrafa f = new FormatoGarrafa();
                f.setCodigo(codigoService.proximoCodigo(FormatoGarrafa.PREFIXO));
                f.setNome(t.getDescricao());
                f.setCapacidadeMl(750);
                f.setMaximoGarrafas(t.getMaximoGarrafas());
                repo.save(f);
            }
        }
        for (ContentorGarrafas c : contentorRepo.findAll()) {
            if (c.getFormato() == null && c.getTipoGarrafa() != null) {
                repo.findFirstByNomeIgnoreCase(c.getTipoGarrafa().getDescricao()).ifPresent(f -> {
                    c.setFormato(f);
                    contentorRepo.save(c);
                });
            }
        }
    }
}
