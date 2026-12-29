package pt.acv.adega.web;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.acv.adega.fichas.*;
import pt.acv.adega.processos.EstadoProcesso;
import pt.acv.adega.processos.certificacao.ProcessoCertificacao;
import pt.acv.adega.processos.certificacao.ProcessoCertificacaoRepository;
import pt.acv.adega.processos.certificacao.ResultadoCertificacao;
import pt.acv.adega.produtos.Mosto;
import pt.acv.adega.produtos.MostoRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Listagem de controlo das certificacoes (Listagens → Certificações): por
 * cada certificacao aprovada, os litros certificados e a quantas garrafas de
 * 0,75 L correspondem, os contentores com esse vinho, e os rotulos/etiquetas
 * disponiveis — incluindo os de outro nome ligados a esse vinho (campo
 * "vinho original" do consumivel, ex. white label) — com o que falta ou sobra.
 */
@Service
public class CertificacoesListagemService {

    /** Litros de uma garrafa, para a conta das garrafas. */
    static final BigDecimal LITROS_POR_GARRAFA = new BigDecimal("0.75");

    public record Contentor(String nome, String codigo, String local, int garrafas, boolean desta) {
        public String getNome() { return nome; }
        public String getCodigo() { return codigo; }
        public String getLocal() { return local; }
        public int getGarrafas() { return garrafas; }
        public boolean isDesta() { return desta; }
    }

    public record Consumo(String descricao, String codigo, String vinho, int stock) {
        public String getDescricao() { return descricao; }
        public String getCodigo() { return codigo; }
        public String getVinho() { return vinho; }
        public int getStock() { return stock; }
    }

    public record Linha(ProcessoCertificacao cert, List<String> vinhos, BigDecimal litros, Integer garrafas,
                        List<Contentor> contentores, List<Consumo> rotulos, List<Consumo> etiquetas) {
        public ProcessoCertificacao getCert() { return cert; }
        public List<String> getVinhos() { return vinhos; }
        public BigDecimal getLitros() { return litros; }
        public Integer getGarrafas() { return garrafas; }
        public List<Contentor> getContentores() { return contentores; }
        public List<Consumo> getRotulos() { return rotulos; }
        public List<Consumo> getEtiquetas() { return etiquetas; }
        public int getGarrafasNosContentores() { return contentores.stream().mapToInt(Contentor::garrafas).sum(); }
        public int getRotulosStock() { return rotulos.stream().mapToInt(Consumo::stock).sum(); }
        public int getEtiquetasStock() { return etiquetas.stream().mapToInt(Consumo::stock).sum(); }
        /** Positivo = sobram; negativo = faltam; null = sem litros para fazer a conta. */
        public Integer getRotulosDiferenca() { return garrafas == null ? null : getRotulosStock() - garrafas; }
        public Integer getEtiquetasDiferenca() { return garrafas == null ? null : getEtiquetasStock() - garrafas; }
    }

    private final ProcessoCertificacaoRepository certRepo;
    private final MostoRepository mostoRepo;
    private final ContentorGarrafasRepository garrafasRepo;
    private final ContentorBagInBoxRepository bibRepo;
    private final ConsumivelRepository consumivelRepo;

    public CertificacoesListagemService(ProcessoCertificacaoRepository certRepo, MostoRepository mostoRepo,
                                        ContentorGarrafasRepository garrafasRepo, ContentorBagInBoxRepository bibRepo,
                                        ConsumivelRepository consumivelRepo) {
        this.certRepo = certRepo;
        this.mostoRepo = mostoRepo;
        this.garrafasRepo = garrafasRepo;
        this.bibRepo = bibRepo;
        this.consumivelRepo = consumivelRepo;
    }

    @Transactional(readOnly = true)
    public List<Linha> listar() {
        List<ContentorGarrafas> contentores = garrafasRepo.findAllByOrderByNomeAsc();
        List<Consumivel> consumiveis = consumivelRepo.findAll();
        List<Linha> out = new ArrayList<>();
        for (ProcessoCertificacao p : certRepo.findAllByOrderByDataCriacaoDesc()) {
            if (p.getEstado() != EstadoProcesso.FECHADO || p.getResultado() != ResultadoCertificacao.APROVADO) continue;
            Set<String> vinhos = vinhosDa(p);
            BigDecimal litros = p.getLitrosCertificados();
            Integer garrafas = litros == null ? null
                    : litros.divide(LITROS_POR_GARRAFA, 0, RoundingMode.FLOOR).intValue();

            List<Contentor> cs = new ArrayList<>();
            for (ContentorGarrafas c : contentores) {
                if (c.getGarrafasAtuais() <= 0) continue;
                boolean desta = p.getCodigo().equals(c.getCertificacaoCodigo());
                if (!desta && !vinhos.contains(c.getVinhoNome())) continue;
                cs.add(new Contentor(c.getNome(), c.getCodigo(), c.getLocalizacao(), c.getGarrafasAtuais(), desta));
            }

            List<Consumo> rotulos = new ArrayList<>();
            List<Consumo> etiquetas = new ArrayList<>();
            for (Consumivel k : consumiveis) {
                if (k.getTipo() != TipoConsumivel.ROTULO && k.getTipo() != TipoConsumivel.ETIQUETA) continue;
                // Do proprio vinho, ou de outro nome ligado a ele (white label).
                boolean conta = vinhos.contains(k.getVinhoNome()) || vinhos.contains(k.getVinhoOriginal());
                if (!conta) continue;
                Consumo x = new Consumo(k.getDescricao(), k.getCodigo(), k.getVinhoNome(), k.getStock());
                (k.getTipo() == TipoConsumivel.ROTULO ? rotulos : etiquetas).add(x);
            }
            out.add(new Linha(p, new ArrayList<>(vinhos), litros, garrafas, cs, rotulos, etiquetas));
        }
        return out;
    }

    /** Nomes dos vinhos certificados num processo. */
    private Set<String> vinhosDa(ProcessoCertificacao p) {
        Set<String> out = new LinkedHashSet<>();
        if (p.getAlvo() != null && p.getAlvo().isRecipiente()) {
            if (p.getVinhoGranel() != null && p.getVinhoGranel().getVinhoNome() != null) out.add(p.getVinhoGranel().getVinhoNome());
            for (Long id : ids(p.getItensIdsCsv())) mostoRepo.findById(id).map(Mosto::getVinhoNome).ifPresent(out::add);
        } else {
            if (p.getEngarrafado() != null && p.getEngarrafado().getNome() != null) out.add(p.getEngarrafado().getNome());
            boolean bib = p.getTipoEmbalagem() == TipoEmbalagem.BAG_IN_BOX;
            List<Long> conts = ids(p.getContentoresIdsCsv());
            if (p.getContentorId() != null) conts.add(p.getContentorId());
            for (Long id : conts) {
                (bib ? bibRepo.findById(id).map(ContentorBagInBox::getVinhoNome)
                        : garrafasRepo.findById(id).map(ContentorGarrafas::getVinhoNome)).ifPresent(out::add);
            }
        }
        out.remove(null);
        return out;
    }

    private static List<Long> ids(String csv) {
        List<Long> out = new ArrayList<>();
        if (csv == null || csv.isBlank()) return out;
        for (String s : csv.split(",")) {
            try { out.add(Long.valueOf(s.trim())); } catch (Exception ignored) { }
        }
        return out;
    }
}
