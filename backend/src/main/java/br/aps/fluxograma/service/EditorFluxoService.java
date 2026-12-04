package br.aps.fluxograma.service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.aps.fluxograma.dto.EditorFluxoDtos.DadosFluxoRequest;
import br.aps.fluxograma.dto.EditorFluxoDtos.DisciplinaRequest;
import br.aps.fluxograma.dto.FluxoDtos.FluxoDetalhe;
import br.aps.fluxograma.erro.ApiException;
import br.aps.fluxograma.erro.DetalheErro;
import br.aps.fluxograma.model.Disciplina;
import br.aps.fluxograma.model.Fluxo;
import br.aps.fluxograma.model.SemestreFluxo;
import br.aps.fluxograma.model.TipoDisciplina;
import br.aps.fluxograma.model.regras.AvisosFluxo;
import br.aps.fluxograma.model.regras.AvisosFluxo.Aviso;
import br.aps.fluxograma.repository.AlunoRepository;
import br.aps.fluxograma.repository.CursaRepository;
import br.aps.fluxograma.repository.DisciplinaRepository;
import br.aps.fluxograma.repository.FluxoRepository;
import br.aps.fluxograma.repository.PlanejamentoRepository;
import br.aps.fluxograma.repository.SemestreFluxoRepository;
import br.aps.fluxograma.security.AutorizacaoCurso;
import br.aps.fluxograma.security.UsuarioAutenticado;
import jakarta.persistence.EntityManager;

/**
 * Editor de fluxo da coordenação (HU20): dados do fluxo, semestres, disciplinas (posição na
 * linha, tipo e pré-requisitos), avisos e publicação. Toda alteração devolve o fluxo completo,
 * porque mover uma disciplina muda a posição das outras da linha. Fluxo publicado também pode
 * ser editado, mas disciplina já marcada por algum aluno não pode ser removida (409).
 */
@Service
public class EditorFluxoService {

	static final int ULTIMO_SEMESTRE = 98;

	private final FluxoRepository fluxoRepository;

	private final SemestreFluxoRepository semestreRepository;

	private final DisciplinaRepository disciplinaRepository;

	private final CursaRepository cursaRepository;

	private final AlunoRepository alunoRepository;

	private final PlanejamentoRepository planejamentoRepository;

	private final FluxoService fluxoService;

	private final MapeadorFluxo mapeador;

	private final AutorizacaoCurso autorizacaoCurso;

	private final EntityManager entityManager;

	private final LixeiraDisciplinas lixeira;

	public EditorFluxoService(FluxoRepository fluxoRepository, SemestreFluxoRepository semestreRepository,
			DisciplinaRepository disciplinaRepository, CursaRepository cursaRepository,
			AlunoRepository alunoRepository, PlanejamentoRepository planejamentoRepository, FluxoService fluxoService,
			MapeadorFluxo mapeador, AutorizacaoCurso autorizacaoCurso, EntityManager entityManager,
			LixeiraDisciplinas lixeira) {
		this.fluxoRepository = fluxoRepository;
		this.semestreRepository = semestreRepository;
		this.disciplinaRepository = disciplinaRepository;
		this.cursaRepository = cursaRepository;
		this.alunoRepository = alunoRepository;
		this.planejamentoRepository = planejamentoRepository;
		this.fluxoService = fluxoService;
		this.mapeador = mapeador;
		this.autorizacaoCurso = autorizacaoCurso;
		this.entityManager = entityManager;
		this.lixeira = lixeira;
	}

	// ---------- Fluxo ----------

	@Transactional
	public FluxoDetalhe alterarDados(Long fluxoId, DadosFluxoRequest r, UsuarioAutenticado usuario) {
		Fluxo fluxo = fluxoGerido(fluxoId, usuario);
		String nome = r.nome().trim();
		fluxoRepository.findByCursoIdAndNome(fluxo.getCurso().getId(), nome)
			.filter(outro -> !outro.getId().equals(fluxo.getId()))
			.ifPresent(outro -> {
				throw ApiException.conflito("Já existe um fluxo com esse nome neste curso",
						List.of(DetalheErro.campo("nome", "Escolha outro nome")));
			});
		fluxo.alterarDados(nome, r.vigenciaInicio(), r.creditosOptativosExigidos());
		return detalhe(fluxo);
	}

	/** Só remove fluxo que nenhum aluno segue, planeja ou marcou (409); o resto vai junto. */
	@Transactional
	public void remover(Long fluxoId, UsuarioAutenticado usuario) {
		Fluxo fluxo = fluxoGerido(fluxoId, usuario);
		if (alunoRepository.existsByFluxoId(fluxo.getId())) {
			throw ApiException.conflito("Há alunos seguindo o fluxo " + fluxo.getNome() + ": ele não pode ser removido");
		}
		if (planejamentoRepository.existsByFluxoId(fluxo.getId())
				|| cursaRepository.existeMarcacaoEmDisciplinaDoFluxo(fluxo.getId())) {
			throw ApiException.conflito("Alunos têm marcações ou planejamentos no fluxo " + fluxo.getNome()
					+ ": ele não pode ser removido");
		}
		fluxoRepository.delete(fluxo);
		fluxoRepository.flush();
	}

	@Transactional(readOnly = true)
	public List<Aviso> avisos(Long fluxoId, UsuarioAutenticado usuario) {
		return avisosDe(fluxoGerido(fluxoId, usuario));
	}

	/** Torna o fluxo visível para os alunos; com avisos → 409 com um detalhe por aviso. */
	@Transactional
	public FluxoDetalhe publicar(Long fluxoId, UsuarioAutenticado usuario) {
		Fluxo fluxo = fluxoGerido(fluxoId, usuario);
		List<Aviso> avisos = avisosDe(fluxo);
		if (!avisos.isEmpty()) {
			throw ApiException.conflito("Resolva os avisos antes de publicar o fluxo",
					avisos.stream().map(a -> DetalheErro.campo("avisos", a.mensagem())).toList());
		}
		if (!fluxo.isPublicado()) {
			fluxo.publicar();
			fluxo.registrarAlteracao();
		}
		return detalhe(fluxo);
	}

	// ---------- Semestres ----------

	@Transactional
	public FluxoDetalhe adicionarSemestre(Long fluxoId, String titulo, UsuarioAutenticado usuario) {
		Fluxo fluxo = fluxoGerido(fluxoId, usuario);
		List<SemestreFluxo> semestres = semestreRepository.findByIdFluxoIdOrderByIdNumeroAsc(fluxo.getId());
		int numero = semestres.isEmpty() ? 1 : semestres.get(semestres.size() - 1).getNumero() + 1;
		if (numero > ULTIMO_SEMESTRE) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "O fluxo já tem o máximo de " + ULTIMO_SEMESTRE
					+ " semestres");
		}
		semestreRepository.save(new SemestreFluxo(fluxo, numero, titulo(titulo)));
		fluxo.registrarAlteracao();
		return detalhe(fluxo);
	}

	@Transactional
	public FluxoDetalhe renomearSemestre(Long fluxoId, int numero, String titulo, UsuarioAutenticado usuario) {
		Fluxo fluxo = fluxoGerido(fluxoId, usuario);
		semestre(fluxo, numero).renomear(titulo(titulo));
		fluxo.registrarAlteracao();
		return detalhe(fluxo);
	}

	/** Só semestre vazio (409); os seguintes sobem um número, com as suas disciplinas. */
	@Transactional
	public FluxoDetalhe removerSemestre(Long fluxoId, int numero, UsuarioAutenticado usuario) {
		Fluxo fluxo = fluxoGerido(fluxoId, usuario);
		SemestreFluxo removido = semestre(fluxo, numero);
		if (disciplinaRepository.existsByFluxoIdAndSemestre(fluxo.getId(), numero)) {
			throw ApiException.conflito("Mova ou remova as disciplinas do " + numero + "º semestre antes de removê-lo");
		}
		fluxo.registrarAlteracao();
		List<SemestreFluxo> seguintes = semestreRepository.findByIdFluxoIdOrderByIdNumeroAsc(fluxo.getId())
			.stream()
			.filter(s -> s.getNumero() > numero)
			.toList();
		semestreRepository.delete(removido);
		semestreRepository.flush();
		// As disciplinas referenciam (fluxo, semestre): cria o número novo, move e apaga o antigo
		for (SemestreFluxo s : seguintes) {
			semestreRepository.saveAndFlush(new SemestreFluxo(fluxo, s.getNumero() - 1, s.getTitulo()));
			disciplinaRepository.moverSemestre(fluxo.getId(), s.getNumero(), s.getNumero() - 1);
			semestreRepository.findByIdFluxoIdAndIdNumero(fluxo.getId(), s.getNumero())
				.ifPresent(semestreRepository::delete);
			semestreRepository.flush();
		}
		return detalhe(fluxo.getId());
	}

	// ---------- Disciplinas ----------

	@Transactional
	public FluxoDetalhe adicionarDisciplina(Long fluxoId, DisciplinaRequest r, UsuarioAutenticado usuario) {
		Fluxo fluxo = fluxoGerido(fluxoId, usuario);
		List<Disciplina> todas = disciplinaRepository.findByFluxoComPreRequisitos(fluxo.getId());
		validar(fluxo, r, null, todas);
		Disciplina nova = disciplinaRepository.save(new Disciplina(fluxo, r.codigo().trim(), r.nome().trim(),
				r.creditos(), r.cargaHoraria(), r.tipo(), r.semestre(), 0, false));
		List<Disciplina> comNova = new ArrayList<>(todas);
		comNova.add(nova);
		definirPreRequisitos(nova, r, comNova);
		posicionar(comNova, nova, r.posicao());
		fluxo.registrarAlteracao();
		return detalhe(fluxo);
	}

	@Transactional
	public FluxoDetalhe editarDisciplina(Long disciplinaId, DisciplinaRequest r, UsuarioAutenticado usuario) {
		Disciplina disciplina = disciplinaGerida(disciplinaId, usuario);
		Fluxo fluxo = disciplina.getFluxo();
		List<Disciplina> todas = disciplinaRepository.findByFluxoComPreRequisitos(fluxo.getId());
		Disciplina atual = todas.stream().filter(d -> d.getId().equals(disciplinaId)).findFirst().orElseThrow();
		validar(fluxo, r, atual, todas);

		String linhaAntiga = linha(atual);
		Integer posicao = r.posicao();
		disciplina = atual;
		disciplina.editar(r.codigo().trim(), r.nome().trim(), r.creditos(), r.cargaHoraria(), r.tipo(), r.semestre());
		if (r.tipo() == TipoDisciplina.EXTERNA && Boolean.FALSE.equals(r.pendente())) {
			disciplina.confirmarExterna();
		}
		else if (r.tipo() == TipoDisciplina.EXTERNA && Boolean.TRUE.equals(r.pendente())) {
			// Descartar a confirmação no editor
			disciplina.voltarAPendente();
		}
		definirPreRequisitos(disciplina, r, todas);
		if (posicao == null && linha(disciplina).equals(linhaAntiga)) {
			posicao = indiceNaLinha(todas, disciplina);
		}
		posicionar(todas, disciplina, posicao);
		compactar(todas, linhaAntiga);
		fluxo.registrarAlteracao();
		return detalhe(fluxo);
	}

	@Transactional
	public FluxoDetalhe removerDisciplina(Long disciplinaId, UsuarioAutenticado usuario) {
		Disciplina disciplina = disciplinaGerida(disciplinaId, usuario);
		if (cursaRepository.existsByIdDisciplinaId(disciplina.getId())) {
			throw ApiException.conflito(disciplina.getCodigo()
					+ " já foi marcada por aluno e não pode ser removida. Edite a disciplina, se precisar");
		}
		Fluxo fluxo = disciplina.getFluxo();
		List<Disciplina> todas = disciplinaRepository.findByFluxoComPreRequisitos(fluxo.getId());
		Disciplina removida = todas.stream().filter(d -> d.getId().equals(disciplinaId)).findFirst().orElseThrow();
		// Para "Descartar alterações": a cópia leva também o que a cascata apaga
		lixeira.guardar(removida.getId(), indiceNaLinha(todas, removida));
		String linha = linha(removida);
		// Sai também da lista de pré-requisitos das outras
		todas.forEach(d -> d.getPreRequisitos().remove(removida));
		removida.getPreRequisitos().clear();
		disciplinaRepository.delete(removida);
		List<Disciplina> restantes = todas.stream().filter(d -> d != removida).toList();
		compactar(restantes, linha);
		fluxo.registrarAlteracao();
		return detalhe(fluxo);
	}

	/**
	 * Desfaz a remoção (Descartar alterações): a disciplina volta com o mesmo id, no mesmo lugar, e
	 * com os pré-requisitos, equivalências, ofertas e planejamentos que a remoção apagou. 404 sem
	 * remoção guardada; 409 se o código voltou a ser usado; 422 se o semestre dela não existe mais.
	 */
	@Transactional
	public FluxoDetalhe restaurarDisciplina(Long disciplinaId, UsuarioAutenticado usuario) {
		LixeiraDisciplinas.Removida removida = lixeira.ultima(disciplinaId)
			.filter(r -> !disciplinaRepository.existsById(disciplinaId))
			.orElseThrow(() -> ApiException.naoEncontrado("Não há remoção dessa disciplina para desfazer"));
		Fluxo fluxo = fluxoGerido(removida.fluxoId(), usuario);
		if (disciplinaRepository.findByFluxoComPreRequisitos(fluxo.getId())
			.stream()
			.anyMatch(d -> d.getCodigo().equalsIgnoreCase(removida.codigo()))) {
			throw ApiException.conflito("Já existe uma disciplina com o código " + removida.codigo() + " neste fluxo",
					List.of(DetalheErro.campo("codigo", "Código já usado neste fluxo")));
		}
		if (removida.semestre() != null
				&& semestreRepository.findByIdFluxoIdAndIdNumero(fluxo.getId(), removida.semestre()).isEmpty()) {
			throw invalida("semestre", "O fluxo não tem mais o " + removida.semestre() + "º semestre");
		}
		entityManager.flush();
		lixeira.restaurar(removida.id());
		// O que veio pelo SQL ainda não está nas entidades carregadas
		entityManager.clear();
		Fluxo atual = fluxoRepository.findById(fluxo.getId()).orElseThrow();
		List<Disciplina> todas = disciplinaRepository.findByFluxoComPreRequisitos(atual.getId());
		Disciplina restaurada = todas.stream().filter(d -> d.getId().equals(disciplinaId)).findFirst().orElseThrow();
		posicionar(todas, restaurada, removida.posicao());
		atual.registrarAlteracao();
		return detalhe(atual);
	}

	// ---------- Regras ----------

	/**
	 * Semestre conforme o tipo (422), código único no fluxo (409), pré-requisitos do mesmo fluxo,
	 * sem a própria disciplina e sem ciclo (422).
	 */
	private void validar(Fluxo fluxo, DisciplinaRequest r, Disciplina atual, List<Disciplina> todas) {
		if (r.tipo() == TipoDisciplina.OBRIGATORIA) {
			if (r.semestre() == null) {
				throw invalida("semestre", "Escolha o semestre da disciplina obrigatória");
			}
			if (semestreRepository.findByIdFluxoIdAndIdNumero(fluxo.getId(), r.semestre()).isEmpty()) {
				throw invalida("semestre", "O fluxo não tem o " + r.semestre() + "º semestre");
			}
		}
		else if (r.semestre() != null) {
			throw invalida("semestre", r.tipo() == TipoDisciplina.OPTATIVA
					? "Optativa fica no catálogo de optativas, sem semestre" : "Pré-requisito externo não tem semestre");
		}

		String codigo = r.codigo().trim();
		if (todas.stream().anyMatch(d -> d != atual && d.getCodigo().equalsIgnoreCase(codigo))) {
			throw ApiException.conflito("Já existe uma disciplina com o código " + codigo + " neste fluxo",
					List.of(DetalheErro.campo("codigo", "Código já usado neste fluxo")));
		}

		Map<Long, Disciplina> porId = todas.stream().collect(Collectors.toMap(Disciplina::getId, Function.identity()));
		for (Long id : requisitos(r)) {
			Disciplina requisito = porId.get(id);
			if (requisito == null) {
				throw invalida("preRequisitos", "Pré-requisito não é deste fluxo");
			}
			if (requisito == atual) {
				throw invalida("preRequisitos", "A disciplina não pode ser pré-requisito dela mesma");
			}
			if (atual != null && depende(requisito, atual)) {
				throw invalida("preRequisitos", "Pré-requisito circular: " + requisito.getCodigo() + " já depende de "
						+ atual.getCodigo());
			}
		}
	}

	/** {@code de} depende (direta ou indiretamente) de {@code alvo}? */
	private static boolean depende(Disciplina de, Disciplina alvo) {
		Deque<Disciplina> pilha = new ArrayDeque<>(List.of(de));
		Set<Long> vistas = new HashSet<>();
		while (!pilha.isEmpty()) {
			Disciplina d = pilha.pop();
			if (d == alvo) {
				return true;
			}
			if (vistas.add(d.getId())) {
				pilha.addAll(d.getPreRequisitos());
			}
		}
		return false;
	}

	private static void definirPreRequisitos(Disciplina d, DisciplinaRequest r, List<Disciplina> todas) {
		Set<Long> ids = new LinkedHashSet<>(requisitos(r));
		d.getPreRequisitos().clear();
		todas.stream().filter(x -> ids.contains(x.getId())).forEach(d.getPreRequisitos()::add);
	}

	private static List<Long> requisitos(DisciplinaRequest r) {
		return r.preRequisitos() == null ? List.of() : r.preRequisitos().stream().filter(Objects::nonNull).toList();
	}

	/** Linha do editor: cada semestre, o catálogo de optativas e as externas. */
	private static String linha(Disciplina d) {
		return switch (d.getTipo()) {
			case OBRIGATORIA -> "S" + d.getSemestre();
			case OPTATIVA -> "OPTATIVAS";
			case EXTERNA -> "EXTERNAS";
		};
	}

	private static List<Disciplina> daLinha(List<Disciplina> todas, String linha, Disciplina exceto) {
		return todas.stream()
			.filter(d -> d != exceto && linha(d).equals(linha))
			.sorted(Comparator.comparingInt(Disciplina::getOrdem).thenComparing(Disciplina::getCodigo))
			.collect(Collectors.toCollection(ArrayList::new));
	}

	private static int indiceNaLinha(List<Disciplina> todas, Disciplina d) {
		return (int) daLinha(todas, linha(d), d).stream().filter(x -> x.getOrdem() < d.getOrdem()).count();
	}

	/** Coloca a disciplina na posição pedida (ou no fim) e renumera a linha a partir de 0. */
	private static void posicionar(List<Disciplina> todas, Disciplina alvo, Integer posicao) {
		List<Disciplina> linha = daLinha(todas, linha(alvo), alvo);
		int indice = posicao == null ? linha.size() : Math.min(posicao, linha.size());
		linha.add(indice, alvo);
		for (int i = 0; i < linha.size(); i++) {
			linha.get(i).posicionar(linha.get(i).getSemestre(), i);
		}
	}

	private static void compactar(List<Disciplina> todas, String linha) {
		List<Disciplina> membros = daLinha(todas, linha, null);
		for (int i = 0; i < membros.size(); i++) {
			membros.get(i).posicionar(membros.get(i).getSemestre(), i);
		}
	}

	private List<Aviso> avisosDe(Fluxo fluxo) {
		FluxoCarregado carregado = fluxoService.carregar(fluxo.getId());
		Map<Long, Set<Long>> requisitos = carregado.preRequisitos();
		return AvisosFluxo.calcular(carregado.disciplinas()
			.stream()
			.map(d -> new AvisosFluxo.Item(d.getId(), d.getCodigo(), d.getTipo(), d.getSemestre(), d.isPendente(),
					requisitos.getOrDefault(d.getId(), Set.of())))
			.toList());
	}

	private static ApiException invalida(String campo, String mensagem) {
		return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, mensagem, List.of(DetalheErro.campo(campo, mensagem)));
	}

	private static String titulo(String titulo) {
		return titulo == null || titulo.isBlank() ? null : titulo.trim();
	}

	private SemestreFluxo semestre(Fluxo fluxo, int numero) {
		return semestreRepository.findByIdFluxoIdAndIdNumero(fluxo.getId(), numero)
			.orElseThrow(() -> ApiException.naoEncontrado("O fluxo não tem o " + numero + "º semestre"));
	}

	private Fluxo fluxoGerido(Long fluxoId, UsuarioAutenticado usuario) {
		Fluxo fluxo = fluxoRepository.findById(fluxoId)
			.orElseThrow(() -> ApiException.naoEncontrado("Fluxo não encontrado"));
		autorizacaoCurso.exigirGestao(fluxo.getCurso().getId(), usuario);
		return fluxo;
	}

	private Disciplina disciplinaGerida(Long disciplinaId, UsuarioAutenticado usuario) {
		Disciplina disciplina = disciplinaRepository.findById(disciplinaId)
			.orElseThrow(() -> ApiException.naoEncontrado("Disciplina não encontrada"));
		autorizacaoCurso.exigirGestao(disciplina.getFluxo().getCurso().getId(), usuario);
		return disciplina;
	}

	private FluxoDetalhe detalhe(Fluxo fluxo) {
		return detalhe(fluxo.getId());
	}

	/** Grava o que está pendente e relê do banco, com a ordem já renumerada. */
	private FluxoDetalhe detalhe(Long fluxoId) {
		entityManager.flush();
		entityManager.clear();
		FluxoCarregado carregado = fluxoService.carregar(fluxoId);
		return mapeador.detalhe(carregado, fluxoService.rotuloDe(carregado.fluxo()), null);
	}
}
