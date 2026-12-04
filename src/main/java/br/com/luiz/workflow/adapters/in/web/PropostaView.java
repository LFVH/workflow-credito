package br.com.luiz.workflow.adapters.in.web;

import br.com.luiz.workflow.domain.Proposta;
import br.com.luiz.workflow.domain.StatusProposta;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * O que a tela mostra de uma proposta (view model). Pertence à tela: o domínio não sabe que
 * HTML existe, e o GraphQL e o REST têm os próprios formatos.
 */
public record PropostaView(
        UUID id,
        BigDecimal valor,
        int prazoMeses,
        StatusProposta status,
        String motivo,
        List<Acao> acoes) {

    static PropostaView de(Proposta p) {
        return new PropostaView(p.id(), p.valor(), p.prazoMeses(), p.status(), p.motivo(),
            Acao.disponiveisPara(p.status()));
    }

    /** Os 8 primeiros caracteres do UUID: bastam para o analista reconhecer a proposta na lista. */
    public String idCurto() {
        return id.toString().substring(0, 8);
    }
}
