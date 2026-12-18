package pt.acv.adega.movimentos;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pt.acv.adega.fichas.ContentorBagInBox;
import pt.acv.adega.fichas.ContentorBagInBoxRepository;
import pt.acv.adega.fichas.ContentorGarrafas;
import pt.acv.adega.fichas.ContentorGarrafasRepository;
import pt.acv.adega.fichas.Deposito;
import pt.acv.adega.fichas.DepositoRepository;
import pt.acv.adega.fichas.Talha;
import pt.acv.adega.fichas.TalhaRepository;
import pt.acv.adega.produtos.MostoRepository;

import java.math.BigDecimal;

/**
 * Formulario de correcao de volume de uma talha ou deposito, e das garrafas /
 * unidades de um contentor ou palete bag-in-box. O historico fica no livro de
 * movimentos da ficha (origem "Correção de volume").
 */
@Controller
@RequestMapping("/movimentos/correcao")
public class CorrecaoVolumeController {

    private final CorrecaoVolumeService service;
    private final TalhaRepository talhaRepo;
    private final DepositoRepository depositoRepo;
    private final MostoRepository mostoRepo;
    private final MovimentoStockRepository movRepo;
    private final ContentorGarrafasRepository contentorRepo;
    private final ContentorBagInBoxRepository bibRepo;

    public CorrecaoVolumeController(CorrecaoVolumeService service, TalhaRepository talhaRepo,
                                    DepositoRepository depositoRepo, MostoRepository mostoRepo,
                                    MovimentoStockRepository movRepo, ContentorGarrafasRepository contentorRepo,
                                    ContentorBagInBoxRepository bibRepo) {
        this.service = service;
        this.talhaRepo = talhaRepo;
        this.depositoRepo = depositoRepo;
        this.mostoRepo = mostoRepo;
        this.movRepo = movRepo;
        this.contentorRepo = contentorRepo;
        this.bibRepo = bibRepo;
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
        } else if (tipo == TipoAlvo.CONTENTOR_GARRAFAS) {
            ContentorGarrafas c = contentorRepo.findById(id).orElse(null);
            if (c == null) { ra.addFlashAttribute("erro", "Contentor não encontrado."); return "redirect:/fichas/contentores"; }
            preencher(model, tipo, id, "Contentor " + c.getNome(), c.getLocalizacao(),
                    BigDecimal.valueOf(c.getGarrafasAtuais()),
                    c.getCapacidadeGarrafas() > 0 ? BigDecimal.valueOf(c.getCapacidadeGarrafas()) : null);
            model.addAttribute("vinho", c.getVinhoNome());
        } else if (tipo == TipoAlvo.PALETE_BIB) {
            ContentorBagInBox c = bibRepo.findById(id).orElse(null);
            if (c == null) { ra.addFlashAttribute("erro", "Palete não encontrada."); return "redirect:/fichas/bag-in-box"; }
            preencher(model, tipo, id, "Palete " + c.getNome(), c.getLocalizacao(),
                    BigDecimal.valueOf(c.getUnidadesAtuais()),
                    c.getCapacidadeUnidades() > 0 ? BigDecimal.valueOf(c.getCapacidadeUnidades()) : null);
            model.addAttribute("vinho", c.getVinhoNome());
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
            String feito = switch (tipo) {
                case TALHA -> service.corrigirTalha(id, volumeNovo, motivo);
                case DEPOSITO -> service.corrigirDeposito(id, volumeNovo, motivo);
                case CONTENTOR_GARRAFAS -> service.corrigirContentor(id, volumeNovo, motivo);
                case PALETE_BIB -> service.corrigirPalete(id, volumeNovo, motivo);
                default -> throw new IllegalArgumentException("Esta ficha não tem correção de quantidade.");
            };
            ra.addFlashAttribute("sucesso", "Quantidade corrigida — " + feito + ". Ficou registado no histórico.");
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
        model.addAttribute("unidade", tipo.getUnidade());
        model.addAttribute("inteiro", tipo == TipoAlvo.CONTENTOR_GARRAFAS || tipo == TipoAlvo.PALETE_BIB);
        model.addAttribute("voltarUrl", switch (tipo) {
            case TALHA -> "/fichas/talhas/" + id;
            case CONTENTOR_GARRAFAS -> "/fichas/contentores";
            case PALETE_BIB -> "/fichas/bag-in-box";
            default -> "/fichas/depositos";
        });
    }
}
