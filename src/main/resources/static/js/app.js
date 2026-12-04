/*
 * Melhoria progressiva: a tela funciona sem este arquivo. A proteção de verdade contra
 * envio repetido continua no servidor (PRG e regras do domínio).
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
