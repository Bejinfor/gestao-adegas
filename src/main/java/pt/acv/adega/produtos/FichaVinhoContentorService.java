package pt.acv.adega.produtos;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.acv.adega.common.CodigoService;
import pt.acv.adega.fichas.ContentorBagInBox;
import pt.acv.adega.fichas.ContentorBagInBoxRepository;
import pt.acv.adega.fichas.ContentorGarrafas;
import pt.acv.adega.fichas.ContentorGarrafasRepository;

import java.time.LocalDateTime;

/**
 * Stock inicial dos contentores: quando se poem garrafas (ou bag-in-box) num
 * contentor diretamente na ficha, sem passar pelo engarrafamento, cria a ficha
 * de vinho engarrafado correspondente e liga-a ao contentor. E' o mesmo que a
 * talha/deposito fazem com o mosto — sem isto o contentor tinha garrafas mas o
 * vinho nao aparecia no mapa de vinhos engarrafados.
 *
 * <p>Ao arrancar, acerta os contentores que ja tinham stock sem ficha.
 */
@Service
public class FichaVinhoContentorService implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(FichaVinhoContentorService.class);

    private final VinhoEngarrafadoRepository vinhoRepo;
    private final ContentorGarrafasRepository contentorRepo;
    private final ContentorBagInBoxRepository bibRepo;
    private final CodigoService codigoService;

    public FichaVinhoContentorService(VinhoEngarrafadoRepository vinhoRepo, ContentorGarrafasRepository contentorRepo,
                                      ContentorBagInBoxRepository bibRepo, CodigoService codigoService) {
        this.vinhoRepo = vinhoRepo;
        this.contentorRepo = contentorRepo;
        this.bibRepo = bibRepo;
        this.codigoService = codigoService;
    }

    /** Devolve o codigo da ficha criada, ou null se o contentor ja tinha ficha ou esta vazio. */
    @Transactional
    public String garantir(ContentorGarrafas c) {
        if (c.getGarrafasAtuais() <= 0 || temFicha(c.getVinhoEngarrafadoId())) return null;
        VinhoEngarrafado v = nova(c.getVinhoNome(), c.getGarrafasAtuais(), c.isRotulado(), c.isCertificado(),
                c.getValidadeCertificacao(), c.getDataCriacao(), "Stock inicial do contentor " + c.getNome());
        c.setVinhoEngarrafadoId(v.getId());
        if (c.getVinhoNome() == null || c.getVinhoNome().isBlank()) c.setVinhoNome(v.getNome());
        contentorRepo.save(c);
        return v.getCodigo();
    }

    @Transactional
    public String garantir(ContentorBagInBox c) {
        if (c.getUnidadesAtuais() <= 0 || temFicha(c.getVinhoEmbaladoId())) return null;
        VinhoEngarrafado v = nova(c.getVinhoNome(), c.getUnidadesAtuais(), c.isRotulado(), c.isCertificado(),
                c.getValidadeCertificacao(), c.getDataCriacao(), "Stock inicial da palete bag-in-box " + c.getNome());
        if (c.getTipoBag() != null) {
            v.setCapacidadeMl(c.getTipoBag().getLitrosPorUnidade().multiply(java.math.BigDecimal.valueOf(1000)).intValue());
            vinhoRepo.save(v);
        }
        c.setVinhoEmbaladoId(v.getId());
        if (c.getVinhoNome() == null || c.getVinhoNome().isBlank()) c.setVinhoNome(v.getNome());
        bibRepo.save(c);
        return v.getCodigo();
    }

    @Override
    public void run(String... args) {
        int n = 0;
        for (ContentorGarrafas c : contentorRepo.findAll()) if (garantir(c) != null) n++;
        for (ContentorBagInBox c : bibRepo.findAll()) if (garantir(c) != null) n++;
        if (n > 0) log.info("Criadas {} fichas de vinho engarrafado para contentores com stock sem ficha.", n);
    }

    private boolean temFicha(Long id) {
        return id != null && vinhoRepo.existsById(id);
    }

    private VinhoEngarrafado nova(String nome, int quantidade, boolean rotulado, boolean certificado,
                                  java.time.LocalDate validade, LocalDateTime data, String origem) {
        VinhoEngarrafado v = new VinhoEngarrafado();
        v.setCodigo(codigoService.proximoCodigo(VinhoEngarrafado.PREFIXO));
        v.setNome(nome != null && !nome.isBlank() ? nome.trim() : "Vinho sem nome");
        v.setNumeroGarrafas(quantidade);
        v.setRotulado(rotulado);
        v.setCertificado(certificado);
        v.setValidadeCertificacao(certificado ? validade : null);
        v.setOrigemDescricao(origem);
        v.setDataProducao(data != null ? data : LocalDateTime.now());
        return vinhoRepo.save(v);
    }
}
