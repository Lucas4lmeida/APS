package br.aps.fluxograma.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import br.aps.fluxograma.PostgresEmbutidoConfig;
import br.aps.fluxograma.repository.CursoRepository;
import br.aps.fluxograma.repository.FluxoRepository;
import br.aps.fluxograma.repository.PeriodoMatriculaRepository;

/** Perfil demo (com o dev): cada tela da apresentação tem o que mostrar, e carregar de novo não duplica nada. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresEmbutidoConfig.class)
@ActiveProfiles({ "dev", "demo" })
class DadosDemonstracaoIntegracaoTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private DadosDemonstracao demonstracao;

	@Autowired
	private CursoRepository cursoRepository;

	@Autowired
	private FluxoRepository fluxoRepository;

	@Autowired
	private PeriodoMatriculaRepository periodoRepository;

	@Test
	@DisplayName("Período aberto, matriz nova publicada com equivalências, ofertas com conflito e planejamento do aluno")
	void dadosDaApresentacao() throws Exception {
		long curso = cursoRepository.findByCodigo(DadosDesenvolvimento.CURSO_CODIGO).orElseThrow().getId();
		String aluno = login(DadosDesenvolvimento.ALUNO_MATRICULA, DadosDesenvolvimento.ALUNO_SENHA);
		long alunoId = ((Number) JsonPath.read(sessao, "$.usuario.id")).longValue();

		// Admin: um período aberto
		String periodos = corpo(get("/cursos/" + curso + "/periodos-matricula"), aluno);
		assertThat(JsonPath.<List<Boolean>>read(periodos, "$[*].aberto")).containsExactly(true);
		long periodoId = ((Number) JsonPath.read(periodos, "$[0].id")).longValue();

		// Coordenação: a matriz nova é a Atual; a 2023.1, do aluno, fica Em acompanhamento
		String fluxos = corpo(get("/cursos/" + curso + "/fluxos"), aluno);
		assertThat(JsonPath.<List<String>>read(fluxos, "$[*].rotulo")).containsExactlyInAnyOrder("ATUAL", "EM_ACOMPANHAMENTO");
		long nova = ((Number) JsonPath.<List<Number>>read(fluxos, "$[?(@.rotulo == 'ATUAL')].id").get(0)).longValue();
		long doAluno = ((Number) JsonPath.<List<Number>>read(fluxos, "$[?(@.rotulo == 'EM_ACOMPANHAMENTO')].id").get(0))
			.longValue();

		// Troca de fluxo: aproveita pelas equivalências, menos CC131 e CC134; CC299 fica pendente
		String troca = corpo(get("/alunos/" + alunoId + "/fluxos/" + nova + "/simulacao"), aluno);
		assertThat(JsonPath.<List<String>>read(troca, "$.semEquivalencia[*].disciplina.codigo"))
			.containsExactlyInAnyOrderElementsOf(DadosDemonstracao.SEM_EQUIVALENCIA);
		assertThat(JsonPath.<List<Object>>read(troca, "$.aproveitadas")).hasSizeGreaterThan(20);
		assertThat(JsonPath.<List<String>>read(troca, "$.pendentes[*].codigo")).contains(DadosDemonstracao.DISCIPLINA_NOVA);

		// Matrícula: ofertas com professor (período aberto) e o planejamento principal com os dois tipos de conflito
		String ofertas = corpo(get("/periodos-matricula/" + periodoId + "/fluxos/" + doAluno + "/ofertas"), aluno);
		assertThat(JsonPath.<List<String>>read(ofertas, "$.ofertas[*].professor")).doesNotContainNull().hasSizeGreaterThan(5);
		assertThat(JsonPath.<List<Boolean>>read(ofertas, "$.ofertas[*].cargaFlexivel")).contains(true);
		String planos = corpo(get("/alunos/" + alunoId + "/planejamentos"), aluno);
		assertThat(JsonPath.<List<String>>read(planos, "$[?(@.principal == true)].nome"))
			.containsExactly(DadosDemonstracao.PLANEJAMENTO);
		long plano = ((Number) JsonPath.read(planos, "$[0].id")).longValue();
		String conflitos = corpo(get("/planejamentos/" + plano + "/conflitos?periodoId=" + periodoId), aluno);
		assertThat(JsonPath.<List<String>>read(conflitos, "$.conflitos[*].tipo")).contains("ENTRE_DISCIPLINAS",
				"HORARIO_INDISPONIVEL");

		// Carregar de novo não duplica nada
		long quantosFluxos = fluxoRepository.count();
		demonstracao.run(null);
		assertThat(periodoRepository.findByCursoIdOrderByDataInicioDesc(curso)).hasSize(1);
		assertThat(fluxoRepository.count()).isEqualTo(quantosFluxos);
	}

	private String sessao;

	private String login(String login, String senha) throws Exception {
		sessao = mvc
			.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"login\": \"%s\", \"senha\": \"%s\"}".formatted(login, senha)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(sessao, "$.token");
	}

	private String corpo(MockHttpServletRequestBuilder requisicao, String token) throws Exception {
		return mvc.perform(requisicao.header("Authorization", "Bearer " + token))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
	}
}
