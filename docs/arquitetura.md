# Arquitetura — base para o desenvolvimento

> Consolida o [Documento de Arquitetura entregue](originais/documento-de-arquitetura.pdf) com as decisões de [revisao-de-discrepancias.md](revisao-de-discrepancias.md). Onde houver diferença, vale este arquivo. As HUs citadas estão em [historias-de-usuario.md](historias-de-usuario.md).

## 1. Visão geral

Sistema **Fluxograma Interativo para Planejamento Acadêmico** (cliente Alicia Paiva). Três atores — Aluno, Coordenador e Admin Institucional — e suporte a vários cursos (esta versão usa só Computação). Sem integração com o SISACAD: o aluno informa o próprio histórico, e "matrícula" significa **planejar** a matrícula do período, nunca efetivá-la.

```mermaid
flowchart LR
  subgraph Navegador
    V["View<br/>React (SPA)"]
  end
  subgraph Back-end Spring Boot
    C["Controller<br/>Spring MVC"] --> M["Model<br/>regras de negócio"] --> D["Acesso a dados<br/>Spring Data JPA"]
  end
  V <-- "API REST<br/>JSON + JWT" --> C
  D <--> P[("PostgreSQL")]
```

| Decisão | Escolha | Justificativa |
|---|---|---|
| Padrão arquitetural | Cliente-servidor em 3 camadas, MVC web | Separa interface, regra de negócio e dados |
| Integração | API REST em JSON, sem estado | Simples e natural para a web |
| Implantação | Monolito | Time único, mesmo repositório |
| Front-end | React (SPA) | Recálculo imediato do fluxograma e da simulação no navegador (HU09, HU10, HU20) |
| Back-end | Java + Spring Boot | Domínio da equipe; ecossistema maduro para REST, JPA e segurança |
| Banco de dados | PostgreSQL | Domínio relacional; restrição de exclusão para períodos sobrepostos (HU02) |
| Autenticação | JWT com o papel no token | API sem estado e controle por ator |
| Documentação da API | OpenAPI com springdoc-openapi, em `/swagger-ui` | Contrato sempre atualizado |
| Ambiente | Docker Compose (PostgreSQL, Spring Boot e front-end), ou execução local sem Docker (seção 6) | Ambiente idêntico para todos; sem Docker, basta Java e Node |

Dentro do back-end, cada camada só usa a imediatamente inferior. Microsserviços continuam descartados.

## 2. Autenticação e autorização

- Papéis: `ALUNO`, `COORDENADOR`, `ADMIN_INSTITUCIONAL` (generalização total e exclusiva de USUÁRIO).
- **Admin Institucional:** cursos, coordenadores e períodos de matrícula, e também **todas as ações do coordenador em qualquer curso** (HU01, tabela de atores).
- **Coordenador:** fluxos, semestres, disciplinas, equivalências e ofertas **do curso ao qual está vinculado**. Fora dele: 403.
- **Aluno:** só os próprios dados (fluxo, marcações, planejamentos, horários indisponíveis). Dados de outro aluno: 403.
- Cadastro do aluno: matrícula, nome, e-mail e senha (HU22). Login: e-mail **ou** matrícula + senha.
- Senha com no mínimo 8 caracteres (cadastro do aluno e senha inicial do coordenador). O token JWT vale 8 horas; depois disso, novo login.
- Coordenadores são criados pelo admin (HU01). O primeiro admin é inserido por migração de dados iniciais.
- Recuperação de senha está fora desta versão (o link foi removido do protótipo).

## 3. Modelo de dados

![DER na notação de Heuser](img/der-heuser.svg)

**Leitura (Heuser):** a cardinalidade escrita junto a uma entidade indica quantas ocorrências **dela** se associam a uma ocorrência da outra. Ex.: em COORDENADOR (0,n) — coordena — (1,1) CURSO, um curso tem 0..n coordenadores e um coordenador coordena exatamente 1 curso. ● identificador, ○ atributo, • sobre a linha = identificador composto (atributo + entidade relacionada), *t,e* = generalização total e exclusiva.

### 3.1 Decisões de modelagem

- **Estado da disciplina.** Só *Cursada* e *Cursando* são guardados (`cursa.situacao`). *Disponível* e *Bloqueada* são calculados (seção 5). Trancada/reprovada = apagar a linha de `cursa` (HU19).
- **Tipos de disciplina** (`disciplina.tipo`):
  - `OBRIGATORIA` — tem semestre e posição (`ordem`) na linha do semestre;
  - `OPTATIVA` — sem semestre: fica no catálogo de optativas (no CSV usa o semestre 99); `ordem` é a posição no catálogo;
  - `EXTERNA` — pré-requisito que não pertence ao fluxo (ex.: CT904, CC091). Não tem semestre, não aparece nas linhas do fluxograma e não conta no progresso. O aluno a marca como `CURSADA` para indicar que cumpriu o pré-requisito (HU09). `pendente = true` quando veio de um código não encontrado no CSV: vira aviso no editor até o coordenador confirmá-la como externa ou corrigir o pré-requisito (HU03, HU20).
- **Semestre do fluxo.** Entidade fraca (fluxo, número) com título ("Fundamentos", "Bases"…). Aceita qualquer quantidade de disciplinas, exibidas lado a lado na `ordem` definida no editor; o fluxograma do aluno usa a mesma ordem (HU20, comentário do professor).
- **Carga horária.** Armazenada em `disciplina.carga_horaria` (não é calculada a partir dos créditos).
- **Fluxo.** `status` = `RASCUNHO` ou `PUBLICADO`; `vigencia_inicio` = semestre letivo em que a matriz passa a valer. Rótulos calculados para fluxos publicados, a partir do *semestre letivo atual* do curso (o do período de matrícula aberto ou, se não houver, o do último período já iniciado):
  - **Prévia:** vigência ainda não começou;
  - **Vigente:** o de vigência mais recente já iniciada;
  - **Em acompanhamento:** os demais.
  Rascunhos só aparecem para a coordenação. A seleção inicial do aluno (HU06) lista Vigente e Em acompanhamento; a simulação de troca (HU12) lista também Prévia.
- **Créditos exigidos.** `fluxo.creditos_optativos_exigidos` em créditos. Total exigido = soma dos créditos das obrigatórias + créditos optativos exigidos (fluxo 2023.1: 178 + 16 = 194).
- **Pré-requisitos e equivalências.** Auto-relacionamentos N:N de DISCIPLINA. Em *exige*, todos os pré-requisitos precisam estar cumpridos (relação "E"). *Equivale* é simétrico, liga disciplinas de fluxos diferentes e não aceita par repetido.
- **Período de matrícula.** Pertence a um curso; único por (curso, semestre letivo) e sem datas sobrepostas no mesmo curso (restrição de exclusão do PostgreSQL).
- **Oferta.** Entidade associativa DISCIPLINA × PERÍODO, no máximo uma por par (sem turmas paralelas). `professor` guarda professor ou responsável; `carga_flexivel = true` para atividades sem horário (AACC, extensão). Blocos de horário: 0..n, sendo zero só com carga flexível.
- **Horários.** BLOCO DE HORÁRIO e HORÁRIO INDISPONÍVEL usam o mesmo formato (dia da semana, hora de início, hora de fim), o que permite detectar conflitos (HU16, HU17).
- **Planejamento.** Nome único por aluno; no máximo um `principal` por aluno; `semestre_inicial` é o semestre letivo do 1º semestre simulado; `criado_em`/`atualizado_em`. *inclui* guarda o `semestre_simulado` (1 = `semestre_inicial`) de cada disciplina. O planejamento aponta para o fluxo em que foi montado, o que permite planejar num fluxo simulado (HU12).
- **Semestres já concluídos.** O sistema não guarda quando cada disciplina foi cursada. Nas telas de simulação e previsão, as cursadas são agrupadas pelo semestre do fluxo e rotuladas para trás a partir de `semestre_inicial` (ex.: 2026.1, 2025.2…).
- **Matrícula do período.** É o semestre do planejamento escolhido que cai no período aberto (HU14). "Salvar rascunho" e "Confirmar seleção" gravam o mesmo dado (o semestre no planejamento); confirmar só é aceito sem conflitos (HU16).
- **Troca de fluxo (HU13).** Atualiza `aluno.fluxo_id` e cria em `cursa` as marcações das disciplinas equivalentes no novo fluxo. As marcações do fluxo anterior são mantidas, mas deixam de ser exibidas; planejamentos antigos continuam ligados ao fluxo em que foram montados.
- **Usuários.** USUÁRIO concentra as credenciais (e-mail único). ALUNO tem matrícula única e fluxo opcional (0..1) até a HU06.

### 3.2 Esquema relacional

PK = chave primária; FK = chave estrangeira.

| Tabela | Colunas e restrições |
|---|---|
| `usuario` | **id** PK, email (único), nome, senha_hash, papel |
| `aluno` | **usuario_id** PK/FK, matricula (única), fluxo_id FK (anulável) |
| `coordenador` | **usuario_id** PK/FK, curso_id FK |
| `admin_institucional` | **usuario_id** PK/FK |
| `curso` | **id** PK, codigo (único), nome |
| `fluxo` | **id** PK, curso_id FK, nome, vigencia_inicio, status (`RASCUNHO`/`PUBLICADO`), creditos_optativos_exigidos, criado_em, atualizado_em, fluxo_base_id FK (fluxo do qual foi duplicado, nulo se criado do zero ou por CSV); único (curso_id, nome) |
| `semestre_fluxo` | **fluxo_id** FK, **numero**, titulo; PK (fluxo_id, numero) |
| `disciplina` | **id** PK, fluxo_id FK, codigo, nome, creditos, carga_horaria, tipo (`OBRIGATORIA`/`OPTATIVA`/`EXTERNA`), semestre (anulável; FK (fluxo_id, semestre) → semestre_fluxo; obrigatório só para OBRIGATORIA), ordem, pendente; único (fluxo_id, codigo) |
| `pre_requisito` | **disciplina_id** FK, **requisito_id** FK; PK composta |
| `equivalencia` | **disciplina_id** FK, **equivalente_id** FK; PK composta; disciplinas de fluxos diferentes; par não repetido em nenhuma ordem |
| `periodo_matricula` | **id** PK, curso_id FK, semestre_letivo, data_inicio, data_fim; único (curso_id, semestre_letivo); sem sobreposição de datas por curso |
| `oferta` | **id** PK, disciplina_id FK, periodo_id FK, professor, carga_flexivel; único (disciplina_id, periodo_id) |
| `bloco_horario` | **id** PK, oferta_id FK, dia_semana, hora_inicio, hora_fim; único (oferta_id, dia_semana, hora_inicio) |
| `horario_indisponivel` | **id** PK, aluno_id FK, dia_semana, hora_inicio, hora_fim; único (aluno_id, dia_semana, hora_inicio) |
| `cursa` | **aluno_id** FK, **disciplina_id** FK, situacao (`CURSANDO`/`CURSADA`); PK composta |
| `planejamento` | **id** PK, aluno_id FK, fluxo_id FK, nome, semestre_inicial, principal, criado_em, atualizado_em; único (aluno_id, nome); no máximo um principal por aluno |
| `planejamento_disciplina` | **planejamento_id** FK, **disciplina_id** FK, semestre_simulado; PK composta |
| `disciplina_removida` | **id** PK, fluxo_id FK, disciplina_id (id que a disciplina tinha, sem FK), dados (JSONB: a disciplina e o que a remoção apagou em cascata), removida_em; usada só para desfazer a remoção no editor (HU20) |

### 3.3 Formato do CSV (HU03)

Separador `;`, UTF-8, até 5 MB, uma linha por disciplina, cabeçalho obrigatório:

```
codigo;nome;semestre;creditos;carga_horaria;pre_requisitos;optativa
```

- `semestre`: número do semestre; **99** para optativas;
- `pre_requisitos`: códigos separados por vírgula; pré-requisito externo com prefixo `EXT:` (ex.: `EXT:CT904`); vazio quando não há;
- `optativa`: `Sim` ou `Não`.

Exemplo parcial do fluxo 2023.1 (do protótipo): [exemplos/modelo-fluxo.csv](exemplos/modelo-fluxo.csv).

## 4. API REST

Todos os endpoints, exceto login e cadastro, exigem o token JWT. Coluna **Papel**: A = admin, C = coordenador (no próprio curso; o admin também pode), Al = aluno (só os próprios dados), Todos = qualquer usuário autenticado.

### 4.1 Autenticação

| Método | Endpoint | Papel | HU | Descrição |
|---|---|---|---|---|
| POST | `/auth/login` | público | HU22 | E-mail ou matrícula + senha; devolve o JWT com o papel |
| POST | `/auth/registro` | público | HU22 | Cadastro do aluno (matrícula, nome, e-mail, senha) |

### 4.2 Cursos, coordenadores e períodos

| Método | Endpoint | Papel | HU | Descrição |
|---|---|---|---|---|
| GET | `/cursos` | Todos | HU01, HU06 | Listar cursos |
| POST | `/cursos` | A | HU01 | Cadastrar curso |
| PUT, DELETE | `/cursos/{id}` | A | HU01 | Editar e remover curso |
| GET, POST | `/cursos/{id}/coordenadores` | A | HU01 | Listar; cadastrar coordenador (cria o usuário já vinculado) |
| GET | `/cursos/{id}/periodos-matricula` | Todos | HU02, HU14 | Listar períodos (`?aberto=true` devolve o período aberto, se houver) |
| POST | `/cursos/{id}/periodos-matricula` | A | HU02 | Definir período (409 se sobrepuser outro ou repetir o semestre letivo) |
| PUT, DELETE | `/periodos-matricula/{id}` | A | HU02 | Corrigir ou remover período |

### 4.3 Fluxos e editor (coordenador)

| Método | Endpoint | Papel | HU | Descrição |
|---|---|---|---|---|
| GET | `/cursos/{id}/fluxos` | Todos | HU06, HU12 | Listar fluxos com o rótulo calculado (aluno não vê rascunhos) |
| POST | `/cursos/{id}/fluxos` | C | HU03 | Criar rascunho do zero ou duplicando (`baseFluxoId`) |
| POST | `/cursos/{id}/fluxos/importacao/validacao` | C | HU03 | Validar CSV (multipart) sem gravar: pré-visualização, linhas válidas e erros com linha/campo |
| POST | `/cursos/{id}/fluxos/importacao` | C | HU03 | Criar rascunho a partir do CSV. Erro de formato → 422 e nada é criado; pré-requisito não encontrado vira disciplina externa pendente (aviso) |
| GET | `/fluxos/{id}` | Todos | HU08, HU20 | Fluxo completo: semestres, disciplinas, ordem, pré-requisitos |
| PUT | `/fluxos/{id}` | C | HU03 | Nome, vigência e créditos optativos exigidos |
| DELETE | `/fluxos/{id}` | C | HU03 | Remover fluxo que nenhum aluno segue |
| POST | `/fluxos/{id}/semestres` | C | HU20 | Adicionar semestre |
| PUT, DELETE | `/fluxos/{id}/semestres/{numero}` | C | HU20 | Renomear ou remover semestre (vazio) |
| POST | `/fluxos/{id}/disciplinas` | C | HU20 | Adicionar disciplina |
| PUT, DELETE | `/disciplinas/{id}` | C | HU20 | Editar (inclui semestre, ordem, tipo e pré-requisitos) ou remover; 409 ao remover disciplina já marcada por aluno |
| POST | `/disciplinas/{id}/restauracao` | C | HU20 | Desfazer a remoção ("Descartar alterações"), com as ligações apagadas junto |
| GET | `/fluxos/{id}/avisos` | C | HU20 | Avisos que impedem a publicação |
| POST | `/fluxos/{id}/publicacao` | C | HU20 | Publicar; 409 se houver avisos |

Criação de fluxo (T05). "C" vale para o coordenador **do próprio curso** e para o admin institucional; nos outros cursos a resposta é 403.

- `POST /cursos/{id}/fluxos` recebe `{ "nome", "vigenciaInicio", "quantidadeSemestres", "creditosOptativosExigidos", "baseFluxoId"? }` e devolve 201 com o fluxo completo (mesmo formato de `GET /fluxos/{id}`), sempre `RASCUNHO`. Sem `baseFluxoId`, cria os semestres vazios. Com ele, copia do fluxo base (do mesmo curso; outro curso → 422) semestres, disciplinas (inclusive externas e pendentes), ordem e pré-requisitos; `quantidadeSemestres` maior que o da base acrescenta semestres vazios. Equivalências e ofertas não são copiadas. Nome repetido no curso → 409 com `campo: "nome"`.
- `POST /cursos/{id}/fluxos/importacao/validacao` recebe `multipart/form-data` com a parte `arquivo` e devolve `{ totalLinhas, linhasValidas, linhasComErro, linhasComAviso, podeImportar, disciplinas: [ { linha, codigo, nome, semestre, creditos, cargaHoraria, preRequisitos, optativa } ], erros, avisos }`. Erros (formato) impedem a importação; avisos (pré-requisito fora do arquivo) não. Nada é gravado.
- `POST /cursos/{id}/fluxos/importacao` recebe `multipart/form-data` com `arquivo`, `nome`, `vigenciaInicio`, `creditosOptativosExigidos` e `quantidadeSemestres` opcional, e devolve 201 com o fluxo completo. Erro de formato → 422 com os detalhes por linha e campo.
- Arquivo: UTF-8 (com ou sem BOM; outra codificação → 422) e até 5 MB (acima → 413). Sem a parte `arquivo` → 400 com `campo: "arquivo"`.

Editor de fluxo (T06):

- Toda alteração do editor (`PUT /fluxos/{id}`, semestres, disciplinas e publicação) devolve o fluxo completo, no formato de `GET /fluxos/{id}`, porque mover uma disciplina renumera a posição das outras. `POST` de semestre e de disciplina devolve 201.
- `PUT /fluxos/{id}` recebe `{ "nome", "vigenciaInicio", "creditosOptativosExigidos" }`; nome repetido no curso → 409 com `campo: "nome"`. `DELETE /fluxos/{id}` → 204, ou 409 se algum aluno segue o fluxo, tem planejamento nele ou marcou alguma disciplina dele.
- Semestres: `POST` acrescenta no fim (`{ "titulo"? }`, até o 98º); `PUT` renomeia (título vazio tira o título); `DELETE` só com o semestre vazio (409 se tiver disciplinas), e os seguintes sobem um número, com as suas disciplinas e títulos.
- Disciplinas: `POST /fluxos/{id}/disciplinas` e `PUT /disciplinas/{id}` recebem `{ "codigo", "nome", "creditos", "cargaHoraria", "tipo", "semestre", "posicao"?, "preRequisitos"?: [ids], "pendente"? }`. Obrigatória exige `semestre` existente; optativa e externa vão sem semestre (422). `posicao` é o lugar na linha do semestre (ou no catálogo de optativas), a partir de 0; sem ela, a disciplina vai para o fim ou fica onde está. Mudar `semestre` move o card, e as linhas de origem e destino são renumeradas. Código repetido no fluxo (sem diferenciar maiúsculas) → 409 com `campo: "codigo"`. Pré-requisito de outro fluxo, a própria disciplina ou circular → 422 com `campo: "preRequisitos"`. `pendente: false` numa externa confirma o pré-requisito externo vindo do CSV; `pendente: true` a volta a pendente (é o que o editor envia ao descartar a confirmação).
- `DELETE /disciplinas/{id}` → 409 se algum aluno já a marcou; senão a disciplina sai também da lista de pré-requisitos das outras (e das ofertas, equivalências e planejamentos). Antes de apagar, o back guarda em `disciplina_removida` a disciplina, o lugar dela na linha e essas ligações.
- `POST /disciplinas/{id}/restauracao` desfaz a última remoção da disciplina: ela volta com o mesmo id, no mesmo lugar e com a mesma pendência, e voltam os pré-requisitos (nos dois sentidos), equivalências, ofertas com os blocos de horário e planejamentos cujo outro lado ainda existe. 404 se não há remoção guardada (cada remoção se desfaz uma vez), 409 com `campo: "codigo"` se o código voltou a ser usado no fluxo, 422 se o semestre dela não existe mais. É o que o "Descartar alterações" do editor usa; cópias com mais de 30 dias são apagadas.
- `GET /fluxos/{id}/avisos` devolve `[{ "tipo", "disciplinaId", "codigo", "preRequisitoId", "mensagem" }]`, com `tipo` `PRE_REQUISITO_FORA_DE_ORDEM`, `EXTERNA_PENDENTE` ou `SEM_DISCIPLINAS` (fluxo sem obrigatórias). `POST /fluxos/{id}/publicacao` publica, ou devolve 409 com um detalhe (`campo: "avisos"`) por aviso. Publicar de novo não muda nada, e fluxo publicado continua editável.

### 4.4 Equivalências e ofertas (coordenador)

| Método | Endpoint | Papel | HU | Descrição |
|---|---|---|---|---|
| GET | `/fluxos/{id}/equivalencias?outroFluxo={id}&busca=&pagina=&tamanho=` | C | HU04 | Equivalências entre dois fluxos, com busca e paginação |
| GET, POST | `/disciplinas/{id}/equivalencias` | C | HU04 | Listar e cadastrar equivalências (409 se repetida ou do mesmo fluxo) |
| PUT | `/disciplinas/{id}/equivalencias/{equivalenteId}` | C | HU04 | Editar: troca o par por outro numa transação só (remover + cadastrar) |
| DELETE | `/disciplinas/{id}/equivalencias/{equivalenteId}` | C | HU04 | Remover |
| GET | `/periodos-matricula/{id}/fluxos/{fluxoId}/ofertas` | Todos | HU05, HU14 | Ofertas do período para o fluxo (o aluno vê horário e professor só durante o período aberto) |
| PUT | `/periodos-matricula/{id}/fluxos/{fluxoId}/ofertas` | C | HU05 | Substituir o conjunto de ofertas (422 se faltar horário/carga flexível ou responsável) |

Equivalências (T09):

- Cada item é `{ "disciplina": {...}, "equivalente": {...} }`, e cada ponta traz `id`, `codigo`, `nome`, `creditos`, `cargaHoraria`, `tipo`, `semestre` (nulo nas optativas), `fluxoId` e `fluxoNome`. A relação é simétrica: `disciplina` é sempre a ponta do fluxo (ou da disciplina) consultado.
- A lista entre dois fluxos devolve `{ "itens", "total", "pagina", "tamanho", "totalPaginas" }`, com `pagina` começando em 0 e `tamanho` 5 por padrão (máximo 100). A busca ignora acentos e maiúsculas e olha código e nome das duas pontas. A ordem é pelo semestre do fluxo consultado (optativas no fim) e depois pelo código. Sem `outroFluxo` → 400.
- `POST` recebe `{ "equivalenteId" }` e devolve 201. `PUT` recebe `{ "disciplinaId", "equivalenteId" }` com o novo par. Mesmo fluxo ou par já cadastrado, em qualquer ordem → 409 com `campo: "equivalenteId"`. Fluxos de cursos diferentes ou pré-requisito externo → 422. `DELETE` aceita o par em qualquer ordem.
- O par é guardado uma vez; o índice único sobre `LEAST`/`GREATEST` dos dois ids impede a ordem inversa (`V2_09`).

Ofertas (T10):

- A resposta é `{ "periodo": { "id", "semestreLetivo", "dataInicio", "dataFim", "aberto" }, "fluxoId", "fluxoNome", "ofertas": [...] }`. Cada oferta traz `disciplinaId`, `codigo`, `nome`, `creditos`, `tipo`, `semestre` (nulo nas optativas), `professor`, `cargaFlexivel` e `blocos` (`[{ "dia": "SEG", "horaInicio": "08:00", "horaFim": "10:00" }]`, na ordem da semana). A lista segue a ordem do fluxo, com as optativas no fim.
- O `PUT` recebe `{ "ofertas": [{ "disciplinaId", "professor", "cargaFlexivel", "blocos" }] }` e substitui todas as ofertas do fluxo naquele período: a disciplina que não vier deixa de ser ofertada; lista vazia remove todas.
- 422, sem salvar nada, com um detalhe por problema em `ofertas[i].<campo>`: professor vazio; sem horário e sem carga flexível; carga flexível com horário; hora de fim que não é depois da de início; horário repetido; disciplina de outro fluxo, repetida ou pré-requisito externo. Fluxo de outro curso que não o do período → 422.
- O fluxo pode ser rascunho, para a coordenação preparar a oferta antes de publicar. Tabelas `oferta` e `bloco_horario` na `V2_10`.
- Aluno (T17): só períodos do curso do seu fluxo (403 nos outros) e só fluxo publicado, o seu ou outro do curso (rascunho → 404). Fora do período aberto (`periodo.aberto: false`), cada oferta vem com `professor`, `cargaFlexivel` e `blocos` nulos; código, nome, créditos, tipo e semestre continuam. Aluno sem fluxo → 404. O `PUT` continua só da coordenação e do admin.

### 4.5 Aluno

| Método | Endpoint | Papel | HU | Descrição |
|---|---|---|---|---|
| PUT | `/alunos/{id}/fluxo` | Al | HU06, HU13 | Selecionar o fluxo inicial ou confirmar a troca |
| GET | `/alunos/{id}/fluxos/{fluxoId}/simulacao` | Al | HU12, HU13 | Aproveitadas por equivalência, pendentes e cursadas sem equivalência |
| PUT, DELETE | `/alunos/{id}/disciplinas/{discId}` | Al | HU07, HU09, HU18, HU19 | Marcar cursada/cursando (inclusive pré-requisito externo); DELETE desmarca |
| GET | `/alunos/{id}/fluxograma` | Al | HU08, HU15 | Estados, resumo (percentual, cursadas, cursando, disponíveis) e créditos optativos |
| GET | `/disciplinas/{id}` | Todos | HU09 | Detalhes e cadeia de pré-requisitos (antes e depois) |
| GET, POST | `/alunos/{id}/planejamentos` | Al | HU10, HU11, HU12 | Listar e salvar planejamentos (no fluxo atual ou num fluxo simulado) |
| GET, PUT, DELETE | `/planejamentos/{id}` | Al | HU10, HU11, HU14, HU16 | Abrir, alterar (inclui nome, principal e "confirmar seleção") ou remover |
| GET | `/planejamentos/{id}/fluxograma` | Al | HU10 | Estados recalculados considerando os semestres simulados |
| GET | `/planejamentos/{id}/previsao` | Al | HU21 | Conclusão prevista e créditos concluídos, planejados e pendentes |
| GET | `/planejamentos/{id}/conflitos?periodoId=` | Al | HU16, HU17 | Conflitos entre disciplinas e com horários indisponíveis |
| GET, POST | `/alunos/{id}/horarios-indisponiveis` | Al | HU17 | Listar e cadastrar |
| PUT, DELETE | `/horarios-indisponiveis/{id}` | Al | HU17 | Editar ou remover |

**Planejamentos (T11), contrato:**

- `POST /alunos/{id}/planejamentos` recebe `{ "nome", "principal"?, "semestres": [ { "disciplinas": [ids] }, … ], "fluxoId"? }`. A posição em `semestres` é o semestre simulado (0 → 1º), e `semestreInicial` é o semestre da próxima matrícula do curso: o do período aberto ou do próximo cadastrado; com todos os períodos encerrados, o seguinte ao do último; sem período, o próximo a começar pela data (.1 em março, .2 em agosto). Sem `fluxoId`, usa o fluxo atual do aluno. Com `fluxoId` de outro fluxo (HU12), valem as regras da simulação de troca (publicado, do mesmo curso; rascunho dá 404 e outro curso 422), e o fluxo do aluno não muda.
- Num planejamento fora do fluxo atual do aluno, o que já foi cursado vem das equivalências, como em `GET /alunos/{id}/fluxos/{fluxoId}/simulacao` (as aproveitadas contam como marcadas). Isso vale para o fluxograma, a previsão e a matrícula do planejamento. Se o aluno confirmar a troca para esse fluxo (HU13), o planejamento passa a usar as marcações reais.
- `PUT /planejamentos/{id}` é parcial: `nome`, `principal` e `semestres` ausentes ficam como estão. `principal: true` tira o principal do anterior.
- Seleção que não respeita a regra da seção 5 (pré-requisito pendente, já cursada ou cursando, externa ou repetida) → 409, com um detalhe por disciplina (`campo` = `semestres[i].disciplinas`). Disciplina de outro fluxo → 404. Nome repetido → 409.
- Se as marcações mudam depois de salvar, o planejamento continua salvo: `GET` devolve `valido: false` e a lista `problemas`, e a seleção afetada não conta para desbloqueio nem créditos.
- `totais` (lista, detalhe e fluxograma): créditos concluídos, cursando, planejados e pendentes em relação ao total exigido. Optativos acima do exigido não contam no total.
- `GET /planejamentos/{id}/fluxograma` devolve o fluxo com os estados reais e, por semestre simulado, `disponiveis`, `selecionadas` e `liberadas` (ids), além de `disponiveisAoFinal` e `obrigatoriasPendentes`. O front da simulação (T12) recalcula os desbloqueios na hora com os pré-requisitos do fluxo, e o back confere de novo ao salvar.
- `GET /planejamentos/{id}/previsao` (HU21, T14) devolve `conclusaoPrevista`, `duracaoSemestres`, `quantidadeDisciplinas`, os `semestres` do percurso (`semestreLetivo`, `situacao` `CONCLUIDO` ou `PLANEJADO`, `quantidadeDisciplinas` e `creditos`), os `totais`, `completo` e as `obrigatoriasPendentes`. Os concluídos são as obrigatórias cursadas agrupadas pelo semestre do fluxo e rotuladas para trás a partir de `semestreInicial` (seção 3.1).

**Conflitos de horário (T18), contrato:**

- `GET /planejamentos/{id}/conflitos?periodoId=` olha o semestre simulado com o mesmo semestre letivo do período (`semestreSimulado`, nulo se o planejamento não chega nele) e compara as ofertas das disciplinas selecionadas nesse semestre entre si e com os horários indisponíveis do aluno. Carga flexível e disciplina sem oferta no período não entram.
- Cada item de `conflitos` tem `tipo` (`ENTRE_DISCIPLINAS` ou `HORARIO_INDISPONIVEL`), `disciplinas` (`id`, `codigo`, `nome`), `dia`, `horaInicio` e `horaFim` (o trecho em que os horários se cruzam), `horarioIndisponivelId` (só no segundo tipo) e `mensagem`. Um conflito por dia: duas disciplinas que se cruzam na terça e na quinta geram dois itens.
- Fora do período aberto, `periodoAberto: false` e a lista vem vazia, porque o aluno não vê os horários (HU14).
- Período de outro curso → 422 (`campo: "periodoId"`); inexistente → 404; planejamento de outro aluno → 403.
- "Confirmar seleção": `PUT /planejamentos/{id}` com `confirmarSelecao: true` e `periodoId`. Grava como no rascunho, mas com conflito → 409 (um detalhe por conflito, `campo` = `semestres[i].disciplinas`) e nada é gravado; período fechado → 409; sem `periodoId` → 400.

**Simulação de troca de fluxo (T15), contrato:**

- `GET /alunos/{id}/fluxos/{fluxoId}/simulacao` só consulta: o fluxo do aluno não muda (a troca é a confirmação da HU13). Vale para fluxo publicado do mesmo curso, inclusive em prévia. Rascunho ou inexistente → 404; o próprio fluxo do aluno ou fluxo de outro curso → 422 com `campo: "fluxoId"`; aluno sem fluxo → 404.
- Devolve `fluxoAtual` (`id`, `nome`, `vigenciaInicio`, `rotulo`), `fluxoSimulado` (mesmo formato de `GET /fluxos/{id}`, com o `estado` de cada disciplina) e `resumo` (o mesmo da Matriz, HU08, calculado no fluxo simulado).
- `aproveitadas`: disciplinas do fluxo simulado que o aluno já cumpre, com `situacao` (CURSADA se alguma origem está cursada; senão, CURSANDO), `origens` (as do fluxo atual) e `porEquivalencia`. Pré-requisito externo cumprido é a mesma disciplina nos dois fluxos e é aproveitado pelo código (`porEquivalencia: false`).
- `pendentes`: obrigatórias do fluxo simulado não aproveitadas. `semEquivalencia`: marcadas no fluxo atual sem correspondente no simulado, com a `situacao`; é a lista que a confirmação da troca (HU13) mostra.

**Confirmação da troca (T16), contrato:**

- `PUT /alunos/{id}/fluxo` com `{ "fluxoId", "confirmarTroca": true }` confirma a troca (HU13) com as mesmas regras e o mesmo cálculo da simulação: rascunho ou inexistente → 404; o próprio fluxo ou fluxo de outro curso → 422; aluno sem fluxo → 404. Fluxo em prévia é aceito, como na simulação.
- As `aproveitadas` viram marcações no novo fluxo com a mesma `situacao` (se já houver marcação ali, cursada prevalece sobre cursando), e `aluno.fluxo_id` passa a ser o novo fluxo. As marcações do fluxo anterior ficam guardadas, sem aparecer (seção 3.1).
- Sem `confirmarTroca`, o `PUT` continua sendo só a seleção do fluxo inicial (HU06): quem já marcou disciplinas recebe 409.

### 4.6 Contrato e erros

Códigos: 200, 201, 204, 400 (requisição malformada), 401 (não autenticado), 403 (sem permissão ou recurso de outro usuário), 404, 409 (conflito: período sobreposto, equivalência repetida, publicação com avisos, remoção de disciplina marcada, confirmação com conflito de horário) e 422 (CSV ou oferta inválidos). Formato único de erro:

```json
{ "erro": "Pré-requisito CC999 não existe no arquivo",
  "detalhes": [ { "linha": 26, "campo": "pre_requisitos" } ] }
```

Exemplo (HU18):

```
PUT /alunos/42/disciplinas/317
{ "situacao": "CURSANDO" }
-> 200 OK
```

PUT e DELETE são idempotentes.

## 5. Regras de cálculo

- **Disponível:** não está cursada nem cursando e **todos** os pré-requisitos (inclusive externos) estão `CURSADA`. Caso contrário, **Bloqueada**.
- **Simulação (HU10):** no semestre simulado *k*, contam como concluídas as cursadas, as cursando e as selecionadas nos semestres 1..*k*−1. Selecionáveis = disponíveis segundo essa regra, inclusive optativas.
- **Optativas (HU15):** créditos optativos cursados + planejados, comparados com `creditos_optativos_exigidos`.
- **Previsão (HU21):** conclusão = semestre letivo do último semestre simulado; pendentes = total exigido − (concluídos + planejados).
- **Conflito de horário (HU16, HU17):** dois blocos no mesmo dia com `inicio1 < fim2` e `inicio2 < fim1`. Carga flexível não conflita.
- **Avisos do editor (HU20):** disciplina no mesmo semestre ou em semestre anterior ao de um pré-requisito; pré-requisito vindo do CSV que não foi encontrado (disciplina externa pendente).

## 6. Ambiente

**Docker Compose.** `docker compose up --build` na raiz sobe três containers: PostgreSQL 17, a API (jar compilado com o Maven Wrapper e rodando no JRE 21) e o front-end compilado e servido pelo nginx, que também repassa `/api` para a API. Usa o perfil `dev`. Portas padrão 5173 (front) e 8080 (API), trocáveis por `PORTA_WEB` e `PORTA_API`; os dados ficam no volume `dados-postgres`.

**Execução local, sem Docker.** Basta Java 21 e Node.js 20 ou mais novo; os comandos estão no README.

- **API:** `./mvnw spring-boot:test-run` (Maven Wrapper, sem instalar o Maven) sobe o Spring Boot com um PostgreSQL embutido, o mesmo dos testes de integração, com os dados em `~/.aps-fluxograma/pg-dados`. Com um PostgreSQL próprio: `./mvnw spring-boot:run` e as variáveis `DB_URL`, `DB_USUARIO` e `DB_SENHA`.
- **Front-end:** `npm run dev` (Vite), que repassa `/api` para a API na porta 8080.
- **Dados de desenvolvimento:** o perfil `dev`, padrão, cria o curso CC, o fluxo 2023.1 lido de `docs/exemplos/modelo-fluxo.csv`, um coordenador e um aluno de demonstração (o admin vem da migração do primeiro admin, `V2_04`, com a senha do README), com nome genérico, com os semestres 1 a 4 cursados. As senhas valem só para desenvolvimento e estão no README; em produção usa-se o perfil `prod`, sem esses dados. O perfil `demo`, ligado junto com o `dev`, acrescenta os dados de uma apresentação: período de matrícula aberto, segunda matriz em prévia com equivalências, ofertas com conflito de horário, horário indisponível e planejamento do aluno de demonstração (`DadosDemonstracao`, pelos serviços da aplicação).
- **Windows:** a API guarda os sockets locais do Java em `~/.aps-fluxograma/sockets`, porque em algumas máquinas a pasta temporária do sistema impede o servidor web de subir.

**Produção (perfil `prod`).** Sem os dados de desenvolvimento: o banco começa só com o primeiro admin, criado pela `V2_04` com `ADMIN_EMAIL` e `ADMIN_SENHA`, que cadastra cursos e coordenadores; os fluxos vêm da coordenação. Também exige `JWT_SEGREDO` e as variáveis do banco.

## 7. Entregas

- **MVP — jornada do aluno (entregue):** HU22 (criar conta e entrar), HU06 (escolher o fluxo), HU07 (marcar cursadas), HU08 (matriz com estados e resumo), HU09 (detalhes e modo foco) e HU18/HU19 (cursando, desmarcar).
- **Segunda entrega (entregue em dezembro de 2026):** telas do admin (HU01, HU02) com o primeiro admin por migração, incluindo as ações da coordenação em qualquer curso; telas da coordenação (HU03 a HU05, HU20); simulação, planejamentos e previsão (HU10, HU11, HU15, HU21); troca de fluxo, com planejamento no fluxo simulado (HU12, HU13); matrícula do período com conflito de horário (HU14, HU16); horários indisponíveis (HU17); Docker Compose.
