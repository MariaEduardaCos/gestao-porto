# LineupApp — Android N3

Aplicativo Android 1.2 (versionCode 3), em Kotlin, Jetpack Compose e Material 3. Inclui Portos, Ferrovia FIPS e Rodovia, com dados locais de demonstração e integração ao LineupBackend.

O [README principal](../README.md) explica como iniciar o backend em outro computador, instalar o APK sem USB e conectar o celular por Wi-Fi. O servidor completo está em `../LineupBackend`; não é necessário aplicar patches antigos sobre essa cópia.

## Compilar

Abra esta pasta no Android Studio. Configure JDK 17 para o Gradle e Android SDK 34. O aplicativo requer Android 9/API 28 ou superior.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

No Windows, use `gradlew.bat`. O APK fica em `app/build/outputs/apk/debug/app-debug.apk`.

## Usar a API

Uma instalação nova começa em modo local. No menu Config, desligue Modo Dados Mocados, informe `http://IP_DO_COMPUTADOR:8080`, toque Salvar e Testar Conexão e atualize os dados. O IP precisa ser o do computador executando o backend na mesma rede do celular.

As falhas de leitura podem ativar dados de contingência; confira o indicador da API. Escritas em modo conectado precisam da confirmação do servidor. Após timeout de exclusão do catálogo de navios, o app consulta a API para confirmar o resultado e orienta atualizar se continuar incerto.

O roteiro de gravação, os 46 casos e a divisão em dois integrantes estão em `../arquivosApresentacao`. A validação visual deve ser feita no Android.

## Observações de rede

Caso o teste de conexão falhe, verifique se o computador e o dispositivo Android estão na mesma rede local e se o firewall do sistema operacional permite tráfego de entrada na porta `8080`.
