# Gêmeo Digital do Porto de Santos

[![CI](https://github.com/MariaEduardaCos/gestao-porto/actions/workflows/ci.yml/badge.svg)](https://github.com/MariaEduardaCos/gestao-porto/actions/workflows/ci.yml)

Aplicativo Android integrado a uma API REST para representar e gerenciar operações de **porto, ferrovia e rodovia** em um único ambiente. O projeto foi desenvolvido em grupo como trabalho acadêmico e combina uma interface móvel em Kotlin com um backend Java/Spring Boot e persistência em PostgreSQL.

> **Contexto:** projeto acadêmico em grupo. Este repositório reúne o aplicativo, o backend, dados iniciais de demonstração, APK e materiais de apresentação/testes do grupo.

## O problema

Operações logísticas envolvem recursos e programações interdependentes: berços e atracações de navios, locomotivas e vagões, além de docas e caminhões. Quando essas informações ficam dispersas, consultar disponibilidade, atualizar cadastros e confirmar alterações se torna mais difícil.

O Gêmeo Digital centraliza esses módulos em um aplicativo Android, mantendo os dados persistidos no backend e permitindo operar tanto com dados locais de demonstração quanto conectado à API.

## Funcionalidades

- **Portos:** consulta e gestão de berços, catálogo de navios e atracações.
- **Ferrovia:** cadastros e programações relacionados a locomotivas e vagões.
- **Rodovia:** gestão de docas e caminhões, incluindo edição persistida no backend.
- **Modo local e conectado:** dados de demonstração no aplicativo e integração HTTP/JSON com a API quando configurada.
- **Configuração do servidor:** endereço da API ajustável no próprio aplicativo para uso na rede local.
- **Persistência:** dados mantidos no PostgreSQL entre reinicializações da API e do aplicativo.
- **Confiabilidade em exclusões:** confirmação posterior quando a resposta de uma exclusão é perdida, reduzindo estados incertos na interface.
- **Observabilidade:** logs HTTP com identificador de requisição e tempos separados de processamento, auditoria e envio.
- **APK de demonstração:** versão Android 1.2 disponível em [`apk/`](apk/).

## Capturas de tela

| Celular | Tablet |
| --- | --- |
| ![Tela de navios no celular](preview/navios-celular.png) | ![Tela de navios em tablet](preview/navios-tablet.png) |

![Diagrama de pera ferroviária](preview/pera-diagrama.png)

## Arquitetura

```mermaid
flowchart LR
    A[LineupApp<br/>Kotlin + Jetpack Compose] -->|HTTP / JSON| B[LineupBackend<br/>Java + Spring Boot]
    B --> C[Spring Data JPA / Hibernate]
    C --> D[(PostgreSQL)]
    A -. dados locais de demonstração .-> A
```

O aplicativo segue uma organização orientada a telas e estado com Jetpack Compose. O backend expõe endpoints REST por módulo, valida as requisições e usa JPA/Hibernate para persistência. Em um banco vazio, a aplicação carrega catálogos e programações iniciais para demonstração.

## Tecnologias

| Camada | Tecnologias |
| --- | --- |
| Android | Kotlin, Jetpack Compose, Material 3, Coroutines, OkHttp e Gson |
| Backend | Java 25, Spring Boot, Spring Web MVC, Spring Data JPA, Hibernate e Bean Validation |
| Banco de dados | PostgreSQL; H2 para testes isolados do backend |
| Testes | JUnit, testes de domínio Android, testes de contrato/integração e roteiro de 46 casos de validação |
| Infraestrutura | Maven, Gradle, Docker Compose e GitHub Actions |

## Estrutura do repositório

```text
LineupApp/              Aplicativo Android em Kotlin/Jetpack Compose
LineupBackend/          API REST em Java/Spring Boot
preview/                Capturas e diagrama usados neste README
apk/                    APK de demonstração e checksum
arquivosApresentacao/   Roteiro, checklist e casos de validação do grupo
docs/                   Guia detalhado de execução e solução de problemas
compose.yaml            Ambiente opcional com API e PostgreSQL via Docker
```

## Testes e validação

O projeto possui testes automatizados nas duas camadas:

- **Backend:** teste de integração da API usando banco H2 isolado.
- **Android:** testes de domínio dos módulos de porto, ferrovia e rodovia, dados iniciais, contratos com o backend e confirmação de exclusão.
- **Integração Android/backend:** testes adicionais podem ser ativados apontando para um ambiente descartável.
- **Validação funcional:** roteiro com 46 casos em [`arquivosApresentacao/`](arquivosApresentacao/).

O workflow de CI executa os testes do backend, os testes unitários Android e a compilação do APK de debug a cada push na `main` e em pull requests.

## Como executar

### Opção 1 — Docker Compose

Com Docker e Docker Compose instalados, inicie a API e o PostgreSQL a partir da raiz do repositório:

```sh
docker compose up -d --build
```

Depois, verifique a API em `http://localhost:8080/api/highway/summary`. Para encerrar preservando os dados do volume:

```sh
docker compose down
```

### Opção 2 — Backend e aplicativo separadamente

Pré-requisitos principais:

- Backend: JDK 25, Maven 3.9+ e PostgreSQL 14+.
- Android: JDK 17 para o Gradle, Android SDK 34 e dispositivo/emulador com Android 9 (API 28) ou superior.

O passo a passo completo — criação do banco, variáveis de ambiente, instalação do APK, conexão do celular pela rede local, logs, testes e solução de problemas — está no **[guia detalhado de execução](docs/guia-execucao-detalhado.md)**.

Também há instruções específicas nos READMEs de [`LineupApp/`](LineupApp/README.md) e [`LineupBackend/`](LineupBackend/README.md).

## Decisões e limitações

- Os dados iniciais servem para demonstração e validação acadêmica; não representam uma integração com sistemas reais do Porto de Santos.
- A comunicação com um celular físico foi pensada para a mesma rede local, com o endereço do backend configurável no aplicativo.
- O backend usa Java 25, enquanto o build Android usa JDK 17; são requisitos de camadas diferentes.
- O APK de demonstração permanece versionado nesta etapa para facilitar a apresentação do projeto.

## English summary

**Port of Santos Digital Twin** is a group academic project that combines an Android app built with Kotlin and Jetpack Compose with a Java/Spring Boot REST API backed by PostgreSQL. It models port, railway, and road operations, including berths and vessel schedules, locomotives and wagons, and docks and trucks. The project includes local demo data, configurable API connectivity, persistent storage, HTTP request logging, automated backend and Android tests, Docker Compose support, and a 46-case functional validation script.
