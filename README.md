# Kick TV (uso pessoal)

App simples para assistir lives do Kick no Fire TV / Android TV, inclusive em aparelhos antigos (Android 5.0+).
Fala direto com a API pública do Kick: sem login, sem rastreamento, sem servidores de terceiros.

Cliente **não oficial**, sem ligação com o Kick.

## Estado
- Etapa 1 (pronta): digitar o nome do canal e assistir a live em tela cheia.
- Próximas: busca, favoritos com status ao vivo, importação de favoritos pelo celular, qualidade, acabamento, voltar na live (VOD da live em andamento).

## Compilar
Requer JDK 17 e Android SDK (plataforma 35). Crie `local.properties` com `sdk.dir=...`.

```
gradlew testDebugUnitTest lintDebug assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```
