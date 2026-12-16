package pt.acv.adega.movimentos;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pt.acv.adega.fichas.Deposito;
import pt.acv.adega.fichas.DepositoRepository;
import pt.acv.adega.fichas.Talha;
import pt.acv.adega.fichas.TalhaRepository;
import pt.acv.adega.produtos.MostoRepository;

import java.math.BigDecimal;

/**
 * Formulario de correcao de volume de uma talha ou deposito. O historico fica
 * no livro de movimentos da ficha (origem "Correção de volume").
 */
@Controller
@RequestMapping("/movimentos/correcao")
public class CorrecaoVolumeController {

    private final CorrecaoVolumeService service;
    private final TalhaRepository talhaRepo;
    private final DepositoRepository depositoRepo;
    private final MostoRepository mostoRepo;
    private final MovimentoStockRepository movRepo;

    public CorrecaoVolumeController(CorrecaoVolumeService service, TalhaRepository talhaRepo,
                                    DepositoRepository depositoRepo, MostoRepository mostoRepo,
                                    MovimentoStockRepository movRepo) {
        this.service = service;
        this.talhaRepo = talhaRepo;
        this.depositoRepo = depositoRepo;
        this.mostoRepo = mostoRepo;
        this.movRepo = movRepo;
    }

    @GetMapping("/{tipo}/{id}")
    public String form(@PathVariable TipoAlvo tipo, @PathVariable Long id, Model model, RedirectAttributes ra) {
        if (tipo == TipoAlvo.TALHA) {
            Talha t = talhaRepo.findById(id).orElse(null);
            if (t == null) { ra.addFlashAttribute("erro", "Talha não encontrada."); return "redirect:/fichas/talhas"; }
            preencher(model, tipo, id, "Talha " + t.getIdentificacao(),
                    t.getAdega() != null ? "Adega " + t.getAdega().getNome() : "sem adega",
                    t.getVolumeAtualLitros(), t.getCapacidadeLitros());
            model.addAttribute("conteudos", mostoRepo.findByTalhaId(id));
        } else if (tipo == TipoAlvo.DEPOSITO) {
            Deposito d = depositoRepo.findById(id).orElse(null);
            if (d == null) { ra.addFlashAttribute("erro", "Depósito não encontrado."); return "redirect:/fichas/depositos"; }
            preencher(model, tipo, id, "Depósito " + d.getIdentificacao(), d.getLocalizacao(),
                    d.getVolumeAtualLitros(), d.getCapacidadeLitros());
            model.addAttribute("conteudos", mostoRepo.findByDepositoId(id));
        } else {
            return "redirect:/movimentos";
        }
        model.addAttribute("correcoes", movRepo.findByTipoAlvoAndAlvoIdOrderByDataHoraDesc(tipo, id).stream()
                .filter(m -> CorrecaoVolumeService.ORIGEM.equals(m.getOrigem())).toList());
        return "movimentos/correcao";
    }

    @PostMapping("/{tipo}/{id}")
    public String corrigir(@PathVariable TipoAlvo tipo, @PathVariable Long id,
                           @RequestParam(required = false) BigDecimal volumeNovo,
                           @RequestParam(required = false) String motivo,
                           RedirectAttributes ra) {
        String voltar = "redirect:/movimentos/correcao/" + tipo.name() + "/" + id;
        try {
            String feito = tipo == TipoAlvo.TALHA
                    ? service.corrigirTalha(id, volumeNovo, motivo)
                    : service.corrigirDeposito(id, volumeNovo, motivo);
            ra.addFlashAttribute("sucesso", "Volume corrigido — " + feito + ". Ficou registado no histórico.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("erro", e.getMessage());
        }
        return voltar;
    }

    private void preencher(Model model, TipoAlvo tipo, Long id, String nome, String local,
                           BigDecimal volume, BigDecimal capacidade) {
        BigDecimal v = volume == null ? BigDecimal.ZERO : volume;
        model.addAttribute("tipo", tipo);
        model.addAttribute("id", id);
        model.addAttribute("nome", nome);
        model.addAttribute("local", local);
        model.addAttribute("volume", v);
        model.addAttribute("capacidade", capacidade);
        model.addAttribute("excesso", capacidade != null && v.compareTo(capacidade) > 0 ? v.subtract(capacidade) : null);
        model.addAttribute("voltarUrl", tipo == TipoAlvo.TALHA ? "/fichas/talhas/" + id : "/fichas/depositos");
    }
}
