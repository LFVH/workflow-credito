package br.com.luiz.workflow.adapters.in.web;

import br.com.luiz.workflow.application.PropostaDesatualizadaException;
import br.com.luiz.workflow.application.PropostaNaoEncontradaException;
import br.com.luiz.workflow.application.PropostaService;
import br.com.luiz.workflow.domain.Proposta;
import br.com.luiz.workflow.domain.TransicaoInvalidaException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Adaptador de entrada da tela (HTML renderizado no servidor). Só traduz: clique e formulário
 * viram chamada do PropostaService; resultado e exceção viram página, redirect ou mensagem.
 * Nenhuma regra de negócio mora aqui.
 *
 * <p>Transições são ações (POST num substantivo sob a proposta), com os mesmos nomes do
 * REST. Todo POST termina em redirect (Post/Redirect/Get).
 */
@Controller
public class PropostaTelaController {

    private final PropostaService service;

    public PropostaTelaController(PropostaService service) {
        this.service = service;
    }

    @GetMapping("/")
    public String inicio() {
        return "redirect:/propostas";
    }

    /** Uma página por vez (paginação por cursor): o link "Próxima página" leva o id da última. */
    @GetMapping("/propostas")
    public String lista(@RequestParam(required = false) UUID depoisDe, Model model) {
        List<PropostaView> pagina = service.listar(depoisDe, null).stream().map(PropostaView::de).toList();
        model.addAttribute("propostas", pagina);
        if (pagina.size() == PropostaService.LIMITE_PADRAO) {
            model.addAttribute("proximaPagina", pagina.getLast().id()); // getLast(): Java 21
        }
        return "propostas/lista";
    }

    @GetMapping("/propostas/nova")
    public String nova(Model model) {
        model.addAttribute("form", new NovaPropostaForm());
        return "propostas/nova";
    }

    @GetMapping("/propostas/{id}")
    public String detalhe(@PathVariable UUID id, Model model) {
        Proposta proposta = service.buscar(id).orElseThrow(() -> new PropostaNaoEncontradaException(id));
        model.addAttribute("proposta", PropostaView.de(proposta));
        return "propostas/detalhe";
    }

    /**
     * Post/Redirect/Get. Sucesso: redirect para o detalhe, com mensagem flash. Erro de conversão
     * (no BindingResult) ou do domínio (IllegalArgumentException): o formulário volta com 422.
     */
    @PostMapping("/propostas")
    public ModelAndView criar(@ModelAttribute("form") NovaPropostaForm form, BindingResult erros,
                              RedirectAttributes redirect) {
        if (!erros.hasErrors()) {
            try {
                // Prazo em branco vira 0 e quem recusa é o domínio, como o REST faz com o campo ausente.
                Proposta criada = service.criar(form.getValor(),
                    Objects.requireNonNullElse(form.getPrazoMeses(), 0));
                redirect.addFlashAttribute("sucesso", "Proposta criada.");
                return new ModelAndView("redirect:/propostas/" + criada.id());
            } catch (IllegalArgumentException ex) {
                erros.reject("dominio", ex.getMessage()); // erro global: o domínio não diz o campo
            }
        }
        return new ModelAndView("propostas/nova", HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @PostMapping("/propostas/{id}/envio-para-analise")
    public String enviarParaAnalise(@PathVariable UUID id, RedirectAttributes redirect) {
        return executar(id, Acao.ENVIO_PARA_ANALISE, redirect, () -> service.enviarParaAnalise(id));
    }

    @PostMapping("/propostas/{id}/pedido-de-documentos")
    public String pedirDocumentos(@PathVariable UUID id, RedirectAttributes redirect) {
        return executar(id, Acao.PEDIDO_DE_DOCUMENTOS, redirect, () -> service.pedirDocumentos(id));
    }

    @PostMapping("/propostas/{id}/aprovacao")
    public String aprovar(@PathVariable UUID id, RedirectAttributes redirect) {
        return executar(id, Acao.APROVACAO, redirect, () -> service.aprovar(id));
    }

    @PostMapping("/propostas/{id}/reprovacao")
    public String reprovar(@PathVariable UUID id, @RequestParam(required = false) String motivo,
                           RedirectAttributes redirect) {
        return executar(id, Acao.REPROVACAO, redirect, () -> service.reprovar(id, motivo));
    }

    @PostMapping("/propostas/{id}/cancelamento")
    public String cancelar(@PathVariable UUID id, @RequestParam(required = false) String motivo,
                           RedirectAttributes redirect) {
        return executar(id, Acao.CANCELAMENTO, redirect, () -> service.cancelar(id, motivo));
    }

    /**
     * Roda o caso de uso e traduz o resultado em redirect + mensagem flash. Erro de regra não é
     * página de erro: é uma mensagem na própria tela, ao lado do estado atual da proposta.
     */
    private static String executar(UUID id, Acao acao, RedirectAttributes redirect, Runnable casoDeUso) {
        try {
            casoDeUso.run();
            redirect.addFlashAttribute("sucesso", acao.sucesso());
            return "redirect:/propostas/" + id;
        } catch (PropostaNaoEncontradaException ex) {
            redirect.addFlashAttribute("erro", ex.getMessage());
            return "redirect:/propostas";
        } catch (PropostaDesatualizadaException ex) {
            redirect.addFlashAttribute("erro",
                "A proposta mudou enquanto você decidia. Confira o estado atual e tente de novo.");
            return "redirect:/propostas/" + id;
        } catch (TransicaoInvalidaException | IllegalArgumentException ex) {
            redirect.addFlashAttribute("erro", ex.getMessage());
            return "redirect:/propostas/" + id;
        }
    }
}
