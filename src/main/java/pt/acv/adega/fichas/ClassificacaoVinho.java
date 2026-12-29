package pt.acv.adega.fichas;

/**
 * Como o nome do vinho e' usado (ficha do vinho). Producao, certificacao e
 * comercializacao propria juntam-se entre si; white label so' com producao;
 * amansar talhas fica sozinha.
 */
public enum ClassificacaoVinho {
    PRODUCAO("Para produção", "a"),
    CERTIFICACAO("Para certificação", "b"),
    COMERCIALIZACAO("Para comercialização própria", "c"),
    WHITE_LABEL("Como white label", "d"),
    AMANSAR("Para amansar talhas", "e");

    private final String descricao;
    private final String letra;

    ClassificacaoVinho(String descricao, String letra) {
        this.descricao = descricao;
        this.letra = letra;
    }

    public String getDescricao() { return descricao; }
    public String getLetra() { return letra; }

    /**
     * Mensagem de erro se a combinacao nao for permitida, ou null se estiver
     * bem: a), b) e c) juntam-se; d) so' com a); e) sozinha.
     */
    public static String erro(java.util.Collection<ClassificacaoVinho> escolhidas) {
        boolean d = escolhidas.contains(WHITE_LABEL), e = escolhidas.contains(AMANSAR);
        if (d && (escolhidas.contains(CERTIFICACAO) || escolhidas.contains(COMERCIALIZACAO) || e)) {
            return "\"Como white label\" só se pode juntar a \"Para produção\".";
        }
        if (e && escolhidas.size() > 1) {
            return "\"Para amansar talhas\" não se junta com as outras classificações.";
        }
        return null;
    }

    /** Texto curto para as listas. */
    public String getCurta() {
        return switch (this) {
            case PRODUCAO -> "Produção";
            case CERTIFICACAO -> "Certificação";
            case COMERCIALIZACAO -> "Comercialização";
            case WHITE_LABEL -> "White label";
            case AMANSAR -> "Amansar talhas";
        };
    }
}
