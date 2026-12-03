package br.aps.fluxograma.controller;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import br.aps.fluxograma.erro.ApiException;
import br.aps.fluxograma.model.Papel;
import br.aps.fluxograma.security.AutorizacaoCurso;
import br.aps.fluxograma.security.UsuarioAutenticado;

/** Cursos e coordenadores (HU01) e posse do curso pelo coordenador. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresEmbutidoConfig.class)
@ActiveProfiles("dev")
class ApiCursoIntegracaoTest {

	private static final AtomicInteger SEQUENCIA = new AtomicInteger();

	@Autowired
	private MockMvc mvc;

	@Autowired
	private AutorizacaoCurso autorizacao;

	@Test
	@DisplayName("HU01: cadastrar, editar e remover curso; 409 para código repetido ou curso com coordenador")
	void cursos() throws Exception {
		String admin = admin();
		String codigo = codigo();
		long curso = id(com(json(post("/cursos"), curso(" " + codigo + " ", "Engenharia de Teste")), admin)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.codigo").value(codigo))
			.andExpect(jsonPath("$.nome").value("Engenharia de Teste")));

		com(json(post("/cursos"), curso(codigo, "Outro")), admin).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detalhes[0].campo").value("codigo"));
		com(json(post("/cursos"), curso("", "Sem código")), admin).andExpect(status().isBadRequest());

		long outro = id(com(json(post("/cursos"), curso(codigo(), "Outro curso")), admin));
		com(json(put("/cursos/" + curso), curso(codigo, "Engenharia de Testes")), admin).andExpect(status().isOk())
			.andExpect(jsonPath("$.nome").value("Engenharia de Testes"));
		com(json(put("/cursos/" + outro), curso(codigo, "Outro curso")), admin).andExpect(status().isConflict());

		// Lista para qualquer papel (HU06)
		com(get("/cursos"), aluno()).andExpect(status().isOk());

		com(json(post("/cursos/" + curso + "/coordenadores"), coordenador("Coord", email(), "senha-inicial")), admin)
			.andExpect(status().isCreated());
		com(delete("/cursos/" + curso), admin).andExpect(status().isConflict());

		com(delete("/cursos/" + outro), admin).andExpect(status().isNoContent());
		com(delete("/cursos/" + outro), admin).andExpect(status().isNotFound());
		com(json(put("/cursos/999999"), curso(codigo(), "Nada")), admin).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("HU01: coordenador criado já vinculado ao curso e entra com o próprio e-mail")
	void coordenadores() throws Exception {
		String admin = admin();
		long curso = id(com(json(post("/cursos"), curso(codigo(), "Curso com coordenação")), admin));
		String base = "/cursos/" + curso + "/coordenadores";
		String email = email();

		com(json(post(base), coordenador("  Ana Coord ", email.toUpperCase(), "senha-inicial")), admin)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.nome").value("Ana Coord"))
			.andExpect(jsonPath("$.email").value(email))
			.andExpect(jsonPath("$.cursoId").value(curso));
		// Um curso pode ter mais de um coordenador
		com(json(post(base), coordenador("Bruno Coord", email(), "senha-inicial")), admin)
			.andExpect(status().isCreated());

		com(json(post(base), coordenador("Repetido", email, "senha-inicial")), admin).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detalhes[0].campo").value("email"));
		com(json(post(base), coordenador("Senha curta", email(), "curta")), admin)
			.andExpect(status().isBadRequest());
		com(json(post("/cursos/999999/coordenadores"), coordenador("X", email(), "senha-inicial")), admin)
			.andExpect(status().isNotFound());

		com(get(base), admin).andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(2)))
			.andExpect(jsonPath("$[0].nome").value("Ana Coord"));

		mvc.perform(json(post("/auth/login"), login(email, "senha-inicial")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.usuario.papel").value("COORDENADOR"))
			.andExpect(jsonPath("$.usuario.cursoId").value(curso));
	}

	@Test
	@DisplayName("HU01: só o admin cadastra cursos e coordenadores")
	void somenteAdmin() throws Exception {
		String coordenador = token(DadosDesenvolvimento.COORDENADOR_EMAIL, DadosDesenvolvimento.COORDENADOR_SENHA);
		long curso = id(com(json(post("/cursos"), curso(codigo(), "Curso")), admin()));
		for (String token : new String[] { coordenador, aluno() }) {
			com(json(post("/cursos"), curso(codigo(), "Curso")), token).andExpect(status().isForbidden());
			com(json(put("/cursos/" + curso), curso(codigo(), "Curso")), token).andExpect(status().isForbidden());
			com(delete("/cursos/" + curso), token).andExpect(status().isForbidden());
			com(get("/cursos/" + curso + "/coordenadores"), token).andExpect(status().isForbidden());
			com(json(post("/cursos/" + curso + "/coordenadores"), coordenador("X", email(), "senha-inicial")), token)
				.andExpect(status().isForbidden());
		}
	}

	@Test
	@DisplayName("HU01: coordenador só altera o próprio curso; admin altera qualquer um")
	void posseDoCurso() throws Exception {
		String admin = admin();
		long proprio = id(com(json(post("/cursos"), curso(codigo(), "Próprio")), admin));
		long outro = id(com(json(post("/cursos"), curso(codigo(), "Outro")), admin));
		long coordenadorId = id(com(json(post("/cursos/" + proprio + "/coordenadores"),
				coordenador("Dono", email(), "senha-inicial")), admin));

		UsuarioAutenticado coordenador = new UsuarioAutenticado(coordenadorId, Papel.COORDENADOR);
		assertThatCode(() -> autorizacao.exigirGestao(proprio, coordenador)).doesNotThrowAnyException();
		assertThatThrownBy(() -> autorizacao.exigirGestao(outro, coordenador)).isInstanceOf(ApiException.class)
			.hasMessageContaining("Acesso negado");
		assertThatCode(() -> autorizacao.exigirGestao(outro, new UsuarioAutenticado(1L, Papel.ADMIN_INSTITUCIONAL)))
			.doesNotThrowAnyException();
		assertThatThrownBy(() -> autorizacao.exigirGestao(proprio, new UsuarioAutenticado(1L, Papel.ALUNO)))
			.isInstanceOf(ApiException.class);
	}

	// --- apoio ---

	private static String codigo() {
		return "T" + SEQUENCIA.incrementAndGet() + "-" + System.nanoTime() % 1_000_000;
	}

	private static String email() {
		return "coord" + SEQUENCIA.incrementAndGet() + "-" + System.nanoTime() % 1_000_000 + "@teste.dev";
	}

	private static String curso(String codigo, String nome) {
		return "{\"codigo\": \"" + codigo + "\", \"nome\": \"" + nome + "\"}";
	}

	private static String coordenador(String nome, String email, String senha) {
		return "{\"nome\": \"" + nome + "\", \"email\": \"" + email + "\", \"senha\": \"" + senha + "\"}";
	}

	private static String login(String login, String senha) {
		return "{\"login\": \"" + login + "\", \"senha\": \"" + senha + "\"}";
	}

	private String admin() throws Exception {
		return token(DadosDesenvolvimento.ADMIN_EMAIL, DadosDesenvolvimento.ADMIN_SENHA);
	}

	private String aluno() throws Exception {
		return token("aluno.demo@aps.dev", "aluno123");
	}

	private String token(String login, String senha) throws Exception {
		String corpo = mvc.perform(json(post("/auth/login"), login(login, senha)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(corpo, "$.token");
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
