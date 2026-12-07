/**
 * Cria o formulário do teste com usuários do Dança AI no Google Forms.
 *
 * Como usar:
 *   1. Abra https://script.google.com e clique em "Novo projeto".
 *   2. Apague o conteúdo do editor, cole este arquivo inteiro e salve (Ctrl+S).
 *   3. Com a função "criarFormulario" selecionada, clique em "Executar".
 *   4. Autorize o acesso quando o Google pedir (é a sua própria conta).
 *   5. Abra "Registro de execução": aparecem os links do formulário
 *      (edição e resposta) e da planilha de respostas.
 *
 * A ordem das perguntas é a do mapa de colunas em questionarios_google_forms.md.
 * Não a altere: a planilha de análise lê as respostas pela posição da coluna.
 */

var DISCORDO = ['Discordo totalmente', 'Concordo totalmente'];
var FREQUENCIA = ['Nunca', 'Sempre'];

function criarFormulario() {
  var form = FormApp.create('Dança AI - Avaliação do aplicativo');
  form.setDescription(
    'Este questionário faz parte do trabalho de conclusão de curso Dança AI ' +
    '(Engenharia de Computação, UNIFEI). Ele não pede o seu nome: use apenas o ' +
    'código que o pesquisador lhe entregou. Não há respostas certas ou erradas; ' +
    'o que avaliamos é o aplicativo, não você.'
  );
  form.setCollectEmail(false);
  form.setAllowResponseEdits(false);
  form.setProgressBar(true);
  form.setShowLinkToRespondAgain(true);
  form.setConfirmationMessage('Obrigado! Suas respostas foram registradas.');

  // ---------------- Seção A - Perfil ----------------
  form.addSectionHeaderItem().setTitle('Seção A - Perfil');

  var validacaoCodigo = FormApp.createTextValidation()
    .setHelpText('Use o formato p01, p02, ...')
    .requireTextMatchesPattern('p[0-9]{2}')
    .build();
  form.addTextItem()
    .setTitle('Código do participante (ex.: p01)')
    .setValidation(validacaoCodigo)
    .setRequired(true);

  escolha(form, 'Faixa etária',
    ['18 a 24 anos', '25 a 34 anos', '35 a 44 anos', '45 anos ou mais']);
  escolha(form, 'Há quanto tempo você pratica forró?',
    ['Menos de 6 meses', 'De 6 meses a 1 ano', 'De 1 a 3 anos', 'Mais de 3 anos']);
  escolha(form, 'Como você classifica o seu nível no forró?',
    ['Iniciante', 'Intermediário', 'Avançado']);
  escolha(form, 'Com que frequência você pratica forró?',
    ['Menos de uma vez por semana', 'Uma vez por semana',
     'Duas ou três vezes por semana', 'Quatro vezes ou mais por semana']);
  escolha(form, 'Você já usou algum aplicativo para treinar dança ou exercício físico?',
    ['Sim', 'Não']);
  escolha(form, 'Você usa um celular Android no dia a dia?', ['Sim', 'Não']);

  // ---------------- Seção B - SUS ----------------
  form.addPageBreakItem()
    .setTitle('Seção B - Usabilidade geral')
    .setHelpText(
      'Responda esta parte só no fim da sessão, quando o pesquisador pedir. ' +
      'Para cada afirmação, marque o quanto você concorda, pensando no aplicativo ' +
      'que acabou de usar. Responda rápido, com a primeira impressão.'
    );

  // Ordem e redação da SUS (Brooke, 1996): não alterar.
  [
    'Eu acho que gostaria de usar este aplicativo com frequência.',
    'Eu achei o aplicativo desnecessariamente complexo.',
    'Eu achei o aplicativo fácil de usar.',
    'Eu acho que precisaria da ajuda de uma pessoa com conhecimento técnico para conseguir usar este aplicativo.',
    'Eu achei que as funções deste aplicativo estavam bem integradas.',
    'Eu achei que havia muita inconsistência neste aplicativo.',
    'Eu imagino que a maioria das pessoas aprenderia a usar este aplicativo rapidamente.',
    'Eu achei o aplicativo muito trabalhoso de usar.',
    'Eu me senti muito confiante usando o aplicativo.',
    'Eu precisei aprender muitas coisas antes de conseguir usar este aplicativo.'
  ].forEach(function (t) { escala(form, t, DISCORDO); });

  // ---------------- Seção C - Módulos ----------------
  form.addPageBreakItem()
    .setTitle('Seção C - Avaliação de cada parte do aplicativo')
    .setHelpText('Agora as perguntas são sobre cada parte do aplicativo que você usou durante o teste.');

  bloco(form, 'Transferência de peso', [
    ['O indicador de apoio (esquerda, direita ou neutro) foi fácil de entender durante a dança.', DISCORDO],
    ['O indicador de apoio correspondeu ao que eu estava fazendo com os pés.', DISCORDO],
    ['O aviso de marcação incorreta me ajudou a perceber erros na troca de peso.', DISCORDO],
    ['Com que frequência o aplicativo indicou corretamente o pé que estava apoiado?', FREQUENCIA]
  ]);
  bloco(form, 'Postura', [
    ['A indicação de postura foi fácil de entender durante a dança.', DISCORDO],
    ['Quando eu inclinei o tronco ou baixei um ombro de propósito, o aplicativo indicou o desvio.', DISCORDO],
    ['As sugestões de postura na tela de resultado foram úteis.', DISCORDO],
    ['Com que frequência a indicação de postura correspondeu à minha postura real?', FREQUENCIA]
  ]);
  bloco(form, 'Ritmo e metrônomo', [
    ['Foi fácil configurar o andamento e o tipo de batida do metrônomo.', DISCORDO],
    ['O som do metrônomo me ajudou a manter o tempo.', DISCORDO],
    ['O indicador de tempo (no tempo, adiantado ou atrasado) foi fácil de entender.', DISCORDO],
    ['Com que frequência o indicador de tempo correspondeu ao que eu sentia estar fazendo?', FREQUENCIA]
  ]);
  bloco(form, 'Passos - modo Livre', [
    ['No modo Livre, o aplicativo reconheceu os passos que eu executei.', DISCORDO],
    ['O nome do passo apareceu rápido o suficiente depois que comecei a executá-lo.', DISCORDO],
    ['Com que frequência o passo mostrado foi o passo que eu estava fazendo?', FREQUENCIA]
  ]);
  bloco(form, 'Passos - modo Desafio', [
    ['No modo Desafio, ficou claro qual passo eu deveria executar em seguida.', DISCORDO],
    ['O modo Desafio tornou o treino mais motivador.', DISCORDO],
    ['O aplicativo indicou corretamente quando eu acertei ou errei o passo.', DISCORDO]
  ]);
  bloco(form, 'Interface', [
    ['Consegui ler as informações da tela a cerca de 2 metros de distância.', DISCORDO],
    ['A quantidade de informações na tela durante a dança foi adequada.', DISCORDO],
    ['Foi fácil navegar entre as telas do aplicativo.', DISCORDO],
    ['A tela de resultado deixou claro como foi o meu treino.', DISCORDO]
  ]);
  bloco(form, 'Modo de uso', [
    ['Foi fácil posicionar o celular seguindo o desenho da tela de nova sessão.', DISCORDO],
    ['Consegui configurar e iniciar uma sessão sem ajuda.', DISCORDO],
    ['Eu conseguiria treinar com o aplicativo sem a presença de um instrutor.', DISCORDO]
  ]);
  bloco(form, 'Efeito do feedback', [
    ['Percebi diferença na minha execução entre o bloco com a tela visível e o bloco com a tela coberta.', DISCORDO],
    ['As informações na tela me ajudaram a corrigir a minha execução durante a dança.', DISCORDO]
  ]);
  bloco(form, 'Intenção de uso', [
    ['Eu usaria o aplicativo para treinar sozinho(a) entre as aulas.', DISCORDO],
    ['Eu recomendaria o aplicativo a outros praticantes de forró.', DISCORDO]
  ]);

  // ---------------- Seção D - Abertas ----------------
  form.addPageBreakItem()
    .setTitle('Seção D - Comentários (opcionais)');
  [
    'O que mais ajudou no seu treino com o aplicativo?',
    'O que foi confuso ou difícil?',
    'O que você mudaria ou acrescentaria no aplicativo?'
  ].forEach(function (t) {
    form.addParagraphTextItem().setTitle(t).setRequired(false);
  });

  // ---------------- Planilha de respostas ----------------
  var planilha = SpreadsheetApp.create('Dança AI - Respostas do teste com usuários');
  form.setDestination(FormApp.DestinationType.SPREADSHEET, planilha.getId());

  // Conferência: 7 + 10 + 29 + 3 = 49 perguntas (colunas B a AX).
  var perguntas = form.getItems().filter(function (i) {
    var t = i.getType();
    return t !== FormApp.ItemType.SECTION_HEADER && t !== FormApp.ItemType.PAGE_BREAK;
  }).length;

  Logger.log('Perguntas criadas: ' + perguntas + ' (esperado: 49)');
  Logger.log('Editar o formulário: ' + form.getEditUrl());
  Logger.log('Link para os participantes: ' + form.getPublishedUrl());
  Logger.log('Planilha de respostas: ' + planilha.getUrl());
}

function escolha(form, titulo, opcoes) {
  form.addMultipleChoiceItem().setTitle(titulo).setChoiceValues(opcoes).setRequired(true);
}

function escala(form, titulo, rotulos) {
  form.addScaleItem()
    .setTitle(titulo)
    .setBounds(1, 5)
    .setLabels(rotulos[0], rotulos[1])
    .setRequired(true);
}

function bloco(form, nome, itens) {
  form.addSectionHeaderItem().setTitle(nome);
  itens.forEach(function (par) { escala(form, par[0], par[1]); });
}
