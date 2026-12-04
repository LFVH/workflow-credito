package br.com.luiz.workflow.adapters.in.web;

import java.math.BigDecimal;

/**
 * Objeto do formulário de nova proposta. Classe com getter e setter, e não record: o binder do
 * Spring preenche campo a campo, e um campo que não converte não impede os outros de voltarem
 * preenchidos. As regras (valor maior que zero, duas casas, prazo de 1 a 120) ficam no domínio.
 */
public class NovaPropostaForm {

    private BigDecimal valor;
    private Integer prazoMeses;

    public BigDecimal getValor() {
        return valor;
    }

    public void setValor(BigDecimal valor) {
        this.valor = valor;
    }

    public Integer getPrazoMeses() {
        return prazoMeses;
    }

    public void setPrazoMeses(Integer prazoMeses) {
        this.prazoMeses = prazoMeses;
    }
}
