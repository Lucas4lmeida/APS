package br.aps.fluxograma.controller;

import static org.hamcrest.Matchers.contains;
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
 * Conflitos de horário na seleção do período (HU16, HU17). Cada teste usa um curso próprio com
 * período aberto hoje (2026.2), então o 1º semestre simulado do planejamento é o do período.
 * Ofertas: BB101 e BB102 se cruzam às terças e quintas das 15:00 às 16:00; BB103 é na segunda
 * de manhã; BB10X tem carga flexível.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresEmbutidoConfig.class)
@ActiveProfiles("dev")
class ApiConflitoIntegracaoTest {

	private static final AtomicInteger SEQUENCIA = new AtomicInteger();

	private static final String CSV = """
			codigo;nome;semestre;creditos;carga_horaria;pre_requisitos;optativa
			BB101;Algoritmos;1;4;64;;Não
			BB102;Cálculo I;1;4;64;;Não
			BB103;Geometria Analítica;1;4;64;;Não
			BB10X;Extensão I;1;2;34;;Não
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

	private String aluno;

	private Long alunoId;

	private Long planejamentoId;

	@BeforeEach
	void cursoComOfertasEPlanejamento() throws Exception {
		String sufixo = sufixo();
		curso = cursoRepository.save(new Curso("Q" + sufixo, "Curso de teste " + sufixo));
		String email = "coord-cf" + sufixo + "@teste.dev";
		usuarioRepository.save(new Coordenador(email, "Coordenação " + sufixo, codificador.encode("senha123"), curso));
		String coordenador = login(email);
		fluxo = importacao.criarFluxo(curso, "2023.1", "2023.1", 12, StatusFluxo.PUBLICADO, LeitorCsvFluxo.ler(CSV));
		periodo = periodoRepository.save(new PeriodoMatricula(curso, "2026.2", LocalDate.now().minusDays(1),
				LocalDate.now().plusDays(1)));

		String ofertas = """
				{"ofertas": [
				  {"disciplinaId": %d, "professor": "Profa. Marina", "cargaFlexivel": false,
				   "blocos": [{"dia": "TER", "horaInicio": "14:00", "horaFim": "16:00"},
				              {"dia": "QUI", "horaInicio": "14:00", "horaFim": "16:00"}]},
				  {"disciplinaId": %d, "professor": "Prof. Lucas", "cargaFlexivel": false,
				   "blocos": [{"dia": "TER", "horaInicio": "15:00", "horaFim": "17:00"},
				              {"dia": "QUI", "horaInicio": "15:00", "horaFim": "17:00"}]},
				  {"disciplinaId": %d, "professor": "Prof. Caio", "cargaFlexivel": false,
				   "blocos": [{"dia": "SEG", "horaInicio": "08:00", "horaFim": "10:00"}]},
				  {"disciplinaId": %d, "professor": "Coordenação de extensão", "cargaFlexivel": true, "blocos": []}
				]}
				""".formatted(id("BB101"), id("BB102"), id("BB103"), id("BB10X"));
		autenticado(json(put(ofertasUrl()), ofertas), coordenador).andExpect(status().isOk());

		Aluno novo = new Aluno("aluno-cf" + sufixo + "@teste.dev", "Aluno " + sufixo, codificador.encode("senha123"),
				"CF" + sufixo);
		novo.setFluxo(fluxo);
		alunoId = usuarioRepository.save(novo).getId();
		aluno = login(novo.getEmail());

		String criado = autenticado(json(post("/alunos/" + alunoId + "/planejamentos"),
				"{\"nome\": \"Plano\", \"semestres\": [" + semestre("BB101", "BB102", "BB103", "BB10X") + "]}"), aluno)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.semestres[0].semestreLetivo").value("2026.2"))
			.andReturn()
			.getResponse()
			.getContentAsString();
		planejamentoId = ((Number) JsonPath.read(criado, "$.planejamento.id")).longValue();
	}

	@Test
	@DisplayName("HU16: conflito entre disciplinas por dia, com o trecho sobreposto; carga flexível não conflita")
	void entreDisciplinas() throws Exception {
		autenticado(get(conflitos()), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$.semestreLetivo").value("2026.2"))
			.andExpect(jsonPath("$.periodoAberto").value(true))
			.andExpect(jsonPath("$.semestreSimulado").value(1))
			.andExpect(jsonPath("$.conflitos", hasSize(2)))
			.andExpect(jsonPath("$.conflitos[*].dia", contains("TER", "QUI")))
			.andExpect(jsonPath("$.conflitos[0].tipo").value("ENTRE_DISCIPLINAS"))
			.andExpect(jsonPath("$.conflitos[0].disciplinas[*].codigo", contains("BB101", "BB102")))
			.andExpect(jsonPath("$.conflitos[0].horaInicio").value("15:00"))
			.andExpect(jsonPath("$.conflitos[0].horaFim").value("16:00"))
			.andExpect(jsonPath("$.conflitos[0].mensagem")
				.value("BB101 e BB102 têm aula no mesmo horário: TER 15:00–16:00"));
	}

	@Test
	@DisplayName("HU17: disciplina em horário indisponível aparece como conflito, do mesmo jeito")
	void comHorarioIndisponivel() throws Exception {
		String criado = autenticado(json(post("/alunos/" + alunoId + "/horarios-indisponiveis"),
				"{\"dia\": \"SEG\", \"horaInicio\": \"09:00\", \"horaFim\": \"12:00\"}"), aluno)
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		long horarioId = ((Number) JsonPath.read(criado, "$.id")).longValue();
		// Termina quando a aula começa: não conflita.
		autenticado(json(post("/alunos/" + alunoId + "/horarios-indisponiveis"),
				"{\"dia\": \"TER\", \"horaInicio\": \"12:00\", \"horaFim\": \"14:00\"}"), aluno)
			.andExpect(status().isCreated());

		autenticado(get(conflitos()), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$.conflitos", hasSize(3)))
			.andExpect(jsonPath("$.conflitos[0].tipo").value("HORARIO_INDISPONIVEL"))
			.andExpect(jsonPath("$.conflitos[0].dia").value("SEG"))
			.andExpect(jsonPath("$.conflitos[0].disciplinas[*].codigo", contains("BB103")))
			.andExpect(jsonPath("$.conflitos[0].horarioIndisponivelId").value(horarioId))
			.andExpect(jsonPath("$.conflitos[0].horaInicio").value("09:00"))
			.andExpect(jsonPath("$.conflitos[0].horaFim").value("10:00"));
	}

	@Test
	@DisplayName("HU16: salva como rascunho com conflito, mas só confirma sem conflito")
	void confirmarSoSemConflito() throws Exception {
		String comConflito = "{\"semestres\": [" + semestre("BB101", "BB102") + "], \"confirmarSelecao\": true, "
				+ "\"periodoId\": " + periodo.getId() + "}";
		autenticado(json(put(planejamento()), comConflito), aluno).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detalhes", hasSize(2)))
			.andExpect(jsonPath("$.detalhes[0].campo").value("semestres[0].disciplinas"));
		// A recusa não grava nada.
		autenticado(get(planejamento()), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$.semestres[0].disciplinas", hasSize(4)));

		// Rascunho: o mesmo PUT sem confirmar é aceito.
		autenticado(json(put(planejamento()), "{\"semestres\": [" + semestre("BB101", "BB102") + "]}"), aluno)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.semestres[0].disciplinas", hasSize(2)));

		String semConflito = "{\"semestres\": [" + semestre("BB101", "BB103", "BB10X")
				+ "], \"confirmarSelecao\": true, \"periodoId\": " + periodo.getId() + "}";
		autenticado(json(put(planejamento()), semConflito), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$.semestres[0].disciplinas", hasSize(3)));

		autenticado(json(put(planejamento()), "{\"confirmarSelecao\": true}"), aluno)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detalhes[0].campo").value("periodoId"));
	}

	@Test
	@DisplayName("HU14: fora do período não mostra conflitos (os horários ficam ocultos) e não confirma")
	void foraDoPeriodo() throws Exception {
		periodo.alterar("2026.2", LocalDate.now().plusDays(10), LocalDate.now().plusDays(20));
		periodoRepository.save(periodo);

		autenticado(get(conflitos()), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$.periodoAberto").value(false))
			.andExpect(jsonPath("$.conflitos", hasSize(0)));
		autenticado(json(put(planejamento()), "{\"confirmarSelecao\": true, \"periodoId\": " + periodo.getId() + "}"),
				aluno)
			.andExpect(status().isConflict());
	}

	@Test
	@DisplayName("Conflitos: período de outro curso dá 422, inexistente 404, e só o dono do planejamento acessa")
	void acesso() throws Exception {
		Curso outro = cursoRepository.save(new Curso("R" + sufixo(), "Outro curso"));
		PeriodoMatricula deOutroCurso = periodoRepository
			.save(new PeriodoMatricula(outro, "2026.2", LocalDate.now().minusDays(1), LocalDate.now().plusDays(1)));
		autenticado(get("/planejamentos/" + planejamentoId + "/conflitos?periodoId=" + deOutroCurso.getId()), aluno)
			.andExpect(status().isUnprocessableContent());
		autenticado(get("/planejamentos/" + planejamentoId + "/conflitos?periodoId=999999"), aluno)
			.andExpect(status().isNotFound());

		Aluno intruso = new Aluno("intruso" + sufixo() + "@teste.dev", "Intruso", codificador.encode("senha123"),
				"IN" + sufixo());
		usuarioRepository.save(intruso);
		autenticado(get(conflitos()), login(intruso.getEmail())).andExpect(status().isForbidden());
	}

	private String conflitos() {
		return "/planejamentos/" + planejamentoId + "/conflitos?periodoId=" + periodo.getId();
	}

	private String planejamento() {
		return "/planejamentos/" + planejamentoId;
	}

	private String ofertasUrl() {
		return "/periodos-matricula/" + periodo.getId() + "/fluxos/" + fluxo.getId() + "/ofertas";
	}

	private String semestre(String... codigos) {
		StringBuilder ids = new StringBuilder();
		for (String codigo : codigos) {
			ids.append(ids.isEmpty() ? "" : ", ").append(id(codigo));
		}
		return "{\"disciplinas\": [" + ids + "]}";
	}

	private long id(String codigo) {
		return disciplinaRepository.findByFluxoIdAndCodigo(fluxo.getId(), codigo).orElseThrow().getId();
	}

	private static String sufixo() {
		return System.nanoTime() % 1_000_000 + "-" + SEQUENCIA.incrementAndGet();
	}

	private String login(String login) throws Exception {
		String corpo = mvc
			.perform(json(post("/auth/login"), "{\"login\": \"%s\", \"senha\": \"senha123\"}".formatted(login)))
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
