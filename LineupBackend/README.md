# LineupBackend

API Spring Boot / Java 25 com JPA e PostgreSQL para os módulos Portos, Ferrovia e Rodovia.

Para executar **sem Docker**, siga o [README principal](../README.md#como-executar-o-backend-sem-docker). Ele contém o passo a passo para instalar JDK 25, Maven 3.9+ e PostgreSQL 14+, criar `lineup_gravacao`, configurar a conexão no Windows/PowerShell ou Linux/macOS e iniciar `mvn spring-boot:run`.

O serviço PostgreSQL deve estar ativo. Configure `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` e `SPRING_DATASOURCE_PASSWORD` para esse computador; as variáveis substituem a configuração antiga em 5433 do `application.properties`. O banco vazio é inicializado automaticamente; o banco existente é preservado. Mantenha o terminal aberto durante a gravação. Ctrl+C encerra somente a API.

O celular acessa `http://IP_DO_COMPUTADOR:8080` na mesma rede Wi-Fi. Não é necessário cabo USB. Docker permanece como opção adicional, sem ser requisito deste procedimento.

Os logs ficam em `logs/http_requests.log`. Cada chamada tem `X-Request-Id`; `METRICAS_HTTP` distingue processamento, auditoria e envio.

A edição de docas usa resposta DTO dentro da transação para evitar serialização de coleção LAZY fora da sessão. Excluir um navio do catálogo usa DELETE atômico; excluir um berço remove suas atracações por cascata ORM e preserva o cadastro do navio.

O comando de testes H2 isolado e a consulta da persistência pelo PostgreSQL estão no README principal. Não aponte testes de escrita para o banco usado na gravação.

## Verificação rápida

Após iniciar a aplicação, valide a disponibilidade da API consultando `GET /api/highway/summary` na porta configurada (`8080` por padrão) e confirme a criação do arquivo `logs/http_requests.log`.
