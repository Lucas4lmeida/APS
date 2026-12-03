package br.aps.fluxograma.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** Horários indisponíveis do aluno (HU17). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresEmbutidoConfig.class)
@ActiveProfiles("dev")
class ApiHorarioIndisponivelIntegracaoTest {

	private static final AtomicInteger SEQUENCIA = new AtomicInteger();

	@Autowired
	private MockMvc mvc;

	private record Sessao(long id, String token) {
	}

	@Test
	@DisplayName("HU17: cadastrar, listar por dia, editar e remover; 409 para o mesmo dia e hora de início")
	void cicloCompleto() throws Exception {
		Sessao aluno = novoAluno();
		String base = "/alunos/" + aluno.id() + "/horarios-indisponiveis";

		com(get(base), aluno).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
		long qui = id(com(json(post(base), horario("QUI", "18:00", "22:00")), aluno)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.dia").value("QUI"))
			.andExpect(jsonPath("$.horaInicio").value("18:00"))
			.andExpect(jsonPath("$.horaFim").value("22:00")));
		com(json(post(base), horario("SEG", "14:00", "18:00")), aluno).andExpect(status().isCreated());
		com(json(post(base), horario("DOM", "08:00", "12:00")), aluno).andExpect(status().isCreated());

		// Mesmo dia e hora de início; fim antes do início; dia inválido
		com(json(post(base), horario("QUI", "18:00", "20:00")), aluno).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detalhes[0].campo").value("horaInicio"));
		com(json(post(base), horario("SEX", "10:00", "09:00")), aluno).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detalhes[0].campo").value("horaFim"));
		com(json(post(base), horario("XYZ", "10:00", "12:00")), aluno).andExpect(status().isBadRequest());

		// Ordem da semana, não alfabética
		com(get(base), aluno).andExpect(jsonPath("$[*].dia", contains("SEG", "QUI", "DOM")));

		com(json(put("/horarios-indisponiveis/" + qui), horario("TER", "18:00", "22:00")), aluno)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.dia").value("TER"));
		// Editar mantendo o próprio dia e início não conflita consigo mesmo
		com(json(put("/horarios-indisponiveis/" + qui), horario("TER", "18:00", "21:00")), aluno)
			.andExpect(status().isOk());
		com(json(put("/horarios-indisponiveis/" + qui), horario("SEG", "14:00", "16:00")), aluno)
			.andExpect(status().isConflict());

		com(delete("/horarios-indisponiveis/" + qui), aluno).andExpect(status().isNoContent());
		com(delete("/horarios-indisponiveis/" + qui), aluno).andExpect(status().isNotFound());
		com(get(base), aluno).andExpect(jsonPath("$", hasSize(2)));
	}

	@Test
	@DisplayName("HU17: cada aluno só vê e altera os próprios horários (403)")
	void somenteOProprioAluno() throws Exception {
		Sessao dono = novoAluno();
		Sessao outro = novoAluno();
		long id = id(com(json(post("/alunos/" + dono.id() + "/horarios-indisponiveis"), horario("SAB", "08:00", "12:00")),
				dono));

		com(get("/alunos/" + dono.id() + "/horarios-indisponiveis"), outro).andExpect(status().isForbidden());
		com(json(post("/alunos/" + dono.id() + "/horarios-indisponiveis"), horario("SEG", "08:00", "12:00")), outro)
			.andExpect(status().isForbidden());
		com(json(put("/horarios-indisponiveis/" + id), horario("SEG", "08:00", "12:00")), outro)
			.andExpect(status().isForbidden());
		com(delete("/horarios-indisponiveis/" + id), outro).andExpect(status().isForbidden());

		String admin = token(DadosDesenvolvimento.ADMIN_EMAIL, DadosDesenvolvimento.ADMIN_SENHA);
		mvc.perform(get("/alunos/" + dono.id() + "/horarios-indisponiveis").header("Authorization", "Bearer " + admin))
			.andExpect(status().isForbidden());
	}

	// --- apoio ---

	private Sessao novoAluno() throws Exception {
		int n = SEQUENCIA.incrementAndGet();
		String sufixo = n + "" + System.nanoTime() % 1_000_000;
		String corpo = mvc.perform(json(post("/auth/registro"),
				"{\"matricula\": \"H" + sufixo + "\", \"nome\": \"Aluno Horário " + n + "\", \"email\": \"horario"
						+ sufixo + "@teste.dev\", \"senha\": \"senha-segura\"}"))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return new Sessao(((Number) JsonPath.read(corpo, "$.usuario.id")).longValue(), JsonPath.read(corpo, "$.token"));
	}

	private String token(String login, String senha) throws Exception {
		String corpo = mvc.perform(json(post("/auth/login"), "{\"login\": \"" + login + "\", \"senha\": \"" + senha + "\"}"))
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(corpo, "$.token");
	}

	private static String horario(String dia, String inicio, String fim) {
		return "{\"dia\": \"" + dia + "\", \"horaInicio\": \"" + inicio + "\", \"horaFim\": \"" + fim + "\"}";
	}

	private ResultActions com(MockHttpServletRequestBuilder requisicao, Sessao sessao) throws Exception {
		return mvc.perform(requisicao.header("Authorization", "Bearer " + sessao.token()));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder requisicao, String corpo) {
		return requisicao.contentType(MediaType.APPLICATION_JSON).content(corpo);
	}

	private static long id(ResultActions resposta) throws Exception {
		return ((Number) JsonPath.read(resposta.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}
}
