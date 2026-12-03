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
import br.aps.fluxograma.model.Coordenador;
import br.aps.fluxograma.model.Curso;
import br.aps.fluxograma.model.Fluxo;
import br.aps.fluxograma.model.StatusFluxo;
import br.aps.fluxograma.repository.CursoRepository;
import br.aps.fluxograma.repository.DisciplinaRepository;
import br.aps.fluxograma.repository.UsuarioRepository;
import br.aps.fluxograma.service.ImportacaoFluxoService;
import br.aps.fluxograma.service.LeitorCsvFluxo;

/**
 * Equivalências entre fluxos (HU04). Cada teste usa um curso próprio, com dois fluxos e o seu
 * coordenador, para não mexer no curso CC usado pelos outros testes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresEmbutidoConfig.class)
@ActiveProfiles("dev")
class ApiEquivalenciaIntegracaoTest {

	private static final AtomicInteger SEQUENCIA = new AtomicInteger();

	/** Matriz antiga; AA103 tem um pré-requisito externo (vira disciplina EXTERNA MT01). */
	private static final String CSV_ANTIGO = """
			codigo;nome;semestre;creditos;carga_horaria;pre_requisitos;optativa
			AA101;Cálculo I;1;4;64;;Não
			AA102;Geometria Analítica;1;4;64;;Não
			AA103;Física I;2;4;64;AA101,EXT:MT01;Não
			AA104;Algoritmos;1;4;64;;Não
			AA105;Estruturas de Dados;2;4;64;AA104;Não
			AA106;Banco de Dados;3;4;64;AA105;Não
			AA107;Redes;3;4;64;;Não
			OP01;Tópicos Especiais;99;4;64;;Sim
			""";

	/** Matriz nova: o mesmo código (AA102) pode se repetir em matrizes diferentes. */
	private static final String CSV_NOVO = """
			codigo;nome;semestre;creditos;carga_horaria;pre_requisitos;optativa
			BB101;Cálculo Diferencial e Integral I;1;4;64;;Não
			AA102;Geometria Analítica;1;4;64;;Não
			BB103;Física para Computação;2;4;64;BB101;Não
			BB104;Programação e Algoritmos;1;4;64;;Não
			BB105;Estruturas de Dados;2;4;64;BB104;Não
			BB106;Banco de Dados;3;4;64;BB105;Não
			BB107;Redes de Computadores;3;4;64;;Não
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
	private PasswordEncoder codificador;

	@Autowired
	private ImportacaoFluxoService importacao;

	private Curso curso;

	private Fluxo antigo;

	private Fluxo novo;

	private String coordenador;

	@BeforeEach
	void cursoComDoisFluxos() throws Exception {
		int n = SEQUENCIA.incrementAndGet();
		String sufixo = System.nanoTime() % 1_000_000 + "-" + n;
		curso = cursoRepository.save(new Curso("E" + sufixo, "Curso de teste " + sufixo));
		String email = "coord-eq" + sufixo + "@teste.dev";
		usuarioRepository.save(new Coordenador(email, "Coordenação " + sufixo, codificador.encode("senha123"), curso));
		coordenador = login(email, "senha123");
		antigo = importacao.criarFluxo(curso, "2015.1", "2015.1", 4, StatusFluxo.PUBLICADO,
				LeitorCsvFluxo.ler(CSV_ANTIGO));
		novo = importacao.criarFluxo(curso, "2023.1", "2023.1", 4, StatusFluxo.PUBLICADO, LeitorCsvFluxo.ler(CSV_NOVO));
	}

	@Test
	@DisplayName("HU04: cadastra o par e ele aparece dos dois lados, inclusive com o mesmo código nas duas matrizes")
	void cadastrarEListar() throws Exception {
		cadastrar(antigo, "AA101", novo, "BB101").andExpect(status().isCreated())
			.andExpect(jsonPath("$.disciplina.codigo").value("AA101"))
			.andExpect(jsonPath("$.disciplina.fluxoNome").value("2015.1"))
			.andExpect(jsonPath("$.equivalente.codigo").value("BB101"))
			.andExpect(jsonPath("$.equivalente.nome").value("Cálculo Diferencial e Integral I"))
			.andExpect(jsonPath("$.equivalente.semestre").value(1))
			.andExpect(jsonPath("$.equivalente.creditos").value(4));
		cadastrar(antigo, "AA102", novo, "AA102").andExpect(status().isCreated());

		autenticado(get(entre(antigo, novo)), coordenador).andExpect(status().isOk())
			.andExpect(jsonPath("$.total").value(2))
			.andExpect(jsonPath("$.itens[*].disciplina.codigo", contains("AA101", "AA102")))
			.andExpect(jsonPath("$.itens[*].equivalente.codigo", contains("BB101", "AA102")));
		// Do ponto de vista do fluxo novo, as pontas se invertem
		autenticado(get(entre(novo, antigo)), coordenador).andExpect(status().isOk())
			.andExpect(jsonPath("$.itens[*].disciplina.codigo", contains("AA102", "BB101")))
			.andExpect(jsonPath("$.itens[*].disciplina.fluxoNome", contains("2023.1", "2023.1")));
		autenticado(get("/disciplinas/" + id(novo, "BB101") + "/equivalencias"), coordenador)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].disciplina.codigo").value("BB101"))
			.andExpect(jsonPath("$[0].equivalente.codigo").value("AA101"));
	}

	@Test
	@DisplayName("HU04: não aceita mesmo fluxo, par repetido em qualquer ordem, externa nem outro curso")
	void regras() throws Exception {
		cadastrar(antigo, "AA101", antigo, "AA102").andExpect(status().isConflict())
			.andExpect(jsonPath("$.detalhes[0].campo").value("equivalenteId"));

		cadastrar(antigo, "AA101", novo, "BB101").andExpect(status().isCreated());
		cadastrar(antigo, "AA101", novo, "BB101").andExpect(status().isConflict())
			.andExpect(jsonPath("$.erro").value("Essa equivalência já está cadastrada"));
		cadastrar(novo, "BB101", antigo, "AA101").andExpect(status().isConflict());

		// Uma disciplina pode ter mais de uma equivalência (pares diferentes)
		cadastrar(antigo, "AA101", novo, "BB103").andExpect(status().isCreated());

		cadastrar(antigo, "MT01", novo, "BB104").andExpect(status().isUnprocessableContent());

		autenticado(json(post("/disciplinas/" + id(antigo, "AA104") + "/equivalencias"), "{}"), coordenador)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detalhes[0].campo").value("equivalenteId"));
		autenticado(json(post("/disciplinas/999999/equivalencias"), corpo(id(novo, "BB104"))), coordenador)
			.andExpect(status().isNotFound());

		// Fluxo de outro curso: o admin gere os dois cursos, mas o par continua inválido
		Curso outroCurso = cursoRepository.save(new Curso("X" + System.nanoTime() % 1_000_000, "Outro curso"));
		Fluxo deOutroCurso = importacao.criarFluxo(outroCurso, "2023.1", "2023.1", 0, StatusFluxo.PUBLICADO,
				LeitorCsvFluxo.ler(CSV_NOVO));
		String admin = login(DadosDesenvolvimento.ADMIN_EMAIL, DadosDesenvolvimento.ADMIN_SENHA);
		autenticado(json(post("/disciplinas/" + id(antigo, "AA104") + "/equivalencias"),
				corpo(id(deOutroCurso, "BB104"))), admin)
			.andExpect(status().isUnprocessableContent());
	}

	@Test
	@DisplayName("HU04: busca por código ou nome, sem acento, e pagina a lista")
	void buscaEPaginacao() throws Exception {
		String[][] pares = { { "AA101", "BB101" }, { "AA102", "AA102" }, { "AA103", "BB103" }, { "AA104", "BB104" },
				{ "AA105", "BB105" }, { "AA106", "BB106" }, { "AA107", "BB107" } };
		for (String[] par : pares) {
			cadastrar(antigo, par[0], novo, par[1]).andExpect(status().isCreated());
		}

		autenticado(get(entre(antigo, novo) + "&tamanho=5"), coordenador)
			.andExpect(jsonPath("$.total").value(7))
			.andExpect(jsonPath("$.totalPaginas").value(2))
			.andExpect(jsonPath("$.itens", hasSize(5)))
			// Ordem por semestre do fluxo consultado, depois código
			.andExpect(jsonPath("$.itens[*].disciplina.codigo", contains("AA101", "AA102", "AA104", "AA103", "AA105")));
		autenticado(get(entre(antigo, novo) + "&tamanho=5&pagina=1"), coordenador)
			.andExpect(jsonPath("$.pagina").value(1))
			.andExpect(jsonPath("$.itens[*].disciplina.codigo", contains("AA106", "AA107")));

		autenticado(get(entre(antigo, novo) + "&busca=calculo"), coordenador)
			.andExpect(jsonPath("$.total").value(1))
			.andExpect(jsonPath("$.itens[0].equivalente.codigo").value("BB101"));
		autenticado(get(entre(antigo, novo) + "&busca=bb10"), coordenador).andExpect(jsonPath("$.total").value(6));
		autenticado(get(entre(antigo, novo) + "&busca=Computadores"), coordenador)
			.andExpect(jsonPath("$.itens[*].disciplina.codigo", contains("AA107")));
		autenticado(get("/fluxos/" + antigo.getId() + "/equivalencias"), coordenador)
			.andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("HU04: editar troca o par e remover aceita qualquer ordem")
	void editarERemover() throws Exception {
		cadastrar(antigo, "AA104", novo, "BB101").andExpect(status().isCreated());
		cadastrar(antigo, "AA105", novo, "BB105").andExpect(status().isCreated());
		String caminho = "/disciplinas/" + id(antigo, "AA104") + "/equivalencias/" + id(novo, "BB101");

		// Para um par já cadastrado: 409 e nada muda
		autenticado(json(put(caminho), alteracao(id(antigo, "AA105"), id(novo, "BB105"))), coordenador)
			.andExpect(status().isConflict());
		// O mesmo par: nada muda
		autenticado(json(put(caminho), alteracao(id(antigo, "AA104"), id(novo, "BB101"))), coordenador)
			.andExpect(status().isOk());

		autenticado(json(put(caminho), alteracao(id(antigo, "AA104"), id(novo, "BB104"))), coordenador)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.equivalente.codigo").value("BB104"));
		autenticado(get(entre(antigo, novo)), coordenador)
			.andExpect(jsonPath("$.itens[*].equivalente.codigo", contains("BB104", "BB105")));

		// Remover pelo outro lado do par
		autenticado(delete("/disciplinas/" + id(novo, "BB104") + "/equivalencias/" + id(antigo, "AA104")),
				coordenador)
			.andExpect(status().isNoContent());
		autenticado(delete("/disciplinas/" + id(novo, "BB104") + "/equivalencias/" + id(antigo, "AA104")),
				coordenador)
			.andExpect(status().isNotFound());
		autenticado(get(entre(antigo, novo)), coordenador).andExpect(jsonPath("$.total").value(1));
	}

	@Test
	@DisplayName("HU01/HU04: só a coordenação do curso ou o admin gerem as equivalências")
	void autorizacao() throws Exception {
		String outroCoordenador = login(DadosDesenvolvimento.COORDENADOR_EMAIL, DadosDesenvolvimento.COORDENADOR_SENHA);
		cadastrar(antigo, "AA101", novo, "BB101", outroCoordenador).andExpect(status().isForbidden());
		autenticado(get(entre(antigo, novo)), outroCoordenador).andExpect(status().isForbidden());
		String aluno = login(DadosDesenvolvimento.ALUNO_MATRICULA, DadosDesenvolvimento.ALUNO_SENHA);
		cadastrar(antigo, "AA101", novo, "BB101", aluno).andExpect(status().isForbidden());
		mvc.perform(get(entre(antigo, novo))).andExpect(status().isUnauthorized());

		String admin = login(DadosDesenvolvimento.ADMIN_EMAIL, DadosDesenvolvimento.ADMIN_SENHA);
		cadastrar(antigo, "AA101", novo, "BB101", admin).andExpect(status().isCreated());
	}

	private ResultActions cadastrar(Fluxo fluxoA, String codigoA, Fluxo fluxoB, String codigoB) throws Exception {
		return cadastrar(fluxoA, codigoA, fluxoB, codigoB, coordenador);
	}

	private ResultActions cadastrar(Fluxo fluxoA, String codigoA, Fluxo fluxoB, String codigoB, String token)
			throws Exception {
		return autenticado(json(post("/disciplinas/" + id(fluxoA, codigoA) + "/equivalencias"),
				corpo(id(fluxoB, codigoB))), token);
	}

	private long id(Fluxo fluxo, String codigo) {
		return disciplinaRepository.findByFluxoIdAndCodigo(fluxo.getId(), codigo).orElseThrow().getId();
	}

	private static String entre(Fluxo fluxo, Fluxo outro) {
		return "/fluxos/" + fluxo.getId() + "/equivalencias?outroFluxo=" + outro.getId();
	}

	private static String corpo(long equivalenteId) {
		return "{\"equivalenteId\": " + equivalenteId + "}";
	}

	private static String alteracao(long disciplinaId, long equivalenteId) {
		return "{\"disciplinaId\": %d, \"equivalenteId\": %d}".formatted(disciplinaId, equivalenteId);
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
