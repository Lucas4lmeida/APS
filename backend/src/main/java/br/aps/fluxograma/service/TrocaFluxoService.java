package br.aps.fluxograma.service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.aps.fluxograma.dto.TrocaFluxoDtos.Aproveitada;
import br.aps.fluxograma.dto.TrocaFluxoDtos.DisciplinaTroca;
import br.aps.fluxograma.dto.TrocaFluxoDtos.FluxoTroca;
import br.aps.fluxograma.dto.TrocaFluxoDtos.SemEquivalencia;
import br.aps.fluxograma.dto.TrocaFluxoDtos.SimulacaoTrocaResposta;
import br.aps.fluxograma.erro.ApiException;
import br.aps.fluxograma.erro.DetalheErro;
import br.aps.fluxograma.model.Aluno;
import br.aps.fluxograma.model.Cursa;
import br.aps.fluxograma.model.CursaId;
import br.aps.fluxograma.model.Disciplina;
import br.aps.fluxograma.model.Fluxo;
import br.aps.fluxograma.model.Situacao;
import br.aps.fluxograma.model.regras.CalculoEstados;
import br.aps.fluxograma.model.regras.EstadoDisciplina;
import br.aps.fluxograma.model.regras.ResumoProgresso;
import br.aps.fluxograma.model.regras.SimulacaoTroca;
import br.aps.fluxograma.repository.AlunoRepository;
import br.aps.fluxograma.repository.CursaRepository;
import br.aps.fluxograma.repository.EquivalenciaRepository;
import br.aps.fluxograma.repository.FluxoRepository;

/**
 * HU12: como ficaria o progresso do aluno em outro fluxo publicado do curso (inclusive em
 * prévia), pelas equivalências cadastradas. Só consulta: o fluxo do aluno não muda (a troca é a
 * confirmação da HU13).
 */
@Service
public class TrocaFluxoService {

	private final AlunoRepository alunoRepository;

	private final FluxoRepository fluxoRepository;

	private final CursaRepository cursaRepository;

	private final EquivalenciaRepository equivalenciaRepository;

	private final FluxoService fluxoService;

	private final MapeadorFluxo mapeador;

	public TrocaFluxoService(AlunoRepository alunoRepository, FluxoRepository fluxoRepository,
			CursaRepository cursaRepository, EquivalenciaRepository equivalenciaRepository, FluxoService fluxoService,
			MapeadorFluxo mapeador) {
		this.alunoRepository = alunoRepository;
		this.fluxoRepository = fluxoRepository;
		this.cursaRepository = cursaRepository;
		this.equivalenciaRepository = equivalenciaRepository;
		this.fluxoService = fluxoService;
		this.mapeador = mapeador;
	}

	@Transactional(readOnly = true)
	public SimulacaoTrocaResposta simular(Long alunoId, Long fluxoId) {
		Calculo calculo = calcular(aluno(alunoId), fluxoId);
		Fluxo atual = calculo.atual();
		Fluxo simulado = calculo.simulado();
		FluxoCarregado deAtual = calculo.deAtual();
		FluxoCarregado deSimulado = calculo.deSimulado();
		Map<Long, Situacao> marcacoes = calculo.marcacoes();
		SimulacaoTroca.Resultado resultado = calculo.resultado();

		// O progresso no fluxo simulado é o da Matriz (HU08), com as aproveitadas como marcações
		Map<Long, Situacao> marcacoesSimuladas = resultado.aproveitadas()
			.stream()
			.collect(Collectors.toMap(SimulacaoTroca.Aproveitada::simulada, SimulacaoTroca.Aproveitada::situacao));
		Map<Long, EstadoDisciplina> estados = CalculoEstados.calcular(deSimulado.nos(), marcacoesSimuladas);
		ResumoProgresso resumo = ResumoProgresso.calcular(deSimulado.disciplinas()
			.stream()
			.map(d -> new ResumoProgresso.Item(d.getTipo(), d.getCreditos(), d.getCargaHoraria(), estados.get(d.getId())))
			.toList(), simulado.getCreditosOptativosExigidos());

		Map<Long, Disciplina> porIdAtual = porId(deAtual);
		Map<Long, Disciplina> porIdSimulado = porId(deSimulado);
		List<Aproveitada> aproveitadas = resultado.aproveitadas()
			.stream()
			.map(a -> new Aproveitada(disciplina(porIdSimulado.get(a.simulada())), a.situacao(), a.porEquivalencia(),
					a.origens().stream().map(porIdAtual::get).map(TrocaFluxoService::disciplina).toList()))
			.toList();
		List<DisciplinaTroca> pendentes = resultado.pendentes()
			.stream()
			.map(porIdSimulado::get)
			.map(TrocaFluxoService::disciplina)
			.toList();
		List<SemEquivalencia> semEquivalencia = resultado.semEquivalencia()
			.stream()
			.map(id -> new SemEquivalencia(disciplina(porIdAtual.get(id)), marcacoes.get(id)))
			.toList();

		return new SimulacaoTrocaResposta(
				new FluxoTroca(atual.getId(), atual.getNome(), atual.getVigenciaInicio(), fluxoService.rotuloDe(atual)),
				mapeador.detalhe(deSimulado, fluxoService.rotuloDe(simulado), estados), resumo, aproveitadas, pendentes,
				semEquivalencia);
	}

	/**
	 * HU13: confirma a troca calculada como na simulação. As aproveitadas viram marcações no novo
	 * fluxo (cursada prevalece sobre cursando) e o aluno passa a seguir só o novo fluxo. As
	 * marcações do fluxo anterior ficam guardadas, mas deixam de ser exibidas (seção 3.1).
	 */
	@Transactional
	public void confirmar(Long alunoId, Long fluxoId) {
		Aluno aluno = aluno(alunoId);
		Calculo calculo = calcular(aluno, fluxoId);
		for (SimulacaoTroca.Aproveitada a : calculo.resultado().aproveitadas()) {
			cursaRepository.findById(new CursaId(aluno.getId(), a.simulada()))
				.ifPresentOrElse(existente -> {
					if (a.situacao() == Situacao.CURSADA) {
						existente.setSituacao(Situacao.CURSADA);
					}
				}, () -> cursaRepository.save(new Cursa(aluno.getId(), a.simulada(), a.situacao())));
		}
		aluno.setFluxo(calculo.simulado());
	}

	/**
	 * HU12: fluxo em que o aluno pode montar um planejamento. O próprio, ou outro que ele pode
	 * simular (publicado e do mesmo curso); montar o planejamento não troca o fluxo do aluno.
	 */
	@Transactional(readOnly = true)
	public Fluxo fluxoParaPlanejar(Aluno aluno, Long fluxoId) {
		Fluxo atual = aluno.getFluxo();
		if (atual == null) {
			throw ApiException.conflito("Selecione o seu fluxo antes de montar um planejamento");
		}
		return fluxoId == null || fluxoId.equals(atual.getId()) ? atual : fluxoSimulavel(fluxoId, atual);
	}

	/**
	 * Marcações do aluno vistas em outro fluxo: as aproveitadas da simulação de troca, como na
	 * HU12. É o progresso usado num planejamento montado no fluxo simulado.
	 */
	@Transactional(readOnly = true)
	public Map<Long, Situacao> marcacoesSimuladas(Long alunoId, Long fluxoId) {
		return calcular(aluno(alunoId), fluxoId).resultado()
			.aproveitadas()
			.stream()
			.collect(Collectors.toMap(SimulacaoTroca.Aproveitada::simulada, SimulacaoTroca.Aproveitada::situacao));
	}

	private record Calculo(Fluxo atual, Fluxo simulado, FluxoCarregado deAtual, FluxoCarregado deSimulado,
			Map<Long, Situacao> marcacoes, SimulacaoTroca.Resultado resultado) {
	}

	private Calculo calcular(Aluno aluno, Long fluxoId) {
		Fluxo atual = aluno.getFluxo();
		if (atual == null) {
			throw ApiException.naoEncontrado("Nenhum fluxo selecionado. Escolha o seu fluxo antes de simular a troca.");
		}
		Fluxo simulado = fluxoSimulavel(fluxoId, atual);

		FluxoCarregado deAtual = fluxoService.carregar(atual.getId());
		FluxoCarregado deSimulado = fluxoService.carregar(simulado.getId());
		Map<Long, Situacao> marcacoes = cursaRepository.findDoAlunoNoFluxo(aluno.getId(), atual.getId())
			.stream()
			.collect(Collectors.toMap(Cursa::getDisciplinaId, Cursa::getSituacao));
		List<SimulacaoTroca.Par> pares = equivalenciaRepository.findEntreFluxos(atual.getId(), simulado.getId())
			.stream()
			.map(e -> new SimulacaoTroca.Par(e.doFluxo(atual.getId()).getId(), e.doFluxo(simulado.getId()).getId()))
			.toList();
		SimulacaoTroca.Resultado resultado = SimulacaoTroca.calcular(marcacoes, itens(deAtual), itens(deSimulado),
				pares);
		return new Calculo(atual, simulado, deAtual, deSimulado, marcacoes, resultado);
	}

	private Aluno aluno(Long alunoId) {
		return alunoRepository.findById(alunoId).orElseThrow(() -> ApiException.naoEncontrado("Aluno não encontrado"));
	}

	/** Publicado (rascunho é invisível ao aluno: 404), do mesmo curso e diferente do atual (422). */
	private Fluxo fluxoSimulavel(Long fluxoId, Fluxo atual) {
		Fluxo simulado = fluxoRepository.findById(fluxoId)
			.filter(Fluxo::isPublicado)
			.orElseThrow(() -> ApiException.naoEncontrado("Fluxo não encontrado"));
		if (simulado.getId().equals(atual.getId())) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "Escolha um fluxo diferente do seu",
					List.of(DetalheErro.campo("fluxoId", "Esse já é o seu fluxo")));
		}
		if (!simulado.getCurso().getId().equals(atual.getCurso().getId())) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "A troca é só entre fluxos do seu curso",
					List.of(DetalheErro.campo("fluxoId", "Escolha um fluxo do seu curso")));
		}
		return simulado;
	}

	private static List<SimulacaoTroca.Item> itens(FluxoCarregado fluxo) {
		return fluxo.disciplinas()
			.stream()
			.map(d -> new SimulacaoTroca.Item(d.getId(), d.getCodigo(), d.getTipo()))
			.toList();
	}

	private static Map<Long, Disciplina> porId(FluxoCarregado fluxo) {
		return fluxo.disciplinas().stream().collect(Collectors.toMap(Disciplina::getId, Function.identity()));
	}

	private static DisciplinaTroca disciplina(Disciplina d) {
		return new DisciplinaTroca(d.getId(), d.getCodigo(), d.getNome(), d.getCreditos(), d.getTipo(), d.getSemestre());
	}
}
