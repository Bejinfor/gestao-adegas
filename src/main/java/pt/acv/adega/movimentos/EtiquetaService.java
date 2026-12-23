package pt.acv.adega.movimentos;

import org.springframework.stereotype.Service;
import org.springframework.ui.Model;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Historico que aparece dentro das etiquetas (9 x 7 cm). Cada etiqueta mostra
 * so os movimentos de um periodo: o ano civil (depositos, contentores,
 * paletes) ou a campanha de 1 de julho a 30 de junho (talhas). Os mais
 * recentes primeiro; os que nao cabem ficam contados numa linha.
 */
@Service
public class EtiquetaService {

    /** Quantos movimentos cabem na etiqueta. */
    static final int MAXIMO = 5;

    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public record Periodo(LocalDate inicio, LocalDate fim) {
        public String texto() { return inicio.format(DATA) + " a " + fim.format(DATA); }
        boolean contem(LocalDate d) { return d != null && !d.isBefore(inicio) && !d.isAfter(fim); }
    }

    private final MovimentoStockRepository repo;

    public EtiquetaService(MovimentoStockRepository repo) {
        this.repo = repo;
    }

    /** De 1 de janeiro a 31 de dezembro do ano corrente. */
    public Periodo anoCivil() {
        int ano = LocalDate.now().getYear();
        return new Periodo(LocalDate.of(ano, 1, 1), LocalDate.of(ano, 12, 31));
    }

    /**
     * Campanha das talhas: de 1 de julho a 30 de junho do ano seguinte. E' a
     * campanha em curso — em marco de 2027 ainda e' a de 2026/2027.
     */
    public Periodo campanha() {
        LocalDate hoje = LocalDate.now();
        int inicio = hoje.getMonthValue() >= 7 ? hoje.getYear() : hoje.getYear() - 1;
        return new Periodo(LocalDate.of(inicio, 7, 1), LocalDate.of(inicio + 1, 6, 30));
    }

    // ----- formatacao comum das linhas das etiquetas -----

    /** Numero sem zeros a mais ("1200.00" -> "1200"); "—" se vazio. */
    public static String num(java.math.BigDecimal v) {
        return v == null ? "—" : v.stripTrailingZeros().toPlainString();
    }

    public static String qtd(java.math.BigDecimal v, String unidade) {
        return v == null ? "—" : num(v) + " " + unidade;
    }

    /** O que esta hoje no recipiente: "Talha Branco 700 L (em fermentacao) · ...", ou null se vazio. */
    public static String conteudo(List<pt.acv.adega.produtos.Mosto> fichas) {
        List<String> partes = new ArrayList<>();
        for (pt.acv.adega.produtos.Mosto m : fichas) {
            if (m.getLitros() == null || m.getLitros().signum() <= 0) continue;
            String nome = m.getVinhoNome() != null && !m.getVinhoNome().isBlank() ? m.getVinhoNome() : m.getCodigo();
            partes.add(nome + " " + qtd(m.getLitros(), "L") + " (" + m.getEstado().getDescricao().toLowerCase()
                    + (m.getCertificacaoTexto() != null ? ", " + m.getCertificacaoTexto() : "") + ")");
        }
        return partes.isEmpty() ? null : String.join(" · ", partes);
    }

    /** Poe na pagina o periodo, os movimentos que cabem e quantos ficaram de fora. */
    public void preencher(Model model, TipoAlvo tipo, Long id, Periodo periodo) {
        List<MovimentoStock> doPeriodo = new ArrayList<>();
        for (MovimentoStock m : repo.findByTipoAlvoAndAlvoIdOrderByDataHoraDesc(tipo, id)) {
            if (m.getDataHora() != null && periodo.contem(m.getDataHora().toLocalDate())) doPeriodo.add(m);
        }
        model.addAttribute("periodo", periodo.texto());
        model.addAttribute("movimentos", doPeriodo.subList(0, Math.min(MAXIMO, doPeriodo.size())));
        model.addAttribute("movimentosForaTotal", Math.max(0, doPeriodo.size() - MAXIMO));
    }
}
