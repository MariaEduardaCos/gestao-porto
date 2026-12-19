# Guia detalhado de execução

Este documento reúne as instruções operacionais do Gêmeo Digital do Porto de Santos: backend, banco de dados, aplicativo Android, APK, testes, logs e solução de problemas. Para uma visão geral do projeto, volte ao [README principal](../README.md).

## 1. Pré-requisitos

### Backend

- JDK 25;
- Maven 3.9 ou superior;
- PostgreSQL 14 ou superior, com o serviço iniciado;
- acesso à internet na primeira compilação para baixar as dependências do Maven.

Confira se o Java usado pelo terminal e pelo Maven é o 25. Se houver mais de um JDK instalado, ajuste `JAVA_HOME` antes de iniciar o backend.

### Android

- JDK 17 para executar o Gradle;
- Android SDK 34;
- Android Studio, emulador ou dispositivo físico com Android 9 (API 28) ou superior.

O JDK 17 é requisito do build Android. O backend continua exigindo Java 25.

## 2. Executar com Docker Compose

Na raiz do repositório, com Docker e Docker Compose instalados:

```sh
docker compose up -d --build
```

O Compose sobe o PostgreSQL e a API. Por padrão, a API fica disponível na porta `8080`. Verifique:

```text
http://localhost:8080/api/highway/summary
```

Para encerrar os containers preservando o volume de dados:

```sh
docker compose down
```

Use `docker compose down -v` somente se quiser apagar também os dados desse ambiente Docker. Esse banco é separado de um PostgreSQL instalado diretamente no computador.

As variáveis opcionais de demonstração estão exemplificadas em [`.env.example`](../.env.example). Troque a senha padrão antes de usar o ambiente fora de uma demonstração local.

## 3. Executar o backend sem Docker

### 3.1 Criar o banco

Crie um banco PostgreSQL chamado `lineup_gravacao`, por exemplo pelo pgAdmin ou pelo `psql`. Se o banco já existir, reutilize-o para preservar os dados.

Não é necessário importar um script SQL: quando o banco está vazio, o backend cria as estruturas e carrega os dados iniciais de demonstração.

### 3.2 Configurar a conexão

Defina as variáveis de ambiente da fonte de dados para o PostgreSQL da sua máquina:

- `SPRING_DATASOURCE_URL`: URL JDBC do banco;
- `SPRING_DATASOURCE_USERNAME`: usuário do PostgreSQL;
- `SPRING_DATASOURCE_PASSWORD`: senha desse usuário;
- `SERVER_ADDRESS`: endereço de escuta da API; use `0.0.0.0` para aceitar conexões de outro dispositivo na rede local;
- `SERVER_PORT`: porta HTTP, normalmente `8080`.

As variáveis de ambiente têm prioridade sobre a configuração padrão do projeto. Não grave senhas reais em arquivos versionados.

### 3.3 Iniciar e verificar a API

A partir de `LineupBackend/`, inicie a aplicação com o Maven:

```sh
mvn spring-boot:run
```

Mantenha o terminal aberto enquanto usa o aplicativo. Depois que a inicialização terminar, abra:

```text
http://localhost:8080/api/highway/summary
```

A resposta JSON confirma que a API e o banco estão respondendo. Em um banco novo, o resumo rodoviário parte dos dados iniciais carregados pela aplicação.

Para encerrar apenas a API, pressione `Ctrl+C` no terminal do Maven. Os dados permanecem no PostgreSQL.

## 4. Instalar e conectar o aplicativo

### 4.1 Usar o APK de demonstração

O APK Android 1.2 está em [`../apk/LineupApp-N3-final.apk`](../apk/LineupApp-N3-final.apk), com checksum na mesma pasta. Ele pode ser instalado em um dispositivo com Android 9 ou superior. Se o Android solicitar autorização para instalar aplicativos da origem usada para abrir o arquivo, confirme apenas se o arquivo veio deste repositório.

### 4.2 Compilar pelo código-fonte

Abra `LineupApp/` no Android Studio ou execute os testes e a compilação de debug pelo wrapper do Gradle:

```sh
cd LineupApp
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

No Windows, use `gradlew.bat`. O APK de debug gerado fica em `app/build/outputs/apk/debug/app-debug.apk`.

### 4.3 Conectar ao backend

1. Conecte o celular e o computador à mesma rede Wi-Fi.
2. Descubra o IPv4 do computador nessa rede.
3. No aplicativo, abra a configuração do servidor REST.
4. Desative o modo de dados locais/mocados.
5. Informe o endereço no formato `http://IP_DO_COMPUTADOR:8080`.
6. Salve, teste a conexão e atualize os dados.

No celular, `localhost` aponta para o próprio celular, não para o computador. Antes de abrir o aplicativo, você também pode testar `http://IP_DO_COMPUTADOR:8080/api/highway/summary` no navegador do celular.

Se a conexão falhar, confira:

- se o backend continua em execução;
- se celular e computador estão realmente na mesma rede;
- se a rede não isola dispositivos entre si;
- se o firewall do computador permite entrada na porta configurada;
- se o IP informado corresponde à interface Wi-Fi usada pelo computador.

## 5. Dados e persistência

Um banco novo recebe catálogos e programações iniciais dos três módulos, incluindo os berços de demonstração. Alterações feitas em um computador ficam no PostgreSQL desse ambiente; clonar o repositório em outra máquina não transfere esses dados.

Para repetir uma demonstração com os mesmos cadastros, reutilize o mesmo banco. Para começar do estado inicial, use um banco novo ou um volume Docker novo, sabendo que isso descarta os dados do ambiente escolhido.

## 6. Logs e observabilidade

Quando o backend é iniciado a partir de `LineupBackend/`, o log HTTP fica em:

```text
LineupBackend/logs/http_requests.log
```

As chamadas registram método, caminho, status e `X-Request-Id`. As métricas separam tempos de processamento, escrita de auditoria e envio da resposta; elas não medem a renderização das telas no Android.

## 7. Testes

### Backend

Execute os testes com H2 isolado, sem apontar para o banco usado na demonstração:

```sh
cd LineupBackend
mvn test \
  "-Dspring.datasource.url=jdbc:h2:mem:lineup-test;DB_CLOSE_DELAY=-1" \
  -Dspring.datasource.driver-class-name=org.h2.Driver \
  -Dspring.datasource.username=sa \
  -Dspring.datasource.password= \
  -Dspring.jpa.hibernate.ddl-auto=create-drop \
  -Dlogging.http.dir=logs/testes
```

### Android

```sh
cd LineupApp
./gradlew :app:testDebugUnitTest
```

Os testes Android que escrevem no backend só devem ser ativados com `LINEUP_INTEGRATION_URL` apontando para um backend e banco descartáveis.

### Validação funcional

O roteiro, o checklist e os 46 casos de validação do grupo estão em [`../arquivosApresentacao/`](../arquivosApresentacao/). Os testes automatizados complementam, mas não substituem, a conferência visual dos fluxos no dispositivo.

## 8. Solução de problemas

| Sintoma | Verificação provável |
| --- | --- |
| Erro indicando versão do Java não suportada | O Maven está usando um JDK diferente do 25. |
| Falha de autenticação no PostgreSQL | Usuário, senha ou porta da URL JDBC não correspondem ao banco local. |
| Banco inexistente | Crie `lineup_gravacao` ou ajuste a URL para um banco existente. |
| Porta já em uso | Escolha outra `SERVER_PORT` e use a mesma porta no aplicativo. |
| API responde no PC, mas não no celular | Confira IP, rede Wi-Fi, isolamento entre dispositivos e firewall. |
| Aplicativo mostra dados locais | Desative o modo mocado e teste novamente a conexão com o servidor. |
| Dados diferentes em outro computador | Cada ambiente usa seu próprio PostgreSQL; o clone não transporta o banco. |

## 9. Materiais do grupo

A pasta [`../arquivosApresentacao/`](../arquivosApresentacao/) preserva o roteiro, o checklist, os casos de teste e consultas de conferência usados na entrega acadêmica. Esses materiais documentam o processo do grupo e não são necessários para executar o sistema.
