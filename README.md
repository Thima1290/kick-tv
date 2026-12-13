# Kick TV (uso pessoal)

App para assistir lives do Kick no Fire TV / Android TV, inclusive em aparelhos antigos
(Android 5.0+, testado num Fire TV Stick 4K de 1ª geração com Fire OS 6).
Fala direto com a API pública do Kick: sem login, sem rastreamento, sem servidores de terceiros.

Cliente **não oficial**: não é feito, mantido nem apoiado pelo Kick. "Kick" é marca de seus donos;
o nome aparece aqui só para dizer com qual serviço o app funciona.

## O que faz
- Busca enquanto digita, com teclado próprio na tela e autocompletar.
- "Seguindo": canais favoritos com miniatura da live, espectadores e categoria.
- Importar favoritos pelo celular (QR code + código, na rede local).
- Player HLS com escolha de qualidade (botão ☰), reconexão automática.
- Voltar na live: ⏪ abre a gravação da live em andamento; Voltar retorna ao ao vivo.
- Vídeos anteriores do canal (abre ao escolher um canal offline).

## Controle remoto
| Onde | Botão | Faz |
|---|---|---|
| Busca | ⏪ / ⏩ / ⏯ | apaga / completa / abre o primeiro |
| Lista | segurar OK | seguir / deixar de seguir |
| Player | ⏪ ⏩ | volta na live; na gravação pula 30 s (segurar acelera) |
| Player | ◀ ▶ | na gravação ou vídeo, pula 10 s |
| Player | OK / ⏯ | pausa |
| Player | ☰ | troca a qualidade |

## Compilar
Requer JDK 17 e Android SDK (plataforma 35). Crie `local.properties` com `sdk.dir=...`.

```
gradlew testDebugUnitTest lintDebug assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Créditos
- Fonte [Inter](https://rsms.me/inter/) (SIL Open Font License 1.1).
- Ícones [Material Symbols](https://github.com/google/material-design-icons) (Apache 2.0).
