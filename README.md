# Gêmeo Digital do Porto de Santos — N3

Aplicativo Android em **Kotlin, Jetpack Compose e Material 3**, com módulos de **Portos, Ferrovia e Rodovia** e API **Spring Boot + PostgreSQL**. Esta entrega inclui os fontes completos dos dois projetos, o APK Android **1.2 (versionCode 3)** e o roteiro de testes.

## O que baixar para gravar em outro computador

- Baixe este repositório pelo botão **Code → Download ZIP** e extraia a pasta, ou clone:

  ```sh
  git clone https://github.com/MariaEduardaCos/gestao-porto.git
  cd gestao-porto
  ```

- Baixe [LineupApp-N3-final.apk](apk/LineupApp-N3-final.apk?raw=true) para o celular Android 9 ou superior. Na página do arquivo, use **Download raw file** se o navegador não baixar diretamente.
- No computador que executará o backend, instale [Docker Desktop](https://docs.docker.com/desktop/) (Windows/macOS) ou Docker Engine com o [plugin Docker Compose](https://docs.docker.com/compose/install/) (Linux).
- Prepare esse mesmo computador com internet **antes da aula**: o primeiro início baixa as imagens e as dependências. O APK e o ZIP dos fontes não incluem as imagens do Docker.

Para usar o APK pronto, não precisa de Android Studio, emulador, cabo USB, Java ou PostgreSQL instalados no computador: o Docker executa o servidor e o banco. O celular se conecta por Wi-Fi.

## 1. Iniciar backend e banco

Abra o terminal na pasta que contém `compose.yaml` e execute:

```sh
docker compose up -d --build
```

Aguarde a compilação e a carga inicial. Confira:

```sh
docker compose ps
docker compose logs --tail=50 api
```

Quando o log mostrar `Started Main` e a carga inicial terminar, abra no navegador do computador:

```text
http://localhost:8080/api/highway/summary
```

O resultado deve ser JSON com `totalLines: 180` em um banco novo. O PostgreSQL fica na rede interna do Docker; não é necessário liberar a porta do banco no computador.

Em outras gravações no mesmo computador, basta:

```sh
docker compose up -d
```

## 2. Instalar o APK sem USB

Envie o arquivo `apk/LineupApp-N3-final.apk` para o celular por Drive ou outro meio de sua preferência e abra-o no Android. Se o sistema solicitar, permita a instalação para o aplicativo que abriu o arquivo. Depois de instalar, abra **Gêmeo Digital - Porto de Santos**.

O APK tem o mesmo certificado da versão 1.2 anteriormente entregue. Pode atualizar essa instalação sem desinstalá-la. Se houver outra versão assinada por uma chave diferente, preserve os dados necessários antes de substituir a instalação.

## 3. Conectar o celular ao computador da sala

1. Conecte os dois à **mesma rede Wi-Fi**.
2. Descubra o IPv4 do computador: `ipconfig` no Windows; `hostname -I` ou `ip addr` no Linux. Use o endereço da conexão Wi-Fi, não o endereço interno do Docker.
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

Se a porta 8080 estiver ocupada, copie `.env.example` para `.env`, altere `LINEUP_API_PORT=8081` e reinicie com `docker compose up -d`. Use a porta 8081 no navegador e no aplicativo.

## 4. Nova gravação, dados e persistência

Um ambiente Docker novo começa com os **60 berços**, os catálogos e a programação inicial dos três módulos. Os cadastros feitos neste computador de desenvolvimento **não são enviados automaticamente pelo GitHub**. Em outro computador, execute novamente os cadastros do roteiro.

Os dados gravados ficam no volume PostgreSQL. Fechar o aplicativo, parar o backend ou reiniciar o computador não os apaga. Para parar o ambiente:

```sh
docker compose down
```

Mantenha o volume para continuar a mesma gravação. **Não use `docker compose down -v`**, pois essa opção apaga o banco do ambiente Docker.

Na nova gravação, use consistentemente o código escolhido: o roteiro usa SV-99; na execução anterior foi usado **SV-100** em alguns cadastros. A atracação de **MV Roteiro Santos** fica no **SV-98**. Antes de cadastrar, confira se o código já existe para não confundir um ensaio anterior com o teste de duplicidade.

## 5. Mostrar os logs e o PostgreSQL no vídeo

O log real de requisições e respostas fica no computador em:

```text
LineupBackend/logs/http_requests.log
```

Abra-o no Mousepad, Bloco de Notas ou editor de sua preferência. No Docker também é possível consultar:

```sh
docker compose exec api sh -c "tail -n 120 /app/logs/http_requests.log"
```

Cada chamada registra método, caminho, JSON, status e `X-Request-Id`. A linha `METRICAS_HTTP` separa processamento, escrita de auditoria e envio. Essas durações não medem a renderização da tela do Android.

Para conferir a persistência do banco Docker:

```sh
docker compose exec db psql -U lineup -d lineup_gravacao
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
compose.yaml            Ambiente portátil de backend + PostgreSQL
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

## Backend sem Docker (alternativa)

Instale **JDK 25**, **Maven 3.9+** e **PostgreSQL 14+**. Confira `java -version` e `mvn -version`; crie um banco vazio chamado `lineup_gravacao`. Não é necessário importar manualmente o SQL: a aplicação faz a carga inicial se o banco estiver vazio.

No PowerShell, substitua a senha pela senha do PostgreSQL desse computador:

```powershell
$env:SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/lineup_gravacao"
$env:SPRING_DATASOURCE_USERNAME="postgres"
$env:SPRING_DATASOURCE_PASSWORD="SUA_SENHA"
cd LineupBackend
mvn spring-boot:run
```

No Linux/macOS:

```sh
export SPRING_DATASOURCE_URL='jdbc:postgresql://localhost:5432/lineup_gravacao'
export SPRING_DATASOURCE_USERNAME='postgres'
export SPRING_DATASOURCE_PASSWORD='SUA_SENHA'
cd LineupBackend
mvn spring-boot:run
```

A porta do PostgreSQL deve ser a da instalação local. O arquivo `application.properties` preserva a configuração antiga em 5433; as variáveis acima a substituem. Os scripts `iniciar_gravacao.sh` / `parar_gravacao.sh` são auxiliares do ambiente Linux original, com configuração própria em 5545; não são necessários para usar Docker.

## Correções e validação

A entrega inclui a confirmação de exclusão de navio após resposta perdida, o DELETE atômico do catálogo e o log HTTP com tempos separados. A edição de docas agora devolve um DTO materializado dentro da transação, evitando o HTTP 500 por coleção `trucks` fora da sessão JPA.

Os testes de backend podem ser executados em um H2 separado dos dados de gravação:

```sh
cd LineupBackend
mvn test "-Dspring.datasource.url=jdbc:h2:mem:n3;DB_CLOSE_DELAY=-1" -Dspring.datasource.driver-class-name=org.h2.Driver -Dspring.datasource.username=sa -Dspring.datasource.password= -Dspring.jpa.hibernate.ddl-auto=create-drop -Dlogging.http.dir=logs/testes
```

Os testes Android de integração só são ativados com `LINEUP_INTEGRATION_URL` e devem apontar para um backend/banco de teste, pois criam registros descartáveis. Testes automatizados não substituem a execução visual dos 46 casos no aparelho.

As capturas antigas não corrigem uma falha que apareceu no vídeo. Regrave o **TC-11.01 (edição da Doca 181)** com o backend atualizado antes de considerar esse caso aprovado.

Referências do ambiente: [Docker Compose](https://docs.docker.com/compose/gettingstarted/), imagens oficiais [Maven](https://hub.docker.com/_/maven), [Eclipse Temurin](https://hub.docker.com/_/eclipse-temurin) e [PostgreSQL](https://hub.docker.com/_/postgres).
