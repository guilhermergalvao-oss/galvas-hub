# Galvas Hub — instruções para o Claude Code

Você está no notebook do **Guilherme (Galvão)**, Windows. Esta pasta é o projeto **Galvas Hub**:
um app Android pessoal (Kotlin + Jetpack Compose) para o celular dele, um **Samsung Galaxy A05**.
O código foi escrito em outro lugar e **ainda nunca foi compilado** — pode ter erros pequenos de compilação.

**Fale com ele sempre em português do Brasil, com palavras simples, passo a passo.**
Ele não é programador: quando precisar que ele faça algo no celular ou numa janela, diga exatamente onde tocar/clicar.
Não pergunte coisas técnicas que você mesmo consegue descobrir. Siga em frente sozinho sempre que possível.

## Objetivo (faça nesta ordem)

### 1. Preparar o ambiente
- Confira se o Android Studio está instalado (o SDK costuma ficar em `%LOCALAPPDATA%\Android\Sdk`).
  Se não estiver, peça para ele instalar em https://developer.android.com/studio (opções padrão, "Standard") e espere.
- Java: use o JDK que vem com o Android Studio (`C:\Program Files\Android\Android Studio\jbr`) definindo `JAVA_HOME` só na sessão, se precisar.
- Se não existir `local.properties`, crie com `sdk.dir=` apontando para o SDK (barras duplas `\\` no Windows).

### 2. Compilar e corrigir
- Rode `.\gradlew.bat assembleDebug`.
- **Corrija todos os erros de compilação** até dar `BUILD SUCCESSFUL`. Regras ao corrigir:
  - Mantenha todas as funções e o visual (cards escuros de vidro, brilho colorido, granulado, anéis, pastas de vidro, barra que sai da borda).
  - Prefira a correção mínima (import faltando, nome de API, tipo). Não remova funções para "fazer passar".
  - Se uma versão de biblioteca não existir, troque pela mais próxima que funcione.

### 3. Instalar no celular
- Peça para ele ativar a **Depuração USB** no celular, se `adb devices` não mostrar o aparelho:
  Configurações > Sobre o telefone > Informações do software > tocar 7 vezes em "Número de compilação";
  depois Configurações > Opções do desenvolvedor > ligar "Depuração USB"; ligar o cabo e tocar em "Permitir" no aviso do celular.
- `adb` fica em `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`.
- Rode `.\gradlew.bat installDebug` e abra o app: `adb shell am start -n com.galvas.hub/.MainActivity`.
- A assinatura usa `keystore/galvas-release.jks` + `keystore.properties` (já configurado no `app/build.gradle.kts`),
  igual às atualizações automáticas. **Nunca apague nem envie esses dois para o GitHub.**
- Se o celular já tiver uma versão com outra assinatura, peça licença e desinstale (`adb uninstall com.galvas.hub`).

### 4. Atualização automática pelo GitHub (estilo Play Store)
A conta do GitHub dele é **guilhermergalvao-oss**. O app procura versões em `guilhermergalvao-oss/galvas-hub`
(ver `app/src/main/java/com/galvas/hub/system/Updater.kt`).
- Se o GitHub CLI não estiver instalado: `winget install --id GitHub.cli -e` (depois abra um novo terminal) e `gh auth login` (ele faz o login no navegador).
- Crie o repositório **público** `galvas-hub` (precisa ser público para o celular baixar as versões sem senha) e envie o código para a branch `main`.
  Confira antes com `git status` que `keystore/` e `keystore.properties` **não** estão sendo enviados (o `.gitignore` já cuida disso).
- Configure os secrets do repositório:
  - `KEYSTORE_BASE64` = conteúdo de `keystore/galvas-release.jks` em base64
    (PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("keystore\galvas-release.jks")) | gh secret set KEYSTORE_BASE64`)
  - `KEYSTORE_PASSWORD` = valor de `storePassword` em `keystore.properties`
- Acompanhe o workflow `.github/workflows/build.yml` (`gh run watch`). Se falhar, corrija e envie de novo até publicar a Release com `galvas-hub.apk`.
- A partir daí, **toda mudança enviada para `main` vira uma versão nova** e o celular mostra "Nova versão disponível".

### 5. Galvas Hub no notebook
- Rode `notebook\Instalar.bat` (instala um ajudante que liga junto com o Windows).
- Se o Windows perguntar sobre o Firewall, peça para ele clicar em "Permitir acesso".
- No celular, na tela inicial do app, ligar o card **"Notebook"**. Com o cabo ligado, a janela do Hub deve abrir sozinha no notebook com a animação.
  Teste também pelo Wi-Fi (mesma rede): a página pede o PIN que aparece no card.

- **Ligar o notebook pelo celular (Wake-on-LAN)** — configure, explicando ao usuário o que está fazendo:
  1. PowerShell como administrador: `powercfg /h on` e desligar a "Inicialização rápida"
     (`reg add "HKLM\SYSTEM\CurrentControlSet\Control\Session Manager\Power" /v HiberbootEnabled /t REG_DWORD /d 0 /f`).
  2. Em cada placa de rede física (`Get-NetAdapter -Physical`): ativar "Wake on Magic Packet"
     (`Set-NetAdapterPowerManagement -Name <nome> -WakeOnMagicPacket Enabled`) e, no Gerenciador de Dispositivos,
     marcar "Permitir que este dispositivo ative o computador" + "Somente pacote mágico" (`powercfg /deviceenablewake "<nome do dispositivo>"`).
  3. Se o usuário quiser ligar com o notebook **desligado**, ele precisa ativar "Wake on LAN" na BIOS (explique como entrar na BIOS do modelo dele).
     Pelo Wi-Fi, a maioria dos notebooks só acorda da **suspensão/hibernação**; desligado de vez, normalmente só pelo cabo de rede.
  4. O ajudante já envia o MAC ao celular quando conecta. Teste: suspender o notebook e tocar em "Ligar notebook" no card Notebook.
- Atualizar o app pelo cabo sem abrir o Android Studio: `notebook\Atualizar-Celular.bat` (compila e instala). Confira se funciona.

### 6. Permissões no celular (explique uma de cada vez, com calma)
- Microfone, atividade física (passos), localização, calendário, fotos, notificações: aceitar quando o app pedir.
- **Não** declarar serviço de Acessibilidade nem leitura de notificações no manifesto: o banco dele trava transferências e o Play Protect bloqueia a instalação.
  As funções da versão 16 usam no lugar: "Aparecer sobre outros apps" + "Acesso ao uso" (`system/HubService.kt`), captura de tela oficial (`ShotActivity.kt`)
  e os avisos do Spotify (`system/MusicMix.kt`). O teste `LogicTest` falha se essas permissões voltarem.
- **Extras**: Mais > Barra e extras > ligar e liberar os itens 1 e 2.
- **Música**: no Spotify, Configurações > "Status de transmissão do dispositivo".
- **Acesso ao uso** → Galvas Hub (para o Diagnóstico mostrar os apps mais usados e para os Extras).
- **Não perturbe** → Galvas Hub (para os modos Silencioso/Foco).
- IA (opcional): chave grátis em https://aistudio.google.com/apikey, colada no card "IA" da aba Assistente.
  Sugestão: usar um modelo "flash-lite" no campo de modelo, porque o limite grátis diário é maior.

### 7. No fim
Faça um resumo curto do que funcionou e do que ficou pendente, em português simples.

## Mapa do projeto
- `app/src/main/java/com/galvas/hub/MainActivity.kt` — abas e navegação
- `ui/screens/` — telas (Início, Música, Tarefas, Hábitos, Assistente, Galeria, Navegação…) e cards
- `ui/components/Components.kt` — componentes visuais (vidro, anéis, pastas, barra de navegação)
- `system/` — serviços: bateria/música, Extras (`HubService`: barra lateral, volume por app, prints), notebook, atualizador, navegação, clima, agenda
- `data/HomeLayout.kt` + `ui/screens/HomeEditor.kt` — ordem e cards visíveis da tela inicial
- `app/src/test/` — testes; com `HUB_SAIDA=<pasta>` o `ScreensTest` salva um retrato de cada tela
- `voice/` — comandos de voz e IA (Gemini)
- `ui/face/FlameCharacter.kt` — personagem de fogo da IA (o fogo mexe quando fala) e o pet da sequência; `AssistActivity.kt` (assistente por cima de outros apps)
- `ui/screens/MarketScreen.kt`, `VaultScreen.kt`, `DiagnosticScreen.kt`, `ExtrasScreen.kt`, `CollageScreen.kt`, `ChallengeScreen.kt` (+ GameBreak em `system/Challenges.kt`), `ExamScreen.kt` (+ `system/Exam.kt`), `DiaryScreen.kt`, `MoreScreen.kt` — telas da aba Mais
- `system/WakePc.kt` — ligar o notebook (Wake-on-LAN) e papel de parede do notebook
- `app/src/main/assets/desktop/index.html` — página que abre no notebook
- `notebook/` — ajudante do Windows
- `cam/` — **Galvas Cam**, app de câmera separado (guia, Turbo, galeria e posts); ver `cam/LEIA-ME.md`. Sai em releases `cam-v*`, nunca como "latest" (senão o Hub baixaria o app errado)
- `LEIA-ME.md` — explicação de cada função para o usuário
