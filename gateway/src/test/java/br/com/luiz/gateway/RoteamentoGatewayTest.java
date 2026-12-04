package br.com.luiz.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.luiz.gateway.BackendFalso.Recebida;
import com.sun.net.httpserver.Headers;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RoteamentoGatewayTest {

    private static final String REQUEST_ID = "X-Request-Id";
    private static final String UUID =
        "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    /** Faz o papel da aplicação; a rota do gateway aponta para ele via APP_URI. */
    static final BackendFalso aplicacao = BackendFalso.iniciar();

    @DynamicPropertySource
    static void apontarParaOBackendFalso(DynamicPropertyRegistry registry) {
        registry.add("APP_URI", aplicacao::url);
    }

    @AfterAll
    static void desligarBackendFalso() {
        aplicacao.close();
    }

    @Autowired
    WebTestClient http;

    @LocalServerPort
    int portaDoGateway;

    @BeforeEach
    void esquecerRequisicoesAnteriores() {
        aplicacao.esquecer();
    }

    // ---------------------------------------------------------------- rotas

    @Test
    void encaminhaApiComCaminhoEQueryIntactos() {
        http.get().uri("/api/propostas?limite=5")
            .exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.origem").isEqualTo("backend-falso");

        Recebida recebida = aplicacao.proxima();
        assertThat(recebida.metodo()).isEqualTo("GET");
        assertThat(recebida.caminho()).isEqualTo("/api/propostas?limite=5");
    }

    @Test
    void encaminhaPostDoGraphqlComOCorpo() {
        String consulta = """
            {"query":"{ propostas(limite: 3) { id status } }"}""";

        http.post().uri("/graphql")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(consulta)
            .exchange()
            .expectStatus().isOk();

        Recebida recebida = aplicacao.proxima();
        assertThat(recebida.metodo()).isEqualTo("POST");
        assertThat(recebida.caminho()).isEqualTo("/graphql");
        assertThat(recebida.corpo()).isEqualTo(consulta);
    }

    @Test
    void encaminhaAPaginaDoGraphiql() {
        http.get().uri("/graphiql?path=/graphql")
            .exchange()
            .expectStatus().isOk();

        assertThat(aplicacao.proxima().caminho()).isEqualTo("/graphiql?path=/graphql");
    }

    @Test
    void encaminhaATelaComOsArquivosEstaticos() {
        for (String caminho : new String[] {"/", "/propostas", "/propostas/nova", "/css/app.css", "/js/app.js"}) {
            http.get().uri(caminho)
                .exchange()
                .expectStatus().isOk();

            assertThat(aplicacao.proxima().caminho()).isEqualTo(caminho);
        }
    }

    @Test
    void encaminhaOFormularioDeUmaAcaoDaTela() {
        String formulario = "motivo=Renda+insuficiente";

        http.post().uri("/propostas/3f1c2b9e-8a4d-4c6b-9f0e-1a2b3c4d5e6f/reprovacao")
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .bodyValue(formulario)
            .exchange()
            .expectStatus().isOk();

        Recebida recebida = aplicacao.proxima();
        assertThat(recebida.metodo()).isEqualTo("POST");
        assertThat(recebida.caminho()).isEqualTo("/propostas/3f1c2b9e-8a4d-4c6b-9f0e-1a2b3c4d5e6f/reprovacao");
        assertThat(recebida.corpo()).isEqualTo(formulario);
    }

    @Test
    void caminhoForaDasRotasNaoChegaNaAplicacao() {
        http.get().uri("/admin/usuarios")
            .exchange()
            .expectStatus().isNotFound();

        assertThat(aplicacao.nadaRecebido()).isTrue();
    }

    @Test
    void healthDoProprioGatewayNaoPassaPelaAplicacao() {
        http.get().uri("/actuator/health")
            .exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.status").isEqualTo("UP");

        assertThat(aplicacao.nadaRecebido()).isTrue();
    }

    // ------------------------------------------------------- correlation id

    @Test
    void semIdNaRequisicaoOGatewayGeraUmEEnviaParaAAplicacao() {
        String devolvido = http.get().uri("/api/propostas")
            .exchange()
            .expectStatus().isOk()
            .expectHeader().valueMatches(REQUEST_ID, UUID)
            .expectBody().returnResult()
            .getResponseHeaders().getFirst(REQUEST_ID);

        assertThat(aplicacao.proxima().headers().getFirst(REQUEST_ID)).isEqualTo(devolvido);
    }

    @Test
    void idValidoDoClienteSegueIgualAteAAplicacaoEVolta() {
        http.get().uri("/api/propostas")
            .header(REQUEST_ID, "portal-7f3a")
            .exchange()
            .expectStatus().isOk()
            .expectHeader().valueEquals(REQUEST_ID, "portal-7f3a");

        assertThat(aplicacao.proxima().headers().getFirst(REQUEST_ID)).isEqualTo("portal-7f3a");
    }

    @Test
    void idInvalidoEhTrocadoPorUmNovo() {
        String longoDemais = "a".repeat(65);

        http.get().uri("/api/propostas")
            .header(REQUEST_ID, longoDemais)
            .exchange()
            .expectStatus().isOk()
            .expectHeader().valueMatches(REQUEST_ID, UUID);

        assertThat(aplicacao.proxima().headers().getFirst(REQUEST_ID)).matches(UUID);
    }

    // ----------------------------------------------------------- X-Forwarded

    @Test
    void contaParaAAplicacaoQualEraOEnderecoOriginal() {
        http.get().uri("/graphiql")
            .exchange()
            .expectStatus().isOk();

        Headers recebidos = aplicacao.proxima().headers();
        assertThat(recebidos.getFirst("X-Forwarded-Host")).isEqualTo("localhost:" + portaDoGateway);
        assertThat(recebidos.getFirst("X-Forwarded-Proto")).isEqualTo("http");
    }
}
