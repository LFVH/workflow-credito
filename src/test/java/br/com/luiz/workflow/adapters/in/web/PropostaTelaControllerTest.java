package br.com.luiz.workflow.adapters.in.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import br.com.luiz.workflow.application.PropostaDesatualizadaException;
import br.com.luiz.workflow.application.PropostaNaoEncontradaException;
import br.com.luiz.workflow.application.PropostaService;
import br.com.luiz.workflow.domain.Proposta;
import br.com.luiz.workflow.domain.StatusProposta;
import br.com.luiz.workflow.domain.TransicaoInvalidaException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Testa só a tradução da tela: requisição do navegador vira chamada do service; resultado e
 * exceção viram página, redirect ou mensagem. O MockMvc renderiza o Thymeleaf de verdade, então
 * o HTML pode ser conferido. As regras de negócio já estão cobertas pelos testes do domínio.
 */
@WebMvcTest(PropostaTelaController.class)
class PropostaTelaControllerTest {

    /** Usado nas transições: o controller redireciona para o id do caminho. */
    private static final UUID ID = UUID.fromString("3f1c2b9e-8a4d-4c6b-9f0e-1a2b3c4d5e6f");

    @Autowired
    MockMvc mvc;

    @MockitoBean
    PropostaService service;

    // ---------- lista ----------

    @Test
    void raizRedirecionaParaALista() throws Exception {
        mvc.perform(get("/"))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/propostas"));
    }

    @Test
    void listaMostraValorEmReaisEStatusEmPortugues() throws Exception {
        Proposta primeira = rascunho();
        Proposta segunda = emAnalise();
        when(service.listar(null, null)).thenReturn(List.of(primeira, segunda));

        mvc.perform(get("/propostas"))
            .andExpect(status().isOk())
            .andExpect(view().name("propostas/lista"))
            .andExpect(model().attribute("propostas", hasSize(2)))
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
            .andExpect(content().string(containsString("R$ 1.500,50")))
            .andExpect(content().string(containsString("R$ 10.000,00")))
            .andExpect(content().string(containsString("Rascunho")))
            .andExpect(content().string(containsString("Em análise")))
            .andExpect(content().string(containsString(curto(primeira))))
            .andExpect(content().string(containsString("status-EM_ANALISE")))
            // Página incompleta: não há próxima.
            .andExpect(content().string(not(containsString("depoisDe="))));
    }

    @Test
    void listaVaziaMostraAvisoEmVezDaTabela() throws Exception {
        when(service.listar(null, null)).thenReturn(List.of());

        mvc.perform(get("/propostas"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Nenhuma proposta cadastrada ainda.")))
            .andExpect(content().string(not(containsString("<table"))));
    }

    @Test
    void paginaCheiaMostraLinkParaAProximaComOCursorDaUltima() throws Exception {
        List<Proposta> pagina = Stream.generate(PropostaTelaControllerTest::rascunho)
            .limit(PropostaService.LIMITE_PADRAO)
            .toList();
        when(service.listar(ID, null)).thenReturn(pagina);

        mvc.perform(get("/propostas").param("depoisDe", ID.toString()))
            .andExpect(status().isOk())
            .andExpect(model().attribute("proximaPagina", pagina.getLast().id()))
            .andExpect(content().string(containsString("/propostas?depoisDe=" + pagina.getLast().id())));
    }

    // ---------- detalhe e páginas de erro ----------

    @Test
    void detalheMostraAPropostaComMotivo() throws Exception {
        Proposta p = cancelada();
        when(service.buscar(p.id())).thenReturn(Optional.of(p));

        mvc.perform(get("/propostas/{id}", p.id()))
            .andExpect(status().isOk())
            .andExpect(view().name("propostas/detalhe"))
            .andExpect(model().attributeExists("proposta"))
            .andExpect(content().string(containsString(p.id().toString())))
            .andExpect(content().string(containsString("Cancelada")))
            // Acento de propósito: prova que o UTF-8 atravessa a tela.
            .andExpect(content().string(containsString("Cliente desistiu da operação")));
    }

    @Test
    void detalheInexistenteDevolve404EmHtml() throws Exception {
        when(service.buscar(ID)).thenReturn(Optional.empty());

        mvc.perform(get("/propostas/{id}", ID))
            .andExpect(status().isNotFound())
            .andExpect(view().name("erro"))
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
            .andExpect(content().string(containsString("Proposta não encontrada")));
    }

    @Test
    void idQueNaoEhUuidDevolve400EmHtmlSemChamarOService() throws Exception {
        mvc.perform(get("/propostas/{id}", "abc"))
            .andExpect(status().isBadRequest())
            .andExpect(view().name("erro"))
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
            .andExpect(content().string(containsString("Endereço inválido")));

        verifyNoInteractions(service);
    }

    // ---------- criação (Post/Redirect/Get) ----------

    @Test
    void formularioDeNovaPropostaComecaVazio() throws Exception {
        mvc.perform(get("/propostas/nova"))
            .andExpect(status().isOk())
            .andExpect(view().name("propostas/nova"))
            .andExpect(model().attributeExists("form"))
            .andExpect(content().string(containsString("action=\"/propostas\"")))
            .andExpect(content().string(containsString("name=\"valor\"")))
            .andExpect(content().string(containsString("step=\"0.01\"")));

        verifyNoInteractions(service);
    }

    @Test
    void criarRedirecionaParaODetalheComMensagemFlash() throws Exception {
        Proposta criada = rascunho();
        when(service.criar(any(), anyInt())).thenReturn(criada);

        mvc.perform(post("/propostas")
                .param("valor", "1500.50")
                .param("prazoMeses", "12"))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/propostas/" + criada.id()))
            .andExpect(flash().attribute("sucesso", "Proposta criada."));

        // O texto "1500.50" vira BigDecimal com escala 2, sem passar por double.
        verify(service).criar(new BigDecimal("1500.50"), 12);
    }

    @Test
    void valorQueNaoEhNumeroReexibeOFormularioCom422SemChamarOService() throws Exception {
        mvc.perform(post("/propostas")
                .param("valor", "abc")
                .param("prazoMeses", "12"))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(view().name("propostas/nova"))
            .andExpect(model().attributeHasFieldErrors("form", "valor"))
            .andExpect(model().attributeHasFieldErrorCode("form", "valor", "typeMismatch"))
            .andExpect(content().string(containsString("Informe um número, por exemplo 1500.50")))
            // O prazo, que converteu, volta preenchido.
            .andExpect(content().string(containsString("value=\"12\"")));

        verifyNoInteractions(service);
    }

    @Test
    void erroDoDominioReexibeOFormularioComMensagemEValores() throws Exception {
        // Quem decide que 121 é inválido é o domínio (PropostaTest); aqui o mock só imita a recusa.
        when(service.criar(any(), anyInt()))
            .thenThrow(new IllegalArgumentException("Prazo deve estar entre 1 e 120 meses"));

        mvc.perform(post("/propostas")
                .param("valor", "1500.50")
                .param("prazoMeses", "121"))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(view().name("propostas/nova"))
            .andExpect(model().attributeHasErrors("form"))
            .andExpect(content().string(containsString("Prazo deve estar entre 1 e 120 meses")))
            .andExpect(content().string(containsString("value=\"1500.50\"")))
            .andExpect(content().string(containsString("value=\"121\"")));

        verify(service).criar(new BigDecimal("1500.50"), 121);
    }

    @Test
    void mensagemFlashApareceNaPaginaSeguinte() throws Exception {
        Proposta p = rascunho();
        when(service.buscar(p.id())).thenReturn(Optional.of(p));

        // flashAttr simula o que o redirect deixou guardado para este GET.
        mvc.perform(get("/propostas/{id}", p.id()).flashAttr("sucesso", "Proposta criada."))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Proposta criada.")));
    }

    // ---------- transições ----------
    // O controller não usa o retorno do service (o GET depois do redirect relê a proposta),
    // então os casos de sucesso não precisam de stub: o verify prova a chamada.

    @Test
    void envioParaAnaliseRedirecionaParaODetalheComMensagem() throws Exception {
        mvc.perform(post("/propostas/{id}/envio-para-analise", ID))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/propostas/" + ID))
            .andExpect(flash().attribute("sucesso", "Proposta enviada para análise."));

        verify(service).enviarParaAnalise(ID);
    }

    @Test
    void pedidoDeDocumentosChamaOCasoDeUso() throws Exception {
        mvc.perform(post("/propostas/{id}/pedido-de-documentos", ID))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/propostas/" + ID))
            .andExpect(flash().attribute("sucesso", "Documentos pedidos ao cliente."));

        verify(service).pedirDocumentos(ID);
    }

    @Test
    void aprovacaoChamaOCasoDeUso() throws Exception {
        mvc.perform(post("/propostas/{id}/aprovacao", ID))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/propostas/" + ID))
            .andExpect(flash().attribute("sucesso", "Proposta aprovada."));

        verify(service).aprovar(ID);
    }

    @Test
    void reprovacaoRepassaOMotivo() throws Exception {
        mvc.perform(post("/propostas/{id}/reprovacao", ID).param("motivo", "Renda insuficiente"))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/propostas/" + ID))
            .andExpect(flash().attribute("sucesso", "Proposta reprovada."));

        verify(service).reprovar(ID, "Renda insuficiente");
    }

    @Test
    void cancelamentoRepassaOMotivoComAcento() throws Exception {
        mvc.perform(post("/propostas/{id}/cancelamento", ID).param("motivo", "Cliente desistiu da operação"))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/propostas/" + ID))
            .andExpect(flash().attribute("sucesso", "Proposta cancelada."));

        verify(service).cancelar(ID, "Cliente desistiu da operação");
    }

    @Test
    void transicaoInvalidaVoltaParaODetalheComErro() throws Exception {
        when(service.aprovar(ID))
            .thenThrow(new TransicaoInvalidaException(StatusProposta.RASCUNHO, StatusProposta.APROVADA));

        mvc.perform(post("/propostas/{id}/aprovacao", ID))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/propostas/" + ID))
            .andExpect(flash().attribute("erro", "Transição inválida: RASCUNHO -> APROVADA"))
            .andExpect(flash().attributeCount(1)); // nenhuma mensagem de sucesso junto
    }

    @Test
    void motivoEmBrancoVoltaParaODetalheComErro() throws Exception {
        when(service.reprovar(ID, " "))
            .thenThrow(new IllegalArgumentException("Motivo é obrigatório para ir para REPROVADA"));

        mvc.perform(post("/propostas/{id}/reprovacao", ID).param("motivo", " "))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/propostas/" + ID))
            .andExpect(flash().attribute("erro", "Motivo é obrigatório para ir para REPROVADA"));
    }

    @Test
    void propostaInexistenteVoltaParaAListaComErro() throws Exception {
        when(service.enviarParaAnalise(ID)).thenThrow(new PropostaNaoEncontradaException(ID));

        mvc.perform(post("/propostas/{id}/envio-para-analise", ID))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/propostas"))
            .andExpect(flash().attribute("erro", "Proposta não encontrada: " + ID));
    }

    @Test
    void propostaDesatualizadaVoltaParaODetalheComAviso() throws Exception {
        when(service.aprovar(ID)).thenThrow(new PropostaDesatualizadaException(ID));

        mvc.perform(post("/propostas/{id}/aprovacao", ID))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/propostas/" + ID))
            .andExpect(flash().attribute("erro",
                "A proposta mudou enquanto você decidia. Confira o estado atual e tente de novo."));
    }

    @Test
    void listaMostraUmFormularioPorTransicaoPossivel() throws Exception {
        Proposta pendente = emAnalise();
        Proposta encerrada = aprovada();
        when(service.listar(null, null)).thenReturn(List.of(pendente, encerrada));

        String base = "/propostas/" + pendente.id();
        mvc.perform(get("/propostas"))
            .andExpect(status().isOk())
            // Em análise: pode pedir documentos, aprovar, reprovar e cancelar; não pode "enviar" de novo.
            .andExpect(content().string(containsString(base + "/pedido-de-documentos")))
            .andExpect(content().string(containsString(base + "/aprovacao")))
            .andExpect(content().string(containsString(base + "/reprovacao")))
            .andExpect(content().string(containsString(base + "/cancelamento")))
            .andExpect(content().string(not(containsString(base + "/envio-para-analise"))))
            .andExpect(content().string(containsString("name=\"motivo\"")))
            .andExpect(content().string(containsString("data-confirm=")))
            // Aprovada é estado final: nenhuma ação para ela.
            .andExpect(content().string(not(containsString("/propostas/" + encerrada.id() + "/"))))
            .andExpect(content().string(containsString("Nenhuma ação disponível")));
    }

    // ---------- apoio: só a API pública do domínio (nada de reconstituir) ----------

    private static Proposta rascunho() {
        return Proposta.nova(new BigDecimal("1500.50"), 12);
    }

    private static Proposta emAnalise() {
        Proposta p = Proposta.nova(new BigDecimal("10000.00"), 24);
        p.enviarParaAnalise();
        return p;
    }

    private static Proposta aprovada() {
        Proposta p = emAnalise();
        p.aprovar();
        return p;
    }

    private static Proposta cancelada() {
        Proposta p = rascunho();
        p.cancelar("Cliente desistiu da operação");
        return p;
    }

    /** Os 8 primeiros caracteres do id, como a lista mostra. */
    private static String curto(Proposta p) {
        return p.id().toString().substring(0, 8);
    }
}
