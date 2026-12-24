# Galvas Cam

App de câmera separado do Galvas Hub (os dois ficam instalados ao mesmo tempo).

## O que ele faz
- **Guia**: olha a imagem e diz o que mudar (nível, luz, ângulo, distância, zoom, posição), com nota de 0 a 100. Fica verde quando está bom. Quando a dica é de zoom, tocar nela já aplica.
- **Turbo**: melhora fotos e vídeos só com edição, sem IA: limpa granulado, corrige cor, abre sombras, dá contraste e nitidez. Na foto dá para tocar em "Ver antes". No vídeo, o original fica guardado e sai uma cópia melhorada.
- **Galeria**: só o que foi feito no app (pasta GalvasCam). Segure uma foto para escolher várias.
- **Criar post**: escolha até 12 fotos e ele acha a cor que combina e monta um carrossel. São 27 modelos.
  - **Mover**: toque numa peça e arraste. Dois dedos mudam tamanho e giro. Se ela estiver atrás de outra, toque de novo no mesmo lugar para pegar a de trás.
  - **Camadas**: a lista mostra o que está na frente em cima; as setas mudam a ordem e o olho esconde.
  - **Adicionar**: foto, foto sem fundo e 26 adesivos e textos.
  - **Duas pessoas na foto**: aparecem "Juntos", "Só a pessoa 1", "Só a pessoa 2" e "Fazer uma página de cada".
- **Referências** (Criar > Minhas referências): guarda fotos de inspiração. Tocando em uma:
  - *Fazer igual com as minhas fotos*: nas referências que já são montagens, abre o modelo igual com as suas fotos (tabela `recipes` em `Refs.kt`).
  - *Copiar a pose*: ela aparece apagada na câmera. Depois da foto, "Me colocar na referência".
  - *Refazer comigo (com IA)*: junta até 3 fotos suas, a referência e um pedido pronto e abre no app de IA que você escolher (Gemini, ChatGPT…). A IA cria uma foto nova sua naquele estilo. Aqui as fotos **saem do celular**. O pedido fica em `Remake.kt`.
  - *Colar meu recorte*: sem IA na nuvem; a pessoa sai e a sua foto entra na mesma posição e tamanho.
  - *Vestir este look*: recorta as roupas e ajusta no seu corpo. É uma colagem, não uma foto real; dá para acertar cada peça com o dedo.

Botão de volume tira a foto. Toque na tela para focar e arraste para cima/baixo para clarear/escurecer.

O recorte da pessoa e a leitura da pose usam IA que roda no próprio celular (a foto não é enviada). O recorte principal (Google Play) precisa de internet na primeira vez, para baixar. Cada recorte é conferido (`core/Mask.kt`); se vier picotado, entra o de reserva, que já vem no app.

`cam/referencias/inicial/*.jpg` são as referências que já vêm no app. A pasta **não vai para o GitHub** (são fotos de outras pessoas e o repositório é público), então a versão montada pelo GitHub começa sem elas.

## Mapa do código (`src/main/java/com/galvas/cam`)
- `core/` — a matemática, sem nada do Android: `Guide.kt` (dicas), `Enhance.kt` (Turbo), `Colors.kt` (paleta e papel amassado)
- `camera/` — `Engine.kt` (câmera e sensores) e `CameraScreen.kt` (tela)
- `media/` — salvar, fila de trabalho, Turbo de foto e de vídeo (`VideoTurbo.kt` repete os passos do `Enhance.kt` em GLSL: mudou um, mude o outro)
- `post/` — `Templates.kt` (modelos), `Decals.kt` e `Stickers.kt` (adesivos), `Page.kt` (a página), `Renderer.kt` (desenho e camadas), `Vision.kt` (recorte, pose, apagar, vestir), `Studio.kt` (criação), `Editor.kt` e `PostScreen.kt` (telas)
- `refs/` — referências

Modelo novo = mais um `Template(...)` na lista de `Templates.kt`; ele aparece sozinho no app.

## Testes
`./gradlew :cam:testDebugUnitTest`. Para ver os desenhos: `CAM_SAIDA=<pasta>` antes do comando. Eles usam bonecos desenhados (`Doll.kt`).

Fontes do Google Fonts: Archivo, Anton, Sacramento e Gochi Hand (SIL Open Font License) e Permanent Marker (Apache 2.0).
