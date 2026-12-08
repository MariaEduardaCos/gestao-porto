# LineupBackend

API Spring Boot / Java 25 com JPA e PostgreSQL para os módulos Portos, Ferrovia e Rodovia.

Para executar em outro computador, prefira o passo a passo do [README principal](../README.md): `docker compose up -d --build` na pasta superior inicia a API e um PostgreSQL persistente. O celular acessa o IP do computador na porta publicada; o banco não precisa ser exposto na rede.

Sem Docker, configure um PostgreSQL local e as variáveis `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` e `SPRING_DATASOURCE_PASSWORD`, e execute `mvn spring-boot:run` com JDK 25 e Maven 3.9+. O banco vazio é inicializado automaticamente; o banco existente é preservado.

Os logs ficam em `logs/http_requests.log`. Cada chamada tem `X-Request-Id`; `METRICAS_HTTP` distingue processamento, auditoria e envio.

A edição de docas usa resposta DTO dentro da transação para evitar serialização de coleção LAZY fora da sessão. Excluir um navio do catálogo usa DELETE atômico; excluir um berço remove suas atracações por cascata ORM e preserva o cadastro do navio.

O comando de testes H2 isolado e a consulta da persistência pelo PostgreSQL estão no README principal. Não aponte testes de escrita para o banco usado na gravação.
