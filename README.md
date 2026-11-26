# Gêmeo Digital do Porto de Santos — N3

Aplicativo Android em Kotlin, Jetpack Compose e Material 3 com os módulos Portos, Ferrovia FIPS e Rodovia. O projeto utiliza MVVM, dados locais de demonstração e integração HTTP/JSON com o LineupBackend fornecido pelo professor.

## Executar

Abra esta pasta no Android Studio. Use JDK 17, Android SDK 34 e dispositivo Android 9 (API 28) ou superior. Aguarde a sincronização das dependências e execute o aplicativo.

Uma instalação nova começa em **Modo Dados Mocados**. Os dados locais incluem 60 berços, 152 navios de catálogo, 153 atracações de novembro, as três tábuas de marés, dados ferroviários e 180 docas rodoviárias. Alterações locais são salvas no dispositivo. Para restaurar a demonstração, limpe os dados do aplicativo nas configurações do Android.

## Conectar ao backend do professor

1. Inicie o PostgreSQL e o LineupBackend na máquina do servidor, conforme os materiais fornecidos.
2. No aplicativo, abra **Configurações** e informe a URL apropriada.
   - Emulador na mesma máquina do servidor — `http://10.0.2.2:8080`.
   - Celular por USB — execute `adb reverse tcp:8080 tcp:8080` na máquina e use `http://localhost:8080`.
   - Celular por Wi-Fi — use o IP da máquina na mesma rede, como `http://192.168.0.21:8080`. A porta deve estar acessível.
3. Toque em **Salvar e Testar Conexão**. O teste consulta `GET /api/port/tides/active`.
4. Desative **Modo Dados Mocados** para ler e gravar no servidor. Use Atualizar para recarregar os dados.

A URL é persistida no aparelho. Falhas de conexão nas leituras acionam os dados de contingência e o indicador Offline. Escritas em modo conectado precisam da confirmação do servidor. Erros HTTP são apresentados na interface.

## Demonstração dos módulos

- **Portos** — Lineup com busca, 11 filtros de categoria, 5 berços por página, curva de maré, bloqueios de colisão/maré baixa, toque para editar, arraste e redimensionamento. Inclui cadastros de berços, cargas, navios, tábuas e lista de atracações. A duração pode ser calculada por `ceil(tonelagem / taxa diária)`. O mês ativo sincroniza o gráfico e a programação local. As tábuas contêm 48 leituras por dia.
- **Ferrovia** — consulta por data e hora da Pera anti-horária, moegas e chaves AMV, eixos/pátios, locomotivas, modal de vagões, alocações e chegadas. As posições dos vagões são renumeradas ao mover ou remover registros. Os limites são 140 vagões e 2,4 km.
- **Rodovia** — Gantt com 5 docas por página, 36 páginas, seleção de dia, slots de 15 minutos e edição por toque. Inclui docas, setores/Ecopátio, caminhões, cargas e agendamentos. Intervalos que atravessam a meia-noite aparecem nos dias correspondentes e participam da validação de colisões.

A API fornecida mantém as chegadas de locomotivas (`/api/rail/arrivals`) e as composições da consulta da Pera (`/api/rail/pera/state`) como recursos distintos. No modo conectado, o diagrama e o cronograma da Pera representam o estado retornado por essa consulta.

## Testes e APK

Com JDK 17 e SDK configurados, execute:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

O APK fica em `app/build/outputs/apk/debug/app-debug.apk`. Os testes verificam regras de colisão, marés, dados iniciais, conversão dos DTOs da API, slots mensais e ordenação ferroviária.

Para executar também os testes de integração, use uma instância do backend com banco separado para testes:

```sh
LINEUP_INTEGRATION_URL=http://localhost:18080 ./gradlew :app:testDebugUnitTest
```

Os testes de integração criam registros próprios e tentam removê-los ao concluir. Sem essa variável, esses testes são ignorados.

## Defesa

Demonstre os três módulos e Configurações com o modo local desativado. Crie e edite registros, atualize a tela e confirme a persistência no PostgreSQL e em `logs/http_requests.log` do servidor. A fluidez e a ergonomia precisam ser conferidas no emulador e em aparelho físico.

## Correções do backend e validação

A correção do servidor está em `backend-patches/LineupBackend-http500.patch`. Ela elimina o HTTP 500 na criação de agendamentos rodoviários e sincroniza a transportadora nos agendamentos vinculados após editar o cadastro do caminhão.

Aplique o patch na pasta do `LineupBackend` fornecido, informando o caminho do arquivo:

```sh
git apply --check /caminho/LineupBackend-http500.patch
git apply /caminho/LineupBackend-http500.patch
```

Reinicie o backend após a aplicação. Uma cópia que já contém as correções dispensa a aplicação do patch.

A compilação do APK e os 26 testes locais passaram. Com o backend corrigido, os quatro testes de integração também passaram em um PostgreSQL separado, incluindo criação, edição, exclusão, persistência e rejeição de sobreposição. A validação visual em emulador e aparelho físico continua pendente.
