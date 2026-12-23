package pt.acv.adega.fichas;

import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Consumiveis destinados a um vinho: diz se o stock chega para as garrafas e
 * bag-in-box desse vinho que ainda faltam rotular (contentores e paletes com
 * stock e por rotular). Usa as mesmas contas da rotulagem: um rotulo, capsula
 * ou etiqueta por garrafa/box; caixas = garrafas / garrafas por caixa.
 */
@Service
public class CoberturaConsumivelService {

    /**
     * Resultado para a ficha. necessario == null quando nao se aplica ou nao
     * da para calcular (a nota explica porque).
     */
    public record Cobertura(String vinho, int garrafasPorRotular, int boxesPorRotular,
                            Integer necessario, int stock, String nota) {
        public boolean isCalculado() { return necessario != null; }
        public boolean isChega() { return necessario != null && stock >= necessario; }
        public int getFalta() { return necessario == null ? 0 : Math.max(0, necessario - stock); }
        public int getSobra() { return necessario == null ? 0 : Math.max(0, stock - necessario); }
        public int getPorRotular() { return garrafasPorRotular + boxesPorRotular; }
        // Getters ao estilo JavaBean, para as paginas Thymeleaf.
        public String getVinho() { return vinho; }
        public int getGarrafasPorRotular() { return garrafasPorRotular; }
        public int getBoxesPorRotular() { return boxesPorRotular; }
        public Integer getNecessario() { return necessario; }
        public int getStock() { return stock; }
        public String getNota() { return nota; }
    }

    private final ContentorGarrafasRepository garrafasRepo;
    private final ContentorBagInBoxRepository bibRepo;

    public CoberturaConsumivelService(ContentorGarrafasRepository garrafasRepo, ContentorBagInBoxRepository bibRepo) {
        this.garrafasRepo = garrafasRepo;
        this.bibRepo = bibRepo;
    }

    /** Cobertura de um consumivel, ou null se nao tiver vinho a que se destina. */
    public Cobertura calcular(Consumivel c) {
        return calcular(c, garrafasRepo.findAll(), bibRepo.findAll());
    }

    /** Para a lista: le os contentores uma vez so'. */
    public Map<Long, Cobertura> calcularTodos(List<Consumivel> consumiveis) {
        List<ContentorGarrafas> garrafas = garrafasRepo.findAll();
        List<ContentorBagInBox> paletes = bibRepo.findAll();
        Map<Long, Cobertura> out = new HashMap<>();
        for (Consumivel c : consumiveis) {
            Cobertura cb = calcular(c, garrafas, paletes);
            if (cb != null) out.put(c.getId(), cb);
        }
        return out;
    }

    private Cobertura calcular(Consumivel c, List<ContentorGarrafas> garrafas, List<ContentorBagInBox> paletes) {
        String vinho = c.getVinhoNome();
        if (vinho == null || vinho.isBlank()) return null;
        int g = 0;
        for (ContentorGarrafas ct : garrafas) {
            if (!ct.isRotulado() && ct.getGarrafasAtuais() > 0 && vinho.equals(ct.getVinhoNome())) g += ct.getGarrafasAtuais();
        }
        int b = 0;
        for (ContentorBagInBox p : paletes) {
            if (!p.isRotulado() && p.getUnidadesAtuais() > 0 && vinho.equals(p.getVinhoNome())) b += p.getUnidadesAtuais();
        }
        return switch (c.getTipo()) {
            case ROTULO, CAPSULA, ETIQUETA -> new Cobertura(vinho, g, b, g + b, c.getStock(),
                    "1 por garrafa / bag-in-box por rotular");
            case CAIXA -> {
                Integer porCaixa = c.getCapacidadeMl();
                if (porCaixa == null || porCaixa <= 0) {
                    yield new Cobertura(vinho, g, b, null, c.getStock(),
                            "Indique na ficha quantas garrafas leva cada caixa (capacidade) para se poder fazer a conta.");
                }
                yield new Cobertura(vinho, g, b, (g + porCaixa - 1) / porCaixa, c.getStock(),
                        porCaixa + " garrafas por caixa");
            }
            case GARRAFA, ROLHA -> new Cobertura(vinho, g, b, null, c.getStock(),
                    "Gasta-se no engarrafamento, não na rotulagem — não entra nesta conta.");
        };
    }
}
