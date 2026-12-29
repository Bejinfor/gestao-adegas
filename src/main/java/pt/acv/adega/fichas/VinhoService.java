package pt.acv.adega.fichas;

import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import pt.acv.adega.common.CodigoService;
import pt.acv.adega.planeamento.TipoVinho;

import java.text.Normalizer;
import java.util.*;

/**
 * Regras da tabela de vinhos.
 *
 * <p>O nome do vinho continua guardado como texto em muitas tabelas (e' por
 * ele que a aplicacao agrupa: mapas, analises, certificacao...). A tabela de
 * vinhos passa a ser a origem desse texto: so' se escolhem vinhos criados, e
 * mudar um vinho atualiza o texto em todas as colunas da lista {@link #COLUNAS}.
 *
 * <p>Ao arrancar, converte os nomes escritos a mao antes de existir a tabela:
 * separa nome, tipo e ano ("Reserva Tinto 2024"), cria o vinho e acerta o texto
 * em todo o lado. Os que nao tem tipo ou ano ficam "por completar".
 */
@Service
public class VinhoService implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(VinhoService.class);

    /** Entidade e campo de todas as colunas que guardam o nome de um vinho. */
    static final String[][] COLUNAS = {
            {"Mosto", "vinhoNome"},
            {"PlaneamentoVinho", "nomeVinho"},
            {"ContentorGarrafas", "vinhoNome"},
            {"ContentorBagInBox", "vinhoNome"},
            {"MovimentoStock", "vinhoNome"},
            {"ProcessoAtesto", "vinhoNome"},
            {"ProcessoEngarrafamento", "nomeVinho"},
            {"ProcessoMovimentoMosto", "nomeVinho"},
            {"ProcessoMovimentoVinho", "nomeVinho"},
            {"SaidaContentor", "vinhoNome"},
            {"StockRotulado", "vinhoNome"},
            {"VinhoEngarrafado", "nome"},
            {"AnaliseVinho", "vinhoNome"},
            {"TratamentoEnologico", "vinhoNome"},
            {"Loteamento", "nome"},
            {"Lote", "nome"},
            {"Consumivel", "vinhoNome"},
            {"Consumivel", "vinhoOriginal"},
            {"ProcessoRotulagem", "vinhoRotuladoNome"},
    };

    /** Textos que a aplicacao poe quando nao sabe o vinho: nao sao vinhos. */
    private static final Set<String> NAO_SAO_VINHOS = Set.of(
            "vinho sem nome", "sem ficha de vinho", "sem vinho registado");

    private static final Map<String, TipoVinho> PALAVRAS_TIPO = Map.of(
            "branco", TipoVinho.BRANCO, "tinto", TipoVinho.TINTO, "palhete", TipoVinho.PALHETE,
            "rosado", TipoVinho.ROSADO, "rose", TipoVinho.ROSADO, "espumante", TipoVinho.ESPUMANTE);

    private final VinhoRepository repo;
    private final CodigoService codigoService;
    private final EntityManager em;
    private final TransactionTemplate tx;

    public VinhoService(VinhoRepository repo, CodigoService codigoService, EntityManager em, TransactionTemplate tx) {
        this.repo = repo;
        this.codigoService = codigoService;
        this.em = em;
        this.tx = tx;
    }

    // ===================== criar / alterar / eliminar =====================

    /**
     * Grava um vinho (novo ou alterado). Se a designacao mudou, atualiza o
     * texto em todos os registos que usavam a antiga. Devolve quantos registos
     * foram atualizados.
     */
    public int guardar(Vinho v) {
        return tx.execute(st -> {
            v.setNome(v.getNome() == null ? null : v.getNome().trim().replaceAll("\\s+", " "));
            v.atualizarDesignacao();
            Vinho igual = repo.findFirstByDesignacaoIgnoreCase(v.getDesignacao()).orElse(null);
            if (igual != null && !igual.getId().equals(v.getId())) {
                throw new IllegalArgumentException("Já existe o vinho \"" + igual.getDesignacao() + "\" ("
                        + igual.getCodigo() + ").");
            }
            String antiga = null;
            if (v.getId() == null) {
                v.setCodigo(codigoService.proximoCodigo(Vinho.PREFIXO));
            } else {
                antiga = repo.findById(v.getId()).map(Vinho::getDesignacao).orElse(null);
            }
            repo.save(v);
            return antiga != null && !antiga.equals(v.getDesignacao()) ? renomear(antiga, v.getDesignacao()) : 0;
        });
    }

    /** Quantos registos usam este vinho (para avisar antes de eliminar). */
    public long usos(String designacao) {
        long n = 0;
        for (String[] c : COLUNAS) {
            n += em.createQuery("select count(e) from " + c[0] + " e where e." + c[1] + " = :n", Long.class)
                    .setParameter("n", designacao).getSingleResult();
        }
        return n;
    }

    /** Registos por designacao, de uma vez (para a lista de vinhos). */
    public Map<String, Long> usosPorVinho() {
        Map<String, Long> out = new HashMap<>();
        for (String[] c : COLUNAS) {
            for (Object[] linha : em.createQuery("select e." + c[1] + ", count(e) from " + c[0] + " e where e." + c[1]
                    + " is not null group by e." + c[1], Object[].class).getResultList()) {
                out.merge((String) linha[0], (Long) linha[1], Long::sum);
            }
        }
        return out;
    }

    public void eliminar(Long id) {
        Vinho v = repo.findById(id).orElseThrow(() -> new IllegalArgumentException("Vinho não encontrado."));
        long n = usos(v.getDesignacao());
        if (n > 0) throw new IllegalArgumentException("Este vinho está a ser usado em " + n
                + " registos e por isso não pode ser eliminado. Pode corrigir-lhe o nome, o tipo ou o ano.");
        repo.delete(v);
    }

    /** O nome existe na tabela? (para validar o que chega dos formularios). */
    public boolean existe(String designacao) {
        return designacao != null && repo.findFirstByDesignacaoIgnoreCase(designacao.trim()).isPresent();
    }

    public Optional<Vinho> porDesignacao(String designacao) {
        return designacao == null ? Optional.empty() : repo.findFirstByDesignacaoIgnoreCase(designacao.trim());
    }

    /** Troca o texto antigo pelo novo em todas as colunas; devolve quantos registos mudaram. */
    private int renomear(String antigo, String novo) {
        int n = 0;
        for (String[] c : COLUNAS) {
            n += em.createQuery("update " + c[0] + " e set e." + c[1] + " = :novo where e." + c[1] + " = :antigo")
                    .setParameter("novo", novo).setParameter("antigo", antigo).executeUpdate();
        }
        // Lista de vinhos de rotulagem dos contentores ("|A|B|").
        n += em.createQuery("update ContentorGarrafas e set e.vinhosRotulagem = replace(e.vinhosRotulagem, :a, :b)"
                        + " where e.vinhosRotulagem like :p")
                .setParameter("a", "|" + antigo + "|").setParameter("b", "|" + novo + "|")
                .setParameter("p", "%|" + antigo + "|%").executeUpdate();
        return n;
    }

    // ===================== conversao dos nomes antigos =====================

    /** Separa "Reserva Tinto 2024" em nome "Reserva", tipo Tinto e ano 2024. */
    static Vinho interpretar(String texto) {
        Vinho v = new Vinho();
        List<String> resto = new ArrayList<>();
        for (String palavra : texto.trim().split("\\s+")) {
            String limpa = palavra.replaceAll("^[()\\[\\],;·-]+|[()\\[\\],;·-]+$", "");
            String chave = semAcentos(limpa.toLowerCase(Locale.ROOT));
            if (v.getTipo() == null && PALAVRAS_TIPO.containsKey(chave)) {
                v.setTipo(PALAVRAS_TIPO.get(chave));
            } else if (v.getAno() == null && limpa.matches("(19|20)\\d{2}")) {
                v.setAno(Integer.valueOf(limpa));
            } else {
                resto.add(palavra);
            }
        }
        String nome = String.join(" ", resto).replaceAll("^[\\s·,;-]+|[\\s·,;-]+$", "");
        // Nome todo em minusculas ("reserva") fica com maiuscula inicial.
        if (!nome.isBlank() && nome.equals(nome.toLowerCase(Locale.ROOT))) {
            nome = Character.toUpperCase(nome.charAt(0)) + nome.substring(1);
        }
        v.setNome(nome.isBlank() ? "Vinho" : nome);
        v.setNomeOriginal(texto.trim());
        v.atualizarDesignacao();
        return v;
    }

    private static String semAcentos(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    @Override
    public void run(String... args) {
        try {
            Integer[] r = tx.execute(st -> converter());
            if (r != null && (r[0] > 0 || r[1] > 0)) {
                log.info("Tabela de vinhos: {} vinhos criados a partir de nomes antigos, {} registos acertados.", r[0], r[1]);
            }
        } catch (Exception e) {
            log.warn("Tabela de vinhos: a conversão dos nomes antigos falhou: {}", e.getMessage(), e);
        }
    }

    /** Converte todos os nomes que ainda nao estao na tabela. Devolve {vinhos criados, registos acertados}. */
    Integer[] converter() {
        Set<String> nomes = new TreeSet<>();
        for (String[] c : COLUNAS) {
            nomes.addAll(em.createQuery("select distinct e." + c[1] + " from " + c[0] + " e where e." + c[1]
                    + " is not null", String.class).getResultList());
        }
        int criados = 0, acertados = 0;
        for (String nome : nomes) {
            if (nome == null || nome.isBlank() || NAO_SAO_VINHOS.contains(nome.trim().toLowerCase(Locale.ROOT))) continue;
            Vinho existente = repo.findFirstByDesignacaoIgnoreCase(nome.trim()).orElse(null);
            if (existente == null) {
                Vinho novo = interpretar(nome);
                existente = repo.findFirstByDesignacaoIgnoreCase(novo.getDesignacao()).orElse(null);
                if (existente == null) {
                    novo.setCodigo(codigoService.proximoCodigo(Vinho.PREFIXO));
                    existente = repo.save(novo);
                    criados++;
                }
            }
            if (!nome.equals(existente.getDesignacao())) acertados += renomear(nome, existente.getDesignacao());
        }
        return new Integer[]{criados, acertados};
    }
}
