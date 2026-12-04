package br.aps.fluxograma.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.aps.fluxograma.dto.FluxoDtos.FluxoDetalhe;
import br.aps.fluxograma.dto.PlanejamentoDtos.AtualizarPlanejamentoRequest;
import br.aps.fluxograma.dto.PlanejamentoDtos.CriarPlanejamentoRequest;
import br.aps.fluxograma.dto.PlanejamentoDtos.DisciplinaPlanejada;
import br.aps.fluxograma.dto.PlanejamentoDtos.PlanejamentoDetalhe;
import br.aps.fluxograma.dto.PlanejamentoDtos.PlanejamentoFluxograma;
import br.aps.fluxograma.dto.PlanejamentoDtos.PlanejamentoResumo;
import br.aps.fluxograma.dto.PlanejamentoDtos.PrevisaoFormatura;
import br.aps.fluxograma.dto.PlanejamentoDtos.ProblemaPlanejamento;
import br.aps.fluxograma.dto.PlanejamentoDtos.SemestrePlanejado;
import br.aps.fluxograma.dto.PlanejamentoDtos.SemestrePrevisao;
import br.aps.fluxograma.dto.PlanejamentoDtos.SemestreRequest;
import br.aps.fluxograma.dto.PlanejamentoDtos.SemestreSimulado;
import br.aps.fluxograma.dto.PlanejamentoDtos.SituacaoSemestre;
import br.aps.fluxograma.erro.ApiException;
import br.aps.fluxograma.erro.DetalheErro;
import br.aps.fluxograma.model.Aluno;
import br.aps.fluxograma.model.Cursa;
import br.aps.fluxograma.model.Disciplina;
import br.aps.fluxograma.model.Fluxo;
import br.aps.fluxograma.model.Planejamento;
import br.aps.fluxograma.model.Situacao;
import br.aps.fluxograma.model.TipoDisciplina;
import br.aps.fluxograma.model.regras.CalculoEstados;
import br.aps.fluxograma.model.regras.SemestreLetivo;
import br.aps.fluxograma.model.regras.SimulacaoPlanejamento;
import br.aps.fluxograma.model.regras.SimulacaoPlanejamento.Problema;
import br.aps.fluxograma.model.regras.SimulacaoPlanejamento.Resultado;
import br.aps.fluxograma.repository.AlunoRepository;
import br.aps.fluxograma.repository.CursaRepository;
import br.aps.fluxograma.repository.PlanejamentoRepository;
import br.aps.fluxograma.security.UsuarioAutenticado;

/** Planejamentos do aluno e o fluxograma simulado semestre a semestre (HU10, HU11, HU15). */
@Service
public class PlanejamentoService {

	/** Id que nenhum planejamento tem, para consultas "exceto este" quando ainda não há id. */
	private static final Long NENHUM = -1L;

	private final PlanejamentoRepository planejamentoRepository;

	private final AlunoRepository alunoRepository;

	private final CursaRepository cursaRepository;

	private final FluxoService fluxoService;

	private final MapeadorFluxo mapeador;

	private final ConflitoService conflitoService;

	private final TrocaFluxoService trocaFluxoService;

	private final Clock relogio;

	public PlanejamentoService(PlanejamentoRepository planejamentoRepository, AlunoRepository alunoRepository,
			CursaRepository cursaRepository, FluxoService fluxoService, MapeadorFluxo mapeador,
			ConflitoService conflitoService, TrocaFluxoService trocaFluxoService, Clock relogio) {
		this.planejamentoRepository = planejamentoRepository;
		this.alunoRepository = alunoRepository;
		this.cursaRepository = cursaRepository;
		this.fluxoService = fluxoService;
		this.mapeador = mapeador;
		this.conflitoService = conflitoService;
		this.trocaFluxoService = trocaFluxoService;
		this.relogio = relogio;
	}

	@Transactional(readOnly = true)
	public List<PlanejamentoResumo> listar(Long alunoId) {
		aluno(alunoId);
		Map<Long, Contexto> porFluxo = new HashMap<>();
		return planejamentoRepository.findDoAluno(alunoId).stream().map(p -> {
			Contexto contexto = porFluxo.computeIfAbsent(p.getFluxo().getId(), f -> contexto(alunoId, f));
			return resumo(p, contexto.simular(p));
		}).toList();
	}

	/**
	 * Salva um planejamento no fluxo atual do aluno ou, com {@code fluxoId}, num fluxo simulado
	 * (HU12). O 1º semestre simulado é o da próxima matrícula do curso
	 * ({@link FluxoService#primeiroSemestreDoPlanejamento}).
	 */
	@Transactional
	public PlanejamentoDetalhe criar(Long alunoId, CriarPlanejamentoRequest requisicao) {
		Aluno aluno = aluno(alunoId);
		Fluxo fluxo = trocaFluxoService.fluxoParaPlanejar(aluno, requisicao.fluxoId());
		String nome = nome(requisicao.nome());
		exigirNomeLivre(alunoId, nome, NENHUM);
		Contexto contexto = contexto(alunoId, fluxo.getId());
		SemestreLetivo inicial = fluxoService.primeiroSemestreDoPlanejamento(fluxo.getCurso().getId());
		Map<Long, Integer> selecao = validar(contexto, requisicao.semestres(), inicial);

		Planejamento planejamento = new Planejamento(aluno, fluxo, nome, inicial.toString(), agora());
		planejamento.substituirDisciplinas(selecao);
		if (Boolean.TRUE.equals(requisicao.principal())) {
			planejamentoRepository.desmarcarPrincipal(alunoId, NENHUM);
			planejamento.setPrincipal(true);
		}
		planejamentoRepository.save(planejamento);
		return detalhe(planejamento, contexto);
	}

	@Transactional(readOnly = true)
	public PlanejamentoDetalhe abrir(Long id, UsuarioAutenticado usuario) {
		Planejamento planejamento = doAluno(id, usuario);
		return detalhe(planejamento, contexto(planejamento));
	}

	/**
	 * Alteração parcial: renomear, trocar a seleção e marcar ou desmarcar como principal. Com
	 * {@code confirmarSelecao}, grava a seleção só se não houver conflito de horário (HU16).
	 */
	@Transactional
	public PlanejamentoDetalhe atualizar(Long id, UsuarioAutenticado usuario, AtualizarPlanejamentoRequest requisicao) {
		Planejamento planejamento = doAluno(id, usuario);
		Long alunoId = planejamento.getAluno().getId();
		if (requisicao.ehConfirmacao() && requisicao.periodoId() == null) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Dados inválidos",
					List.of(DetalheErro.campo("periodoId", "Informe o período para confirmar a seleção")));
		}
		if (requisicao.nome() != null) {
			String nome = nome(requisicao.nome());
			exigirNomeLivre(alunoId, nome, planejamento.getId());
			planejamento.setNome(nome);
		}
		Contexto contexto = contexto(planejamento);
		if (requisicao.semestres() != null) {
			planejamento.substituirDisciplinas(validar(contexto, requisicao.semestres(),
					SemestreLetivo.parse(planejamento.getSemestreInicial())));
		}
		if (Boolean.TRUE.equals(requisicao.principal()) && !planejamento.isPrincipal()) {
			planejamentoRepository.desmarcarPrincipal(alunoId, planejamento.getId());
			planejamento.setPrincipal(true);
		}
		else if (Boolean.FALSE.equals(requisicao.principal())) {
			planejamento.setPrincipal(false);
		}
		if (requisicao.ehConfirmacao()) {
			conflitoService.exigirConfirmavel(planejamento, requisicao.periodoId());
		}
		planejamento.tocar(agora());
		return detalhe(planejamento, contexto);
	}

	@Transactional
	public void remover(Long id, UsuarioAutenticado usuario) {
		planejamentoRepository.delete(doAluno(id, usuario));
	}

	@Transactional(readOnly = true)
	public PlanejamentoFluxograma fluxograma(Long id, UsuarioAutenticado usuario) {
		Planejamento planejamento = doAluno(id, usuario);
		Contexto contexto = contexto(planejamento);
		Resultado resultado = contexto.simular(planejamento);
		SemestreLetivo inicial = SemestreLetivo.parse(planejamento.getSemestreInicial());

		FluxoCarregado carregado = contexto.carregado();
		FluxoDetalhe fluxo = mapeador.detalhe(carregado, fluxoService.rotuloDe(carregado.fluxo()),
				CalculoEstados.calcular(carregado.nos(), contexto.marcacoes()));
		List<SemestreSimulado> semestres = resultado.semestres()
			.stream()
			.map(s -> new SemestreSimulado(s.numero(), inicial.somar(s.numero() - 1).toString(), s.disponiveis(),
					s.selecionadas(), s.liberadas(), s.creditos(), s.creditosOptativos()))
			.toList();
		return new PlanejamentoFluxograma(resumo(planejamento, resultado), fluxo, semestres,
				resultado.disponiveisAoFinal(), resultado.obrigatoriasPendentes(), problemas(contexto, resultado, inicial));
	}

	/** Previsão de formatura (HU21): percurso semestre a semestre, créditos e o que falta. */
	@Transactional(readOnly = true)
	public PrevisaoFormatura previsao(Long id, UsuarioAutenticado usuario) {
		Planejamento planejamento = doAluno(id, usuario);
		Contexto contexto = contexto(planejamento);
		Resultado resultado = contexto.simular(planejamento);
		SemestreLetivo inicial = SemestreLetivo.parse(planejamento.getSemestreInicial());

		// Concluídos: obrigatórias cursadas agrupadas pelo semestre do fluxo, rotuladas para trás
		Map<Integer, List<Disciplina>> cursadasPorSemestre = new TreeMap<>();
		for (Disciplina d : contexto.carregado().disciplinas()) {
			if (d.getTipo() == TipoDisciplina.OBRIGATORIA && d.getSemestre() != null
					&& contexto.marcacoes().get(d.getId()) == Situacao.CURSADA) {
				cursadasPorSemestre.computeIfAbsent(d.getSemestre(), k -> new ArrayList<>()).add(d);
			}
		}
		List<SemestrePrevisao> semestres = new ArrayList<>();
		int concluidos = cursadasPorSemestre.size();
		int i = 0;
		for (List<Disciplina> grupo : cursadasPorSemestre.values()) {
			semestres.add(new SemestrePrevisao(inicial.somar(i - concluidos).toString(), SituacaoSemestre.CONCLUIDO,
					grupo.size(), grupo.stream().mapToInt(Disciplina::getCreditos).sum()));
			i++;
		}
		for (SimulacaoPlanejamento.Semestre s : resultado.semestres()) {
			semestres.add(new SemestrePrevisao(inicial.somar(s.numero() - 1).toString(), SituacaoSemestre.PLANEJADO,
					s.selecionadas().size(), s.creditos()));
		}

		PlanejamentoResumo resumo = resumo(planejamento, resultado);
		Map<Long, Disciplina> porId = contexto.porId();
		List<DisciplinaPlanejada> pendentes = resultado.obrigatoriasPendentes()
			.stream()
			.map(porId::get)
			.map(PlanejamentoService::planejada)
			.toList();
		int quantidade = semestres.stream().mapToInt(SemestrePrevisao::quantidadeDisciplinas).sum();
		boolean completo = resultado.totais().creditosPendentes() == 0 && pendentes.isEmpty();
		return new PrevisaoFormatura(resumo, resumo.conclusaoPrevista(), semestres.size(), quantidade, semestres,
				resultado.totais(), completo, pendentes);
	}

	private PlanejamentoDetalhe detalhe(Planejamento planejamento, Contexto contexto) {
		Resultado resultado = contexto.simular(planejamento);
		SemestreLetivo inicial = SemestreLetivo.parse(planejamento.getSemestreInicial());
		Map<Long, Disciplina> porId = contexto.porId();
		List<SemestrePlanejado> semestres = resultado.semestres()
			.stream()
			.map(s -> new SemestrePlanejado(s.numero(), inicial.somar(s.numero() - 1).toString(),
					s.selecionadas().stream().map(porId::get).map(PlanejamentoService::planejada).toList(),
					s.creditos(), s.creditosOptativos()))
			.toList();
		return new PlanejamentoDetalhe(resumo(planejamento, resultado), semestres,
				problemas(contexto, resultado, inicial));
	}

	private static PlanejamentoResumo resumo(Planejamento p, Resultado resultado) {
		int quantidadeSemestres = resultado.semestres().size();
		String conclusao = quantidadeSemestres == 0 ? null
				: SemestreLetivo.parse(p.getSemestreInicial()).somar(quantidadeSemestres - 1).toString();
		int quantidadeDisciplinas = resultado.semestres().stream().mapToInt(s -> s.selecionadas().size()).sum();
		return new PlanejamentoResumo(p.getId(), p.getNome(), p.isPrincipal(), p.getFluxo().getId(),
				p.getFluxo().getNome(), p.getSemestreInicial(), conclusao, quantidadeSemestres, quantidadeDisciplinas,
				resultado.totais(), resultado.valido(), p.getCriadoEm(), p.getAtualizadoEm());
	}

	private static DisciplinaPlanejada planejada(Disciplina d) {
		return new DisciplinaPlanejada(d.getId(), d.getCodigo(), d.getNome(), d.getCreditos(), d.getTipo(),
				d.getSemestre());
	}

	/**
	 * Confere a seleção enviada: disciplinas do fluxo do planejamento e regra de desbloqueio
	 * (409 com um detalhe por disciplina). Devolve id → semestre simulado.
	 */
	private static Map<Long, Integer> validar(Contexto contexto, List<SemestreRequest> semestres,
			SemestreLetivo inicial) {
		List<List<Long>> selecao = semestres.stream().map(SemestreRequest::disciplinas).toList();
		List<Long> desconhecidas = selecao.stream()
			.flatMap(List::stream)
			.filter(id -> !contexto.porId().containsKey(id))
			.distinct()
			.toList();
		if (!desconhecidas.isEmpty()) {
			throw ApiException.naoEncontrado("Disciplina não encontrada no fluxo do planejamento: "
					+ desconhecidas.stream().map(String::valueOf).collect(Collectors.joining(", ")));
		}
		Resultado resultado = contexto.simular(selecao);
		if (!resultado.valido()) {
			List<DetalheErro> detalhes = problemas(contexto, resultado, inicial).stream()
				.map(p -> DetalheErro.campo("semestres[" + (p.semestre() - 1) + "].disciplinas", p.mensagem()))
				.toList();
			throw ApiException.conflito("Algumas disciplinas não podem entrar no semestre simulado escolhido",
					detalhes);
		}
		Map<Long, Integer> porDisciplina = new HashMap<>();
		for (int i = 0; i < selecao.size(); i++) {
			for (Long id : selecao.get(i)) {
				porDisciplina.put(id, i + 1);
			}
		}
		return porDisciplina;
	}

	/** Mensagens com o semestre letivo (ex.: 2027.1), que é como as telas identificam o semestre. */
	private static List<ProblemaPlanejamento> problemas(Contexto contexto, Resultado resultado,
			SemestreLetivo inicial) {
		Map<Long, Disciplina> porId = contexto.porId();
		List<ProblemaPlanejamento> problemas = new ArrayList<>();
		for (Problema p : resultado.problemas()) {
			Disciplina d = porId.get(p.disciplinaId());
			String rotulo = d.getCodigo() + " — " + d.getNome();
			String semestre = inicial.somar(p.semestre() - 1).toString();
			List<String> pendentes = p.preRequisitosPendentes().stream().map(r -> porId.get(r).getCodigo()).toList();
			String mensagem = switch (p.motivo()) {
				case JA_CURSADA -> rotulo + " já está cursada";
				case JA_CURSANDO -> rotulo
						+ " está como cursando e já conta como concluída a partir de " + inicial;
				case EXTERNA -> rotulo + " é um pré-requisito externo e não entra no planejamento";
				case REPETIDA -> rotulo + " aparece em mais de um semestre";
				case PRE_REQUISITOS_PENDENTES -> rotulo + " em " + semestre + ": faltam os pré-requisitos "
						+ String.join(", ", pendentes);
			};
			problemas.add(new ProblemaPlanejamento(p.semestre(), d.getId(), d.getCodigo(), p.motivo(), pendentes,
					mensagem));
		}
		return problemas;
	}

	private Planejamento doAluno(Long id, UsuarioAutenticado usuario) {
		Planejamento planejamento = planejamentoRepository.findById(id)
			.orElseThrow(() -> ApiException.naoEncontrado("Planejamento não encontrado"));
		if (!usuario.ehAluno() || !planejamento.getAluno().getId().equals(usuario.id())) {
			throw ApiException.proibido("Acesso negado: o aluno só acessa os próprios planejamentos");
		}
		return planejamento;
	}

	private static String nome(String nome) {
		String limpo = nome == null ? "" : nome.trim();
		if (limpo.isEmpty()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Dados inválidos",
					List.of(DetalheErro.campo("nome", "Informe o nome do planejamento")));
		}
		return limpo;
	}

	private void exigirNomeLivre(Long alunoId, String nome, Long excetoId) {
		if (planejamentoRepository.existeNome(alunoId, nome, excetoId)) {
			throw ApiException.conflito("Você já tem um planejamento chamado \"" + nome + "\"",
					List.of(DetalheErro.campo("nome", "Escolha outro nome")));
		}
	}

	private Aluno aluno(Long alunoId) {
		return alunoRepository.findById(alunoId).orElseThrow(() -> ApiException.naoEncontrado("Aluno não encontrado"));
	}

	private Instant agora() {
		return Instant.now(relogio);
	}

	private Contexto contexto(Planejamento planejamento) {
		return contexto(planejamento.getAluno().getId(), planejamento.getFluxo().getId());
	}

	private Contexto contexto(Long alunoId, Long fluxoId) {
		FluxoCarregado carregado = fluxoService.carregar(fluxoId);
		Fluxo atual = aluno(alunoId).getFluxo();
		// Fora do fluxo do aluno (HU12), o progresso é o das equivalências, como na simulação de troca
		Map<Long, Situacao> marcacoes = atual != null && atual.getId().equals(fluxoId)
				? cursaRepository.findDoAlunoNoFluxo(alunoId, fluxoId)
					.stream()
					.collect(Collectors.toMap(Cursa::getDisciplinaId, Cursa::getSituacao))
				: trocaFluxoService.marcacoesSimuladas(alunoId, fluxoId);
		return new Contexto(carregado, marcacoes);
	}

	/** Fluxo carregado e marcações do aluno nele: o necessário para simular. */
	private record Contexto(FluxoCarregado carregado, Map<Long, Situacao> marcacoes) {

		Map<Long, Disciplina> porId() {
			return carregado.porId();
		}

		Resultado simular(List<List<Long>> selecao) {
			Map<Long, Set<Long>> preRequisitos = carregado.preRequisitos();
			List<SimulacaoPlanejamento.Item> itens = carregado.disciplinas()
				.stream()
				.map(d -> new SimulacaoPlanejamento.Item(d.getId(), d.getTipo(), d.getCreditos(),
						preRequisitos.get(d.getId())))
				.toList();
			return SimulacaoPlanejamento.simular(itens, marcacoes, selecao,
					carregado.fluxo().getCreditosOptativosExigidos());
		}

		/** A seleção salva, como lista por semestre simulado, na ordem do fluxo. */
		Resultado simular(Planejamento planejamento) {
			Map<Long, Integer> salvas = planejamento.getDisciplinas();
			int quantidade = salvas.values().stream().mapToInt(Integer::intValue).max().orElse(0);
			List<List<Long>> selecao = new ArrayList<>();
			for (int i = 0; i < quantidade; i++) {
				selecao.add(new ArrayList<>());
			}
			for (Disciplina d : carregado.disciplinas()) {
				Integer semestre = salvas.get(d.getId());
				if (semestre != null) {
					selecao.get(semestre - 1).add(d.getId());
				}
			}
			return simular(selecao);
		}
	}
}
