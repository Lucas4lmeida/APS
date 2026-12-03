# APS — Fluxograma Interativo para Planejamento Acadêmico

Projeto da disciplina **Análise e Projeto de Software** (Ciência da Computação).

O SISACAD mostra a matriz curricular como um fluxograma estático. Este sistema torna o fluxograma interativo: o aluno acompanha o próprio progresso, vê a cadeia de pré-requisitos de cada disciplina, simula planejamentos de matrícula semestre a semestre até a formatura e testa a troca de fluxo. O coordenador monta e ajusta os fluxos (matrizes curriculares) num editor visual, cadastra equivalências e a oferta de cada período; o admin institucional cuida de cursos, coordenadores e períodos de matrícula.

Nesta versão o sistema não se integra ao SISACAD: o aluno informa o próprio histórico e a "matrícula" é só o planejamento, nunca a matrícula oficial.

## Documentação

| Documento | Conteúdo |
|---|---|
| [docs/historias-de-usuario.md](docs/historias-de-usuario.md) | Backlog consolidado: atores, glossário e HU01 a HU22 com critérios de aceitação |
| [docs/arquitetura.md](docs/arquitetura.md) | Arquitetura, modelo de dados (DER em notação de Heuser e esquema relacional), formato do CSV, API REST e regras de cálculo |
| [docs/prototipo-figma.md](docs/prototipo-figma.md) | Telas do protótipo por HU e telas que ainda faltam desenhar |
| [docs/revisao-de-discrepancias.md](docs/revisao-de-discrepancias.md) | Discrepâncias encontradas entre HUs, arquitetura e Figma, e a decisão tomada para cada uma |
| [docs/originais/](docs/originais/) | Histórias de Usuário e Documento de Arquitetura como foram entregues |
| [backend/](backend/) · [frontend/](frontend/) | Código: API Spring Boot e front-end React |

Os arquivos em `docs/` (fora de `originais/`) são a referência para o desenvolvimento: onde diferirem dos documentos entregues, valem eles.

Protótipo: [Fluxograma Acadêmico no Figma](https://www.figma.com/design/9nVlzI8Q4iPhECKAuVFDvz/Fluxograma-Acad%C3%AAmico).

## Stack

- **Front-end:** React (SPA)
- **Back-end:** Java + Spring Boot (Spring MVC, Spring Data JPA, Spring Security com JWT, springdoc-openapi)
- **Banco de dados:** PostgreSQL
- **Ambiente:** Docker Compose, ou execução local só com Java e Node (veja [Como rodar](#como-rodar-com-docker))

## Situação

Atualizado em 3 de dezembro de 2026. O `main` tem as três áreas do sistema:

- **Admin institucional:** cursos, coordenadores e períodos de matrícula (HU01, HU02).
- **Coordenação:** painel, novo fluxo do zero, duplicando ou por CSV, editor visual com publicação e "Ver como aluno", equivalências e oferta do período (HU03, HU04, HU05, HU20).
- **Aluno:** criar conta e entrar, escolher o fluxo, matriz com estados, detalhes e modo foco, marcar cursada e cursando (HU06 a HU09, HU18, HU19, HU22); simulação semestre a semestre, meus planejamentos e previsão de formatura (HU10, HU11, HU15, HU21); troca de fluxo com confirmação (HU12, HU13); matrícula do período, com aviso de conflito de horário (HU14 a HU16).

**Falta:**

- **HU17, tela de horários indisponíveis (T20):** a API já cadastra os horários e a Matrícula do período já avisa o conflito com eles, mas o aluno ainda não tem a tela para informá-los.
- **HU12:** iniciar um planejamento já no fluxo simulado, a partir da troca de fluxo. Hoje o planejamento usa sempre o fluxo atual do aluno.
- **HU01:** o admin institucional fazer as ações do coordenador pela interface. A API já permite; a área do admin ainda só tem cursos, coordenadores e períodos.

A especificação foi revisada e alinhada com o protótipo em novembro de 2026; todas as telas que faltavam (D1 a D12) foram desenhadas ([Telas que faltam](docs/prototipo-figma.md#telas-que-faltam)).

## Equipe

- Lucas Emanuel Rodrigues de Matos
- Maria de Lourdes Melo Linhares
- Murilo Albuquerque Ferraz
- Francisco Robson de Oliveira Dutra Filho
- Lucas Almeida Silveira de Souza

## Como rodar com Docker

Precisa só do Docker com o Compose. Na raiz do repositório:

```bash
docker compose up --build
```

Sobe o PostgreSQL, a API e o front. O front fica em http://localhost:5173 e a API em http://localhost:8080 (Swagger em http://localhost:8080/swagger-ui). Para usar outras portas: `PORTA_WEB=3000 PORTA_API=8081 docker compose up --build`. Usa o perfil `dev`, com as mesmas contas de desenvolvimento listadas abaixo. Os dados ficam no volume `dados-postgres`; `docker compose down -v` apaga tudo para recomeçar do zero.

## Como rodar sem Docker

Precisa de **Java 21** e **Node.js 20 ou mais novo**.

**1. API** (num terminal):

```bash
cd backend
./mvnw spring-boot:test-run      # no Windows: mvnw.cmd spring-boot:test-run
```

Sobe em http://localhost:8080 com um PostgreSQL embutido. Os dados ficam em `~/.aps-fluxograma/pg-dados` (apague a pasta para recomeçar do zero). Documentação interativa da API: http://localhost:8080/swagger-ui.

Para usar um PostgreSQL próprio (banco `aps`, usuário `aps`, senha `aps`, ou as variáveis `DB_URL`, `DB_USUARIO` e `DB_SENHA`): `./mvnw spring-boot:run`.

**2. Front-end** (em outro terminal):

```bash
cd frontend
npm install
npm run dev
```

Abra http://localhost:5173. O Vite repassa as chamadas `/api` para a API na porta 8080.

**Contas de desenvolvimento** (criadas só no perfil `dev`, que é o padrão, inclusive no Docker; nunca use em produção):

| Papel | Login | Senha |
|---|---|---|
| Aluno de demonstração (Aluno Demonstração, semestres 1 a 4 cursados) | `2023100001` ou `aluno.demo@aps.dev` | `aluno123` |
| Coordenador | `coordenacao.cc@aps.dev` | `coord123` |
| Admin institucional | `admin@aps.dev` | `admin123` |

Os dados de desenvolvimento não incluem período de matrícula, ofertas nem um segundo fluxo. Para ver a Matrícula do período e a Troca de fluxo, crie um período aberto como admin e, como coordenador, cadastre as ofertas e publique um segundo fluxo (por exemplo, duplicando o 2023.1) com as equivalências entre os dois.

**Primeiro admin institucional:** é criado pela migração `V2_04` na primeira vez que a API sobe num banco sem admin. No perfil `dev` ele é o `admin@aps.dev` da tabela acima. Fora do perfil `dev`, defina `ADMIN_SENHA` (e, se quiser, `ADMIN_EMAIL` e `ADMIN_NOME`); sem ela a API não sobe num banco sem admin.

**Testes:** `./mvnw verify` em `backend/` (unitários e de integração, com o PostgreSQL embutido) e `npm run build` em `frontend/` (checagem de tipos e build).
