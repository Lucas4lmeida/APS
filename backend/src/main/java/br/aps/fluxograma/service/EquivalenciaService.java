package br.aps.fluxograma.service;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.aps.fluxograma.dto.EquivalenciaDtos.DisciplinaEquivalencia;
import br.aps.fluxograma.dto.EquivalenciaDtos.EquivalenciaResposta;
import br.aps.fluxograma.dto.EquivalenciaDtos.PaginaEquivalencias;
import br.aps.fluxograma.erro.ApiException;
import br.aps.fluxograma.erro.DetalheErro;
import br.aps.fluxograma.model.Disciplina;
import br.aps.fluxograma.model.Equivalencia;
import br.aps.fluxograma.model.Fluxo;
import br.aps.fluxograma.model.TipoDisciplina;
import br.aps.fluxograma.repository.DisciplinaRepository;
import br.aps.fluxograma.repository.EquivalenciaRepository;
import br.aps.fluxograma.repository.FluxoRepository;
import br.aps.fluxograma.security.AutorizacaoCurso;
import br.aps.fluxograma.security.UsuarioAutenticado;

/**
 * HU04: a coordenação liga disciplinas de fluxos diferentes do seu curso. Não aceita par do mesmo
 * fluxo nem par já cadastrado, em nenhuma ordem (409).
 */
@Service
public class EquivalenciaService {

	public static final int TAMANHO_PADRAO = 5;

	static final int TAMANHO_MAXIMO = 100;

	private final EquivalenciaRepository equivalenciaRepository;

	private final DisciplinaRepository disciplinaRepository;

	private final FluxoRepository fluxoRepository;

	private final AutorizacaoCurso autorizacaoCurso;

	public EquivalenciaService(EquivalenciaRepository equivalenciaRepository, DisciplinaRepository disciplinaRepository,
			FluxoRepository fluxoRepository, AutorizacaoCurso autorizacaoCurso) {
		this.equivalenciaRepository = equivalenciaRepository;
		this.disciplinaRepository = disciplinaRepository;
		this.fluxoRepository = fluxoRepository;
		this.autorizacaoCurso = autorizacaoCurso;
	}

	/** Equivalências entre dois fluxos, do ponto de vista de {@code fluxoId}, com busca e paginação. */
	@Transactional(readOnly = true)
	public PaginaEquivalencias entreFluxos(Long fluxoId, Long outroFluxoId, String busca, int pagina, int tamanho,
			UsuarioAutenticado usuario) {
		Fluxo fluxo = fluxoGerido(fluxoId, usuario);
		Fluxo outro = fluxoGerido(outroFluxoId, usuario);
		String termo = normalizar(busca);
		List<EquivalenciaResposta> todas = equivalenciaRepository.findEntreFluxos(fluxo.getId(), outro.getId())
			.stream()
			.map(e -> resposta(e.doFluxo(fluxo.getId()), e.outraPonta(e.doFluxo(fluxo.getId()).getId())))
			.filter(r -> termo.isEmpty() || contem(r.disciplina(), termo) || contem(r.equivalente(), termo))
			.sorted(Comparator
				.comparing((EquivalenciaResposta r) -> r.disciplina().semestre(),
						Comparator.nullsLast(Comparator.naturalOrder()))
				.thenComparing(r -> r.disciplina().codigo()))
			.toList();

		int porPagina = Math.clamp(tamanho, 1, TAMANHO_MAXIMO);
		int totalPaginas = Math.max(1, (todas.size() + porPagina - 1) / porPagina);
		int atual = Math.clamp(pagina, 0, totalPaginas - 1);
		List<EquivalenciaResposta> itens = todas.subList(atual * porPagina,
				Math.min(todas.size(), (atual + 1) * porPagina));
		return new PaginaEquivalencias(List.copyOf(itens), todas.size(), atual, porPagina, totalPaginas);
	}

	@Transactional(readOnly = true)
	public List<EquivalenciaResposta> daDisciplina(Long disciplinaId, UsuarioAutenticado usuario) {
		Disciplina disciplina = disciplinaGerida(disciplinaId, usuario);
		return equivalenciaRepository.findDaDisciplina(disciplina.getId())
			.stream()
			.map(e -> resposta(disciplina, e.outraPonta(disciplina.getId())))
			.sorted(Comparator.comparing((EquivalenciaResposta r) -> r.equivalente().fluxoNome())
				.thenComparing(r -> r.equivalente().codigo()))
			.toList();
	}

	@Transactional
	public EquivalenciaResposta cadastrar(Long disciplinaId, Long equivalenteId, UsuarioAutenticado usuario) {
		Disciplina disciplina = disciplinaGerida(disciplinaId, usuario);
		Disciplina equivalente = disciplinaGerida(equivalenteId, usuario);
		validarPar(disciplina, equivalente);
		if (equivalenciaRepository.findPar(disciplina.getId(), equivalente.getId()).isPresent()) {
			throw repetida();
		}
		equivalenciaRepository.save(new Equivalencia(disciplina, equivalente));
		return resposta(disciplina, equivalente);
	}

	/** Troca o par {@code (disciplinaId, equivalenteId)} por outro, numa transação só. */
	@Transactional
	public EquivalenciaResposta alterar(Long disciplinaId, Long equivalenteId, Long novaDisciplinaId,
			Long novoEquivalenteId, UsuarioAutenticado usuario) {
		Equivalencia atual = parGerido(disciplinaId, equivalenteId, usuario);
		Disciplina disciplina = disciplinaGerida(novaDisciplinaId, usuario);
		Disciplina equivalente = disciplinaGerida(novoEquivalenteId, usuario);
		validarPar(disciplina, equivalente);
		Optional<Equivalencia> existente = equivalenciaRepository.findPar(disciplina.getId(), equivalente.getId());
		if (existente.isPresent() && existente.get().getId().equals(atual.getId())) {
			return resposta(disciplina, equivalente); // mesmo par: nada muda
		}
		if (existente.isPresent()) {
			throw repetida();
		}
		equivalenciaRepository.delete(atual);
		equivalenciaRepository.flush();
		equivalenciaRepository.save(new Equivalencia(disciplina, equivalente));
		return resposta(disciplina, equivalente);
	}

	@Transactional
	public void remover(Long disciplinaId, Long equivalenteId, UsuarioAutenticado usuario) {
		equivalenciaRepository.delete(parGerido(disciplinaId, equivalenteId, usuario));
	}

	private Equivalencia parGerido(Long disciplinaId, Long equivalenteId, UsuarioAutenticado usuario) {
		Disciplina disciplina = disciplinaGerida(disciplinaId, usuario);
		return equivalenciaRepository.findPar(disciplina.getId(), equivalenteId)
			.orElseThrow(() -> ApiException.naoEncontrado("Equivalência não encontrada"));
	}

	/** Fluxos diferentes (409), do mesmo curso, e nenhuma das duas é pré-requisito externo (422). */
	private static void validarPar(Disciplina disciplina, Disciplina equivalente) {
		if (disciplina.getFluxo().getId().equals(equivalente.getFluxo().getId())) {
			throw ApiException.conflito("A equivalência liga disciplinas de fluxos diferentes",
					List.of(DetalheErro.campo("equivalenteId", "Escolha uma disciplina de outro fluxo")));
		}
		if (!disciplina.getFluxo().getCurso().getId().equals(equivalente.getFluxo().getCurso().getId())) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "As disciplinas precisam ser de fluxos do mesmo curso",
					List.of(DetalheErro.campo("equivalenteId", "Escolha uma disciplina de um fluxo deste curso")));
		}
		for (Disciplina d : List.of(disciplina, equivalente)) {
			if (d.getTipo() == TipoDisciplina.EXTERNA) {
				throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT,
						"Pré-requisito externo não entra em equivalência: " + d.getCodigo(),
						List.of(DetalheErro.campo(d == disciplina ? "disciplinaId" : "equivalenteId",
								"Escolha uma disciplina obrigatória ou optativa")));
			}
		}
	}

	private static ApiException repetida() {
		return ApiException.conflito("Essa equivalência já está cadastrada",
				List.of(DetalheErro.campo("equivalenteId", "Par já cadastrado")));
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

	private static EquivalenciaResposta resposta(Disciplina disciplina, Disciplina equivalente) {
		return new EquivalenciaResposta(ponta(disciplina), ponta(equivalente));
	}

	private static DisciplinaEquivalencia ponta(Disciplina d) {
		return new DisciplinaEquivalencia(d.getId(), d.getCodigo(), d.getNome(), d.getCreditos(), d.getCargaHoraria(),
				d.getTipo(), d.getSemestre(), d.getFluxo().getId(), d.getFluxo().getNome());
	}

	private static boolean contem(DisciplinaEquivalencia d, String termo) {
		return normalizar(d.codigo()).contains(termo) || normalizar(d.nome()).contains(termo);
	}

	/** Sem acento e em minúsculas: "Cálculo" casa com "calculo". */
	static String normalizar(String texto) {
		if (texto == null) {
			return "";
		}
		return Normalizer.normalize(texto.trim(), Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "")
			.toLowerCase(Locale.ROOT);
	}
}
