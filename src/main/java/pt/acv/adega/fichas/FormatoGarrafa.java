package pt.acv.adega.fichas;

import jakarta.persistence.*;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import pt.acv.adega.common.BaseEntity;

/**
 * Formato de garrafa (FGR): Bordalesa, Borgonhesa, garrafão de 2 L... O
 * administrador cria e atualiza; os contentores escolhem daqui. O maximo por
 * contentor e' so' referencia (pode ultrapassar-se — a ficha avisa).
 */
@Entity
@Table(name = "formato_garrafa")
public class FormatoGarrafa extends BaseEntity {

    public static final String PREFIXO = "FGR";

    @NotBlank(message = "O nome é obrigatório.")
    @Column(nullable = false, length = 80, unique = true)
    private String nome;

    /** Capacidade de cada garrafa, em ml (ex.: 750; garrafão de 2 L = 2000). */
    @Min(value = 1, message = "Indique a capacidade da garrafa em ml.")
    private Integer capacidadeMl;

    /** Quantas garrafas leva um contentor deste formato (referência). */
    @Min(value = 0, message = "Não pode ser negativo.")
    @Column(nullable = false)
    private int maximoGarrafas;

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
    public Integer getCapacidadeMl() { return capacidadeMl; }
    public void setCapacidadeMl(Integer capacidadeMl) { this.capacidadeMl = capacidadeMl; }
    public int getMaximoGarrafas() { return maximoGarrafas; }
    public void setMaximoGarrafas(int maximoGarrafas) { this.maximoGarrafas = maximoGarrafas; }

    /** "Bordalesa (750 ml)" para as listas de escolha. */
    @Transient
    public String getRotulo() {
        return nome + (capacidadeMl != null ? " (" + (capacidadeMl % 1000 == 0 ? (capacidadeMl / 1000) + " L" : capacidadeMl + " ml") + ")" : "");
    }
}
