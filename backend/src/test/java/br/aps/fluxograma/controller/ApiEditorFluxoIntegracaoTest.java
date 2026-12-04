package br.aps.fluxograma.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import br.aps.fluxograma.PostgresEmbutidoConfig;
import br.aps.fluxograma.config.DadosDesenvolvimento;
import br.aps.fluxograma.model.Coordenador;
import br.aps.fluxograma.model.Curso;
import br.aps.fluxograma.model.Fluxo;
import br.aps.fluxograma.model.StatusFluxo;
import br.aps.fluxograma.repository.CursoRepository;
import br.aps.fluxograma.repository.UsuarioRepository;
import br.aps.fluxograma.service.ImportacaoFluxoService;
import br.aps.fluxograma.service.LeitorCsvFluxo;

/**
 * Editor de fluxo (HU20). Cada teste usa um curso próprio, com o seu coordenador e um rascunho
 * vazio de 3 semestres, para não mexer no curso CC usado pelos outros testes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresEmbutidoConfig.class)
@ActiveProfiles("dev")
class ApiEditorFluxoIntegracaoTest {

	private static final AtomicInteger SEQUENCIA = new AtomicInteger();

	@Autowired
	private MockMvc mvc;

	@Autowired
	private CursoRepository cursoRepository;

	@Autowired
	private UsuarioRepository usuarioRepository;

	@Autowired
	private PasswordEncoder codificador;

	@Autowired
	private ImportacaoFluxoService importacao;

	@Autowired
	private DataSource dataSource;

	private Curso curso;

	private long fluxoId;

	private String coordenador;

	@BeforeEach
	void rascunhoVazio() throws Exception {
		int n = SEQUENCIA.incrementAndGet();
		String sufixo = System.nanoTime() % 1_000_000 + "-" + n;
		curso = cursoRepository.save(new Curso("ED" + sufixo, "Curso de teste " + sufixo));
		String email = "coord-ed" + sufixo + "@teste.dev";
		usuarioRepository.save(new Coordenador(email, "Coordenação " + sufixo, codificador.encode("senha123"), curso));
		coordenador = login(email, "senha123");
		String corpo = autenticado(json(post("/cursos/" + curso.getId() + "/fluxos"), """
				{"nome": "2030.1", "vigenciaInicio": "2030.1", "quantidadeSemestres": 3, "creditosOptativosExigidos": 0}
				"""), coordenador)
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		fluxoId = ((Number) JsonPath.read(corpo, "$.id")).longValue();
	}

	@Test
	@DisplayName("HU20: adicionar na posição, mover entre semestres e reordenar na linha")
	void adicionarEMover() throws Exception {
		adicionar(disciplina("A1", "OBRIGATORIA", 1, null)).andExpect(status().isCreated());
		adicionar(disciplina("A2", "OBRIGATORIA", 1, null));
		adicionar(disciplina("A0", "OBRIGATORIA", 1, 0))
			.andExpect(jsonPath("$.semestres[0].disciplinas[*].codigo", contains("A0", "A1", "A2")))
			.andExpect(jsonPath("$.semestres[0].disciplinas[*].ordem", contains(0, 1, 2)));

		// Mover A2 para o início do 2º semestre
		editar("A2", disciplina("A2", "OBRIGATORIA", 2, 0)).andExpect(status().isOk())
			.andExpect(jsonPath("$.semestres[0].disciplinas[*].codigo", contains("A0", "A1")))
			.andExpect(jsonPath("$.semestres[1].disciplinas[*].codigo", contains("A2")));
		// Trocar a ordem dentro do mesmo semestre
		editar("A1", disciplina("A1", "OBRIGATORIA", 1, 0))
			.andExpect(jsonPath("$.semestres[0].disciplinas[*].codigo", contains("A1", "A0")))
			.andExpect(jsonPath("$.semestres[0].disciplinas[*].ordem", contains(0, 1)));
		// Editar sem posição mantém o lugar
		editar("A0", """
				{"codigo": "A0", "nome": "Novo nome", "creditos": 6, "cargaHoraria": 96, "tipo": "OBRIGATORIA",
				 "semestre": 1}
				""")
			.andExpect(jsonPath("$.semestres[0].disciplinas[*].codigo", contains("A1", "A0")))
			.andExpect(jsonPath("$.semestres[0].disciplinas[1].nome").value("Novo nome"))
			.andExpect(jsonPath("$.semestres[0].disciplinas[1].creditos").value(6));

		// Virar optativa: sai da linha e vai para o catálogo
		editar("A1", disciplina("A1", "OPTATIVA", null, null))
			.andExpect(jsonPath("$.semestres[0].disciplinas[*].codigo", contains("A0")))
			.andExpect(jsonPath("$.optativas[*].codigo", contains("A1")));
	}

	@Test
	@DisplayName("HU20: validações de semestre, código e pré-requisitos (inclusive circular)")
	void validacoes() throws Exception {
		adicionar(disciplina("A1", "OBRIGATORIA", 1, null));
		adicionar(disciplina("A2", "OBRIGATORIA", 2, null, "A1"));

		adicionar(disciplina("a1", "OBRIGATORIA", 1, null)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detalhes[0].campo").value("codigo"));
		adicionar(disciplina("B1", "OBRIGATORIA", null, null)).andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.detalhes[0].campo").value("semestre"));
		adicionar(disciplina("B2", "OBRIGATORIA", 9, null)).andExpect(status().isUnprocessableContent());
		adicionar(disciplina("B3", "OPTATIVA", 1, null)).andExpect(status().isUnprocessableContent());
		autenticado(json(post(disciplinas()), "{\"codigo\": \"com espaço\", \"nome\": \"\"}"), coordenador)
			.andExpect(status().isBadRequest());
		// A1 exigir A2, que já exige A1
		editar("A1", disciplina("A1", "OBRIGATORIA", 1, null, "A2")).andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.erro").value("Pré-requisito circular: A2 já depende de A1"));
		editar("A1", disciplina("A1", "OBRIGATORIA", 1, null, "A1")).andExpect(status().isUnprocessableContent());

		// Pré-requisito de outro fluxo
		Fluxo outro = importacao.criarFluxo(curso, "2015.1", "2015.1", 0, StatusFluxo.RASCUNHO,
				LeitorCsvFluxo.ler("codigo;nome;semestre;creditos;carga_horaria;pre_requisitos;optativa\nX1;X;1;4;64;;Não\n"));
		String outroDetalhe = autenticado(get("/fluxos/" + outro.getId()), coordenador).andReturn()
			.getResponse()
			.getContentAsString();
		Number x1 = JsonPath.read(outroDetalhe, "$.semestres[0].disciplinas[0].id");
		autenticado(json(post(disciplinas()), """
				{"codigo": "B4", "nome": "B4", "creditos": 4, "cargaHoraria": 64, "tipo": "OBRIGATORIA",
				 "semestre": 2, "preRequisitos": [%d]}
				""".formatted(x1.longValue())), coordenador)
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.detalhes[0].campo").value("preRequisitos"));
	}

	@Test
	@DisplayName("HU20: semestres: adicionar, renomear e remover só vazio, renumerando os seguintes")
	void gerenciarSemestres() throws Exception {
		autenticado(json(post(semestres()), "{\"titulo\": \"Estágio\"}"), coordenador).andExpect(status().isCreated())
			.andExpect(jsonPath("$.semestres", hasSize(4)))
			.andExpect(jsonPath("$.semestres[3].titulo").value("Estágio"));
		autenticado(json(put(semestres() + "/3"), "{\"titulo\": \"Avançado\"}"), coordenador)
			.andExpect(jsonPath("$.semestres[2].titulo").value("Avançado"));
		adicionar(disciplina("C3", "OBRIGATORIA", 3, null));
		adicionar(disciplina("C4", "OBRIGATORIA", 4, null, "C3"));

		autenticado(delete(semestres() + "/3"), coordenador).andExpect(status().isConflict());
		autenticado(delete(semestres() + "/2"), coordenador).andExpect(status().isOk())
			.andExpect(jsonPath("$.semestres[*].numero", contains(1, 2, 3)))
			.andExpect(jsonPath("$.semestres[1].titulo").value("Avançado"))
			.andExpect(jsonPath("$.semestres[1].disciplinas[*].codigo", contains("C3")))
			.andExpect(jsonPath("$.semestres[2].titulo").value("Estágio"))
			.andExpect(jsonPath("$.semestres[2].disciplinas[*].codigo", contains("C4")))
			.andExpect(jsonPath("$.semestres[2].disciplinas[0].preRequisitos", hasSize(1)));
		autenticado(delete(semestres() + "/9"), coordenador).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("HU20: não publica com avisos; resolvidos, publica e o rótulo é calculado")
	void avisosEPublicacao() throws Exception {
		autenticado(get("/fluxos/" + fluxoId + "/avisos"), coordenador)
			.andExpect(jsonPath("$[*].tipo", contains("SEM_DISCIPLINAS")));

		adicionar(disciplina("A1", "OBRIGATORIA", 1, null));
		adicionar(disciplina("A2", "OBRIGATORIA", 1, null, "A1"));
		autenticado(get("/fluxos/" + fluxoId + "/avisos"), coordenador)
			.andExpect(jsonPath("$[*].tipo", contains("PRE_REQUISITO_FORA_DE_ORDEM")))
			.andExpect(jsonPath("$[0].codigo").value("A2"));
		autenticado(post("/fluxos/" + fluxoId + "/publicacao"), coordenador).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detalhes[0].campo").value("avisos"));

		editar("A2", disciplina("A2", "OBRIGATORIA", 2, null, "A1"));
		autenticado(get("/fluxos/" + fluxoId + "/avisos"), coordenador).andExpect(jsonPath("$", hasSize(0)));
		autenticado(post("/fluxos/" + fluxoId + "/publicacao"), coordenador).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("PUBLICADO"))
			.andExpect(jsonPath("$.rotulo").value("PREVIA"));
		// Publicado continua editável
		editar("A1", disciplina("A1", "OBRIGATORIA", 1, null)).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("PUBLICADO"));
	}

	@Test
	@DisplayName("HU03/HU20: externa pendente do CSV vira aviso até ser confirmada")
	void externaPendente() throws Exception {
		Fluxo importado = importacao.criarFluxo(curso, "2016.1", "2016.1", 0, StatusFluxo.RASCUNHO, LeitorCsvFluxo.ler("""
				codigo;nome;semestre;creditos;carga_horaria;pre_requisitos;optativa
				P1;Projeto;1;4;64;ZZ999;Não
				"""));
		autenticado(get("/fluxos/" + importado.getId() + "/avisos"), coordenador)
			.andExpect(jsonPath("$[*].tipo", contains("EXTERNA_PENDENTE")))
			.andExpect(jsonPath("$[0].mensagem").value(containsString("pré-requisito de P1")));
		Map<String, Map<String, Object>> codigos = ApiCriacaoFluxoIntegracaoTest.porCodigo(autenticado(
				get("/fluxos/" + importado.getId()), coordenador).andReturn().getResponse().getContentAsString());
		long zz = ((Number) codigos.get("ZZ999").get("id")).longValue();

		autenticado(json(put("/disciplinas/" + zz), """
				{"codigo": "ZZ999", "nome": "Pré-requisito de outro curso", "creditos": 0, "cargaHoraria": 0,
				 "tipo": "EXTERNA", "pendente": false}
				"""), coordenador)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.externas[0].pendente").value(false));
		autenticado(get("/fluxos/" + importado.getId() + "/avisos"), coordenador).andExpect(jsonPath("$", hasSize(0)));

		// Descartar: a confirmação volta atrás, e a externa removida volta pendente e ligada a P1
		autenticado(json(put("/disciplinas/" + zz), """
				{"codigo": "ZZ999", "nome": "ZZ999", "creditos": 0, "cargaHoraria": 0, "tipo": "EXTERNA", "pendente": true}
				"""), coordenador)
			.andExpect(jsonPath("$.externas[0].pendente").value(true));
		autenticado(delete("/disciplinas/" + zz), coordenador).andExpect(jsonPath("$.externas", hasSize(0)));
		autenticado(post("/disciplinas/" + zz + "/restauracao"), coordenador).andExpect(status().isOk())
			.andExpect(jsonPath("$.externas[0].id").value(zz))
			.andExpect(jsonPath("$.externas[0].pendente").value(true))
			.andExpect(jsonPath("$.semestres[0].disciplinas[0].preRequisitos", contains((int) zz)));
	}

	@Test
	@DisplayName("HU20: descartar a remoção traz a disciplina de volta com o mesmo id e as ligações apagadas")
	void descartarRemocao() throws Exception {
		JdbcClient sql = JdbcClient.create(dataSource);
		adicionar(disciplina("E1", "EXTERNA", null, null));
		adicionar(disciplina("A1", "OBRIGATORIA", 1, null));
		adicionar(disciplina("A2", "OBRIGATORIA", 1, null, "E1"));
		adicionar(disciplina("A9", "OBRIGATORIA", 1, null));
		adicionar(disciplina("A3", "OBRIGATORIA", 2, null, "A1", "A2"));
		long a2 = id("A2");
		long e1 = id("E1");

		// Ligações que a remoção apaga em cascata: equivalência com outro fluxo, oferta e planejamento
		String outro = autenticado(json(post("/cursos/" + curso.getId() + "/fluxos"), """
				{"nome": "Outro", "vigenciaInicio": "2031.1", "quantidadeSemestres": 1, "creditosOptativosExigidos": 0}
				"""), coordenador).andReturn().getResponse().getContentAsString();
		long outroId = ((Number) JsonPath.read(outro, "$.id")).longValue();
		String comY1 = autenticado(json(post("/fluxos/" + outroId + "/disciplinas"), """
				{"codigo": "Y1", "nome": "Y1", "creditos": 4, "cargaHoraria": 64, "tipo": "OBRIGATORIA", "semestre": 1}
				"""), coordenador).andReturn().getResponse().getContentAsString();
		long y1 = ((Number) JsonPath.read(comY1, "$.semestres[0].disciplinas[0].id")).longValue();
		sql.sql("INSERT INTO equivalencia (disciplina_id, equivalente_id) VALUES (?, ?)").params(y1, a2).update();
		long periodo = sql.sql("""
				INSERT INTO periodo_matricula (curso_id, semestre_letivo, data_inicio, data_fim)
				VALUES (?, '2030.1', DATE '2030-01-10', DATE '2030-01-20') RETURNING id
				""").params(curso.getId()).query(Long.class).single();
		long oferta = sql.sql("INSERT INTO oferta (disciplina_id, periodo_id, professor) VALUES (?, ?, 'Prof. Ana') RETURNING id")
			.params(a2, periodo).query(Long.class).single();
		sql.sql("""
				INSERT INTO bloco_horario (oferta_id, dia_semana, hora_inicio, hora_fim)
				VALUES (?, 'SEG', '08:00', '10:00'), (?, 'QUA', '08:00', '10:00')
				""").params(oferta, oferta).update();
		String sessao = mvc.perform(json(post("/auth/registro"), """
				{"matricula": "%1$s", "nome": "Aluno Descarte", "email": "desc%1$s@teste.dev", "senha": "segredo1"}
				""".formatted("77" + System.nanoTime() % 100_000_000)))
			.andReturn().getResponse().getContentAsString();
		long alunoId = ((Number) JsonPath.read(sessao, "$.usuario.id")).longValue();
		long plano = sql.sql("""
				INSERT INTO planejamento (aluno_id, fluxo_id, nome, semestre_inicial, criado_em, atualizado_em)
				VALUES (?, ?, 'Plano', '2030.1', now(), now()) RETURNING id
				""").params(alunoId, fluxoId).query(Long.class).single();
		sql.sql("INSERT INTO planejamento_disciplina VALUES (?, ?, 2)").params(plano, a2).update();
		// Ordem gravada a partir de 1, como no seed: a volta usa o lugar na linha, não a ordem
		sql.sql("UPDATE disciplina SET ordem = ordem + 1 WHERE fluxo_id = ?").params(fluxoId).update();

		autenticado(delete("/disciplinas/" + a2), coordenador).andExpect(status().isOk())
			.andExpect(jsonPath("$.semestres[0].disciplinas[*].codigo", contains("A1", "A9")))
			.andExpect(jsonPath("$.semestres[1].disciplinas[0].preRequisitos", hasSize(1)));
		assertLigacoes(sql, a2, 0);

		// Outra coordenação não desfaz
		String outroCoordenador = login(DadosDesenvolvimento.COORDENADOR_EMAIL, DadosDesenvolvimento.COORDENADOR_SENHA);
		autenticado(post("/disciplinas/" + a2 + "/restauracao"), outroCoordenador).andExpect(status().isForbidden());

		autenticado(post("/disciplinas/" + a2 + "/restauracao"), coordenador).andExpect(status().isOk())
			.andExpect(jsonPath("$.semestres[0].disciplinas[*].codigo", contains("A1", "A2", "A9")))
			.andExpect(jsonPath("$.semestres[0].disciplinas[*].ordem", contains(0, 1, 2)))
			.andExpect(jsonPath("$.semestres[0].disciplinas[1].id").value(a2))
			.andExpect(jsonPath("$.semestres[0].disciplinas[1].preRequisitos", contains((int) e1)))
			.andExpect(jsonPath("$.semestres[1].disciplinas[0].preRequisitos", hasSize(2)));
		assertLigacoes(sql, a2, 1);
		assertThat(sql.sql("""
				SELECT o.professor || ' ' || count(b.id) FROM oferta o JOIN bloco_horario b ON b.oferta_id = o.id
				WHERE o.disciplina_id = ? GROUP BY o.professor
				""").params(a2).query(String.class).single()).isEqualTo("Prof. Ana 2");
		// Uma remoção, um desfazer
		autenticado(post("/disciplinas/" + a2 + "/restauracao"), coordenador).andExpect(status().isNotFound());

		// Código usado de novo depois da remoção: não restaura por cima
		autenticado(delete("/disciplinas/" + a2), coordenador).andExpect(status().isOk());
		adicionar(disciplina("A2", "OBRIGATORIA", 2, null)).andExpect(status().isCreated());
		autenticado(post("/disciplinas/" + a2 + "/restauracao"), coordenador).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detalhes[0].campo").value("codigo"));
	}

	/** Equivalência, oferta e planejamento ligados à disciplina. */
	private static void assertLigacoes(JdbcClient sql, long disciplinaId, int esperado) {
		assertThat(sql.sql("""
				SELECT ARRAY[
				  (SELECT count(*) FROM equivalencia WHERE ? IN (disciplina_id, equivalente_id)),
				  (SELECT count(*) FROM oferta WHERE disciplina_id = ?),
				  (SELECT count(*) FROM planejamento_disciplina WHERE disciplina_id = ? AND semestre_simulado = 2)]::text
				""").params(disciplinaId, disciplinaId, disciplinaId).query(String.class).single())
			.isEqualTo("{%1$d,%1$d,%1$d}".formatted(esperado));
	}

	@Test
	@DisplayName("HU20/HU03: não remove disciplina marcada nem fluxo seguido por aluno; o resto, sim")
	void remocoes() throws Exception {
		adicionar(disciplina("A1", "OBRIGATORIA", 1, null));
		adicionar(disciplina("A2", "OBRIGATORIA", 1, null));
		adicionar(disciplina("A3", "OBRIGATORIA", 2, null, "A1", "A2"));
		autenticado(post("/fluxos/" + fluxoId + "/publicacao"), coordenador).andExpect(status().isOk());

		String sessao = mvc.perform(json(post("/auth/registro"), """
				{"matricula": "%1$s", "nome": "Aluno Editor", "email": "ed%1$s@teste.dev", "senha": "segredo1"}
				""".formatted("88" + System.nanoTime() % 100_000_000)))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		String aluno = JsonPath.read(sessao, "$.token");
		long alunoId = ((Number) JsonPath.read(sessao, "$.usuario.id")).longValue();
		autenticado(json(put("/alunos/" + alunoId + "/fluxo"), "{\"fluxoId\": " + fluxoId + "}"), aluno)
			.andExpect(status().isConflict()); // em prévia, o aluno ainda não escolhe
		autenticado(json(put("/fluxos/" + fluxoId), """
				{"nome": "2020.1", "vigenciaInicio": "2020.1", "creditosOptativosExigidos": 0}
				"""), coordenador)
			.andExpect(jsonPath("$.nome").value("2020.1"))
			.andExpect(jsonPath("$.rotulo").value("VIGENTE"));
		autenticado(json(put("/alunos/" + alunoId + "/fluxo"), "{\"fluxoId\": " + fluxoId + "}"), aluno)
			.andExpect(status().isOk());
		autenticado(json(put("/alunos/" + alunoId + "/disciplinas/" + id("A1")), "{\"situacao\": \"CURSADA\"}"), aluno)
			.andExpect(status().isOk());

		autenticado(delete("/disciplinas/" + id("A1")), coordenador).andExpect(status().isConflict());
		autenticado(delete("/disciplinas/" + id("A2")), coordenador).andExpect(status().isOk())
			.andExpect(jsonPath("$.semestres[0].disciplinas[*].codigo", contains("A1")))
			.andExpect(jsonPath("$.semestres[1].disciplinas[0].preRequisitos", hasSize(1)));
		autenticado(delete("/fluxos/" + fluxoId), coordenador).andExpect(status().isConflict());

		// Rascunho sem aluno sai, com semestres e disciplinas
		String outro = autenticado(json(post("/cursos/" + curso.getId() + "/fluxos"), """
				{"nome": "Descartável", "vigenciaInicio": "2031.1", "quantidadeSemestres": 2, "creditosOptativosExigidos": 0,
				 "baseFluxoId": %d}
				""".formatted(fluxoId)), coordenador)
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		long outroId = ((Number) JsonPath.read(outro, "$.id")).longValue();
		autenticado(delete("/fluxos/" + outroId), coordenador).andExpect(status().isNoContent());
		autenticado(get("/fluxos/" + outroId), coordenador).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("HU01/HU20: só a coordenação do curso ou o admin editam")
	void autorizacao() throws Exception {
		adicionar(disciplina("A1", "OBRIGATORIA", 1, null));
		String outroCoordenador = login(DadosDesenvolvimento.COORDENADOR_EMAIL, DadosDesenvolvimento.COORDENADOR_SENHA);
		autenticado(json(put("/disciplinas/" + id("A1")), disciplina("A1", "OBRIGATORIA", 2, null)), outroCoordenador)
			.andExpect(status().isForbidden());
		autenticado(post(semestres()), outroCoordenador).andExpect(status().isForbidden());
		autenticado(get("/fluxos/" + fluxoId + "/avisos"), outroCoordenador).andExpect(status().isForbidden());
		String aluno = login(DadosDesenvolvimento.ALUNO_MATRICULA, DadosDesenvolvimento.ALUNO_SENHA);
		autenticado(delete("/disciplinas/" + id("A1")), aluno).andExpect(status().isForbidden());
		String admin = login(DadosDesenvolvimento.ADMIN_EMAIL, DadosDesenvolvimento.ADMIN_SENHA);
		autenticado(post(semestres()), admin).andExpect(status().isCreated());
	}

	private ResultActions adicionar(String corpo) throws Exception {
		return autenticado(json(post(disciplinas()), corpo), coordenador);
	}

	private ResultActions editar(String codigo, String corpo) throws Exception {
		return autenticado(json(put("/disciplinas/" + id(codigo)), corpo), coordenador);
	}

	private long id(String codigo) throws Exception {
		String fluxo = autenticado(get("/fluxos/" + fluxoId), coordenador).andReturn().getResponse().getContentAsString();
		return ((Number) ApiCriacaoFluxoIntegracaoTest.porCodigo(fluxo).get(codigo).get("id")).longValue();
	}

	private String disciplina(String codigo, String tipo, Integer semestre, Integer posicao, String... requisitos)
			throws Exception {
		List<Long> ids = new ArrayList<>();
		for (String r : requisitos) {
			ids.add(id(r));
		}
		return """
				{"codigo": "%s", "nome": "Disciplina %s", "creditos": 4, "cargaHoraria": 64, "tipo": "%s",
				 "semestre": %s, "posicao": %s, "preRequisitos": %s}
				""".formatted(codigo, codigo, tipo, semestre, posicao, ids);
	}

	private String disciplinas() {
		return "/fluxos/" + fluxoId + "/disciplinas";
	}

	private String semestres() {
		return "/fluxos/" + fluxoId + "/semestres";
	}

	private String login(String login, String senha) throws Exception {
		String corpo = mvc
			.perform(json(post("/auth/login"), "{\"login\": \"%s\", \"senha\": \"%s\"}".formatted(login, senha)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(corpo, "$.token");
	}

	private ResultActions autenticado(MockHttpServletRequestBuilder requisicao, String token) throws Exception {
		return mvc.perform(requisicao.header("Authorization", "Bearer " + token));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder requisicao, String corpo) {
		return requisicao.contentType(MediaType.APPLICATION_JSON).content(corpo);
	}
}
