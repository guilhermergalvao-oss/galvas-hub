# Galvas Hub — como instalar no celular

> **Compatível com banco.** O app não usa Acessibilidade nem leitura de notificações, porque elas faziam o banco travar
> transferências e o Play Protect bloquear a instalação. As funções da versão 16 voltaram por outro caminho, em
> **Mais > Barra e extras**. A única que não volta é o auto clique, que só existe com Acessibilidade.

## 1. Abrir no computador
1. Instale o **Android Studio** (versão Ladybug ou mais nova): https://developer.android.com/studio
2. Descompacte esta pasta `GalvasHub`.
3. No Android Studio: **File > Open** e escolha a pasta `GalvasHub`.
4. Espere a barra de baixo terminar o "Gradle Sync" (na primeira vez demora alguns minutos e precisa de internet).

## 2. Passar para o celular
1. No celular: **Configurações > Sobre o telefone > Informações do software** e toque 7 vezes em **Número de compilação** (libera o "Modo do desenvolvedor").
2. Em **Configurações > Opções do desenvolvedor**, ligue **Depuração USB**.
3. Ligue o celular no PC pelo cabo e aceite o aviso que aparecer no celular.
4. No Android Studio, escolha o celular lá em cima e clique no ▶ (Run). O app instala e abre.

Para gerar um APK solto: **Build > Build App Bundle(s) / APK(s) > Build APK(s)**.

## 3. Primeira vez no app
- Aceite as permissões de **microfone**, **atividade física** (passos), **localização** (clima) e **calendário** (agenda).
- Na aba **Música**, siga os passos para ligar os avisos do Spotify e ver capa, nome e tempo da música.

## Arrumar a tela inicial
- Toque no botão de ajustes, no canto de cima da tela inicial. Arraste pelas barrinhas para mudar a ordem e toque no olho
  para esconder um card. "Voltar ao padrão" desfaz tudo. A sua arrumação também vai no backup.

## Usar sem abrir o app
- **Widget:** segure numa área vazia da tela inicial > Widgets > Galvas Hub. Mostra passos, tarefas e hábitos e tem botões de tocar/pausar e de microfone.
- **Atalho "Falar":** segure o ícone do app e toque em "Falar" (dá pra arrastar o atalho pra tela inicial).
- **Configurações rápidas:** puxe a barra de cima, toque no lápis (editar) e arraste o bloco "Falar com o Hub".
- **Botão lateral do Samsung:** Configurações > Recursos avançados > Tecla lateral > Pressionar duas vezes > Abrir app > Galvas Hub.

## Backup e lembrete
- **Backup:** no fim da tela inicial, "Exportar" salva um arquivo .json; "Importar" restaura em outro celular.
- **Lembrete:** na aba Hábitos, card "Lembrete diário" (padrão 20:00). Só avisa se faltar algum hábito do dia.

## Barra e extras (aba Mais)
Ligue a chave e libere as duas permissões que aparecem ali: "Aparecer sobre outros apps" e "Acesso ao uso".
- **Barra lateral**: alcinha na borda direita, por cima de qualquer app. Toque ou puxe para abrir.
- **Banco**: a barra some sozinha quando você abre um app de banco. Dá para escolher outros apps também.
  Se o banco reclamar mesmo assim, desligue a chave (ou toque em "Desligar os extras" no aviso fixo do Hub).
- **Volume por app** (fica na aba Música): adicione os apps e defina o volume de cada um. Quando você troca de app, o volume muda
  em cerca de 1 segundo; se ajustar dentro de um app, ele aprende. Players como o Spotify podem ganhar "♪ som independente".
  Se o ♪ não aparecer: Configurações do Spotify > Reprodução > Equalizador (só abrir uma vez já ajuda).
Se o Android disser "configuração restrita": Configurações > Apps > Galvas Hub > ⋮ (canto de cima) > "Permitir configurações restritas".

## Barra lateral: transparência e roda de apps
- No card "Barra lateral" (em Mais > Barra e extras): ajuste a transparência e escolha os apps da roda.
- Na barra aberta, o botão de cima alterna entre a **roda de apps** e o **painel** (anéis + botões).
- Roda: arraste para cima/baixo para girar; toque no ícone ou no nome do app da frente para abrir.

## Galeria e pastas
- Tela inicial > card "Galeria": álbuns em pastas de vidro, carrossel em destaque, grade e visualizador.
- "Minhas pastas": crie pastas e guarde fotos, PDFs, documentos ou qualquer arquivo (o arquivo original fica onde está).
  (já tem uma tarefa de lembrete na sua lista).

## Modos rápidos
Na barra lateral, botão do meio (ícone de ajustes): volume em pílula + Som, Vibrar, Silencioso e Foco.
Silencioso e Foco pedem a permissão "Não perturbe" uma vez. Também por voz: "modo foco", "modo silencioso", "modo normal".

## Gráficos da semana
Aba Hábitos > "Passos · 7 dias" (linha com média e pico) e "Hábitos cumpridos" (barras por dia).
O histórico de passos começa a ser guardado a partir do primeiro dia de uso.

## IA no assistente (Gemini, grátis no limite diário)
Aba Assistente > card "IA" > "ligar" > crie a chave em aistudio.google.com/apikey e cole.
Comandos do celular continuam sem internet; o que não for comando vai para a IA.
Se der "modelo não encontrado", troque o nome do modelo no mesmo card.

## Navegação (sem Google Maps)
Tela inicial > card "Navegação" (ou fale "me leva para …"). Busca pelo OpenStreetMap, rota pelo OSRM, GPS do celular.
Card no estilo da referência: distância até a próxima curva, seta, etiqueta verde com a rua/saída,
e ao lado a barra da viagem com horário de chegada, minutos e km restantes. Tem aviso por voz e recalcula se sair da rota.
Não tem mapa desenhado (só o card) e o servidor de rotas é público, para uso leve — perfeito para uso pessoal.

## Analisar a tela e tirar prints
O Android sempre pergunta antes de capturar: toque em Iniciar. Para analisar, a IA precisa estar ligada.
- Por voz no assistente: "analisa minha tela", "o que é esse erro na tela?", "tira um print".
  O app sai da frente, tira o print do que estava aberto e mostra a resposta num card por cima.
- Por botão: na barra lateral (painel), olho roxo = analisar; ícone de print = só salvar.
- Prints salvos em Imagens/Galvas Hub (aparecem na galeria do app).
- No card da análise, "Perguntar mais" abre o assistente com o print anexado: as próximas perguntas usam o print.
- O app nunca lê a tela sozinho: só quando você pede.

## Galvas Hub no notebook
- No notebook, rode uma vez `notebook/Instalar.bat` (o ajudante liga junto com o Windows).
- No celular, ligue o card "Notebook" na tela inicial.
- Conectou o cabo (com Depuração USB) ou está no mesmo Wi-Fi → a janela do Hub abre sozinha no notebook,
  com os cards saindo voando de um celular desenhado no meio da tela. No celular aparece a animação "Migrando para o notebook".
- Pelo Wi-Fi, a primeira vez pede o PIN que aparece no card "Notebook".
- Dá pra marcar tarefas, hábitos, criar notas e controlar a música pelo notebook. Desconectou → os cards voltam para o celular.

## Personagem, pet e logo
- Assistente: personagem de fogo (amarelo = normal, roxo = quando não entende ou dá erro). Quando fala, o fogo balança e brilha a cada palavra.
  Dá para trocar para o "Rosto colagem" no card "Visual do assistente".
- Pet da sequência: o fogo da cabeça cresce conforme os dias seguidos; sequência zerada = pet apagado (sem cor).
- Ícone do app: a logo vermelha.

## Hábitos em grade e Humor
- Aba Hábitos: cards coloridos com quadradinhos (10 semanas). Toque em "Check-In" (toque de novo = ✓ x 2…; segure para desfazer).
  Toque no card para ver sequência, maior sequência, total, horário médio, meta de 30 dias e registros por mês.
- Botão "Humor" no topo da aba: check-in com a carinha e o medidor (arraste para os lados), o que está fazendo/onde/com quem,
  resumo do ano (um quadradinho por dia) e gráfico da semana.

## Respostas por notificação
Na aba Assistente: "Falar", "Auto" (fala, mas no silencioso/vibrar manda notificação) ou "Notificar" (sempre notificação).

## Atualização automática (estilo loja)
- A pasta `keystore/` e o arquivo `keystore.properties` são a "chave" que assina o app. Guarde uma cópia
  (ex.: no Google Drive). Eles NÃO vão para o GitHub. Com eles, qualquer computador consegue atualizar o app.
- Depois da primeira instalação pelo Android Studio, as próximas versões chegam sozinhas:
  o GitHub monta o app a cada mudança e o card "Nova versão disponível" aparece na tela inicial → "Atualizar agora".
- Na primeira atualização o Android pede para permitir "Instalar apps desconhecidos" do Galvas Hub (uma vez só).

## Relógio da tela inicial
- Igual ao da tela de bloqueio do seu celular: hora em cima, minutos embaixo, fonte serifada grossa (Abril Fatface) em lilás, com data e clima embaixo.

## Aba "Mais"
- **Bolsa e Bitcoin**: letreiros de LED com BTC, ETH, IBOV, dólar e ações da B3 (PETR4, VALE3…). Atualiza a cada minuto.
  Dá para adicionar/tirar ativos e informar quanto você tem para ver o saldo. Cotações da CoinGecko e Yahoo Finance.
- **Cofre**: metas em forma de cartões de carteira. Só registra o que você guardou (o dinheiro fica no seu banco); tem botão para abrir o app do banco.
- **Diagnóstico**: RAM, armazenamento, temperatura, economia de energia, apps mais usados e dicas do que está deixando o celular lento.

## Notebook: ligar pelo celular e papel de parede
- Card **Notebook** > **Ligar notebook**: manda o "pacote mágico" pela rede de casa. Funciona com o notebook em suspensão/hibernação
  (desligado de vez só se a BIOS e a placa de rede permitirem). O celular aprende o endereço do notebook na primeira conexão.
- **Fundo do notebook**: escolha uma foto no celular e ela vira o papel de parede da janela do Hub no notebook.
- **Atualizar-Celular.bat** (pasta notebook): compila e instala a versão nova no celular pelo cabo, sem abrir o Android Studio.

## Música: roda de capas
- **Barra lateral > ícone de nota musical**: as capas num arco grande (estilo "People / Works"). Gire e toque na capa da frente
  para tocar. Mostra as últimas que você ouviu (precisa dos avisos do Spotify ligados; a aba Música ensina).
- A capa vem da internet: do Spotify ou, se não achar, do catálogo da Apple (só o nome da música é enviado).

## Desafios (aba Mais)
- No fim de semana (ou todo dia, se marcar "férias"), quando você está em casa, chega um desafio rápido:
  físico, alongamento, leitura, mente, saúde, organizar, criativo ou estudo. Você escolhe nível, quantas vezes por dia,
  horário e tipos. "Feito ✓" conta no hábito "Desafios" (sequência). "Estou em casa agora" salva a casa.
- **Caça ao tesouro**: "ache e fotografe" (ex.: algo vermelho + uma colher). Toque em "Tirar foto" e a IA confere.
- **Pausa do jogo**: jogando no celular por 60 min seguidos (dá para mudar para 30 a 120), chega um desafio físico. Vale todo dia.
  Precisa dos extras ligados.

## Modo prova (aba Mais)
- No Leitor de documentos, mande a apostila e toque em "📝 Modo prova": a IA cria umas 25 perguntas de múltipla escolha.
- Coloque a data da prova. Todo dia, no horário escolhido, o app lembra de treinar 10 minutos até a prova.
- Mostra quantas acertou, minutos do dia e quantos dias seguidos você treinou. Por voz: "modo prova".

## Diário de voz (aba Mais)
- Fale como foi o dia (pode falar várias vezes ou corrigir digitando). A IA escreve um resumo curto e entende o humor.
- Cada página também entra no Humor (etiqueta "Diário"). Por voz: "meu diário".

## Quadro (aba Mais)
- Escolha várias fotos e o tamanho (10×15 até 50×70 cm, A4, A3 ou qualquer medida). O app tira o fundo de cada foto
  (recorte do Google, no próprio celular) e monta uma colagem em folha branca, ocupando o quadro todo.
- Toque numa foto para alternar "sem fundo"/"original"; "Misturar" muda a ordem; ajuste a margem e o espaço entre as fotos.
- "Salvar quadro" gera a imagem no tamanho de impressão (300 dpi; quadros muito grandes usam um pouco menos)
  em Fotos › Pictures › GalvasHub. Na gráfica, peça para imprimir no tamanho escolhido, em 100% (sem cortar).

## Rotina (aba Mais)
- **Modo foco**: timer de 15/25/50 min. Silencia o celular (Não perturbe), tira as redes sociais da barra lateral e, quando acaba,
  marca o hábito "Foco" (conta na sequência). Por voz: "modo foco de 50 minutos" / "para o foco".
- **Gastos**: fale "gastei 15 reais no lanche" ou anote na tela. Categorias automáticas, gráfico do mês, comparação com o mês passado
  e ligação com o Cofre. Por voz: "quanto gastei".
- **Leitor de documentos**: foto das páginas (ou PDF até 15 MB) e a IA resume, explica, cria perguntas de prova ou responde dúvidas.
- **Resumo da manhã**: no primeiro desbloqueio da manhã (5h–11h, ajustável) o personagem fala clima, agenda, tarefas, sequência e gastos.
  Sem os extras ligados, ele fala quando você abre o Hub de manhã. Por voz: "resumo do dia".
- **Backup automático**: todo dia salva `Downloads/GalvasHub/galvas-hub-backup.json` (tudo, menos senhas/tokens).
  Opcional: também num repositório privado do GitHub com um token. Para restaurar: card Backup > Importar.

## Onde mexer
| O que | Arquivo |
|---|---|
| Seu nome e cores | `ui/theme/Theme.kt` |
| Comandos de voz | `voice/Voice.kt` (classe `CommandEngine`) |
| Tela inicial | `ui/screens/HomeScreen.kt` |
| Componentes visuais (cards, anéis, pasta, barra) | `ui/components/Components.kt` |

## Comandos de voz
"adicionar tarefa …", "anotar …", "quais são minhas tarefas", "marcar hábito …",
"pausar / tocar / próxima música", "aumentar o volume", "volume 50",
"ligar/desligar a lanterna", "abrir WhatsApp", "que horas são", "que dia é hoje",
"como está a bateria", "quantos passos eu dei", "como está o clima",
"o que eu tenho na agenda hoje", "marcar compromisso …", "alarme às 6 e 30",
"qual meu próximo alarme", "timer de 10 minutos", "ajuda".
