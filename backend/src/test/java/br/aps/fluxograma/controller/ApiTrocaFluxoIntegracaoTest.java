package br.aps.fluxograma.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import br.aps.fluxograma.PostgresEmbutidoConfig;
import br.aps.fluxograma.config.DadosDesenvolvimento;
import br.aps.fluxograma.model.Curso;
import br.aps.fluxograma.model.Equivalencia;
import br.aps.fluxograma.model.Fluxo;
import br.aps.fluxograma.model.StatusFluxo;
import br.aps.fluxograma.repository.CursoRepository;
import br.aps.fluxograma.repository.DisciplinaRepository;
import br.aps.fluxograma.repository.EquivalenciaRepository;
import br.aps.fluxograma.service.ImportacaoFluxoService;
import br.aps.fluxograma.service.LeitorCsvFluxo;

/**
 * Simulação de troca de fluxo (HU12). Cada teste usa um curso próprio, com um aluno no fluxo
 * antigo, para não mexer no curso CC usado pelos outros testes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresEmbutidoConfig.class)
@ActiveProfiles("dev")
class ApiTrocaFluxoIntegracaoTest {

	private static final AtomicInteger SEQUENCIA = new AtomicInteger();

	/** Matriz antiga. AA103 exige o pré-requisito externo MT01. */
	private static final String CSV_ANTIGO = """
			codigo;nome;semestre;creditos;carga_horaria;pre_requisitos;optativa
			AA101;Cálculo I;1;4;64;;Não
			AA103;Física I;2;4;64;AA101,EXT:MT01;Não
			AA104;Algoritmos;1;4;64;;Não
			AA105;Estruturas de Dados;2;4;64;AA104;Não
			AA107;Redes;1;4;64;;Não
			""";

	/** Matriz nova, com o mesmo pré-requisito externo MT01. */
	private static final String CSV_NOVO = """
			codigo;nome;semestre;creditos;carga_horaria;pre_requisitos;optativa
			BB101;Cálculo Diferencial e Integral I;1;4;64;;Não
			BB103;Física para Computação;2;4;64;BB101,EXT:MT01;Não
			BB104;Programação e Algoritmos;1;4;64;;Não
			BB105;Estruturas de Dados;2;4;64;BB104;Não
			BB106;Banco de Dados;3;4;64;BB105;Não
			OP01;Tópicos Especiais;99;4;64;;Sim
			""";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private CursoRepository cursoRepository;

	@Autowired
	private DisciplinaRepository disciplinaRepository;

	@Autowired
	private EquivalenciaRepository equivalenciaRepository;

	@Autowired
	private ImportacaoFluxoService importacao;

	private Fluxo antigo;

	private Fluxo novo;

	private Fluxo maisNovo;

	private Fluxo rascunho;

	private long alunoId;

	private String aluno;

	@BeforeEach
	void alunoNoFluxoAntigo() throws Exception {
		int n = SEQUENCIA.incrementAndGet();
		String sufixo = System.nanoTime() % 1_000_000 + "-" + n;
		Curso curso = cursoRepository.save(new Curso("TF" + sufixo, "Curso de teste " + sufixo));
		antigo = importacao.criarFluxo(curso, "2015.1", "2015.1", 0, StatusFluxo.PUBLICADO, LeitorCsvFluxo.ler(CSV_ANTIGO));
		novo = importacao.criarFluxo(curso, "2023.1", "2023.1", 4, StatusFluxo.PUBLICADO, LeitorCsvFluxo.ler(CSV_NOVO));
		maisNovo = importacao.criarFluxo(curso, "2099.1", "2099.1", 4, StatusFluxo.PUBLICADO, LeitorCsvFluxo.ler(CSV_NOVO));
		rascunho = importacao.criarFluxo(curso, "2030.1", "2030.1", 4, StatusFluxo.RASCUNHO, LeitorCsvFluxo.ler(CSV_NOVO));
		equivaler("AA101", "BB101");
		equivaler("AA104", "BB104");
		equivaler("AA105", "BB105");

		String matricula = "77" + System.nanoTime() % 100_000_000;
		String corpo = mvc
			.perform(json(post("/auth/registro"), """
					{"matricula": "%s", "nome": "Aluno Troca", "email": "troca%s@teste.dev", "senha": "segredo1"}
					""".formatted(matricula, matricula)))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		aluno = JsonPath.read(corpo, "$.token");
		alunoId = ((Number) JsonPath.read(corpo, "$.usuario.id")).longValue();
		autenticado(json(put("/alunos/" + alunoId + "/fluxo"), "{\"fluxoId\": " + antigo.getId() + "}"), aluno)
			.andExpect(status().isOk());
		marcar("AA101", "CURSADA");
		marcar("AA104", "CURSADA");
		marcar("AA105", "CURSANDO");
		marcar("MT01", "CURSADA");
		marcar("AA107", "CURSADA");
	}

	@Test
	@DisplayName("HU12: aproveitadas por equivalência e pelo código da externa, pendentes e sem equivalência")
	void simular() throws Exception {
		autenticado(get(simulacao(novo)), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$.fluxoAtual.nome").value("2015.1"))
			.andExpect(jsonPath("$.fluxoSimulado.nome").value("2023.1"))
			.andExpect(jsonPath("$.aproveitadas[*].disciplina.codigo", contains("BB101", "BB104", "BB105", "MT01")))
			.andExpect(jsonPath("$.aproveitadas[*].situacao", contains("CURSADA", "CURSADA", "CURSANDO", "CURSADA")))
			.andExpect(jsonPath("$.aproveitadas[0].porEquivalencia").value(true))
			.andExpect(jsonPath("$.aproveitadas[0].origens[0].codigo").value("AA101"))
			.andExpect(jsonPath("$.aproveitadas[3].porEquivalencia").value(false))
			.andExpect(jsonPath("$.pendentes[*].codigo", containsInAnyOrder("BB103", "BB106")))
			.andExpect(jsonPath("$.semEquivalencia[*].disciplina.codigo", contains("AA107")))
			.andExpect(jsonPath("$.semEquivalencia[0].situacao").value("CURSADA"))
			// Progresso no fluxo simulado, com o mesmo cálculo da Matriz
			.andExpect(jsonPath("$.resumo.cursadas").value(2))
			.andExpect(jsonPath("$.resumo.cursando").value(1))
			.andExpect(jsonPath("$.resumo.creditosConcluidos").value(8))
			.andExpect(jsonPath("$.resumo.totalCreditosExigidos").value(24))
			.andExpect(jsonPath("$.resumo.percentualConcluido", greaterThan(0)))
			// BB103 fica disponível: BB101 aproveitada e MT01 cumprida
			.andExpect(jsonPath("$.fluxoSimulado.semestres[1].disciplinas[?(@.codigo == 'BB103')].estado")
				.value("DISPONIVEL"));

		// Só consulta: o aluno continua no fluxo antigo
		autenticado(get("/alunos/" + alunoId + "/fluxograma"), aluno)
			.andExpect(jsonPath("$.fluxo.nome").value("2015.1"));
	}

	@Test
	@DisplayName("HU12: a matriz Atual, com vigência futura, pode ser simulada; sem equivalências, só a externa vale")
	void atualSemEquivalencias() throws Exception {
		autenticado(get(simulacao(maisNovo)), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$.fluxoSimulado.rotulo").value("ATUAL"))
			.andExpect(jsonPath("$.aproveitadas[*].disciplina.codigo", contains("MT01")))
			.andExpect(jsonPath("$.semEquivalencia", hasSize(4)))
			.andExpect(jsonPath("$.pendentes", hasSize(5)));
	}

	@Test
	@DisplayName("HU12: rascunho não aparece, o próprio fluxo e outro curso não valem, e só o próprio aluno simula")
	void regras() throws Exception {
		autenticado(get(simulacao(rascunho)), aluno).andExpect(status().isNotFound());
		autenticado(get(simulacao(antigo)), aluno).andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.detalhes[0].campo").value("fluxoId"));
		autenticado(get("/alunos/" + alunoId + "/fluxos/999999/simulacao"), aluno).andExpect(status().isNotFound());

		Curso outroCurso = cursoRepository.save(new Curso("TX" + System.nanoTime() % 1_000_000, "Outro curso"));
		Fluxo deOutroCurso = importacao.criarFluxo(outroCurso, "2023.1", "2023.1", 0, StatusFluxo.PUBLICADO,
				LeitorCsvFluxo.ler(CSV_NOVO));
		autenticado(get(simulacao(deOutroCurso)), aluno).andExpect(status().isUnprocessableContent());

		String demo = JsonPath.read(mvc
			.perform(json(post("/auth/login"), "{\"login\": \"%s\", \"senha\": \"%s\"}"
				.formatted(DadosDesenvolvimento.ALUNO_MATRICULA, DadosDesenvolvimento.ALUNO_SENHA)))
			.andReturn()
			.getResponse()
			.getContentAsString(), "$.token");
		autenticado(get(simulacao(novo)), demo).andExpect(status().isForbidden());
		mvc.perform(get(simulacao(novo))).andExpect(status().isUnauthorized());
	}

	private void equivaler(String codigoAntigo, String codigoNovo) {
		equivalenciaRepository.save(new Equivalencia(
				disciplinaRepository.findByFluxoIdAndCodigo(antigo.getId(), codigoAntigo).orElseThrow(),
				disciplinaRepository.findByFluxoIdAndCodigo(novo.getId(), codigoNovo).orElseThrow()));
	}

	private void marcar(String codigo, String situacao) throws Exception {
		long id = disciplinaRepository.findByFluxoIdAndCodigo(antigo.getId(), codigo).orElseThrow().getId();
		autenticado(json(put("/alunos/" + alunoId + "/disciplinas/" + id), "{\"situacao\": \"" + situacao + "\"}"),
				aluno)
			.andExpect(status().isOk());
	}

	@Test
	@DisplayName("HU13: confirmar leva as equivalentes como marcadas e o aluno passa a seguir só o novo fluxo")
	void confirmarTroca() throws Exception {
		autenticado(json(put(fluxoDoAluno()), troca(novo)), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$.fluxoId").value(novo.getId()));

		autenticado(get("/alunos/" + alunoId + "/fluxograma"), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$.fluxo.nome").value("2023.1"))
			.andExpect(jsonPath("$.fluxo.semestres[0].disciplinas[?(@.codigo == 'BB101')].estado").value("CURSADA"))
			.andExpect(jsonPath("$.fluxo.semestres[0].disciplinas[?(@.codigo == 'BB104')].estado").value("CURSADA"))
			.andExpect(jsonPath("$.fluxo.semestres[1].disciplinas[?(@.codigo == 'BB105')].estado").value("CURSANDO"))
			.andExpect(jsonPath("$.fluxo.semestres[1].disciplinas[?(@.codigo == 'BB103')].estado").value("DISPONIVEL"))
			// Mesmo resumo que a simulação mostrou antes de confirmar
			.andExpect(jsonPath("$.resumo.cursadas").value(2))
			.andExpect(jsonPath("$.resumo.cursando").value(1))
			.andExpect(jsonPath("$.resumo.creditosConcluidos").value(8));
	}

	@Test
	@DisplayName("HU13: sem confirmarTroca, quem já marcou disciplinas não troca de fluxo (409)")
	void trocaSoComConfirmacao() throws Exception {
		autenticado(json(put(fluxoDoAluno()), "{\"fluxoId\": " + novo.getId() + "}"), aluno)
			.andExpect(status().isConflict());
		autenticado(get("/alunos/" + alunoId + "/fluxograma"), aluno)
			.andExpect(jsonPath("$.fluxo.nome").value("2015.1"));
	}

	@Test
	@DisplayName("HU13: as mesmas regras da simulação (rascunho 404, o próprio fluxo 422)")
	void confirmarComAsRegrasDaSimulacao() throws Exception {
		autenticado(json(put(fluxoDoAluno()), troca(rascunho)), aluno).andExpect(status().isNotFound());
		autenticado(json(put(fluxoDoAluno()), troca(antigo)), aluno).andExpect(status().isUnprocessableContent());
		autenticado(get("/alunos/" + alunoId + "/fluxograma"), aluno)
			.andExpect(jsonPath("$.fluxo.nome").value("2015.1"));
	}

	@Test
	@DisplayName("HU12: planejamento no fluxo simulado usa as aproveitadas e não troca o fluxo do aluno")
	void planejarNoFluxoSimulado() throws Exception {
		long bb103 = idNo(novo, "BB103");
		String corpo = autenticado(json(post(planejamentos()), """
				{"nome": "No fluxo novo", "fluxoId": %d, "semestres": [{"disciplinas": [%d]}]}
				""".formatted(novo.getId(), bb103)), aluno)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.planejamento.fluxoId").value(novo.getId()))
			.andExpect(jsonPath("$.planejamento.fluxoNome").value("2023.1"))
			.andExpect(jsonPath("$.planejamento.valido").value(true))
			.andReturn()
			.getResponse()
			.getContentAsString();
		long id = ((Number) JsonPath.read(corpo, "$.planejamento.id")).longValue();

		// BB101 vem cursada pela equivalência com AA101; BB103 fica no 1º semestre simulado
		autenticado(get("/planejamentos/" + id + "/fluxograma"), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$.fluxo.nome").value("2023.1"))
			.andExpect(jsonPath("$.fluxo.semestres[0].disciplinas[?(@.codigo == 'BB101')].estado").value("CURSADA"));
		autenticado(get(planejamentos()), aluno)
			.andExpect(jsonPath("$[?(@.id == %d)].fluxoNome".formatted(id)).value("2023.1"));

		// Escolher a que já veio aproveitada é recusado, como no fluxo do aluno
		autenticado(json(post(planejamentos()), """
				{"nome": "Repetida", "fluxoId": %d, "semestres": [{"disciplinas": [%d]}]}
				""".formatted(novo.getId(), idNo(novo, "BB101"))), aluno)
			.andExpect(status().isConflict());

		autenticado(get("/alunos/" + alunoId + "/fluxograma"), aluno)
			.andExpect(jsonPath("$.fluxo.nome").value("2015.1"));

		// Depois da troca (HU13), o mesmo planejamento segue no fluxo, agora com as marcações reais
		autenticado(json(put(fluxoDoAluno()), troca(novo)), aluno).andExpect(status().isOk());
		autenticado(get("/planejamentos/" + id + "/fluxograma"), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$.fluxo.semestres[0].disciplinas[?(@.codigo == 'BB101')].estado").value("CURSADA"));
	}

	@Test
	@DisplayName("HU12: planejamento só em fluxo que o aluno pode simular (rascunho 404, outro curso 422)")
	void planejarSoEmFluxoSimulavel() throws Exception {
		autenticado(json(post(planejamentos()), """
				{"nome": "Rascunho", "fluxoId": %d, "semestres": []}
				""".formatted(rascunho.getId())), aluno)
			.andExpect(status().isNotFound());

		Curso outroCurso = cursoRepository.save(new Curso("TY" + System.nanoTime() % 1_000_000, "Outro curso"));
		Fluxo deOutroCurso = importacao.criarFluxo(outroCurso, "2023.1", "2023.1", 0, StatusFluxo.PUBLICADO,
				LeitorCsvFluxo.ler(CSV_NOVO));
		autenticado(json(post(planejamentos()), """
				{"nome": "Outro curso", "fluxoId": %d, "semestres": []}
				""".formatted(deOutroCurso.getId())), aluno)
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.detalhes[0].campo").value("fluxoId"));

		// O próprio fluxo continua valendo, com ou sem fluxoId
		autenticado(json(post(planejamentos()), """
				{"nome": "No meu fluxo", "fluxoId": %d, "semestres": []}
				""".formatted(antigo.getId())), aluno)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.planejamento.fluxoId").value(antigo.getId()));
	}

	private long idNo(Fluxo fluxo, String codigo) {
		return disciplinaRepository.findByFluxoIdAndCodigo(fluxo.getId(), codigo).orElseThrow().getId();
	}

	private String planejamentos() {
		return "/alunos/" + alunoId + "/planejamentos";
	}

	private String fluxoDoAluno() {
		return "/alunos/" + alunoId + "/fluxo";
	}

	private static String troca(Fluxo fluxo) {
		return "{\"fluxoId\": " + fluxo.getId() + ", \"confirmarTroca\": true}";
	}

	private String simulacao(Fluxo fluxo) {
		return "/alunos/" + alunoId + "/fluxos/" + fluxo.getId() + "/simulacao";
	}

	private ResultActions autenticado(MockHttpServletRequestBuilder requisicao, String token) throws Exception {
		return mvc.perform(requisicao.header("Authorization", "Bearer " + token));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder requisicao, String corpo) {
		return requisicao.contentType(MediaType.APPLICATION_JSON).content(corpo);
	}
}
