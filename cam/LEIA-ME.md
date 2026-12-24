# Galvas Cam

App de câmera separado do Galvas Hub (os dois ficam instalados ao mesmo tempo).

## O que ele faz
- **Guia**: olha a imagem e diz o que mudar (nível, luz, ângulo, distância, zoom, posição), com nota de 0 a 100. Fica verde quando está bom. Quando a dica é de zoom, tocar nela já aplica.
- **Turbo**: melhora fotos e vídeos só com edição, sem IA: limpa granulado, corrige cor, abre sombras, dá contraste e nitidez. Na foto dá para tocar em "Ver antes". No vídeo, o original fica guardado e sai uma cópia melhorada.
- **Galeria**: só o que foi feito no app (pasta GalvasCam). Segure uma foto para escolher várias.
- **Criar post**: escolha até 12 fotos e ele acha a cor que combina e monta um carrossel. São 8 modelos, com embaralhar, trocar foto, cor, textos e formatos 3:4, 4:5 e 9:16.

Botão de volume tira a foto. Toque na tela para focar e arraste para cima/baixo para clarear/escurecer.

O recorte da pessoa (só nos posts) usa um recurso do Google Play que roda no próprio celular. Na primeira vez precisa de internet para baixar.

## Mapa do código (`src/main/java/com/galvas/cam`)
- `core/` — a matemática, sem nada do Android: `Guide.kt` (dicas), `Enhance.kt` (Turbo), `Colors.kt` (paleta e papel amassado)
- `camera/` — `Engine.kt` (câmera e sensores) e `CameraScreen.kt` (tela)
- `media/` — salvar, fila de trabalho, Turbo de foto e de vídeo (`VideoTurbo.kt` repete os passos do `Enhance.kt` em GLSL: mudou um, mude o outro)
- `post/` — `Templates.kt` (modelos), `Stickers.kt` (adesivos), `Renderer.kt` (desenho), `Studio.kt` (criação), `PostScreen.kt` (tela)

Modelo novo = mais um `Template(...)` na lista de `Templates.kt`; ele aparece sozinho no app.

## Testes
`./gradlew :cam:testDebugUnitTest`. Para ver os desenhos: `CAM_FOTOS=<pasta com .jpg> CAM_SAIDA=<pasta>` antes do comando.

Fontes: Archivo, Anton e Sacramento (Google Fonts, licença SIL Open Font License).
