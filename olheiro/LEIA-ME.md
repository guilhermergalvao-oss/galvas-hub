# Olheiro

App Android de câmera: dicas na tela, melhoria de foto e vídeo, galeria própria e montagens para postar. Funciona sem internet. Não faz parte do Galvas Hub.

## Regras do projeto
- A IA só localiza rosto e recorta a pessoa. Ela nunca gera nem altera o rosto.
- A pessoa não edita nada: melhoria e montagem são automáticas.
- As dicas aparecem só como desenho na bolinha amarela, no canto inferior direito.
- A foto original fica sempre guardada.

## Onde está cada coisa
- `src/`: parte Android em Java (WebView, arquivos, compartilhar, finalizar vídeo)
- `assets/www/js/app.js`: telas, câmera, foto, vídeo e galeria
- `assets/www/js/dicas.js`: decide a dica e guarda os desenhos
- `assets/www/js/melhorar.js`: soma de fotos, luz, cor, ruído, nitidez e nota
- `assets/www/js/montagem.js`: estilos de post
- `assets/www/js/rosto.js`: detector de rosto e recorte
- `assets/www/js/store.js`: arquivos da galeria
- `gerar.sh`: gera o APK. A chave (`chave.jks`) fica fora do repositório, com o dono; sem ela, o script cria outra, e o APK não atualiza o já instalado.

## Situação
Testado no navegador com câmera simulada. Ainda não testado em aparelho real (alvo: Samsung Galaxy A05). Os pontos por confirmar nele são câmera, gravação de vídeo, compartilhar e salvar na galeria do celular.
