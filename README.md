# Gêmeo Digital do Porto de Santos — N3

Aplicativo Android em **Kotlin, Jetpack Compose e Material 3**, com módulos de **Portos, Ferrovia e Rodovia** e API **Spring Boot + PostgreSQL**. Esta entrega inclui os fontes completos dos dois projetos, o APK Android **1.2 (versionCode 3)** e o roteiro de testes.

## Como executar o backend sem Docker

Este é o caminho principal para a gravação em outro computador. O backend roda pelo Maven e usa o PostgreSQL instalado nesse computador. Para usar o APK pronto, não precisa de Android Studio, emulador ou cabo USB. O celular se conecta por Wi-Fi.

### Baixar o projeto e instalar os programas

Baixe este repositório pelo botão **Code → Download ZIP** e extraia a pasta, ou clone:

```sh
git clone https://github.com/MariaEduardaCos/gestao-porto.git
cd gestao-porto
```

No computador do backend, instale:

- **JDK 25**. O backend exige Java 25, conforme o `pom.xml`.
- **Maven 3.9 ou superior**, disponível no PATH do terminal.
- **PostgreSQL 14 ou superior**, com o serviço iniciado. Anote a senha do usuário `postgres` e a porta escolhida na instalação, normalmente **5432**. O pgAdmin pode ser usado para criar e consultar o banco.

Abra um novo terminal após instalar e confira:

```sh
java -version
mvn -version
```

O Java exibido nos dois comandos deve ser **25**. Se o Maven mostrar outro Java, ajuste `JAVA_HOME` para o JDK 25 e abra o terminal novamente. Faça a instalação e o primeiro início **com internet antes da aula**, pois o Maven precisa baixar dependências.

### 1. Criar o banco e iniciar a API

**Somente na primeira execução nesse computador**, abra o pgAdmin, conecte-se ao servidor PostgreSQL com o usuário `postgres` e crie o banco **`lineup_gravacao`**: botão direito em **Databases → Create → Database**, nome `lineup_gravacao`, proprietário `postgres`, e **Save**.

Alternativamente, se o comando `psql` estiver disponível no terminal, execute:

```sh
psql -h localhost -p 5432 -U postgres -d postgres -c "CREATE DATABASE lineup_gravacao;"
```

Digite a senha do PostgreSQL quando solicitada. Se o banco já existe, **use o banco existente**. Não o exclua para repetir a gravação. Não é necessário importar SQL: o backend cria as tabelas e carrega os dados iniciais quando o banco está vazio.

Abra o terminal na pasta extraída que contém `LineupBackend`. Escolha o bloco do seu sistema, substitua **`SUA_SENHA`** pela senha do PostgreSQL e confira a porta **5432**.

**Windows — PowerShell:**

```powershell
$env:SPRING_DATASOURCE_URL='jdbc:postgresql://localhost:5432/lineup_gravacao'
$env:SPRING_DATASOURCE_USERNAME='postgres'
$env:SPRING_DATASOURCE_PASSWORD='SUA_SENHA'
$env:SERVER_ADDRESS='0.0.0.0'
$env:SERVER_PORT='8080'
cd LineupBackend
mvn spring-boot:run
```

**Linux/macOS — terminal:**

```sh
export SPRING_DATASOURCE_URL='jdbc:postgresql://localhost:5432/lineup_gravacao'
export SPRING_DATASOURCE_USERNAME='postgres'
export SPRING_DATASOURCE_PASSWORD='SUA_SENHA'
export SERVER_ADDRESS='0.0.0.0'
export SERVER_PORT='8080'
cd LineupBackend
mvn spring-boot:run
```

Os comandos são alternativas: execute somente o bloco do seu sistema. Se você já está dentro de `LineupBackend`, não repita `cd LineupBackend`. Se sua senha contém uma aspa simples, configure a variável de senha pela interface de variáveis de ambiente do sistema, em vez de colá-la entre as aspas do exemplo.

O arquivo `application.properties` tem uma configuração antiga em **5433**. As variáveis acima substituem essa configuração: use a porta, o usuário e a senha do PostgreSQL **desse computador**. O arquivo `.env` não é carregado por esse comando Maven.

**Deixe esse terminal aberto durante toda a gravação.** Aguarde `Started Main` e o término da carga inicial. Abra no navegador do computador:

```text
http://localhost:8080/api/highway/summary
```

Deve aparecer JSON com `totalLines: 180` em um banco novo. Só prossiga para o celular depois que esse endereço responder. Caso a porta `8080` já esteja ocupada por outro serviço local, ajuste `SERVER_PORT` antes de iniciar o Maven.

Para parar o backend, pressione **Ctrl+C** nesse terminal. Para iniciar novamente, configure as mesmas variáveis e execute `mvn spring-boot:run` na pasta `LineupBackend`. Os dados ficam no PostgreSQL e permanecem após parar a API ou fechar o aplicativo. O serviço do PostgreSQL também precisa estar ativo na próxima execução.

### Atalho apenas para o computador Linux original da gravação

Neste computador do projeto, o ambiente já preparado usa um banco próprio na pasta `.runtime/gravacao`, porta **5545**, e caminhos locais para Java/Maven. Na raiz do projeto, execute:

```sh
bash iniciar_gravacao.sh
```

Mantenha esse terminal aberto. Se o backend antigo ainda estiver rodando, encerre-o com Ctrl+C antes de iniciar a versão corrigida. Para parar pelo script, use `bash parar_gravacao.sh` em outro terminal na raiz do projeto. Não remova `.runtime/gravacao`: ali estão os dados desse ambiente.

Esse atalho depende da preparação deste computador. Em outro computador, siga a instalação e os comandos Windows/Linux acima. A pasta `.runtime` não acompanha o GitHub.

## 2. Instalar o APK sem USB

Baixe o [APK 1.2](apk/LineupApp-N3-final.apk?raw=true) para um celular Android 9 ou superior. Se a versão 1.2 já está instalada, pode continuar com ela.

Envie o arquivo `apk/LineupApp-N3-final.apk` para o celular por Drive ou outro meio de sua preferência e abra-o no Android. Se o sistema solicitar, permita a instalação para o aplicativo que abriu o arquivo. Depois de instalar, abra **Gêmeo Digital - Porto de Santos**.

O APK tem o mesmo certificado da versão 1.2 anteriormente entregue. Pode atualizar essa instalação sem desinstalá-la. Se houver outra versão assinada por uma chave diferente, preserve os dados necessários antes de substituir a instalação.

## 3. Conectar o celular ao computador da sala

1. Conecte os dois à **mesma rede Wi-Fi**.
2. Descubra o IPv4 do computador: `ipconfig` no Windows; `hostname -I` ou `ip addr` no Linux. Use o endereço da conexão Wi-Fi que comunica com o celular.
3. No celular, abra o menu → **Config** / **Configuração de Servidor REST**.
4. Desative **Modo Dados Mocados (Offline)**.
5. Preencha a URL com o IP do computador, por exemplo:

   ```text
   http://192.168.1.50:8080
   ```

6. Toque **Salvar e Testar Conexão** e confira HTTP 200 / API online.
7. Toque a seta circular **Atualizar dados** no alto da tela.

`192.168.1.50` é somente um exemplo. O IP `192.168.1.118` usado na gravação anterior pode ser diferente na sala. No celular, `localhost` aponta para o próprio celular.

Antes de abrir o aplicativo, teste também no **navegador do celular**:

```text
http://IP_DO_COMPUTADOR:8080/api/highway/summary
```

Se funciona no PC, mas não no celular, confira a rede e a permissão de entrada TCP 8080 no firewall do computador. Algumas redes institucionais isolam os dispositivos; nesse caso, use uma rede/hotspot que permita comunicação entre o celular e o PC. O endereço REST no app precisa acompanhar o IP dessa rede.

Se o terminal mostrar que a porta 8080 está ocupada, escolha 8081: antes de iniciar o Maven, use `$env:SERVER_PORT='8081'` no PowerShell ou `export SERVER_PORT='8081'` no Linux/macOS. Use a porta 8081 no navegador e no aplicativo. Não encerre um programa desconhecido só para liberar a porta.

Se aparecer `Connection refused`, confira se o serviço PostgreSQL está ativo e se a porta da URL JDBC é a correta. `password authentication failed` indica usuário/senha incorretos. `database ... does not exist` indica que falta criar o banco. `release version 25 not supported` indica que o Maven está usando um JDK diferente do 25.

## 4. Nova gravação, dados e persistência

Um banco PostgreSQL novo começa com os **60 berços**, os catálogos e a programação inicial dos três módulos. Os cadastros feitos neste computador de desenvolvimento **não são enviados automaticamente pelo GitHub**.

**A gravação de hoje é somente do segundo integrante: TS-07 a TS-12.** A gravação já feita do primeiro integrante será mantida. Use o backend atualizado para executar o TC-11.01 com a correção da edição da Doca 181.

No mesmo computador e no mesmo banco, os cadastros anteriores continuam disponíveis. Em outro computador com banco novo, prepare os cadastros de que a parte do segundo integrante depende, conforme o roteiro, antes de filmar. Essa preparação não exige regravar o vídeo do primeiro integrante. Para continuar com os mesmos dados, mantenha o banco usado na gravação; baixar os fontes não transfere esses dados.

Na nova gravação, use consistentemente o código escolhido: o roteiro usa SV-99; na execução anterior foi usado **SV-100** em alguns cadastros. A atracação de **MV Roteiro Santos** fica no **SV-98**. Antes de cadastrar, confira se o código já existe para não confundir um ensaio anterior com o teste de duplicidade.

## 5. Mostrar os logs e o PostgreSQL no vídeo

O log real de requisições e respostas fica no computador em:

```text
LineupBackend/logs/http_requests.log
```

Abra-o no Mousepad, Bloco de Notas ou editor de sua preferência. O caminho é relativo à pasta do projeto; inicie o Maven dentro de `LineupBackend` para manter esse local de logs.

Cada chamada registra método, caminho, JSON, status e `X-Request-Id`. A linha `METRICAS_HTTP` separa processamento, escrita de auditoria e envio. Essas durações não medem a renderização da tela do Android.

Para conferir a persistência, abra o **Query Tool** do banco `lineup_gravacao` no pgAdmin ou, em outro terminal, conecte-se ao mesmo banco usado pelo backend:

```sh
psql -h localhost -p 5432 -U postgres -d lineup_gravacao
```

No ambiente Linux original iniciado pelo script, a conexão é diferente:

```sh
/usr/lib/postgresql/14/bin/psql -h 127.0.0.1 -p 5545 -U "$(id -un)" -d lineup_gravacao
```

No prompt `lineup_gravacao=#`, execute consultas somente de leitura, como:

```sql
SELECT berth_id, ship_name, tonnage, start_day, end_day
FROM ship_schedules WHERE ship_name ILIKE 'MV Roteiro Santos';
SELECT locomotive_code, prefix FROM locomotives WHERE locomotive_code='LOC-9999';
SELECT wagon_code, locomotive_code FROM wagons WHERE wagon_code='HPT-9999-002';
SELECT arrival_id, start_time, end_time FROM locomotive_arrivals
WHERE arrival_id IN ('ARR-103','ARR-107');
SELECT line_number, plate_and_fleet, start_slot, end_slot FROM truck_schedules
WHERE plate_and_fleet LIKE 'MRA-4D26%';
```

Para sair do `psql`, digite `\q`. Para mostrar persistência, primeiro feche/reabra o aplicativo no celular e confirme os dados; depois grave a consulta ao banco.

## Roteiro e divisão entre integrantes

A pasta `arquivosApresentacao` contém os casos fornecidos, o roteiro e o checklist. São **46 casos**: integrante 1 faz TS-01 a TS-06; integrante 2 faz TS-07 a TS-12, com 23 casos cada. No roteiro PDF, os integrantes começam nas páginas **4** e **33**.

Identifique a suíte e cada caso antes de executá-lo. As caixas **FALE** são para narração; dados, passos e conferências não são para ler em voz alta. Preserve os testes de entradas inválidas, os resultados e a prova de persistência na edição do vídeo.

Excluir dentro do **Lineup** remove a atracação. Para excluir o **berço e suas atracações**, use **Gestão de Berços**. Para remover o **cadastro do navio**, use **Catálogo de Navios**.

## Estrutura dos fontes

```text
LineupApp/              Android: Kotlin, Compose, MVVM, HTTP/JSON
LineupBackend/          Spring Boot, JPA, PostgreSQL e testes
apk/                    APK instalável e hash SHA-256
arquivosApresentacao/   Roteiro, checklist, casos e consultas
scripts/                Diagnóstico com dados descartáveis
compose.yaml            Opção adicional de execução com Docker
```

Para editar ou compilar o Android, abra **LineupApp** no Android Studio, use **JDK 17** para o Gradle e instale o **Android SDK 34**. O wrapper Gradle acompanha os fontes.

Windows:

```powershell
cd LineupApp
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

Linux/macOS:

```sh
cd LineupApp
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

O APK compilado fica em `LineupApp/app/build/outputs/apk/debug/app-debug.apk`. O backend usa **Java 25**; o JDK 17 acima é o do build Android, não o do servidor.

## Docker (opcional)

Os arquivos `compose.yaml` e `LineupBackend/Dockerfile` continuam disponíveis para quem preferir essa alternativa. Com Docker e Compose instalados, `docker compose up -d --build` na raiz inicia API e banco; `docker compose down` encerra os containers preservando o volume. A opção `down -v` apaga os dados desse ambiente.

O PostgreSQL do Docker é separado do PostgreSQL instalado no computador e do banco do script original. Para esta gravação sem Docker, siga o procedimento principal deste README.

## Correções e validação

A entrega inclui a confirmação de exclusão de navio após resposta perdida, o DELETE atômico do catálogo e o log HTTP com tempos separados. A edição de docas agora devolve um DTO materializado dentro da transação, evitando o HTTP 500 por coleção `trucks` fora da sessão JPA.

Os testes de backend podem ser executados em um H2 separado dos dados de gravação:

```sh
cd LineupBackend
mvn test "-Dspring.datasource.url=jdbc:h2:mem:n3;DB_CLOSE_DELAY=-1" -Dspring.datasource.driver-class-name=org.h2.Driver -Dspring.datasource.username=sa -Dspring.datasource.password= -Dspring.jpa.hibernate.ddl-auto=create-drop -Dlogging.http.dir=logs/testes
```

Os testes Android de integração só são ativados com `LINEUP_INTEGRATION_URL` e devem apontar para um backend/banco de teste, pois criam registros descartáveis. Testes automatizados não substituem a execução visual dos 46 casos no aparelho.

Na parte do **segundo integrante**, execute e grave o **TC-11.01 (edição da Doca 181)** com o backend atualizado. Esta correção não exige regravar a parte do primeiro integrante.
