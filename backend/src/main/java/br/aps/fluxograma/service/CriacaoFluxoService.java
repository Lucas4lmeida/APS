package br.aps.fluxograma.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.aps.fluxograma.dto.CriacaoFluxoDtos.NovoFluxoRequest;
import br.aps.fluxograma.dto.FluxoDtos.FluxoDetalhe;
import br.aps.fluxograma.erro.ApiException;
import br.aps.fluxograma.erro.DetalheErro;
import br.aps.fluxograma.model.Curso;
import br.aps.fluxograma.model.Disciplina;
import br.aps.fluxograma.model.Fluxo;
import br.aps.fluxograma.model.SemestreFluxo;
import br.aps.fluxograma.model.StatusFluxo;
import br.aps.fluxograma.repository.CursoRepository;
import br.aps.fluxograma.repository.DisciplinaRepository;
import br.aps.fluxograma.repository.FluxoRepository;
import br.aps.fluxograma.repository.SemestreFluxoRepository;
import br.aps.fluxograma.security.AutorizacaoCurso;
import br.aps.fluxograma.security.UsuarioAutenticado;

/**
 * Criação de fluxo pela coordenação do curso (HU03). Todo fluxo nasce como rascunho, visível só
 * para a coordenação e o admin até ser publicado no editor (HU20).
 */
@Service
public class CriacaoFluxoService {

	private final CursoRepository cursoRepository;

	private final FluxoRepository fluxoRepository;

	private final SemestreFluxoRepository semestreRepository;

	private final DisciplinaRepository disciplinaRepository;

	private final FluxoService fluxoService;

	private final MapeadorFluxo mapeador;

	private final AutorizacaoCurso autorizacaoCurso;

	public CriacaoFluxoService(CursoRepository cursoRepository, FluxoRepository fluxoRepository,
			SemestreFluxoRepository semestreRepository, DisciplinaRepository disciplinaRepository,
			FluxoService fluxoService, MapeadorFluxo mapeador, AutorizacaoCurso autorizacaoCurso) {
		this.cursoRepository = cursoRepository;
		this.fluxoRepository = fluxoRepository;
		this.semestreRepository = semestreRepository;
		this.disciplinaRepository = disciplinaRepository;
		this.fluxoService = fluxoService;
		this.mapeador = mapeador;
		this.autorizacaoCurso = autorizacaoCurso;
	}

	/** Do zero (semestres vazios) ou duplicando um fluxo do mesmo curso. */
	@Transactional
	public FluxoDetalhe criar(Long cursoId, NovoFluxoRequest requisicao, UsuarioAutenticado usuario) {
		Curso curso = cursoGerido(cursoId, usuario);
		String nome = requisicao.nome().trim();
		exigirNomeLivre(curso, nome);

		Fluxo fluxo;
		if (requisicao.baseFluxoId() == null) {
			fluxo = novoRascunho(curso, nome, requisicao);
			criarSemestres(fluxo, 1, requisicao.quantidadeSemestres(), Map.of());
		}
		else {
			FluxoCarregado base = fluxoService.carregar(requisicao.baseFluxoId());
			if (!base.fluxo().getCurso().getId().equals(curso.getId())) {
				throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "O fluxo base precisa ser do mesmo curso",
						List.of(DetalheErro.campo("baseFluxoId", "Escolha um fluxo deste curso")));
			}
			fluxo = novoRascunho(curso, nome, requisicao);
			duplicar(base, fluxo, requisicao.quantidadeSemestres());
		}
		return detalhe(fluxo.getId());
	}

	Curso cursoGerido(Long cursoId, UsuarioAutenticado usuario) {
		Curso curso = cursoRepository.findById(cursoId)
			.orElseThrow(() -> ApiException.naoEncontrado("Curso não encontrado"));
		autorizacaoCurso.exigirGestao(curso.getId(), usuario);
		return curso;
	}

	/** O nome é único no curso (uk_fluxo_curso_nome). */
	void exigirNomeLivre(Curso curso, String nome) {
		if (fluxoRepository.findByCursoIdAndNome(curso.getId(), nome).isPresent()) {
			throw ApiException.conflito("Já existe um fluxo com esse nome neste curso",
					List.of(DetalheErro.campo("nome", "Escolha outro nome, ex.: o ano e semestre de início")));
		}
	}

	FluxoDetalhe detalhe(Long fluxoId) {
		FluxoCarregado carregado = fluxoService.carregar(fluxoId);
		return mapeador.detalhe(carregado, fluxoService.rotuloDe(carregado.fluxo()), null);
	}

	private Fluxo novoRascunho(Curso curso, String nome, NovoFluxoRequest requisicao) {
		return fluxoRepository.save(new Fluxo(curso, nome, requisicao.vigenciaInicio(), StatusFluxo.RASCUNHO,
				requisicao.creditosOptativosExigidos()));
	}

	private void criarSemestres(Fluxo fluxo, int primeiro, int ultimo, Map<Integer, String> titulos) {
		List<SemestreFluxo> semestres = new ArrayList<>();
		for (int numero = primeiro; numero <= ultimo; numero++) {
			semestres.add(new SemestreFluxo(fluxo, numero, titulos.get(numero)));
		}
		// As disciplinas referenciam (fluxo_id, semestre): os semestres precisam existir antes
		semestreRepository.saveAllAndFlush(semestres);
	}

	/**
	 * Copia semestres (com títulos), disciplinas (inclusive externas e pendentes), ordem e
	 * pré-requisitos. Equivalências e ofertas não são copiadas: pertencem ao fluxo de origem.
	 */
	private void duplicar(FluxoCarregado base, Fluxo novo, int quantidadeSemestres) {
		Map<Integer, String> titulos = new HashMap<>();
		int semestresBase = 0;
		for (SemestreFluxo s : base.semestres()) {
			titulos.put(s.getNumero(), s.getTitulo());
			semestresBase = Math.max(semestresBase, s.getNumero());
		}
		criarSemestres(novo, 1, Math.max(semestresBase, quantidadeSemestres), titulos);

		Map<Long, Disciplina> copiaDe = new HashMap<>();
		for (Disciplina d : base.disciplinas()) {
			Disciplina copia = new Disciplina(novo, d.getCodigo(), d.getNome(), d.getCreditos(), d.getCargaHoraria(),
					d.getTipo(), d.getSemestre(), d.getOrdem(), d.isPendente());
			copiaDe.put(d.getId(), disciplinaRepository.save(copia));
		}
		for (Disciplina d : base.disciplinas()) {
			Disciplina copia = copiaDe.get(d.getId());
			for (Disciplina requisito : d.getPreRequisitos()) {
				copia.getPreRequisitos().add(copiaDe.get(requisito.getId()));
			}
		}
		disciplinaRepository.saveAllAndFlush(copiaDe.values());
	}
}
