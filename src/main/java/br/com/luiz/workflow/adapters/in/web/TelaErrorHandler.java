package br.com.luiz.workflow.adapters.in.web;

import br.com.luiz.workflow.application.PropostaNaoEncontradaException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.ModelAndView;

/**
 * Páginas de erro em HTML, só para os controllers deste pacote (a tela).
 *
 * <p>HIGHEST_PRECEDENCE: a tela precisa ser consultada antes do ProblemDetailsExceptionHandler
 * do Boot (spring.mvc.problemdetails.enabled, @Order(0)), que é global, trata
 * TypeMismatchException e responderia JSON a um navegador.
 */
@ControllerAdvice(basePackageClasses = PropostaTelaController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TelaErrorHandler {

    @ExceptionHandler
    public ModelAndView naoEncontrada(PropostaNaoEncontradaException ex) {
        return paginaDeErro(HttpStatus.NOT_FOUND, "Proposta não encontrada", ex.getMessage());
    }

    /** Um {id} que não converte para UUID: endereço digitado ou copiado errado. */
    @ExceptionHandler
    public ModelAndView enderecoInvalido(MethodArgumentTypeMismatchException ex) {
        return paginaDeErro(HttpStatus.BAD_REQUEST, "Endereço inválido",
            "Identificador inválido: " + ex.getValue());
    }

    private static ModelAndView paginaDeErro(HttpStatus status, String titulo, String mensagem) {
        ModelAndView pagina = new ModelAndView("erro", status);
        pagina.addObject("codigo", status.value());
        pagina.addObject("titulo", titulo);
        pagina.addObject("mensagem", mensagem); // o template escapa: texto do usuário não vira HTML
        return pagina;
    }
}
