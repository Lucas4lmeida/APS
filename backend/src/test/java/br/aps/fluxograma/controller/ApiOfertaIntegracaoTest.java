package br.aps.fluxograma.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import br.aps.fluxograma.PostgresEmbutidoConfig;
import br.aps.fluxograma.config.DadosDesenvolvimento;
import br.aps.fluxograma.model.Aluno;
import br.aps.fluxograma.model.Coordenador;
import br.aps.fluxograma.model.Curso;
import br.aps.fluxograma.model.Fluxo;
import br.aps.fluxograma.model.PeriodoMatricula;
import br.aps.fluxograma.model.StatusFluxo;
import br.aps.fluxograma.repository.CursoRepository;
import br.aps.fluxograma.repository.DisciplinaRepository;
import br.aps.fluxograma.repository.PeriodoMatriculaRepository;
import br.aps.fluxograma.repository.UsuarioRepository;
import br.aps.fluxograma.service.ImportacaoFluxoService;
import br.aps.fluxograma.service.LeitorCsvFluxo;

/**
 * Oferta do período (HU05). Cada teste usa um curso próprio, com fluxo, período e coordenador,
 * para não mexer no curso CC usado pelos outros testes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresEmbutidoConfig.class)
@ActiveProfiles("dev")
class ApiOfertaIntegracaoTest {

	private static final AtomicInteger SEQUENCIA = new AtomicInteger();

	/** AA103 tem um pré-requisito externo (vira a disciplina EXTERNA MT01). */
	private static final String CSV = """
			codigo;nome;semestre;creditos;carga_horaria;pre_requisitos;optativa
			AA101;Algoritmos;1;4;64;;Não
			AA102;Geometria Analítica;1;4;64;;Não
			AA103;Estruturas de Dados;2;4;64;AA101,EXT:MT01;Não
			AC01;Atividades Complementares;99;12;204;;Sim
			""";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private CursoRepository cursoRepository;

	@Autowired
	private UsuarioRepository usuarioRepository;

	@Autowired
	private DisciplinaRepository disciplinaRepository;

	@Autowired
	private PeriodoMatriculaRepository periodoRepository;

	@Autowired
	private PasswordEncoder codificador;

	@Autowired
	private ImportacaoFluxoService importacao;

	private Curso curso;

	private Fluxo fluxo;

	private PeriodoMatricula periodo;

	private String coordenador;

	@BeforeEach
	void cursoComFluxoEPeriodo() throws Exception {
		int n = SEQUENCIA.incrementAndGet();
		String sufixo = System.nanoTime() % 1_000_000 + "-" + n;
		curso = cursoRepository.save(new Curso("O" + sufixo, "Curso de teste " + sufixo));
		String email = "coord-of" + sufixo + "@teste.dev";
		usuarioRepository.save(new Coordenador(email, "Coordenação " + sufixo, codificador.encode("senha123"), curso));
		coordenador = login(email, "senha123");
		fluxo = importacao.criarFluxo(curso, "2023.1", "2023.1", 12, StatusFluxo.PUBLICADO, LeitorCsvFluxo.ler(CSV));
		periodo = periodoRepository.save(new PeriodoMatricula(curso, "2027.1", LocalDate.of(2027, 1, 10),
				LocalDate.of(2027, 1, 20)));
	}

	@Test
	@DisplayName("HU05: salva horários, professor e carga flexível, e lista na ordem do fluxo")
	void salvarEListar() throws Exception {
		String corpo = """
				{"ofertas": [
				  {"disciplinaId": %d, "professor": "Profa. Ana", "cargaFlexivel": true, "blocos": []},
				  {"disciplinaId": %d, "professor": " Prof. Bruno ", "cargaFlexivel": false,
				   "blocos": [{"dia": "QUA", "horaInicio": "08:00", "horaFim": "10:00"},
				              {"dia": "SEG", "horaInicio": "08:00", "horaFim": "10:00"}]},
				  {"disciplinaId": %d, "professor": "Prof. Caio", "cargaFlexivel": false,
				   "blocos": [{"dia": "TER", "horaInicio": "18:30", "horaFim": "22:00"}]}
				]}
				""".formatted(id("AC01"), id("AA101"), id("AA103"));
		autenticado(json(put(ofertas()), corpo), coordenador).andExpect(status().isOk())
			.andExpect(jsonPath("$.periodo.semestreLetivo").value("2027.1"))
			.andExpect(jsonPath("$.ofertas[*].codigo", contains("AA101", "AA103", "AC01")));

		autenticado(get(ofertas()), coordenador).andExpect(status().isOk())
			.andExpect(jsonPath("$.fluxoNome").value("2023.1"))
			.andExpect(jsonPath("$.ofertas", hasSize(3)))
			.andExpect(jsonPath("$.ofertas[0].professor").value("Prof. Bruno"))
			// Blocos na ordem da semana, com horas HH:mm
			.andExpect(jsonPath("$.ofertas[0].blocos[*].dia", contains("SEG", "QUA")))
			.andExpect(jsonPath("$.ofertas[0].blocos[0].horaInicio").value("08:00"))
			.andExpect(jsonPath("$.ofertas[1].blocos[0].horaFim").value("22:00"))
			.andExpect(jsonPath("$.ofertas[2].cargaFlexivel").value(true))
			.andExpect(jsonPath("$.ofertas[2].semestre").isEmpty())
			.andExpect(jsonPath("$.ofertas[2].blocos", hasSize(0)));
	}

	@Test
	@DisplayName("HU05: o PUT substitui o conjunto, e o que não vier deixa de ser ofertado")
	void substituir() throws Exception {
		autenticado(json(put(ofertas()), umaOferta(id("AA101"), "Prof. A")), coordenador).andExpect(status().isOk());
		autenticado(json(put(ofertas()), umaOferta(id("AA102"), "Prof. B")), coordenador).andExpect(status().isOk());
		autenticado(get(ofertas()), coordenador)
			.andExpect(jsonPath("$.ofertas[*].codigo", contains("AA102")));

		autenticado(json(put(ofertas()), "{\"ofertas\": []}"), coordenador).andExpect(status().isOk())
			.andExpect(jsonPath("$.ofertas", hasSize(0)));
	}

	@Test
	@DisplayName("HU05: só salva com tudo preenchido; cada problema vem com o campo da linha, e nada muda")
	void validacoes() throws Exception {
		autenticado(json(put(ofertas()), umaOferta(id("AA101"), "Prof. A")), coordenador).andExpect(status().isOk());

		String invalido = """
				{"ofertas": [
				  {"disciplinaId": %d, "professor": "  ", "cargaFlexivel": false,
				   "blocos": [{"dia": "SEG", "horaInicio": "08:00", "horaFim": "10:00"}]},
				  {"disciplinaId": %d, "professor": "Prof. B", "cargaFlexivel": false, "blocos": []},
				  {"disciplinaId": %d, "professor": "Prof. C", "cargaFlexivel": true,
				   "blocos": [{"dia": "SEG", "horaInicio": "08:00", "horaFim": "10:00"}]},
				  {"disciplinaId": %d, "professor": "Prof. D", "cargaFlexivel": false,
				   "blocos": [{"dia": "SEG", "horaInicio": "10:00", "horaFim": "08:00"}]},
				  {"disciplinaId": %d, "professor": "Prof. E", "cargaFlexivel": true},
				  {"disciplinaId": 999999, "professor": "Prof. F", "cargaFlexivel": true}
				]}
				""".formatted(id("AA101"), id("AA102"), id("AA103"), id("AC01"), id("MT01"));
		autenticado(json(put(ofertas()), invalido), coordenador).andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.detalhes[*].campo", containsInAnyOrder("ofertas[0].professor", "ofertas[1].blocos",
					"ofertas[2].blocos", "ofertas[3].blocos", "ofertas[4].disciplinaId", "ofertas[5].disciplinaId")));

		String repetida = """
				{"ofertas": [
				  {"disciplinaId": %1$d, "professor": "Prof. A", "cargaFlexivel": true},
				  {"disciplinaId": %1$d, "professor": "Prof. B", "cargaFlexivel": true}
				]}
				""".formatted(id("AA102"));
		autenticado(json(put(ofertas()), repetida), coordenador).andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.detalhes[0].campo").value("ofertas[1].disciplinaId"));

		autenticado(json(put(ofertas()), "{}"), coordenador).andExpect(status().isBadRequest());

		// A oferta salva antes continua igual
		autenticado(get(ofertas()), coordenador)
			.andExpect(jsonPath("$.ofertas[*].professor", contains("Prof. A")));
	}

	@Test
	@DisplayName("HU01/HU05: só a coordenação do curso ou o admin; fluxo precisa ser do curso do período")
	void autorizacao() throws Exception {
		String corpo = umaOferta(id("AA101"), "Prof. A");
		String outroCoordenador = login(DadosDesenvolvimento.COORDENADOR_EMAIL, DadosDesenvolvimento.COORDENADOR_SENHA);
		autenticado(json(put(ofertas()), corpo), outroCoordenador).andExpect(status().isForbidden());
		autenticado(get(ofertas()), outroCoordenador).andExpect(status().isForbidden());
		String aluno = login(DadosDesenvolvimento.ALUNO_MATRICULA, DadosDesenvolvimento.ALUNO_SENHA);
		autenticado(json(put(ofertas()), corpo), aluno).andExpect(status().isForbidden());
		mvc.perform(get(ofertas())).andExpect(status().isUnauthorized());

		autenticado(get("/periodos-matricula/999999/fluxos/" + fluxo.getId() + "/ofertas"), coordenador)
			.andExpect(status().isNotFound());

		Curso outroCurso = cursoRepository.save(new Curso("Y" + System.nanoTime() % 1_000_000, "Outro curso"));
		Fluxo deOutroCurso = importacao.criarFluxo(outroCurso, "2023.1", "2023.1", 0, StatusFluxo.PUBLICADO,
				LeitorCsvFluxo.ler(CSV));
		String admin = login(DadosDesenvolvimento.ADMIN_EMAIL, DadosDesenvolvimento.ADMIN_SENHA);
		autenticado(get("/periodos-matricula/" + periodo.getId() + "/fluxos/" + deOutroCurso.getId() + "/ofertas"),
				admin)
			.andExpect(status().isUnprocessableContent());

		autenticado(json(put(ofertas()), corpo), admin).andExpect(status().isOk());
	}

	@Test
	@DisplayName("HU14: durante o período aberto, o aluno do curso vê horário, professor e carga flexível")
	void alunoNoPeriodoAberto() throws Exception {
		periodo.alterar("2026.2", LocalDate.now().minusDays(1), LocalDate.now().plusDays(1));
		periodo = periodoRepository.save(periodo);
		salvarDuasOfertas();

		autenticado(get(ofertas()), alunoDoCurso()).andExpect(status().isOk())
			.andExpect(jsonPath("$.periodo.aberto").value(true))
			.andExpect(jsonPath("$.ofertas[*].codigo", contains("AA101", "AC01")))
			.andExpect(jsonPath("$.ofertas[0].professor").value("Prof. Bruno"))
			.andExpect(jsonPath("$.ofertas[0].cargaFlexivel").value(false))
			.andExpect(jsonPath("$.ofertas[0].blocos[0].dia").value("SEG"))
			.andExpect(jsonPath("$.ofertas[1].cargaFlexivel").value(true));
	}

	@Test
	@DisplayName("HU14: fora do período aberto, o aluno não recebe horário nem professor")
	void alunoForaDoPeriodo() throws Exception {
		salvarDuasOfertas();
		String aluno = alunoDoCurso();

		autenticado(get(ofertas()), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$.periodo.aberto").value(false))
			.andExpect(jsonPath("$.ofertas[*].codigo", contains("AA101", "AC01")))
			.andExpect(jsonPath("$.ofertas[0].nome").value("Algoritmos"))
			.andExpect(jsonPath("$.ofertas[0].professor").isEmpty())
			.andExpect(jsonPath("$.ofertas[0].cargaFlexivel").isEmpty())
			.andExpect(jsonPath("$.ofertas[0].blocos").isEmpty());

		// A coordenação continua vendo tudo, aberto ou não
		autenticado(get(ofertas()), coordenador).andExpect(status().isOk())
			.andExpect(jsonPath("$.ofertas[0].professor").value("Prof. Bruno"));
	}

	@Test
	@DisplayName("HU14: rascunho não aparece para o aluno (404) e o aluno não muda ofertas (403)")
	void alunoSemRascunhoNemEscrita() throws Exception {
		String aluno = alunoDoCurso();
		Fluxo rascunho = importacao.criarFluxo(curso, "2027.1", "2027.1", 12, StatusFluxo.RASCUNHO,
				LeitorCsvFluxo.ler(CSV));
		autenticado(get("/periodos-matricula/" + periodo.getId() + "/fluxos/" + rascunho.getId() + "/ofertas"), aluno)
			.andExpect(status().isNotFound());
		autenticado(json(put(ofertas()), umaOferta(id("AA101"), "Prof. A")), aluno)
			.andExpect(status().isForbidden());
	}

	/** Aluno que segue o fluxo publicado deste curso. */
	private String alunoDoCurso() throws Exception {
		String sufixo = System.nanoTime() % 1_000_000 + "-" + SEQUENCIA.incrementAndGet();
		Aluno aluno = new Aluno("aluno-of" + sufixo + "@teste.dev", "Aluno " + sufixo, codificador.encode("senha123"),
				"OF" + sufixo);
		aluno.setFluxo(fluxo);
		usuarioRepository.save(aluno);
		return login(aluno.getEmail(), "senha123");
	}

	private void salvarDuasOfertas() throws Exception {
		String corpo = """
				{"ofertas": [
				  {"disciplinaId": %d, "professor": "Prof. Bruno", "cargaFlexivel": false,
				   "blocos": [{"dia": "SEG", "horaInicio": "08:00", "horaFim": "10:00"}]},
				  {"disciplinaId": %d, "professor": "Profa. Ana", "cargaFlexivel": true, "blocos": []}
				]}
				""".formatted(id("AA101"), id("AC01"));
		autenticado(json(put(ofertas()), corpo), coordenador).andExpect(status().isOk());
	}

	private String ofertas() {
		return "/periodos-matricula/" + periodo.getId() + "/fluxos/" + fluxo.getId() + "/ofertas";
	}

	private static String umaOferta(long disciplinaId, String professor) {
		return """
				{"ofertas": [{"disciplinaId": %d, "professor": "%s", "cargaFlexivel": false,
				  "blocos": [{"dia": "SEG", "horaInicio": "08:00", "horaFim": "10:00"}]}]}
				""".formatted(disciplinaId, professor);
	}

	private long id(String codigo) {
		return disciplinaRepository.findByFluxoIdAndCodigo(fluxo.getId(), codigo).orElseThrow().getId();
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
