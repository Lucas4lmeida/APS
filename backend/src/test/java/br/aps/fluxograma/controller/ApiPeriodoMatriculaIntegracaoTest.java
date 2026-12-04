package br.aps.fluxograma.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;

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
import br.aps.fluxograma.model.regras.SemestreLetivo;
import br.aps.fluxograma.repository.CursoRepository;
import br.aps.fluxograma.service.FluxoService;

/**
 * Períodos de matrícula (HU02). Cada teste usa um curso próprio: um período no curso do seed
 * mudaria o semestre letivo atual dos outros testes de integração.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresEmbutidoConfig.class)
@ActiveProfiles("dev")
class ApiPeriodoMatriculaIntegracaoTest {

	private static final AtomicInteger SEQUENCIA = new AtomicInteger();

	@Autowired
	private MockMvc mvc;

	@Autowired
	private CursoRepository cursoRepository;

	@Autowired
	private FluxoService fluxoService;

	@Test
	@DisplayName("HU02: definir, listar, corrigir e remover; 409 para semestre repetido ou datas sobrepostas")
	void cicloCompleto() throws Exception {
		String admin = token(DadosDesenvolvimento.ADMIN_EMAIL, DadosDesenvolvimento.ADMIN_SENHA);
		long curso = novoCurso();
		String base = "/cursos/" + curso + "/periodos-matricula";

		long p1 = id(com(json(post(base), periodo("2026.1", "2026-01-10", "2026-01-20")), admin)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.semestreLetivo").value("2026.1"))
			.andExpect(jsonPath("$.dataInicio").value("2026-01-10"))
			.andExpect(jsonPath("$.aberto").value(false)));
		long p2 = id(com(json(post(base), periodo("2026.2", "2026-07-01", "2026-07-15")), admin)
			.andExpect(status().isCreated()));

		// Mesmo semestre letivo no mesmo curso
		com(json(post(base), periodo("2026.1", "2027-01-10", "2027-01-20")), admin).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detalhes[0].campo").value("semestreLetivo"));
		// Datas sobrepostas, inclusive encostando no último dia de outro período
		com(json(post(base), periodo("2027.1", "2026-07-15", "2026-07-30")), admin).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detalhes[0].campo").value("dataInicio"));
		// Fim antes do início e formato errado
		com(json(post(base), periodo("2027.1", "2027-01-20", "2027-01-10")), admin)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detalhes[0].campo").value("dataFim"));
		com(json(post(base), periodo("2027.3", "2027-01-10", "2027-01-20")), admin)
			.andExpect(status().isBadRequest());

		// Outro curso pode usar o mesmo semestre e as mesmas datas
		com(json(post("/cursos/" + novoCurso() + "/periodos-matricula"), periodo("2026.1", "2026-01-10", "2026-01-20")),
				admin)
			.andExpect(status().isCreated());

		// Corrigir: pode mexer nas próprias datas, mas não invadir o outro período
		com(json(put("/periodos-matricula/" + p1), periodo("2026.1", "2026-01-05", "2026-01-25")), admin)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.dataFim").value("2026-01-25"));
		com(json(put("/periodos-matricula/" + p1), periodo("2026.1", "2026-06-25", "2026-07-02")), admin)
			.andExpect(status().isConflict());
		com(json(put("/periodos-matricula/" + p1), periodo("2026.2", "2026-01-05", "2026-01-25")), admin)
			.andExpect(status().isConflict());

		com(get(base), admin).andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(2)))
			.andExpect(jsonPath("$[0].semestreLetivo").value("2026.2"));

		com(delete("/periodos-matricula/" + p2), admin).andExpect(status().isNoContent());
		com(delete("/periodos-matricula/" + p2), admin).andExpect(status().isNotFound());
		com(get(base), admin).andExpect(jsonPath("$", hasSize(1)));
		com(get("/cursos/999999/periodos-matricula"), admin).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("HU02/HU14: só o admin altera; todos listam e veem o período aberto")
	void permissoesEPeriodoAberto() throws Exception {
		String admin = token(DadosDesenvolvimento.ADMIN_EMAIL, DadosDesenvolvimento.ADMIN_SENHA);
		String aluno = token("aluno.demo@aps.dev", "aluno123");
		String coordenador = token("coordenacao.cc@aps.dev", "coord123");
		long curso = novoCurso();
		String base = "/cursos/" + curso + "/periodos-matricula";
		LocalDate hoje = LocalDate.now();

		com(json(post(base), periodo("2001.1", "2001-01-10", "2001-01-20")), aluno).andExpect(status().isForbidden());
		com(json(post(base), periodo("2001.1", "2001-01-10", "2001-01-20")), coordenador)
			.andExpect(status().isForbidden());

		com(json(post(base), periodo("2001.1", "2001-01-10", "2001-01-20")), admin).andExpect(status().isCreated());
		com(get(base + "?aberto=true"), aluno).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
		long aberto = id(com(json(post(base), periodo("2002.1", hoje.minusDays(1).toString(),
				hoje.plusDays(1).toString())), admin)
			.andExpect(jsonPath("$.aberto").value(true)));

		com(get(base + "?aberto=true"), aluno).andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].semestreLetivo").value("2002.1"));
		com(json(put("/periodos-matricula/" + aberto), periodo("2002.1", "2002-01-10", "2002-01-20")), aluno)
			.andExpect(status().isForbidden());
		com(delete("/periodos-matricula/" + aberto), aluno).andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("A12: semestre letivo atual é o do período aberto ou o do último já iniciado")
	void semestreLetivoAtual() throws Exception {
		String admin = token(DadosDesenvolvimento.ADMIN_EMAIL, DadosDesenvolvimento.ADMIN_SENHA);
		long curso = novoCurso();
		String base = "/cursos/" + curso + "/periodos-matricula";
		LocalDate hoje = LocalDate.now();

		// Sem período: pela data de hoje
		assertThat(fluxoService.semestreLetivoAtual(curso)).isEqualTo(SemestreLetivo.daData(hoje));

		// Período futuro não conta; o último já iniciado, mesmo fechado, sim
		com(json(post(base), periodo("2090.1", "2090-01-10", "2090-01-20")), admin).andExpect(status().isCreated());
		com(json(post(base), periodo("2001.1", "2001-01-10", "2001-01-20")), admin).andExpect(status().isCreated());
		assertThat(fluxoService.semestreLetivoAtual(curso)).hasToString("2001.1");

		com(json(post(base), periodo("2002.2", hoje.minusDays(1).toString(), hoje.plusDays(1).toString())), admin)
			.andExpect(status().isCreated());
		assertThat(fluxoService.semestreLetivoAtual(curso)).hasToString("2002.2");
	}

	@Test
	@DisplayName("Planejamento novo começa no semestre da próxima matrícula do curso")
	void primeiroSemestreDoPlanejamento() throws Exception {
		String admin = token(DadosDesenvolvimento.ADMIN_EMAIL, DadosDesenvolvimento.ADMIN_SENHA);
		long curso = novoCurso();
		String base = "/cursos/" + curso + "/periodos-matricula";
		LocalDate hoje = LocalDate.now();

		// Sem período: o próximo semestre a começar pela data
		assertThat(fluxoService.primeiroSemestreDoPlanejamento(curso)).isEqualTo(SemestreLetivo.proximoAComecar(hoje));

		// Todos encerrados: o seguinte ao do último
		com(json(post(base), periodo("2001.1", "2001-01-10", "2001-01-20")), admin).andExpect(status().isCreated());
		assertThat(fluxoService.primeiroSemestreDoPlanejamento(curso)).hasToString("2001.2");

		// Um período ainda por abrir já define o semestre (o semestre letivo atual continua 2001.1)
		com(json(post(base), periodo("2090.1", "2090-01-10", "2090-01-20")), admin).andExpect(status().isCreated());
		assertThat(fluxoService.primeiroSemestreDoPlanejamento(curso)).hasToString("2090.1");
		assertThat(fluxoService.semestreLetivoAtual(curso)).hasToString("2001.1");

		// O aberto hoje vem antes do futuro
		com(json(post(base), periodo("2002.2", hoje.minusDays(1).toString(), hoje.plusDays(1).toString())), admin)
			.andExpect(status().isCreated());
		assertThat(fluxoService.primeiroSemestreDoPlanejamento(curso)).hasToString("2002.2");
	}

	// --- apoio ---

	private long novoCurso() {
		int n = SEQUENCIA.incrementAndGet();
		return cursoRepository.save(new Curso("TP" + n + "-" + System.nanoTime() % 100000, "Curso de teste " + n))
			.getId();
	}

	private String token(String login, String senha) throws Exception {
		String corpo = mvc.perform(json(post("/auth/login"),
				"{\"login\": \"" + login + "\", \"senha\": \"" + senha + "\"}"))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(corpo, "$.token");
	}

	private static String periodo(String semestre, String inicio, String fim) {
		return "{\"semestreLetivo\": \"" + semestre + "\", \"dataInicio\": \"" + inicio + "\", \"dataFim\": \"" + fim
				+ "\"}";
	}

	private ResultActions com(MockHttpServletRequestBuilder requisicao, String token) throws Exception {
		return mvc.perform(requisicao.header("Authorization", "Bearer " + token));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder requisicao, String corpo) {
		return requisicao.contentType(MediaType.APPLICATION_JSON).content(corpo);
	}

	private static long id(ResultActions resposta) throws Exception {
		return ((Number) JsonPath.read(resposta.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}
}
