/*
 * Melhoria progressiva: a tela funciona sem este arquivo. Com ele:
 * 1. formulários com data-confirm (reprovar, cancelar) pedem confirmação antes de enviar;
 * 2. depois do envio, os botões do formulário ficam desligados (evita o clique duplo).
 * A proteção de verdade contra repetição continua no servidor (PRG e regras do domínio).
 */
document.addEventListener('submit', (evento) => {
  const formulario = evento.target;
  const pergunta = formulario.dataset.confirm;

  if (pergunta && !window.confirm(pergunta)) {
    evento.preventDefault();
    return;
  }

  formulario.querySelectorAll('button[type="submit"]').forEach((botao) => {
    botao.disabled = true;
  });
});

// Ao voltar com o botão "voltar" do navegador, a página pode vir do cache com os botões desligados.
window.addEventListener('pageshow', () => {
  document.querySelectorAll('button[type="submit"]').forEach((botao) => {
    botao.disabled = false;
  });
});
