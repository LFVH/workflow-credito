package br.com.luiz.workflow.adapters.in.web;

import br.com.luiz.workflow.domain.StatusProposta;
import java.util.Arrays;
import java.util.List;

/**
 * As ações da tela, uma por transição. Liga o status de destino (assunto do domínio) à rota POST,
 * ao rótulo do botão e à mensagem de sucesso (assuntos da tela). A ordem de declaração é a ordem
 * dos botões. Quem decide se uma ação é permitida continua sendo o domínio (podeIrPara).
 */
public enum Acao {

    ENVIO_PARA_ANALISE("envio-para-analise", "Enviar para análise", "Proposta enviada para análise.",
        StatusProposta.EM_ANALISE, false),
    PEDIDO_DE_DOCUMENTOS("pedido-de-documentos", "Pedir documentos", "Documentos pedidos ao cliente.",
        StatusProposta.PENDENTE_DOCUMENTOS, false),
    APROVACAO("aprovacao", "Aprovar", "Proposta aprovada.",
        StatusProposta.APROVADA, false),
    REPROVACAO("reprovacao", "Reprovar", "Proposta reprovada.",
        StatusProposta.REPROVADA, true),
    CANCELAMENTO("cancelamento", "Cancelar", "Proposta cancelada.",
        StatusProposta.CANCELADA, true);

    private final String caminho;
    private final String rotulo;
    private final String sucesso;
    private final StatusProposta destino;
    private final boolean exigeMotivo;

    Acao(String caminho, String rotulo, String sucesso, StatusProposta destino, boolean exigeMotivo) {
        this.caminho = caminho;
        this.rotulo = rotulo;
        this.sucesso = sucesso;
        this.destino = destino;
        this.exigeMotivo = exigeMotivo;
    }

    /** As ações que o status atual permite, na ordem de declaração. */
    static List<Acao> disponiveisPara(StatusProposta status) {
        return Arrays.stream(values()).filter(acao -> status.podeIrPara(acao.destino)).toList();
    }

    public String caminho() {
        return caminho;
    }

    public String rotulo() {
        return rotulo;
    }

    public String sucesso() {
        return sucesso;
    }

    public boolean exigeMotivo() {
        return exigeMotivo;
    }
}
